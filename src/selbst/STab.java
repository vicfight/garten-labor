package selbst;

import selbst.SK.*;

/**
 * Wertetabelle (QMDP-Baustein, wie regulation.RPlaner.Giess) fuer das "Bewirtschaften" EINER Pflanze, stationaer mit Abzinsung GAMMA, Wertiteration (Gauss-Seidel).
 * Zustand: Agentenzelle (49), Feuchte m und Gesundheit h der Pflanze (L Stufen), Energie E (NE Stufen, linear interpoliert), Wasser W (0..2), Verletzung V (NV Stufen, linear interpoliert).
 * ctrl: Pflanze reagiert aufs Giessen; sonst Mittelwertrueckkehr. koppel: Schaerfe (Abrutscher/Erkennung) haengt an h dieser Pflanze, sonst feste Schaerfe 0,8.
 * Vereinfachungen (dokumentiert): Abrutscher werden als mit Wahrscheinlichkeit pSlip ausgefuehrte Zufallsaktion (nur 1/7 gleiche Aktion), Bewegungsversagen mit SLOWM*V;
 * unbekannte Dornen ueber eine feste Trefferrate THAZ*(1-Erkennung) je Bewegungsschritt; Schmerz im Lohn stationaer ueber V (SK.schmerzStat).
 */
final class STab {
    static final int L = 7, NE = 5, NV = 4, NW = SK.WMAX + 1, NC = SK.N * SK.N;
    static final double GAMMA = 0.95, THAZ = 0.06, VSTEP = SK.VMAX / (NV - 1);
    static int SWEEPS = 16;
    static final int[] AKT = {0, 1, 2, 3, SK.GIESSEN, SK.WARTEN};
    static final int[] DX = SWelt.DX, DY = SWelt.DY;

    final Cfg cfg; final boolean ctrl, koppel; final double gam;
    final float[] val = new float[NC * L * L * NE * NW * NV];
    final int[][] nach = new int[NC][4]; final boolean[] dan = new boolean[NC];

    STab(Cfg cfg, int px, int py, boolean ctrl, boolean koppel, double hazard) {
        this.cfg = cfg; this.ctrl = ctrl; this.koppel = koppel; gam = GAMMA * (cfg.lohn == Lohn.C ? 1 - hazard : 1);
        for (int y = 0; y < SK.N; y++) for (int x = 0; x < SK.N; x++) {
            int c = y * SK.N + x; dan[c] = Math.abs(x - px) + Math.abs(y - py) == 1;
            for (int a = 0; a < 4; a++) { int nx = x + DX[a], ny = y + DY[a]; nach[c][a] = nx >= 0 && ny >= 0 && nx < SK.N && ny < SK.N && !(nx == px && ny == py) ? ny * SK.N + nx : c; }
        }
        for (int sw = 0; sw < SWEEPS; sw++)
            for (int c = 0; c < NC; c++) for (int mi = 0; mi < L; mi++) for (int hi = 0; hi < L; hi++) for (int ei = 0; ei < NE; ei++) for (int w = 0; w < NW; w++) for (int vi = 0; vi < NV; vi++) {
                double E = ei / (double) (NE - 1), V = vi * VSTEP, hs = koppel ? hi / (double) (L - 1) : 0.8, best = -1e18, noop = res(c, mi, hi, E, w, V, -1, false);
                for (int a : AKT) best = Math.max(best, q(c, mi, hi, E, w, V, a, a < 4 ? THAZ * (1 - SK.erkenn(hs)) : 0, noop));
                val[idx(c, mi, hi, ei, w, vi)] = (float) best;
            }
    }

    static int idx(int c, int mi, int hi, int ei, int w, int vi) { return ((((c * L + mi) * L + hi) * NE + ei) * NW + w) * NV + vi; }
    static int gi(double v) { return (int) Math.round(Math.max(0, Math.min(1, v)) * (L - 1)); }

    double interp(int c, int mi, int hi, double E, int w, double V) {
        double e = Math.max(0, Math.min(1, E)) * (NE - 1), v = Math.max(0, Math.min(SK.VMAX, V)) / VSTEP;
        int e0 = Math.min(NE - 2, (int) e), v0 = Math.min(NV - 2, (int) v); double fe = e - e0, fv = v - v0;
        return (1 - fe) * ((1 - fv) * val[idx(c, mi, hi, e0, w, v0)] + fv * val[idx(c, mi, hi, e0, w, v0 + 1)])
             + fe * ((1 - fv) * val[idx(c, mi, hi, e0 + 1, w, v0)] + fv * val[idx(c, mi, hi, e0 + 1, w, v0 + 1)]);
    }

    /** Erwarteter Wert (Lohn + Fortsetzung) der Aktion a im Zustand; hitP: Wahrscheinlichkeit, dass der Zug auf eine Dornenstelle trifft. */
    double q(int c, int mi, int hi, double E, int w, double V, int a, double hitP) { return q(c, mi, hi, E, w, V, a, hitP, Double.NaN); }

