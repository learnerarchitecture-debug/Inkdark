package app.inkdark.reader.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UpdateModelsTest {

    @Test
    fun versionPartsAcceptsTagAndSuffix() {
        assertEquals(listOf(1, 1, 0), parseVersionParts("v1.1.0"))
        assertEquals(listOf(2, 0, 1), parseVersionParts(" 2.0.1-debug "))
        assertEquals(listOf(1, 2), parseVersionParts("1.2+build7"))
        assertNull(parseVersionParts(""))
        assertNull(parseVersionParts("v"))
        assertNull(parseVersionParts("1.x.0"))
    }

    @Test
    fun compareVersionsIsNumericNotLexicographic() {
        assertTrue(compareVersions("1.10.0", "1.9.3") > 0)
        assertTrue(compareVersions("v1.1.0", "1.0.0") > 0)
        assertEquals(0, compareVersions("1.1", "1.1.0"))
        assertTrue(compareVersions("1.0.0", "1.1.0") < 0)
        assertEquals(0, compareVersions("nonsense", "1.0.0"))
    }

    @Test
    fun sha256DigestParsingIsStrict() {
        val hex = "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD"
        assertEquals(hex.lowercase(), parseSha256Digest("sha256:$hex"))
        assertEquals(hex.lowercase(), parseSha256Digest("SHA256:$hex"))
        assertNull(parseSha256Digest(null))
        assertNull(parseSha256Digest("sha256:abc"))
        assertNull(parseSha256Digest("sha512:$hex"))
        assertNull(parseSha256Digest("sha256:" + "z".repeat(64)))
    }

    @Test
    fun sha256MatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun sha256FileMatchesBytes() {
        val file = File.createTempFile("inkdark-sha", ".bin")
        try {
            file.writeBytes("abc".toByteArray(Charsets.UTF_8))
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                sha256Hex(file),
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun updateSizeFormatting() {
        assertEquals("", formatUpdateSize(0))
        assertEquals("1 KB", formatUpdateSize(512))
        assertEquals("2.0 MB", formatUpdateSize(2L * 1024 * 1024))
    }

    @Test
    fun updateUrlAllowlistIsHttpsOnly() {
        assertTrue(UpdateClient.isValidUpdateUrl("https://api.github.com/repos/x/y/releases/latest"))
        assertTrue(UpdateClient.isValidUpdateUrl("https://github.com/x/y/releases/download/v1/a.apk"))
        assertTrue(UpdateClient.isValidUpdateUrl("https://objects.githubusercontent.com/blob"))
        assertTrue(UpdateClient.isValidUpdateUrl("https://release-assets.githubusercontent.com/blob"))
        assertTrue(UpdateClient.isValidUpdateUrl("https://API.GITHUB.COM/x"))
        assertTrue(UpdateClient.isValidUpdateUrl("https://github.com:443/x"))
    }

    @Test
    fun autoCheckThrottleHonorsSuccessAndForce() {
        val interval = 6L * 60L * 60L * 1000L
        val retry = 15L * 60L * 1000L
        val now = 1_000_000_000L
        assertTrue(isAutoCheckDue(now, 0L, 0L, false, interval, retry))
        assertFalse(isAutoCheckDue(now, now - 60_000L, now - 60_000L, false, interval, retry))
        assertTrue(isAutoCheckDue(now, now - interval, now - interval, false, interval, retry))
        assertTrue(isAutoCheckDue(now, now + 60_000L, now + 60_000L, false, interval, retry))
        assertTrue(isAutoCheckDue(now, now - 60_000L, now - 60_000L, false, interval, retry, force = true))
    }

    @Test
    fun failedAutoCheckRetriesQuicklyWithoutConsumingSuccessInterval() {
        val interval = 6L * 60L * 60L * 1000L
        val retry = 15L * 60L * 1000L
        val now = 1_000_000_000L
        assertFalse(isAutoCheckDue(now, 0L, now - 5L * 60_000L, true, interval, retry))
        assertTrue(isAutoCheckDue(now, 0L, now - retry, true, interval, retry))
        // A failed attempt also respects the retry delay even when a version change forces a check.
        assertFalse(isAutoCheckDue(now, 0L, now - 60_000L, true, interval, retry, force = true))
        // The prior successful check still throttles normal checks after the retry window.
        assertFalse(isAutoCheckDue(now, now - 60L * 60_000L, now - retry, true, interval, retry))
    }

    @Test
    fun updateUrlRejectsUnsafeTargets() {
        assertFalse(UpdateClient.isValidUpdateUrl("http://github.com/x"))
        assertFalse(UpdateClient.isValidUpdateUrl("https://example.com/x"))
        assertFalse(UpdateClient.isValidUpdateUrl("https://evil.github.com/x"))
        assertFalse(UpdateClient.isValidUpdateUrl("https://github.com.evil.com/x"))
        assertFalse(UpdateClient.isValidUpdateUrl("https://user@github.com/x"))
        assertFalse(UpdateClient.isValidUpdateUrl("https://github.com:8443/x"))
        assertFalse(UpdateClient.isValidUpdateUrl("ftp://github.com/x"))
        assertFalse(UpdateClient.isValidUpdateUrl("not a url"))
    }
}
