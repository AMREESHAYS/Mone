package com.example.mone

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/** ACTION_VIEW (or [action]) intent for a file under /sdcard, shared through the FileProvider. */
fun Context.fileIntent(file: File, action: String = Intent.ACTION_VIEW): Intent {
    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
    val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
    return Intent(action).apply {
        if (action == Intent.ACTION_SEND) {
            this.type = type
            putExtra(Intent.EXTRA_STREAM, uri)
        } else {
            setDataAndType(uri, type)
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/** Opens (or shares) [file] with another app, explaining when it can't. */
fun Context.openFile(file: File, action: String = Intent.ACTION_VIEW) {
    if (!file.exists()) {
        Toast.makeText(this, R.string.file_missing, Toast.LENGTH_SHORT).show()
        return
    }
    try {
        startActivity(Intent.createChooser(fileIntent(file, action), getString(if (action == Intent.ACTION_SEND) R.string.share else R.string.open_with)))
    } catch (e: Exception) {
        Toast.makeText(this, R.string.no_app_for_file, Toast.LENGTH_SHORT).show()
    }
}
