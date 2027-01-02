package app.inkdark.reader.core

import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Guards against the legacy androidx.fragment host that androidx.biometric used to pull in.
 *
 * ActivityResultRegistry (androidx.activity 1.9.3) assigns request codes above 0xFFFF.
 * Fragment 1.2.5's FragmentActivity still enforced the old 16-bit limit in
 * startActivityForResult via checkForValidRequestCode, so every
 * rememberLauncherForActivityResult launch (all file pickers) threw
 * "IllegalArgumentException: Can only use lower 16 bits for requestCode".
 * app/build.gradle.kts now pins androidx.fragment:fragment:1.8.5 explicitly; this test fails if
 * that override is ever lost.
 */
class ActivityResultHostTest {

    @Test
    fun `fragment host no longer enforces the 16-bit request code limit`() {
        val host = Class.forName(
            "androidx.fragment.app.FragmentActivity",
            false,
            javaClass.classLoader,
        )
        val legacyCheck = host.declaredMethods.any { it.name == "checkForValidRequestCode" }
        assertFalse(
            "androidx.fragment is too old: FragmentActivity rejects ActivityResultRegistry " +
                "request codes above 0xFFFF, which breaks every file picker.",
            legacyCheck,
        )
    }
}
