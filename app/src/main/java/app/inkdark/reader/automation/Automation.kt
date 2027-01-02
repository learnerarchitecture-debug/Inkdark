package app.inkdark.reader.automation

import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.AppTheme
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import java.util.Calendar

/** Inputs used to evaluate automation rules and schedules for one document. */
data class BatteryState(
    val percent: Int? = null,
    val charging: Boolean = false,
)

data class AutomationContext(
    val formatGroup: FormatGroup? = null,
    val fileName: String = "",
    val uri: String = "",
    val sizeBytes: Long = -1L,
    val hour: Int = 0,
    val dayOfWeek: Int = Calendar.MONDAY,
    val battery: BatteryState = BatteryState(),
    val incognito: Boolean = false,
    val firstOpen: Boolean = false,
)

enum class RuleTrigger(val label: String) {
    FORMAT("Format"),
    EXTENSION("Extension"),
    FILENAME("Filename pattern"),
    FILE_SIZE("File size"),
    TIME_WINDOW("Time window"),
    BATTERY("Battery"),
    INCOGNITO("Incognito"),
    FIRST_OPEN("First open"),
}

enum class RuleAction(val label: String) {
    PAGE_THEME("Page theme"),
    APP_THEME("App theme"),
    NIGHT_FILTER("Night filter"),
    EXTRA_DIM("Extra dim"),
    FONT("Font"),
    FONT_SIZE("Font size"),
    LINE_HEIGHT("Line height"),
    WORD_WRAP("Word wrap"),
    LINE_NUMBERS("Line numbers"),
    PDF_MODE("PDF view"),
    MD_RENDERED("Markdown view"),
    CSV_TABLE("CSV view"),
    FOCUS_MODE("Focus mode"),
    AUTO_SCROLL("Auto-scroll"),
    AUTO_SCROLL_SPEED("Auto-scroll speed"),
    TTS_SLEEP_MINUTES("TTS sleep timer"),
    KEEP_SCREEN_ON("Keep screen on"),
}

enum class DayScope(val label: String) {
    ANY("Any day"),
    WEEKDAY("Weekdays"),
    WEEKEND("Weekends"),
}

enum class BatteryMode(val label: String) {
    LOW("At or below"),
    CHARGING("Charging"),
    NOT_CHARGING("Not charging"),
}

/**
 * One custom "When → Then" rule. Only the fields relevant to the selected [trigger] and
 * [action] are read at evaluation time; the rest keep harmless defaults so JSON stays simple.
 */
data class AutomationRule(
    val id: String,
    val name: String = "",
    val enabled: Boolean = true,
    val trigger: RuleTrigger = RuleTrigger.FORMAT,
    val formatGroup: String = FormatGroup.TEXT.name,
    val extension: String = "",
    val pattern: String = "",
    val minSizeMb: Int = 0,
    val maxSizeMb: Int = 0,
    val startHour: Int = 22,
    val endHour: Int = 6,
    val dayScope: DayScope = DayScope.ANY,
    val batteryMode: BatteryMode = BatteryMode.LOW,
    val batteryPercent: Int = 20,
    val action: RuleAction = RuleAction.NIGHT_FILTER,
    val numberValue: Int = 30,
    val textValue: String = "",
    val boolValue: Boolean = true,
    /**
     * Multi-condition "When" list (v1.7). When non-empty, [conditionMatch] combines the
     * conditions and the legacy [trigger] fields are ignored; an empty list keeps the exact
     * v1.6 single-trigger behaviour so old JSON and rules stay valid.
     */
    val conditions: List<RuleCondition> = emptyList(),
    val conditionMatch: ConditionMatch = ConditionMatch.ALL,
) {
    val displayName: String get() = name.ifBlank { AutomationEngine.ruleSummary(this) }
}

