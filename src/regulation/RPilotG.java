package regulation;

import regulation.RWelt.Bed;
import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Regulation-G: Lerntor (G, RW, Seeds 7000-7003, 60000 Episoden, bestanden bei Median-Gewinnanteil >= 0,30) und Pilot (Seeds 7200-7219).
 * Architekturen: G = RAgentG mit Gedaechtnis (hidden 48), K = RAgentG ohne Gedaechtnis (hidden HIDDEN_K), Basis = RAgent v6 (RPilot6.netz).
 * Training wie v6 (RPilot6.lern()). Haeppchen mit --max N, Zwischenspeicher je Netz atomar. Ausgaben: VORSCHLAEGE, nicht eingefroren.
 */
public final class RPilotG {
    private RPilotG() {}

    static final long LERNTOR_SEED0 = 7000;
    static final int LERNTOR_N = 4;
    static final double TOR = 0.30;
    static final String OUT = "regulation/g";
    private static final Map<String, double[]> PLAN = new HashMap<>();

    /** {Planer(b), Warten} je Bedingung (RU wie RW), deterministisch aus den Evaluationsseeds von v6. */
    static synchronized double[] plan(String c) {
        String ref = RPilot6.ref(c);
        return PLAN.computeIfAbsent(ref, k -> {
            Bed b = RPilot6.bed(k); boolean fest = k.equals("RF"); double pb = 0, wa = 0;
            for (int e = 0; e < RPilot.N_EVAL; e++) { pb += RPlaner.episode(RPilot.EVAL + e, b, fest, RK.BONUS) / RPilot.N_EVAL; wa += RPlaner.wartend(RPilot.EVAL + e, b, fest) / RPilot.N_EVAL; }
            return new double[]{pb, wa};
        });
    }

    /** Ein Netz: arch = G, K oder Basis; c = Bedingung (RW, RZ, RN, RT, RK0, RU, RF). Kennzahlen wie RPilot6.netz, ohne V2-V4 fuer G/K (nicht Teil der Auswertung). */
    static Map<String, Object> netz(String arch, String c, long seed) {
        RPilot6.setup(); RAgent.Lern lern = RPilot6.lern(); double[] pw = plan(c);
        if (arch.equals("Basis")) return RPilot6.netz(c, seed, lern, pw[0], pw[1]);
        boolean g = arch.equals("G");
        Map<String, Object> r = new LinkedHashMap<>();
        Bed b = RPilot6.bed(c); boolean fest = c.equals("RF");
        long t0 = System.nanoTime();
        RAgentG ag = new RAgentG(seed, lern, g, g ? 48 : RAgentG.HIDDEN_K);
        double[] kurve = new double[lern.episoden / RLauf.BLOCK], hist = new double[3];
        if (!c.equals("RU")) RLaufG.trainiere(ag, b, fest, seed, kurve, hist);
        r.put("seed", seed); r.put("arch", arch); r.put("gewichte", ag.gewichtsZahl()); r.put("kurve", kurve); r.put("hist", hist);
        double[] bw = RLaufG.bewerte(ag, b, fest, RPilot.EVAL, RPilot.N_EVAL);
        r.put("belohnung", bw[0]); r.put("vwFehlerGesundheit", bw[1]); r.put("vwFehlerAbrutsch", bw[2]);
        r.put("verhaeltnisPlanerB", bw[0] / pw[0]); r.put("gewinnanteilB", (bw[0] - pw[1]) / (pw[0] - pw[1]));
        r.put("v1", RLaufG.v1(ag, b, fest, RPilot.V1S, RPilot.N_V1));
        if (g) {
            ag.sperre = true;   // Kausalpruefung: Gedaechtnis gesperrt (r = 0), gleiche Episoden
            double[] bs = RLaufG.bewerte(ag, b, fest, RPilot.EVAL, RPilot.N_EVAL), v1s = RLaufG.v1(ag, b, fest, RPilot.V1S, RPilot.N_V1);
            ag.sperre = false;
            r.put("gewinnanteil_gesperrt", (bs[0] - pw[1]) / (pw[0] - pw[1])); r.put("v1_gesperrt", v1s); r.put("z_gesperrt", RProbe.z(v1s[0], v1s[1]));
        }
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        return r;
    }

