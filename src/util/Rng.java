package util;

/** SplitMix64: kleiner PRNG mit einem einzigen serialisierbaren long-Zustand. */
public final class Rng {
    private long s;

    public Rng(long seed) { s = seed; }

    public long zustand() { return s; }
    public void setzeZustand(long z) { s = z; }

    public long nextLong() {
        s += 0x9E3779B97F4A7C15L;
        long z = s;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public double nextDouble() { return (nextLong() >>> 11) * 0x1.0p-53; }
    public int nextInt(int n) { return (int) (nextDouble() * n); }
    public boolean chance(double p) { return nextDouble() < p; }

    /** Standardnormal (Box-Muller, ohne Zwischenspeicher, daher zustandsfrei ausser s). */
    public double gauss() {
        double u = 1.0 - nextDouble(), v = nextDouble();
        return Math.sqrt(-2.0 * StrictMath.log(u)) * StrictMath.cos(2.0 * Math.PI * v);
    }

    /** Zustand verlustfrei in 3 floats (22+22+20 Bit) ablegen; jede Teilzahl ist in float exakt. */
    public void inFloats(float[] a, int o) {
        a[o] = (float) (s & 0x3FFFFFL);
        a[o + 1] = (float) ((s >>> 22) & 0x3FFFFFL);
        a[o + 2] = (float) ((s >>> 44) & 0xFFFFFL);
    }

    public void ausFloats(float[] a, int o) {
        s = ((long) a[o]) | (((long) a[o + 1]) << 22) | (((long) a[o + 2]) << 44);
    }
}
