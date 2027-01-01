package app.inkdark.reader.engines.ocr

/**
 * Honest description of whether InkDark can run text recognition on the device.
 *
 * @param available true only when an offline OCR path actually exists.
 * @param reason user-facing explanation of the current state (also shown when unavailable).
 * @param engineLabel name of the backing engine when one exists, null otherwise.
 */
data class OcrAvailability(val available: Boolean, val reason: String, val engineLabel: String?)

/**
 * OCR support probe.
 *
 * InkDark intentionally does **not** fake OCR. The app ships no bundled offline OCR engine
 * (no Tesseract/ML Kit models are packaged), and the on-device text recognition APIs that
 * exist on some Android versions are not available to a pure-Kotlin, dependency-free engine
 * module like this one. Rather than pretending scanned pages are searchable, the viewer
 * keeps rendering them as images and exposes any embedded text layer the file already
 * carries (for example PDFs with a text layer). [availability] therefore always reports
 * [available] = false with that explanation, so the UI can show an accurate message instead
 * of a fake "searching OCR..." state.
 *
 * If real OCR is ever added, it belongs behind an explicit user action and a bundled or
 * user-supplied engine; this probe is the single place the UI should ask.
 */
object OcrSupport {

    fun availability(): OcrAvailability = OcrAvailability(
        available = false,
        reason = "InkDark does not bundle an offline OCR engine, and no on-device text " +
            "recognition API is available on this Android version. Scanned pages remain " +
            "rendered images; any text layer embedded in the file is still available.",
        engineLabel = null,
    )
}