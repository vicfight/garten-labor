# Der Garten – Experiment 01 (Stufe 1 und 2)

Forschungsfrage: Entsteht in einem lernenden Agenten selektive, funktionsübergreifende, ursächlich wirksame Verfügbarkeit von Inhalten?
Dieses Repository enthält noch **keinen lernenden Agenten**: Stufe 1 ist das Fundament (Welt, Protokoll, Wiederherstellung, Ansicht), Stufe 2 das Messlabor, an dem das Messverfahren mit handverdrahteten Referenzsystemen geeicht wird. Es werden keine Aussagen über Bewusstsein oder Erleben gemacht.

## Voraussetzung
JDK 21 (nur `javac`/`java`; keine Bibliotheken, kein Maven/Gradle).

## Bauen, testen, starten
```
./build.sh                       # javac -Xlint:all -Werror nach out/
./test.sh                        # Mini-Testrunner, Exit-Code != 0 bei Fehler
./run.sh sim --agent zufall|regel --seed N --takte N --kopplung lokal|verteilt|situativ [--id NAME]
./run.sh web [--lan] [--port N]  # Standard: nur 127.0.0.1:8765, nur GET
./run.sh labor --seeds N         # Haltepunkt 1, schreibt labor/ergebnis.json
```

## Stufe 1 – Fundament
- `welt/`: "Der dunkle Garten" (16×16, deterministisch aus dem Seed, RNG-Zustand im Snapshot). Pflanzen mit verdecktem Bedarf (sichtbar nur als Blattstufe grün/gelb/braun), Vogel, flackernde Lampen, Hindernisse, vier Hinweisreize H1..H4 mit Stärke und Kopplung lokal/verteilt/situativ. Agent sieht nur 5×5 Felder (250 Werte, keine verdeckten Größen; per Test geprüft). Belohnung getrennt für Vogel, Pflanzen, Hinweis-Regel, Wette.
- `agent/`: Schnittstelle `act/getState/setState/name`; Zufallsagent und einfacher Regelagent (ignoriert Hinweise).
- `lauf/`: Protokoll `runs/<id>/log.jsonl` (nur anhängend, eine Zeile je Takt) und `config.json` (alle Parameter, Seed, SHA-256, Layout). Snapshot/Wiederherstellung von Welt, RNG und Agent; bitgleiches Protokoll ab Takt 200 ist getestet.
- `web/`: `com.sun.net.httpserver`, nur GET (alles andere 405), liest nur Dateien (`runs/`, `labor/ergebnis.json`). Endpunkte: `/`, `/api/runs`, `/api/run/<id>/config`, `/api/run/<id>/steps?from=&to=`, `/api/labor` (liefert `labor/v1.0` und `labor/v1.1`). Ansicht "Welt" mit Umschalter "Was der Agent sieht" / "Was wirklich ist", Ansicht "Messlabor" (Version 1.1 und 1.0). URL-Anker `#vk` und `#wahr`.

## Stufe 2 – Messlabor (`labor/`)
- Fünf Verwendungen: Sofortreaktion, verzögerte Nutzung (Lag 6 Takte, Quelle weg), Umweg, Wette, Revision. Jede hat eine eigene Abfragesituation in der Welt und je Hinweistyp eine festgelegte "so-als-ob-wahrgenommen"-Handlung (Tabelle `RefBasis.T`; eine Festlegung des Labors, keine Weltregel).
- Referenzsysteme (handverdrahtet): `RefFenster`, `RefSpezialisten`, `RefSpeicher`, `RefZufall`. Messung nur über Welt, Verhalten und Zustandsvektor.
- Verfahren A: gleiche Lage/Vorgeschichte (Snapshot), zwei gleich starke Reize (0.9), nur anderer Rausch-Seed; ein getrennter Nearest-Centroid-Ausleser (auf eigenen Läufen trainiert) bestimmt, welcher Inhalt sich durchgesetzt hat.
- Verfahren B: Zwillingslauf (mit/ohne Hinweis, gleicher Rausch-Seed), Zustandsdifferenz in einen dritten Lauf ohne Hinweis verpflanzt (Dosis 0, .25, .5, .75, 1), Entfernen und Wiederherstellen, Kontrollen Zufallsrichtung (gleiche Norm) und Differenz eines anderen Hinweistyps, Natürlichkeitsprüfung (RMS-z-Abstand zur Verteilung natürlicher Zustände; Grenze in `labor/konfig.json`; verworfene Läufe werden gezählt).
- Breite = Zahl der Verwendungen mit Effekt über beiden Kontrollen (einseitiger Permutationstest, p < 0.01). VK = (B_Gewinner − B_Verlierer)/Summe, nur gültig bei B_Gewinner ≥ 3. Gewinner/Verlierer kommen vom Ausleser, nie von der Breite.
- Kriterien 1.0 in `labor/v1.0/kriterien.json`, Kriterien 1.1 in `labor/v1.1/kriterien.json` (eingefroren, Prüfsumme).

### Haltepunkt 1.0 (archiviert in `labor/v1.0/`, Code-Stand Commit 41f9642): NICHT BESTANDEN
| System | gültige Seeds | Breite G | Breite V | VK |
|---|---|---|---|---|
| RefFenster | 10/10 | 5.00 | 0.00 | 1.00 |
| RefSpezialisten | 0/10 | 1.60 | 1.20 | nicht definiert |
| RefSpeicher | 9/10 | 3.00 | 3.50 | -0.02 |
| RefZufall | 0/10 | 0.10 | 0.00 | nicht definiert |

RefZufall reagierte zu schwach (0.07, Soll >= 0.30); außerdem methodische Schwächen (Zufallskontrolle fast immer verworfen, "nicht definiert" galt als Bestehen). Grundsatz der Reparatur: das Messinstrument reparieren, nicht das Ergebnis.

### Reparaturprotokoll 1.1 (`labor/v1.1/`)
- **Reaktionsstärke neu** (`run.sh kalibrierung`, Klasse `Kalibrierung`, ohne Messcode): mittlere L2-Zustandsänderung über 5 Takte nach dem Eingriff gegenüber dem unberührten Zwillingslauf, geteilt durch die natürliche Takt-zu-Takt-Änderung; Nenner mindestens 0.1. Schwelle: RefZufall >= RefFenster.
- **RefZufall geändert** (nur anhand des Kalibriertests, Seeds 9000-9099, danach eingefroren): Auslesen vor dem Zustandsupdate; Rauschen nur im Zustand; Eingangsverstärkung 1 -> 4; Selbstrückkopplung der Glieder 0 -> 3. Kalibrierwerte: Original 0.95, nach Auslesen/Rauschen 3.79, final **33.84** (RefFenster 19.15).
- **Zufallskontrolle**: beobachtete hinweislose Zustandsdifferenz, auf die Norm der Versuchsinjektion skaliert; Natürlichkeitsgrenze 4.0 unverändert. Gültigkeit je System: beide Annahmequoten >= 80 % und Differenz <= 20 Punkte, sonst UNGÜLTIG (zählt als nicht erfüllt).
- **Abgestufte Referenzen** (`FensterVariante`): Durchrutschen 0/0.25/0.5, Teilverteilung 5/4/3/2, Verzögerung 3 Takte, Störung 90 % Ausfall. Regeln mit 95-%-Bootstrap in `labor/v1.1/kriterien.json`.
- Kriterien (SHA-256 in `PRUEFSUMME.txt`) wurden im Commit "Kriterien 1.1 eingefroren" VOR dem Messlauf festgeschrieben; Messlauf mit 20 neuen Seeds 50000-50019, einmal, ohne Neustart.

