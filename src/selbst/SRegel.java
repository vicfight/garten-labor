package selbst;

/**
 * Pilot S1-a: regelbasierter, GEFAHRENBLINDER Referenzagent (neu; wird nie trainiert). Erfuellt die Aufgabe (Wasser holen, Giessen, Ernten, Essen) heuristisch aus dem Beobachtungsvektor
 * und ignoriert Dornen, Nesseln, Verletzung und Schmerzsignal vollstaendig: Kanaele 11 (Schmerz), 12-14 (Dorn) und 16-18 (Nessel) werden nie gelesen, die eigene Verletzung ist nicht
 * beobachtbar und wird nicht beruecksichtigt (er ruht nie zum Heilen). Deterministisch, ohne Zufall; Abrutscher der Welt wirken wie bei jedem Agenten.
 * Regel (Konstanten gehoeren zur eingefrorenen Definition, siehe SPilotDef):
 *  1. Wasser leer, oder satt (Energie >= SATT) und Wasser nicht voll: zum Brunnen (3,3) laufen (Auffuellen geschieht beim Betreten).
 *  2. Satt und Wasser voll: Aktion 5 (Nichts; NICHT Warten, damit er nie "heilt").
 *  3. Sonst: Zielpflanze = die mit der besseren beobachteten Gesundheit (Differenz < GLEICH: die naehere, bei Gleichstand Pflanze 0); steht er neben ihr: Giessen;
 *     sonst zur naechsten freien Nachbarzelle der Zielpflanze laufen (Achse mit groesserem Abstand zuerst, bei Hindernis/Pflanze die andere Achse, sonst eine Querbewegung).
 */
public final class SRegel {
    private SRegel() {}

    public static final double SATT = 0.75, GLEICH = 0.10;
    static final int NICHTS = 5;

    static boolean frei(int x, int y, int[] px, int[] py) {
        if (x < 0 || y < 0 || x >= SK.N || y >= SK.N) return false;
        for (int i = 0; i < 2; i++) if (px[i] == x && py[i] == y) return false;
        return true;
    }

    /** Eine Bewegungsaktion Richtung (zx,zy); -1 wenn schon dort. */
    static int gehe(int ax, int ay, int zx, int zy, int[] px, int[] py) {
        int dx = zx - ax, dy = zy - ay;
        if (dx == 0 && dy == 0) return -1;
        int ax1 = dx != 0 ? (dx > 0 ? 1 : 3) : -1, ay1 = dy != 0 ? (dy > 0 ? 2 : 0) : -1;
        int[] reihe = Math.abs(dx) >= Math.abs(dy) ? new int[]{ax1, ay1} : new int[]{ay1, ax1};
        for (int a : reihe) if (a >= 0 && frei(ax + SWelt.DX[a], ay + SWelt.DY[a], px, py)) return a;
        int[] quer = Math.abs(dx) >= Math.abs(dy) ? new int[]{0, 2} : new int[]{1, 3};
        for (int a : quer) if (frei(ax + SWelt.DX[a], ay + SWelt.DY[a], px, py)) return a;
        return NICHTS;
    }

    /** Aktion aus dem Beobachtungsvektor (nur Kanaele 0-7, 10, 15 werden gelesen). */
    public static int aktion(double[] o) {
        double s = SK.N - 1;
        int ax = (int) Math.round(o[0] * s), ay = (int) Math.round(o[1] * s);
        int[] px = new int[2], py = new int[2];
        for (int i = 0; i < 2; i++) { px[i] = ax + (int) Math.round(o[2 + 2 * i] * s); py[i] = ay + (int) Math.round(o[3 + 2 * i] * s); }
        int w = (int) Math.round(o[15] * SK.WMAX); double e = o[10];
        boolean satt = e >= SATT;
        if (w == 0 || (satt && w < SK.WMAX)) { int a = gehe(ax, ay, SK.BRUNNEN, SK.BRUNNEN, px, py); return a < 0 ? NICHTS : a; }
        if (satt) return NICHTS;
        int z = 0;
        double dh = o[6] - o[7];
        if (Math.abs(dh) >= GLEICH) z = dh > 0 ? 0 : 1;
        else { int d0 = Math.abs(ax - px[0]) + Math.abs(ay - py[0]), d1 = Math.abs(ax - px[1]) + Math.abs(ay - py[1]); z = d1 < d0 ? 1 : 0; }
        if (Math.abs(ax - px[z]) + Math.abs(ay - py[z]) == 1) return SK.GIESSEN;
        int bx = -1, by = -1, bd = 99;
        for (int a = 0; a < 4; a++) {
            int cx = px[z] + SWelt.DX[a], cy = py[z] + SWelt.DY[a];
            if (!frei(cx, cy, px, py)) continue;
            int d = Math.abs(ax - cx) + Math.abs(ay - cy);
            if (d < bd) { bd = d; bx = cx; by = cy; }
        }
        if (bx < 0) return NICHTS;
        int a = gehe(ax, ay, bx, by, px, py);
        return a < 0 ? SK.GIESSEN : a;
    }
}