/** Runtime overrides layered over persisted/base reader preferences without saving back to disk. */
data class AutomationOverrides(
    val pageTheme: String? = null,
    val appTheme: AppTheme? = null,
    val nightFilter: Int? = null,
    val extraDim: Int? = null,
    val font: ReaderFont? = null,
    val fontSize: Float? = null,
    val lineHeight: Float? = null,
    val wordWrap: Boolean? = null,
    val lineNumbers: Boolean? = null,
    val pdfMode: String? = null,
    val pdfRendered: Boolean? = null,
    val mdRendered: Boolean? = null,
    val csvTable: Boolean? = null,
    val focusMode: Boolean? = null,
    val autoScroll: Boolean? = null,
    val autoScrollSpeed: Int? = null,
    val ttsSleepMinutes: Int? = null,
    val keepScreenOn: Boolean? = null,
) {
    val isEmpty: Boolean
        get() = pageTheme == null && appTheme == null && nightFilter == null && extraDim == null &&
            font == null && fontSize == null && lineHeight == null && wordWrap == null &&
            lineNumbers == null && pdfMode == null && pdfRendered == null && mdRendered == null &&
            csvTable == null && focusMode == null && autoScroll == null && autoScrollSpeed == null &&
            ttsSleepMinutes == null && keepScreenOn == null

    fun applyTo(base: ReaderPrefs): ReaderPrefs = base.copy(
        pageTheme = pageTheme ?: base.pageTheme,
        nightFilter = nightFilter ?: base.nightFilter,
        extraDim = extraDim ?: base.extraDim,
        font = font ?: base.font,
        fontSize = fontSize ?: base.fontSize,
        lineHeight = lineHeight ?: base.lineHeight,
        wordWrap = wordWrap ?: base.wordWrap,
        lineNumbers = lineNumbers ?: base.lineNumbers,
        pdfMode = pdfMode ?: base.pdfMode,
        pdfRendered = pdfRendered ?: base.pdfRendered,
        mdRendered = mdRendered ?: base.mdRendered,
        csvTable = csvTable ?: base.csvTable,
        autoScrollSpeed = autoScrollSpeed ?: base.autoScrollSpeed,
        ttsSleepMinutes = ttsSleepMinutes ?: base.ttsSleepMinutes,
        keepScreenOn = keepScreenOn ?: base.keepScreenOn,
    )

    /** Drops fields the user manually adjusted during this reading session. */
    fun without(fields: Set<String>): AutomationOverrides {
        if (fields.isEmpty()) return this
        return copy(
            pageTheme = pageTheme.takeUnless { "pageTheme" in fields },
            appTheme = appTheme.takeUnless { "appTheme" in fields },
            nightFilter = nightFilter.takeUnless { "nightFilter" in fields },
            extraDim = extraDim.takeUnless { "extraDim" in fields },
            font = font.takeUnless { "font" in fields },
            fontSize = fontSize.takeUnless { "fontSize" in fields },
            lineHeight = lineHeight.takeUnless { "lineHeight" in fields },
            wordWrap = wordWrap.takeUnless { "wordWrap" in fields },
            lineNumbers = lineNumbers.takeUnless { "lineNumbers" in fields },
            pdfMode = pdfMode.takeUnless { "pdfMode" in fields },
            pdfRendered = pdfRendered.takeUnless { "pdfRendered" in fields },
            mdRendered = mdRendered.takeUnless { "mdRendered" in fields },
            csvTable = csvTable.takeUnless { "csvTable" in fields },
            focusMode = focusMode.takeUnless { "focusMode" in fields },
            autoScroll = autoScroll.takeUnless { "autoScroll" in fields },
            autoScrollSpeed = autoScrollSpeed.takeUnless { "autoScrollSpeed" in fields },
            ttsSleepMinutes = ttsSleepMinutes.takeUnless { "ttsSleepMinutes" in fields },
            keepScreenOn = keepScreenOn.takeUnless { "keepScreenOn" in fields },
        )
    }

    /** Names of overridden fields whose edited value differs from the automation value. */
    fun editedFields(base: ReaderPrefs, edited: ReaderPrefs): Set<String> {
        val effective = applyTo(base)
        val out = LinkedHashSet<String>()
        if (pageTheme != null && edited.pageTheme != effective.pageTheme) out += "pageTheme"
        if (nightFilter != null && edited.nightFilter != effective.nightFilter) out += "nightFilter"
        if (extraDim != null && edited.extraDim != effective.extraDim) out += "extraDim"
        if (font != null && edited.font != effective.font) out += "font"
        if (fontSize != null && edited.fontSize != effective.fontSize) out += "fontSize"
        if (lineHeight != null && edited.lineHeight != effective.lineHeight) out += "lineHeight"
        if (wordWrap != null && edited.wordWrap != effective.wordWrap) out += "wordWrap"
        if (lineNumbers != null && edited.lineNumbers != effective.lineNumbers) out += "lineNumbers"
        if (pdfMode != null && edited.pdfMode != effective.pdfMode) out += "pdfMode"
        if (pdfRendered != null && edited.pdfRendered != effective.pdfRendered) out += "pdfRendered"
        if (mdRendered != null && edited.mdRendered != effective.mdRendered) out += "mdRendered"
        if (csvTable != null && edited.csvTable != effective.csvTable) out += "csvTable"
        if (autoScrollSpeed != null && edited.autoScrollSpeed != effective.autoScrollSpeed) out += "autoScrollSpeed"
        if (ttsSleepMinutes != null && edited.ttsSleepMinutes != effective.ttsSleepMinutes) out += "ttsSleepMinutes"
        if (keepScreenOn != null && edited.keepScreenOn != effective.keepScreenOn) out += "keepScreenOn"
        return out
    }
}