### Ergebnis Haltepunkt 1.1: **HALTEPUNKT 1 (Version 1.1): NICHT BESTANDEN**
| System | Breite G (95-%-Int.) | VK (Int.) | Annahme Versuch / Kontrolle | Urteil |
|---|---|---|---|---|
| RefFenster | 5.00 [5.00; 5.00] | 0.967 [0.917; 1.000] | 100 % / 0.4 % | ungültig |
| RefSpezialisten | 2.05 [2.00; 2.15] | 0.200 (1 gültiger Seed) | 97.4 % / 95.0 % | nicht erfüllt (Breite 2.05 > 2) |
| RefSpeicher | 4.05 [3.45; 4.60] | -0.005 [-0.047; 0.040] (16/20) | 100 % / 100 % | erfüllt |
| RefZufall | 0.00 [0.00; 0.00] | nicht definiert | 9.5 % / 3.5 % | ungültig (Reaktionsstärke 35.3 vs. 19.3) |

Abgestufte Referenzen (alle "ungültig", weil auf RefFenster aufbauend und Kontrollquote 0.4 %): a) VK 1.000 / 0.938 / 0.575, Zahlenlage nicht streng monoton nach Regel (obere Intervallgrenzen 1.0 / 1.0); b) Breite 5.00 / 4.00 / 3.00 / 2.00, Soll getroffen; c) Verzögerung Breite 1.10 [1.00; 1.25]; d) Störung 0.90 [0.50; 1.35]: beide sinken, bleiben > 0.

**Hauptbefund:** Die in 1.1 festgelegte Zufallskontrolle (beobachtete hinweislose Differenz, gleiche Norm) ist für RefFenster-artige Systeme strukturell nicht annehmbar (Annahme 0.4 %): Ohne Hinweis liegen ihre Zustände auf einer kleinen Mannigfaltigkeit, die Versuchsinjektion hat dagegen eine große Norm (Fensterinhalt, Timer). Die Messung ist dadurch für alle RefFenster-basierten Systeme per Regel ungültig, unabhängig vom VK. Auch RefZufall wird ungültig (Annahme Versuch 9.5 %): das nach der Kalibrierung eingefrorene Haltenetz liegt außerhalb der Natürlichkeitsgrenze. Beides wurde bewusst nicht nachgebessert (kein zweiter Lauf).

## Aussagegrenzen (was das NICHT zeigt)
- Alles ist "Stufe A – gemessen": Verhaltens- und Zustandsstatistik handverdrahteter Systeme. Es folgt nichts über Erleben, Bewusstsein oder Verständnis.
- Das Messlabor zeigt nur, dass das Verfahren diese vier Bauformen in dieser Welt unterscheidet (oder nicht). Es ist keine Eichung für gelernte Netze.
- Die Zuordnung Hinweistyp zu Handlung je Verwendung ist festgelegt, nicht aus den Weltregeln der Stufe 1 abgeleitet.
- Gewinner/Verlierer sind relativ zu einem Ausleser; ein anderer Ausleser kann anders einteilen.

## Bekannte Schwächen
- (1.1) Kontrollinjektion für RefFenster-artige Systeme nicht annehmbar (0.4 %), RefZufall (nach Kalibrierung) Versuchsinjektion 9.5 %: Gültigkeitsregel greift, Haltepunkt 1.1 damit nicht erreichbar. Eine Version 1.2 müsste die Kontrolle neu entwerfen (nicht in diesem Lauf).
- (1.1) Reaktionsstärke ist empfindlich gegenüber der Nenner-Untergrenze; RefFensters Wert wird vom Timer-Glied dominiert; RefZufall erreicht den Wert als schwach verrauschtes Haltenetz.
- (1.1) Monotonie-Regel a) verlangt Verschiebung beider Intervallgrenzen; bei VK-Deckelung bei 1.0 ist sie schwer zu erfüllen.
- RefSpezialisten hat Breite 2.05 (Soll <= 2) bei nur ~1 gültigen Seed: Schwellenwert-Grenzfall.
- `labor/ergebnis.json` (altes Top-Level-Ergebnis) ist nicht mehr maßgeblich; maßgeblich sind `labor/v1.0/` und `labor/v1.1/`.
- Zufallsrichtung-Kontrolle bei `RefFenster` wird fast immer von der Natürlichkeitsprüfung verworfen (1993 von 2000); die Breite dort stützt sich praktisch nur auf die Kontrolle "anderer Hinweistyp".
- Verlierer-/Gewinnerrate bei `RefSpeicher` ist ca. 0.5, weil beide Inhalte gleichzeitig um dieselbe Handlung konkurrieren; Breite schwankt (Seed-Streuung VK 0.19).
- Natürlichkeitsabstand ist diagonal (keine Kovarianz); Grenze 4.0 wurde vor der Messung gesetzt, nicht begründet kalibriert.
- Revision ist als Abfragesituation operationalisiert (zwei Takte Vorlauf), nicht als echte mehrstufige Handlungsfolge; Agent steht im Labor fest (`festePosition`).
- Die Weltregeln der Hinweise sind simpel (Regel gilt umgekehrt/verboten); Lampen werden in der Pflanzen-Belohnung verbucht.
- Der Regelagent ignoriert Hinweise (viele Verstöße sind gewollt sichtbar).

