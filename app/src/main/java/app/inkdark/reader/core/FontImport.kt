package app.inkdark.reader.core

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import app.inkdark.reader.engines.docs.ExtractionException
import java.io.File

/**
 * User-imported reading fonts. A TTF/OTF picked through the system file picker is copied into
 * InkDark's private files directory (never shared storage) and loaded from there. The import is
 * explicit, size-capped and validated with Android's Typeface loader before it is kept.
 */
object FontImport {

    const val MAX_FONT_BYTES = 32L * 1024 * 1024

    data class ImportedFont(val path: String, val name: String)

    fun fontsDir(context: Context): File =
        File(context.applicationContext.filesDir, "fonts").apply { mkdirs() }

    fun list(context: Context): List<File> {
        val dir = fontsDir(context)
        return dir.listFiles()?.filter { it.isFile && it.length() in 1 until MAX_FONT_BYTES }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    fun import(context: Context, uri: Uri, displayName: String?): ImportedFont {
        val safeBase = (displayName ?: "font").substringAfterLast('/').substringAfterLast('\\')
            .filter { it.isLetterOrDigit() || it in ".-_ " }
            .ifBlank { "font" }
        val lower = safeBase.lowercase()
        val ext = if (lower.endsWith(".ttf") || lower.endsWith(".otf")) lower.substringAfterLast('.') else "ttf"
        val name = "custom-${System.currentTimeMillis()}.${ext}"
        val target = File(fontsDir(context), name)
        val temp = File(fontsDir(context), "$name.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_FONT_BYTES) {
                            throw ExtractionException("That font is larger than 32 MB, too large for InkDark to import.")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw ExtractionException("The font file couldn't be read.")
            val typeface = runCatching { Typeface.createFromFile(temp) }.getOrNull()
                ?: throw ExtractionException("That file isn't a font InkDark can load. Use a regular TTF or OTF font.")
            if (!temp.renameTo(target)) {
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) throw ExtractionException("The font couldn't be saved to InkDark's private folder.")
            }
            return ImportedFont(target.absolutePath, safeBase)
        } catch (e: ExtractionException) {
            throw e
        } catch (_: SecurityException) {
            throw ExtractionException("InkDark couldn't read that font. Pick it again with the system picker.")
        } catch (_: Exception) {
            throw ExtractionException("That font couldn't be imported. Use a regular TTF or OTF font.")
        } finally {
            runCatching { if (temp.exists()) temp.delete() }
        }
    }

    fun delete(context: Context, path: String): Boolean {
        val dir = fontsDir(context).absolutePath
        val file = File(path)
        return file.absolutePath.startsWith(dir) && file.isFile && runCatching { file.delete() }.getOrDefault(false)
    }
}