/** Final automation decision for one opening/context, with plain-language explanations. */
data class AutomationResolution(
    val overrides: AutomationOverrides = AutomationOverrides(),
    val reasons: List<String> = emptyList(),
    val matchedRuleIds: List<String> = emptyList(),
    val nightActive: Boolean = false,
    val batteryNotice: String? = null,
    val forcedIncognito: Boolean = false,
    val autoBookmarkOnClose: Boolean = false,
    val autoTtsEpub: Boolean = false,
    val autoTtsEpubSleepMinutes: Int = 0,
)

/**
 * Pure, deterministic automation evaluation: auto-night → custom rules in order → reading flow
 * → battery-aware safety. No Android framework types are referenced so JVM tests can pin time
 * and battery state.
 */
object AutomationEngine {

    private const val DAY_MS = 86_400_000L

    fun isWeekend(dayOfWeek: Int): Boolean =
        dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY

    fun hourInRange(startHour: Int, endHour: Int, hour: Int): Boolean {
        val start = ((startHour % 24) + 24) % 24
        val end = ((endHour % 24) + 24) % 24
        if (start == end) return false
        val h = ((hour % 24) + 24) % 24
        return if (start > end) h >= start || h < end else h in start until end
    }

    fun isAutoNightActive(settings: AppSettings, dayOfWeek: Int, hour: Int): Boolean {
        if (!settings.autoNight) return false
        val useWeekend = settings.nightWeekendSeparate && isWeekend(dayOfWeek)
        val start = if (useWeekend) settings.nightWeekendStartHour else settings.nightStartHour
        val end = if (useWeekend) settings.nightWeekendEndHour else settings.nightEndHour
        return hourInRange(start, end, hour)
    }

    /** Hours displayed for the active schedule on [dayOfWeek] (used by UI and preview). */
    fun nightHoursFor(settings: AppSettings, dayOfWeek: Int): Pair<Int, Int> =
        if (settings.nightWeekendSeparate && isWeekend(dayOfWeek)) {
            settings.nightWeekendStartHour to settings.nightWeekendEndHour
        } else {
            settings.nightStartHour to settings.nightEndHour
        }

    fun lockScheduleActive(settings: AppSettings, dayOfWeek: Int, hour: Int): Boolean =
        settings.lockScheduleEnabled && hourInRange(settings.lockStartHour, settings.lockEndHour, hour)

    /**
     * Stable identifier for the lock-schedule window containing [timeMillis], or null when the
     * schedule is off or inactive. Same-day windows use local midnight; windows that wrap past
     * midnight use the midnight of the evening they started, so one unlock covers the whole
     * night without re-locking at 00:00 and the next evening locks again.
     */
    fun lockScheduleWindowKey(settings: AppSettings, timeMillis: Long): Long? {
        if (!settings.lockScheduleEnabled) return null
        val cal = Calendar.getInstance().apply { timeInMillis = timeMillis }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        if (!hourInRange(settings.lockStartHour, settings.lockEndHour, hour)) return null
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val midnight = cal.timeInMillis
        if (settings.lockStartHour > settings.lockEndHour && hour < settings.lockEndHour) {
            cal.add(Calendar.DAY_OF_YEAR, -1)
            return cal.timeInMillis
        }
        return midnight
    }

    fun extensionOf(fileName: String): String {
        val clean = fileName.substringAfterLast('/').substringAfterLast('\\')
        val dot = clean.lastIndexOf('.')
        return if (dot >= 0 && dot < clean.length - 1) clean.substring(dot + 1).lowercase() else ""
    }

    /**
     * Case-insensitive match: a pattern with `*` or `?` is an anchored glob, anything else is a
     * substring match (so "private" matches "/private/docs/report.txt").
     */
    fun matchesPattern(pattern: String, value: String): Boolean {
        val p = pattern.trim()
        if (p.isEmpty() || value.isEmpty()) return false
        if ('*' in p || '?' in p) {
            val regex = buildString {
                append('^')
                for (c in p) {
                    when (c) {
                        '*' -> append(".*")
                        '?' -> append('.')
                        else -> append(Regex.escape(c.toString()))
                    }
                }
                append('$')
            }
            return runCatching { Regex(regex, RegexOption.IGNORE_CASE).matches(value) }.getOrDefault(false)
        }
        return value.contains(p, ignoreCase = true)
    }

