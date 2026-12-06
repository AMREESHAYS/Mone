package com.example.mone

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import java.io.File

/** Live list of all downloads: queued, running, done, failed. Cancel or retry per item. */
class QueueActivity : AppCompatActivity() {

    private var items: List<DownloadStore.Task> = emptyList()
    private lateinit var adapter: QueueAdapter
    private lateinit var empty: TextView
    private lateinit var cancelAll: Button
    private lateinit var clearFinished: Button
    private val listener: () -> Unit = { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_queue)
        findViewById<View>(R.id.queueRoot).applyBarInsets()
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }

        val list = findViewById<ListView>(R.id.queueList)
        empty = findViewById(R.id.emptyView)
        adapter = QueueAdapter()
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            items[position].path?.let { openFile(File(it)) }
        }

        cancelAll = findViewById(R.id.cancelAllButton)
        clearFinished = findViewById(R.id.clearFinishedButton)
        cancelAll.setOnClickListener { DownloadService.cancelAll(this) }
        clearFinished.setOnClickListener { DownloadStore.clearFinished() }
    }

    override fun onStart() {
        super.onStart()
        DownloadStore.addListener(listener)
        refresh()
    }

    override fun onStop() {
        super.onStop()
        DownloadStore.removeListener(listener)
    }

    private fun refresh() {
        items = DownloadStore.snapshot()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        cancelAll.isEnabled = items.any { it.isActive() }
        clearFinished.isEnabled = items.any { !it.isActive() }
        adapter.notifyDataSetChanged()
    }

    private fun DownloadStore.Task.isActive() =
        state == DownloadStore.State.QUEUED || state == DownloadStore.State.DOWNLOADING

    private fun subtitle(t: DownloadStore.Task): String {
        val fmt = " · ${getString(t.format.label)}"
        return when (t.state) {
            DownloadStore.State.QUEUED -> getString(R.string.queue_waiting) + fmt
            DownloadStore.State.DOWNLOADING ->
                (if (t.percent > 0) getString(R.string.queue_downloading_pct, t.percent) else getString(R.string.notif_downloading)) + fmt
            DownloadStore.State.DONE -> getString(R.string.queue_saved)
            DownloadStore.State.FAILED -> t.message.ifBlank { getString(R.string.queue_failed) }
            DownloadStore.State.CANCELLED -> getString(R.string.cancelled)
        }
    }

    private inner class QueueAdapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].id.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView
                ?: LayoutInflater.from(parent.context).inflate(R.layout.item_queue, parent, false)
            val t = items[position]
            view.findViewById<TextView>(R.id.queueTitle).text = t.title
            view.findViewById<TextView>(R.id.queueSubtitle).text = subtitle(t)

            val bar = view.findViewById<ProgressBar>(R.id.queueProgress)
            if (t.state == DownloadStore.State.DOWNLOADING) {
                bar.visibility = View.VISIBLE
                bar.isIndeterminate = t.percent <= 0
                if (t.percent > 0) bar.progress = t.percent
            } else {
                bar.visibility = View.GONE
            }

            val action = view.findViewById<ImageButton>(R.id.queueAction)
            when {
                t.isActive() -> {
                    action.visibility = View.VISIBLE
                    action.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                    action.contentDescription = getString(R.string.cancel_item, t.title)
                    action.setOnClickListener { DownloadService.cancel(this@QueueActivity, t.id) }
                }
                t.state == DownloadStore.State.FAILED || t.state == DownloadStore.State.CANCELLED -> {
                    action.visibility = View.VISIBLE
                    action.setImageResource(android.R.drawable.ic_menu_rotate)
                    action.contentDescription = getString(R.string.retry_item, t.title)
                    action.setOnClickListener { DownloadService.retry(this@QueueActivity, t) }
                }
                else -> action.visibility = View.GONE
            }
            return view
        }
    }
}
