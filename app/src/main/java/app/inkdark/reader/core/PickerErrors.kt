package app.inkdark.reader.core

import android.content.ActivityNotFoundException

/**
 * Turns a failed system-picker launch into a message the user can act on.
 *
 * The old "No system file picker is available on this device" text was shown for ANY launch
 * failure, which hid the real cause (a transient state error looked like a missing picker).
 * A genuine ActivityNotFoundException now gets setup guidance; anything else reports its actual
 * exception class and message so it can be diagnosed instead of guessed at.
 */
object PickerErrors {

    fun describe(e: Throwable): String = when (e) {
        is ActivityNotFoundException ->
            "No file picker app was found on this device. Check Settings > Apps for a Files or " +
                "Documents app (it may be disabled), or open files by sharing them to InkDark " +
                "from another app."
        else ->
            "The file picker couldn't be opened (${e::class.java.simpleName}: " +
                "${e.message ?: "no details"}). Try again, or re-open InkDark."
    }
}