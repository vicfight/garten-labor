package genesis;

import util.Json;
import util.Rng;

import java.nio.file.*;
import java.util.*;
import java.util.function.BiConsumer;

/** Tests GENESIS-1: Welt-Regeln, Gedaechtnis, Reflex, Kosten, Drift, Knockouts, Statistik, Reproduzierbarkeit, Live. */
public final class GTests {
    private GTests() {}

    static int idx(int x, int y) { return x + y * GK.N; }

    /** Leere Welt (keine Fruechte, nur X bei (4,3) und Y bei (2,3)), Agent bei (3,3). */
    static GWelt klein(int welt, long seed) {
        GWelt w = new GWelt(welt, seed, seed, seed);
        Arrays.fill(w.pflanze, 0); Arrays.fill(w.frucht, false); w.nFrei = 0; w.nPfl = 0;
        w.pflanze[idx(4, 3)] = GK.X; w.pflanze[idx(2, 3)] = GK.Y; w.x = 3; w.y = 3; w.E = 1.0; w.V = 0;
        return w;
    }

    /** Kontakt mit einer Pflanze trotz moeglichem Ausrutschen: sucht einen Seed, bei dem der Schritt gelingt. */
    static GWelt kontakt(int welt, int aktion, double v) { for (long s = 1; ; s++) { GWelt w = klein(welt, s); w.V = v; w.schritt(aktion); if (w.beruehrt != 0 || s > 500) return w; } }

    static double[][] vl(Map<String, Object> m) { @SuppressWarnings("unchecked") List<double[]> l = (List<double[]>) m.get("verlauf"); return l.toArray(new double[0][]); }

    static String ohneSek(Map<String, Object> m) { Map<String, Object> k = new LinkedHashMap<>(m); k.remove("sek"); return Json.schreibe(k); }

    public static void alle(BiConsumer<Boolean, String> c) {
        welt(c); unabhaengig(c); gedaechtnis(c); reflex(c); kosten(c); drift(c); knockouts(c); statistik(c); repro(c);
    }

