package app.inkdark.reader.core

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream

data class DocMeta(val name: String, val size: Long, val mime: String?)

object DocumentLoader {

    fun queryMeta(context: Context, uri: Uri): DocMeta {
        // Raw file paths come from the local storage scanner, which only runs after read-only
        // storage access is granted. Content URIs come from SAF pickers and other apps.
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            val name = file?.name?.takeIf { it.isNotBlank() } ?: "Untitled"
            val mime = name.substringAfterLast('.', "").takeIf { it.isNotBlank() }?.let {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase())
            }
            return DocMeta(name, if (file?.exists() == true) file.length() else -1L, mime)
        }
        var name: String? = null
        var size = -1L
        runCatching {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        }
        if (name.isNullOrBlank()) {
            // Some document providers expose DocumentsContract columns but not OpenableColumns.
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_SIZE,
                    ),
                    null, null, null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                        if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                        if (size < 0 && sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                    }
                }
            }
        }
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val fallback = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
            ?: "Untitled"
        return DocMeta(name?.takeIf { it.isNotBlank() } ?: fallback, size, mime)
    }

    class Bytes(val data: ByteArray, val truncated: Boolean)

    fun readCapped(context: Context, uri: Uri, cap: Int = TextDecode.MAX_BYTES): Bytes {
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) } ?: throw FileNotFoundException("File path is missing")
            if (!file.exists()) throw FileNotFoundException("The file could not be found")
            if (!file.canRead()) throw SecurityException("Storage access is needed to read this file")
            FileInputStream(file).use { return readCapped(it, cap) }
        }
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open this file")
        input.use { return readCapped(it, cap) }
    }

    fun readCapped(input: InputStream, cap: Int): Bytes {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        var truncated = false
        while (true) {
            val r = input.read(chunk)
            if (r < 0) break
            val remaining = cap - total
            if (remaining <= 0) {
                truncated = true
                break
            }
            val toWrite = minOf(r, remaining)
            out.write(chunk, 0, toWrite)
            total += toWrite
            if (toWrite < r) {
                truncated = true
                break
            }
        }
        return Bytes(out.toByteArray(), truncated)
    }
}
