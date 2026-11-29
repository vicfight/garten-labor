package labor;

import util.Rng;

/**
 * Vorab festgelegte Auswertungsregeln (Version 1.1) mit statistischer Unsicherheit. Kennt keine Systeme, nur Zahlen.
 * Intervall = 95-%-Bootstrap-Perzentilintervall des Mittelwerts ueber Seeds ({@link #RESAMPLES} Ziehungen mit Zuruecklegen, fester Bootstrap-Seed).
 */
public final class Auswertung {
    private Auswertung() {}

    public static final int RESAMPLES = 2000;
    public static final long BOOT_SEED = 20261130L;

    /** {Mittel, untere Grenze (2.5 %), obere Grenze (97.5 %)}; leere Eingabe: NaN. */
    public static double[] bootstrap(double[] x) {
        if (x.length == 0) return new double[]{Double.NaN, Double.NaN, Double.NaN};
        Rng r = new Rng(BOOT_SEED);
        double[] m = new double[RESAMPLES];
        for (int b = 0; b < RESAMPLES; b++) {
            double s = 0;
            for (int i = 0; i < x.length; i++) s += x[r.nextInt(x.length)];
            m[b] = s / x.length;
        }
        java.util.Arrays.sort(m);
        return new double[]{Stats.mittel(x), m[(int) Math.floor(0.025 * (RESAMPLES - 1))], m[(int) Math.ceil(0.975 * (RESAMPLES - 1))]};
    }

    /**
     * a) Monotonie: Fuer jedes Paar benachbarter Stufen (schwaecher, staerker) muss gelten: Mittel faellt strikt UND untere sowie obere
     * Intervallgrenze fallen strikt (das Intervall der staerkeren Stufe ist als Ganzes nach unten verschoben, keines enthaelt das andere).
     * Eingabe: je Stufe {Mittel, lo, hi}. Enthaelt eine Stufe NaN (VK nirgends definiert), ist die Regel nicht erfuellt.
     */
    public static boolean monotonFallend(double[][] stufen) {
        for (double[] s : stufen) for (double v : s) if (Double.isNaN(v)) return false;
        for (int i = 1; i < stufen.length; i++)
            if (!(stufen[i][0] < stufen[i - 1][0] && stufen[i][1] < stufen[i - 1][1] && stufen[i][2] < stufen[i - 1][2])) return false;
        return true;
    }

    /** b) Soll-Ist: |Mittel - Soll| <= 0.5 fuer alle Stufen. */
    public static boolean sollGetroffen(double[] mittel, double[] soll, double tol) {
        for (int i = 0; i < soll.length; i++) if (Double.isNaN(mittel[i]) || Math.abs(mittel[i] - soll[i]) > tol) return false;
        return true;
    }

    /** c)/d) Breite sinkt gegenueber Referenz (obere Grenze der Variante < untere Grenze der Referenz) und verschwindet nicht (untere Grenze > 0). */
    public static boolean sinktAberBleibt(double[] variante, double[] referenz) {
        return variante[2] < referenz[1] && variante[1] > 0;
    }
}
