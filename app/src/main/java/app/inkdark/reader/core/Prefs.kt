package app.inkdark.reader.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

enum class ReaderFont(val label: String) {
    SANS("Sans"), SERIF("Serif"), MONO("Mono")
}

/**
 * Bumped when the out-of-the-box appearance changes so saved old defaults can be migrated to
 * the new normal white page without touching customised looks.
 */
const val APPEARANCE_VERSION = 2

/**
 * Effective reader configuration. Global defaults live in [AppSettings.defaults]; a per-file
 * override is stored (as the same shape) on the library entry once the user tweaks a control.
 */
data class ReaderPrefs(
    val fontSize: Float = 17f,
    val lineHeight: Float = 1.5f,
    val font: ReaderFont = ReaderFont.SERIF,
    val pageTheme: String = "paper",
    val nightFilter: Int = 0,
    val extraDim: Int = 0,
    val wordWrap: Boolean = true,
    val lineNumbers: Boolean = false,
    val focusRuler: Boolean = false,
    val autoScrollSpeed: Int = 2,
    val ttsSpeed: Float = 1f,
    val encoding: String = "Auto",
    val mdRendered: Boolean = true,
    val htmlMode: String = "reader", // reader | original | source
    val jsonTree: Boolean = true,
    val xmlTree: Boolean = true,
    val csvTable: Boolean = true,
    val pdfRendered: Boolean = true,
    val keepScreenOn: Boolean = false,
)

fun readerPrefsToJson(p: ReaderPrefs): JSONObject = JSONObject().apply {
    put("fontSize", p.fontSize.toDouble())
    put("lineHeight", p.lineHeight.toDouble())
    put("font", p.font.name)
    put("pageTheme", p.pageTheme)
    put("nightFilter", p.nightFilter)
    put("extraDim", p.extraDim)
    put("wordWrap", p.wordWrap)
    put("lineNumbers", p.lineNumbers)
    put("focusRuler", p.focusRuler)
    put("autoScrollSpeed", p.autoScrollSpeed)
    put("ttsSpeed", p.ttsSpeed.toDouble())
    put("encoding", p.encoding)
    put("mdRendered", p.mdRendered)
    put("htmlMode", p.htmlMode)
    put("jsonTree", p.jsonTree)
    put("xmlTree", p.xmlTree)
    put("csvTable", p.csvTable)
    put("pdfRendered", p.pdfRendered)
    put("keepScreenOn", p.keepScreenOn)
    put("appearanceVersion", APPEARANCE_VERSION)
}

/** Moves the untouched pre-1.2.6 dark/tinted look to the normal white page, keeping custom looks. */
private fun migrateReaderPrefs(p: ReaderPrefs, version: Int): ReaderPrefs {
    if (version >= APPEARANCE_VERSION) return p
    return if (p.pageTheme == "void" && p.nightFilter == 30) {
        p.copy(pageTheme = "paper", nightFilter = 0)
    } else p
}

fun readerPrefsFromJson(o: JSONObject, base: ReaderPrefs = ReaderPrefs()): ReaderPrefs {
    val parsed = ReaderPrefs(
        fontSize = o.optDouble("fontSize", base.fontSize.toDouble()).toFloat().coerceIn(9f, 40f),
        lineHeight = o.optDouble("lineHeight", base.lineHeight.toDouble()).toFloat().coerceIn(1.0f, 2.6f),
        font = runCatching { ReaderFont.valueOf(o.optString("font", base.font.name)) }.getOrDefault(base.font),
        pageTheme = o.optString("pageTheme", base.pageTheme),
        nightFilter = o.optInt("nightFilter", base.nightFilter).coerceIn(0, 100),
        extraDim = o.optInt("extraDim", base.extraDim).coerceIn(0, 100),
        wordWrap = o.optBoolean("wordWrap", base.wordWrap),
        lineNumbers = o.optBoolean("lineNumbers", base.lineNumbers),
        focusRuler = o.optBoolean("focusRuler", base.focusRuler),
        autoScrollSpeed = o.optInt("autoScrollSpeed", base.autoScrollSpeed).coerceIn(1, 5),
        ttsSpeed = o.optDouble("ttsSpeed", base.ttsSpeed.toDouble()).toFloat().coerceIn(0.5f, 2.5f),
        encoding = o.optString("encoding", base.encoding),
        mdRendered = o.optBoolean("mdRendered", base.mdRendered),
        htmlMode = o.optString("htmlMode", base.htmlMode),
        jsonTree = o.optBoolean("jsonTree", base.jsonTree),
        xmlTree = o.optBoolean("xmlTree", base.xmlTree),
        csvTable = o.optBoolean("csvTable", base.csvTable),
        pdfRendered = o.optBoolean("pdfRendered", base.pdfRendered),
        keepScreenOn = o.optBoolean("keepScreenOn", base.keepScreenOn),
    )
    return migrateReaderPrefs(parsed, o.optInt("appearanceVersion", 1))
}

