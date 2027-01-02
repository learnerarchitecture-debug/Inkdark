package app.inkdark.reader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.toFontFamily
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.AppTheme
import app.inkdark.reader.core.PAGE_THEME_MATCH_APP
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.code.SyntaxPalette
import java.io.File

/**
 * Full palette for the app chrome (everything outside the reading page: home, settings,
 * reader dock/menus). Reading pages use [PagePalette] instead.
 */
data class ChromePalette(
    val id: String,
    val isLight: Boolean,
    val void: Color,
    val voidTop: Color,
    val voidBottom: Color,
    val surface: Color,
    val card: Color,
    val cardHigh: Color,
    val stroke: Color,
    val strokeSoft: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val inkBlue: Color,
    val inkBlueSoft: Color,
    val teal: Color,
    val ember: Color,
    val emberDeep: Color,
    val danger: Color,
    val good: Color,
    val purple: Color,
    val coral: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val onAccent: Color,
    val cardTintStart: Color,
    val cardTintEnd: Color,
    val heroSurface: Color,
    val auroraVignette: Color,
    val auroraVignetteAlpha: Float,
    val auroraBloomScale: Float,
)

/** Built-in app chrome palettes: InkDark navy, true-black AMOLED, and light. */
object ChromePalettes {
    val Dark = ChromePalette(
        id = "dark",
        isLight = false,
        void = Color(0xFF06080D),
        voidTop = Color(0xFF080B13),
        voidBottom = Color(0xFF04060A),
        surface = Color(0xFF0C1018),
        card = Color(0xFF121926),
        cardHigh = Color(0xFF18202F),
        stroke = Color(0xFF222C40),
        strokeSoft = Color(0xFF1A2233),
        text = Color(0xFFE9EEF8),
        muted = Color(0xFF8D99AF),
        faint = Color(0xFF5F6B82),
        inkBlue = Color(0xFF6C8CFF),
        inkBlueSoft = Color(0xFFA9BEFF),
        teal = Color(0xFF4FD1C5),
        ember = Color(0xFFFFC46B),
        emberDeep = Color(0xFFFFA44A),
        danger = Color(0xFFFF7A7A),
        good = Color(0xFF6EE7B7),
        purple = Color(0xFFC4A5FF),
        coral = Color(0xFFFF8B7A),
        gradientStart = Color(0xFF6C8CFF),
        gradientEnd = Color(0xFF4FD1C5),
        onAccent = Color(0xFF06101C),
        cardTintStart = Color(0xFF18254C),
        cardTintEnd = Color(0xFF0F2A2B),
        heroSurface = Color(0xFF0F1728),
        auroraVignette = Color(0xFF000000),
        auroraVignetteAlpha = 0.38f,
        auroraBloomScale = 1f,
    )

    val Black = ChromePalette(
        id = "black",
        isLight = false,
        void = Color(0xFF000000),
        voidTop = Color(0xFF000000),
        voidBottom = Color(0xFF000000),
        surface = Color(0xFF04060A),
        card = Color(0xFF0A0D13),
        cardHigh = Color(0xFF121722),
        stroke = Color(0xFF1E2532),
        strokeSoft = Color(0xFF141A24),
        text = Color(0xFFF0F4FA),
        muted = Color(0xFF94A1B6),
        faint = Color(0xFF647189),
        inkBlue = Color(0xFF7B9BFF),
        inkBlueSoft = Color(0xFFB5C6FF),
        teal = Color(0xFF5ADBCF),
        ember = Color(0xFFFFCC7A),
        emberDeep = Color(0xFFFFAE5C),
        danger = Color(0xFFFF8585),
        good = Color(0xFF78EDC0),
        purple = Color(0xFFCCB0FF),
        coral = Color(0xFFFF9787),
        gradientStart = Color(0xFF7B9BFF),
        gradientEnd = Color(0xFF5ADBCF),
        onAccent = Color(0xFF05070D),
        cardTintStart = Color(0xFF0B1326),
        cardTintEnd = Color(0xFF081A1B),
        heroSurface = Color(0xFF06080D),
        auroraVignette = Color(0xFF000000),
        auroraVignetteAlpha = 0.55f,
        auroraBloomScale = 0.85f,
    )

