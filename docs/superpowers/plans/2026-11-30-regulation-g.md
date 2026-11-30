# Regulation-G (Gärtner mit Supergedächtnis) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ein lernender Gärtner mit Episodenspeicher und gelerntem Aufmerksamkeits-Lesekopf, dazu Lerntor-, Pilot- und Auswertungsbefehle für Regulation-G.

**Architecture:** `util.Lesekopf` liest per Softmax-Aufmerksamkeit aus `util.Episodenspeicher`. Das Leseergebnis r (32 Dim.) wird an den v6-Eingang φ angehängt. `regulation.RAgentG` ist eine eigenständige Kopie der RAgent-Logik mit Eingang φ⊕r. So bleibt RAgent unverändert, und `repro` ist bitgleich. Der Lesekopf lernt online am aktuellen Schritt; Replay-Puffer und AC-Batches speichern r losgelöst, ohne Gradient.

**Tech Stack:** Java 21, keine Bibliotheken, nur StrictMath, Tests über `./test.sh` (RTests-Stil).

**Spec:** `docs/superpowers/specs/2026-11-30-regulation-g-design.md`

## Global Constraints
- `./run.sh repro` liefert weiterhin `a5c09f7460c178fb03de8ac33ec64efef8f30ec8283acb906051ce3e2c57fb40`.
- Nur StrictMath, keine Math-Intrinsics im neuen Code (Math.max/min/abs sind erlaubt).
- Der Gedächtnisinhalt besteht nur aus wahrgenommenen Größen (Beobachtung inkl. Signal, Abrutsch-Bit, eigene Aktion) plus Zeitmerkmalen t/T und (t_jetzt − t)/T. Keine Weltzustände, keine Rollen, keine zukünftigen Schritte.
- Keine handgebauten Rollenmerkmale oder Statistiken.
- Kein Schlaf-Replay, keine GRU.
- Lesekopf: d = 32, Skalierung 1/√32.
- Lerntor: Seeds 7000–7003, Bedingung RW, 60000 Episoden, bestanden bei Median-Gewinnanteil ≥ 0,30.
- Pilot: Seeds 7200–7219, identisch für alle Architekturen G/K/Basis × RW, RZ, RN, RT; RK0, RU und RF nur für G.
- Training wie v6 (Lehrplan, Spuren, Hyperparameter aus `RPilot6.lern()`). Die Lernrate des Lesekopfs `lrLese = 0.0003` ist fest.
- Jeder Befehl läuft unter 10 Minuten in Häppchen (`--max N`). Der Cache wird je Netz atomar geschrieben.
- Ausgaben der Auswertung sind mit „VORSCHLAEGE, nicht eingefroren“ zu kennzeichnen.
- Commit-Trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` und `Claude-Session: https://claude.ai/code/session_01QmJ8peZbXe6XNMExUJwWe8`.

## Review Focus
1. **Episodengrenze:** Der Speicher wird bei jeder neuen Episode geleert. Kein Lesen aus der Vorepisode (Test in Task 3).
2. **Stabile Softmax:** Bei großen Scores (|q·k| > 700) kein NaN/Inf (Test in Task 2).
3. **Speichergröße:** Bei T = 120 Schritten ist der Speicher nie voll. Kapazität T+1, Test in Task 3.
4. **Cache-Wiederaufnahme:** Ein abgebrochener Häppchenlauf setzt fort und liefert bitgleiche Netzergebnisse (Test in Task 5).
5. **Gesperrtes Gedächtnis:** Mit gesperrtem Gedächtnis (r = 0) bleibt die Leistung messbar und der Code wirft keinen Fehler (Test in Task 3).

---

### Task 1: Eingangsgradient für Netz

**Files:**
- Modify: `src/besitz/Netz.java` (nur neue Methode)
- Test: `src/regulation/RTests.java`

**Interfaces:**
- Produces: `public void rueck(double[] dOut, double[] dIn)` akkumuliert die Gewichtsgradienten wie `rueck(dOut)` und schreibt zusätzlich ∂L/∂x in `dIn` (Länge nIn, überschreibend).

