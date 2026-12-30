package app.inkdark.reader.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.inkdark.reader.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

enum class InstallOutcome { STARTED, NEEDS_PERMISSION, FAILED }

/**
 * Owns the update lifecycle: throttled automatic checks (on launch and on foreground resume),
 * manual checks, download, strict verification (SHA-256 + package + version + signing
 * certificate) and handing the verified package to Android's system installer. The last
 * available release is cached locally so the update banner survives a restart.
 *
 * No reading data, library metadata or identifiers are ever sent with an update request.
 */
class UpdateManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sp = appContext.getSharedPreferences("inkdark_update", Context.MODE_PRIVATE)
    private val lock = Any()

    @Volatile
    private var readyApk: File? = null

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<UpdateUiState> = _state

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice

    @Volatile
    private var checkInFlight = false

    @Volatile
    private var downloadInFlight = false

    /** Runs a check at most once per [CHECK_INTERVAL_MS] when enabled in settings. */
    fun autoCheckIfDue() {
        if (BuildConfig.DEBUG) return
        val now = System.currentTimeMillis()
        val lastChecked = sp.getLong(KEY_LAST_CHECKED, 0L)
        val lastAttempt = sp.getLong(KEY_LAST_ATTEMPT, 0L)
        val lastFailed = sp.getBoolean(KEY_LAST_ATTEMPT_FAILED, false)
        val versionChanged = sp.getString(KEY_LAST_CHECKED_VERSION, null) != BuildConfig.VERSION_NAME
        if (!isAutoCheckDue(
                now = now,
                lastCheckedAt = lastChecked,
                lastAttemptAt = lastAttempt,
                lastAttemptFailed = lastFailed,
                intervalMs = CHECK_INTERVAL_MS,
                retryIntervalMs = RETRY_INTERVAL_MS,
                force = versionChanged,
            )
        ) {
            return
        }
        val current = _state.value
        val phase = current.phase
        if (phase == UpdatePhase.AVAILABLE || phase == UpdatePhase.READY ||
            phase == UpdatePhase.DOWNLOADING || phase == UpdatePhase.VERIFYING ||
            (phase == UpdatePhase.ERROR && current.retryDownload)
        ) {
            return
        }
        startCheck(manual = false)
    }

    /** User-initiated check; ignores the automatic check throttle. */
    fun checkNow() {
        if (BuildConfig.DEBUG) {
            _state.value = UpdateUiState(
                phase = UpdatePhase.ERROR,
                message = "Development builds don't install release updates",
                lastCheckedAt = _state.value.lastCheckedAt,
                manual = true,
            )
            return
        }
        startCheck(manual = true)
    }

    private fun startCheck(manual: Boolean) {
        synchronized(lock) {
            if (checkInFlight || downloadInFlight) return
            checkInFlight = true
        }
        _state.value = UpdateUiState(
            phase = UpdatePhase.CHECKING,
            lastCheckedAt = _state.value.lastCheckedAt,
            manual = manual,
        )
        scope.launch {
            try {
                val release = UpdateClient.fetchLatestRelease()
                val checkedAt = System.currentTimeMillis()
                sp.edit()
                    .putLong(KEY_LAST_CHECKED, checkedAt)
                    .putLong(KEY_LAST_ATTEMPT, checkedAt)
                    .putBoolean(KEY_LAST_ATTEMPT_FAILED, false)
                    .putString(KEY_LAST_CHECKED_VERSION, BuildConfig.VERSION_NAME)
                    .apply()
                if (compareVersions(release.version, BuildConfig.VERSION_NAME) > 0) {
                    saveCachedRelease(release)
                    _state.value = UpdateUiState(
                        phase = UpdatePhase.AVAILABLE,
                        release = release,
                        lastCheckedAt = checkedAt,
                        manual = manual,
                    )
                    if (!manual && sp.getString(KEY_LAST_NOTIFIED, null) != release.version) {
                        sp.edit().putString(KEY_LAST_NOTIFIED, release.version).apply()
                        _notice.value = "InkDark v${release.version} is available — open Automation → Software updates"
                    }
                } else {
                    clearCachedRelease()
                    _state.value = UpdateUiState(
                        phase = UpdatePhase.UP_TO_DATE,
                        release = release,
                        lastCheckedAt = checkedAt,
                        manual = manual,
                    )
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                val checkedAt = System.currentTimeMillis()
                // A failed attempt must not consume the full check interval; retry quickly.
                sp.edit()
                    .putLong(KEY_LAST_ATTEMPT, checkedAt)
                    .putBoolean(KEY_LAST_ATTEMPT_FAILED, true)
                    .apply()
                _state.value = UpdateUiState(
                    phase = UpdatePhase.ERROR,
                    lastCheckedAt = sp.getLong(KEY_LAST_CHECKED, 0L),
                    manual = manual,
                    message = userMessage(e),
                )
            } finally {
                checkInFlight = false
            }
        }
    }

    /** Downloads and verifies the release offered by the last check. */
    fun download() {
        val current = _state.value
        val release = current.release ?: return
        if (current.phase != UpdatePhase.AVAILABLE && !(current.phase == UpdatePhase.ERROR && current.retryDownload)) return
        synchronized(lock) {
            if (downloadInFlight || checkInFlight) return
            downloadInFlight = true
        }
        readyApk = null
        clearReadyApk()
        _state.value = UpdateUiState(
            phase = UpdatePhase.DOWNLOADING,
            release = release,
            progress = 0f,
            lastCheckedAt = current.lastCheckedAt,
            manual = current.manual,
        )
        scope.launch {
            val dir = File(appContext.cacheDir, "updates")
            runCatching { dir.mkdirs() }
            val dest = File(dir, "update-${release.version}.apk")
            try {
                // Keep only the package currently being fetched.
                runCatching {
                    dir.listFiles()?.forEach { old ->
                        if (old.name != dest.name && old.name != dest.name + ".part") old.delete()
                    }
                }
                UpdateClient.downloadApk(release.asset.url, dest, release.asset.size) { progress ->
                    val s = _state.value
                    if (s.phase == UpdatePhase.DOWNLOADING && s.progress != progress) {
                        _state.value = s.copy(progress = progress)
                    }
                }
                _state.value = _state.value.copy(
                    phase = UpdatePhase.VERIFYING,
                    progress = null,
                    message = null,
                    retryDownload = false,
                )
                verifyPackage(dest, release)
                readyApk = dest
                persistReadyApk(dest, release.version)
                _state.value = _state.value.copy(
                    phase = UpdatePhase.READY,
                    progress = null,
                    message = null,
                    retryDownload = false,
                )
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                runCatching { dest.delete() }
                runCatching { File(dir, dest.name + ".part").delete() }
                readyApk = null
                clearReadyApk()
                _state.value = _state.value.copy(
                    phase = UpdatePhase.ERROR,
                    progress = null,
                    message = userMessage(e),
                    retryDownload = true,
                )
            } finally {
                downloadInFlight = false
            }
        }
    }

    /** Clears the pending in-app update notification after it has been shown. */
    fun consumeNotice() {
        _notice.value = null
    }

    fun canInstallPackages(): Boolean =
        appContext.packageManager.canRequestPackageInstalls()

    /** Settings screen where the user can allow installs from InkDark. */
    fun installPermissionIntent(): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + appContext.packageName),
        )

    /**
     * Opens the system package installer for the verified package. The system installer performs
     * the final signature check and shows its own confirmation screen.
     */
    fun install(): InstallOutcome {
        var file = readyApk
        if (file == null || !file.isFile) {
            // The verified package can outlive a process restart: restore it from the persisted
            // path when it still matches the cached release.
            val release = _state.value.release ?: loadCachedRelease()
            val restored = if (release != null) restoreReadyApk(release) else null
            if (restored != null) {
                readyApk = restored
                file = restored
            }
        }
        if (file == null || !file.isFile) {
            _state.value = _state.value.copy(
                phase = UpdatePhase.ERROR,
                message = "The downloaded update is missing — download it again",
                retryDownload = true,
            )
            return InstallOutcome.FAILED
        }
        if (!canInstallPackages()) return InstallOutcome.NEEDS_PERMISSION
        return runCatching {
            val uri = FileProvider.getUriForFile(appContext, BuildConfig.APPLICATION_ID + ".files", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            InstallOutcome.STARTED
        }.getOrDefault(InstallOutcome.FAILED)
    }

    // ---------- Persistence ----------

    private fun initialState(): UpdateUiState {
        val lastChecked = sp.getLong(KEY_LAST_CHECKED, 0L)
        val cached = loadCachedRelease()
        if (cached != null && compareVersions(cached.version, BuildConfig.VERSION_NAME) > 0) {
            // A verified package survives a restart: restore READY when the stored path and the
            // cached release still agree, so the installer hand-off isn't lost to process death.
            val ready = restoreReadyApk(cached)
            if (ready != null) {
                readyApk = ready
                return UpdateUiState(
                    phase = UpdatePhase.READY,
                    release = cached,
                    lastCheckedAt = lastChecked,
                )
            }
            return UpdateUiState(
                phase = UpdatePhase.AVAILABLE,
                release = cached,
                lastCheckedAt = lastChecked,
            )
        }
        if (cached != null) clearCachedRelease()
        return UpdateUiState(lastCheckedAt = lastChecked)
    }

    /** The verified package when it is still present and matches the given release. */
    private fun restoreReadyApk(release: ReleaseInfo): File? {
        val version = sp.getString(KEY_READY_VERSION, null) ?: return null
        if (version != release.version) return null
        val path = sp.getString(KEY_READY_APK, null) ?: return null
        val file = File(path)
        if (!file.isFile || file.length() <= 0L) return null
        if (file.name != "update-${release.version}.apk") return null
        return file
    }

    private fun persistReadyApk(file: File, version: String) {
        sp.edit()
            .putString(KEY_READY_APK, file.absolutePath)
            .putString(KEY_READY_VERSION, version)
            .apply()
    }

    private fun clearReadyApk() {
        sp.edit().remove(KEY_READY_APK).remove(KEY_READY_VERSION).apply()
    }

    private fun saveCachedRelease(release: ReleaseInfo) {
        val json = JSONObject().apply {
            put("version", release.version)
            put("tagName", release.tagName)
            put("notes", release.notes)
            put("publishedAt", release.publishedAt)
            put("assetName", release.asset.name)
            put("assetUrl", release.asset.url)
            put("assetSize", release.asset.size)
            put("assetDigest", release.asset.digest ?: "")
        }
        sp.edit().putString(KEY_CACHED_RELEASE, json.toString()).apply()
    }

    private fun loadCachedRelease(): ReleaseInfo? {
        val raw = sp.getString(KEY_CACHED_RELEASE, null) ?: return null
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val version = o.optString("version", "")
        val tagName = o.optString("tagName", "")
        val notes = o.optString("notes", "")
        val publishedAt = o.optString("publishedAt", "")
        val name = o.optString("assetName", "")
        val url = o.optString("assetUrl", "")
        val size = o.optLong("assetSize", -1L)
        val digest = o.optString("assetDigest", "")
        if (parseVersionParts(version) == null) return null
        if (!UpdateClient.isValidUpdateUrl(url)) return null
        if (parseSha256Digest(digest) == null) return null
        return ReleaseInfo(
            version = version,
            tagName = tagName,
            notes = notes,
            publishedAt = publishedAt,
            asset = ReleaseAsset(name = name, url = url, size = size, digest = digest),
        )
    }

    private fun clearCachedRelease() {
        sp.edit().remove(KEY_CACHED_RELEASE).remove(KEY_READY_APK).remove(KEY_READY_VERSION).apply()
    }

    // ---------- Verification ----------

    private fun verifyPackage(file: File, release: ReleaseInfo) {
        if (!file.isFile || file.length() <= 0L) {
            throw UpdateException("The downloaded update is missing")
        }
        val expected = parseSha256Digest(release.asset.digest)
            ?: throw UpdateException("The release is missing a SHA-256 checksum")
        val actual = sha256Hex(file)
        if (!MessageDigest.isEqual(
                expected.toByteArray(Charsets.US_ASCII),
                actual.toByteArray(Charsets.US_ASCII),
            )
        ) {
            throw UpdateException("The update failed its checksum check")
        }

        val pm = appContext.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw UpdateException("The downloaded file isn't a valid app package")
        if (archive.packageName != appContext.packageName) {
            throw UpdateException("The update package is for a different app")
        }
        val archiveVersion = archive.versionName?.trim().orEmpty()
        if (archiveVersion.isEmpty() || compareVersions(release.version, archiveVersion) != 0) {
            throw UpdateException("The downloaded package doesn't match the release version")
        }
        val installed = runCatching { pm.getPackageInfo(appContext.packageName, flags) }.getOrNull()
            ?: throw UpdateException("Couldn't read the installed app signature")
        if (versionCodeOf(archive) <= versionCodeOf(installed)) {
            throw UpdateException("The downloaded package isn't newer than the installed app")
        }
        val archiveSigners = signerDigests(archive)
        val installedSigners = signerDigests(installed)
        if (archiveSigners.isEmpty() || installedSigners.isEmpty() ||
            archiveSigners.none { it in installedSigners }
        ) {
            throw UpdateException("The update isn't signed by the same key as this app")
        }
    }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signerDigests(info: PackageInfo): Set<String> {
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        }
        return signatures
            ?.mapNotNull { sig -> runCatching { sha256Hex(sig.toByteArray()) }.getOrNull() }
            ?.toSet()
            ?: emptySet()
    }

    private fun userMessage(e: Throwable): String = when (e) {
        is UpdateException -> e.message?.takeIf { it.isNotBlank() } ?: "Update failed"
        else -> "Update failed"
    }

    private companion object {
        const val KEY_LAST_CHECKED = "last_checked_at"
        const val KEY_LAST_ATTEMPT = "last_attempt_at"
        const val KEY_LAST_ATTEMPT_FAILED = "last_attempt_failed"
        const val KEY_LAST_CHECKED_VERSION = "last_checked_version"
        const val KEY_LAST_NOTIFIED = "last_notified_version"
        const val KEY_CACHED_RELEASE = "cached_available_release"
        const val KEY_READY_APK = "ready_apk_path"
        const val KEY_READY_VERSION = "ready_apk_version"
        const val CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L
        const val RETRY_INTERVAL_MS = 15L * 60L * 1000L
    }
}
