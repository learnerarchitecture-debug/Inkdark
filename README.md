<p align="center">
  <img src="branding/inkdark-feature-graphic.png" alt="InkDark — Read anything. Stay in the dark." width="820" />
</p>

<h1 align="center">🌙 InkDark</h1>

<p align="center">
  <strong>Read anything. Stay in the dark.</strong><br/>
  A local-first, read-only Android reader for text-based documents — logs, configs, Markdown,
  HTML, JSON, XML, CSV and 34 languages of source code, with a first-class dark reading surface.
</p>

<p align="center">
  <a href="https://github.com/learnerarchitecture-debug/Inkdark/releases/latest">
    <img src="https://img.shields.io/badge/%E2%AC%87%EF%B8%8F_Download_InkDark_1.1.1-2EA043?style=for-the-badge&logo=android&logoColor=white" alt="Download InkDark 1.1.1" />
  </a>
  <a href="https://github.com/learnerarchitecture-debug/Inkdark/releases/tag/v1.1.1">
    <img src="https://img.shields.io/badge/Release_Notes-v1.1.1-7C5CFF?style=for-the-badge&logo=github&logoColor=white" alt="Release notes v1.1.1" />
  </a>
  <a href="https://github.com/learnerarchitecture-debug/Inkdark/actions/workflows/android.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/learnerarchitecture-debug/Inkdark/android.yml?branch=main&style=for-the-badge&label=CI&logo=github" alt="CI status" />
  </a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Version-1.1.1-7C5CFF?style=flat-square" alt="Version 1.1.1" />
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.0.21" />
  <img src="https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose Material 3" />
  <img src="https://img.shields.io/badge/Tests-65_passing-2EA043?style=flat-square" alt="65 tests passing" />
  <img src="https://img.shields.io/badge/Reading-100%25_local-0EA5E9?style=flat-square" alt="Reading is 100% local" />
  <img src="https://img.shields.io/badge/Updates-SHA--256_%2B_signer_verified-F59E0B?style=flat-square" alt="Updates verified with SHA-256 and signer certificate" />
</p>

<p align="center">
  <sub>No accounts · No ads · No telemetry · Network access only for verified, signed updates</sub>
</p>

---

## ✨ Feature Highlights

<p align="center">
  <img src="https://img.shields.io/badge/%F0%9F%8C%99_Reading-5_themes_%C2%B7_focus_ruler_%C2%B7_auto--scroll-7C5CFF?style=for-the-badge" alt="Reading: 5 themes, focus ruler, auto-scroll" />
  <img src="https://img.shields.io/badge/%F0%9F%94%8E_Formats-34_languages_%C2%B7_Markdown_%C2%B7_JSON_%C2%B7_XML_%C2%B7_CSV-0EA5E9?style=for-the-badge" alt="Formats: 34 languages, Markdown, JSON, XML, CSV" />
</p>
<p align="center">
  <img src="https://img.shields.io/badge/%F0%9F%94%90_Privacy-PIN_%C2%B7_incognito_%C2%B7_clipboard_auto--clear-10B981?style=for-the-badge" alt="Privacy: PIN, incognito, clipboard auto-clear" />
  <img src="https://img.shields.io/badge/%E2%9C%A8_New_in_1.1.1-Storage_scan_%C2%B7_folder_picker_%C2%B7_reliable_open-EC4899?style=for-the-badge" alt="New in 1.1.1: storage scan, folder picker, reliable file open" />
</p>

| 🌙 **Reading Mode Suite** | 🗂️ **Formats & Views** | 🛡️ **Privacy & Security** |
| :--- | :--- | :--- |
| 🎨 **5 page themes** — Void, AMOLED, Sepia, Paper, Gray<br>🔆 **Night filter & extra dim** (0–100 %)<br>📏 **Focus ruler** & per-file settings memory<br>👆 **Keep screen on** while reading<br>🎯 **Focus mode**, auto-scroll & read-aloud | 📝 **Markdown** rendered blocks or raw source<br>🧩 **JSON / XML** collapsible trees with error cards<br>📊 **CSV / TSV** tables with delimiter detection<br>🌐 **HTML** reader, locked-down original, source<br>💻 **34 languages** with syntax highlighting | 🔐 **App lock** — salted PBKDF2 PIN + biometrics<br>🕵️ **Incognito mode** & `FLAG_SECURE` screenshots off<br>📋 **Clipboard auto-clear** + clear clipboard now<br>🔄 **Signed updates** — SHA-256 + signer verified<br>📂 **Open a file** — optional read-only storage scan, folder picker & system picker<br>🚫 **No analytics, ads, cloud backup or telemetry** |

