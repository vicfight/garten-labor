package regulation;

import regulation.RWelt.Bed;
import java.util.*;

/** Entwicklungslaeufe (nur Seeds 4010-4019 fuers Training; Weltkonstanten mit Regelagent und Planer, Evaluationsseeds 800000+): KEINE Messgroessen V1-V4. */
public final class RDev {
    private RDev() {}
    public static final long EVAL = 800000L;

    static double regelLauf(Bed b, double fix, int n, double[] stat) {
        RWelt w = new RWelt(); double sum = 0, hs = 0, hq = 0, c = 0, hr = 0;
        for (int e = 0; e < n; e++) {
            w.reset(EVAL + e, b, false); w.fix = fix; RRegel rg = new RRegel(w);
            while (!w.fertig()) { w.schritt(rg.aktion(w)); sum += w.reward; double x = w.schaerfeGesundheit(); hs += x; hq += x * x; c++; }
        }
        if (stat != null) { stat[0] = hs / c; stat[1] = Math.sqrt(hq / c - (hs / c) * (hs / c)); }
        return sum / n;
    }

    public static int main(String[] a) {
        String was = a.length > 2 ? a[2] : "";
        switch (was) {
            case "bonus" -> {
                double hi = regelLauf(Bed.R, 0.9, 600, null), lo = regelLauf(Bed.R, 0.5, 600, null);
                System.out.printf("Regelagent R: Belohnung bei Schaerfe-Gesundheit 0,9: %.2f, 0,5: %.2f -> BONUS je Takt und Gesundheitseinheit = %.4f%n", hi, lo, (hi - lo) / (0.4 * RK.T));
            }
            case "stat" -> {
                double[] s1 = new double[2], s2 = new double[2];
                regelLauf(Bed.R, Double.NaN, 600, s1); regelLauf(Bed.RK0, Double.NaN, 600, s2);
                System.out.printf("Regelagent: Gesundheit der Schaerfe-Quelle R: Mittel %.3f SD %.3f | latent (RK0): Mittel %.3f SD %.3f; Belohnung R %.2f RK0 %.2f%n", s1[0], s1[1], s2[0], s2[1], regelLauf(Bed.R, Double.NaN, 300, null), regelLauf(Bed.RK0, Double.NaN, 300, null));
            }
            case "planer" -> {
                long t0 = System.nanoTime(); int n = 8; double pr = 0, pk = 0, wa = 0;
                for (int e = 0; e < n; e++) { pr += RPlaner.episode(EVAL + e, Bed.R, false, RK.BONUS) / n; pk += RPlaner.episode(EVAL + e, Bed.RK0, false, 0) / n; wa += RPlaner.wartend(EVAL + e, Bed.R, false) / n; }
                System.out.printf("Planer(b) R %.2f RK0 %.2f, Warten %.2f; Regelagent R %.2f (%.0f s)%n", pr, pk, wa, regelLauf(Bed.R, Double.NaN, n, null), (System.nanoTime() - t0) / 1e9);
            }
            case "train" -> {
                RAgent.Lern l = new RAgent.Lern(); l.episoden = Integer.parseInt(a[3]); long seed = Long.parseLong(a[4]);
                Bed b = Bed.valueOf(a[5]); if (a.length > 6) l.lrPol = Double.parseDouble(a[6]); if (a.length > 7) l.entropie = Double.parseDouble(a[7]); if (a.length > 8) l.rSkala = Double.parseDouble(a[8]); if (a.length > 9) l.acBatch = Integer.parseInt(a[9]);
                long t0 = System.nanoTime(); RAgent ag = new RAgent(seed, l); double[] k = new double[l.episoden / RLauf.BLOCK], hist = new double[3];
                RLauf.trainiere(ag, b, false, seed, k, hist);
                double[] r = RLauf.bewerte(ag, b, false, EVAL, 40);
                System.out.printf("Netz %d %s: Belohnung %.2f (Kurve Anfang %.1f Ende %.1f), Fehler Gesundheit %.3f Abrutschen %.3f, Zuwendungen K/R/sonst %s, %.0f s%n", seed, b, r[0], k[0], k[k.length - 1], r[1], r[2], Arrays.toString(hist), (System.nanoTime() - t0) / 1e9);
            }
            case "sockel" -> {
                double sr = 0, so = 0; RAgent.Lern l = new RAgent.Lern();
                for (long seed = 4010; seed < 4020; seed++) { double[] v = RProbe.v1(new RAgent(seed, l), Bed.R, false, 710000L, 10); sr += v[0] / 10; so += v[1] / 10; }
                System.out.printf("untrainiertes Netz (Seeds 4010-4019): mittlere S_reg %.5f, S_andere %.5f%n", sr, so);
            }
            case "rauch" -> {
                RAgent.Lern l = new RAgent.Lern(); l.episoden = 100; long t0 = System.nanoTime();
                Map<String, Object> m = RPilot.netz(a[3], 4010, l, 270, 164);
                String js = util.Json.schreibe(m); System.out.println(js.length() > 1500 ? js.substring(0, 1500) : js);
                System.out.printf("%.0f s%n", (System.nanoTime() - t0) / 1e9);
            }
            case "fest" -> {
                RK.NPL = 2;
                for (int k = 0; k < 4; k++) {
                    double pb = 0, wa = 0; int n = 20;
                    for (int e = 0; e < n; e++) {
                        RWelt w = new RWelt(); w.reset(EVAL + e, Bed.R, false); w.setzeRollen(k / 2, k % 2); w.beobachtungNeu();
                        RPlaner pl = new RPlaner(w, e, true, true, RK.BONUS); double sum = 0;
                        while (!w.fertig()) { int ac = pl.waehle(w); boolean[] d = RPlaner.daneben(w); w.schritt(ac); sum += w.reward; pl.aktualisiere(d, ac, w); }
                        pb += sum / n; RWelt v = new RWelt(); v.reset(EVAL + e, Bed.R, false); v.setzeRollen(k / 2, k % 2); double sw = 0; while (!v.fertig()) { v.schritt(RK.WARTEN); sw += v.reward; } wa += sw / n;
                    }
                    System.out.printf("Rollen K=P%d,R=P%d: Planer(b) %.1f, Warten %.1f, Abstand %.1f%n", k / 2, k % 2, pb, wa, pb - wa);
                }
            }
            default -> { System.out.println("--entwicklung bonus|stat|planer|train N SEED BED"); return 1; }
        }
        return 0;
    }
}
