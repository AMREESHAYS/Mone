package com.example.mone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Past downloads: tap to open, long-press to share, copy the link, download again or remove. */
class HistoryActivity : AppCompatActivity() {

    private val dateFmt = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault())
    private val entries = mutableListOf<HistoryStore.Entry>()
    private lateinit var adapter: ArrayAdapter<HistoryStore.Entry>
    private lateinit var clear: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_history)
        findViewById<View>(R.id.historyRoot).applyBarInsets()
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }

        val list = findViewById<ListView>(R.id.historyList)
        list.emptyView = findViewById<TextView>(R.id.emptyView)
        clear = findViewById(R.id.clearButton)

        adapter = object : ArrayAdapter<HistoryStore.Entry>(
            this, android.R.layout.simple_list_item_2, android.R.id.text1, entries,
        ) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                val e = entries[position]
                val gone = e.path != null && !File(e.path).exists()
                v.findViewById<TextView>(android.R.id.text1).apply {
                    text = e.name
                    alpha = if (gone) 0.5f else 1f
                }
                v.findViewById<TextView>(android.R.id.text2).text =
                    dateFmt.format(Date(e.time)) + if (gone) "  ·  file deleted" else ""
                return v
            }
        }
        list.adapter = adapter

        list.setOnItemClickListener { _, _, position, _ -> open(entries[position]) }
        list.setOnItemLongClickListener { _, _, position, _ ->
            showActions(entries[position])
            true
        }

        clear.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Clear download history?")
                .setMessage("This removes the list only. Your downloaded files stay in the Mone folder.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear") { _, _ ->
                    HistoryStore.clear(this)
                    reload()
                }
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        reload() // a download may have finished, or a file been deleted, since last time
    }

    private fun reload() {
        entries.clear()
        entries.addAll(HistoryStore.all(this))
        adapter.notifyDataSetChanged()
        clear.isEnabled = entries.isNotEmpty()
    }

    private fun open(e: HistoryStore.Entry) {
        if (e.path != null) return openFile(File(e.path))
        // Entries saved before v1.2 only have a MediaStore uri.
        val uri = e.uri ?: return Toast.makeText(this, "File not available.", Toast.LENGTH_SHORT).show()
        try {
            val u = Uri.parse(uri)
            startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(u, contentResolver.getType(u) ?: "*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        } catch (ex: Exception) {
            Toast.makeText(this, "Can't open this file.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showActions(e: HistoryStore.Entry) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (e.path != null) actions += "Share file" to { openFile(File(e.path), Intent.ACTION_SEND) }
        if (e.source != null) {
            actions += "Copy original link" to {
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("link", e.source))
                Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show()
            }
            actions += "Download again" to {
                DownloadService.enqueue(this, e.source)
                Toast.makeText(this, "Added to downloads", Toast.LENGTH_SHORT).show()
            }
        }
        actions += "Remove from history" to {
            HistoryStore.remove(this, e)
            reload()
        }
        AlertDialog.Builder(this)
            .setTitle(e.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .show()
    }
}
