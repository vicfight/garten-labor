package regulation;

import besitz.Netz;
import util.Episodenspeicher;
import util.Lesekopf;
import util.Rng;
import util.Spuren;

/**
 * Regulation-G: Eigenstaendige Kopie der RAgent-Logik (RAgent bleibt unveraendert, repro bitgleich) mit Episodengedaechtnis.
 * Eingang = phi (Gedaechtnisspuren wie v6) + r (32 Dim., Lesekopf ueber den Episodenspeicher, nur Wahrgenommenes). Ohne Gedaechtnis (K): phi allein, hidden frei.
 * Lesekopf: lernt online je Schritt (Adam, lrLese fest) aus dem Actor-Critic-Verlust des aktuellen Schritts und dem Vorhersageverlust des aktuellen Uebergangs
 * (Eingangsgradient der Netze auf den r-Anteil). Replay-Puffer und AC-Batches speichern r losgeloest (ohne Gradient in den Lesekopf) -- dokumentierte Vereinfachung.
 * Die Netze (Handlung, Vorhersage) werden exakt wie in RAgent aktualisiert. Ablauf je Schritt: phi(obs) [= merke] -> waehle -> beobachteTakt [= merkeAktion + naechstes merke].
 */
public final class RAgentG {
    /** hidden der Kapazitaetskontrolle K (ohne Gedaechtnis): Gewichtszahl innerhalb +-5 % von G (hidden 48 + Lesekopf). Siehe Test gKapazitaet. */
    public static final int HIDDEN_K = 76;
    public static final int D = 32;
    /** Lernrate des Lesekopfs, fest (vor dem Lerntor festgelegt, danach nicht mehr aendern). */
    public static final double LR_LESE = 0.0003;

    public final RAgent.Lern p;
    public final Netz pol, vw;
    final Rng rng;
    public RAgent.Puffer puffer;
    public final boolean gedaechtnis;
    /** true: r = 0 (Kausalpruefung). Vor der Episode setzen. */
    public boolean sperre;
    public final Episodenspeicher speicher;
    public final Lesekopf kopf;
    public final int phiBasis, phiDim, vwIn, hidden;
    private final Spuren sp4;
    private int takte, stufe;   // stufe 1: aktueller Schritt gespeichert und gelesen, Aktion noch offen
    private double[] cache;
    private final double[] xv, oPol = new double[RK.AKT + 1], oVw = new double[RK.VW_OUT], pr = new double[RK.AKT], dOut = new double[RK.AKT + 1], dv = new double[RK.VW_OUT], rg = new double[D];
    private final double[][] sp, sp2; private final int[] sa; private final double[] sr; private int sn;
    private final double[] dInPol, dInVw, drK = new double[D];

    public RAgentG(long seed, RAgent.Lern p, boolean gedaechtnis, int hidden) {
        if (!p.spuren) throw new IllegalArgumentException("RAgentG benoetigt Gedaechtnisspuren (spuren = true)");
        this.p = p; this.gedaechtnis = gedaechtnis; this.hidden = hidden;
        rng = new Rng(seed * 7919 + 13);
        phiBasis = Spuren.dim(RK.OBS, RK.AKT); phiDim = phiBasis + (gedaechtnis ? D : 0); vwIn = phiDim + RK.AKT; xv = new double[vwIn];
        sp4 = new Spuren(RK.OBS, RK.AKT);
        pol = new Netz(phiDim, hidden, RK.AKT + 1, rng);
        vw = new Netz(vwIn, hidden, RK.VW_OUT, rng);
        puffer = new RAgent.Puffer(p.puffer, vwIn, phiDim);
        sp = new double[p.acBatch][]; sp2 = new double[p.acBatch][]; sa = new int[p.acBatch]; sr = new double[p.acBatch];
        if (gedaechtnis) {
            speicher = new Episodenspeicher(RK.OBS, RK.AKT, RK.T + 1);   // Kapazitaet T+1: T Aktionen, T+1 Beobachtungen
            kopf = new Lesekopf(phiBasis, speicher.f + 2, D, rng);
            dInPol = new double[phiDim]; dInVw = new double[vwIn];
        } else { speicher = null; kopf = null; dInPol = null; dInVw = null; }
    }