    fun shouldForceIncognito(
        settings: AppSettings,
        formatGroup: String?,
        fileName: String,
        uri: String = "",
    ): Boolean {
        if (settings.incognito) return true
        val group = formatGroup?.trim().orEmpty()
        if (group.isNotEmpty() && settings.incognitoFormats.any { it.equals(group, ignoreCase = true) }) return true
        return settings.incognitoPathPatterns.any { pattern ->
            matchesPattern(pattern, fileName) || (uri.isNotBlank() && matchesPattern(pattern, uri))
        }
    }

    fun triggersMatch(rule: AutomationRule, ctx: AutomationContext): Boolean = when (rule.trigger) {
        RuleTrigger.FORMAT -> {
            val wanted = rule.formatGroup.trim()
            wanted.isEmpty() || wanted.equals(ctx.formatGroup?.name, ignoreCase = true)
        }
        RuleTrigger.EXTENSION -> {
            val exts = rule.extension.split(',', ';', ' ', '\n')
                .map { it.trim().removePrefix(".").lowercase() }
                .filter { it.isNotEmpty() }
            exts.isNotEmpty() && extensionOf(ctx.fileName) in exts
        }
        RuleTrigger.FILENAME -> matchesPattern(rule.pattern, ctx.fileName)
        RuleTrigger.FILE_SIZE -> {
            if (ctx.sizeBytes < 0) false
            else {
                val min = rule.minSizeMb.coerceAtLeast(0)
                val max = rule.maxSizeMb.coerceAtLeast(0)
                val lowerOk = min == 0 || ctx.sizeBytes >= min.toLong() * 1024L * 1024L
                val upperOk = max == 0 || ctx.sizeBytes <= max.toLong() * 1024L * 1024L
                lowerOk && upperOk
            }
        }
        RuleTrigger.TIME_WINDOW -> {
            val dayOk = when (rule.dayScope) {
                DayScope.ANY -> true
                DayScope.WEEKDAY -> !isWeekend(ctx.dayOfWeek)
                DayScope.WEEKEND -> isWeekend(ctx.dayOfWeek)
            }
            dayOk && hourInRange(rule.startHour, rule.endHour, ctx.hour)
        }
        RuleTrigger.BATTERY -> {
            val pct = ctx.battery.percent ?: return false
            when (rule.batteryMode) {
                BatteryMode.LOW -> !ctx.battery.charging && pct <= rule.batteryPercent.coerceIn(0, 100)
                BatteryMode.CHARGING -> ctx.battery.charging
                BatteryMode.NOT_CHARGING -> !ctx.battery.charging
            }
        }
        RuleTrigger.INCOGNITO -> ctx.incognito
        RuleTrigger.FIRST_OPEN -> ctx.firstOpen
    }

    /** Evaluates one [RuleCondition] from a multi-condition rule against [ctx]. */
    fun conditionMatches(condition: RuleCondition, ctx: AutomationContext): Boolean =
        triggersMatch(conditionToRule(condition), ctx)

    /**
     * Full "When" test for a rule: multi-condition rules combine their [RuleCondition] list with
     * [AutomationRule.conditionMatch]; legacy rules (empty conditions) use [triggersMatch].
     */
    fun ruleMatches(rule: AutomationRule, ctx: AutomationContext): Boolean {
        if (rule.conditions.isEmpty()) return triggersMatch(rule, ctx)
        return when (rule.conditionMatch) {
            ConditionMatch.ALL -> rule.conditions.all { conditionMatches(it, ctx) }
            ConditionMatch.ANY -> rule.conditions.any { conditionMatches(it, ctx) }
        }
    }

    /** True when the file is a "long book" for the reading-flow thresholds. */
    fun qualifiesAsLongFile(settings: AppSettings, sizeBytes: Long): Boolean {
        val minKb = settings.longBookMinKb.coerceAtLeast(0)
        if (minKb == 0) return true
        if (sizeBytes < 0) return false
        return sizeBytes >= minKb.toLong() * 1024L
    }

