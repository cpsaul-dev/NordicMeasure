package com.nordic.measure.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

/** Opens the system share sheet (WhatsApp, mail, etc.). */
object ShareHelper {

    fun shareText(context: Context, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        start(context, send)
    }

    fun shareImage(context: Context, uri: Uri, caption: String?) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            caption?.let { putExtra(Intent.EXTRA_TEXT, it) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        start(context, send)
    }

    private fun start(context: Context, send: Intent) {
        val chooser = Intent.createChooser(send, null).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }
}
