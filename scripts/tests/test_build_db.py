import json
import sqlite3
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import build_db  # noqa: E402


class TestBuildDb(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls._tmpdir = tempfile.TemporaryDirectory()
        cls.db_path = Path(cls._tmpdir.name) / "dictionary_test.db"
        root_dir = SCRIPTS_DIR.parent
        paths = build_db.resolve_paths(root_dir, data_dir=None, fixture=True)
        cls.stats = build_db.build_database(*paths, output_path=cls.db_path)
        cls.conn = sqlite3.connect(str(cls.db_path))
        cls.conn.row_factory = sqlite3.Row

    @classmethod
    def tearDownClass(cls) -> None:
        cls.conn.close()
        cls._tmpdir.cleanup()

    def test_entry_counts_and_filtering(self) -> None:
        # 20 valid Taiwan entries; 3 negative entries (erhua, PRC-only, old variant) must be excluded
        count = self.conn.execute("SELECT COUNT(*) FROM entries").fetchone()[0]
        self.assertEqual(count, 20)

        for excluded in ("玩兒", "鼠標", "臺"):
            row = self.conn.execute("SELECT 1 FROM entries WHERE headword = ?", (excluded,)).fetchone()
            self.assertIsNone(row, f"Expected {excluded} to be filtered out")

    def test_no_simplified_column_in_schema(self) -> None:
        cols = [r["name"] for r in self.conn.execute("PRAGMA table_info(entries)").fetchall()]
        self.assertNotIn("simplified", cols)
        self.assertIn("headword", cols)
        self.assertIn("zhuyin", cols)

    def test_moedict_taiwan_reading_overrides(self) -> None:
        # 垃圾 in CC-CEDICT is [la1 ji1]; Taiwan moedict overrides to le4 se4 / ㄌㄜˋ ㄙㄜˋ
        row = self.conn.execute("SELECT * FROM entries WHERE headword = '垃圾'").fetchone()
        self.assertIsNotNone(row)
        self.assertEqual(row["pinyin_numbered"], "le4 se4")
        self.assertEqual(row["pinyin_compact"], "lese")
        self.assertEqual(row["zhuyin"], "ㄌㄜˋ ㄙㄜˋ")
        self.assertEqual(row["is_moedict_override"], 1)

        # 星期 in CC-CEDICT is [xing1 qi1]; Taiwan moedict overrides to xing1 qi2 / ㄒㄧㄥ ㄑㄧˊ
        row2 = self.conn.execute("SELECT * FROM entries WHERE headword = '星期'").fetchone()
        self.assertEqual(row2["pinyin_numbered"], "xing1 qi2")
        self.assertEqual(row2["zhuyin"], "ㄒㄧㄥ ㄑㄧˊ")
        self.assertEqual(row2["is_moedict_override"], 1)

        # 蝸牛 in CC-CEDICT is [wo1 niu2]; Taiwan moedict overrides to gua1 niu2 / ㄍㄨㄚ ㄋㄧㄡˊ
        row3 = self.conn.execute("SELECT * FROM entries WHERE headword = '蝸牛'").fetchone()
        self.assertEqual(row3["pinyin_numbered"], "gua1 niu2")
        self.assertEqual(row3["zhuyin"], "ㄍㄨㄚ ㄋㄧㄡˊ")

    def test_fallback_zhuyin_generation(self) -> None:
        # 綠色 is not in moedict_sample.json; fallback should convert lv4 se4 -> ㄌㄩˋ ㄙㄜˋ
        row = self.conn.execute("SELECT * FROM entries WHERE headword = '綠色'").fetchone()
        self.assertIsNotNone(row)
        self.assertEqual(row["pinyin_numbered"], "lv4 se4")
        self.assertEqual(row["zhuyin"], "ㄌㄩˋ ㄙㄜˋ")
        self.assertEqual(row["is_moedict_override"], 0)

    def test_fts5_hanzi_zhuyin_pinyin_english_queries(self) -> None:
        # Traditional Hanzi
        r_hanzi = self.conn.execute(
            "SELECT e.headword FROM entries_fts f JOIN entries e ON e.id = f.rowid WHERE entries_fts MATCH 'headword:電腦'"
        ).fetchall()
        self.assertEqual([r["headword"] for r in r_hanzi], ["電腦"])

        # Zhuyin
        r_zhuyin = self.conn.execute(
            "SELECT e.headword FROM entries_fts f JOIN entries e ON e.id = f.rowid WHERE entries_fts MATCH 'zhuyin:\"ㄌㄜˋ ㄙㄜˋ\"'"
        ).fetchall()
        self.assertEqual([r["headword"] for r in r_zhuyin], ["垃圾"])

        # Toneless compact Pinyin (Taiwan reading 'lese')
        r_compact = self.conn.execute(
            "SELECT e.headword FROM entries_fts f JOIN entries e ON e.id = f.rowid WHERE entries_fts MATCH 'pinyin_compact:lese'"
        ).fetchall()
        self.assertEqual([r["headword"] for r in r_compact], ["垃圾"])

        # Numbered compact Pinyin
        r_num = self.conn.execute(
            "SELECT e.headword FROM entries_fts f JOIN entries e ON e.id = f.rowid WHERE entries_fts MATCH 'pinyin_numbered_compact:dian4nao3'"
        ).fetchall()
        self.assertEqual([r["headword"] for r in r_num], ["電腦"])

        # English gloss
        r_eng = self.conn.execute(
            "SELECT e.headword FROM entries_fts f JOIN entries e ON e.id = f.rowid WHERE entries_fts MATCH 'definitions_text:bubble'"
        ).fetchall()
        self.assertEqual([r["headword"] for r in r_eng], ["珍珠奶茶"])

    def test_animcjk_strokes_and_radicals(self) -> None:
        count = self.conn.execute("SELECT COUNT(*) FROM hanzi_chars").fetchone()[0]
        self.assertEqual(count, 20)

        row = self.conn.execute("SELECT * FROM hanzi_chars WHERE char = '永'").fetchone()
        self.assertIsNotNone(row)
        self.assertEqual(row["radical"], "水")
        self.assertEqual(row["stroke_count"], 5)
        strokes = json.loads(row["strokes_json"])
        medians = json.loads(row["medians_json"])
        self.assertEqual(len(strokes), 5)
        self.assertEqual(len(medians), 5)

    def test_tatoeba_traditional_only_and_no_trigram_tokenizer(self) -> None:
        # 20 Traditional sentences kept; 2 Simplified sentences (1021, 1022) rejected
        count = self.conn.execute("SELECT COUNT(*) FROM sentences").fetchone()[0]
        self.assertEqual(count, 20)

        for rejected_id in (1021, 1022):
            row = self.conn.execute("SELECT 1 FROM sentences WHERE id = ?", (rejected_id,)).fetchone()
            self.assertIsNone(row, f"Simplified sentence {rejected_id} should be filtered out")

        # Ensure trigram tokenizer is NOT present anywhere in sqlite_master (Android API 26+ compatibility)
        master_sql = " ".join(
            r[0] or "" for r in self.conn.execute("SELECT sql FROM sqlite_master").fetchall()
        )
        self.assertNotIn("trigram", master_sql.lower())

        # Standard indexed LIKE query for Traditional word
        rows = self.conn.execute(
            "SELECT cmn_text FROM sentences WHERE cmn_text LIKE '%' || ? || '%' LIMIT 10",
            ("珍珠奶茶",),
        ).fetchall()
        self.assertEqual(len(rows), 2)

    def test_primary_keys_are_not_null(self) -> None:
        for table, pk_col in (("entries", "id"), ("hanzi_chars", "char"), ("sentences", "id"), ("meta", "key")):
            info = {r["name"]: r for r in self.conn.execute(f"PRAGMA table_info({table})").fetchall()}
            self.assertEqual(info[pk_col]["notnull"], 1, f"{table}.{pk_col} must be NOT NULL")


if __name__ == "__main__":
    unittest.main()
