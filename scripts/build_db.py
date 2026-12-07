#!/usr/bin/env python3
"""
Phase 1 ETL Pipeline: Builds a compact, read-only SQLite FTS5 database
(dictionary.db) for Taiwan Traditional Mandarin ONLY.

Sources:
  1. CC-CEDICT (Traditional headwords + English definitions; Mainland/erhua filtered out)
  2. g0v/moedict-data (Taiwan Mandarin pronunciations & Zhuyin overrides + radicals)
  3. parsimonhi/animCJK graphicsZhHant.txt (Taiwan Traditional stroke paths & medians)
  4. Tatoeba (cmn + eng sentences & links; filtered strictly to Traditional Chinese)
"""

from __future__ import annotations

import argparse
import csv
import datetime
import json
import re
import sqlite3
import sys
from pathlib import Path
from typing import Dict, Iterable, List, Optional, Set, Tuple

SCHEMA_VERSION = "2"

# ---------------------------------------------------------------------------
# Pinyin & Zhuyin (Bopomofo) normalization utilities
# ---------------------------------------------------------------------------

TONE_MARK_TO_BASE: Dict[str, Tuple[str, int]] = {
    "ā": ("a", 1), "á": ("a", 2), "ǎ": ("a", 3), "à": ("a", 4),
    "ē": ("e", 1), "é": ("e", 2), "ě": ("e", 3), "è": ("e", 4),
    "ī": ("i", 1), "í": ("i", 2), "ǐ": ("i", 3), "ì": ("i", 4),
    "ō": ("o", 1), "ó": ("o", 2), "ǒ": ("o", 3), "ò": ("o", 4),
    "ū": ("u", 1), "ú": ("u", 2), "ǔ": ("u", 3), "ù": ("u", 4),
    "ǖ": ("v", 1), "ǘ": ("v", 2), "ǚ": ("v", 3), "ǜ": ("v", 4),
    "ü": ("v", 5),
}

INITIALS_TO_ZHUYIN: Dict[str, str] = {
    "b": "ㄅ", "p": "ㄆ", "m": "ㄇ", "f": "ㄈ",
    "d": "ㄉ", "t": "ㄊ", "n": "ㄋ", "l": "ㄌ",
    "g": "ㄍ", "k": "ㄎ", "h": "ㄏ",
    "j": "ㄐ", "q": "ㄑ", "x": "ㄒ",
    "zh": "ㄓ", "ch": "ㄔ", "sh": "ㄕ", "r": "ㄖ",
    "z": "ㄗ", "c": "ㄘ", "s": "ㄙ",
}

FINALS_TO_ZHUYIN: Dict[str, str] = {
    "a": "ㄚ", "o": "ㄛ", "e": "ㄜ", "ai": "ㄞ", "ei": "ㄟ",
    "ao": "ㄠ", "ou": "ㄡ", "an": "ㄢ", "en": "ㄣ", "ang": "ㄤ",
    "eng": "ㄥ", "er": "ㄦ",
    "i": "ㄧ", "ia": "ㄧㄚ", "io": "ㄧㄛ", "ie": "ㄧㄝ", "iai": "ㄧㄞ",
    "iao": "ㄧㄠ", "iu": "ㄧㄡ", "iou": "ㄧㄡ", "ian": "ㄧㄢ", "in": "ㄧㄣ",
    "iang": "ㄧㄤ", "ing": "ㄧㄥ",
    "u": "ㄨ", "ua": "ㄨㄚ", "uo": "ㄨㄛ", "uai": "ㄨㄞ", "ui": "ㄨㄟ",
    "uei": "ㄨㄟ", "uan": "ㄨㄢ", "un": "ㄨㄣ", "uen": "ㄨㄣ",
    "uang": "ㄨㄤ", "ong": "ㄨㄥ", "ueng": "ㄨㄥ",
    "v": "ㄩ", "ve": "ㄩㄝ", "van": "ㄩㄢ", "vn": "ㄩㄣ", "iong": "ㄩㄥ",
}

ZHUYIN_TONES: Dict[int, str] = {
    1: "",
    2: "ˊ",
    3: "ˇ",
    4: "ˋ",
    5: "˙",
}

ZHI_FAMILY = {"zh", "ch", "sh", "r", "z", "c", "s"}
JQX_FAMILY = {"j", "q", "x"}