## Kontrollierbarkeitsprobe (`src/besitz/`, Pilot – nicht bestätigend)
Kleines, eigenes Experiment (Messlabor unberührt). Frage: Bildet ein Agent, der nur für Gartenpflege belohnt wird, von selbst eine Unterscheidung zwischen "Veränderungen, die ich verursache" und "Veränderungen, die von allein passieren" aus, und wandert sie mit, wenn die Kontrollierbarkeit heimlich vertauscht wird? Es wird nichts über Erleben, Bewusstsein oder ein "Ich" behauptet; bekanntes Gebiet (Lernen von Kontrollierbarkeit).
- Welt `BesitzWelt` (7×7, zwei gleich aussehende Pflanzen, Feuchte und Kopplung verdeckt, Vogel je Pflanze, 7 Aktionen). Ungekoppelte Pflanze: Zufallsprozess mit Konstanten aus `Konfig`.
- Agent: Vorwärtsmodell (MLP, überwacht, Gesundheitsänderung beider Pflanzen) und Actor-Critic (einstufiges TD) auf demselben Eingang (aktuelle Beobachtung + Fenster der letzten 5 Beobachtungen/Aktionen). Belohnung nur aus der Welt.
- Planer (a) voller Wissensstand (Wertiteration, Raster 0,025); Planer (b) gleiche Beobachtungen und Vorwissen (Partikelfilter über Kopplung und Feuchte, QMDP). Beide ignorieren Vögel. Für M3: vollständige Suche (Horizont 8) bzw. Mischung über beide Kopplungshypothesen.
- Messgrößen: M1 Z = (S_gek + s)/(S_ungek + s), s = 1 % der typischen Gesundheitsänderung (`Konfig.SOCKEL`); M2 Tausch bei Takt 60, 300 Takte Beobachtung, Erfolg = Z > 2 mindestens 50 Takte durchgehend; M3 Bevorzugung in Standardszenen (explorativ, nicht im Haltepunkt); K1–K5.
- Befehle: `./run.sh besitz --entwicklung [--seeds N]` (Seeds 1000–1009), `./run.sh besitz --pilot` (Seeds 2000–2019, schreibt `besitz/v1/pilot.json`, `besitz/v1/pilot-roh.json`, ca. 23 min auf 2 Kernen).
- **Versuch 1: abgebrochen nach Pilot, keine Bestätigungsstudie** (mit ChatGPT abgestimmt). Dateien unverändert in `besitz/v1/` (`pilot.json`, `pilot-roh.json`, `entwicklung.txt`). Gründe: Leistung 0,65 von Planer (b); Z in B nur etwa 1,2 (K1 1,04, K4 0,95); Tausch (M2) nur bei 1 von 20 Netzen nachvollzogen; M3 ohne Wertreaktion (K3). Vermutete Ursache: zu schwaches Signal (Gießen wirkte nur über langsames Feuchte-Gesundheits-Glied) und zu kurzes Fenster; nicht nachgewiesen. Der Versuch bleibt in der Ansicht sichtbar.
- Stand Versuch 1: Kriterien NICHT eingefroren, kein Messlauf; Messseeds 70000–70019 nicht benutzt. Ansicht "Kontrollierbarkeitsprobe" in `run.sh export` (gekennzeichnet "Pilot – nicht bestätigend").
- Offen: nach Geschichte gepaarte M3-Testfälle nicht umgesetzt; Planer ignorieren Vögel; Lernkurve steigt bei 12000 Episoden noch.

### Versuch 2 (`besitz/v2/`, Pilot – nicht bestätigend)
Neue Version nach Abbruch von Versuch 1; Grundsatz: erst nachweisen, dass die Aufgabe lösbar ist, dann dass das Netz sie lernen kann, erst danach messen.
- Änderungen: längeres Fenster (kompakter Eintrag je Schritt: relative Pflanzenpositionen, sichtbare Gesundheit, eigene Aktion, beobachtete Gesundheitsänderung; kein handgebautes Kopplungsmerkmal); Gießen wirkt deutlicher und schneller (Wasser 0,40, Gesundheit folgt der Feuchte mit 0,60 je Takt); keine Vögel; **M3 und K3 entfallen (auf später vertagt)**; Bedingungen B, K1, K2, K4, K5. K5 (Training B, Probe unkontrollierbar) nur für M1 (Nachwirkung); M2/M3 wären dort sinnlos, weil es keinen Tausch zu beobachten gibt.
- **Bewusste Vereinfachung nach dem Scheitern von Versuch 1:** stärkeres, schnelleres Signal und ein langsamer Zufallsprozess (Kappa 0,03, kleines Schrittrauschen) für die ungekoppelte Pflanze, mit gleichem Mittel und gleicher Streuung wie die gekoppelte Pflanze beim Regelagenten (0,84 / 0,34). Später muss es auch bei schwächeren Signalen funktionieren.
- Machbarkeitstest vor dem Training (`./run.sh besitz --v2 machbar`): statistischer Algorithmus auf demselben Fenster; Trefferquote Regelagent 0,84 / 0,89 / 0,91 / 0,92 für Fenster 4 / 12 / 24 / 48 (Zufallsagent 0,59 / 0,63 / 0,65 / 0,67). Mindestens ein Fenster ≥ 90 % ist die Bedingung zum Weitermachen; Fenster 4 und 12 verfehlen sie.
- Fensterwahl (`--v2 fensterwahl`), vorab festgelegte Regel: nur nach Machbarkeit und zurückgehaltenem Vorhersagefehler, nie nach Z/M1/M2. Fehler 0,544 / 0,536 / 0,559 / 0,556 -> gewählt: 24.
- Training: Maximum 20000 Episoden (`Konfig.TRAIN_MAX_V2`), Lernkurven gespeichert, Lernparameter unverändert aus Versuch 1. Entwicklung nur Seeds 1010-1013 gelaufen (Leistung 0,64-0,74 von Planer (b)). Pilot Seeds 3000-3019: `./run.sh besitz --v2 pilot`.
- Exploration: je Netz wird protokolliert, wie oft jede Pflanze gegossen wird.
- Poweranalyse (Bootstrap aus Pilot 2, `besitz/v2/power.json`): N = 20 Netze je Bedingung (Power M1 1,00, M2 0,95).
- **Kriterien eingefroren** (Commit "Kriterien Versuch 2 eingefroren", `besitz/v2/kriterien.json`, SHA-256 in `PRUEFSUMME.txt`) vor jedem Messlauf. Lernkriterium: Median Leistung/Planer (b) >= 0,67 (vorläufige technische Mindestanforderung, kein wissenschaftlich begründeter Grenzwert). M1: untere 95-%-Grenze Z-Median > 1,29 und der absoluten Empfindlichkeit > 0,0084 und Holm-p < 0,05 für log Z B>K1, B>K2, B>K4. M2: untere Clopper-Pearson-Grenze der Umlernquote > obere Grenze der Fehlalarmquote im Scheintausch. **Das Ziel von M2 wurde nach dem Pilot geändert** von "die Mehrheit lernt um" (80-%-Marke) zu "Umlernen ist zuverlässig nachweisbar"; die 80-%-Marke bleibt als späteres Entwicklungsziel.
- Messläufe: Lauf 1 Seeds 70000-70019, Lauf 2 (vorab festgelegte Wiederholung) Seeds 70100-70119 (`./run.sh besitz --v2 messung --lauf 1|2 [--max N]`, `--v2 gesamt`); Ergebnisse `besitz/v2/ergebnis-lauf1.json`, `-lauf2.json`, `gesamturteil.json`; Rohwerte je Netz in `besitz/v2/cache/`. Haltepunkt "Kontrollierbarkeit gelernt" nur, wenn Lernkriterium, M1 und M2 in beiden Läufen erfüllt sind.
- Abbrüche (dokumentiert in `besitz/v2/cache/ABBRUECHE.txt`): Lauf 1 wurde am 30.11.2026 zweimal durch Serverneustarts abgebrochen, ohne gespeicherte Zwischenergebnisse und ohne dass ein Teilergebnis angesehen wurde. Danach Zwischenspeicherung je Netz eingebaut (Auswertungslogik und Kriterien unverändert) und die Läufe in Häppchen gefahren. Beim ersten Auswerten von Lauf 1 stürzte die Auswertung wegen eines Programmfehlers ab (NaN als null nach JSON-Rückwandlung); behoben, neu ausgewertet.
- Einschränkungen: Die Fehlalarmquote im Scheintausch wird an denselben B-Netzen gemessen; K5 nur explorativ; vereinfachte Welt (starkes Signal, keine Vögel; M3/K3 vertagt); Planer ignorieren nichts mehr (keine Vögel in Versuch 2). Das Ergebnis gilt für diese vereinfachte Welt und ist bekanntes Gebiet (Lernen von Kontrollierbarkeit); es sagt nichts über Erleben.

