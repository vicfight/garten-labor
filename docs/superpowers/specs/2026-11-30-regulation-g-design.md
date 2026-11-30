# Regulation-G: Gärtner mit Supergedächtnis – Design (30.11.2026)

## Absicht und Warum
Ralf will den Gärtner der Regulationsprobe mit einem „Supergedächtnis“ ausstatten: Der Gärtner kann sich an alles erinnern, was er in der Episode wahrgenommen und getan hat. Gedächtnis gilt in der Forschung als ein Baustein von Bewusstsein, etwa bei Tulving (autonoetisches Bewusstsein) oder bei Budson.

Wissenschaftlich gibt es einen konkreten Anlass. Versuch 6 scheiterte an der Machbarkeit: Ohne Gedächtnis war die Regulationspflanze bei fehlendem Selbstsignal (RZ, RN) nur zu etwa 75 % identifizierbar. Mit voller Episodenerinnerung sind es ≥ 93,7 % (G1 Schritt 1, Commit bf1cf06). Damit wird H1 erstmals fair prüfbar.

H1: Ein verlässliches Selbstsignal ersetzt das Pflegen der Quelle; fehlt es, pflegt der Agent die Quelle selbst.

Der Gedächtnisbaustein wird später im Säuglingsmodell wiederverwendet.

## Ziele
- Ein lernender Agent (RAgentG) mit Episodenspeicher und einem gelernten Aufmerksamkeits-Lesekopf.
- Ein Lerntor: Der Median des Gewinnanteils muss ≥ 0,30 sein (4 Netze, Mac).
- Ein Pilot mit drei Architekturen (G mit Gedächtnis, K als Kapazitätskontrolle, Basis = RAgent v6) über die Bedingungen RW, RZ, RN, RT. Hinzu kommen RK0, RU und RF für G. Je 20 Netze, Seeds 7200–7219, identisch über alle Architekturen.
- Hauptprüfung: Wechselwirkung Gedächtnis × Signal. (log Z_G − log Z_Basis) ist für RZ und RN größer als für RW.

## Nicht-Ziele
- Kein Schlaf-Replay; Gedächtnis ist die einzige neue Variable.
- Keine GRU-Variante (B) und kein Notizbuch (C). B folgt später als Vergleich.
- Keine Bestätigungsstudie in dieser Ausbaustufe.
- Keine Änderungen an den v5/v6-Ergebnissen.

## Anti-Ziele (wäre ein Fehlschlag, selbst wenn es funktioniert)
- Handgebaute Rollenmerkmale oder Statistiken im Gedächtnis oder Lesekopf. Das wäre eine Vorwegnahme.
- Zugriff auf verborgene Weltzustände oder auf zukünftige Schritte.
- Nachjustieren, bis ein Effekt erscheint.
- Bitgleichheit verlieren: `./run.sh repro` muss `a5c09f74…fb40` bleiben, und es wird nur StrictMath verwendet.

## Randbedingungen
- Java 21, keine Bibliotheken, handgeschriebene Gradienten mit Gradientenprüfung.
- Läuft auf dem Mac über `mac/lauf.command` mit Häppchen `--max N` und atomarem Cache je Netz.
- Jeder Cloud-Befehl dauert unter 10 Minuten.
- Höchstens 10 Versuche in der Stufe G. Kriterien werden vor jeder Messung eingefroren.
- Alles wird mit ChatGPT abgestimmt.

## Ansätze
- **A, gewählt: Aufmerksamkeits-Lesekopf über alle gespeicherten Schritte.**
  - Vorteile: Er setzt „erinnert sich an alles“ wörtlich um, ist generisch, erlaubt gezielte Eingriffe in einzelne Erinnerungen und ist interpretierbar, weil man sieht, worauf der Agent schaut.
  - Nachteile: 2–3× Rechenzeit und aufwendige Gradienten.
- **B, GRU:** kompakt und schnell, aber verdichtend und vergessend. Kommt später als Vergleich (Empfehlung von ChatGPT).
- **C, Notizbuch mit gelerntem Schreiben und Lesen:** hohes Risiko, zurückgestellt.

Ralf und ChatGPT haben sich für A entschieden.

## Entschiedenes Wie
- **Speicher:** `util.Episodenspeicher`, bereits gebaut. Je Schritt enthält er Beobachtung, Signal, Abrutsch-Bit und eigene Aktion als One-Hot. Hinzu kommen zwei allgemeine Zeitmerkmale: t/T und der Abstand zum aktuellen Schritt (t_jetzt − t)/T.
- **Lesekopf:**
  - Anfrage q = W_q · x_jetzt (x_jetzt = bisheriger Agenteneingang φ).
  - Schlüssel k_u = W_k · m_u, Werte v_u = W_v · m_u, mit je 32 Dimensionen.
  - α = softmax(q·k_u/√32) über u ≤ t (nur vergangene und der aktuelle Schritt).
  - Leseergebnis r = Σ α_u v_u.
  - r (32 Dim.) wird an die Eingänge von Handlungs- und Vorhersagenetz angehängt.
- **Training:**
  - Der Lesekopf lernt online am aktuellen Schritt aus beiden Verlusten (Actor-Critic und Vorhersage). Der Gradient fließt in W_q, W_k und W_v; die Schlüssel und Werte der gespeicherten Schritte werden dazu neu berechnet.
  - Für Replay-Batches des Vorhersagenetzes wird r zum Zeitpunkt des Erlebens mitgespeichert, ohne Gradient in den Lesekopf. Diese dokumentierte Vereinfachung hält die Rechenzeit linear.
- **Kapazitätskontrolle K:** RAgent ohne Gedächtnis; hidden wird so gewählt, dass die Zahl der Gewichte ≈ G ist (±5 %).
- **Kausalprüfung:** Bei der Auswertung wird Z zusätzlich mit gesperrtem Gedächtnis (r = 0) gemessen.
- **Alles übrige** ist identisch mit v6: Welt, Bedingungen, Lehrplan, 60000 Episoden, Hyperparameter und Messgrößen (Z, S_reg/S_andere, Gewinnanteil).
- **Befehle:**
  - `regulation --g-lerntor` (Seeds 7000–7003)
  - `regulation --g-pilot`
  - `regulation --g-pilot-auswerten`

## Dem Bauenden überlassen
- Interne Aufteilung der Klassen, Testumfang über die Gradientenprüfung hinaus und Häppchengröße.
- Die Initialisierung des Lesekopfs ist frei, wenn sie dokumentiert wird.
- Die Lernrate des Lesekopfs ist frei, aber vor dem Lerntor festzulegen und danach nicht mehr zu ändern.
