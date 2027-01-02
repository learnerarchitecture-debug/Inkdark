package app.inkdark.reader.core

import android.content.Context
import app.inkdark.reader.automation.AutomationRule
import app.inkdark.reader.automation.BatteryMode
import app.inkdark.reader.automation.DayScope
import app.inkdark.reader.automation.RuleAction
import app.inkdark.reader.automation.RuleTrigger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ReaderFont(val label: String) {
    SANS("Sans"), SERIF("Serif"), MONO("Mono")
}

/**
 * App chrome appearance. Reading pages match it by default (see [PAGE_THEME_MATCH_APP])
 * and can still pick an independent page theme per file.
 * DARK is the original InkDark navy chrome, BLACK is a true-black AMOLED chrome,
 * LIGHT is a bright chrome and SYSTEM follows the device's dark-theme setting.
 */
enum class AppTheme(val label: String) {
    DARK("Dark"),
    BLACK("Black"),
    LIGHT("Light"),
    SYSTEM("System");

    companion object {
        fun fromSaved(raw: String?): AppTheme =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

/** Page theme sentinel: follow the active app theme (Dark → Void, Black → AMOLED, Light → Paper). */
const val PAGE_THEME_MATCH_APP = "app"

/**
 * Bumped when the out-of-the-box appearance changes so saved old defaults can be migrated
 * without touching customised looks.
 *   2 — normal white Paper page replaced the old tinted Void default (auto-night off).
 *   3 — the default page follows the app theme (Match app) so reader dark mode tracks app dark mode.
 */
const val APPEARANCE_VERSION = 3

/**
 * Effective reader configuration. Global defaults live in [AppSettings.defaults]; a per-file
 * override is stored (as the same shape) on the library entry once the user tweaks a control.
 */
data class ReaderPrefs(
    val fontSize: Float = 17f,
    val lineHeight: Float = 1.5f,
    val font: ReaderFont = ReaderFont.SERIF,
    val pageTheme: String = PAGE_THEME_MATCH_APP,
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
    /** Word DOCX/ODT render as structured blocks (headings, lists, tables) instead of flat text. */
    val officeRendered: Boolean = true,
    // v1.3 reader power tools. Every field has a backward-compatible default so old JSON loads.
    val ttsPitch: Float = 1f,
    val ttsVoice: String = "",
    val ttsSleepMinutes: Int = 0,
    val pdfMode: String = "pages", // pages | two | text
    val pdfMargin: Int = 0,
    val contentMargin: Int = 0,
    val tapZones: String = "off", // off | scroll | controls
    val volumeKeysPaging: Boolean = true,
    val handedness: String = "auto", // auto | left | right
    val customBackground: String = "",
    val customText: String = "",
    val customAccent: String = "",
    val customFont: String = "",
)

/** Accepts #RGB, #RRGGBB and bare RRGGBB; anything else becomes an empty (unset) value. */
fun normalizeHexColor(raw: String): String {
    val value = raw.trim().removePrefix("#").uppercase()
    if (value.isBlank()) return ""
    val expanded = if (value.length == 3) value.map { "$it$it" }.joinToString("") else value
    return if (expanded.length == 6 && expanded.all { it in "0123456789ABCDEF" }) "#$expanded" else ""
}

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
    put("officeRendered", p.officeRendered)
    put("ttsPitch", p.ttsPitch.toDouble())
    put("ttsVoice", p.ttsVoice)
    put("ttsSleepMinutes", p.ttsSleepMinutes)
    put("pdfMode", p.pdfMode)
    put("pdfMargin", p.pdfMargin)
    put("contentMargin", p.contentMargin)
    put("tapZones", p.tapZones)
    put("volumeKeysPaging", p.volumeKeysPaging)
    put("handedness", p.handedness)
    put("customBackground", p.customBackground)
    put("customText", p.customText)
    put("customAccent", p.customAccent)
    put("customFont", p.customFont)
    put("appearanceVersion", APPEARANCE_VERSION)
}

/**
 * Migrates saved reader look stepwise, keeping explicit customised choices.
 *   < 2: untouched pre-1.2.6 dark/tinted default becomes the normal white Paper page.
 *   < 3: the old default Paper page becomes Match app so the reader follows the app theme.
 */
internal fun migrateReaderPrefs(p: ReaderPrefs, version: Int): ReaderPrefs {
    if (version >= APPEARANCE_VERSION) return p
    var next = p
    if (version < 2 && next.pageTheme == "void" && next.nightFilter == 30) {
        next = next.copy(pageTheme = "paper", nightFilter = 0)
    }
    if (version < 3 && next.pageTheme == "paper") {
        next = next.copy(pageTheme = PAGE_THEME_MATCH_APP)
    }
    return next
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
        officeRendered = o.optBoolean("officeRendered", base.officeRendered),
        ttsPitch = o.optDouble("ttsPitch", base.ttsPitch.toDouble()).toFloat().coerceIn(0.5f, 2f),
        ttsVoice = o.optString("ttsVoice", base.ttsVoice).take(160),
        ttsSleepMinutes = o.optInt("ttsSleepMinutes", base.ttsSleepMinutes).coerceIn(0, 180),
        pdfMode = when (val mode = o.optString("pdfMode", base.pdfMode)) {
            "pages", "two", "text" -> mode
            else -> "pages"
        },
        pdfMargin = o.optInt("pdfMargin", base.pdfMargin).coerceIn(0, 14),
        contentMargin = o.optInt("contentMargin", base.contentMargin).coerceIn(0, 48),
        tapZones = when (val zones = o.optString("tapZones", base.tapZones)) {
            "off", "scroll", "controls" -> zones
            else -> "off"
        },
        volumeKeysPaging = o.optBoolean("volumeKeysPaging", base.volumeKeysPaging),
        handedness = when (val hand = o.optString("handedness", base.handedness)) {
            "auto", "left", "right" -> hand
            else -> "auto"
        },
        customBackground = normalizeHexColor(o.optString("customBackground", base.customBackground)),
        customText = normalizeHexColor(o.optString("customText", base.customText)),
        customAccent = normalizeHexColor(o.optString("customAccent", base.customAccent)),
        customFont = o.optString("customFont", base.customFont).take(240),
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
    val indexLibraryContents: Boolean = true,
    val librarySnippetPrivacy: Boolean = false,
    val goalsEnabled: Boolean = false,
    val dailyReadingMinutes: Int = 15,
    val defaultSearchRegex: Boolean = false,
    val appTheme: AppTheme = AppTheme.DARK,
    val appearanceVersion: Int = APPEARANCE_VERSION,
    // v1.6.0 automation. All fields default to the old behaviour so pre-1.6 JSON loads unchanged.
    val rules: List<AutomationRule> = emptyList(),
    val nightFilterPercent: Int = 55,
    val nightPageTheme: String = "", // "" keeps the file/page theme, "app" matches app, else page theme id
    val nightAppTheme: String = "", // "" keeps the current app theme, else AppTheme name
    val nightExtraDim: Int = 0,
    val nightWeekendSeparate: Boolean = false,
    val nightWeekendStartHour: Int = 23,
    val nightWeekendEndHour: Int = 7,
    val batteryAware: Boolean = false,
    val batteryLowPercent: Int = 20,
    val batteryLowDim: Int = 35,
    val autoFocusMode: Boolean = false,
    val autoKeepScreenOn: Boolean = false,
    val autoScrollOnOpen: Boolean = false,
    val longBookMinKb: Int = 0,
    val autoBookmarkOnClose: Boolean = false,
    val autoTtsEpub: Boolean = false,
    val autoTtsEpubSleepMinutes: Int = 30,
    val lockScheduleEnabled: Boolean = false,
    val lockStartHour: Int = 22,
    val lockEndHour: Int = 7,
    val clearClipboardOnScreenOff: Boolean = false,
    val incognitoFormats: List<String> = emptyList(),
    val incognitoPathPatterns: List<String> = emptyList(),
    val autoTrimRecents: Boolean = false,
    val recentsMaxAgeDays: Int = 90,
    val autoPruneIndex: Boolean = false,
    val indexMaxAgeDays: Int = 90,
    val indexMaxEntries: Int = 80,
    val backupReminderEnabled: Boolean = false,
    val backupReminderDays: Int = 7,
    val backupFolderUri: String = "",
    val autoBackupWeekly: Boolean = false,
    val lastBackupAt: Long = 0L,
) {
    /**
     * Resets automation rules, schedules, battery/reading-flow switches, privacy schedules and
     * cleanup/backup hygiene to defaults while leaving appearance, reader defaults, security
     * lock setup, updates and library untouched.
     */
    fun resetAutomation(): AppSettings = copy(
        autoNight = false,
        nightStartHour = 22,
        nightEndHour = 6,
        nightFilterPercent = 55,
        nightPageTheme = "",
        nightAppTheme = "",
        nightExtraDim = 0,
        nightWeekendSeparate = false,
        nightWeekendStartHour = 23,
        nightWeekendEndHour = 7,
        rules = emptyList(),
        batteryAware = false,
        batteryLowPercent = 20,
        batteryLowDim = 35,
        autoFocusMode = false,
        autoKeepScreenOn = false,
        autoScrollOnOpen = false,
        longBookMinKb = 0,
        autoBookmarkOnClose = false,
        autoTtsEpub = false,
        autoTtsEpubSleepMinutes = 30,
        lockScheduleEnabled = false,
        lockStartHour = 22,
        lockEndHour = 7,
        clearClipboardOnScreenOff = false,
        incognitoFormats = emptyList(),
        incognitoPathPatterns = emptyList(),
        autoTrimRecents = false,
        recentsMaxAgeDays = 90,
        autoPruneIndex = false,
        indexMaxAgeDays = 90,
        indexMaxEntries = 80,
        backupReminderEnabled = false,
        backupReminderDays = 7,
        backupFolderUri = "",
        autoBackupWeekly = false,
        lastBackupAt = 0L,
        autoResume = true,
        autoProfiles = true,
    )
}

fun conditionToJson(c: app.inkdark.reader.automation.RuleCondition): JSONObject = JSONObject().apply {
    put("trigger", c.trigger.name)
    put("formatGroup", c.formatGroup)
    put("extension", c.extension)
    put("pattern", c.pattern)
    put("minSizeMb", c.minSizeMb)
    put("maxSizeMb", c.maxSizeMb)
    put("startHour", c.startHour)
    put("endHour", c.endHour)
    put("dayScope", c.dayScope.name)
    put("batteryMode", c.batteryMode.name)
    put("batteryPercent", c.batteryPercent)
}

fun conditionFromJson(o: JSONObject): app.inkdark.reader.automation.RuleCondition =
    app.inkdark.reader.automation.RuleCondition(
        trigger = app.inkdark.reader.automation.RuleTrigger.entries.firstOrNull { it.name == o.optString("trigger", "") }
            ?: app.inkdark.reader.automation.RuleTrigger.FORMAT,
        formatGroup = o.optString("formatGroup", FormatGroup.TEXT.name).take(40),
        extension = o.optString("extension", "").take(120),
        pattern = o.optString("pattern", "").take(160),
        minSizeMb = o.optInt("minSizeMb", 0).coerceIn(0, 100_000),
        maxSizeMb = o.optInt("maxSizeMb", 0).coerceIn(0, 100_000),
        startHour = o.optInt("startHour", 22).coerceIn(0, 23),
        endHour = o.optInt("endHour", 6).coerceIn(0, 23),
        dayScope = app.inkdark.reader.automation.DayScope.entries.firstOrNull { it.name == o.optString("dayScope", "") }
            ?: app.inkdark.reader.automation.DayScope.ANY,
        batteryMode = app.inkdark.reader.automation.BatteryMode.entries.firstOrNull { it.name == o.optString("batteryMode", "") }
            ?: app.inkdark.reader.automation.BatteryMode.LOW,
        batteryPercent = o.optInt("batteryPercent", 20).coerceIn(0, 100),
    )

fun ruleToJson(r: AutomationRule): JSONObject = JSONObject().apply {
    put("id", r.id)
    put("name", r.name)
    put("enabled", r.enabled)
    put("trigger", r.trigger.name)
    put("formatGroup", r.formatGroup)
    put("extension", r.extension)
    put("pattern", r.pattern)
    put("minSizeMb", r.minSizeMb)
    put("maxSizeMb", r.maxSizeMb)
    put("startHour", r.startHour)
    put("endHour", r.endHour)
    put("dayScope", r.dayScope.name)
    put("batteryMode", r.batteryMode.name)
    put("batteryPercent", r.batteryPercent)
    put("action", r.action.name)
    put("numberValue", r.numberValue)
    put("textValue", r.textValue)
    put("boolValue", r.boolValue)
    put("conditionMatch", r.conditionMatch.name)
    put(
        "conditions",
        JSONArray().apply { r.conditions.forEach { put(conditionToJson(it)) } },
    )
}

fun ruleFromJson(o: JSONObject): AutomationRule = AutomationRule(
    id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() },
    name = o.optString("name", "").take(80),
    enabled = o.optBoolean("enabled", true),
    trigger = RuleTrigger.entries.firstOrNull { it.name == o.optString("trigger", "") } ?: RuleTrigger.FORMAT,
    formatGroup = o.optString("formatGroup", FormatGroup.TEXT.name).take(40),
    extension = o.optString("extension", "").take(120),
    pattern = o.optString("pattern", "").take(160),
    minSizeMb = o.optInt("minSizeMb", 0).coerceIn(0, 100_000),
    maxSizeMb = o.optInt("maxSizeMb", 0).coerceIn(0, 100_000),
    startHour = o.optInt("startHour", 22).coerceIn(0, 23),
    endHour = o.optInt("endHour", 6).coerceIn(0, 23),
    dayScope = DayScope.entries.firstOrNull { it.name == o.optString("dayScope", "") } ?: DayScope.ANY,
    batteryMode = BatteryMode.entries.firstOrNull { it.name == o.optString("batteryMode", "") } ?: BatteryMode.LOW,
    batteryPercent = o.optInt("batteryPercent", 20).coerceIn(0, 100),
    action = RuleAction.entries.firstOrNull { it.name == o.optString("action", "") } ?: RuleAction.NIGHT_FILTER,
    numberValue = o.optInt("numberValue", 30).coerceIn(-10_000, 10_000),
    textValue = o.optString("textValue", "").take(120),
    boolValue = o.optBoolean("boolValue", true),
    conditionMatch = app.inkdark.reader.automation.ConditionMatch.entries
        .firstOrNull { it.name == o.optString("conditionMatch", "") }
        ?: app.inkdark.reader.automation.ConditionMatch.ALL,
    conditions = o.optJSONArray("conditions")?.let { arr ->
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { conditionFromJson(it) } }.take(12)
    } ?: emptyList(),
)

