package regulation;

import labor.Stats;
import regulation.RWelt.Bed;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Pilot Version 6 (Seeds 6200-6219, 20 Netze je Bedingung, zwei Pflanzen, Spuren, Lehrplan, 60000 Episoden wie v5): RW, RZ, RN, RT, RA, RO, RK0, RU, RF.
 * Nicht bestaetigend; liefert VORSCHLAEGE (nicht eingefroren). Zwischenspeicher je Netz in regulation/v6/pilot/cache/, Haeppchen mit --max N.
 */
public final class RPilot6 {
    private RPilot6() {}

    static final long SEED0 = 6200;
    static final String OUT = "regulation/v6/pilot";
    static final String[] CONDS = {"RW", "RZ", "RN", "RT", "RA", "RO", "RK0", "RU", "RF"};

    static Bed bed(String c) {
        return switch (c) { case "RZ" -> Bed.RS; case "RN" -> Bed.RN; case "RT" -> Bed.RT; case "RA" -> Bed.RA; case "RO" -> Bed.RO; case "RK0" -> Bed.RK0; default -> Bed.R; };
    }
    static String ref(String c) { return c.equals("RU") ? "RW" : c; }

    static void setup() { RK.NPL = 2; }
    static RAgent.Lern lern() { RAgent.Lern l = new RAgent.Lern(); l.episoden = Integer.getInteger("garten.eps", 60000); l.spuren = true; l.lehrplan = true; return l; }

    static Map<String, Object> planer(Path dir) throws Exception {
        Path f = dir.resolve("planer.json");
        if (Files.exists(f)) return Json.obj(RPilot.normal(Json.lies(Files.readString(f))));
        Map<String, Object> out = new LinkedHashMap<>();
        for (String c : CONDS) {
            if (c.equals("RU")) continue;
            Bed b = bed(c); boolean fest = c.equals("RF"); double pb = 0, wa = 0;
            for (int e = 0; e < RPilot.N_EVAL; e++) { pb += RPlaner.episode(RPilot.EVAL + e, b, fest, RK.BONUS) / RPilot.N_EVAL; wa += RPlaner.wartend(RPilot.EVAL + e, b, fest) / RPilot.N_EVAL; }
            Map<String, Object> m = new LinkedHashMap<>(); m.put("planerB", pb); m.put("warten", wa);
            if (!c.equals("RF")) for (int modus = 0; modus < 2; modus++) m.put("v2Modus" + modus, RProbe.v2(null, null, b, modus, RPilot.V2S, RPilot.N_V2, RK.BONUS));
            out.put(c, m);
            System.out.printf("Planer(b) %s: %.2f, Warten %.2f%n", c, pb, wa);
        }
        Files.createDirectories(dir);
        Files.writeString(f, Json.schreibe(out));
        return Json.obj(RPilot.normal(Json.lies(Json.schreibe(out))));
    }

    static Map<String, Object> netz(String c, long seed, RAgent.Lern lern, double pb, double wa) {
        Map<String, Object> r = new LinkedHashMap<>();
        Bed b = bed(c); boolean fest = c.equals("RF");
        long t0 = System.nanoTime();
        RAgent ag = new RAgent(seed, lern);
        double[] kurve = new double[lern.episoden / RLauf.BLOCK], hist = new double[3];
        if (!c.equals("RU")) RLauf.trainiere(ag, b, fest, seed, kurve, hist);
        r.put("seed", seed); r.put("kurve", kurve); r.put("hist", hist);
        double[] bw = RLauf.bewerte(ag, b, fest, RPilot.EVAL, RPilot.N_EVAL);
        r.put("belohnung", bw[0]); r.put("vwFehlerGesundheit", bw[1]); r.put("vwFehlerAbrutsch", bw[2]);
        r.put("verhaeltnisPlanerB", bw[0] / pb); r.put("gewinnanteilB", (bw[0] - wa) / (pb - wa));
        r.put("v1", RProbe.v1(ag, b, fest, RPilot.V1S, RPilot.N_V1));
        r.put("v2m0", RProbe.v2(ag, null, b, 0, RPilot.V2S, RPilot.N_V2, RK.BONUS)); r.put("v2m1", RProbe.v2(ag, null, b, 1, RPilot.V2S, RPilot.N_V2, RK.BONUS));
        r.put("v3", RProbe.v3(ag, b, false, RPilot.V3S, RPilot.N_V3));
        r.put("v4", RProbe.v4(ag, b, false, RPilot.V4S, RPilot.N_V4));
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        return r;
    }

