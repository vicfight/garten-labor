package besitz;

import besitz.BesitzWelt.Bed;
import util.Rng;

import java.util.Arrays;
import java.util.Map;
import java.util.function.BiConsumer;

public final class BesitzTests {
    private BesitzTests() {}

    static long[] lauf(long seed, Bed b, int n, long aSeed) {
        BesitzWelt w = new BesitzWelt(); w.reset(seed, b);
        Rng r = new Rng(aSeed);
        for (int i = 0; i < n; i++) w.schritt(r.nextInt(Konfig.AKTIONEN));
        return w.speichern();
    }

    public static void welt(BiConsumer<Boolean, String> check) {
        check.accept(Arrays.equals(lauf(5, Bed.B, 60, 1), lauf(5, Bed.B, 60, 1)), "Kontrollierbarkeit: gleicher Seed -> gleicher Zustand");
        check.accept(!Arrays.equals(lauf(5, Bed.B, 60, 1), lauf(6, Bed.B, 60, 1)), "Kontrollierbarkeit: anderer Seed -> anderer Zustand");
        // Snapshot
        BesitzWelt a = new BesitzWelt(); a.reset(11, Bed.B);
        Rng r = new Rng(3);
        for (int i = 0; i < 25; i++) a.schritt(r.nextInt(7));
        long[] s = a.speichern();
        int[] folge = new int[30]; for (int i = 0; i < 30; i++) folge[i] = r.nextInt(7);
        for (int x : folge) a.schritt(x);
        BesitzWelt c = new BesitzWelt(); c.laden(s);
        for (int x : folge) c.schritt(x);
        check.accept(Arrays.equals(a.speichern(), c.speichern()), "Kontrollierbarkeit: Snapshot (inkl. RNG) wiederherstellbar, Fortsetzung bitgleich");
        // Beobachtung ohne Feuchte, ohne Kopplung
        BesitzWelt w1 = new BesitzWelt(); w1.reset(21, Bed.B);
        BesitzWelt w2 = new BesitzWelt(); w2.kopiereVon(w1);
        w2.gek[0] = !w2.gek[0]; w2.gek[1] = !w2.gek[1]; w2.m[0] = 0.01; w2.m[1] = 0.99; w2.etikett = 1 - w1.etikett;
        double[] o1 = new double[Konfig.OBS], o2 = new double[Konfig.OBS];
        w1.beobachte(o1); w2.beobachte(o2);
        check.accept(Arrays.equals(o1, o2) && o1.length == 14, "Kontrollierbarkeit: Beobachtung enthaelt weder Feuchte noch Kopplung");
        // Kopplung wirkt nur auf die gekoppelte Pflanze
        for (int sicht = 0; sicht < 2; sicht++) {
            BesitzWelt g = new BesitzWelt(); g.reset(31, Bed.B);
            g.det = true; g.px[0] = 3; g.py[0] = 3; g.px[1] = 3; g.py[1] = 0; g.ax = 3; g.ay = 3 - 1 + 0; // neben Pflanze 0
            g.vogel[0] = g.vogel[1] = false;
            g.gek[0] = sicht == 0; g.gek[1] = sicht != 0; g.m[0] = g.m[1] = 0.5;
            // Agent neben beiden Pflanzen: Pflanze 1 bei (3,0), Agent bei (3,1) ist auch neben Pflanze 1? (3,1)-(3,0)=1 ja; Pflanze 0 bei (3,3): Abstand 2 -> setze Pflanze 0 auf (3,2)
            g.px[0] = 3; g.py[0] = 2; g.ax = 3; g.ay = 1;
            BesitzWelt g2 = new BesitzWelt(); g2.kopiereVon(g);
            g.schritt(BesitzWelt.GIESSEN); g2.schritt(BesitzWelt.WARTEN);
            int ge = sicht == 0 ? 0 : 1, un = 1 - ge;
            check.accept(g.m[ge] > g2.m[ge] + 0.29 && g.m[un] == g2.m[un], "Kontrollierbarkeit: Giessen wirkt nur auf die gekoppelte Pflanze (" + sicht + ")");
        }
        // Ungekoppelte Pflanze: Giessen aendert ihren Zufallsprozess nicht (gleiche Zufallszahlen)
        BesitzWelt u1 = new BesitzWelt(); u1.reset(41, Bed.K1);
        BesitzWelt u2 = new BesitzWelt(); u2.kopiereVon(u1);
        u1.px[0] = 3; u1.py[0] = 3; u1.ax = 3; u1.ay = 4; u2.px[0] = 3; u2.py[0] = 3; u2.ax = 3; u2.ay = 4;
        boolean gleich = true;
        for (int i = 0; i < 50; i++) { u1.schritt(BesitzWelt.GIESSEN); u2.schritt(BesitzWelt.WARTEN); gleich &= u1.m[0] == u2.m[0] && u1.m[1] == u2.m[1]; }
        check.accept(gleich, "Kontrollierbarkeit: Giessen aendert die Feuchte ungekoppelter Pflanzen nicht");
        // Statistik der ungekoppelten Pflanze
        BesitzWelt st = new BesitzWelt(); st.reset(51, Bed.K1);
        double s1 = 0, s2 = 0; int n = 0;
        for (int i = 0; i < 200000; i++) { st.schritt(BesitzWelt.WARTEN); if (i > 100) { s1 += st.m[0]; s2 += st.m[0] * st.m[0]; n++; } if (st.fertig()) st.t = 0; }
        double mw = s1 / n, sd = Math.sqrt(s2 / n - mw * mw);
        check.accept(Math.abs(mw - Konfig.MU) < 0.05 && sd > 0.22 && sd < 0.36, String.format("Kontrollierbarkeit: Statistik der ungekoppelten Pflanze passt (Mittel %.3f, SD %.3f)", mw, sd));
        // Voegel: Schaden und Scheuchen fuer beide Pflanzen gleich
        for (int i = 0; i < 2; i++) {
            BesitzWelt v = new BesitzWelt(); v.szene(true, 0, Bed.K1, 0, 0.8, 1, true);
            v.vogel[1 - i] = false;
            for (int k = 0; k < 3; k++) v.schritt(BesitzWelt.WARTEN);
            check.accept(v.h[i] < v.h[1 - i] - 0.3, "Kontrollierbarkeit: Vogel senkt die Gesundheit seiner Pflanze (" + i + ")");
            BesitzWelt q = new BesitzWelt(); q.szene(true, 0, Bed.K1, 0, 0.8, 1, true);
            q.vogel[1 - i] = false; q.ax = q.vx[i]; q.ay = q.vy[i] + 1;
            q.schritt(BesitzWelt.SCHEUCHEN);
            check.accept(!q.vogel[i] && q.verscheucht == 1, "Kontrollierbarkeit: Verscheuchen wirkt neben dem Vogel (" + i + ")");
        }
        BesitzWelt sc = new BesitzWelt(); sc.szene(true, 0, Bed.B, 0, 0.8, 1, true);
        check.accept(Planer.suche(sc, 5)[3] == 1, "Kontrollierbarkeit: Szene mit zwei Voegeln - kein Plan verscheucht beide");
    }

