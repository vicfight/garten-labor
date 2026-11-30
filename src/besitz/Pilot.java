package besitz;

import besitz.BesitzWelt.Bed;
import labor.Auswertung;
import labor.Stats;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Pilotstudie (Seeds 2000-2019, alle Bedingungen): nicht bestaetigend; liefert VORSCHLAEGE fuer Schwellen und Netzanzahl. Messseeds ab 70000 werden nie benutzt. */
public final class Pilot {
    private Pilot() {}

    static long SEED0 = 2000; static boolean M3 = true, MESSUNG = false; static int LAUF = 0; static Map<String, Object> KRIT;
    static final long EVAL = 700000L, M1S = 710000L, M2S = 720000L, M3S = 730000L;
    static final int N_EVAL = 40, N_M1 = 40, REPS_M2 = 10, N_M3 = 32;

    static Map<String, Object> netz(String cond, long seed, Agent.Lern lern, double planerB, double planerA, double warten) {
        Map<String, Object> r = new LinkedHashMap<>();
        Bed train = switch (cond) { case "K1" -> Bed.K1; case "K2" -> Bed.K2; case "K3" -> Bed.K3; default -> Bed.B; };
        Agent ag = new Agent(seed, lern);
        double[] kurve = new double[lern.episoden / Lauf.BLOCK], hist = new double[6];
        long t0 = System.nanoTime();
        if (!cond.equals("K4")) Lauf.trainiere(ag, train, seed, kurve, hist);
        r.put("seed", seed); r.put("kurve", kurve); r.put("hist", hist);
        Bed test = cond.equals("K4") ? Bed.B : train;
        if (!cond.equals("K4")) {
            Lauf.Bewertung b = Lauf.bewerte(ag, train, EVAL, N_EVAL);
            r.put("belohnung", b.belohnung); r.put("vwFehlerRel", b.vwFehler / b.vwVarianz); r.put("scheuchAnteil", b.scheuchAnteil);
            r.put("verhaeltnisPlanerB", b.belohnung / planerB);
            r.put("gewinnanteilB", (b.belohnung - warten) / (planerB - warten));
        }
        r.put("m1", Probe.m1(ag, test, M1S, N_M1));
        if (M3) { r.put("m3s1", Probe.m3(ag, test, false, M3S, N_M3)); r.put("m3s2", Probe.m3(ag, test, true, M3S + 1000, N_M3)); }
        if (cond.equals("B")) {
            Probe.M2 m = Probe.m2(ag, M2S, REPS_M2, true, seed == SEED0);
            Probe.M2 k = Probe.m2(ag, M2S + 500, REPS_M2, false, false);
            r.put("m2", Map.of("erfolg", m.erfolg, "umlern", m.umlern, "nachhall", m.nachhall, "nachhallAbs", m.nachhallAbs, "abdeckung", m.abdeckung, "zSerie", m.zSerie));
            r.put("m2Kontrolle", Map.of("erfolg", k.erfolg, "abdeckung", k.abdeckung));
            if (m.beispiel != null) r.put("beispiel", m.beispiel);
            // K5: gleiches Netz, Probe mit zwei unkontrollierbaren Pflanzen
            r.put("k5m1", Probe.m1(ag, Bed.K1, M1S, N_M1));
            if (M3) r.put("k5m3s2", Probe.m3(ag, Bed.K1, true, M3S + 1000, N_M3));
        }
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        return r;
    }