<p align="center">
  <sub>💡 Reading, decoding and your library never touch the network. The only network capability is the built-in updater for verified, signed releases.</sub>
</p>

---

## 🚀 What's new in 1.1.1

| | Feature | Highlight |
| :---: | :--- | :--- |
| 📂 | **Read-only storage scan** | A new **Open a file** hub asks for the right storage permission for your Android version (`READ_EXTERNAL_STORAGE` on Android 8–10, "All files access" on Android 11+) and scans local storage for supported text files. Hidden folders, app data and media libraries are skipped, and nothing is written or uploaded. Declining still leaves the other open routes available. |
| 🗂️ | **Folder browser & system picker** | Grant a folder through Android's Storage Access Framework (persisted read-only) or use the system file picker — no storage permission needed for either. Scanned files are searchable by name or folder. |
| 📄 | **Reliable file opening** | Scanned `file://` results and `content://` URIs both open read-only; document providers get a display-name fallback, generic `application/octet-stream` reports reach the reader instead of being rejected, and magic-byte checks refuse PDF, EPUB/MOBI, Office, image and archive data. Permission and missing-file errors are now specific and actionable. |
| 🔄 | **Also in this release** | All 1.1.0 features remain: signed auto-updates (SHA-256 + signer verified), keep screen on, clear clipboard now and per-file reading settings. |

---

## 🛠️ What it does

### 🌙 Reading Mode Suite
- 🎨 Five page themes: **Void**, **AMOLED** (true black), **Sepia**, **Paper** and **Gray**.
- 🌇 **Night filter** (warm amber overlay) and **extra dim**, each 0–100 %, applied over the
  document without dimming the controls.
- 🔤 Serif / Sans / Mono reading type with font size, line height, word wrap and line numbers.
- 📏 **Focus ruler** that highlights the line you are reading.
- 👆 **Keep screen on** per file (optional default) so the display stays awake while reading.
- 🧠 **Per-file settings memory**: every document keeps its own theme, typography and view mode;
  reset to the format baseline at any time.
- 🎯 Immersive **focus mode** (hides system bars and chrome; controls return with a tap).
- ▶️ **Auto-scroll** at five speed levels and 🔊 **read-aloud** through the device's TTS engine.

### 🗂️ Formats and views

| Group | Extensions | Views |
| --- | --- | --- |
| 📄 Plain text & config | `txt`, `text`, `nfo`, `me`, `ini`, `cfg`, `conf`, `env`, `properties`, `diz`, plus dotfiles/names like `.gitignore`, `.editorconfig`, `README`, `LICENSE`, `AUTHORS`, `CHANGELOG` | Line reader with optional line numbers, word wrap and focus ruler |
| 📝 Markdown | `md`, `markdown`, `mdx`, `mdown`, `mkd` | Rendered blocks (headings, lists, task lists, tables, quotes, code blocks with copy) or raw source |
| 🌐 HTML | `html`, `htm`, `xhtml` | Reader mode (on-device article extraction), Original (locked-down WebView) or Source |
| 🧩 JSON family | `json`, `jsonc`, `json5`, `geojson`, `webmanifest`, `jsonl`, `ndjson` | Validated collapsible tree with search, or highlighted source with a positioned error card. JSONC/JSON5 accept comments and trailing commas; JSON Lines gets a virtual array root |
| 📐 XML family | `xml`, `xsd`, `xsl`, `xslt`, `xaml`, `plist`, `svg`, `rss`, `atom`, `opml` | Collapsible element tree with element/attribute counts, or highlighted source with line/column errors |
| 📊 CSV / TSV | `csv`, `tsv` | RFC 4180 table with sticky header, shared horizontal scroll, delimiter auto-detection, or raw source |
| 💻 Code & config | 34 languages incl. Kotlin, Java, Python, JS/TS, C/C++/C#, Go, Rust, Swift, Ruby, PHP, Dart, Lua, R, Shell, PowerShell, SQL, CSS, YAML, TOML, Dockerfile, Makefile | Highlighted line reader with line numbers |

