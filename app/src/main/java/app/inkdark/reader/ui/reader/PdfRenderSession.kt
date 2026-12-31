package app.inkdark.reader.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import app.inkdark.reader.engines.docs.ExtractionException
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * On-device PDF page renderer backed by Android's [PdfRenderer] (pdfium).
 *
 * The PDF bytes are written to a short-lived scratch file in the app's private cache directory,
 * opened through a seekable file descriptor and unlinked straight away (unlinked on failure too).
 * The open descriptor keeps the document readable, so no copy is left on disk after [open]
 * returns. Pages are rendered as
 * bitmaps with their real text, vector graphics, images and layout — the same engine Android's
 * system PDF viewer uses. Rendering is serialised and pages are cached in a bounded LRU cache.
 */
class PdfRenderSession private constructor(
    private val renderer: PdfRenderer,
    private val descriptor: ParcelFileDescriptor,
    val pageCount: Int,
) : Closeable {

    private val lock = Any()
    private var closed = false
    private val sizes = HashMap<Int, IntArray>()
    private val bitmaps = object : LruCache<String, Bitmap>(cacheLimitBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** Page size in PDF points (1/72 inch), in document order. */
    fun pageSize(index: Int): IntArray = synchronized(lock) {
        if (index !in 0 until pageCount) return intArrayOf(DEFAULT_WIDTH, DEFAULT_HEIGHT)
        sizes[index]?.let { return it }
        val measured = if (closed) null else runCatching {
            val page = renderer.openPage(index)
            try {
                intArrayOf(page.width.coerceAtLeast(1), page.height.coerceAtLeast(1))
            } finally {
                runCatching { page.close() }
            }
        }.getOrNull()
        val size = measured ?: intArrayOf(DEFAULT_WIDTH, DEFAULT_HEIGHT)
        sizes[index] = size
        size
    }

    /**
     * Renders [index] to an ARGB bitmap whose width is [targetWidthPx] (adjusted down for very large
     * pages) and whose height preserves the page aspect ratio. Returns null when the session is
     * closed or the page can't be rendered.
     */
    fun renderPage(index: Int, targetWidthPx: Int): Bitmap? = synchronized(lock) {
        if (closed || index !in 0 until pageCount) return null
        val width = targetWidthPx.coerceIn(48, 3200)
        val key = "$index:$width"
        bitmaps.get(key)?.let { return it }
        val size = pageSize(index)
        val pageWidth = size[0].toFloat().coerceAtLeast(1f)
        val pageHeight = size[1].toFloat().coerceAtLeast(1f)
        var outW = width
        var outH = (width * pageHeight / pageWidth).roundToInt().coerceAtLeast(1)
        val maxPixels = 16_000_000L
        if (outW.toLong() * outH > maxPixels) {
            val scale = sqrt(maxPixels.toDouble() / (outW.toDouble() * outH)).toFloat()
            outW = (outW * scale).roundToInt().coerceAtLeast(1)
            outH = (outH * scale).roundToInt().coerceAtLeast(1)
        }
        val rendered = runCatching {
            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            val page = renderer.openPage(index)
            try {
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            } finally {
                runCatching { page.close() }
            }
            bitmap
        }.getOrNull()
        if (rendered != null) bitmaps.put(key, rendered)
        rendered
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            bitmaps.evictAll()
            runCatching { renderer.close() }
            runCatching { descriptor.close() }
        }
    }

    companion object {
        private const val DEFAULT_WIDTH = 595
        private const val DEFAULT_HEIGHT = 842

        private fun cacheLimitBytes(): Int {
            val max = Runtime.getRuntime().maxMemory()
            return (max / 8).coerceIn(8L * 1024 * 1024, 48L * 1024 * 1024).toInt()
        }

        /**
         * Opens [bytes] for page rendering. Throws [ExtractionException] with a plain-language
         * message on encrypted, damaged or empty files.
         */
        fun open(context: Context, bytes: ByteArray): PdfRenderSession {
            if (bytes.isEmpty()) throw ExtractionException("This PDF is empty.")
            val file = try {
                File.createTempFile("inkdark-pdf-", ".pdf", context.cacheDir)
            } catch (_: IOException) {
                throw ExtractionException("There isn't enough working space to render this PDF right now.")
            }
            var openPfd: ParcelFileDescriptor? = null
            var openRenderer: PdfRenderer? = null
            try {
                val descriptor = try {
                    file.writeBytes(bytes)
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                } catch (_: Exception) {
                    throw ExtractionException("There isn't enough working space to render this PDF right now.")
                }
                openPfd = descriptor
                // On Android/Linux an open descriptor keeps the unlinked data readable, so nothing
                // is left behind in the cache even if the process dies later.
                runCatching { file.delete() }
                val created = try {
                    PdfRenderer(descriptor)
                } catch (_: SecurityException) {
                    throw ExtractionException("This PDF is password-protected or encrypted, so InkDark can't render it on-device.")
                } catch (_: Exception) {
                    throw ExtractionException("InkDark couldn't render this PDF — it may be damaged or use features this device's PDF engine doesn't support.")
                }
                openRenderer = created
                val count = try { created.pageCount } catch (_: Exception) { 0 }
                if (count <= 0) throw ExtractionException("This PDF has no pages InkDark could render.")
                val session = PdfRenderSession(created, descriptor, count)
                openRenderer = null
                openPfd = null
                return session
            } finally {
                runCatching { openRenderer?.close() }
                runCatching { openPfd?.close() }
                if (file.exists()) runCatching { file.delete() }
            }
        }
    }
}