    val Light = ChromePalette(
        id = "light",
        isLight = true,
        void = Color(0xFFF3F5FA),
        voidTop = Color(0xFFFAFBFE),
        voidBottom = Color(0xFFEEF1F8),
        surface = Color(0xFFFFFFFF),
        card = Color(0xFFFFFFFF),
        cardHigh = Color(0xFFEEF1F8),
        stroke = Color(0xFFD5DBE8),
        strokeSoft = Color(0xFFE7EBF3),
        text = Color(0xFF111827),
        muted = Color(0xFF586477),
        faint = Color(0xFF8792A6),
        inkBlue = Color(0xFF3B5BDB),
        inkBlueSoft = Color(0xFF2F49B8),
        teal = Color(0xFF0E8A82),
        ember = Color(0xFFB45309),
        emberDeep = Color(0xFFC2410C),
        danger = Color(0xFFC62828),
        good = Color(0xFF0F8A5F),
        purple = Color(0xFF6D28D9),
        coral = Color(0xFFC2415A),
        gradientStart = Color(0xFF4F6EF7),
        gradientEnd = Color(0xFF0FA89C),
        onAccent = Color(0xFFFFFFFF),
        cardTintStart = Color(0xFFE3EAFF),
        cardTintEnd = Color(0xFFDDF4F0),
        heroSurface = Color(0xFFF7F9FF),
        auroraVignette = Color(0xFFF3F5FA),
        auroraVignetteAlpha = 0.55f,
        auroraBloomScale = 0.45f,
    )

    /** Resolves an app theme choice. SYSTEM follows the device's dark-mode setting. */
    fun resolve(theme: AppTheme, systemDark: Boolean): ChromePalette = when (theme) {
        AppTheme.DARK -> Dark
        AppTheme.BLACK -> Black
        AppTheme.LIGHT -> Light
        AppTheme.SYSTEM -> if (systemDark) Dark else Light
    }
}

fun resolveChromePalette(theme: AppTheme, systemDark: Boolean): ChromePalette =
    ChromePalettes.resolve(theme, systemDark)

/**
 * Brand palette. Every colour is backed by the active [ChromePalette] snapshot state, so
 * changing the app theme recomposes every screen that uses these roles.
 */
object InkColors {
    internal var active: ChromePalette by mutableStateOf(ChromePalettes.Dark)

    val Void: Color get() = active.void
    val Surface: Color get() = active.surface
    val Card: Color get() = active.card
    val CardHigh: Color get() = active.cardHigh
    val Stroke: Color get() = active.stroke
    val StrokeSoft: Color get() = active.strokeSoft
    val Text: Color get() = active.text
    val Muted: Color get() = active.muted
    val Faint: Color get() = active.faint
    val InkBlue: Color get() = active.inkBlue
    val InkBlueSoft: Color get() = active.inkBlueSoft
    val Teal: Color get() = active.teal
    val Ember: Color get() = active.ember
    val EmberDeep: Color get() = active.emberDeep
    val Danger: Color get() = active.danger
    val Good: Color get() = active.good
    val Purple: Color get() = active.purple
    val Coral: Color get() = active.coral
    val GradientStart: Color get() = active.gradientStart
    val GradientEnd: Color get() = active.gradientEnd
    val OnAccent: Color get() = active.onAccent
    val CardTintStart: Color get() = active.cardTintStart
    val CardTintEnd: Color get() = active.cardTintEnd
    val HeroSurface: Color get() = active.heroSurface
    val AuroraTop: Color get() = active.voidTop
    val AuroraBottom: Color get() = active.voidBottom
    val AuroraVignette: Color get() = active.auroraVignette
    val AuroraVignetteAlpha: Float get() = active.auroraVignetteAlpha
    val AuroraBloomScale: Float get() = active.auroraBloomScale
    val isLight: Boolean get() = active.isLight
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
}

data class PagePalette(
    val id: String,
    val label: String,
    val bg: Color,
    val fg: Color,
    val muted: Color,
    val surface: Color,
    val divider: Color,
    val accent: Color,
    val isLight: Boolean,
)

