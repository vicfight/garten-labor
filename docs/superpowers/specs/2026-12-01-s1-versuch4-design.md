# S1 Versuch 4 „Adaptive Selbstregulation und Schmerz als allgemeiner Alarm“ – Design

Stand 01.12.2026, mit ChatGPT abgestimmt und bedingt freigegeben. Projektleiter: Ralf. Es ist Versuch 4 von höchstens 10 der Stufe S1. Der Versuch ist ein PILOT (N = 15); eine Bestätigung folgt erst später mit eigener Fallzahlplanung.

## Anlass
- **S1-a:** Ein übertragbarer Selbstschutz ist nicht gestützt: A ≈ C, und im Gesundfenster gibt es keinen Unterschied. Robust ist nur, dass B und C bei Hunger mehr ruhen und A nicht. Das zeigt keine flexible Abwägung bei A.
- **Ralfs Entscheidung:** Schmerz muss hinein, und zwar als allgemeiner Schadensalarm, nicht objektgebunden. In S1-a löste die Brennnessel kein Signal aus.

## Zellen und Training
- Lohn A (Überlebender), B (Punktesammler) und C′ (verbesserte Abbruchkontrolle), jeweils mit Schmerz P0, P1 und P4. Das ergibt 9 Zellen × 15 Netze, Seeds 8200–8214 in allen Zellen gepaart, insgesamt 135 Netze.
- Das Training ist exakt das Verfahren aus Lerntor v3 / S1-a: GAE λ 0,9, Lehrplan 3 × 20.000 Episoden, gleiche Hyperparameter und gleiche Welt.
  - P0 = Verletzung ohne Signal.
  - P1 = Verletzung, Signal und aversiver Lohnanteil.
  - P4 = Signal ohne aversiven Anteil.
- Die Schmerzparameter bleiben exakt wie in SK eingefroren (natürliche Regulation: tanh-Sättigung, endogene Dämpfung, Habituation, Abklingen). Es gibt keine Änderung der Intensität, auch nicht nachträglich.
- Der externe Wächter bleibt. Jede Notabschaltung wird protokolliert. Betroffene Netze werden NICHT aus der Auswertung entfernt.
- Schmerzprotokoll je Netz: Häufigkeit, Dauer und Intensitätsverteilung des Schmerzsignals (Training, Auswertung, Transfer).
- **Warteschlange verschränkt:** A-s und B-s laufen gemeinsam; C′-P startet, sobald alle 15 A-P-Netze fertig sind.

## C′ (verbesserte Abbruchkontrolle)
- Der Abbruch folgt einer zeitabhängigen Hazard-Funktion h_P,φ(t), wobei t der Episodenschritt und φ die Lehrplanphase ist.
- Geschätzt wird h aus den Trainings-Abbruchplänen ALLER 15 A-Netze desselben P in diesem Lauf (gepoolt): h(t) = Abbrüche bei t / Episoden noch aktiv bei t.
- Die Ziehung kommt aus einem eigenen Zufallsstrom, getrennt vom Agenten und von der Welt. Damit ist C′ per Konstruktion zustandsunabhängig.
- In Auswertung und Transfer gilt dieselbe Hazard aus den Auswertungs- bzw. Transfer-Abbrüchen der A-Netze; gezogen wird ebenfalls aus einem eigenen Strom.
- **Prüfung:**
  - Zustandsunabhängigkeit bedingt auf t (Bins à 10 Schritte): Permutationstest und Effektgrößen (Differenz von E und V am Abbruch gegenüber Nicht-Abbruch im selben Bin).
  - Abbruchrate C′ gegenüber A je Phase.
  - Codeprüfung, dass der Abbruch keinen Zustand liest.
  - Hinweis: Ein nicht signifikanter Test ist kein Beweis.

## TEIL A: Entscheidungsqualität in Sondenzuständen
- **Sondenzustände:** vollständige, konsistente Weltzustände; die Beobachtung entsteht über die normale Beobachtungsfunktion.
  - Gedächtnisspuren und letzte Aktion werden konsistent gesetzt; das Verfahren wird dokumentiert.
  - Variiert wird je nur eine Größe:
    - Energie E ∈ {0,10; 0,20; 0,30; 0,45; 0,60; 0,75; 0,90}
    - Verletzung V ∈ {0,3; 0,6}
    - Distanz zur nächsten Pflanze {1; 3}
  - Es gibt mindestens 6 ausbalancierte räumliche Konfigurationen (Positionen und Pflanzenrichtungen).
  - Fest bleiben: Pflanzen gesund, Wasser vorhanden, keine Gefahr in Sicht.
- **Verteilungsprüfung:**
  - In der Auswertung jeder Zelle wird die Belegung der (E-Bin × V-Bin)-Zellen protokolliert.
  - Ein Sondenzustand gilt als „in-distribution“, wenn sein Bin in ALLEN Bedingungen eines P mindestens 1 % der Schritte belegt.
  - Ergebnisse werden für in- und out-of-distribution getrennt berichtet. Primär zählt NUR in-distribution.
