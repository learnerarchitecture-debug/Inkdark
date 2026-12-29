package app.inkdark.reader.core

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.InputStream

data class DocMeta(val name: String, val size: Long, val mime: String?)

object DocumentLoader {

    fun queryMeta(context: Context, uri: Uri): DocMeta {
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
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Untitled"
        return DocMeta(name ?: fallback, size, mime)
    }

    class Bytes(val data: ByteArray, val truncated: Boolean)

    fun readCapped(context: Context, uri: Uri, cap: Int = TextDecode.MAX_BYTES): Bytes {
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
