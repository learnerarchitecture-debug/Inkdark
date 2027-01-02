package app.inkdark.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryShelvesTest {

    private fun entry(
        progress: Float = 0f,
        favorite: Boolean = false,
        notes: Int = 0,
        marks: Int = 0,
        tags: List<String> = emptyList(),
        collections: List<String> = emptyList(),
    ) = DocEntry(
        uri = "content://test/$progress$favorite$notes$marks${tags.joinToString()}",
        name = "file.txt",
        sizeBytes = 10,
        formatGroup = "TEXT",
        formatLabel = "Text",
        formatBadge = "TXT",
        addedAt = 0,
        lastOpenedAt = 0,
        progressPercent = progress,
        favorite = favorite,
        annotations = List(notes) { Annotation("n$it", it, 0.5f, "", "note $it", 0) },
        bookmarks = List(marks) { Bookmark("b$it", "mark $it", 0.5f, it, 0) },
        tags = tags,
        collections = collections,
    )

    @Test
    fun `shelves match progress star notes and bookmarks`() {
        val unread = entry(progress = 0f)
        val mid = entry(progress = 0.4f)
        val done = entry(progress = 1f)
        val starred = entry(favorite = true)
        val noted = entry(notes = 2)
        val marked = entry(marks = 1)

        assertTrue(LibraryShelves.matches(unread, SmartShelf.NOT_STARTED))
        assertTrue(LibraryShelves.matches(mid, SmartShelf.IN_PROGRESS))
        assertTrue(LibraryShelves.matches(done, SmartShelf.FINISHED))
        assertFalse(LibraryShelves.matches(mid, SmartShelf.FINISHED))
        assertTrue(LibraryShelves.matches(starred, SmartShelf.STARRED))
        assertTrue(LibraryShelves.matches(noted, SmartShelf.WITH_NOTES))
        assertTrue(LibraryShelves.matches(marked, SmartShelf.WITH_BOOKMARKS))
        assertTrue(LibraryShelves.matches(unread, SmartShelf.ALL))
    }

    @Test
    fun `counts and tag collection lists aggregate across entries`() {
        val entries = listOf(
            entry(progress = 0.5f, tags = listOf("urgent", "work")),
            entry(favorite = true, tags = listOf("Urgent", "home"), collections = listOf("Inbox")),
        )
        assertEquals(1, LibraryShelves.count(entries, SmartShelf.STARRED))
        assertEquals(1, LibraryShelves.count(entries, SmartShelf.IN_PROGRESS))
        assertEquals(listOf("home", "urgent", "work"), LibraryShelves.allTags(entries))
        assertEquals(listOf("Inbox"), LibraryShelves.allCollections(entries))
    }

    @Test
    fun `normalizeTag trims collapses whitespace and caps length`() {
        assertEquals("deep work", LibraryShelves.normalizeTag("  deep   work  "))
        assertEquals("", LibraryShelves.normalizeTag("   "))
        assertEquals(24, LibraryShelves.normalizeTag("a".repeat(40)).length)
    }

    @Test
    fun `toggle tag and collection are case-insensitive and capped`() {
        val e = entry(tags = listOf("Urgent"), collections = listOf("Inbox"))
        val removed = LibraryShelves.toggleTag(e, "urgent")
        assertTrue(removed.isEmpty())
        val added = LibraryShelves.toggleTag(e, "home")
        assertEquals(listOf("Urgent", "home"), added)
        // Toggling an already-present tag (any case) removes it.
        val dup = LibraryShelves.toggleTag(e, "URGENT")
        assertTrue(dup.isEmpty())
        var cur = e
        for (i in 1..30) cur = cur.copy(tags = LibraryShelves.toggleTag(cur, "tag$i"))
        assertEquals(24, cur.tags.size)
        val col = LibraryShelves.toggleCollection(e, "inbox")
        assertTrue(col.isEmpty())
    }

    @Test
    fun `has tag and collection respect case`() {
        val e = entry(tags = listOf("work"), collections = listOf("Inbox"))
        assertTrue(LibraryShelves.hasTag(e, "WORK"))
        assertFalse(LibraryShelves.hasTag(e, "home"))
        assertTrue(LibraryShelves.hasCollection(e, "inbox"))
    }
}
