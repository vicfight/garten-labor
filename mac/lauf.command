#!/bin/bash
# Fuehrt den Befehl aus mac/auftrag.txt in Haeppchen aus, bis nichts mehr offen ist. Doppelklick genuegt.
cd "$(dirname "$0")/.." || exit 1
mkdir -p mac/log
NAME=$(tr -c 'A-Za-z0-9\n' '_' < mac/auftrag.txt | head -1 | cut -c1-40)
LOG="mac/log/$(date +%Y-%m-%d_%H%M%S)-$NAME.log"
CMD=$(head -1 mac/auftrag.txt)
NCPU=$(sysctl -n hw.ncpu); KERNE=$((NCPU > 1 ? NCPU - 1 : 1)); export GARTEN_KERNE=$KERNE
# Live-Ansicht (nur Mitlesen, aendert keine Ergebnisse): GARTEN_LIVE=1, kleiner Webserver nur auf 127.0.0.1
export GARTEN_LIVE=1
export GARTEN_START=$(date -u +%Y-%m-%dT%H:%M:%SZ) GARTEN_AUFTRAG="$CMD"
mkdir -p mac/live; rm -f mac/live/status.json
# Ergebnisordner der Live-Seite: Link auf den Cache des aktuellen Auftrags (Versuch 4: dessen Cache; Machbarkeit: deren Cache); ein bestehender Link wird nur ersetzt, wenn er ein Symlink ist
case "$CMD" in
  *genesis*--g1-machbarkeit*) ERG_ZIEL=selbst/genesis/machbarkeit/cache ;;
  *genesis*) ERG_ZIEL=selbst/genesis/cache ;;
  *--s1-versuch4-machbarkeit*) ERG_ZIEL=selbst/s1/versuch4/machbarkeit/cache ;;
  *--s1-versuch4*) ERG_ZIEL=selbst/s1/versuch4/cache ;;
  *) ERG_ZIEL=selbst/s1/pilot-a/cache ;;
esac
mkdir -p "$ERG_ZIEL"
if [ -L mac/live/ergebnisse ] || [ ! -e mac/live/ergebnisse ]; then rm -f mac/live/ergebnisse; ln -s "../../$ERG_ZIEL" mac/live/ergebnisse; else echo "WARNUNG: mac/live/ergebnisse ist kein Symlink und wird nicht ersetzt."; fi
LIVE_PID=""
if command -v python3 >/dev/null 2>&1; then
  LIVE_PORT=""
  for p in 8790 8791 8792 8793 8794 8795; do
    if ! lsof -nP -iTCP:$p -sTCP:LISTEN >/dev/null 2>&1; then LIVE_PORT=$p; break; fi
  done
  if [ -n "$LIVE_PORT" ]; then
    python3 -m http.server $LIVE_PORT --bind 127.0.0.1 --directory "$PWD/mac/live" >/dev/null 2>&1 &
    LIVE_PID=$!
    trap '[ -n "$LIVE_PID" ] && kill "$LIVE_PID" 2>/dev/null' EXIT
    sleep 1
    open "http://localhost:$LIVE_PORT/"
    echo "Live-Ansicht: http://localhost:$LIVE_PORT/"
  else
    echo "WARNUNG: Ports 8790-8795 belegt - keine Live-Ansicht (der Lauf startet trotzdem)."
  fi
else
  echo "WARNUNG: python3 fehlt - keine Live-Ansicht (der Lauf startet trotzdem)."
fi
{
echo "Auftrag: $CMD"
echo "Git-Hash: $(git rev-parse HEAD 2>/dev/null) $(git status --porcelain --untracked-files=no 2>/dev/null | head -1 | sed 's/.*/(ungespeicherte Aenderungen!)/')"
echo "Kerne gesamt: $NCPU, genutzt (GARTEN_KERNE): $KERNE"
echo "Start: $(date)"
for f in besitz/v2/kriterien.json regulation/v2/kriterien.json regulation/v3/kriterien.json selbst/s1/pilot-a-kriterien.json selbst/s1/transfer-definition-v2.json selbst/s1/explorativ-x1x2.json selbst/s1/versuch4-kriterien.json selbst/s1/versuch4-machbarkeit.json selbst/s1/versuch4-machbarkeit-v2.json selbst/genesis/genesis1-definition.json selbst/genesis/genesis1-machbarkeit-unabhaengig.json; do [ -f "$f" ] && echo "Pruefsumme $f: $(shasum -a 256 "$f" | cut -d' ' -f1)"; done
./build.sh >/dev/null 2>&1 || { echo "Bauen fehlgeschlagen - bitte zuerst pruefen.command"; exit 1; }
i=0
while [ $i -lt 1000 ]; do
  i=$((i+1))
  OUT=$(caffeinate -i ./run.sh $CMD --max $((KERNE*2)) 2>&1 | grep -v "Picked up")
  echo "$OUT"
  echo "$OUT" | grep -Eq "Haeppchen: .* [1-9][0-9]* offen" || break
done
echo "Ende: $(date)"
echo "FERTIG"
} 2>&1 | tee "$LOG"
echo "Log: $LOG"; read -r -p "Zum Schliessen Enter druecken ..." _
