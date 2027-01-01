# InkDark Brand Guide

**InkDark** — *Read anything. Stay in the dark.*

InkDark is a private, local-first reading desk for documents. The brand is quiet and nocturnal: a deep
ink-black surface, one cool ink-blue light, a teal quill accent, and a single warm ember for
night reading. Nothing shouts, nothing blinks, nothing sells.

---

## 1. Name and tagline

| Item | Value |
| --- | --- |
| Name | **InkDark** (one word, capital I and D) |
| Tagline | *Read anything. Stay in the dark.* |
| Package / app ID | `app.inkdark.reader` |
| Debug app ID | `app.inkdark.reader.debug` (label "InkDark debug") |
| Version 1.3.4 label | v1.3.4 · local-first · signed updates |

**Tagline usage:** set in sentence case after an em dash or on its own line under the wordmark.
Never paraphrase it as "read everything" — InkDark reads the document, e-book, image and
archive formats it can extract or display faithfully, and states its limits plainly.

---

## 2. The mark

The symbol is one shared geometry on a 108 × 108 viewBox (see `branding/inkdark-mark.svg`):

- an **ink drop shaped like a fountain-pen nib**, filled with a diagonal gradient from
  **Ink Blue Soft (`#A9BEFF`)** through **Ink Blue (`#6C8CFF`)** to **Quill Teal (`#4FD1C5`)**;
- a **breather hole and slit** cut out of the nib (even-odd fill) so the drop reads as a nib;
- a warm **ember (`#FFC46B`)** floating inside the breather hole with a soft radial glow
  (`#FFC46B` at 55 %) — the night light you read by;
- in the full lockup, two tapered **ink underlines** sit beneath the wordmark.

The mark should never be stretched, rotated, given a drop shadow, or recolored outside the
brand palette. On monochrome surfaces (Android 13+ themed icons) it renders as a single tint via
`drawable/ic_ink_mark_mono.xml`.

### Backgrounds

The default mark sits on a radial ink field:

| Stop | Color |
| --- | --- |
| 0 % | `#1A2748` |
| 55 % | `#0D1322` |
| 100 % | `#05070C` |

The 512 px and 1024 px PNG app icons use a centered mark at 0.9 scale on that field; the 192 px
store icon is cropped to a **squircle** mask. The Android adaptive icon
(`mipmap-anydpi-v26/ic_launcher.xml`) layers `ic_launcher_background` (radial ink field),
`ic_launcher_foreground` (the nib + ember, inside the safe zone) and `ic_ink_mark_mono`.
Legacy `mipmap-{mdpi,hdpi,xhdpi,xxhdpi}` PNGs are provided for launchers without adaptive icons.

---

## 3. Color

All UI colors live in `ui/theme/Theme.kt` (`InkColors`) and must match the constants at the top
of `branding/generate_brand_assets.py`.

### Core ink palette

| Token | Hex | Use |
| --- | --- | --- |
| Void | `#06080D` | App background, launch window, Void page theme |
| Surface | `#0C1018` | Bars, sheets, grouped panels |
| Card | `#121926` | Cards and tiles |
| Card High | `#18202F` | Raised / selected cards |
| Stroke | `#222C40` | Card and control outlines |
| Stroke Soft | `#1A2233` | Hairline dividers |
| Text | `#E9EEF8` | Primary text (navy-tinted white, never pure white) |
| Muted | `#8D99AF` | Secondary text |
| Faint | `#5F6B82` | Hints, disabled text, metadata |

### Accents

| Token | Hex | Meaning |
| --- | --- | --- |
| Ink Blue | `#6C8CFF` | Primary action, selection, focus |
| Ink Blue Soft | `#A9BEFF` | Links, soft highlights, TXT badge |
| Quill Teal | `#4FD1C5` | Secondary accent, Markdown badge, success-adjacent info |
| Ember | `#FFC46B` | Warm highlight, LOG badge, night-light motif |
| Ember Deep | `#FFA44A` | HTML badge, ember gradient end |
| Danger | `#FF7A7A` | Destructive actions, errors (softened, never pure red) |
| Good | `#6EE7B7` | Verified / enabled states |

### Format badge colors

