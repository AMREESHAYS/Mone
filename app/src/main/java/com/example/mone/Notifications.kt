package com.example.mone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.io.File

/** Download progress + completion notifications. */
object Notifications {
    private const val CHANNEL = "downloads" // ongoing progress: silent
    private const val RESULTS = "results" // finished / failed: should be noticed

    @Volatile private var icon: Bitmap? = null

    /** The app's launcher icon as a bitmap (built once), for the notification's large icon. */
    private fun appIcon(context: Context): Bitmap? = icon ?: buildIcon(context)?.also { icon = it }

    private fun buildIcon(context: Context): Bitmap? = try {
        val d = context.packageManager.getApplicationIcon(context.packageName)
        val bmp = Bitmap.createBitmap(
            d.intrinsicWidth.coerceAtLeast(1),
            d.intrinsicHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, canvas.width, canvas.height)
        d.draw(canvas)
        bmp
    } catch (e: Exception) {
        null
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(RESULTS, context.getString(R.string.channel_results), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    /** Aggregate ongoing notification for the whole download queue (with Cancel-all). */
    fun buildQueue(context: Context): android.app.Notification {
        val (active, queued, done) = DownloadStore.counts()
        val current = DownloadStore.current()
        val pct = current?.percent ?: 0
        val text = when {
            current != null -> "${current.title}  ·  $pct%"
            queued > 0 -> context.getString(R.string.notif_queued, queued)
            else -> context.getString(R.string.notif_working)
        }
        val cancelAll = PendingIntent.getService(
            context, 0,
            Intent(context, DownloadService::class.java).apply { action = DownloadService.ACTION_CANCEL_ALL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mone)
            .setLargeIcon(appIcon(context))
            .setContentTitle(
                if (queued + active > 1) context.getString(R.string.notif_downloading_n, active + queued)
                else context.getString(R.string.notif_downloading),
            )
            .setContentText(text)
            .setSubText(if (done > 0) context.getString(R.string.notif_done, done) else null)
            .setProgress(100, pct.coerceIn(0, 100), current == null || pct <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, context.getString(R.string.cancel_all), cancelAll)
            .setContentIntent(openQueue(context))
            .build()
    }

    private fun openQueue(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, QueueActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun complete(context: Context, id: Int, title: String, file: File) {
        val view = context.fileIntent(file)
        val n = NotificationCompat.Builder(context, RESULTS)
            .setSmallIcon(R.drawable.ic_stat_mone)
            .setLargeIcon(appIcon(context))
            .setContentTitle(context.getString(R.string.notif_saved))
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, id, view,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        notify(context, id, n)
    }

    fun failed(context: Context, task: DownloadStore.Task, message: String) {
        val retryIntent = DownloadService.intent(context, task.url, task.format, task.trimStart, task.trimEnd)
            .putExtra(DownloadService.EXTRA_DISMISS, task.id)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val retry = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(context, task.id, retryIntent, flags)
        } else {
            PendingIntent.getService(context, task.id, retryIntent, flags)
        }
        val n = NotificationCompat.Builder(context, RESULTS)
            .setSmallIcon(R.drawable.ic_stat_mone)
            .setLargeIcon(appIcon(context))
            .setContentTitle(context.getString(R.string.notif_failed))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openQueue(context))
            .addAction(android.R.drawable.ic_menu_rotate, context.getString(R.string.retry), retry)
            .setAutoCancel(true)
            .build()
        notify(context, task.id, n)
    }

    private fun notify(context: Context, id: Int, n: android.app.Notification) {
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (e: SecurityException) {
            // POST_NOTIFICATIONS not granted — ignore.
        }
    }
}
