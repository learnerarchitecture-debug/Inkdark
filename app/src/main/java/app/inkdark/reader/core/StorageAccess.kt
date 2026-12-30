package app.inkdark.reader.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

/**
 * Read-only storage permission helpers.
 *
 * InkDark never requests storage access automatically: documents are opened through the system
 * file picker, and read-only access can only be granted deliberately from the Security screen.
 * Nothing here scans folders, writes to storage or touches the network.
 * Android 8-10 (API 26-29) uses the READ_EXTERNAL_STORAGE runtime permission; Android 11+
 * (API 30+) uses the "All files access" special permission (MANAGE_EXTERNAL_STORAGE).
 */
object StorageAccess {

    /** True when this Android version asks for the runtime READ_EXTERNAL_STORAGE permission. */
    fun needsLegacyRuntimePermission(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    /** True when read-only shared-storage access is currently granted. */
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
}
