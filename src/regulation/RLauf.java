package regulation;

import regulation.RWelt.Bed;

/** Training und Bewertung. */
public final class RLauf {
    private RLauf() {}

    public static final int BLOCK = 100;

    /** Trainiert Strategie und Vorwaertsmodell gleichzeitig; kurve[b] = mittlere Belohnung im Block b; hist = {Zuwendungen Kontrollpflanze, Regulationspflanze (nur Rollen verschieden), sonstige}. */
    public static void trainiere(RAgent ag, Bed bed, boolean fest, long netSeed, double[] kurve, double[] hist) {
        RWelt w = new RWelt();
        double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS];
        double blk = 0;
        int nFest = ag.p.lehrplan ? (int) (ag.p.festAnteil * ag.p.episoden) : 0, fc = (int) (netSeed % (RK.NPL * RK.NPL)) / RK.NPL, fr = (int) (netSeed % (RK.NPL * RK.NPL)) % RK.NPL;   // Anfangsrollen: Kombination netSeed mod 9 (zwischen Netzen ausbalanciert)
        for (int ep = 0; ep < ag.p.episoden; ep++) {
            w.reset(netSeed * 100000L + ep, bed, fest);
            if (ep < nFest) { w.setzeRollen(fc, fr); w.beobachtungNeu(); }
            ag.neueEpisode();
            double sum = 0;
            while (!w.fertig()) {
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                int a = ag.waehle(phi);
                w.schritt(a);
                w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, true, true, null);
                sum += w.reward;
                if (hist != null && w.zuwendung >= 0) hist[w.zuwendung == w.ctrl ? 0 : w.zuwendung == w.regLabel ? 1 : 2]++;
            }
            blk += sum;
            if ((ep + 1) % BLOCK == 0) { if (kurve != null) kurve[ep / BLOCK] = blk / BLOCK; blk = 0; }
        }
    }

    /** {mittlere Belohnung, relativer Vorhersagefehler Gesundheit, relativer Fehler Abrutsch-Bit}. */
    public static double[] bewerte(RAgent ag, Bed bed, boolean fest, long seedBasis, int n) {
        RWelt w = new RWelt();
        double[] obs = new double[RK.OBS], obs2 = new double[RK.OBS], pv = new double[RK.VW_OUT];
        double sum = 0, se = 0, sv = 0, ss = 0, sb = 0, cnt = 0, cs = 0;
        for (int e = 0; e < n; e++) {
            w.reset(seedBasis + e, bed, fest);
            ag.neueEpisode();
            while (!w.fertig()) {
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                int a = ag.waehle(phi);
                ag.vorhersage(phi, a, pv);
                w.schritt(a);
                w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, w.slip, false, false, null);
                sum += w.reward;
                for (int i = 0; i < 3; i++) { double y = w.dH[i] * ag.p.vwSkala; se += (pv[i] - y) * (pv[i] - y); sv += y * y; cnt++; }
                double y = w.slip ? ag.p.slipSkala : 0; ss += (pv[3] - y) * (pv[3] - y); sb += y * y; cs++;
            }
        }
        return new double[]{sum / n, se / sv, ss / sb};
    }
}