data class AppSettings(
    val defaults: ReaderPrefs = ReaderPrefs(),
    val autoNight: Boolean = false,
    val nightStartHour: Int = 22,
    val nightEndHour: Int = 6,
    val incognito: Boolean = false,
    val clipboardClearSeconds: Int = 30,
    val autoResume: Boolean = true,
    val autoProfiles: Boolean = true,
    val lockTimeoutSeconds: Int = 0, // 0 = immediately when backgrounded
    val autoUpdateCheck: Boolean = true,
    val appearanceVersion: Int = APPEARANCE_VERSION,
)

fun appSettingsToJson(s: AppSettings): JSONObject = JSONObject().apply {
    put("defaults", readerPrefsToJson(s.defaults))
    put("autoNight", s.autoNight)
    put("nightStartHour", s.nightStartHour)
    put("nightEndHour", s.nightEndHour)
    put("incognito", s.incognito)
    put("clipboardClearSeconds", s.clipboardClearSeconds)
    put("autoResume", s.autoResume)
    put("autoProfiles", s.autoProfiles)
    put("lockTimeoutSeconds", s.lockTimeoutSeconds)
    put("autoUpdateCheck", s.autoUpdateCheck)
    put("appearanceVersion", s.appearanceVersion)
}

fun appSettingsFromJson(o: JSONObject): AppSettings {
    val base = AppSettings()
    val version = o.optInt("appearanceVersion", 1)
    return AppSettings(
        defaults = o.optJSONObject("defaults")?.let { readerPrefsFromJson(it, base.defaults) } ?: base.defaults,
        // Old builds turned auto-night on by default; the new default is normal (white, untinted).
        autoNight = if (version < APPEARANCE_VERSION) false else o.optBoolean("autoNight", base.autoNight),
        nightStartHour = o.optInt("nightStartHour", base.nightStartHour).coerceIn(0, 23),
        nightEndHour = o.optInt("nightEndHour", base.nightEndHour).coerceIn(0, 23),
        incognito = o.optBoolean("incognito", false),
        clipboardClearSeconds = o.optInt("clipboardClearSeconds", base.clipboardClearSeconds).coerceIn(0, 600),
        autoResume = o.optBoolean("autoResume", base.autoResume),
        autoProfiles = o.optBoolean("autoProfiles", base.autoProfiles),
        lockTimeoutSeconds = o.optInt("lockTimeoutSeconds", base.lockTimeoutSeconds).coerceIn(0, 3600),
        autoUpdateCheck = o.optBoolean("autoUpdateCheck", base.autoUpdateCheck),
    )
}

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("inkdark_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings

    private fun load(): AppSettings = runCatching {
        val raw = sp.getString(KEY, null) ?: return@runCatching AppSettings()
        appSettingsFromJson(JSONObject(raw))
    }.getOrDefault(AppSettings())

    fun update(transform: (AppSettings) -> AppSettings) {
        val current = _settings.value
        val next = transform(current)
        if (next == current) return
        _settings.value = next
        sp.edit().putString(KEY, appSettingsToJson(next).toString()).apply()
    }

    fun replaceAll(next: AppSettings) {
        _settings.value = next.copy(incognito = false)
        sp.edit().putString(KEY, appSettingsToJson(_settings.value).toString()).apply()
    }

    companion object {
        private const val KEY = "settings_v1"
    }
}
