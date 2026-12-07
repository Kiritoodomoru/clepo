# Clepo — Offline Taiwan Traditional Mandarin Dictionary

**Clepo** is a fast, 100% offline-first Chinese–English dictionary and learning companion built natively for Android, designed specifically for **Taiwan Traditional Mandarin (繁體中文 / 國語)**.

No internet connection, no ads, no telemetry, and no paid APIs — everything runs locally on your device for instant lookups anywhere.

[![Download v1.0.0 APK](https://img.shields.io/badge/Download-v1.0.0%20APK-brightgreen?style=for-the-badge&logo=android)](https://github.com/Kiritoodomoru/clepo/releases/tag/v1.0.0)

---

## Features

### 🔍 Instant Multi-Mode Search
Powered by a local SQLite FTS5 engine designed for sub-10ms offline queries, you can search seamlessly using any input method:
- **Traditional Hanzi (繁體漢字):** Exact prefix and full-text character matching (e.g., `珍珠奶茶`, `臺灣`).
- **Zhuyin / Bopomofo (注音符號):** Search directly with Taiwan phonetic symbols (e.g., `ㄌㄜˋ ㄙㄜˋ`).
- **Pinyin:** Supports tone-marked, numbered (e.g., `dian4nao3`), spaced, or toneless Pinyin.
- **English:** Full-text search across English definitions (e.g., `bubble tea`).

### 🇹🇼 Authentic Taiwan Mandarin Readings
- Combines **CC-CEDICT** definitions with **g0v/moedict-data** so authentic Taiwan pronunciations and Zhuyin readings override Mainland defaults (for example, `垃圾` → `lè sè` / `ㄌㄜˋ ㄙㄜˋ`, `星期` → `xīng qí`).
- Filters out Mainland-only and *erhua* (`兒化`) variants for a clean, Taiwan-focused study experience.

### 🎨 Flexible Phonetics & Tone Colors
- Switch effortlessly between **注音 + Pinyin**, **注音 Only**, and **Pinyin Only** right from the search bar.
- Enable **Tone Colors** to visually distinguish the four tones + neutral tone at a glance.

### ✍️ Taiwan Traditional Stroke Order & Character Breakdown
- Inspect every character in a word on the **Word Detail** screen.
- View **radical (部首)** and **stroke count** metadata.
- Watch smooth, interactive **stroke-order animations** rendered natively on a Jetpack Compose `Canvas` using Taiwan Traditional stroke data from **animCJK (`graphicsZhHant.txt`)**.

### 🔊 Offline `zh-TW` Pronunciation
- Listen to spoken Taiwan Mandarin pronunciation for any headword using Android's native **offline Text-to-Speech** (`zh-TW` / `Locale.TAIWAN`).

### 💬 Bilingual Example Sentences
- Browse real-world Mandarin–English example sentences from **Tatoeba**, filtered strictly to Traditional Chinese.

### 🔒 100% Offline & Privacy-First
- All dictionary entries, FTS5 search indexes, stroke paths, and example sentences are bundled locally in `dictionary.db`.
- Zero network requests, zero tracking, and zero external accounts required.

---

## Installation

1. Download the latest APK (`clepo-v1.0.0.apk`) from the [**Releases**](https://github.com/Kiritoodomoru/clepo/releases) page.
2. Open the APK on your Android device (allow installation from unknown sources if prompted).

Or install via ADB over USB:
```bash
adb install -r clepo-v1.0.0.apk
```

---

## Tech Stack & Architecture

- **Android App:** Native **Kotlin**, **Jetpack Compose**, **Material 3**, **SQLite FTS5** (read-only `dictionary.db`), **Room** (read-write `userdata.db` for future study data), Jetpack Compose `Canvas` (`PathParser` + `PathMeasure`), and Android `TextToSpeech`.
- **Data Pipeline (`scripts/build_db.py`):** Python ETL script that parses, merges, filters, and indexes raw open datasets into a compact SQLite FTS5 database.

```text
tw-dict/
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

## Roadmap

Clepo's architecture separates the read-only `dictionary.db` from `userdata.db` so upcoming study tools plug in cleanly:
- [ ] **Document & Clipboard Reader** with tap-to-define lookups
- [ ] **FSRS Spaced-Repetition Flashcards** & bookmarks
- [ ] **Offline Camera OCR** for scanning Traditional Chinese text in the real world

---

## Data Sources & Acknowledgments

- [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict) — Chinese–English dictionary entries
- [g0v/moedict-data](https://github.com/g0v/moedict-data) — Taiwan Ministry of Education Mandarin readings & Zhuyin
- [parsimonhi/animCJK](https://github.com/parsimonhi/animCJK) — Taiwan Traditional (`graphicsZhHant`) stroke order & medians
- [Tatoeba](https://tatoeba.org/) — Bilingual Mandarin–English example sentences