def tone_marked_pinyin_to_numbered(pinyin: str) -> str:
    """Convert tone-marked pinyin (e.g. 'lè sè', 'lǜ') to normalized numbered pinyin ('le4 se4', 'lv4')."""
    cleaned = pinyin.strip().lower()
    # Remove moedict alternate reading annotations if any
    cleaned = re.sub(r"\([^)]*\)", "", cleaned).strip()
    tokens = re.split(r"[\s']+", cleaned)
    result: List[str] = []

    for tok in tokens:
        if not tok:
            continue
        # Handle already-numbered syllables cleanly
        m_num = re.fullmatch(r"([a-zvü:]+)([1-5])", tok)
        if m_num:
            base = m_num.group(1).replace("u:", "v").replace("ü", "v")
            result.append(f"{base}{m_num.group(2)}")
            continue

        tone = 5
        chars: List[str] = []
        for ch in tok:
            if ch in TONE_MARK_TO_BASE:
                base_ch, ch_tone = TONE_MARK_TO_BASE[ch]
                chars.append(base_ch)
                if ch_tone != 5:
                    tone = ch_tone
            elif ch == ":":
                if chars and chars[-1] == "u":
                    chars[-1] = "v"
            elif "a" <= ch <= "z":
                chars.append(ch)
        if chars:
            result.append(f"{''.join(chars)}{tone}")

    return " ".join(result)


def normalize_cedict_pinyin(raw_pinyin: str) -> str:
    """Normalize CC-CEDICT numbered pinyin (e.g. 'lv4 se4', 'nu:3', 'r5') to lowercase numbered format."""
    tokens = raw_pinyin.strip().split()
    out: List[str] = []
    for tok in tokens:
        low = tok.lower().replace("u:", "v").replace("ü", "v")
        # Keep only valid pinyin syllables or letters
        m = re.fullmatch(r"([a-z]+)([1-5])?", low)
        if m:
            base = m.group(1)
            tone = m.group(2) or "5"
            out.append(f"{base}{tone}")
        elif low:
            out.append(low)
    return " ".join(out)


def strip_pinyin_tones(pinyin_numbered: str) -> Tuple[str, str, str]:
    """Return (pinyin_toneless, pinyin_compact, pinyin_numbered_compact)."""
    toneless = re.sub(r"[1-5]", "", pinyin_numbered).strip()
    toneless = re.sub(r"\s+", " ", toneless)
    compact = toneless.replace(" ", "")
    numbered_compact = pinyin_numbered.replace(" ", "")
    return toneless, compact, numbered_compact


def syllable_to_zhuyin(syllable_numbered: str) -> str:
    """Convert a single normalized numbered pinyin syllable (e.g. 'le4', 'nv3', 'zhi1') to Zhuyin."""
    m = re.fullmatch(r"([a-z]+)([1-5])?", syllable_numbered.lower())
    if not m:
        return syllable_numbered

    syl = m.group(1)
    tone = int(m.group(2)) if m.group(2) else 5

    # Standalone 'r' / 'er'
    if syl in ("er", "r"):
        body = "ㄦ"
    elif syl.startswith("y"):
        rest = syl[1:]
        if rest in ("i", "in", "ing"):
            body = FINALS_TO_ZHUYIN[rest]
        elif rest == "u":
            body = "ㄩ"
        elif rest == "ue":
            body = "ㄩㄝ"
        elif rest == "uan":
            body = "ㄩㄢ"
        elif rest == "un":
            body = "ㄩㄣ"
        elif rest == "ong":
            body = "ㄩㄥ"
        else:
            body = FINALS_TO_ZHUYIN.get("i" + rest, syl)
    elif syl.startswith("w"):
        rest = syl[1:]
        if rest == "u":
            body = "ㄨ"
        else:
            body = FINALS_TO_ZHUYIN.get("u" + rest, syl)
    else:
        initial = ""
        final = syl
        for cand in ("zh", "ch", "sh"):
            if syl.startswith(cand):
                initial = cand
                final = syl[len(cand):]
                break
        if not initial and syl[0] in INITIALS_TO_ZHUYIN:
            initial = syl[0]
            final = syl[1:]

        if initial in ZHI_FAMILY and final == "i":
            body = INITIALS_TO_ZHUYIN[initial]
        elif initial in JQX_FAMILY and final.startswith("u"):
            # ju, que, xuan, jun -> v, ve, van, vn
            v_final = "v" + final[1:]
            body = INITIALS_TO_ZHUYIN[initial] + FINALS_TO_ZHUYIN.get(v_final, final)
        elif initial:
            body = INITIALS_TO_ZHUYIN[initial] + FINALS_TO_ZHUYIN.get(final, final)
        else:
            body = FINALS_TO_ZHUYIN.get(final, final)

    tone_mark = ZHUYIN_TONES.get(tone, "")
    if tone == 5:
        return f"˙{body}"
    return f"{body}{tone_mark}"


