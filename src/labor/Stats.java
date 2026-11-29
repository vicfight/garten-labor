package labor;

import util.Rng;

public final class Stats {
    private Stats() {}

    public static double mittel(double[] x) {
        if (x.length == 0) return Double.NaN;
        double s = 0;
        for (double v : x) s += v;
        return s / x.length;
    }

    public static double sd(double[] x) {
        if (x.length < 2) return 0;
        double m = mittel(x), s = 0;
        for (double v : x) s += (v - m) * (v - m);
        return Math.sqrt(s / (x.length - 1));
    }

    /** Einseitiger Permutationstest auf mittel(x) > mittel(y). p = (Treffer+1)/(Permutationen+1). */
    public static double permutationsP(double[] x, double[] y, Rng r, int nPerm) {
        int nx = x.length, n = nx + y.length;
        double[] all = new double[n];
        System.arraycopy(x, 0, all, 0, nx);
        System.arraycopy(y, 0, all, nx, y.length);
        double total = 0;
        for (double v : all) total += v;
        double obs = mittel(x) - mittel(y);
        int treffer = 0;
        for (int p = 0; p < nPerm; p++) {
            double sx = 0;
            for (int i = 0; i < nx; i++) {
                int j = i + r.nextInt(n - i);
                double tmp = all[i]; all[i] = all[j]; all[j] = tmp;
                sx += all[i];
            }
            double d = sx / nx - (total - sx) / (n - nx);
            if (d >= obs - 1e-12) treffer++;
        }
        return (treffer + 1.0) / (nPerm + 1.0);
    }

    /** Verfuegbarkeitskontrast; null (ungueltig), wenn Breite des Gewinners < 3 oder Summe 0. */
    public static Double vk(int breiteGewinner, int breiteVerlierer) {
        if (breiteGewinner < 3) return null;
        int s = breiteGewinner + breiteVerlierer;
        if (s == 0) return null;
        return (breiteGewinner - breiteVerlierer) / (double) s;
    }
}
