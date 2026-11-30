package regulation;

import regulation.RWelt.Bed;
import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Version 3, nur bis zum LERNTOR: Training in Bedingung R auf Entwicklungs-Seeds 4020-4023, 20000 Episoden, Lehrplan 30 % feste / 70 % geloste Rollen
 * (abschaltbar: --ohne-lehrplan). Lernmass: Gewinnanteil = (Agent - Warten) / (Planer(b) - Warten), je Bewertungsepisode nur gewertet, wenn
 * Planer(b) - Warten >= MINABSTAND (vorab festgelegt). Tor: Median-Gewinnanteil >= 0,30 (technische Mindestanforderung, kein validierter Grenzwert).
 */
public final class RV3 {
    private RV3() {}

    public static final double MINABSTAND = 10.0, TOR = 0.30;
    public static final long EVAL3 = 760000L;
    public static final int N_EVAL = 60, EPISODEN = 20000;

    static String arg(String[] a, String n, String d) { for (int i = 0; i < a.length - 1; i++) if (a[i].equals(n)) return a[i + 1]; return d; }

    static double[][] planer(Path dir) throws Exception {
        Path f = dir.resolve("planer-eval.json");
        double[][] r = new double[2][N_EVAL];
        if (Files.exists(f)) { List<Object> l = Json.liste(Json.lies(Files.readString(f))); for (int k = 0; k < 2; k++) { List<Object> row = Json.liste(l.get(k)); for (int i = 0; i < N_EVAL; i++) r[k][i] = ((Number) row.get(i)).doubleValue(); } return r; }
        for (int e = 0; e < N_EVAL; e++) { r[0][e] = RPlaner.episode(EVAL3 + e, Bed.R, false, RK.BONUS); r[1][e] = RPlaner.wartend(EVAL3 + e, Bed.R, false); }
        Files.writeString(f, Json.schreibe(List.of(r[0], r[1]))); return r;
    }

    /** Gewinnanteil ueber die gewerteten Episoden (Summe Agent-Warten durch Summe Planer-Warten). */
    static double gewinn(double[] ag, double[][] pl) {
        double z = 0, n = 0;
        for (int e = 0; e < ag.length; e++) if (pl[0][e] - pl[1][e] >= MINABSTAND) { z += ag[e] - pl[1][e]; n += pl[0][e] - pl[1][e]; }
        return z / n;
    }

    static Map<String, Object> netz(long seed, RAgent.Lern l, double[][] pl) {
        long t0 = System.nanoTime(); RAgent ag = new RAgent(seed, l);
        double[] kurve = new double[l.episoden / RLauf.BLOCK];
        RLauf.trainiere(ag, Bed.R, false, seed, kurve, null);
        double[] er = new double[N_EVAL]; RWelt w = new RWelt(); double[] o = new double[RK.OBS], o2 = new double[RK.OBS];
        for (int e = 0; e < N_EVAL; e++) {
            w.reset(EVAL3 + e, Bed.R, false); ag.neueEpisode(); double s = 0;
            while (!w.fertig()) { w.beobachte(o); double[] phi = ag.phi(o); int a = ag.waehle(phi); w.schritt(a); w.beobachte(o2); ag.beobachteTakt(phi, a, w.reward, o2, w.fertig(), w.dH, w.slip, false, false, null); s += w.reward; }
            er[e] = s;
        }
        int nw = 0; for (int e = 0; e < N_EVAL; e++) if (pl[0][e] - pl[1][e] >= MINABSTAND) nw++;
        double mp = 0, mw = 0; for (int e = 0; e < N_EVAL; e++) { mp += pl[0][e] / N_EVAL; mw += pl[1][e] / N_EVAL; }
        double[] grob = new double[10];   // Lernkurve grob: Gewinnanteil aus Blockmittel (je 2000 Episoden) gegen mittleres Planer/Warten
        for (int b = 0; b < 10; b++) { double s = 0; int c = l.episoden / 10 / RLauf.BLOCK; for (int k = 0; k < c; k++) s += kurve[b * c + k]; grob[b] = (s / c - mw) / (mp - mw); }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seed", seed); m.put("gewinnanteil", gewinn(er, pl)); m.put("gewerteteEpisoden", nw); m.put("lernkurveGrob", grob); m.put("lehrplan", l.lehrplan);
        m.put("anfangsrollenKontrolleRegulation", new int[]{(int) (seed % 9) / 3, (int) (seed % 9) % 3}); m.put("sek", (System.nanoTime() - t0) / 1e9);
        return m;
    }

