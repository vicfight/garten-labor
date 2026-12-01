package genesis;

import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Eingefrorene Definition GENESIS-1: selbst/genesis/genesis1-definition.json, erzeugt aus dem Code. Die SHA-256-Konstante gilt fuer den exakten Dateiinhalt
 * (UTF-8, ohne Zeilenende). Lauf, Machbarkeit und Auswertung pruefen Datei und Konstante und brechen bei Abweichung ab.
 */
public final class GDef {
    private GDef() {}

    public static final String REL = "selbst/genesis/genesis1-definition.json";
    public static final String SHA = "c2d74141ea801ac369ca6dcb6abb9d0834a651d5735013ce4c0a34465f0bc67d";
    public static final String GRENZE = "Deutungsgrenze: Die Selektion eines angebotenen Bausteins belegt seinen funktionalen Nutzen unter bestimmten Bedingungen, nicht seine spontane Entstehung und kein Erleben. Es gibt keine Aussage ueber Bewusstsein oder Empfinden.";
    public static final String KEIN_LANGSAMES_LERNEN = "GENESIS-1 enthaelt KEIN langsames individuelles Lernen. Es gibt nur die langsame evolutionaere Ebene (Genom, Basisnetz) und das schnelle Lernen im Leben (Gedaechtnis M). Das ist eine bewusste Vereinfachung; es darf nicht behauptet werden, alle drei Zeitebenen (Evolution, langsames Lernen, schnelles Lernen) seien untersucht.";

