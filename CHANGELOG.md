# Changelog

All notable changes to **Clepo** are documented in this file.

## [v2.2.2] — 2026-12-08

### Fixed
- **Handwriting Recognition Accuracy:** Fixed inverted Y-axis orientation when loading `hanzi_chars.medians_json` templates (Make-Me-a-Hanzi Y-up space converted to Android Canvas Y-down space), filtered out non-dictionary radical fragments, and upgraded matching to use segment direction tangents, bidirectional stroke tolerance, and exact Hungarian optimal stroke assignment.
- **Draw Board Layout & Visibility:** Moved the candidate suggestion bar and controls (`Backspace/Clear`, `DONE`) **above** the drawing canvas and docked the draw board cleanly inside `SearchScreen` so suggestions are never clipped by Android's gesture navigation bar. Removed the canvas helper hint text (`"Tap a suggestion below to auto-search"`).

---

## [v2.2.1] — 2026-12-08

### Changed
- **D330 Update Server + GitHub Fallback:** Configured `UPDATE_BASE_URL` to `https://lil-mac.tail9795d9.ts.net/clepo` (hosted on the D330 Tailscale Funnel server) with automatic fallback to GitHub Releases (`https://github.com/Kiritoodomoru/clepo/releases/latest/download`) in `ApkUpdateWorker`, plus `scripts/publish_to_d330.sh` for one-command server publishing.

---

## [v2.2.0] — 2026-12-07

### Added
- **Pleco-Style Handwriting Draw Board:** Added an offline Traditional Hanzi drawing board accessible directly from the Search bar (`🖌️`). Draws smooth finger strokes over a Tianzige (`田`) guide grid, recognizes Traditional Hanzi offline using bundled `animCJK` stroke medians (`hanzi_chars`), displays live candidate suggestions at the bottom (`Undo`, `Backspace/Clear`, `DONE`), and auto-searches immediately when a suggestion is tapped.

### Changed
- **GitHub Releases In-App Auto-Updater:** Pointed `UPDATE_BASE_URL` to `https://github.com/Kiritoodomoru/clepo/releases/latest/download` and published `version.json` alongside release APKs so installed Clepo APKs receive automatic in-app update notifications and installer prompts directly from GitHub Releases.

---

## [v2.1.0] — 2026-12-07

### Added
- **Clepo Live Camera OCR:** Replaced capture-first camera OCR with a full-bleed live CameraX viewfinder featuring a green targeting reticle with corner handles and center `+` crosshair, live recognized Hanzi pill above the box, semi-transparent live definition overlay (Hanzi, tone-marked Pinyin + 注音, English definition, and `zh-TW` TTS), and bottom **focus / pause / span lines** controls (with flashlight and Gallery photo OCR in the top bar).
- **HDiffPatch Differential APK Updater:** Integrated native `libhpatchz.so` (HDiffPatch C/C++ via CMake/JNI), `WorkManager` background manifest checking, `sourceDir` SHA-256 verification, single-hop and multi-hop chained patching, full-APK fallback, `FileProvider` system installer trigger, tap-to-install notification, non-blocking Compose update banner, and the Linux server release script (`scripts/publish_apk_update.sh`).

---

## [v2.0.2] — 2026-12-07

### Changed
- **Cleaner Search Header:** Removed the two cluttered chip rows below the search bar (display toggle chips and quick sample query chips) and moved phonetic display mode (`注音 + Pinyin` / `注音 Only` / `Pinyin Only`), Tone Colors, and `部首 Radicals` into a compact overflow menu (`⋮`) in the search bar.
- **Single-Line Search Placeholder:** Replaced the multi-line wrapping search placeholder with a crisp single-line `Search Pinyin` placeholder (`maxLines = 1`, `softWrap = false`).

---

## [v2.0.1] — 2026-12-07

### Changed
- **App Name Branding:** Updated the installed Android launcher app name from `TW Dict` to **Clepo** (`strings.xml`), along with the system text-selection action (`Look up in Clepo`), popup header (`Clepo Lookup`), and Anki export subject (`Clepo Anki Export`).
- **New `字` App Logo:** Added a custom Android Adaptive Icon (`ic_launcher` & `ic_launcher_round`, plus Android 13+ Material You monochrome support) featuring Taiwan Traditional calligraphic **字** on Clepo's deep jade green gradient background.
- **Documentation:** Updated `README.md` to reflect all v2.x features and added `CHANGELOG.md` to track release updates directly in the repository.

---

## [v2.0.0] — 2026-12-07

### Fixed
- **Startup Crash Fix:** Resolved Android startup crash caused by Room pre-packaged schema validation (`NOT NULL` primary keys) and SQLite `trigram` tokenizer incompatibility on Android API 26–33.
- **Safe Database & TTS Init:** Replaced fragile asset copying with atomic size/version-verified asset copy for read-only `dictionary.db`, plus guarded offline `zh-TW` TTS initialization.
- **Strict Offline Manifest:** Stripped transitive `INTERNET` and `ACCESS_NETWORK_STATE` permissions merged by ML Kit via `tools:node="remove"`.

### Added
- **Saved Words, Folders & Search History:** Separate writable `user_data.db`, custom folders (*Favorites*, *Daily Taiwan*, *Class Vocab*), recent search history, and Anki TSV export.
- **Character Breakdown & Kangxi Radical Browser:** Clickable individual Hanzi with single-character definitions + `部首` radical & remaining stroke count browser.
- **Taiwan Text Reader & System Selection Popup:** Greedy longest-match segmentation, Taiwan sample dialogues, instant lookup sheet, and system-wide `PROCESS_TEXT` lookup popup.
- **SM-2 Flashcards & Quick Quiz:** Flip cards (with Audio-Only mode, example sentences, stroke-order preview, and 4-level SM-2 scheduling) plus an offline 4-option Quick Quiz.
- **Offline Camera & Photo OCR:** Bundled on-device ML Kit Chinese recognizer + CameraX live capture + Gallery picker with tappable bounding boxes.

---

## [v1.0.0] — 2026-12-07

### Added
- Initial release of Clepo (Phases 1 & 2): offline Taiwan Traditional Mandarin dictionary powered by CC-CEDICT + `g0v/moedict-data` + `animCJK` (`graphicsZhHant.txt`) + Traditional-only Tatoeba, with SQLite FTS5 search, tone colors, Zhuyin/Pinyin display, stroke-order animations, and offline `zh-TW` TTS.
