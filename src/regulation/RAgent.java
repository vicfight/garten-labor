package regulation;

import besitz.Netz;
import util.Rng;

/**
 * Lernender Agent der Regulationsprobe: Vorwaertsmodell (MLP; sagt Gesundheitsaenderung der drei Pflanzen UND das Abrutsch-Bit des naechsten Takts voraus)
 * und Strategie (Actor-Critic, einstufiges TD) auf demselben Eingang phi (aktuelle Beobachtung + Fenster der letzten 48 Takte). Strategie nur mit Weltbelohnung.
 * Dem Agenten wird nirgends gesagt, welche Pflanze Kontroll- oder Regulationspflanze ist.
 */
public final class RAgent {
    public static final class Lern {
        public int hidden = 48, episoden = 8000, acBatch = 16, vwBatch = 16, vwJeTakt = 2, puffer = 20000, vwAnlauf = 256;
        public double rSkala = 0.3, lrPol = 0.0003, lrVw = 0.02, gamma = 0.97, entropie = 0.01, normPol = 1.0, normVw = 1.0, vwSkala = 5.0, slipSkala = 2.0, festAnteil = 0.3;
        /** Lehrplan (Version 3): erste festAnteil der Episoden mit festen Rollen, danach geloste; abschaltbar. */
        public boolean lehrplan = false;
        /** Version 4: allgemeine Gedaechtnisspuren statt rohem Fenster. */
        public boolean spuren = false;
    }

    public static final class Puffer {
        final float[] x, y; final int cap; int n, pos;
        public Puffer(int cap, int vwIn, int phiDim) { this.cap = cap; this.vwIn = vwIn; this.phiDim = phiDim; x = new float[cap * vwIn]; y = new float[cap * RK.VW_OUT]; }
        final int vwIn, phiDim;
        void add(double[] phi, int a, double[] ziel) {
            int o = pos * vwIn;
            for (int i = 0; i < phiDim; i++) x[o + i] = (float) phi[i];
            java.util.Arrays.fill(x, o + phiDim, o + vwIn, 0f); x[o + phiDim + a] = 1;
            for (int k = 0; k < RK.VW_OUT; k++) y[pos * RK.VW_OUT + k] = (float) ziel[k];
            pos = (pos + 1) % cap; if (n < cap) n++;
        }
    }

    public final Lern p;
    public final Netz pol, vw;
    final Rng rng;
    public Puffer puffer;
    private final double[][] fe = new double[RK.FENSTER][RK.EDIM];
    public final int phiDim, vwIn; private final util.Spuren sp4;
    private int fn, takte;
    private final double[] xv, oPol = new double[RK.AKT + 1], oVw = new double[RK.VW_OUT], pr = new double[RK.AKT], dOut = new double[RK.AKT + 1], dv = new double[RK.VW_OUT];
    private final double[][] sp, sp2; private final int[] sa; private final double[] sr; private int sn;

    public RAgent(long seed, Lern p) {
        this.p = p;
        rng = new Rng(seed * 7919 + 13);
        phiDim = p.spuren ? util.Spuren.dim(RK.OBS, RK.AKT) : RK.PHI; vwIn = phiDim + RK.AKT; xv = new double[vwIn]; sp4 = p.spuren ? new util.Spuren(RK.OBS, RK.AKT) : null;
        pol = new Netz(phiDim, p.hidden, RK.AKT + 1, rng);
        vw = new Netz(vwIn, p.hidden, RK.VW_OUT, rng);
        puffer = new Puffer(p.puffer, vwIn, phiDim);
        sp = new double[p.acBatch][]; sp2 = new double[p.acBatch][]; sa = new int[p.acBatch]; sr = new double[p.acBatch];
    }

    public void neueEpisode() { fn = 0; sn = 0; if (sp4 != null) sp4.neu(); }

    public double[] phi(double[] obs) {
        if (sp4 != null) { double[] o = new double[phiDim]; sp4.phi(obs, o); return o; }
        double[] f = new double[RK.PHI];
        System.arraycopy(obs, 0, f, 0, RK.OBS);
        for (int k = 0; k < fn; k++) System.arraycopy(fe[k], 0, f, RK.OBS + k * RK.EDIM, RK.EDIM);
        return f;
    }

