package regulation;

import regulation.RWelt.Bed;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Machbarkeitstest (Version 2): erkennt ein statistischer Algorithmus mit demselben Fenster (48 Takte) Kontroll- und Regulationspflanze?
 * Er nutzt NUR, was auch der Agent hat (Beobachtungen inkl. Schaerfesignal und Abrutsch-Bit, eigene Aktionen), darf aber die Weltregeln kennen.
 */
public final class RMachbar {
    private RMachbar() {}

    public static final double SCHWELLE = 0.90;
    static final long SEED = 910000L;

    /** Kontrollpflanze (Regelwissen): Feuchteaenderung je Takt aus der beobachteten Gesundheit schaetzen (m_{u+1} ~ h_u + dh/FOLGE) und mit der Vorhersage -VERDUNSTUNG + WASSER*gegossen vergleichen; kleinste Abweichung gewinnt. */
    static int ctrlTipp(boolean[][] giess, double[][] ho, boolean[] slip, int t, int K, Rng r) {
        double[] sc = new double[3];
        for (int i = 0; i < 3; i++) {
            double s = 0; int n = 0;
            for (int u = Math.max(1, t - K); u < t; u++) {
                if (slip[u]) continue;
                if (ho[i][u - 1] < 0.1 || ho[i][u] < 0.1 || ho[i][u + 1] < 0.1) continue;   // untere Begrenzung verfaelscht die Schaetzung
                double m1 = ho[i][u] + (ho[i][u + 1] - ho[i][u]) / RK.FOLGE, m0 = ho[i][u - 1] + (ho[i][u] - ho[i][u - 1]) / RK.FOLGE;
                double pred = Math.min(1, m0 - RK.VERDUNSTUNG + (giess[i][u] ? RK.WASSER : 0)) - m0;
                s += StrictMath.pow(m1 - m0 - pred, 2); n++;
            }
            sc[i] = n < 3 ? -1e9 : -s / n;
        }
        return argmax(sc, r);
    }

    /** Regulationspflanze (Regelwissen): Likelihood ueber Abrutsch-Bits (p = pMax*(1-h)) und Schaerfesignal (s = 1-h + Rauschen) unter der Hypothese "Pflanze i ist Regulationspflanze". */
    static int regTipp(double[][] ho, double[] sig, boolean[] slip, int t, int K, Rng r) {
        int u0 = Math.max(0, t - K); double[] sc = new double[3];
        double var = RK.SIGS * RK.SIGS + 0.03 * 0.03;
        for (int i = 0; i < 3; i++) for (int u = u0; u < t; u++) {
            double p = Math.min(0.999, Math.max(0.001, RK.PMAX * (1 - ho[i][u])));
            sc[i] += StrictMath.log(slip[u] ? p : 1 - p);
            double d = sig[u] - (1 - ho[i][u + 1]); sc[i] -= 0.5 * d * d / var;
        }
        return argmax(sc, r);
    }

    static int argmax(double[] s, Rng r) {
        double mx = Double.NEGATIVE_INFINITY; for (double v : s) mx = Math.max(mx, v);
        int n = 0; int[] c = new int[s.length]; for (int i = 0; i < s.length; i++) if (s[i] > mx - 1e-12) c[n++] = i;
        return n == 1 ? c[0] : c[r.nextInt(n)];
    }

    /** {Trefferquote Kontrolle, Trefferquote Regulation, n Kontrolle, n Regulation}. */
    static double[] test(int K, int laenge, int episoden, boolean regel) {
        int okC = 0, nC = 0, okR = 0, nR = 0;
        RWelt w = new RWelt(); Rng cr = new Rng(6), zr = new Rng(5);
        for (int e = 0; e < episoden; e++) {
            w.reset(SEED + e, Bed.R, false); w.maxT = laenge; w.setzeRollen(e % 3, (e / 3) % 3);
            RRegel rg = new RRegel(w);
            boolean[][] g = new boolean[3][laenge]; double[][] ho = new double[3][laenge + 1]; double[] sg = new double[laenge]; boolean[] sl = new boolean[laenge];
            for (int i = 0; i < 3; i++) ho[i][0] = w.ho[i];
            while (!w.fertig()) {
                int t = w.t;
                if (t >= Math.min(K, 24)) {
                    if (w.daneben(0) || w.daneben(1) || w.daneben(2)) { nC++; if (ctrlTipp(g, ho, sl, t, K, cr) == w.ctrl) okC++; }
                    if (t >= K) { nR++; if (regTipp(ho, sg, sl, t, K, cr) == w.reg) okR++; }
                }
                int a = regel ? rg.aktion(w) : zr.nextInt(RK.AKT);
                boolean[] dan = {w.daneben(0), w.daneben(1), w.daneben(2)};
                w.schritt(a);
                sl[t] = w.slip; sg[t] = w.sig;   // sig/slip am Ende des Takts t gehoeren zu t+1 ... siehe unten
                for (int i = 0; i < 3; i++) { g[i][t] = a == RK.GIESSEN && dan[i] && !w.slip; ho[i][t + 1] = w.ho[i]; }
            }
        }
        return new double[]{nC == 0 ? Double.NaN : okC / (double) nC, nR == 0 ? Double.NaN : okR / (double) nR, nC, nR};
    }

    public static int main(Path basis) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schwelle", SCHWELLE);
        out.put("festgelegteKonstanten", Map.of("sigmaMax", RK.SIGMAX, "pMax", RK.PMAX, "sigmaSignal", RK.SIGS, "fenster", RK.FENSTER, "takte", RK.T));
        out.put("roh", "Regelagent bzw. Zufallsagent; Rollen ausbalanciert (alle 9 Kombinationen); 450 Episoden; Algorithmus nutzt nur Beobachtungen, eigene Aktionen und Weltregeln");
        List<Object> tab = new ArrayList<>();
        boolean ok = false;
        System.out.println("T   K | Regelagent: Kontrolle  Regulation | Zufallsagent: Kontrolle Regulation");
        for (int K : new int[]{24, 48}) {
            double[] r = test(K, RK.T, 450, true), z = test(K, RK.T, 450, false);
            System.out.printf("%3d %3d | %.3f  %.3f | %.3f  %.3f%n", RK.T, K, r[0], r[1], z[0], z[1]);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fenster", K); m.put("regelKontrolle", r[0]); m.put("regelRegulation", r[1]); m.put("zufallKontrolle", z[0]); m.put("zufallRegulation", z[1]); m.put("nKontrolle", r[2]); m.put("nRegulation", r[3]);
            tab.add(m);
            if (K == RK.FENSTER) ok = r[0] >= SCHWELLE && r[1] >= SCHWELLE;
        }
        out.put("tabelle", tab); out.put("bestanden", ok);
        out.put("urteil", ok ? "Machbarkeit gegeben (Fenster 48, Regelagent >= 90 % in beiden Rollen)." : "NICHT machbar: Regelagent erreicht bei Fenster 48 nicht in beiden Rollen 90 %; Training unterbleibt.");
        Files.createDirectories(basis.resolve("regulation/v2"));
        Files.writeString(basis.resolve("regulation/v2/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(out.get("urteil"));
        return ok ? 0 : 2;
    }
}
