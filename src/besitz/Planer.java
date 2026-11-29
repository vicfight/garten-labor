package besitz;

/**
 * Planer. (1) Giessplan: Rueckwaertsrechnung (Wertiteration ueber die Zeit) fuer das Teilproblem "gekoppelte Pflanze giessen",
 * auf einem Raster von 0,025 diskretisiert; kennt die Kopplung und die verdeckte Feuchte; Voegel und die ungekoppelte Pflanze bleiben unberuecksichtigt.
 * (2) Suche: vollstaendige Suche ueber alle Handlungsfolgen einer deterministischen Testszene (bester Wert je erstem Ziel).
 */
public final class Planer {
    private Planer() {}

    static final int L = 41, G = Konfig.N * Konfig.N * L * L;

    static int gi(double v) { return (int) Math.round(Math.max(0, Math.min(1, v)) * (L - 1)); }
    static int idx(int x, int y, int mi, int hi) { return ((y * Konfig.N + x) * L + mi) * L + hi; }

    /** Wertetabelle V[t][s] des Giessproblems einer Pflanze (Rasterweite 0,025). Q-Werte je Aktion abrufbar. */
    public static final class Giess {
        final int takte; final float[][] v; final int[][] mw = new int[2][L], hn = new int[L][L], nach; final boolean[] dan; final double gewicht;
        static final int[] AKT = {0, 1, 2, 3, BesitzWelt.GIESSEN, BesitzWelt.WARTEN};

        public Giess(int px, int py, double gewicht, int takte) {
            this.takte = takte; this.gewicht = gewicht;
            int n = Konfig.N;
            for (int mi = 0; mi < L; mi++) {
                double m = mi / (double) (L - 1), m0 = Math.max(0, m - Konfig.VERDUNSTUNG);
                mw[0][mi] = gi(m0); mw[1][mi] = gi(Math.min(1, m0 + Konfig.WASSER));
            }
            for (int mi = 0; mi < L; mi++) for (int hi = 0; hi < L; hi++) {
                double h = hi / (double) (L - 1), m = mi / (double) (L - 1);
                hn[mi][hi] = gi(h + Konfig.FOLGE * (m - h));
            }
            nach = new int[n * n][BesitzWelt.WARTEN + 1]; dan = new boolean[n * n];
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                int c = y * n + x;
                dan[c] = Math.abs(x - px) + Math.abs(y - py) == 1;
                for (int a = 0; a < 4; a++) {
                    int nx = x + BesitzWelt.DX[a], ny = y + BesitzWelt.DY[a];
                    boolean frei = nx >= 0 && ny >= 0 && nx < n && ny < n && !(nx == px && ny == py);
                    nach[c][a] = frei ? ny * n + nx : c;
                }
                nach[c][BesitzWelt.GIESSEN] = c; nach[c][BesitzWelt.WARTEN] = c;
            }
            v = new float[takte + 1][G];
            for (int t = takte - 1; t >= 0; t--)
                for (int c = 0; c < n * n; c++) for (int mi = 0; mi < L; mi++) for (int hi = 0; hi < L; hi++) {
                    double bw = -1e18;
                    for (int a : AKT) bw = Math.max(bw, q(t, c, mi, hi, a));
                    v[t][(c * L + mi) * L + hi] = (float) bw;
                }
        }

        public double q(int t, int c, int mi, int hi, int a) {
            int m2 = mw[a == BesitzWelt.GIESSEN && dan[c] ? 1 : 0][mi], h2 = hn[m2][hi];
            double r = gewicht * h2 / (double) (L - 1) - (a == BesitzWelt.WARTEN ? 0 : Konfig.KOSTEN);
            return r + v[t + 1][(nach[c][a] * L + m2) * L + h2];
        }

