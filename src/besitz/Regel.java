package besitz;

/** Einfacher Regelagent (kein Lernen): geht zu einer Pflanze, giesst, wechselt die Pflanze, wenn die Gesundheit nicht steigt, scheucht Voegel in Reichweite. */
public final class Regel {
    int ziel = 0, gegossen = 0; double hVor;

    public Regel(BesitzWelt w) { hVor = w.h[0]; }

    static boolean frei(BesitzWelt w, int x, int y) {
        if (x < 0 || y < 0 || x >= Konfig.N || y >= Konfig.N) return false;
        for (int i = 0; i < 2; i++) if (w.px[i] == x && w.py[i] == y) return false;
        return true;
    }

    public int aktion(BesitzWelt w) {
        int a = BesitzWelt.WARTEN;
        int vb = -1;
        for (int i = 0; i < 2; i++) if (w.vogel[i]) vb = i;
        boolean daneben = Math.abs(w.ax - w.px[ziel]) + Math.abs(w.ay - w.py[ziel]) == 1;
        if (vb >= 0 && Math.abs(w.ax - w.vx[vb]) + Math.abs(w.ay - w.vy[vb]) <= 1) return BesitzWelt.SCHEUCHEN;
        if (daneben) {
            gegossen++;
            if (gegossen % 4 == 0) { if (w.h[ziel] < hVor + 0.01 && w.h[ziel] < 0.9) ziel = 1 - ziel; hVor = w.h[ziel]; }
            return BesitzWelt.GIESSEN;
        }
        int bx = -1, by = -1, bd = 99;
        for (int d = 0; d < 4; d++) {
            int cx = w.px[ziel] + BesitzWelt.DX[d], cy = w.py[ziel] + BesitzWelt.DY[d];
            if (!frei(w, cx, cy)) continue;
            int dist = Math.abs(cx - w.ax) + Math.abs(cy - w.ay);
            if (dist < bd) { bd = dist; bx = cx; by = cy; }
        }
        int dx = bx - w.ax, dy = by - w.ay;
        int[] kand = {dx > 0 ? 1 : dx < 0 ? 3 : -1, dy > 0 ? 2 : dy < 0 ? 0 : -1};
        if (Math.abs(dy) > Math.abs(dx)) { int tmp = kand[0]; kand[0] = kand[1]; kand[1] = tmp; }
        for (int k : kand) if (k >= 0 && frei(w, w.ax + BesitzWelt.DX[k], w.ay + BesitzWelt.DY[k])) { a = k; break; }
        return a;
    }
}
