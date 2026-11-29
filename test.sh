#!/bin/sh
set -e
cd "$(dirname "$0")"
[ -d out ] || ./build.sh
exec java -cp out tests.Tests