def pinyin_numbered_to_zhuyin(pinyin_numbered: str) -> str:
    """Convert space-separated numbered pinyin to space-separated Zhuyin."""
    parts = [syllable_to_zhuyin(tok) for tok in pinyin_numbered.split() if tok]
    return " ".join(parts)


def clean_moedict_bopomofo(raw_bopomofo: str) -> str:
    """Clean moedict bopomofo string (strip '(語音)', '(讀音)', extra spaces)."""
    cleaned = re.sub(r"（[^）]*）|\([^)]*\)", "", raw_bopomofo).strip()
    cleaned = cleaned.replace("\u3000", " ")
    cleaned = re.sub(r"\s+", " ", cleaned)
    return cleaned


# ---------------------------------------------------------------------------
# Dataset Parsers
# ---------------------------------------------------------------------------

MAINLAND_ONLY_RE = re.compile(
    r"\b(?:PRC|Mainland|Mainland China)\b|erhua variant of",
    re.IGNORECASE,
)

PURE_VARIANT_STUB_RE = re.compile(
    r"^(?:old |archaic )?variant of ",
    re.IGNORECASE,
)

CEDICT_LINE_RE = re.compile(r"^(\S+)\s+(\S+)\s+\[([^\]]+)\]\s+/(.+)/\s*$")


def is_mainland_or_erhua_entry(headword: str, definitions: List[str]) -> bool:
    """Return True if entry should be excluded for a Taiwan Traditional-only dictionary."""
    if not definitions:
        return True
    # Filter out erhua variants and explicit Mainland/PRC-only entries
    if all(MAINLAND_ONLY_RE.search(d) for d in definitions):
        return True
    if any("erhua variant of" in d.lower() for d in definitions):
        return True
    if headword.endswith("兒") and len(headword) > 1 and any("erhua" in d.lower() for d in definitions):
        return True
    # Filter out pure stub entries with no actual English gloss
    if all(PURE_VARIANT_STUB_RE.search(d) for d in definitions):
        return True
    return False


def parse_moedict(path: Path) -> Tuple[Dict[str, Tuple[str, str]], Dict[str, Tuple[str, int]]]:
    """
    Parse g0v/moedict-data dict-revised.json.
    Returns:
      - readings: {headword: (zhuyin, pinyin_numbered)}
      - char_meta: {single_char: (radical, non_radical_stroke_count)}
    """
    readings: Dict[str, Tuple[str, str]] = {}
    char_meta: Dict[str, Tuple[str, int]] = {}

    if not path.exists():
        print(f"[WARN] moedict file not found at {path}; skipping Taiwan overrides.", file=sys.stderr)
        return readings, char_meta

    with path.open("r", encoding="utf-8") as f:
        data = json.load(f)

    for item in data:
        title = item.get("title", "").strip()
        if not title:
            continue

        if len(title) == 1 and item.get("radical"):
            rad = str(item["radical"]).strip()
            non_rad = item.get("non_radical_stroke_count")
            try:
                non_rad_int = int(non_rad) if non_rad is not None else 0
            except (ValueError, TypeError):
                non_rad_int = 0
            if rad:
                char_meta[title] = (rad, max(0, non_rad_int))

        heteronyms = item.get("heteronyms") or []
        for het in heteronyms:
            bopomofo = clean_moedict_bopomofo(het.get("bopomofo") or "")
            pinyin_raw = (het.get("pinyin") or "").strip()
            if bopomofo and pinyin_raw:
                pinyin_num = tone_marked_pinyin_to_numbered(pinyin_raw)
                if title not in readings and pinyin_num:
                    readings[title] = (bopomofo, pinyin_num)
                break

    return readings, char_meta


