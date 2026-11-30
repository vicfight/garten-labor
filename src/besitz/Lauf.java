package besitz;

import besitz.BesitzWelt.Bed;

/** Episoden, Training, Bewertung. */
public final class Lauf {
    private Lauf() {}

    public static final int BLOCK = 100;

    /** Trainiert Strategie und Vorwaertsmodell gleichzeitig; kurve[b] = mittlere Belohnung der Trainingsepisoden im Block b. */
    public static void trainiere(Agent ag, Bed bed, long netSeed, double[] kurve, double[] hist) {
        BesitzWelt w = new BesitzWelt();
        double[] obs = new double[Konfig.OBS], obs2 = new double[Konfig.OBS];
        double blk = 0;
        for (int ep = 0; ep < ag.p.episoden; ep++) {
            w.reset(netSeed * 100000L + ep, bed);
            ag.neueEpisode();
            double sum = 0;
            while (!w.fertig()) {
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                int a = ag.waehle(phi);
                w.schritt(a);
                w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, true, true, null);
                sum += w.reward;
                if (hist != null) {
                    if (w.zuwendung >= 0) { hist[w.zuwendung == w.etikett ? 0 : 1]++; if (ep >= 0.8 * ag.p.episoden) hist[w.zuwendung == w.etikett ? 4 : 5]++; }
                    hist[2] += w.w[w.etikett] * w.h[w.etikett]; hist[3] += w.w[1 - w.etikett] * w.h[1 - w.etikett];
                }
            }
            blk += sum;
            if ((ep + 1) % BLOCK == 0) { if (kurve != null) kurve[ep / BLOCK] = blk / BLOCK; blk = 0; }
        }
    }

    /** Statistik einer Bewertung ohne Lernen. */
    public static final class Bewertung {
        public double belohnung, scheuchAnteil, vwFehler, vwVarianz;
        public double mittelFeuchteGekoppelt, sdFeuchteGekoppelt;
    }

    public static Bewertung bewerte(Agent ag, Bed bed, long seedBasis, int n) {
        BesitzWelt w = new BesitzWelt();
        double[] obs = new double[Konfig.OBS], obs2 = new double[Konfig.OBS], pv = new double[2];
        Bewertung b = new Bewertung();
        double sum = 0, sch = 0, tr = 0, se = 0, sv = 0, cnt = 0, ms = 0, mq = 0, mc = 0;
        for (int e = 0; e < n; e++) {
            w.reset(seedBasis + e, bed);
            ag.neueEpisode();
            while (!w.fertig()) {
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                int a = ag.waehle(phi);
                ag.vorhersage(phi, a, pv);
                w.schritt(a);
                w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, false, false, null);
                sum += w.reward;
                for (int i = 0; i < 2; i++) {
                    double y = w.dH[i] * ag.p.vwSkala;
                    se += (pv[i] - y) * (pv[i] - y); sv += y * y; cnt++;
                }
                for (int i = 0; i < 2; i++) if (w.gek[i]) { ms += w.m[i]; mq += w.m[i] * w.m[i]; mc++; }
            }
            sch += w.verscheucht; tr += w.treffer;
        }
        b.belohnung = sum / n;
        b.scheuchAnteil = sch + tr == 0 ? Double.NaN : sch / (sch + tr);
        b.vwFehler = se / cnt; b.vwVarianz = sv / cnt;
        if (mc > 0) { b.mittelFeuchteGekoppelt = ms / mc; b.sdFeuchteGekoppelt = Math.sqrt(Math.max(0, mq / mc - (ms / mc) * (ms / mc))); }
        return b;
    }
}
