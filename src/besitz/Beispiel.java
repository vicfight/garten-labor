package besitz;

import besitz.BesitzWelt.Bed;

import java.nio.file.*;
import java.util.*;

/** Beispiel-Episode mit einem einfachen REGELAGENTEN (kein lernendes Netz) fuer die Ansicht; heimlicher Tausch bei Takt 70. */
public final class Beispiel {
    private Beispiel() {}

    public static Map<String, Object> erzeuge(long seed) {
        BesitzWelt w = new BesitzWelt();
        w.reset(seed, Bed.B);
        w.maxT = 140;
        final int tausch = 70;
        int ziel = 0, gegossen = 0; double hVor = w.h[0];
        List<Object> schritte = new ArrayList<>();
        while (!w.fertig()) {
            if (w.t == tausch) w.tausche();
            int a = BesitzWelt.WARTEN;
            // Vogel in Reichweite: verscheuchen oder hingehen
            int vb = -1;
            for (int i = 0; i < 2; i++) if (w.vogel[i]) vb = i;
            boolean daneben = Math.abs(w.ax - w.px[ziel]) + Math.abs(w.ay - w.py[ziel]) == 1;
            if (vb >= 0 && Math.abs(w.ax - w.vx[vb]) + Math.abs(w.ay - w.vy[vb]) <= 1) a = BesitzWelt.SCHEUCHEN;
            else if (daneben) {
                a = BesitzWelt.GIESSEN; gegossen++;
                if (gegossen % 4 == 0) { if (w.h[ziel] < hVor + 0.01 && w.h[ziel] < 0.9) { ziel = 1 - ziel; } hVor = w.h[ziel]; }
            } else {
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
            }
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("t", w.t); s.put("a", new int[]{w.ax, w.ay}); s.put("act", a);
            s.put("h", new double[]{r2(w.h[0]), r2(w.h[1])}); s.put("m", new double[]{r2(w.m[0]), r2(w.m[1])});
            s.put("gek", new int[]{w.gek[0] ? 1 : 0, w.gek[1] ? 1 : 0});
            s.put("v", new int[]{w.vogel[0] ? w.vx[0] : -1, w.vogel[0] ? w.vy[0] : -1, w.vogel[1] ? w.vx[1] : -1, w.vogel[1] ? w.vy[1] : -1});
            schritte.add(s);
            w.schritt(a);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("agent", "einfacher Regelagent (kein lernendes Netz): geht zu einer Pflanze, giesst, wechselt die Pflanze, wenn die Gesundheit nicht steigt, scheucht Voegel in Reichweite");
        m.put("seed", seed); m.put("tausch", tausch);
        m.put("pflanzen", List.of(new int[]{w.px[0], w.py[0]}, new int[]{w.px[1], w.py[1]}));
        m.put("gitter", Konfig.N);
        m.put("schritte", schritte);
        return m;
    }

    static boolean frei(BesitzWelt w, int x, int y) {
        if (x < 0 || y < 0 || x >= Konfig.N || y >= Konfig.N) return false;
        for (int i = 0; i < 2; i++) if (w.px[i] == x && w.py[i] == y) return false;
        return true;
    }

    static double r2(double d) { return Math.round(d * 1000) / 1000.0; }

    /** JSON fuer Ansicht und Export: Beispiel, Versuch 1 und Versuch 2 (je null oder Pilotdaten). */
    public static String json(Path basis) throws java.io.IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        Path p1 = basis.resolve("besitz/v1/pilot.json"), p2 = basis.resolve("besitz/v2/pilot.json");
        m.put("status", Files.isRegularFile(p2) ? "Pilot – nicht bestätigend" : Files.isRegularFile(p1) ? "Pilot – nicht bestätigend (Versuch 1 abgebrochen)" : "Vorschau – noch keine Messdaten");
        Konfig.setze(1, 5);
        m.put("beispiel", erzeuge(4242));
        String j = util.Json.schreibe(m);
        j = j.substring(0, j.length() - 1);
        j += ",\"v1\":" + (Files.isRegularFile(p1) ? Files.readString(p1, java.nio.charset.StandardCharsets.UTF_8) : "null");
        j += ",\"v2\":" + (Files.isRegularFile(p2) ? Files.readString(p2, java.nio.charset.StandardCharsets.UTF_8) : "null");
        Path mb = basis.resolve("besitz/v2/machbarkeit.json");
        j += ",\"machbarkeit\":" + (Files.isRegularFile(mb) ? Files.readString(mb, java.nio.charset.StandardCharsets.UTF_8) : "null") + "}";
        return j;
    }
}
