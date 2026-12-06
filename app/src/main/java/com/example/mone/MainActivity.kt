package com.example.mone

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.Filter
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputLayout
import java.io.File

/** Download screen: paste a link, pick quality, optionally trim, download. */
class MainActivity : AppCompatActivity() {

    private lateinit var downloadButton: Button
    private lateinit var cancelButton: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var resultRow: View
    private lateinit var urlInput: EditText

    private var activeJobId = -1
    private var resultPath: String? = null
    private val busListener: (DownloadBus.Update) -> Unit = { onDownloadUpdate(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        findViewById<View>(R.id.main).applyBarInsets()
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }

        urlInput = findViewById(R.id.urlInput)
        val urlLayout = findViewById<TextInputLayout>(R.id.urlLayout)
        downloadButton = findViewById(R.id.downloadButton)
        cancelButton = findViewById(R.id.cancelButton)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)
        resultRow = findViewById(R.id.resultRow)
        activeJobId = savedInstanceState?.getInt(KEY_JOB, -1) ?: -1
        resultPath = savedInstanceState?.getString(KEY_RESULT)

        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val labels = DownloadFormat.entries.map { it.label }
        val formatPicker = findViewById<AutoCompleteTextView>(R.id.formatPicker)
        formatPicker.setAdapter(NoFilterAdapter(this, labels))
        if (formatPicker.text.isNullOrEmpty()) {
            val last = runCatching { DownloadFormat.valueOf(prefs.getString(KEY_FORMAT, "")!!) }.getOrDefault(DownloadFormat.BEST)
            formatPicker.setText(last.label, false)
        }

        val trimCheck = findViewById<MaterialSwitch>(R.id.trimCheck)
        val trimRow = findViewById<View>(R.id.trimRow)
        val trimStart = findViewById<EditText>(R.id.trimStart)
        val trimEnd = findViewById<EditText>(R.id.trimEnd)
        trimCheck.setOnCheckedChangeListener { _, checked ->
            trimRow.visibility = if (checked) View.VISIBLE else View.GONE
        }

