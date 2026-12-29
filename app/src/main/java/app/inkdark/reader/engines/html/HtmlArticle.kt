package app.inkdark.reader.engines.html

import app.inkdark.reader.engines.markdown.MdBlock
import app.inkdark.reader.engines.markdown.blocksToPlainText
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

data class HtmlArticle(
    val title: String?,
    val blocks: List<MdBlock>,
    val plainText: String,
    val wordCount: Int,
)

/**
 * Offline "reader mode" for HTML: Jsoup parses the document and extracts the main article
 * into the same block model Markdown uses. No scripts, no network, no images fetched.
 */
object HtmlExtractor {

    private val BLOCK_TAGS = setOf(
        "h1", "h2", "h3", "h4", "h5", "h6", "p", "pre", "blockquote", "ul", "ol", "table", "hr",
        "div", "section", "article", "main", "header", "footer", "aside", "figure", "figcaption",
        "form", "fieldset", "details", "summary", "dl", "address", "center", "nav",
    )

    private const val STRIP_SELECTOR =
        "script, style, noscript, iframe, svg, canvas, template, button, select, input, textarea, " +
            "dialog, menu, link, meta, object, embed, nav, footer, aside, form"

    fun extract(html: String): HtmlArticle {
        val doc = Jsoup.parse(html)
        val title = doc.title().trim().ifEmpty {
            doc.selectFirst("h1")?.text()?.trim().orEmpty()
        }.takeIf { it.isNotEmpty() }

        val root = doc.selectFirst("article")
            ?: doc.selectFirst("main")
            ?: doc.selectFirst("[role=main]")
            ?: doc.body()

        root.select(STRIP_SELECTOR).remove()
        if (root.normalName() == "body") root.select("header").remove()

        val blocks = ArrayList<MdBlock>()
        walk(root, blocks)
        val cleaned = cleanup(blocks)
        val plain = blocksToPlainText(cleaned)
        val words = if (plain.isBlank()) 0 else plain.split(Regex("\\s+")).count { it.isNotBlank() }
        return HtmlArticle(title, cleaned, plain, words)
    }

    private fun walk(el: Element, out: MutableList<MdBlock>) {
        when (val tag = el.normalName()) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val t = el.text().trim()
                if (t.isNotEmpty()) out.add(MdBlock.Heading(tag[1] - '0', t))
            }
            "p" -> {
                val t = el.text().trim()
                if (t.isNotEmpty()) out.add(MdBlock.Paragraph(t))
            }
            "pre" -> {
                val code = el.wholeText().trim('\n')
                if (code.isNotBlank()) out.add(MdBlock.CodeBlock(null, code.trimEnd()))
            }
            "blockquote" -> {
                val t = el.text().trim()
                if (t.isNotEmpty()) out.add(MdBlock.Quote(t))
            }
            "ul", "ol" -> {
                val items = el.children().filter { it.normalName() == "li" }
                    .map { it.text().trim() }.filter { it.isNotEmpty() }
                if (items.isNotEmpty()) {
                    out.add(MdBlock.ListBlock(items, ordered = tag == "ol", start = el.attr("start").toIntOrNull() ?: 1))
                }
            }
            "table" -> parseTable(el)?.let { out.add(it) }
            "hr" -> out.add(MdBlock.Rule)
            "dl" -> {
                for (c in el.children()) {
                    when (c.normalName()) {
                        "dt" -> {
                            val t = c.text().trim()
                            if (t.isNotEmpty()) out.add(MdBlock.Paragraph("▸ $t"))
                        }
                        "dd" -> {
                            val t = c.text().trim()
                            if (t.isNotEmpty()) out.add(MdBlock.Paragraph(t))
                        }
                        else -> walk(c, out)
                    }
                }
            }
            else -> {
                val kids = el.children()
                if (kids.any { it.normalName() in BLOCK_TAGS }) {
                    for (c in kids) walk(c, out)
                } else {
                    val t = el.text().trim()
                    if (t.isNotEmpty()) out.add(MdBlock.Paragraph(t))
                }
            }
        }
    }

    private fun parseTable(el: Element): MdBlock? {
        val rows = el.select("tr").map { tr ->
            tr.children().filter { it.normalName() == "th" || it.normalName() == "td" }.map { it.text().trim() }
        }.filter { r -> r.any { it.isNotEmpty() } }
        if (rows.isEmpty()) return null
        if (rows.size == 1) return MdBlock.Paragraph(rows[0].filter { it.isNotEmpty() }.joinToString(" · "))
        val headers = rows.first()
        val body = rows.drop(1).map { r -> List(headers.size) { i -> r.getOrElse(i) { "" } } }
        return MdBlock.Table(headers, body)
    }

    private fun cleanup(blocks: List<MdBlock>): List<MdBlock> {
        val out = ArrayList<MdBlock>(blocks.size)
        var lastKey: String? = null
        for (b in blocks) {
            val key = when (b) {
                is MdBlock.Paragraph -> "p:" + b.text
                is MdBlock.Heading -> "h:${b.level}:${b.text}"
                is MdBlock.Quote -> "q:" + b.text
                is MdBlock.CodeBlock -> "c:" + b.code
                else -> null
            }
            if (key != null && key == lastKey) continue
            out.add(b)
            lastKey = key
        }
        return out
    }
}