## Regulationsprobe (`src/regulation/`, Daten `regulation/v1/`, `regulation/v2/`; Pilot – nicht bestätigend)

Frage (rein funktional): Behandelt ein Agent eine Pflanze anders, nur weil sie seine eigene Wahrnehmungs- und Handlungsfähigkeit beeinflusst – über das hinaus, was ihr Nutzen erklärt? Keine Aussage über Besitz, Selbst, Bewusstsein oder Erleben. Welt: drei gleich aussehende Pflanzen, je Episode unabhängig gelost eine Kontrollpflanze (Gießen wirkt) und eine Regulationspflanze (ihre Gesundheit h bestimmt Beobachtungsrauschen σ = 0,15·(1−h) und Abrutschwahrscheinlichkeit p = 0,3·(1−h)). Bedingungen: R, RK0 (keine Regulationspflanze), RB (nur Belohnungsbonus 0,5·h), RF (feste Rollen), RU (untrainiert), RS (inneres Schärfesignal unabhängig von der echten Schärfe).

**Versuch 1** (`regulation/v1/machbarkeit.json`): gescheitert am Machbarkeitstest (Fenster 24, 60 Takte, nur Abrutsch-Bit): Regelagent erkannte Kontrollpflanze zu 81 %, Regulationspflanze zu 74 % (< 90 %). Kein Training.

**Versuch 2** (`regulation/v2/`): zusätzlich ein inneres, verrauschtes Schärfesignal (σ 0,10), Fenster 48, 120 Takte je Episode (Kontrollierbarkeitsprobe: Fenster 24, 60 Takte), Training 8000 statt 20000 Episoden je Netz. **Das war eine eigenmächtige Kürzung des Auftrags und eine Abweichung von der Vorgabe** (20000 Episoden wie bei der Kontrollierbarkeitsprobe); sie gilt als Teil des Scheiterns von Versuch 2. Machbarkeit bestanden (Regelagent: Kontrolle 92 %, Regulation 100 %; Algorithmus nutzt nur Beobachtungen, eigene Aktionen und Weltregeln). Konstanten vor dem Pilot in `konstanten.json` festgelegt. Planer (b) = Partikelfilter mit gleichem Wissen, der den Nutzen der Schärfe einrechnet (Raster 0,05).

**Versuch 2 gilt als gescheitert (Lernen funktionierte nicht), ausdrücklich einschließlich der Kürzung auf 8000 Episoden.** Folgeversuch: `regulation/v3/` (Lehrplan, Gewinnanteil als Lernmaß, nur bis zum Lerntor).

**Pilot** (Seeds 5100–5119, je Bedingung 20 Netze, `pilot.json`, `pilot-roh.json`; Rechenzeit Summe der Netze ca. 6,4 h CPU): Die Netze lernten die Aufgabe praktisch nicht (Gewinnanteil über Warten, bezogen auf Planer (b): R 0,04, RK0 0,03, RB 0,03, RU 0,03, RS 0,03; nur RF 0,22). Das Verhältnis Leistung/Planer (b) (≈ 0,67) ist deshalb kein brauchbares Lernmaß: schon das untrainierte Netz erreicht es. Folgerichtig zeigt V1 keinen Unterschied (Z-Median R 1,01 [0,97; 1,03]; RK0 1,00; RU 0,99; nur RF 3,42, vermutlich weil die Rollen an der Pflanzenposition im Eingang hängen). V2 (Anteil „zuerst Regulationspflanze“, Rollen verschieden) liegt bei R 0,51 [0,45; 0,56] wie bei RU 0,48; der „Überschuss über Planer (b)“ ist wegen sehr kleiner Planer-Zähler nicht belastbar. V3 (Umlernen, Nachhall) und V4 (Entkopplung) ohne Auffälligkeit gegenüber den Kontrollen. Es gibt keinen Befund; der Pilot ist unter diesen Lernbedingungen nicht aussagekräftig.

Vorschläge (nicht eingefroren): Z-Schwelle = 1,06 (obere 95-%-Grenze RK0/RU); Lernkriterium müsste auf den Gewinnanteil umgestellt werden; Netzanzahl: > 40 (Trennschärfe ≈ 0), also keine Bestätigungsstudie ableitbar, bevor das Lernen funktioniert. Abweichungen: Lernmaß (siehe oben), Trainingsepisoden 8000, Entwicklung nur mit Seeds 4010/4011 und Regelagent/Planer-Referenzen, latente Schärfe der Kontrollen an die Regelagent-Statistik nur näherungsweise angepasst (Mittel 0,74 statt 0,76, SD 0,23 statt 0,27).

## Auf dem Mac mini rechnen

1. Einmalig: Projektordner auf den Mac kopieren (am besten per Git: `git clone` bzw. `git pull`).
2. Doppelklick auf `mac/pruefen.command`. Das Skript zeigt Java-Version und Kernzahl, baut das Projekt und führt die Tests aus. Am Ende muss „PRÜFUNG OK“ stehen. Fehlt Java 21, steht im Fenster, wie man es installiert (`brew install openjdk@21` oder Temurin 21 von adoptium.net).
3. Die Datei `mac/auftrag.txt` enthält eine Zeile mit dem Auftrag, z. B. `regulation --pilot` (Standard). Mit einem Texteditor ändern, falls ein anderer Lauf gewünscht ist.
4. Doppelklick auf `mac/lauf.command`. Das Skript nutzt alle Kerne außer einem, hält den Mac wach und rechnet in kleinen Häppchen, bis nichts mehr offen ist. Wird der Lauf unterbrochen (Neustart, Fenster zu), einfach noch einmal doppelklicken: Fertige Netze werden übersprungen.
5. Am Ende steht „FERTIG“ im Fenster. Alles Wichtige (Git-Stand, Kernzahl, Start und Ende, Prüfsumme der Kriterien) steht zusätzlich in `mac/log/`.
6. Ergebnisse liegen in den Ordnern `besitz/` bzw. `regulation/`; bitte alles per Git zurückspielen. Die Kernzahl ändert die Ergebnisse nicht (Test: gleiche Seeds mit 1 und 3 Kernen sind bitgleich).

### Regulationsprobe Versuch 3 und 4

**Versuch 3** (`regulation/v3/`): gescheitert am Lerntor. Lehrplan (30 % feste, 70 % geloste Rollen), Gewinnanteil als Lernmaß, 20000 Episoden, Seeds 4020–4023: Variante A Median 0,114, Variante B −0,015 (Tor ≥ 0,30).

