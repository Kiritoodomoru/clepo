#!/usr/bin/env bash
set -euo pipefail

# Downloads raw Taiwan Traditional Mandarin dictionary datasets into data_raw/ (gitignored).
# Sources:
#   1. CC-CEDICT (Traditional headwords + English definitions)
#   2. g0v/moedict-data (Taiwan Mandarin pronunciations & Zhuyin overrides)
#   3. parsimonhi/animCJK (graphicsZhHant.txt ONLY — Taiwan Traditional stroke order)
#   4. Tatoeba (cmn + eng sentences & links; filtered to Traditional-only during ETL)

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RAW_DIR="${ROOT_DIR}/data_raw"
TATOEBA_DIR="${RAW_DIR}/tatoeba"

mkdir -p "${RAW_DIR}" "${TATOEBA_DIR}"

echo "==> [1/4] Downloading CC-CEDICT..."
curl -fL "https://www.mdbg.net/chinese/export/cedict/cedict_1_0_ts_utf-8_mdbg.txt.gz" \
  -o "${RAW_DIR}/cedict_ts.u8.gz"
gunzip -f "${RAW_DIR}/cedict_ts.u8.gz"

echo "==> [2/4] Downloading g0v/moedict-data (dict-revised.json.xz)..."
curl -fL "https://raw.githubusercontent.com/g0v/moedict-data/master/dict-revised.json.xz" \
  -o "${RAW_DIR}/moedict_dict_revised.json.xz"
python3 -c "import lzma, shutil; shutil.copyfileobj(lzma.open('${RAW_DIR}/moedict_dict_revised.json.xz', 'rb'), open('${RAW_DIR}/moedict_dict_revised.json', 'wb'))"
rm -f "${RAW_DIR}/moedict_dict_revised.json.xz"

echo "==> [3/4] Downloading animCJK (graphicsZhHant.txt only)..."
curl -fL "https://raw.githubusercontent.com/parsimonhi/animCJK/master/graphicsZhHant.txt" \
  -o "${RAW_DIR}/graphicsZhHant.txt"

echo "==> [4/4] Downloading Tatoeba (cmn, eng, links)..."
curl -fL "https://downloads.tatoeba.org/exports/per_language/cmn/cmn_sentences.tsv.bz2" \
  -o "${TATOEBA_DIR}/cmn_sentences.tsv.bz2"
bunzip2 -f "${TATOEBA_DIR}/cmn_sentences.tsv.bz2"

curl -fL "https://downloads.tatoeba.org/exports/per_language/eng/eng_sentences.tsv.bz2" \
  -o "${TATOEBA_DIR}/eng_sentences.tsv.bz2"
bunzip2 -f "${TATOEBA_DIR}/eng_sentences.tsv.bz2"

curl -fL "https://downloads.tatoeba.org/exports/links.tar.bz2" \
  -o "${TATOEBA_DIR}/links.tar.bz2"
tar -xjf "${TATOEBA_DIR}/links.tar.bz2" -C "${TATOEBA_DIR}"
rm -f "${TATOEBA_DIR}/links.tar.bz2"

echo ""
echo "Done! Raw files saved in: ${RAW_DIR}"
echo "Next step: python3 scripts/build_db.py"
