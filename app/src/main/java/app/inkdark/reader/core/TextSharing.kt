package app.inkdark.reader.core

import android.app.Activity
import android.content.Context
import android.content.Intent

/**
 * Hands plain text to whichever app the user picks through Android's system share sheet.
 * Nothing leaves the device unless the user chooses a destination; no permission is needed.
 */
object TextSharing {

    fun shareText(context: Context, text: String, subject: String? = null): Boolean {
        if (text.isBlank()) return false
        return runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                if (!subject.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            }
            val chooser = Intent.createChooser(send, subject?.takeIf { it.isNotBlank() } ?: "Share text")
            if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
