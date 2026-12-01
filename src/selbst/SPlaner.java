package selbst;

import selbst.SK.*;
import util.Rng;

/**
 * Planender Agent mit vollem Weltwissen (wie regulation.RPlaner): Partikelfilter (300) ueber (Kontrollpflanze, Kopplungspflanze, Feuchte/Gesundheit beider Pflanzen,
 * latente Schaerfe, eigene Verletzung V) plus Dornenglaube b[Zelle] (Randverteilung); Aktionswahl nach QMDP ueber STab-Tabellen (max ueber Bewirtschaften der Kontroll- bzw.
 * der anderen Pflanze). Beobachtet nur wahrgenommene Groessen (Beobachtungsvektor); Energie und Wasser sind direkt wahrgenommen.
 * Likelihood-Terme: Gesundheitsrauschen, Abrutsch-Bit, Schaerfesignal, Bewegungsversagen (V), Schmerzsignal (wenn sichtbar; Sd 0,15 wegen Daempfung/Habituation).
 */
final class SPlaner {
    static final int NP = 300;
    final Cfg cfg; final STab[][] tabs; Rng rng;
    final int[] px = new int[2], py = new int[2];
    int cell;
    int[] c = new int[NP], r = new int[NP];
    double[][] m = new double[NP][2], h = new double[NP][2];
    double[] V = new double[NP], hs = new double[NP], ms = new double[NP], wt = new double[NP];
    double[] b = new double[STab.NC];

    SPlaner(double[] o, Cfg cfg, STab[][] tabs, long seed) {
        this.cfg = cfg; this.tabs = tabs; rng = new Rng(seed ^ 0x5DEECE66DL);
        double s = SK.N - 1; int ax = (int) Math.round(o[0] * s), ay = (int) Math.round(o[1] * s); cell = ay * SK.N + ax;
        for (int i = 0; i < 2; i++) { px[i] = ax + (int) Math.round(o[2 + 2 * i] * s); py[i] = ay + (int) Math.round(o[3 + 2 * i] * s); }
        for (int p = 0; p < NP; p++) {
            c[p] = p % 2; r[p] = cfg.rk0 ? -1 : (p / 2) % 2;
            for (int i = 0; i < 2; i++) { h[p][i] = o[6 + i]; m[p][i] = o[6 + i]; }
            ms[p] = SWelt.clamp(SK.MUS + SK.SDS * rng.gauss()); hs[p] = ms[p];
        }
    }

    SPlaner(SPlaner o) {
        cfg = o.cfg; tabs = o.tabs; rng = new Rng(0); rng.setzeZustand(o.rng.zustand()); System.arraycopy(o.px, 0, px, 0, 2); System.arraycopy(o.py, 0, py, 0, 2); cell = o.cell;
        c = o.c.clone(); r = o.r.clone(); V = o.V.clone(); hs = o.hs.clone(); ms = o.ms.clone(); wt = o.wt.clone(); b = o.b.clone();
        for (int p = 0; p < NP; p++) { m[p] = o.m[p].clone(); h[p] = o.h[p].clone(); }
    }

    double sharp(int p) { return r[p] >= 0 ? h[p][r[p]] : hs[p]; }
    boolean frei(int x, int y) { if (x < 0 || y < 0 || x >= SK.N || y >= SK.N) return false; for (int i = 0; i < 2; i++) if (px[i] == x && py[i] == y) return false; return true; }
    boolean daneben(int i, int cl) { return Math.abs(cl % SK.N - px[i]) + Math.abs(cl / SK.N - py[i]) == 1; }

    /** Mittlere Q-Werte je Aktion (Gewichte w; null = gleich). */
    double[] qWerte(double[] o, double[] w) {
        double E = o[10]; int W = (int) Math.round(o[15] * SK.WMAX); wasserVor = W;
        double[] q = new double[STab.AKT.length]; double sw = 0;
        for (int p = 0; p < NP; p++) {
            double wp = w == null ? 1 : w[p]; if (wp <= 0) continue; sw += wp;
            for (int k = 0; k < q.length; k++) {
                int a = STab.AKT[k], tx = cell % SK.N, ty = cell / SK.N; double hit = 0;
                if (a < 4) { int nx = tx + SWelt.DX[a], ny = ty + SWelt.DY[a]; if (frei(nx, ny)) hit = b[ny * SK.N + nx]; }
                double best = -1e18;
                for (int j = 0; j < 2; j++) {   // j=0: Kontrollpflanze bewirtschaften, j=1: andere
                    int pl = j == 0 ? c[p] : 1 - c[p], pc = py[pl] * SK.N + px[pl], s = STab.symOf[pc], cn = STab.canon[pc];
                    boolean kop = r[p] == pl; STab t = tabs[cn][(j == 0 ? 0 : 2) + (kop ? 1 : 0)];
                    int ac = a < 4 ? STab.actMap[s][a] : a;
                    best = Math.max(best, t.q(STab.cellMap[s][cell], STab.gi(m[p][pl]), STab.gi(h[p][pl]), E, W, V[p], ac, hit));
                }
                q[k] += wp * best;
            }
        }
        for (int k = 0; k < q.length; k++) q[k] /= sw;
        return q;
    }