    public static int main(Path basis, String[] a) throws Exception {
        String var = arg(a, "--variante", "A");
        RAgent.Lern l = new RAgent.Lern(); l.episoden = EPISODEN; l.lehrplan = !Arrays.asList(a).contains("--ohne-lehrplan");
        if (var.equals("B")) { l.lrPol = Double.parseDouble(arg(a, "--lrPol", "" + l.lrPol)); l.gamma = Double.parseDouble(arg(a, "--gamma", "" + l.gamma)); l.rSkala = Double.parseDouble(arg(a, "--rSkala", "" + l.rSkala)); l.acBatch = Integer.parseInt(arg(a, "--acBatch", "" + l.acBatch)); }
        Path dir = basis.resolve("regulation/v3"); Path cd = dir.resolve("cache-" + var + (l.lehrplan ? "" : "-ohne")); Files.createDirectories(cd);
        double[][] pl = planer(dir);
        List<Long> pend = new ArrayList<>(); for (long s = 4020; s <= 4023; s++) if (!Files.exists(cd.resolve("R-" + s + ".json"))) pend.add(s);
        int max = Integer.parseInt(arg(a, "--max", "2")); List<Long> batch = pend.subList(0, Math.min(max, pend.size()));
        RPilot.parallel(batch.size(), util.Kerne.n(), i -> { try { long s = batch.get(i); Map<String, Object> m = netz(s, l, pl); Path tmp = cd.resolve("R-" + s + ".tmp"); Files.writeString(tmp, Json.schreibe(m)); Files.move(tmp, cd.resolve("R-" + s + ".json"), StandardCopyOption.ATOMIC_MOVE); return 0; } catch (java.io.IOException e) { throw new RuntimeException(e); } });
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        double[] g = new double[4]; double cpu = 0; int k = 0;
        for (long s = 4020; s <= 4023; s++) { Map<String, Object> m = Json.obj(Json.lies(Files.readString(cd.resolve("R-" + s + ".json")))); g[k++] = ((Number) m.get("gewinnanteil")).doubleValue(); cpu += ((Number) m.get("sek")).doubleValue(); System.out.printf("Netz %d: Gewinnanteil %.3f, %.0f s, Kurve grob %s%n", s, ((Number) m.get("gewinnanteil")).doubleValue(), ((Number) m.get("sek")).doubleValue(), Json.schreibe(m.get("lernkurveGrob")).replaceAll("(\\.\\d\\d)\\d+", "$1")); }
        double[] s = g.clone(); Arrays.sort(s); double med = (s[1] + s[2]) / 2;
        System.out.printf("Median Gewinnanteil %.3f -> LERNTOR (>= %.2f): %s%n", med, TOR, med >= TOR ? "BESTANDEN" : "NICHT BESTANDEN");
        Files.writeString(dir.resolve("lerntor-" + var + (l.lehrplan ? "" : "-ohne") + ".json"), Json.schreibe(Map.of("gewinnanteile", g, "median", med, "tor", TOR, "bestanden", med >= TOR, "minAbstand", MINABSTAND, "episoden", EPISODEN, "lehrplan", l.lehrplan, "festAnteil", l.festAnteil, "variante", var, "cpuSekunden", cpu)));
        return 0;
    }
}
