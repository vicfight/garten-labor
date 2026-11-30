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
        Regel regel = new Regel(w);
        List<Object> schritte = new ArrayList<>();
        while (!w.fertig()) {
            if (w.t == tausch) w.tausche();
            int a = regel.aktion(w);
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

    static double r2(double d) { return Math.round(d * 1000) / 1000.0; }

    /** JSON fuer Ansicht und Export: Beispiel, Versuch 1 und Versuch 2 (je null oder Pilotdaten). */
    public static String json(Path basis) throws java.io.IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        Path p1 = basis.resolve("besitz/v1/pilot.json"), p2 = basis.resolve("besitz/v2/pilot.json");
        m.put("status", Files.isRegularFile(basis.resolve("besitz/v2/gesamturteil.json")) ? "Versuch 2 – Messläufe abgeschlossen" : Files.isRegularFile(p2) ? "Pilot – nicht bestätigend" : Files.isRegularFile(p1) ? "Pilot – nicht bestätigend (Versuch 1 abgebrochen)" : "Vorschau – noch keine Messdaten");
        Konfig.setze(1, 5);
        m.put("beispiel", erzeuge(4242));
        String j = util.Json.schreibe(m);
        j = j.substring(0, j.length() - 1);
        j += ",\"v1\":" + (Files.isRegularFile(p1) ? Files.readString(p1, java.nio.charset.StandardCharsets.UTF_8) : "null");
        j += ",\"v2\":" + (Files.isRegularFile(p2) ? Files.readString(p2, java.nio.charset.StandardCharsets.UTF_8) : "null");
        for (int l = 1; l <= 2; l++) { Path pl = basis.resolve("besitz/v2/ergebnis-lauf" + l + ".json"); j += ",\"lauf" + l + "\":" + (Files.isRegularFile(pl) ? Files.readString(pl, java.nio.charset.StandardCharsets.UTF_8) : "null"); }
        Path pg = basis.resolve("besitz/v2/gesamturteil.json");
        j += ",\"gesamt\":" + (Files.isRegularFile(pg) ? Files.readString(pg, java.nio.charset.StandardCharsets.UTF_8) : "null");
        Path mb = basis.resolve("besitz/v2/machbarkeit.json");
        j += ",\"machbarkeit\":" + (Files.isRegularFile(mb) ? Files.readString(mb, java.nio.charset.StandardCharsets.UTF_8) : "null") + "}";
        return j;
    }
}
