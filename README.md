# Clepo — Offline Taiwan Traditional Mandarin Dictionary

**Clepo** is a fast, 100% offline-first Chinese–English dictionary and learning companion built natively for Android, designed specifically for **Taiwan Traditional Mandarin (繁體中文 / 國語)**.

No internet connection, no ads, no telemetry, and no paid APIs — everything runs locally on your device for instant lookups anywhere.

[![Download v2.2.2 APK](https://img.shields.io/badge/Download-v2.2.2%20APK-brightgreen?style=for-the-badge&logo=android)](https://github.com/Kiritoodomoru/clepo/releases/tag/v2.2.2)

---

## What's New

See [CHANGELOG.md](CHANGELOG.md) for the full release history.

### v2.2.2 (Latest)
- **Accurate Offline Handwriting Recognition:** Fixed Y-axis template alignment, filtered non-dictionary radical fragments, and added tangent-vector + bidirectional + Hungarian optimal stroke matching.
- **Improved Draw Board UX:** Moved the suggestion bar above the drawing canvas inside `SearchScreen` so candidates are always fully visible (never clipped by the bottom nav bar) and removed canvas hint text.

### v2.2.1
- **D330 Self-Hosted Update Server + GitHub Fallback:** `ApkUpdateWorker` now checks `https://lil-mac.tail9795d9.ts.net/clepo/version.json` first and automatically falls back to GitHub Releases if unreachable, ensuring all installed Clepo APKs receive reliable in-app update notifications.

### v2.2.0
- **Pleco-Style Handwriting Draw Board:** Tap the brush icon (`🖌️`) in the search bar to draw Traditional Hanzi stroke-by-stroke on a Tianzige (`田`) canvas. Offline recognition powered by bundled `animCJK` stroke medians displays live candidate suggestions—tap any suggestion to auto-search it immediately.
- **GitHub Releases In-App Auto-Updater:** Clepo now checks GitHub Releases (`version.json`) directly so installed APKs receive automatic in-app update notifications and one-tap APK installation.

### v2.1.0
- **Clepo Live Camera OCR:** Point the green targeting box directly at Traditional Chinese text to see live Hanzi, tone-marked Pinyin + 注音, and English definitions instantly (no capture step required), complete with **focus**, **pause/resume**, **span lines**, flashlight, and Gallery photo OCR.
- **HDiffPatch Differential APK Updates:** Added native `libhpatchz.so` (JNI) + `WorkManager` background differential & chained patching with SHA-256 verification, `FileProvider` installer, non-blocking update banner, and Linux release script (`scripts/publish_apk_update.sh`).

### v2.0.2
- **Cleaner Search Bar UI:** Removed the cluttered filter and sample-query chip rows beneath the search box; phonetic mode, tone colors, and radical browser options are now tucked cleanly into the search bar's overflow menu (`⋮`).
- **Single-Line Search Placeholder:** Replaced the wrapping multi-line search hint with a clean single-line `Search Pinyin` placeholder.

### v2.0.1
- **App Name Updated to Clepo:** Fixed the installed Android launcher name (previously shown as `TW Dict`), system text-selection label (`Look up in Clepo`), popup header (`Clepo Lookup`), and Anki export subject.
- **New `字` App Icon:** Added a custom Android Adaptive Icon (including round & Android 13+ Material You monochrome support) featuring Taiwan Traditional calligraphic **字** on Clepo's deep jade green background.

### v2.0.0
- Fixed Android startup crash (Room schema validation + SQLite `trigram` tokenizer compatibility) and enforced zero `INTERNET` / `ACCESS_NETWORK_STATE` permissions.
- Added **Taiwan Text Reader** & system-wide `PROCESS_TEXT` popup, **SM-2 Flashcards & Quick Quiz**, **Offline ML Kit Camera & Photo OCR**, **Kangxi Radical Browser & Character Breakdown**, and **Saved Words, Folders & Anki TSV Export**.

---

## Features

### 🔍 Instant Multi-Mode Search & Radical Browser
Powered by a local SQLite FTS5 engine designed for sub-10ms offline queries, you can search seamlessly using any input method:
- **Traditional Hanzi (繁體漢字):** Exact prefix and full-text character matching (e.g., `珍珠奶茶`, `臺灣`).
- **Zhuyin / Bopomofo (注音符號):** Search directly with Taiwan phonetic symbols (e.g., `ㄌㄜˋ ㄙㄜˋ`).
- **Pinyin:** Supports tone-marked, numbered (e.g., `dian4nao3`), spaced, or toneless Pinyin.
- **English:** Full-text search across English definitions (e.g., `bubble tea`).
- **Kangxi Radical Browser (`部首`):** Browse characters by radical and remaining stroke count, plus recent search history.

### 🇹🇼 Authentic Taiwan Mandarin Readings
- Combines **CC-CEDICT** definitions with **g0v/moedict-data** so authentic Taiwan pronunciations and Zhuyin readings override Mainland defaults (for example, `垃圾` → `lè sè` / `ㄌㄜˋ ㄙㄜˋ`, `星期` → `xīng qí`).
- Filters out Mainland-only and *erhua* (`兒化`) variants for a clean, Taiwan-focused study experience.

### 🎨 Flexible Phonetics & Tone Colors
- Switch effortlessly between **注音 + Pinyin**, **注音 Only**, and **Pinyin Only** right from the search bar.
- Enable **Tone Colors** to visually distinguish the four tones + neutral tone at a glance.

### ✍️ Taiwan Traditional Stroke Order & Character Breakdown
- Inspect every character in a word on the **Word Detail** screen with clickable single-character definitions.
- View **radical (部首)** and **stroke count** metadata.
- Watch smooth, interactive **stroke-order animations** rendered natively on a Jetpack Compose `Canvas` using Taiwan Traditional stroke data from **animCJK (`graphicsZhHant.txt`)**.

### 📖 Taiwan Text Reader & System-Wide Lookup Popup
- Paste or open Taiwan dialogues and articles with greedy longest-match segmentation and tap-to-define bottom sheets.
- Highlight Traditional Chinese text in any Android app and tap **Look up in Clepo** (`PROCESS_TEXT`) for an instant offline popup.

### 🃏 SM-2 Flashcards, Quick Quiz & Saved Words
- Organize saved vocabulary into custom folders (*Favorites*, *Daily Taiwan*, *Class Vocab*) and export to **Anki TSV**.
- Study with **SM-2 Spaced-Repetition Flashcards** (including Audio-Only listening mode, example sentences, and stroke preview) or take an offline 4-option **Quick Quiz**.

### 📷 100% Offline Camera & Photo OCR
- Scan Traditional Chinese text from your camera (CameraX) or photo gallery using bundled on-device **ML Kit Chinese Text Recognition**, with tappable bounding boxes for instant lookups.

### 🔊 Offline `zh-TW` Pronunciation & Example Sentences
- Listen to spoken Taiwan Mandarin pronunciation via Android's native **offline Text-to-Speech** (`zh-TW` / `Locale.TAIWAN`).
- Browse real-world Mandarin–English example sentences from **Tatoeba**, filtered strictly to Traditional Chinese.

### 🔒 100% Offline & Privacy-First
- All dictionary entries, FTS5 search indexes, stroke paths, example sentences, and OCR models are bundled locally.
- Zero `INTERNET` permission, zero tracking, and zero external accounts required.

---

## Installation

1. Download the latest APK (`clepo-v2.1.0.apk`) from the [**Releases**](https://github.com/Kiritoodomoru/clepo/releases) page.
2. Open the APK on your Android device (allow installation from unknown sources if prompted).

Or install via ADB over USB:
```bash
adb install -r clepo-v2.1.0.apk
```

---

## Tech Stack & Architecture

- **Android App:** Native **Kotlin**, **Jetpack Compose**, **Material 3**, **SQLite FTS5** (read-only `dictionary.db`), **Room** (read-write `user_data.db` for bookmarks, folders, history, and flashcards), **CameraX + bundled ML Kit Chinese OCR**, Jetpack Compose `Canvas` (`PathParser` + `PathMeasure`), and Android `TextToSpeech`.
- **Data Pipeline (`scripts/build_db.py`):** Python ETL script that parses, merges, filters, and indexes raw open datasets into a compact SQLite FTS5 database.

```text
tw-dict/
├── CHANGELOG.md              # Release history & updates
├── scripts/
│   ├── download_data.sh      # Fetches CC-CEDICT, moedict-data, animCJK (zh-Hant), Tatoeba
│   ├── build_db.py           # Builds compact offline SQLite FTS5 dictionary.db
│   ├── fixtures/             # 20-entry sample datasets for fast offline tests
│   └── tests/                # ETL unit tests
└── android/                  # Native Kotlin + Jetpack Compose Android app
```

---

## Building from Source

1. **Download raw dictionary datasets** into `data_raw/` (gitignored):
   ```bash
   ./scripts/download_data.sh
   ```
2. **Build the offline SQLite FTS5 database** into Android assets:
   ```bash
   python3 scripts/build_db.py
   ```
3. **Run tests & build the debug APK**:
   ```bash
   python3 -m unittest discover -s scripts/tests
   cd android
   ./gradlew testDebugUnitTest assembleDebug
   ```

---

## Data Sources & Acknowledgments

- [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict) — Chinese–English dictionary entries
- [g0v/moedict-data](https://github.com/g0v/moedict-data) — Taiwan Ministry of Education Mandarin readings & Zhuyin
- [parsimonhi/animCJK](https://github.com/parsimonhi/animCJK) — Taiwan Traditional (`graphicsZhHant`) stroke order & medians
- [Tatoeba](https://tatoeba.org/) — Bilingual Mandarin–English example sentences