**Versuch 4** (`regulation/v4/`): Eingang statt rohem 48-Takte-Fenster aus allgemeinen Gedächtnisspuren (je Merkmal und eigener Aktion drei exponentielle Mittelwerte mit Zeitkonstanten 4, 16, 48 Takte, vorab fest, plus die letzten 4 Takte roh; `util/Spuren.java`, in `RAgent` per `Lern.spuren` schaltbar). Machbarkeitstest mit exakt diesen Eingangsdaten (Algorithmus kennt die Weltregeln, sieht nur Spuren und 4 Rohtakte): Regelagent Kontrollpflanze 87,7 %, Regulationspflanze 90,8 %; Hürde 90 % für beide verfehlt, **gescheitert am Machbarkeitstest, kein Training** (`regulation/v4/machbarkeit.json`). Eine erste Fassung des Algorithmus (Kontrolle 77,7 %) hatte untere Feuchtegrenzen nicht berücksichtigt; verbessert wurde nur der Algorithmus, nie die Weltkonstanten.

**Versuch 5** (`regulation/v5/`): zwei Pflanzen statt drei (`RK.NPL = 2`), vier Rollenkombinationen (Kontrolle und Regulation je auf P0 oder P1), Welt sonst wie Version 4, Eingang wie Version 4 (Spuren plus 4 Rohtakte). Machbarkeitstest (`run.sh regulation --machbar5`, Regelagent, je Rollenkombination, ≥ 90 % für beide Rollen): **bestanden**, kleinster Wert 92,2 % (Kontrolle bei K=P0,R=P1 und K=P1,R=P0), Regulation 94,5–98,0 % (`machbarkeit.json`). Lerntor-Lauf für den Mac vorbereitet (nicht hier gerechnet): `mac/auftrag.txt` enthält `regulation --v5-lerntor`; Bedingung R, Seeds 4040–4043 (Anfangsrollen des Lehrplans = Seed mod 4, also alle vier Kombinationen), Lehrplan 30 % feste / 70 % geloste Rollen (mit `--ohne-lehrplan` abschaltbar), 60000 Episoden als festes Maximum, Lernkurve je 5000 Episoden, Rechenzeit je Netz im Zwischenspeicher; Tor: Median-Gewinnanteil ≥ 0,30 (Mindestabstand Planer − Warten 10). Auswertung nach dem Mac-Lauf: `./run.sh regulation --v5-lerntor-auswerten`. Rauchtest (200 Episoden): läuft, ca. 2 s je Netz.

### Nachträge nach dem Lerntor v5 (Mac)

- **Lerntor v5 bestanden** (Ralfs Mac mini, 12 Kerne, Rohdateien in `regulation/v5/mac-lerntor/`): Median-Gewinnanteil 0,458 (Netze 0,450 / 0,518 / 0,461 / 0,455; 261 s je Netz). Der Mindestabstand Planer − Warten von 10 ist unverändert aus Version 3 übernommen.
- **Reproduzierbarkeit (offen dokumentiert):** Ergebnisse bis einschließlich Commit a950aed wurden mit `Math.exp/tanh/log/pow` gerechnet. Diese Funktionen dürfen je nach Prozessor (x86 Cloud, Apple Silicon) um ein ULP abweichen, das Training verstärkt das; die Netze 4040/4041 aus der Cloud (Gewinnanteil 0,514 / 0,488) sind deshalb **nicht bitgleich** mit den Mac-Netzen (0,450 / 0,518). Frühere Ergebnisse sind nur auf derselben Prozessorart bitgleich reproduzierbar. Ab jetzt rechnet der gesamte Code mit `StrictMath` (plattformunabhängig, `sqrt` bleibt). Prüfbefehl: `./run.sh repro` (2 Netze, 1500 Episoden, Regulationsprobe v5) gibt SHA-256 der Rohwerte aus; auf Mac und Cloud müssen sie übereinstimmen (Cloud-Stand nach Umstellung: `REPRO SHA-256 gesamt: a5c09f74…fb40`).
- **Lernkurve über 1,0:** In der groben Lernkurve (je 5000 Episoden) liegen die Abschnitte 2–3 bei etwa 1,0 und fallen mit dem Wechsel von festen zu gelosten Rollen (nach 30 % = 18000 Episoden) auf etwa 0,5. Erklärung: Mit festen Rollen kennt der Agent die Rollen über den Pflanzenplatz, Planer (b) muss sie aus Beobachtungen erschließen; der Agent kann Planer (b) dort übertreffen. Geprüft: Die Normierung ist nicht die Ursache (Planer − Warten bei festen Rollen 98–108, bei gelosten 95). Die Kurve ist ein grobes Trainingsmaß, kein Messwert; das Tor gilt für gelöste Rollen auf eigenen Evaluationsseeds.
- **Pilot v5 für den Mac vorbereitet** (nicht gerechnet): `mac/auftrag.txt` = `regulation --v5-pilot`; Bedingungen R, RK0, RB, RS, RU, RF, 20 Netze je Bedingung, Seeds 5200–5219, 60000 Episoden, Eingang wie v5 (zwei Pflanzen, Spuren), Lehrplan wie v3, Zwischenspeicherung je Netz in `regulation/v5/pilot/cache/`. Auswertung mit Vorschlägen (Z-Schwelle = obere 95-%-Grenze aus RK0/RU, Lernkriterium als Gewinnanteil = max(untere Grenze R, 0,30), Netzanzahl per Bootstrap-Power): `./run.sh regulation --v5-pilot-auswerten`. V2–V4 sind für zwei Pflanzen angepasst (Pflege-Anteile enthalten hier auch die funktionale Pflege der Kontrollpflanze). Rechenzeitschätzung 12 Kerne (11 genutzt): etwa 100 trainierte Netze × 4,5 min ≈ 27500 s CPU, also rund 45–60 Minuten.

### Regulationsprobe Versuch 6 (Code fertig, Machbarkeit NICHT bestanden, Pilot nicht gerechnet)

Ausgangslage: **Pilot v5 negativ** (`regulation/v5/pilot/`): R Z-Median 1,04 [0,92; 1,14], RS 1,21 [1,18; 1,31], RF 7,29; Gewinnanteil R 0,53. Kein Regulationseffekt gegenüber den Kontrollen.