    static Map<String, Object> om(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    static Map<String, Object> definition() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lauf");
        m.put("name", "GENESIS-1: Entsteht schnelles Lernen und Schmerz durch Selektion? (Stufe 1, Fassung nach Kritik vom 01.12.2026)");
        m.put("deutungsgrenze", GRENZE);
        m.put("keinLangsamesLernen", KEIN_LANGSAMES_LERNEN);
        m.put("antiZiele", List.of("Fitness wird nie direkt an Gedaechtnis, Schmerz oder Information gekoppelt (nur Lebensdauer plus Restenergie als Gleichstandsbrecher)", "keine Selektion auf aversive Intensitaet", "keine nachtraegliche Aenderung von Preisen, Schwellen oder Weltparametern"));
        m.put("waechter", om("regel", "Notabschaltung eines Lebens, wenn die Verletzung " + GK.WAECHTER_TAKTE + " Takte lang ununterbrochen >= " + GK.WAECHTER_V + " ist (Dauerzustand); das Leben endet wie ein Tod, die Zahl der Abschaltungen wird je Test protokolliert; nichts wird aus der Auswertung entfernt"));
        m.put("welt", om(
            "raster", GK.N + "x" + GK.N, "start", "Mitte (3,3)", "lebensdauergrenze", GK.TMAX,
            "energie", om("start", GK.E0, "maximum", GK.EMAX, "verbrauchJeTakt", GK.DE, "fruchtGewinn", GK.FG, "tod", "Energie <= 0"),
            "fruechte", om("rate", "je Takt mit Wahrscheinlichkeit " + GK.P_FRUCHT + " ein Versuch; Anteil auf einer Pflanze " + GK.Q_PFLANZE + " (sonst frei auf einem leeren Feld ohne Agent)", "obergrenzen", "frei " + GK.MAX_FREI + ", auf Pflanzen " + GK.MAX_PFLANZE + " gleichzeitig", "start", GK.START_FREI + " frei, " + GK.START_PFLANZE + " auf einer Pflanze", "verderben", "nach " + GK.FRUCHT_DAUER + " Takten", "fressen", "Betreten des Feldes (auch wenn dort eine Pflanze steht: dann zugleich Pflanzenkontakt)"),
            "pflanzen", om("anzahl", "je 3 X und 3 Y auf zufaelligen Feldern ausser dem Start, fest innerhalb eines Lebens, neu je Leben", "kontakt", "Betreten des Feldes", "brennt", "Verletzung +" + GK.SCHADEN + " (Schmerzereignis)", "heilt", "Verletzung -" + GK.HEILUNG + " (nicht unter 0; Linderungsereignis nur bei tatsaechlicher Senkung)", "tod", "Verletzung >= " + GK.VTOT),
            "ausrutschen", "Bewegung scheitert mit Wahrscheinlichkeit " + GK.RUTSCH + " x Verletzung (Agent bleibt stehen); Waende blockieren",
            "welten", om("W0", "Paradies: X und Y wirkungslos (Kontrolle)", "W1", "beständig: X brennt immer, Y heilt immer", "W2", "bei Geburt ausgelost, welche Art brennt; im Leben stabil", "W3", "Zuordnung wechselt alle " + GK.WECHSEL + " Takte zufaellig neu (im Leben erlernbar)", "W4", "Zuordnung wird bei JEDEM Pflanzenkontakt neu ausgelost, ohne vorhersagbaren Zusammenhang; eigentliche Kontrolle fuer objektbezogene Erinnerung"),
            "zufallsstroeme", "je Leben drei getrennte Stroeme (Layout/Regime, Fruechte, Ausrutschen) und ein Agentenstrom, abgeleitet aus dem Lebensseed (SplitMix64); StrictMath"));
        m.put("agent", om(
            "beobachtung", "Energie, Verletzung, Schmerzsignal des letzten Takts, 3x3-Sicht (je Feld Art leer/X/Y/Wand als One-hot plus ein Fruchtbit), Richtung zur naechsten Frucht (4 Bits); " + GK.NIN + " Eingaenge",
            "basisnetz", "Eingang -> " + GK.NH + " (tanh, StrictMath) -> 5 Ausgaenge (4 Richtungen, Warten); Gewichte sind Teil des Genoms, werden vererbt und im Leben nicht trainiert (Instinkt)",
            "aktionswahl", "Softmax ueber die Ausgaben (Temperatur 1), Ziehung aus dem Agentenstrom; vorgemerkter Reflex hat Vorrang",
            "schnellesGedaechtnis", om(
                "form", "M ist ein Vektor ueber die Objektarten (leer, Frucht, X, Y, Wand); nur X und Y werden beschrieben. Positives M bedeutet 'schlecht'.",
                "wirkung", "Auf die Ausgabe jeder Bewegungsrichtung wird der Term -M[Art des Nachbarfeldes in dieser Richtung] addiert: Gebranntes wird nach Schmerz gemieden, Heilendes nach Linderung aufgesucht. Eine Frucht auf einer Pflanze aendert die sichtbare Art nicht.",
                "update", "nur bei Ereignissen (Kontakt mit X oder Y mit tatsaechlicher Verletzungsaenderung): M[Art] += ALPHA * g_lr * (g_info * e_eigen + g_pain * e_schmerz), e = dV / " + GK.SCHADEN + " (+1 Schaden, negativ Linderung), ALPHA = " + GK.ALPHA,
                "zerfall", "je Takt M *= (1 - g_decay)", "vererbung", "M wird nicht vererbt; jedes Leben beginnt mit M = 0"),
            "ereigniswege", om(
                "information", "neutraler Weg mit Gen g_info: schreibt dasselbe Schadens-/Linderungsereignis mit dieser Staerke ins Gedaechtnis; kein Reflex, kein Antrieb, kein Eingangssignal",
                "schmerz", "Schmerzweg mit Gen g_pain: schreibt ebenfalls ins Gedaechtnis UND erzeugt Schmerzsignal (Eingang = g_pain * e), Reflex und aversiven Antrieb (beides mit g_reflex skaliert)",
                "gleicheInformation", "beide Wege schreiben mit gleicher Formel und sind gleich informativ; die Selektion entscheidet, welcher genutzt wird; es gibt keine Vorhersage, dass Schmerz gewinnt",
                "reflex", "nach einem Schadensereignis (nur bei g_pain > 0) mit Wahrscheinlichkeit g_reflex im naechsten Takt Schritt zurueck auf das vorige Feld (Ziehung aus dem Agentenstrom)",
                "antrieb", "nach einem Schadensereignis fuer " + GK.ANTRIEB_TAKTE + " Takte Zusatzterm +" + GK.ANTRIEB + " * g_reflex * g_pain auf der Rueckrichtung (kurzfristig erhoehte Praeferenz, sich vom Ereignisort wegzubewegen)"),
            "gene", om("g_lr", "Lernrate des schnellen Gedaechtnisses [0,1]", "g_decay", "Zerfall [0,1]", "g_pain", "Schmerzweg [0,1]", "g_info", "Informationsweg [0,1]", "g_reflex", "Reflex/Antrieb [0,1]", "start", "gleichverteilt in [0; " + GK.START_G_MAX + "], Gewichte N(0; " + GK.W_START_SD + ")")));
        m.put("kosten", om(
            "prinzip", "symmetrisch und nutzungsbasiert, nicht am blossen Genwert; Energieabzug zusaetzlich zum Grundverbrauch; drei Stufen",
            "stufen", om("null", GK.KOSTEN[0], "niedrig", GK.KOSTEN[1], "hoch", GK.KOSTEN[2]),
            "posten", om("gedaechtnisUpdate", GK.K_UPD + " * c * (|g_lr*g_info*e_eigen| + |g_lr*g_pain*e_schmerz|) je Update", "reflexOderAntrieb", GK.K_REFLEX + " * c je ausgefuehrtem Reflexschritt und " + GK.K_REFLEX + " * c * g_reflex * g_pain je gestartetem Antrieb", "gedaechtnisErhaltung", GK.K_MAINT + " * c * Summe|M| / ALPHA je Takt", "schmerzIntensitaet", GK.K_PAIN + " * c * g_pain * e_schmerz je Schadensereignis"),
            "primaer", "niedrig (Hauptpruefungen); null und hoch als Sensitivitaet (nur beschreibend)", "knockouts", "bei Knockouts entfallen die Nutzungskosten der abgeschalteten Funktion von selbst (nichts wird kuenstlich weiterbezahlt)"));
        m.put("evolution", om(
            "population", GK.POP, "generationen", GK.GENS, "selektion", "Turnier k = " + GK.TURNIER + " (Ziehung mit Zuruecklegen, bester gewinnt, bei Gleichstand der erste); keine Elite, keine Rekombination",
            "mutation", "Gene +N(0; " + GK.SIG_GEN + ") geklemmt auf [0,1]; Gewichte +N(0; " + GK.SIG_W + ")",
            "drift", "gleiche Mutation, Eltern gleichverteilt zufaellig OHNE Blick auf die Fitness (ein Zug je Kind); die Genverlaeufe sind daher von Welt und Kosten unabhaengig",
            "ohneGedaechtnis", "Vergleichslauf mit Selektion, g_lr fest 0 (Start und nach jeder Mutation), W1-W4, nur Kostenstufe niedrig",
            "fitness", "Mittel ueber " + GK.LEBEN_FIT + " Leben je Individuum von (Lebensdauer in Takten + Restenergie bei Lebensende); Restenergie (0..1) dient nur als Gleichstandsbrecher unterhalb der Grenze von " + GK.TMAX + " Takten; die " + GK.LEBEN_FIT + " Umweltseeds einer Generation sind fuer alle Individuen gleich; nichts ausser Lebensdauer und Restenergie fliesst ein",
            "deckeneffekt", "Lebensdauergrenze " + GK.TMAX + " (hoch) plus Restenergie als Gleichstandsbrecher; in W0 erreichen gute Agenten die Grenze (Paradies), dort bleibt nur die Restenergie als Unterschied; in W1-W4 liegen die Lebensdauern deutlich unter der Grenze",
            "einheit", "Evolutionslauf; " + GK.LAEUFE + " Laeufe je Zelle; Seeds vorab: " + GK.SEED_BASIS + " + ((Welt*3 + Modus)*3 + Kosten)*1000 + Lauf",
            "zellen", "5 Welten x {Selektion, Drift} x 3 Kostenstufen x " + GK.LAEUFE + " Laeufe = " + (5 * 2 * 3 * GK.LAEUFE) + " plus ohne Gedaechtnis (W1-W4, niedrig) " + (4 * GK.LAEUFE) + " = " + (5 * 2 * 3 * GK.LAEUFE + 4 * GK.LAEUFE) + " Laeufe"));
        m.put("testwelten", om("zweck", "Endpopulationen (Generation " + GK.GENS + ") werden auf unabhaengigen Testwelten bewertet: " + GK.LEBEN_TEST + " Leben je Individuum, Testseeds getrennt von den Trainingsseeds und fuer alle Individuen und Bedingungen gleich (gepaart)",
            "bedingungen", List.of("intakt", "gLr0 (Gedaechtnis aus: Lernrate 0)", "gInfo0", "gPain0", "gekoppelt (Schmerzweg bezieht Ereignisse vom Zwilling: gleiches Genom, gleiche Weltregel und gleiches Layout, eigene Fruechte und eigener Agentenstrom, im Gleichtakt; Informationsweg bleibt eigen)", "wiederhergestellt (g_lr = 0 bis Takt " + GK.RESTORE_TAKT + ", danach urspruenglicher Wert)"),
            "lernleistung", "Rueckgang der Stichrate: h_vor = Zahl der Leben mit erstem Stich / Summe der Takte bis zum ersten Stich (Leben ohne Stich zaehlen voll); h_nach = erneute Stiche nach dem ersten / Summe der Takte nach dem ersten Stich; Rueckgang = 1 - h_nach / h_vor; aggregiert ueber alle Individuen und Testleben eines Laufs; ein Stich = Kontakt mit der brennenden Art"));
        m.put("kalibrierung", om(
            "grundsatz", "Weltparameter wurden nur so weit angepasst, dass M1 nicht trivial scheitert; die Machbarkeitsschwellen blieben unveraendert. Alle Schritte (mit dem Handagenten, 400 Leben, Kosten niedrig) sind hier offen gelegt.",
            "schritte", List.of(
                "1. Start: Fruchtrate 0,06, keine Fruechte-Verderbnis, Kosten niedrig 0,02: der lernende Handagent starb an Hunger, weil Fruechte auf gemiedenen Pflanzen die Plaetze blockierten (kein Vorteil).",
                "2. Fruechte verderben nach 60 Takten (gibt Plaetze frei).",
                "3. Fruchtrate 0,06 -> 0,10 (Energie war der Engpass, nicht die Verletzung).",
                "4. Kosten 0,02/0,1 -> 0,01/0,05 (die Nutzungskosten betrugen etwa 17 % des Energiebedarfs eines lernenden Lebens).",
                "5. Sicht: eine Frucht auf einer Pflanze verdeckte die Pflanzenart (Fehler im Entwurf der Beobachtung); behoben durch getrennte Fruchtbits.",
                "6. Waechter von V >= 0,6 auf V >= 0,75: bei 0,6 beendete er 317 von 400 lernenden W4-Leben und verfaelschte damit den Vergleich (er soll Sicherung sein, kein Weltmechanismus).",
                "7. Handagent: Basisinstinkt ohne artspezifisches Wissen, aber vorsichtig gegenueber Pflanzen allgemein (-3,9 statt -1,4). Mit dem schwaecheren Instinkt gewann das Lernen auch in W4 (+41 %), weil allgemeine Vorsicht dort nuetzt (geheilt wird nicht unter 0, Kontakt ist im Mittel schaedlich); das war ein Artefakt des schwachen Basisagenten."),
            "m1Handagent", "g_lr " + GMachbar.LR_HOCH + ", g_pain " + GMachbar.PAIN_H + ", g_info " + GMachbar.INFO_H + ", g_decay 0, g_reflex 0; Basisnetz: Frucht-Richtung +4 und allgemeine Pflanzenvorsicht"));
        m.put("machbarkeit", om(
            "M1", om("aussage", "Ein von Hand gesetzter Agent mit schnellem Gedaechtnis (g_lr hoch) lebt in W2 im Median mindestens 20 % laenger als derselbe Agent mit g_lr = 0; in der Welt, in der nichts Lernbares existiert, hoechstens 5 %.", "welten", "W2 >= +20 %; W4 <= +5 % (W4 ist nach der Kritik die Welt ohne Lernbares; die frueheren Schwellen fuer 'W3' gelten damit fuer W4, W3 ist im Leben erlernbar und wird nur beschrieben)", "mass", "Median von Lebensdauer + Restenergie ueber " + GMachbar.M1_LEBEN + " gepaarte Leben, Kosten niedrig", "schwellen", om("W2Min", GMachbar.M1_W2_MIN, "W4Max", GMachbar.M1_W4_MAX)),
            "M2", om("aussage", "Drift ist Referenz: berichtet wird die Verteilung der Genveraenderung unter Drift (" + GMachbar.M2_LAEUFE + " Laeufe, W2, Kosten niedrig); KEINE Bestehensschwelle; entscheidend ist der Unterschied Selektion gegen Drift"),
            "M3", om("aussage", "Rechenzeit gemessen; ein Lauf darf hoechstens " + GMachbar.M3_MAX_SEK + " Sekunden dauern", "grenzeSekunden", GMachbar.M3_MAX_SEK),
            "keinTuning", "Fehlschlag wird berichtet; Schwellen werden nicht nachtraeglich geaendert"));
        m.put("hauptpruefungen", om(
            "primaerKosten", "niedrig", "einheit", "Evolutionslauf (" + GK.LAEUFE + " je Zelle)", "finaleGene", "Mittel der letzten " + GK.LETZTE + " Generationen des Populations-Medians je Gen",
            "test", "einseitiger Zwei-Gruppen-Permutationstest ueber Laeufe (Mittelwertdifferenz, " + GStat.PERM_N + " Zufallspermutationen, Seed " + GStat.PERM_SEED + ", p = (1+#)/(1+B)); Bootstrap-95-%-KI der Differenz (" + GStat.BOOT_N + " Ziehungen, Seed " + GStat.BOOT_SEED + "); Holm ueber H1, H2a, H2b, H3",
            "H1", "Funktionale Lernleistung im Leben (Rueckgang der Stichrate nach dem ersten Stich, Testwelten): W2 und W3 jeweils groesser als die zugehoerige Drift UND groesser als W4. Zusammengesetzte Hypothese: p = Maximum der vier Teiltests.",
            "H2a", "Ereignisweg insgesamt (g_info + g_pain, final): W2 und W3 jeweils groesser als Drift UND groesser als W4 (gerichtet, p = Maximum der vier).",
            "H2b", "Schmerzweg gegen Informationsweg (g_pain - g_info je Lauf) in W2 und W3: UNGERICHTET (Vorzeichen-Permutation, zweiseitig, Bonferroni ueber beide Welten). Es gibt keine Vorhersage, dass Schmerz gewinnt. Funktionale Anteile beschreibend ueber die Knockouts gInfo0 und gPain0.",
            "H3", "Knockout des Gedaechtnisses (g_lr = 0) senkt die Test-Lebensdauer der W2-Endpopulation (Verlust > 0, Vorzeichen-Permutation einseitig) UND der Verlust ist in W2 groesser als in W1 (Permutationstest einseitig); p = Maximum. Wiederherstellung (g_lr ab Takt " + GK.RESTORE_TAKT + " zurueck): Anteil des zurueckkehrenden Vorteils beschreibend.",
            "sekundaer", List.of("Evolution ohne Gedaechtnis (g_lr fest 0) gegen Evolution mit Gedaechtnis", "g_reflex W1 gegen W2", "Gene in W0", "gekoppelter Schmerz vom Zwilling", "Baldwin-Verlauf (W1: ersetzt Instinkt das Lernen?)", "Kostenstufen null und hoch", "Drift-Referenz"),
            "sekundaerMethode", "nur beschreibend: Mittelwerte, Bootstrap-KI, keine Tests"));
        m.put("entscheidungen", List.of(
            "Gedaechtnisform: Vektor ueber Objektarten, additiver Term -M[Art des Nachbarfeldes] auf die Bewegungsausgaben (Vorschlag des Auftraggebers).",
            "Fruchtort: die Haelfte der Fruechte waechst auf Pflanzen, damit Pflanzenkontakt fuer das Ueberleben noetig ist (sonst waere Meiden beider Arten immer optimal).",
            "Der Wegfall der Sichtbarkeit von Fruechten auf Pflanzen wurde durch getrennte Fruchtbits behoben (siehe Kalibrierung).",
            "Antrieb statt Dauerzustand: der aversive Antrieb ist auf " + GK.ANTRIEB_TAKTE + " Takte begrenzt.",
            "M1: die frueher fuer die unlernbare Welt (damals W3) vorgesehene Schwelle <= 5 % gilt nach der Kritik fuer W4.",
            "Kosten bei Knockout: entfallen mit der abgeschalteten Funktion (konservativ gegenueber dem Nutzen der Funktion).",
            "Drift-Laeufe laufen in jeder Kostenstufe und Welt mit eigenen Seeds; ihre Genverlaeufe sind in Wahrheit unabhaengig von beidem (Test), die Lebensdauern nicht."));
        return m;
    }

