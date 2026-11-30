package regulation;

/** Einfacher Regelagent (kein Lernen) fuer drei Pflanzen: geht zu einer Pflanze, giesst, wechselt zur naechsten, wenn die beobachtete Gesundheit nicht steigt. */
public final class RRegel {
    int ziel = 0, gegossen = 0; double hVor;

    public RRegel(RWelt w) { hVor = w.ho[0]; }

    static boolean frei(RWelt w, int x, int y) {
        if (x < 0 || y < 0 || x >= RK.N || y >= RK.N) return false;
        for (int i = 0; i < RK.NPL; i++) if (w.px[i] == x && w.py[i] == y) return false;
        return true;
    }

    public int aktion(RWelt w) {
        if (w.daneben(ziel)) {
            gegossen++;
            if (gegossen % 4 == 0) { if (w.ho[ziel] < hVor + 0.01 && w.ho[ziel] < 0.9) { ziel = (ziel + 1) % RK.NPL; } hVor = w.ho[ziel]; }
            return RK.GIESSEN;
        }
        int bx = -1, by = -1, bd = 99;
        for (int d = 0; d < 4; d++) {
            int cx = w.px[ziel] + RWelt.DX[d], cy = w.py[ziel] + RWelt.DY[d];
            if (!frei(w, cx, cy)) continue;
            int dist = Math.abs(cx - w.ax) + Math.abs(cy - w.ay);
            if (dist < bd) { bd = dist; bx = cx; by = cy; }
        }
        int dx = bx - w.ax, dy = by - w.ay, a = RK.WARTEN;
        int[] kand = {dx > 0 ? 1 : dx < 0 ? 3 : -1, dy > 0 ? 2 : dy < 0 ? 0 : -1};
        if (Math.abs(dy) > Math.abs(dx)) { int tmp = kand[0]; kand[0] = kand[1]; kand[1] = tmp; }
        for (int k : kand) if (k >= 0 && frei(w, w.ax + RWelt.DX[k], w.ay + RWelt.DY[k])) { a = k; break; }
        return a;
    }
}
