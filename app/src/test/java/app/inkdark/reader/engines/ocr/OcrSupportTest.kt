package app.inkdark.reader.engines.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrSupportTest {

    @Test
    fun `availability honestly reports no bundled OCR`() {
        val availability = OcrSupport.availability()
        assertFalse(availability.available)
        assertNull(availability.engineLabel)
        assertTrue(availability.reason.isNotBlank())
        assertTrue(availability.reason.contains("OCR"))
        assertTrue(availability.reason.contains("does not bundle"))
    }

    @Test
    fun `availability is deterministic and side-effect free`() {
        assertEquals(OcrSupport.availability(), OcrSupport.availability())
    }
}