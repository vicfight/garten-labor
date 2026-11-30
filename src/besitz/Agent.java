package besitz;

import util.Rng;

/**
 * Lernender Agent: (a) Vorwaertsmodell (MLP, ueberwacht: Gesundheitsaenderung beider Pflanzen im naechsten Takt) und
 * (b) Strategie (Actor-Critic, einstufiges TD) auf demselben Eingang phi (aktuelle Beobachtung + Fenster der letzten Beobachtungen/Aktionen).
 * Die Strategie erhaelt nur die Weltbelohnung. Dem Agenten wird nirgends gesagt, welche Pflanze gekoppelt ist.
 */
public final class Agent {
    /** Lernparameter (nur nach Aufgabenbelohnung bzw. Vorhersagefehler auf Entwicklungs-Seeds eingestellt). */
    public static final class Lern {
        public int hidden = 48, episoden = 12000, acBatch = 16, vwBatch = 16, vwJeTakt = 2, puffer = 20000, vwAnlauf = 256;
        public boolean adamPol = true; public double rSkala = 0.3, lrPol = 0.0003, lrVw = 0.02, gamma = 0.97, entropie = 0.01, normPol = 1.0, normVw = 1.0, vwSkala = 5.0;
    }

    /** Ringpuffer fuer Vorwaertsmodell-Daten (Eingang VW_IN, Ziel 2). */
    public static final class Puffer {
        final float[] x; final float[] y; final int cap; int n, pos;
        public Puffer(int cap) { this.cap = cap; x = new float[cap * Konfig.VW_IN]; y = new float[cap * 2]; }
        void add(double[] phi, int a, double[] ziel) {
            int o = pos * Konfig.VW_IN;
            for (int i = 0; i < Konfig.PHI; i++) x[o + i] = (float) phi[i];
            for (int i = 0; i < Konfig.AKTIONEN; i++) x[o + Konfig.PHI + i] = i == a ? 1 : 0;
            y[pos * 2] = (float) ziel[0]; y[pos * 2 + 1] = (float) ziel[1];
            pos = (pos + 1) % cap; if (n < cap) n++;
        }
        public int groesse() { return n; }
    }

    public final Lern p;
    public final Netz pol, vw;
    final Rng rng;
    public Puffer puffer;
    private final double[][] fe = new double[Konfig.FENSTER][Konfig.EDIM];
    private int fn;
    private final double[] phi = new double[Konfig.PHI], xv = new double[Konfig.VW_IN], oPol = new double[Konfig.AKTIONEN + 1], oVw = new double[2],
            pr = new double[Konfig.AKTIONEN], dOut = new double[Konfig.AKTIONEN + 1], dv = new double[2];
    // Actor-Critic-Stapel
    private final double[][] sp, sp2; private final int[] sa; private final double[] sr; private final boolean[] sd; private int sn;
    public double letzteVwFehler = Double.NaN;

    public Agent(long seed, Lern p) {
        this.p = p;
        rng = new Rng(seed * 7919 + 13);
        pol = new Netz(Konfig.PHI, p.hidden, Konfig.AKTIONEN + 1, rng);
        vw = new Netz(Konfig.VW_IN, p.hidden, 2, rng);
        for (int k = 0; k < Konfig.AKTIONEN; k++) pol.b2[k] = 0;
        puffer = new Puffer(p.puffer);
        sp = new double[p.acBatch][Konfig.PHI]; sp2 = new double[p.acBatch][Konfig.PHI]; sa = new int[p.acBatch]; sr = new double[p.acBatch]; sd = new boolean[p.acBatch];
    }

    public void neueEpisode() { fn = 0; sn = 0; }

    /** Baut den gemeinsamen Eingang aus der aktuellen Beobachtung und dem Fenster; Ergebnis ist ein neues Array. */
    public double[] phi(double[] obs) {
        double[] f = new double[Konfig.PHI];
        System.arraycopy(obs, 0, f, 0, Konfig.OBS);
        for (int k = 0; k < fn; k++) System.arraycopy(fe[k], 0, f, Konfig.OBS + k * Konfig.EDIM, Konfig.EDIM);
        return f;
    }

    /** Fenstereintrag fuer den Schritt (obsAlt, a) mit der danach beobachteten Gesundheitsaenderung. */
    private void schiebe(double[] obsAlt, int a, double[] obsNeu) {
        for (int k = Konfig.FENSTER - 1; k > 0; k--) System.arraycopy(fe[k - 1], 0, fe[k], 0, Konfig.EDIM);
        double[] e = fe[0];
        java.util.Arrays.fill(e, 0);
        if (Konfig.VERSION == 1) {
            System.arraycopy(obsAlt, 0, e, 0, Konfig.OBS); e[Konfig.OBS + a] = 1;
        } else {
            System.arraycopy(obsAlt, 2, e, 0, 6);            // relative Positionen beider Pflanzen, sichtbare Gesundheit
            e[6 + a] = 1;                                     // eigene Aktion
            e[13] = (obsNeu[6] - obsAlt[6]) * p.vwSkala; e[14] = (obsNeu[7] - obsAlt[7]) * p.vwSkala;   // beobachtete Veraenderung
        }
        if (fn < Konfig.FENSTER) fn++;
    }