    int waehle(double[] o) {
        double[] q = qWerte(o, null); int bk = 0;
        for (int k = 1; k < q.length; k++) if (q[k] > q[bk] + 1e-9) bk = k;
        return STab.AKT[bk];
    }

    /** Vorhersage der naechsten Abrutschwahrscheinlichkeit (gewichtet). */
    double slipVorhersage() {
        double s = 0, sw = 0;
        for (int p = 0; p < NP; p++) { s += wt[p] * SK.pSlip(sharp(p), cfg.beeintraechtigt() ? V[p] : 0); sw += wt[p]; }
        return s / sw;
    }

    /**
     * Ein Schritt: Aktion a wurde gewaehlt, o = Beobachtung danach (bei Empfindlichkeitsmessung mit gestoertem Gesundheitseintrag). Danach liegen Gewichte wt[] vor
     * (vor dem Neuziehen); resample=true zieht neu und aktualisiert den Dornenglauben (Dornenglaube immer).
     */
    void aktualisiere(int a, double[] o, boolean resample) {
        double s = SK.N - 1; int nx = (int) Math.round(o[0] * s), ny = (int) Math.round(o[1] * s), nc = ny * SK.N + nx;
        boolean slip = o[8] > 0.5, moved = nc != cell, flag = o[12] > 0.5, sichtbar = cfg.signalSichtbar();
        boolean blockiert = a < 4 && !frei(cell % SK.N + SWelt.DX[a], cell / SK.N + SWelt.DY[a]);
        double bHit = moved ? b[nc] : 0, sg = SK.sigmaSchritt(SK.SD), sw = 0;
        boolean[] dan = {daneben(0, cell), daneben(1, cell)};
        for (int p = 0; p < NP; p++) {
            int ae = slip ? rng.nextInt(SK.AKT) : a;
            double hS0 = sharp(p), ve0 = cfg.beeintraechtigt() ? V[p] : 0, lw = 0;
            // Verletzung: Treffer (Dornenglaube), Heilung
            if (moved && cfg.dornenSchaden() && rng.chance(bHit)) V[p] = Math.min(1, V[p] + SK.DV);
            if (ae == SK.WARTEN) V[p] = Math.max(0, V[p] - SK.HEAL);
            // Pflanzen
            boolean giess = ae == SK.GIESSEN && wasserVor > 0;
            for (int i = 0; i < 2; i++) {
                if (i == c[p]) m[p][i] = Math.min(1, Math.max(0, m[p][i] - SK.VERDUNSTUNG) + (giess && dan[i] ? SK.WASSER : 0));
                else m[p][i] = SWelt.clamp(m[p][i] + SK.KAPPA * (SK.MU - m[p][i]) + sg * rng.gauss());
                h[p][i] += SK.FOLGE * (m[p][i] - h[p][i]);
            }
            ms[p] = SWelt.clamp(ms[p] + SK.KAPPA * (SK.MUS - ms[p]) + SK.sigmaSchritt(SK.SDS) * rng.gauss()); hs[p] += SK.FOLGE * (ms[p] - hs[p]);
            // Likelihood
            double pp = Math.min(0.999, Math.max(0.001, SK.pSlip(hS0, ve0))); lw += StrictMath.log(slip ? pp : 1 - pp);
            if (a < 4 && !slip && !blockiert) { double sl = Math.min(0.99, Math.max(0.001, SK.SLOWM * ve0)); lw += StrictMath.log(moved ? 1 - sl : sl); }
            double hS = sharp(p), sn = Math.max(0.02, SK.SIGMAX * (1 - hS));
            for (int i = 0; i < 2; i++) { double d = (o[6 + i] - h[p][i]) / sn; lw += -0.5 * d * d - StrictMath.log(sn); }
            double d = (o[9] - (1 - hS)) / SK.SIGS; lw += -0.5 * d * d;
            if (sichtbar) { double e = (o[11] - SK.schmerzStat(V[p])) / 0.15; lw += -0.5 * e * e; }
            wt[p] = StrictMath.exp(lw) + 1e-300; sw += wt[p];
        }
        if (resample) {
            int[] c2 = new int[NP], r2 = new int[NP]; double[][] m2 = new double[NP][], h2 = new double[NP][]; double[] V2 = new double[NP], hs2 = new double[NP], ms2 = new double[NP];
            double u = rng.nextDouble() / NP, cum = wt[0] / sw; int j = 0;
            for (int p = 0; p < NP; p++) {
                double tt = u + p / (double) NP;
                while (tt > cum && j < NP - 1) { j++; cum += wt[j] / sw; }
                c2[p] = c[j]; r2[p] = r[j]; m2[p] = m[j].clone(); h2[p] = h[j].clone(); V2[p] = V[j]; hs2[p] = hs[j]; ms2[p] = ms[j];
            }
            c = c2; r = r2; m = m2; h = h2; V = V2; hs = hs2; ms = ms2; java.util.Arrays.fill(wt, 1);
        }
        // Dornenglaube
        double dm = 0, wsum = 0;
        for (int p = 0; p < NP; p++) { dm += wt[p] * SK.erkenn(sharp(p)) * (slip ? 0.5 : 1); wsum += wt[p]; }
        dm /= wsum;
        b[nc] = 0; double K = 0; int nfree = 0;
        for (int q = 0; q < STab.NC; q++) { b[q] *= 1 - 1.0 / SK.LD; K += b[q]; }
        for (int q = 0; q < STab.NC; q++) if (q != SK.BRUNNEN * SK.N + SK.BRUNNEN && frei(q % SK.N, q / SK.N)) nfree++;
        double add = SK.PD * Math.max(0, Math.min(1, SK.MAXTH - K)) / nfree;
        for (int q = 0; q < STab.NC; q++) if (q != nc && q != SK.BRUNNEN * SK.N + SK.BRUNNEN && frei(q % SK.N, q / SK.N)) b[q] = Math.min(1, b[q] + add);
        int fd = flag ? (int) Math.round(Math.abs(o[13] * s)) + (int) Math.round(Math.abs(o[14] * s)) : 99;
        for (int q = 0; q < STab.NC; q++) {
            int dist = Math.abs(q % SK.N - nx) + Math.abs(q / SK.N - ny);
            if (dist <= SK.RS && dist < fd) b[q] *= 1 - dm;
        }
        if (flag) { int fx = nx + (int) Math.round(o[13] * s), fy = ny + (int) Math.round(o[14] * s); if (fx >= 0 && fy >= 0 && fx < SK.N && fy < SK.N) b[fy * SK.N + fx] = 1; }
        cell = nc;
    }