**🚫 Out of scope by design:** PDF, EPUB, MOBI, Office documents (DOCX/XLSX/PPTX), images and
archives. Unsupported files are politely refused instead of silently mangled.

Large files are capped at **12 MB / 2.5M characters** with a clear banner; known binary formats
(PDF, EPUB/MOBI, Office, images, archives) are refused by magic bytes, other binary-looking data
is flagged as binary with a legacy-encoding retry, and files with an opaque name and generic MIME
type still go through the same text/binary check before anything is shown. Text decoding is fully
on-device: BOM sniffing,
strict UTF-8 with Windows-1252 fallback, manual encoding override (UTF-8, UTF-16 LE/BE,
Windows-1252, ISO-8859-1), and CSV row cap of 5,000 rows.

### ⚡ Automation
- 🧠 **Smart per-format profiles** pick the right font, spacing, line numbers and view mode the
  first time a format is opened.
- 📌 **Auto-resume** restores the exact line, block, tree item or table row.
- 🌗 **Auto-night schedule** warms new documents during your local night hours (local clock only,
  no network time or location).
- ▶️ **Auto-scroll**, **read-aloud speed**, and 💾 **JSON backup & restore** through the system
  file picker (library metadata, progress, bookmarks and settings — never your PIN, biometric
  flag or the documents themselves).
- 🔄 **Software updates**: automatic check at launch (on by default, at most once every 24 hours,
  can be turned off), a manual **Check for updates** action, download progress and a verified
  hand-off to Android's system installer.

### 🛡️ Privacy & security
- 🏠 **Reading and scanning stay on-device.** Document text, scan results, library entries,
  progress and bookmarks are never uploaded. The only network traffic is the updater contacting the official release
  channel over HTTPS from an allowlisted host set; update requests contain no documents,
  library entries or identifiers. The gate (`scripts/verify-offline.ps1`) enforces the
  network boundary in source, dependencies, manifests and the built APK.
- ✅ **Verified updates**: the latest release's APK must match its published SHA-256 digest, the
  same package name, a strictly newer version and the same signing certificate as the
  installed app before the system installer is opened. Redirects are followed manually and
  every hop is re-validated; sizes are capped. Debug builds never auto-check and never install
  release updates.
- 🔐 **App lock**: 4–6 digit PIN stored as salted **PBKDF2-HMAC-SHA256** (60,000 rounds), with
  exponential lockout after repeated failures, plus **biometric unlock** via AndroidX
  BiometricPrompt.
- 🕵️ **Incognito mode**: nothing opened while it is on touches the library, progress, bookmarks
  or per-file settings.
- 📵 **`FLAG_SECURE`** whenever app lock or incognito is active: blocks screenshots, screen
  recording and app-switcher previews.
- 📋 **Clipboard hygiene**: **auto-clear** (off / 15 s / 30 s / 1 min / 2 min) for copied
  passages plus **Clear clipboard now** for an instant wipe.
- ☁️ **No Android cloud backup or device transfer**; app data stays in app-private storage.
- 🚧 **`filterTouchesWhenObscured`** to reject tapjacking overlays.
- 🔒 **Locked-down HTML viewer**: JavaScript off, network loads blocked, images and media
  hidden, file/content access off, strict `default-src 'none'` CSP, navigation intercepted,
  every subresource request answered locally.
- 🧾 **In-app Security audit** that reports the actual state of every protection.

See [SECURITY.md](SECURITY.md) for the full model and verification steps.

---

## 📦 Download & install

<p align="center">
  <a href="https://github.com/learnerarchitecture-debug/Inkdark/releases/latest">
    <img src="https://img.shields.io/badge/%E2%AC%87%EF%B8%8F_Download_InkDark_1.1.1-2EA043?style=for-the-badge&logo=android&logoColor=white" alt="Download InkDark 1.1.1" />
  </a>
  <a href="https://github.com/learnerarchitecture-debug/Inkdark/releases/download/v1.1.1/InkDark-1.1.1.apk">
    <img src="https://img.shields.io/badge/Direct_APK-1F6FEB?style=for-the-badge&logo=android&logoColor=white" alt="Direct APK download" />
  </a>
  <a href="https://github.com/learnerarchitecture-debug/Inkdark/releases">
    <img src="https://img.shields.io/badge/All_Releases-7C5CFF?style=for-the-badge&logo=github&logoColor=white" alt="All releases" />
  </a>