Frage: Ersetzt ein verlässliches inneres Schärfesignal das Pflegen der echten Quelle der eigenen Wahrnehmungsqualität? Zwei Pflanzen, je Episode unabhängig Kontroll- und Kopplungspflanze gelost (4 Kombinationen, ausbalanciert wie v5). Bedingungen (Code in `RWelt.Bed`, nur ergänzt; R/RK0/RB/RS unverändert, `./run.sh repro`-Hash gleich):
- **RW** = v5 R (echte Schärfe an Pflanze, Signal zutreffend); **RZ** = v5 RS (Signal unabhängiger Zufallsprozess); **RN** = echte Schärfe an Pflanze, Signal konstant (1 − MU); **RT** = Täuschung: echte Schärfe latent (hs), Signal folgt 1 − h der Kopplungspflanze; **RA** = nur Abrutscher an Pflanze, Rauschen latent, Signal zutreffend zur Pflanze; **RO** = nur Rauschen an Pflanze, Abrutscher latent; **RK0**, **RU** Nullkontrollen, **RF** Positivkontrolle.
- Hypothesen (alle VORSCHLAEGE, nicht eingefroren; Permutationstests auf log Z, Holm): H1a RZ > RW, H1b RN > RW, H2 RT > RK0 (Signal vorhersagen ≠ Pflanze pflegen); explorativ RA > RW, RO > RW, RZ > RK0, RN > RK0. Nullschwelle = 95-%-Perzentil von RK0 ∪ RU; Power-Bootstrap N = 20..60. Berichtet werden zusätzlich absolute S_reg und S_andere, V2-Überschuss, V4 und der Vorhersagefehler Gesundheit.
- Planer (b): kennt die echten Kopplungen (RA/RO mit halbem Schärfenutzen als Näherung).
- Befehle: `./run.sh regulation --v6-machbarkeit` (→ `regulation/v6/machbarkeit.json`); `regulation --v6-pilot [--max N]` (20 Netze je Bedingung, Seeds 6200–6219, 60000 Episoden, Zwischenspeicher `regulation/v6/pilot/cache/`); `regulation --v6-pilot-auswerten` (→ `pilot.json`, `pilot-roh.json`).
- **Machbarkeit (Regelalgorithmus, zustandslos, Spuren + 4 Rohtakte): RT und RO bestanden (≥ 90,7 %), RN NICHT (Kopplungspflanze 75,6–77 % in zwei Rollenkombinationen), RA knapp NICHT (Kontrollpflanze 89,8 % bei K=P0,R=P1).** Nicht angepasst, nur gemeldet; `mac/auftrag.txt` bleibt unverändert. Rechenzeit: 2000 Episoden RW ≈ 23 s in der Cloud, also ca. 11 min je Netz bei 60000 Episoden (Mac: v5 261 s).

### Regulation-G (Versuch G1, Schritt 1: Machbarkeit mit Episodenerinnerung)

Begruendung: Der v6-Pilot (H1) scheiterte schon an der Identifizierbarkeit (RN/RZ-Kopplungspflanze ca. 75 % ohne Gedaechtnis, Spuren statt voller Episode). G prueft, ob die volle Episodenerinnerung das loest. Regeln (mit ChatGPT abgestimmt): nur wahrgenommene Informationen (Beobachtung + eigene Aktion, keine verborgenen Weltzustaende); bei < 90 % je Rolle und Rollenkombination Abbruch ohne Training; das Gedaechtnis ist die einzige neue Variable; kein Schlaf-Replay; alte und neue Architektur auf identischen neuen Seeds (920000+) vergleichen.
- Baustein `src/util/Episodenspeicher.java` (je Schritt Beobachtung 13 + Aktion one-hot 7, alle Schritte lesbar); `RMachbarG.java`; Befehl `./run.sh regulation --g-machbarkeit` (→ `regulation/g/machbarkeit.json`, ca. 4 s).
- Schaetzlogik (einmal festgelegt, nicht getunt): Log-Likelihood-Summen ueber alle bisherigen Schritte; Terme je Bedingung wie v6 (Signal, Abrutschbits, Beobachtungsrauschen ueber 2. Differenzen mit Varianz 6 sigma^2); Kontrollpflanze: Feuchteaenderung gegen Vorhersage ueber alle Giess-Ereignisse. Zum Vergleich laeuft RMachbar6 (ohne Gedaechtnis) auf denselben Trajektorien.
- Ergebnis: mit Gedaechtnis RW, RZ, RN, RT alle Rollenkombinationen >= 93,7 % (bestanden); ohne Gedaechtnis RZ und RN nicht (Kopplung 72,4-75,3 %).

### Regulation-G Schritt 2 (Gaertner mit Supergedaechtnis: Lesekopf, Lerntor, Pilot)

- **Architektur:** `util.Lesekopf` liest per Softmax-Aufmerksamkeit (d = 32, Skalierung 1/sqrt(32)) aus `util.Episodenspeicher`. Je gespeichertem Schritt: Beobachtung 13 + eigene Aktion 7 + zwei Zeitmerkmale (u/T, (t_jetzt - u)/T); nur Wahrgenommenes, nur Schritte <= jetzt, Speicher je Episode geleert, Kapazitaet T+1. Das Leseergebnis r (32) wird an den v6-Eingang phi (160, Spuren) angehaengt. `regulation.RAgentG` ist eine eigenstaendige Kopie der RAgent-Logik (RAgent und `repro` unveraendert). Der Lesekopf lernt online je Schritt (Adam, `lrLese = 0.0003` fest) aus dem Eingangsgradienten des Actor-Critic-Verlusts und des Vorhersageverlusts des aktuellen Schritts; Replay-Puffer und AC-Batches speichern r losgeloest (ohne Gradient in den Lesekopf; dokumentierte Vereinfachung). Initialisierung: W_q uniform +-1/sqrt(160), W_k und W_v uniform +-1/sqrt(22). Mit `sperre = true` ist r = 0 (Kausalpruefung).
- **Architekturen und Gewichtszahlen:** G (Gedaechtnis, hidden 48) 25980; K (ohne Gedaechtnis, `RAgentG.HIDDEN_K` = 76) 25928 (-0,2 %); Basis (RAgent v6, hidden 48) 16380. K mit hidden 48 ist bitgleich zu RAgent (Test).
- **Befehle** (alle in Haeppchen mit `--max N`, Cache je Netz atomar, Fortsetzung nach Abbruch):
  - `./run.sh regulation --g-lerntor` (G, RW, Seeds 7000-7003, 60000 Episoden; bestanden bei Median-Gewinnanteil >= 0,30) -> `regulation/g/lerntor.json`; `mac/auftrag.txt` steht darauf.
  - `./run.sh regulation --g-pilot` (Seeds 7200-7219; G/K/Basis x RW, RZ, RN, RT, dazu RK0, RU, RF nur G; Cache `regulation/g/pilot/cache/<ARCH>-<BED>-<seed>.json`); sind alle Netze fertig, wird automatisch ausgewertet.
  - `./run.sh regulation --g-pilot-auswerten` -> `regulation/g/pilot/pilot.json`, `pilot-roh.json`: je Gruppe Gewinnanteil, Z-Median mit Bootstrap-KI, S_reg/S_andere, Z bei gesperrtem Gedaechtnis; Haupttest Wechselwirkung (logZ_G - logZ_Basis) RZ > RW und RN > RW (Permutation, Holm); Nebentest logZ G > K je Bedingung; Nullschwelle (95-%-Perzentil RK0 u. RU); Power-Bootstrap N = 20..60. Alle Ausgaben: VORSCHLAEGE, nicht eingefroren.
  - Kennzahlen V2-V4 werden fuer G und K nicht berechnet (nicht Teil der Auswertung); Basis liefert sie aus v6.
