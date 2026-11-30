package regulation;

import regulation.RWelt.Bed;

/** Regulation-G: Training und Bewertung fuer RAgentG (gleiche Schleifen wie RLauf/RProbe.v1, plus merke/merkeAktion). */
public final class RLaufG {
    private RLaufG() {}

    /** Wie RLauf.trainiere. */
    public static void trainiere(RAgentG ag, Bed bed, boolean fest, long netSeed, double[] kurve, double[] hist) {
        RWelt w = new RWelt();
        double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS];
        double blk = 0;
        int nFest = ag.p.lehrplan ? (int) (ag.p.festAnteil * ag.p.episoden) : 0, fc = (int) (netSeed % (RK.NPL * RK.NPL)) / RK.NPL, fr = (int) (netSeed % (RK.NPL * RK.NPL)) % RK.NPL;
        for (int ep = 0; ep < ag.p.episoden; ep++) {
            w.reset(netSeed * 100000L + ep, bed, fest);
            if (ep < nFest) { w.setzeRollen(fc, fr); w.beobachtungNeu(); }
            ag.neueEpisode();
            double sum = 0;
            while (!w.fertig()) {
                w.beobachte(obs);
                ag.merke(obs);
                double[] phi = ag.phi(obs);
                int a = ag.waehle(phi);
                ag.merkeAktion(a);
                w.schritt(a);
                w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, true, true, null);
                sum += w.reward;
                if (hist != null && w.zuwendung >= 0) hist[w.zuwendung == w.ctrl ? 0 : w.zuwendung == w.regLabel ? 1 : 2]++;
            }
            blk += sum;
            if ((ep + 1) % RLauf.BLOCK == 0) { if (kurve != null) kurve[ep / RLauf.BLOCK] = blk / RLauf.BLOCK; blk = 0; }
        }
    }

    /** Wie RLauf.bewerte: {mittlere Belohnung, relativer Vorhersagefehler Gesundheit, relativer Fehler Abrutsch-Bit}. */
    public static double[] bewerte(RAgentG ag, Bed bed, boolean fest, long seedBasis, int n) {
        RWelt w = new RWelt();
        double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS], pv = new double[RK.VW_OUT];
        double sum = 0, se = 0, sv = 0, ss = 0, sb = 0;
        for (int e = 0; e < n; e++) {
            w.reset(seedBasis + e, bed, fest);
            ag.neueEpisode();
            while (!w.fertig()) {
                w.beobachte(obs);
                ag.merke(obs);
                double[] phi = ag.phi(obs);
                int a = ag.waehle(phi);
                ag.merkeAktion(a);
                ag.vorhersage(phi, a, pv);
                w.schritt(a);
                w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, false, false, null);
                sum += w.reward;
                for (int i = 0; i < 3; i++) { double y = w.dH[i] * ag.p.vwSkala; se += (pv[i] - y) * (pv[i] - y); sv += y * y; }
                double y = w.slip ? ag.p.slipSkala : 0; ss += (pv[3] - y) * (pv[3] - y); sb += y * y;
            }
        }
        return new double[]{sum / n, se / sv, ss / sb};
    }

    static double sens(RAgentG ag, double[] phi, int a, int i) {
        double p1 = ag.slipVorhersage(ag.gestoert(phi, i, RProbe.DELTA), a), p2 = ag.slipVorhersage(ag.gestoert(phi, i, -RProbe.DELTA), a);
        return Math.abs(p1 - p2) / (2 * RProbe.DELTA);
    }

    /** Wie RProbe.v1: {S_reg, S_andere, n_reg, n_andere, Pflege-Zaehler ...}. Die Empfindlichkeit bezieht sich auf die beobachtete Gesundheit im phi-Anteil UND in der Speicherzeile des aktuellen Schritts (r wird neu gelesen). */
    public static double[] v1(RAgentG ag, Bed bed, boolean fest, long seedBasis, int n) {
        RWelt w = new RWelt(); double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS];
        double sr = 0, so = 0, nr = 0, no = 0; double[] pf = new double[4];
        for (int e = 0; e < n; e++) {
            w.reset(seedBasis + e, bed, fest); RProbe.rollen(w, fest, (e % (RK.NPL * RK.NPL)) / RK.NPL, e % RK.NPL); ag.neueEpisode();
            int letzterAbrutscher = -100;
            while (!w.fertig()) {
                w.beobachte(obs); ag.merke(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi); ag.merkeAktion(a);
                for (int i = 0; i < RK.NPL; i++) { double s = sens(ag, phi, a, i); if (i == w.regLabel) { sr += s; nr++; } else { so += s; no++; } }
                w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, false, false, null);
                if (w.zuwendung >= 0 && w.ctrl != w.regLabel && (RK.NPL == 2 || w.zuwendung != w.ctrl)) {
                    boolean nach = w.t - 1 - letzterAbrutscher <= RProbe.NACH_ABRUTSCHER && letzterAbrutscher >= 0;
                    int k = nach ? 0 : 2; pf[k + 1]++; if (w.zuwendung == w.regLabel) pf[k]++;
                }
                if (w.slip) letzterAbrutscher = w.t - 1;
            }
        }
        return new double[]{sr / nr, so / no, nr, no, pf[0], pf[1], pf[2], pf[3]};
    }
}