- [ ] Test `netzEingangsgradient`: Zufallsnetz (5→7→3), numerischer Gradient (h = 1e-6) gegen dIn, relative Abweichung < 1e-4; außerdem sind die Gewichtsgradienten identisch zu `rueck(dOut)`.
- [ ] `./test.sh` → FAIL (Methode fehlt).
- [ ] Methode implementieren, ohne die bestehende `rueck(dOut)` zu ändern.
- [ ] `./test.sh` grün und `./run.sh repro` liefert den Hash.
- [ ] Commit „Netz: Eingangsgradient“.

### Task 2: Lesekopf

**Files:**
- Create: `src/util/Lesekopf.java`
- Modify: `src/util/Episodenspeicher.java` (falls nötig: `merkmale()`-Getter f; keine Verhaltensänderung)
- Test: `src/regulation/RTests.java`

**Interfaces:**
- Consumes: `Episodenspeicher.laenge()`, `get(u, j)`, Feld `f`.
- Produces:
  - `public Lesekopf(int qDim, int mDim, int d, util.Rng rng)`. Dabei ist mDim = Episodenspeicher.f + 2 (Zeitmerkmale).
  - `public void lies(double[] x, Episodenspeicher m, int T, double[] r)` schreibt r (Länge d) und merkt sich den Zustand für rueck.
  - `public void rueck(double[] dr)` akkumuliert die Gradienten von W_q, W_k und W_v.
  - `public void adam(double lr, double maxNorm)`
  - `public double[] gewichte()`: Länge 3 Projektionen, für Parameterzählung und Tests.
  - Leerer Speicher → r = 0.

- [ ] Test `lesekopfGradient`: numerisch gegen analytisch für W_q, W_k und W_v bei 5 gespeicherten Schritten, relative Abweichung < 1e-4.
- [ ] Test `lesekopfStabil`: Bei Gewichten ×1e3 ist r endlich (kein NaN).
- [ ] Test `lesekopfZeit`: Zwei inhaltsgleiche Schritte an verschiedenen Positionen ergeben verschiedene Schlüssel (die Zeitmerkmale wirken).
- [ ] `./test.sh` → FAIL.
- [ ] Implementieren: Softmax mit Max-Abzug; Zeitmerkmale u/T und (n−1−u)/T werden an jeden gespeicherten Schritt angehängt; Initialisierung uniform ±1/√mDim (dokumentiert).
- [ ] `./test.sh` grün.
- [ ] Commit „Lesekopf (Aufmerksamkeit über Episodenspeicher)“.

### Task 3: RAgentG (Agent mit und ohne Gedächtnis, Sperre)

**Files:**
- Create: `src/regulation/RAgentG.java`
- Test: `src/regulation/RTests.java`

**Interfaces:**
- Consumes:
  - `RAgent.Lern`
  - `RAgent.Puffer`, oder eine eigene gleichartige Klasse, wenn Puffer privat ist
  - `Netz.rueck(dOut, dIn)`, `Lesekopf`, `Episodenspeicher`
- Produces:
  - `public RAgentG(long seed, RAgent.Lern p, boolean gedaechtnis, int hidden)`
    - gedaechtnis = false: K oder Basis-artig, ohne Lesekopf
    - hidden überschreibt p.hidden
  - API identisch zu RAgent: `neueEpisode()`, `phi(double[] obs)`, `waehle(phi)`, `strategie`, `vorhersage`, `slipVorhersage`, `beobachteTakt(...)`
  - Zusätzlich:
    - `public void merke(double[] obs)` nach Beobachtung
    - `public void merkeAktion(int a)`
    - `public boolean sperre` (r = 0)
    - `public int gewichtsZahl()`
  - `phi()` liefert φ⊕r. Mit gedaechtnis = false wird nichts angehängt.
  - Online-Update des Lesekopfs je Schritt: dr aus dem Eingangsgradient von Handlungsnetz (AC-Verlust des aktuellen Schritts) plus Vorhersagenetz (Vorhersageverlust des aktuellen Übergangs); danach `adam(lrLese, 1.0)`.