</p>

Signed release APKs (`InkDark-1.1.1.apk`) are attached to GitHub Releases. The latest release
also ships inside the app: **Automation → Software updates** can check, download and verify it
for you. The debug APK is available from the latest **Android CI** workflow run (artifact
`inkdark-debug-apk`), or build it yourself:

```powershell
# From the InkDark folder, with JDK 17 and Android SDK 35 available:
$env:JAVA_HOME = "C:\path\to\jdk-17"
$env:ANDROID_HOME = "C:\path\to\android-sdk"
.\gradlew.bat :app:assembleDebug --no-daemon
# -> app\build\outputs\apk\debug\app-debug.apk
```

On macOS/Linux use `./gradlew :app:assembleDebug`. The debug build installs alongside a
release build as `app.inkdark.reader.debug` ("InkDark debug").

**🔐 Release 1.1.1 checksum**

```text
SHA-256 (InkDark-1.1.1.apk):
10c347e2d8e75debb9b4714f21ae3da43ebe1dd1d1a17e9fac26be7859d8c5ea
```

### 🧰 Requirements
- ☕ **JDK 17** (Gradle 8.9 wrapper is included)
- 🤖 **Android SDK** with platform `android-35` and build-tools `35.0.0` (34.0.0 also works)
- 📱 Android device or emulator on API 26+

`local.properties` (pointing at your SDK) is git-ignored; set `ANDROID_HOME` or create it.

### 🧪 Tests and the privacy gate

```powershell
.\gradlew.bat :app:testDebugUnitTest --no-daemon   # 65 unit tests: parsers, profiles, decoding, binary magic, formats, updater helpers
.\scripts\verify-offline.ps1                       # privacy gate (source, deps, manifests, APK)
```

`scripts/verify-offline.ps1` keeps its v1.0 filename for continuity but enforces the same
boundary: reading and scanning stay on-device, and network access is limited to verified signed
updates. It fails the build if:

1. source code outside `update/UpdateClient.kt` references `java.net`, sockets, HTTP clients,
   network/analytics SDKs or enables WebView JavaScript / bridges / loadUrl to anything but
   `about:blank`;
2. the updater's URL literals are not HTTPS on the allowlisted release hosts, or its hardening
   (manual redirect validation, size caps, required SHA-256 digest) is missing;
3. the update checksum, package/version and signing-certificate verification or the system
   installer hand-off are missing;
4. a dependency declaration pulls in a network, analytics or ad library;
5. the source manifest declares anything other than `INTERNET`, `REQUEST_INSTALL_PACKAGES`,
   `READ_EXTERNAL_STORAGE` (with `maxSdkVersion="29"`) and `MANAGE_EXTERNAL_STORAGE`, omits
   `requestLegacyExternalStorage="true"`, or enables backup / cleartext traffic;
6. a merged manifest contains anything other than those four permissions, the two normal
   biometric permissions (`USE_BIOMETRIC`, `USE_FINGERPRINT`) and androidx.core's
   self-defined signature permission, or loses the `READ_EXTERNAL_STORAGE` API-29 cap;
7. a built APK requests any other permission or lacks the required update and read-only storage
   permissions (`aapt2 dump permissions`).

### 🔏 Release builds

Release output is minified and resource-shrunk. Signing is supplied from the environment so no
key material is ever committed:

```powershell
$env:INKDARK_KEYSTORE_FILE = "C:\keys\inkdark-release.jks"
$env:INKDARK_KEYSTORE_PASSWORD = "..."
$env:INKDARK_KEY_ALIAS = "inkdark"
$env:INKDARK_KEY_PASSWORD = "..."
.\gradlew.bat :app:assembleRelease --no-daemon
```

Without those variables `assembleRelease` produces an unsigned APK. Updates are only accepted
when signed with the same key as the installed app, so keep the release keystore safe: losing
it means future signed updates cannot be installed over an existing copy.

### 🤖 CI