private fun stringListToJson(values: List<String>): JSONArray =
    JSONArray().apply { values.forEach { put(it) } }

private fun stringListFromJson(arr: JSONArray?, limit: Int = 100): List<String> =
    arr?.let { a ->
        (0 until a.length()).mapNotNull { i -> a.optString(i).trim().takeIf { it.isNotEmpty() } }
            .distinct().take(limit)
    } ?: emptyList()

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
    put("indexLibraryContents", s.indexLibraryContents)
    put("librarySnippetPrivacy", s.librarySnippetPrivacy)
    put("goalsEnabled", s.goalsEnabled)
    put("dailyReadingMinutes", s.dailyReadingMinutes)
    put("defaultSearchRegex", s.defaultSearchRegex)
    put("appTheme", s.appTheme.name)
    put("appearanceVersion", s.appearanceVersion)
    put("rules", JSONArray().apply { s.rules.forEach { put(ruleToJson(it)) } })
    put("nightFilterPercent", s.nightFilterPercent)
    put("nightPageTheme", s.nightPageTheme)
    put("nightAppTheme", s.nightAppTheme)
    put("nightExtraDim", s.nightExtraDim)
    put("nightWeekendSeparate", s.nightWeekendSeparate)
    put("nightWeekendStartHour", s.nightWeekendStartHour)
    put("nightWeekendEndHour", s.nightWeekendEndHour)
    put("batteryAware", s.batteryAware)
    put("batteryLowPercent", s.batteryLowPercent)
    put("batteryLowDim", s.batteryLowDim)
    put("autoFocusMode", s.autoFocusMode)
    put("autoKeepScreenOn", s.autoKeepScreenOn)
    put("autoScrollOnOpen", s.autoScrollOnOpen)
    put("longBookMinKb", s.longBookMinKb)
    put("autoBookmarkOnClose", s.autoBookmarkOnClose)
    put("autoTtsEpub", s.autoTtsEpub)
    put("autoTtsEpubSleepMinutes", s.autoTtsEpubSleepMinutes)
    put("lockScheduleEnabled", s.lockScheduleEnabled)
    put("lockStartHour", s.lockStartHour)
    put("lockEndHour", s.lockEndHour)
    put("clearClipboardOnScreenOff", s.clearClipboardOnScreenOff)
    put("incognitoFormats", stringListToJson(s.incognitoFormats))
    put("incognitoPathPatterns", stringListToJson(s.incognitoPathPatterns))
    put("autoTrimRecents", s.autoTrimRecents)
    put("recentsMaxAgeDays", s.recentsMaxAgeDays)
    put("autoPruneIndex", s.autoPruneIndex)
    put("indexMaxAgeDays", s.indexMaxAgeDays)
    put("indexMaxEntries", s.indexMaxEntries)
    put("backupReminderEnabled", s.backupReminderEnabled)
    put("backupReminderDays", s.backupReminderDays)
    put("backupFolderUri", s.backupFolderUri)
    put("autoBackupWeekly", s.autoBackupWeekly)
    put("lastBackupAt", s.lastBackupAt)
}