    fun resolve(settings: AppSettings, ctx: AutomationContext): AutomationResolution {
        val b = Builder()
        var nightActive = false
        var batteryNotice: String? = null

        // 1. Auto-night schedule.
        if (isAutoNightActive(settings, ctx.dayOfWeek, ctx.hour)) {
            nightActive = true
            val (start, end) = nightHoursFor(settings, ctx.dayOfWeek)
            if (settings.nightFilterPercent > 0) {
                b.nightFilter = settings.nightFilterPercent.coerceIn(0, 100)
            }
            if (settings.nightPageTheme.isNotBlank()) b.pageTheme = settings.nightPageTheme
            if (settings.nightAppTheme.isNotBlank()) {
                b.appTheme = AppTheme.fromSaved(settings.nightAppTheme)
            }
            if (settings.nightExtraDim > 0) b.extraDim = settings.nightExtraDim.coerceIn(0, 100)
            b.reason("Auto-night (${two(start)}:00 → ${two(end)}:00)")
        }

        // 2. Custom rules in listed order; later matching rules win.
        for (rule in settings.rules) {
            if (!rule.enabled) continue
            if (!ruleMatches(rule, ctx)) continue
            b.applyRule(rule, ctx)
            b.matchedRuleIds += rule.id
            b.reason("Rule “${rule.displayName}”")
        }

        // 3. Reading-flow automation for long files.
        val longFile = qualifiesAsLongFile(settings, ctx.sizeBytes)
        if (longFile) {
            if (settings.autoFocusMode) {
                b.focusMode = true
                b.reason("Reading flow: Focus mode")
            }
            if (settings.autoKeepScreenOn) {
                b.keepScreenOn = true
                b.reason("Reading flow: Keep screen on")
            }
            if (settings.autoScrollOnOpen) {
                b.autoScroll = true
                b.reason("Reading flow: Auto-scroll")
            }
        }

        // 4. Battery-aware safety.
        if (settings.batteryAware) {
            val pct = ctx.battery.percent
            if (pct != null) {
                if (ctx.battery.charging) {
                    b.keepScreenOn = true
                    batteryNotice = "Charging · keep screen on"
                    b.reason("Battery-aware: charging — keep screen on")
                } else if (pct <= settings.batteryLowPercent.coerceIn(0, 100)) {
                    val dim = settings.batteryLowDim.coerceIn(0, 100)
                    b.extraDim = maxOf(b.extraDim ?: 0, dim)
                    b.pageTheme = "amoled"
                    b.appTheme = AppTheme.BLACK
                    b.autoScroll = false
                    batteryNotice = "Low battery · $pct% — extra dim + AMOLED, auto-scroll paused"
                    b.reason("Battery-aware: ${pct}% ≤ ${settings.batteryLowPercent}% — extra dim, AMOLED page & chrome, auto-scroll paused")
                }
            }
        }

        // 5. Privacy forcing and reading-flow extras.
        val forcedIncognito = shouldForceIncognito(
            settings,
            ctx.formatGroup?.name,
            ctx.fileName,
            ctx.uri,
        )
        if (forcedIncognito) {
            val why = when {
                settings.incognito -> "Incognito is on"
                ctx.formatGroup != null && settings.incognitoFormats.any { it.equals(ctx.formatGroup.name, ignoreCase = true) } ->
                    "Incognito forced for ${ctx.formatGroup.label}"
                else -> "Incognito forced by folder/path rule"
            }
            b.reason(why)
        }
        val autoTtsEpub = settings.autoTtsEpub && ctx.formatGroup == FormatGroup.EPUB
        if (autoTtsEpub) {
            b.reason("Reading flow: read-aloud starts for EPUB with ${settings.autoTtsEpubSleepMinutes.coerceIn(0, 180)} min sleep timer")
        }
        if (settings.autoBookmarkOnClose) b.reason("Reading flow: bookmark added on close")

        return AutomationResolution(
            overrides = b.build(),
            reasons = b.reasons,
            matchedRuleIds = b.matchedRuleIds,
            nightActive = nightActive,
            batteryNotice = batteryNotice,
            forcedIncognito = forcedIncognito,
            autoBookmarkOnClose = settings.autoBookmarkOnClose,
            autoTtsEpub = autoTtsEpub,
            autoTtsEpubSleepMinutes = if (autoTtsEpub) settings.autoTtsEpubSleepMinutes.coerceIn(0, 180) else 0,
        )
    }

