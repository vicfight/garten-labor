package util;

/**
 * Allgemeine Gedaechtnisspuren (Version 4): je Merkmal f (beobachtete Merkmale + eigene letzte Aktion als One-hot) drei exponentiell abklingende
 * Mittelwerte mit Zeitkonstanten 4, 16, 48 Takte (vorab fest) plus die letzten 4 Takte roh plus der aktuelle Takt. Nichts Aufgabenspezifisches.
 * Ausgabe: [aktuell (F), roh t-1..t-4 (4F), Spuren tau 4, 16, 48 (3F)].
 */
public final class Spuren {
    public static final int ROH = 4; public static final double[] TAU = {4, 16, 48};
    public final int obsDim, nAkt, f, dim;
    public final double[] cur, raw, tr;
    private boolean gestartet;

    public Spuren(int obsDim, int nAkt) {
        this.obsDim = obsDim; this.nAkt = nAkt; f = obsDim + nAkt; dim = f * (1 + ROH + TAU.length);
        cur = new double[f]; raw = new double[ROH * f]; tr = new double[TAU.length * f];
    }

    public static int dim(int obsDim, int nAkt) { return (obsDim + nAkt) * (1 + ROH + TAU.length); }

    public void neu() { gestartet = false; }

    private void start(double[] obs) {
        java.util.Arrays.fill(cur, 0); System.arraycopy(obs, 0, cur, 0, obsDim);
        java.util.Arrays.fill(raw, 0);
        for (int k = 0; k < TAU.length; k++) System.arraycopy(cur, 0, tr, k * f, f);
        gestartet = true;
    }

    /** Schreibt den Eingang in out (Laenge dim). Beim ersten Aufruf je Episode wird der Zustand aus obs gestartet. */
    public void phi(double[] obs, double[] out) {
        if (!gestartet) start(obs);
        System.arraycopy(cur, 0, out, 0, f); System.arraycopy(raw, 0, out, f, raw.length); System.arraycopy(tr, 0, out, f + raw.length, tr.length);
    }

    /** Nach einem Takt: Aktion a fuehrte zur Beobachtung obsNeu. */
    public void schiebe(double[] obsAlt, int a, double[] obsNeu) {
        if (!gestartet) start(obsAlt);
        System.arraycopy(raw, 0, raw, f, (ROH - 1) * f); System.arraycopy(cur, 0, raw, 0, f);
        java.util.Arrays.fill(cur, 0); System.arraycopy(obsNeu, 0, cur, 0, obsDim); cur[obsDim + a] = 1;
        for (int k = 0; k < TAU.length; k++) { double al = 1 - StrictMath.exp(-1.0 / TAU[k]); for (int i = 0; i < f; i++) tr[k * f + i] += al * (cur[i] - tr[k * f + i]); }
    }
}