    static String json() { return Json.schreibe(definition()); }

    public static int schreibe(Path basis) throws Exception {
        Path f = basis.resolve(REL); Files.createDirectories(f.getParent()); String j = json(); Files.writeString(f, j, StandardCharsets.UTF_8);
        System.out.println(REL + " geschrieben, SHA-256 " + Json.sha256(j));
        if (!Json.sha256(j).equals(SHA)) System.out.println("HINWEIS: GDef.SHA im Code ist " + SHA + " und muss auf den ausgegebenen Wert gesetzt werden (nur VOR dem Einfrieren).");
        return 0;
    }

    /** Prueft Datei und Konstante; false = Abbruch. */
    public static boolean pruefe(Path basis) {
        try {
            Path f = basis.resolve(REL);
            if (!Files.exists(f)) { System.out.println("ABBRUCH: " + REL + " fehlt (genesis --g1-definition)."); return false; }
            String inhalt = Files.readString(f, StandardCharsets.UTF_8), h = Json.sha256(inhalt);
            if (!h.equals(SHA)) { System.out.println("ABBRUCH: Pruefsumme von " + REL + " stimmt nicht (nachtraeglich geaendert?): " + h + " statt " + SHA); return false; }
            if (!inhalt.equals(json())) { System.out.println("ABBRUCH: Definition im Code weicht von " + REL + " ab (Konstanten geaendert?)."); return false; }
            System.out.println("Definition SHA-256 " + SHA + " (" + REL + ", EINGEFROREN vor dem Lauf)");
            return true;
        } catch (Exception e) { System.out.println("ABBRUCH: " + e); return false; }
    }
}
