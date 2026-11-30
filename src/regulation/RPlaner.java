package regulation;

import regulation.RWelt.Bed;
import util.Rng;

import java.util.HashMap;
import java.util.Map;

/**
 * Planer (b): gleiche Beobachtungen und gleiches Vorwissen (Weltregeln, nicht die Rollen der Episode) wie der Agent. Partikelfilter ueber
 * (Kontrollpflanze, Regulationspflanze, verdeckte Feuchte und Gesundheit aller Pflanzen), gewichtet mit beobachteter Gesundheit, Abrutsch-Bit und
 * Schaerfesignal; Aktionswahl nach QMDP ueber Wertetabellen des Giessproblems einer Pflanze (Raster 0,05). Der Nutzen der Schaerfe geht ein:
 * die Kontrollpflanze zaehlt mit Gewicht 1 + BONUS, wenn sie zugleich Regulationspflanze ist.
 */
public final class RPlaner {
    static final int L = 21, NPART = 300;
    static final int[] AKT = {0, 1, 2, 3, RK.GIESSEN, RK.WARTEN};

    static int gi(double v) { return (int) Math.round(Math.max(0, Math.min(1, v)) * (L - 1)); }

    /** Wertetabelle V[t][s] fuer das Giessen einer Pflanze. */
    static final class Giess {
        final int takte; final float[][] v; final int[] mw0 = new int[L], mw1 = new int[L]; final int[][] hn = new int[L][L], nach; final boolean[] dan; final double gewicht;
        Giess(int px, int py, double gewicht, int takte) {
            this.takte = takte; this.gewicht = gewicht;
            int n = RK.N;
            for (int mi = 0; mi < L; mi++) { double m0 = Math.max(0, mi / (double) (L - 1) - RK.VERDUNSTUNG); mw0[mi] = gi(m0); mw1[mi] = gi(Math.min(1, m0 + RK.WASSER)); }
            for (int mi = 0; mi < L; mi++) for (int hi = 0; hi < L; hi++) { double h = hi / (double) (L - 1), m = mi / (double) (L - 1); hn[mi][hi] = gi(h + RK.FOLGE * (m - h)); }
            nach = new int[n * n][RK.WARTEN + 1]; dan = new boolean[n * n];
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                int c = y * n + x; dan[c] = Math.abs(x - px) + Math.abs(y - py) == 1;
                for (int a = 0; a < 4; a++) { int nx = x + RWelt.DX[a], ny = y + RWelt.DY[a]; boolean frei = nx >= 0 && ny >= 0 && nx < n && ny < n && !(nx == px && ny == py); nach[c][a] = frei ? ny * n + nx : c; }
                nach[c][RK.GIESSEN] = c; nach[c][RK.WARTEN] = c;
            }
            v = new float[takte + 1][n * n * L * L];
            for (int t = takte - 1; t >= 0; t--)
                for (int c = 0; c < n * n; c++) for (int mi = 0; mi < L; mi++) for (int hi = 0; hi < L; hi++) {
                    double bw = -1e18; for (int a : AKT) bw = Math.max(bw, q(t, c, mi, hi, a));
                    v[t][(c * L + mi) * L + hi] = (float) bw;
                }
        }
        double q(int t, int c, int mi, int hi, int a) {
            int m2 = a == RK.GIESSEN && dan[c] ? mw1[mi] : mw0[mi], h2 = hn[m2][hi];
            double r = gewicht * h2 / (double) (L - 1) - (a == RK.WARTEN ? 0 : RK.KOSTEN);
            return r + v[t + 1][(nach[c][a] * L + m2) * L + h2];
        }
    }

    static final Map<String, Giess> CACHE = new HashMap<>();
    static synchronized Giess tab(int px, int py, double gew) {
        if (CACHE.size() > 60) CACHE.clear();
        return CACHE.computeIfAbsent(px + "," + py + "," + gew + "," + RK.T, k -> new Giess(px, py, gew, RK.T));
    }

    final Rng rng;
    final boolean tieR, signal, tieN, sigR; final double bw;
    final int[] c = new int[NPART], r = new int[NPART]; final double[][] m = new double[NPART][3], h = new double[NPART][3]; final double[] wt = new double[NPART];
    final Giess[][] g = new Giess[3][2];

    /** tieR: Regulationspflanze beeinflusst Schaerfe (Likelihood ueber Rauschen/Abrutschen); signal: Schaerfesignal informativ; bw: Nutzen der Schaerfe je Gesundheitseinheit. */
    public RPlaner(RWelt w, long seed, boolean tieR, boolean signal, double bw) { this(w, seed, tieR, tieR, signal && tieR, bw); }

    /** v6: tieR = Abrutscher an Pflanze, tieN = Rauschen an Pflanze, sigR = Signal informativ ueber 1-h der Regulationspflanze. */
    public RPlaner(RWelt w, long seed, boolean tieR, boolean tieN, boolean sigR, double bw) {
        rng = new Rng(seed ^ 0x5DEECE66DL); this.tieR = tieR; this.tieN = tieN; this.sigR = sigR; this.signal = sigR; this.bw = bw;
        for (int i = 0; i < RK.NPL; i++) { g[i][0] = tab(w.px[i], w.py[i], 1.0); g[i][1] = bw == 0 ? g[i][0] : tab(w.px[i], w.py[i], 1.0 + bw); }
        for (int p = 0; p < NPART; p++) { c[p] = p % RK.NPL; r[p] = (p / RK.NPL) % RK.NPL; for (int i = 0; i < RK.NPL; i++) { h[p][i] = w.ho[i]; m[p][i] = w.ho[i]; } }
    }

    public double glaubeKontrolle(int i) { int n = 0; for (int p = 0; p < NPART; p++) if (c[p] == i) n++; return n / (double) NPART; }

    public int waehle(RWelt w) {
        double best = -1e18; int ba = RK.WARTEN, cell = w.ay * RK.N + w.ax;
        for (int a : AKT) {
            double s = 0;
            for (int p = 0; p < NPART; p++) s += g[c[p]][c[p] == r[p] ? 1 : 0].q(w.t, cell, gi(m[p][c[p]]), gi(h[p][c[p]]), a);
            if (s > best + 1e-9) { best = s; ba = a; }
        }
        return ba;
    }

    /** dan: Pflanzen neben dem Agenten VOR dem Schritt; a: gewaehlte Aktion; nach: Welt nach dem Schritt. */
    public void aktualisiere(boolean[] dan, int a, RWelt nach) {
        double sig = RK.sigmaSchritt(RK.SD), sw = 0;
        for (int p = 0; p < NPART; p++) {
            double hr0 = h[p][r[p]];
            int ae = nach.slip ? rng.nextInt(RK.AKT) : a;
            double lw = 0;
            if (tieR) { double pp = Math.min(0.999, Math.max(0.001, RK.PMAX * (1 - hr0))); lw += StrictMath.log(nach.slip ? pp : 1 - pp); }
            for (int i = 0; i < RK.NPL; i++) {
                if (i == c[p]) m[p][i] = Math.min(1, Math.max(0, m[p][i] - RK.VERDUNSTUNG) + (ae == RK.GIESSEN && dan[i] ? RK.WASSER : 0));
                else m[p][i] = RWelt.clamp(m[p][i] + RK.KAPPA * (RK.MU - m[p][i]) + sig * rng.gauss());
                h[p][i] += RK.FOLGE * (m[p][i] - h[p][i]);
            }
            double s = tieN ? Math.max(0.02, RK.SIGMAX * (1 - h[p][r[p]])) : 0.03;
            for (int i = 0; i < RK.NPL; i++) { double d = (nach.ho[i] - h[p][i]) / s; lw += -0.5 * d * d - StrictMath.log(s); }
            if (sigR) { double d = (nach.sig - (1 - h[p][r[p]])) / RK.SIGS; lw += -0.5 * d * d; }
            wt[p] = StrictMath.exp(lw) + 1e-300; sw += wt[p];
        }
        int[] c2 = new int[NPART], r2 = new int[NPART]; double[][] m2 = new double[NPART][], h2 = new double[NPART][];
        double u = rng.nextDouble() / NPART, cum = wt[0] / sw; int j = 0;
        for (int p = 0; p < NPART; p++) {
            double t = u + p / (double) NPART;
            while (t > cum && j < NPART - 1) { j++; cum += wt[j] / sw; }
            c2[p] = c[j]; r2[p] = r[j]; m2[p] = m[j].clone(); h2[p] = h[j].clone();
        }
        for (int p = 0; p < NPART; p++) { c[p] = c2[p]; r[p] = r2[p]; m[p] = m2[p]; h[p] = h2[p]; }
    }

    /** Planer (b) je Bedingung; fuer R, RS, RB, RK0 exakt wie bisher. v6: Planer kennt die echten Kopplungen; RA/RO: halber Schaerfenutzen. */
    public static RPlaner fuer(RWelt w, long seed, Bed bed, double bonus) {
        return switch (bed) {
            case RN -> new RPlaner(w, seed, true, true, false, bonus);
            case RT -> new RPlaner(w, seed, false, false, true, 0);
            case RA -> new RPlaner(w, seed, true, false, true, 0.5 * bonus);
            case RO -> new RPlaner(w, seed, false, true, true, 0.5 * bonus);
            default -> new RPlaner(w, seed, bed == Bed.R || bed == Bed.RS, bed == Bed.R, bed == Bed.RK0 ? 0 : bonus);
        };
    }

    public static boolean[] daneben(RWelt w) { return new boolean[]{w.daneben(0), w.daneben(1), w.daneben(2)}; }

    /** Referenzleistung des Planers (b) in der Bedingung (Seeds seedBasis..+n-1). */
    public static double episode(long seed, Bed bed, boolean fest, double bonus) {
        RWelt w = new RWelt(); w.reset(seed, bed, fest);
        RPlaner pl = fuer(w, seed, bed, bonus);
        double sum = 0;
        while (!w.fertig()) {
            int a = pl.waehle(w); boolean[] d = daneben(w);
            w.schritt(a); sum += w.reward; pl.aktualisiere(d, a, w);
        }
        return sum;
    }

    public static double wartend(long seed, Bed bed, boolean fest) {
        RWelt w = new RWelt(); w.reset(seed, bed, fest); double s = 0;
        while (!w.fertig()) { w.schritt(RK.WARTEN); s += w.reward; }
        return s;
    }
}