    private void schiebe(double[] obsAlt, int a, double[] obsNeu) {
        if (sp4 != null) { sp4.schiebe(obsAlt, a, obsNeu); return; }
        double[] last = fe[RK.FENSTER - 1];
        for (int k = RK.FENSTER - 1; k > 0; k--) fe[k] = fe[k - 1];
        fe[0] = last; double[] e = last; java.util.Arrays.fill(e, 0);
        System.arraycopy(obsAlt, 8, e, 0, 3);
        e[3 + a] = 1;
        for (int i = 0; i < 3; i++) e[10 + i] = (obsNeu[8 + i] - obsAlt[8 + i]) * p.vwSkala;
        e[13] = obsNeu[11]; e[14] = obsNeu[12];
        if (fn < RK.FENSTER) fn++;
    }

    public void strategie(double[] phi, double[] probs) {
        pol.vor(phi, oPol);
        double mx = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < RK.AKT; k++) mx = Math.max(mx, oPol[k]);
        double s = 0;
        for (int k = 0; k < RK.AKT; k++) { probs[k] = StrictMath.exp(oPol[k] - mx); s += probs[k]; }
        for (int k = 0; k < RK.AKT; k++) probs[k] /= s;
    }

    public int waehle(double[] phi) {
        strategie(phi, pr);
        double u = rng.nextDouble(), c = 0;
        for (int k = 0; k < RK.AKT; k++) { c += pr[k]; if (u < c) return k; }
        return RK.AKT - 1;
    }

    /** Vorhersage (skaliert): [dH0, dH1, dH2, Abrutsch-Bit]. */
    public void vorhersage(double[] phi, int a, double[] out) {
        System.arraycopy(phi, 0, xv, 0, phiDim);
        java.util.Arrays.fill(xv, phiDim, vwIn, 0); xv[phiDim + a] = 1;
        vw.vor(xv, out);
    }

    /** Abrutsch-Vorhersage (Wahrscheinlichkeitsskala) bei Aktion a. */
    private final double[] tmp = new double[RK.VW_OUT];
    public double slipVorhersage(double[] phi, int a) { vorhersage(phi, a, tmp); return tmp[3] / p.slipSkala; }

    public void beobachteTakt(double[] phiAlt, int a, double r, double[] obsNeu, boolean fertig, double[] dH, boolean slip, boolean polLernt, boolean vwLernt, Puffer extra) {
        if (vwLernt) (extra != null ? extra : puffer).add(phiAlt, a, new double[]{dH[0] * p.vwSkala, dH[1] * p.vwSkala, dH[2] * p.vwSkala, slip ? p.slipSkala : 0});
        double[] obsAlt = new double[RK.OBS];
        System.arraycopy(phiAlt, 0, obsAlt, 0, RK.OBS);
        schiebe(obsAlt, a, obsNeu);
        if (polLernt) {
            sp[sn] = phiAlt; sp2[sn] = phi(obsNeu); sa[sn] = a; sr[sn] = r * p.rSkala; sn++;
            if (sn == p.acBatch || fertig) { acUpdate(); sn = 0; }
        }
        if (vwLernt && ++takte % p.vwJeTakt == 0) vwUpdate(extra);
    }

    private void acUpdate() {
        double[] pi = new double[RK.AKT];
        for (int i = 0; i < sn; i++) {
            pol.vor(sp2[i], oPol);
            double v2 = oPol[RK.AKT];
            strategie(sp[i], pi);
            double v = oPol[RK.AKT];
            double delta = Math.max(-5, Math.min(5, sr[i] + p.gamma * v2 - v));
            double ent = 0;
            for (int k = 0; k < RK.AKT; k++) ent -= pi[k] * StrictMath.log(pi[k] + 1e-12);
            for (int k = 0; k < RK.AKT; k++)
                dOut[k] = (-delta * ((k == sa[i] ? 1 : 0) - pi[k]) + p.entropie * pi[k] * (StrictMath.log(pi[k] + 1e-12) + ent)) / sn;
            dOut[RK.AKT] = -0.5 * delta / sn;
            pol.rueck(dOut);
        }
        pol.adam(p.lrPol, p.normPol);
    }

    private void vwUpdate(Puffer extra) {
        if (puffer.n < p.vwAnlauf) return;
        int B = p.vwBatch;
        for (int b = 0; b < B; b++) {
            Puffer q = (extra != null && extra.n > 0 && (b & 1) == 1) ? extra : puffer;
            int idx = rng.nextInt(q.n), o = idx * vwIn;
            for (int i = 0; i < vwIn; i++) xv[i] = q.x[o + i];
            vw.vor(xv, oVw);
            for (int k = 0; k < RK.VW_OUT; k++) dv[k] = (oVw[k] - q.y[idx * RK.VW_OUT + k]) / B;
            vw.rueck(dv);
        }
        vw.schritt(p.lrVw, p.normVw);
    }
}