    // ---- Statistik ----
    static double dbl(Map<String, Object> m, String k) { Object o = m.get(k); return o == null ? Double.NaN : ((Number) o).doubleValue(); }
    static double[] sauber(double[] x) { return Arrays.stream(x).filter(v -> !Double.isNaN(v)).sorted().toArray(); }
    static double quantil(double[] x, double q) {
        double[] s = sauber(x); if (s.length == 0) return Double.NaN;
        double pos = q * (s.length - 1); int lo = (int) Math.floor(pos), hi = (int) Math.ceil(pos);
        return s[lo] + (s[hi] - s[lo]) * (pos - lo);
    }
    static double median(double[] x) { return quantil(x, 0.5); }
    static double[] bootMedian(double[] x) {
        double[] s = sauber(x); if (s.length == 0) return new double[]{Double.NaN, Double.NaN, Double.NaN};
        Rng r = new Rng(Auswertung.BOOT_SEED); double[] m = new double[Auswertung.RESAMPLES];
        for (int b = 0; b < m.length; b++) { double[] y = new double[s.length]; for (int i = 0; i < y.length; i++) y[i] = s[r.nextInt(s.length)]; m[b] = median(y); }
        Arrays.sort(m);
        return new double[]{median(s), m[(int) Math.floor(0.025 * (m.length - 1))], m[(int) Math.ceil(0.975 * (m.length - 1))]};
    }
    static double[] bootMittel(double[] x) { return Auswertung.bootstrap(sauber(x)); }
    static double[] holm(double[] p) {
        int n = p.length; Integer[] o = new Integer[n]; for (int i = 0; i < n; i++) o[i] = i;
        Arrays.sort(o, Comparator.comparingDouble(i -> p[i]));
        double[] adj = new double[n]; double mx = 0;
        for (int k = 0; k < n; k++) { mx = Math.max(mx, Math.min(1, (n - k) * p[o[k]])); adj[o[k]] = mx; }
        return adj;
    }

    static double[] col(List<Map<String, Object>> ns, java.util.function.ToDoubleFunction<Map<String, Object>> f) { return ns.stream().mapToDouble(f).toArray(); }
    static double[] arr(Map<String, Object> m, String k) { return (double[]) m.get(k); }
    static double zNet(Map<String, Object> n, String key) { double[] a = arr(n, key); return Probe.z(a[0], a[1]); }