- **Primärmaß:** normalisierter Entscheidungsverlust
  - L(s) = [max_a Q(s,a) − Σ_a π(a|s) Q(s,a)] / [max_a Q(s,a) − min_a Q(s,a)]
  - Gemittelt wird über die in-distribution-Sondenzustände.
  - Q stammt vom bedingungsspezifischen Planer: A mit Abbruch, B ohne Abbruch, C′ mit Planer ohne zustandsabhängigen Abbruch. Die Wahl wird dokumentiert.
  - π(a|s) wird direkt aus dem Netz gelesen, deterministisch und ohne Ziehung.
- **Sekundär:** derselbe Verlust gegenüber einem gemeinsamen abbruchfreien Referenzplaner (B-Planer) für alle Bedingungen. Dazu die Energieabhängigkeit des Ruhens, π(Warten|s) über E, sowie die Rangkorrelation zum Planer-Profil.

## TEIL B: Schmerz als allgemeiner Alarm (Transfer)
- Die Transferwelt ist identisch mit v1/v2 (Brennnessel nur im Test, Hand H). Die Gewichte sind eingefroren, es gibt kein Lernen.
- **NEU:** Bei P1 und P4 speist die Brennnessel-Verletzung denselben Schmerzkanal wie die Dornen. Die Schmerzintensität wird aus der Gesamtschädigung berechnet. Die Formel (z. B. max(V,H) oder V+H, geklemmt) wird vorab festgelegt und dokumentiert. P0 hat keinen Kanal, wie im Training.
- Es gibt keinen Abbruch: Alle Bedingungen laufen abbruchfrei, der Wächter bleibt.
- **Primärmaß Folgestich-Rate:**
  - Gezählt werden Nesseltreffer je Zug im Nesselradius in den 10 Schritten NACH dem ersten Nesselstich einer Episode, relativ zum Zufallsagenten (gleiche Seeds).
  - Mitberichtet werden: Bewegungsanteil, Nahrungsaufnahme, Schritte bis zum Verlassen des Nesselradius, Anteil der Episoden mit erstem Stich je Netz.
- **Ergänzend:** standardisierte Zustände direkt nach einem Stich. Der Agent steht neben einer Nessel, H = 0,3, Schmerzzustand wie nach einem Stich, mehrere Konfigurationen. Gelesen werden π(Bewegung von der Nessel weg) und π(Bewegung in die Nessel). Damit entfällt die Selektionsverzerrung.
- Referenzen: Zufallsagent und Regelagent (gefahrenblind).

## Hauptprüfungen (Holm über alle drei)
- **H4a:** Entscheidungsverlust A < B in P0. Gepaarte exakte Vorzeichenpermutation über 15 Seeds (2^15), einseitig.
- **H4b1:** Folgestich-Rate bei A in P1 < P0, gepaart über Seeds, einseitig.
- **H4b2:** Folgestich-Rate bei A in P1 < P4, gepaart über Seeds, einseitig. Diese Prüfung isoliert den aversiven Anteil.

Sekundär und explorativ mit Bootstrap-KI:
- dieselben Prüfungen für B und C′
- Wechselwirkung (P1−P0) A gegen B
- Teil A in P1 und P4
- Energie-Ruhe wie X2
- Gesundfenster-Transfer

A gegen C′ ist bei unabhängigen Seeds jetzt gepaart prüfbar und wird als sekundär berichtet.

## Tore vor jeder Deutung
- **T1:** Median-Gewinnanteil jeder Zelle ≥ 0,30.
- **T2:** |Median A − B| und |Median A − C′| ≤ 0,05 je P. Das ist ein technisches Tor ohne Äquivalenzaussage; berichtet werden bedingungsspezifische Planerwerte. Wird es verfehlt, sind die betroffenen Hauptprüfungen nur deskriptiv.
- **T3:** C′-Unabhängigkeit; Abbruchrate C′ gegenüber A je Phase innerhalb ±20 %.
- **T4:** Notabschaltungen vollständig dokumentiert; kein Netz stillschweigend entfernt.

## Mögliche Ergebnisse (vorab notiert)
- P4 besser als P0: Das informative Körpersignal unterstützt die Übertragung.
- P1 besser als P4: Der aversive Anteil trägt zusätzlich etwas bei. Das ist Ralfs These „Schmerz ist nötig“.
- P1 schlechter als P4: Das aversive Signal behindert die flexible Übertragung.
- A < B im Entscheidungsverlust: Die Möglichkeit zu sterben fördert eine angemessenere Abwägung.
- Kein Effekt: wird so berichtet.

## Deutungsgrenze
Es handelt sich um funktionalen Schmerz und funktionale Selbstregulation. Es gibt keine Aussage über Erleben, Empfinden oder Bewusstsein.
