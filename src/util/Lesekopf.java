package util;

/**
 * Regulation-G: Aufmerksamkeits-Lesekopf ueber den Episodenspeicher. Anfrage q = W_q x (x = bisheriger Agenteneingang), je gespeichertem Schritt u
 * Schluessel k_u = W_k m_u und Wert v_u = W_v m_u (m_u = Speicherzeile + zwei allgemeine Zeitmerkmale u/T und (n-1-u)/T), alle d-dimensional.
 * alpha = softmax(q.k_u / sqrt(d)) ueber u < n (nur Vergangenes und der aktuelle Schritt), r = sum alpha_u v_u. Leerer Speicher -> r = 0.
 * Initialisierung (dokumentiert): W_q uniform +-1/sqrt(qDim), W_k und W_v uniform +-1/sqrt(mDim). Nur StrictMath.
 * Der Zustand der letzten ZWEI Lesezugriffe wird gehalten, damit der Gradient des Schritts t noch berechnet werden kann, nachdem r_(t+1) gelesen wurde.
 */
public final class Lesekopf {
    public final int qDim, mDim, d;
    private final double[] w, g, am, av; private final int oK, oV; private final double sk; private long adamT;

    private static final class Z {
        int n, cap; double[] x, q, mu = new double[0], k = new double[0], v = new double[0], al = new double[0];
        void platz(int n, int mDim, int d) {
            if (n > cap) { cap = Math.max(n, 2 * cap); mu = new double[cap * mDim]; k = new double[cap * d]; v = new double[cap * d]; al = new double[cap]; }
        }
    }
    private final Z[] zs = {new Z(), new Z()}; private int cur;

    public Lesekopf(int qDim, int mDim, int d, Rng rng) {
        this.qDim = qDim; this.mDim = mDim; this.d = d; sk = 1.0 / StrictMath.sqrt(d);
        oK = d * qDim; oV = oK + d * mDim;
        w = new double[oV + d * mDim]; g = new double[w.length]; am = new double[w.length]; av = new double[w.length];
        double sq = 1.0 / StrictMath.sqrt(qDim), sm = 1.0 / StrictMath.sqrt(mDim);
        for (int i = 0; i < w.length; i++) w[i] = (rng.nextDouble() * 2 - 1) * (i < oK ? sq : sm);
        for (Z z : zs) { z.x = new double[qDim]; z.q = new double[d]; }
    }

    /** Alle Gewichte (W_q | W_k | W_v), lebendes Feld; Laenge = Parameterzahl. */
    public double[] gewichte() { return w; }
    /** Akkumulierte Gradienten, lebendes Feld (gleiche Anordnung wie gewichte()). */
    public double[] gradient() { return g; }

    /** Schluessel k_u der letzten Lesung (Kopie). */
    public double[] schluessel(int u) { return java.util.Arrays.copyOfRange(zs[cur].k, u * d, (u + 1) * d); }

    public void lies(double[] x, Episodenspeicher m, int T, double[] r) { cur ^= 1; lies(x, m, T, r, zs[cur]); }

    private final Z probe = new Z();
    /** Lesung ohne Aenderung des gemerkten Zustands (fuer Sensitivitaetsmessungen). */
    public void leseProbe(double[] x, Episodenspeicher m, int T, double[] r) { if (probe.x == null) { probe.x = new double[qDim]; probe.q = new double[d]; } lies(x, m, T, r, probe); }

    private void lies(double[] x, Episodenspeicher m, int T, double[] r, Z z) {
        int n = m.laenge(), f = m.f;
        z.n = n; java.util.Arrays.fill(r, 0, d, 0);
        if (n == 0) return;
        z.platz(n, mDim, d); System.arraycopy(x, 0, z.x, 0, qDim);
        for (int i = 0; i < d; i++) { double s = 0; int o = i * qDim; for (int j = 0; j < qDim; j++) s += w[o + j] * x[j]; z.q[i] = s; }
        double mx = Double.NEGATIVE_INFINITY;
        for (int u = 0; u < n; u++) {
            int mo = u * mDim;
            for (int j = 0; j < f; j++) z.mu[mo + j] = m.get(u, j);
            z.mu[mo + f] = (double) u / T; z.mu[mo + f + 1] = (double) (n - 1 - u) / T;
            double sc = 0;
            for (int i = 0; i < d; i++) {
                double a = 0, b = 0; int ok = oK + i * mDim, ov = oV + i * mDim;
                for (int j = 0; j < mDim; j++) { double mj = z.mu[mo + j]; if (mj == 0) continue; a += w[ok + j] * mj; b += w[ov + j] * mj; }
                z.k[u * d + i] = a; z.v[u * d + i] = b; sc += z.q[i] * a;
            }
            z.al[u] = sc * sk; mx = Math.max(mx, z.al[u]);
        }
        double sum = 0;
        for (int u = 0; u < n; u++) { z.al[u] = StrictMath.exp(z.al[u] - mx); sum += z.al[u]; }
        for (int u = 0; u < n; u++) { z.al[u] /= sum; double a = z.al[u]; for (int i = 0; i < d; i++) r[i] += a * z.v[u * d + i]; }
    }

    /** Akkumuliert die Gradienten zur zuletzt gelesenen Lesung. */
    public void rueck(double[] dr) { rueck(dr, zs[cur]); }
    /** Akkumuliert die Gradienten zur Lesung davor (vor der letzten lies()-Anfrage). */
    public void rueckVorig(double[] dr) { rueck(dr, zs[cur ^ 1]); }

    private void rueck(double[] dr, Z z) {
        int n = z.n; if (n == 0) return;
        double[] da = new double[n], dq = new double[d]; double bar = 0;
        for (int u = 0; u < n; u++) { double s = 0; for (int i = 0; i < d; i++) s += dr[i] * z.v[u * d + i]; da[u] = s; bar += z.al[u] * s; }
        for (int u = 0; u < n; u++) {
            double a = z.al[u], ds = a * (da[u] - bar) * sk; int mo = u * mDim;
            for (int i = 0; i < d; i++) {
                double dv = a * dr[i], dk = ds * z.q[i]; dq[i] += ds * z.k[u * d + i];
                int ok = oK + i * mDim, ov = oV + i * mDim;
                for (int j = 0; j < mDim; j++) { double mj = z.mu[mo + j]; if (mj == 0) continue; g[ok + j] += dk * mj; g[ov + j] += dv * mj; }
            }
        }
        for (int i = 0; i < d; i++) { double s = dq[i]; if (s == 0) continue; int o = i * qDim; for (int j = 0; j < qDim; j++) g[o + j] += s * z.x[j]; }
    }

    /** Adam-Schritt mit Normbeschraenkung; setzt die Gradienten zurueck. */
    public void adam(double lr, double maxNorm) {
        double n2 = 0; for (double v : g) n2 += v * v;
        double sc = 1, nn = StrictMath.sqrt(n2); if (maxNorm > 0 && nn > maxNorm) sc = maxNorm / nn;
        adamT++; double c1 = 1 - StrictMath.pow(0.9, adamT), c2 = 1 - StrictMath.pow(0.999, adamT);
        for (int i = 0; i < w.length; i++) {
            double gi = g[i] * sc; am[i] = 0.9 * am[i] + 0.1 * gi; av[i] = 0.999 * av[i] + 0.001 * gi * gi;
            w[i] -= lr * (am[i] / c1) / (StrictMath.sqrt(av[i] / c2) + 1e-8); g[i] = 0;
        }
    }
}
