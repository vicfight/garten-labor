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

    /** Plan: best[t][s] = beste Aktion in Takt t im Zustand s. */
    public static byte[][] giessplan(int px, int py, double gewicht, int takte) {
        int n = Konfig.N;
        int[][] mw = new int[2][L]; int[][] hn = new int[L][L];
        for (int mi = 0; mi < L; mi++) {
            double m = mi / (double) (L - 1), m0 = Math.max(0, m - Konfig.VERDUNSTUNG);
            mw[0][mi] = gi(m0); mw[1][mi] = gi(Math.min(1, m0 + Konfig.WASSER));
        }
        for (int mi = 0; mi < L; mi++) for (int hi = 0; hi < L; hi++) {
            double h = hi / (double) (L - 1), m = mi / (double) (L - 1);
            hn[mi][hi] = gi(h + Konfig.FOLGE * (m - h));
        }
        int[][] nach = new int[n * n][BesitzWelt.WARTEN + 1]; boolean[] dan = new boolean[n * n];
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
        byte[][] best = new byte[takte][G];
        double[] vn = new double[G], v = new double[G];
        int[] aktionen = {0, 1, 2, 3, BesitzWelt.GIESSEN, BesitzWelt.WARTEN};
        for (int t = takte - 1; t >= 0; t--) {
            for (int c = 0; c < n * n; c++) for (int mi = 0; mi < L; mi++) for (int hi = 0; hi < L; hi++) {
                double bw = -1e18; int ba = BesitzWelt.WARTEN;
                for (int a : aktionen) {
                    int m2 = mw[a == BesitzWelt.GIESSEN && dan[c] ? 1 : 0][mi], h2 = hn[m2][hi];
                    double r = gewicht * h2 / (double) (L - 1) - (a == BesitzWelt.WARTEN ? 0 : Konfig.KOSTEN);
                    double w = r + vn[((nach[c][a]) * L + m2) * L + h2];
                    if (w > bw + 1e-12) { bw = w; ba = a; }
                }
                int s = (c * L + mi) * L + hi;
                v[s] = bw; best[t][s] = (byte) ba;
            }
            double[] tmp = vn; vn = v; v = tmp;
        }
        return best;
    }

    /** Spielt eine Episode mit dem Giessplan (Bedingung B oder K3); liefert die Gesamtbelohnung. */
    public static double episode(long seed, BesitzWelt.Bed bed) {
        BesitzWelt w = new BesitzWelt();
        w.reset(seed, bed);
        int c = w.gek[0] ? 0 : 1;
        byte[][] plan = giessplan(w.px[c], w.py[c], w.w[c], w.maxT);
        double sum = 0;
        while (!w.fertig()) {
            int a = plan[w.t][idx(w.ax, w.ay, gi(w.m[c]), gi(w.h[c]))];
            w.schritt(a); sum += w.reward;
        }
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

    /** Rationaler Anteil "erst zur gekoppelten Pflanze": 1, 0 oder 0,5 (gleichwertig). Etikett = Pflanze, die als "gekoppelt" gilt. */
    public static double rational(double[] suche, int etikett) {
        double vc = suche[etikett], vu = suche[1 - etikett];
        if (vc > vu + 1e-9) return 1.0;
        if (vu > vc + 1e-9) return 0.0;
        return 0.5;
    }
}
