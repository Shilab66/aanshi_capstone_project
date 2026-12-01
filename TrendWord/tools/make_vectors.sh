#!/usr/bin/env bash
# Rebuilds data/vectors.txt.gz: the 40,000 most frequent GloVe (50d, Wikipedia+Gigaword) words,
# rounded to 3 decimals so the file stays small.
set -e
URL="https://github.com/RaRe-Technologies/gensim-data/releases/download/glove-wiki-gigaword-50/glove-wiki-gigaword-50.gz"
curl -sSL "$URL" | gunzip | tail -n +2 | head -n 40000 \
  | awk '{printf "%s", $1; for(i=2;i<=NF;i++) printf " %.3f", $i; printf "\n"}' \
  | gzip -9 > "$(dirname "$0")/../data/vectors.txt.gz"
