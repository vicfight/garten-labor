package genesis;

import selbst.SPilotStat;
import util.Rng;

import java.util.Arrays;

/** Statistikbausteine GENESIS-1. Einheit = Evolutionslauf. Holm, Median, Mittel und endliche Werte kommen aus SPilotStat; Zufall nur mit festen Seeds. */
public final class GStat {
    private GStat() {}

    public static final int PERM_N = 100000;
    public static final long PERM_SEED = 777001L, BOOT_SEED = SPilotStat.BOOT_SEED;
    public static final int BOOT_N = SPilotStat.BOOT_N;

    static double mean(double[] x) { double s = 0; for (double v : x) s += v; return s / x.length; }

    /** Einseitiger Zwei-Gruppen-Permutationstest ueber Laeufe (Gruppe a groesser als b), Monte Carlo mit festem Seed, p = (1 + #{T* >= T}) / (1 + B). NaN bei leerer Gruppe. */
    public static double permZwei(double[] a, double[] b, int B, long seed) {
        if (a.length == 0 || b.length == 0) return Double.NaN;
        int n = a.length, m = b.length; double[] z = new double[n + m];
        System.arraycopy(a, 0, z, 0, n); System.arraycopy(b, 0, z, n, m);
        double obs = mean(a) - mean(b), skala = 0; for (double v : z) skala += Math.abs(v);
        double tol = 1e-9 * Math.max(1e-300, skala) / z.length;
        Rng r = new Rng(seed); long c = 0;
        for (int k = 0; k < B; k++) {
            for (int i = 0; i < z.length - 1; i++) { int j = i + r.nextInt(z.length - i); double t = z[i]; z[i] = z[j]; z[j] = t; }
            double sa = 0, sb = 0; for (int i = 0; i < n; i++) sa += z[i]; for (int i = n; i < n + m; i++) sb += z[i];
            if (sa / n - sb / m >= obs - tol) c++;
        }
        return (1.0 + c) / (1.0 + B);
    }

    /** Vorzeichen-Permutationstest (Mittel der Werte d groesser als 0, einseitig oder zweiseitig), Monte Carlo mit festem Seed. */
    public static double permVorzeichen(double[] d, int B, long seed, boolean zweiseitig) {
        int n = d.length; if (n == 0) return Double.NaN;
        double obs = mean(d), skala = 0; for (double v : d) skala += Math.abs(v);
        double tol = 1e-9 * Math.max(1e-300, skala) / n, grenze = (zweiseitig ? Math.abs(obs) : obs) - tol;
        Rng r = new Rng(seed); long c = 0;
        for (int k = 0; k < B; k++) {
            double s = 0; for (int i = 0; i < n; i++) s += r.nextDouble() < 0.5 ? d[i] : -d[i];
            double t = s / n; if ((zweiseitig ? Math.abs(t) : t) >= grenze) c++;
        }
        return (1.0 + c) / (1.0 + B);
    }

    /** Bootstrap-95-%-Intervall der Mittelwertdifferenz a - b (Laeufe getrennt gezogen), fester Seed. */
    public static double[] bootDiff(double[] a, double[] b, long seed, int B) {
        if (a.length == 0 || b.length == 0) return new double[]{Double.NaN, Double.NaN};
        Rng r = new Rng(seed); double[] m = new double[B];
        for (int k = 0; k < B; k++) { double sa = 0, sb = 0; for (int i = 0; i < a.length; i++) sa += a[r.nextInt(a.length)]; for (int i = 0; i < b.length; i++) sb += b[r.nextInt(b.length)]; m[k] = sa / a.length - sb / b.length; }
        Arrays.sort(m); return new double[]{m[(int) Math.floor(0.025 * (B - 1))], m[(int) Math.ceil(0.975 * (B - 1))]};
    }

    /** Bootstrap-95-%-Intervall des Mittelwerts (eine Gruppe). */
    public static double[] bootMittel(double[] a, long seed, int B) { return a.length == 0 ? new double[]{Double.NaN, Double.NaN} : SPilotStat.bootstrapKI(a, seed, B); }

    public static double[] holm(double[] p) { return SPilotStat.holm(p); }
    public static double median(double[] x) { return SPilotStat.median(x); }
    public static double[] endlich(double[] x) { return SPilotStat.endlich(x); }
}
