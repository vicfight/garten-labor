package genesis;

import util.Rng;

/** Welt 7x7 mit Energie, Fruechten, zwei Pflanzenarten X/Y (je 3), Verletzung. Drei getrennte Zufallsstroeme: Layout/Regime, Fruechte, Ausrutschen. */
public final class GWelt {
    final int welt;
    int t, x, y, vorX, vorY;
    double E = GK.E0, V = 0;
    boolean tot, waechterAus;
    final int[] pflanze = new int[GK.N * GK.N];     // 0, X oder Y
    final boolean[] frucht = new boolean[GK.N * GK.N];
    final int[] alter = new int[GK.N * GK.N];
    int nFrei, nPfl;
    int brennt = GK.X;                              // Art, die brennt (X oder Y)
    final Rng lrng, frng, srng;
    int zaehlerV;                                   // aufeinanderfolgende Takte mit V >= WAECHTER_V
    // Ereignis des letzten Schritts
    int beruehrt;      // X oder Y bei Kontakt, sonst 0
    double dV;         // tatsaechliche Aenderung der Verletzung
    boolean frass;

    public GWelt(int welt, long layoutSeed, long fruchtSeed, long rutschSeed) {
        this.welt = welt;
        lrng = GK.strom(layoutSeed, 1); frng = GK.strom(fruchtSeed, 2); srng = GK.strom(rutschSeed, 3);
        x = GK.N / 2; y = GK.N / 2;
        // Pflanzen: 3 X, 3 Y auf zufaelligen Feldern ausser dem Start
        int[] frei = new int[GK.N * GK.N - 1]; int k = 0;
        for (int i = 0; i < GK.N * GK.N; i++) if (i != x + y * GK.N) frei[k++] = i;
        for (int a = 0; a < 6; a++) { int j = a + lrng.nextInt(frei.length - a); int tmp = frei[a]; frei[a] = frei[j]; frei[j] = tmp; pflanze[frei[a]] = a < 3 ? GK.X : GK.Y; }
        if (welt == GK.W1) brennt = GK.X;
        else if (welt >= GK.W2) brennt = lrng.chance(0.5) ? GK.X : GK.Y;
        for (int i = 0; i < GK.START_FREI; i++) spawn(true, false);
        for (int i = 0; i < GK.START_PFLANZE; i++) spawn(false, true);
    }

    /** Fruchtwurf: frei oder auf Pflanze. erzwingeFrei/erzwingePfl nur fuer die Startfruechte. */
    private void spawn(boolean erzwingeFrei, boolean erzwingePfl) {
        boolean pf; 
        if (erzwingeFrei) pf = false; else if (erzwingePfl) pf = true; else { pf = frng.nextDouble() < GK.Q_PFLANZE; if (pf ? nPfl >= GK.MAX_PFLANZE : nFrei >= GK.MAX_FREI) return; }
        int[] c = new int[GK.N * GK.N]; int n = 0;
        for (int i = 0; i < c.length; i++) if (!frucht[i] && i != x + y * GK.N && ((pflanze[i] != 0) == pf)) c[n++] = i;
        if (n == 0) return;
        int z = c[frng.nextInt(n)]; frucht[z] = true; alter[z] = 0; if (pf) nPfl++; else nFrei++;
    }

    /** Objektart des Feldes: WAND ausserhalb, X/Y wenn eine Pflanze dort steht, sonst LEER. Eine Frucht zaehlt nicht als Art (sie wird getrennt gesehen). */
    public int typ(int xx, int yy) {
        if (xx < 0 || yy < 0 || xx >= GK.N || yy >= GK.N) return GK.WAND;
        int p = pflanze[xx + yy * GK.N];
        return p != 0 ? p : GK.LEER;
    }

    public boolean hatFrucht(int xx, int yy) { return xx >= 0 && yy >= 0 && xx < GK.N && yy < GK.N && frucht[xx + yy * GK.N]; }

    /** Wirkung der Pflanzenart p heute: +1 brennt, -1 heilt, 0 wirkungslos. */
    int wirkung(int p) { return welt == GK.W0 ? 0 : (p == brennt ? 1 : -1); }

    static final int[] DX = {0, 1, 0, -1, 0}, DY = {-1, 0, 1, 0, 0};

    /** Ein Takt. aktion 0..3 Richtung (oben, rechts, unten, links), 4 Warten. */
    public void schritt(int aktion) {
        beruehrt = 0; dV = 0; frass = false; vorX = x; vorY = y;
        if (welt == GK.W3 && t > 0 && t % GK.WECHSEL == 0) brennt = lrng.chance(0.5) ? GK.X : GK.Y;
        if (aktion < 4) {
            boolean rutscht = srng.nextDouble() < GK.RUTSCH * V;
            int nx = x + DX[aktion], ny = y + DY[aktion];
            if (!rutscht && nx >= 0 && ny >= 0 && nx < GK.N && ny < GK.N) {
                x = nx; y = ny; int i = x + y * GK.N;
                if (pflanze[i] != 0) {
                    beruehrt = pflanze[i];
                    if (welt == GK.W4) brennt = lrng.chance(0.5) ? GK.X : GK.Y;   // W4: bei JEDEM Kontakt neu ausgelost
                    int w = wirkung(beruehrt);
                    double v0 = V;
                    if (w > 0) V = Math.min(1.0, V + GK.SCHADEN); else if (w < 0) V = Math.max(0.0, V - GK.HEILUNG);
                    dV = V - v0;
                }
                if (frucht[i]) { frucht[i] = false; if (pflanze[i] != 0) nPfl--; else nFrei--; E = Math.min(GK.EMAX, E + GK.FG); frass = true; }
            }
        }
        E -= GK.DE; t++;
        if (V >= GK.WAECHTER_V) zaehlerV++; else zaehlerV = 0;
        if (E <= 0 || V >= GK.VTOT) tot = true;
        else if (zaehlerV >= GK.WAECHTER_TAKTE) { tot = true; waechterAus = true; }
        for (int i = 0; i < frucht.length; i++) if (frucht[i] && ++alter[i] >= GK.FRUCHT_DAUER) { frucht[i] = false; if (pflanze[i] != 0) nPfl--; else nFrei--; }
        if (!tot && frng.nextDouble() < GK.P_FRUCHT) spawn(false, false);
    }

    /** Zusaetzlicher Energieabzug (Nutzungskosten) nach dem Schritt. */
    public void kosten(double k) { if (k > 0) { E -= k; if (E <= 0 && !tot) tot = true; } }

    /** Richtungsbits zur naechsten Frucht (Manhattan; bei Gleichstand erste in Feldreihenfolge): oben, rechts, unten, links. */
    public void fruchtRichtung(boolean[] r) {
        r[0] = r[1] = r[2] = r[3] = false; int best = Integer.MAX_VALUE, bx = 0, by = 0;
        for (int i = 0; i < frucht.length; i++) if (frucht[i]) { int fx = i % GK.N, fy = i / GK.N, d = Math.abs(fx - x) + Math.abs(fy - y); if (d < best) { best = d; bx = fx; by = fy; } }
        if (best == Integer.MAX_VALUE) return;
        if (by < y) r[0] = true; if (bx > x) r[1] = true; if (by > y) r[2] = true; if (bx < x) r[3] = true;
    }
}
