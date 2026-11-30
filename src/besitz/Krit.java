package besitz;

import labor.Stats;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Kriterien Versuch 2 (Schwellen aus besitz/v2/kriterien.json bzw. Konstanten fuer die Poweranalyse) und Poweranalyse per Bootstrap aus den Pilot-2-Daten. */
public final class Krit {
    private Krit() {}

    public static final double Z_SCHWELLE = 1.29, S_SCHWELLE = 0.0084, LERN = 0.67, ALPHA = 0.05;

    static double binomCdf(int k, int n, double p) {  // P(X <= k)
        double s = 0, c = StrictMath.pow(1 - p, n);
        for (int i = 0; i <= k; i++) { s += c; c *= (n - i) / (double) (i + 1) * p / (1 - p); }
        return Math.min(1, s);
    }

    /** Clopper-Pearson, zweiseitig 95 % (je 2,5 %). */
    public static double cpUnten(int k, int n) {
        if (k == 0) return 0;
        double lo = 0, hi = 1;
        for (int i = 0; i < 60; i++) { double m = (lo + hi) / 2; if (1 - binomCdf(k - 1, n, m) < 0.025) lo = m; else hi = m; }
        return (lo + hi) / 2;
    }

    public static double cpOben(int k, int n) {
        if (k == n) return 1;
        double lo = 0, hi = 1;
        for (int i = 0; i < 60; i++) { double m = (lo + hi) / 2; if (binomCdf(k, n, m) > 0.025) lo = m; else hi = m; }
        return (lo + hi) / 2;
    }

    /** M1: {Z-Median-Untergrenze, S-Median-Untergrenze, p_Holm K1, K2, K4}; erfuellt, wenn alle Teile gelten. */
    public static double[] m1(double[] zB, double[] sB, double[] zK1, double[] zK2, double[] zK4, int perm, Rng r) {
        double[] p = new double[3];
        double[][] k = {zK1, zK2, zK4};
        double[] lb = Arrays.stream(zB).map(Math::log).toArray();
        for (int i = 0; i < 3; i++) p[i] = Stats.permutationsP(lb, Arrays.stream(k[i]).map(Math::log).toArray(), r, perm);
        double[] h = Pilot.holm(p);
        return new double[]{Pilot.bootMedian(zB)[1], Pilot.bootMedian(sB)[1], h[0], h[1], h[2]};
    }

    public static boolean m1Ok(double[] m) { return m[0] > Z_SCHWELLE && m[1] > S_SCHWELLE && m[2] < ALPHA && m[3] < ALPHA && m[4] < ALPHA; }

    static double[] ziehe(double[] x, int n, Rng r) { double[] y = new double[n]; for (int i = 0; i < n; i++) y[i] = x[r.nextInt(x.length)]; return y; }

    /** Poweranalyse: Bootstrap-Ziehungen von N Netzen je Bedingung aus den Pilot-2-Rohdaten. */
    public static int power(Path basis, String[] a) throws Exception {
        List<Object> roh = Json.liste(Json.lies(Files.readString(basis.resolve("besitz/v2/pilot-roh.json"), StandardCharsets.UTF_8)));
        Map<String, List<Map<String, Object>>> nach = new HashMap<>();
        for (Object o : roh) { Map<String, Object> m = Json.obj(o); nach.computeIfAbsent((String) m.get("bedingung"), k -> new ArrayList<>()).add(m); }
        Map<String, double[]> z = new HashMap<>(); double[] sB; 
        for (String c : new String[]{"B", "K1", "K2", "K4"}) {
            double[] v = new double[nach.get(c).size()];
            for (int i = 0; i < v.length; i++) { List<Object> m1 = Json.liste(nach.get(c).get(i).get("m1")); v[i] = Probe.z(((Number) m1.get(0)).doubleValue(), ((Number) m1.get(1)).doubleValue()); }
            z.put(c, v);
        }
        sB = nach.get("B").stream().mapToDouble(m -> ((Number) Json.liste(m.get("m1")).get(0)).doubleValue()).toArray();
        double[] erf = nach.get("B").stream().mapToDouble(m -> (Boolean) Json.obj(m.get("m2")).get("erfolg") ? 1 : 0).toArray();
        double[] fa = nach.get("B").stream().mapToDouble(m -> (Boolean) Json.obj(m.get("m2Kontrolle")).get("erfolg") ? 1 : 0).toArray();
        int reps = 300; Rng r = new Rng(424242);
        Map<String, Object> out = new LinkedHashMap<>(); List<Object> zeilen = new ArrayList<>();
        int nWahl = -1;
        for (int N : new int[]{20, 25, 30, 35, 40}) {
            int ok1 = 0, ok2 = 0, okAll = 0;
            for (int i = 0; i < reps; i++) {
                double[] m = m1(ziehe(z.get("B"), N, r), ziehe(sB, N, r), ziehe(z.get("K1"), N, r), ziehe(z.get("K2"), N, r), ziehe(z.get("K4"), N, r), 1000, r);
                boolean b1 = m1Ok(m);
                int k = 0, f = 0; for (int j = 0; j < N; j++) { int idx = r.nextInt(erf.length); k += (int) erf[idx]; f += (int) fa[idx]; }
                boolean b2 = cpUnten(k, N) > cpOben(f, N);
                if (b1) ok1++; if (b2) ok2++; if (b1 && b2) okAll++;
            }
            Map<String, Object> zl = new LinkedHashMap<>();
            zl.put("N", N); zl.put("powerM1", ok1 / (double) reps); zl.put("powerM2", ok2 / (double) reps); zl.put("powerBeide", okAll / (double) reps);
            zeilen.add(zl);
            System.out.printf("N=%d: Power M1 %.2f, M2 %.2f, beide %.2f%n", N, ok1 / (double) reps, ok2 / (double) reps, okAll / (double) reps);
            if (nWahl < 0 && ok1 / (double) reps >= 0.9 && ok2 / (double) reps >= 0.9) nWahl = N;
        }
        out.put("methode", "Bootstrap-Ziehung von N Netzen je Bedingung (B, K1, K2, K4) aus den Pilot-2-Rohdaten, 300 Wiederholungen; M1: alle Teilkriterien gemeinsam (Permutationstests 1000, Holm ueber 3 Tests); M2: Clopper-Pearson zweiseitig 95 %. Einschraenkung: Die Fehlalarmquote im Pilot war 0 von 20; die Simulation zieht daraus nur Nullen.");
        out.put("pilotErfolgsquoteM2", Arrays.stream(erf).average().orElse(0)); out.put("pilotFehlalarmM2", Arrays.stream(fa).average().orElse(0));
        out.put("tabelle", zeilen); out.put("N", nWahl < 0 ? null : Math.max(20, nWahl)); out.put("hinweis", nWahl < 0 ? "N > 40: nicht einfrieren, berichten" : "N = kleinstes N mit Power >= 0,9 fuer M1 und M2, mindestens 20");
        Files.writeString(basis.resolve("besitz/v2/power.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println("N = " + (nWahl < 0 ? "> 40" : Math.max(20, nWahl)));
        return 0;
    }
}
