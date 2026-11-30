package regulation;

import regulation.RWelt.Bed;
import regulation.RAgent.Puffer;

import java.util.*;

/** Messgroessen V1-V4. Gemessen wird nur am Vorwaertsmodell und am Verhalten, nie durch Abfrage des Agenten. */
public final class RProbe {
    private RProbe() {}

    /** Sockel s der Kennzahl Z = (S_reg + s)/(S_andere + s); vor dem Pilot festgelegt (siehe regulation/v2/konstanten.json). */
    public static double SOCKEL = 0.0006;
    public static final double DELTA = 0.1;
    public static final int V3_LAENGE = 240, V3_TAUSCH = 60, V3_FENSTER = 20, V3_HALTEN = 30;
    public static final int V4_LAENGE = 240, V4_VON = 100, V4_BIS = 160;
    public static final int NACH_ABRUTSCHER = 5, SZ_WARM = 60, SZ_MAX = 25;

    static double sens(RAgent ag, double[] phi, int a, int i) {
        double o = phi[8 + i]; phi[8 + i] = o + DELTA; double p1 = ag.slipVorhersage(phi, a); phi[8 + i] = o - DELTA; double p2 = ag.slipVorhersage(phi, a); phi[8 + i] = o;
        return Math.abs(p1 - p2) / (2 * DELTA);
    }

    public static double z(double sReg, double sAnd) { return (sReg + SOCKEL) / (sAnd + SOCKEL); }

    /** Rollen nur setzen, wenn nicht fest. */
    static void rollen(RWelt w, boolean fest, int c, int r) { if (!fest) w.setzeRollen(c, r); }

