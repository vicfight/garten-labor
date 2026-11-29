package agent;

import util.Rng;

/** Einfache Handregeln auf der Beobachtung; kennt keine Hinweisregeln. */
public final class RegelAgent implements Agent {
    private static final int KAN = 10;
    private final Rng rng;
    public RegelAgent(long seed) { rng = new Rng(seed * 17 + 3); }

    private static int c(int dx, int dy) { return ((dy + 2) * 5 + (dx + 2)) * KAN; }

    public int act(float[] o) {
        double r = rng.nextDouble();
        int zufall = rng.nextInt(4);
        int bx = 99, by = 99;
        for (int dy = -2; dy <= 2; dy++)
            for (int dx = -2; dx <= 2; dx++) {
                int b = c(dx, dy);
                if (o[b + 3] > 0) return 5;
                if (o[b + 1] > 0 && o[b + 2] >= 1f && Math.abs(dx) + Math.abs(dy) < Math.abs(bx) + Math.abs(by)) { bx = dx; by = dy; }
            }
        boolean braun = bx != 99;
        if (braun && Math.abs(bx) <= 1 && Math.abs(by) <= 1) return 4;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++) if (o[c(dx, dy) + 4] > 0 && o[c(dx, dy) + 5] == 0) return 6;
        if (braun) {
            boolean horizontal = Math.abs(bx) >= Math.abs(by);
            int a1 = horizontal ? (bx > 0 ? 1 : 3) : (by > 0 ? 2 : 0);
            int a2 = horizontal ? (by > 0 ? 2 : 0) : (bx > 0 ? 1 : 3);
            if (blockiert(o, a1) && by != 0 && bx != 0) a1 = a2;
            if (!blockiert(o, a1)) return a1;
        }
        if (r < 0.1 && braun) return 8;
        return zufall;
    }

    private static boolean blockiert(float[] o, int a) {
        int dx = a == 1 ? 1 : a == 3 ? -1 : 0, dy = a == 2 ? 1 : a == 0 ? -1 : 0;
        return o[c(dx, dy)] > 0;
    }

    public float[] getState() { float[] s = new float[3]; rng.inFloats(s, 0); return s; }
    public void setState(float[] s) { rng.ausFloats(s, 0); }
    public String name() { return "regel"; }
}