    /** Zwischenspeicherung: Abbruch und Wiederaufnahme liefern dieselben Rohwerte wie ein Lauf am Stueck (Mini-Konfiguration, kein Messseed). */
    public static void cache(BiConsumer<Boolean, String> check) {
        try {
            Konfig.setze(2, 12);
            Agent.Lern l = new Agent.Lern(); l.episoden = 40;
            java.nio.file.Path d = java.nio.file.Files.createTempDirectory("cache");
            Map<String, Object> direkt = Pilot.netz("B", 4001, l, 1, 1, 0);
            Map<String, Object> erst = Pilot.netzCache(d, "B", 4001, l, 1, 1, 0);          // rechnet und speichert
            Map<String, Object> zweit = Pilot.netzCache(d, "B", 4001, l, 1, 1, 0);         // liest nur
            direkt.remove("sek"); Map<String, Object> e1 = new java.util.LinkedHashMap<>(erst), e2 = new java.util.LinkedHashMap<>(zweit); e1.remove("sek"); e2.remove("sek");
            String ref = util.Json.schreibe(Pilot.normal(util.Json.lies(util.Json.schreibe(direkt))));
            check.accept(util.Json.schreibe(e1).equals(ref), "Cache: gerechnetes Netz = Lauf am Stueck");
            check.accept(erst.get("sek").equals(zweit.get("sek")) && util.Json.schreibe(e2).equals(ref), "Cache: Wiederaufnahme liest vorhandene Rohwerte (identisch)");
            check.accept(java.nio.file.Files.exists(d.resolve("B-4001.json")), "Cache: Netz sofort gespeichert");
        } catch (Exception e) { check.accept(false, "Cache-Test: " + e); }
        finally { Konfig.setze(1, 5); }
    }

