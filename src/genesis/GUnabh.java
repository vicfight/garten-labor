package genesis;

import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Unabhaengige Machbarkeitspruefung (M1 mit neuen Seeds), Instinkt-Sensitivitaet und W4-Analyse (nur Bericht).
 * Eingefrorene Definition: selbst/genesis/genesis1-machbarkeit-unabhaengig.json (eigene SHA-Konstante). Welt, Schwellen und Handagent sind die der
 * Definition c2d74141 (GDef); der Lauf bricht ab, wenn eine der beiden Dateien oder Konstanten nicht stimmt.
 * Nur technisch: -Dgarten.versatz=N verschiebt alle Seeds (Vorschau, nie ein Ergebnis) und -Dgarten.ausgabe=PFAD schreibt dann dorthin statt ins Repository.
 */
public final class GUnabh {
    private GUnabh() {}

    public static final String REL = "selbst/genesis/genesis1-machbarkeit-unabhaengig.json", ERG_REL = "selbst/genesis/machbarkeit-unabhaengig-ergebnis.json";
    public static final String SHA = "4c18c54698376d6437d63852aff4d011e1605e8aa863cca7229f0b8d4bac0783";
    public static final long SEED_M1 = 93000000L, SEED_SENS = 93500000L, SEED_W4 = 95000000L;
    public static final int N_LEBEN = 1000, N_W4_LEBEN = 3000;
    static final long VERSATZ = Long.getLong("garten.versatz", 0L);

    static Map<String, Object> om(Object... kv) { return GDef.om(kv); }

