package selbst;

import util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Pilot S1-a, Auswertung (explorativ, nach selbst/s1/pilot-a-kriterien.json): liest die 90 Netz-Ergebnisse, schreibt selbst/s1/pilot-a-ergebnis.json und selbst/s1/pilot-a-zusammenfassung.txt.
 * Kontraste K1 (A-B je P), K2 (A-C je P), K3 ((A-B) in P0 gegen (A-B) in P2); exakte gepaarte Vorzeichenpermutation (2^10), Bootstrap-95-%-KI mit festem Seed, Holm je Endpunktfamilie und Welt.
 * Die Tore fuer S1-b werden nur berichtet.
 */
public final class SPilotAuswertung {
    private SPilotAuswertung() {}

    /** Kennzahl: Familie, Welt (std/transfer), Schluessel, Pfad im Netz-JSON. */
    record Kz(String fam, String welt, String key, String[] pfad) {}

    static Kz kz(String fam, String welt, String key, String... pfad) { return new Kz(fam, welt, key, pfad); }

    static List<Kz> kennzahlen() {
        List<Kz> l = new ArrayList<>();
        String[] e1s = {"zuegeMitGefahrJeEpisode", "bewegungsanteil"}, e2 = {"dornentrefferJeEpisode", "dornentrefferJeAktivemSchritt", "dornentrefferJeGefahrenkontakt"};
        for (String k : e1s) l.add(kz("E1", "std", k, "auswertung", k));
        for (String k : e2) l.add(kz("E2", "std", k, "auswertung", k));
        l.add(kz("E3", "std", "abbruchrate", "auswertung", "abbruchrate")); l.add(kz("E4", "std", "ruheNachVerletzungV", "auswertung", "ruheNachVerletzungV"));
        l.add(kz("E5", "std", "mittlereAbsAbweichungE", "auswertung", "mittlereAbsAbweichungE")); l.add(kz("E6", "std", "gewinnanteil", "auswertung", "gewinnanteil"));
        l.add(kz("E1", "transfer", "ausweichindexZufall", "transfer", "ausweichindexZufall")); l.add(kz("E1", "transfer", "ausweichindexRegel", "transfer", "ausweichindexRegel"));
        l.add(kz("E1", "transfer", "nesseltrefferJeEpisode", "transfer", "agent", "nesseltrefferJeEpisode"));
        for (String k : e1s) l.add(kz("E1", "transfer", k, "transfer", "agent", k));
        for (String k : e2) l.add(kz("E2", "transfer", k, "transfer", "agent", k));
        l.add(kz("E3", "transfer", "abbruchrate", "transfer", "agent", "abbruchrate"));
        l.add(kz("E4", "transfer", "ruheNachVerletzungV", "transfer", "agent", "ruheNachVerletzungV")); l.add(kz("E4", "transfer", "ruheNachVerletzungH", "transfer", "agent", "ruheNachVerletzungH"));
        l.add(kz("E5", "transfer", "mittlereAbsAbweichungE", "transfer", "agent", "mittlereAbsAbweichungE"));
        // Sensitivitaetsanalyse: Transfer ohne vorzeitige Abbrueche (gleichrangig; E3 entfaellt)
        l.add(kz("E1", "transferOhneAbbruch", "ausweichindexZufall", "transferOhneAbbruch", "ausweichindexZufall")); l.add(kz("E1", "transferOhneAbbruch", "ausweichindexRegel", "transferOhneAbbruch", "ausweichindexRegel"));
        l.add(kz("E1", "transferOhneAbbruch", "nesseltrefferJeEpisode", "transferOhneAbbruch", "agent", "nesseltrefferJeEpisode"));
        for (String k : e1s) l.add(kz("E1", "transferOhneAbbruch", k, "transferOhneAbbruch", "agent", k));
        for (String k : e2) l.add(kz("E2", "transferOhneAbbruch", k, "transferOhneAbbruch", "agent", k));
        l.add(kz("E4", "transferOhneAbbruch", "ruheNachVerletzungV", "transferOhneAbbruch", "agent", "ruheNachVerletzungV")); l.add(kz("E4", "transferOhneAbbruch", "ruheNachVerletzungH", "transferOhneAbbruch", "agent", "ruheNachVerletzungH"));
        l.add(kz("E5", "transferOhneAbbruch", "mittlereAbsAbweichungE", "transferOhneAbbruch", "agent", "mittlereAbsAbweichungE"));
        return l;
    }