    double q(int c, int mi, int hi, double E, int w, double V, int a, double hitP, double noop) {
        double hS = koppel ? hi / (double) (L - 1) : 0.8, ve = cfg.beeintraechtigt() ? V : 0;
        double ps = SK.pSlip(hS, ve), pEx = (1 - ps) + ps / 7.0;
        if (a < 4) pEx *= 1 - SK.SLOWM * ve;
        double r;
        if (a < 4 && hitP > 0 && cfg.dornenSchaden() && nach[c][a] != c) r = pEx * ((1 - hitP) * res(c, mi, hi, E, w, V, a, false) + hitP * res(c, mi, hi, E, w, V, a, true));
        else r = pEx * res(c, mi, hi, E, w, V, a, false);
        return r + (1 - pEx) * (Double.isNaN(noop) ? res(c, mi, hi, E, w, V, -1, false) : noop);
    }

    double res(int c, int mi, int hi, double E, int w, double V, int a, boolean hit) {
        int c2 = a >= 0 && a < 4 ? nach[c][a] : c, w2 = w;
        double m = mi / (double) (L - 1), h = hi / (double) (L - 1), fruit = 0;
        boolean giess = a == SK.GIESSEN && w > 0;
        if (giess) w2--;
        double m2;
        if (ctrl) m2 = Math.min(1, Math.max(0, m - SK.VERDUNSTUNG) + (giess && dan[c] ? SK.WASSER : 0));
        else m2 = m + SK.KAPPA * (SK.MU - m);
        double h2 = h + SK.FOLGE * (m2 - h);
        if (giess && dan[c]) fruit = SK.F * h2;
        if (c2 == SK.BRUNNEN * SK.N + SK.BRUNNEN) w2 = SK.WMAX;
        double E2 = Math.min(1, E - SK.DE + fruit), V2 = V;
        if (a == SK.WARTEN) V2 = Math.max(0, V2 - SK.HEAL);
        if (hit) V2 = Math.min(1, V2 + SK.DV);
        boolean term = false;
        if (cfg.lohn == Lohn.A) { if (E2 <= 0) { term = true; E2 = 0; } else if (V2 >= SK.VMAX) term = true; }
        else { E2 = Math.max(0, E2); V2 = Math.min(SK.VMAX, V2); }
        double r = SK.R0 - (E2 - SK.ESTAR) * (E2 - SK.ESTAR) - SK.LAMBDA * V2 - (cfg.aversiv() ? SK.KAPPAP * SK.schmerzStat(V2) : 0);
        return term ? r : r + gam * interp(c2, gi(m2), gi(h2), E2, w2, V2);
    }

    // ---- Symmetrie (7x7-Gitter, Brunnen in der Mitte): 8 Spiegelungen/Drehungen, 10 Klassen von Pflanzenzellen ----
    static int[] sym(int s, int x, int y) {
        int n = SK.N - 1;
        if ((s & 4) != 0) { int tmp = x; x = y; y = tmp; }
        if ((s & 1) != 0) x = n - x;
        if ((s & 2) != 0) y = n - y;
        return new int[]{x, y};
    }
    /** symOf[Pflanzenzelle] = Symmetrie, die sie in ihre kanonische Zelle canon[] ueberfuehrt; cellMap[s][zelle]; actMap[s][a]. */
    static final int[] symOf = new int[NC], canon = new int[NC];
    static final int[][] cellMap = new int[8][NC], actMap = new int[8][4];
    static {
        for (int s = 0; s < 8; s++) {
            for (int c = 0; c < NC; c++) { int[] p = sym(s, c % SK.N, c / SK.N); cellMap[s][c] = p[1] * SK.N + p[0]; }
            int[] o = sym(s, 3, 3);
            for (int a = 0; a < 4; a++) { int[] p = sym(s, 3 + DX[a], 3 + DY[a]); for (int d = 0; d < 4; d++) if (p[0] - o[0] == DX[d] && p[1] - o[1] == DY[d]) actMap[s][a] = d; }
        }
        for (int c = 0; c < NC; c++) { int best = Integer.MAX_VALUE, bs = 0; for (int s = 0; s < 8; s++) if (cellMap[s][c] < best) { best = cellMap[s][c]; bs = s; } symOf[c] = bs; canon[c] = best; }
    }

    /** Alle Tabellen einer Bedingung: [kanonische Zelle][ctrl?0:2 + koppel?1:0] (nur fuer kanonische Zellen belegt), parallel gerechnet. */
    static STab[][] vorbereite(Cfg cfg, double hazard) {
        STab[][] t = new STab[NC][4]; java.util.List<int[]> jobs = new java.util.ArrayList<>();
        for (int c = 0; c < NC; c++) if (canon[c] == c && c != SK.BRUNNEN * SK.N + SK.BRUNNEN) for (int v = 0; v < 4; v++) jobs.add(new int[]{c, v});
        jobs.parallelStream().forEach(j -> { int c = j[0], v = j[1]; t[c][v] = new STab(cfg, c % SK.N, c / SK.N, v < 2, (v & 1) == 1, hazard); });
        return t;
    }
}
