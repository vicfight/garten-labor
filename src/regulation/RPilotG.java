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

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) if (s.equals("--g-lerntor")) return lerntor(basis, a);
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
}
