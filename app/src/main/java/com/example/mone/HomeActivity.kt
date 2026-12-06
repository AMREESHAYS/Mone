package com.example.mone

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.CookieManager
import android.widget.Button
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Home hub: navigation to each screen, plus Instagram login and launch-time setup. */
class HomeActivity : AppCompatActivity() {

    private lateinit var loginButton: Button
    private lateinit var queueButton: Button
    private val storeListener: () -> Unit = { refreshQueueButton() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_home)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.homeRoot)) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        Notifications.ensureChannel(this)
        // One prompt at a time: storage first (nothing works without it), then notifications, then updates.
        if (Downloader.hasStorageAccess(this)) {
            ensureNotificationPermission()
            AppUpdater.maybeCheck(this) // offer a newer app release (once/day)
        } else {
            ensureStorageAccess()
        }

        findViewById<Button>(R.id.downloadButton).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }
        findViewById<Button>(R.id.statusButton).setOnClickListener {
            startActivity(Intent(this, StatusActivity::class.java))
        }
        queueButton = findViewById(R.id.queueButton)
        queueButton.setOnClickListener {
            startActivity(Intent(this, QueueActivity::class.java))
        }
        findViewById<Button>(R.id.historyButton).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        loginButton = findViewById(R.id.loginButton)
        loginButton.setOnClickListener { onLoginButtonClicked() }

        offerInterruptedDownloads()
    }

    override fun onResume() {
        super.onResume()
        refreshLoginButton()
        refreshQueueButton()
        DownloadStore.addListener(storeListener)
    }

    override fun onPause() {
        super.onPause()
        DownloadStore.removeListener(storeListener)
    }

    private fun refreshQueueButton() {
        val (active, queued, _) = DownloadStore.counts()
        queueButton.text = if (active + queued > 0) getString(R.string.home_queue_n, active + queued) else getString(R.string.home_queue)
    }

    /** Android (MIUI especially) can kill the app mid-download; offer to pick those links up again. */
    private fun offerInterruptedDownloads() {
        if (DownloadStore.snapshot().isNotEmpty()) return // this process is alive and already knows its jobs
        val n = DownloadService.Pending.count(this)
        if (n == 0) return
        AlertDialog.Builder(this)
            .setTitle(R.string.interrupted_title)
            .setMessage(resources.getQuantityString(R.plurals.interrupted_message, n, n))
            .setNegativeButton(R.string.discard) { _, _ -> DownloadService.Pending.clear(this) }
            .setPositiveButton(R.string.restart) { _, _ ->
                DownloadService.Pending.restartAll(this)
                startActivity(Intent(this, QueueActivity::class.java))
            }
            .show()
    }

    private fun refreshLoginButton() {
        loginButton.text =
            getString(if (Downloader.cookiesFile(this).exists()) R.string.home_logged_in else R.string.home_login)
    }

    private fun onLoginButtonClicked() {
        if (Downloader.cookiesFile(this).exists()) {
            AlertDialog.Builder(this)
                .setTitle(R.string.logout_title)
                .setMessage(R.string.logout_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.logout) { _, _ ->
                    Downloader.cookiesFile(this).delete()
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    Toast.makeText(this, R.string.logged_out, Toast.LENGTH_SHORT).show()
                    refreshLoginButton()
                }
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle(R.string.why_login_title)
                .setMessage(R.string.why_login_message)
                .setNegativeButton(R.string.not_now, null)
                .setPositiveButton(R.string.continue_) { _, _ ->
                    startActivity(Intent(this, LoginActivity::class.java))
                }
                .show()
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun ensureStorageAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // Android 7–10: plain runtime permission (READ is needed for the status saver).
            requestPermissions(
                arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE),
                REQ_STORAGE,
            )
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.allow_file_access)
            .setMessage(R.string.storage_rationale)
            .setCancelable(false)
            .setNegativeButton(R.string.later) { _, _ -> ensureNotificationPermission() }
            .setPositiveButton(R.string.open_settings) { _, _ -> openAllFilesAccess() }
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE && !Downloader.hasStorageAccess(this)) {
            Toast.makeText(this, R.string.storage_denied, Toast.LENGTH_LONG).show()
        }
    }

    private fun openAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName"),
                ),
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }

    private companion object {
        const val REQ_STORAGE = 2
    }
}