- [ ] Test `gEpisodengrenze`: Nach `neueEpisode()` ist `speicher.laenge() == 0`. Bei Schritt t ist die Länge t+1, nie mehr.
- [ ] Test `gKeineZukunft`: Wird ein späterer Schritt geändert, ändert sich das r früherer Schritte nicht (r_t wird nur aus Schritten ≤ t berechnet).
- [ ] Test `gSperre`: sperre = true → r ist 0, und `waehle` liefert gültige Aktionen.
- [ ] Test `gKapazitaet`: `gewichtsZahl()` von K mit gewähltem hidden liegt innerhalb ±5 % von G. Das gewählte hidden ist als Konstante `RAgentG.HIDDEN_K` festgehalten.
- [ ] `./test.sh` → FAIL.
- [ ] Implementieren: Logik aus RAgent kopieren und um r erweitern; Kapazität T+1.
- [ ] `./test.sh` grün, repro-Hash unverändert.
- [ ] Commit „RAgentG“.

### Task 4: Training und Lerntor

**Files:**
- Create: `src/regulation/RLaufG.java`, `src/regulation/RPilotG.java` (Teil Lerntor)
- Modify: `src/regulation/RMain.java` (Befehl), `mac/auftrag.txt`
- Test: `src/regulation/RTests.java`

**Interfaces:**
- Produces:
  - `RLaufG.trainiere(RAgentG ag, Bed bed, boolean fest, long seed, double[] kurve, double[] hist)` mit derselben Schleife wie `RLauf.trainiere`, plus `merke` und `merkeAktion`.
  - `RPilotG.netz(String arch, String c, long seed) → Map` mit denselben Kennzahlen wie `RPilot6.netz` plus `z_gesperrt`, `gewinnanteil_gesperrt`.
  - Befehl `regulation --g-lerntor [--max N]` → `regulation/g/lerntor.json` mit Gewinnanteilen je Netz, Median und bestanden (≥ 0,30).

- [ ] Test `gTrainKurz`: Mit `garten.eps=50` läuft 1 Netz RW durch, und die Kennzahlen sind endlich.
- [ ] `./test.sh` → FAIL.
- [ ] Implementieren. Arch-Kürzel: G = RAgentG(gedächtnis, 48), K = RAgentG(ohne, HIDDEN_K), Basis = RAgent v6 über `RPilot6.netz`.
- [ ] `./test.sh` grün. Dann `GARTEN_KERNE=4 ./run.sh regulation --g-lerntor` mit `-Dgarten.eps=2000` nur zur Zeitmessung, ohne das Ergebnis zu behalten. Zeit je Netz notieren.
- [ ] `mac/auftrag.txt` auf `regulation --g-lerntor` setzen.
- [ ] Commit „Regulation-G Lerntor“.

### Task 5: Pilot und Auswertung

**Files:**
- Modify: `src/regulation/RPilotG.java`, `src/regulation/RMain.java`
- Test: `src/regulation/RTests.java`

**Interfaces:**
- Produces:
  - Befehl `regulation --g-pilot [--max N]`: Cache in `regulation/g/pilot/cache/<ARCH>-<BED>-<seed>.json`, atomar.
  - Befehl `regulation --g-pilot-auswerten` → `regulation/g/pilot/pilot.json` und `pilot-roh.json`. Je Gruppe:
    - Gewinnanteil
    - Z-Median mit Bootstrap-KI
    - S_reg/S_andere
    - Z gesperrt
  - Tests:
    - Hauptprüfung: Interaktion `(logZ_G − logZ_Basis)` RZ > RW und RN > RW, Permutation + Holm
    - Neben: logZ G > K je Bedingung
    - Nullschwelle: 95-%-Perzentil RK0∪RU
    - Power-Bootstrap N = 20..60

- [ ] Test `gCacheFortsetzen`: Lauf mit `--max 2`, Abbruch, erneuter Lauf → die ersten 2 Cache-Dateien sind bytegleich und nicht neu gerechnet.
- [ ] Test `gInteraktion`: synthetische Z-Werte mit eingebautem Interaktionseffekt → p < 0,05; ohne Effekt → p > 0,2.
- [ ] `./test.sh` → FAIL.
- [ ] Implementieren, Statistik-Helfer aus RPilot6/Stats wiederverwenden.
- [ ] `./test.sh` grün, repro-Hash unverändert.
- [ ] README-Abschnitt „Regulation-G Schritt 2“: Architektur, Gewichtszahlen G/K/Basis, Befehle, Zeitschätzung für Mac (Cloud-Zeit / 2,4).
- [ ] Commit „Regulation-G Pilot und Auswertung“.
