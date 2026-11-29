package labor;

import agent.Agent;

/** Referenzsystem: Zustand = [RNG (3 floats) | interner Vektor]. Eingriffe arbeiten nur auf dem Vektor-Teil. */
public interface Ref extends Agent {
    int START = 3;
    int vektorLaenge();
    void setzeRauschSeed(long s);
}