    static Map<String, Object> definition() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lauf");
        m.put("name", "GENESIS-1: unabhaengige Machbarkeitspruefung (M1 mit neuen Seeds), Instinkt-Sensitivitaet und W4-Analyse");
        m.put("deutungsgrenze", GDef.GRENZE);
        m.put("bezug", om("definition", GDef.REL, "sha256", GDef.SHA, "regel", "Weltparameter, Schwellen und Handagent sind EXAKT die der Definition " + GDef.SHA.substring(0, 8) + "; keine Aenderung an Welt, Schwellen oder Handagent. Der Lauf prueft die alte Definition vor dem Start und bricht bei Abweichung ab.",
            "alteErgebnisse", "selbst/genesis/machbarkeit-cloud-ergebnis.json (M1 mit den alten Seeds: W2 +78,7 %, W4 +3,3 %)"));
        m.put("m1Unabhaengig", om("aussage", "Gleiche Schwellen wie M1: Handagent mit g_lr hoch lebt in W2 im Median mindestens 20 % laenger als derselbe mit g_lr = 0; in W4 hoechstens 5 %.",
            "schwellen", om("W2Min", GMachbar.M1_W2_MIN, "W4Max", GMachbar.M1_W4_MAX), "mass", "Median von Lebensdauer + Restenergie ueber " + N_LEBEN + " gepaarte Leben, Kosten niedrig; Lebensseed e = 0.." + (N_LEBEN - 1) + ": SplitMix-Strom (" + SEED_M1 + " + e, Strom 7); NEUE Seeds, vor dem Lauf festgelegt",
            "handagent", "g_lr " + GMachbar.LR_HOCH + ", g_pain " + GMachbar.PAIN_H + ", g_info " + GMachbar.INFO_H + ", g_decay 0, g_reflex 0, Basisinstinkt vorsichtig (Ausgabegewicht " + GGenom.VORSICHT + ")",
            "bestehen", "W2 und W4 erfuellt; W1 und W3 nur beschreibend"));
        m.put("instinktSensitivitaet", om("zweck", "Nur berichten, kein Bestehenskriterium.", "welten", "W1 bis W4", "mass", "Lebensdauergewinn durch Lernen (Median Lebensdauer + Restenergie, " + N_LEBEN + " gepaarte Leben, Seeds " + SEED_SENS + " + e), Kosten niedrig",
            "instinkte", om("schwach", "Ausgabegewicht " + GGenom.SCHWACH + " (Wirkung etwa -1,4)", "mittel", "Mitte zwischen schwach und vorsichtig: (" + GGenom.SCHWACH + " + " + GGenom.VORSICHT + ") / 2 = " + GGenom.MITTEL + " (Wirkung etwa -2,6)", "vorsichtig", "Ausgabegewicht " + GGenom.VORSICHT + " (Wirkung etwa -3,85; der eingefrorene)"),
            "form", "Der Instinkt ist ein Ausgabegewicht von vier Hidden-Einheiten: Steht eine Pflanze (X oder Y, art-unabhaengig) im Zielfeld einer Richtung, sinkt deren Ausgabe um etwa dieses Gewicht mal tanh(2); der Fruchtanreiz ist +4 (Wirkung etwa +3,85)."));
        m.put("w4Analyse", om("zweck", "Nur berichten, keine Pruefung der Hypothesen. Prueft empirisch, ob in W4 vorhersagbare Zusammenhaenge bestehen und wodurch Lernen dort nuetzt.",
            "kontakte", "Zufallsagent (gleichverteilte Aktionen, Energie je Takt aufgefuellt, damit lange Leben entstehen), " + N_W4_LEBEN + " Leben, Seeds " + SEED_W4 + " + e: Wahrscheinlichkeit 'brennt' je Kontakt, getrennt nach Art; bedingt auf den vorigen Kontakt (Brennen/Heilen, gleiche Art); Folge der ersten gegen spaetere Kontakte; mittlere Verletzungsaenderung je Kontakt nach Verletzungsstufe (V = 0, 0 < V <= 0,3, V > 0,3)",
            "erklaerung", "Lernen bei schwachem Instinkt in W4: Stiche, Kontakte, Todesursachen und Gedaechtnisendwerte von lernendem und nicht lernendem Handagent; Vergleich mit einem objektunabhaengigen Gedaechtnis (jedes Ereignis schreibt auf X und Y gleich) und mit dem Basisagenten bei staerkerem Instinkt",
            "hypotheseDesAuftraggebers", "Das Gedaechtnis ersetzt einen fehlenden allgemeinen Vorsichtsinstinkt (beide Arten sind im Mittel schaedlich); ein legitimer, objektunabhaengiger Nutzen, kein Artefakt. Wird nur mit Zahlen berichtet."));
        m.put("waechterBegruendung", om(
            "regel", "Notabschaltung, wenn die Verletzung " + GK.WAECHTER_TAKTE + " Takte ohne Unterbrechung >= " + GK.WAECHTER_V + " ist (urspruenglich 0,6).",
            "zweck", "Sicherung gegen einen dauerhaften schweren Schadenszustand ohne Aussicht auf Besserung (kein Selektions- oder Weltmechanismus). Eine Verletzung von 0,75 liegt einen Stich vor dem Tod (0,9).",
            "anlass", "Bei der Schwelle 0,6 beendete der Waechter in der Kalibrierung 317 von 400 Leben des lernenden Handagenten in W4 (79 %) und war damit der dominante Todesmechanismus. Das war ein Eingriff der Sicherung in das Ergebnis, nicht ihr Zweck. Entscheidend war dieser Befund, nicht der Wunsch nach erfolgreichen Laeufen.",
            "wirkungOffengelegt", "Die Lockerung veraenderte das M1-Ergebnis in W4 stark (schwacher Instinkt: von -12 % bei 0,6 auf +41 % bei 0,75). Sie wurde nicht danach gewaehlt, ob M1 besteht; die Reihenfolge der Kalibrierungsschritte steht in der Definition " + GDef.SHA.substring(0, 8) + " unter 'kalibrierung'.",
            "berichtet", "Zahl der Waechter-Abschaltungen wird in jedem M1-Ergebnis und in jedem Testlauf berichtet (waechterAbschaltungen...); nichts wird aus der Auswertung entfernt."));
        m.put("pipelineTestProtokoll", om(
            "was", "Technischer Test des Hauptlauf-Ablaufs vor der Machbarkeitspruefung: 34 Hauptlaeufe (je Zelle Lauf r = 0, n = 1 je Zelle), Aufruf --g1-lauf --max 34 und --g1-auswertung, dazu ein Live-Test mit 3 Mini-Laeufen (Population 16).",
            "wann", "01.12.2026, Cloud, vor dem Einfrieren dieser Datei",
            "zweck", "Ablauf, Cache, Auswertung und Live-Ansicht pruefen. Kein wissenschaftliches Ergebnis.",
            "verbleib", "Die Laeufe und die Auswertungsdatei wurden GELOESCHT und nicht committet. Die Textausgabe der Auswertung (n = 1 je Zelle, nur Rohwerte ohne Aussagekraft) wurde vom Entwickler gesehen, aber nicht interpretiert.",
            "hinweis", "Wegen n = 1 sind die Ausgaben ohne Bedeutung. Die 12 Drift-Laeufe der Machbarkeit M2 (selbst/genesis/machbarkeit-cloud-ergebnis.json) sind davon getrennt und dort als Referenz berichtet; ihr Cache wurde nach der Auswertung geloescht."));
        m.put("regelTechnischeLaeufe", om("regel", "Technische Testlaeufe (Ablauf, Rauchtests, Live-Test) werden archiviert und von der wissenschaftlichen Auswertung ausgeschlossen. Ablage: selbst/genesis/technik/. Die Auswertung liest ausschliesslich selbst/genesis/cache (nicht rekursiv, nur Dateien der Hauptlauf-Warteschlange); technische Laeufe duerfen nie dorthin geschrieben werden.",
            "umsetzung", "GAuswertung liest nur selbst/genesis/cache und ignoriert Unterordner; ein technischer Lauf wird nach dem Test unveraendert nach selbst/genesis/technik/ verschoben (nicht geloescht) und im Protokoll vermerkt."));
        m.put("keineAenderung", "Fehlschlag wird berichtet; Schwellen, Welt und Handagent werden nicht nachtraeglich angepasst.");
        return m;
    }

    static String json() { return Json.schreibe(definition()); }

    public static int schreibeDefinition(Path basis) throws Exception {
        Path f = basis.resolve(REL); Files.createDirectories(f.getParent()); String j = json(); Files.writeString(f, j, StandardCharsets.UTF_8);
        System.out.println(REL + " geschrieben, SHA-256 " + Json.sha256(j));
        if (!Json.sha256(j).equals(SHA)) System.out.println("HINWEIS: GUnabh.SHA im Code ist " + SHA + " und muss auf den ausgegebenen Wert gesetzt werden (nur VOR dem Einfrieren).");
        return 0;
    }

    public static boolean pruefe(Path basis) {
        if (!GDef.pruefe(basis)) return false;
        try {
            Path f = basis.resolve(REL);
            if (!Files.exists(f)) { System.out.println("ABBRUCH: " + REL + " fehlt (genesis --g1-machbarkeit-unabhaengig-definition)."); return false; }
            String inhalt = Files.readString(f, StandardCharsets.UTF_8), h = Json.sha256(inhalt);
            if (!h.equals(SHA)) { System.out.println("ABBRUCH: Pruefsumme von " + REL + " stimmt nicht: " + h + " statt " + SHA); return false; }
            if (!inhalt.equals(json())) { System.out.println("ABBRUCH: Definition im Code weicht von " + REL + " ab."); return false; }
            System.out.println("Unabhaengige Machbarkeit SHA-256 " + SHA + " (" + REL + ", EINGEFROREN vor dem Lauf)");
            return true;
        } catch (Exception e) { System.out.println("ABBRUCH: " + e); return false; }
    }

    static java.util.function.IntToLongFunction seeds(long basis) { return e -> GK.strom(basis + VERSATZ + e, 7).nextLong(); }

    // ---------- W4: Kontakte eines Zufallsagenten ----------
    static Map<String, Object> w4Kontakte(int n) {
        long[] nb = new long[2], nbX = new long[2], nbY = new long[2];      // [0] alle Kontakte gezaehlt in nb[0], gebrannt in nb[1]
        long[][] folge = new long[2][2];                                  // [vorigGebrannt][jetztGebrannt]
        long[][] art = new long[2][2];                                    // [gleicheArt][jetztGebrannt]
        long[] erst = new long[2], spaet = new long[2];                    // [gezaehlt, gebrannt]
        double[] sdV = new double[3]; long[] nV = new long[3], schaden = new long[3];
        long gebr = 0, ges = 0;
        for (int i = 0; i < n; i++) {
            long s = GK.strom(SEED_W4 + VERSATZ + i, 8).nextLong(); GWelt w = new GWelt(GK.W4, s, s, s); Rng r = GK.strom(s, 9);
            int vorig = -1, vorigArt = 0, k = 0;
            while (!w.tot && w.t < GK.TMAX) {
                w.E = GK.EMAX; double v0 = w.V; w.schritt(r.nextInt(5));
                if (w.beruehrt != 0) {
                    int g = (w.brennt == w.beruehrt) ? 1 : 0; ges++; gebr += g;
                    long[] ta = w.beruehrt == GK.X ? nbX : nbY; ta[0]++; ta[1] += g;
                    if (vorig >= 0) { folge[vorig][g]++; art[vorigArt == w.beruehrt ? 1 : 0][g]++; }
                    if (k == 0) { erst[0]++; erst[1] += g; } else if (k >= 4) { spaet[0]++; spaet[1] += g; }
                    int b = v0 == 0 ? 0 : v0 <= GK.SCHADEN + 1e-9 ? 1 : 2; nV[b]++; sdV[b] += w.dV; if (w.dV > 0) schaden[b]++;
                    vorig = g; vorigArt = w.beruehrt; k++;
                }
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        double p = gebr / (double) ges, z = (p - 0.5) / Math.sqrt(0.25 / ges);
        m.put("leben", n); m.put("kontakte", ges); m.put("wahrscheinlichkeitBrennt", p); m.put("abweichungVon0_5_inStandardfehlern", z);
        m.put("brenntBeiX", nbX[1] / (double) nbX[0]); m.put("brenntBeiY", nbY[1] / (double) nbY[0]);
        double a1 = folge[1][1] / (double) Math.max(1, folge[1][0] + folge[1][1]), a0 = folge[0][1] / (double) Math.max(1, folge[0][0] + folge[0][1]);
        m.put("brenntNachVorigemBrennen", a1); m.put("brenntNachVorigemHeilen", a0); m.put("differenzNachBrennenMinusNachHeilen", a1 - a0);
        m.put("paareFolgekontakte", folge[0][0] + folge[0][1] + folge[1][0] + folge[1][1]);
        m.put("brenntBeiGleicherArtWieVorher", art[1][1] / (double) Math.max(1, art[1][0] + art[1][1])); m.put("brenntBeiAndererArt", art[0][1] / (double) Math.max(1, art[0][0] + art[0][1]));
        m.put("brenntErsterKontakt", erst[1] / (double) erst[0]); m.put("brenntVierterUndSpaeter", spaet[1] / (double) Math.max(1, spaet[0]));
        String[] bn = {"V=0", "0<V<=0,3", "V>0,3"};
        Map<String, Object> rv = new LinkedHashMap<>();
        for (int b = 0; b < 3; b++) rv.put(bn[b], om("kontakte", nV[b], "mittlereVerletzungsaenderung", sdV[b] / Math.max(1, nV[b]), "anteilMitSchaden", schaden[b] / (double) Math.max(1, nV[b])));
        m.put("jeVerletzungsstufe", rv);
        m.put("deutung", "Wenn 'brennt' je Kontakt 0,5 ist, nicht von Art, vorigem Kontakt oder Kontaktzahl abhaengt, gibt es keine objektbezogene Regel. Dass die mittlere Verletzungsaenderung bei V = 0 positiv ist (Schaden wirkt, Heilung unter 0 nicht), ist eine objektunabhaengige Regelmaessigkeit: Pflanzenkontakt ist bei gesundem Koerper im Mittel schaedlich.");
        return m;
    }

    static Map<String, Object> w4Erklaerung(int n) {
        Map<String, Object> m = new LinkedHashMap<>();
        java.util.function.IntToLongFunction sd = seeds(SEED_SENS);
        double[] inst = {GGenom.SCHWACH, GGenom.MITTEL, GGenom.VORSICHT}; String[] nm = {"schwach", "mittel", "vorsichtig"};
        for (int i = 0; i < 3; i++) {
            Map<String, Object> e = new LinkedHashMap<>();
            Map<String, Object> spez = GMachbar.m1Welt(GK.W4, n, sd, inst[i], GLeben.Opt.INTAKT), allg = GMachbar.m1Welt(GK.W4, n, sd, inst[i], GLeben.Opt.allgemein());
            e.put("artspezifischesGedaechtnis", spez); e.put("objektunabhaengigesGedaechtnis", allg);
            e.put("gewinnArtspezifisch", spez.get("gewinn")); e.put("gewinnObjektunabhaengig", allg.get("gewinn"));
            Map<String, Object> w2 = GMachbar.m1Welt(GK.W2, n, sd, inst[i], GLeben.Opt.allgemein());
            e.put("W2_gewinnObjektunabhaengig", w2.get("gewinn"));
            m.put(nm[i], e);
        }
        Map<String, Object> v = Json.obj(m.get("vorsichtig")), s = Json.obj(m.get("schwach"));
        m.put("medianBasisagentVorsichtig", Json.obj(v.get("artspezifischesGedaechtnis")).get("medianOhneLernen"));
        m.put("medianBasisagentSchwach", Json.obj(s.get("artspezifischesGedaechtnis")).get("medianOhneLernen"));
        m.put("medianLernenBeiSchwachemInstinkt", Json.obj(s.get("artspezifischesGedaechtnis")).get("medianLernend"));
        return m;
    }

    static Map<String, Object> sensitivitaet(int n) {
        Map<String, Object> m = new LinkedHashMap<>(); double[] inst = {GGenom.SCHWACH, GGenom.MITTEL, GGenom.VORSICHT}; String[] nm = {"schwach", "mittel", "vorsichtig"};
        for (int i = 0; i < 3; i++) { Map<String, Object> e = new LinkedHashMap<>(); for (int w = 1; w < GK.NWELT; w++) e.put(GK.WNAME[w], GMachbar.m1Welt(w, n, seeds(SEED_SENS), inst[i], GLeben.Opt.INTAKT)); m.put(nm[i], e); }
        return m;
    }

    static String pct(Object o) { return String.format("%+.1f %%", 100 * ((Number) o).doubleValue()); }

    public static int main(Path basis, String[] a) throws Exception {
        if (!pruefe(basis)) return 1;
        Path ziel = System.getProperty("garten.ausgabe") != null ? Paths.get(System.getProperty("garten.ausgabe")) : basis.resolve(ERG_REL);
        if (VERSATZ != 0 && System.getProperty("garten.ausgabe") == null) { System.out.println("ABBRUCH: Seed-Versatz nur mit -Dgarten.ausgabe (Vorschau, kein Ergebnis)."); return 1; }
        Map<String, Object> erg = new LinkedHashMap<>();
        erg.put("definitionSha256", SHA); erg.put("weltDefinitionSha256", GDef.SHA); erg.put("seedVersatz", VERSATZ);
        if (VERSATZ != 0) erg.put("warnung", "VORSCHAU mit verschobenen Seeds, kein Ergebnis der eingefrorenen Pruefung");
        Map<String, Object> w2 = GMachbar.m1Welt(GK.W2, N_LEBEN, seeds(SEED_M1), GGenom.VORSICHT, GLeben.Opt.INTAKT), w4 = GMachbar.m1Welt(GK.W4, N_LEBEN, seeds(SEED_M1), GGenom.VORSICHT, GLeben.Opt.INTAKT);
        boolean ok2 = (Double) w2.get("gewinn") >= GMachbar.M1_W2_MIN, ok4 = (Double) w4.get("gewinn") <= GMachbar.M1_W4_MAX;
        Map<String, Object> m1 = new LinkedHashMap<>(); m1.put("W2", w2); m1.put("W4", w4); m1.put("W1_beschreibend", GMachbar.m1Welt(GK.W1, N_LEBEN, seeds(SEED_M1), GGenom.VORSICHT, GLeben.Opt.INTAKT)); m1.put("W3_beschreibend", GMachbar.m1Welt(GK.W3, N_LEBEN, seeds(SEED_M1), GGenom.VORSICHT, GLeben.Opt.INTAKT));
        m1.put("W2_mindestens20Prozent", ok2); m1.put("W4_hoechstens5Prozent", ok4); m1.put("bestanden", ok2 && ok4);
        erg.put("M1Unabhaengig", m1);
        Map<String, Object> sens = sensitivitaet(N_LEBEN); erg.put("instinktSensitivitaet_nurBericht", sens);
        Map<String, Object> k = w4Kontakte(N_W4_LEBEN), ex = w4Erklaerung(N_LEBEN); erg.put("W4Analyse_nurBericht", om("kontakte", k, "erklaerung", ex));
        erg.put("gesamt", ok2 && ok4 ? "BESTANDEN (M1 unabhaengig)" : "NICHT BESTANDEN (M1 unabhaengig)");
        Files.createDirectories(ziel.toAbsolutePath().getParent()); Files.writeString(ziel, Json.schreibe(erg), StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("M1 unabhaengig (Seeds %d+e%s): W2 %s (>= 20 %%: %s) | W4 %s (<= 5 %%: %s) | W1 %s, W3 %s (nur Bericht)%n", SEED_M1 + VERSATZ, VERSATZ != 0 ? ", VORSCHAU" : "", pct(w2.get("gewinn")), ok2 ? "ja" : "NEIN", pct(w4.get("gewinn")), ok4 ? "ja" : "NEIN", pct(Json.obj(m1.get("W1_beschreibend")).get("gewinn")), pct(Json.obj(m1.get("W3_beschreibend")).get("gewinn"))));
        sb.append("Instinkt-Sensitivitaet (Lebensdauergewinn durch Lernen, nur Bericht):\n");
        for (String i : new String[]{"schwach", "mittel", "vorsichtig"}) { sb.append("  ").append(i).append(':'); for (int w = 1; w < GK.NWELT; w++) sb.append(' ').append(GK.WNAME[w]).append(' ').append(pct(Json.obj(Json.obj(sens.get(i)).get(GK.WNAME[w])).get("gewinn"))); sb.append('\n'); }
        sb.append(String.format("W4-Kontakte (Zufallsagent, %d Kontakte): P(brennt) %.4f (%.1f Standardfehler von 0,5), X %.4f, Y %.4f; nach Brennen %.4f, nach Heilen %.4f; gleiche Art %.4f, andere Art %.4f; erster Kontakt %.4f, ab vierter %.4f%n",
            k.get("kontakte"), k.get("wahrscheinlichkeitBrennt"), k.get("abweichungVon0_5_inStandardfehlern"), k.get("brenntBeiX"), k.get("brenntBeiY"), k.get("brenntNachVorigemBrennen"), k.get("brenntNachVorigemHeilen"), k.get("brenntBeiGleicherArtWieVorher"), k.get("brenntBeiAndererArt"), k.get("brenntErsterKontakt"), k.get("brenntVierterUndSpaeter")));
        for (Map.Entry<String, Object> e : Json.obj(k.get("jeVerletzungsstufe")).entrySet()) sb.append(String.format("  %s: mittlere Verletzungsaenderung je Kontakt %+.4f, Anteil mit Schaden %.3f (%s Kontakte)%n", e.getKey(), Json.obj(e.getValue()).get("mittlereVerletzungsaenderung"), Json.obj(e.getValue()).get("anteilMitSchaden"), Json.obj(e.getValue()).get("kontakte")));
        sb.append("W4-Erklaerung: Lernen mit artspezifischem / objektunabhaengigem Gedaechtnis je Instinkt (W4 | W2 objektunabhaengig):\n");
        for (String i : new String[]{"schwach", "mittel", "vorsichtig"}) { Map<String, Object> e = Json.obj(ex.get(i)); sb.append(String.format("  %s: %s / %s | W2 %s%n", i, pct(e.get("gewinnArtspezifisch")), pct(e.get("gewinnObjektunabhaengig")), pct(e.get("W2_gewinnObjektunabhaengig")))); }
        sb.append(String.format("  Median Basisagent vorsichtig %.1f, Basisagent schwach %.1f, Lernender bei schwachem Instinkt %.1f%n", (Double) ex.get("medianBasisagentVorsichtig"), (Double) ex.get("medianBasisagentSchwach"), (Double) ex.get("medianLernenBeiSchwachemInstinkt")));
        sb.append("Machbarkeit unabhaengig gesamt: ").append(erg.get("gesamt")).append("  (").append(ziel).append(")\n");
        System.out.print(sb);
        System.out.println("Haeppchen: 1 Laeufe fertig, 0 offen");
        return 0;
    }
}
