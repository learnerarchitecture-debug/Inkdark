package app.inkdark.reader.data

import org.junit.Assert.assertTrue
import org.junit.Test

class NotesExportTest {

    private val annotation = Annotation(
        id = "n1",
        anchor = 41,
        percent = 0.5f,
        quote = "the quick brown fox",
        note = "remember this metaphor",
        createdAt = 1_700_000_000_000,
        color = "yellow",
    )

    private val entry = DocEntry(
        uri = "content://test/1",
        name = "book.txt",
        sizeBytes = 10,
        formatGroup = "TEXT",
        formatLabel = "Text",
        formatBadge = "TXT",
        addedAt = 0,
        lastOpenedAt = 0,
        annotations = listOf(annotation),
        bookmarks = listOf(Bookmark("b1", "Halfway", 0.5f, 41, 1_700_000_000_000)),
    )

    @Test
    fun `markdown contains title quote note and bookmarks`() {
        val md = NotesExport.markdown(entry)
        assertTrue(md.startsWith("# Notes — book.txt"))
        assertTrue(md.contains("> the quick brown fox"))
        assertTrue(md.contains("remember this metaphor"))
        assertTrue(md.contains("Position 42"))
        assertTrue(md.contains("## Bookmarks"))
        assertTrue(md.contains("Halfway"))
    }

    @Test
    fun `markdown for empty file says so`() {
        val md = NotesExport.markdownFor("empty.txt", emptyList())
        assertTrue(md.contains("No notes or highlights"))
    }

    @Test
    fun `markdownAll groups files and handles empty libraries`() {
        val all = NotesExport.markdownAll(listOf(entry))
        assertTrue(all.startsWith("# InkDark notes export"))
        assertTrue(all.contains("# Notes — book.txt"))
        val empty = NotesExport.markdownAll(emptyList())
        assertTrue(empty.contains("No notes or highlights saved yet"))
    }

    @Test
    fun `noteAsText combines quote and note`() {
        val text = NotesExport.noteAsText("book.txt", annotation)
        assertTrue(text.contains("the quick brown fox"))
        assertTrue(text.contains("remember this metaphor"))
        assertTrue(text.contains("book.txt"))
    }

}