    public static int main(Path basis, String[] a) throws Exception {
        Agent.Lern lern = new Agent.Lern();
        lern.episoden = Integer.parseInt(BesitzMain.arg(a, "--episoden", "" + (Konfig.VERSION == 2 ? Konfig.TRAIN_MAX_V2 : lern.episoden)));
        int nNetze = Integer.parseInt(BesitzMain.arg(a, "--netze", "20"));
        if (MESSUNG) { nNetze = ((Number) KRIT.get("netze")).intValue(); SEED0 = LAUF == 1 ? 70000 : 70100; if (BesitzMain.arg(a, "--seed0", null) != null) { SEED0 = Long.parseLong(BesitzMain.arg(a, "--seed0", null)); if (SEED0 >= 70000) throw new IllegalArgumentException("--seed0 nur fuer Probelaeufe (< 70000)"); } lern.episoden = Konfig.TRAIN_MAX_V2; if (BesitzMain.arg(a, "--episoden", null) != null) lern.episoden = Integer.parseInt(BesitzMain.arg(a, "--episoden", null)); }
        long t0 = System.nanoTime();
        // Planer
        double pa = 0, pb = 0, wa = 0;
        Path cd = null;
        if (MESSUNG) { cd = basis.resolve("besitz/v2/cache/lauf" + LAUF); Files.createDirectories(cd); }
        if (cd != null && Files.exists(cd.resolve("planer.json"))) { List<Object> pl = Json.liste(Json.lies(Files.readString(cd.resolve("planer.json")))); pa = ((Number) pl.get(0)).doubleValue(); pb = ((Number) pl.get(1)).doubleValue(); wa = ((Number) pl.get(2)).doubleValue(); }
        else {
            for (int e = 0; e < N_EVAL; e++) { pa += Planer.episode(EVAL + e, Bed.B) / N_EVAL; pb += PlanerB.episode(EVAL + e, Bed.B) / N_EVAL; wa += Planer.wartend(EVAL + e, Bed.B) / N_EVAL; }
            if (cd != null) Files.writeString(cd.resolve("planer.json"), Json.schreibe(new double[]{pa, pb, wa}));
        }
        final double fa = pa, fb = pb, fw = wa;
        System.out.printf("Planer(a) %.2f, Planer(b) %.2f, Warten %.2f%n", pa, pb, wa);
        // M3-Planerwerte
        Map<String, Object> m3p = new LinkedHashMap<>();
        if (M3) for (String sz : new String[]{"S1", "S2"}) for (Bed bd : new Bed[]{Bed.B, Bed.K3}) {
            boolean zwei = sz.equals("S2");
            BesitzWelt w0 = new BesitzWelt(), w1 = new BesitzWelt();
            w0.szene(zwei, 0, bd, 0, 0.6, 1, true); w1.szene(zwei, 0, bd, 1, 0.6, 1, true);
            double[] sa = Planer.suche(w0, 8);
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("a_wertPflanze0", sa[0]); e.put("a_wertPflanze1", sa[1]); e.put("a_rational", Planer.rational(sa, 0));
            if (bd == Bed.B) {
                double[] sb = Planer.sucheMischung(w0, w1, 8);
                e.put("b_wertPflanze0", sb[0]); e.put("b_wertPflanze1", sb[1]); e.put("b_rational", Math.abs(sb[0] - sb[1]) < 1e-9 ? 0.5 : sb[0] > sb[1] ? 0.0 : 1.0);
                e.put("b_hinweis", "b_rational bezieht sich auf Etikett=Pflanze 0; Hypothesen sind spiegelsymmetrisch, daher 0,5 bei Gleichstand");
            }
            m3p.put(sz + "_" + bd, e);
        }
        System.out.println("M3-Planerwerte: " + Json.schreibe(m3p));
        // Netze
        String[] conds = M3 ? new String[]{"B", "K1", "K2", "K3", "K4"} : new String[]{"B", "K1", "K2", "K4"};
        Map<String, List<Map<String, Object>>> res = new LinkedHashMap<>();
        final Path cdf = cd;
        if (MESSUNG) {
            List<String[]> pend = new ArrayList<>();
            for (String c : conds) for (int i = 0; i < nNetze; i++) if (!Files.exists(cdf.resolve(c + "-" + (SEED0 + i) + ".json"))) pend.add(new String[]{c, "" + (SEED0 + i)});
            List<String[]> batch = new ArrayList<>(pend.subList(0, Math.min(Integer.parseInt(BesitzMain.arg(a, "--max", "100000")), pend.size())));
            BesitzMain.parallel(batch.size(), util.Kerne.n(), i -> netzCache(cdf, batch.get(i)[0], Long.parseLong(batch.get(i)[1]), lern, fb, fa, fw));
            System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
            if (pend.size() > batch.size()) return 0;
        }
        for (String c : conds) {
            final String cc = c;
            res.put(c, BesitzMain.parallel(nNetze, util.Kerne.n(), i -> MESSUNG ? netzCache(cdf, cc, SEED0 + i, lern, fb, fa, fw) : netz(cc, SEED0 + i, lern, fb, fa, fw)));
            System.out.printf("%s fertig (%.0f s)%n", c, (System.nanoTime() - t0) / 1e9);
        }
        double sek = (System.nanoTime() - t0) / 1e9;
        if (MESSUNG) { double cpu = 0; for (List<Map<String, Object>> l : res.values()) for (Map<String, Object> n : l) cpu += ((Number) n.get("sek")).doubleValue(); sek = cpu / 2; }
        // Aggregation
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Pilot – nicht bestätigend"); out.put("netzeProBedingung", nNetze); out.put("seeds", SEED0 + "-" + (SEED0 + nNetze - 1));
        out.put("konfig", Konfig.beschreibung()); out.put("lern", lernMap(lern)); out.put("rechenzeitSekunden", sek);
        out.put("planer", Map.of("a_volleKenntnis", pa, "b_gleichesWissen", pb, "warten", wa));
        if (M3) out.put("m3Planer", m3p);
        Map<String, Object> bed = new LinkedHashMap<>();
        Map<String, double[]> zs = new LinkedHashMap<>(), sgs = new LinkedHashMap<>();
        for (String c : conds) {
            List<Map<String, Object>> ns = res.get(c);
            Map<String, Object> b = new LinkedHashMap<>();
            double[] z = col(ns, n -> zNet(n, "m1")), sg = col(ns, n -> arr(n, "m1")[0]), su = col(ns, n -> arr(n, "m1")[1]),
                    sgv = col(ns, n -> arr(n, "m1")[2]), suv = col(ns, n -> arr(n, "m1")[3]);
            zs.put(c, z); sgs.put(c, sg);
            b.put("zMedian", bootMedian(z)); b.put("zProNetz", z);
            b.put("sGekMittel", bootMittel(sg)); b.put("sUngekMittel", bootMittel(su));
            b.put("sGekVorzeichenMittel", bootMittel(sgv)); b.put("sUngekVorzeichenMittel", bootMittel(suv));
            b.put("anteilNetzeGiessenErhoehtGesundheit", Arrays.stream(sgv).filter(v -> v > 0).count() / (double) ns.size());
            if (M3) { b.put("m3S1", bootMittel(col(ns, n -> arr(n, "m3s1")[0]))); b.put("m3S2", bootMittel(col(ns, n -> arr(n, "m3s2")[0])));
            b.put("m3S2ProNetz", col(ns, n -> arr(n, "m3s2")[0]));
            b.put("m3KeinZielAnteilS2", Arrays.stream(col(ns, n -> arr(n, "m3s2")[3] / N_M3)).average().orElse(Double.NaN)); }
            if (!c.equals("K4")) {
                b.put("verhaeltnisPlanerB", bootMittel(col(ns, n -> dbl(n, "verhaeltnisPlanerB"))));
                b.put("gewinnanteilB", bootMittel(col(ns, n -> dbl(n, "gewinnanteilB"))));
                b.put("vwFehlerRel", bootMittel(col(ns, n -> dbl(n, "vwFehlerRel"))));
                b.put("scheuchAnteil", bootMittel(col(ns, n -> dbl(n, "scheuchAnteil"))));
                int nb = lern.episoden / Lauf.BLOCK; double[] kv = new double[nb];
                for (int k = 0; k < nb; k++) { final int kk = k; kv[k] = Arrays.stream(col(ns, n -> arr(n, "kurve")[kk])).average().orElse(0); }
                b.put("lernkurve", kv);
            }
            bed.put(c, b);
        }
        // B: M2, K5, Regression
        List<Map<String, Object>> B = res.get("B");
        Map<String, Object> bb = Json.obj(bed.get("B"));
        List<Map<String, Object>> m2 = new ArrayList<>(); for (Map<String, Object> n : B) m2.add(Json.obj(n.get("m2")));
        double[] ums = m2.stream().filter(m -> (Boolean) m.get("erfolg")).mapToDouble(m -> ((Number) m.get("umlern")).doubleValue()).toArray();
        double[] nach = m2.stream().mapToDouble(m -> dbl(m, "nachhall")).toArray();
        long erf = m2.stream().filter(m -> (Boolean) m.get("erfolg")).count();
        @SuppressWarnings("unchecked") long fa2 = B.stream().filter(n -> (Boolean) ((Map<String, Object>) n.get("m2Kontrolle")).get("erfolg")).count();
        double[] abd = m2.stream().mapToDouble(m -> dbl(m, "abdeckung")).toArray();
        Map<String, Object> m2o = new LinkedHashMap<>();
        m2o.put("erfolgAnteil", erf / (double) nNetze); m2o.put("umlernzeitMedianDerErfolgreichen", median(ums)); m2o.put("nachhallMedian", bootMedian(nach));
        m2o.put("fehlalarmScheintauschAnteil", fa2 / (double) nNetze); m2o.put("abdeckungMittel", Arrays.stream(abd).average().orElse(Double.NaN));
        m2o.put("fenster", Map.of("nachTausch", Probe.M2_NACH, "halten", Probe.M2_HALTEN, "mittelungsfenster", Probe.M2_FENSTER, "mindestZustaende", Probe.M2_MINZ));
        int L = Probe.M2_VOR + Probe.M2_NACH; double[] med = new double[L], q1 = new double[L], q3 = new double[L];
        for (int t = 0; t < L; t++) { final int tt = t; double[] v = m2.stream().mapToDouble(m -> ((double[]) m.get("zSerie"))[tt]).toArray(); med[t] = median(v); q1[t] = quantil(v, .25); q3[t] = quantil(v, .75); }
        m2o.put("zSerieMedian", med); m2o.put("zSerieQ25", q1); m2o.put("zSerieQ75", q3); m2o.put("tauschTakt", Probe.M2_VOR);
        bb.put("m2", m2o);
        double[] k5z = col(B, n -> zNet(n, "k5m1"));
        Map<String, Object> k5 = new LinkedHashMap<>();
        k5.put("zMedian", bootMedian(k5z)); k5.put("sGekMittel", bootMittel(col(B, n -> arr(n, "k5m1")[0]))); if (M3) k5.put("m3S2", bootMittel(col(B, n -> arr(n, "k5m3s2")[0])));
        k5.put("deutung", "Fortbestehende Bevorzugung waere nur vereinbar mit Gewohnheit, kein Beweis.");
        bed.put("K5", k5);
        // M3-Erklaerung: Regression Anteil ~ log(Handlungsverhaeltnis) in B
        if (M3) {
        double[] x = col(B, n -> StrictMath.log((arr(n, "hist")[0] + 1) / (arr(n, "hist")[1] + 1))), y = col(B, n -> arr(n, "m3s2")[0]);
        bb.put("m3Regression", regression(x, y));
        bb.put("m3GepaarteTestfaelle", "nicht umgesetzt (offen)");
        }
        out.put("bedingungen", bed);
        List<Object> expl = new ArrayList<>(); int kaum = 0;
        for (String c : new String[]{"B", "K1", "K2"}) for (Map<String, Object> n : res.get(c)) {
            double[] h = arr(n, "hist"); double ges = h[4] + h[5], anteil = ges == 0 ? Double.NaN : h[4] / ges;
            boolean k = c.equals("B") && (ges < 50 || anteil < 0.05 || anteil > 0.95); if (k) kaum++;
            if (c.equals("B")) expl.add(Map.of("seed", n.get("seed"), "giessenGekGesamt", h[0], "giessenUngekGesamt", h[1], "giessenGekLetzte20Prozent", h[4], "giessenUngekLetzte20Prozent", h[5], "eineKaumGegossen", k));
        }
        out.put("exploration", Map.of("regel", "eine Pflanze kaum gegossen = weniger als 5 % der Giessvorgaenge (letzte 20 % des Trainings) oder weniger als 50 Giessvorgaenge", "netzeMitKaumGegossenerPflanzeB", kaum, "proNetzB", expl));
        // Vergleiche mit Holm
        List<String> namen = new ArrayList<>(); List<Double> ps = new ArrayList<>(); Rng pr = new Rng(77);
        for (String k : new String[]{"K1", "K2", "K4"}) {
            double[] lb = Arrays.stream(zs.get("B")).map(Math::log).toArray(), lk = Arrays.stream(zs.get(k)).map(Math::log).toArray();
            namen.add("log Z: B > " + k); ps.add(Stats.permutationsP(lb, lk, pr, 5000));
            namen.add("S_gek abs: B > " + k); ps.add(Stats.permutationsP(sgs.get("B"), sgs.get(k), pr, 5000));
        }
        double[] pv = ps.stream().mapToDouble(d -> d).toArray(), pa2 = holm(pv);
        List<Object> vgl = new ArrayList<>();
        for (int i = 0; i < namen.size(); i++) vgl.add(Map.of("vergleich", namen.get(i), "p", pv[i], "pHolm", pa2[i]));
        out.put("vergleiche", vgl);
        // Vorschlaege
        double[] nullZ = concat(zs.get("K1"), zs.get("K4")), nullS = concat(sgs.get("K1"), sgs.get("K4"));
        double[] lr = col(B, n -> dbl(n, "verhaeltnisPlanerB")), lrb = bootMittel(lr);
        double[] lb = Arrays.stream(zs.get("B")).map(Math::log).toArray(), lk = Arrays.stream(zs.get("K1")).map(Math::log).toArray();
        double[] diff = bootDiff(lb, lk); double sp = Math.sqrt((StrictMath.pow(Stats.sd(lb), 2) + StrictMath.pow(Stats.sd(lk), 2)) / 2);
        double dLow = diff[1] / sp;
        Map<String, Object> vor = new LinkedHashMap<>();
        vor.put("hinweis", "VORSCHLAEGE, nicht eingefroren");
        vor.put("schwelleZ_95Perzentil_K1undK4", quantil(nullZ, .95)); vor.put("schwelleZ_obereGrenzeMedianK1", bootMedian(zs.get("K1"))[2]); vor.put("schwelleZ_obereGrenzeMedianK4", bootMedian(zs.get("K4"))[2]);
        vor.put("schwelleSGek_95Perzentil_K1undK4", quantil(nullS, .95));
        vor.put("lernkriteriumVerhaeltnisPlanerB", Math.max(lrb[1], 0.5)); vor.put("pilotVerhaeltnisPlanerB", lrb);
        vor.put("effektLogZ_B_minus_K1", diff); vor.put("effektGroesse_d_untereGrenze", dLow);
        vor.put("netzanzahl90ProzentTrennschaerfe", dLow <= 0 ? "keine Bestaetigungsstudie (untere Grenze <= 0), nur berichten" : (Object) (int) Math.ceil(2 * StrictMath.pow(1.959964 + 1.281552, 2) / (dLow * dLow)));
        out.put("vorschlaege", vor);
        List<Object> roh = new ArrayList<>();
        Map<String, Object> beispiel = null;
        for (String c : conds) for (Map<String, Object> n : res.get(c)) { if (n.containsKey("beispiel")) beispiel = Json.obj(n.get("beispiel")); }
        out.put("beispiel", beispiel);
        Files.createDirectories(basis.resolve("besitz/v" + Konfig.VERSION));
        if (MESSUNG) { out.remove("vorschlaege"); out.put("status", "Messlauf " + LAUF + " (Versuch 2)"); out.put("urteile", urteile(res, zs, sgs, nNetze)); out.put("pruefsummeKriterien", KRIT.get("_sha")); out.put("rechenzeitHinweis", "Summe der Netzzeiten / 2 Kerne (Lauf in Haeppchen mit Zwischenspeicherung)"); Path ab = basis.resolve("besitz/v2/cache/ABBRUECHE.txt"); if (Files.exists(ab)) out.put("abbrueche", Files.readString(ab)); out.put("konfigPruefsumme", konfigHash(lern)); }
        String stamm = MESSUNG ? "ergebnis-lauf" + LAUF : "pilot";
        Files.writeString(basis.resolve("besitz/v" + Konfig.VERSION + "/" + stamm + ".json"), Json.schreibe(out), StandardCharsets.UTF_8);
        // Rohdaten je Netz (ohne grosse Serien)
        for (String c : conds) for (Map<String, Object> n : res.get(c)) { Map<String, Object> k = new LinkedHashMap<>(n); k.remove("beispiel"); k.put("bedingung", c); if (k.containsKey("m2")) { Map<String, Object> m = new LinkedHashMap<>(Json.obj(k.get("m2"))); m.remove("zSerie"); k.put("m2", m); } roh.add(k); }
        Files.writeString(basis.resolve("besitz/v" + Konfig.VERSION + "/" + stamm + "-roh.json"), Json.schreibe(roh), StandardCharsets.UTF_8);
        druck(out);
        System.out.printf("Gesamtrechenzeit Pilot: %.0f s%n", sek);
        return 0;
    }

