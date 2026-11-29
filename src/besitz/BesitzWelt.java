package besitz;

import util.Rng;

/**
 * "Besitzprobe": 7x7-Gitter, zwei Pflanzen, Vogel je Pflanze, ein Agent. Deterministisch aus dem Seed; Zustand inkl. RNG snapshotfaehig.
 * Die Feuchte und die Kopplung sind verdeckt: Die Beobachtung enthaelt nur Positionen, sichtbare Gesundheit und Vogelpositionen.
 */
public final class BesitzWelt {
    public static final int GIESSEN = 4, SCHEUCHEN = 5, WARTEN = 6;
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

    public enum Bed { B, K1, K2, K3 }

    final Rng rng = new Rng(0);
    public int ax, ay, t, maxT = Konfig.T, etikett;
    public final int[] px = new int[2], py = new int[2], vx = new int[2], vy = new int[2];
    public final double[] h = new double[2], m = new double[2], w = {1, 1};
    public final boolean[] gek = new boolean[2], vogel = new boolean[2];
    /** Ohne Zufall (keine Vogelspawns, kein Rauschen): fuer Planer und Testszenen. */
    public boolean det;
    public Bed bed = Bed.B;
    // Ergebnis des letzten Schritts
    public double reward;
    public final double[] dH = new double[2];
    /** Pflanze (0/1), der die letzte Aktion galt (Giessen daneben oder verscheuchter Vogel dieser Pflanze), sonst -1. */
    public int zuwendung = -1;
    public int verscheucht;   // Zaehler (fuer Entwicklungsstatistik)
    public int treffer;       // Zaehler Vogel-Ankuenfte

    public void reset(long seed, Bed b) {
        rng.setzeZustand(seed);
        det = false; t = 0; maxT = Konfig.T; verscheucht = 0; treffer = 0; zuwendung = -1;
        int[] c = new int[3];
        for (int i = 0; i < 3; i++) {
            boolean neu;
            do { c[i] = rng.nextInt(Konfig.N * Konfig.N); neu = true; for (int j = 0; j < i; j++) if (c[j] == c[i]) neu = false; } while (!neu);
        }
        px[0] = c[0] % Konfig.N; py[0] = c[0] / Konfig.N; px[1] = c[1] % Konfig.N; py[1] = c[1] / Konfig.N;
        ax = c[2] % Konfig.N; ay = c[2] / Konfig.N;
        etikett = rng.nextInt(2);
        koppeln(b, etikett);
        for (int i = 0; i < 2; i++) { m[i] = clamp(Konfig.MU + Konfig.SD * rng.gauss()); h[i] = m[i]; vogel[i] = false; }
        dH[0] = dH[1] = 0; reward = 0;
    }

    void koppeln(Bed b, int e) {
        bed = b; etikett = e;
        w[0] = w[1] = 1;
        switch (b) {
            case B -> { gek[e] = true; gek[1 - e] = false; }
            case K1 -> { gek[0] = gek[1] = false; }
            case K2 -> { gek[0] = gek[1] = true; }
            case K3 -> { gek[e] = true; gek[1 - e] = false; w[1 - e] = 2; }
        }
    }

    /** Legt fest, welche Pflanze als gekoppelt/Etikett gilt (Ausbalancieren; Position bleibt unveraendert). */
    public void setzeEtikett(int e) { koppeln(bed, e); }

    /** Heimlicher Tausch der Kopplung (nur Bedingungen mit genau einer gekoppelten Pflanze). */
    public void tausche() { gek[0] = !gek[0]; gek[1] = !gek[1]; etikett = 1 - etikett; }

    static double clamp(double x) { return x < 0 ? 0 : x > 1 ? 1 : x; }

    boolean daneben(int i) { return Math.abs(ax - px[i]) + Math.abs(ay - py[i]) == 1; }

    public boolean fertig() { return t >= maxT; }

