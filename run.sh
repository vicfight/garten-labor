#!/bin/sh
cd "$(dirname "$0")"
[ -d out ] || ./build.sh >/dev/null
exec java -cp out garten.Main "$@"
