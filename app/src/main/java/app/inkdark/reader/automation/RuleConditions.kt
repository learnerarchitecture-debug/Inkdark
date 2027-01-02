package app.inkdark.reader.automation

import app.inkdark.reader.core.FormatGroup
import java.util.UUID

/** How a rule's [AutomationRule.conditions] list is combined during evaluation. */
enum class ConditionMatch(val label: String, val joiner: String) {
    ALL("Match all", " and "),
    ANY("Match any", " or "),
}

/**
 * One condition inside a multi-condition rule. Mirrors the legacy single-trigger fields so the
 * existing matchers can evaluate it unchanged; a rule with an empty [AutomationRule.conditions]
 * list keeps using its own legacy trigger fields (v1.6 JSON stays valid).
 */
data class RuleCondition(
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
)

/** Wraps a condition as a throwaway rule so the legacy trigger matcher can evaluate it. */
fun conditionToRule(condition: RuleCondition): AutomationRule = AutomationRule(
    id = "",
    trigger = condition.trigger,
    formatGroup = condition.formatGroup,
    extension = condition.extension,
    pattern = condition.pattern,
    minSizeMb = condition.minSizeMb,
    maxSizeMb = condition.maxSizeMb,
    startHour = condition.startHour,
    endHour = condition.endHour,
    dayScope = condition.dayScope,
    batteryMode = condition.batteryMode,
    batteryPercent = condition.batteryPercent,
)

/** One enabled rule setting the same field to a different value than another. */
data class RuleConflict(
    val field: String,
    val ruleNames: List<String>,
    val values: List<String>,
)

/** Per-rule evaluation detail for the "rule health" inspector. */
data class RuleTrace(
    val ruleId: String,
    val ruleName: String,
    val enabled: Boolean,
    val matched: Boolean,
    val conditionResults: List<Boolean>,
    val sets: String,
)

data class RuleAnalysis(
    val traces: List<RuleTrace>,
    val conflicts: List<RuleConflict>,
)

/**
 * Pure rule inspection: which rules match a context, which conditions matched, and which enabled
 * rules fight over the same setting (the later rule in list order wins, matching
 * [AutomationEngine.resolve]). No Android types, so JVM tests can pin the clock and battery.
 */
object RuleDiagnostics {

    /** The value a rule's action writes, used to spot conflicts between rules. */
    fun actionValue(rule: AutomationRule): String = when (rule.action) {
        RuleAction.PAGE_THEME, RuleAction.APP_THEME, RuleAction.FONT, RuleAction.PDF_MODE ->
            rule.textValue.ifBlank { "default" }
        RuleAction.NIGHT_FILTER, RuleAction.EXTRA_DIM, RuleAction.FONT_SIZE,
        RuleAction.LINE_HEIGHT, RuleAction.AUTO_SCROLL_SPEED, RuleAction.TTS_SLEEP_MINUTES ->
            rule.numberValue.toString()
        RuleAction.WORD_WRAP, RuleAction.LINE_NUMBERS, RuleAction.MD_RENDERED,
        RuleAction.CSV_TABLE, RuleAction.FOCUS_MODE, RuleAction.AUTO_SCROLL,
        RuleAction.KEEP_SCREEN_ON -> rule.boolValue.toString()
    }

    /** Enabled rules that set the same field to different values; later rules win at runtime. */
    fun conflictsAmong(rules: List<AutomationRule>): List<RuleConflict> {
        val byField = LinkedHashMap<String, MutableList<AutomationRule>>()
        for (rule in rules) {
            if (!rule.enabled) continue
            byField.getOrPut(rule.action.label) { mutableListOf() } += rule
        }
        val out = ArrayList<RuleConflict>()
        for ((field, group) in byField) {
            if (group.size < 2) continue
            val distinct = group.map { actionValue(it) }.distinct()
            if (distinct.size > 1) {
                out += RuleConflict(
                    field = field,
                    ruleNames = group.map { it.displayName },
                    values = group.map { actionValue(it) },
                )
            }
        }
        return out
    }

    fun analyze(rules: List<AutomationRule>, ctx: AutomationContext): RuleAnalysis {
        val traces = rules.map { rule ->
            RuleTrace(
                ruleId = rule.id,
                ruleName = rule.displayName,
                enabled = rule.enabled,
                matched = rule.enabled && AutomationEngine.ruleMatches(rule, ctx),
                conditionResults = rule.conditions.map { AutomationEngine.conditionMatches(it, ctx) },
                sets = AutomationEngine.actionSummary(rule),
            )
        }
        return RuleAnalysis(traces = traces, conflicts = conflictsAmong(rules))
    }
}

/**
 * Ready-made rule pairs/single rules users can add in one tap. Each build() mints fresh ids so
 * adding the same preset twice never collides.
 */
data class RulePreset(
    val id: String,
    val title: String,
    val detail: String,
    val build: () -> List<AutomationRule>,
)

