package selbst;

import besitz.Netz;
import regulation.RAgent;
import util.Rng;

/**
 * Lernender Agent fuer SWelt (S1-Lerntor): RAgent-Architektur (Basis v6, ohne Gedaechtnismodul): Vorwaertsmodell (sagt Gesundheitsaenderung beider Pflanzen und das
 * Abrutsch-Bit voraus) und Strategie (Actor-Critic, einstufiges TD) auf Gedaechtnisspuren (util.Spuren) des SWelt-Eingangs (19 Kanaele: v6-Eingang, Energie, Wasser,
 * Schmerz-/Verletzungssignal je P-Bedingung, Dornensicht, 3 Brennnessel-Kanaele (nur Transfertest; im Training immer 0)). Hyperparameter wie v6 (RAgent.Lern).
 * Unterschied zu RAgent: Terminalzustand (Abbruch durch Energie/Verletzung in A) wird im TD-Ziel nicht ueberbrueckt (v2 = 0); die Zeitgrenze T bleibt ueberbrueckt wie in v6.
 */
public final class SAgent {
    public static final int OBS = SK.OD_A, AKT = SK.AKT, VW_OUT = 3;
    public final RAgent.Lern p;
    public final Netz pol, vw;
    final Rng rng;
    final float[] px, py; final int cap, vwIn; public final int phiDim; int pn, ppos;
    private final util.Spuren sp4;
    private int takte;
    private final double[] xv, oPol = new double[AKT + 1], oVw = new double[VW_OUT], pr = new double[AKT], dOut = new double[AKT + 1], dv = new double[VW_OUT], tmp = new double[VW_OUT];
    private final double[][] sp, sp2; private final int[] sa; private final double[] sr; private final boolean[] st; private int sn;

    public SAgent(long seed, RAgent.Lern p) {
        this.p = p; rng = new Rng(seed * 7919 + 13);
        phiDim = util.Spuren.dim(OBS, AKT); vwIn = phiDim + AKT; xv = new double[vwIn]; sp4 = new util.Spuren(OBS, AKT);
        pol = new Netz(phiDim, p.hidden, AKT + 1, rng); vw = new Netz(vwIn, p.hidden, VW_OUT, rng);
        cap = p.puffer; px = new float[cap * vwIn]; py = new float[cap * VW_OUT];
        sp = new double[p.acBatch][]; sp2 = new double[p.acBatch][]; sa = new int[p.acBatch]; sr = new double[p.acBatch]; st = new boolean[p.acBatch];
    }

    public void neueEpisode() { sn = 0; sp4.neu(); }

    public double[] phi(double[] obs) { double[] o = new double[phiDim]; sp4.phi(obs, o); return o; }

    public void strategie(double[] phi, double[] probs) {
        pol.vor(phi, oPol);
        double mx = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < AKT; k++) mx = Math.max(mx, oPol[k]);
        double s = 0;
        for (int k = 0; k < AKT; k++) { probs[k] = StrictMath.exp(oPol[k] - mx); s += probs[k]; }
        for (int k = 0; k < AKT; k++) probs[k] /= s;
    }

    public int waehle(double[] phi) {
        strategie(phi, pr);
        double u = rng.nextDouble(), c = 0;
        for (int k = 0; k < AKT; k++) { c += pr[k]; if (u < c) return k; }
        return AKT - 1;
    }

    public void vorhersage(double[] phi, int a, double[] out) {
        System.arraycopy(phi, 0, xv, 0, phiDim);
        java.util.Arrays.fill(xv, phiDim, vwIn, 0); xv[phiDim + a] = 1;
        vw.vor(xv, out);
    }
    public double slipVorhersage(double[] phi, int a) { vorhersage(phi, a, tmp); return tmp[2] / p.slipSkala; }

    void puffer(double[] phi, int a, double[] ziel) {
        int o = ppos * vwIn;
        for (int i = 0; i < phiDim; i++) px[o + i] = (float) phi[i];
        java.util.Arrays.fill(px, o + phiDim, o + vwIn, 0f); px[o + phiDim + a] = 1;
        for (int k = 0; k < VW_OUT; k++) py[ppos * VW_OUT + k] = (float) ziel[k];
        ppos = (ppos + 1) % cap; if (pn < cap) pn++;
    }

    /** terminal: Episode endete durch Abbruch (A), nicht durch die Zeitgrenze. */
    public void beobachteTakt(double[] phiAlt, int a, double r, double[] obsNeu, boolean fertig, boolean terminal, double dH0, double dH1, boolean slip, boolean lernt) {
        if (lernt) puffer(phiAlt, a, new double[]{dH0 * p.vwSkala, dH1 * p.vwSkala, slip ? p.slipSkala : 0});
        double[] obsAlt = new double[OBS];
        System.arraycopy(phiAlt, 0, obsAlt, 0, OBS);
        sp4.schiebe(obsAlt, a, obsNeu);
        if (lernt) {
            sp[sn] = phiAlt; sp2[sn] = phi(obsNeu); sa[sn] = a; sr[sn] = r * p.rSkala; st[sn] = terminal; sn++;
            if (sn == p.acBatch || fertig) { acUpdate(); sn = 0; }
        }
        if (lernt && ++takte % p.vwJeTakt == 0) vwUpdate();
    }

    private void acUpdate() {
        double[] pi = new double[AKT];
        for (int i = 0; i < sn; i++) {
            pol.vor(sp2[i], oPol);
            double v2 = st[i] ? 0 : oPol[AKT];
            strategie(sp[i], pi);
            double v = oPol[AKT];
            double delta = Math.max(-5, Math.min(5, sr[i] + p.gamma * v2 - v));
            double ent = 0;
            for (int k = 0; k < AKT; k++) ent -= pi[k] * StrictMath.log(pi[k] + 1e-12);
            for (int k = 0; k < AKT; k++)
                dOut[k] = (-delta * ((k == sa[i] ? 1 : 0) - pi[k]) + p.entropie * pi[k] * (StrictMath.log(pi[k] + 1e-12) + ent)) / sn;
            dOut[AKT] = -0.5 * delta / sn;
            pol.rueck(dOut);
        }
        pol.adam(p.lrPol, p.normPol);
    }

    private void vwUpdate() {
        if (pn < p.vwAnlauf) return;
        int B = p.vwBatch;
        for (int b = 0; b < B; b++) {
            int idx = rng.nextInt(pn), o = idx * vwIn;
            for (int i = 0; i < vwIn; i++) xv[i] = px[o + i];
            vw.vor(xv, oVw);
            for (int k = 0; k < VW_OUT; k++) dv[k] = (oVw[k] - py[idx * VW_OUT + k]) / B;
            vw.rueck(dv);
        }
        vw.schritt(p.lrVw, p.normVw);
    }

    public double[] gewichte() {
        double[] a = pol.gewichte(), b = vw.gewichte(), g = new double[a.length + b.length];
        System.arraycopy(a, 0, g, 0, a.length); System.arraycopy(b, 0, g, a.length, b.length); return g;
    }
    public void setzeGewichte(double[] g) {
        int n = pol.gewichte().length; pol.setzeGewichte(java.util.Arrays.copyOfRange(g, 0, n)); vw.setzeGewichte(java.util.Arrays.copyOfRange(g, n, g.length));
    }
}
