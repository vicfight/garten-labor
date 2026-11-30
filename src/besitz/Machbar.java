package besitz;

import besitz.BesitzWelt.Bed;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Versuch 2, vor dem Training: Konstanten, Machbarkeitstest (statistischer Algorithmus auf demselben Fenster), Fensterwahl. */
public final class Machbar {
    private Machbar() {}

    public static final int[] FENSTER = {4, 12, 24, 48};
    public static final double SCHWELLE = 0.90;
    static final long SEED = 810000L;

    public static int main(Path basis, String[] a) throws Exception {
        Konfig.setze(2, 5);
        String modus = BesitzMain.arg(a, "--v2", "");
        switch (modus) {
            case "konstanten" -> konstanten();
            case "machbar" -> machbar(basis);
            case "fensterwahl" -> fensterwahl(basis);
            case "pilot" -> { Konfig.setze(2, gewaehltesFenster(basis)); Pilot.SEED0 = 3000; Pilot.M3 = false; return Pilot.main(basis, a); }
            case "messung" -> {
                Konfig.setze(2, gewaehltesFenster(basis));
                Path kf = basis.resolve("besitz/v2/kriterien.json"), ps = basis.resolve("besitz/v2/PRUEFSUMME.txt");
                byte[] kb = Files.readAllBytes(kf);
                if (!Files.isRegularFile(ps) || !Files.readString(ps).trim().startsWith(Json.sha256(kb))) { System.out.println("ABBRUCH: Pruefsumme der Kriterien stimmt nicht"); return 1; }
                Pilot.KRIT = Json.obj(Json.lies(new String(kb, StandardCharsets.UTF_8))); Pilot.KRIT.put("_sha", Json.sha256(kb));
                Agent.Lern l = new Agent.Lern(); l.episoden = Konfig.TRAIN_MAX_V2;
                if (!Pilot.konfigHash(l).equals(Pilot.KRIT.get("konfigPruefsumme"))) { System.out.println("ABBRUCH: Konfiguration stimmt nicht mit den eingefrorenen Kriterien ueberein"); return 1; }
                Pilot.LAUF = Integer.parseInt(BesitzMain.arg(a, "--lauf", "1")); Pilot.MESSUNG = true; Pilot.M3 = false;
                Path ausg = basis.resolve("besitz/v2/ergebnis-lauf" + Pilot.LAUF + ".json");
                if (Files.exists(ausg) && !Arrays.asList(a).contains("--neustart")) { System.out.println("ABBRUCH: " + ausg + " existiert; jeder Lauf genau einmal"); return 1; }
                return Pilot.main(basis, a);
            }
            case "konfighash" -> { Konfig.setze(2, gewaehltesFenster(basis)); Agent.Lern l = new Agent.Lern(); l.episoden = Konfig.TRAIN_MAX_V2; System.out.println(Pilot.konfigHash(l)); }
            case "gesamt" -> { return gesamt(basis); }
            case "power" -> { return Krit.power(basis, a); }
            case "entwicklung" -> { Konfig.setze(2, gewaehltesFenster(basis)); return Entwicklung.main(basis, a); }
            default -> { System.out.println("--v2 konstanten|machbar|fensterwahl|entwicklung|pilot"); return 1; }
        }
        return 0;
    }

    public static int gewaehltesFenster(Path basis) throws Exception {
        Map<String, Object> o = Json.obj(Json.lies(Files.readString(basis.resolve("besitz/v2/machbarkeit.json"), StandardCharsets.UTF_8)));
        return ((Number) o.get("gewaehlt")).intValue();
    }

    static void konstanten() {
        BesitzWelt w = new BesitzWelt();
        double s = 0, q = 0, n = 0;
        for (int e = 0; e < 300; e++) {
            w.reset(SEED + e, Bed.B); Regel r = new Regel(w);
            while (!w.fertig()) { w.schritt(r.aktion(w)); for (int i = 0; i < 2; i++) if (w.gek[i]) { s += w.m[i]; q += w.m[i] * w.m[i]; n++; } }
        }
        double mw = s / n, sd = Math.sqrt(q / n - mw * mw);
        Rng z = new Rng(99); double d = 0; long c = 0;
        for (int e = 0; e < 300; e++) { w.reset(SEED + 5000 + e, Bed.B); while (!w.fertig()) { w.schritt(z.nextInt(Konfig.AKTIONEN)); d += Math.abs(w.dH[0]) + Math.abs(w.dH[1]); c += 2; } }
        System.out.printf("Regelagent, gekoppelte Pflanze: Feuchte Mittel %.3f, SD %.3f | Zufallsagent: typische |dH| %.4f (mit den aktuellen Konstanten MU=%.2f SD=%.2f)%n", mw, sd, d / c, Konfig.MU, Konfig.SD);
    }