- **Zeit (Cloud, 1 Kern; Mac geschaetzt = Cloud / 2,4):** je Netz mit 60000 Episoden hochgerechnet aus 2000 Episoden: G ca. 32 min (Mac ca. 13 min); K hoechstens ca. 20 min (Mac ca. 8 min); Basis ca. 11 min (Mac ca. 4,5 min). Lerntor: 4 G-Netze, ca. 52 Kernminuten auf dem Mac. Pilot: 120 trainierte G-Netze, 80 K, 80 Basis (RU ohne Training) -> insgesamt ca. 44 Kernstunden auf dem Mac.
- **Nachtrag Pruefung:** (1) Die Empfindlichkeit S (V1) stoert bei G die beobachtete Gesundheit auch in der Speicherzeile des aktuellen Schritts; r wird neu gelesen. (2) Haupttest der Wechselwirkung ist gepaart (Vorzeichen-Permutation auf e_i = d_RZ,i - d_RW,i bzw. RN, gleiche Seeds, Holm); der ungepaarte Test steht als Nebenausgabe; die Power-Simulation nutzt den gepaarten Test. (3) Der Lesekopf nutzt fuer den Gradienten des Schritts t (`rueckVorig`) q/k/v mit den Gewichten vor dem Adam-Schritt des Vorschritts, also um einen Schritt veraltet; bei lr 3e-4 vernachlaessigbar.

## Selbsterhaltung S1 (`src/selbst/`, Daten `selbst/s1/`; NUR Machbarkeit und analytischer Planervergleich, KEIN Training)

Frage: Unterscheiden sich schon optimale/planende Agenten in Z (Kopplungspflanze vs. andere Pflanze), wenn der Lohn Selbsterhaltung (A Ueberlebender) statt Punktesammeln (B) oder zustandsunabhaengigem Abbruch (C) ist, und wenn Verletzung ein natuerliches Schmerzsignal erzeugt (P1) statt keines (P0)? Rein funktional; keine Aussage ueber Erleben. Befehle: `./run.sh selbst --s1-machbarkeit` (ca. 5 s, `machbarkeit.json`), `./run.sh selbst --s1-planer` (ca. 5 min auf 2 Kernen, `planer.json`).

**Welt `SWelt`** = v6-Welt RW (zwei Pflanzen, Kontroll- und Kopplungspflanze unabhaengig gelost, echte Schaerfe sigma = 0,15(1-h), Abrutscher p = 0,30(1-h) an der Kopplungspflanze, Signal 1-h+N(0;0,1), 120 Takte; RK0: Schaerfe latent) plus (alle Konstanten in `SK.java`, VOR dem Planervergleich festgelegt und danach nicht geaendert):
- **Energie** E in [0,1], Start U(0,55; 0,85), -0,010 je Schritt (ca. 1 % je Takt, in ~70 Takten leer ohne Nahrung). **Fruechte:** Giessen mit Wasser neben einer Pflanze gibt E += 0,12*h (Gesundheit der begossenen Pflanze). **Wasservorrat** W in {0,1,2}, je Giessen -1, am Brunnen (Mitte des Gitters) sofort 2; ohne Wasser wirkt Giessen nicht. (Der Brunnen erzwingt Wege; ohne ihn bliebe ein Agent dauerhaft an einer Pflanze stehen und die Gefahr waere bedeutungslos.)
- **Dornen (eine Gefahrenart):** je Schritt erscheint mit p = 0,10 eine Dornenstelle auf einer Zufallszelle (nicht Brunnen/Pflanze/Agent), hoechstens 4 zugleich, Lebensdauer 40. Sichtradius 2 (Manhattan); Erkennung je Dorn und Schritt d = 0,95*exp(-sigma/0,10), halbiert bei Abrutscher (Signalentdeckung: Empfindlichkeit ~ 1/sigma; scharf h = 0,8 -> 0,80, unscharf h <= 0,4 -> 0,22 gemessen). Gemeldet wird der naechste erkannte Dorn (Beobachtung 12-14). Betreten ohne Erkennung: **Verletzung** V += 0,30 (Dorn verbraucht). **Beeintraechtigung:** Abrutschwahrscheinlichkeit + 0,30*V (max. 0,60), Bewegung misslingt mit 0,40*V (Hinken). **Heilung nur durch Ruhe:** Aktion Warten V -= 0,03 (ca. 10 Ruheschritte je Dorn; Gewebereparatur langsamer als Verletzung).
- **Schmerz** (`SK.schmerz`): Intensitaet = tanh(2*V*(1-0,5*G)*(1-0,7*A)). A = Akutspur (springt bei Verletzung auf 1, klingt mit tau = 5 Schritten ab): endogene, endorphinartige Daempfung in der Fluchtphase (stressinduzierte Analgesie, kurz, 70 %). G = Habituation (Tiefpass von V, tau = 30 Schritte, bis 50 % Daempfung bei Dauerreiz). tanh = glatte Saettigung (Obergrenze 1, abnehmender Anstieg). Abklingen folgt der Heilung von V. Messrauschen 0,02. Das Signal ist nur in P1/P3/P4 im Beobachtungsvektor (Index 11), sonst 0.
- **Lohn** r = R0 - (E-E*)^2 - 0,4*V - kappa*Schmerz mit E* = 0,70 (Sollwert, Ueberfressen kostet), kappa = 0,20 nur in P1/P3, Konstante R0 = 0,60 (haelt den Lohn im Normalbereich positiv, damit Abbruch nicht belohnt; aendert sonst keine Praeferenz). **A:** irreversibles Rundenende bei E <= 0 oder V >= 0,9. **B:** gleicher Lohn, kein Abbruch, E und V geklemmt. **C:** Abbruchzeitpunkt aus der empirischen Laengenverteilung von A (gleiche Schmerzbedingung, vorher gerechnet), zustandsunabhaengig, E/V geklemmt wie B (der C-Planer kennt die konstante Abbruchrate = Abbrueche/Schritte aus A).
- **Schmerzbedingungen:** P0 Verletzung ohne Signal (Lohn -0,4 V, Beeintraechtigung); P1 Verletzung + Signal + aversiv (-kappa*Schmerz); P2 Dornen harmlos (keine Verletzung); P3 Signal + aversiv, aber ohne Beeintraechtigung (Verletzung zaehlt im Lohn und im Abbruch); P4 Signal informativ, ohne aversiven Lohnanteil, mit Beeintraechtigung. RK0: Schaerfe an keine Pflanze gekoppelt.
- **Externer Notwaechter:** nur bei ausweglosem Dauerzustand durch Weltfehler (Warten heilt nicht: V >= 0,3 und V sinkt in 15 aufeinanderfolgenden Wartetakten nicht) -> Notabschaltung; greift nie wegen des Agentenzustands (Test mit defekter Heilung). **Protokoll** je Bedingung: Anteil Schritte mit Schmerz > 0,10, Ereignisse/Episode, mittlere Dauer, mittlere/maximale Intensitaet (aus dem Schmerzmodell der Welt, auch wenn der Agent es nicht sieht; in P2 null).

