package app.inkdark.reader.automation

import app.inkdark.reader.core.FormatGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class RuleConditionsTest {

    private val ctx = AutomationContext(
        formatGroup = FormatGroup.TEXT,
        fileName = "report-2026.txt",
        sizeBytes = 3 * 1024 * 1024,
        hour = 23,
        dayOfWeek = Calendar.WEDNESDAY,
    )

    @Test
    fun `empty conditions fall back to the legacy single trigger`() {
        val rule = AutomationRule(
            id = "r1",
            trigger = RuleTrigger.FORMAT,
            formatGroup = FormatGroup.TEXT.name,
        )
        assertTrue(AutomationEngine.ruleMatches(rule, ctx))
        val other = rule.copy(formatGroup = FormatGroup.PDF.name)
        assertFalse(AutomationEngine.ruleMatches(other, ctx))
    }

    @Test
    fun `all-conditions rule matches only when every condition matches`() {
        val rule = AutomationRule(
            id = "r1",
            conditions = listOf(
                RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.TEXT.name),
                RuleCondition(trigger = RuleTrigger.FILENAME, pattern = "*report*"),
                RuleCondition(trigger = RuleTrigger.FILE_SIZE, minSizeMb = 2),
            ),
            conditionMatch = ConditionMatch.ALL,
        )
        assertTrue(AutomationEngine.ruleMatches(rule, ctx))
        val mismatch = rule.copy(
            conditions = rule.conditions + RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.CSV.name),
        )
        assertFalse(AutomationEngine.ruleMatches(mismatch, ctx))
    }

    @Test
    fun `any-conditions rule matches when one condition matches`() {
        val rule = AutomationRule(
            id = "r1",
            conditions = listOf(
                RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.CSV.name),
                RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.TEXT.name),
            ),
            conditionMatch = ConditionMatch.ANY,
        )
        assertTrue(AutomationEngine.ruleMatches(rule, ctx))
        val none = rule.copy(
            conditions = listOf(RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.CSV.name)),
            conditionMatch = ConditionMatch.ANY,
        )
        assertFalse(AutomationEngine.ruleMatches(none, ctx))
    }

    @Test
    fun `condition matching honours time windows and battery like the legacy trigger`() {
        val night = AutomationRule(
            id = "r1",
            conditions = listOf(
                RuleCondition(trigger = RuleTrigger.TIME_WINDOW, startHour = 22, endHour = 6),
            ),
        )
        assertTrue(AutomationEngine.ruleMatches(night, ctx))
        val daytime = ctx.copy(hour = 12)
        assertFalse(AutomationEngine.ruleMatches(night, daytime))

        val lowBattery = AutomationRule(
            id = "r2",
            conditions = listOf(
                RuleCondition(trigger = RuleTrigger.BATTERY, batteryMode = BatteryMode.LOW, batteryPercent = 20),
            ),
        )
        assertTrue(AutomationEngine.ruleMatches(lowBattery, ctx.copy(battery = BatteryState(percent = 10))))
        assertFalse(AutomationEngine.ruleMatches(lowBattery, ctx.copy(battery = BatteryState(percent = 80))))
    }

    @Test
    fun `rule summaries join conditions with the match mode`() {
        val all = AutomationRule(
            id = "r1",
            conditions = listOf(
                RuleCondition(trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.TEXT.name),
                RuleCondition(trigger = RuleTrigger.FILENAME, pattern = "report"),
            ),
            conditionMatch = ConditionMatch.ALL,
        )
        assertTrue(AutomationEngine.ruleSummary(all).contains(" and "))
        val any = all.copy(conditionMatch = ConditionMatch.ANY)
        assertTrue(AutomationEngine.ruleSummary(any).contains(" or "))
    }

    @Test
    fun `conflicts report same field with different values and ignore disabled rules`() {
        val a = AutomationRule(id = "a", name = "A", action = RuleAction.NIGHT_FILTER, numberValue = 40)
        val b = AutomationRule(id = "b", name = "B", action = RuleAction.NIGHT_FILTER, numberValue = 80)
        val same = a.copy(id = "c", name = "C", numberValue = 40)
        val off = b.copy(id = "d", name = "D", numberValue = 90, enabled = false)
        val conflicts = RuleDiagnostics.conflictsAmong(listOf(a, b, same, off))
        assertEquals(1, conflicts.size)
        assertEquals("Night filter", conflicts[0].field)
        // Every enabled rule touching the field is listed so the user can reorder or dedupe.
        assertEquals(listOf("A", "B", "C"), conflicts[0].ruleNames)
        assertEquals(listOf("40", "80", "40"), conflicts[0].values)

        assertTrue(RuleDiagnostics.conflictsAmong(listOf(a, same)).isEmpty())
        assertTrue(RuleDiagnostics.conflictsAmong(listOf(a, off)).isEmpty())
    }

    @Test
    fun `analyze traces every rule with match results`() {
        val matching = AutomationRule(id = "m", name = "Matcher", trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.TEXT.name)
        val missing = AutomationRule(id = "x", name = "Missing", trigger = RuleTrigger.FORMAT, formatGroup = FormatGroup.CSV.name)
        val analysis = RuleDiagnostics.analyze(listOf(matching, missing), ctx)
        assertEquals(2, analysis.traces.size)
        assertTrue(analysis.traces[0].matched)
        assertFalse(analysis.traces[1].matched)
        assertTrue(analysis.traces[0].sets.isNotBlank())
    }

    @Test
    fun `presets build unique valid rules`() {
        val ids = mutableSetOf<String>()
        for (preset in RulePresets.presets) {
            val rules = preset.build()
            assertTrue("preset ${preset.id} produced no rules", rules.isNotEmpty())
            for (rule in rules) {
                assertTrue("duplicate id ${rule.id}", ids.add(rule.id))
                assertTrue(AutomationEngine.ruleSummary(rule).isNotBlank())
                val trigger = if (rule.conditions.isEmpty()) rule.trigger else rule.conditions.first().trigger
                assertTrue(RuleTrigger.entries.contains(trigger))
                assertTrue(RuleAction.entries.contains(rule.action))
            }
        }
    }

    @Test
    fun `preset multi-condition rules keep their condition lists`() {
        val focus = RulePresets.presets.firstOrNull { it.id == "long-pdf-focus" }?.build().orEmpty()
        assertTrue(focus.isNotEmpty())
        assertTrue(focus.all { it.conditions.size == 2 })
        assertTrue(focus.all { it.conditionMatch == ConditionMatch.ALL })
    }
}