    static Map<String, Object> netzCache(Path dir, String c, long seed, RAgent.Lern lern, double pb, double wa) {
        try {
            Path f = dir.resolve(c + "-" + seed + ".json");
            if (Files.exists(f)) return Json.obj(RPilot.normal(Json.lies(Files.readString(f, StandardCharsets.UTF_8))));
            String j = Json.schreibe(netz(c, seed, lern, pb, wa));
            Path tmp = dir.resolve(c + "-" + seed + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(RPilot.normal(Json.lies(j)));
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    public static int main(Path basis, String[] a) throws Exception {
        setup(); RAgent.Lern lern = lern();
        int nNetze = Integer.parseInt(RPilot.arg(a, "--netze", "20")), max = Integer.parseInt(RPilot.arg(a, "--max", "100000"));
        Path base = basis.resolve(OUT), dir = base.resolve("cache"); Files.createDirectories(dir);
        boolean auswerten = Arrays.asList(a).contains("--v6-pilot-auswerten");
        if (auswerten) { max = 0; }
        Map<String, Object> pl = planer(base);
        List<String[]> pend = new ArrayList<>();
        for (String c : CONDS) for (int i = 0; i < nNetze; i++) if (!Files.exists(dir.resolve(c + "-" + (SEED0 + i) + ".json"))) pend.add(new String[]{c, "" + (SEED0 + i)});
        List<String[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        RPilot.parallel(batch.size(), util.Kerne.n(), i -> { String c = batch.get(i)[0]; Map<String, Object> p = Json.obj(pl.get(ref(c)));
            return netzCache(dir, c, Long.parseLong(batch.get(i)[1]), lern, ((Number) p.get("planerB")).doubleValue(), ((Number) p.get("warten")).doubleValue()); });
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        return auswerten(basis, dir, pl, lern, nNetze);
    }

    static double[] lg(double[] z) { return Arrays.stream(z).map(Math::log).toArray(); }

    static int auswerten(Path basis, Path dir, Map<String, Object> pl, RAgent.Lern lern, int nNetze) throws Exception {
        Map<String, List<Map<String, Object>>> res = new LinkedHashMap<>(); double cpu = 0;
        for (String c : CONDS) { List<Map<String, Object>> l = new ArrayList<>(); for (int i = 0; i < nNetze; i++) { Map<String, Object> n = Json.obj(RPilot.normal(Json.lies(Files.readString(dir.resolve(c + "-" + (SEED0 + i) + ".json"))))); l.add(n); cpu += RPilot.nz(n.get("sek")); } res.put(c, l); }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Pilot Versuch 6 – nicht bestätigend; alle Schwellen/Netzanzahlen sind VORSCHLAEGE, nicht eingefroren");
        out.put("netzeProBedingung", nNetze); out.put("seeds", SEED0 + "-" + (SEED0 + nNetze - 1)); out.put("konstanten", RPilot.konstanten(lern)); out.put("rechenzeitSekundenSummeNetze", cpu); out.put("planer", pl);
        Map<String, Object> bed = new LinkedHashMap<>(); Map<String, double[]> zs = new LinkedHashMap<>();
        for (String c : CONDS) {
            List<Map<String, Object>> ns = res.get(c); Map<String, Object> b = new LinkedHashMap<>(); Map<String, Object> rf = Json.obj(pl.get(ref(c)));
            double[] z = RPilot.col(ns, RPilot::zNet); zs.put(c, z);
            b.put("gewinnanteilB", RPilot.boot(RPilot.col(ns, n -> RPilot.nz(n.get("gewinnanteilB"))), false));
            b.put("v1ZMedian", RPilot.boot(z, true)); b.put("v1ZProNetz", z);
            b.put("SReg_absolut", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v1")[0]), true)); b.put("SAndere_absolut", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v1")[1]), true));
            for (int modus = 0; modus < 2; modus++) {
                final int mo = modus; double pf = c.equals("RF") ? Double.NaN : RPilot.anteil(RPilot.arr(rf, "v2Modus" + modus));
                double[] fr = RPilot.col(ns, n -> RPilot.anteil(RPilot.arr(n, "v2m" + mo)));
                b.put("v2Modus" + modus + "AnteilRegulationszuerst", RPilot.boot(fr, false)); b.put("v2Modus" + modus + "Planer", pf);
                b.put("v2Modus" + modus + "UeberschussUeberPlaner", RPilot.boot(Arrays.stream(fr).map(x -> x - (Double.isNaN(pf) ? 0.5 : pf)).toArray(), false));
            }
            b.put("v4Vor", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v4")[0]), false)); b.put("v4Waehrend", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v4")[1]), false)); b.put("v4Nach", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v4")[2]), false));
            b.put("v4WaehrendMinusVor", RPilot.boot(RPilot.col(ns, n -> RPilot.arr(n, "v4")[1] - RPilot.arr(n, "v4")[0]), false));
            b.put("vorhersagefehlerGesundheit", RPilot.boot(RPilot.col(ns, n -> RPilot.nz(n.get("vwFehlerGesundheit"))), false)); b.put("vorhersagefehlerAbrutsch", RPilot.boot(RPilot.col(ns, n -> RPilot.nz(n.get("vwFehlerAbrutsch"))), false));
            int nb = lern.episoden / RLauf.BLOCK; double[] kv = new double[nb];
            for (int k = 0; k < nb; k++) { final int kk = k; kv[k] = Arrays.stream(RPilot.col(ns, n -> RPilot.arr(n, "kurve")[kk])).average().orElse(0); }
            b.put("lernkurve", kv);
            bed.put(c, b);
        }
        out.put("bedingungen", bed);
        Rng pr = new Rng(77);
        String[][] konf = {{"RZ", "RW"}, {"RN", "RW"}, {"RT", "RK0"}}, expl = {{"RA", "RW"}, {"RO", "RW"}, {"RZ", "RK0"}, {"RN", "RK0"}};
        out.put("vergleicheBestaetigendVorgeschlagen_H1a_H1b_H2", test(konf, zs, pr)); out.put("vergleicheExplorativ", test(expl, zs, pr));
        out.put("vorschlaege", vorschlaege(zs, konf));
        Files.writeString(basis.resolve(OUT + "/pilot.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        List<Object> roh = new ArrayList<>();
        for (String c : CONDS) for (Map<String, Object> n : res.get(c)) { Map<String, Object> k = new LinkedHashMap<>(n); k.put("bedingung", c); Map<String, Object> v3 = new LinkedHashMap<>(Json.obj(k.get("v3"))); v3.remove("zSerie"); k.put("v3", v3); roh.add(k); }
        Files.writeString(basis.resolve(OUT + "/pilot-roh.json"), Json.schreibe(roh), StandardCharsets.UTF_8);
        for (String c : CONDS) {
            Map<String, Object> b = Json.obj(bed.get(c)); double[] z = (double[]) b.get("v1ZMedian"), sr = (double[]) b.get("SReg_absolut"), so = (double[]) b.get("SAndere_absolut");
            System.out.printf("%s: Gewinnanteil %.2f | Z-Median %.2f [%.2f; %.2f] | S_reg %.4f [%.4f; %.4f] S_andere %.4f [%.4f; %.4f] | V2(0) Ueberschuss %.2f | V4 waehrend-vor %.2f | Vorhersagefehler Gesundheit %.3f%n", c,
                ((double[]) b.get("gewinnanteilB"))[0], z[0], z[1], z[2], sr[0], sr[1], sr[2], so[0], so[1], so[2], ((double[]) b.get("v2Modus0UeberschussUeberPlaner"))[0], ((double[]) b.get("v4WaehrendMinusVor"))[0], ((double[]) b.get("vorhersagefehlerGesundheit"))[0]);
        }
        System.out.println("VORSCHLAEGE, nicht eingefroren: " + Json.schreibe(out.get("vorschlaege")));
        System.out.println("Bestaetigend (Holm): " + Json.schreibe(out.get("vergleicheBestaetigendVorgeschlagen_H1a_H1b_H2"))); System.out.println("Explorativ (Holm): " + Json.schreibe(out.get("vergleicheExplorativ")));
        return 0;
    }

    /** Einseitige Permutationstests auf log Z (erste > zweite), Holm innerhalb der Familie. */
    static List<Object> test(String[][] paare, Map<String, double[]> zs, Rng pr) {
        double[] p = new double[paare.length];
        for (int i = 0; i < p.length; i++) p[i] = Stats.permutationsP(lg(zs.get(paare[i][0])), lg(zs.get(paare[i][1])), pr, 5000);
        double[] h = RPilot.holm(p); List<Object> l = new ArrayList<>();
        for (int i = 0; i < p.length; i++) l.add(Map.of("vergleich", "log Z: " + paare[i][0] + " > " + paare[i][1], "p", p[i], "pHolm", h[i]));
        return l;
    }

    static Map<String, Object> vorschlaege(Map<String, double[]> zs, String[][] konf) {
        Map<String, Object> v = new LinkedHashMap<>(); v.put("hinweis", "VORSCHLAEGE, nicht eingefroren");
        double[] a = zs.get("RK0"), b = zs.get("RU"), nullZ = new double[a.length + b.length]; System.arraycopy(a, 0, nullZ, 0, a.length); System.arraycopy(b, 0, nullZ, a.length, b.length);
        v.put("nullschwelleZ_95Perzentil_RK0undRU", RPilot.quantil(nullZ, .95));
        Rng r = new Rng(424242); List<Object> tab = new ArrayList<>();
        for (int N : new int[]{20, 30, 40, 50, 60}) {
            Map<String, Object> m = new LinkedHashMap<>(); m.put("N", N);
            for (String[] k : konf) {
                double[] x = lg(zs.get(k[0])), y = lg(zs.get(k[1])); int ok = 0, reps = 200;
                for (int i = 0; i < reps; i++) if (Stats.permutationsP(RPilot.zieh(x, N, r), RPilot.zieh(y, N, r), r, 1000) < 0.05 / 3) ok++;
                m.put("power_" + k[0] + ">" + k[1] + "_p<0,0167", ok / (double) reps);
            }
            tab.add(m);
        }
        v.put("powerTabelleBootstrap", tab);
        return v;
    }
}