object PageThemes {
    val Void = PagePalette(
        id = "void", label = "Void",
        bg = Color(0xFF06080D), fg = Color(0xFFF2F6FC), muted = Color(0xFF9AA6BC),
        surface = Color(0xFF0F1522), divider = Color(0xFF232F45), accent = Color(0xFF6C8CFF),
        isLight = false,
    )
    val Amoled = PagePalette(
        id = "amoled", label = "AMOLED",
        bg = Color(0xFF000000), fg = Color(0xFFF8FAFC), muted = Color(0xFF939EB4),
        surface = Color(0xFF0A0C11), divider = Color(0xFF1E242F), accent = Color(0xFF8FA8FF),
        isLight = false,
    )
    val Sepia = PagePalette(
        id = "sepia", label = "Sepia",
        bg = Color(0xFFF2E6CD), fg = Color(0xFF3B2E1E), muted = Color(0xFF7B684D),
        surface = Color(0xFFE9DAB9), divider = Color(0xFFD6C39B), accent = Color(0xFF9C5B1D),
        isLight = true,
    )
    val Paper = PagePalette(
        id = "paper", label = "Paper",
        bg = Color(0xFFFFFFFF), fg = Color(0xFF1B1F27), muted = Color(0xFF687181),
        surface = Color(0xFFF2F4F8), divider = Color(0xFFDDDFD7), accent = Color(0xFF3B5BDB),
        isLight = true,
    )
    val Gray = PagePalette(
        id = "gray", label = "Gray",
        bg = Color(0xFF1B1E24), fg = Color(0xFFEAEFF6), muted = Color(0xFF9BA4B6),
        surface = Color(0xFF242933), divider = Color(0xFF3A4250), accent = Color(0xFF88A2FF),
        isLight = false,
    )
    val Solar = PagePalette(
        id = "solar", label = "Solar",
        bg = Color(0xFFFDF6E3), fg = Color(0xFF586E75), muted = Color(0xFF7B8A8B),
        surface = Color(0xFFF5EFD9), divider = Color(0xFFE6DFC6), accent = Color(0xFF268BD2),
        isLight = true,
    )
    val Sage = PagePalette(
        id = "sage", label = "Sage",
        bg = Color(0xFFF1F7F1), fg = Color(0xFF1E3326), muted = Color(0xFF5F7666),
        surface = Color(0xFFE5EFE6), divider = Color(0xFFD1E1D4), accent = Color(0xFF2F855A),
        isLight = true,
    )
    val Nord = PagePalette(
        id = "nord", label = "Nord",
        bg = Color(0xFF2E3440), fg = Color(0xFFECEFF4), muted = Color(0xFFAAB3C5),
        surface = Color(0xFF3B4252), divider = Color(0xFF4C566A), accent = Color(0xFF88C0D0),
        isLight = false,
    )
    val Dracula = PagePalette(
        id = "dracula", label = "Dracula",
        bg = Color(0xFF282A36), fg = Color(0xFFF8F8F2), muted = Color(0xFFB6BAC9),
        surface = Color(0xFF343746), divider = Color(0xFF44475A), accent = Color(0xFFBD93F9),
        isLight = false,
    )
    val Gruvbox = PagePalette(
        id = "gruvbox", label = "Gruvbox",
        bg = Color(0xFF282828), fg = Color(0xFFEBDBB2), muted = Color(0xFFB0A08A),
        surface = Color(0xFF32302F), divider = Color(0xFF504945), accent = Color(0xFFFABD2F),
        isLight = false,
    )
    val Ocean = PagePalette(
        id = "ocean", label = "Ocean",
        bg = Color(0xFF0B1D2A), fg = Color(0xFFE3F2F8), muted = Color(0xFF93B0BF),
        surface = Color(0xFF11293A), divider = Color(0xFF1E4055), accent = Color(0xFF4FC3F7),
        isLight = false,
    )
    val Plum = PagePalette(
        id = "plum", label = "Plum",
        bg = Color(0xFF1B1226), fg = Color(0xFFF1E8FB), muted = Color(0xFFB7A7CB),
        surface = Color(0xFF261935), divider = Color(0xFF3D2B55), accent = Color(0xFFC4A5FF),
        isLight = false,
    )

    // Light themes first, then dark themes, so the 4-column picker reads as light/dark rows.
    val all = listOf(Paper, Sepia, Solar, Sage, Void, Amoled, Gray, Nord, Dracula, Gruvbox, Ocean, Plum)
    // Unknown ids (including the "app" sentinel) fall back to Paper here; use resolve() for app mode.
    fun byId(id: String?): PagePalette = all.firstOrNull { it.id == id } ?: Paper

    /** Page used when the page theme is set to Match app: Void, AMOLED Black, or Paper. */
    fun forChrome(chrome: ChromePalette): PagePalette = when {
        chrome.isLight -> Paper
        chrome.id == "black" -> Amoled
        else -> Void
    }

    /**
     * Resolves a saved page theme id. [PAGE_THEME_MATCH_APP] follows the active app palette,
     * "custom" builds the user-colour palette, and every other id is a fixed theme.
     */
    fun resolve(
        id: String?,
        chrome: ChromePalette,
        customBackground: String? = null,
        customText: String? = null,
        customAccent: String? = null,
    ): PagePalette = when (id) {
        PAGE_THEME_MATCH_APP -> forChrome(chrome)
        "custom" -> custom(customBackground, customText, customAccent)
        else -> byId(id)
    }

