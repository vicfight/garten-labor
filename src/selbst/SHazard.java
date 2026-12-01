package selbst;

import util.Rng;

import java.util.Arrays;

/**
 * Versuch 4, Abbruchkontrolle C' (Zeit-Hazard): reine Funktionen OHNE Welt- und Agentenzugriff. Die Methoden dieser Klasse haben nur Zahlen, Felder und {@link Rng} als Parameter
 * (Test per Reflexion): der C'-Abbruch kann deshalb keinen Zustand lesen.
 * Schaetzung: h(t) = Abbrueche bei t / Episoden noch aktiv bei t (gepoolt ueber alle uebergebenen Abbruchcodes). Code: 0 kein Abbruch, +t Zustandsabbruch im Schritt t,
 * -t Notwaechter-Abbruch im Schritt t (zaehlt als Zensierung: Episode war bei t noch aktiv, aber kein Ereignis).
 */
final class SHazard {
    private SHazard() {}

    /** Hazard h[t-1] fuer t = 1..T aus den Codes der Episoden von (inklusive) bis (exklusive) je Plan. */
    static double[] schaetze(int[][] plaene, int von, int bis, int T) {
        long[] ereignis = new long[T + 1], aktiv = new long[T + 1];
        for (int[] p : plaene) for (int e = von; e < bis; e++) {
            int c = p[e], last = c == 0 ? T : Math.min(T, Math.abs(c));
            for (int t = 1; t <= last; t++) aktiv[t]++;
            if (c > 0 && c <= T) ereignis[c]++;
        }
        double[] h = new double[T];
        for (int t = 1; t <= T; t++) h[t - 1] = aktiv[t] > 0 ? ereignis[t] / (double) aktiv[t] : 0;
        return h;
    }

    /** Zieht n Abbruchcodes (0 oder +t) aus dem eigenen Strom r: je Episode, je Schritt t = 1..T eine Gleichverteilte; Abbruch bei der ersten Zahl unter h(t). */
    static int[] ziehe(double[] h, int n, Rng r) {
        int[] c = new int[n];
        for (int e = 0; e < n; e++) for (int t = 1; t <= h.length; t++) if (r.nextDouble() < h[t - 1]) { c[e] = t; break; }
        return c;
    }

    /** Mittlere Abbruchrate je Schritt (Ereignisse / aktive Schritte) fuer die Planer-Abzinsung. */
    static double rateJeSchritt(int[][] plaene, int von, int bis, int T) {
        long ev = 0, st = 0;
        for (int[] p : plaene) for (int e = von; e < bis; e++) { int c = p[e]; st += c == 0 ? T : Math.min(T, Math.abs(c)); if (c > 0) ev++; }
        return st > 0 ? ev / (double) st : 0;
    }

    static String hash(double[] h) { return util.Json.sha256(Arrays.toString(h)); }
}