    /** Effective app chrome theme for the current time/battery and optional active reader rule. */
    fun chromeTheme(
        settings: AppSettings,
        dayOfWeek: Int,
        hour: Int,
        battery: BatteryState = BatteryState(),
        readerOverride: AppTheme? = null,
    ): AppTheme {
        var theme = settings.appTheme
        if (isAutoNightActive(settings, dayOfWeek, hour) && settings.nightAppTheme.isNotBlank()) {
            theme = AppTheme.fromSaved(settings.nightAppTheme)
        }
        if (settings.batteryAware) {
            val pct = battery.percent
            if (pct != null && !battery.charging && pct <= settings.batteryLowPercent.coerceIn(0, 100)) {
                theme = AppTheme.BLACK
            }
        }
        if (readerOverride != null) theme = readerOverride
        return theme
    }

    /**
     * Merges a user edit (made against the automation-overlaid prefs) back into the persisted
     * base without baking runtime-only automations into per-file settings. If the user changed
     * an overridden field away from its automation value, the explicit choice is kept.
     */
    fun applyUserEdit(base: ReaderPrefs, overrides: AutomationOverrides, edited: ReaderPrefs): ReaderPrefs {
        val effective = overrides.applyTo(base)
        return edited.copy(
            pageTheme = if (overrides.pageTheme != null && edited.pageTheme == effective.pageTheme) base.pageTheme else edited.pageTheme,
            nightFilter = if (overrides.nightFilter != null && edited.nightFilter == effective.nightFilter) base.nightFilter else edited.nightFilter,
            extraDim = if (overrides.extraDim != null && edited.extraDim == effective.extraDim) base.extraDim else edited.extraDim,
            font = if (overrides.font != null && edited.font == effective.font) base.font else edited.font,
            fontSize = if (overrides.fontSize != null && edited.fontSize == effective.fontSize) base.fontSize else edited.fontSize,
            lineHeight = if (overrides.lineHeight != null && edited.lineHeight == effective.lineHeight) base.lineHeight else edited.lineHeight,
            wordWrap = if (overrides.wordWrap != null && edited.wordWrap == effective.wordWrap) base.wordWrap else edited.wordWrap,
            lineNumbers = if (overrides.lineNumbers != null && edited.lineNumbers == effective.lineNumbers) base.lineNumbers else edited.lineNumbers,
            pdfMode = if (overrides.pdfMode != null && edited.pdfMode == effective.pdfMode) base.pdfMode else edited.pdfMode,
            pdfRendered = if (overrides.pdfRendered != null && edited.pdfRendered == effective.pdfRendered) base.pdfRendered else edited.pdfRendered,
            mdRendered = if (overrides.mdRendered != null && edited.mdRendered == effective.mdRendered) base.mdRendered else edited.mdRendered,
            csvTable = if (overrides.csvTable != null && edited.csvTable == effective.csvTable) base.csvTable else edited.csvTable,
            autoScrollSpeed = if (overrides.autoScrollSpeed != null && edited.autoScrollSpeed == effective.autoScrollSpeed) base.autoScrollSpeed else edited.autoScrollSpeed,
            ttsSleepMinutes = if (overrides.ttsSleepMinutes != null && edited.ttsSleepMinutes == effective.ttsSleepMinutes) base.ttsSleepMinutes else edited.ttsSleepMinutes,
            keepScreenOn = if (overrides.keepScreenOn != null && edited.keepScreenOn == effective.keepScreenOn) base.keepScreenOn else edited.keepScreenOn,
        )
    }

    // ---------- Human summaries ----------

    fun ruleSummary(rule: AutomationRule): String = "When ${conditionsSummary(rule)} → ${actionSummary(rule)}"

    /** Human "When" text: joined conditions for multi-condition rules, else the legacy trigger. */
    fun conditionsSummary(rule: AutomationRule): String =
        if (rule.conditions.isEmpty()) triggerSummary(rule)
        else rule.conditions.joinToString(rule.conditionMatch.joiner) { conditionSummary(it) }

    fun conditionSummary(condition: RuleCondition): String = triggerSummary(conditionToRule(condition))

