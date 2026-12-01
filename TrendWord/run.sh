#!/usr/bin/env bash
# Compiles (if needed) and runs TrendWord. Pass flags through, e.g. ./run.sh --offline
cd "$(dirname "$0")"
mkdir -p out
if [ ! -f out/Main.class ] || [ -n "$(find src -newer out/Main.class -name '*.java')" ]; then
  javac -d out src/*.java || exit 1
fi
exec java -cp out Main "$@"
