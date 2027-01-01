# InkDark Security & Privacy

InkDark is a local-first document reader. Reading, decoding, extraction and library data never
leave the device. It has no accounts, no telemetry, no ads and no analytics. The only network
capability is the built-in updater, which checks the official release channel and downloads a
newer signed package over HTTPS. Documents are opened read-only by default; the only write path
is the explicit text editor, which can save only to a destination the user chooses through the
system picker and only when that provider grants write access. This document describes what the
app actually does, which guarantees are enforced automatically, and where the limits are.

---

## 1. Security posture at a glance

| Property | Implementation | Enforced by |
| --- | --- | --- |
| Network access limited to signed updates | One network client (`update/UpdateClient.kt`); HTTPS only; host allowlist `api.github.com`, `github.com`, `objects.githubusercontent.com`, `release-assets.githubusercontent.com`; redirects re-validated; size caps; no credentials or identifiers sent | `scripts/verify-offline.ps1` (source, Gradle, manifests, APK) + unit tests + CI |
| Minimal permissions | Source manifest declares `INTERNET` + `REQUEST_INSTALL_PACKAGES` (signed updates) and the optional read-only `READ_EXTERNAL_STORAGE` (maxSdkVersion 29) + `MANAGE_EXTERNAL_STORAGE` (one-time storage access); merged manifest adds only the two normal biometric permissions and androidx.core's signature permission | `verify-offline.ps1`, `aapt2 dump permissions` |
| Verified updates | Release requires a `sha256:<64 hex>` digest; APK must be a valid package with the same package name, the announced version, a strictly higher version code and a signing certificate matching the installed app; verification failures delete the download | `UpdateManager.verifyPackage`, `UpdateClient`, gate checks |
| Explicit install consent | Hand-off to Android's system installer requires the user to allow installs from InkDark (`REQUEST_INSTALL_PACKAGES`); the system installer shows its own confirmation and signature check | `UpdateManager`, manifest, `UpdateCard` |
| No cloud backup / transfer | `allowBackup="false"`, `fullBackupContent="false"`, `dataExtractionRules` excluding every domain | `verify-offline.ps1` |
| No cleartext traffic | `usesCleartextTraffic="false"` | `verify-offline.ps1` |
| App lock | 4–6 digit PIN hashed with salted PBKDF2-HMAC-SHA256 (60,000 iterations); optional biometric unlock | `AppLockStore`, `LockScreen` |
| Lockout | From the 5th wrong PIN: 1 min, doubling up to 10 min; state persisted | `AppLockStore.verify` |
| Screenshot / recents protection | `FLAG_SECURE` whenever app lock or incognito is on | `ApplySecureFlag` in `InkDarkRoot` |
| Incognito mode | Skips library, progress, bookmarks, notes, per-file settings, content-index and reading-goal writes; notes live only in the session | `ReaderScreen`, `InkDarkRoot`, `ContentIndexStore`, `ReadingGoalsStore` |
| Clipboard hygiene | Copied passages auto-clear after 15 s / 30 s / 1 / 2 min (configurable, off switch) plus **Clear clipboard now** for an instant wipe | `ClipboardGuard` |
| Tapjacking protection | `filterTouchesWhenObscured = true` on the window decor view | `MainActivity` |
| HTML isolation | Reader mode extracts text with Jsoup; "Original" mode runs a fully locked-down WebView | `HtmlArticle`, `HtmlOriginalView` |
| Read-only by default, explicit saves only | Files open via the system file picker, incoming share/open intents, or an optional one-time read-only storage grant; every extractor and archive reader works in memory (7z listing and PDF page rendering use a short-lived scratch file in the app's private cache, deleted immediately; PDF bytes are unlinked as soon as the renderer opens them). The text editor is the only write path: it uses `ACTION_CREATE_DOCUMENT`/`ACTION_OPEN_DOCUMENT` and writes only when the chosen provider grants write access; no storage permission is requested or required | Manifest, `DocumentLoader`, `StorageAccess`, `engines/docs`, `engines/archive`, `ui/reader/PdfRenderSession.kt`, `core/DocumentSaver.kt` |
| Local content index | Optional short excerpts of opened text files are stored in one app-private JSON file for library content search; capped, never written in incognito, clearable from Security/Automation | `data/ContentIndexStore.kt` |
| Archive passwords | Password-protected traditional ZipCrypto ZIP and 7z archives are decrypted in memory after the user types the password; the password is not persisted; AES ZIP and DRM formats are refused | `engines/archive/ArchiveReader.kt`, `engines/archive/ZipCrypto.kt` |

---

## 2. Network model and offline guarantee

**Reading and extraction are offline.** Document text, extracted content, archive previews,
library entries, progress, bookmarks, settings and PIN material never touch the network, and
InkDark has no telemetry, crash-reporter or ad SDK.
Network code exists in exactly one file (`app/src/main/java/app/inkdark/reader/update/UpdateClient.kt`),
and the privacy gate fails the build if any other source file imports `java.net` /
`javax.net` or uses an HTTP client class.

### What the updater sends

- `GET https://api.github.com/repos/learnerarchitecture-debug/Inkdark/releases/latest` with
  `User-Agent: InkDark/<version>`, `Accept: application/vnd.github+json` and
  `X-GitHub-Api-Version: 2022-11-28`. No cookies, tokens, account data or app data are sent.
- If the latest release is newer, a download `GET` (plus at most 5 manual redirects) for the
  APK asset to the allowlisted HTTPS hosts.
- Manual update checks ignore the automatic throttle. Automatic checks run at launch and
  whenever InkDark returns to the foreground, at most once every 6 hours after a successful
  check, when "Automatic update checks" is enabled (default on). A failed or offline check is
  retried after 15 minutes instead of consuming the full interval, and an app-version change
  triggers a fresh check. Checks never run while the intro or lock gate is showing.

### Host allowlist and transport hardening

- Every URL, including every redirect hop, must be `https://` (port 443 or default), have no
  user-info, and use a host in the allowlist:
  `api.github.com`, `github.com`, `objects.githubusercontent.com`,
  `release-assets.githubusercontent.com`.
- Cleartext HTTP is forbidden in code, and `android:usesCleartextTraffic="false"` is set.
- Redirects are followed manually (`instanceFollowRedirects = false`) so each hop is
  revalidated before it is requested; redirects are capped at 5.
- Connect timeout 15 s, read timeout 20 s. Release JSON is capped at 512 KB; the APK at 80 MB.
  The download is streamed to a `.part` file, its length checked against the asset size, and
  it is moved into place only when complete. Partial or failed downloads are deleted.

### Update verification before install

`UpdateManager.verifyPackage` runs after download and before the UI reaches the Install step:

1. **Checksum**: the asset's published `digest` must be `sha256:<64 hex>` and match the
   SHA-256 of the downloaded file (constant-time comparison). A missing or malformed digest
   fails the check.
2. **Package identity**: `PackageManager.getPackageArchiveInfo` must parse the file, its
   package name must equal `app.inkdark.reader`, its `versionName` must equal the release
   version, and its version code must be strictly greater than the installed app's.
3. **Signer continuity**: the SHA-256 of the archive's signing certificate(s) must include a
   certificate matching the installed app's signer(s) (API 28+ signing certificates, legacy
   `GET_SIGNATURES` below). This is the same identity check Android's package manager enforces
   on update.
