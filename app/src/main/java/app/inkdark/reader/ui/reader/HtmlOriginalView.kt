package app.inkdark.reader.ui.reader

import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.ui.theme.PagePalette
import java.io.ByteArrayInputStream
import java.util.Locale

private fun cssColor(argb: Int): String = String.format(Locale.US, "#%06X", 0xFFFFFF and argb)

private fun fontStack(font: ReaderFont): String = when (font) {
    ReaderFont.SANS -> "-apple-system, Roboto, 'Segoe UI', sans-serif"
    ReaderFont.SERIF -> "Georgia, 'Noto Serif', 'Times New Roman', serif"
    ReaderFont.MONO -> "ui-monospace, Menlo, Consolas, monospace"
}

/**
 * Builds a fully offline document: a strict CSP (no scripts, no network, inline styles only),
 * a viewport meta and injected theme CSS matching the reader palette, plus rules that hide
 * images, media and embedded frames.
 */
fun buildStyledHtml(source: String, prefs: ReaderPrefs, page: PagePalette): String {
    val bg = cssColor(page.bg.toArgb())
    val fg = cssColor(page.fg.toArgb())
    val muted = cssColor(page.muted.toArgb())
    val surface = cssColor(page.surface.toArgb())
    val divider = cssColor(page.divider.toArgb())
    val accent = cssColor(page.accent.toArgb())
    val size = prefs.fontSize
    val lineHeight = prefs.lineHeight
    val css = """
        html,body{margin:0;padding:0;background:$bg;color:$fg;}
        body{font-family:${fontStack(prefs.font)};font-size:${size}px;line-height:$lineHeight;padding:14px 16px 110px 16px;word-wrap:break-word;overflow-wrap:anywhere;-webkit-text-size-adjust:100%;}
        a{color:$accent;}
        h1,h2,h3,h4,h5,h6{color:$fg;line-height:1.25;margin:1.1em 0 0.45em;}
        h1{font-size:${size * 1.6f}px;} h2{font-size:${size * 1.4f}px;} h3{font-size:${size * 1.22f}px;}
        p{margin:0.65em 0;}
        pre,code{font-family:ui-monospace,Menlo,Consolas,monospace;background:$surface;color:$fg;}
        pre{padding:10px 12px;border-radius:10px;overflow-x:auto;white-space:pre;font-size:${(size - 2f).coerceAtLeast(10f)}px;line-height:1.5;}
        code{padding:1px 4px;border-radius:4px;font-size:0.92em;}
        pre code{padding:0;background:transparent;}
        blockquote{margin:10px 0;padding:4px 12px;border-left:3px solid $accent;color:$muted;}
        table{border-collapse:collapse;width:100%;display:block;overflow-x:auto;}
        th,td{border:1px solid $divider;padding:6px 9px;text-align:left;vertical-align:top;}
        th{background:$surface;}
        hr{border:none;border-top:1px solid $divider;margin:16px 0;}
        img,video,audio,iframe,object,embed,svg,canvas,picture,source{display:none !important;}
        ::selection{background:${accent}55;}
        mark{background:${accent}44;color:inherit;}
    """.trimIndent()
    val head = "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline';\">" +
        "<style>$css</style>"
    if (source.isBlank()) return "<!DOCTYPE html><html><head>$head</head><body></body></html>"
    val idx = source.indexOf("</head>", ignoreCase = true)
    return if (idx >= 0) {
        source.substring(0, idx) + head + source.substring(idx)
    } else {
        val htmlTag = Regex("<html[^>]*>", RegexOption.IGNORE_CASE).find(source)
        if (htmlTag != null) {
            source.substring(0, htmlTag.range.last + 1) + "<head>$head</head>" + source.substring(htmlTag.range.last + 1)
        } else {
            "<!DOCTYPE html><html><head>$head</head><body>$source</body></html>"
        }
    }
}

/**
 * "Original" HTML view. The WebView is locked down completely: JavaScript off, network loads
 * blocked, images off, file/content access off, no DOM storage, all navigation intercepted,
 * and every resource request answered with an empty body. Rendered from a data string with
 * the reader theme injected, so pages never leave the device.
 */
@Suppress("DEPRECATION") // databaseEnabled / saveFormData are deprecated but still worth forcing off.
@Composable
fun HtmlOriginalView(
    html: String,
    prefs: ReaderPrefs,
    page: PagePalette,
    modifier: Modifier = Modifier,
) {
    // Key on the whole palette (a data class), not just page.id: a custom theme always reports
    // id "custom", so editing its Background/Text/Accent colours must still rebuild the CSS.
    val styled = remember(html, prefs.fontSize, prefs.lineHeight, prefs.font, page) {
        buildStyledHtml(html, prefs, page)
    }
    val loadKey = remember(styled) { styled.length * 31 + styled.hashCode() }
    var webRef by remember { mutableStateOf<WebView?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(page.bg.toArgb())
                settings.apply {
                    javaScriptEnabled = false
                    javaScriptCanOpenWindowsAutomatically = false
                    blockNetworkLoads = true
                    blockNetworkImage = true
                    loadsImagesAutomatically = false
                    allowFileAccess = false
                    allowContentAccess = false
                    domStorageEnabled = false
                    databaseEnabled = false
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    mediaPlaybackRequiresUserGesture = true
                    setGeolocationEnabled(false)
                    saveFormData = false
                }
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true

                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        // Nothing is ever fetched: the main document is loaded from a data string.
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            200,
                            "Blocked offline",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0)),
                        )
                    }
                }
                tag = loadKey
                loadDataWithBaseURL(null, styled, "text/html", "utf-8", null)
                webRef = this
            }
        },
        update = { web ->
            web.setBackgroundColor(page.bg.toArgb())
            if (web.tag != loadKey) {
                web.tag = loadKey
                web.loadDataWithBaseURL(null, styled, "text/html", "utf-8", null)
            }
        },
    )

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                val web = webRef
                if (web != null) {
                    web.stopLoading()
                    web.loadUrl("about:blank")
                    web.removeAllViews()
                    web.destroy()
                }
            }
            webRef = null
        }
    }
}