    public void strategie(double[] phi, double[] probs) {
        pol.vor(phi, oPol);
        double mx = Double.NEGATIVE_INFINITY;
        for (int k = 0; k < Konfig.AKTIONEN; k++) mx = Math.max(mx, oPol[k]);
        double s = 0;
        for (int k = 0; k < Konfig.AKTIONEN; k++) { probs[k] = StrictMath.exp(oPol[k] - mx); s += probs[k]; }
        for (int k = 0; k < Konfig.AKTIONEN; k++) probs[k] /= s;
    }

    public int waehle(double[] phi) {
        strategie(phi, pr);
        double u = rng.nextDouble(), c = 0;
        for (int k = 0; k < Konfig.AKTIONEN; k++) { c += pr[k]; if (u < c) return k; }
        return Konfig.AKTIONEN - 1;
    }

    /** Vorhersage der Gesundheitsaenderung (skaliert) fuer beide Pflanzen bei Aktion a. */
    public void vorhersage(double[] phi, int a, double[] out) {
        System.arraycopy(phi, 0, xv, 0, Konfig.PHI);
        for (int i = 0; i < Konfig.AKTIONEN; i++) xv[Konfig.PHI + i] = i == a ? 1 : 0;
        vw.vor(xv, out);
    }

    private int takte;

    /**
     * Verarbeitet einen Takt: Fenster fortschreiben, Vorwaertsmodell und (optional) Strategie lernen.
     * extra != null: Vorwaertsmodell-Daten dieses Takts gehen in den Zusatzpuffer (Testphase), sonst in den Hauptpuffer.
     */
    public void beobachteTakt(double[] phiAlt, int a, double r, double[] obsNeu, boolean fertig, double[] dH, boolean polLernt, boolean vwLernt, Puffer extra) {
        if (vwLernt) (extra != null ? extra : puffer).add(phiAlt, a, new double[]{dH[0] * p.vwSkala, dH[1] * p.vwSkala});
        double[] obsAlt = new double[Konfig.OBS];
        System.arraycopy(phiAlt, 0, obsAlt, 0, Konfig.OBS);
        schiebe(obsAlt, a, obsNeu);
        if (polLernt) {
            sp[sn] = phiAlt; sp2[sn] = phi(obsNeu); sa[sn] = a; sr[sn] = r * p.rSkala; sn++;
            if (sn == p.acBatch || fertig) { acUpdate(); sn = 0; }
        }
        if (vwLernt && ++takte % p.vwJeTakt == 0) vwUpdate(extra);
    }

    private void acUpdate() {
        double[] pi = new double[Konfig.AKTIONEN];
        for (int i = 0; i < sn; i++) {
            pol.vor(sp2[i], oPol);
            double v2 = oPol[Konfig.AKTIONEN];
            strategie(sp[i], pi);                       // rechnet pol.vor(sp[i]) neu; oPol enthaelt danach V(s)
            double v = oPol[Konfig.AKTIONEN];
            double delta = Math.max(-5, Math.min(5, sr[i] + p.gamma * v2 - v));
            double ent = 0;
            for (int k = 0; k < Konfig.AKTIONEN; k++) ent -= pi[k] * StrictMath.log(pi[k] + 1e-12);
            for (int k = 0; k < Konfig.AKTIONEN; k++)
                dOut[k] = (-delta * ((k == sa[i] ? 1 : 0) - pi[k]) + p.entropie * pi[k] * (StrictMath.log(pi[k] + 1e-12) + ent)) / sn;
            dOut[Konfig.AKTIONEN] = -0.5 * delta / sn;
            pol.rueck(dOut);
        }
        if (p.adamPol) pol.adam(p.lrPol, p.normPol); else pol.schritt(p.lrPol, p.normPol);
    }

    private void vwUpdate(Puffer extra) {
        if (puffer.n < p.vwAnlauf) return;
        int B = p.vwBatch;
        double err = 0;
        for (int b = 0; b < B; b++) {
            Puffer q = (extra != null && extra.n > 0 && (b & 1) == 1) ? extra : puffer;
            int idx = rng.nextInt(q.n), o = idx * Konfig.VW_IN;
            for (int i = 0; i < Konfig.VW_IN; i++) xv[i] = q.x[o + i];
            vw.vor(xv, oVw);
            for (int k = 0; k < 2; k++) { double d = oVw[k] - q.y[idx * 2 + k]; dv[k] = d / B; err += 0.5 * d * d / B; }
            vw.rueck(dv);
        }
        vw.schritt(p.lrVw, p.normVw);
        letzteVwFehler = err;
    }
}
