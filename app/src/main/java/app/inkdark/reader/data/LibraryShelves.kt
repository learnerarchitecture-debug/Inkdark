package app.inkdark.reader.data

/** Smart shelves computed from a library entry; no storage, just pure predicates. */
enum class SmartShelf(val label: String) {
    ALL("All"),
    STARRED("Starred"),
    IN_PROGRESS("In progress"),
    FINISHED("Finished"),
    NOT_STARTED("Unread"),
    WITH_NOTES("With notes"),
    WITH_BOOKMARKS("Bookmarked"),
}

object LibraryShelves {

    fun matches(entry: DocEntry, shelf: SmartShelf): Boolean = when (shelf) {
        SmartShelf.ALL -> true
        SmartShelf.STARRED -> entry.favorite
        SmartShelf.IN_PROGRESS -> entry.progressPercent > 0.001f && entry.progressPercent < 0.999f
        SmartShelf.FINISHED -> entry.progressPercent >= 0.999f
        SmartShelf.NOT_STARTED -> entry.progressPercent <= 0.001f
        SmartShelf.WITH_NOTES -> entry.annotations.isNotEmpty()
        SmartShelf.WITH_BOOKMARKS -> entry.bookmarks.isNotEmpty()
    }

    fun count(entries: List<DocEntry>, shelf: SmartShelf): Int = entries.count { matches(it, shelf) }

    /** Every distinct tag in the library, trimmed, sorted case-insensitively. */
    fun allTags(entries: List<DocEntry>): List<String> =
        entries.flatMap { it.tags }.map { normalizeTag(it) }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    fun allCollections(entries: List<DocEntry>): List<String> =
        entries.flatMap { it.collections }.map { normalizeTag(it) }.filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    /** Tags/collection names are trimmed, whitespace-collapsed and capped so JSON stays small. */
    fun normalizeTag(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(24)

    fun hasTag(entry: DocEntry, tag: String): Boolean =
        entry.tags.any { normalizeTag(it).equals(tag, ignoreCase = true) }

    fun hasCollection(entry: DocEntry, collection: String): Boolean =
        entry.collections.any { normalizeTag(it).equals(collection, ignoreCase = true) }

    /** Toggles a tag/collection on an entry (case-insensitive membership, order preserved). */
    fun toggleTag(entry: DocEntry, tag: String): List<String> {
        val clean = normalizeTag(tag)
        if (clean.isEmpty()) return entry.tags
        return if (hasTag(entry, clean)) {
            entry.tags.filterNot { normalizeTag(it).equals(clean, ignoreCase = true) }
        } else {
            (entry.tags + clean).distinctBy { it.lowercase() }.take(24)
        }
    }

    fun toggleCollection(entry: DocEntry, collection: String): List<String> {
        val clean = normalizeTag(collection)
        if (clean.isEmpty()) return entry.collections
        return if (hasCollection(entry, clean)) {
            entry.collections.filterNot { normalizeTag(it).equals(clean, ignoreCase = true) }
        } else {
            (entry.collections + clean).distinctBy { it.lowercase() }.take(24)
        }
    }
}