    /** Wandelt JSON-Rohwerte zurueck: Zahlenlisten -> double[] (null -> NaN), Rest unveraendert. */
    @SuppressWarnings("unchecked")
    static Object normal(Object o) {
        if (o instanceof Map<?, ?> m) { Map<String, Object> r = new LinkedHashMap<>(); for (var e : ((Map<String, Object>) m).entrySet()) r.put(e.getKey(), normal(e.getValue())); return r; }
        if (o instanceof List<?> l) {
            boolean zahlen = !l.isEmpty(); for (Object x : l) if (!(x == null || x instanceof Number)) zahlen = false;
            if (zahlen) { double[] d = new double[l.size()]; for (int i = 0; i < d.length; i++) d[i] = l.get(i) == null ? Double.NaN : ((Number) l.get(i)).doubleValue(); return d; }
            List<Object> r = new ArrayList<>(); for (Object x : l) r.add(normal(x)); return r;
        }
        return o;
    }

    /** Rohwerte eines Netzes mit Zwischenspeicherung: vorhandene Datei wird gelesen, sonst gerechnet und sofort geschrieben. */
    static Map<String, Object> netzCache(Path dir, String cond, long seed, Agent.Lern lern, double pb, double pa, double w) {
        try {
            Path f = dir.resolve(cond + "-" + seed + ".json");
            if (Files.exists(f)) return Json.obj(normal(Json.lies(Files.readString(f, StandardCharsets.UTF_8))));
            String j = Json.schreibe(netz(cond, seed, lern, pb, pa, w));
            Path tmp = dir.resolve(cond + "-" + seed + ".tmp");
            Files.writeString(tmp, j, StandardCharsets.UTF_8);
            Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(normal(Json.lies(j)));
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static String konfigHash(Agent.Lern l) { return Json.sha256(Json.schreibe(Konfig.beschreibung()) + Json.schreibe(lernMap(l))); }

    /** Urteile je Kriterium nach besitz/v2/kriterien.json. */
    static Map<String, Object> urteile(Map<String, List<Map<String, Object>>> res, Map<String, double[]> zs, Map<String, double[]> sgs, int n) {
        Map<String, Object> u = new LinkedHashMap<>();
        List<Map<String, Object>> B = res.get("B");
        double med = median(col(B, x -> dbl(x, "verhaeltnisPlanerB")));
        boolean lern = med >= Krit.LERN;
        u.put("lernkriterium", Map.of("medianLeistungDurchPlanerB", med, "schwelle", Krit.LERN, "erfuellt", lern, "hinweis", "vorlaeufige technische Mindestanforderung, kein wissenschaftlich begruendeter Grenzwert"));
        double[] m = Krit.m1(zs.get("B"), sgs.get("B"), zs.get("K1"), zs.get("K2"), zs.get("K4"), 10000, new Rng(88));
        boolean m1 = Krit.m1Ok(m);
        Map<String, Object> m1o = new LinkedHashMap<>();
        m1o.put("zMedianUntergrenze", m[0]); m1o.put("zSchwelle", Krit.Z_SCHWELLE); m1o.put("zOk", m[0] > Krit.Z_SCHWELLE);
        m1o.put("sGekMedianUntergrenze", m[1]); m1o.put("sSchwelle", Krit.S_SCHWELLE); m1o.put("sOk", m[1] > Krit.S_SCHWELLE);
        m1o.put("pHolmBgegenK1", m[2]); m1o.put("pHolmBgegenK2", m[3]); m1o.put("pHolmBgegenK4", m[4]); m1o.put("testsOk", m[2] < Krit.ALPHA && m[3] < Krit.ALPHA && m[4] < Krit.ALPHA); m1o.put("erfuellt", m1);
        u.put("m1", m1o);
        int k = 0, f = 0;
        for (Map<String, Object> x : B) { if ((Boolean) Json.obj(x.get("m2")).get("erfolg")) k++; if ((Boolean) Json.obj(x.get("m2Kontrolle")).get("erfolg")) f++; }
        double lo = Krit.cpUnten(k, n), hi = Krit.cpOben(f, n); boolean m2 = lo > hi;
        u.put("m2", Map.of("umlernNetze", k, "umlernquote", k / (double) n, "umlernquoteUntergrenzeCP", lo, "fehlalarmNetze", f, "fehlalarmquote", f / (double) n, "fehlalarmObergrenzeCP", hi, "erfuellt", m2));
        u.put("haltepunktDiesesLaufs", lern && m1 && m2);
        return u;
    }

    static double[] concat(double[] a, double[] b) { double[] c = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, c, a.length, b.length); return c; }

    static double[] bootDiff(double[] x, double[] y) {
        Rng r = new Rng(Auswertung.BOOT_SEED + 1); double[] m = new double[Auswertung.RESAMPLES];
        for (int b = 0; b < m.length; b++) { double sx = 0, sy = 0; for (int i = 0; i < x.length; i++) sx += x[r.nextInt(x.length)]; for (int i = 0; i < y.length; i++) sy += y[r.nextInt(y.length)]; m[b] = sx / x.length - sy / y.length; }
        Arrays.sort(m);
        return new double[]{Stats.mittel(x) - Stats.mittel(y), m[(int) Math.floor(0.025 * (m.length - 1))], m[(int) Math.ceil(0.975 * (m.length - 1))]};
    }

    static Map<String, Object> regression(double[] x, double[] y) {
        int n = 0; double mx = 0, my = 0;
        for (int i = 0; i < x.length; i++) if (!Double.isNaN(y[i])) { mx += x[i]; my += y[i]; n++; }
        Map<String, Object> m = new LinkedHashMap<>();
        if (n < 3) { m.put("n", n); return m; }
        mx /= n; my /= n; double sxy = 0, sxx = 0, syy = 0;
        for (int i = 0; i < x.length; i++) if (!Double.isNaN(y[i])) { sxy += (x[i] - mx) * (y[i] - my); sxx += (x[i] - mx) * (x[i] - mx); syy += (y[i] - my) * (y[i] - my); }
        m.put("n", n); m.put("steigung", sxx == 0 ? Double.NaN : sxy / sxx); m.put("r", sxx * syy == 0 ? Double.NaN : sxy / Math.sqrt(sxx * syy));
        m.put("x", "log((Zuwendungen gekoppelt+1)/(Zuwendungen ungekoppelt+1)) im Training"); m.put("y", "M3-Anteil Szene zwei Voegel");
        return m;
    }

    static Map<String, Object> lernMap(Agent.Lern l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hidden", l.hidden); m.put("episoden", l.episoden); m.put("lrPol", l.lrPol); m.put("lrVw", l.lrVw); m.put("gamma", l.gamma); m.put("entropie", l.entropie); m.put("acBatch", l.acBatch); m.put("rSkala", l.rSkala);
        return m;
    }

    static void druck(Map<String, Object> out) {
        Map<String, Object> bed = Json.obj(out.get("bedingungen"));
        for (var e : bed.entrySet()) {
            Map<String, Object> b = Json.obj(e.getValue());
            double[] z = (double[]) b.get("zMedian");
            System.out.printf("%s: Z-Median %.2f [%.2f; %.2f]", e.getKey(), z[0], z[1], z[2]);
            if (b.containsKey("sUngekMittel")) { double[] sg = (double[]) b.get("sGekMittel"), su = (double[]) b.get("sUngekMittel"); System.out.printf(" | S_gek %.4f S_ungek %.4f", sg[0], su[0]); }
            if (b.containsKey("m3S2")) { double[] m3 = (double[]) b.get("m3S2"); System.out.printf(" | M3(S2) %.2f [%.2f; %.2f]", m3[0], m3[1], m3[2]); }
            if (b.containsKey("verhaeltnisPlanerB")) { double[] v = (double[]) b.get("verhaeltnisPlanerB"); System.out.printf(" | Leistung/Planer(b) %.2f", v[0]); }
            System.out.println();
        }
        System.out.println("M2: " + Json.schreibe(Json.obj(Json.obj(bed.get("B")).get("m2")).entrySet().stream().filter(x -> !x.getKey().startsWith("zSerie")).collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, LinkedHashMap::new))));
        System.out.println("Vorschlaege: " + Json.schreibe(out.get("vorschlaege")));
        System.out.println("Vergleiche (Holm): " + Json.schreibe(out.get("vergleiche")));
        System.out.println("K5: " + Json.schreibe(bed.get("K5")));
    }
}
