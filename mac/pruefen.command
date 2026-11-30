#!/bin/bash
# Prueft den Mac: Java >= 21, Bauen, Tests. Doppelklick genuegt.
cd "$(dirname "$0")/.." || exit 1
mkdir -p mac/log
LOG="mac/log/$(date +%Y-%m-%d_%H%M%S)-pruefen.log"
{
echo "== Pruefung $(date) =="
if ! command -v java >/dev/null 2>&1; then
  echo "Java ist nicht installiert. Bitte Java 21 installieren:"
  echo "  Terminal oeffnen und eingeben:  brew install openjdk@21"
  echo "  (danach:  sudo ln -sfn \$(brew --prefix)/opt/openjdk@21/libexec/openjdk.jdk /Library/Java/JavaVirtualMachines/openjdk-21.jdk )"
  echo "  oder den Installer von https://adoptium.net herunterladen (Temurin 21, macOS aarch64)."
  echo "PRÜFUNG FEHLGESCHLAGEN"; exit 1
fi
java -version 2>&1
echo "Kerne: $(sysctl -n hw.ncpu)"
V=$(java -version 2>&1 | head -1 | sed -E 's/.*"([0-9]+).*/\1/')
if [ "$V" -lt 21 ] 2>/dev/null; then
  echo "Java $V ist zu alt, gebraucht wird Java 21 oder neuer."
  echo "  Installation:  brew install openjdk@21   oder  https://adoptium.net (Temurin 21)"
  echo "PRÜFUNG FEHLGESCHLAGEN"; exit 1
fi
if ./build.sh && ./test.sh; then echo "PRÜFUNG OK"; else echo "PRÜFUNG FEHLGESCHLAGEN"; fi
} 2>&1 | tee "$LOG"
echo "Log: $LOG"; read -r -p "Zum Schliessen Enter druecken ..." _