    fun triggerSummary(rule: AutomationRule): String = when (rule.trigger) {
        RuleTrigger.FORMAT -> {
            val group = FormatGroup.entries.firstOrNull { it.name.equals(rule.formatGroup, ignoreCase = true) }
            "format is ${group?.label ?: rule.formatGroup.ifBlank { "any" }}"
        }
        RuleTrigger.EXTENSION -> "extension is ${rule.extension.ifBlank { "…" }}"
        RuleTrigger.FILENAME -> "filename matches “${rule.pattern.ifBlank { "…" }}”"
        RuleTrigger.FILE_SIZE -> when {
            rule.minSizeMb > 0 && rule.maxSizeMb > 0 -> "size is ${rule.minSizeMb}–${rule.maxSizeMb} MB"
            rule.minSizeMb > 0 -> "size is at least ${rule.minSizeMb} MB"
            rule.maxSizeMb > 0 -> "size is at most ${rule.maxSizeMb} MB"
            else -> "has any file size"
        }
        RuleTrigger.TIME_WINDOW -> {
            val days = when (rule.dayScope) {
                DayScope.ANY -> ""
                DayScope.WEEKDAY -> "weekdays "
                DayScope.WEEKEND -> "weekends "
            }
            "${days}between ${two(rule.startHour)}:00 and ${two(rule.endHour)}:00"
        }
        RuleTrigger.BATTERY -> when (rule.batteryMode) {
            BatteryMode.LOW -> "battery is ${rule.batteryPercent}% or lower"
            BatteryMode.CHARGING -> "device is charging"
            BatteryMode.NOT_CHARGING -> "device is on battery"
        }
        RuleTrigger.INCOGNITO -> "incognito is on"
        RuleTrigger.FIRST_OPEN -> "the file opens for the first time"
    }

    fun actionSummary(rule: AutomationRule): String = when (rule.action) {
        RuleAction.PAGE_THEME -> "page theme ${themeLabel(rule.textValue)}"
        RuleAction.APP_THEME -> "app theme ${AppTheme.fromSaved(rule.textValue).label}"
        RuleAction.NIGHT_FILTER -> "night filter ${rule.numberValue.coerceIn(0, 100)}%"
        RuleAction.EXTRA_DIM -> "extra dim ${rule.numberValue.coerceIn(0, 100)}%"
        RuleAction.FONT -> {
            val font = ReaderFont.entries.firstOrNull { it.name.equals(rule.textValue, ignoreCase = true) } ?: ReaderFont.SERIF
            "font ${font.label}"
        }
        RuleAction.FONT_SIZE -> "font size ${rule.numberValue.coerceIn(9, 40)} sp"
        RuleAction.LINE_HEIGHT -> "line height ${formatTwo(rule.numberValue.coerceIn(100, 260) / 100f)}"
        RuleAction.WORD_WRAP -> "word wrap ${onOff(rule.boolValue)}"
        RuleAction.LINE_NUMBERS -> "line numbers ${onOff(rule.boolValue)}"
        RuleAction.PDF_MODE -> if (rule.textValue == "text") "PDF text view" else "PDF pages view"
        RuleAction.MD_RENDERED -> "Markdown ${if (rule.boolValue) "rendered" else "raw source"}"
        RuleAction.CSV_TABLE -> "CSV ${if (rule.boolValue) "table" else "raw source"}"
        RuleAction.FOCUS_MODE -> "focus mode ${onOff(rule.boolValue)}"
        RuleAction.AUTO_SCROLL -> "auto-scroll ${onOff(rule.boolValue)}"
        RuleAction.AUTO_SCROLL_SPEED -> "auto-scroll speed ${rule.numberValue.coerceIn(1, 5)}"
        RuleAction.TTS_SLEEP_MINUTES -> "TTS sleep timer ${rule.numberValue.coerceIn(0, 180)} min"
        RuleAction.KEEP_SCREEN_ON -> "keep screen on ${onOff(rule.boolValue)}"
    }

    private fun themeLabel(id: String): String = when (id) {
        "", "app" -> "Match app"
        else -> id.replaceFirstChar { it.uppercase() }
    }

    private fun onOff(value: Boolean): String = if (value) "on" else "off"

    private fun two(hour: Int): String {
        val h = ((hour % 24) + 24) % 24
        return h.toString().padStart(2, '0')
    }

    private fun formatTwo(value: Float): String = String.format(java.util.Locale.US, "%.2f", value)

    private class Builder {
        var pageTheme: String? = null
        var appTheme: AppTheme? = null
        var nightFilter: Int? = null
        var extraDim: Int? = null
        var font: ReaderFont? = null
        var fontSize: Float? = null
        var lineHeight: Float? = null
        var wordWrap: Boolean? = null
        var lineNumbers: Boolean? = null
        var pdfMode: String? = null
        var pdfRendered: Boolean? = null
        var mdRendered: Boolean? = null
        var csvTable: Boolean? = null
        var focusMode: Boolean? = null
        var autoScroll: Boolean? = null
        var autoScrollSpeed: Int? = null
        var ttsSleepMinutes: Int? = null
        var keepScreenOn: Boolean? = null
        val reasons = ArrayList<String>()
        val matchedRuleIds = ArrayList<String>()