fun appSettingsFromJson(o: JSONObject): AppSettings {
    val base = AppSettings()
    val version = o.optInt("appearanceVersion", 1)
    val rulesArr = o.optJSONArray("rules")
    return AppSettings(
        defaults = o.optJSONObject("defaults")?.let { readerPrefsFromJson(it, base.defaults) } ?: base.defaults,
        // Pre-2 builds turned auto-night on by default; appearance v2 changed the default to untinted.
        // Keep an explicit v2 choice (including users who enabled it in 1.4.0) when migrating to v3.
        autoNight = if (version < 2) false else o.optBoolean("autoNight", base.autoNight),
        nightStartHour = o.optInt("nightStartHour", base.nightStartHour).coerceIn(0, 23),
        nightEndHour = o.optInt("nightEndHour", base.nightEndHour).coerceIn(0, 23),
        incognito = o.optBoolean("incognito", false),
        clipboardClearSeconds = o.optInt("clipboardClearSeconds", base.clipboardClearSeconds).coerceIn(0, 600),
        autoResume = o.optBoolean("autoResume", base.autoResume),
        autoProfiles = o.optBoolean("autoProfiles", base.autoProfiles),
        lockTimeoutSeconds = o.optInt("lockTimeoutSeconds", base.lockTimeoutSeconds).coerceIn(0, 3600),
        autoUpdateCheck = o.optBoolean("autoUpdateCheck", base.autoUpdateCheck),
        indexLibraryContents = o.optBoolean("indexLibraryContents", base.indexLibraryContents),
        librarySnippetPrivacy = o.optBoolean("librarySnippetPrivacy", base.librarySnippetPrivacy),
        goalsEnabled = o.optBoolean("goalsEnabled", base.goalsEnabled),
        dailyReadingMinutes = o.optInt("dailyReadingMinutes", base.dailyReadingMinutes).coerceIn(1, 240),
        defaultSearchRegex = o.optBoolean("defaultSearchRegex", base.defaultSearchRegex),
        appTheme = AppTheme.fromSaved(o.optString("appTheme", base.appTheme.name)),
        rules = rulesArr?.let { a ->
            (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { ruleFromJson(it) } }.take(100)
        } ?: emptyList(),
        nightFilterPercent = o.optInt("nightFilterPercent", base.nightFilterPercent).coerceIn(0, 100),
        nightPageTheme = o.optString("nightPageTheme", base.nightPageTheme).take(40),
        nightAppTheme = o.optString("nightAppTheme", base.nightAppTheme).take(20),
        nightExtraDim = o.optInt("nightExtraDim", base.nightExtraDim).coerceIn(0, 100),
        nightWeekendSeparate = o.optBoolean("nightWeekendSeparate", base.nightWeekendSeparate),
        nightWeekendStartHour = o.optInt("nightWeekendStartHour", base.nightWeekendStartHour).coerceIn(0, 23),
        nightWeekendEndHour = o.optInt("nightWeekendEndHour", base.nightWeekendEndHour).coerceIn(0, 23),
        batteryAware = o.optBoolean("batteryAware", base.batteryAware),
        batteryLowPercent = o.optInt("batteryLowPercent", base.batteryLowPercent).coerceIn(0, 100),
        batteryLowDim = o.optInt("batteryLowDim", base.batteryLowDim).coerceIn(0, 100),
        autoFocusMode = o.optBoolean("autoFocusMode", base.autoFocusMode),
        autoKeepScreenOn = o.optBoolean("autoKeepScreenOn", base.autoKeepScreenOn),
        autoScrollOnOpen = o.optBoolean("autoScrollOnOpen", base.autoScrollOnOpen),
        longBookMinKb = o.optInt("longBookMinKb", base.longBookMinKb).coerceIn(0, 1_000_000),
        autoBookmarkOnClose = o.optBoolean("autoBookmarkOnClose", base.autoBookmarkOnClose),
        autoTtsEpub = o.optBoolean("autoTtsEpub", base.autoTtsEpub),
        autoTtsEpubSleepMinutes = o.optInt("autoTtsEpubSleepMinutes", base.autoTtsEpubSleepMinutes).coerceIn(0, 180),
        lockScheduleEnabled = o.optBoolean("lockScheduleEnabled", base.lockScheduleEnabled),
        lockStartHour = o.optInt("lockStartHour", base.lockStartHour).coerceIn(0, 23),
        lockEndHour = o.optInt("lockEndHour", base.lockEndHour).coerceIn(0, 23),
        clearClipboardOnScreenOff = o.optBoolean("clearClipboardOnScreenOff", base.clearClipboardOnScreenOff),
        incognitoFormats = stringListFromJson(o.optJSONArray("incognitoFormats")),
        incognitoPathPatterns = stringListFromJson(o.optJSONArray("incognitoPathPatterns")),
        autoTrimRecents = o.optBoolean("autoTrimRecents", base.autoTrimRecents),
        recentsMaxAgeDays = o.optInt("recentsMaxAgeDays", base.recentsMaxAgeDays).coerceIn(1, 3650),
        autoPruneIndex = o.optBoolean("autoPruneIndex", base.autoPruneIndex),
        indexMaxAgeDays = o.optInt("indexMaxAgeDays", base.indexMaxAgeDays).coerceIn(1, 3650),
        indexMaxEntries = o.optInt("indexMaxEntries", base.indexMaxEntries).coerceIn(1, 120),
        backupReminderEnabled = o.optBoolean("backupReminderEnabled", base.backupReminderEnabled),
        backupReminderDays = o.optInt("backupReminderDays", base.backupReminderDays).coerceIn(1, 90),
        backupFolderUri = o.optString("backupFolderUri", base.backupFolderUri).take(600),
        autoBackupWeekly = o.optBoolean("autoBackupWeekly", base.autoBackupWeekly),
        lastBackupAt = o.optLong("lastBackupAt", base.lastBackupAt).coerceAtLeast(0L),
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