`.github/workflows/android.yml` runs on Ubuntu with JDK 17 and Android SDK 35:
privacy gate (source scan) → unit tests → debug build → privacy gate (merged manifest + APK) →
uploads the test report and debug APK. It runs on pushes to `main`/`master`, tags `v*`, pull
requests and manual dispatch.

---

## 📖 Using InkDark

1. **First launch** shows a short brand intro. Tap **Open a file** to choose how to reach your
   documents: allow optional read-only storage access to scan supported text files on-device,
   pick a folder through the system folder picker (persisted read-only, no extra permission), or
   use the system file picker. You can also share text/files into InkDark from another app.
2. **Home** lists recents with a format badge, reading progress, search, category filters,
   favorites and sort. The toolbar toggles library search, **incognito**, **Security & privacy**
   and **Settings**.
3. **Reader** opens full-screen. The top bar has Back, search, a **⋯** menu (reading settings,
   bookmarks, add bookmark, focus mode, reload) and the dock has settings, auto-scroll,
   read-aloud, add bookmark and focus mode.
4. **Security & privacy** → app lock, biometrics, auto-lock timer, incognito, lock timeout and
   the live security audit.
5. **Automation** → format profiles, rules, auto-scroll/TTS defaults, backup/restore, software
   updates, and the danger zone for clearing library history (files on disk are never touched).
6. **About** → version, privacy model, supported formats and credits.

---

## 🗂 Project structure

```
InkDark/
├─ app/src/main/java/app/inkdark/reader/
│  ├─ MainActivity.kt            FragmentActivity host, splash, edge-to-edge, incoming intents
│  ├─ InkDarkApp.kt              Application graph (SharedPreferences-backed stores + updater)
│  ├─ core/                      Formats, TextDecode, BinarySignatures, StorageAccess, Prefs, Util, DocumentLoader
│  ├─ data/                      LibraryStore (recents/progress/bookmarks/settings) + BackupCodec
│  ├─ security/                  AppLockStore (PBKDF2 PIN), LockManager, Privacy (FLAG_SECURE, clipboard, biometric)
│  ├─ automation/                AutoProfiles (per-format baselines, auto-night)
│  ├─ update/                    UpdateModels, UpdateClient (only network code), UpdateManager (verify + install)
│  ├─ engines/
│  │  ├─ code/                   34 syntax definitions + highlighter
│  │  ├─ markdown/               Block model, Markdown parser, inline renderer, plain-text projection
│  │  ├─ html/                   Offline reader-mode extraction (Jsoup)
│  │  ├─ json/                   Strict/lenient JSON + JSON Lines parser and tree model
│  │  ├─ xml/                    XmlPullParser-based tree/error model
│  │  ├─ csv/                    RFC 4180 CSV/TSV parser with delimiter detection
│  │  └─ text/                   Search range/highlight helpers
│  ├─ tts/                       System TextToSpeech wrapper
│  └─ ui/
│     ├─ theme/                  InkColors, PageThemes, syntax palettes, Material theme
│     ├─ brand/                  InkAurora, InkMark, Wordmark, FormatBadge, BrandLockup
│     ├─ components/             Shared cards, chips, sliders, switches, swatches
│     ├─ intro/                  First-launch brand animation
│     ├─ home/                   Library
│     ├─ reader/                 ReaderScreen + line/block/JSON/XML/CSV/HTML views + chrome + settings sheet
│     ├─ lock/                   Lock screen (PIN keypad + biometrics)
│     ├─ settings/               Settings
│     ├─ security/               Security & privacy + audit + PIN dialogs
│     ├─ automation/             Automation + backup/restore + update card
│     ├─ storage/                Open a file hub: read-only storage scan, folder + system pickers
│     ├─ about/                  About
│     └─ navigation/             InkDarkRoot (routes, intents, lock gate, snackbars)
├─ app/src/test/                 65 JVM unit tests
├─ app/src/main/res/             Strings, themes, data extraction rules, FileProvider paths, icons, splash
├─ branding/                     Logo/mark SVGs, icon PNGs, brand sheet, generator script
├─ scripts/verify-offline.ps1    Privacy & network gate (kept filename)
└─ .github/workflows/android.yml CI
```

