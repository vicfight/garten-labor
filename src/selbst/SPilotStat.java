package selbst;

import util.Rng;

import java.util.Arrays;

/** Pilot S1-a, Analysebausteine (explorativ): exakte gepaarte Vorzeichenpermutation, Bootstrap-KI mit festem Seed, Holm-Korrektur. Ohne Zufall ausser dem festen Bootstrap-Seed. */
public final class SPilotStat {
    private SPilotStat() {}

    public static final long BOOT_SEED = 4242L;
    public static final int BOOT_N = 10000;

    /** Nur endliche Werte (NaN/null aus nicht definierten Kennzahlen werden verworfen). */
    public static double[] endlich(double[] x) { return Arrays.stream(x).filter(Double::isFinite).toArray(); }

    /** Exakter zweiseitiger Vorzeichenpermutationstest (alle 2^n Vorzeichenmuster) auf die Summe der gepaarten Differenzen; p = Anteil der Muster mit |Summe| >= |beobachtete Summe|. NaN bei n = 0 oder n > 24. */
    public static double permutationP(double[] d) {
        int n = d.length; if (n == 0 || n > 24) return Double.NaN;
        double obs = 0, skala = 0; for (double v : d) { obs += v; skala += Math.abs(v); }
        double grenze = Math.abs(obs) - 1e-9 * Math.max(1e-300, skala);
        long anz = 0, tot = 1L << n;
        for (long m = 0; m < tot; m++) {
            double s = 0; for (int i = 0; i < n; i++) s += ((m >> i) & 1) == 0 ? d[i] : -d[i];
            if (Math.abs(s) >= grenze) anz++;
        }
        return anz / (double) tot;
    }

    /** Bootstrap-95-%-Intervall (Perzentile 2,5 und 97,5) des Mittelwerts der gepaarten Differenzen, fester Seed. */
    public static double[] bootstrapKI(double[] d, long seed, int b) {
        int n = d.length; if (n == 0) return new double[]{Double.NaN, Double.NaN};
        Rng r = new Rng(seed); double[] m = new double[b];
        for (int k = 0; k < b; k++) { double s = 0; for (int i = 0; i < n; i++) s += d[r.nextInt(n)]; m[k] = s / n; }
        Arrays.sort(m);
        return new double[]{m[(int) Math.floor(0.025 * (b - 1))], m[(int) Math.ceil(0.975 * (b - 1))]};
    }

    /** Holm-Bonferroni: angepasste p-Werte (monoton, auf 1 gedeckelt) in der Reihenfolge der Eingabe; NaN-Eintraege zaehlen nicht mit und bleiben NaN. */
    public static double[] holm(double[] p) {
        int n = p.length; double[] adj = new double[n]; Arrays.fill(adj, Double.NaN);
        Integer[] idx = java.util.stream.IntStream.range(0, n).filter(i -> !Double.isNaN(p[i])).boxed().toArray(Integer[]::new);
        Arrays.sort(idx, (a, c) -> Double.compare(p[a], p[c]));
        int m = idx.length; double lauf = 0;
        for (int k = 0; k < m; k++) { lauf = Math.max(lauf, Math.min(1, (m - k) * p[idx[k]])); adj[idx[k]] = lauf; }
        return adj;
    }

    public static double median(double[] x) { double[] s = x.clone(); Arrays.sort(s); int n = s.length; if (n == 0) return Double.NaN; return n % 2 == 1 ? s[n / 2] : 0.5 * (s[n / 2 - 1] + s[n / 2]); }
    public static double mittel(double[] x) { if (x.length == 0) return Double.NaN; double s = 0; for (double v : x) s += v; return s / x.length; }
}