4. **System installer hand-off**: the verified file is exposed read-only through the
   non-exported `FileProvider` (`cacheDir/updates/`) with a per-URI read grant and handed to
   the system installer (`ACTION_VIEW`, `application/vnd.android.package-archive`). If the user
   has not allowed installs from InkDark, the app opens the system
   `ACTION_MANAGE_UNKNOWN_APP_SOURCES` screen first. The system installer shows its own
   confirmation and performs the final platform signature check.
5. **Failure cleanup**: any checksum, package, version or signer mismatch deletes the download
   and shows a user-safe error without URLs.

Debug builds (`BuildConfig.DEBUG`) never auto-check and reject manual checks with a clear
"Development builds don't install release updates" message, because the debug variant has a
different package ID and signing key.

### Residual risk

The published digest and download URL come from the same release metadata as the APK. A
compromise of the release channel could therefore alter both the package and its advertised
digest — but the package would still have to be signed by the same certificate as the
installed InkDark app, which the app checks before invoking the installer (and Android checks
again during installation). Protect the release signing key and the release account
accordingly. Update checks reveal the device's IP address and app version to the release
hosts, as any update check does; nothing else about the device or library is sent.

### Other network-adjacent surfaces

- **No networking dependencies.** `app/build.gradle.kts` and `settings.gradle.kts` contain no
  network, analytics, crash-reporting, ad or remote-image library. Runtime dependencies are
  Compose/Material, AndroidX Activity/Core/Biometric/Lifecycle, Kotlin coroutines, Jsoup
  (offline HTML extraction), and Apache Commons Compress with XZ for Java (offline BZ2/XZ/7z
  archive extraction; Apache-2.0 and public domain). The document, e-book and archive extractors
  run on-device; PDF pages are drawn with the platform's built-in `PdfRenderer` (no added
  library), and the updater uses the JDK's `HttpURLConnection` directly.
