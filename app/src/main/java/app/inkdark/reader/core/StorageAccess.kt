package app.inkdark.reader.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

/** A supported text document discovered by a local storage scan. */
data class ScannedFile(
    val uri: String,
    val name: String,
    val location: String,
    val size: Long,
    val lastModified: Long,
)

/** Result of scanning device storage or a user-chosen folder. */
data class StorageScanResult(
    val files: List<ScannedFile>,
    val truncated: Boolean,
    val sourceLabel: String,
)

/**
 * Read-only local storage access.
 *
 * Android 8-10 (API 26-29) uses READ_EXTERNAL_STORAGE plus legacy external storage; Android
 * 11+ (API 30+) uses the "All files access" special permission (MANAGE_EXTERNAL_STORAGE)
 * requested through system settings. Users can always skip both and use the Storage Access
 * Framework folder picker or system file picker instead. Nothing here writes to user storage
 * or touches the network.
 */
object StorageAccess {

    private const val PREFS = "inkdark_storage"
    private const val KEY_TREE_URI = "tree_uri"

    private const val MAX_SCANNED_FILES = 1200
    private const val MAX_VISITED = 80_000
    private const val MAX_DEPTH = 12

    /** Directories skipped while scanning to keep it fast and avoid app/media bulk. */
    private val SKIPPED_DIRS = setOf(
        "android", "dcim", "pictures", "movies", "music", "podcasts", "ringtones",
        "alarms", "notifications", "recordings", ".thumbnails",
    )