    /** Builds a user-colour palette. Invalid or missing colours fall back to Paper/Void tones. */
    fun custom(background: String?, text: String?, accent: String?): PagePalette {
        val bg = parseColor(background) ?: Paper.bg
        val fg = parseColor(text) ?: if (isLightColor(bg)) Paper.fg else Void.fg
        val accentColor = parseColor(accent) ?: if (isLightColor(bg)) Paper.accent else Void.accent
        val light = isLightColor(bg)
        return PagePalette(
            id = "custom",
            label = "Custom",
            bg = bg,
            fg = fg,
            muted = fg.copy(alpha = 0.62f),
            surface = if (light) bg.darken(0.045f) else bg.lighten(0.055f),
            divider = if (light) bg.darken(0.12f) else bg.lighten(0.14f),
            accent = accentColor,
            isLight = light,
        )
    }

    // Swatch backgrounds for the theme picker (always legible preview cards)
    fun swatchBg(p: PagePalette): Color = when (p.id) {
        "amoled" -> Color(0xFF000000)
        "gray" -> Color(0xFF2A303B)
        else -> p.bg
    }
}

/** Accepts #RGB, #RRGGBB and bare RRGGBB; returns null for anything else. */
fun parseColor(raw: String?): Color? {
    val value = raw?.trim()?.removePrefix("#")?.uppercase() ?: return null
    if (value.isBlank()) return null
    val expanded = if (value.length == 3) value.map { "$it$it" }.joinToString("") else value
    if (expanded.length != 6 || expanded.any { it !in "0123456789ABCDEF" }) return null
    val rgb = expanded.toLong(16)
    return Color(
        red = ((rgb shr 16) and 0xFF) / 255f,
        green = ((rgb shr 8) and 0xFF) / 255f,
        blue = (rgb and 0xFF) / 255f,
        alpha = 1f,
    )
}

private fun isLightColor(color: Color): Boolean {
    // Relative luminance (sRGB); above 0.55 is treated as a light page.
    val r = color.red
    val g = color.green
    val b = color.blue
    return (0.2126f * r + 0.7152f * g + 0.0722f * b) > 0.55f
}

private fun Color.darken(amount: Float): Color = Color(
    red * (1f - amount),
    green * (1f - amount),
    blue * (1f - amount),
    alpha,
)

private fun Color.lighten(amount: Float): Color = Color(
    red + (1f - red) * amount,
    green + (1f - green) * amount,
    blue + (1f - blue) * amount,
    alpha,
)

val DarkSyntaxPalette = SyntaxPalette(
    keyword = Color(0xFFA9BEFF),
    string = Color(0xFF8FD6A8),
    number = Color(0xFFFFC46B),
    comment = Color(0xFF62708A),
    type = Color(0xFF5FD6C9),
    punctuation = Color(0xFF93A0B8),
    key = Color(0xFFB9CBFF),
)

val LightSyntaxPalette = SyntaxPalette(
    keyword = Color(0xFF3B5BDB),
    string = Color(0xFF1B7A4E),
    number = Color(0xFFB45309),
    comment = Color(0xFF7A8494),
    type = Color(0xFF0E7490),
    punctuation = Color(0xFF64748B),
    key = Color(0xFF2F49B8),
)

fun syntaxPaletteFor(page: PagePalette): SyntaxPalette =
    if (page.isLight) LightSyntaxPalette else DarkSyntaxPalette

val ReaderFont.family: FontFamily
    get() = when (this) {
        ReaderFont.SANS -> FontFamily.SansSerif
        ReaderFont.SERIF -> FontFamily.Serif
        ReaderFont.MONO -> FontFamily.Monospace
    }

/**
 * Resolves the reading font family. When the user imported a TTF/OTF font through the system
 * picker, InkDark copies it into its private files directory and loads it from there; the base
 * Sans/Serif/Mono choice is used if the file is missing or can't be parsed.
 */
fun readerFontFamily(prefs: ReaderPrefs, context: android.content.Context): FontFamily {
    val base = prefs.font.family
    val path = prefs.customFont.trim()
    if (path.isBlank()) return base
    val file = File(path)
    if (!file.exists() || file.length() <= 0 || file.length() > 32L * 1024 * 1024) return base
    return runCatching {
        val typeface = android.graphics.Typeface.createFromFile(file)
        if (typeface == null) return@runCatching base
        Font(file).toFontFamily()
    }.getOrDefault(base)
}

