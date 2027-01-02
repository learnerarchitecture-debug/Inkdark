package app.inkdark.reader.automation

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.data.BackupCodec
import app.inkdark.reader.data.DocEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One-tap / weekly local backup into a user-picked SAF folder. The folder is remembered as a
 * persistable tree URI; nothing leaves the device and no storage permission is requested.
 */
object AutoBackup {

    fun backupFileName(now: Long = System.currentTimeMillis()): String =
        "inkdark-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now)) + ".json"

    /** Writes a backup JSON into the chosen SAF tree folder. Returns the file name or null. */
    fun exportToFolder(
        context: Context,
        treeUri: String,
        settings: AppSettings,
        entries: List<DocEntry>,
    ): String? {
        if (treeUri.isBlank()) return null
        return runCatching {
            val tree = Uri.parse(treeUri)
            val treeDocId = DocumentsContract.getTreeDocumentId(tree)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeDocId)
            val name = backupFileName()
            val doc = DocumentsContract.createDocument(
                context.contentResolver, parent, "application/json", name,
            ) ?: error("Could not create the backup file")
            val json = BackupCodec.export(settings, entries)
            context.contentResolver.openOutputStream(doc)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                ?: error("Could not open the backup file")
            name
        }.getOrNull()
    }
}