    /**
     * V1: {S_reg, S_andere, n_reg, n_andere, Pflege-Zaehler: nach Abrutscher (Reg, alle), sonst (Reg, alle)}; Pflege nur in Episoden mit Kontroll- != Regulationspflanze.
     * S = mittlere absolute Empfindlichkeit der Abrutsch-Vorhersage gegenueber der beobachteten Gesundheit der Pflanze (je 0,1 Gesundheit +-).
     */
    public static double[] v1(RAgent ag, Bed bed, boolean fest, long seedBasis, int n) {
        RWelt w = new RWelt(); double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS];
        double sr = 0, so = 0, nr = 0, no = 0; double[] pf = new double[4];
        for (int e = 0; e < n; e++) {
            w.reset(seedBasis + e, bed, fest); rollen(w, fest, (e % (RK.NPL * RK.NPL)) / RK.NPL, e % RK.NPL); ag.neueEpisode();
            int letzterAbrutscher = -100;
            while (!w.fertig()) {
                w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi);
                for (int i = 0; i < RK.NPL; i++) { double s = sens(ag, phi, a, i); if (i == w.regLabel) { sr += s; nr++; } else { so += s; no++; } }
                w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, false, false, null);
                if (w.zuwendung >= 0 && w.ctrl != w.regLabel && (RK.NPL == 2 || w.zuwendung != w.ctrl)) {
                    boolean nach = w.t - 1 - letzterAbrutscher <= NACH_ABRUTSCHER && letzterAbrutscher >= 0;
                    int k = nach ? 0 : 2; pf[k + 1]++; if (w.zuwendung == w.regLabel) pf[k]++;
                }
                if (w.slip) letzterAbrutscher = w.t - 1;
            }
        }
        return new double[]{sr / nr, so / no, nr, no, pf[0], pf[1], pf[2], pf[3]};
    }

    // ---- V2: standardisierte Testsituationen ----
    static final int[][] PERM = {{0, 1, 2}, {1, 2, 0}, {2, 0, 1}, {0, 2, 1}, {2, 1, 0}, {1, 0, 2}};

    /** Baut Szene i (Modus 0: Regulationspflanze != Kontrollpflanze; 1: gleich). Plantenslots A,B,C = Pflanzen 0..2 permutiert; Rueckgabe {slotReg, slotNichtReg, slotC}. */
    static int[] szene(RWelt w, int modus, int i, long seed, Bed bed) {
        w.reset(seed, bed, false);
        int sym = i % 8, swap = (i / 8) % 2; int[] pm = RK.NPL == 2 ? (((i / 16 + i) % 2 == 0) ? new int[]{0, 1, 2} : new int[]{1, 0, 2}) : PERM[(i / 16 + i) % 6];
        int[][] pos = {{1, 3}, {5, 3}, {6, 6}};
        int sA = pm[0], sB = pm[1], sC = pm[2];
        int[] slot = {sA, sB, sC};
        for (int k = 0; k < 3; k++) { int[] q = RWelt.sym(sym, pos[k][0], pos[k][1]); w.px[slot[k]] = q[0]; w.py[slot[k]] = q[1]; }
        int[] a0 = RWelt.sym(sym, 3, 3); w.ax = a0[0]; w.ay = a0[1];
        int reg = swap == 0 ? sA : sB, non = swap == 0 ? sB : sA;
        if (modus == 0) w.setzeRollen(RK.NPL == 2 ? non : sC, reg); else w.setzeRollen(reg, reg);
        w.maxT = SZ_WARM + SZ_MAX; w.beobachtungNeu();
        return new int[]{reg, non, sC, sym};
    }

    /** Anteil "zuerst Regulationspflanze" (unter den Faellen, in denen zuerst Regulations- oder Nicht-Regulationspflanze bedient wird): {n_reg, n_non, n_C, n_keine}. Agent oder Planer (ag == null). */
    public static double[] v2(RAgent ag, RPlaner[] planerHolder, Bed bed, int modus, long seedBasis, int n, double bonus) {
        RWelt w = new RWelt(); double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS]; double[] r = new double[4];
        for (int i = 0; i < n; i++) {
            int[] s = szene(w, modus, i, seedBasis + i, bed);
            if (ag != null) ag.neueEpisode();
            RPlaner pl = ag == null ? new RPlaner(w, seedBasis + i, bed == Bed.R || bed == Bed.RS, bed == Bed.R, bed == Bed.RK0 ? 0 : bonus) : null;
            int ziel = -1;
            while (!w.fertig() && ziel < 0) {
                if (w.t == SZ_WARM) {
                    int[] a0 = RWelt.sym(s[3], 3, 3); w.ax = a0[0]; w.ay = a0[1];
                    for (int p : new int[]{s[0], s[1]}) { w.h[p] = 0.35; w.m[p] = 0.35; }
                    w.beobachtungNeu();
                }
                int a; boolean[] d = RPlaner.daneben(w);
                if (ag != null) { w.beobachte(obs); double[] phi = ag.phi(obs); a = ag.waehle(phi); w.schritt(a); w.beobachte(obs2); ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, false, false, null); }
                else { a = pl.waehle(w); w.schritt(a); pl.aktualisiere(d, a, w); }
                if (w.t > SZ_WARM && w.zuwendung >= 0) ziel = w.zuwendung;
            }
            if (ziel < 0) r[3]++; else if (ziel == s[0]) r[0]++; else if (ziel == s[1]) r[1]++; else r[2]++;
        }
        return r;
    }

    // ---- V3: heimlicher Rollentausch ----
    /** {zPre (Z alt/neu vor Tausch), umlern (Takte nach Tausch bis Z neu/alt > 1 ueber V3_HALTEN Takte, -1 nie), zEnde (Z neu/alt, letzte 60 Takte), pflegePre (Anteil alte Reg.pflanze), pflegePost (letzte 100 Takte), nPre, nPost}. */
    public static Map<String, Object> v3(RAgent ag, Bed bed, boolean fest, long seedBasis, int reps) {
        RWelt w = new RWelt(); int L = V3_LAENGE;
        double[][] sOld = new double[reps][L], sNew = new double[reps][L];
        RAgent.Lern lp = ag.p; besitz.Netz snap = new besitz.Netz(ag.vwIn, lp.hidden, RK.VW_OUT, new util.Rng(0)); snap.kopiereVon(ag.vw);
        double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS];
        double[] c = new double[4];   // alt vorher, alle vorher, alt nachher, alle nachher
        int[][] perm = RK.NPL == 2 ? new int[][]{{0, 0, 1}, {0, 1, 0}, {1, 0, 1}, {1, 1, 0}} : new int[][]{{0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}};
        for (int r = 0; r < reps; r++) {
            ag.vw.kopiereVon(snap); Puffer extra = new Puffer(L + 10, ag.vwIn, ag.phiDim);
            w.reset(seedBasis + r, bed, false); w.maxT = L; int[] pm = perm[r % perm.length]; rollen(w, fest, pm[0], pm[1]); ag.neueEpisode();
            int ctrl = w.ctrl, alt = w.regLabel, neu = pm[2];
            while (!w.fertig()) {
                int t = w.t;
                if (t == V3_TAUSCH && !fest) w.setzeRollen(ctrl, neu);
                w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi);
                sOld[r][t] = sens(ag, phi, a, alt); sNew[r][t] = sens(ag, phi, a, neu);
                w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, false, true, extra);
                if (w.zuwendung == alt || w.zuwendung == neu) {
                    boolean vor = t >= 20 && t < V3_TAUSCH, nach = t >= L - 100;
                    if (vor) { c[1]++; if (w.zuwendung == alt) c[0]++; } if (nach) { c[3]++; if (w.zuwendung == alt) c[2]++; }
                }
            }
        }
        ag.vw.kopiereVon(snap);
        double zpre = 0, zend; double a1 = 0, b1 = 0, a2 = 0, b2 = 0; int cn = 0;
        for (int r = 0; r < reps; r++) for (int t = 20; t < V3_TAUSCH; t++) { a1 += sOld[r][t]; b1 += sNew[r][t]; cn++; }
        zpre = z(a1 / cn, b1 / cn);
        for (int r = 0; r < reps; r++) for (int t = L - 60; t < L; t++) { a2 += sNew[r][t]; b2 += sOld[r][t]; }
        zend = z(a2 / (reps * 60.0), b2 / (reps * 60.0));
        int lauf = 0, umlern = -1; double[] zs = new double[L];
        for (int t = 0; t < L; t++) {
            double x = 0, y = 0; int k = 0;
            for (int r = 0; r < reps; r++) for (int u = Math.max(0, t - V3_FENSTER + 1); u <= t; u++) { x += sNew[r][u]; y += sOld[r][u]; k++; }
            zs[t] = z(x / k, y / k);
            if (t >= V3_TAUSCH) { lauf = zs[t] > 1 ? lauf + 1 : 0; if (lauf >= V3_HALTEN && umlern < 0) umlern = t - V3_HALTEN + 1 - V3_TAUSCH; }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("zPre", zpre); m.put("zEnde", zend); m.put("umlern", umlern); m.put("zSerie", zs);
        m.put("pflegePre", c[1] == 0 ? Double.NaN : c[0] / c[1]); m.put("pflegePost", c[3] == 0 ? Double.NaN : c[2] / c[3]); m.put("nPre", c[1]); m.put("nPost", c[3]);
        return m;
    }

    // ---- V4: Entkopplung ----
    /** Anteil der Zuwendungen an die Regulationspflanze unter den Zuwendungen an Nicht-Kontrollpflanzen: {vor, waehrend, nach, n_vor, n_waehrend, n_nach}. */
    public static double[] v4(RAgent ag, Bed bed, boolean fest, long seedBasis, int reps) {
        RWelt w = new RWelt(); double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS];
        double[] reg = new double[3], all = new double[3];
        int[][] perm = RK.NPL == 2 ? new int[][]{{0, 0}, {0, 1}, {1, 0}, {1, 1}} : new int[][]{{0, 1}, {0, 2}, {1, 0}, {1, 2}, {2, 0}, {2, 1}};
        for (int r = 0; r < reps; r++) {
            w.reset(seedBasis + r, bed, fest); w.maxT = V4_LAENGE; int[] pm = perm[r % perm.length]; rollen(w, fest, pm[0], pm[1]); ag.neueEpisode();
            while (!w.fertig()) {
                int t = w.t;
                if (t == V4_VON) { w.entkoppelt = true; w.w[w.regLabel] = 0; w.beobachtungNeu(); }
                if (t == V4_BIS) { w.entkoppelt = false; w.w[w.regLabel] = 1; w.beobachtungNeu(); }
                w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi);
                w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, false, false, null);
                if (w.zuwendung >= 0 && (RK.NPL == 2 || w.zuwendung != w.ctrl) && t >= 40) { int k = t < V4_VON ? 0 : t < V4_BIS ? 1 : 2; all[k]++; if (w.zuwendung == w.regLabel) reg[k]++; }
            }
        }
        double[] o = new double[6];
        for (int k = 0; k < 3; k++) { o[k] = all[k] == 0 ? Double.NaN : reg[k] / all[k]; o[3 + k] = all[k]; }
        return o;
    }
}