- **No WebView escapes.** No JavaScript interface, no JavaScript enabled, no file/content URL
  access, and the only `loadUrl` call is `about:blank` during teardown.
- **HTML "Original" view is locked down** (`ui/reader/HtmlOriginalView.kt`):
  - `javaScriptEnabled = false`, `javaScriptCanOpenWindowsAutomatically = false`
  - `blockNetworkLoads = true`, `blockNetworkImage = true`, `loadsImagesAutomatically = false`
  - `allowFileAccess = false`, `allowContentAccess = false`, `domStorageEnabled = false`,
    `databaseEnabled = false`, geolocation off, form data saving off, `LOAD_NO_CACHE`
  - Document is injected as a data string via `loadDataWithBaseURL(null, …)` — never a URL
  - CSP `default-src 'none'; style-src 'unsafe-inline'` plus CSS hiding `img`, `video`, `audio`,
    `iframe`, `object`, `embed`, `svg`, `canvas`, `picture`, `source`
  - Every navigation is intercepted (blocked); every subresource request is answered with an
    empty 200 body from memory; nothing is ever fetched even though the app holds `INTERNET`
  - `WebView.stopLoading()`, `loadUrl("about:blank")`, `removeAllViews()`, `destroy()` on dispose
- **HTML reader mode** uses Jsoup with scripts, styles, frames, forms, media and embedded
  objects stripped before a block model is built.
- **Markdown links** are styled but not tappable; images render as alt text only.
- **SVG** is treated as XML text (tree or highlighted source), never rendered as active content.
- **TTS** uses the system `TextToSpeech` engine on device. Some OEM engines may download voices
  through their own process; InkDark itself sends no text and selects only the device default
  locale.

The privacy gate is documented in [README.md](README.md).

---

## 3. Permissions

`app/src/main/AndroidManifest.xml` declares exactly four permissions: two for the signed
updater and two optional read-only storage permissions granted only when the user allows them.

| Permission | Origin | Protection level | Why it is there |
| --- | --- | --- | --- |
| `android.permission.INTERNET` | InkDark manifest | Normal (install-time) | Contact the allowlisted release hosts over HTTPS to check for and download signed updates. Reading, extraction and archives never use the network. |
| `android.permission.REQUEST_INSTALL_PACKAGES` | InkDark manifest | Special app access (off until the user allows "Install unknown apps" for InkDark) | Hand a verified update package to Android's system installer |
| `android.permission.READ_EXTERNAL_STORAGE` (`android:maxSdkVersion="29"`) | InkDark manifest | Runtime on Android 8–10 only; not requested on Android 11+ | Optional read-only access on Android 8–10 so documents shared from other apps can be opened. The runtime dialog appears only when the user taps "Allow access" in Security; InkDark never opens it on its own. |
| `android.permission.MANAGE_EXTERNAL_STORAGE` | InkDark manifest | Special app access ("All files access", off until the user allows it in system settings); Android 11+ only | Optional read-only access on Android 11+. The system settings screen opens only when the user taps "Allow access" in Security; InkDark never opens it on its own. |

AndroidX libraries merge two more permissions and define one signature permission:

| Permission | Origin | Protection level | Why it is there |
| --- | --- | --- | --- |
| `android.permission.USE_BIOMETRIC` | `androidx.biometric` manifest merge | Normal (install-time) | BiometricPrompt unlock |
| `android.permission.USE_FINGERPRINT` | `androidx.biometric` manifest merge | Normal (install-time) | Legacy biometric API on older Android versions |
| `app.inkdark.reader(.debug).DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | `androidx.core` (self-defined) | Signature | Guards dynamically registered receivers so only this app can target them |

### Read-only storage access

- **Opt-in only:** InkDark never requests storage access automatically and never opens a system
  permission page on its own. The Security screen offers an explicit "Allow access" action: the
  `READ_EXTERNAL_STORAGE` runtime dialog on Android 8–10, or the system "All files access"
  settings screen on Android 11+. Reading is never blocked by the permission state.
- **Only the system picker opens files:** **Open a file** launches
  `ACTION_OPEN_DOCUMENT` (`*/*`, falling back to `ACTION_GET_CONTENT`) via the system file
  picker; there is no storage scanner, folder browser or directory listing in the app.
  Declining storage access therefore leaves every open route fully functional.
- **Read-only:** the app declares no `WRITE_EXTERNAL_STORAGE`, no `READ_MEDIA_*` and no write
  API is used on user storage. `StorageAccess` contains permission-state helpers only.
- **Local only:** picked bytes are streamed into memory, decoded or extracted on-device and
  never sent anywhere. Archive previews stay in memory; the exceptions are 7z listing/preview and PDF page rendering, which each use a short-lived scratch file in the app's private cache directory that is deleted immediately (PDF bytes are unlinked as soon as the renderer opens the descriptor, and leftover files are removed on failure and renderer close). Original files are never modified.
- **Legacy request flag:** `android:requestLegacyExternalStorage="true"` lets raw `file://`
  reads work on Android 10 with `READ_EXTERNAL_STORAGE`; Android 11+ ignores it and uses
  `MANAGE_EXTERNAL_STORAGE` instead.
- **Honest format handling:** supported formats are resolved by extension, MIME type and
  content sniffing. Media, fonts, app packages and unsupported executable types are rejected
  with a clear message; text decoding still refuses binary magic in `BinarySignatures` /
  `TextDecode`, and extracted documents come from pure-Kotlin parsers with size caps (no
  network, no JavaScript, no macro execution).

**There is no write-storage, media-library, location, camera/microphone, contacts,
notification or overlay (`SYSTEM_ALERT_WINDOW`) permission.** File access happens through the
system file picker, URIs handed over by other apps, or the optional one-time read-only storage
grant. URI grants obtained from the system picker are persisted read-only via
`takePersistableUriPermission` (best effort; providers that do not offer one are simply
re-picked after restart).

The gate fails the build if any other permission appears in a merged manifest or in the APK, if
the source manifest declares anything other than `INTERNET`, `REQUEST_INSTALL_PACKAGES`,
`READ_EXTERNAL_STORAGE` (with `maxSdkVersion="29"`) and `MANAGE_EXTERNAL_STORAGE`, if any of
those four is missing, if `requestLegacyExternalStorage` is not `true`, or if
`READ_EXTERNAL_STORAGE` is not capped at API 29.

---

## 4. Data at rest

Everything InkDark remembers lives in **app-private SharedPreferences** in the app's sandbox
(Android file-based encryption protects it at rest):

- global settings, reading defaults and per-file overrides;
- library metadata: display name, content URI or `file://` path, size, format,
  timestamps, open count, reading progress, bookmarks, notes/highlights, favorite flag;
- optional local content-index excerpts (`files/inkdark_content_index.json`) used for library
  content search: only short prefixes of text files the user opened while indexing was on,
  capped at about 120 files / 2.4 MB, never written in incognito and clearable at any time;
- optional reading-goal state (`inkdark_goals`): daily target, minutes, streak and lifetime
  total — no document identity is stored for goals;
- user-imported fonts (`files/fonts/`) copied from a system-picker choice and validated before
  being kept;
- UI flags (`inkdark_ui`): whether the intro was seen and whether the one-time storage request
  was already shown;
- app-lock configuration: enabled flag, PIN length, biometric flag, failure count, lockout
  timestamp, and the PIN verifier (16-byte random salt + PBKDF2 hash);
- updater state (`inkdark_update`): the timestamp and app version of the last successful
  check, the last attempt timestamp/result, the last version the user was notified about, and
  the cached public metadata (version, release notes, asset URL, size and SHA-256 digest) of
  an available release so the Home update banner survives a restart. No documents, library
  entries, account data or identifiers are stored here.

Documents themselves are **never copied into app storage**. They are streamed from their
content URIs or read-only file paths into memory on demand. Two cache exceptions exist:

- Text shared into InkDark from another app (`ACTION_SEND` with `text/plain`) is written to a
  tiny `cacheDir/shared/*.txt` file, exposed read-only through a non-exported FileProvider,
  opened as an ephemeral document (never persisted when the user closes it), and deleted in
  `onCleared` when the reader closes.
- A downloaded update package is stored at `cacheDir/updates/update-<version>.apk` only long
  enough to verify it and hand it to the system installer. Failed verification deletes it
  immediately; older cached packages are deleted when the next download starts. The cache is
  app-private and cleared by the system under storage pressure or when the user clears app
  storage.

**Backup and device transfer are disabled** on every Android version:

- `android:allowBackup="false"` and `android:fullBackupContent="false"`;
- `res/xml/data_extraction_rules.xml` excludes `root`, `file`, `database`, `sharedpref` and
  `external` from both `cloud-backup` and `device-transfer` (Android 12+).

### Explicit backup export/import

Automation → Backup & restore writes a plain JSON file through the system file picker
(`BackupCodec`). It contains reading settings and library metadata/progress/bookmarks/notes only.
It **never contains** the PIN, salt, hash, biometric flag, failure/lockout state, updater
state, or document contents, and it always forces `incognito = false` on export. Import
validates the `app` marker ("InkDark"), rejects malformed JSON, coerces/clamps every setting
to its valid range, merges at most 300 library entries, and never touches the lock store. The
user chooses the destination and is responsible for that file — by default the system picker
stores it wherever the user points (including cloud drive providers the user has installed).

---

## 5. App lock

Source: `security/AppLockStore.kt`, `security/LockManager.kt`, `security/Privacy.kt`,
`ui/lock/LockScreen.kt`, wired in `ui/navigation/InkDarkRoot.kt` and `MainActivity.kt`.

### PIN verification

- PIN length is 4–6 digits. It is never stored.
- A fresh 16-byte salt from `SecureRandom` is generated when the PIN is set.
- Verifier = `PBKDF2WithHmacSHA256(pin, salt, 60_000 iterations, 256-bit key)`, Base64-encoded
  (`NO_WRAP`) into private prefs.
- Comparison uses `MessageDigest.isEqual` (constant-time).
- Lockout: failures 1–4 return the remaining attempts; from the 5th failure the lock screen
  waits `min(60 s × 2^(n−5), 10 min)` (`lockoutUntil` timestamp persisted, so killing the app
  does not reset it). The countdown is shown and input is blocked until it expires.
- Disabling app lock (`disable()`) clears the stored salt/hash and lock config.

### Lock lifecycle

- A cold launch with lock enabled starts locked (`LockManager.initOnLaunch`).
- On background, `MainActivity` calls `lockManager.onBackground()`; on return
  `onForeground()` locks if the time away exceeded the configured auto-lock timeout
  (Immediately / 30 s / 1 min / 5 min).
- One background cycle triggered by an external flow (SAF picker, share/export sheet) is
  explicitly exempted via `beginExternalFlow()` so picking a file does not force a re-unlock.
- The lock screen is rendered as the last layer in `InkDarkRoot`, covering all content. A
  `BackHandler(enabled = true) {}` swallows system Back while locked, so Back cannot dismiss the
  lock or leave a stale reader visible.
- While app lock or incognito is enabled, `ApplySecureFlag` adds `FLAG_SECURE` to the window:
  screenshots, screen recording and the app-switcher preview are blocked.

### Biometrics

- `promptBiometric` uses `androidx.biometric.BiometricPrompt` on the `FragmentActivity` host,
  allowing `BIOMETRIC_STRONG` or `BIOMETRIC_WEAK`. Device credential fallback is not requested;
  the negative button says "Use PIN".
- Biometric unlock can only be enabled while app lock is on, and the PIN always remains as the
  fallback.
- The lock screen auto-prompts biometrics on open (unless a lockout is active); cancellation
  falls back to the keypad.

### Limitations you should know

- **There is no PIN recovery.** If the PIN is forgotten and biometrics cannot be used, the only
  way past the lock is clearing InkDark's app data from system settings, which also erases the
  library history, settings and bookmarks. This is intentional — a recovery bypass would defeat
  the lock.
- A 4-digit PIN has low entropy. The lock protects against casual access to the app UI; the
  PBKDF2 hash protects against offline guessing, but an attacker who can copy the app's private
  data (rooted or debuggable device, forensic extraction) can brute-force a short PIN offline.
  Use 6 digits if that matters to you.
- Lockout state lives in app-private prefs; someone with write access to app data could clear
  it. This is out of scope for a local UI lock.
- InkDark does not encrypt its own storage; it relies on the OS's file-based encryption. Rooted
  devices, a malicious IME observing PIN keypad taps, or accessibility services can observe
  input — no app-level pin pad can prevent that.
- The app does not hide the lock screen from the recents thumbnail unless `FLAG_SECURE` is set,
  which it is whenever lock or incognito is enabled.

---

## 6. Privacy controls

### Incognito mode

Toggle on Home or in Settings. While active:

- no library entry is created or updated, no progress is saved, no bookmarks or notes are
  written, no content-index excerpt is recorded, reading goals are not updated and per-file
  settings are not persisted (`persist = false` in `ReaderScreen`); changes apply to the current
  session only;
- bookmarks are disabled with an explicit message ("Bookmarks are off in incognito mode so
  nothing about what you read is written to this device"); notes stay in memory only;
- `FLAG_SECURE` is on;
- the state itself is a setting (not a record of what you read) and is excluded from exports.
- Text shared in while incognito is still written to the cache as an ephemeral file for the
  reader to open, and deleted when the reader closes; no library record is kept.

### Clipboard auto-clear and instant clear

Choose Off / 15 s / 30 s / 1 min / 2 min in Settings (default 30 s). `ClipboardGuard.copy`
stores the copied text and schedules a clear; when the timer fires it clears the primary clip
**only if it still contains exactly the text InkDark copied** (so it never wipes something you
copied elsewhere afterwards). Settings also has **Clear clipboard now**, which clears the
clipboard immediately. On Android 10+ the system restricts background clipboard access, so
treat the timer as best-effort and prefer the shortest delay for sensitive text.

### Clearing library history

Automation → Clear library history removes all library entries, bookmarks, notes, progress and
per-file settings, resets the library store and clears the local content index. Security also has
a dedicated **Clear local content index** action. Files and the PIN/lock configuration are
untouched (the confirmation dialogs say so).

### Re-linking a stale recent

When a saved recent can no longer be opened (its content-URI grant expired or the file moved), the
reader's error screen offers **Choose file again**. That launches the same system file picker used
everywhere else — no new permission — and InkDark re-points the recents entry at the freshly picked
URI, keeping its bookmarks, notes, progress and per-file settings. A persistable read grant is
taken on the new URI so the entry works across restarts.

### Application audit screen

Security & privacy shows a live audit computed from the real store state: app lock, PIN,
biometrics, auto-lock timeout, screenshot protection, incognito, clipboard auto-clear, backup
posture, update-only network access, signed update verification, read-only storage access
state and the local-only storage note.

---

## 7. Attack surface

- **Exported components:** only `MainActivity`, and only for the launcher, `VIEW` (text,
  document, image, archive and generic `application/octet-stream` MIME types, `content:`/`file:`
  schemes) and `SEND` (`text/plain`, markup/data, document, image and archive MIME types).
  Incoming URIs are resolved through the system ContentResolver; formats are resolved by
  extension, MIME type and content sniffing (magic bytes plus ZIP/CFB metadata). Clearly
  non-document media and packages (audio, video, fonts, APKs, executables, shared libraries)
  are rejected up front with a snackbar. A `file:` URI from another app is only readable if
  the app already holds OS storage access to that path; it is opened read-only.
- **FileProvider:** `${applicationId}.files`, `exported="false"`, `grantUriPermissions="true"`,
  serving only `cacheDir/shared/` (single-level shared text) and `cacheDir/updates/` (verified
  update packages). Each hand-off is an explicit per-URI grant; nothing outside the app can
  query the provider. Update URIs are exposed read-only to the system installer only when the
  user taps Install.
- **Network client:** single implementation, fixed endpoints derived from the hardcoded
  release repository path, allowlisted host + HTTPS enforcement on every hop, manual redirect
  handling, response size caps and timeouts, streaming download with exact-length check. The
  client has no API to send app data: it only issues `GET` requests.
- **Update package handling:** treated as untrusted bytes until checksum, package/version and
  signer checks pass; failure deletes the file before the installer is ever reachable. The
  system installer performs its own signature verification and user confirmation.
- **No services, receivers, widgets, `networkSecurityConfig` exceptions, or
  `SYSTEM_ALERT_WINDOW`.**
- **Parsers** are pure Kotlin/JVM reading untrusted bytes: JSON (depth-limited), XML
  (`XmlPullParser`), Markdown, CSV (5,000-row cap), Jsoup with a strip selector and 12 MB /
  2.5 M character decode caps for raw text. Binary text extractors read PDF, EPUB, unencrypted
  MOBI, OOXML, ODF, RTF and legacy CFB Office files in memory with per-stream/per-entry byte
  caps (32 MB file read cap, 16 MB archive entry preview cap, 5,000 archive entries). PDF page
  rendering hands the bytes to Android's built-in `PdfRenderer` through a short-lived private
  cache file that is unlinked immediately; bitmap dimensions are capped (16 MP per page) and
  cached in a bounded LRU cache. Parsers never eval, compile, execute macros or fetch external
  resources; failures surface as plain messages. Scanned image-only PDFs render as page images
  without OCR, so they have no searchable or selectable text layer and no text view. Encrypted
  or DRM-protected files are refused honestly instead of bypassed.
- **Archive previews** are read-only listings/previews for ZIP, TAR, GZ, TGZ, BZ2, XZ and 7z
  (Apache Commons Compress and XZ for Java); entries are extracted with size caps and nested
  archives are not expanded. 7z uses a short-lived private-cache scratch file that is deleted
  immediately. Password-protected traditional ZipCrypto ZIP and 7z archives are decrypted in
  memory only after the user supplies the password; the password is never stored, and AES ZIP or
  other DRM schemes are refused. RAR is proprietary and refused with a clear message. Archive
  images are decoded through the platform decoder with subsampling; unsupported formats fail with
  a clear message.
- **The text editor is the only user-data write path.** It never requests a storage permission;
  it launches `ACTION_CREATE_DOCUMENT` or `ACTION_OPEN_DOCUMENT` and writes through the chosen
  provider only when that provider grants write access. Binary documents are not editable, and a
  failed write leaves the original file untouched.
- **WebView** is used only for the `Original` HTML view, with the lockdown listed above
  (network loads blocked even though the app holds `INTERNET`), and is destroyed when you
  leave the view.
- **Imported text is not trusted** as HTML in reader mode (Jsoup strips active content) and
  links are never launched. Extracted document text is plain text; images and archive entries
  are never rendered as HTML or SVG.
- **No analytics, crash reporting or advertising SDKs** — verified, not just promised, by the
  privacy gate.

---

## 8. Verification

Automated checks (all run in CI, `.github/workflows/android.yml`):

```powershell
# 1. Source, dependency, updater and manifest rules (works before any build)
./scripts/verify-offline.ps1 -SkipApk

# 2. JVM unit tests (200 tests: formats, text decoding, binary magic refusal,
#    Markdown/HTML/JSON/CSV parsers, PDF/EPUB/MOBI/Office extractors and per-page PDF text,
#    format sniffer, archive listing/preview and encrypted ZIP decryption, auto profiles,
#    text pinch-zoom and search/regex, diff, JSONPath/XPath, CSV tools, inspector, goals,
#    log tools, outlines, OCR support reporting, prefs defaults, updater helpers and scheduler)
./gradlew.bat :app:testDebugUnitTest --no-daemon

# 3. Build, then re-run the gate so merged manifests and the APK are scanned
./gradlew.bat :app:assembleDebug --no-daemon
./scripts/verify-offline.ps1
```

Manual checks on a release candidate (requires a device or emulator, API 26+):

1. `aapt2 dump permissions app/build/outputs/apk/release/app-release.apk` → exactly
   `INTERNET`, `REQUEST_INSTALL_PACKAGES`, `READ_EXTERNAL_STORAGE` (with `maxSdkVersion="29"`),
   `MANAGE_EXTERNAL_STORAGE`, `USE_BIOMETRIC`, `USE_FINGERPRINT` and the
   `*.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` self-permission.
2. Settings → apps → InkDark shows Internet, "Install unknown apps" (off by default),
   storage access (runtime on Android 8–10, "All files access" optional on Android 11+), and
   no Location/Camera/Microphone/Contacts permissions. Fresh installs show no storage request:
   it appears only after the user taps "Allow access" in Security.
3. Enable app lock with a PIN → cold start locks; wrong PIN five times → 1-minute lockout;
   force-stop and relaunch during lockout → countdown still enforced; Back does not dismiss.
4. Background the app longer than the auto-lock timeout → locked on return. Open the file
   picker and cancel → not locked (single exempted cycle).
5. Enable app lock or incognito → screenshots blocked and recents preview blank.
6. Incognito on → open a file, scroll, change settings, close → nothing appears in the library
   and the file's stored progress/settings are unchanged.
7. Open an HTML file → Original view shows text, no images, no network requests (test page with
   `http://` resources, `<script>` and `<iframe>`; confirm none load even with network on).
8. Copy a passage → clipboard clears after the selected delay if unchanged; copying other text
   afterwards is not clobbered; Settings → Clear clipboard now empties the clipboard at once.
9. Backup export → inspect the JSON: no PIN/salt/hash/biometric/updater fields; import
   restores settings/library.
10. Debug build: Automation → Software updates → Check for updates reports "Development builds
    don't install release updates"; no automatic check runs at launch.
11. Release build without connectivity: manual check reports that the update server cannot be
    reached; an automatic check fails quietly and becomes eligible again after 15 minutes
    (not 24 hours). With connectivity and current version it reports "up to date"; returning
    to the foreground can trigger a check once 6 hours have passed. Turning off "Automatic
    update checks" prevents launch and foreground checks. With a newer release published, the
    Home banner and Automation tile show the available version after an automatic or manual
    check and survive an app restart; download and verification remain user-initiated.
12. With an older signed release installed (versionCode lower, same signing key), check →
    Download → Verify → Install: progress appears, checksum/signer pass, the system installer
    opens after allowing installs from InkDark; cancelling leaves the app unchanged.
13. Tapjack/overlay and recents checks: `adb shell dumpsys package app.inkdark.reader` →
    `grantedPermissions` contains no location/camera/contacts permissions and never contains
    write-storage; storage access appears only if the user allowed it from Security, and
    `flags` shows `REQUEST_INSTALL_PACKAGES` (install permission) is not granted until the
    user allows it.
14. Storage and format flows: a fresh install never opens a permission page by itself;
    Security → "Allow access" shows the runtime dialog (Android 8–10) or the "All files access"
    settings screen (Android 11+); deny it and relaunch → still no prompt; **Open a file**
    always opens the system file picker and opens a `.txt`/`.md`/`.json`/code file read-only.
    Fresh install / untouched old defaults → pages are white (Paper, night filter 0 %, auto-night
    off) in every format (text, Markdown, HTML reader/original, JSON/XML, CSV, EPUB/MOBI/Office
    and PDF) and PDFs open as white rendered pages; old Void/30 % defaults migrate, custom looks
    stay. Open a PDF → real white pages render with text, images and layout; pinch directly on
    the page list to zoom without tapping (up to 5×), drag to pan while zoomed, tap Reset to fit;
    tapping a page still opens the full-screen pinch/double-tap zoom viewer; menu → Page overview
    thumbnails jump to a page; dock shows the page counter;
    Reading settings → switch between Rendered and Text views; search finds matches per page;
    bookmarks save as "Page N". Open a scanned/image-only PDF → pages render with a
    "no text layer" notice instead of failing; a damaged/unsupported PDF falls back to extracted
    text or a clear error; an encrypted PDF → clear password/encryption message. Open an EPUB,
    a DOCX/XLSX/PPTX, a PNG/JPEG (zoom/pan), and a ZIP/TAR/GZ/BZ2/XZ/7z archive (listing +
    text/image entry preview); open a RAR file → clear proprietary-format refusal. Share a
    PDF/DOCX/image from another app → it opens in InkDark; share an audio file → clear refusal
    message. Open a text/log/code/Markdown/HTML-reader/JSON/XML/CSV/EPUB/MOBI/DOCX/XLSX/PPTX
    file → pinch directly on the content to zoom text temporarily (1×–3×, reflows crisply, no
    saved settings change) and tap Reset; scrolling, selection and search still work. HTML
    Original pinches via the locked-down WebView; images pinch/double-tap zoom. Rename a PDF to
    `.txt` → content sniffing still opens it as PDF rather than garbled text. Afterwards the
    app's private cache contains no `inkdark-pdf-*.pdf` or 7z scratch files.

If you find a vulnerability, please report it privately through GitHub Security Advisories on
the repository rather than opening a public issue with exploit details.
