package besitz;

import util.Rng;

/** Kleines MLP: Eingang - tanh-Schicht - linearer Ausgang. Gradientenabstieg mit Normbeschraenkung; Gradienten werden akkumuliert. */
public final class Netz {
    public final int nIn, nH, nOut;
    final double[] w1, b1, w2, b2, g1, gb1, g2, gb2;
    private final double[] h, a, x;   // Aktivierungen der letzten Vorwaertsrechnung
    private double[] xRef;
    private double[] am, av; private long adamT;

    public Netz(int nIn, int nH, int nOut, Rng r) {
        this.nIn = nIn; this.nH = nH; this.nOut = nOut;
        w1 = new double[nIn * nH]; b1 = new double[nH]; w2 = new double[nH * nOut]; b2 = new double[nOut];
        g1 = new double[w1.length]; gb1 = new double[nH]; g2 = new double[w2.length]; gb2 = new double[nOut];
        h = new double[nH]; a = new double[nOut]; x = null;
        double s1 = 1.0 / Math.sqrt(nIn), s2 = 1.0 / Math.sqrt(nH);
        for (int i = 0; i < w1.length; i++) w1[i] = (r.nextDouble() * 2 - 1) * s1 * 1.7;
        for (int i = 0; i < w2.length; i++) w2[i] = (r.nextDouble() * 2 - 1) * s2;
    }

    /** Gewichte als flache Liste (w1, b1, w2, b2); nur fuer Zwischenspeicher/Transfertests, aendert nichts am Training. */
    public double[] gewichte() {
        double[] g = new double[w1.length + b1.length + w2.length + b2.length]; int o = 0;
        for (double[] a : new double[][]{w1, b1, w2, b2}) { System.arraycopy(a, 0, g, o, a.length); o += a.length; }
        return g;
    }
    public void setzeGewichte(double[] g) {
        int o = 0;
        for (double[] a : new double[][]{w1, b1, w2, b2}) { System.arraycopy(g, o, a, 0, a.length); o += a.length; }
    }

    public void kopiereVon(Netz o) {
        System.arraycopy(o.w1, 0, w1, 0, w1.length); System.arraycopy(o.b1, 0, b1, 0, nH);
        System.arraycopy(o.w2, 0, w2, 0, w2.length); System.arraycopy(o.b2, 0, b2, 0, nOut);
    }

    /** Vorwaertsrechnung; Ergebnis in out (Laenge nOut). Merkt sich x fuer rueckwaerts(). */
    public void vor(double[] x, double[] out) {
        xRef = x;
        System.arraycopy(b1, 0, h, 0, nH);
        for (int i = 0; i < nIn; i++) {
            double xi = x[i];
            if (xi == 0) continue;
            int o = i * nH;
            for (int j = 0; j < nH; j++) h[j] += xi * w1[o + j];
        }
        for (int j = 0; j < nH; j++) h[j] = StrictMath.tanh(h[j]);
        for (int k = 0; k < nOut; k++) {
            double s = b2[k];
            for (int j = 0; j < nH; j++) s += h[j] * w2[j * nOut + k];
            out[k] = s;
        }
    }

    /** Gradient des Verlusts nach den Ausgaengen -> akkumuliert Gewichtsgradienten (zur zuletzt gerechneten Vorwaertsrechnung). */
    public void rueck(double[] dOut) {
        double[] dh = new double[nH];
        for (int k = 0; k < nOut; k++) {
            double d = dOut[k];
            if (d == 0) continue;
            gb2[k] += d;
            for (int j = 0; j < nH; j++) { g2[j * nOut + k] += d * h[j]; dh[j] += d * w2[j * nOut + k]; }
        }
        for (int j = 0; j < nH; j++) { dh[j] *= 1 - h[j] * h[j]; gb1[j] += dh[j]; }
        for (int i = 0; i < nIn; i++) {
            double xi = xRef[i];
            if (xi == 0) continue;
            int o = i * nH;
            for (int j = 0; j < nH; j++) g1[o + j] += xi * dh[j];
        }
    }

    /** Wie rueck(dOut) und schreibt zusaetzlich dL/dx in dIn (Laenge nIn, ueberschreibend). Regulation-G. */
    public void rueck(double[] dOut, double[] dIn) {
        double[] dh = rueckHidden(dOut, true);
        eingang(dh, dIn);
        for (int i = 0; i < nIn; i++) {
            double xi = xRef[i];
            if (xi == 0) continue;
            int o = i * nH;
            for (int j = 0; j < nH; j++) g1[o + j] += xi * dh[j];
        }
    }