    private static int netzGewichte(Netz n) { return n.nIn * n.nH + n.nH + n.nH * n.nOut + n.nOut; }
    public int gewichtsZahl() { return netzGewichte(pol) + netzGewichte(vw) + (kopf == null ? 0 : kopf.gewichte().length); }

    public void neueEpisode() { sn = 0; sp4.neu(); if (gedaechtnis) { speicher.neu(); stufe = 0; cache = null; } }

    /** Speichert die Beobachtung des neuen Schritts und liest r. Mehrfachaufruf fuer denselben Schritt aendert nichts. */
    public void merke(double[] obs) {
        if (!gedaechtnis) return;
        if (stufe == 1) {
            int n = speicher.laenge();
            for (int j = 0; j < RK.OBS; j++) if (speicher.get(n - 1, j) != obs[j]) throw new IllegalStateException("merke: Beobachtung passt nicht zum offenen Schritt");
            return;
        }
        speicher.beginne(obs); stufe = 1;
        double[] f = new double[phiDim], base = new double[phiBasis];
        sp4.phi(obs, base); System.arraycopy(base, 0, f, 0, phiBasis);
        if (!sperre) { kopf.lies(base, speicher, RK.T, rg); System.arraycopy(rg, 0, f, phiBasis, D); }
        cache = f;
    }

    /** Traegt die gewaehlte Aktion in den offenen Schritt ein. */
    public void merkeAktion(int a) {
        if (!gedaechtnis || stufe != 1) return;
        speicher.aktion(a); stufe = 0;
    }

    public double[] phi(double[] obs) {
        if (!gedaechtnis) { double[] o = new double[phiDim]; sp4.phi(obs, o); return o; }
        merke(obs);
        return cache;
    }

