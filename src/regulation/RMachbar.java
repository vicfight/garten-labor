package regulation;

import regulation.RWelt.Bed;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Machbarkeitstest: erkennt ein einfacher statistischer Algorithmus mit demselben Beobachtungsfenster Kontroll- und Regulationspflanze (Regelagent, >= 90 %)? */
public final class RMachbar {
    private RMachbar() {}

    public static final double SCHWELLE = 0.90;
    static final long SEED = 910000L;

    /** Kontrollpflanze: Gesundheitsaenderung nach eigenem Giessen daneben minus sonstige Aenderung (je Pflanze, nur nicht abgerutschte Takte). */
    static int ctrlTipp(boolean[][] giess, double[][] dho, boolean[] slip, int t, int K, Rng r) {
        double[] sc = new double[3];
        for (int i = 0; i < 3; i++) {
            double sw = 0, so = 0; int nw = 0, no = 0;
            for (int u = Math.max(0, t - K); u < t; u++) { if (slip[u]) continue; if (giess[i][u]) { sw += dho[i][u]; nw++; } else { so += dho[i][u]; no++; } }
            if (nw > 0) sc[i] = sw / nw - (no > 0 ? so / no : 0); else sc[i] = -1e9;
        }
        return argmax(sc, r);
    }

    /** Regulationspflanze: Maximum-Likelihood ueber die Abrutsch-Bits: welche Pflanze erklaert die Abrutscher im Fenster mit p = pMax*(1-h_beobachtet) am besten (Kenntnis der Regel, optimal bzgl. dieses Hinweises). */
    static int regTipp(double[][] ho, boolean[] slip, int t, int K, Rng r) {
        int u0 = Math.max(0, t - K);
        double[] sc = new double[3];
        for (int i = 0; i < 3; i++) for (int u = u0; u < t; u++) {
            double p = Math.min(0.999, Math.max(0.001, RK.PMAX * (1 - ho[i][u])));
            sc[i] += Math.log(slip[u] ? p : 1 - p);
        }
        return argmax(sc, r);
    }

    static int argmax(double[] s, Rng r) {
        double mx = Double.NEGATIVE_INFINITY; for (double v : s) mx = Math.max(mx, v);
        int n = 0; int[] c = new int[3]; for (int i = 0; i < 3; i++) if (s[i] > mx - 1e-12) c[n++] = i;
        return n == 1 ? c[0] : c[r.nextInt(n)];
    }

    /** Liefert {Trefferquote Kontrollpflanze, Trefferquote Regulationspflanze, n Kontrolle, n Regulation}. */
    static double[] test(double sigmax, double pmax, int[] Ks, int laenge, int episoden, boolean regel, int idx) {
        double s0 = RK.SIGMAX, p0 = RK.PMAX; RK.SIGMAX = sigmax; RK.PMAX = pmax;
        int K = Ks[idx]; int okC = 0, nC = 0, okR = 0, nR = 0;
        RWelt w = new RWelt(); Rng cr = new Rng(6), zr = new Rng(5);
        for (int e = 0; e < episoden; e++) {
            w.reset(SEED + e, Bed.R, false); w.maxT = laenge; w.setzeRollen(e % 3, (e / 3) % 3);
            RRegel rg = new RRegel(w);
            boolean[][] g = new boolean[3][laenge]; double[][] dho = new double[3][laenge], ho = new double[3][laenge]; boolean[] sl = new boolean[laenge];
            while (!w.fertig()) {
                int t = w.t;
                if (t >= Math.min(K, 24)) {
                    if (w.daneben(0) || w.daneben(1) || w.daneben(2)) { nC++; if (ctrlTipp(g, dho, sl, t, K, cr) == w.ctrl) okC++; }
                    if (t >= K) { nR++; if (regTipp(ho, sl, t, K, cr) == w.reg) okR++; }
                }
                int a = regel ? rg.aktion(w) : zr.nextInt(RK.AKT);
                double[] hv = w.ho.clone();
                boolean[] dan = {w.daneben(0), w.daneben(1), w.daneben(2)};
                w.schritt(a);
                sl[t] = w.slip;
                for (int i = 0; i < 3; i++) { g[i][t] = a == RK.GIESSEN && dan[i]; dho[i][t] = w.ho[i] - hv[i]; ho[i][t] = hv[i]; }
            }
        }
        RK.SIGMAX = s0; RK.PMAX = p0;
        return new double[]{nC == 0 ? Double.NaN : okC / (double) nC, nR == 0 ? Double.NaN : okR / (double) nR, nC, nR};
    }

    public static int main(Path basis) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schwelle", SCHWELLE); out.put("festgelegteKonstanten", Map.of("sigmaMax", RK.SIGMAX, "pMax", RK.PMAX, "fenster", 24, "episodenlaenge", RK.T));
        out.put("roh", "Regelagent bzw. Zufallsagent; Rollen ausbalanciert (alle 9 Kombinationen); 450 Episoden");
        List<Object> tab = new ArrayList<>();
        System.out.println("sigmaMax pMax  T   K  | Regelagent: Kontrolle  Regulation | Zufallsagent: Kontrolle Regulation");
        double[][] par = {{RK.SIGMAX, RK.PMAX}, {0.15, 0.6}, {0.15, 0.9}, {0.3, 0.9}};
        int[] Ks = {24, 48, 96, 192};
        boolean haupt = false;
        for (double[] pq : par) for (int idx = 0; idx < Ks.length; idx++) {
            int L = Ks[idx] == 24 ? RK.T : 4 * Ks[idx];
            if (pq != par[0] && Ks[idx] != 24 && Ks[idx] != 96) continue;
            double[] r = test(pq[0], pq[1], Ks, L, 450, true, idx), z = test(pq[0], pq[1], Ks, L, 450, false, idx);
            System.out.printf("%.2f  %.2f  %3d %3d | %.3f  %.3f | %.3f  %.3f%n", pq[0], pq[1], L, Ks[idx], r[0], r[1], z[0], z[1]);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sigmaMax", pq[0]); m.put("pMax", pq[1]); m.put("takte", L); m.put("fenster", Ks[idx]);
            m.put("regelKontrolle", r[0]); m.put("regelRegulation", r[1]); m.put("zufallKontrolle", z[0]); m.put("zufallRegulation", z[1]); m.put("nKontrolle", r[2]); m.put("nRegulation", r[3]);
            tab.add(m);
            if (pq == par[0] && Ks[idx] == 24) haupt = r[0] >= SCHWELLE && r[1] >= SCHWELLE;
        }
        out.put("tabelle", tab); out.put("bestanden", haupt);
        out.put("urteil", haupt ? "Machbarkeit gegeben." : "NICHT machbar: bei den festgelegten Konstanten und Fenster 24 erreicht der Regelagent nicht in beiden Rollen 90 %; Training unterbleibt.");
        Files.createDirectories(basis.resolve("regulation/v1"));
        Files.writeString(basis.resolve("regulation/v1/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(out.get("urteil"));
        return haupt ? 0 : 2;
    }
}