object RulePresets {

    private fun rule(
        trigger: RuleTrigger,
        action: RuleAction,
        numberValue: Int = 30,
        textValue: String = "",
        boolValue: Boolean = true,
        conditions: List<RuleCondition> = emptyList(),
        conditionMatch: ConditionMatch = ConditionMatch.ALL,
        startHour: Int = 22,
        endHour: Int = 6,
        minSizeMb: Int = 0,
        dayScope: DayScope = DayScope.ANY,
        batteryMode: BatteryMode = BatteryMode.LOW,
        batteryPercent: Int = 20,
    ): AutomationRule = AutomationRule(
        id = UUID.randomUUID().toString(),
        trigger = trigger,
        action = action,
        numberValue = numberValue,
        textValue = textValue,
        boolValue = boolValue,
        conditions = conditions,
        conditionMatch = conditionMatch,
        startHour = startHour,
        endHour = endHour,
        minSizeMb = minSizeMb,
        dayScope = dayScope,
        batteryMode = batteryMode,
        batteryPercent = batteryPercent,
    )

    val presets: List<RulePreset> = listOf(
        RulePreset(
            id = "night-reading",
            title = "Cozy night",
            detail = "Between 22:00 and 06:00: warm night filter plus an AMOLED page for dark-room reading.",
            build = {
                listOf(
                    rule(RuleTrigger.TIME_WINDOW, RuleAction.NIGHT_FILTER, numberValue = 45),
                    rule(RuleTrigger.TIME_WINDOW, RuleAction.PAGE_THEME, textValue = "amoled"),
                )
            },
        ),
        RulePreset(
            id = "long-pdf-focus",
            title = "Focus on long PDFs",
            detail = "PDFs of 2 MB or more open in focus mode with the screen kept on.",
            build = {
                val conditions = listOf(
                    RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.PDF.name),
                    RuleCondition(trigger = RuleTrigger.FILE_SIZE, minSizeMb = 2),
                )
                listOf(
                    rule(RuleTrigger.FORMAT, RuleAction.FOCUS_MODE, conditions = conditions, boolValue = true),
                    rule(RuleTrigger.FORMAT, RuleAction.KEEP_SCREEN_ON, conditions = conditions, boolValue = true),
                )
            },
        ),
        RulePreset(
            id = "battery-saver-look",
            title = "Battery saver look",
            detail = "At 20% or lower on battery: extra dim and an AMOLED page to stretch the charge.",
            build = {
                listOf(
                    rule(RuleTrigger.BATTERY, RuleAction.EXTRA_DIM, numberValue = 55, batteryPercent = 20),
                    rule(RuleTrigger.BATTERY, RuleAction.PAGE_THEME, textValue = "amoled", batteryPercent = 20),
                )
            },
        ),
        RulePreset(
            id = "weekday-work-docs",
            title = "Weekday work docs",
            detail = "Word/ODT files opened 08:00–18:00 on weekdays get a light dim for contrast.",
            build = {
                listOf(
                    rule(
                        trigger = RuleTrigger.FORMAT,
                        action = RuleAction.EXTRA_DIM,
                        numberValue = 15,
                        conditions = listOf(
                            RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.WORD.name),
                            RuleCondition(
                                trigger = RuleTrigger.TIME_WINDOW,
                                startHour = 8,
                                endHour = 18,
                                dayScope = DayScope.WEEKDAY,
                            ),
                        ),
                        conditionMatch = ConditionMatch.ALL,
                    ),
                )
            },
        ),
        RulePreset(
            id = "evening-markdown",
            title = "Evening Markdown",
            detail = "Markdown after 18:00 switches to serif at a calmer line height.",
            build = {
                listOf(
                    rule(
                        trigger = RuleTrigger.TIME_WINDOW,
                        action = RuleAction.FONT,
                        textValue = "SERIF",
                        startHour = 18,
                        endHour = 23,
                    ),
                    rule(
                        trigger = RuleTrigger.TIME_WINDOW,
                        action = RuleAction.LINE_HEIGHT,
                        numberValue = 160,
                        startHour = 18,
                        endHour = 23,
                        conditions = listOf(
                            RuleCondition(
                                trigger = RuleTrigger.TIME_WINDOW,
                                startHour = 18,
                                endHour = 23,
                            ),
                            RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.MARKDOWN.name),
                        ),
                        conditionMatch = ConditionMatch.ALL,
                    ),
                )
            },
        ),
        RulePreset(
            id = "charging-desk",
            title = "Charging desk mode",
            detail = "Plugged in? Keep the screen on for desk reading.",
            build = {
                listOf(
                    rule(
                        trigger = RuleTrigger.BATTERY,
                        action = RuleAction.KEEP_SCREEN_ON,
                        batteryMode = BatteryMode.CHARGING,
                        boolValue = true,
                    ),
                )
            },
        ),
    )
}