    /** True when this Android version asks for the runtime READ_EXTERNAL_STORAGE permission. */
    fun needsLegacyRuntimePermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    /** True when raw shared-storage reads are currently permitted. */
    fun hasRawAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Opens the system "All files access" screen for InkDark on Android 11+. Falls back to the
     * full list screen and finally to app details if an OEM lacks the per-app screen.
     */
    fun allFilesSettingsIntents(context: Context): List<Intent> {
        val packageUri = Uri.parse("package:${context.packageName}")
        val perApp = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)
        val allApps = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        val details = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )
        return listOf(perApp, allApps, details)
    }

    /** Persist a read-only grant for a folder chosen through ACTION_OPEN_DOCUMENT_TREE. */
    fun takeTreePermission(context: Context, treeUri: Uri): Boolean {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(treeUri, read) }
            .onSuccess { return true }
        return runCatching {
            val both = read or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, both)
            // InkDark never needs write access; drop it again if the provider granted it.
            runCatching { context.contentResolver.releasePersistableUriPermission(treeUri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            true
        }.getOrDefault(false)
    }

    fun saveTreeUri(context: Context, treeUri: Uri) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TREE_URI, treeUri.toString())
            .apply()
    }

    fun clearTreeUri(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_TREE_URI)
            .apply()
    }

    /** Last folder grant that is still held by the system, if any. */
    fun persistedTreeUri(context: Context): Uri? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TREE_URI, null)
            ?: return null
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: run {
            clearTreeUri(context)
            return null
        }
        val held = runCatching {
            context.contentResolver.persistedUriPermissions.any {
                it.uri == uri && it.isReadPermission
            }
        }.getOrDefault(false)
        if (!held) {
            clearTreeUri(context)
            return null
        }
        return uri
    }

    // ---------------------------------------------------------------------------------------
    // Scanning
    // ---------------------------------------------------------------------------------------

    /** Scan shared device storage for supported text files. Call from a background thread. */
    fun scanRawStorage(context: Context): StorageScanResult {
        val roots = rawRoots(context)
        val files = ArrayList<ScannedFile>()
        var truncated = false
        var visited = 0
        val primary = runCatching { Environment.getExternalStorageDirectory().canonicalFile }.getOrNull()

        for (root in roots) {
            if (files.size >= MAX_SCANNED_FILES || visited >= MAX_VISITED) {
                truncated = true
                break
            }
            val canonicalRoot = runCatching { root.canonicalFile }.getOrNull() ?: continue
            val rootPrefix = if (canonicalRoot == primary) "" else canonicalRoot.name + "/"
            val stack = ArrayDeque<Pair<File, Int>>()
            stack.addLast(canonicalRoot to 0)

            while (stack.isNotEmpty() && files.size < MAX_SCANNED_FILES && visited < MAX_VISITED) {
                val (dir, depth) = stack.removeLast()
                val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                visited += children.size
                for (child in children) {
                    if (files.size >= MAX_SCANNED_FILES) {
                        truncated = true
                        break
                    }
                    val name = child.name
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) {
                        if (depth < MAX_DEPTH && name.lowercase() !in SKIPPED_DIRS) {
                            stack.addLast(child to depth + 1)
                        }
                    } else if (child.isFile && Formats.fromName(name) != null) {
                        // Avoid following symlinks outside the scanned volume.
                        val canonical = runCatching { child.canonicalPath }.getOrNull()
                        val rootPath = canonicalRoot.path
                        val insideRoot = canonical != null &&
                            (canonical == rootPath || canonical.startsWith(rootPath + File.separator))
                        if (!insideRoot) continue
                        val relative = runCatching { child.relativeTo(canonicalRoot).path }.getOrNull() ?: name
                        val location = rootPrefix + relative.replace(File.separatorChar, '/')
                        files += ScannedFile(
                            uri = Uri.fromFile(child).toString(),
                            name = name,
                            location = location,
                            size = runCatching { child.length() }.getOrDefault(-1L),
                            lastModified = runCatching { child.lastModified() }.getOrDefault(0L),
                        )
                    }
                }
            }
            if (visited >= MAX_VISITED) truncated = true
        }

        files.sortWith(
            compareByDescending<ScannedFile> { it.lastModified }
                .thenBy { it.location.lowercase() },
        )
        return StorageScanResult(files = files, truncated = truncated, sourceLabel = "Device storage")
    }

    private fun rawRoots(context: Context): List<File> {
        val roots = LinkedHashSet<File>()
        runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
            ?.takeIf { it.exists() }
            ?.let { roots.add(it) }
        // Also include removable volumes (for example an SD card root) when available.
        runCatching { context.getExternalFilesDirs(null) }.getOrNull()?.forEach { appDir ->
            val path = appDir?.absolutePath ?: return@forEach
            val cut = path.indexOf("/Android/data/")
            if (cut > 0) {
                val root = File(path.substring(0, cut))
                if (root.exists() && root.canRead()) roots.add(root)
            }
        }
        return roots.toList()
    }

    /** Recursively scan a folder tree granted through ACTION_OPEN_DOCUMENT_TREE. */
    fun scanTree(context: Context, treeUri: Uri): StorageScanResult {
        val empty = StorageScanResult(emptyList(), truncated = false, sourceLabel = "Chosen folder")
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return empty
        val resolver = context.contentResolver
        val files = ArrayList<ScannedFile>()
        var truncated = false
        var visited = 0
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val stack = ArrayDeque<Triple<String, String, Int>>()
        stack.addLast(Triple(rootDocId, "", 0))

        while (stack.isNotEmpty() && files.size < MAX_SCANNED_FILES && visited < MAX_VISITED) {
            val (docId, prefix, depth) = stack.removeLast()
            val childrenUri = runCatching {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            }.getOrNull() ?: continue
            var cursor: android.database.Cursor? = null
            try {
                cursor = resolver.query(childrenUri, projection, null, null, null) ?: continue
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    if (++visited > MAX_VISITED) {
                        truncated = true
                        break
                    }
                    if (idCol < 0 || nameCol < 0) continue
                    val id = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: continue
                    if (name.startsWith(".")) continue
                    val mime = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) cursor.getString(mimeCol) else null
                    val path = if (prefix.isEmpty()) name else "$prefix/$name"
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < MAX_DEPTH && name.lowercase() !in SKIPPED_DIRS) {
                            stack.addLast(Triple(id, path, depth + 1))
                        }
                    } else if (Formats.fromName(name) != null) {
                        if (files.size >= MAX_SCANNED_FILES) {
                            truncated = true
                            break
                        }
                        val docUri = runCatching {
                            DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                        }.getOrNull() ?: continue
                        files += ScannedFile(
                            uri = docUri.toString(),
                            name = name,
                            location = path,
                            size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else -1L,
                            lastModified = if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) cursor.getLong(modifiedCol) else 0L,
                        )
                    }
                }
            } catch (_: Exception) {
                // A provider can fail on one directory; keep scanning the rest.
            } finally {
                runCatching { cursor?.close() }
            }
        }

        files.sortWith(
            compareByDescending<ScannedFile> { it.lastModified }
                .thenBy { it.location.lowercase() },
        )
        return StorageScanResult(files = files, truncated = truncated, sourceLabel = "Chosen folder")
    }
}