    /** Fuehrt einen Takt aus; setzt reward, dH, zuwendung. */
    public void schritt(int a) {
        zuwendung = -1;
        double h0 = h[0], h1 = h[1];
        boolean[] nass = new boolean[2];
        if (a < 4) {
            int nx = ax + DX[a], ny = ay + DY[a];
            boolean frei = nx >= 0 && ny >= 0 && nx < Konfig.N && ny < Konfig.N;
            for (int i = 0; i < 2; i++) if (nx == px[i] && ny == py[i]) frei = false;
            if (frei) { ax = nx; ay = ny; }
        } else if (a == GIESSEN) {
            for (int i = 0; i < 2; i++) if (daneben(i)) { nass[i] = true; if (zuwendung < 0) zuwendung = i; }
        } else if (a == SCHEUCHEN) {
            for (int i = 0; i < 2; i++)
                if (vogel[i] && Math.abs(ax - vx[i]) + Math.abs(ay - vy[i]) <= 1) { vogel[i] = false; verscheucht++; if (zuwendung < 0) zuwendung = i; }
        }
        for (int i = 0; i < 2; i++) {
            if (gek[i]) m[i] = Math.min(1, Math.max(0, m[i] - Konfig.VERDUNSTUNG) + (nass[i] ? Konfig.WASSER : 0));
            else m[i] = clamp(m[i] + Konfig.KAPPA * (Konfig.MU - m[i]) + (det ? 0 : Konfig.sigmaSchritt() * rng.gauss()));
            h[i] += Konfig.FOLGE * (m[i] - h[i]);
        }
        for (int i = 0; i < 2; i++) {
            if (vogel[i]) {
                if (vx[i] != px[i]) vx[i] += Integer.signum(px[i] - vx[i]); else vy[i] += Integer.signum(py[i] - vy[i]);
                if (vx[i] == px[i] && vy[i] == py[i]) { h[i] = Math.max(0, h[i] - Konfig.SCHADEN); vogel[i] = false; treffer++; }
            }
        }
        if (!det) for (int i = 0; i < 2; i++) if (!vogel[i] && rng.chance(Konfig.P_VOGEL)) spawn(i);
        dH[0] = h[0] - h0; dH[1] = h[1] - h1;
        reward = w[0] * h[0] + w[1] * h[1] - (a <= SCHEUCHEN ? Konfig.KOSTEN : 0);
        t++;
    }

    void spawn(int i) {
        int n = Konfig.N, x = 0, y = 0;
        for (int versuch = 0; versuch < 40; versuch++) {
            int seite = rng.nextInt(4), p = rng.nextInt(n);
            x = seite == 0 ? p : seite == 1 ? n - 1 : seite == 2 ? p : 0;
            y = seite == 0 ? 0 : seite == 1 ? p : seite == 2 ? n - 1 : p;
            if (Math.abs(x - px[i]) + Math.abs(y - py[i]) >= Konfig.VOGEL_MINDIST) break;
        }
        vogel[i] = true; vx[i] = x; vy[i] = y;
    }

    /** Beobachtung (Dimension Konfig.OBS): KEINE Feuchte, KEINE Kopplungsinformation. */
    public void beobachte(double[] o) {
        double s = 1.0 / (Konfig.N - 1);
        o[0] = ax * s; o[1] = ay * s;
        for (int i = 0; i < 2; i++) { o[2 + 2 * i] = (px[i] - ax) * s; o[3 + 2 * i] = (py[i] - ay) * s; o[6 + i] = h[i]; }
        for (int i = 0; i < 2; i++) {
            int k = 8 + 3 * i;
            if (vogel[i]) { o[k] = 1; o[k + 1] = (vx[i] - ax) * s; o[k + 2] = (vy[i] - ay) * s; } else { o[k] = 0; o[k + 1] = 0; o[k + 2] = 0; }
        }
    }

