package app.inkdark.reader.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns a file's notes/highlights (and bookmarks) into portable Markdown or JSON. Pure string
 * building plus org.json for the JSON variant; everything stays on-device until the user picks a
 * destination through SAF or the share sheet.
 */
object NotesExport {

    private val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    private fun formatDate(millis: Long): String = synchronized(DATE_FORMAT) {
        DATE_FORMAT.format(Date(millis))
    }

    fun markdown(entry: DocEntry): String =
        markdownFor(entry.name, entry.annotations, entry.bookmarks)

    /** Markdown for one file's notes/highlights and bookmarks (reader sheet + hub exports). */
    fun markdownFor(fileName: String, annotations: List<Annotation>, bookmarks: List<Bookmark> = emptyList()): String =
        buildString {
            appendLine("# Notes — $fileName")
            appendLine()
            if (annotations.isEmpty()) {
                appendLine("_No notes or highlights in this file._")
            } else {
                for (annotation in annotations.sortedBy { it.anchor }) {
                if (annotation.quote.isNotBlank()) {
                    appendLine("> ${annotation.quote.replace("\n", " ")}")
                    appendLine()
                }
                if (annotation.note.isNotBlank()) {
                    appendLine(annotation.note)
                    appendLine()
                }
                appendLine(
                    "_Position ${annotation.anchor + 1} · ${(annotation.percent * 100).toInt()}% · ${annotation.color} · ${formatDate(annotation.createdAt)}_",
                )
                appendLine()
            }
        }
        if (bookmarks.isNotEmpty()) {
            appendLine("## Bookmarks")
            appendLine()
            for (bookmark in bookmarks.sortedBy { it.anchor }) {
                appendLine("- ${bookmark.label} · position ${bookmark.anchor + 1} · ${(bookmark.percent * 100).toInt()}% · ${formatDate(bookmark.createdAt)}")
            }
            appendLine()
        }
    }.trimEnd() + "\n"

    fun markdownAll(entries: List<DocEntry>): String = buildString {
        appendLine("# InkDark notes export")
        appendLine()
        appendLine("Exported ${formatDate(System.currentTimeMillis())} · ${entries.size} ${if (entries.size == 1) "file" else "files"}")
        appendLine()
        val withNotes = entries.filter { it.annotations.isNotEmpty() || it.bookmarks.isNotEmpty() }
        if (withNotes.isEmpty()) {
            appendLine("_No notes or highlights saved yet._")
        } else {
            for (entry in withNotes) {
                appendLine(markdown(entry))
                appendLine()
                appendLine("---")
                appendLine()
            }
        }
    }.trimEnd() + "\n"

    fun json(entries: List<DocEntry>): String = JSONObject().apply {
        put("app", "InkDark")
        put("kind", "notes")
        put("exportedAt", System.currentTimeMillis())
        put(
            "files",
            JSONArray().apply {
                entries.forEach { entry ->
                    if (entry.annotations.isEmpty() && entry.bookmarks.isEmpty()) return@forEach
                    put(
                        JSONObject().apply {
                            put("name", entry.name)
                            put("uri", entry.uri)
                            put(
                                "annotations",
                                JSONArray().apply { entry.annotations.forEach { put(annotationToJson(it)) } },
                            )
                            put(
                                "bookmarks",
                                JSONArray().apply { entry.bookmarks.forEach { put(bookmarkToJson(it)) } },
                            )
                        },
                    )
                }
            },
        )
    }.toString(2)

    /** One shareable plain-text block for a single note (quote + note + position). */
    fun noteAsText(entryName: String, annotation: Annotation): String = buildString {
        if (annotation.quote.isNotBlank()) appendLine(annotation.quote)
        if (annotation.note.isNotBlank()) {
            if (annotation.quote.isNotBlank()) appendLine()
            append(annotation.note)
        }
        appendLine()
        appendLine("— $entryName · position ${annotation.anchor + 1}")
    }.trimEnd() + "\n"
}
