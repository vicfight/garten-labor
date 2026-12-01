# GENESIS-1: Entsteht schnelles Lernen und Schmerz durch Selektion? – Design

Stand 01.12.2026. Neue Stufe nach dem Ende von S1 (Versuch 4 abgebrochen). Ralf ist Projektleiter, die Entscheidung fiel für Weg C („evolutionärer Baukasten“). Brainstorming mit ChatGPT (härtester Kritiker) und Gemini; beide haben unabhängig C gewählt. Die Stufe hat höchstens 10 Versuche. Kriterien werden vor jeder Messung eingefroren.

## Warum
Die S1-Agenten lernten nur in einer Trainingsphase und waren danach eingefroren. Ihnen fehlten Instinkt, Lernen im eigenen Leben und Lernen aus Einzelerlebnissen. Die neue Frage: Behält die Selektion Mechanismen wie schnelles Lernen und Schmerz, weil sie das Überleben verbessern, und zwar nur in Welten, in denen sie nützen? Hintergrund: Hinton & Nowlan 1987, Soltoggio u. a. 2008, Ginsburg & Jablonka 2019.

## Ziele / Nicht-Ziele / Anti-Ziele
- **Ziel:** ein kausaler, belegbarer Befund darüber, unter welchen Weltbedingungen die Selektion schnelles Lernen und Schmerzkopplung behält und unter welchen nicht.
- **Nicht-Ziel:** Bewusstsein, Erleben oder freie Entstehung neuer Mechanismen. Wir prüfen nur den funktionalen Nutzen angebotener Bausteine (Einwand von ChatGPT).
- **Anti-Ziel:** Fitness wird direkt an Gedächtnis oder Schmerz gekoppelt; Preise werden willkürlich gesetzt, um ein Ergebnis zu erzwingen; Selektion auf maximale aversive Zustände.

## Welt (7×7, eigene Klasse, neu)
- Energie sinkt je Takt. Nahrung: Früchte erscheinen zufällig, Fressen hebt die Energie.
- Zwei sichtbar unterscheidbare Pflanzenarten X und Y, je 3 Exemplare an festen Positionen pro Leben.
  - Die eine **brennt**: Berührung gibt Verletzung +0,3 und ein Schmerzereignis.
  - Die andere **heilt**: Berührung senkt die Verletzung um 0,3.
- Tod bei Energie ≤ 0 oder Verletzung ≥ 0,9. Lebensdauer höchstens 300 Takte.
- Verletzung beeinträchtigt: Schritte rutschen mit Wahrscheinlichkeit 0,5·Verletzung ab.
- **Welten** (je eigene Evolutionsläufe):
  - **W1 beständig:** X brennt immer, Y heilt immer, in allen Leben.
  - **W2 veränderlich:** Zu Beginn jedes Lebens wird ausgelost, welche Art brennt; innerhalb des Lebens bleibt es fest. Erwartung: Nur Lernen im Leben hilft.
  - **W3 unberechenbar:** Die Zuordnung wechselt innerhalb des Lebens alle 20 Takte zufällig. Hier gibt es nichts Lernbares.
  - **W0 Paradies:** X und Y sind wirkungslos. Dient als Kontrolle.

## Agent („Gehirn“)
- Beobachtung: eigene Energie, Verletzung, Schmerzsignal, lokale 3×3-Sicht mit Objekttyp je Feld (Frucht, X, Y, leer, Wand), Richtung zur nächsten Frucht.
- **Instinkt / Basisnetz:** kleines Netz (Eingang → 32 → 5 Aktionen: 4 Richtungen + Warten). Die Gewichte sind Teil des Genoms und werden vererbt, nicht im Leben trainiert. Das ist die langsame, evolutionäre Schicht.
- **Schnelles Gedächtnis (im Leben, nicht vererbt):** assoziative Spur M über die Objektmerkmale der Sicht (z. B. Vektor je Objekttyp). Aktualisierung nach einem Schmerz- oder Linderungsereignis:
  - M[typ] += g_lr · Signal
  - M zerfällt je Takt mit g_decay.
  - M geht als Zusatzeingang ins Basisnetz bzw. moduliert die Bewertung der Nachbarfelder.
  - Die genaue Form legt der Builder fest und dokumentiert sie; sie muss einfach sein (Soltoggio/Miconi-Stil).
- **Schmerz:** Schmerzsignal = g_pain · Schadensereignis, das in Beobachtung und Gedächtnisaktualisierung einfließt. Linderung erzeugt ein Signal mit entgegengesetztem Vorzeichen.
- **Reflex (Instinkt):** Mit Wahrscheinlichkeit g_reflex macht der Agent nach einem Schmerzereignis einen Schritt zurück auf das vorige Feld.
- Gene (evolvierbar): g_lr ∈ [0,1], g_decay ∈ [0,1], g_pain ∈ [0,1], g_reflex ∈ [0,1] sowie die Basisnetz-Gewichte. Start: alle vier Gene nahe 0 (gleichverteilt in [0; 0,1]), Gewichte klein und zufällig.
- **Kosten:** Energieabzug je Takt c·(g_lr + g_pain). c wird vorab festgelegt und in zwei Stufen geprüft (niedrig, hoch) als Sensitivitätsanalyse. Begründung: Plastizität und Nozizeption haben in der Biologie Stoffwechselkosten. Ohne Kosten droht Drift.