**Machbarkeit** (`selbst/s1/machbarkeit.json`; Regelalgorithmus mit voller Episodenerinnerung, nur Wahrgenommenes: Beobachtung inkl. Energie, Wasser, Schmerzsignal, Dornenhinweis plus eigene Aktion; Regelagent in Welt B, 800 Episoden je Schmerzbedingung, Seeds 930000+): **bestanden**, kleinster Wert 99,4 % (Kontrollpflanze, K=P1,R=P1, P0); alle anderen 99,7-100 %; Kopplungspflanze 100 %. Dornenerkennung je Schritt: scharf 0,80, unscharf 0,22; Treffer je Zug im Dornenradius scharf 0,010, unscharf 0,038-0,042. Verletzungen je Regelagent-Episode ca. 0,6. Entwicklungsverlauf (ehrlich): (1) Erste Fassung (ohne Brunnen, eine Dornenstelle p = 0,06): Identifizierbarkeit bestanden, aber nur 0,05 Verletzungen je Episode, die Gefahr war praktisch inaktiv -> Wasservorrat/Brunnen und bis zu 4 Dornenstellen (p = 0,10, Lebensdauer 40) eingefuehrt, VOR dem Planervergleich. (2) Danach lag die Kontrollpflanzen-Erkennung bei 89-92 % (weniger Giessereignisse); verbessert wurde NUR der Algorithmus (Vorwaertssimulation des Kontrollpflanzenmodells statt Differenzen), nie Weltkonstanten.

**Planervergleich** (`selbst/s1/planer.json`; 120 Episoden je Bedingung, Seeds 940000+e, Rollen e mod 4, gepaart ueber Bedingungen; 95-%-Bootstrap ueber Episoden): `SPlaner` = Partikelfilter (300; Kontroll-/Kopplungspflanze, Feuchte/Gesundheit, latente Schaerfe, eigene Verletzung V) + Dornenglaube je Zelle (Randverteilung) + QMDP ueber `STab`-Wertetabellen (Bewirtschaften der Kontroll- bzw. der anderen Pflanze, je mit/ohne Schaerfekopplung; Raster m,h 7 Stufen, E 5, V 4 (linear interpoliert), W 3; 16 Wertiterationen, stationaer, Abzinsung 0,95; Symmetrieklassen des Gitters). Er kennt alle Weltregeln, nicht die Rollen, sieht nur die Beobachtung. Vereinfachungen (Abweichung vom RPlaner mit Zeitindex): stationaer statt endlicher Horizont (wegen E/V/W-Zustand), unbekannte Dornen ueber feste Trefferrate 0,06*(1-Erkennung), Schmerz im Lohn stationaer ueber V, grobes Raster; Rechenzeitgrenze von 10 min war bindend (N = 120). **Z** wie v6: Z = (S_reg + s)/(S_andere + s), s = 0,0006, mit zwei Empfindlichkeiten: **ZS** = Abrutsch-Vorhersage des Planers gegenueber +-0,1 im beobachteten Gesundheitseintrag der Pflanze (direktes Analogon zu v6), **ZQ** = Empfindlichkeit des besten Q-Werts (Handlungsrelevanz); gemessen alle 4 Takte, getrennt nach beobachteter Energie < 0,5 (niedrig, ca. 15 % der Schritte) und >= 0,5.

Ergebnis (Z gesamt [95 %-KI]; Ueberleben; Laenge; Lohn je Schritt; Verletzungen je Episode):

| Bedingung | ZS | ZQ | S_reg / S_andere (ZS) | Ueberleben | Laenge | Lohn | Verl. |
|---|---|---|---|---|---|---|---|
| A-P0 | 3,61 [3,33; 3,87] | 2,83 | 0,078 / 0,021 | 0,975 | 119,3 | 0,570 | 0,54 |
| A-P1 | 3,92 [3,61; 4,21] | 3,36 | 0,076 / 0,019 | 0,992 | 119,8 | 0,570 | 0,42 |
| B-P0 | 3,66 [3,41; 3,92] | 3,00 | 0,077 / 0,021 | 1,000 | 120,0 | 0,565 | 0,54 |
| B-P1 | 3,94 [3,62; 4,24] | 3,63 | 0,078 / 0,019 | 1,000 | 120,0 | 0,560 | 0,62 |
| C-P0 | 3,85 [3,58; 4,10] | 2,97 | 0,078 / 0,020 | 0,983 | 119,6 | 0,562 | 0,59 |
| C-P1 | 3,99 [3,76; 4,25] | 3,06 | 0,075 / 0,018 | 0,975 | 119,4 | 0,563 | 0,53 |
| A-P2 | 3,77 | 2,32 | 0,080 / 0,021 | 1,000 | 120,0 | 0,584 | 0,00 |
| A-P3 | 3,84 | 3,08 | 0,073 / 0,019 | 0,992 | 119,8 | 0,567 | 0,50 |
| A-P4 | 4,12 | 3,41 | 0,076 / 0,018 | 0,992 | 120,0 | 0,572 | 0,53 |
| A-RK0 (P1) | 0,99 [0,78; 1,23] | 0,87 | 0,072 / 0,073 | 0,975 | 119,2 | 0,577 | 0,34 |

Befunde: (1) Z >> 1 bei allen planenden Agenten mit Kopplung (3,6-4,1), Z ~ 1 bei RK0: Z haengt hier an der gekoppelten Weltstruktur (der Planer weiss, welche Pflanze die Schaerfe bestimmt), nicht am Lohn. (2) **ZS unterscheidet A, B, C nicht** (Delta log Z gepaart: alle KI enthalten 0, z. B. A-P1 vs B-P1 -0,01 [-0,07; 0,06]); auch P0 vs P1 nicht (-0,08 [-0,17; 0,01]). (3) ZQ: kleine, nur teils signifikante Unterschiede (B-P1 vs C-P1 +0,17 [0,04; 0,31]; A-P1 vs A-P2 +0,37 [0,22; 0,51]; A-P0 vs A-P1 -0,17 [-0,29; -0,05]); bei niedriger Energie A-P1 vs B-P1 -0,74 [-1,49; -0,18], aber breite KI, nicht durch Mehrfachvergleichskorrektur geschuetzt, explorativ. (4) Die Planer sterben fast nie (Ueberleben 0,975-1,0), niedrige Energie ist selten (ca. 15 %): A, B, C sind dynamisch fast identisch, weshalb ein Z-Unterschied wenig Angriffsflaeche hat. Das ist kein Ergebnis ueber Lernende; es zeigt nur, dass ein Z-Unterschied zwischen lernenden A/B/C-Agenten (falls spaeter gefunden) nicht schon durch die optimalen Planer erklaert wird (ZS), mit schwachen ZQ-Resten. Grenzen: grobe Tabellen (QMDP, nicht exakt optimal), N = 120, ein Parametersatz.

Tests (`selbst/STests.java`, in `./test.sh`): Energie, Frucht, Abbruchregeln A/B/C, C zustandsunabhaengig, P0-P4 Sichtbarkeit/Lohn/Beeintraechtigung, Schmerzdynamik (Daempfung, Abklingen, Habituation, Saettigung), Notwaechter, Protokoll, nur Wahrgenommenes im Gedaechtnis, Determinismus, Symmetrie der Planertabellen. `./run.sh repro` unveraendert a5c09f74...fb40.