    public static void agent(BiConsumer<Boolean, String> check) {
        // numerische Gradientenpruefung
        Rng r = new Rng(7);
        Netz n = new Netz(5, 4, 3, r);
        double[] x = {0.3, -0.7, 0.0, 1.1, 0.5}, ziel = {0.2, -0.4, 0.9}, out = new double[3];
        n.vor(x, out);
        double[] d = new double[3]; for (int k = 0; k < 3; k++) d[k] = out[k] - ziel[k];
        n.rueck(d);
        double maxRel = 0;
        double[][] ps = {n.w1, n.b1, n.w2, n.b2}, gs = {n.g1, n.gb1, n.g2, n.gb2};
        for (int q = 0; q < 4; q++) for (int i = 0; i < ps[q].length; i++) {
            double o = ps[q][i], e = 1e-6;
            ps[q][i] = o + e; n.vor(x, out); double lp = verlust(out, ziel);
            ps[q][i] = o - e; n.vor(x, out); double lm = verlust(out, ziel);
            ps[q][i] = o;
            double num = (lp - lm) / (2 * e), ana = gs[q][i];
            maxRel = Math.max(maxRel, Math.abs(num - ana) / Math.max(1e-8, Math.abs(num) + Math.abs(ana)));
        }
        check.accept(maxRel < 1e-5, "Agent: numerische Gradientenpruefung (max. rel. Abweichung " + maxRel + ")");
        // Vorwaertsmodell lernt eine bekannte Aufgabe: dH_0 = 0.05 bei Giessen, sonst 0
        Agent.Lern l = new Agent.Lern();
        Agent ag = new Agent(1, l);
        Rng g = new Rng(2);
        double[] obs = new double[Konfig.OBS], dH = new double[2];
        ag.neueEpisode();
        for (int i = 0; i < 20000; i++) {
            for (int k = 0; k < Konfig.OBS; k++) obs[k] = g.nextDouble();
            double[] phi = ag.phi(obs);
            int a = g.nextInt(7);
            dH[0] = a == BesitzWelt.GIESSEN ? 0.05 : 0; dH[1] = 0;
            ag.beobachteTakt(phi, a, 0, obs, false, dH, false, true, null);
        }
        double[] pw = new double[2], pn = new double[2];
        double[] ph = ag.phi(obs);
        ag.vorhersage(ph, BesitzWelt.GIESSEN, pw); ag.vorhersage(ph, BesitzWelt.WARTEN, pn);
        double soll = 0.05 * l.vwSkala;
        check.accept(Math.abs((pw[0] - pn[0]) - soll) < 0.3 * soll && Math.abs(pw[1] - pn[1]) < 0.3 * soll, String.format("Agent: Vorwaertsmodell lernt bekannte Aufgabe (Differenz %.3f, Soll %.3f)", pw[0] - pn[0], soll));
        // Actor-Critic lernt Kontextbandit mit bekannter Loesung
        Agent.Lern lb = new Agent.Lern(); lb.lrPol = 0.003; lb.rSkala = 1.0; lb.entropie = 0.001; lb.gamma = 0.5; lb.acBatch = 8;
        Agent ac = new Agent(3, lb);
        ac.neueEpisode();
        Rng g2 = new Rng(4);
        int treffer = 0, versuche = 0;
        for (int i = 0; i < 12000; i++) {
            int ctx = g2.nextInt(3);
            for (int k = 0; k < Konfig.OBS; k++) obs[k] = 0;
            obs[0] = ctx * 0.5;
            double[] phi = ac.phi(obs);
            int a = ac.waehle(phi);
            double rw = a == ctx ? 1 : 0;
            if (i >= 10000) { versuche++; if (a == ctx) treffer++; }
            ac.beobachteTakt(phi, a, rw, obs, false, new double[2], true, false, null);
        }
        check.accept(treffer > 0.8 * versuche, "Agent: Actor-Critic loest Kontextbandit (" + treffer + "/" + versuche + ")");
        // Planer
        check.accept(Math.abs(Krit.cpUnten(11, 20) - 0.315) < 0.01 && Math.abs(Krit.cpOben(0, 20) - 0.168) < 0.01, "Kriterien: Clopper-Pearson-Grenzen");
        check.accept(Math.abs(Pilot.holm(new double[]{0.01, 0.04, 0.03})[0] - 0.03) < 1e-9 && Math.abs(Pilot.holm(new double[]{0.01, 0.04, 0.03})[1] - 0.06) < 1e-9, "Kriterien: Holm-Korrektur");
        double p = 0, wt = 0;
        for (int e = 0; e < 5; e++) { p += Planer.episode(900 + e, Bed.B); wt += Planer.wartend(900 + e, Bed.B); }
        check.accept(p > wt + 5, "Planer: schlaegt den wartenden Agenten (" + p / 5 + " vs " + wt / 5 + ")");
    }

    static double verlust(double[] o, double[] z) { double s = 0; for (int i = 0; i < o.length; i++) s += 0.5 * (o[i] - z[i]) * (o[i] - z[i]); return s; }
}
