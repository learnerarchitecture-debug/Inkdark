package app.inkdark.reader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.toFontFamily
import androidx.compose.ui.unit.sp
import app.inkdark.reader.core.ReaderFont
import app.inkdark.reader.core.ReaderPrefs
import app.inkdark.reader.engines.code.SyntaxPalette
import java.io.File

/** Brand palette from branding/generate_brand_assets.py */
object InkColors {
    val Void = Color(0xFF06080D)
    val Surface = Color(0xFF0C1018)
    val Card = Color(0xFF121926)
    val CardHigh = Color(0xFF18202F)
    val Stroke = Color(0xFF222C40)
    val StrokeSoft = Color(0xFF1A2233)
    val Text = Color(0xFFE9EEF8)
    val Muted = Color(0xFF8D99AF)
    val Faint = Color(0xFF5F6B82)
    val InkBlue = Color(0xFF6C8CFF)
    val InkBlueSoft = Color(0xFFA9BEFF)
    val Teal = Color(0xFF4FD1C5)
    val Ember = Color(0xFFFFC46B)
    val EmberDeep = Color(0xFFFFA44A)
    val Danger = Color(0xFFFF7A7A)
    val Good = Color(0xFF6EE7B7)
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
        bg = Color(0xFF06080D), fg = Color(0xFFE6ECF7), muted = Color(0xFF8D99AF),
        surface = Color(0xFF0F1522), divider = Color(0xFF1E2839), accent = Color(0xFF6C8CFF),
        isLight = false,
    )
    val Amoled = PagePalette(
        id = "amoled", label = "AMOLED",
        bg = Color(0xFF000000), fg = Color(0xFFE4E9F2), muted = Color(0xFF7F8AA0),
        surface = Color(0xFF0A0C11), divider = Color(0xFF191D26), accent = Color(0xFF8FA8FF),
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
        bg = Color(0xFF1B1E24), fg = Color(0xFFD9DEE7), muted = Color(0xFF8C96A8),
        surface = Color(0xFF242933), divider = Color(0xFF343B48), accent = Color(0xFF88A2FF),
        isLight = false,
    )

    val all = listOf(Paper, Void, Amoled, Sepia, Gray)
    // Paper (white) is the normal default; an unknown theme id also falls back to white.
    fun byId(id: String?): PagePalette = all.firstOrNull { it.id == id } ?: Paper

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

/** Material color scheme for badges and format accents. */
fun badgeColor(group: String, badge: String): Color = when (badge.uppercase()) {
    "TXT" -> InkColors.InkBlueSoft
    "LOG" -> InkColors.Ember
    "MD" -> InkColors.Teal
    "<>" -> InkColors.EmberDeep
    "{ }", "{}" -> InkColors.InkBlue
    "</>" -> Color(0xFFC4A5FF)
    "CSV", "TSV" -> Color(0xFF7FD6A4)
    "PDF" -> Color(0xFFFF8B7A)
    "EPUB", "MOBI" -> Color(0xFF7FD6A4)
    "DOC", "DOCX", "RTF", "ODT" -> InkColors.InkBlueSoft
    "XLS", "XLSX" -> Color(0xFF7FD6A4)
    "PPT", "PPTX" -> InkColors.EmberDeep
    "PNG", "JPG", "GIF", "WEBP", "BMP", "HEIC", "HEIF" -> InkColors.Teal
    "ZIP", "TAR", "GZ", "TGZ", "RAR", "7Z", "BZ2", "XZ" -> InkColors.Ember
    else -> when (group) {
        "TEXT" -> InkColors.InkBlueSoft
        "LOG" -> InkColors.Ember
        "MARKDOWN" -> InkColors.Teal
        "HTML" -> InkColors.EmberDeep
        "JSON" -> InkColors.InkBlue
        "XML" -> Color(0xFFC4A5FF)
        "CSV" -> InkColors.InkBlueSoft
        "PDF" -> Color(0xFFFF8B7A)
        "EPUB", "MOBI" -> Color(0xFF7FD6A4)
        "WORD" -> InkColors.InkBlueSoft
        "SPREADSHEET" -> Color(0xFF7FD6A4)
        "PRESENTATION" -> InkColors.EmberDeep
        "IMAGE" -> InkColors.Teal
        "ARCHIVE" -> InkColors.Ember
        else -> Color(0xFF9DB7FF)
    }
}

private val InkScheme = darkColorScheme(
    primary = InkColors.InkBlue,
    onPrimary = Color(0xFF0A1024),
    primaryContainer = Color(0xFF1B2A5C),
    onPrimaryContainer = InkColors.InkBlueSoft,
    secondary = InkColors.Teal,
    onSecondary = Color(0xFF04201D),
    secondaryContainer = Color(0xFF123B3A),
    onSecondaryContainer = Color(0xFFA8F3EC),
    tertiary = InkColors.Ember,
    onTertiary = Color(0xFF2B1A05),
    background = InkColors.Void,
    onBackground = InkColors.Text,
    surface = InkColors.Surface,
    onSurface = InkColors.Text,
    surfaceVariant = InkColors.Card,
    onSurfaceVariant = InkColors.Muted,
    outline = InkColors.Stroke,
    outlineVariant = InkColors.StrokeSoft,
    error = InkColors.Danger,
    onError = Color(0xFF2B0808),
    surfaceContainerLowest = Color(0xFF080B12),
    surfaceContainerLow = InkColors.Surface,
    surfaceContainer = InkColors.Card,
    surfaceContainerHigh = InkColors.CardHigh,
    surfaceContainerHighest = Color(0xFF1E2839),
)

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

@Composable
fun InkDarkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = InkScheme,
        typography = InkTypography,
        content = content,
    )
}
