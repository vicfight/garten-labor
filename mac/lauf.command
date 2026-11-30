#!/bin/bash
# Fuehrt den Befehl aus mac/auftrag.txt in Haeppchen aus, bis nichts mehr offen ist. Doppelklick genuegt.
cd "$(dirname "$0")/.." || exit 1
mkdir -p mac/log
NAME=$(tr -c 'A-Za-z0-9\n' '_' < mac/auftrag.txt | head -1 | cut -c1-40)
LOG="mac/log/$(date +%Y-%m-%d_%H%M%S)-$NAME.log"
CMD=$(head -1 mac/auftrag.txt)
NCPU=$(sysctl -n hw.ncpu); KERNE=$((NCPU > 1 ? NCPU - 1 : 1)); export GARTEN_KERNE=$KERNE
{
echo "Auftrag: $CMD"
echo "Git-Hash: $(git rev-parse HEAD 2>/dev/null) $(git status --porcelain 2>/dev/null | head -1 | sed 's/.*/(ungespeicherte Aenderungen!)/')"
echo "Kerne gesamt: $NCPU, genutzt (GARTEN_KERNE): $KERNE"
echo "Start: $(date)"
for f in besitz/v2/kriterien.json regulation/v2/kriterien.json regulation/v3/kriterien.json; do [ -f "$f" ] && echo "Pruefsumme $f: $(shasum -a 256 "$f" | cut -d' ' -f1)"; done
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
