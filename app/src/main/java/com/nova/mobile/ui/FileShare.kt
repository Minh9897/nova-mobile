package com.nova.mobile.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nova.mobile.MainActivity

internal fun shareFile(context: Context, file: Result<Uri>, title: String, onError: (String) -> Unit) {
    file.mapCatching { uri ->
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(title, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // NOVA's own octet-stream receiver expects a recipe, not a LUT.
        val chooser = Intent.createChooser(send, title).apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(context, MainActivity::class.java)))
        }
        context.startActivity(chooser)
    }.onFailure { onError("Cannot share: ${it.message}") }
}