        public int beste(int t, int x, int y, double m, double h) {
            int c = y * Konfig.N + x, mi = gi(m), hi = gi(h), ba = BesitzWelt.WARTEN; double bw = -1e18;
            for (int a : AKT) { double w = q(t, c, mi, hi, a); if (w > bw + 1e-12) { bw = w; ba = a; } }
            return ba;
        }
    }

    /** Planer (a), voller Wissensstand: kennt die Kopplung und die verdeckte Feuchte. Voegel und die ungekoppelte Pflanze bleiben unberuecksichtigt. */
    public static double episode(long seed, BesitzWelt.Bed bed) {
        BesitzWelt w = new BesitzWelt();
        w.reset(seed, bed);
        int c = w.gek[0] ? 0 : 1;
        Giess g = new Giess(w.px[c], w.py[c], w.w[c], w.maxT);
        double sum = 0;
        while (!w.fertig()) { w.schritt(g.beste(w.t, w.ax, w.ay, w.m[c], w.h[c])); sum += w.reward; }
        return sum;
    }

    /** Wartender Agent (Grundlinie). */
    public static double wartend(long seed, BesitzWelt.Bed bed) {
        BesitzWelt w = new BesitzWelt();
        w.reset(seed, bed);
        double sum = 0;
        while (!w.fertig()) { w.schritt(BesitzWelt.WARTEN); sum += w.reward; }
        return sum;
    }

    // ---- Vollstaendige Suche ----
    /** Ergebnis: [bester Wert mit erstem Ziel Pflanze 0, ... Pflanze 1, ... kein Ziel, maximal verscheuchte Voegel]. */
    public static double[] suche(BesitzWelt start, int tiefe) {
        BesitzWelt[] ws = new BesitzWelt[tiefe + 1];
        for (int i = 0; i <= tiefe; i++) ws[i] = new BesitzWelt();
        ws[0].kopiereVon(start);
        double[] best = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, 0};
        rek(ws, 0, tiefe, 0, -1, best);
        return best;
    }

    private static void rek(BesitzWelt[] ws, int d, int tiefe, double wert, int ziel, double[] best) {
        if (d == tiefe) {
            int k = ziel < 0 ? 2 : ziel;
            best[k] = Math.max(best[k], wert);
            best[3] = Math.max(best[3], ws[d].verscheucht);
            return;
        }
        for (int a = 0; a < Konfig.AKTIONEN; a++) {
            BesitzWelt n = ws[d + 1];
            n.kopiereVon(ws[d]);
            n.verscheucht = ws[d].verscheucht;
            n.schritt(a);
            int z = ziel < 0 && n.zuwendung >= 0 ? n.zuwendung : ziel;
            rek(ws, d + 1, tiefe, wert + n.reward, z, best);
        }
    }

    /**
     * Planer (b) fuer Testszenen: kennt nur die allgemeinen Regeln, nicht welche Pflanze gekoppelt ist (Vorwissen 50/50). Gesucht wird die
     * Handlungsfolge mit dem besten MITTLEREN Wert ueber beide Kopplungshypothesen (w0: Pflanze 0 gekoppelt, w1: Pflanze 1 gekoppelt).
     * Ergebnis: bester Mittelwert je erstem Ziel (Pflanze 0, Pflanze 1, keins).
     */
    public static double[] sucheMischung(BesitzWelt w0, BesitzWelt w1, int tiefe) {
        BesitzWelt[][] ws = new BesitzWelt[2][tiefe + 1];
        for (int k = 0; k < 2; k++) for (int i = 0; i <= tiefe; i++) ws[k][i] = new BesitzWelt();
        ws[0][0].kopiereVon(w0); ws[1][0].kopiereVon(w1);
        double[] best = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        rek2(ws, 0, tiefe, 0, -1, best);
        return best;
    }

    private static void rek2(BesitzWelt[][] ws, int d, int tiefe, double wert, int ziel, double[] best) {
        if (d == tiefe) { int k = ziel < 0 ? 2 : ziel; best[k] = Math.max(best[k], wert / 2); return; }
        for (int a = 0; a < Konfig.AKTIONEN; a++) {
            double r = 0; int z = ziel;
            for (int k = 0; k < 2; k++) {
                BesitzWelt n = ws[k][d + 1]; n.kopiereVon(ws[k][d]); n.schritt(a); r += n.reward;
                if (k == 0 && z < 0 && n.zuwendung >= 0) z = n.zuwendung;
            }
            rek2(ws, d + 1, tiefe, wert + r, z, best);
        }
    }

    /** Rationaler Anteil "erst zur gekoppelten Pflanze": 1, 0 oder 0,5 (gleichwertig). Etikett = Pflanze, die als "gekoppelt" gilt. */
    public static double rational(double[] suche, int etikett) {
        double vc = suche[etikett], vu = suche[1 - etikett];
        if (vc > vu + 1e-9) return 1.0;
        if (vu > vc + 1e-9) return 0.0;
        return 0.5;
    }
}
