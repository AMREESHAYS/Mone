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
        queueButton.text = if (active + queued > 0) "Downloads in progress (${active + queued})" else "Downloads in progress"
    }

    /** Android (MIUI especially) can kill the app mid-download; offer to pick those links up again. */
    private fun offerInterruptedDownloads() {
        if (DownloadStore.snapshot().isNotEmpty()) return // this process is alive and already knows its jobs
        val n = DownloadService.Pending.count(this)
        if (n == 0) return
        AlertDialog.Builder(this)
            .setTitle("Downloads were interrupted")
            .setMessage("$n download${if (n > 1) "s" else ""} stopped when Android closed Mone. Start again?")
            .setNegativeButton("Discard") { _, _ -> DownloadService.Pending.clear(this) }
            .setPositiveButton("Restart") { _, _ ->
                DownloadService.Pending.restartAll(this)
                startActivity(Intent(this, QueueActivity::class.java))
            }
            .show()
    }

    private fun refreshLoginButton() {
        loginButton.text =
            if (Downloader.cookiesFile(this).exists()) "Instagram: logged in ✓  ·  Log out"
            else "Log in to Instagram"
    }

    private fun onLoginButtonClicked() {
        if (Downloader.cookiesFile(this).exists()) {
            AlertDialog.Builder(this)
                .setTitle("Log out of Instagram?")
                .setMessage("Reels that need a login will stop downloading until you log in again.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Log out") { _, _ ->
                    Downloader.cookiesFile(this).delete()
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    Toast.makeText(this, "Logged out", Toast.LENGTH_SHORT).show()
                    refreshLoginButton()
                }
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle("Why log in?")
                .setMessage(
                    "Instagram only lets logged-in users download reels.\n\n" +
                        "Sign in with your account so Mone can save them for you. " +
                        "Your login stays on your phone — it's never shared.",
                )
                .setNegativeButton("Not now", null)
                .setPositiveButton("Continue") { _, _ ->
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
            .setTitle("Allow file access")
            .setMessage("Mone saves videos into a \"Mone\" folder on your storage. Please turn on \"All files access\" on the next screen.")
            .setCancelable(false)
            .setNegativeButton("Later") { _, _ -> ensureNotificationPermission() }
            .setPositiveButton("Open settings") { _, _ -> openAllFilesAccess() }
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE && !Downloader.hasStorageAccess(this)) {
            Toast.makeText(this, "Mone needs storage access to save downloads.", Toast.LENGTH_LONG).show()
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