    /** Nur dL/dx (dIn ueberschreibend); akkumuliert KEINE Gewichtsgradienten. Regulation-G (Eingangsgradient fuer den Lesekopf). */
    public void eingangsgradient(double[] dOut, double[] dIn) { eingang(rueckHidden(dOut, false), dIn); }

    private double[] rueckHidden(double[] dOut, boolean akk) {
        double[] dh = new double[nH];
        for (int k = 0; k < nOut; k++) {
            double d = dOut[k];
            if (d == 0) continue;
            if (akk) gb2[k] += d;
            for (int j = 0; j < nH; j++) { if (akk) g2[j * nOut + k] += d * h[j]; dh[j] += d * w2[j * nOut + k]; }
        }
        for (int j = 0; j < nH; j++) { dh[j] *= 1 - h[j] * h[j]; if (akk) gb1[j] += dh[j]; }
        return dh;
    }

    private void eingang(double[] dh, double[] dIn) {
        for (int i = 0; i < nIn; i++) { double s = 0; int o = i * nH; for (int j = 0; j < nH; j++) s += w1[o + j] * dh[j]; dIn[i] = s; }
    }

    /** Ein Gradientenschritt (Abstieg) mit Beschraenkung der Gesamtnorm; setzt die Gradienten zurueck. */
    public void schritt(double lr, double maxNorm) {
        double n2 = 0;
        for (double v : g1) n2 += v * v; for (double v : gb1) n2 += v * v; for (double v : g2) n2 += v * v; for (double v : gb2) n2 += v * v;
        double f = lr, n = Math.sqrt(n2);
        if (maxNorm > 0 && n > maxNorm) f = lr * maxNorm / n;
        for (int i = 0; i < w1.length; i++) { w1[i] -= f * g1[i]; g1[i] = 0; }
        for (int i = 0; i < nH; i++) { b1[i] -= f * gb1[i]; gb1[i] = 0; }
        for (int i = 0; i < w2.length; i++) { w2[i] -= f * g2[i]; g2[i] = 0; }
        for (int i = 0; i < nOut; i++) { b2[i] -= f * gb2[i]; gb2[i] = 0; }
    }

    /** Adam-Schritt (Gradienten werden zurueckgesetzt). */
    public void adam(double lr, double maxNorm) {
        int n1 = w1.length, n2 = nH, n3 = w2.length, n4 = nOut, tot = n1 + n2 + n3 + n4;
        if (am == null) { am = new double[tot]; av = new double[tot]; }
        double n2s = 0;
        for (double v : g1) n2s += v * v; for (double v : gb1) n2s += v * v; for (double v : g2) n2s += v * v; for (double v : gb2) n2s += v * v;
        double sc = 1, nn = Math.sqrt(n2s);
        if (maxNorm > 0 && nn > maxNorm) sc = maxNorm / nn;
        adamT++;
        double c1 = 1 - StrictMath.pow(0.9, adamT), c2 = 1 - StrictMath.pow(0.999, adamT);
        int o = 0;
        double[][] ps = {w1, b1, w2, b2}, gs = {g1, gb1, g2, gb2};
        for (int k = 0; k < 4; k++) {
            double[] p = ps[k], g = gs[k];
            for (int i = 0; i < p.length; i++, o++) {
                double gi = g[i] * sc;
                am[o] = 0.9 * am[o] + 0.1 * gi; av[o] = 0.999 * av[o] + 0.001 * gi * gi;
                p[i] -= lr * (am[o] / c1) / (Math.sqrt(av[o] / c2) + 1e-8);
                g[i] = 0;
            }
        }
    }

    /** Euklidische Norm aller akkumulierten Gradienten (nur Messung). */
    public double gradNorm() {
        double n2 = 0;
        for (double v : g1) n2 += v * v; for (double v : gb1) n2 += v * v; for (double v : g2) n2 += v * v; for (double v : gb2) n2 += v * v;
        return Math.sqrt(n2);
    }

    public void nullGrad() {
        java.util.Arrays.fill(g1, 0); java.util.Arrays.fill(gb1, 0); java.util.Arrays.fill(g2, 0); java.util.Arrays.fill(gb2, 0);
    }
}
