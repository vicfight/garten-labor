package agent;

import util.Rng;

public final class ZufallsAgent implements Agent {
    private final Rng rng;
    public ZufallsAgent(long seed) { rng = new Rng(seed * 31 + 7); }
    public int act(float[] obs) { return rng.nextInt(10); }
    public float[] getState() { float[] s = new float[3]; rng.inFloats(s, 0); return s; }
    public void setState(float[] s) { rng.ausFloats(s, 0); }
    public String name() { return "zufall"; }
}
