package app.inkdark.reader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ReaderZoomTest {

    @Test
    fun `text pinch zoom clamps between one and three times and scales only font size`() {
        assertEquals(2f, nextTextZoom(1f, 2f), 0.0001f)
        assertEquals(3f, nextTextZoom(2.5f, 2f), 0.0001f)
        assertEquals(1f, nextTextZoom(1f, 0.5f), 0.0001f)
        assertEquals(1.5f, nextTextZoom(1.5f, Float.NaN), 0.0001f)
        assertEquals(1.5f, nextTextZoom(1.5f, 0f), 0.0001f)

        val base = ReaderPrefs(fontSize = 17f, lineHeight = 1.5f, pageTheme = "paper")
        val zoomed = zoomedTextPrefs(base, 2f)
        assertEquals(34f, zoomed.fontSize, 0.001f)
        assertEquals(1.5f, zoomed.lineHeight, 0.001f)
        assertEquals("paper", zoomed.pageTheme)
        assertEquals(17f, base.fontSize, 0.001f)

        assertEquals(120f, zoomedTextPrefs(ReaderPrefs(fontSize = 40f), 5f).fontSize, 0.001f)
        assertSame(base, zoomedTextPrefs(base, 1f))
    }
}
