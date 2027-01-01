package app.inkdark.reader.core

import org.junit.Assert.assertTrue
import org.junit.Test

class PickerErrorsTest {

    // Note: the ActivityNotFoundException branch can't be unit-tested here — android.jar classes
    // are stubbed in JVM tests (no returnDefaultValues), so instantiating it would throw. The
    // branch is a single `is` check; the generic branch below covers the message construction.

    @Test
    fun `unexpected failures report the real exception for diagnosis`() {
        val msg = PickerErrors.describe(IllegalStateException("launcher not registered"))
        assertTrue(msg.contains("IllegalStateException"))
        assertTrue(msg.contains("launcher not registered"))
    }

    @Test
    fun `failure without a message still produces a readable line`() {
        val msg = PickerErrors.describe(RuntimeException())
        assertTrue(msg.contains("RuntimeException"))
        assertTrue(msg.contains("no details"))
    }

    @Test
    fun `messages stay plain ascii`() {
        // Keep user-facing picker guidance free of special characters: some devices/fonts render
        // them oddly and the release tooling prefers plain text.
        val msg = PickerErrors.describe(IllegalStateException("x"))
        assertTrue(msg.all { it.code < 128 })
    }
}