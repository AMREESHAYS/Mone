package com.example.mone

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

/**
 * Transparent dialog activity registered as a share target. Sharing a link from
 * Instagram (or anywhere) into Mone pops a dialog to pick the quality and download.
 */
class ShareActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val url = extractUrl(intent)
        if (url == null) {
            Toast.makeText(this, R.string.share_no_link, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        showConfirmDialog(url)
    }

    /** Instagram shares text like "Check this out: https://…" — pull the first URL out. */
    private fun extractUrl(intent: Intent): String? {
        if (intent.action != Intent.ACTION_SEND) return null
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        return Regex("""https?://\S+""").find(text)?.value?.trimEnd(')', ']', '.', ',', '"', '\'')
    }

    private fun showConfirmDialog(url: String) {
        // Same remembered choice as the Download screen.
        val prefs = getSharedPreferences("mone_main", Context.MODE_PRIVATE)
        val formats = DownloadFormat.entries
        var chosen = runCatching { DownloadFormat.valueOf(prefs.getString("last_format", "")!!) }
            .getOrDefault(DownloadFormat.BEST)
        val host = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: url.take(40)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.share_title, host))
            .setSingleChoiceItems(formats.map { getString(it.label) }.toTypedArray(), formats.indexOf(chosen)) { _, i ->
                chosen = formats[i]
            }
            .setNegativeButton(R.string.cancel) { _, _ -> finish() }
            .setPositiveButton(R.string.download) { _, _ ->
                prefs.edit().putString("last_format", chosen.name).apply()
                DownloadService.enqueue(this, url, chosen)
                val where = if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                    R.string.share_started_notif
                } else {
                    R.string.share_started_no_notif
                }
                Toast.makeText(applicationContext, where, Toast.LENGTH_LONG).show()
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }
}