/** Format accent colour, adapted to the active app chrome for contrast. */
fun badgeColor(group: String, badge: String): Color = when (badge.uppercase()) {
    "TXT" -> InkColors.InkBlueSoft
    "LOG" -> InkColors.Ember
    "MD" -> InkColors.Teal
    "<>" -> InkColors.EmberDeep
    "{ }", "{}" -> InkColors.InkBlue
    "</>" -> InkColors.Purple
    "CSV", "TSV" -> InkColors.Good
    "PDF" -> InkColors.Coral
    "EPUB", "MOBI" -> InkColors.Good
    "DOC", "DOCX", "RTF", "ODT" -> InkColors.InkBlueSoft
    "XLS", "XLSX" -> InkColors.Good
    "PPT", "PPTX" -> InkColors.EmberDeep
    "PNG", "JPG", "GIF", "WEBP", "BMP", "HEIC", "HEIF" -> InkColors.Teal
    "ZIP", "TAR", "GZ", "TGZ", "RAR", "7Z", "BZ2", "XZ" -> InkColors.Ember
    else -> when (group) {
        "TEXT" -> InkColors.InkBlueSoft
        "LOG" -> InkColors.Ember
        "MARKDOWN" -> InkColors.Teal
        "HTML" -> InkColors.EmberDeep
        "JSON" -> InkColors.InkBlue
        "XML" -> InkColors.Purple
        "CSV" -> InkColors.InkBlueSoft
        "PDF" -> InkColors.Coral
        "EPUB", "MOBI" -> InkColors.Good
        "WORD" -> InkColors.InkBlueSoft
        "SPREADSHEET" -> InkColors.Good
        "PRESENTATION" -> InkColors.EmberDeep
        "IMAGE" -> InkColors.Teal
        "ARCHIVE" -> InkColors.Ember
        else -> if (InkColors.isLight) InkColors.InkBlue else Color(0xFF9DB7FF)
    }
}

private fun chromeColorScheme(p: ChromePalette): ColorScheme =
    if (p.isLight) {
        lightColorScheme(
            primary = p.inkBlue,
            onPrimary = p.onAccent,
            primaryContainer = Color(0xFFDCE4FF),
            onPrimaryContainer = Color(0xFF1B2A5C),
            secondary = p.teal,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD2F1EE),
            onSecondaryContainer = Color(0xFF0B3B38),
            tertiary = p.ember,
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFFE6C7),
            onTertiaryContainer = Color(0xFF4A2A00),
            background = p.void,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.cardHigh,
            onSurfaceVariant = p.muted,
            outline = p.stroke,
            outlineVariant = p.strokeSoft,
            error = p.danger,
            onError = Color(0xFFFFFFFF),
            surfaceContainerLowest = p.surface,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.card,
            surfaceContainerHigh = p.cardHigh,
            surfaceContainerHighest = p.cardHigh,
        )
    } else {
        darkColorScheme(
            primary = p.inkBlue,
            onPrimary = p.onAccent,
            primaryContainer = Color(0xFF1B2A5C),
            onPrimaryContainer = p.inkBlueSoft,
            secondary = p.teal,
            onSecondary = Color(0xFF04201D),
            secondaryContainer = Color(0xFF123B3A),
            onSecondaryContainer = Color(0xFFA8F3EC),
            tertiary = p.ember,
            onTertiary = Color(0xFF2B1A05),
            background = p.void,
            onBackground = p.text,
            surface = p.surface,
            onSurface = p.text,
            surfaceVariant = p.card,
            onSurfaceVariant = p.muted,
            outline = p.stroke,
            outlineVariant = p.strokeSoft,
            error = p.danger,
            onError = Color(0xFF2B0808),
            surfaceContainerLowest = p.void,
            surfaceContainerLow = p.surface,
            surfaceContainer = p.card,
            surfaceContainerHigh = p.cardHigh,
            surfaceContainerHighest = if (p.id == "black") Color(0xFF1A1F2B) else Color(0xFF1E2839),
        )
    }

private val InkTypography = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 31.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.4.sp),
)

/** Effective app theme (including night / battery / reader-rule overrides) for nested UIs. */
val LocalEffectiveTheme = staticCompositionLocalOf { AppTheme.DARK }

@Composable
fun InkDarkTheme(
    appTheme: AppTheme = AppTheme.DARK,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val palette = resolveChromePalette(appTheme, systemDark)
    if (InkColors.active != palette) InkColors.active = palette
    CompositionLocalProvider(LocalEffectiveTheme provides appTheme) {
        MaterialTheme(
            colorScheme = chromeColorScheme(palette),
            typography = InkTypography,
            content = content,
        )
    }
}
