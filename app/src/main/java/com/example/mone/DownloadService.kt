package com.example.mone

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Foreground service that processes a download queue: up to [MAX_CONCURRENT] run at
 * once, the rest wait. One aggregate notification tracks the whole queue; each finished
 * download gets its own "Saved ✓" notification. Cancel per-item or cancel-all.
 */
class DownloadService : Service() {

    private val flags = ConcurrentHashMap<Int, AtomicBoolean>() // id -> cancel flag (non-terminal jobs)
    private val pool = Executors.newFixedThreadPool(MAX_CONCURRENT)
    @Volatile private var isForeground = false
    @Volatile private var lastNotify = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannel(this) // the share flow can run before the app was ever opened
        // A fresh service has no jobs, so any job dir left behind belongs to a killed process.
        Downloader.downloadDir().listFiles { f -> f.isDirectory && f.name.startsWith(".mone_job_") }
            ?.forEach { it.deleteRecursively() }
    }

    override fun onStartCommand(intent: Intent?, flagsArg: Int, startId: Int): Int {
        enterForeground() // satisfy the FGS contract immediately on every start
        intent?.getIntExtra(EXTRA_DISMISS, -1)?.takeIf { it >= 0 }?.let { NotificationManagerCompat.from(this).cancel(it) }
        when (intent?.action) {
            ACTION_CANCEL -> flags[intent.getIntExtra(EXTRA_JOB, -1)]?.set(true)
            ACTION_CANCEL_ALL -> flags.values.forEach { it.set(true) }
            else -> {
                val url = intent?.getStringExtra(EXTRA_URL)
                // Retry from a notification carries no id: it is a new job.
                val id = intent?.getIntExtra(EXTRA_JOB, -1)?.takeIf { it >= 0 } ?: counter.getAndIncrement()
                val format = runCatching {
                    DownloadFormat.valueOf(intent?.getStringExtra(EXTRA_FORMAT) ?: "BEST")
                }.getOrDefault(DownloadFormat.BEST)
                val trimStart = intent?.getIntExtra(EXTRA_TRIM_START, -1) ?: -1
                val trimEnd = intent?.getIntExtra(EXTRA_TRIM_END, -1) ?: -1
                if (!url.isNullOrBlank()) {
                    val cancelled = AtomicBoolean(false)
                    flags[id] = cancelled
                    val task = DownloadStore.Task(
                        id, url, shortTitle(url), DownloadStore.State.QUEUED, 0, format, trimStart, trimEnd,
                    )
                    DownloadStore.add(task)
                    Pending.add(this, task)
                    pool.execute { runJob(task, cancelled) }
                }
            }
        }
        finishIfIdle()
        updateNotification()
        return START_NOT_STICKY
    }

    private fun runJob(task: DownloadStore.Task, cancelled: AtomicBoolean) {
        val id = task.id
        if (cancelled.get()) {
            DownloadStore.setState(id, DownloadStore.State.CANCELLED)
            DownloadBus.emit(DownloadBus.Update(id, 0, "", DownloadBus.Phase.CANCELLED, getString(R.string.cancelled)))
            done(id)
            return
        }
        DownloadStore.setState(id, DownloadStore.State.DOWNLOADING)
        updateNotification()

        val outcome = Downloader.run(
            applicationContext, task.url, task.format, cancelled,
            onProgress = { pct, line ->
                DownloadStore.setProgress(id, pct)
                DownloadBus.emit(DownloadBus.Update(id, pct, line, DownloadBus.Phase.PROGRESS, ""))
                updateNotification(throttled = true)
            },
            trimStartSec = task.trimStart, trimEndSec = task.trimEnd,
            onTitle = { DownloadStore.setTitle(id, it) },
        )

        when (outcome) {
            is Outcome.Ok -> {
                val saved = getString(R.string.saved_file, outcome.file.name) + if (outcome.note.isNotBlank()) "\n${outcome.note}" else ""
                DownloadStore.setTitle(id, outcome.file.name)
                DownloadStore.setPath(id, outcome.file.absolutePath)
                DownloadStore.setMessage(id, saved)
                DownloadStore.setState(id, DownloadStore.State.DONE)
                MediaScannerConnection.scanFile(
                    applicationContext, arrayOf(outcome.file.absolutePath), null,
                ) { _, uri: Uri? ->
                    HistoryStore.add(
                        applicationContext,
                        HistoryStore.Entry(outcome.file.name, System.currentTimeMillis(), uri?.toString(), task.url, outcome.file.absolutePath),
                    )
                    Notifications.complete(this, id, outcome.file.name, outcome.file)
                }
                DownloadBus.emit(DownloadBus.Update(id, 100, "", DownloadBus.Phase.DONE_OK, saved))
            }
            is Outcome.Err -> {
                DownloadStore.setMessage(id, outcome.message)
                DownloadStore.setState(id, DownloadStore.State.FAILED)
                Notifications.failed(this, task, outcome.message)
                DownloadBus.emit(DownloadBus.Update(id, 0, "", DownloadBus.Phase.DONE_FAIL, outcome.message))
            }
            Outcome.Cancelled -> {
                DownloadStore.setState(id, DownloadStore.State.CANCELLED)
                DownloadBus.emit(DownloadBus.Update(id, 0, "", DownloadBus.Phase.CANCELLED, getString(R.string.cancelled)))
            }
        }
        done(id)
    }

    private fun done(id: Int) {
        flags.remove(id)
        Pending.remove(this, id)
        updateNotification()
        finishIfIdle()
    }

    private fun enterForeground() {
        try {
            val notif = Notifications.buildQueue(this)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(SERVICE_NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(SERVICE_NOTIF_ID, notif)
            }
            isForeground = true
        } catch (e: Throwable) {
            // Rare OEM restriction; downloads still proceed.
        }
    }

    /** [throttled]: progress ticks; Android drops updates posted faster than a few per second. */
    private fun updateNotification(throttled: Boolean = false) {
        if (!isForeground) return
        val now = System.currentTimeMillis()
        if (throttled && now - lastNotify < 500) return
        lastNotify = now
        try {
            NotificationManagerCompat.from(this).notify(SERVICE_NOTIF_ID, Notifications.buildQueue(this))
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS not granted — ignore.
        }
    }

    private fun finishIfIdle() {
        if (flags.isEmpty()) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForeground = false
            stopSelf()
        }
    }

    override fun onDestroy() {
        pool.shutdownNow()
        super.onDestroy()
    }

    private fun shortTitle(url: String): String {
        val host = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull()
        return host ?: url.take(40)
    }

    /** Jobs not finished yet, persisted so a killed process can offer to restart them. */
    object Pending {
        private const val PREFS = "mone_pending"

        // Job ids restart at 1 in every process, so keys carry this process's start time.
        private val session = "${System.currentTimeMillis()}_"

        private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun add(c: Context, t: DownloadStore.Task) {
            val json = JSONObject().put("url", t.url).put("format", t.format.name)
                .put("trimStart", t.trimStart).put("trimEnd", t.trimEnd)
            prefs(c).edit().putString(session + t.id, json.toString()).apply()
        }

        fun remove(c: Context, id: Int) = prefs(c).edit().remove(session + id).apply()

        /** Jobs a previous (killed) process never finished. */
        private fun stale(c: Context) = prefs(c).all.filterKeys { !it.startsWith(session) }

        fun count(c: Context) = stale(c).size

        fun clear(c: Context) = prefs(c).edit().apply { stale(c).keys.forEach { remove(it) } }.apply()

        /** Re-queues every job a previous process left unfinished; returns how many. */
        fun restartAll(c: Context): Int {
            val all = stale(c).values.mapNotNull { runCatching { JSONObject(it as String) }.getOrNull() }
            clear(c)
            all.forEach {
                enqueue(
                    c, it.getString("url"),
                    runCatching { DownloadFormat.valueOf(it.getString("format")) }.getOrDefault(DownloadFormat.BEST),
                    it.optInt("trimStart", -1), it.optInt("trimEnd", -1),
                )
            }
            return all.size
        }
    }

    companion object {
        const val ACTION_CANCEL = "com.example.mone.CANCEL"
        const val ACTION_CANCEL_ALL = "com.example.mone.CANCEL_ALL"
        const val EXTRA_URL = "url"
        const val EXTRA_JOB = "job"
        const val EXTRA_FORMAT = "format"
        const val EXTRA_TRIM_START = "trim_start"
        const val EXTRA_TRIM_END = "trim_end"
        const val EXTRA_DISMISS = "dismiss_notification"
        private const val SERVICE_NOTIF_ID = 990001
        private const val MAX_CONCURRENT = 2
        private val counter = AtomicInteger(1)

        /** Intent that queues a download; without [id] the service assigns one (used for Retry). */
        fun intent(
            context: Context,
            url: String,
            format: DownloadFormat,
            trimStart: Int,
            trimEnd: Int,
            id: Int = -1,
        ) = Intent(context, DownloadService::class.java).apply {
            putExtra(EXTRA_URL, url)
            putExtra(EXTRA_JOB, id)
            putExtra(EXTRA_FORMAT, format.name)
            putExtra(EXTRA_TRIM_START, trimStart)
            putExtra(EXTRA_TRIM_END, trimEnd)
        }

        /** Adds a download to the queue; returns its id. Trim seconds default to -1 (no trim). */
        fun enqueue(
            context: Context,
            url: String,
            format: DownloadFormat = DownloadFormat.BEST,
            trimStart: Int = -1,
            trimEnd: Int = -1,
        ): Int {
            val id = counter.getAndIncrement()
            ContextCompat.startForegroundService(context, intent(context, url, format, trimStart, trimEnd, id))
            return id
        }

        /** Re-queues [t] as a new job, replacing its failed/cancelled row. */
        fun retry(context: Context, t: DownloadStore.Task): Int {
            DownloadStore.remove(t.id)
            return enqueue(context, t.url, t.format, t.trimStart, t.trimEnd)
        }

        fun cancel(context: Context, id: Int) {
            context.startService(
                Intent(context, DownloadService::class.java).apply {
                    action = ACTION_CANCEL
                    putExtra(EXTRA_JOB, id)
                },
            )
        }

        fun cancelAll(context: Context) {
            context.startService(
                Intent(context, DownloadService::class.java).apply { action = ACTION_CANCEL_ALL },
            )
        }
    }
}