| Badge | Formats | Color |
| --- | --- | --- |
| `TXT` | plain text & config | `#A9BEFF` Ink Blue Soft |
| `LOG` | log files | `#FFC46B` Ember |
| `MD` | Markdown | `#4FD1C5` Quill Teal |
| `<>` | HTML | `#FFA44A` Ember Deep |
| `{ }` | JSON family | `#6C8CFF` Ink Blue |
| `</>` | XML family | `#C4A5FF` lavender |
| `CSV` / `TSV` | delimited data | `#7FD6A4` soft green |
| language badge | code & config | `#9DB7FF` periwinkle |

### Reading page themes

| Theme | Background | Foreground | Accent | Light? |
| --- | --- | --- | --- | --- |
| **Paper** (default) | `#FFFFFF` | `#1B1F27` | `#3B5BDB` | Yes |
| **Void** | `#06080D` | `#F2F6FC` | `#6C8CFF` | No |
| **AMOLED** | `#000000` | `#F8FAFC` | `#8FA8FF` | No |
| **Sepia** | `#F2E6CD` | `#3B2E1E` | `#9C5B1D` | Yes |
| **Gray** | `#1B1E24` | `#EAEFF6` | `#88A2FF` | No |
| **Custom** | user `#RRGGBB` | user `#RRGGBB` | user `#RRGGBB` | derived from background luminance |

Dark page themes use `DarkSyntaxPalette` (keywords `#A9BEFF`, strings `#8FD6A8`, numbers
`#FFC46B`, comments `#62708A`, types `#5FD6C9`); Sepia and Paper use `LightSyntaxPalette`
(keywords `#3B5BDB`, strings `#1B7A4E`, numbers `#B45309`, comments `#7A8494`, types `#0E7490`).
Paper (pure white) is the normal default so pages open white and untinted; the night filter
starts at 0 % and auto-night is off until enabled. The night filter warms the page with an amber
overlay when raised; extra dim lowers brightness without touching the chrome.

---

## 4. Typography

InkDark bundles **no font files** — the APK stays small and there are no font licenses to track.
Users may import their own TTF/OTF through the system picker; it is copied into InkDark's private
`files/fonts` directory, validated with Android's Typeface loader and never shared.

- **App UI:** Material 3 typography on the platform sans (Roboto on Android).
- **Reading type:** three system families selectable per document — **Sans**, **Serif**
  (default for prose) and **Mono** (default for logs, JSON, XML, CSV and code) — plus an optional
  imported font. Size defaults to 17 sp (logs 13 sp), line height 1.5, both adjustable per file.
  A direct pinch temporarily scales text-based readers 1×–3× (reflowing, with a Reset chip);
  PDF pages zoom up to 5×.
- **Code:** system monospace, 13–15 sp depending on mode and language.
- **Wordmark:** the word **InkDark** set bold with an animated ink-gradient shimmer
  (`AnimatedWordmark`), used on the intro and About screens; static `Wordmark` elsewhere.
- **Brand-sheet PNGs:** rendered by the Python generator with Segoe UI (Bold / Semibold /
  Regular / Light) from `C:\Windows\Fonts`; on other systems Pillow falls back to its default
  font, so regenerate the shipped PNGs on Windows if you need identical marketing pixels.

Letter-spacing: never expanded or condensed in UI. Numerals in metrics and version strings use
the platform default.

---

## 5. Layout, shape and motion

- **Shape:** rounded cards and controls (`18–24 dp` radii), hairline strokes instead of heavy
  shadows, soft radial aurora glows behind the intro and empty states.
- **Density:** generous page margins in the reader; compact 40–48 dp rows in settings.
- **Iconography:** Material Symbols Rounded, single weight, tinted with Text / Muted.
- **Intro:** a short first-launch sequence — `InkAurora` background, the nib mark, the animated
  wordmark, the tagline, a privacy chip ("No accounts · reading stays on-device"), the
  "PRIVATE BY DESIGN · LOCAL READING" footer and **Open a file**. Shown once
  (`inkdark_ui` / `intro_seen`), replayable from About.