        fun reason(text: String) {
            reasons += text
        }

        fun applyRule(rule: AutomationRule, ctx: AutomationContext) {
            when (rule.action) {
                RuleAction.PAGE_THEME -> if (rule.textValue.isNotBlank()) pageTheme = rule.textValue
                RuleAction.APP_THEME -> if (rule.textValue.isNotBlank()) appTheme = AppTheme.fromSaved(rule.textValue)
                RuleAction.NIGHT_FILTER -> nightFilter = rule.numberValue.coerceIn(0, 100)
                RuleAction.EXTRA_DIM -> extraDim = rule.numberValue.coerceIn(0, 100)
                RuleAction.FONT -> {
                    ReaderFont.entries.firstOrNull { it.name.equals(rule.textValue, ignoreCase = true) }?.let { font = it }
                }
                RuleAction.FONT_SIZE -> fontSize = rule.numberValue.coerceIn(9, 40).toFloat()
                RuleAction.LINE_HEIGHT -> lineHeight = rule.numberValue.coerceIn(100, 260) / 100f
                RuleAction.WORD_WRAP -> wordWrap = rule.boolValue
                RuleAction.LINE_NUMBERS -> lineNumbers = rule.boolValue
                RuleAction.PDF_MODE -> {
                    if (rule.textValue == "text") {
                        pdfMode = "text"
                    } else {
                        pdfMode = "pages"
                        pdfRendered = true
                    }
                }
                RuleAction.MD_RENDERED -> mdRendered = rule.boolValue
                RuleAction.CSV_TABLE -> csvTable = rule.boolValue
                RuleAction.FOCUS_MODE -> focusMode = rule.boolValue
                RuleAction.AUTO_SCROLL -> autoScroll = rule.boolValue
                RuleAction.AUTO_SCROLL_SPEED -> autoScrollSpeed = rule.numberValue.coerceIn(1, 5)
                RuleAction.TTS_SLEEP_MINUTES -> ttsSleepMinutes = rule.numberValue.coerceIn(0, 180)
                RuleAction.KEEP_SCREEN_ON -> keepScreenOn = rule.boolValue
            }
        }

        fun build(): AutomationOverrides = AutomationOverrides(
            pageTheme = pageTheme,
            appTheme = appTheme,
            nightFilter = nightFilter,
            extraDim = extraDim,
            font = font,
            fontSize = fontSize,
            lineHeight = lineHeight,
            wordWrap = wordWrap,
            lineNumbers = lineNumbers,
            pdfMode = pdfMode,
            pdfRendered = pdfRendered,
            mdRendered = mdRendered,
            csvTable = csvTable,
            focusMode = focusMode,
            autoScroll = autoScroll,
            autoScrollSpeed = autoScrollSpeed,
            ttsSleepMinutes = ttsSleepMinutes,
            keepScreenOn = keepScreenOn,
        )
    }
}

/** Pure selection logic for recents cleanup, content-index pruning and backup reminders. */
data class DatedItem(
    val key: String,
    val timestamp: Long,
    val keep: Boolean = false,
)

object CleanupLogic {
    private const val DAY_MS = 86_400_000L

    /**
     * Keys to remove: expired entries (older than [maxAgeDays], unless [DatedItem.keep]) plus the
     * oldest entries beyond [maxEntries]. Non-positive limits disable that criterion.
     */
    fun staleKeys(items: List<DatedItem>, now: Long, maxAgeDays: Int, maxEntries: Int = Int.MAX_VALUE): Set<String> {
        val remove = LinkedHashSet<String>()
        if (maxAgeDays > 0) {
            val cutoff = now - maxAgeDays * DAY_MS
            items.forEach { item ->
                if (!item.keep && item.timestamp < cutoff) remove += item.key
            }
        }
        if (maxEntries > 0 && maxEntries != Int.MAX_VALUE) {
            // Kept (favorite) items are never trimmed and do not consume the entry budget.
            val remaining = items.filter { it.key !in remove && !it.keep }.sortedByDescending { it.timestamp }
            remaining.drop(maxEntries).forEach { remove += it.key }
        }
        return remove
    }

    fun backupDue(lastBackupAt: Long, intervalDays: Int, now: Long): Boolean {
        if (intervalDays <= 0) return false
        if (lastBackupAt <= 0L) return true
        return now - lastBackupAt >= intervalDays * DAY_MS
    }
}
