package app.inkdark.reader.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkdark.reader.BuildConfig
import app.inkdark.reader.ui.brand.FormatBadge
import app.inkdark.reader.ui.brand.InkAurora
import app.inkdark.reader.ui.brand.InkMark
import app.inkdark.reader.ui.brand.Wordmark
import app.inkdark.reader.ui.components.InkCard
import app.inkdark.reader.ui.components.ScreenHeader
import app.inkdark.reader.ui.components.SectionLabel
import app.inkdark.reader.ui.theme.InkColors
import app.inkdark.reader.ui.theme.badgeColor

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize().background(InkColors.Void)) {
        InkAurora(modifier = Modifier.fillMaxSize(), intensity = 0.7f)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ScreenHeader(
                title = "About",
                subtitle = "InkDark ${BuildConfig.VERSION_NAME}",
                onBack = onBack,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // ---------- Brand hero ----------
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(InkColors.CardTintStart, InkColors.Card, InkColors.CardTintEnd)))
                        .border(1.dp, InkColors.Stroke, RoundedCornerShape(24.dp))
                        .padding(horizontal = 18.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    InkMark(size = 78.dp)
                    Spacer(Modifier.height(10.dp))
                    Wordmark(fontSize = 31.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Read anything. Stay in the dark.",
                        color = InkColors.Muted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HeroChip("v${BuildConfig.VERSION_NAME}", InkColors.InkBlueSoft)
                        HeroChip("local-first", InkColors.Teal)
                        HeroChip("signed updates", InkColors.Ember)
                    }
                }

                // ---------- Privacy promise ----------
                SectionLabel("Privacy by design")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpecRow(
                        icon = Icons.Rounded.SystemUpdate,
                        accent = InkColors.Teal,
                        title = "Network only for signed updates",
                        detail = "Reading, decoding, extraction and your library never touch the network. InkDark requests INTERNET for one job only: checking the official release channel for a newer version and downloading it over HTTPS. REQUEST_INSTALL_PACKAGES is used solely to hand a verified package to Android's system installer. Before installation, the SHA-256 checksum, package name, version and signing certificate must all match. Storage access is optional, read-only and granted only when you allow it in Security (READ_EXTERNAL_STORAGE on Android 8–10, \"All files access\" on Android 11+); InkDark never opens a permission page on its own, and the system file picker works without it. No write, location, camera, microphone, contacts or analytics access is requested; USE_BIOMETRIC and USE_FINGERPRINT exist only for biometric unlock.",
                    )
                    SpecRow(
                        icon = Icons.Rounded.CloudOff,
                        accent = InkColors.InkBlueSoft,
                        title = "No cloud, no accounts, no telemetry",
                        detail = "There is no sign-in, no analytics, no crash uploader and no advertising SDK. Android cloud backup and device transfer are switched off. Update checks send no documents, library entries or identifiers.",
                    )
                    SpecRow(
                        icon = Icons.Rounded.Storage,
                        accent = InkColors.Ember,
                        title = "Files stay where they are",
                        detail = "Documents open read-only through the system file picker or when shared from another app. InkDark reads and extracts a file on-device when you open it and never uploads, copies or edits your originals. Archive previews stay in memory and are never written to disk.",
                    )
                }

                // ---------- Formats ----------
                SectionLabel("What InkDark reads")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FormatLine(
                        badges = listOf("TXT", "LOG"),
                        color = InkColors.InkBlueSoft,
                        title = "Text & logs",
                        detail = "Plain text, logs, INI/CFG/ENV/properties, YAML, TOML. Logs get level tinting and line numbers.",
                    )
                    FormatLine(
                        badges = listOf("MD"),
                        color = InkColors.Teal,
                        title = "Markdown",
                        detail = "Rendered headings, lists, task lists, tables, quotes, code blocks with copy — or raw source.",
                    )
                    FormatLine(
                        badges = listOf("<>"),
                        color = InkColors.EmberDeep,
                        title = "HTML",
                        detail = "Reader mode extracts the article; Original renders offline in a locked-down WebView; Source shows highlighted markup.",
                    )
                    FormatLine(
                        badges = listOf("{ }", "</>"),
                        color = InkColors.InkBlue,
                        title = "JSON & XML",
                        detail = "JSON, JSONC, JSONL and XML validate on-device into collapsible trees. Malformed files show line and column and fall back to highlighted source.",
                    )
                    FormatLine(
                        badges = listOf("CSV", "TSV"),
                        color = InkColors.Good,
                        title = "CSV & TSV",
                        detail = "RFC 4180 parsing with quote handling, delimiter auto-detection and a sticky header row.",
                    )
                    FormatLine(
                        badges = listOf("KT", "PY", "SH"),
                        color = InkColors.Ember,
                        title = "Code & config",
                        detail = "34 languages including Kotlin, Java, Python, JavaScript/TypeScript, C/C++/C#, Go, Rust, Swift, Shell, PowerShell, SQL, YAML, TOML, Dockerfile and Makefile.",
                    )
                    FormatLine(
                        badges = listOf("PDF", "EPUB", "DOCX", "XLS"),
                        color = InkColors.Coral,
                        title = "Books & documents",
                        detail = "PDFs render real white pages on-device (text, images and layout) with pinch-to-zoom right on the page list, pan, a page overview and a text-layer view. Word DOCX documents render as faithful formatted pages — headings, lists, bordered tables and inline bold/italic — in your theme (light or dark); ODT/DOC/RTF render structured blocks or text, and every format keeps a plain-text view. Printing a rendered document keeps headings, emphasis and table grids. Text, code, Markdown, HTML reader, JSON/XML trees, CSV/TSV, EPUB and unencrypted MOBI books, Excel (XLSX/XLS) and PowerPoint (PPTX/PPT) are read on-device, with direct pinch-to-zoom (1×–3×) that reflows text and keeps everything crisp; HTML Original keeps its built-in pinch zoom.",
                    )
                    FormatLine(
                        badges = listOf("PNG", "JPG", "WEBP"),
                        color = InkColors.Teal,
                        title = "Images",
                        detail = "PNG, JPEG, GIF, WebP, BMP and device-supported HEIC/HEIF open in a full-screen viewer with pinch zoom, pan and double-tap zoom.",
                    )
                    FormatLine(
                        badges = listOf("ZIP", "7Z", "TAR"),
                        color = InkColors.InkBlue,
                        title = "Archives",
                        detail = "ZIP, TAR, GZ, TGZ, BZ2, XZ and 7z archives list their contents and preview text, documents and images on-device. Password-protected ZIP (traditional ZipCrypto) and 7z archives ask for the password and decrypt in memory; the password is never saved.",
                    )
                    Text(
                        text = "Honest limits: InkDark does not bundle an offline OCR engine, so scanned PDFs and images render as page pixels without searchable text; any text layer already embedded in a PDF is still used. Encrypted or DRM-protected PDFs and e-books aren't opened. Traditional ZipCrypto-protected ZIP files and password-protected 7z archives can be unlocked with a password you type; AES ZIP and other DRM formats are refused. Legacy DOC/XLS/PPT extraction is best-effort. RAR is proprietary and refused with a clear message.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                // ---------- Suite ----------
                SectionLabel("Inside the reader")
                InkCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpecRow(
                        icon = Icons.Rounded.AutoStories,
                        accent = InkColors.InkBlueSoft,
                        title = "Reading Mode Suite",
                        detail = "App chrome in Dark, true-black AMOLED, Light or System theme · reading pages match the app theme by default (Void, AMOLED or Paper) with a one-tap dark/light toggle in the reader · 12 page themes — Paper (pure white), Sepia, Solar, Sage, Void, AMOLED, Gray, Nord, Dracula, Gruvbox, Ocean and Plum — plus custom colours · warm night filter off by default · extra dim · serif/sans/mono type with size and line-height controls · imported TTF/OTF fonts · direct pinch-to-zoom (1×–3×) in all text-based views · focus ruler · word wrap and line numbers · side margins, edge tap zones, volume-key paging and toolbar side · keep screen on · per-file settings memory.",
                    )
                    SpecRow(
                        icon = Icons.Rounded.Bolt,
                        accent = InkColors.Ember,
                        title = "Reader power tools",
                        detail = "Notes and highlights · select, copy and share text on rendered PDF pages · notes & highlights hub with Markdown/JSON export · bookmark manager with rename, sort and jump · collections, tags and smart shelves · archive entry save · filtered CSV and reader-article export · reading stats dashboard · best-effort outlines · document inspector with SHA-256 · local full-text library search · multi-document tabs, split view and pinned tabs · text editor with save-as and in-place save when the provider allows it · export and system print · line diff compare · JSONPath and XPath queries · CSV sort/filter/stats/freeze/copy · log levels, timestamps, tail and regex search · password-protected ZIP (ZipCrypto) and 7z archives · JSON backup and restore · signed updates with checksum and signer verification.",
                    )
                    SpecRow(
                        icon = Icons.Rounded.CloudOff,
                        accent = InkColors.Teal,
                        title = "Automation & read-aloud",
                        detail = "Per-format smart profiles · custom When → Then rules across format, extension, filename, size, time window, battery, incognito and first open, applying themes, night filter, dim, typography, view modes, focus, auto-scroll, sleep timer or keep-screen-on · weekday and weekend auto-night schedules with night themes · battery-aware reading · reading-flow automation for long files, auto-bookmark on close and EPUB read-aloud with sleep timer · privacy schedules (auto-lock hours, clear clipboard on screen off, always-incognito formats and patterns) · before-opening automation preview · multi-condition AND/OR rules with one-tap templates, rule-only import/export, a conflict & priority health view and a recently-applied inspector · stale-recents and content-index cleanup · backup reminders and weekly local backup to a picked folder · auto-resume to the exact position · auto-scroll at five speed levels · read-aloud with the offline system TTS engine (speed, pitch, voice, sleep timer, resume position) · optional local reading goals, streaks and a local reading-stats dashboard · a What's New pop-up with a Download button when a newer signed release is published · no accounts, no sync and no notifications.",
                    )
                    SpecRow(
                        icon = Icons.Rounded.GppGood,
                        accent = InkColors.Teal,
                        title = "Privacy & security",
                        detail = "App lock with a salted PBKDF2 PIN and exponential lockout · biometric unlock · incognito mode · FLAG_SECURE screenshot protection · clipboard auto-clear and instant clear · blocked tapjacking (filterTouchesWhenObscured) · in-app security audit.",
                    )
                }

                // ---------- Tech & credits ----------
                SectionLabel("Built with")
                InkCard(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Kotlin 2.0 · Jetpack Compose · Material 3 · AndroidX", color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Open-source components: Kotlin (Apache-2.0), Jetpack Compose and AndroidX (Apache-2.0), Material Icons (Apache-2.0), Jsoup (MIT) for offline HTML extraction, Apache Commons Compress (Apache-2.0) and XZ for Java (public domain) for archive extraction. PDF, e-book and Office text extraction is original pure-Kotlin code bundled in the app; PDF pages are drawn with Android's built-in PdfRenderer. System text-to-speech and BiometricPrompt are provided by Android.",
                        color = InkColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    Box(Modifier.fillMaxWidth().height(1.dp).background(InkColors.StrokeSoft))
                    Text(
                        text = "${BuildConfig.APPLICATION_ID} · version ${BuildConfig.VERSION_NAME}",
                        color = InkColors.Faint,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Text(
                    text = "Made for long nights and long documents.",
                    color = InkColors.Faint,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HeroChip(text: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = text, color = color, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun SpecRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    detail: String,
) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
        }
        Column(modifier = Modifier.weight(1f).padding(start = 11.dp)) {
            Text(text = title, color = InkColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = detail,
                color = InkColors.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun FormatLine(
    badges: List<String>,
    color: Color,
    title: String,
    detail: String,
) {
    Row(verticalAlignment = Alignment.Top) {
        Row(
            modifier = Modifier.width(86.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            badges.forEach { b -> FormatBadge(b, color) }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = InkColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = detail,
                color = InkColors.Muted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}