def parse_cedict(
    path: Path,
    moedict_readings: Dict[str, Tuple[str, str]],
) -> Tuple[List[dict], Set[str]]:
    """
    Parse CC-CEDICT, drop Simplified column, filter Mainland/erhua entries,
    and apply Taiwan moedict-data reading overrides.
    Returns (entries, simp_only_chars).
    """
    if not path.exists():
        raise FileNotFoundError(f"CC-CEDICT file not found: {path}")

    trad_chars: Set[str] = set()
    simp_chars: Set[str] = set()
    raw_entries: List[Tuple[str, str, List[str]]] = []

    with path.open("r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            m = CEDICT_LINE_RE.match(line)
            if not m:
                continue
            trad, simp, raw_pinyin, raw_defs = m.groups()
            for ch in trad:
                trad_chars.add(ch)
            for ch in simp:
                simp_chars.add(ch)

            defs = [d.strip() for d in raw_defs.split("/") if d.strip()]
            if is_mainland_or_erhua_entry(trad, defs):
                continue

            raw_entries.append((trad, raw_pinyin, defs))

    # Characters that appear strictly on the Simplified side and never in Traditional
    # Keep '台' allowed since it is standard everyday Taiwan usage alongside '臺'.
    simp_only_chars = (simp_chars - trad_chars) - {"台"}

    entries: List[dict] = []
    seen_keys: Set[Tuple[str, str]] = set()

    for trad, raw_pinyin, defs in raw_entries:
        # Remove individual Mainland-only glosses if mixed with general glosses
        filtered_defs = [d for d in defs if not MAINLAND_ONLY_RE.search(d)]
        if not filtered_defs:
            continue

        if trad in moedict_readings:
            zhuyin, pinyin_num = moedict_readings[trad]
            is_override = 1
        else:
            pinyin_num = normalize_cedict_pinyin(raw_pinyin)
            zhuyin = pinyin_numbered_to_zhuyin(pinyin_num)
            is_override = 0

        dedup_key = (trad, pinyin_num)
        if dedup_key in seen_keys:
            continue
        seen_keys.add(dedup_key)

        toneless, compact, num_compact = strip_pinyin_tones(pinyin_num)
        entries.append(
            {
                "headword": trad,
                "zhuyin": zhuyin,
                "pinyin_numbered": pinyin_num,
                "pinyin_toneless": toneless,
                "pinyin_compact": compact,
                "pinyin_numbered_compact": num_compact,
                "definitions_json": json.dumps(filtered_defs, ensure_ascii=False, separators=(",", ":")),
                "definitions_text": "; ".join(filtered_defs),
                "is_moedict_override": is_override,
                "char_len": len(trad),
            }
        )

    return entries, simp_only_chars


def parse_animcjk(path: Path, char_meta: Dict[str, Tuple[str, int]]) -> List[dict]:
    """Parse parsimonhi/animCJK graphicsZhHant.txt (NDJSON)."""
    chars: List[dict] = []
    if not path.exists():
        print(f"[WARN] animCJK file not found at {path}; skipping stroke data.", file=sys.stderr)
        return chars

    with path.open("r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            obj = json.loads(line)
            ch = obj.get("character", "").strip()
            strokes = obj.get("strokes") or []
            medians = obj.get("medians") or []
            if not ch or not strokes:
                continue
            rad_info = char_meta.get(ch)
            chars.append(
                {
                    "char": ch,
                    "radical": rad_info[0] if rad_info else None,
                    "stroke_count": len(strokes),
                    "non_radical_stroke_count": rad_info[1] if rad_info else 0,
                    "strokes_json": json.dumps(strokes, ensure_ascii=False, separators=(",", ":")),
                    "medians_json": json.dumps(medians, ensure_ascii=False, separators=(",", ":")),
                }
            )
    return chars


def parse_tatoeba_traditional(
    cmn_path: Path,
    eng_path: Path,
    links_path: Path,
    simp_only_chars: Set[str],
) -> List[Tuple[int, str, str]]:
    """
    Load Tatoeba Mandarin + English sentences linked via links.csv,
    filtering strictly to Traditional Chinese (rejecting any sentence with Simplified-only chars).
    """
    if not (cmn_path.exists() and eng_path.exists() and links_path.exists()):
        print("[WARN] Tatoeba files incomplete; skipping example sentences.", file=sys.stderr)
        return []

    cmn_map: Dict[int, str] = {}
    with cmn_path.open("r", encoding="utf-8") as f:
        for row in csv.reader(f, delimiter="\t"):
            if len(row) < 3:
                continue
            try:
                sid = int(row[0])
            except ValueError:
                continue
            text = row[2].strip()
            if not text:
                continue
            if any(ch in simp_only_chars for ch in text):
                continue
            cmn_map[sid] = text

    eng_map: Dict[int, str] = {}
    with eng_path.open("r", encoding="utf-8") as f:
        for row in csv.reader(f, delimiter="\t"):
            if len(row) < 3:
                continue
            try:
                sid = int(row[0])
            except ValueError:
                continue
            text = row[2].strip()
            if text:
                eng_map[sid] = text

    pairs: List[Tuple[int, str, str]] = []
    seen_cmn: Set[int] = set()
    with links_path.open("r", encoding="utf-8") as f:
        for row in csv.reader(f, delimiter="\t"):
            if len(row) < 2:
                continue
            try:
                left = int(row[0])
                right = int(row[1])
            except ValueError:
                continue
            if left in cmn_map and right in eng_map and left not in seen_cmn:
                seen_cmn.add(left)
                pairs.append((left, cmn_map[left], eng_map[right]))

    return pairs


# ---------------------------------------------------------------------------
# SQLite Schema & Builder
# ---------------------------------------------------------------------------

SCHEMA_SQL = """
PRAGMA page_size = 4096;
PRAGMA journal_mode = OFF;
PRAGMA synchronous = OFF;
PRAGMA temp_store = MEMORY;

CREATE TABLE entries (
  id INTEGER PRIMARY KEY NOT NULL,
  headword TEXT NOT NULL,
  zhuyin TEXT NOT NULL,
  pinyin_numbered TEXT NOT NULL,
  pinyin_toneless TEXT NOT NULL,
  pinyin_compact TEXT NOT NULL,
  pinyin_numbered_compact TEXT NOT NULL,
  definitions_json TEXT NOT NULL,
  definitions_text TEXT NOT NULL,
  is_moedict_override INTEGER NOT NULL DEFAULT 0,
  char_len INTEGER NOT NULL
);

CREATE INDEX idx_entries_headword ON entries(headword);
CREATE INDEX idx_entries_pinyin_compact ON entries(pinyin_compact);
CREATE INDEX idx_entries_pinyin_num_compact ON entries(pinyin_numbered_compact);
CREATE INDEX idx_entries_zhuyin ON entries(zhuyin);

CREATE VIRTUAL TABLE entries_fts USING fts5(
  headword,
  zhuyin,
  pinyin_toneless,
  pinyin_compact,
  pinyin_numbered,
  pinyin_numbered_compact,
  definitions_text,
  content='entries',
  content_rowid='id',
  tokenize='unicode61 remove_diacritics 1',
  prefix='2 3'
);

CREATE TABLE hanzi_chars (
  char TEXT PRIMARY KEY NOT NULL,
  radical TEXT,
  stroke_count INTEGER NOT NULL,
  non_radical_stroke_count INTEGER NOT NULL DEFAULT 0,
  strokes_json TEXT NOT NULL,
  medians_json TEXT NOT NULL
);

CREATE INDEX idx_hanzi_radical ON hanzi_chars(radical, non_radical_stroke_count, stroke_count);

CREATE TABLE sentences (
  id INTEGER PRIMARY KEY NOT NULL,
  cmn_text TEXT NOT NULL,
  eng_text TEXT NOT NULL
);

CREATE INDEX idx_sentences_cmn ON sentences(cmn_text);

CREATE TABLE meta (
  key TEXT PRIMARY KEY NOT NULL,
  value TEXT NOT NULL
);
"""


def build_database(
    cedict_path: Path,
    moedict_path: Path,
    animcjk_path: Path,
    tatoeba_cmn_path: Path,
    tatoeba_eng_path: Path,
    tatoeba_links_path: Path,
    output_path: Path,
) -> dict:
    """Run full ETL and write compact SQLite FTS5 database to output_path."""
    output_path.parent.mkdir(parents=True, exist_ok=True)
    if output_path.exists():
        output_path.unlink()

    moedict_readings, char_meta = parse_moedict(moedict_path)
    entries, simp_only_chars = parse_cedict(cedict_path, moedict_readings)
    hanzi_chars = parse_animcjk(animcjk_path, char_meta)
    sentences = parse_tatoeba_traditional(
        tatoeba_cmn_path, tatoeba_eng_path, tatoeba_links_path, simp_only_chars
    )

    conn = sqlite3.connect(str(output_path))
    try:
        conn.executescript(SCHEMA_SQL)

        conn.executemany(
            """
            INSERT INTO entries (
              headword, zhuyin, pinyin_numbered, pinyin_toneless,
              pinyin_compact, pinyin_numbered_compact, definitions_json,
              definitions_text, is_moedict_override, char_len
            ) VALUES (
              :headword, :zhuyin, :pinyin_numbered, :pinyin_toneless,
              :pinyin_compact, :pinyin_numbered_compact, :definitions_json,
              :definitions_text, :is_moedict_override, :char_len
            )
            """,
            entries,
        )

        conn.executemany(
            """
            INSERT OR REPLACE INTO hanzi_chars (
              char, radical, stroke_count, non_radical_stroke_count, strokes_json, medians_json
            ) VALUES (
              :char, :radical, :stroke_count, :non_radical_stroke_count, :strokes_json, :medians_json
            )
            """,
            hanzi_chars,
        )

        conn.executemany(
            "INSERT INTO sentences (id, cmn_text, eng_text) VALUES (?, ?, ?)",
            sentences,
        )

        # Populate FTS5 external-content table (unicode61 — compatible with Android API 26+)
        conn.execute("INSERT INTO entries_fts(entries_fts) VALUES('rebuild')")

        stats = {
            "schema_version": SCHEMA_VERSION,
            "built_at": datetime.datetime.now(datetime.timezone.utc).isoformat(),
            "entries_count": str(len(entries)),
            "moedict_overrides": str(sum(e["is_moedict_override"] for e in entries)),
            "hanzi_chars_count": str(len(hanzi_chars)),
            "sentences_count": str(len(sentences)),
        }
        conn.executemany(
            "INSERT INTO meta (key, value) VALUES (?, ?)",
            list(stats.items()),
        )

        conn.commit()
        conn.execute("ANALYZE")
        conn.execute("PRAGMA optimize")
        conn.execute("VACUUM")
        return stats
    finally:
        conn.close()


def resolve_paths(root_dir: Path, data_dir: Optional[Path], fixture: bool) -> Tuple[Path, Path, Path, Path, Path, Path]:
    if fixture:
        fx = root_dir / "scripts" / "fixtures"
        return (
            fx / "cedict_sample.u8",
            fx / "moedict_sample.json",
            fx / "animcjk_zhhant_sample.txt",
            fx / "tatoeba_cmn_sample.tsv",
            fx / "tatoeba_eng_sample.tsv",
            fx / "tatoeba_links_sample.tsv",
        )

    base = data_dir or (root_dir / "data_raw")
    tatoeba = base / "tatoeba"
    return (
        base / "cedict_ts.u8",
        base / "moedict_dict_revised.json",
        base / "graphicsZhHant.txt",
        tatoeba / "cmn_sentences.tsv",
        tatoeba / "eng_sentences.tsv",
        tatoeba / "links.csv",
    )


def main(argv: Optional[Iterable[str]] = None) -> int:
    root_dir = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="Build Taiwan Traditional SQLite FTS5 dictionary.db")
    parser.add_argument("--data-dir", type=Path, default=None, help="Directory containing raw datasets (default: data_raw/)")
    parser.add_argument("--fixture", action="store_true", help="Build from committed 20-entry test fixtures")
    parser.add_argument(
        "--output",
        type=Path,
        default=root_dir / "android" / "app" / "src" / "main" / "assets" / "databases" / "dictionary.db",
        help="Output SQLite database path",
    )
    args = parser.parse_args(list(argv) if argv is not None else None)

    paths = resolve_paths(root_dir, args.data_dir, args.fixture)
    stats = build_database(*paths, output_path=args.output)
    size_kb = args.output.stat().st_size / 1024
    print(f"Built {args.output} ({size_kb:.1f} KB)")
    for k, v in stats.items():
        print(f"  {k}: {v}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
