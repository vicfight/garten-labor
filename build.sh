#!/bin/sh
# Baut alles nach out/ (nur JDK, keine Bibliotheken).
set -e
cd "$(dirname "$0")"
rm -rf out && mkdir -p out
javac -Xlint:all -Werror -encoding UTF-8 -d out $(find src -name '*.java')
mkdir -p out/web && cp resources/web/* out/web/
echo "Build ok"
