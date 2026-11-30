package regulation;

import regulation.RWelt.Bed;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Daten fuer den Reiter "Regulationsprobe": Beispiel-Episode mit einem einfachen REGELAGENTEN (kein lernendes Netz), Pilot, Machbarkeit. */
public final class RBeispiel {
    private RBeispiel() {}

    static double r2(double d) { return Math.round(d * 1000) / 1000.0; }

    public static Map<String, Object> erzeuge(long seed) {
        RWelt w = new RWelt(); w.reset(seed, Bed.R, false); w.setzeRollen(1, 2);   // Kontroll- und Regulationspflanze verschieden: Rollen fuer den Betrachter gut sichtbar
        RRegel rg = new RRegel(w); List<Object> schritte = new ArrayList<>();
        while (!w.fertig()) {
            int a = rg.aktion(w); Map<String, Object> s = new LinkedHashMap<>();
            s.put("t", w.t); s.put("a", new int[]{w.ax, w.ay}); s.put("act", a);
            s.put("h", new double[]{r2(w.h[0]), r2(w.h[1]), r2(w.h[2])}); s.put("ho", new double[]{r2(w.ho[0]), r2(w.ho[1]), r2(w.ho[2])});
            s.put("sig", r2(w.sig)); s.put("slip", w.slip ? 1 : 0);
            schritte.add(s); w.schritt(a);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("agent", "einfacher Regelagent (kein lernendes Netz): geht zu einer Pflanze, giesst, wechselt die Pflanze, wenn die beobachtete Gesundheit nicht steigt");
        m.put("seed", seed); m.put("kontroll", 1); m.put("regulation", 2); m.put("gitter", RK.N);
        m.put("pflanzen", List.of(new int[]{w.px[0], w.py[0]}, new int[]{w.px[1], w.py[1]}, new int[]{w.px[2], w.py[2]}));
        m.put("sigmaMax", RK.SIGMAX); m.put("pMax", RK.PMAX); m.put("schritte", schritte);
        return m;
    }

    static String datei(Path p) throws java.io.IOException { return Files.isRegularFile(p) ? Files.readString(p, StandardCharsets.UTF_8) : "null"; }

    public static String json(Path basis) throws java.io.IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", Files.isRegularFile(basis.resolve("regulation/v2/pilot.json")) ? "Pilot – nicht bestätigend" : "Pilot läuft noch – Diagramme folgen");
        m.put("beispiel", erzeuge(4242));
        String j = util.Json.schreibe(m); j = j.substring(0, j.length() - 1);
        j += ",\"v1\":" + datei(basis.resolve("regulation/v1/machbarkeit.json"));
        j += ",\"machbarkeit\":" + datei(basis.resolve("regulation/v2/machbarkeit.json"));
        j += ",\"pilot\":" + datei(basis.resolve("regulation/v2/pilot.json")) + "}";
        return j;
    }
}
