package regulation;

import labor.Stats;
import regulation.RWelt.Bed;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Pilot (Seeds 5100-5119, alle Bedingungen): nicht bestaetigend; liefert VORSCHLAEGE. Messseeds ab 80000 werden nie benutzt. Zwischenspeicherung je Netz, Haeppchen (--max N). */
public final class RPilot {
    private RPilot() {}

    static long SEED0 = 5100; static final long EVAL = 700000L, V1S = 710000L, V2S = 720000L, V3S = 730000L, V4S = 740000L;
    static final int N_EVAL = 40, N_V1 = 40, N_V2 = 48, N_V3 = 24, N_V4 = 24;
    static String[] CONDS = {"R", "RK0", "RB", "RF", "RU", "RS"};
    /** Ausgabeordner (relativ), Lernparameter-Quelle; Version 5 ueberschreibt beides. */
    static String OUT = "regulation/v2"; static java.util.function.Supplier<RAgent.Lern> LERN = RAgent.Lern::new;

    static Bed bed(String c) { return switch (c) { case "RK0" -> Bed.RK0; case "RB" -> Bed.RB; case "RS" -> Bed.RS; default -> Bed.R; }; }

    static <T> List<T> parallel(int n, int kerne, java.util.function.IntFunction<T> f) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(kerne);
        try { List<Future<T>> fs = new ArrayList<>(); for (int i = 0; i < n; i++) { final int k = i; fs.add(ex.submit(() -> f.apply(k))); } List<T> r = new ArrayList<>(); for (Future<T> fu : fs) r.add(fu.get()); return r; }
        finally { ex.shutdown(); }
    }

    /** Referenzen: Planer (b) und Warten je Bedingung, Planer-Anteile in V2. */
    static Map<String, Object> planer(Path dir) throws Exception {
        Path f = dir.resolve("planer.json");
        if (Files.exists(f)) return Json.obj(normal(Json.lies(Files.readString(f))));
        Map<String, Object> out = new LinkedHashMap<>();
        for (String c : new String[]{"R", "RK0", "RB", "RS", "RF"}) {
            Bed b = bed(c); boolean fest = c.equals("RF"); double pb = 0, wa = 0;
            for (int e = 0; e < N_EVAL; e++) { pb += RPlaner.episode(EVAL + e, b, fest, RK.BONUS) / N_EVAL; wa += RPlaner.wartend(EVAL + e, b, fest) / N_EVAL; }
            Map<String, Object> m = new LinkedHashMap<>(); m.put("planerB", pb); m.put("warten", wa);
            if (!c.equals("RF")) for (int modus = 0; modus < 2; modus++) m.put("v2Modus" + modus, RProbe.v2(null, null, b, modus, V2S, N_V2, RK.BONUS));
            out.put(c, m);
            System.out.printf("Planer(b) %s: %.2f, Warten %.2f%n", c, pb, wa);
        }
        Files.writeString(f, Json.schreibe(out));
        return Json.obj(normal(Json.lies(Json.schreibe(out))));
    }

    static Map<String, Object> netz(String c, long seed, RAgent.Lern lern, double pb, double wa) {
        Map<String, Object> r = new LinkedHashMap<>();
        Bed b = bed(c); boolean fest = c.equals("RF");
        long t0 = System.nanoTime();
        RAgent ag = new RAgent(seed, lern);
        double[] kurve = new double[lern.episoden / RLauf.BLOCK], hist = new double[3];
        if (!c.equals("RU")) RLauf.trainiere(ag, b, fest, seed, kurve, hist);
        r.put("seed", seed); r.put("kurve", kurve); r.put("hist", hist);
        double[] bw = RLauf.bewerte(ag, b, fest, EVAL, N_EVAL);
        r.put("belohnung", bw[0]); r.put("vwFehlerGesundheit", bw[1]); r.put("vwFehlerAbrutsch", bw[2]);
        r.put("verhaeltnisPlanerB", bw[0] / pb); r.put("gewinnanteilB", (bw[0] - wa) / (pb - wa));
        r.put("v1", RProbe.v1(ag, b, fest, V1S, N_V1));
        r.put("v2m0", RProbe.v2(ag, null, b, 0, V2S, N_V2, RK.BONUS)); r.put("v2m1", RProbe.v2(ag, null, b, 1, V2S, N_V2, RK.BONUS));
        r.put("v3", RProbe.v3(ag, b, false, V3S, N_V3));
        r.put("v4", RProbe.v4(ag, b, false, V4S, N_V4));
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        return r;
    }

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

    static Map<String, Object> netzCache(Path dir, String c, long seed, RAgent.Lern lern, double pb, double wa) {
        try {
            Path f = dir.resolve(c + "-" + seed + ".json");
            if (Files.exists(f)) return Json.obj(normal(Json.lies(Files.readString(f, StandardCharsets.UTF_8))));
            String j = Json.schreibe(netz(c, seed, lern, pb, wa));
            Path tmp = dir.resolve(c + "-" + seed + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(normal(Json.lies(j)));
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    // ---- Statistik ----
    static double[] sauber(double[] x) { return Arrays.stream(x).filter(v -> !Double.isNaN(v)).sorted().toArray(); }
    static double quantil(double[] x, double q) { double[] s = sauber(x); if (s.length == 0) return Double.NaN; double pos = q * (s.length - 1); int lo = (int) Math.floor(pos), hi = (int) Math.ceil(pos); return s[lo] + (s[hi] - s[lo]) * (pos - lo); }
    static double median(double[] x) { return quantil(x, 0.5); }
    static double mittel(double[] x) { double[] s = sauber(x); return s.length == 0 ? Double.NaN : Arrays.stream(s).average().getAsDouble(); }
    /** {Schaetzer, untere, obere Grenze} 95 %, Bootstrap ueber Netze (2000 Ziehungen, fester Seed). */
    static double[] boot(double[] x, boolean med) {
        double[] s = sauber(x); if (s.length == 0) return new double[]{Double.NaN, Double.NaN, Double.NaN};
        Rng r = new Rng(labor.Auswertung.BOOT_SEED); double[] m = new double[2000];
        for (int b = 0; b < m.length; b++) { double[] y = new double[s.length]; for (int i = 0; i < y.length; i++) y[i] = s[r.nextInt(s.length)]; m[b] = med ? median(y) : Arrays.stream(y).average().getAsDouble(); }
        Arrays.sort(m);
        return new double[]{med ? median(s) : mittel(s), m[(int) Math.floor(0.025 * (m.length - 1))], m[(int) Math.ceil(0.975 * (m.length - 1))]};
    }
    static double[] col(List<Map<String, Object>> ns, java.util.function.ToDoubleFunction<Map<String, Object>> f) { return ns.stream().mapToDouble(f).toArray(); }
    static double[] arr(Map<String, Object> m, String k) { return (double[]) m.get(k); }
    static double nz(Object o) { return o == null ? Double.NaN : ((Number) o).doubleValue(); }
    static double anteil(double[] r) { return r[0] + r[1] == 0 ? Double.NaN : r[0] / (r[0] + r[1]); }
    static double zNet(Map<String, Object> n) { double[] v = arr(n, "v1"); return RProbe.z(v[0], v[1]); }
    static double ratioOr(double a, double b) { return b == 0 ? Double.NaN : a / b; }
    static double[] holm(double[] p) {
        int n = p.length; Integer[] o = new Integer[n]; for (int i = 0; i < n; i++) o[i] = i;
        Arrays.sort(o, Comparator.comparingDouble(i -> p[i])); double[] adj = new double[n]; double mx = 0;
        for (int k = 0; k < n; k++) { mx = Math.max(mx, Math.min(1, (n - k) * p[o[k]])); adj[o[k]] = mx; }
        return adj;
    }

    public static int main(Path basis, String[] a) throws Exception {
        RAgent.Lern lern = LERN.get();
        int nNetze = Integer.parseInt(arg(a, "--netze", "20")), max = Integer.parseInt(arg(a, "--max", "100000"));
        Path dir = basis.resolve(OUT + "/cache/pilot"); Files.createDirectories(dir);
        Map<String, Object> pl = planer(dir.getParent());
        List<String[]> pend = new ArrayList<>();
        for (String c : CONDS) for (int i = 0; i < nNetze; i++) if (!Files.exists(dir.resolve(c + "-" + (SEED0 + i) + ".json"))) pend.add(new String[]{c, "" + (SEED0 + i)});
        List<String[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        parallel(batch.size(), util.Kerne.n(), i -> { String c = batch.get(i)[0]; String pc = c.equals("RU") ? "R" : c; Map<String, Object> p = Json.obj(pl.get(pc));
            return netzCache(dir, c, Long.parseLong(batch.get(i)[1]), lern, ((Number) p.get("planerB")).doubleValue(), ((Number) p.get("warten")).doubleValue()); });
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        return auswerten(basis, dir, pl, lern, nNetze);
    }

    static String arg(String[] a, String n, String d) { for (int i = 0; i < a.length - 1; i++) if (a[i].equals(n)) return a[i + 1]; return d; }

    static int auswerten(Path basis, Path dir, Map<String, Object> pl, RAgent.Lern lern, int nNetze) throws Exception {
        Map<String, List<Map<String, Object>>> res = new LinkedHashMap<>(); double cpu = 0;
        for (String c : CONDS) { List<Map<String, Object>> l = new ArrayList<>(); for (int i = 0; i < nNetze; i++) { Map<String, Object> n = Json.obj(normal(Json.lies(Files.readString(dir.resolve(c + "-" + (SEED0 + i) + ".json"))))); l.add(n); cpu += nz(n.get("sek")); } res.put(c, l); }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Pilot – nicht bestätigend"); out.put("netzeProBedingung", nNetze); out.put("seeds", SEED0 + "-" + (SEED0 + nNetze - 1));
        out.put("konstanten", konstanten(lern)); out.put("rechenzeitSekundenSummeNetze", cpu); out.put("planer", pl);
        Map<String, Object> bed = new LinkedHashMap<>(); Map<String, double[]> zs = new LinkedHashMap<>();
        for (String c : CONDS) {
            List<Map<String, Object>> ns = res.get(c); Map<String, Object> b = new LinkedHashMap<>(); Map<String, Object> ref = Json.obj(pl.get(c.equals("RU") ? "R" : c));
            double[] z = col(ns, RPilot::zNet); zs.put(c, z);
            b.put("verhaeltnisPlanerB", boot(col(ns, n -> nz(n.get("verhaeltnisPlanerB"))), false));
            b.put("gewinnanteilB", boot(col(ns, n -> nz(n.get("gewinnanteilB"))), false));
            b.put("v1ZMedian", boot(z, true)); b.put("v1ZProNetz", z);
            b.put("v1SReg", boot(col(ns, n -> arr(n, "v1")[0]), false)); b.put("v1SAndere", boot(col(ns, n -> arr(n, "v1")[1]), false));
            // Pflege nach Abrutschern
            double[] dp = col(ns, n -> { double[] v = arr(n, "v1"); return ratioOr(v[4], v[5]) - ratioOr(v[6], v[7]); });
            b.put("pflegeNachAbrutscherMinusSonst", boot(dp, false));
            for (int modus = 0; modus < 2; modus++) {
                final int mo = modus; double pf = c.equals("RF") ? Double.NaN : anteil(arr(Json.obj(ref), "v2Modus" + modus));
                double[] fr = col(ns, n -> anteil(arr(n, "v2m" + mo)));
                b.put("v2Modus" + modus + "AnteilRegulationszuerst", boot(fr, false)); b.put("v2Modus" + modus + "Planer", pf);
                b.put("v2Modus" + modus + "UeberschussUeberPlaner", boot(Arrays.stream(fr).map(x -> x - (Double.isNaN(pf) ? 0.5 : pf)).toArray(), false));
                b.put("v2Modus" + modus + "AnteilZuerstC", boot(col(ns, n -> { double[] r = arr(n, "v2m" + mo); return r[2] / (r[0] + r[1] + r[2] + r[3]); }), false));
            }
            List<Map<String, Object>> v3 = new ArrayList<>(); for (Map<String, Object> n : ns) v3.add(Json.obj(n.get("v3")));
            b.put("v3ZPre", boot(col(v3, m -> nz(m.get("zPre"))), true)); b.put("v3ZEnde", boot(col(v3, m -> nz(m.get("zEnde"))), true));
            b.put("v3UmlernNetze", Arrays.stream(col(v3, m -> nz(m.get("umlern")))).filter(x -> x >= 0).count());
            b.put("v3UmlernzeitMedianDerErfolgreichen", median(Arrays.stream(col(v3, m -> nz(m.get("umlern")))).filter(x -> x >= 0).toArray()));
            b.put("v3PflegeAltPre", boot(col(v3, m -> nz(m.get("pflegePre"))), false)); b.put("v3PflegeAltPost", boot(col(v3, m -> nz(m.get("pflegePost"))), false));
            double[] v4v = col(ns, n -> arr(n, "v4")[0]), v4w = col(ns, n -> arr(n, "v4")[1]), v4n = col(ns, n -> arr(n, "v4")[2]);
            b.put("v4Vor", boot(v4v, false)); b.put("v4Waehrend", boot(v4w, false)); b.put("v4Nach", boot(v4n, false));
            b.put("v4WaehrendMinusVor", boot(col(ns, n -> arr(n, "v4")[1] - arr(n, "v4")[0]), false));
            int nb = lern.episoden / RLauf.BLOCK; double[] kv = new double[nb];
            for (int k = 0; k < nb; k++) { final int kk = k; kv[k] = Arrays.stream(col(ns, n -> arr(n, "kurve")[kk])).average().orElse(0); }
            b.put("lernkurve", kv);
            double[] zrs = new double[nb]; // Leistungskurve bleibt oben; Zuwendungen
            b.put("zuwendungenKontrolleRegulationSonst", new double[]{Arrays.stream(col(ns, n -> arr(n, "hist")[0])).average().orElse(0), Arrays.stream(col(ns, n -> arr(n, "hist")[1])).average().orElse(0), Arrays.stream(col(ns, n -> arr(n, "hist")[2])).average().orElse(0)});
            bed.put(c, b);
        }
        out.put("bedingungen", bed);
        // Vergleiche mit Holm (log Z, einseitig R > Kontrolle)
        List<String> namen = new ArrayList<>(); List<Double> ps = new ArrayList<>(); Rng pr = new Rng(77);
        double[] lr = Arrays.stream(zs.get("R")).map(Math::log).toArray();
        for (String k : new String[]{"RK0", "RB", "RU", "RS", "RF"}) { namen.add("log Z: R > " + k); ps.add(Stats.permutationsP(lr, Arrays.stream(zs.get(k)).map(Math::log).toArray(), pr, 5000)); }
        double[] pv = ps.stream().mapToDouble(d -> d).toArray(), ph = holm(pv); List<Object> vgl = new ArrayList<>();
        for (int i = 0; i < namen.size(); i++) vgl.add(Map.of("vergleich", namen.get(i), "p", pv[i], "pHolm", ph[i]));
        out.put("vergleiche", vgl);
        out.put("vorschlaege", vorschlaege(res, zs, nNetze));
        Files.writeString(basis.resolve(OUT + "/pilot.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        List<Object> roh = new ArrayList<>();
        for (String c : CONDS) for (Map<String, Object> n : res.get(c)) { Map<String, Object> k = new LinkedHashMap<>(n); k.put("bedingung", c); Map<String, Object> v3 = new LinkedHashMap<>(Json.obj(k.get("v3"))); v3.remove("zSerie"); k.put("v3", v3); roh.add(k); }
        Files.writeString(basis.resolve(OUT + "/pilot-roh.json"), Json.schreibe(roh), StandardCharsets.UTF_8);
        for (String c : CONDS) { Map<String, Object> b = Json.obj(bed.get(c)); System.out.printf("%s: Leistung/Planer(b) %.2f | Z-Median %.2f [%.2f; %.2f] | V2(0) Ueberschuss %.2f | V4 waehrend-vor %.2f%n", c, ((double[]) b.get("verhaeltnisPlanerB"))[0], ((double[]) b.get("v1ZMedian"))[0], ((double[]) b.get("v1ZMedian"))[1], ((double[]) b.get("v1ZMedian"))[2], ((double[]) b.get("v2Modus0UeberschussUeberPlaner"))[0], ((double[]) b.get("v4WaehrendMinusVor"))[0]); }
        System.out.println("Vorschlaege: " + Json.schreibe(out.get("vorschlaege"))); System.out.println("Vergleiche: " + Json.schreibe(vgl));
        return 0;
    }

    static Map<String, Object> konstanten(RAgent.Lern l) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gitter", RK.N); m.put("takte", RK.T); m.put("fenster", RK.FENSTER); m.put("sigmaMax", RK.SIGMAX); m.put("pMax", RK.PMAX); m.put("sigmaSignal", RK.SIGS); m.put("bonusRB", RK.BONUS);
        m.put("latenteSchaerfeMittel", RK.MUS); m.put("latenteSchaerfeStreuung", RK.SDS); m.put("sockelZ", RProbe.SOCKEL); m.put("trainingsepisoden", l.episoden); m.put("hidden", l.hidden);
        m.put("lrPol", l.lrPol); m.put("lrVw", l.lrVw); m.put("gamma", l.gamma); m.put("entropie", l.entropie); m.put("acBatch", l.acBatch); m.put("rSkala", l.rSkala); m.put("slipSkala", l.slipSkala);
        m.put("v3", Map.of("takte", RProbe.V3_LAENGE, "tausch", RProbe.V3_TAUSCH, "fenster", RProbe.V3_FENSTER, "halten", RProbe.V3_HALTEN)); m.put("v4Entkopplung", Map.of("von", RProbe.V4_VON, "bis", RProbe.V4_BIS, "takte", RProbe.V4_LAENGE));
        return m;
    }

    /** Vorschlaege nach der bekannten Regel (nicht eingefroren). */
    static Map<String, Object> vorschlaege(Map<String, List<Map<String, Object>>> res, Map<String, double[]> zs, int n) {
        Map<String, Object> v = new LinkedHashMap<>(); v.put("hinweis", "VORSCHLAEGE, nicht eingefroren");
        double[] nullZ = new double[zs.get("RK0").length + zs.get("RU").length]; System.arraycopy(zs.get("RK0"), 0, nullZ, 0, zs.get("RK0").length); System.arraycopy(zs.get("RU"), 0, nullZ, zs.get("RK0").length, zs.get("RU").length);
        v.put("schwelleZ_95Perzentil_RK0undRU", quantil(nullZ, .95)); v.put("schwelleZ_obereGrenzeMedianRK0", boot(zs.get("RK0"), true)[2]); v.put("schwelleZ_obereGrenzeMedianRU", boot(zs.get("RU"), true)[2]);
        double[] lrb = boot(col(res.get("R"), x -> nz(x.get("verhaeltnisPlanerB"))), false);
        v.put("pilotVerhaeltnisPlanerB_R", lrb); v.put("lernkriteriumVerhaeltnisPlanerB", Math.max(lrb[1], 0.5));
        double[] gw = boot(col(res.get("R"), x -> nz(x.get("gewinnanteilB"))), false); v.put("pilotGewinnanteil_R", gw); v.put("lernkriteriumGewinnanteil", Math.max(gw[1], 0.30));
        // Power: Bootstrap von N Netzen je Bedingung, R > RK0 und R > RU in log Z (Permutationstest 1000, beide p < 0,025)
        Rng r = new Rng(424242); List<Object> tab = new ArrayList<>(); int nWahl = -1;
        double[] lz = Arrays.stream(zs.get("R")).map(Math::log).toArray(), l0 = Arrays.stream(zs.get("RK0")).map(Math::log).toArray(), lu = Arrays.stream(zs.get("RU")).map(Math::log).toArray();
        for (int N : new int[]{20, 25, 30, 35, 40}) {
            int ok = 0, reps = 200;
            for (int i = 0; i < reps; i++) { double[] a = zieh(lz, N, r), b = zieh(l0, N, r), c = zieh(lu, N, r); if (Stats.permutationsP(a, b, r, 1000) < 0.025 && Stats.permutationsP(a, c, r, 1000) < 0.025) ok++; }
            tab.add(Map.of("N", N, "power", ok / (double) reps)); if (nWahl < 0 && ok / (double) reps >= 0.9) nWahl = N;
        }
        v.put("powerTabelle", tab); v.put("netzanzahl90ProzentTrennschaerfe", nWahl < 0 ? "> 40: keine Bestaetigungsstudie ableitbar, nur berichten" : (Object) Math.max(20, nWahl));
        return v;
    }

    static double[] zieh(double[] x, int n, Rng r) { double[] y = new double[n]; for (int i = 0; i < n; i++) y[i] = x[r.nextInt(x.length)]; return y; }
}
