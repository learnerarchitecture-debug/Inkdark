package app.inkdark.reader.core

import android.content.Context
import android.net.Uri
import app.inkdark.reader.engines.docs.ExtractionException
import java.io.IOException

/**
 * Writes edited text back through the system document provider. InkDark never asks for storage
 * permissions: a write only succeeds when the user picked the destination through SAF and the
 * provider grants write access. The original file is truncated only after the new content is
 * fully handed to the provider, and any failure is reported as a plain-language message.
 */
object DocumentSaver {

    const val MAX_SAVE_CHARS = 2_500_000

    data class SaveResult(val uri: String, val bytes: Int)

    /**
     * Best-effort writability probe. Opens in APPEND mode so it never truncates or rewrites an
     * existing file (the old "rwt" probe would have emptied the document on close). Returns false
     * when the provider refuses write access. Only meaningful for a file that already exists —
     * append mode creates a missing file rather than reporting it unwritable.
     */
    fun canWrite(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri, "a")?.use { true } == true
    }.getOrDefault(false)

    fun writeText(context: Context, uri: Uri, text: String): SaveResult {
        if (text.length > MAX_SAVE_CHARS) {
            throw ExtractionException("This document is larger than the ${MAX_SAVE_CHARS / 1_000_000}M character save limit.")
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        try {
            context.contentResolver.openOutputStream(uri, "rwt")?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: throw ExtractionException("The document provider did not open a write stream.")
            return SaveResult(uri.toString(), bytes.size)
        } catch (e: ExtractionException) {
            throw e
        } catch (e: SecurityException) {
            throw ExtractionException("InkDark doesn't have write permission for this file. Use Save as to choose a new destination.")
        } catch (e: IOException) {
            throw ExtractionException("The file couldn't be written — it may be full, read-only or unavailable.")
        } catch (e: IllegalArgumentException) {
            throw ExtractionException("The document provider refused this write mode. Use Save as instead.")
        }
    }

    /** Writes raw bytes (archive entries, images, CSV exports) through the picked SAF destination. */
    fun writeBytes(context: Context, uri: android.net.Uri, bytes: ByteArray): SaveResult {
        try {
            context.contentResolver.openOutputStream(uri, "rwt")?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: throw ExtractionException("The document provider did not open a write stream.")
            return SaveResult(uri.toString(), bytes.size)
        } catch (e: ExtractionException) {
            throw e
        } catch (e: SecurityException) {
            throw ExtractionException("InkDark doesn't have write permission for this file. Use Save as to choose a new destination.")
        } catch (e: IOException) {
            throw ExtractionException("The file couldn't be written — it may be full, read-only or unavailable.")
        } catch (e: IllegalArgumentException) {
            throw ExtractionException("The document provider refused this write mode. Use Save as instead.")
        }
    }

    fun suggestName(original: String): String {
        val clean = original.substringAfterLast('/').substringAfterLast('\\').ifBlank { "Untitled" }
        return if (clean.contains('.')) clean else "$clean.txt"
    }

    fun mimeFor(format: DocFormat): String = when (format.group) {
        FormatGroup.MARKDOWN -> "text/markdown"
        FormatGroup.HTML -> "text/html"
        FormatGroup.JSON -> "application/json"
        FormatGroup.XML -> "application/xml"
        FormatGroup.CSV -> "text/csv"
        else -> "text/plain"
    }
}