    /** Zwischenspeicher je Netz, atomar. */
    static Map<String, Object> netzCache(Path dir, String arch, String c, long seed) {
        try {
            Path f = dir.resolve(arch + "-" + c + "-" + seed + ".json");
            if (Files.exists(f)) return Json.obj(RPilot.normal(Json.lies(Files.readString(f, StandardCharsets.UTF_8))));
            String j = Json.schreibe(netz(arch, c, seed));
            Path tmp = dir.resolve(arch + "-" + c + "-" + seed + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(RPilot.normal(Json.lies(j)));
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    static final long SEED0 = 7200;
    static final String[] ARCHS = {"G", "K", "Basis"}, BEDS4 = {"RW", "RZ", "RN", "RT"}, BEDS_G = {"RK0", "RU", "RF"};

    static boolean laeuft(String arch, String c) { return arch.equals("G") || Arrays.asList(BEDS4).contains(c); }
    static List<String> conds() { List<String> l = new ArrayList<>(Arrays.asList(BEDS4)); l.addAll(Arrays.asList(BEDS_G)); return l; }

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) if (s.equals("--g-lerntor")) return lerntor(basis, a);
        for (String s : a) if (s.equals("--g-pilot") || s.equals("--g-pilot-auswerten")) return pilot(basis, a);
        System.out.println("Benutzung: run.sh regulation --g-lerntor | --g-pilot | --g-pilot-auswerten");
        return 1;
    }

    /** Lerntor: G, RW, 4 Netze. Bei garten.eps != 60000 nur Zeitmessung/Rauchtest in eigenem Verzeichnis, ohne Urteil. */
    static int lerntor(Path basis, String[] a) throws Exception {
        RPilot6.setup(); RAgent.Lern lern = RPilot6.lern(); boolean voll = lern.episoden == 60000;
        Path base = basis.resolve(OUT + "/lerntor"), dir = base.resolve(voll ? "cache" : "cache-test-eps" + lern.episoden); Files.createDirectories(dir);
        int max = Integer.parseInt(RPilot.arg(a, "--max", "2"));
        List<Long> pend = new ArrayList<>();
        for (long s = LERNTOR_SEED0; s < LERNTOR_SEED0 + LERNTOR_N; s++) if (!Files.exists(dir.resolve("G-RW-" + s + ".json"))) pend.add(s);
        List<Long> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        RPilot.parallel(batch.size(), util.Kerne.n(), i -> netzCache(dir, "G", "RW", batch.get(i)));
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        double[] g = new double[LERNTOR_N]; double cpu = 0; List<Object> netze = new ArrayList<>();
        for (int i = 0; i < LERNTOR_N; i++) {
            Map<String, Object> m = Json.obj(RPilot.normal(Json.lies(Files.readString(dir.resolve("G-RW-" + (LERNTOR_SEED0 + i) + ".json")))));
            g[i] = RPilot.nz(m.get("gewinnanteilB")); cpu += RPilot.nz(m.get("sek"));
            System.out.printf("Netz %d: Gewinnanteil %.3f, gesperrt %.3f, Z %.2f, %.0f s%n", LERNTOR_SEED0 + i, g[i], RPilot.nz(m.get("gewinnanteil_gesperrt")), RPilot.zNet(m), RPilot.nz(m.get("sek")));
            Map<String, Object> e = new LinkedHashMap<>(); e.put("seed", LERNTOR_SEED0 + i); e.put("gewinnanteil", g[i]); e.put("gewinnanteil_gesperrt", m.get("gewinnanteil_gesperrt")); e.put("sek", m.get("sek")); netze.add(e);
        }
        if (!voll) { System.out.println("Zeitmessung/Rauchtest (kein Tor-Urteil, Ergebnis nicht behalten)"); return 0; }
        double med = RPilot.median(g); boolean ok = med >= TOR;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Lerntor Regulation-G (G, RW, Seeds 7000-7003, 60000 Episoden); Tor: Median-Gewinnanteil >= 0,30");
        out.put("netze", netze); out.put("medianGewinnanteil", med); out.put("tor", TOR); out.put("bestanden", ok); out.put("rechenzeitSekundenSummeNetze", cpu);
        Files.writeString(base.resolve("../lerntor.json").normalize(), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.printf("Median-Gewinnanteil %.3f -> Lerntor %s%n", med, ok ? "BESTANDEN" : "NICHT BESTANDEN");
        return 0;
    }

    // ---------------- Pilot ----------------

    /** Pilot: G/K/Basis x RW, RZ, RN, RT; RK0, RU, RF nur G; Seeds 7200-7219 (--netze N fuer Tests). Haeppchen mit --max N; ist alles fertig, wird ausgewertet. */
    static int pilot(Path basis, String[] a) throws Exception {
        RPilot6.setup(); RAgent.Lern lern = RPilot6.lern();
        int nNetze = Integer.parseInt(RPilot.arg(a, "--netze", "20")), max = Integer.parseInt(RPilot.arg(a, "--max", "100000"));
        if (Arrays.asList(a).contains("--g-pilot-auswerten")) max = 0;
        Path base = basis.resolve(OUT + "/pilot"), dir = base.resolve("cache"); Files.createDirectories(dir);
        List<String[]> pend = new ArrayList<>();
        for (String c : conds()) for (String arch : ARCHS) if (laeuft(arch, c)) for (int i = 0; i < nNetze; i++) if (!Files.exists(dir.resolve(arch + "-" + c + "-" + (SEED0 + i) + ".json"))) pend.add(new String[]{arch, c, "" + (SEED0 + i)});
        List<String[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        RPilot.parallel(batch.size(), util.Kerne.n(), i -> netzCache(dir, batch.get(i)[0], batch.get(i)[1], Long.parseLong(batch.get(i)[2])));
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        return auswerten(basis, dir, lern, nNetze);
    }

    static double[] lg(double[] z) { return Arrays.stream(z).map(StrictMath::log).toArray(); }
    /** log Z_G - log Z_Basis je Netz (gleiche Seeds). */
    static double[] diff(double[] zG, double[] zB) { double[] d = new double[zG.length]; for (int i = 0; i < d.length; i++) d[i] = StrictMath.log(zG[i]) - StrictMath.log(zB[i]); return d; }
    /** Einseitiger Permutationstest der Wechselwirkung: (logZ_G - logZ_Basis) in Bedingung c groesser als in der Referenz. */
    static double interaktionP(double[] zGc, double[] zBc, double[] zGr, double[] zBr, util.Rng r, int nPerm) { return labor.Stats.permutationsP(diff(zGc, zBc), diff(zGr, zBr), r, nPerm); }

    /** Gepaarter einseitiger Vorzeichen-Permutationstest (Mittel von e > 0), p = (Treffer+1)/(nPerm+1). */
    static double gepaartP(double[] e, util.Rng r, int nPerm) {
        double obs = 0; for (double v : e) obs += v;
        int hit = 0;
        for (int k = 0; k < nPerm; k++) { double s = 0; for (double v : e) s += r.nextInt(2) == 0 ? v : -v; if (s >= obs - 1e-12) hit++; }
        return (hit + 1.0) / (nPerm + 1.0);
    }
    /** Gepaart ueber gleiche Seeds: e_i = d_c,i - d_ref,i mit d = logZ_G - logZ_Basis. */
    static double interaktionGepaartP(double[] zGc, double[] zBc, double[] zGr, double[] zBr, util.Rng r, int nPerm) {
        double[] a = diff(zGc, zBc), b = diff(zGr, zBr), e = new double[a.length]; for (int i = 0; i < e.length; i++) e[i] = a[i] - b[i];
        return gepaartP(e, r, nPerm);
    }

    static int auswerten(Path basis, Path dir, RAgent.Lern lern, int nNetze) throws Exception {
        Map<String, List<Map<String, Object>>> res = new LinkedHashMap<>(); double cpu = 0;
        for (String c : conds()) for (String arch : ARCHS) if (laeuft(arch, c)) {
            List<Map<String, Object>> l = new ArrayList<>();
            for (int i = 0; i < nNetze; i++) { Map<String, Object> n = Json.obj(RPilot.normal(Json.lies(Files.readString(dir.resolve(arch + "-" + c + "-" + (SEED0 + i) + ".json"))))); l.add(n); cpu += RPilot.nz(n.get("sek")); }
            res.put(arch + "-" + c, l);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Pilot Regulation-G – nicht bestätigend; alle Schwellen/Netzanzahlen sind VORSCHLAEGE, nicht eingefroren");
        out.put("netzeProBedingung", nNetze); out.put("seeds", SEED0 + "-" + (SEED0 + nNetze - 1)); out.put("konstanten", RPilot.konstanten(lern)); out.put("rechenzeitSekundenSummeNetze", cpu);
        Map<String, Object> bed = new LinkedHashMap<>(); Map<String, double[]> zs = new LinkedHashMap<>();
        for (Map.Entry<String, List<Map<String, Object>>> e : res.entrySet()) {
            List<Map<String, Object>> ns = e.getValue(); Map<String, Object> b = new LinkedHashMap<>();
            double[] z = RPilot.col(ns, RPilot::zNet); zs.put(e.getKey(), z);
            b.put("gewinnanteilB", RPilot.boot(RPilot.col(ns, n -> RPilot.nz(n.get("gewinnanteilB"))), false));
            b.put("v1ZMedian", RPilot.boot(z, true)); b.put("v1ZProNetz", z);
            b.put("SReg_absolut", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v1")[0]), true)); b.put("SAndere_absolut", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v1")[1]), true));
            b.put("SReg_durch_SAndere", RPilot.boot(RPilot.col(ns, n -> RPilot.ratioOr(RPilot.arr(n, "v1")[0], RPilot.arr(n, "v1")[1])), true));
            b.put("vorhersagefehlerGesundheit", RPilot.boot(RPilot.col(ns, n -> RPilot.nz(n.get("vwFehlerGesundheit"))), false)); b.put("vorhersagefehlerAbrutsch", RPilot.boot(RPilot.col(ns, n -> RPilot.nz(n.get("vwFehlerAbrutsch"))), false));
            if (e.getKey().startsWith("G-")) {
                double[] zg = RPilot.col(ns, n -> RPilot.nz(n.get("z_gesperrt")));
                b.put("zGesperrtMedian", RPilot.boot(zg, true)); b.put("zGesperrtProNetz", zg); b.put("gewinnanteilGesperrt", RPilot.boot(RPilot.col(ns, n -> RPilot.nz(n.get("gewinnanteil_gesperrt"))), false));
                b.put("SReg_gesperrt", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v1_gesperrt")[0]), true)); b.put("SAndere_gesperrt", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v1_gesperrt")[1]), true));
            }
            int nb = lern.episoden / RLauf.BLOCK; double[] kv = new double[nb];
            for (int k = 0; k < nb; k++) { final int kk = k; kv[k] = Arrays.stream(RPilot.col(ns, n -> RPilot.arr(n, "kurve")[kk])).average().orElse(0); }
            b.put("lernkurve", kv);
            bed.put(e.getKey(), b);
        }
        out.put("bedingungen", bed);
        util.Rng pr = new util.Rng(77);
        // Hauptpruefung: Wechselwirkung Gedaechtnis x Signal; Permutation + Holm
        String[] cs = {"RZ", "RN"}; double[] p = new double[2]; List<Object> haupt = new ArrayList<>();
        double[] pu = new double[2];
        for (int i = 0; i < 2; i++) { p[i] = interaktionGepaartP(zs.get("G-" + cs[i]), zs.get("Basis-" + cs[i]), zs.get("G-RW"), zs.get("Basis-RW"), pr, 5000); pu[i] = interaktionP(zs.get("G-" + cs[i]), zs.get("Basis-" + cs[i]), zs.get("G-RW"), zs.get("Basis-RW"), pr, 5000); }
        double[] h = RPilot.holm(p), hu = RPilot.holm(pu); List<Object> ungepaart = new ArrayList<>();
        for (int i = 0; i < 2; i++) { haupt.add(Map.of("vergleich", "gepaart (Vorzeichen-Permutation, gleiche Seeds) e = (logZ_G - logZ_Basis)_" + cs[i] + " - (...)_RW > 0", "p", p[i], "pHolm", h[i]));
            ungepaart.add(Map.of("vergleich", "ungepaart (Neben): (logZ_G - logZ_Basis): " + cs[i] + " > RW", "p", pu[i], "pHolm", hu[i])); }
        out.put("hauptpruefungWechselwirkung_VORSCHLAG", haupt); out.put("nebenausgabeWechselwirkungUngepaart", ungepaart);
        // Neben: logZ G > K je Bedingung
        double[] p2 = new double[BEDS4.length]; List<Object> neben = new ArrayList<>();
        for (int i = 0; i < p2.length; i++) p2[i] = labor.Stats.permutationsP(lg(zs.get("G-" + BEDS4[i])), lg(zs.get("K-" + BEDS4[i])), pr, 5000);
        double[] h2 = RPilot.holm(p2);
        for (int i = 0; i < p2.length; i++) neben.add(Map.of("vergleich", "log Z: G > K in " + BEDS4[i], "p", p2[i], "pHolm", h2[i]));
        out.put("nebenpruefungGgroesserK", neben);
        out.put("vorschlaege", vorschlaege(zs));
        Files.createDirectories(basis.resolve(OUT + "/pilot"));
        Files.writeString(basis.resolve(OUT + "/pilot/pilot.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        List<Object> roh = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> e : res.entrySet()) for (Map<String, Object> n : res.get(e.getKey())) {
            Map<String, Object> k = new LinkedHashMap<>(n); k.put("gruppe", e.getKey()); if (k.get("v3") != null) { Map<String, Object> v3 = new LinkedHashMap<>(Json.obj(k.get("v3"))); v3.remove("zSerie"); k.put("v3", v3); } roh.add(k); }
        Files.writeString(basis.resolve(OUT + "/pilot/pilot-roh.json"), Json.schreibe(roh), StandardCharsets.UTF_8);
        for (String g : res.keySet()) {
            Map<String, Object> b = Json.obj(bed.get(g)); double[] z = (double[]) b.get("v1ZMedian"), sr = (double[]) b.get("SReg_absolut"), so = (double[]) b.get("SAndere_absolut");
            System.out.printf("%s: Gewinnanteil %.2f | Z-Median %.2f [%.2f; %.2f] | S_reg %.4f S_andere %.4f%s%n", g, ((double[]) b.get("gewinnanteilB"))[0], z[0], z[1], z[2], sr[0], so[0],
                b.containsKey("zGesperrtMedian") ? String.format(" | Z gesperrt %.2f", ((double[]) b.get("zGesperrtMedian"))[0]) : "");
        }
        System.out.println("VORSCHLAEGE, nicht eingefroren: " + Json.schreibe(out.get("vorschlaege")));
        System.out.println("VORSCHLAEGE, nicht eingefroren (Hauptpruefung Wechselwirkung, Holm): " + Json.schreibe(haupt));
        System.out.println("VORSCHLAEGE, nicht eingefroren (Neben G > K, Holm): " + Json.schreibe(neben));
        return 0;
    }

    static Map<String, Object> vorschlaege(Map<String, double[]> zs) {
        Map<String, Object> v = new LinkedHashMap<>(); v.put("hinweis", "VORSCHLAEGE, nicht eingefroren");
        double[] a = zs.get("G-RK0"), b = zs.get("G-RU"), nullZ = new double[a.length + b.length]; System.arraycopy(a, 0, nullZ, 0, a.length); System.arraycopy(b, 0, nullZ, a.length, b.length);
        v.put("nullschwelleZ_95Perzentil_RK0undRU", RPilot.quantil(nullZ, .95));
        util.Rng r = new util.Rng(424242); List<Object> tab = new ArrayList<>();
        for (int N : new int[]{20, 30, 40, 50, 60}) {
            Map<String, Object> m = new LinkedHashMap<>(); m.put("N", N);
            for (String c : new String[]{"RZ", "RN"}) {
                double[] x = diff(zs.get("G-" + c), zs.get("Basis-" + c)), y = diff(zs.get("G-RW"), zs.get("Basis-RW")); int ok = 0, reps = 200;
                for (int i = 0; i < reps; i++) { double[] e = new double[N]; for (int k = 0; k < N; k++) { int j = r.nextInt(x.length); e[k] = x[j] - y[j]; } if (gepaartP(e, r, 1000) < 0.05 / 2) ok++; }
                m.put("power_gepaart_Wechselwirkung_" + c + ">RW_p<0,025", ok / (double) reps);
            }
            tab.add(m);
        }
        v.put("powerTabelleBootstrap", tab);
        return v;
    }
}
