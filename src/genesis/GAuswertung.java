package genesis;

import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.ToDoubleFunction;

/** Auswertung H1-H3 (Permutationstest ueber Laeufe, Holm ueber H1, H2a, H2b, H3; Bootstrap-KI) und Sekundaeres (nur beschreibend). Primaer: Kostenstufe niedrig. */
public final class GAuswertung {
    private GAuswertung() {}

    public static final String ERG_REL = "selbst/genesis/auswertung.json";

    static final class Run {
        int welt, modus, kosten; long seed; double[] finale; double[][] verlauf; Map<String, Object> test;
        double test(String b, String k) { Object o = Json.obj(test.get(b)).get(k); return o == null ? Double.NaN : ((Number) o).doubleValue(); }
    }

    static Map<String, Object> om(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    static List<Run> lade(Path dir) throws Exception {
        List<Run> l = new ArrayList<>();
        try (var st = Files.list(dir)) {
            List<Path> ps = new ArrayList<>(); st.filter(p -> p.toString().endsWith(".json")).forEach(ps::add); Collections.sort(ps);
            for (Path p : ps) {
                Map<String, Object> m = Json.obj(Json.lies(Files.readString(p, StandardCharsets.UTF_8))); Run r = new Run();
                r.welt = Arrays.asList(GK.WNAME).indexOf((String) m.get("welt")); r.modus = Arrays.asList(GK.MODUS).indexOf((String) m.get("modus")); r.kosten = Arrays.asList(GK.KNAME).indexOf((String) m.get("kosten"));
                r.seed = ((Number) m.get("seed")).longValue();
                List<Object> f = Json.liste(m.get("finale")); r.finale = new double[f.size()]; for (int i = 0; i < f.size(); i++) r.finale[i] = ((Number) f.get(i)).doubleValue();
                List<Object> v = Json.liste(m.get("verlauf")); r.verlauf = new double[v.size()][];
                for (int g = 0; g < v.size(); g++) { List<Object> z = Json.liste(v.get(g)); r.verlauf[g] = new double[z.size()]; for (int i = 0; i < z.size(); i++) r.verlauf[g][i] = ((Number) z.get(i)).doubleValue(); }
                r.test = Json.obj(m.get("test")); l.add(r);
            }
        }
        return l;
    }

    static List<Run> grp(List<Run> all, int welt, int modus, int kosten) { List<Run> l = new ArrayList<>(); for (Run r : all) if (r.welt == welt && r.modus == modus && r.kosten == kosten) l.add(r); return l; }
    static double[] v(List<Run> l, ToDoubleFunction<Run> f) { double[] x = new double[l.size()]; for (int i = 0; i < x.length; i++) x[i] = f.applyAsDouble(l.get(i)); return GStat.endlich(x); }
    static ToDoubleFunction<Run> gen(int k) { return r -> r.finale[k]; }
    static double ereignisweg(Run r) { return r.finale[GK.G_PAIN] + r.finale[GK.G_INFO]; }
    static double verlust(Run r, String ko) { return r.test("intakt", "dauer") - r.test(ko, "dauer"); }

    /** Ergebnis eines Vergleichs a > b. */
    static Map<String, Object> vergleich(String name, double[] a, double[] b, long seedOff) {
        Map<String, Object> m = new LinkedHashMap<>();
        double p = GStat.permZwei(a, b, GStat.PERM_N, GStat.PERM_SEED + seedOff); double[] ci = GStat.bootDiff(a, b, GStat.BOOT_SEED + seedOff, GStat.BOOT_N);
        m.put("vergleich", name); m.put("nA", a.length); m.put("nB", b.length); m.put("mittelA", a.length > 0 ? GStat.mean(a) : Double.NaN); m.put("mittelB", b.length > 0 ? GStat.mean(b) : Double.NaN);
        m.put("differenz", (a.length > 0 && b.length > 0) ? GStat.mean(a) - GStat.mean(b) : Double.NaN); m.put("ki95", ci); m.put("pEinseitigRoh", p);
        return m;
    }
    static double pmax(List<Map<String, Object>> l) { double p = 0; for (Map<String, Object> m : l) { double x = (Double) m.get("pEinseitigRoh"); if (Double.isNaN(x)) return Double.NaN; p = Math.max(p, x); } return p; }

    /** Die vier Vergleiche der gerichteten Hypothesen H1 und H2a: {W2, W3} Selektion gegen Drift (gleiche Welt) und gegen W4 (Selektion). */
    static List<Map<String, Object>> vierVergleiche(List<Run> all, int kosten, ToDoubleFunction<Run> f, String was) {
        List<Map<String, Object>> l = new ArrayList<>(); long off = 0;
        for (int w : new int[]{GK.W2, GK.W3}) {
            double[] s = v(grp(all, w, 0, kosten), f);
            l.add(vergleich(was + ": " + GK.WNAME[w] + " Selektion > " + GK.WNAME[w] + " Drift", s, v(grp(all, w, 1, kosten), f), off++));
            l.add(vergleich(was + ": " + GK.WNAME[w] + " Selektion > W4 Selektion", s, v(grp(all, GK.W4, 0, kosten), f), off++));
        }
        return l;
    }

    static Map<String, Object> hauptpruefungen(List<Run> all, int kosten) {
        Map<String, Object> out = new LinkedHashMap<>();
        // H1: funktionale Lernleistung im Leben (Rueckgang der Stichrate nach dem ersten Stich, Testwelten, intakte Endpopulation)
        List<Map<String, Object>> h1 = vierVergleiche(all, kosten, r -> r.test("intakt", "rueckgang"), "H1 Rueckgang");
        // H2a: Ereignisweg insgesamt (g_info + g_pain)
        List<Map<String, Object>> h2a = vierVergleiche(all, kosten, GAuswertung::ereignisweg, "H2a Ereignisweg");
        // H2b: ungerichtet, g_pain minus g_info je Lauf in W2 und W3 (Vorzeichen-Permutation, zweiseitig), Bonferroni ueber beide Welten
        List<Map<String, Object>> h2b = new ArrayList<>(); double pb = 1;
        for (int w : new int[]{GK.W2, GK.W3}) {
            double[] d = v(grp(all, w, 0, kosten), r -> r.finale[GK.G_PAIN] - r.finale[GK.G_INFO]);
            double p = GStat.permVorzeichen(d, GStat.PERM_N, GStat.PERM_SEED + 50 + w, true); double[] ci = GStat.bootMittel(d, GStat.BOOT_SEED + w, GStat.BOOT_N);
            Map<String, Object> m = new LinkedHashMap<>(); m.put("vergleich", "H2b g_pain - g_info in " + GK.WNAME[w]); m.put("n", d.length); m.put("mittelDifferenz", d.length > 0 ? GStat.mean(d) : Double.NaN); m.put("ki95", ci); m.put("pZweiseitigRoh", p); h2b.add(m);
            pb = Double.isNaN(p) ? Double.NaN : Math.min(pb, p);
        }
        double pH2b = Double.isNaN(pb) ? Double.NaN : Math.min(1.0, 2 * pb);
        // H3: Knockout der Lernrate in W2: Verlust > 0 und Verlust W2 > Verlust W1
        double[] l2 = v(grp(all, GK.W2, 0, kosten), r -> verlust(r, "gLr0")), l1 = v(grp(all, GK.W1, 0, kosten), r -> verlust(r, "gLr0"));
        Map<String, Object> h3a = new LinkedHashMap<>(); double p3a = GStat.permVorzeichen(l2, GStat.PERM_N, GStat.PERM_SEED + 60, false);
        h3a.put("vergleich", "H3 Verlust (Takte) durch g_lr = 0 in W2 groesser als 0"); h3a.put("n", l2.length); h3a.put("mittelVerlust", l2.length > 0 ? GStat.mean(l2) : Double.NaN); h3a.put("ki95", GStat.bootMittel(l2, GStat.BOOT_SEED + 60, GStat.BOOT_N)); h3a.put("pEinseitigRoh", p3a);
        Map<String, Object> h3b = vergleich("H3 Verlust W2 > Verlust W1", l2, l1, 61);
        double pH3 = Math.max(p3a, (Double) h3b.get("pEinseitigRoh"));
        double[] rel = v(grp(all, GK.W2, 0, kosten), r -> verlust(r, "gLr0") / r.test("intakt", "dauer"));
        double[] rest = v(grp(all, GK.W2, 0, kosten), r -> { double d = verlust(r, "gLr0"); return d > 0 ? (r.test("wiederhergestellt", "dauer") - r.test("gLr0", "dauer")) / d : Double.NaN; });
        double pH1 = pmax(h1), pH2a = pmax(h2a);
        double[] ph = {pH1, pH2a, pH2b, pH3}, adj = GStat.holm(ph);
        out.put("kostenstufe", GK.KNAME[kosten]);
        out.put("H1", om("teile", h1, "pRoh_max", pH1, "pHolm", adj[0]));
        out.put("H2a", om("teile", h2a, "pRoh_max", pH2a, "pHolm", adj[1]));
        out.put("H2b", om("teile", h2b, "pRoh_BonferroniZweiWelten", pH2b, "pHolm", adj[2]));
        Map<String, Object> m3 = new LinkedHashMap<>(); m3.put("teile", List.of(h3a, h3b)); m3.put("pRoh_max", pH3); m3.put("pHolm", adj[3]);
        m3.put("relativerVerlustW2", rel.length > 0 ? GStat.mean(rel) : Double.NaN); m3.put("wiederherstellungAnteilW2_beschreibend", rest.length > 0 ? GStat.mean(rest) : Double.NaN);
        out.put("H3", m3);
        return out;
    }

    static Map<String, Object> sekundaer(List<Run> all) {
        Map<String, Object> s = new LinkedHashMap<>(); int K = 1;
        s.put("beschreibung", "Nur beschreibend (Mittelwerte, Bootstrap-KI, keine Tests, keine Holm-Korrektur).");
        // g_reflex W1 gegen W2
        s.put("gReflexW1gegenW2", vergleichB("g_reflex W1 - W2 (Selektion)", v(grp(all, 1, 0, K), gen(GK.G_REFLEX)), v(grp(all, 2, 0, K), gen(GK.G_REFLEX)), 70));
        // Gene in W0 gegen Drift
        Map<String, Object> w0 = new LinkedHashMap<>();
        for (int k = 0; k < GK.NG; k++) w0.put(GK.GNAME[k], vergleichB(GK.GNAME[k] + " W0 Selektion - W0 Drift", v(grp(all, 0, 0, K), gen(k)), v(grp(all, 0, 1, K), gen(k)), 80 + k));
        s.put("geneW0", w0);
        // gekoppelter Schmerz, Knockouts des Ereignisweges
        Map<String, Object> ko = new LinkedHashMap<>();
        for (int w = 1; w < GK.NWELT; w++) {
            List<Run> g = grp(all, w, 0, K); Map<String, Object> m = new LinkedHashMap<>();
            for (String b : new String[]{"gLr0", "gInfo0", "gPain0", "gekoppelt"}) { double[] x = v(g, r -> verlust(r, b)); m.put("verlustTakte_" + b, x.length > 0 ? GStat.mean(x) : Double.NaN); }
            double[] ri = v(g, r -> r.test("intakt", "rueckgang")), rg = v(g, r -> r.test("gekoppelt", "rueckgang"));
            m.put("rueckgangIntakt", ri.length > 0 ? GStat.mean(ri) : Double.NaN); m.put("rueckgangGekoppelt", rg.length > 0 ? GStat.mean(rg) : Double.NaN);
            ko.put(GK.WNAME[w], m);
        }
        s.put("knockoutsKostenNiedrig", ko);
        // Baldwin-Verlauf: Median ueber Laeufe von g_lr (und g_info, g_pain) je Generation in W1 und W2
        Map<String, Object> bw = new LinkedHashMap<>();
        for (int w : new int[]{1, 2}) { Map<String, Object> m = new LinkedHashMap<>(); for (int k : new int[]{GK.G_LR, GK.G_INFO, GK.G_PAIN}) { List<Double> z = new ArrayList<>(); List<Run> g = grp(all, w, 0, K); for (int gn = 0; gn < GK.GENS; gn += 10) { final int gg = gn; z.add(GStat.median(v(g, r -> r.verlauf[gg][k]))); } m.put(GK.GNAME[k] + "_alle10Generationen", z); } bw.put(GK.WNAME[w], m); }
        s.put("baldwinVerlauf", bw);
        // Kostenstufen: Endwerte W2 und W3
        Map<String, Object> ks = new LinkedHashMap<>();
        for (int w : new int[]{1, 2, 3, 4}) for (int k = 0; k < 3; k++) { Map<String, Object> m = new LinkedHashMap<>(); List<Run> g = grp(all, w, 0, k); for (int j = 0; j < GK.NG; j++) { double[] x = v(g, gen(j)); m.put(GK.GNAME[j], x.length > 0 ? GStat.mean(x) : Double.NaN); } double[] rr = v(g, r -> r.test("intakt", "rueckgang")); m.put("rueckgangIntakt", rr.length > 0 ? GStat.mean(rr) : Double.NaN); m.put("n", g.size()); ks.put(GK.WNAME[w] + "-" + GK.KNAME[k], m); }
        s.put("kostenstufenEndwerteSelektion", ks);
        // Wiederholte Evolution ohne Gedaechtnis gegen Evolution mit Gedaechtnis (Lebensdauer auf Testwelten)
        Map<String, Object> og = new LinkedHashMap<>();
        for (int w = 1; w < GK.NWELT; w++) og.put(GK.WNAME[w], vergleichB("Test-Lebensdauer mit Gedaechtnis - ohne Gedaechtnis (Kosten niedrig)", v(grp(all, w, 0, K), r -> r.test("intakt", "dauer")), v(grp(all, w, 2, K), r -> r.test("intakt", "dauer")), 90 + w));
        s.put("evolutionOhneGedaechtnis", og);
        // Drift-Referenz: Endwerte der Gene
        Map<String, Object> dr = new LinkedHashMap<>();
        for (int w = 0; w < GK.NWELT; w++) { Map<String, Object> m = new LinkedHashMap<>(); for (int j = 0; j < GK.NG; j++) { double[] x = v(grp(all, w, 1, K), gen(j)); m.put(GK.GNAME[j], x.length > 0 ? new double[]{GStat.median(x), GStat.mean(x)} : new double[]{Double.NaN, Double.NaN}); } dr.put(GK.WNAME[w], m); }
        s.put("driftReferenzEndwerte_medianMittel", dr);
        return s;
    }

    static Map<String, Object> vergleichB(String name, double[] a, double[] b, long off) {
        Map<String, Object> m = new LinkedHashMap<>(); m.put("vergleich", name); m.put("nA", a.length); m.put("nB", b.length);
        m.put("mittelA", a.length > 0 ? GStat.mean(a) : Double.NaN); m.put("mittelB", b.length > 0 ? GStat.mean(b) : Double.NaN);
        m.put("differenz", (a.length > 0 && b.length > 0) ? GStat.mean(a) - GStat.mean(b) : Double.NaN); m.put("ki95", GStat.bootDiff(a, b, GStat.BOOT_SEED + off, GStat.BOOT_N)); return m;
    }

    @SuppressWarnings("unchecked")
    static void text(Map<String, Object> h, StringBuilder sb) {
        for (String k : new String[]{"H1", "H2a", "H2b", "H3"}) {
            Map<String, Object> m = (Map<String, Object>) h.get(k);
            sb.append(String.format("%s: Holm-p = %s%n", k, f(m.get("pHolm"))));
            for (Map<String, Object> t : (List<Map<String, Object>>) m.get("teile")) {
                sb.append(String.format("   %s | Diff/Mittel %s, KI %s | roh-p %s%n", t.get("vergleich"), f(t.containsKey("differenz") ? t.get("differenz") : t.containsKey("mittelDifferenz") ? t.get("mittelDifferenz") : t.get("mittelVerlust")), Arrays.toString((double[]) t.get("ki95")), f(t.containsKey("pEinseitigRoh") ? t.get("pEinseitigRoh") : t.get("pZweiseitigRoh"))));
            }
        }
    }
    static String f(Object o) { return o == null ? "-" : String.format("%.4f", ((Number) o).doubleValue()); }

    public static int main(Path basis) throws Exception {
        if (!GDef.pruefe(basis)) return 1;
        Path dir = basis.resolve(GLauf.CACHE_REL); if (!Files.isDirectory(dir)) { System.out.println("Keine Laeufe gefunden (" + GLauf.CACHE_REL + ")."); return 1; }
        List<Run> all = lade(dir); int soll = GLauf.warteschlange().size();
        Map<String, Object> erg = new LinkedHashMap<>();
        erg.put("definitionSha256", GDef.SHA); erg.put("laeufeGeladen", all.size()); erg.put("laeufeSoll", soll);
        erg.put("hinweis", "Primaer Kostenstufe niedrig; Holm ueber H1, H2a, H2b, H3. " + GDef.GRENZE);
        if (all.size() < soll) erg.put("warnung", "Unvollstaendig: " + all.size() + " von " + soll + " Laeufen. Keine endgueltige Auswertung.");
        erg.put("primaer", hauptpruefungen(all, 1));
        Map<String, Object> sens = new LinkedHashMap<>(); sens.put("beschreibung", "Sensitivitaet: dieselben Pruefungen bei Kosten null und hoch, nur beschreibend (rohe p, ohne Bestaetigungsanspruch).");
        sens.put("kostenNull", hauptpruefungen(all, 0)); sens.put("kostenHoch", hauptpruefungen(all, 2)); erg.put("sensitivitaet", sens);
        erg.put("sekundaer", sekundaer(all));
        Path f = basis.resolve(ERG_REL); Files.createDirectories(f.getParent()); Files.writeString(f, Json.schreibe(erg), StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder("GENESIS-1 Auswertung (" + all.size() + " von " + soll + " Laeufen), primaer Kostenstufe niedrig\n");
        text(hauptpruefungen(all, 1), sb); sb.append(GDef.GRENZE).append('\n');
        System.out.print(sb); System.out.println("Geschrieben: " + ERG_REL);
        return 0;
    }
}