- **Splash:** 900 ms animated splash using `ic_ink_splash_animated` on `#06080D`.
- **Transitions:** quick fades and short slides (150–250 ms, fast-out-slow-in); no bounce, no
  confetti, no celebratory motion. The reader itself is still — the only movement is your text,
  the optional auto-scroll, and the warm night filter.

---

## 6. Voice

Calm, precise, never cute. InkDark speaks like a good lamp: useful, unobtrusive, honest about
limits.

- **Sentence case** for buttons, titles and toggles ("Open a file", "Clipboard auto-clear").
- **State the fact, then the consequence:** "Incognito is on — nothing will be saved."
- **No exclamation marks, no emoji, no hype.** Errors say what happened and what to do next:
  "InkDark can't open clip.mp3: audio, video, fonts and app packages aren't supported."
- **Privacy claims must be exact.** Never claim "no INTERNET", "0 internet permissions" or
  "100% offline" for the whole app. Say **"reading, decoding and extraction stay on-device;
  network access is only for signed updates"** and spell out the permission model: `INTERNET`
  and `REQUEST_INSTALL_PACKAGES` for the built-in signed updater, optional read-only
  `READ_EXTERNAL_STORAGE` (Android 8–10, `maxSdkVersion 29`) and `MANAGE_EXTERNAL_STORAGE`
  (Android 11+, "All files access") granted only when the user allows them in Security, plus
  the two normal biometric permissions (`USE_BIOMETRIC`, `USE_FINGERPRINT`) merged by
  AndroidX BiometricPrompt. Never claim "zero permissions" or "no storage permission"; always
  say the storage permission is optional, read-only, opt-in and can be declined — InkDark
  never opens a permission page on its own, and the system file picker and incoming share/open
  intents still work. Update checks send no
  documents, library entries or identifiers and never install anything without the user's
  confirmation. The About and Security screens spell this out.
- **Honest limits, stated plainly:** PDFs render real pages on-device, but scanned image-only
  PDFs have no OCR, so their text isn't searchable; encrypted/DRM e-books are refused; legacy
  DOC/XLS/PPT extraction is best-effort; RAR is refused while ZIP/TAR/GZ/TGZ/BZ2/XZ/7z archives
  are supported. Unsupported files are refused
  politely and immediately, never previewed half-broken. Supported code & config highlighting
  covers **34 languages** — say 34, never "40+".
- **Em dashes and middots** are fine in copy (`·`), but keep UI labels short.

---

## 7. Assets

### Source assets (`branding/`)

| File | Purpose |
| --- | --- |
| `inkdark-mark.svg` | Standalone nib mark (512 × 512) |
| `inkdark-logo.svg` | Mark + InkDark wordmark lockup with underlines |
| `inkdark-icon-1024.png` | 1024 px master icon (radial ink field + mark) |
| `inkdark-icon-512.png` | 512 px store / readme icon |
| `inkdark-icon-192.png` | 192 px squircle-masked store icon |
| `inkdark-feature-graphic.png` | Wide feature graphic for store listings |
| `inkdark-brand-sheet.png` | Brand sheet: mark, lockup, palette, type specimen |
| `generate_brand_assets.py` | Regenerates PNGs, SVGs and legacy mipmaps |

### App resources (`app/src/main/res/`)

- `drawable/ic_launcher_background.xml`, `drawable/ic_launcher_foreground.xml`,
  `drawable/ic_ink_mark_mono.xml` — adaptive + monochrome icon layers.
- `drawable/ic_ink_mark.xml`, `drawable/ic_ink_splash.xml`,
  `drawable/ic_ink_splash_animated.xml` — in-app mark and splash animation.
- `mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml` and legacy PNG mipmaps.
- `values/colors.xml`, `values/themes.xml` — launch background `ink_launch_void` and splash
  theme `Theme.InkDark.Starting`.

### Regenerating

```powershell
python -m pip install pillow numpy
python branding/generate_brand_assets.py
```

The script rewrites the branding PNGs/SVGs and the legacy launcher PNGs; the vector drawables
and adaptive-icon XMLs are maintained by hand but mirror the same geometry and palette. Verify
the launcher on a device after changing icon layers, and keep the monochrome layer in sync when
the nib geometry changes.
