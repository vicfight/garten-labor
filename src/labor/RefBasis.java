package labor;

import util.Rng;
import welt.Welt;

/** Gemeinsame Verdrahtung: Verwendungs-Situationen, Zuordnungstabelle und Entscheidung. Kennt keine Messlogik. */
abstract class RefBasis implements Ref {
    /** Standardhandlung je Verwendung (0 Sofort, 1 verzoegert, 2 Umweg, 3 Wette, 4 Revision). */
    static final int[] D = {7, 7, 0, 8, 2};
    /** "So-als-ob-wahrgenommen"-Handlung je Verwendung und Hinweistyp (festgelegte Zuordnung, keine Weltregel). */
    static final int[][] T = {{4, 5, 6, 8}, {4, 5, 6, 9}, {2, 3, 7, 1}, {9, 7, 6, 5}, {7, 3, 1, 0}};
    static final double SIGMA = 0.15, THETA = 0.5, EPS = 0.03;

    final Rng rng = new Rng(0);
    final float[] z;
    final String name;

    RefBasis(String name, int n) { this.name = name; z = new float[n]; }

    public int vektorLaenge() { return z.length; }
    public String name() { return name; }
    public void setzeRauschSeed(long s) { rng.setzeZustand(new Rng(s * 0x2545F4914F6CDD1DL + 99).nextLong()); }

    public float[] getState() {
        float[] s = new float[START + z.length];
        rng.inFloats(s, 0);
        System.arraycopy(z, 0, s, START, z.length);
        return s;
    }

    public void setState(float[] s) {
        rng.ausFloats(s, 0);
        System.arraycopy(s, START, z, 0, z.length);
    }

    static int c(int dx, int dy) { return ((dy + 2) * 5 + (dx + 2)) * Welt.KAN; }

    /** Erkennt die Abfragesituation aus der Beobachtung; -1 = keine. */
    static int situation(float[] o) {
        if (o[c(1, 0)] > 0 && o[c(2, 0) + 1] > 0) return 2;                   // Hindernis O, Pflanze dahinter
        if (o[c(0, -1) + 4] > 0 && o[c(0, -1) + 5] > 0) return 0;             // Lampe N an
        if (o[c(-1, 0) + 3] > 0) return 1;                                    // Vogel W
        if (o[c(0, 1) + 4] > 0 && o[c(0, 1) + 5] == 0) return 3;              // Lampe S aus
        if (o[c(0, 2) + 1] > 0) return 4;                                     // Pflanze 2 weiter S
        return -1;
    }

    /** Staerke des Hinweisreizes Typ k im Sichtfeld. */
    static double cue(float[] o, int k) {
        double m = 0;
        for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) m = Math.max(m, o[c(dx, dy) + 6 + k]);
        return m;
    }

    static double klemme(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    /** Zieht immer genau 3 Zufallszahlen (gleicher Verbrauch in allen Lagen). */
    int entscheide(int u, double[] w) {
        double r = rng.nextDouble(), e = rng.nextDouble();
        int ea = rng.nextInt(10);
        if (e < EPS) return ea;
        if (u < 0) return 7;
        double s = 0;
        for (double x : w) s += klemme(x);
        double sc = s > 1 ? 1 / s : 1, cum = 0;
        for (int k = 0; k < 4; k++) { cum += klemme(w[k]) * sc; if (r < cum) return T[u][k]; }
        return D[u];
    }
}