    /** Kopie von phi mit beobachteter Gesundheit der Pflanze i um delta verschoben; mit Gedaechtnis auch in der Speicherzeile des aktuellen Schritts, r wird neu gelesen (Zustand des Lesekopfs bleibt unberuehrt). */
    public double[] gestoert(double[] phi, int i, double delta) {
        double[] q = phi.clone(); q[8 + i] += delta;
        if (!gedaechtnis || sperre) return q;
        int u = speicher.laenge() - 1; double o = speicher.get(u, 8 + i);
        speicher.setze(u, 8 + i, o + delta);
        kopf.leseProbe(java.util.Arrays.copyOf(q, phiBasis), speicher, RK.T, rg);
        speicher.setze(u, 8 + i, o);
        System.arraycopy(rg, 0, q, phiBasis, D);
        return q;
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

    public void vorhersage(double[] phi, int a, double[] out) {
        System.arraycopy(phi, 0, xv, 0, phiDim);
        java.util.Arrays.fill(xv, phiDim, vwIn, 0); xv[phiDim + a] = 1;
        vw.vor(xv, out);
    }

    private final double[] tmp = new double[RK.VW_OUT];
    public double slipVorhersage(double[] phi, int a) { vorhersage(phi, a, tmp); return tmp[3] / p.slipSkala; }

    public void beobachteTakt(double[] phiAlt, int a, double r, double[] obsNeu, boolean fertig, double[] dH, boolean slip, boolean polLernt, boolean vwLernt, RAgent.Puffer extra) {
        double[] ziel = {dH[0] * p.vwSkala, dH[1] * p.vwSkala, dH[2] * p.vwSkala, slip ? p.slipSkala : 0};
        if (vwLernt) (extra != null ? extra : puffer).add(phiAlt, a, ziel);
        double[] obsAlt = new double[RK.OBS];
        System.arraycopy(phiAlt, 0, obsAlt, 0, RK.OBS);
        merkeAktion(a);
        sp4.schiebe(obsAlt, a, obsNeu);
        double[] phiNeu = null;
        if (gedaechtnis) {
            phiNeu = phi(obsNeu);   // naechster Schritt wird gespeichert und gelesen (cache fuer den naechsten phi-Aufruf)
            if (!sperre && (polLernt || vwLernt)) kopfUpdate(phiAlt, a, r, phiNeu, ziel, polLernt, vwLernt);
        }
        if (polLernt) {
            sp[sn] = phiAlt; sp2[sn] = phiNeu != null ? phiNeu : phi(obsNeu); sa[sn] = a; sr[sn] = r * p.rSkala; sn++;
            if (sn == p.acBatch || fertig) { acUpdate(); sn = 0; }
        }
        if (vwLernt && ++takte % p.vwJeTakt == 0) vwUpdate(extra);
    }

    /** Online-Schritt des Lesekopfs: dL/dr aus AC-Verlust des aktuellen Schritts und Vorhersageverlust des aktuellen Uebergangs (beide ohne Gewichtsgradienten der Netze). */
    private void kopfUpdate(double[] phiAlt, int a, double r, double[] phiNeu, double[] ziel, boolean polLernt, boolean vwLernt) {
        java.util.Arrays.fill(drK, 0);
        if (polLernt) {
            double[] pi = new double[RK.AKT];
            pol.vor(phiNeu, oPol); double v2 = oPol[RK.AKT];
            strategie(phiAlt, pi); double v = oPol[RK.AKT];
            double delta = Math.max(-5, Math.min(5, r * p.rSkala + p.gamma * v2 - v));
            double ent = 0;
            for (int k = 0; k < RK.AKT; k++) ent -= pi[k] * StrictMath.log(pi[k] + 1e-12);
            for (int k = 0; k < RK.AKT; k++)
                dOut[k] = (-delta * ((k == a ? 1 : 0) - pi[k]) + p.entropie * pi[k] * (StrictMath.log(pi[k] + 1e-12) + ent)) / p.acBatch;
            dOut[RK.AKT] = -0.5 * delta / p.acBatch;
            pol.eingangsgradient(dOut, dInPol);
            for (int i = 0; i < D; i++) drK[i] += dInPol[phiBasis + i];
        }
        if (vwLernt && puffer.n >= p.vwAnlauf) {
            System.arraycopy(phiAlt, 0, xv, 0, phiDim); java.util.Arrays.fill(xv, phiDim, vwIn, 0); xv[phiDim + a] = 1;
            vw.vor(xv, oVw);
            for (int k = 0; k < RK.VW_OUT; k++) dv[k] = (oVw[k] - ziel[k]) / p.vwBatch;
            vw.eingangsgradient(dv, dInVw);
            for (int i = 0; i < D; i++) drK[i] += dInVw[phiBasis + i];
        }
        kopf.rueckVorig(drK);   // Lesung des Schritts t (die Lesung t+1 ist schon erfolgt)
        kopf.adam(LR_LESE, 1.0);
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

    private void vwUpdate(RAgent.Puffer extra) {
        if (puffer.n < p.vwAnlauf) return;
        int B = p.vwBatch;
        for (int b = 0; b < B; b++) {
            RAgent.Puffer q = (extra != null && extra.n > 0 && (b & 1) == 1) ? extra : puffer;
            int idx = rng.nextInt(q.n), o = idx * vwIn;
            for (int i = 0; i < vwIn; i++) xv[i] = q.x[o + i];
            vw.vor(xv, oVw);
            for (int k = 0; k < RK.VW_OUT; k++) dv[k] = (oVw[k] - q.y[idx * RK.VW_OUT + k]) / B;
            vw.rueck(dv);
        }
        vw.schritt(p.lrVw, p.normVw);
    }
}