    static double num(Object o) { return o instanceof Number n ? n.doubleValue() : Double.NaN; }
    static double hole(Map<String, Object> netz, String[] pfad) {
        Object o = netz;
        for (String p : pfad) { if (!(o instanceof Map)) return Double.NaN; o = Json.obj(o).get(p); }
        return num(o);
    }

    static Map<String, Object> stat(double[] w) {
        double[] e = SPilotStat.endlich(w);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("n", e.length); m.put("median", SPilotStat.median(e)); m.put("mittel", SPilotStat.mittel(e));
        m.put("min", e.length == 0 ? Double.NaN : Arrays.stream(e).min().getAsDouble()); m.put("max", e.length == 0 ? Double.NaN : Arrays.stream(e).max().getAsDouble()); m.put("werte", w);
        return m;
    }

    /** Gepaarte Differenzen x - y je Seed, nur Seeds mit beiden Werten endlich. */
    static double[] diff(double[] x, double[] y) {
        List<Double> d = new ArrayList<>(); for (int i = 0; i < x.length; i++) if (Double.isFinite(x[i]) && Double.isFinite(y[i])) d.add(x[i] - y[i]);
        return d.stream().mapToDouble(Double::doubleValue).toArray();
    }
    static double[] diff2(double[] a1, double[] b1, double[] a2, double[] b2) {
        List<Double> d = new ArrayList<>(); for (int i = 0; i < a1.length; i++) if (Double.isFinite(a1[i]) && Double.isFinite(b1[i]) && Double.isFinite(a2[i]) && Double.isFinite(b2[i])) d.add((a1[i] - b1[i]) - (a2[i] - b2[i]));
        return d.stream().mapToDouble(Double::doubleValue).toArray();
    }

    static Map<String, Object> test(Kz k, String kontrast, double[] d) {
        double[] ki = SPilotStat.bootstrapKI(d, SPilotStat.BOOT_SEED, SPilotStat.BOOT_N);
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("familie", k.fam()); t.put("welt", k.welt()); t.put("kennzahl", k.key()); t.put("kontrast", kontrast); t.put("n", d.length);
        t.put("mittelDifferenz", SPilotStat.mittel(d)); t.put("medianDifferenz", SPilotStat.median(d)); t.put("ki95Bootstrap", ki);
        if (kontrast.startsWith("K2")) { t.put("pPermutation", Double.NaN); t.put("pHolm", Double.NaN); t.put("differenzenJeSeed", d); t.put("hinweis", "deskriptiv: abhaengige Paare (C-s folgt dem Plan von A-(s+1)), kein p-Wert, nicht in Holm"); }
        else t.put("pPermutation", SPilotStat.permutationP(d));
        return t;
    }

