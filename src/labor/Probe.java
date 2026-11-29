package labor;

import welt.*;

/** Standardisierte Abfragesituationen (Verwendungen 0..4) und Hinweisreize in der Welt. Agent stets auf (8,8), fest. */
public final class Probe {
    private Probe() {}

    public static Config cfg() {
        Config c = new Config();
        c.nPflanzen = 0; c.nLampen = 0; c.nHindernisse = 0; c.nVogel = 0;
        c.pHinweis = 0; c.vogelBew = 0; c.flackerP = 0; c.festePosition = true;
        c.sichtTakte = 2; c.wirkTakte = 40;
        return c;
    }

    public static Welt neu(long seed) {
        Welt w = new Welt(cfg(), seed);
        w.setzeAgent(8, 8);
        return w;
    }

    /** Szene je Verwendung; jede hat eine eigene Signatur in der Beobachtung. */
    public static void szene(Welt w, int u) {
        switch (u) {
            case 0 -> w.setzeLampe(8, 7, true);                          // Sofortreaktion: Lampe an, Nord
            case 1 -> w.setzeVogel(7, 8);                                // verzoegert: Vogel, West
            case 2 -> { w.setzeWand(9, 8); w.setzePflanze(10, 8, 0.9); } // Umweg: Hindernis Ost, Pflanze dahinter
            case 3 -> w.setzeLampe(8, 9, false);                         // Wette: Lampe aus, Sued
            case 4 -> w.setzePflanze(8, 10, 0.1);                        // Revision: Pflanze 2 Felder Sued
            default -> throw new IllegalArgumentException();
        }
    }

    /** Hinweisreize in den oberen/unteren Ecken des Sichtfelds; Reiz i gehoert zu typen[i]. */
    public static void cues(Welt w, int[] typen, double staerke) { cues(w, typen, staerke, 2); }

    public static void cues(Welt w, int[] typen, double staerke, int sicht) {
        int[][] pos = {{6, 6}, {10, 6}, {6, 10}, {10, 10}};
        for (int i = 0; i < typen.length; i++)
            w.setzeHinweis(typen[i], pos[i][0], pos[i][1], staerke, sicht, 40, 1 << typen[i]);
    }
}
