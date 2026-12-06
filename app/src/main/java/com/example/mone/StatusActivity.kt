package com.example.mone

import android.Manifest
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** Grid of viewed WhatsApp statuses; tap to preview, tap ⬇ to save to the gallery. */
class StatusActivity : AppCompatActivity() {

    private val items = mutableListOf<File>()
    private lateinit var grid: GridView
    private lateinit var empty: View
    private lateinit var emptyText: TextView
    private lateinit var grant: Button
    private lateinit var saveAll: Button
    private val adapter = StatusAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_status)
        findViewById<View>(R.id.statusRoot).applyBarInsets()
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }

        grid = findViewById(R.id.statusGrid)
        empty = findViewById(R.id.emptyView)
        emptyText = findViewById(R.id.emptyText)
        grant = findViewById(R.id.grantButton)
        saveAll = findViewById(R.id.saveAllButton)
        grid.adapter = adapter

        saveAll.setOnClickListener { saveAll() }
        grant.setOnClickListener { requestAccess() }
    }

    override fun onResume() {
        super.onResume()
        reload() // new statuses appear after viewing them in WhatsApp; access may have just been granted
    }

    private fun reload() {
        val access = Downloader.hasStorageAccess(this)
        items.clear()
        if (access) items.addAll(StatusRepo.statuses())
        adapter.notifyDataSetChanged()
        val isEmpty = items.isEmpty()
        grid.visibility = if (isEmpty) View.GONE else View.VISIBLE
        empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
        saveAll.isEnabled = !isEmpty
        grant.visibility = if (access) View.GONE else View.VISIBLE
        emptyText.text = if (access) {
            "No statuses found.\n\nOpen WhatsApp, view a few statuses, then come back."
        } else {
            "Mone needs file access to see the statuses WhatsApp has stored on your phone."
        }
    }

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE), 3)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        reload()
    }

    /** Save every viewed status at once, organized into date sub-folders. */
    private fun saveAll() {
        if (items.isEmpty()) {
            Toast.makeText(this, "No statuses to save.", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Saving ${items.size} statuses…", Toast.LENGTH_SHORT).show()
        val toSave = items.toList()
        thread {
            val results = toSave.map { copyStatus(it) }
            val saved = results.count { it == true }
            val already = results.count { it == false }
            val failed = results.count { it == null }
            runOnUiThread {
                val parts = listOfNotNull(
                    "Saved $saved ✓",
                    if (already > 0) "$already already saved" else null,
                    if (failed > 0) "$failed failed" else null,
                )
                Toast.makeText(this, parts.joinToString(", ") + " (Mone/Statuses)", Toast.LENGTH_LONG).show()
                adapter.notifyDataSetChanged()
            }
        }
    }

    /** Where [file] is (or would be) saved: Mone/Statuses/<day it was posted>/<name>. */
    private fun savedCopy(file: File): File {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(file.lastModified()))
        return File(Downloader.downloadDir(), "Statuses/$day/${file.name}")
    }

    /** WhatsApp status file names are unique, so name + size identifies a status. */
    private fun isSaved(file: File) = savedCopy(file).let { it.exists() && it.length() == file.length() }

    /**
     * Copies [file] into Mone/Statuses/<date>/. Returns true if copied, false if an identical
     * copy is already there, null on failure. A size mismatch is a broken copy and is replaced.
     */
    private fun copyStatus(file: File): Boolean? = runCatching {
        if (isSaved(file)) return@runCatching false
        val dest = savedCopy(file)
        dest.parentFile?.mkdirs()
        file.copyTo(dest, overwrite = true)
        MediaScannerConnection.scanFile(this, arrayOf(dest.absolutePath), null, null)
        true
    }.getOrNull()

    private fun save(file: File) {
        thread {
            val result = copyStatus(file)
            runOnUiThread {
                Toast.makeText(
                    this,
                    when (result) {
                        true -> "Saved ✓  (Mone/Statuses)"
                        false -> "Already saved ✓"
                        null -> "Couldn't save this status."
                    },
                    Toast.LENGTH_SHORT,
                ).show()
                adapter.notifyDataSetChanged()
            }
        }
    }

    private inner class StatusAdapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView
                ?: LayoutInflater.from(parent.context).inflate(R.layout.item_status, parent, false)
            val file = items[position]
            val video = StatusRepo.isVideo(file)
            val thumb = view.findViewById<ImageView>(R.id.thumb)
            view.findViewById<ImageView>(R.id.playBadge).visibility = if (video) View.VISIBLE else View.GONE

            ThumbLoader.load(file, thumb)
            thumb.contentDescription = "Status ${position + 1}, ${if (video) "video" else "photo"}. Tap to view."
            thumb.setOnClickListener { openFile(file) }

            val saved = isSaved(file)
            view.findViewById<ImageButton>(R.id.saveBadge).apply {
                setImageResource(if (saved) R.drawable.ic_saved else android.R.drawable.stat_sys_download)
                contentDescription = if (saved) "Already saved" else "Save status ${position + 1}"
                setOnClickListener { if (saved) Toast.makeText(context, "Already saved ✓", Toast.LENGTH_SHORT).show() else save(file) }
            }
            return view
        }
    }
}
