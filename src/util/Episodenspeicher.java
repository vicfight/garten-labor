package util;

/**
 * Vollstaendiges Episodengedaechtnis (Regulation-G): je Schritt EIN Vektor aus ausschliesslich wahrgenommenen Groessen
 * [Beobachtungsvektor (obsDim, wie dem Agenten gegeben), eigene Aktion one-hot (nAkt)]. Keine verborgenen Weltzustaende.
 * Ablauf je Schritt: beginne(obs) -> (Aktion waehlen) -> aktion(a). Lesezugriff auf alle bisherigen Schritte.
 */
public final class Episodenspeicher {
    public final int obsDim, nAkt, f;
    private final double[] d;
    private final int max;
    private int n;

    public Episodenspeicher(int obsDim, int nAkt, int maxSchritte) {
        this.obsDim = obsDim; this.nAkt = nAkt; f = obsDim + nAkt; max = maxSchritte; d = new double[maxSchritte * f];
    }

    public void neu() { java.util.Arrays.fill(d, 0); n = 0; }

    /** Neuer Schritt mit der aktuellen Beobachtung (Aktion noch offen). */
    public void beginne(double[] obs) {
        if (n >= max) throw new IllegalStateException("Episodenspeicher voll");
        System.arraycopy(obs, 0, d, n * f, obsDim); n++;
    }

    /** Traegt die gewaehlte Aktion des letzten Schritts ein. */
    public void aktion(int a) {
        if (n == 0) throw new IllegalStateException("kein Schritt");
        for (int j = 0; j < nAkt; j++) d[(n - 1) * f + obsDim + j] = j == a ? 1 : 0;
    }

    /** Anzahl gespeicherter Schritte (der letzte hat ggf. noch keine Aktion). */
    public int laenge() { return n; }

    /** Merkmal j des Schritts u (0 <= j < obsDim: Beobachtung; danach Aktion one-hot). */
    public double get(int u, int j) {
        if (u < 0 || u >= n) throw new IndexOutOfBoundsException("Schritt " + u);
        return d[u * f + j];
    }

    /** Nur fuer Sensitivitaetsmessungen: Merkmal j des Schritts u ueberschreiben (danach zuruecksetzen). */
    public void setze(int u, int j, double v) {
        if (u < 0 || u >= n) throw new IndexOutOfBoundsException("Schritt " + u);
        d[u * f + j] = v;
    }

    public double obs(int u, int j) { return get(u, j); }

    /** Gewaehlte Aktion von Schritt u, -1 wenn (noch) keine eingetragen. */
    public int aktionVon(int u) {
        for (int j = 0; j < nAkt; j++) if (get(u, obsDim + j) > 0.5) return j;
        return -1;
    }
}