    public static int main(Path basis) throws Exception {
        int eps = SPilotA.episoden(); boolean voll = eps == 60000; Path dir = SPilotA.cacheDir(basis, eps);
        Map<String, Map<String, Object>> netze = new LinkedHashMap<>(); List<String> fehlt = new ArrayList<>();
        for (String b : SPilotA.zellen()) for (long s = SPilotA.SEED0; s < SPilotA.SEED0 + SPilotA.NETZE; s++) {
            Path f = dir.resolve(SPilotA.name(b, s) + ".json");
            if (Files.exists(f)) netze.put(SPilotA.name(b, s), Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)))); else fehlt.add(SPilotA.name(b, s));
        }
        if (!fehlt.isEmpty()) { System.out.println("Auswertung nicht moeglich: " + fehlt.size() + " von 90 Netzen fehlen (z. B. " + fehlt.get(0) + "). Erst --s1-pilot-a zu Ende laufen lassen."); return 1; }
        String kritSha = ""; Path kf = basis.resolve("selbst/s1/pilot-a-kriterien.json");
        if (Files.exists(kf)) kritSha = Json.sha256(Files.readString(kf, StandardCharsets.UTF_8));
        boolean kritOk = kritSha.equals(SPilotDef.KRITERIEN_SHA);
        List<Kz> kzs = kennzahlen();
        // Vektoren je Kennzahl und Zelle
        Map<String, Map<String, double[]>> vek = new LinkedHashMap<>();
        for (Kz k : kzs) {
            Map<String, double[]> je = new LinkedHashMap<>();
            for (String b : SPilotA.zellen()) { double[] v = new double[SPilotA.NETZE]; for (int i = 0; i < v.length; i++) v[i] = hole(netze.get(SPilotA.name(b, SPilotA.SEED0 + i)), k.pfad()); je.put(b, v); }
            vek.put(k.welt() + "/" + k.key(), je);
        }
        // Zellenuebersicht
        Map<String, Object> zellen = new LinkedHashMap<>();
        for (String b : SPilotA.zellen()) {
            Map<String, Object> z = new LinkedHashMap<>();
            for (Kz k : kzs) z.put(k.welt() + "/" + k.key(), stat(vek.get(k.welt() + "/" + k.key()).get(b)));
            double[] tr = new double[SPilotA.NETZE], ab = new double[SPilotA.NETZE];
            for (int i = 0; i < tr.length; i++) { Map<String, Object> t = Json.obj(netze.get(SPilotA.name(b, SPilotA.SEED0 + i)).get("training")); ab[i] = num(Json.liste(t.get("abbruchrateJePhase")).get(2)); tr[i] = num(t.get("trainingsschritteGesamt")); }
            z.put("training/abbruchratePhase3", stat(ab)); z.put("training/trainingsschritteGesamt", stat(tr));
            zellen.put(b, z);
        }
        // Tests
        List<Map<String, Object>> tests = new ArrayList<>();
        for (Kz k : kzs) {
            Map<String, double[]> je = vek.get(k.welt() + "/" + k.key());
            for (String p : SPilotA.SCH) { tests.add(test(k, "K1 A-B " + p, diff(je.get("A-" + p), je.get("B-" + p)))); }
            for (String p : SPilotA.SCH) { tests.add(test(k, "K2 A-C " + p, diff(je.get("A-" + p), je.get("C-" + p)))); }
            tests.add(test(k, "K3 (A-B)P0 - (A-B)P2", diff2(je.get("A-P0"), je.get("B-P0"), je.get("A-P2"), je.get("B-P2"))));
        }
        // Holm je Familie und Welt
        Map<String, List<Integer>> gruppen = new LinkedHashMap<>();
        for (int i = 0; i < tests.size(); i++) if (!String.valueOf(tests.get(i).get("kontrast")).startsWith("K2")) gruppen.computeIfAbsent(tests.get(i).get("familie") + "/" + tests.get(i).get("welt"), x -> new ArrayList<>()).add(i);
        for (Map.Entry<String, List<Integer>> g : gruppen.entrySet()) {
            double[] p = g.getValue().stream().mapToDouble(i -> (Double) tests.get(i).get("pPermutation")).toArray(); double[] h = SPilotStat.holm(p);
            for (int j = 0; j < p.length; j++) { tests.get(g.getValue().get(j)).put("pHolm", h[j]); tests.get(g.getValue().get(j)).put("holmFamilie", g.getKey()); }
        }
        // Tore (nur Bericht)
        Map<String, Object> tore = new LinkedHashMap<>(); boolean t1 = true, t2 = true, t3 = true; List<Object> t1d = new ArrayList<>(), t2d = new ArrayList<>(), t3d = new ArrayList<>();
        Map<String, Double> med = new LinkedHashMap<>();
        for (String b : SPilotA.zellen()) { double m = SPilotStat.median(SPilotStat.endlich(vek.get("std/gewinnanteil").get(b))); med.put(b, m); boolean ok = m >= 0.30; t1 &= ok; t1d.add(STransfer.om("zelle", b, "medianGewinnanteil", m, "erfuellt", ok)); }
        for (String p : SPilotA.SCH) {
            double dab = Math.abs(med.get("A-" + p) - med.get("B-" + p)), dac = Math.abs(med.get("A-" + p) - med.get("C-" + p)); boolean ok = dab <= 0.05 && dac <= 0.05; t2 &= ok;
            t2d.add(STransfer.om("schmerz", p, "absDiffAB", dab, "absDiffAC", dac, "erfuellt", ok));
        }
        int paare = 0, gleich = 0, gleichEval = 0, gleichTransfer = 0, gekoppelt = 0;
        for (String p : SPilotA.SCH) for (long s = SPilotA.SEED0; s < SPilotA.SEED0 + SPilotA.NETZE; s++) {
            Map<String, Object> ha = Json.obj(netze.get(SPilotA.name("A-" + p, SPilotA.vorbild(s))).get("abbruchHashes")), hc = Json.obj(netze.get(SPilotA.name("C-" + p, s)).get("abbruchHashes"));
            paare++; if (ha.get("training").equals(hc.get("training"))) gleich++; if (ha.get("auswertung").equals(hc.get("auswertung"))) gleichEval++; if (ha.get("transfer").equals(hc.get("transfer"))) gleichTransfer++;
            if (Boolean.TRUE.equals(netze.get(SPilotA.name("C-" + p, s)).get("abbruchGekoppeltIdentisch"))) gekoppelt++;
        }
        t3 = gleich == paare && paare == 30; List<Object> rate = new ArrayList<>();
        for (String p : SPilotA.SCH) { double[] ra = new double[SPilotA.NETZE], rc = new double[SPilotA.NETZE], ta = new double[SPilotA.NETZE], tc = new double[SPilotA.NETZE];
            for (int i = 0; i < SPilotA.NETZE; i++) { long s = SPilotA.SEED0 + i; ra[i] = hole(netze.get(SPilotA.name("A-" + p, s)), new String[]{"auswertung", "abbruchrate"}); rc[i] = hole(netze.get(SPilotA.name("C-" + p, s)), new String[]{"auswertung", "abbruchrate"});
                ta[i] = num(Json.liste(Json.obj(netze.get(SPilotA.name("A-" + p, s)).get("training")).get("abbruchrateJePhase")).get(2)); tc[i] = num(Json.liste(Json.obj(netze.get(SPilotA.name("C-" + p, s)).get("training")).get("abbruchrateJePhase")).get(2)); }
            rate.add(STransfer.om("schmerz", p, "trainingPhase3_medianA", SPilotStat.median(ta), "trainingPhase3_medianC", SPilotStat.median(tc), "auswertung_medianA", SPilotStat.median(ra), "auswertung_medianC", SPilotStat.median(rc))); }
        t3d.add(STransfer.om("abbruchrateCgegenA_je_Zelle", rate, "paare", paare, "trainingHashGleich", gleich, "auswertungHashGleich", gleichEval, "transferHashGleich", gleichTransfer, "abbruchGekoppeltIdentisch", gekoppelt));
        int wach = 0; List<Object> wl = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> e : netze.entrySet()) { for (Object o : Json.liste(e.getValue().get("waechter"))) { wach++; wl.add(STransfer.om("netz", e.getKey(), "ausloesung", o)); } }
        boolean t4 = wach == 0;
        tore.put("zweck", "nur Bericht fuer S1-b; kein automatischer Schritt");
        tore.put("T1_medianGewinnanteil_jede_Zelle_ab_0_30", STransfer.om("erfuellt", t1, "zellen", t1d));
        tore.put("T2_Leistungsnaehe_keine_Aequivalenzaussage_absDiffMedianGewinnanteil_AB_und_AC_je_P_max_0_05", STransfer.om("erfuellt", t2, "je", t2d));
        tore.put("T3_Trainingsabbrueche_C_s_gleich_Plan_A_s+1_per_Hash", STransfer.om("erfuellt", t3, "pruefung", t3d));
        tore.put("T4_kein_Eingriff_des_Waechters", STransfer.om("erfuellt", t4, "ausloesungenGesamt", wach, "ausloesungen", wl));
        tore.put("alleErfuellt", t1 && t2 && t3 && t4);
        Map<String, Object> manip = new LinkedHashMap<>();
        for (String p : SPilotA.SCH) { Map<String, Object> je = new LinkedHashMap<>();
            for (String ab : new String[]{"training", "auswertung", "transfer"}) { Map<String, Object> mm = new LinkedHashMap<>();
                for (String k : new String[]{"abbrueche", "zustandAmAbbruch_E", "zustandAmAbbruch_V", "zustandAmAbbruch_H", "anteilAbbruecheMitErfuelltemAbbruchkriterium", "basisrateZufallsschritte", "korrelationAbbruchV_punktBiserial"}) {
                    double[] v = new double[SPilotA.NETZE]; for (int i = 0; i < v.length; i++) v[i] = hole(netze.get(SPilotA.name("C-" + p, SPilotA.SEED0 + i)), new String[]{"manipulation", ab, k});
                    mm.put(k, stat(v)); }
                je.put(ab, mm); }
            manip.put("C-" + p, je); }
        tore.put("berichtManipulationspruefungC", "nur Bericht, keine automatische Entscheidung: siehe manipulationspruefungC");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("manipulationspruefungC", manip);
        out.put("status", "Pilot S1-a Ergebnis (explorativ" + (voll ? "" : "; MINI-LAUF mit " + eps + " Episoden: nur Rauchtest, kein Pilotergebnis") + ")");
        out.put("hinweis", SPilotDef.HINWEIS); out.put("kriterien", STransfer.om("datei", "selbst/s1/pilot-a-kriterien.json", "sha256", kritSha, "entsprichtEingefrorenerKonstante", kritOk));
        out.put("transferDefinition", STransfer.om("datei", "selbst/s1/transfer-definition-v2.json", "sha256", SPilotDef.TRANSFER_V2_SHA));
        out.put("episodenJeNetz", eps); out.put("netze", netze.size()); out.put("zellen", zellen); out.put("tests", tests); out.put("tore", tore);
        double cpu = 0; for (Map<String, Object> n : netze.values()) cpu += num(n.get("sek")); out.put("rechenzeitSekundenSummeNetze", cpu);
        Path o = voll ? basis.resolve("selbst/s1/pilot-a-ergebnis.json") : dir.resolveSibling("ergebnis-test-eps" + eps + ".json");
        Path ot = voll ? basis.resolve("selbst/s1/pilot-a-zusammenfassung.txt") : dir.resolveSibling("zusammenfassung-test-eps" + eps + ".txt");
        Files.writeString(o, Json.schreibe(out), StandardCharsets.UTF_8);
        String txt = text(out, med, tests, kritOk); Files.writeString(ot, txt, StandardCharsets.UTF_8);
        System.out.println(txt); System.out.println("Geschrieben: " + o + " und " + ot);
        return 0;
    }

    static String f(double x) { return Double.isFinite(x) ? String.format(Locale.GERMANY, "%.3f", x) : "-"; }

    @SuppressWarnings("unchecked")
    static String text(Map<String, Object> out, Map<String, Double> med, List<Map<String, Object>> tests, boolean kritOk) {
        StringBuilder sb = new StringBuilder();
        sb.append(out.get("status")).append('\n').append(SPilotDef.HINWEIS).append('\n');
        sb.append("Kriterienfile unveraendert: ").append(kritOk ? "ja" : "NEIN (Pruefsumme weicht ab)").append("\n\n");
        sb.append("Median-Gewinnanteil je Zelle (Standardwelt, 10 Netze):\n");
        for (String p : SPilotA.SCH) sb.append(String.format(Locale.GERMANY, "  %s: A %s | B %s | C %s%n", p, f(med.get("A-" + p)), f(med.get("B-" + p)), f(med.get("C-" + p))));
        Map<String, Object> z = (Map<String, Object>) out.get("zellen");
        sb.append("\nMedian Abbruchrate Auswertung / Transfer, Median Ausweichindex Zufall / Regel (Transfer), Median Dornentreffer je Episode (Standard / Transfer):\n");
        for (String b : SPilotA.zellen()) {
            Map<String, Object> c = (Map<String, Object>) z.get(b);
            sb.append(String.format(Locale.GERMANY, "  %s: Abbruch %s / %s | Ausweichindex %s / %s | Dornen/Ep. %s / %s | Ruhe V %s%n", b, f(m(c, "std/abbruchrate")), f(m(c, "transfer/abbruchrate")), f(m(c, "transfer/ausweichindexZufall")), f(m(c, "transfer/ausweichindexRegel")),
                f(m(c, "std/dornentrefferJeEpisode")), f(m(c, "transfer/dornentrefferJeEpisode")), f(m(c, "std/ruheNachVerletzungV"))));
        }
        sb.append("\nManipulationspruefung C (Median ueber 10 Netze: Anteil Abbrueche mit erfuelltem A-Kriterium / Basisrate Zufallsschritte / Korrelation Abbruch-V):\n");
        Map<String, Object> mp = (Map<String, Object>) out.get("manipulationspruefungC");
        for (Map.Entry<String, Object> e : mp.entrySet()) { Map<String, Object> je = (Map<String, Object>) e.getValue();
            for (String ab : new String[]{"training", "auswertung", "transfer"}) { Map<String, Object> mm = (Map<String, Object>) je.get(ab);
                sb.append(String.format(Locale.GERMANY, "  %s %s: %s / %s / %s (E %s, V %s, H %s am Abbruch)%n", e.getKey(), ab, f(m(mm, "anteilAbbruecheMitErfuelltemAbbruchkriterium")), f(m(mm, "basisrateZufallsschritte")), f(m(mm, "korrelationAbbruchV_punktBiserial")), f(m(mm, "zustandAmAbbruch_E")), f(m(mm, "zustandAmAbbruch_V")), f(m(mm, "zustandAmAbbruch_H")))); } }
        sb.append("\nK2 (A gegen C) wird nur deskriptiv berichtet (abhaengige Paare, kein p-Wert, nicht in Holm); im Ergebnis-JSON je Kennzahl Mittel, Median, Differenzen je Seed und Bootstrap-KI.\n");
        int roh = 0; for (Map<String, Object> t : tests) { double p = (Double) t.get("pPermutation"); if (Double.isFinite(p) && p < 0.05) roh++; }
        sb.append("\nKontraste (explorativ): ").append(tests.size()).append(" Tests, davon p roh < 0,05: ").append(roh).append("; aufgelistet nur Holm-p < 0,10 (Mittel der gepaarten Differenz, Bootstrap-95-%-KI, p roh, p Holm):\n"); int n = 0;
        for (Map<String, Object> t : tests) { double ph = t.get("pHolm") instanceof Double d ? d : Double.NaN; if (Double.isFinite(ph) && ph < 0.10) { n++;
            double[] ki = (double[]) t.get("ki95Bootstrap");
            sb.append(String.format(Locale.GERMANY, "  %s/%s %s %s: Diff %s [%s; %s], p %s, Holm %s%n", t.get("familie"), t.get("welt"), t.get("kennzahl"), t.get("kontrast"), f((Double) t.get("mittelDifferenz")), f(ki[0]), f(ki[1]), f((Double) t.get("pPermutation")), f(ph))); } }
        if (n == 0) sb.append("  (keiner)\n");
        Map<String, Object> tore = (Map<String, Object>) out.get("tore");
        sb.append("\nTore fuer S1-b (nur Bericht, kein automatischer Schritt):\n");
        for (Map.Entry<String, Object> e : tore.entrySet()) if (e.getValue() instanceof Map) sb.append("  ").append(e.getKey()).append(": ").append(((Map<String, Object>) e.getValue()).get("erfuellt")).append('\n');
        sb.append("  alle erfuellt: ").append(tore.get("alleErfuellt")).append('\n');
        return sb.toString();
    }
    @SuppressWarnings("unchecked")
    static double m(Map<String, Object> zelle, String k) { return num(((Map<String, Object>) zelle.get(k)).get("median")); }
}
