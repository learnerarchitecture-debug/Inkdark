package app.inkdark.reader.update

import app.inkdark.reader.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException

/** Network or verification failure with a user-safe message (never contains URLs). */
class UpdateException(message: String) : Exception(message)

/**
 * The single place in InkDark that talks to the network: the built-in updater.
 *
 * Only HTTPS requests to the official release channel are allowed. Redirects are followed
 * manually so every hop can be re-validated against the host allowlist. Release JSON and the
 * APK are size-capped, and the downloaded package is verified by [UpdateManager] before the
 * system installer is ever invoked.
 */
object UpdateClient {

    private const val API_LATEST =
        "https://api.github.com/repos/learnerarchitecture-debug/Inkdark/releases/latest"
    private const val MAX_JSON_BYTES = 512 * 1024
    const val MAX_APK_BYTES = 80L * 1024 * 1024
    private const val MAX_REDIRECTS = 5
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 20_000

    // Every host the updater may ever contact: the release API, the public release page and
    // the download hosts that release assets redirect to.
    private val ALLOWED_HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    /** True only for absolute HTTPS URLs on the release channel's allowlisted hosts. */
    fun isValidUpdateUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null) return false
        val port = uri.port
        if (port != -1 && port != 443) return false
        val host = uri.host?.lowercase() ?: return false
        return host in ALLOWED_HOSTS
    }

    /** Fetches and parses the latest published release. Blocking; call from an IO dispatcher. */
    fun fetchLatestRelease(): ReleaseInfo {
        try {
            val conn = open(API_LATEST)
            try {
                val code = conn.responseCode
                if (code == 404) throw UpdateException("No releases have been published yet")
                if (code != 200) throw UpdateException("Update check failed (HTTP $code)")
                val bytes = readLimited(conn, MAX_JSON_BYTES, "The release information was unexpectedly large")
                return parseLatestRelease(String(bytes, Charsets.UTF_8))
            } finally {
                conn.disconnect()
            }
        } catch (e: UpdateException) {
            throw e
        } catch (e: UnknownHostException) {
            throw UpdateException("No connection — couldn't reach the update server")
        } catch (e: SocketTimeoutException) {
            throw UpdateException("The update server took too long to respond")
        } catch (e: IOException) {
            throw UpdateException("Network error while contacting the update server")
        }
    }

    /**
     * Downloads the update package to [dest] with progress reporting. The response host and
     * every redirect hop are checked against the allowlist before any byte is requested.
     */
    fun downloadApk(url: String, dest: File, expectedSize: Long, onProgress: (Float?) -> Unit) {
        try {
            downloadApkInternal(url, dest, expectedSize, onProgress)
        } catch (e: UpdateException) {
            throw e
        } catch (e: UnknownHostException) {
            throw UpdateException("No connection — couldn't reach the update server")
        } catch (e: SocketTimeoutException) {
            throw UpdateException("The update server took too long to respond")
        } catch (e: IOException) {
            throw UpdateException("Network error while downloading the update")
        }
    }

    private fun downloadApkInternal(url: String, dest: File, expectedSize: Long, onProgress: (Float?) -> Unit) {
        val conn = open(url)
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        try {
            val code = conn.responseCode
            if (code != 200) throw UpdateException("Update download failed (HTTP $code)")
            val contentLength = conn.contentLengthLong
            if (contentLength > MAX_APK_BYTES) throw UpdateException("The update package is larger than expected")
            if (expectedSize > MAX_APK_BYTES) throw UpdateException("The update package is larger than expected")
            if (expectedSize > 0 && contentLength > 0 && expectedSize != contentLength) {
                throw UpdateException("The update package size doesn't match the release")
            }
            var total = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > MAX_APK_BYTES) throw UpdateException("The update package is larger than expected")
                        out.write(buf, 0, read)
                        val denom = if (contentLength > 0) contentLength else expectedSize
                        onProgress(if (denom > 0) (total.toFloat() / denom).coerceIn(0f, 1f) else null)
                    }
                }
            }
            if (total <= 0L) throw UpdateException("The update download was empty")
            if (expectedSize > 0 && total != expectedSize) throw UpdateException("The update download was incomplete")
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        } catch (e: Throwable) {
            runCatching { tmp.delete() }
            throw e
        } finally {
            conn.disconnect()
        }
    }

    /** Parses the release JSON payload into a [ReleaseInfo] or throws [UpdateException]. */
    fun parseLatestRelease(json: String): ReleaseInfo {
        val root = runCatching { JSONObject(json) }.getOrElse {
            throw UpdateException("The update server sent an unreadable response")
        }
        if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
            throw UpdateException("No stable release has been published yet")
        }
        val tag = root.optString("tag_name", "").trim()
        val version = tag.removePrefix("v").removePrefix("V")
        if (version.isBlank() || parseVersionParts(version) == null) {
            throw UpdateException("The latest release has an unexpected version tag")
        }
        val notes = root.optString("body", "").trim().take(4000)
        val publishedAt = root.optString("published_at", "")
        val assets = root.optJSONArray("assets")
            ?: throw UpdateException("The latest release has no installable package yet")
        var chosen: JSONObject? = null
        var chosenScore = -1
        for (i in 0 until assets.length()) {
            val candidate = assets.optJSONObject(i) ?: continue
            val name = candidate.optString("name", "")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val lower = name.lowercase()
            // Skip auxiliary / non-installable packages so a debug, unsigned, sources or
            // per-ABI split APK can never be mistaken for the main release package.
            if (lower.contains("debug") || lower.contains("unsigned") || lower.contains("sources") ||
                lower.contains("javadoc") || lower.contains("-src") || lower.endsWith("-src.apk")
            ) continue
            var score = 1
            if (lower.contains("inkdark")) score += 10
            if (score > chosenScore) {
                chosenScore = score
                chosen = candidate
            }
        }
        val apk = chosen ?: throw UpdateException("The latest release has no installable package yet")
        val name = apk.optString("name", "")
        val url = apk.optString("browser_download_url", "")
        if (!isValidUpdateUrl(url)) throw UpdateException("The update download address was blocked")
        val size = apk.optLong("size", -1L)
        if (size > MAX_APK_BYTES) throw UpdateException("The update package is larger than expected")
        val digestRaw = apk.optString("digest", "")
            .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?: throw UpdateException("The release is missing a checksum")
        if (parseSha256Digest(digestRaw) == null) {
            throw UpdateException("The release has an unsupported checksum format")
        }
        return ReleaseInfo(
            version = version,
            tagName = tag,
            notes = notes,
            publishedAt = publishedAt,
            asset = ReleaseAsset(name = name, url = url, size = if (size > 0) size else -1L, digest = digestRaw),
        )
    }

    /** Opens a connection to an allowlisted HTTPS URL, following validated redirects manually. */
    private fun open(url: String): HttpURLConnection {
        var current = url
        var redirects = 0
        while (true) {
            if (!isValidUpdateUrl(current)) throw UpdateException("The update server address was blocked")
            val conn = (URL(current).openConnection() as? HttpURLConnection)
                ?: throw UpdateException("The update server is unavailable")
            conn.instanceFollowRedirects = false
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", "InkDark/" + BuildConfig.VERSION_NAME)
            if (current.startsWith("https://api.github.com/")) {
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }
            val code = try {
                conn.responseCode
            } catch (e: IOException) {
                conn.disconnect()
                throw e
            }
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw UpdateException("The update server sent an invalid redirect")
                if (++redirects > MAX_REDIRECTS) throw UpdateException("The update server redirected too many times")
                current = runCatching { URI(current).resolve(location).toString() }.getOrNull()
                    ?: throw UpdateException("The update server sent an invalid redirect")
                continue
            }
            return conn
        }
    }

    private fun readLimited(conn: HttpURLConnection, maxBytes: Int, tooLargeMessage: String): ByteArray {
        val out = ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw UpdateException(tooLargeMessage)
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }
}
