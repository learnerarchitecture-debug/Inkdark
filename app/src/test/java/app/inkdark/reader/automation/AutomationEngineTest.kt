package app.inkdark.reader.automation

import app.inkdark.reader.core.AppSettings
import app.inkdark.reader.core.AppTheme
import app.inkdark.reader.core.FormatGroup
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class AutomationEngineTest {

    private val weekdayMorning = AutomationContext(
        formatGroup = FormatGroup.TEXT,
        fileName = "notes.txt",
        hour = 10,
        dayOfWeek = Calendar.WEDNESDAY,
    )

    @Test
    fun `format trigger matches only selected format and disabled rules are skipped`() {
        val matchesLog = AutomationRule(
            id = "r1", trigger = RuleTrigger.FORMAT, formatGroup = "LOG",
            action = RuleAction.FONT, textValue = "MONO",
        )
        val skipped = matchesLog.copy(id = "r2", enabled = false, action = RuleAction.FONT_SIZE, numberValue = 24)
        val settings = AppSettings(rules = listOf(matchesLog, skipped))

        val text = AutomationEngine.resolve(settings, weekdayMorning)
        assertNull(text.overrides.font)
        assertNull(text.overrides.fontSize)
        assertTrue(text.matchedRuleIds.isEmpty())

        val log = AutomationEngine.resolve(
            settings,
            weekdayMorning.copy(formatGroup = FormatGroup.LOG, fileName = "server.log"),
        )
        assertEquals(ReaderFont.MONO, log.overrides.font)
        assertNull(log.overrides.fontSize)
        assertEquals(listOf("r1"), log.matchedRuleIds)
    }

    @Test
    fun `extension filename size and first-open triggers work`() {
        val extRule = AutomationRule(
            id = "ext", trigger = RuleTrigger.EXTENSION, extension = ".md, txt",
            action = RuleAction.WORD_WRAP, boolValue = false,
        )
        val nameRule = AutomationRule(
            id = "name", trigger = RuleTrigger.FILENAME, pattern = "report-*.pdf",
            action = RuleAction.PAGE_THEME, textValue = "sepia",
        )
        val sizeRule = AutomationRule(
            id = "size", trigger = RuleTrigger.FILE_SIZE, minSizeMb = 2, maxSizeMb = 10,
            action = RuleAction.LINE_HEIGHT, numberValue = 175,
        )
        val firstRule = AutomationRule(
            id = "first", trigger = RuleTrigger.FIRST_OPEN,
            action = RuleAction.LINE_NUMBERS, boolValue = true,
        )
        val settings = AppSettings(rules = listOf(extRule, nameRule, sizeRule, firstRule))

        val ctx = AutomationContext(
            formatGroup = FormatGroup.MARKDOWN,
            fileName = "notes.txt",
            sizeBytes = 3L * 1024 * 1024,
            hour = 10,
            dayOfWeek = Calendar.MONDAY,
            firstOpen = true,
        )
        val res = AutomationEngine.resolve(settings, ctx)
        assertEquals(false, res.overrides.wordWrap)
        assertEquals(1.75f, res.overrides.lineHeight!!, 0.001f)
        assertTrue(res.overrides.lineNumbers == true)
        assertEquals(setOf("ext", "size", "first"), res.matchedRuleIds.toSet())

        val pdf = AutomationEngine.resolve(
            settings,
            ctx.copy(formatGroup = FormatGroup.PDF, fileName = "report-2027.pdf", sizeBytes = 1L),
        )
        assertEquals("sepia", pdf.overrides.pageTheme)
        assertTrue("name" in pdf.matchedRuleIds)
        assertFalse("size" in pdf.matchedRuleIds)
    }

    @Test
    fun `time window respects day scope and wrap-around`() {
        val rule = AutomationRule(
            id = "time", trigger = RuleTrigger.TIME_WINDOW, startHour = 22, endHour = 6,
            dayScope = DayScope.WEEKEND, action = RuleAction.EXTRA_DIM, numberValue = 40,
        )
        val settings = AppSettings(rules = listOf(rule))
        val friLate = AutomationContext(hour = 23, dayOfWeek = Calendar.FRIDAY)
        val satLate = AutomationContext(hour = 23, dayOfWeek = Calendar.SATURDAY)
        val sunEarly = AutomationContext(hour = 5, dayOfWeek = Calendar.SUNDAY)
        val sunNoon = AutomationContext(hour = 12, dayOfWeek = Calendar.SUNDAY)

        assertNull(AutomationEngine.resolve(settings, friLate).overrides.extraDim)
        assertEquals(40, AutomationEngine.resolve(settings, satLate).overrides.extraDim)
        assertEquals(40, AutomationEngine.resolve(settings, sunEarly).overrides.extraDim)
        assertNull(AutomationEngine.resolve(settings, sunNoon).overrides.extraDim)
    }

    @Test
    fun `battery and incognito triggers evaluate battery state and context`() {
        val lowRule = AutomationRule(
            id = "low", trigger = RuleTrigger.BATTERY, batteryMode = BatteryMode.LOW, batteryPercent = 25,
            action = RuleAction.EXTRA_DIM, numberValue = 60,
        )
        val incognitoRule = AutomationRule(
            id = "incog", trigger = RuleTrigger.INCOGNITO,
            action = RuleAction.PAGE_THEME, textValue = "void",
        )
        val settings = AppSettings(rules = listOf(lowRule, incognitoRule))

        val low = AutomationEngine.resolve(
            settings,
            weekdayMorning.copy(battery = BatteryState(percent = 20, charging = false)),
        )
        assertEquals(60, low.overrides.extraDim)
        assertNull(low.overrides.pageTheme)

        val charging = AutomationEngine.resolve(
            settings,
            weekdayMorning.copy(battery = BatteryState(percent = 10, charging = true)),
        )
        assertNull(charging.overrides.extraDim)

        val incognito = AutomationEngine.resolve(settings, weekdayMorning.copy(incognito = true))
        assertEquals("void", incognito.overrides.pageTheme)
    }

    @Test
    fun `later matching rules win and every action type applies`() {
        val rules = listOf(
            AutomationRule(id = "1", action = RuleAction.NIGHT_FILTER, numberValue = 20),
            AutomationRule(id = "2", action = RuleAction.NIGHT_FILTER, numberValue = 45),
            AutomationRule(id = "3", action = RuleAction.FONT_SIZE, numberValue = 22),
            AutomationRule(id = "4", action = RuleAction.LINE_HEIGHT, numberValue = 180),
            AutomationRule(id = "5", action = RuleAction.PDF_MODE, textValue = "text"),
            AutomationRule(id = "6", action = RuleAction.MD_RENDERED, boolValue = false),
            AutomationRule(id = "7", action = RuleAction.CSV_TABLE, boolValue = false),
            AutomationRule(id = "8", action = RuleAction.FOCUS_MODE, boolValue = true),
            AutomationRule(id = "9", action = RuleAction.AUTO_SCROLL, boolValue = true),
            AutomationRule(id = "10", action = RuleAction.AUTO_SCROLL_SPEED, numberValue = 5),
            AutomationRule(id = "11", action = RuleAction.TTS_SLEEP_MINUTES, numberValue = 45),
            AutomationRule(id = "12", action = RuleAction.KEEP_SCREEN_ON, boolValue = true),
            AutomationRule(id = "13", action = RuleAction.APP_THEME, textValue = "LIGHT"),
            AutomationRule(id = "14", action = RuleAction.PAGE_THEME, textValue = "nord"),
            AutomationRule(id = "15", action = RuleAction.FONT, textValue = "SANS"),
        )
        val res = AutomationEngine.resolve(AppSettings(rules = rules), weekdayMorning)
        val o = res.overrides
        assertEquals(45, o.nightFilter)
        assertEquals(22f, o.fontSize)
        assertEquals(1.80f, o.lineHeight!!, 0.001f)
        assertEquals("text", o.pdfMode)
        assertEquals(false, o.mdRendered)
        assertEquals(false, o.csvTable)
        assertEquals(true, o.focusMode)
        assertEquals(true, o.autoScroll)
        assertEquals(5, o.autoScrollSpeed)
        assertEquals(45, o.ttsSleepMinutes)
        assertEquals(true, o.keepScreenOn)
        assertEquals(AppTheme.LIGHT, o.appTheme)
        assertEquals("nord", o.pageTheme)
        assertEquals(ReaderFont.SANS, o.font)
        assertEquals(15, res.matchedRuleIds.size)
    }

    @Test
    fun `auto night supports separate weekday and weekend schedules and themes`() {
        val settings = AppSettings(
            autoNight = true,
            nightStartHour = 22,
            nightEndHour = 6,
            nightWeekendSeparate = true,
            nightWeekendStartHour = 23,
            nightWeekendEndHour = 8,
            nightFilterPercent = 60,
            nightPageTheme = "void",
            nightAppTheme = "BLACK",
            nightExtraDim = 15,
        )

        // Weekday at 22:30 is night; weekend at 22:30 is not (weekend starts 23:00).
        val weekNight = AutomationEngine.resolve(settings, weekdayMorning.copy(hour = 22, dayOfWeek = Calendar.MONDAY))
        assertTrue(weekNight.nightActive)
        assertEquals(60, weekNight.overrides.nightFilter)
        assertEquals("void", weekNight.overrides.pageTheme)
        assertEquals(AppTheme.BLACK, weekNight.overrides.appTheme)
        assertEquals(15, weekNight.overrides.extraDim)

        val weekendEarly = AutomationEngine.resolve(settings, weekdayMorning.copy(hour = 22, dayOfWeek = Calendar.SATURDAY))
        assertFalse(weekendEarly.nightActive)
        assertNull(weekendEarly.overrides.pageTheme)

        val weekendNight = AutomationEngine.resolve(settings, weekdayMorning.copy(hour = 23, dayOfWeek = Calendar.SATURDAY))
        assertTrue(weekendNight.nightActive)
        assertEquals("void", weekendNight.overrides.pageTheme)

        val weekendMorning = AutomationEngine.resolve(settings, weekdayMorning.copy(hour = 7, dayOfWeek = Calendar.SUNDAY))
        assertTrue(weekendMorning.nightActive)

        // Morning after the schedule is inactive: overrides disappear and stored per-file look returns.
        val morning = AutomationEngine.resolve(settings, weekdayMorning.copy(hour = 9))
        assertFalse(morning.nightActive)
        assertNull(morning.overrides.pageTheme)
        assertNull(morning.overrides.nightFilter)
    }

    @Test
    fun `battery aware low dims and blacks theme while charging keeps screen on`() {
        val settings = AppSettings(
            batteryAware = true,
            batteryLowPercent = 20,
            batteryLowDim = 35,
            autoScrollOnOpen = true,
            defaults = ReaderPrefs(pageTheme = "paper"),
        )
        val low = AutomationEngine.resolve(
            settings,
            weekdayMorning.copy(
                battery = BatteryState(percent = 15, charging = false),
                sizeBytes = 100,
            ),
        )
        assertEquals(35, low.overrides.extraDim)
        assertEquals("amoled", low.overrides.pageTheme)
        assertEquals(AppTheme.BLACK, low.overrides.appTheme)
        assertEquals(false, low.overrides.autoScroll)
        // Charging at the same percentage does not activate low mode, and keeps the screen on.
        val charging = AutomationEngine.resolve(
            settings,
            weekdayMorning.copy(battery = BatteryState(percent = 15, charging = true)),
        )
        assertEquals(true, charging.overrides.keepScreenOn)
        assertNull(charging.overrides.pageTheme)
        assertEquals(AppTheme.BLACK, AutomationEngine.chromeTheme(
            settings, Calendar.WEDNESDAY, 10, BatteryState(percent = 15, charging = false),
        ))
        assertEquals(AppTheme.DARK, AutomationEngine.chromeTheme(
            settings, Calendar.WEDNESDAY, 10, BatteryState(percent = 80, charging = false),
        ))
        // Unplugged at healthy level restores normal defaults (no keep-screen overlay).
        val normal = AutomationEngine.resolve(
            settings,
            weekdayMorning.copy(battery = BatteryState(percent = 80, charging = false)),
        )
        assertNull(normal.overrides.keepScreenOn)
    }

    @Test
    fun `reading flow thresholds apply to long books only`() {
        val settings = AppSettings(
            autoFocusMode = true,
            autoKeepScreenOn = true,
            autoScrollOnOpen = true,
            longBookMinKb = 100,
        )
        val short = AutomationEngine.resolve(settings, weekdayMorning.copy(sizeBytes = 50L * 1024))
        assertNull(short.overrides.focusMode)
        assertNull(short.overrides.keepScreenOn)
        assertNull(short.overrides.autoScroll)

        val long = AutomationEngine.resolve(settings, weekdayMorning.copy(sizeBytes = 250L * 1024))
        assertEquals(true, long.overrides.focusMode)
        assertEquals(true, long.overrides.keepScreenOn)
        assertEquals(true, long.overrides.autoScroll)
    }

    @Test
    fun `epub auto tts, auto bookmark and forced incognito are resolved`() {
        val settings = AppSettings(
            autoTtsEpub = true,
            autoTtsEpubSleepMinutes = 30,
            autoBookmarkOnClose = true,
            incognitoFormats = listOf("PDF"),
            incognitoPathPatterns = listOf("private", "*.secret"),
        )
        val epub = AutomationEngine.resolve(
            settings,
            AutomationContext(formatGroup = FormatGroup.EPUB, fileName = "book.epub"),
        )
        assertTrue(epub.autoTtsEpub)
        assertEquals(30, epub.autoTtsEpubSleepMinutes)
        assertTrue(epub.autoBookmarkOnClose)
        assertFalse(epub.forcedIncognito)

        val pdf = AutomationEngine.resolve(settings, AutomationContext(formatGroup = FormatGroup.PDF, fileName = "doc.pdf"))
        assertTrue(pdf.forcedIncognito)
        assertFalse(pdf.autoTtsEpub)

        val folder = AutomationEngine.resolve(
            settings,
            AutomationContext(
                formatGroup = FormatGroup.TEXT,
                fileName = "report.txt",
                uri = "content://com.example/private/report.txt",
            ),
        )
        assertTrue(folder.forcedIncognito)

        val glob = AutomationEngine.resolve(
            settings,
            AutomationContext(formatGroup = FormatGroup.TEXT, fileName = "my.secret"),
        )
        assertTrue(glob.forcedIncognito)
        assertFalse(AutomationEngine.shouldForceIncognito(settings, "TEXT", "public.txt"))
    }

    @Test
    fun `lock schedule is active inside the window only`() {
        val settings = AppSettings(lockScheduleEnabled = true, lockStartHour = 22, lockEndHour = 7)
        assertTrue(AutomationEngine.lockScheduleActive(settings, Calendar.MONDAY, 23))
        assertTrue(AutomationEngine.lockScheduleActive(settings, Calendar.TUESDAY, 6))
        assertFalse(AutomationEngine.lockScheduleActive(settings, Calendar.TUESDAY, 7))
        assertFalse(AutomationEngine.lockScheduleActive(settings.copy(lockScheduleEnabled = false), Calendar.MONDAY, 23))
    }

    @Test
    fun `applyUserEdit does not bake runtime overrides into base prefs`() {
        val base = ReaderPrefs(pageTheme = "sepia", nightFilter = 5, fontSize = 16f, font = ReaderFont.SERIF)
        val overrides = AutomationOverrides(pageTheme = "void", nightFilter = 55, fontSize = 22f)
        val effective = overrides.applyTo(base)
        assertEquals("void", effective.pageTheme)
        assertEquals(55, effective.nightFilter)
        assertEquals(22f, effective.fontSize)

        // User only changes font: overridden fields stay at their base values, font edit is saved.
        val edited = effective.copy(font = ReaderFont.MONO)
        val newBase = AutomationEngine.applyUserEdit(base, overrides, edited)
        assertEquals("sepia", newBase.pageTheme)
        assertEquals(5, newBase.nightFilter)
        assertEquals(16f, newBase.fontSize)
        assertEquals(ReaderFont.MONO, newBase.font)

        // Explicit user change to an overridden field away from its automation value is kept.
        val overrideChoice = AutomationEngine.applyUserEdit(base, overrides, effective.copy(nightFilter = 20))
        assertEquals(20, overrideChoice.nightFilter)
    }

    @Test
    fun `rule summaries are human readable`() {
        val r = AutomationRule(
            id = "a", trigger = RuleTrigger.EXTENSION, extension = "log",
            action = RuleAction.LINE_NUMBERS, boolValue = true,
        )
        assertTrue(AutomationEngine.ruleSummary(r).contains("extension is log"))
        assertTrue(AutomationEngine.ruleSummary(r).contains("line numbers on"))
    }

    @Test
    fun `cleanup selection trims old non-favorites and overflow, backup due logic works`() {
        val day = 86_400_000L
        val now = 1000 * day
        val items = listOf(
            DatedItem("old", now - 120 * day, keep = false),
            DatedItem("fav", now - 500 * day, keep = true),
            DatedItem("a", now - 2 * day),
            DatedItem("b", now - 1 * day),
            DatedItem("c", now),
        )
        assertEquals(setOf("old"), CleanupLogic.staleKeys(items, now, maxAgeDays = 90))
        assertEquals(setOf("old", "a"), CleanupLogic.staleKeys(items, now, maxAgeDays = 90, maxEntries = 2))

        assertTrue(CleanupLogic.backupDue(0L, 7, now))
        assertFalse(CleanupLogic.backupDue(now - 3 * day, 7, now))
        assertTrue(CleanupLogic.backupDue(now - 7 * day, 7, now))
        assertFalse(CleanupLogic.backupDue(0L, 0, now))
    }

    @Test
    fun `reset automation keeps appearance and clears rules and schedules`() {
        val settings = AppSettings(
            appTheme = AppTheme.LIGHT,
            defaults = ReaderPrefs(fontSize = 21f),
            incognito = true,
            autoUpdateCheck = false,
            lockTimeoutSeconds = 30,
            rules = listOf(AutomationRule(id = "r")),
            autoNight = true,
            batteryAware = true,
            autoTrimRecents = true,
            backupReminderEnabled = true,
            autoBookmarkOnClose = true,
            incognitoFormats = listOf("PDF"),
        ).resetAutomation()
        assertTrue(settings.rules.isEmpty())
        assertFalse(settings.autoNight)
        assertFalse(settings.batteryAware)
        assertFalse(settings.autoTrimRecents)
        assertFalse(settings.backupReminderEnabled)
        assertFalse(settings.autoBookmarkOnClose)
        assertTrue(settings.incognitoFormats.isEmpty())
        assertTrue(settings.autoResume)
        assertTrue(settings.autoProfiles)
        // Non-automation settings survive.
        assertEquals(AppTheme.LIGHT, settings.appTheme)
        assertEquals(21f, settings.defaults.fontSize)
        assertTrue(settings.incognito)
        assertFalse(settings.autoUpdateCheck)
        assertEquals(30, settings.lockTimeoutSeconds)
    }

    @Test
    fun `lock schedule window key groups wrap-around nights and stays null outside`() {
        fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
            Calendar.getInstance().apply {
                clear()
                set(year, month, day, hour, minute, 0)
            }.timeInMillis

        val overnight = AppSettings(lockScheduleEnabled = true, lockStartHour = 22, lockEndHour = 7)
        val mondayLate = at(2026, Calendar.MARCH, 2, 23)
        val tuesdayEarly = at(2026, Calendar.MARCH, 3, 6)
        val tuesdayMorning = at(2026, Calendar.MARCH, 3, 7)
        val tuesdayLate = at(2026, Calendar.MARCH, 3, 22)
        val mondayMidnight = at(2026, Calendar.MARCH, 2, 0)

        val mondayKey = AutomationEngine.lockScheduleWindowKey(overnight, mondayLate)
        assertEquals(mondayMidnight, mondayKey)
        // 06:00 still belongs to the window that opened Monday evening.
        assertEquals(mondayKey, AutomationEngine.lockScheduleWindowKey(overnight, tuesdayEarly))
        assertNull(AutomationEngine.lockScheduleWindowKey(overnight, tuesdayMorning))
        assertEquals(
            at(2026, Calendar.MARCH, 3, 0),
            AutomationEngine.lockScheduleWindowKey(overnight, tuesdayLate),
        )
        // Disabled schedules never lock.
        assertNull(
            AutomationEngine.lockScheduleWindowKey(overnight.copy(lockScheduleEnabled = false), mondayLate),
        )

        val daytime = overnight.copy(lockStartHour = 9, lockEndHour = 17)
        assertNull(AutomationEngine.lockScheduleWindowKey(daytime, at(2026, Calendar.MARCH, 2, 8)))
        assertEquals(
            mondayMidnight,
            AutomationEngine.lockScheduleWindowKey(daytime, at(2026, Calendar.MARCH, 2, 12)),
        )
        assertNull(AutomationEngine.lockScheduleWindowKey(daytime, at(2026, Calendar.MARCH, 2, 17)))
    }

    @Test
    fun `without drops manually edited fields and editedFields reports only real edits`() {
        val base = ReaderPrefs(pageTheme = "paper", fontSize = 15f, nightFilter = 0, font = ReaderFont.SANS)
        val overrides = AutomationOverrides(
            pageTheme = "void",
            fontSize = 21f,
            nightFilter = 55,
            font = ReaderFont.SERIF,
            focusMode = true,
        )
        val effective = overrides.applyTo(base)
        assertTrue(overrides.editedFields(base, effective).isEmpty())

        // Changing a non-overridden field is not an override edit.
        assertTrue(overrides.editedFields(base, effective.copy(lineHeight = 1.8f)).isEmpty())
        // Changing an overridden field to a different value marks it.
        assertEquals(setOf("nightFilter"), overrides.editedFields(base, effective.copy(nightFilter = 10)))

        val trimmed = overrides.without(setOf("pageTheme", "nightFilter", "focusMode"))
        assertNull(trimmed.pageTheme)
        assertNull(trimmed.nightFilter)
        assertNull(trimmed.focusMode)
        assertEquals(21f, trimmed.fontSize)
        assertEquals(ReaderFont.SERIF, trimmed.font)
        assertEquals("paper", trimmed.applyTo(base).pageTheme)
        assertSameOverrides(overrides, overrides.without(emptySet()))
    }

    private fun assertSameOverrides(expected: AutomationOverrides, actual: AutomationOverrides) {
        assertEquals(expected, actual)
    }
}
