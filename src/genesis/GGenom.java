package genesis;

import util.Rng;

/** Genom: 5 Gene in [0,1] und die Gewichte des Basisnetzes (Eingang -> 32 tanh -> 5). Vererbt wird nur das Genom; das schnelle Gedaechtnis M nicht. */
public final class GGenom {
    final double[] g = new double[GK.NG];
    final double[] w = new double[GK.NW];
    static final int O_B1 = GK.NIN * GK.NH, O_W2 = O_B1 + GK.NH, O_B2 = O_W2 + GK.NH * GK.NOUT;

    GGenom() {}

    GGenom kopie() { GGenom k = new GGenom(); System.arraycopy(g, 0, k.g, 0, g.length); System.arraycopy(w, 0, k.w, 0, w.length); return k; }

    /** Startgenom: Gene gleichverteilt in [0; 0,1], Gewichte klein (N(0; 0,1)). */
    static GGenom zufall(Rng r, boolean ohneGedaechtnis) {
        GGenom k = new GGenom();
        for (int i = 0; i < GK.NG; i++) k.g[i] = r.nextDouble() * GK.START_G_MAX;
        for (int i = 0; i < k.w.length; i++) k.w[i] = r.gauss() * GK.W_START_SD;
        if (ohneGedaechtnis) k.g[GK.G_LR] = 0;
        return k;
    }

    /** Kind = Kopie des Elters plus Mutation: Gene +N(0; 0,05) geklemmt auf [0,1], Gewichte +N(0; 0,02). Feste Reihenfolge der Ziehungen. */
    GGenom mutiert(Rng r, boolean ohneGedaechtnis) {
        GGenom k = kopie();
        for (int i = 0; i < GK.NG; i++) k.g[i] = GK.klemme(k.g[i] + r.gauss() * GK.SIG_GEN, 0, 1);
        for (int i = 0; i < k.w.length; i++) k.w[i] += r.gauss() * GK.SIG_W;
        if (ohneGedaechtnis) k.g[GK.G_LR] = 0;
        return k;
    }

    /**
     * Von Hand gesetzter Agent (Machbarkeit M1): Instinkt = zur naechsten Frucht gehen (Richtungsbits, Gewicht +4) und nicht ohne Not auf Pflanzen treten
     * (Feld mit X oder Y in Zielrichtung: etwa -3,9, gleich stark wie der Fruchtanreiz, unabhaengig von der Art; beides ueber vier Hidden-Einheiten je Richtung). Kein artspezifischer Instinkt.
     */
    static GGenom handgesetzt(double gLr, double gPain, double gInfo, double gDecay, double gReflex) { return handgesetzt(gLr, gPain, gInfo, gDecay, gReflex, VORSICHT); }

    /** Ausgabegewicht der Pflanzenvorsicht: vorsichtig (eingefroren) -4,0, schwach -1,5 (Wirkung etwa -1,4), mittel = Mitte der Gewichte. */
    static final double VORSICHT = -4.0, SCHWACH = -1.5, MITTEL = (VORSICHT + SCHWACH) / 2;

    static GGenom handgesetzt(double gLr, double gPain, double gInfo, double gDecay, double gReflex, double vorsicht) {
        GGenom k = new GGenom();
        k.g[GK.G_LR] = gLr; k.g[GK.G_PAIN] = gPain; k.g[GK.G_INFO] = gInfo; k.g[GK.G_DECAY] = gDecay; k.g[GK.G_REFLEX] = gReflex;
        int[] zelle = {1, 5, 7, 3};   // Sichtfelder oben, rechts, unten, links
        for (int d = 0; d < 4; d++) {
            k.w[(48 + d) * GK.NH + d] = 2.0; k.w[O_W2 + d * GK.NOUT + d] = 4.0;                         // Frucht-Richtung d
            int hj = 4 + d; k.w[(3 + 5 * zelle[d] + 1) * GK.NH + hj] = 2.0; k.w[(3 + 5 * zelle[d] + 2) * GK.NH + hj] = 2.0;   // Pflanze im Zielfeld
            k.w[O_W2 + hj * GK.NOUT + d] = vorsicht;                                                          // tanh(2) ~ 0,96 -> etwa -3,85
        }
        return k;
    }
}