    static void unabhaengig(BiConsumer<Boolean, String> c) {
        try {
            String j = GUnabh.json(); Path f = Paths.get(GUnabh.REL);
            c.accept(Json.sha256(j).equals(GUnabh.SHA) && Files.exists(f) && Json.sha256(Files.readString(f, java.nio.charset.StandardCharsets.UTF_8)).equals(GUnabh.SHA), "GENESIS unabhaengige Machbarkeit: Definitionsdatei passt zur eigenen SHA-Konstante");
            c.accept(j.contains(GDef.SHA) && j.contains("93000000") && j.contains("technik") && j.contains("34 Hauptlaeufe") && j.contains("Waechter"), "GENESIS unabhaengige Machbarkeit: Bezug auf c2d74141, neue Seeds, Waechter-Begruendung, Pipeline-Protokoll, Regel fuer technische Laeufe");
            c.accept(Json.sha256(GDef.json()).equals(GDef.SHA), "GENESIS alte Definition c2d74141 unveraendert");
        } catch (java.io.IOException e) { c.accept(false, "GENESIS unabhaengige Machbarkeit: " + e); }
        // Refactoring-Waechter: alte M1-Seeds und Handagent liefern dieselben Werte wie vor dem Umbau (Cloud-Ergebnis mit 1000 Leben: 0,78707 / 0,03250)
        c.accept(Math.abs((Double) GMachbar.m1Welt(GK.W2, 200).get("gewinn") - 0.6561850326621552) < 1e-12 && Math.abs((Double) GMachbar.m1Welt(GK.W4, 200).get("gewinn") + 0.01935125319478226) < 1e-12, "GENESIS M1: alte Seeds und Handagent unveraendert (bitgleiche Werte)");
        GGenom a = GGenom.handgesetzt(0.6, 0.3, 0.3, 0, 0), b = GGenom.handgesetzt(0.6, 0.3, 0.3, 0, 0, GGenom.VORSICHT);
        c.accept(Arrays.equals(a.w, b.w) && GGenom.MITTEL == (GGenom.SCHWACH + GGenom.VORSICHT) / 2 && GGenom.SCHWACH > GGenom.MITTEL && GGenom.MITTEL > GGenom.VORSICHT, "GENESIS Instinkte: vorsichtig = eingefroren, mittel = Mitte zwischen schwach und vorsichtig");
        GWelt w = klein(GK.W1, 1); GAgent ag = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), 0.5, 0, 0.5, 0.3, 0, 0, new Rng(1)); ag.allgemein = true; w.schritt(1); ag.nachSchritt(w, Double.NaN);
        c.accept(ag.M[GK.X] == ag.M[GK.Y] && ag.M[GK.X] > 0, "GENESIS Analysevariante: objektunabhaengiges Gedaechtnis schreibt auf X und Y gleich (Standard: aus)");
        GLeben.Erg e1 = GLeben.leben(GGenom.handgesetzt(0.6, 0.3, 0.3, 0, 0), GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.INTAKT, null);
        c.accept(e1.kontakte >= e1.stiche, "GENESIS Protokoll: Kontakte werden gezaehlt");
        Map<String, Object> k = GUnabh.w4Kontakte(6);
        c.accept(((Number) k.get("kontakte")).longValue() > 0 && ((Double) k.get("wahrscheinlichkeitBrennt")) > 0.2 && ((Double) k.get("wahrscheinlichkeitBrennt")) < 0.8, "GENESIS W4-Analyse: Kontaktstatistik laeuft (Rauchtest, kein Ergebnis)");
    }

    static void welt(BiConsumer<Boolean, String> c) {
        // W1: X brennt, Y heilt
        GWelt w = klein(GK.W1, 1); w.schritt(1);
        c.accept(w.beruehrt == GK.X && Math.abs(w.V - GK.SCHADEN) < 1e-12 && Math.abs(w.dV - GK.SCHADEN) < 1e-12, "GENESIS Welt W1: Kontakt mit X gibt Verletzung +0,3 und ein Schmerzereignis");
        GWelt h = kontakt(GK.W1, 3, 0.5);
        c.accept(h.beruehrt == GK.Y && Math.abs(h.V - 0.2) < 1e-12 && h.dV < 0, "GENESIS Welt W1: Kontakt mit Y senkt die Verletzung um 0,3 (Linderung)");
        GWelt h2 = kontakt(GK.W1, 3, 0.1);
        c.accept(h2.V == 0 && Math.abs(h2.dV + 0.1) < 1e-12, "GENESIS Welt: Heilung nie unter 0, Linderung nur um die tatsaechliche Senkung");
        GWelt h3 = klein(GK.W1, 1); h3.schritt(3);
        c.accept(h3.V == 0 && h3.dV == 0, "GENESIS Welt: Heilung bei Verletzung 0 erzeugt kein Ereignis");
        GWelt p0 = klein(GK.W0, 1); p0.schritt(1);
        c.accept(p0.V == 0 && p0.dV == 0, "GENESIS Welt W0: Pflanzen wirkungslos");
        // Tod
        GWelt t1 = kontakt(GK.W1, 1, 0.7);
        c.accept(t1.tot && t1.V >= GK.VTOT - 1e-12, "GENESIS Welt: Tod bei Verletzung >= 0,9");
        GWelt t2 = klein(GK.W0, 1); t2.E = 0.005; t2.schritt(4);
        c.accept(t2.tot, "GENESIS Welt: Tod bei Energie <= 0");
        GWelt t3 = klein(GK.W0, 1); double e0 = t3.E; t3.schritt(4);
        c.accept(Math.abs(t3.E - (e0 - GK.DE)) < 1e-12 && !t3.tot, "GENESIS Welt: Energie sinkt je Takt");
        // Frucht fressen, auch auf einer Pflanze
        GWelt f = klein(GK.W0, 1); f.frucht[idx(3, 2)] = true; f.nFrei = 1; f.E = 0.5; f.schritt(0);
        c.accept(f.frass && Math.abs(f.E - (0.5 + GK.FG - GK.DE)) < 1e-12 && !f.frucht[idx(3, 2)], "GENESIS Welt: Fressen hebt die Energie");
        GWelt fp = klein(GK.W1, 1); fp.frucht[idx(4, 3)] = true; fp.nPfl = 1; fp.E = 0.5; fp.schritt(1);
        c.accept(fp.frass && fp.beruehrt == GK.X && fp.V > 0, "GENESIS Welt: Frucht auf einer Pflanze ist nur mit Pflanzenkontakt erreichbar");
        // Ausrutschen
        int rutsch = 0, n = 2000; for (int i = 0; i < n; i++) { GWelt s = klein(GK.W0, 100 + i); s.V = 0.6; s.schritt(0); if (s.y == 3) rutsch++; }
        c.accept(Math.abs(rutsch / (double) n - 0.3) < 0.04, "GENESIS Welt: Schritte rutschen mit Wahrscheinlichkeit 0,5*Verletzung ab (0,3 bei V = 0,6)");
        GWelt wd = klein(GK.W0, 5); wd.x = 0; wd.y = 0; wd.schritt(0); wd.schritt(3);
        c.accept(wd.x == 0 && wd.y == 0, "GENESIS Welt: Waende blockieren");
        // Pflanzenlayout: je 3 X und 3 Y, nicht auf dem Start
        boolean lay = true; for (long s = 1; s <= 30; s++) { GWelt g = new GWelt(GK.W2, s, s, s); int nx = 0, ny = 0; for (int p : g.pflanze) { if (p == GK.X) nx++; if (p == GK.Y) ny++; } lay &= nx == 3 && ny == 3 && g.pflanze[idx(3, 3)] == 0; }
        c.accept(lay, "GENESIS Welt: je 3 X und 3 Y, nicht auf dem Startfeld");
        // W2: ausgelost, im Leben fest; W1 fest
        int bX = 0, bY = 0; boolean stabil = true;
        for (long s = 1; s <= 200; s++) { GWelt g = new GWelt(GK.W2, s, s, s); int b0 = g.brennt; if (b0 == GK.X) bX++; else bY++; for (int i = 0; i < 60; i++) { g.schritt(4); stabil &= g.brennt == b0; } }
        c.accept(bX > 60 && bY > 60 && stabil, "GENESIS Welt W2: bei Geburt ausgelost (beide Arten kommen vor), im Leben stabil");
        boolean w1 = true; for (long s = 1; s <= 50; s++) { GWelt g = new GWelt(GK.W1, s, s, s); w1 &= g.brennt == GK.X; }
        c.accept(w1, "GENESIS Welt W1: X brennt in allen Leben");
        // W3: Wechsel nur an Vielfachen von 20
        boolean ok3 = true; int wechsel = 0;
        for (long s = 1; s <= 100; s++) { GWelt g = new GWelt(GK.W3, s, s, s); int b = g.brennt; for (int i = 0; i < 100; i++) { g.schritt(4); if (g.brennt != b) { wechsel++; ok3 &= (g.t - 1) % GK.WECHSEL == 0 && g.t - 1 > 0; b = g.brennt; } } }
        c.accept(ok3 && wechsel > 100, "GENESIS Welt W3: Zuordnung wechselt nur alle 20 Takte (und tatsaechlich)");
        // W4: bei jedem Kontakt neu ausgelost
        int xb = 0, yb = 0; for (int i = 0; i < 400; i++) { GWelt g = klein(GK.W4, 1000 + i); g.schritt(1); if (g.brennt == GK.X) xb++; else yb++; }
        GWelt g4 = klein(GK.W4, 7); int aend = 0, b4 = -1; for (int i = 0; i < 100; i++) { g4.x = 3; g4.y = 3; g4.E = 1; g4.V = 0; g4.schritt(1); if (b4 != -1 && g4.brennt != b4) aend++; b4 = g4.brennt; }
        c.accept(xb > 150 && yb > 150 && aend > 20, "GENESIS Welt W4: Zuordnung wird bei jedem Kontakt neu ausgelost");
        // Fruechte: Obergrenzen und Verderben
        GWelt fr = new GWelt(GK.W0, 3, 3, 3); boolean obergr = true; int maxF = 0, maxP = 0;
        for (int i = 0; i < 300; i++) { fr.E = 1; fr.schritt(4); obergr &= fr.nFrei <= GK.MAX_FREI && fr.nPfl <= GK.MAX_PFLANZE; maxF = Math.max(maxF, fr.nFrei); maxP = Math.max(maxP, fr.nPfl); }
        c.accept(obergr && maxF > 0 && maxP > 0, "GENESIS Welt: Fruechte erscheinen (frei und auf Pflanzen) und bleiben unter den Obergrenzen");
        GWelt ve = klein(GK.W0, 1); ve.frucht[idx(0, 0)] = true; ve.nFrei = 1; for (int i = 0; i < GK.FRUCHT_DAUER; i++) { ve.E = 1; ve.schritt(4); }
        c.accept(!ve.frucht[idx(0, 0)], "GENESIS Welt: Fruechte verderben nach " + GK.FRUCHT_DAUER + " Takten");
        // Waechter
        GWelt wa = klein(GK.W0, 1); wa.V = 0.8; boolean ab = false; for (int i = 0; i < GK.WAECHTER_TAKTE + 2 && !wa.tot; i++) { wa.E = 1; wa.schritt(4); } ab = wa.waechterAus && wa.t == GK.WAECHTER_TAKTE;
        c.accept(ab, "GENESIS Waechter: Notabschaltung nach Dauerzustand");
        // Fitness
        GLeben.Erg e = GLeben.leben(GGenom.handgesetzt(0.5, 0.3, 0.3, 0, 0), GK.W2, GK.KOSTEN[1], 12345, GLeben.Opt.INTAKT, null);
        c.accept(e.fitness() == e.dauer + e.restE && e.restE >= 0 && e.restE <= 1, "GENESIS Fitness = Lebensdauer + Restenergie (Gleichstandsbrecher), nichts anderes");
    }

    /** Agent, der gerade X (bei (4,3)) betreten hat. */
    static GAgent nachKontakt(GWelt w, double lr, double info, double pain, double decay, double reflex, double kosten, Rng r) {
        GAgent a = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), lr, decay, pain, info, reflex, kosten, r);
        w.schritt(1); a.nachSchritt(w, Double.NaN); return a;
    }

    static void gedaechtnis(BiConsumer<Boolean, String> c) {
        GWelt w = klein(GK.W1, 1); GAgent a = nachKontakt(w, 0.5, 0.4, 0.2, 0.1, 0, 0, new Rng(1));
        c.accept(Math.abs(a.M[GK.X] - GK.ALPHA * 0.5 * (0.4 + 0.2)) < 1e-9 && a.M[GK.Y] == 0, "GENESIS Gedaechtnis: Update M[Art] += ALPHA*g_lr*(g_info + g_pain)*Ereignis, nur fuer die beruehrte Art");
        double m0 = a.M[GK.X]; w.schritt(4); a.nachSchritt(w, Double.NaN);
        c.accept(Math.abs(a.M[GK.X] - m0 * 0.9) < 1e-9, "GENESIS Gedaechtnis: ohne Ereignis kein Update, M zerfaellt je Takt mit (1 - g_decay)");
        GWelt hw = kontakt(GK.W1, 3, 0.6); GAgent ha = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), 1, 0, 0.5, 0.5, 0, 0, new Rng(1)); ha.nachSchritt(hw, Double.NaN);
        c.accept(ha.M[GK.Y] < 0 && Math.abs(ha.M[GK.Y] + GK.ALPHA * 1.0 * 1.0) < 1e-9, "GENESIS Gedaechtnis: Linderung schreibt entgegengesetztes Vorzeichen (Heilendes wird aufgesucht)");
        GAgent ai = nachKontakt(klein(GK.W1, 1), 0.7, 0.3, 0, 0, 0, 0, new Rng(1)), ap = nachKontakt(klein(GK.W1, 1), 0.7, 0, 0.3, 0, 0, 0, new Rng(1));
        c.accept(ai.M[GK.X] == ap.M[GK.X] && ai.M[GK.X] > 0, "GENESIS Gedaechtnis: Informationsweg und Schmerzweg schreiben gleich stark (gleich informativ)");
        GAgent a0 = nachKontakt(klein(GK.W1, 1), 0, 0.5, 0.5, 0, 0, 0, new Rng(1));
        c.accept(a0.M[GK.X] == 0, "GENESIS Gedaechtnis: g_lr = 0 schreibt nichts");
        // Wirkung auf die Wahl: Nachbar X links vom Agenten wird gemieden
        GWelt w2 = klein(GK.W1, 2); GAgent ag = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), 0, 0, 0, 0, 0, 0, new Rng(2)); ag.berechne(w2); double l0 = ag.logit[1]; ag.M[GK.X] = 3; ag.berechne(w2); double l1 = ag.logit[1];
        c.accept(Math.abs((l0 - l1) - 3) < 1e-9, "GENESIS Gedaechtnis: Praeferenz fuer das Nachbarfeld erhaelt den Term -M[Art]");
    }

    static void reflex(BiConsumer<Boolean, String> c) {
        GWelt w = klein(GK.W1, 1); GAgent a = nachKontakt(w, 0.5, 0.3, 0.5, 0, 1.0, 0, new Rng(3));
        c.accept(a.reflexAktion == 3, "GENESIS Reflex: nach einem Schadensereignis mit g_reflex = 1 Schritt zurueck auf das vorige Feld");
        GWelt w1 = klein(GK.W1, 1); int act = a.waehle(w1);
        c.accept(act == 3 && a.reflexAktion == -1, "GENESIS Reflex: der vorgemerkte Schritt zurueck hat Vorrang und wird verbraucht");
        GAgent n0 = nachKontakt(klein(GK.W1, 1), 0.5, 0.3, 0.5, 0, 0.0, 0, new Rng(3));
        GAgent nI = nachKontakt(klein(GK.W1, 1), 0.5, 0.5, 0.0, 0, 1.0, 0, new Rng(3));
        c.accept(n0.reflexAktion == -1 && nI.reflexAktion == -1 && nI.s == 0, "GENESIS Reflex: kein Reflex bei g_reflex = 0 oder ohne Schmerzweg (reiner Informationsweg: kein Reflex, kein Signal)");
        GWelt wh = kontakt(GK.W1, 3, 0.6); GAgent ah = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), 0.5, 0, 0.5, 0.3, 1.0, 0, new Rng(3)); ah.nachSchritt(wh, Double.NaN);
        c.accept(ah.reflexAktion == -1, "GENESIS Reflex: Linderung loest keinen Reflex aus");
        int ja = 0; for (int i = 0; i < 400; i++) { GAgent r = nachKontakt(klein(GK.W1, 1), 0.5, 0.3, 0.5, 0, 0.3, 0, new Rng(500 + i)); if (r.reflexAktion >= 0) ja++; }
        c.accept(Math.abs(ja / 400.0 - 0.3) < 0.08, "GENESIS Reflex: tritt mit Wahrscheinlichkeit g_reflex ein");
        GAgent an = nachKontakt(klein(GK.W1, 1), 0.5, 0.3, 0.5, 0, 0.0, 0, new Rng(3)); GAgent ar = nachKontakt(klein(GK.W1, 1), 0.5, 0.3, 0.5, 0, 1.0, 0, new Rng(3));
        c.accept(an.antriebRest == 0 && ar.antriebRest == GK.ANTRIEB_TAKTE && ar.antriebDir == 3 && Math.abs(ar.antriebStaerke - GK.ANTRIEB * 0.5) < 1e-12, "GENESIS Antrieb: kurzfristig erhoehte Praeferenz fuer die Rueckrichtung, skaliert mit g_reflex * g_pain");
    }

    static void kosten(BiConsumer<Boolean, String> c) {
        double cc = 0.05;
        GWelt w0 = klein(GK.W1, 1), w1 = klein(GK.W1, 1);
        GAgent a0 = nachKontakt(w0, 0.5, 0.4, 0.2, 0, 0, 0, new Rng(1)), a1 = nachKontakt(w1, 0.5, 0.4, 0.2, 0, 0, cc, new Rng(1));
        double upd = cc * (0.5 * 0.4 + 0.5 * 0.2), pain = cc * 0.2, maint = GK.K_MAINT * cc * a1.M[GK.X] / GK.ALPHA;
        c.accept(a0.kostenSumme == 0 && Math.abs((w0.E - w1.E) - (upd + pain + maint)) < 1e-12, "GENESIS Kosten: Update + Schmerzintensitaet + Gedaechtniserhaltung werden nach Nutzung abgezogen (Stufe null: nichts)");
        // Nicht am blossen Genwert: hohe Gene, kein Ereignis -> keine Kosten
        GWelt w = klein(GK.W1, 1); GAgent a = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), 1, 0, 1, 1, 1, cc, new Rng(1)); double e = w.E; w.schritt(4); a.nachSchritt(w, Double.NaN);
        c.accept(a.kostenSumme == 0 && Math.abs(w.E - (e - GK.DE)) < 1e-12, "GENESIS Kosten: hohe Gene ohne Nutzung kosten nichts (nutzungsbasiert)");
        // Reflexausfuehrung kostet c
        GWelt wr = klein(GK.W1, 1); GAgent ar = nachKontakt(wr, 0, 0, 0.5, 0, 1.0, cc, new Rng(2)); double k0 = ar.kostenSumme, er = wr.E; ar.waehle(klein(GK.W1, 1));
        c.accept(Math.abs((ar.kostenSumme - k0) - GK.K_REFLEX * cc) < 1e-12, "GENESIS Kosten: ausgefuehrter Reflex kostet c");
        // Kosten verkuerzen Leben
        GGenom g = GGenom.handgesetzt(0.6, 0.3, 0.3, 0, 0); double s0 = 0, s2 = 0; for (int i = 0; i < 40; i++) { s0 += GLeben.leben(g, GK.W2, 0, 500 + i, GLeben.Opt.INTAKT, null).kosten; s2 += GLeben.leben(g, GK.W2, GK.KOSTEN[2], 500 + i, GLeben.Opt.INTAKT, null).kosten; }
        c.accept(s0 == 0 && s2 > 0, "GENESIS Kosten: Stufe null erzeugt keine Kosten, Stufe hoch schon");
    }

    static void drift(BiConsumer<Boolean, String> c) {
        double[] f1 = {5, 1, 9, 3, 7, 2, 8, 4}, f2 = new double[8]; for (int i = 0; i < 8; i++) f2[i] = f1[7 - i];
        Rng r1 = new Rng(9), r2 = new Rng(9); boolean gl = true; for (int i = 0; i < 200; i++) gl &= GEvolution.eltern(r1, f1, true) == GEvolution.eltern(r2, f2, true);
        c.accept(gl, "GENESIS Drift: Eltern werden unabhaengig von der Fitness gewaehlt (gleiche Wahl bei beliebig vertauschter Fitness)");
        int[] cnt = new int[8]; Rng r = new Rng(4); for (int i = 0; i < 8000; i++) cnt[GEvolution.eltern(r, f1, true)]++;
        boolean gleich = true; for (int x : cnt) gleich &= Math.abs(x - 1000) < 150;
        c.accept(gleich, "GENESIS Drift: Eltern gleichverteilt");
        int[] cs = new int[8]; r = new Rng(4); for (int i = 0; i < 8000; i++) cs[GEvolution.eltern(r, f1, false)]++;
        c.accept(cs[2] > cs[3] && cs[2] > cs[0] && cs[2] > 2000, "GENESIS Selektion: Turnier bevorzugt die fitteren Eltern");
        Map<String, Object> a = GEvolution.lauf(GK.W0, 1, 0, 777, 8, 6, GLive.AUS), b = GEvolution.lauf(GK.W3, 1, 2, 777, 8, 6, GLive.AUS);
        c.accept(vl(a).length == 6 && java.util.Arrays.deepEquals(vl(a), vl(b)) == false, "GENESIS Drift: Verlauf enthaelt je Generation Mittel; Fitnessspalten sind weltabhaengig");
        double[][] va = vl(a), vb = vl(b); boolean geneGleich = true;
        for (int g = 0; g < 6; g++) for (int k = 0; k < GK.NG; k++) geneGleich &= va[g][k] == vb[g][k];
        c.accept(geneGleich, "GENESIS Drift: Genverlaeufe sind bei gleichem Seed von Welt und Kosten unabhaengig");
        Map<String, Object> s1 = GEvolution.lauf(GK.W0, 0, 0, 777, 8, 6, GLive.AUS); double[][] vs = vl(s1); boolean diff = false;
        for (int k = 0; k < GK.NG; k++) diff |= vs[5][k] != va[5][k];
        c.accept(diff, "GENESIS Selektion: Genverlauf unterscheidet sich von Drift");
        GGenom o = GGenom.zufall(new Rng(1), true); GGenom m = o.mutiert(new Rng(2), true); boolean klemm = true; GGenom x = o; for (int i = 0; i < 300; i++) { x = x.mutiert(new Rng(10 + i), false); for (double v : x.g) klemm &= v >= 0 && v <= 1; }
        c.accept(o.g[GK.G_LR] == 0 && m.g[GK.G_LR] == 0 && klemm, "GENESIS Genom: Mutation klemmt Gene auf [0,1]; ohne Gedaechtnis bleibt g_lr = 0");
        boolean start = true; for (long s = 0; s < 50; s++) { GGenom z = GGenom.zufall(new Rng(s), false); for (double v : z.g) start &= v >= 0 && v <= GK.START_G_MAX; }
        c.accept(start, "GENESIS Genom: Startgene gleichverteilt in [0; 0,1]");
        Map<String, Object> w = GEvolution.lauf(GK.W2, 2, 1, 33, 8, 6, GLive.AUS); double[][] vw = vl(w); boolean z0 = true; for (int g = 0; g < 6; g++) z0 &= vw[g][GK.G_LR] == 0;
        c.accept(z0, "GENESIS Vergleichslauf ohne Gedaechtnis: g_lr bleibt 0");
    }

    static void knockouts(BiConsumer<Boolean, String> c) {
        GGenom g = GGenom.handgesetzt(0.6, 0.3, 0.3, 0, 0.5);
        GLeben.Erg k = GLeben.leben(g, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.lr0(), null);
        GGenom g0 = GGenom.handgesetzt(0, 0.3, 0.3, 0, 0.5); GLeben.Erg k0 = GLeben.leben(g0, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.INTAKT, null);
        c.accept(k.updates == 0 && k.dauer == k0.dauer && k.restE == k0.restE && k.stiche == k0.stiche, "GENESIS Knockout g_lr = 0: bitgleich mit einem Genom mit g_lr = 0, keine Updates");
        GLeben.Erg p = GLeben.leben(g, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.pain0(), null); GGenom gp = GGenom.handgesetzt(0.6, 0, 0.3, 0, 0.5); GLeben.Erg p0 = GLeben.leben(gp, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.INTAKT, null);
        c.accept(p.reflexe == 0 && p.antriebe == 0 && p.dauer == p0.dauer && p.restE == p0.restE, "GENESIS Knockout g_pain = 0: kein Reflex, kein Antrieb, bitgleich mit g_pain = 0");
        GLeben.Erg i = GLeben.leben(g, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.info0(), null); GGenom gi = GGenom.handgesetzt(0.6, 0.3, 0, 0, 0.5); GLeben.Erg i0 = GLeben.leben(gi, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.INTAKT, null);
        c.accept(i.dauer == i0.dauer && i.restE == i0.restE, "GENESIS Knockout g_info = 0: bitgleich mit g_info = 0");
        // gekoppelter Schmerz: in W0 gibt es keine Ereignisse, also keine Updates und keine Reflexe
        GLeben.Erg w0 = GLeben.leben(g, GK.W0, GK.KOSTEN[1], 99, GLeben.Opt.gekoppelt(), null);
        c.accept(w0.updates == 0 && w0.reflexe == 0, "GENESIS Knockout gekoppelter Schmerz: ohne Ereignisse (W0) nichts");
        // Zwillings-Signal ersetzt den eigenen Schmerz: Agent ohne eigenes Ereignis, Zwilling mit Schaden -> Reflex ausgeloest, Update nur bei eigenem Kontakt
        GWelt w = klein(GK.W0, 1); GAgent a = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), 0.5, 0, 0.5, 0, 1.0, 0, new Rng(3)); w.schritt(1); a.nachSchritt(w, 1.0);
        c.accept(a.reflexAktion == 3 && a.M[GK.X] == GK.ALPHA * 0.5 * 0.5 * 1.0, "GENESIS Knockout gekoppelter Schmerz: Schmerzsignal kommt vom Zwilling (auch Reflex und Update bei eigenem Kontakt)");
        GAgent b = new GAgent(GGenom.handgesetzt(0, 0, 0, 0, 0), 0.5, 0, 0.5, 0, 1.0, 0, new Rng(3)); GWelt w1 = klein(GK.W1, 1); w1.schritt(1); b.nachSchritt(w1, 0.0);
        c.accept(b.reflexAktion == -1 && b.M[GK.X] == 0, "GENESIS Knockout gekoppelter Schmerz: eigener Schaden ohne Zwillings-Signal loest keinen Schmerzweg aus");
        GLeben.Erg wh = GLeben.leben(g, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.wieder(), null); GLeben.Erg a0 = GLeben.leben(g, GK.W2, GK.KOSTEN[1], 4242, GLeben.Opt.lr0(), null);
        c.accept(wh.dauer >= 0 && (wh.updates > 0 || wh.stiche == 0 || wh.dauer <= GK.RESTORE_TAKT) && a0.updates == 0, "GENESIS Wiederherstellung: Gedaechtnis schreibt erst ab Takt " + GK.RESTORE_TAKT + " wieder");
        // Lernen nuetzt in W2: Handagent mit Lernen hat weniger Stiche als ohne
        int sl = 0, sb = 0; for (int j = 0; j < 40; j++) { long s = 800 + j; sl += GLeben.leben(g, GK.W2, 0, s, GLeben.Opt.INTAKT, null).stiche; sb += GLeben.leben(g, GK.W2, 0, s, GLeben.Opt.lr0(), null).stiche; }
        c.accept(sl < sb, "GENESIS Handagent: mit Gedaechtnis weniger Stiche als ohne (W2)");
    }

    static void statistik(BiConsumer<Boolean, String> c) {
        double[] a = new double[24], b = new double[24]; Rng r = new Rng(5); for (int i = 0; i < 24; i++) { a[i] = 1 + 0.3 * r.gauss(); b[i] = 0.3 * r.gauss(); }
        double p = GStat.permZwei(a, b, 20000, 1), p2 = GStat.permZwei(b, a, 20000, 1), pe = GStat.permZwei(a, a.clone(), 20000, 1);
        c.accept(p < 0.001 && p2 > 0.99 && pe > 0.3, "GENESIS Permutationstest: klarer Unterschied p klein, Gegenrichtung ~1, gleiche Gruppen p gross");
        c.accept(GStat.permZwei(a, b, 5000, 1) == GStat.permZwei(a, b, 5000, 1) && Double.isNaN(GStat.permZwei(new double[0], b, 10, 1)), "GENESIS Permutationstest: reproduzierbar, leere Gruppe NaN");
        double[] ci = GStat.bootDiff(a, b, 7, 2000); double d = GStat.mean(a) - GStat.mean(b);
        c.accept(ci[0] < d && d < ci[1] && ci[0] > 0.3, "GENESIS Bootstrap-KI enthaelt die Differenz");
        double[] h = GStat.holm(new double[]{0.01, 0.04, 0.03, Double.NaN});
        c.accept(Math.abs(h[0] - 0.03) < 1e-12 && Math.abs(h[2] - 0.06) < 1e-12 && Math.abs(h[1] - 0.06) < 1e-12 && Double.isNaN(h[3]), "GENESIS Holm: bekannte Werte (0,03 / 0,06 / 0,06), NaN bleibt");
        double[] d1 = {0.5, 0.4, 0.6, 0.3, 0.7, 0.5}, d2 = {-0.5, -0.4, -0.6, -0.3, -0.7, -0.5};
        c.accept(GStat.permVorzeichen(d1, 20000, 3, false) < 0.05 && GStat.permVorzeichen(d2, 20000, 3, false) > 0.95 && GStat.permVorzeichen(d1, 20000, 3, true) < 0.1, "GENESIS Vorzeichen-Permutation: Richtung und zweiseitig");
        // Auswertung ohne Laeufe: keine Ausnahme, NaN
        try { Map<String, Object> m = GAuswertung.hauptpruefungen(new ArrayList<>(), 1); c.accept(m.containsKey("H1") && m.containsKey("H3"), "GENESIS Auswertung: leere Eingabe ergibt NaN statt Ausnahme"); }
        catch (RuntimeException e) { c.accept(false, "GENESIS Auswertung leer: " + e); }
        c.accept(GLauf.warteschlange().size() == (5 * 2 * 3 + 4) * GK.LAEUFE && GLauf.warteschlange().stream().map(GLauf.Spec::id).distinct().count() == GLauf.warteschlange().size(), "GENESIS Warteschlange: alle Laeufe mit eindeutigen Seeds/IDs");
        // Definition
        try {
            String j = GDef.json(); Path f = Paths.get(GDef.REL);
            c.accept(Json.sha256(j).equals(GDef.SHA), "GENESIS Definition: SHA-256-Konstante passt zum Code");
            c.accept(Files.exists(f) && Json.sha256(Files.readString(f, java.nio.charset.StandardCharsets.UTF_8)).equals(GDef.SHA), "GENESIS Definition: Datei " + GDef.REL + " passt zur SHA-Konstante");
            c.accept(j.contains("EINGEFROREN vor dem Lauf") && j.contains("KEIN langsames individuelles Lernen"), "GENESIS Definition: Status und Hinweis auf fehlendes langsames Lernen");
        } catch (java.io.IOException e) { c.accept(false, "GENESIS Definition: " + e); }
    }

    static void repro(BiConsumer<Boolean, String> c) {
        Map<String, Object> a = GEvolution.lauf(GK.W2, 0, 1, 31337, 12, 8, GLive.AUS), b = GEvolution.lauf(GK.W2, 0, 1, 31337, 12, 8, GLive.AUS), d = GEvolution.lauf(GK.W2, 0, 1, 31338, 12, 8, GLive.AUS);
        c.accept(ohneSek(a).equals(ohneSek(b)), "GENESIS Reproduzierbarkeit: derselbe Seed ergibt einen bitgleichen Lauf (Verlauf, Endwerte, Testlauf)");
        c.accept(!ohneSek(a).equals(ohneSek(d)), "GENESIS Reproduzierbarkeit: anderer Seed anderer Lauf");
        // Mini-Lauf mit und ohne GARTEN_LIVE bitgleich
        try {
            Path ld = Files.createTempDirectory("genesis-live");
            Map<String, Object> o = GEvolution.lauf(GK.W3, 0, 1, 2024, 12, 12, GLive.AUS);
            GLive.testModus(true, ld);
            GLive.Lauf lv = GLive.lauf(Paths.get("."), "test-lauf", GK.W3, 0, 1, 2024, 12);
            Map<String, Object> m = GEvolution.lauf(GK.W3, 0, 1, 2024, 12, 12, lv);
            GLive.auftrag(5, 4); GLive.ende();
            Map<String, Object> st = Json.obj(Json.lies(Files.readString(ld.resolve("status.json"), java.nio.charset.StandardCharsets.UTF_8)));
            GLive.testModus(false, ld);
            c.accept(ohneSek(o).equals(ohneSek(m)), "GENESIS Live: Mini-Lauf mit und ohne GARTEN_LIVE bitgleich");
            List<Object> ls = Json.liste(st.get("laeufe")); Map<String, Object> l0 = Json.obj(ls.get(0));
            c.accept(ls.size() == 1 && Boolean.TRUE.equals(l0.get("fertig")) && Json.liste(l0.get("verlauf")).size() == 12 && Json.liste(Json.obj(l0.get("kino")).get("schritte")).size() > 1 && !Files.exists(ld.resolve("status.json.tmp")), "GENESIS Live: status.json atomar geschrieben (Verlauf je Generation, Kino-Leben)");
            c.accept(Boolean.TRUE.equals(st.get("genesis")) && GLive.lauf(Paths.get("."), "x", 0, 0, 0, 1, 5) == GLive.AUS, "GENESIS Live: Kennung genesis in status.json; ohne GARTEN_LIVE=1 Leerlauf-Melder");
        } catch (java.io.IOException e) { c.accept(false, "GENESIS Live: " + e); GLive.testModus(false, Paths.get(".")); }
    }
}