## Evolution
- Population 64, Generationen 150.
- Fitness = Lebensdauer in Takten, gemittelt über 2 Leben je Individuum. Nichts anderes fließt ein, schon gar nicht Gedächtnis- oder Schmerzwerte.
- Selektion per Turnier (k = 4). Mutation: Gene ±N(0; 0,05), geklemmt; Gewichte ±N(0; 0,02). Keine Rekombination in GENESIS-1.
- **Drift-Kontrolle:** gleiche Mutation, aber Eltern zufällig gewählt (ohne Selektion). Je Welt.
- **Unabhängige Einheit = Evolutionslauf.** 24 Läufe je (Welt × Selektion/Drift × Kostenstufe), Seeds vorab festgelegt.

## Hauptprüfungen (vor dem Lauf eingefroren)
- **H1:** In W2 liegt das finale Populations-Median-g_lr (Mittel der letzten 10 Generationen) höher als in W2-Drift und höher als in W3. Test: Permutationstest über Läufe (einseitig).
- **H2:** In W2 liegt das finale g_pain höher als in W3 und höher als in Drift.
- **H3 (Knockout, kausal):** Evolvierte W2-Agenten der Endgeneration verlieren in W2 deutlich an Lebensdauer, wenn g_lr = 0 gesetzt wird. In W1 ist der Verlust geringer (dort reicht der Instinkt).
- Holm über H1–H3. Effektgrößen mit Bootstrap-KI.
- **Sekundär:**
  - g_reflex in W1 vs. W2
  - Gene in W0
  - gekoppelte Schmerzkontrolle (Schmerzsignal vom Zwilling statt vom eigenen Körper) als Knockout-Variante
  - Baldwin-Verlauf (wird Lernen in W1 durch Instinkt ersetzt?)
  - Kostenstufen

## Machbarkeit (vor der Evolution, eingefroren)
- **M1:** Ein von Hand gesetzter Agent mit schnellem Gedächtnis (g_lr hoch) überlebt in W2 im Median mindestens 20 % länger als derselbe Agent mit g_lr = 0. In W3 sind es höchstens 5 %. Damit ist gezeigt, dass die Welt Lernen nützlich macht und nur dort.
- **M2:** Die Drift-Kontrolle bewegt die Gene in 150 Generationen nicht systematisch (Median-Änderung unter 0,05).
- **M3:** Rechenzeit gemessen; ein Lauf darf höchstens 2 Minuten dauern.

## Technik
- Java 21, StrictMath, bitgenau reproduzierbar, Tests.
- Live-Ansicht: Gen-Verläufe über Generationen je Welt und ein kleines Garten-Kino eines Lebens.
- Eigenes Paket `src/genesis`, Befehl `./run.sh genesis …`.
- Die bestehenden Stufen bleiben bitgleich (repro-Hash).

## Deutungsgrenze
Die Selektion eines angebotenen Bausteins belegt seinen funktionalen Nutzen unter bestimmten Bedingungen, nicht seine spontane Entstehung und kein Erleben.

## Änderungen nach Kritik 01.12.
Der Kritiker hat GENESIS-1 mit Änderungen freigegeben. Sie gehen dem Text oben vor; die umgesetzte und eingefrorene Fassung steht in `selbst/genesis/genesis1-definition.json`.

1. **Fünf Welten:** W0 Paradies, W1 beständig, W2 bei Geburt ausgelost und lebenslang stabil, W3 wechselt alle 20 Takte (im Leben erlernbar), **W4 neu:** die Zuordnung wird bei jedem Kontakt neu ausgelost, ohne vorhersagbaren Zusammenhang. W4 ist die eigentliche Kontrolle "objektbezogene Erinnerung nützt nichts". Die Machbarkeitsschwelle "höchstens 5 %" (früher für die unlernbare Welt) gilt damit für W4.
2. **Schmerz von Information trennen:** zwei evolvierbare Wege für dasselbe Schadens- und Linderungsereignis. Informationsweg (g_info): schreibt ins Gedächtnis, ohne Reflex und Antrieb. Schmerzweg (g_pain): schreibt ebenfalls ins Gedächtnis und erzeugt Schmerzsignal, Reflex und aversiven Antrieb (mit g_reflex skaliert). Beide sind gleich informativ; keine Vorhersage, dass Schmerz gewinnt.
3. **Hypothesen neu:** H1 funktionale Lernleistung im Leben (Rückgang erneuter Stiche nach dem ersten Stich, Testlauf der Endpopulationen auf unabhängigen Testwelten; W2 und W3 größer als Drift und als W4). H2 Ereignisweg: gerichtet "g_info + g_pain in W2/W3 größer als in W4 und Drift", ungerichtet Schmerzweg gegen Informationsweg. H3 Knockout der Lernrate senkt die Lebensdauer in W2, in W1 weniger; danach Wiederherstellung. Sekundär: erneute Evolution ohne Gedächtnis (g_lr fest 0).
4. **Kosten symmetrisch und nutzungsbasiert**, drei Stufen (0, niedrig, hoch): je Gedächtnis-Update, je Reflex/Antrieb, für die Gedächtniserhaltung (Summe |M| je Takt), je Schmerzintensität. Kein Preis am bloßen Genwert.
5. **Fitness:** 4 Leben je Bewertung mit gemeinsamen Umwelt-Seeds je Generation; Lebensdauergrenze 600 plus Restenergie als Gleichstandsbrecher; Endpopulationen zusätzlich auf unabhängigen Testwelten.
6. **Statistik:** Einheit ist der Lauf (24 je Zelle). M2 wird zu "Drift ist Referenz": berichtet wird die Verteilung unter Drift, keine Bestehensschwelle. Holm über H1, H2a, H2b, H3.
7. **Ausdrücklich:** GENESIS-1 enthält kein langsames individuelles Lernen. Das ist eine bewusste Vereinfachung; es darf nicht behauptet werden, alle drei Zeitebenen seien untersucht.

Der externe Wächter bleibt (Notabschaltung bei Dauerzustand). Es gibt keine Selektion auf aversive Intensität.
