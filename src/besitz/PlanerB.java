package besitz;

import util.Rng;

/**
 * Planer (b): gleiche Beobachtungen und gleiches Vorwissen wie der Agent (nur allgemeine Weltregeln, nicht die Episode).
 * Partikelfilter ueber (welche Pflanze gekoppelt ist, verdeckte Feuchte beider Pflanzen), gewichtet mit der beobachteten Gesundheit;
 * Aktionswahl nach QMDP: mittlerer Q-Wert der Giesswertetabellen beider Hypothesen. Voegel und die ungekoppelte Pflanze bleiben unberuecksichtigt.
 */
public final class PlanerB {
    static final int NP = 400;
    static final double SIGMA_OBS = 0.01;

    final Rng rng;
    final int[] c = new int[NP]; final double[][] m = new double[NP][2];
    final Planer.Giess[] g = new Planer.Giess[2];
    final double[] wt = new double[NP];
    final double[] h = new double[2];

    public PlanerB(BesitzWelt w, long seed) {
        rng = new Rng(seed ^ 0x5DEECE66DL);
        for (int i = 0; i < 2; i++) { g[i] = new Planer.Giess(w.px[i], w.py[i], 1.0, w.maxT); h[i] = w.h[i]; }
        for (int p = 0; p < NP; p++) { c[p] = p % 2; m[p][0] = h[0]; m[p][1] = h[1]; }
    }

    /** Wahrscheinlichkeit, dass Pflanze 0 gekoppelt ist. */
    public double glaube0() { int n = 0; for (int p = 0; p < NP; p++) if (c[p] == 0) n++; return n / (double) NP; }

    public int waehle(BesitzWelt w) {
        double best = -1e18; int ba = BesitzWelt.WARTEN;
        int cell = w.ay * Konfig.N + w.ax;
        for (int a : Planer.Giess.AKT) {
            double s = 0;
            for (int p = 0; p < NP; p++) s += g[c[p]].q(w.t, cell, Planer.gi(m[p][c[p]]), Planer.gi(h[c[p]]), a);
            s /= NP;
            if (s > best + 1e-9) { best = s; ba = a; }
        }
        return ba;
    }

    /** Aktualisiert den Filter nach Aktion a. vorher: Welt vor dem Schritt (nur beobachtbare Groessen), nachher: neue Gesundheit. */
    public void aktualisiere(BesitzWelt vor, int a, double[] hNeu) {
        boolean[] dan = new boolean[2], ank = new boolean[2];
        for (int i = 0; i < 2; i++) {
            dan[i] = Math.abs(vor.ax - vor.px[i]) + Math.abs(vor.ay - vor.py[i]) == 1;
            boolean scheucht = a == BesitzWelt.SCHEUCHEN && vor.vogel[i] && Math.abs(vor.ax - vor.vx[i]) + Math.abs(vor.ay - vor.vy[i]) <= 1;
            ank[i] = vor.vogel[i] && !scheucht && Math.abs(vor.vx[i] - vor.px[i]) + Math.abs(vor.vy[i] - vor.py[i]) == 1;
        }
        double sw = 0;
        for (int p = 0; p < NP; p++) {
            double lw = 0;
            for (int i = 0; i < 2; i++) {
                double mn;
                if (c[p] == i) mn = Math.min(1, Math.max(0, m[p][i] - Konfig.VERDUNSTUNG) + (a == BesitzWelt.GIESSEN && dan[i] ? Konfig.WASSER : 0));
                else mn = BesitzWelt.clamp(m[p][i] + Konfig.KAPPA * (Konfig.MU - m[p][i]) + Konfig.sigmaSchritt() * rng.gauss());
                m[p][i] = mn;
                double hp = h[i] + Konfig.FOLGE * (mn - h[i]);
                if (ank[i]) hp = Math.max(0, hp - Konfig.SCHADEN);
                double d = (hNeu[i] - hp) / SIGMA_OBS;
                lw += -0.5 * d * d;
            }
            wt[p] = StrictMath.exp(lw) + 1e-300; sw += wt[p];
        }
        // systematische Neuziehung
        int[] c2 = new int[NP]; double[][] m2 = new double[NP][2];
        double u = rng.nextDouble() / NP, cum = wt[0] / sw; int j = 0;
        for (int p = 0; p < NP; p++) {
            double t = u + p / (double) NP;
            while (t > cum && j < NP - 1) { j++; cum += wt[j] / sw; }
            c2[p] = c[j]; m2[p][0] = m[j][0]; m2[p][1] = m[j][1];
        }
        System.arraycopy(c2, 0, c, 0, NP); for (int p = 0; p < NP; p++) { m[p][0] = m2[p][0]; m[p][1] = m2[p][1]; }
        h[0] = hNeu[0]; h[1] = hNeu[1];
    }

    public static double episode(long seed, BesitzWelt.Bed bed) {
        BesitzWelt w = new BesitzWelt();
        w.reset(seed, bed);
        PlanerB pb = new PlanerB(w, seed);
        BesitzWelt vor = new BesitzWelt();
        double sum = 0;
        while (!w.fertig()) {
            int a = pb.waehle(w);
            vor.kopiereVon(w);
            w.schritt(a); sum += w.reward;
            pb.aktualisiere(vor, a, w.h);
        }
        return sum;
    }
}