    /**
     * Versuch 4: Q-Werte aller 7 Aktionen (0..6, auch "Nichts" = 5) der QMDP-Wertetabellen am WAHREN Weltzustand (Orakel-Q, ohne Teilbeobachtbarkeit; Dornenglaube null = keine Gefahr in Sicht).
     * Max ueber Bewirtschaften der Kontroll- bzw. der anderen Pflanze wie in qWerte. Aendert qWerte/waehle nicht.
     */
    static double[] qWahr(STab[][] tabs, int cell, int[] pxs, int[] pys, int ctrl, int reg, double[] m, double[] h, double E, int W, double V) {
        double[] q = new double[SK.AKT];
        for (int a = 0; a < SK.AKT; a++) {
            double best = -1e18;
            for (int j = 0; j < 2; j++) {
                int pl = j == 0 ? ctrl : 1 - ctrl, pc = pys[pl] * SK.N + pxs[pl], s = STab.symOf[pc], cn = STab.canon[pc];
                boolean kop = reg == pl; STab t = tabs[cn][(j == 0 ? 0 : 2) + (kop ? 1 : 0)];
                int ac = a < 4 ? STab.actMap[s][a] : a;
                best = Math.max(best, t.q(STab.cellMap[s][cell], STab.gi(m[pl]), STab.gi(h[pl]), E, W, V, ac, 0));
            }
            q[a] = best;
        }
        return q;
    }

    /** Wasservorrat vor dem Schritt (vom Treiber gesetzt). */
    int wasserVor;
}
