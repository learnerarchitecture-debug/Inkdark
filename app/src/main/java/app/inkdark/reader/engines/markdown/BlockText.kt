package app.inkdark.reader.engines.markdown

/** Plain-text projection of one block, aligned 1:1 with the rendered block list (search + TTS). */
fun blockPlainText(b: MdBlock): String = when (b) {
    is MdBlock.Heading -> stripInlineMarkdown(b.text)
    is MdBlock.Paragraph -> stripInlineMarkdown(b.text)
    is MdBlock.CodeBlock -> b.code
    is MdBlock.ListBlock -> b.items.joinToString("\n") { stripInlineMarkdown(it) }
    is MdBlock.TaskList -> b.items.joinToString("\n") { (done, text) -> (if (done) "[x] " else "[ ] ") + stripInlineMarkdown(text) }
    is MdBlock.Quote -> stripInlineMarkdown(b.text)
    is MdBlock.Table -> (listOf(b.headers) + b.rows).joinToString("\n") { row -> row.joinToString(" | ") { stripInlineMarkdown(it) } }
    MdBlock.Rule -> ""
}

fun blocksSearchTexts(blocks: List<MdBlock>): List<String> = blocks.map { blockPlainText(it) }