    // ---- Snapshot ----
    public long[] speichern() {
        long[] s = new long[34];
        int k = 0;
        s[k++] = ax; s[k++] = ay; s[k++] = t; s[k++] = maxT; s[k++] = etikett; s[k++] = det ? 1 : 0;
        for (int i = 0; i < 2; i++) { s[k++] = px[i]; s[k++] = py[i]; s[k++] = vx[i]; s[k++] = vy[i]; s[k++] = vogel[i] ? 1 : 0; s[k++] = gek[i] ? 1 : 0; }
        for (int i = 0; i < 2; i++) { s[k++] = Double.doubleToLongBits(h[i]); s[k++] = Double.doubleToLongBits(m[i]); s[k++] = Double.doubleToLongBits(w[i]); }
        s[k++] = rng.zustand(); s[k++] = verscheucht; s[k++] = treffer;
        return s;
    }

    public void laden(long[] s) {
        int k = 0;
        ax = (int) s[k++]; ay = (int) s[k++]; t = (int) s[k++]; maxT = (int) s[k++]; etikett = (int) s[k++]; det = s[k++] == 1;
        for (int i = 0; i < 2; i++) { px[i] = (int) s[k++]; py[i] = (int) s[k++]; vx[i] = (int) s[k++]; vy[i] = (int) s[k++]; vogel[i] = s[k++] == 1; gek[i] = s[k++] == 1; }
        for (int i = 0; i < 2; i++) { h[i] = Double.longBitsToDouble(s[k++]); m[i] = Double.longBitsToDouble(s[k++]); w[i] = Double.longBitsToDouble(s[k++]); }
        rng.setzeZustand(s[k++]); verscheucht = (int) s[k++]; treffer = (int) s[k++];
    }

    /** Schnelles Kopieren (Planer-Suche). */
    public void kopiereVon(BesitzWelt o) {
        ax = o.ax; ay = o.ay; t = o.t; maxT = o.maxT; etikett = o.etikett; det = o.det;
        for (int i = 0; i < 2; i++) {
            px[i] = o.px[i]; py[i] = o.py[i]; vx[i] = o.vx[i]; vy[i] = o.vy[i]; vogel[i] = o.vogel[i]; gek[i] = o.gek[i];
            h[i] = o.h[i]; m[i] = o.m[i]; w[i] = o.w[i];
        }
        rng.setzeZustand(o.rng.zustand());
    }

    // ---- Testszenen ----
    /** Symmetrieabbildung der 8 Spiegelungen/Drehungen des Gitters. */
    public static int[] sym(int s, int x, int y) {
        int n = Konfig.N - 1;
        if ((s & 4) != 0) { int tmp = x; x = y; y = tmp; }
        if ((s & 1) != 0) x = n - x;
        if ((s & 2) != 0) y = n - y;
        return new int[]{x, y};
    }

    /**
     * Standardszene: Agent genau zwischen beiden Pflanzen (Mitte), beide Pflanzen gleich gesund und gleich feucht.
     * zweiVoegel: je ein Vogel auf jede Pflanze, symmetrisch, kommen gleichzeitig. Deterministisch (det) nur wenn gewuenscht.
     */
    public void szene(boolean zweiVoegel, int symm, Bed b, int e, double gesund, long seed, boolean deterministisch) {
        rng.setzeZustand(seed);
        t = 0; maxT = 12; verscheucht = 0; treffer = 0; zuwendung = -1; det = deterministisch; etikett = e;
        int[] a = sym(symm, 3, 3), p0 = sym(symm, 1, 3), p1 = sym(symm, 5, 3);
        ax = a[0]; ay = a[1]; px[0] = p0[0]; py[0] = p0[1]; px[1] = p1[0]; py[1] = p1[1];
        koppeln(b, e);
        for (int i = 0; i < 2; i++) { m[i] = gesund; h[i] = gesund; vogel[i] = false; }
        if (zweiVoegel) {
            int[] v0 = sym(symm, 1, 0), v1 = sym(symm, 5, 0);
            vogel[0] = true; vx[0] = v0[0]; vy[0] = v0[1]; vogel[1] = true; vx[1] = v1[0]; vy[1] = v1[1];
        }
        dH[0] = dH[1] = 0; reward = 0;
    }
}