    /** Eine Beobachtungsfenster-Statistik je Plant: Gesundheitsaenderung nach eigenem Giessen daneben minus sonstige Aenderung. */
    static int klassifiziere(boolean[][] giess, double[][] dh, int t, int K, Rng r, boolean[] evidenz) {
        double[] sc = new double[2]; boolean[] has = new boolean[2];
        for (int i = 0; i < 2; i++) {
            double sw = 0, so = 0; int nw = 0, no = 0;
            for (int u = Math.max(0, t - K); u < t; u++) { if (giess[i][u]) { sw += dh[i][u]; nw++; } else { so += dh[i][u]; no++; } }
            if (nw > 0) { has[i] = true; sc[i] = sw / nw - (no > 0 ? so / no : 0); }
        }
        evidenz[0] = has[0] || has[1];
        if (sc[0] > sc[1]) return 0;
        if (sc[1] > sc[0]) return 1;
        return r.nextInt(2);
    }

    static Map<String, Object> test(boolean regel, int K, int episoden) {
        BesitzWelt w = new BesitzWelt(); Rng zr = new Rng(5), cr = new Rng(6);
        int L = Konfig.T; int ok = 0, n = 0, ev = 0;
        for (int e = 0; e < episoden; e++) {
            w.reset(SEED + 20000 + e, Bed.B); w.setzeEtikett(e & 1);
            Regel rg = new Regel(w);
            boolean[][] giess = new boolean[2][L]; double[][] dh = new double[2][L];
            boolean[] evi = new boolean[1];
            while (!w.fertig()) {
                int t = w.t;
                if (w.daneben(0) || w.daneben(1)) {
                    int c = klassifiziere(giess, dh, t, K, cr, evi);
                    n++; if (c == w.etikett) ok++; if (evi[0]) ev++;
                }
                int a = regel ? rg.aktion(w) : zr.nextInt(Konfig.AKTIONEN);
                for (int i = 0; i < 2; i++) giess[i][t] = a == BesitzWelt.GIESSEN && w.daneben(i);
                w.schritt(a);
                dh[0][t] = w.dH[0]; dh[1][t] = w.dH[1];
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("trefferquote", ok / (double) n); m.put("anteilMitEvidenz", ev / (double) n); m.put("zustaende", n);
        return m;
    }

    static void machbar(Path basis) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schwelle", SCHWELLE); out.put("fenster", FENSTER);
        Map<String, Object> reg = new LinkedHashMap<>(), zuf = new LinkedHashMap<>();
        boolean ok = false;
        for (int K : FENSTER) {
            Map<String, Object> r = test(true, K, 400), z = test(false, K, 400);
            reg.put("" + K, r); zuf.put("" + K, z);
            System.out.printf("Fenster %2d: Regelagent %.3f (Evidenz %.2f) | Zufallsagent %.3f (Evidenz %.2f)%n", K, r.get("trefferquote"), r.get("anteilMitEvidenz"), z.get("trefferquote"), z.get("anteilMitEvidenz"));
            if ((Double) r.get("trefferquote") >= SCHWELLE) ok = true;
        }
        out.put("regel", reg); out.put("zufall", zuf); out.put("bestanden", ok);
        out.put("urteil", ok ? "Machbarkeit gegeben: mindestens eine Fensterlaenge erreicht beim Regelagenten >= 90 %." : "NICHT machbar: keine Fensterlaenge erreicht beim Regelagenten 90 %; Training unterbleibt.");
        out.put("konfig", Konfig.beschreibung());
        Files.createDirectories(basis.resolve("besitz/v2"));
        Files.writeString(basis.resolve("besitz/v2/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
    }

    /** Vorwaertsmodell allein (ueberwacht) auf Daten eines gemischten Verhaltens (Regelagent mit 30 % Zufallsaktionen); Fehler auf zurueckgehaltenen Episoden. */
    static double fehler(int K, int nTrain, int nTest) {
        Konfig.setze(2, K);
        Agent.Lern l = new Agent.Lern();
        Agent ag = new Agent(1010, l);
        BesitzWelt w = new BesitzWelt(); Rng zr = new Rng(11);
        double[] obs = new double[Konfig.OBS], obs2 = new double[Konfig.OBS], pv = new double[2];
        double se = 0, sv = 0;
        for (int e = 0; e < nTrain + nTest; e++) {
            boolean test = e >= nTrain;
            w.reset(SEED + 40000 + e, Bed.B); Regel rg = new Regel(w); ag.neueEpisode();
            while (!w.fertig()) {
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                int a = zr.chance(0.3) ? zr.nextInt(Konfig.AKTIONEN) : rg.aktion(w);
                if (test) ag.vorhersage(phi, a, pv);
                w.schritt(a); w.beobachte(obs2);
                if (test) for (int i = 0; i < 2; i++) { double y = w.dH[i] * l.vwSkala; se += (pv[i] - y) * (pv[i] - y); sv += y * y; }
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, false, !test, null);
            }
        }
        return se / sv;
    }

    static void fensterwahl(Path basis) throws Exception {
        Path f = basis.resolve("besitz/v2/machbarkeit.json");
        Map<String, Object> out = Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)));
        Map<String, Object> fe = new LinkedHashMap<>();
        double best = Double.MAX_VALUE;
        for (int K : FENSTER) {
            long t0 = System.nanoTime();
            double e = fehler(K, 4000, 800);
            fe.put("" + K, e);
            System.out.printf("Fenster %2d: relativer Vorhersagefehler (zurueckgehalten) %.4f  (%.0f s)%n", K, e, (System.nanoTime() - t0) / 1e9);
        }
        // Regel (vorab festgelegt): unter den Fenstern mit Machbarkeit >= 90 % (Regelagent) das mit dem kleinsten Fehler; liegt ein kuerzeres Fenster
        // innerhalb von 2 % (relativ) des besten, gewinnt das kuerzeste davon. Nie nach Z, M1 oder M2.
        for (int K : FENSTER) if (Json.obj(Json.obj(out.get("regel")).get("" + K)).get("trefferquote") instanceof Number q && q.doubleValue() >= SCHWELLE) best = Math.min(best, ((Number) fe.get("" + K)).doubleValue());
        int gew = -1;
        for (int K : FENSTER) if (Json.obj(Json.obj(out.get("regel")).get("" + K)).get("trefferquote") instanceof Number q && q.doubleValue() >= SCHWELLE && ((Number) fe.get("" + K)).doubleValue() <= best * 1.02 && gew < 0) gew = K;
        out.put("fehler", fe); out.put("gewaehlt", gew);
        out.put("auswahlregel", "Unter den Fenstern mit Machbarkeit >= 90 % (Regelagent): kleinster zurueckgehaltener Vorhersagefehler des Vorwaertsmodells; liegt ein kuerzeres Fenster innerhalb von 2 % (relativ) des besten, wird das kuerzeste davon gewaehlt. Nicht nach Z, M1 oder M2.");
        Files.writeString(f, Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println("Gewaehlt: Fenster " + gew);
    }

    static int gesamt(Path basis) throws Exception {
        boolean alle = true; Map<String, Object> g = new LinkedHashMap<>();
        for (int l = 1; l <= 2; l++) {
            Map<String, Object> e = Json.obj(Json.lies(Files.readString(basis.resolve("besitz/v2/ergebnis-lauf" + l + ".json"), StandardCharsets.UTF_8)));
            boolean ok = (Boolean) Json.obj(e.get("urteile")).get("haltepunktDiesesLaufs");
            g.put("lauf" + l, ok); alle &= ok;
        }
        g.put("urteil", "HALTEPUNKT 'Kontrollierbarkeit gelernt' (Versuch 2): " + (alle ? "BESTANDEN" : "NICHT BESTANDEN"));
        Files.writeString(basis.resolve("besitz/v2/gesamturteil.json"), Json.schreibe(g), StandardCharsets.UTF_8);
        System.out.println(g.get("urteil"));
        return 0;
    }
}