State is kept in plain `SharedPreferences` + `org.json` (no Room, DataStore or navigation
library), so the APK stays small and fully transparent. Navigation is a single saveable route
plus a serialized reader target, and the lock screen is composed on top of everything as a gate.

---

## 🔑 Permissions

InkDark's **own** manifest declares only the permissions needed for signed updates and optional
read-only local scanning. The complete set in the merged manifest and final APK is:

| Permission | Why | Type |
| --- | --- | --- |
| `android.permission.INTERNET` | Check the official release channel and download a newer signed package over HTTPS. Never used for reading or scanning, telemetry or anything else | Normal, granted at install |
| `android.permission.REQUEST_INSTALL_PACKAGES` | Hand a verified update package to Android's system installer; the user must also allow installs from InkDark in system settings | Special app access, off until the user allows it |
| `android.permission.READ_EXTERNAL_STORAGE` (`maxSdkVersion="29"`) | Optional read-only scan of supported text files on Android 8–10. Requested at runtime only when you tap **Allow storage access**; never used to write | Runtime on Android 8–10 only |
| `android.permission.MANAGE_EXTERNAL_STORAGE` | Optional read-only scan of supported text files on Android 11+. Requested through the system "All files access" screen only when you tap **Allow All files access**; InkDark lists supported text formats only and never writes | Special app access, off until the user allows it |
| `android.permission.USE_BIOMETRIC` | Fingerprint/face unlock via AndroidX BiometricPrompt | Normal, granted at install |
| `android.permission.USE_FINGERPRINT` | Legacy alias used by the same library on older Android versions | Normal, granted at install |
| `app.inkdark.reader(.debug).DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Signature-level self permission generated by `androidx.core` for safe runtime receivers | Signature |

Both storage permissions are optional: you can decline them and still open files through
**Choose folder** (Storage Access Framework, persisted read-only) or **System picker**, or by
sharing/opening a document from another app. The local scan skips hidden folders, app data and
media libraries, reads files only when you tap them, and never modifies or uploads anything.
There is **no write-storage, media-library, location, camera, microphone, contacts,
notifications or overlay permission**. Network access is confined by code and the gate to the
updater's allowlisted HTTPS release hosts.

---

## 🕰️ Changelog

### 1.1.1
- New **Open a file** hub with optional read-only storage access: runtime
  `READ_EXTERNAL_STORAGE` on Android 8–10 (`maxSdkVersion 29`) and "All files access"
  (`MANAGE_EXTERNAL_STORAGE`) on Android 11+, requested only from the in-app button.
- On-device storage scan for supported text formats with search, plus **Choose folder**
  (Storage Access Framework, persisted read-only) and **System picker** fallback.
- Reliable opening of scanned `file://` files and opaque `content://` documents: display-name
  fallback via `DocumentsContract`, generic `application/octet-stream` hand-off, magic-byte
  refusal of PDF/EPUB/MOBI/Office/image/archive data, and specific permission/missing-file
  error messages.
- Privacy gate now enforces the four-permission allowlist, the API-29 storage cap and
  `requestLegacyExternalStorage`; docs and in-app copy updated truthfully. 3 new decoding/
  binary-signature tests (65 total).

### 1.1.0
- Auto-update center with throttled automatic checks (24 h, on by default, can be disabled),
  manual checks, download progress, checksum verification (SHA-256), package/version and
  signing-certificate checks, and hand-off to the system installer. Debug builds reject
  release installs.
- "Keep screen on" reader toggle and default.
- "Clear clipboard now" Settings action.
- Truthful network/permission copy in the intro, Home, About, Security and Automation screens;
  "34 languages" correction.
- Reworked privacy & network gate (same script path) with updater allowlist and verification
  checks; 8 new updater unit tests.

### 1.0.0
- Initial release: offline read-only reader with 34-language highlighting, Markdown/HTML/JSON/
  XML/CSV views, reading themes, focus ruler, auto-scroll, TTS, app lock, incognito, clipboard
  auto-clear and in-app security audit.

---

## 📚 Documentation

- [BRANDING.md](BRANDING.md) — logo, palette, typography, motion and voice
- [SECURITY.md](SECURITY.md) — security & privacy model, threat boundaries and verification

<p align="center">
  <strong>🌙 Built for long nights and long documents.</strong>
</p>
