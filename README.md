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
- `web/`: `com.sun.net.httpserver`, nur GET (alles andere 405), liest nur Dateien (`runs/`, `labor/ergebnis.json`). Endpunkte: `/`, `/api/runs`, `/api/run/<id>/config`, `/api/run/<id>/steps?from=&to=`, `/api/labor`. Ansicht "Welt" mit Umschalter "Was der Agent sieht" / "Was wirklich ist". URL-Anker `#vk` und `#wahr` öffnen direkt die Ansicht Verfügbarkeit bzw. den Wahr-Modus.

## Stufe 2 – Messlabor (`labor/`)
- Fünf Verwendungen: Sofortreaktion, verzögerte Nutzung (Lag 6 Takte, Quelle weg), Umweg, Wette, Revision. Jede hat eine eigene Abfragesituation in der Welt und je Hinweistyp eine festgelegte "so-als-ob-wahrgenommen"-Handlung (Tabelle `RefBasis.T`; eine Festlegung des Labors, keine Weltregel).
- Referenzsysteme (handverdrahtet): `RefFenster`, `RefSpezialisten`, `RefSpeicher`, `RefZufall`. Messung nur über Welt, Verhalten und Zustandsvektor.
- Verfahren A: gleiche Lage/Vorgeschichte (Snapshot), zwei gleich starke Reize (0.9), nur anderer Rausch-Seed; ein getrennter Nearest-Centroid-Ausleser (auf eigenen Läufen trainiert) bestimmt, welcher Inhalt sich durchgesetzt hat.
- Verfahren B: Zwillingslauf (mit/ohne Hinweis, gleicher Rausch-Seed), Zustandsdifferenz in einen dritten Lauf ohne Hinweis verpflanzt (Dosis 0, .25, .5, .75, 1), Entfernen und Wiederherstellen, Kontrollen Zufallsrichtung (gleiche Norm) und Differenz eines anderen Hinweistyps, Natürlichkeitsprüfung (RMS-z-Abstand zur Verteilung natürlicher Zustände; Grenze in `labor/konfig.json`; verworfene Läufe werden gezählt).
- Breite = Zahl der Verwendungen mit Effekt über beiden Kontrollen (einseitiger Permutationstest, p < 0.01). VK = (B_Gewinner − B_Verlierer)/Summe, nur gültig bei B_Gewinner ≥ 3. Gewinner/Verlierer kommen vom Ausleser, nie von der Breite.
- Kriterien vorab in `labor/kriterien.json`, Schwellen nicht angepasst.

### Ergebnis Haltepunkt 1 (`./run.sh labor --seeds 10`)
| System | gültige Seeds | Breite G | Breite V | VK |
|---|---|---|---|---|
| RefFenster | 10/10 | 5.00 | 0.00 | 1.00 |
| RefSpezialisten | 0/10 | 1.60 | 1.20 | nicht definiert |
| RefSpeicher | 9/10 | 3.00 | 3.50 | -0.02 |
| RefZufall | 0/10 | 0.10 | 0.00 | nicht definiert |

**NICHT BESTANDEN**: Drei der vier Kriterien sind erfüllt. `RefZufall` ist zwar nicht inhaltsgetreu (Breite 0.1), erfüllt aber nicht die vorab festgelegte Nebenbedingung "reagiert stark" (Reaktionsstärke 0.07, Soll ≥ 0.30). Ursache: Der Ruhezustand des Zufallsnetzes ist selbst schon unruhig (die Standardhandlung wird auch ohne Hinweis oft verlassen), und die Auslesung erfolgt nach dem Zustandsupdate, sodass die verpflanzte Differenz durch die Rückkopplung gedämpft wird. Das ist eine Eigenschaft der Verdrahtung, kein Messfehler; sie wurde bewusst nicht nachgebessert.

## Aussagegrenzen (was das NICHT zeigt)
- Alles ist "Stufe A – gemessen": Verhaltens- und Zustandsstatistik handverdrahteter Systeme. Es folgt nichts über Erleben, Bewusstsein oder Verständnis.
- Das Messlabor zeigt nur, dass das Verfahren diese vier Bauformen in dieser Welt unterscheidet (oder nicht). Es ist keine Eichung für gelernte Netze.
- Die Zuordnung Hinweistyp zu Handlung je Verwendung ist festgelegt, nicht aus den Weltregeln der Stufe 1 abgeleitet.
- Gewinner/Verlierer sind relativ zu einem Ausleser; ein anderer Ausleser kann anders einteilen.

## Bekannte Schwächen
- Zufallsrichtung-Kontrolle bei `RefFenster` wird fast immer von der Natürlichkeitsprüfung verworfen (1993 von 2000); die Breite dort stützt sich praktisch nur auf die Kontrolle "anderer Hinweistyp".
- Verlierer-/Gewinnerrate bei `RefSpeicher` ist ca. 0.5, weil beide Inhalte gleichzeitig um dieselbe Handlung konkurrieren; Breite schwankt (Seed-Streuung VK 0.19).
- Natürlichkeitsabstand ist diagonal (keine Kovarianz); Grenze 4.0 wurde vor der Messung gesetzt, nicht begründet kalibriert.
- Revision ist als Abfragesituation operationalisiert (zwei Takte Vorlauf), nicht als echte mehrstufige Handlungsfolge; Agent steht im Labor fest (`festePosition`).
- Die Weltregeln der Hinweise sind simpel (Regel gilt umgekehrt/verboten); Lampen werden in der Pflanzen-Belohnung verbucht.
- Der Regelagent ignoriert Hinweise (viele Verstöße sind gewollt sichtbar).
