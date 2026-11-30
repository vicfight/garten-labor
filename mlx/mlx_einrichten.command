#!/bin/bash
# Richtet Python + MLX in garten-labor/mlx/.venv ein und startet die Probe. Loescht nichts.
cd "$(dirname "$0")"
echo "== MLX-Einrichtung $(date) =="
if ! command -v brew >/dev/null; then echo "Homebrew fehlt."; exit 1; fi
if ! command -v python3.12 >/dev/null; then echo "Installiere Python 3.12 ..."; brew install python@3.12 || exit 1; fi
PY=$(command -v python3.12)
[ -d .venv ] || "$PY" -m venv .venv || exit 1
. .venv/bin/activate
pip install --upgrade pip >/dev/null && pip install mlx || exit 1
python -c "import mlx.core as mx; print('MLX', mx.__version__, '| Geraet:', mx.default_device())"
python probe.py 2>&1 | tee probe-ergebnis.txt
echo "== fertig =="