        findViewById<Button>(R.id.pasteButton).setOnClickListener {
            val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "Clipboard is empty. Copy a link first.", Toast.LENGTH_SHORT).show()
            } else {
                urlInput.setText(text)
                urlInput.setSelection(urlInput.text.length)
                urlLayout.error = null
            }
        }

        downloadButton.setOnClickListener {
            val text = urlInput.text.toString().trim()
            val urls = Regex("""https?://\S+""").findAll(text).map { it.value.trimEnd(')', ']', '.', ',', '"', '\'') }.toList()
            if (urls.isEmpty()) {
                urlLayout.error = if (text.isEmpty()) "Paste a link first." else "That doesn't look like a link (it should start with https://)."
                return@setOnClickListener
            }
            urlLayout.error = null
            val format = DownloadFormat.entries.firstOrNull { it.label == formatPicker.text.toString() } ?: DownloadFormat.BEST
            prefs.edit().putString(KEY_FORMAT, format.name).apply()
            val tStart = if (trimCheck.isChecked) parseTime(trimStart.text.toString()) else -1
            val tEnd = if (trimCheck.isChecked) parseTime(trimEnd.text.toString()) else -1
            if (trimCheck.isChecked && (
                    (trimStart.text.isNotBlank() && tStart < 0) ||
                        (trimEnd.text.isNotBlank() && tEnd < 0) ||
                        (tEnd >= 0 && tEnd <= maxOf(tStart, 0))
                    )
            ) {
                statusText.text = "Check the trim times (e.g. 0:30 to 1:15; end after start)."
                return@setOnClickListener
            }

            if (urls.size == 1) {
                activeJobId = DownloadService.enqueue(this, urls[0], format, tStart, tEnd)
                resultPath = null
                statusText.text = "Starting…"
                showBusy(0)
            } else {
                urls.forEach { DownloadService.enqueue(this, it, format, tStart, tEnd) }
                urlInput.text.clear()
                Toast.makeText(this, "Added ${urls.size} to the queue", Toast.LENGTH_SHORT).show()
                startActivity(Intent(this, QueueActivity::class.java))
            }
        }

        cancelButton.setOnClickListener {
            if (activeJobId >= 0) DownloadService.cancel(this, activeJobId)
        }
        findViewById<Button>(R.id.openButton).setOnClickListener { resultPath?.let { openFile(File(it)) } }
        findViewById<Button>(R.id.shareButton).setOnClickListener {
            resultPath?.let { openFile(File(it), Intent.ACTION_SEND) }
        }
    }

    override fun onStart() {
        super.onStart()
        DownloadBus.addListener(busListener)
        syncWithStore()
    }

    override fun onStop() {
        super.onStop()
        DownloadBus.removeListener(busListener)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_JOB, activeJobId)
        outState.putString(KEY_RESULT, resultPath)
    }

    /** Catch up on anything that happened while this screen was stopped or recreated. */
    private fun syncWithStore() {
        resultRow.visibility = if (resultPath != null && activeJobId < 0) View.VISIBLE else View.GONE
        if (activeJobId < 0) return
        val t = DownloadStore.find(activeJobId)
        when (t?.state) {
            null -> { // process was restarted: the job is gone
                activeJobId = -1
                resetIdle()
            }
            DownloadStore.State.QUEUED, DownloadStore.State.DOWNLOADING -> showBusy(t.percent)
            DownloadStore.State.CANCELLED -> showResult("Cancelled")
            DownloadStore.State.DONE -> showResult(t.message, t.path)
            DownloadStore.State.FAILED -> showResult(t.message)
        }
    }

    private fun onDownloadUpdate(u: DownloadBus.Update) {
        if (u.jobId != activeJobId) return
        when (u.phase) {
            DownloadBus.Phase.PROGRESS -> {
                if (u.percent > 0) {
                    progressBar.isIndeterminate = false
                    progressBar.progress = u.percent
                } else {
                    progressBar.isIndeterminate = true
                }
                statusText.text = u.line
            }
            DownloadBus.Phase.DONE_OK -> showResult(u.message, DownloadStore.find(u.jobId)?.path)
            else -> showResult(u.message)
        }
    }

    private fun showBusy(percent: Int) {
        downloadButton.isEnabled = false
        cancelButton.visibility = View.VISIBLE
        resultRow.visibility = View.GONE
        progressBar.visibility = View.VISIBLE
        progressBar.isIndeterminate = percent <= 0
        if (percent > 0) progressBar.progress = percent
    }

    private fun showResult(message: String, path: String? = null) {
        statusText.text = message
        activeJobId = -1
        resultPath = path
        if (path != null) urlInput.text.clear() // done with this link
        resetIdle()
        resultRow.visibility = if (path != null) View.VISIBLE else View.GONE
    }

    private fun resetIdle() {
        downloadButton.isEnabled = true
        cancelButton.visibility = View.GONE
        progressBar.visibility = View.GONE
        progressBar.isIndeterminate = false
    }

    /** "m:ss" / "h:mm:ss" / plain seconds → seconds; -1 if blank or invalid. */
    private fun parseTime(s: String): Int {
        val t = s.trim()
        if (t.isEmpty()) return -1
        return try {
            val parts = t.split(":").map { it.trim().toInt() }
            if (parts.any { it < 0 } || parts.drop(1).any { it >= 60 }) return -1
            when (parts.size) {
                1 -> parts[0]
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> -1
            }
        } catch (e: Exception) {
            -1
        }
    }

    /** Dropdown adapter that never filters: AutoCompleteTextView would otherwise hide all but the selected item. */
    private class NoFilterAdapter(context: Context, private val items: List<String>) :
        ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, items) {
        override fun getFilter() = object : Filter() {
            override fun performFiltering(constraint: CharSequence?) =
                FilterResults().apply { values = items; count = items.size }

            override fun publishResults(constraint: CharSequence?, results: FilterResults?) = notifyDataSetChanged()
        }
    }

    private companion object {
        const val KEY_JOB = "active_job"
        const val KEY_RESULT = "result_path"
        const val PREFS = "mone_main"
        const val KEY_FORMAT = "last_format"
    }
}
