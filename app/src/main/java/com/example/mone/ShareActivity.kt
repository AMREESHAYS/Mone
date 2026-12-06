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
            Toast.makeText(this, "No link found to download.", Toast.LENGTH_SHORT).show()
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
            .setTitle("Download from $host")
            .setSingleChoiceItems(formats.map { it.label }.toTypedArray(), formats.indexOf(chosen)) { _, i ->
                chosen = formats[i]
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setPositiveButton("Download") { _, _ ->
                prefs.edit().putString("last_format", chosen.name).apply()
                DownloadService.enqueue(this, url, chosen)
                val where = if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                    "Downloading… progress is in your notifications."
                } else {
                    "Downloading… open Mone › Downloads in progress to follow it."
                }
                Toast.makeText(applicationContext, where, Toast.LENGTH_LONG).show()
                finish()
            }
            .setOnCancelListener { finish() }
            .show()
    }
}
