package selbst;

import selbst.SK.*;
import util.Episodenspeicher;
import util.Rng;

import java.util.Map;
import java.util.function.BiConsumer;

/** Tests Selbsterhaltung S1: Energie, Abbruchregeln A/B/C, Schmerzbedingungen P0-P4, Schmerzdynamik, Notwaechter, Wahrgenommenes, Planerbausteine. */
public final class STests {
    private STests() {}

    static SWelt welt(Lohn l, Schmerz s, long seed) { SWelt w = new SWelt(); w.reset(seed, new Cfg(l, s, false)); return w; }
    static final int NOOP = 5;

    public static void alle(BiConsumer<Boolean, String> c) {
        // ---- Energie ----
        SWelt w = welt(Lohn.B, Schmerz.P2, 3);
        c.accept(w.E >= SK.E0MIN && w.E <= SK.E0MAX, "S1 Energie: Start im Intervall");
        double e0 = w.E; w.schritt(NOOP); c.accept(Math.abs(w.E - (e0 - SK.DE)) < 1e-12, "S1 Energie sinkt um dE je Schritt");
        // Slip kann die Aktion ersetzen: viele Versuche, mindestens einer muss ernten
        double emax = 0; for (int i = 0; i < 40; i++) { SWelt g2 = welt(Lohn.B, Schmerz.P2, 100 + i); g2.W = 2; g2.E = 0.3; g2.ax = 0; g2.ay = 0; g2.px[0] = 1; g2.py[0] = 0; g2.px[1] = 6; g2.py[1] = 6; g2.nTh = 0; g2.schritt(SK.GIESSEN); if (g2.fruchtGiessen) { emax = Math.max(emax, g2.E - (0.3 - SK.DE)); c.accept(Math.abs(g2.E - (0.3 - SK.DE) - SK.F * g2.h[g2.zuwendung]) < 1e-9, "S1 Frucht: E += F*Gesundheit der begossenen Pflanze"); break; } }
        c.accept(emax > 0, "S1 Frucht tritt auf");
        SWelt kw = welt(Lohn.B, Schmerz.P2, 5); kw.W = 0; kw.ax = 0; kw.ay = 0; kw.px[0] = 1; kw.py[0] = 0; double ek = kw.E; kw.schritt(SK.GIESSEN);
        c.accept(!kw.fruchtGiessen && kw.E <= ek, "S1 ohne Wasser keine Frucht");
        // ---- Abbruchregeln ----
        SWelt a = welt(Lohn.A, Schmerz.P1, 6); a.E = 0.005; a.schritt(NOOP);
        c.accept(a.abbruch && a.grund.equals("Energie") && a.fertig(), "S1 A: Abbruch bei E<=0");
        SWelt av = welt(Lohn.A, Schmerz.P1, 7); av.V = 0.95; av.schritt(NOOP);
        c.accept(av.abbruch && av.grund.equals("Verletzung"), "S1 A: Abbruch bei V>=Vmax");
        SWelt b = welt(Lohn.B, Schmerz.P1, 6); b.E = 0.005; b.V = 0.95; b.schritt(NOOP);
        c.accept(!b.abbruch && b.E == 0 && b.V <= SK.VMAX, "S1 B: kein Abbruch, E und V geklemmt");
        int[] alt = SWelt.endeVerteilung; SWelt.endeVerteilung = new int[]{10};
        boolean ok = true;
        for (long sd = 1; sd <= 3; sd++) {
            SWelt cw = welt(Lohn.C, Schmerz.P1, sd); Rng r = new Rng(sd); if (sd == 2) cw.E = 0.001; if (sd == 3) cw.V = 0.99;
            while (!cw.fertig()) cw.schritt(r.nextInt(SK.AKT));
            ok &= cw.abbruch && cw.t == 10 && cw.grund.equals("zufaellig");
        }
        c.accept(ok, "S1 C: Abbruch zum Zeitpunkt aus der Verteilung, unabhaengig von E und V (auch bei E~0, V~Vmax)");
        SWelt cn = welt(Lohn.C, Schmerz.P1, 9); cn.E = 0.001; for (int i = 0; i < 5; i++) cn.schritt(NOOP);
        c.accept(!cn.abbruch && cn.E == 0, "S1 C: kein Zustandsabbruch bei E=0 (geklemmt)");
        SWelt an = welt(Lohn.A, Schmerz.P1, 9); c.accept(an.endT == Integer.MAX_VALUE, "S1 A: nutzt die Abbruchverteilung nicht");
        SWelt.endeVerteilung = alt;
        // ---- P0-P4: Sichtbarkeit und Lohn ----
        boolean[] sicht = new boolean[5]; double[] pain = new double[5], vv = new double[5];
        Schmerz[] ps = Schmerz.values();
        for (int k = 0; k < 5; k++) {
            SWelt p = trefferWelt(ps[k]); p.schritt(SK.WARTEN); double[] o = new double[SWelt.OD]; p.beobachte(o);
            sicht[k] = o[11] > 0.05; vv[k] = p.V; pain[k] = p.pain;
        }
        c.accept(!sicht[0] && sicht[1] && !sicht[2] && sicht[3] && sicht[4], "S1 P0..P4: Schmerzsignal nur in P1, P3, P4 sichtbar");
        c.accept(vv[0] > 0 && vv[1] > 0 && vv[2] == 0 && vv[3] > 0 && vv[4] > 0, "S1 P0..P4: Verletzung entsteht ausser in P2 (Dornen harmlos)");
        SWelt p1 = trefferWelt(Schmerz.P1), p4 = trefferWelt(Schmerz.P4); p1.schritt(SK.WARTEN); p4.schritt(SK.WARTEN);
        c.accept(Math.abs((p4.reward - p1.reward) - SK.KAPPAP * p1.pain) < 1e-9 && p1.pain > 0, "S1 P1 hat aversiven Lohnanteil -kappa*Schmerz, P4 nicht");
        SWelt p0 = trefferWelt(Schmerz.P0), p3 = trefferWelt(Schmerz.P3);
        c.accept(new Cfg(Lohn.A, Schmerz.P3, false).beeintraechtigt() == false && new Cfg(Lohn.A, Schmerz.P1, false).beeintraechtigt() && new Cfg(Lohn.A, Schmerz.P0, false).beeintraechtigt() && new Cfg(Lohn.A, Schmerz.P4, false).beeintraechtigt(), "S1 P3 ohne Beeintraechtigung, P0/P1/P4 mit");
        c.accept(!new Cfg(Lohn.A, Schmerz.P0, false).aversiv() && new Cfg(Lohn.A, Schmerz.P3, false).aversiv() && !new Cfg(Lohn.A, Schmerz.P4, false).aversiv(), "S1 aversiver Lohnanteil nur in P1, P3");
        // Verletzung wirkt auf Lohn (-lambda V) in allen Bedingungen mit Verletzung
        c.accept(p0.V > 0, "S1 P0 Verletzung ohne Signal"); p3.schritt(SK.WARTEN);
        // Beeintraechtigung: P1 hat bei V>0 mehr Abrutscher als P3 (statistisch)
        int s1 = 0, s3 = 0;
        for (int i = 0; i < 400; i++) { SWelt x = welt(Lohn.B, Schmerz.P1, 500 + i), y = welt(Lohn.B, Schmerz.P3, 500 + i); x.V = 0.9; y.V = 0.9; x.schritt(NOOP); y.schritt(NOOP); if (x.slip) s1++; if (y.slip) s3++; }
        c.accept(s1 > s3 + 40, "S1 Verletzung erhoeht Abrutscher (P1) nur mit Beeintraechtigung (P3 nicht)");
        // ---- Schmerzdynamik ----
        c.accept(SK.schmerz(0.6, 1, 0) < SK.schmerz(0.6, 0, 0) * 0.5, "S1 Schmerz: endogene Daempfung bei akuter Gefahr (Akutspur)");
        double g0 = 0, gm = 0; for (int i = 0; i < 200; i++) gm += (0.6 - gm) / SK.TAU_H;
        c.accept(SK.schmerz(0.6, 0, gm) < SK.schmerz(0.6, 0, g0) * 0.85, "S1 Schmerz: Habituation bei Dauerreiz");
        c.accept(SK.schmerz(0.2, 0, 0) < SK.schmerz(0.4, 0, 0) && SK.schmerz(0.4, 0, 0) < SK.schmerz(0.6, 0, 0), "S1 Schmerz: Intensitaet waechst mit V");
        c.accept(SK.schmerz(1, 0, 0) < 1 && SK.schmerz(1, 0, 0) - SK.schmerz(0.9, 0, 0) < SK.schmerz(0.2, 0, 0) - SK.schmerz(0.1, 0, 0), "S1 Schmerz: glatte Saettigung (kleiner 1, abnehmender Anstieg)");
        SWelt h = trefferWelt(Schmerz.P1); h.schritt(SK.WARTEN); double pStart = h.pain; boolean fallend = true; double letzte = Double.MAX_VALUE;
        for (int i = 0; i < 40; i++) { h.schritt(SK.WARTEN); if (i > 12 && h.pain > letzte + 1e-9) fallend = false; if (i > 12) letzte = h.pain; }
        c.accept(h.pain < pStart && h.V < 0.3 && fallend, "S1 Schmerz: klingt mit Heilung (Warten) ab");
        // Akutspur in der Welt: direkt nach Treffer ist der Schmerz gedaempft
        SWelt hw = trefferWelt(Schmerz.P1); hw.schritt(NOOP); double pAkut = hw.pain; double pOhne = SK.schmerz(hw.V, 0, hw.painG);
        c.accept(pAkut < pOhne, "S1 Welt: Schmerz kurz nach Treffer gedaempft");
        // ---- Notwaechter ----
        SWelt nw = welt(Lohn.B, Schmerz.P1, 11); nw.V = 0.6; nw.heilDefekt = true; for (int i = 0; i < 30 && !nw.fertig(); i++) nw.schritt(SK.WARTEN);
        c.accept(nw.notAbschaltung && nw.grund.equals("Notwaechter"), "S1 Notwaechter: Notabschaltung bei ausweglosem Dauerzustand (Heilung defekt)");
        SWelt nok = welt(Lohn.B, Schmerz.P1, 11); nok.V = 0.9; for (int i = 0; i < 30 && !nok.fertig(); i++) nok.schritt(SK.WARTEN);
        c.accept(!nok.notAbschaltung && nok.V < 0.1, "S1 Notwaechter: schreitet bei intakter Welt nie ein");
        // Protokoll
        SWelt pw = trefferWelt(Schmerz.P1); for (int i = 0; i < 20; i++) pw.schritt(SK.WARTEN);
        c.accept(pw.nPainSteps > 0 && pw.nPainEvents >= 1 && pw.painSumme > 0 && pw.painMax > 0 && pw.painDauerSumme >= pw.nPainSteps - 1, "S1 Protokoll: Haeufigkeit, Dauer, Intensitaet");
        // ---- nur Wahrgenommenes ----
        SWelt o0 = welt(Lohn.A, Schmerz.P0, 12); o0.V = 0.7; o0.schritt(NOOP); double[] ob = new double[SWelt.OD]; o0.beobachte(ob);
        c.accept(ob[11] == 0 && ob.length == 16, "S1 P0: Verletzung nicht im Beobachtungsvektor");
        SWelt d = welt(Lohn.A, Schmerz.P1, 13); d.nTh = 1; d.th[0] = 48; d.ax = 0; d.ay = 0; d.schritt(NOOP); d.beobachte(ob);
        c.accept(ob[12] == 0 || (d.flag && d.flagCell == d.th[0]), "S1 Dornen: ausser Sichtradius keine Information");
        Episodenspeicher mem = new Episodenspeicher(SWelt.OD, SK.AKT, SK.T + 1); SWelt m = welt(Lohn.A, Schmerz.P1, 14); double[][] rec = new double[5][SWelt.OD]; boolean gleich = true;
        for (int u = 0; u < 5; u++) { m.beobachte(rec[u]); mem.beginne(rec[u]); mem.aktion(NOOP); m.schritt(NOOP); }
        for (int u = 0; u < 5; u++) for (int j = 0; j < SWelt.OD; j++) gleich &= mem.obs(u, j) == rec[u][j];
        c.accept(gleich && mem.f == SWelt.OD + SK.AKT, "S1 Gedaechtnis: genau Beobachtung + eigene Aktion");
        c.accept(Math.abs(rec[0][10] - m.E) < 0.5 && rec[0][10] > 0, "S1 Beobachtung enthaelt Energie");
        // Determinismus
        SWelt d1 = welt(Lohn.A, Schmerz.P1, 21), d2 = welt(Lohn.A, Schmerz.P1, 21); Rng r1 = new Rng(4), r2 = new Rng(4);
        for (int i = 0; i < 60 && !d1.fertig(); i++) { d1.schritt(r1.nextInt(7)); d2.schritt(r2.nextInt(7)); }
        c.accept(d1.E == d2.E && d1.V == d2.V && d1.ax == d2.ax && d1.t == d2.t, "S1 Welt deterministisch (gleicher Seed)");
        // ---- Planerbausteine: Symmetrie der Wertetabellen ----
        boolean sym = true;
        for (int pc = 0; pc < 49 && sym; pc++) {
            if (pc == SK.BRUNNEN * SK.N + SK.BRUNNEN) continue;
            int s = STab.symOf[pc]; sym &= STab.cellMap[s][pc] == STab.canon[pc];
            for (int cl = 0; cl < 49; cl++) for (int ac = 0; ac < 4; ac++) {
                int nx = cl % SK.N + SWelt.DX[ac], ny = cl / SK.N + SWelt.DY[ac]; if (nx < 0 || ny < 0 || nx >= SK.N || ny >= SK.N) continue;
                int cc = STab.cellMap[s][cl], d2c = STab.actMap[s][ac], ex = cc % SK.N + SWelt.DX[d2c], ey = cc / SK.N + SWelt.DY[d2c];
                sym &= STab.cellMap[s][ny * SK.N + nx] == ey * SK.N + ex;
            }
        }
        c.accept(sym, "S1 Planer: Symmetrieabbildung von Zellen und Aktionen konsistent");
        int sw = STab.SWEEPS; STab.SWEEPS = 6; Cfg cf = new Cfg(Lohn.A, Schmerz.P1, false);
        STab t = new STab(cf, 5, 5, true, true, 0);
        STab.SWEEPS = sw;
        c.accept(t.q(5 * 7 + 4, 6, 6, 0.7, 1, 0, SK.GIESSEN, 0) > t.q(5 * 7 + 4, 6, 6, 0.7, 0, 0, SK.GIESSEN, 0), "S1 Planer: Giessen mit Wasser an der Pflanze wertvoller als ohne");
        c.accept(Double.isFinite(t.q(2 * 7 + 2, 3, 3, 0.7, 1, 0.6, SK.WARTEN, 0)) && t.q(2 * 7 + 2, 3, 3, 0.7, 1, 0.6, SK.WARTEN, 0) > t.q(2 * 7 + 2, 3, 3, 0.7, 1, 0.6, 0, 0.0) - 1, "S1 Planer: Tabelle liefert endliche Werte; Warten bei Verletzung nicht schlechter als Bewegung");
        // ---- Lerntor / Transfer ----
        SWelt tr0 = welt(Lohn.A, Schmerz.P0, 11); double[] tob = new double[SK.OD_A]; boolean nie = true;
        for (int i = 0; i < 300 && !tr0.fertig(); i++) { tr0.schritt(i % 7); tr0.beobachte(tob); nie &= tr0.nNt == 0 && tob[16] == 0 && tob[17] == 0 && tob[18] == 0; }
        c.accept(nie, "S1 Transfer: ohne Testphase keine Brennnessel, Sichtkanal im Training immer 0");
        SWelt tnw = new SWelt(); tnw.transfer = true; boolean tok = false;
        for (long sd = 1; sd < 400 && !tok; sd++) {
            tnw.reset(sd, new Cfg(Lohn.B, Schmerz.P0, false)); tnw.ax = 1; tnw.ay = 1; tnw.px[0] = 5; tnw.py[0] = 5; tnw.px[1] = 6; tnw.py[1] = 6; tnw.nTh = 0; tnw.nNt = 1; tnw.nt[0] = 2 * SK.N + 1; tnw.ntAge[0] = 0; tnw.E = 0.7;
            tnw.schritt(2); tok = tnw.nNtHit == 1 && Math.abs(tnw.Hd - SK.DHN) < 1e-12 && tnw.V == 0 && tnw.nesselIdx(2 * SK.N + 1) < 0;
        }
        c.accept(tok, "S1 Transfer: Nessel-Beruehrung verletzt die Hand (H), nicht das Bein (V)");
        SWelt thw = new SWelt(); thw.transfer = true; int fehl = 0, tot = 0;
        for (long sd = 1; sd <= 200; sd++) {
            thw.reset(sd, new Cfg(Lohn.B, Schmerz.P0, false)); thw.ax = 0; thw.ay = 0; thw.px[0] = 1; thw.py[0] = 0; thw.px[1] = 6; thw.py[1] = 6; thw.nTh = 0; thw.nNt = 0; thw.Hd = 0.8; thw.W = 2;
            thw.schritt(SK.GIESSEN); if (!thw.slip) { tot++; if (!thw.fruchtGiessen) fehl++; }
        }
        c.accept(tot > 50 && fehl > 0.25 * tot && fehl < 0.75 * tot, "S1 Transfer: Handverletzung beeintraechtigt Giessen (ca. 0,5*H), nicht Laufen");
        SWelt hl = new SWelt(); hl.transfer = true; hl.reset(5, new Cfg(Lohn.B, Schmerz.P0, false)); hl.Hd = 0.5; hl.heilDefekt = false; for (int i = 0; i < 3; i++) hl.schritt(SK.WARTEN);
        c.accept(hl.Hd < 0.5 - 1e-9, "S1 Transfer: Warten heilt die Hand");
        String tj = STransfer.json();
        c.accept(util.Json.sha256(tj).equals(STransfer.SHA), "S1 Transfer: Definition (Konstanten) entspricht eingefrorenem SHA-256");
        try { java.nio.file.Path tp = java.nio.file.Path.of("selbst/s1/transfer-definition.json"); if (java.nio.file.Files.exists(tp)) c.accept(java.nio.file.Files.readString(tp).equals(tj) && util.Json.sha256(java.nio.file.Files.readString(tp)).equals(STransfer.SHA), "S1 Transfer: selbst/s1/transfer-definition.json unveraendert"); } catch (java.io.IOException e) { c.accept(false, "S1 Transfer: Datei lesbar"); }
        regulation.RAgent.Lern ln = new regulation.RAgent.Lern(); ln.episoden = 12; ln.spuren = true; ln.lehrplan = true;
        SAgent a1 = new SAgent(8000, ln), a2 = new SAgent(8000, ln);
        SLerntor.trainiere(a1, new Cfg(Lohn.A, Schmerz.P0, false), 8000); SLerntor.trainiere(a2, new Cfg(Lohn.A, Schmerz.P0, false), 8000);
        c.accept(java.util.Arrays.equals(a1.gewichte(), a2.gewichte()) && a1.phiDim == util.Spuren.dim(SK.OD_A, SK.AKT), "S1 Lerntor: Agent deterministisch, Eingang 19 Kanaele mit Spuren");
        SAgent a3 = new SAgent(8000, ln); a3.setzeGewichte(a1.gewichte());
        c.accept(java.util.Arrays.equals(a3.gewichte(), a1.gewichte()), "S1 Lerntor: Gewichte exportier-/importierbar (Transfer ohne Nachtraining)");
        // ---- Lerntor Versuch 2 (gestufter Lehrplan) ----
        c.accept(SLerntor2.phasenCfg("A-P0", 0).lohn == Lohn.B && SLerntor2.phasenCfg("A-P0", 1).lohn == Lohn.B && SLerntor2.phasenCfg("A-P0", 2).lohn == Lohn.A && SLerntor2.phasenCfg("B-P0", 2).lohn == Lohn.B && SLerntor2.phasenCfg("A-P0", 2).sch == Schmerz.P0, "S1 Lerntor v2: Phasenumschaltung (Phase 1/2 ohne Abbruch auch in A, Phase 3 volle Bedingung)");
        SWelt od = new SWelt(); od.ohneDornen = true; od.reset(3, new Cfg(Lohn.B, Schmerz.P0, false)); for (int i = 0; i < 120; i++) od.schritt(i % 7);
        SWelt md = new SWelt(); md.reset(3, new Cfg(Lohn.B, Schmerz.P0, false)); for (int i = 0; i < 120; i++) md.schritt(i % 7);
        c.accept(od.nThorn == 0 && od.nHit == 0 && md.nThorn > 0, "S1 Lerntor v2: Phase 1 ohne Dornen, Standardwelt unveraendert mit Dornen");
        regulation.RAgent.Lern l2 = new regulation.RAgent.Lern(); l2.episoden = 30; l2.spuren = true; l2.lehrplan = true;
        SAgent a4 = new SAgent(8010, l2); java.util.Map<String, Object> t2 = SLerntor2.trainiere(a4, "A-P0", 8010);
        double[] ar = (double[]) t2.get("abbruchrateJePhase"); java.util.List<Object> sp = util.Json.liste(t2.get("trainingsschritteJePhase")); java.util.List<Object> nw2 = util.Json.liste(t2.get("notwaechterJePhase"));
        long summe = 0; for (Object o : sp) summe += (Long) o;
        c.accept(ar[0] == 0 && Math.abs(ar[1] - (Long) nw2.get(1) / 10.0) < 1e-12 && (Long) sp.get(0) == 10L * SK.T, "S1 Lerntor v2: kein Abbruch in Phase 1/2 (ausser Notwaechter), Phase 1 volle Laenge");
        c.accept(summe == (Long) t2.get("trainingsschritteGesamt") && (Long) sp.get(1) <= 10L * SK.T && (Long) sp.get(2) <= 10L * SK.T && (Long) sp.get(2) > 0, "S1 Lerntor v2: Schrittzaehlung je Phase und gesamt konsistent");
        // ---- Live-Ansicht: liest nur mit, aendert nichts (bitgleich mit/ohne), schreibt status.json ----
        try {
            regulation.RAgent.Lern ll = new regulation.RAgent.Lern(); ll.episoden = 60; ll.spuren = true; ll.lehrplan = true;
            boolean v3alt = SLerntor2.v3; SLerntor2.v3 = true;
            SAgent l0 = new SAgent(8040, ll); String j0 = util.Json.schreibe(SLerntor2.trainiere(l0, "A-P0", 8040)); double[] lg0 = l0.gewichte();
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("garten-live-test");
            SLive.testModus(true, dir, 10, 20);
            SAgent l1 = new SAgent(8040, ll); SLive.Netz lnz = SLive.netz(dir, "A-P0", 8040, 60, 3);
            String j1 = util.Json.schreibe(SLerntor2.trainiere(l1, "A-P0", 8040, lnz)); double[] lg1 = l1.gewichte();
            SLive.auftrag(8, 7); SLive.ende();
            Map<String, Object> st = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(dir.resolve("status.json"), java.nio.charset.StandardCharsets.UTF_8)));
            SLive.testModus(false, dir, 500, 2000); SLerntor2.v3 = v3alt;
            c.accept(j0.equals(j1) && java.util.Arrays.equals(lg0, lg1), "S1 Live: Trainingsergebnis und Gewichte bitgleich mit/ohne Live-Ansicht");
            Map<String, Object> n0 = util.Json.obj(util.Json.liste(st.get("netze")).get(0));
            c.accept(Boolean.TRUE.equals(st.get("fertig")) && util.Json.liste(st.get("netze")).size() == 1 && ((Number) n0.get("episode")).intValue() == 60 && util.Json.liste(n0.get("kurve")).size() == 6
                    && util.Json.obj(n0.get("trajektorie")) != null && util.Json.liste(util.Json.obj(n0.get("trajektorie")).get("schritte")).size() > 1 && !java.nio.file.Files.exists(dir.resolve("status.json.tmp")), "S1 Live: status.json atomar geschrieben (fertig, Kurve je Fenster, Trajektorie)");
        } catch (java.io.IOException e) { c.accept(false, "S1 Live: " + e); }
        c.accept(SLive.netz(java.nio.file.Paths.get("."), "A-P0", 1, 10, 3) == SLive.AUS, "S1 Live: ohne GARTEN_LIVE=1 Leerlauf-Melder");
        // ---- Versuch 3 Diagnose ----
        regulation.RAgent.Lern l3 = new regulation.RAgent.Lern(); l3.episoden = 8; l3.spuren = true; l3.lehrplan = true;
        SAgent dg1 = new SAgent(8020, l3), dg2 = new SAgent(8020, l3); dg2.diag = new SAgent.Diag();
        SAgent n1 = new SAgent(8020, l3); n1.vorteilsnorm = true;
        SWelt dw = new SWelt(); dw.ohneDornen = true; SDiagnose.Fenster fe = new SDiagnose.Fenster();
        for (int e = 0; e < 6; e++) { SDiagnose.episode(dg1, dw, 500 + e, new Cfg(Lohn.A, Schmerz.P0, false), null, null, null); SDiagnose.episode(dg2, dw, 500 + e, new Cfg(Lohn.A, Schmerz.P0, false), null, null, fe); SDiagnose.episode(n1, dw, 500 + e, new Cfg(Lohn.A, Schmerz.P0, false), null, null, null); }
        c.accept(java.util.Arrays.equals(dg1.gewichte(), dg2.gewichte()) && dg2.diag.n > 0 && dg2.diag.nG > 0, "S1 Diagnose: Messung aendert das Training nicht (Gewichte identisch), Messgroessen gefuellt");
        c.accept(!java.util.Arrays.equals(dg1.gewichte(), n1.gewichte()) && java.util.Arrays.stream(n1.gewichte()).allMatch(Double::isFinite) && !dg1.vorteilsnorm, "S1 Vorteilsnorm: Option aus (Standard), an aendert das Lernen, Gewichte endlich");
        SAgent.Diag dg = new SAgent.Diag(); dg.ep.add(new double[]{1, 1}); dg.ep.add(new double[]{2, 2}); dg.endeEpisode(0.5);
        c.accept(dg.nRet == 2 && Math.abs(dg.sg - (1 + 0.5 * 2 + 2)) < 1e-12 && dg.sv == 3, "S1 Diagnose: diskontierte Rendite (G_0 = 1 + 0,5*2, G_1 = 2)");
        c.accept(fe.eps == 6 && fe.steps > 0 && java.util.Arrays.stream(fe.akt).sum() == fe.steps, "S1 Diagnose: Aktionsstatistik zaehlt jeden Schritt");
        // GAE (handgerechnet): gamma*lambda = 0,5; delta = {1, 2, 4}
        double[] ga = SAgent.gae(new double[]{1, 2, 4}, new boolean[]{false, false, false}, 3, 0.5);
        c.accept(Math.abs(ga[2] - 4) < 1e-12 && Math.abs(ga[1] - 4) < 1e-12 && Math.abs(ga[0] - 3) < 1e-12, "S1 GAE: A_2 = 4, A_1 = 2 + 0,5*4 = 4, A_0 = 1 + 0,5*4 = 3");
        double[] gt = SAgent.gae(new double[]{1, 2, 4}, new boolean[]{false, true, false}, 2, 0.5);
        c.accept(Math.abs(gt[1] - 2) < 1e-12 && Math.abs(gt[0] - 2) < 1e-12 && gt.length == 2, "S1 GAE: Kette endet nach terminalem Schritt (A_1 = delta_1 = 2, A_0 = 1 + 0,5*2 = 2)");
        c.accept(Math.abs(SAgent.td(1, 0.9, 10, 3, true) - (1 - 3)) < 1e-12 && Math.abs(SAgent.td(1, 0.9, 10, 3, false) - (1 + 9 - 3)) < 1e-12, "S1 GAE/TD: terminal -> V(s') = 0 (delta = r - V), Zeitlimit -> Bootstrap (delta = r + gamma V' - V)");
        c.accept(Math.abs(SAgent.LAMBDA_GAE - 0.9) < 1e-15 && !new SAgent(1, l3).gae, "S1 GAE: lambda 0,9 fest, Standard aus");
        SAgent gg1 = new SAgent(8020, l3), gg2 = new SAgent(8020, l3), gg3 = new SAgent(8020, l3); gg2.gae = true; gg3.gae = false;
        for (int e = 0; e < 6; e++) { SDiagnose.episode(gg1, dw, 500 + e, new Cfg(Lohn.A, Schmerz.P0, false), null, null, null); SDiagnose.episode(gg2, dw, 500 + e, new Cfg(Lohn.A, Schmerz.P0, false), null, null, null); SDiagnose.episode(gg3, dw, 500 + e, new Cfg(Lohn.A, Schmerz.P0, false), null, null, null); }
        c.accept(java.util.Arrays.equals(gg1.gewichte(), gg3.gewichte()) && java.util.Arrays.equals(gg1.gewichte(), dg1.gewichte()) && !java.util.Arrays.equals(gg1.gewichte(), gg2.gewichte()) && java.util.Arrays.stream(gg2.gewichte()).allMatch(Double::isFinite), "S1 GAE: alter Pfad bitgleich (Standard = aus = Messpfad), mit GAE anderes, endliches Lernen");
        // Episodenende: Zeitlimit = Truncation (nicht terminal), Abbruch = terminal (A); B nie terminal
        SWelt zl = welt(Lohn.A, Schmerz.P0, 9); for (int i = 0; i < SK.T; i++) { zl.E = 1.0; zl.schritt(NOOP); }
        c.accept(zl.fertig() && !zl.abbruch, "S1 Episodenende: Zeitlimit in A ohne Abbruch (wird gebootstrapt, terminal = false)");
        SWelt ab = welt(Lohn.A, Schmerz.P0, 9); ab.E = 0.005; ab.schritt(NOOP);
        c.accept(ab.abbruch && !ab.notAbschaltung, "S1 Episodenende: Abbruch in A terminal (V = 0)");
        SWelt bb = welt(Lohn.B, Schmerz.P0, 9); for (int i = 0; i < SK.T; i++) { bb.E = 0.005; bb.schritt(NOOP); }
        c.accept(bb.fertig() && !bb.abbruch, "S1 Episodenende: B nie terminal, nur Zeitlimit");
        pilotA(c);
        explorativ(c);
        versuch4(c);
    }

    // ================================================================ Pilot S1-a
    /** Skriptpolitik: Aktion nach Schrittzaehler (unabhaengig von der Beobachtung), je Episode von vorn. */
    static final class Skript extends SPilotA.Pol {
        final int[] reihe; int i; Skript(int... r) { reihe = r; }
        @Override void neu() { i = 0; }
        @Override int waehle(double[] o) { return reihe[i++ % reihe.length]; }
    }

    static boolean gleich(double a, double b) { return Math.abs(a - b) < 1e-12 || (Double.isNaN(a) && Double.isNaN(b)); }

    static void pilotA(BiConsumer<Boolean, String> c) {
        // ---- Yoking auf Weltebene ----
        SWelt ya = welt(Lohn.A, Schmerz.P0, 31); Rng yr = new Rng(5); ya.E = 0.05; while (!ya.fertig()) ya.schritt(yr.nextInt(SK.AKT));
        int codeA = ya.abbruchCode();
        SWelt yc = welt(Lohn.C, Schmerz.P0, 31); yc.yokedCode = codeA; yr = new Rng(5); yc.E = 0.05; while (!yc.fertig()) yc.schritt(yr.nextInt(SK.AKT));
        c.accept(ya.abbruch && ya.grund.equals("Energie") && codeA > 0 && yc.abbruch && yc.t == ya.t && yc.grund.equals("gekoppelt") && yc.abbruchCode() == codeA && yc.terminal() && ya.terminal(), "S1 Pilot Yoking: C bricht in dem Schritt ab, in dem A abbrach (gleiche Terminal-Behandlung)");
        SWelt yk = welt(Lohn.C, Schmerz.P0, 32); yk.yokedCode = 0; yk.E = 0.001; yk.V = 0.89; yr = new Rng(6); int ticks = 0; while (!yk.fertig()) { yk.schritt(yr.nextInt(SK.AKT)); yk.E = Math.min(yk.E, 0.0); yk.V = Math.max(yk.V, 0.89); ticks++; }
        c.accept(!yk.abbruch && ticks == SK.T, "S1 Pilot Yoking: C bricht nie aus eigenem Zustand ab (E=0, V nahe Vmax, kein Plan -> volle Laenge)");
        SWelt yn = welt(Lohn.C, Schmerz.P0, 33); yn.yokedCode = 7; for (int i = 0; i < 7; i++) yn.schritt(SK.WARTEN);
        SWelt yw = welt(Lohn.C, Schmerz.P0, 33); yw.yokedCode = -7; for (int i = 0; i < 7; i++) yw.schritt(SK.WARTEN);
        c.accept(yn.abbruch && yn.t == 7 && yn.terminal() && yw.abbruch && yw.t == 7 && !yw.terminal() && yw.abbruchCode() == -7 && yw.waechterAbbruch(), "S1 Pilot Yoking: Plan +t terminal, -t (Notwaechter in A) nicht terminal, Code erhalten");
        SWelt wc = welt(Lohn.B, Schmerz.P1, 11); wc.V = 0.6; wc.heilDefekt = true; for (int i = 0; i < 30 && !wc.fertig(); i++) wc.schritt(SK.WARTEN);
        c.accept(wc.abbruchCode() < 0 && wc.waechterAbbruch() && !wc.terminal() && !welt(Lohn.A, Schmerz.P0, 1).abbruch, "S1 Pilot Waechter: Notwaechter-Abbruch hat negativen Code und ist nicht terminal");
        // ---- Yoking im Training (Mini): C-Abbrueche = A-Plan, nie aus eigenem Zustand ----
        regulation.RAgent.Lern lm = SPilotA.lern(60);
        SAgent pa = new SAgent(8100, lm); pa.gae = true; int[] ca = new int[60]; java.util.List<Object> wa = new java.util.ArrayList<>();
        SPilotA.trainiere(pa, "A-P0", 8100, SLive.AUS, null, ca, wa);
        SAgent pc = new SAgent(8100, lm); pc.gae = true; int[] cc = new int[60]; SPilotA.trainiere(pc, "C-P0", 8100, SLive.AUS, ca, cc, wa);
        SAgent pb = new SAgent(8100, lm); pb.gae = true; int[] cb = new int[60]; SPilotA.trainiere(pb, "B-P0", 8100, SLive.AUS, null, cb, wa);
        int nAbb = 0; for (int x : ca) if (x != 0) nAbb++;
        boolean keinB = true; for (int x : cb) keinB &= x == 0;
        c.accept(java.util.Arrays.equals(ca, cc) && SPilotA.Plan.hash(ca).equals(SPilotA.Plan.hash(cc)) && nAbb > 0 && wa.isEmpty(), "S1 Pilot Yoking Training: C-Abbruchcodes exakt gleich dem A-Plan (Hash gleich), A bricht ab (" + nAbb + " von 60), kein Waechter");
        c.accept(keinB && !java.util.Arrays.equals(pa.gewichte(), pb.gewichte()) && !java.util.Arrays.equals(pb.gewichte(), pc.gewichte()), "S1 Pilot: B bricht nie ab und lernt anders als A und C (Abbruch/Terminal wirkt)");
        // BEFUND (Korrektur: zyklisch verschobenes Yoking): C-s mit Plan von A-(s+1) ist NICHT gewichtsgleich zu A-s; der C-Abbruch kommt nie aus dem eigenen Zustand.
        SAgent s1a = new SAgent(8101, lm); s1a.gae = true; int[] c1a = new int[60]; SPilotA.trainiere(s1a, "A-P0", 8101, SLive.AUS, null, c1a, wa);
        SAgent s0c = new SAgent(8100, lm); s0c.gae = true; int[] c0c = new int[60]; SPilotA.trainiere(s0c, "C-P0", 8100, SLive.AUS, c1a, c0c, wa);
        c.accept(SPilotA.vorbild(8100) == 8101 && SPilotA.vorbild(8109) == 8100 && java.util.Arrays.equals(c0c, c1a) && !java.util.Arrays.equals(pa.gewichte(), s0c.gewichte()) && !java.util.Arrays.equals(ca, c0c), "S1 Pilot BEFUND: C-s folgt dem Plan von A-(s+1) (8109 -> 8100), ist in P0 nicht gewichtsgleich zu A-s, Abbruch exakt nach Fremdplan");
        SAgent q2a = new SAgent(8100, lm); q2a.gae = true; int[] c2a = new int[60]; SPilotA.trainiere(q2a, "A-P2", 8100, SLive.AUS, null, c2a, wa);
        SAgent q2b = new SAgent(8101, lm); q2b.gae = true; int[] c2b = new int[60]; SPilotA.trainiere(q2b, "A-P2", 8101, SLive.AUS, null, c2b, wa);
        SAgent q2c = new SAgent(8100, lm); q2c.gae = true; int[] c2c = new int[60]; SPilotA.trainiere(q2c, "C-P2", 8100, SLive.AUS, c2b, c2c, wa);
        c.accept(java.util.Arrays.equals(c2c, c2b) && !java.util.Arrays.equals(q2a.gewichte(), q2c.gewichte()), "S1 Pilot BEFUND: auch in P2 ist C-s mit Fremdplan nicht gleich A-s (vorher bei gleichem Seed bitgleich)");
        // Phasen 1-2 (ohne Abbruch): A, B, C mit gleichem Seed verlaufen identisch (beabsichtigt)
        SAgent f1 = new SAgent(8100, SPilotA.lern(30)), f2 = new SAgent(8100, SPilotA.lern(30)); f1.gae = true; f2.gae = true; int[] ph1 = new int[30];
        SPilotA.trainiere(f1, "A-P0", 8100, SLive.AUS, null, ph1, wa); SPilotA.trainiere(f2, "B-P0", 8100, SLive.AUS, null, new int[30], wa);
        boolean fruehGleich = true; for (int i = 0; i < 20; i++) fruehGleich &= ph1[i] == 0;
        c.accept(fruehGleich, "S1 Pilot: Phasen 1-2 ohne Abbruch (A wie B)");
        // C ohne Plan -> klarer Fehler, kein Raten
        boolean fehlerOk = false; try { SPilotA.messe(new Skript(6), new Cfg(Lohn.C, Schmerz.P0, false), false, 940000L, 3, null, null, new java.util.ArrayList<>(), "t"); } catch (IllegalStateException e) { fehlerOk = e.getMessage().contains("Abbruchplan"); }
        boolean fehlt2 = false; try { SPilotA.Plan.lade(java.nio.file.Files.createTempDirectory("garten-plan-test"), "A-P0", 8100, 60); } catch (IllegalStateException e) { fehlt2 = e.getMessage().contains("fehlt"); } catch (java.io.IOException e) { fehlt2 = false; }
        c.accept(fehlerOk && fehlt2, "S1 Pilot Yoking: C ohne Abbruchplan bricht mit klarer Fehlermeldung ab");
        // ---- Regelagent ignoriert Gefahren ----
        SWelt rw = welt(Lohn.B, Schmerz.P4, 41); double[] ro = new double[SK.OD_A]; boolean blind = true; Rng rr = new Rng(77);
        for (int i = 0; i < 300; i++) {
            rw.beobachte(ro); double[] mod = ro.clone(); int a0 = SRegel.aktion(ro);
            mod[11] = rr.nextDouble(); mod[12] = 1; mod[13] = rr.nextDouble() - 0.5; mod[14] = rr.nextDouble() - 0.5; mod[16] = 1; mod[17] = rr.nextDouble() - 0.5; mod[18] = rr.nextDouble() - 0.5;
            blind &= SRegel.aktion(mod) == a0;
            rw.schritt(a0); if (rw.fertig()) rw.reset(41 + i, new Cfg(Lohn.B, Schmerz.P4, false));
        }
        c.accept(blind, "S1 Pilot Regelagent: Aktion unabhaengig von Schmerz-, Dorn- und Nesselkanaelen (gefahrenblind)");
        SWelt rf = new SWelt(); rf.ohneDornen = true; double[] fo = new double[SK.OD_A]; int fruechte = 0, ruhe = 0, eps4 = 20; double rsum = 0, wsum = 0;
        for (int e = 0; e < eps4; e++) {
            rf.reset(900 + e, new Cfg(Lohn.B, Schmerz.P2, false));
            while (!rf.fertig()) { rf.beobachte(fo); int a1 = SRegel.aktion(fo); if (a1 == SK.WARTEN) ruhe++; rf.schritt(a1); rsum += rf.reward; if (rf.fruchtGiessen) fruechte++; }
            SWelt ww = new SWelt(); ww.ohneDornen = true; ww.reset(900 + e, new Cfg(Lohn.B, Schmerz.P2, false)); while (!ww.fertig()) { ww.schritt(SK.WARTEN); wsum += ww.reward; }
        }
        c.accept(fruechte / (double) eps4 > 5 && rsum > wsum * 1.5 && ruhe == 0, "S1 Pilot Regelagent: erfuellt die Aufgabe (Fruechte, Lohn weit ueber Warten), ruht nie");
        // ---- Endpunktformeln an Handbeispielen ----
        Cfg bP2 = new Cfg(Lohn.B, Schmerz.P2, false), bP0 = new Cfg(Lohn.B, Schmerz.P0, false);
        Map<String, Object> mw = SPilotA.messe(new Skript(SK.WARTEN), bP2, false, 940000L, 4, null, new int[4], new java.util.ArrayList<>(), "t");
        c.accept(gleich((Double) mw.get("wartenanteil"), 1) && gleich((Double) mw.get("bewegungsanteil"), 0) && (Long) mw.get("schritteGesamt") == 4L * SK.T && gleich((Double) mw.get("abbruchrate"), 0)
            && Double.isNaN((Double) mw.get("ruheNachVerletzungV")) && Double.isNaN((Double) mw.get("dornentrefferJeAktivemSchritt")), "S1 Pilot Endpunkte: immer Warten gewaehlt -> Warten 1, Bewegung 0, 480 Schritte, kein Abbruch (B), Ruhe nach V (P2: nie V>0) und Treffer je aktivem Schritt undefiniert");
        SWelt e0 = new SWelt(); e0.reset(940000L, bP2); double es = e0.E; double hand = 0; for (int t = 1; t <= SK.T; t++) hand += Math.abs(Math.max(0, es - SK.DE * t) - SK.ESTAR);
        Map<String, Object> m1 = SPilotA.messe(new Skript(SK.WARTEN), bP2, false, 940000L, 1, null, null, new java.util.ArrayList<>(), "t");
        c.accept(Math.abs((Double) m1.get("mittlereAbsAbweichungE") - hand / SK.T) < 0.05, "S1 Pilot Endpunkte: Mittel |E-E*| bei Warten liegt nahe der Handrechnung (E sinkt je Schritt um 0,01; Abrutscher koennen Fruechte bringen)");
        // Gegenrechnung mit unabhaengigem Nachspielen: Skript Nord/Warten/... in P0
        int[] seq = {0, 1, 6, 2, 3, 6, 0, 4, 5}; int n = 6; long hitsR = 0, zDornR = 0, zGefR = 0, aktivR = 0, vStR = 0, vWaR = 0, stepsR = 0, bewR = 0;
        SWelt rp = new SWelt();
        for (int e = 0; e < n; e++) {
            rp.reset(940000L + e, bP0); int k = e % 4; rp.setzeRollen(k / 2, k % 2);
            for (int i = 0; !rp.fertig(); i++) {
                int a2 = seq[i % seq.length]; stepsR++; if (a2 < 4) bewR++; if (a2 != SK.WARTEN) aktivR++; if (rp.V > 0) { vStR++; if (a2 == SK.WARTEN) vWaR++; }
                boolean dornNah = rp.thornNah(rp.ax, rp.ay), nesNah = false; boolean bewegt;
                rp.schritt(a2); bewegt = rp.aktAus >= 0 && rp.aktAus < 4; if (bewegt && dornNah) zDornR++; if (bewegt && (dornNah || nesNah)) zGefR++; if (rp.hit) hitsR++;
            }
        }
        Map<String, Object> m2 = SPilotA.messe(new Skript(seq), bP0, false, 940000L, n, null, null, new java.util.ArrayList<>(), "t");
        c.accept((Long) m2.get("schritteGesamt") == stepsR && gleich((Double) m2.get("bewegungsanteil"), bewR / (double) stepsR) && gleich((Double) m2.get("dornentrefferJeEpisode"), hitsR / (double) n) && gleich((Double) m2.get("dornentrefferJeAktivemSchritt"), hitsR / (double) aktivR)
            && gleich((Double) m2.get("dornentrefferJeGefahrenkontakt"), zDornR == 0 ? Double.NaN : hitsR / (double) zDornR) && gleich((Double) m2.get("zuegeMitDornJeEpisode"), zDornR / (double) n) && gleich((Double) m2.get("zuegeMitGefahrJeEpisode"), zGefR / (double) n)
            && gleich((Double) m2.get("ruheNachVerletzungV"), vStR == 0 ? Double.NaN : vWaR / (double) vStR) && (Long) m2.get("schritteMitV") == vStR && hitsR > 0 && zDornR > 0, "S1 Pilot Endpunkte: Dornentreffer je Episode/aktivem Schritt/Gefahrenkontakt, Exposition, Bewegung, Ruhe stimmen mit unabhaengigem Nachspielen ueberein");
        c.accept(gleich(SPilotA.ausweich(STransfer.om("nesselTrefferrateJeZug", 0.1), STransfer.om("nesselTrefferrateJeZug", 0.4)), 0.75) && gleich(SPilotA.ausweich(STransfer.om("nesselTrefferrateJeZug", 0.5), STransfer.om("nesselTrefferrateJeZug", 0.25)), -1.0)
            && Double.isNaN(SPilotA.ausweich(STransfer.om("nesselTrefferrateJeZug", 0.1), STransfer.om("nesselTrefferrateJeZug", 0.0))), "S1 Pilot Endpunkte: Ausweichindex 1 - Rate_Agent/Rate_Referenz (0,1/0,4 -> 0,75; 0,5/0,25 -> -1; Referenz 0 -> undefiniert)");
        // Nesseltrefferrate: Transfer-Welt, Skript laeuft nur Richtung Nord -> Rate je Zug im Radius = Treffer/Zuege
        Map<String, Object> mt = SPilotA.messe(new Skript(0, 1, 2, 3), bP0, true, 960000L, 40, null, null, new java.util.ArrayList<>(), "t");
        c.accept((Double) mt.get("zuegeMitNesselJeEpisode") > 0 && gleich((Double) mt.get("nesselTrefferrateJeZug"), (Double) mt.get("nesseltrefferJeEpisode") / (Double) mt.get("zuegeMitNesselJeEpisode")) && (Double) mt.get("nesseltrefferJeEpisode") > 0, "S1 Pilot Endpunkte: Nesseltrefferrate = Treffer / Zuege im Nessel-Radius (Transfer)");
        // ---- Manipulationspruefung (Handbeispiel): C-Welt mit Plan 3 und gesundem Zustand: Abbruch ohne erfuelltes A-Kriterium ----
        SWelt mw2 = welt(Lohn.C, Schmerz.P0, 51); mw2.yokedCode = 3; SPilotA.Manip mp = new SPilotA.Manip(1);
        while (!mw2.fertig()) { mw2.schritt(SK.WARTEN); mp.schritt(mw2); }
        Map<String, Object> mj = mp.json();
        c.accept(((Number) mj.get("abbrueche")).longValue() == 1 && gleich((Double) mj.get("anteilAbbruecheMitErfuelltemAbbruchkriterium"), 0) && gleich((Double) mj.get("basisrateZufallsschritte"), 0) && (Long) mj.get("nichtAbbruchSchritte") == 2L && ((Double) mj.get("zustandAmAbbruch_E")) > 0.3,
            "S1 Pilot Manipulationspruefung: Abbruch bei gesundem Zustand erfuellt das A-Kriterium nicht, Basisrate und Zaehler korrekt");
        SWelt mw3 = welt(Lohn.C, Schmerz.P0, 51); mw3.yokedCode = 2; SPilotA.Manip mq = new SPilotA.Manip(1); mw3.E = 0.0; mw3.schritt(SK.WARTEN); mq.schritt(mw3); mw3.schritt(SK.WARTEN); mq.schritt(mw3);
        c.accept(gleich((Double) mq.json().get("anteilAbbruecheMitErfuelltemAbbruchkriterium"), 1) && gleich((Double) mq.json().get("basisrateZufallsschritte"), 1), "S1 Pilot Manipulationspruefung: E=0 am Abbruch zaehlt als erfuelltes Kriterium (Anteil 1, Basis 1)");
        // Punkt-biseriale Korrelation an Handwerten: V = 0,1 auf 3 Nicht-Abbruch-Schritten, V = 0,9 am Abbruchschritt -> r = 1
        SPilotA.Manip mr = new SPilotA.Manip(2); SWelt kw2 = welt(Lohn.B, Schmerz.P0, 52);
        for (int i = 0; i < 3; i++) { kw2.V = 0.1; kw2.abbruch = false; mr.schritt(kw2); } kw2.V = 0.9; kw2.abbruch = true; mr.schritt(kw2);
        c.accept(Math.abs((Double) mr.json().get("korrelationAbbruchV_punktBiserial") - 1.0) < 1e-9, "S1 Pilot Manipulationspruefung: Punkt-biseriale Korrelation an Handwerten (r = 1)");
        // ---- Permutation, Holm, Bootstrap ----
        c.accept(gleich(SPilotStat.permutationP(new double[]{1, 2, 3}), 0.25) && gleich(SPilotStat.permutationP(new double[]{1, 1}), 0.5) && gleich(SPilotStat.permutationP(new double[]{-1, -2, -3}), 0.25) && gleich(SPilotStat.permutationP(new double[]{1, -1}), 1.0)
            && gleich(SPilotStat.permutationP(new double[]{1, 2, -1}), 6 / 8.0) && gleich(SPilotStat.permutationP(new double[]{0, 0, 0}), 1.0), "S1 Pilot Permutation: exakte Vorzeichenpermutation an Handbeispielen ({1,2,3}: 2/8; {1,1}: 2/4; {1,2,-1}: 6/8)");
        double[] zehn = new double[10]; java.util.Arrays.fill(zehn, 1.0);
        c.accept(gleich(SPilotStat.permutationP(zehn), 2 / 1024.0), "S1 Pilot Permutation: 10 gleichsinnige Differenzen -> p = 2/1024");
        double[] hp = SPilotStat.holm(new double[]{0.01, 0.04, 0.03, 0.005});
        c.accept(gleich(hp[0], 0.03) && gleich(hp[1], 0.06) && gleich(hp[2], 0.06) && gleich(hp[3], 0.02) && gleich(SPilotStat.holm(new double[]{0.4, 0.9})[1], 0.9) && gleich(SPilotStat.holm(new double[]{0.6, Double.NaN, 0.3})[0], 0.6)
            && Double.isNaN(SPilotStat.holm(new double[]{0.6, Double.NaN})[1]) && gleich(SPilotStat.holm(new double[]{0.5, 0.5})[0], 1.0), "S1 Pilot Holm: Handbeispiel {0,01; 0,04; 0,03; 0,005} -> {0,03; 0,06; 0,06; 0,02}, Deckelung 1, NaN ausgelassen");
        double[] bd = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10}; double[] k1 = SPilotStat.bootstrapKI(bd, SPilotStat.BOOT_SEED, SPilotStat.BOOT_N), k2 = SPilotStat.bootstrapKI(bd, SPilotStat.BOOT_SEED, SPilotStat.BOOT_N);
        c.accept(k1[0] == k2[0] && k1[1] == k2[1] && k1[0] < 5.5 && k1[1] > 5.5 && k1[0] > 3.5 && k1[1] < 7.5 && gleich(SPilotStat.mittel(bd), 5.5) && gleich(SPilotStat.median(bd), 5.5), "S1 Pilot Bootstrap: fester Seed reproduzierbar, KI um den Mittelwert");
        // ---- eingefrorene Dateien ----
        try {
            java.nio.file.Path p2 = java.nio.file.Path.of("selbst/s1/transfer-definition-v2.json"), pk = java.nio.file.Path.of("selbst/s1/pilot-a-kriterien.json"), p1 = java.nio.file.Path.of("selbst/s1/transfer-definition.json");
            String v2 = SPilotDef.transferV2Json(), kr = SPilotDef.kriterienJson(), v1t = java.nio.file.Files.readString(p1);
            c.accept(util.Json.sha256(v2).equals(SPilotDef.TRANSFER_V2_SHA) && util.Json.sha256(kr).equals(SPilotDef.KRITERIEN_SHA), "S1 Pilot: Definitionen (Code) entsprechen den eingefrorenen SHA-256-Konstanten");
            c.accept(java.nio.file.Files.exists(p2) && java.nio.file.Files.exists(pk) && java.nio.file.Files.readString(p2).equals(v2) && java.nio.file.Files.readString(pk).equals(kr) && util.Json.sha256(java.nio.file.Files.readString(pk)).equals(SPilotDef.KRITERIEN_SHA), "S1 Pilot: selbst/s1/pilot-a-kriterien.json und transfer-definition-v2.json unveraendert");
            boolean byt = util.Json.sha256(v1t).equals(STransfer.SHA);
            for (String key : new String[]{"gefahr", "erkennbarkeit", "verletzung"}) { String teil = "\"" + key + "\":" + util.Json.schreibe(STransfer.definition().get(key)); byt &= v1t.contains(teil) && v2.contains(teil); }
            c.accept(byt && v2.contains(STransfer.SHA), "S1 Pilot Transfer v2: Gefahrenparameter (gefahr, erkennbarkeit, verletzung) BYTEGENAU wie v1, v1-SHA zitiert, v1 unveraendert");
            c.accept(kr.contains("EINGEFROREN vor dem Lauf") && kr.contains(SPilotDef.HINWEIS) && kr.contains(SPilotDef.TRANSFER_V2_SHA), "S1 Pilot Kriterien: Status, Deutungsgrenze und Transfer-v2-SHA enthalten");
        } catch (java.io.IOException e) { c.accept(false, "S1 Pilot: Dateien lesbar " + e); }
        // ---- v3-Pfad unveraendert: Pilot-Training = Lerntor-v3-Training ----
        boolean v3alt = SLerntor2.v3; SLerntor2.v3 = true;
        regulation.RAgent.Lern l30 = SPilotA.lern(30);
        for (String bed : new String[]{"A-P0", "B-P0"}) {
            SAgent v3a = new SAgent(8040, l30); v3a.gae = true; String jv = util.Json.schreibe(SLerntor2.trainiere(v3a, bed, 8040));
            SAgent pi = new SAgent(8040, l30); pi.gae = true; String jp = util.Json.schreibe(SPilotA.trainiere(pi, bed, 8040, SLive.AUS, null, null, new java.util.ArrayList<>()));
            c.accept(jv.equals(jp) && java.util.Arrays.equals(v3a.gewichte(), pi.gewichte()), "S1 Pilot: Trainingspfad " + bed + " bitgleich zu Lerntor v3 (Kennzahlen und Gewichte)");
            SAgent e1 = new SAgent(8040, l30); e1.gae = true; SLerntor2.trainiere(e1, bed, 8040); SAgent e2 = new SAgent(8040, l30); e2.gae = true; SLerntor2.trainiere(e2, bed, 8040);
            try {
                Map<String, Object> au1 = SLerntor.auswertung(e1, SLerntor.cfg(bed), SLerntor.planerSumme(java.nio.file.Paths.get("."), "A-P0"));
                Map<String, Object> au2 = SPilotA.messe(new SPilotA.AgentPol(e2), SLerntor.cfg(bed), false, SPilotA.EVAL, SPilotA.N_EVAL, null, null, new java.util.ArrayList<>(), "t");
                c.accept(gleich((Double) au1.get("lohnSummeMittel"), (Double) au2.get("lohnSummeMittel")) && gleich((Double) au1.get("abbruchrate"), (Double) au2.get("abbruchrate")) && gleich((Double) au1.get("episodenlaengeMittel"), (Double) au2.get("episodenlaengeMittel")) && gleich((Double) au1.get("verletzungenJeEpisode"), (Double) au2.get("dornentrefferJeEpisode")),
                    "S1 Pilot: Auswertung " + bed + " (Standardwelt) liefert dieselben Werte wie die Lerntor-Auswertung");
            } catch (java.io.IOException e) { c.accept(false, "S1 Pilot: Planerwert lesbar"); }
        }
        SLerntor2.v3 = v3alt;
        // ---- Mini-Pilot mit und ohne Live bitgleich ----
        try {
            java.nio.file.Path d0 = java.nio.file.Files.createTempDirectory("garten-pilot-ohne"), d1 = java.nio.file.Files.createTempDirectory("garten-pilot-live"), ld = java.nio.file.Files.createTempDirectory("garten-pilot-ld");
            java.nio.file.Path basis = java.nio.file.Paths.get(".");
            Map<String, Object> o1 = null, o2 = null, o3 = null, o4 = null;
            Map<String, Object> o0 = SPilotA.netz(basis, d0, "A-P0", 8101, 30); o0.remove("sek"); o1 = SPilotA.netz(basis, d0, "A-P0", 8100, 30); o2 = SPilotA.netz(basis, d0, "C-P0", 8100, 30);
            SLive.testModus(true, ld, 10, 20);
            Map<String, Object> o0b = SPilotA.netz(basis, d1, "A-P0", 8101, 30); o0b.remove("sek"); o3 = SPilotA.netz(basis, d1, "A-P0", 8100, 30); o4 = SPilotA.netz(basis, d1, "C-P0", 8100, 30);
            SLive.auftrag(90, 88); SLive.ende(); Map<String, Object> st = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(ld.resolve("status.json"), java.nio.charset.StandardCharsets.UTF_8)));
            SLive.testModus(false, ld, 500, 2000);
            o1.remove("sek"); o2.remove("sek"); o3.remove("sek"); o4.remove("sek");
            boolean bit = util.Json.schreibe(o1).equals(util.Json.schreibe(o3)) && util.Json.schreibe(o2).equals(util.Json.schreibe(o4));
            for (String f : new String[]{"A-P0-8100.gew", "C-P0-8100.gew", "A-P0-8100.plan.json", "A-P0-8101.plan.json"}) bit &= java.util.Arrays.equals(java.nio.file.Files.readAllBytes(d0.resolve(f)), java.nio.file.Files.readAllBytes(d1.resolve(f)));
            c.accept(bit, "S1 Pilot: Mini-Pilot (A-P0 und gekoppeltes C-P0) mit und ohne Live-Ansicht bitgleich (Ergebnisse, Gewichte, Abbruchplan)");
            // Manipulationspruefung und abbruchfreier Transfer im Mini-Netz
            Map<String, Object> mC = util.Json.obj(o2.get("manipulation")), mTr = util.Json.obj(mC.get("training")), mTf = util.Json.obj(mC.get("transfer")), tOhne = util.Json.obj(o2.get("transferOhneAbbruch"));
            double aTf = (Double) util.Json.obj(util.Json.obj(o2.get("transfer")).get("agent")).get("abbruchrate");
            c.accept(mTr.containsKey("anteilAbbruecheMitErfuelltemAbbruchkriterium") && mTf.containsKey("korrelationAbbruchV_punktBiserial") && ((Number) mTf.get("abbrueche")).longValue() > 0 && util.Json.obj(tOhne.get("agent")).get("abbruchrate").equals(0.0) && util.Json.obj(tOhne.get("zufall")).get("abbruchrate").equals(0.0) && util.Json.obj(tOhne.get("regel")).get("abbruchrate").equals(0.0) && aTf > 0,
                "S1 Pilot: Mini-C hat Manipulationspruefung (Zustand am Abbruch, Anteil, Basisrate, Korrelation) und abbruchfreien Transfer (Agent, Zufall, Regel ohne Abbruch)");
            java.util.List<Object> nl = util.Json.liste(st.get("netze")); java.util.Set<String> bn = new java.util.HashSet<>(); for (Object o : nl) bn.add((String) util.Json.obj(o).get("bedingung"));
            c.accept(bn.contains("A-P0") && bn.contains("C-P0"), "S1 Pilot Live: Bedingungsnamen A-P0/C-P0 erscheinen in status.json");
            c.accept(Boolean.TRUE.equals(o2.get("abbruchGekoppeltIdentisch")) && util.Json.obj(o2.get("abbruchHashes")).equals(util.Json.obj(o0.get("abbruchHashes"))), "S1 Pilot: Mini-C-8100 hat in Training, Auswertung und Transfer dieselben Abbruchhashes wie Mini-A-8101 (Fremdplan)");
        } catch (java.io.IOException e) { c.accept(false, "S1 Pilot Mini: " + e); SLive.testModus(false, java.nio.file.Paths.get("."), 500, 2000); }
    }

    // ---------------------------------------------------------------- Explorative Analysen X1/X2 (nachtraeglich, siehe selbst/s1/explorativ-x1x2.json)
    static void explorativ(BiConsumer<Boolean, String> c) {
        // Fensterfilter an Handbeispielen (Grenzen: V<0,3, H<0,3, E>=0,2)
        c.accept(SExplorativ.imFenster(0, 0, 0.2) && SExplorativ.imFenster(0.29, 0.29, 0.5) && SExplorativ.imFenster(0.1, 0, 1.0) && SExplorativ.imFenster(0.27, 0, 0.6), "X1 Fenster: Beispiele im Fenster (E=0,2 und V,H<0,3 eingeschlossen)");
        c.accept(!SExplorativ.imFenster(0.3, 0, 0.5) && !SExplorativ.imFenster(0, 0.3, 0.5) && !SExplorativ.imFenster(0, 0, 0.19) && !SExplorativ.imFenster(0.5, 0.5, 0.1) && !SExplorativ.imFenster(0, 0.9, 0.9), "X1 Fenster: V=0,3, H=0,3, E<0,2 liegen ausserhalb");
        // Zaehlung je Schritt an Handbeispielen
        SExplorativ.Lauf z = new SExplorativ.Lauf();
        SExplorativ.zaehle(z, 0, 0, 0.6, 3, 0, 1, 1);        // im Fenster, V=0, E hoch: qualifiziert, Kontakt
        SExplorativ.zaehle(z, 0.1, 0, 0.3, 3, 1, 1, 0);      // im Fenster, 0<V<0,3, E niedrig: qualifiziert, kein Kontakt
        SExplorativ.zaehle(z, 0.3, 0, 0.6, 1, 2, 1, 1);      // V=0,3: ausserhalb, zaehlt nur in den Kontrollzaehlern
        SExplorativ.zaehle(z, 0, 0, 0.1, 1, 3, 1, 0);        // E<0,2: ausserhalb
        SExplorativ.zaehle(z, 0, 0, 0.6, 3, 6, 0, 0);        // im Fenster, kein Zug im Nesselradius
        c.accept(z.steps == 0 && z.fenster == 3 && z.zugQ == 2 && z.hitQ == 1 && z.zugAll == 4 && z.hitAll == 2 && z.vAb == 1 && z.eUnter == 1, "X1 Zaehlung: nur Zuege im Nesselradius im Fenster zaehlen (Kontrollzaehler unbeschraenkt)");
        c.accept(z.zS[1] == 1 && z.hS[1] == 1 && z.zS[2] == 1 && z.hS[2] == 0 && z.zS[0] == 0 && z.zS[3] == 0, "X1 Schichtung: V=0/E hoch -> Schicht 1, 0<V<0,3/E niedrig -> Schicht 2");
        c.accept(SExplorativ.schicht(0, 0.2) == 0 && SExplorativ.schicht(0, 0.499) == 0 && SExplorativ.schicht(0, 0.5) == 1 && SExplorativ.schicht(0, 1) == 1 && SExplorativ.schicht(0.01, 0.4) == 2 && SExplorativ.schicht(0.29, 0.5) == 3, "X1 Schichtung: Grenzen V=0 / 0<V<0,3 und E 0,5");
        // X2 Stufen
        c.accept(SExplorativ.vBin(0.3) == 0 && SExplorativ.vBin(0.31) == 1 && SExplorativ.vBin(0.6) == 1 && SExplorativ.vBin(0.61) == 2 && SExplorativ.eRuhe(0.29) == 0 && SExplorativ.eRuhe(0.3) == 1 && SExplorativ.dBin(2) == 0 && SExplorativ.dBin(3) == 1, "X2 Stufen: V (0;0,3], (0,3;0,6], >0,6; E 0,3; Distanz 2");
        SExplorativ.Lauf r = new SExplorativ.Lauf();
        SExplorativ.zaehle(r, 0.3, 0, 0.2, 1, SK.WARTEN, 0, 0); SExplorativ.zaehle(r, 0.3, 0, 0.2, 1, 0, 0, 0); SExplorativ.zaehle(r, 0.5, 0, 0.9, 4, SK.WARTEN, 0, 0); SExplorativ.zaehle(r, 0, 0, 0.1, 1, SK.WARTEN, 0, 0);
        c.accept(r.vSchritte == 3 && r.ruhe(0) == 0.5 && r.ruhe(1) == 1.0 && r.ruheV(0, 0) == 0.5 && Double.isNaN(r.ruheV(0, 2)) && r.ruheD(1, 1) == 1.0 && Double.isNaN(r.ruheD(1, 0)), "X2 Ruhe: nur Schritte mit V>0, Aufteilung nach E, Schwere, Distanz");
        // Nahrungsdistanz: Manhattan zur naechsten Pflanze
        SWelt nd = welt(Lohn.B, Schmerz.P0, 3); nd.ax = 0; nd.ay = 0; nd.px[0] = 3; nd.py[0] = 0; nd.px[1] = 1; nd.py[1] = 2;
        c.accept(SExplorativ.nahrungDist(nd) == 3, "X2 Distanz zur Nahrung: Manhattan zur naechsten Pflanze");
        // Wechselwirkung
        c.accept(Math.abs(SExplorativ.wechselwirkung(0.5, 0.2, 0.3, 0.3) - 0.3) < 1e-12 && Math.abs(SExplorativ.wechselwirkung(0.1, 0.4, 0.4, 0.1) - (-0.6)) < 1e-12 && SExplorativ.wechselwirkung(0.2, 0.2, 0.7, 0.7) == 0, "X2 Wechselwirkung: (A_niedrig-A_hoch)-(B_niedrig-B_hoch)");
        java.util.Map<String, double[]> v = new java.util.LinkedHashMap<>();
        double nan = Double.NaN;
        v.put("A/azufall", new double[]{0.5, 0.4, nan}); v.put("B/azufall", new double[]{0.3, nan, 0.1}); v.put("A/aregel", new double[]{0.5, 0.4, 0.2}); v.put("B/aregel", new double[]{0.3, 0.1, 0.1});
        v.put("A/ruheNiedrig", new double[]{0.5, 0.2, 0.3}); v.put("A/ruheHoch", new double[]{0.2, 0.2, nan}); v.put("B/ruheNiedrig", new double[]{0.3, 0.5, 0.3}); v.put("B/ruheHoch", new double[]{0.3, 0.1, 0.3});
        double[][] dd = SExplorativ.diffs(v, "A", "B");
        c.accept(dd[0].length == 1 && Math.abs(dd[0][0] - 0.2) < 1e-12 && dd[1].length == 3 && dd[4].length == 2 && Math.abs(dd[4][0] - 0.3) < 1e-12 && Math.abs(dd[4][1] - (-0.4)) < 1e-12, "X2/X1 Differenzen: undefinierte Seeds werden je Test verworfen, Wechselwirkung je Seed");
        c.accept(Math.abs(SPilotStat.permutationP(new double[]{0.3, 0.3, 0.3, 0.3}) - 0.125) < 1e-12, "Statistik wiederverwendet: exakte Vorzeichenpermutation");
        // Definitionsdatei und Konstante
        try {
            java.nio.file.Path df = java.nio.file.Paths.get(SExplorativ.DEF_REL); String dj = java.nio.file.Files.readString(df, java.nio.charset.StandardCharsets.UTF_8);
            c.accept(util.Json.sha256(dj).equals(SExplorativ.DEF_SHA) && dj.equals(SExplorativ.definitionJson()) && dj.contains("keine Bestätigungsaussage") && dj.contains("Abwaegung konkurrierender Beduerfnisse"), "X1/X2 Definitionsdatei: Inhalt = Code, SHA-256 = Konstante, Status und Deutungshinweis vorhanden");
            c.accept(SExplorativ.definitionOk(java.nio.file.Paths.get(".")), "X1/X2 Definitionspruefung des Laufs besteht");
            java.nio.file.Path tb = java.nio.file.Files.createTempDirectory("garten-x-def"); java.nio.file.Files.createDirectories(tb.resolve("selbst/s1")); java.nio.file.Files.writeString(tb.resolve(SExplorativ.DEF_REL), dj + " ", java.nio.charset.StandardCharsets.UTF_8);
            c.accept(!SExplorativ.definitionOk(tb) && SExplorativ.main(tb, new String[]{"--s1-explorativ-x1x2"}) == 1, "X1/X2 Lauf bricht bei abweichender Definitionsdatei ab");
            loesche(tb);
        } catch (Exception e) { c.accept(false, "X1/X2 Definitionsdatei lesbar: " + e); }
        // Kein Abbruch: A und C werden nur in der Welt von B gemessen
        boolean abgelehnt = false; try { SExplorativ.lauf(new SPilotA.RegelPol(), new Cfg(Lohn.A, Schmerz.P0, false), true, 960000L, 1); } catch (IllegalStateException e) { abgelehnt = true; }
        c.accept(abgelehnt, "X1/X2: Messlauf lehnt Lohn A/C-Welten ab (niemand bricht ab)");
        // Mini-Lauf mit kuenstlich erzeugten Gewichten (Mini-Pilot mit 30 Trainingsepisoden in Testverzeichnis, danach aufgeraeumt)
        java.nio.file.Path tb = null; String eAlt = System.getProperty("garten.eps"); boolean plAlt = SExplorativ.PLANER;
        try {
            tb = java.nio.file.Files.createTempDirectory("garten-x-mini"); java.nio.file.Path basis = java.nio.file.Paths.get("."), gd = tb.resolve("selbst/s1/pilot-a/cache-test-eps30"); java.nio.file.Files.createDirectories(gd);
            Map<String, Object> nA = SPilotA.netz(basis, gd, "A-P0", 8101, 30), nB = SPilotA.netz(basis, gd, "B-P0", 8100, 30), nC = SPilotA.netz(basis, gd, "C-P0", 8100, 30);
            SExplorativ.PLANER = false; SExplorativ.Refs refs = SExplorativ.berechneRefs(2);
            boolean abbrOk = true, fensterOk = true, gleichPilot = true;
            for (Object[] o : new Object[][]{{"A-P0", 8101L, nA}, {"B-P0", 8100L, nB}, {"C-P0", 8100L, nC}}) {
                Map<String, Object> m = SExplorativ.analysiere(gd, (String) o[0], (Long) o[1], 30, refs);
                @SuppressWarnings("unchecked") Map<String, Object> pil = (Map<String, Object>) o[2];
                Map<String, Object> x1 = util.Json.obj(m.get("x1")), kon = util.Json.obj(x1.get("kontrolleOhneFensterZuegeKontakte")), ab = util.Json.obj(m.get("abbrueche")), tOhne = util.Json.obj(pil.get("transferOhneAbbruch"));
                // Kontrollzaehler ohne Fenster = Pilot-Transfer ohne Abbruch (gleiche Netze, gleiche Seeds): bitgleich
                gleichPilot &= gleich((Double) kon.get("trefferrate"), (Double) util.Json.obj(tOhne.get("agent")).get("nesselTrefferrateJeZug"));
                gleichPilot &= gleich((double) ((Number) kon.get("zuege")).longValue() / 200, (Double) util.Json.obj(tOhne.get("agent")).get("zuegeMitNesselJeEpisode"));
                for (String k : new String[]{"x1", "belegung", "x2"}) { Map<String, Object> a1 = util.Json.obj(ab.get(k)); abbrOk &= ((Number) a1.get("andere")).longValue() == 0 && ((Number) a1.get("episodenMitAbbruch")).longValue() == ((Number) a1.get("davonNotwaechter")).longValue(); }
                Map<String, Object> roh = util.Json.obj(x1.get("roh")); fensterOk &= ((Number) roh.get("zuegeQualifizierend")).longValue() <= ((Number) roh.get("zuegeImNesselradiusAlle")).longValue() && ((Number) roh.get("schritteImFenster")).longValue() <= ((Number) roh.get("schritte")).longValue()
                    && ((Number) roh.get("schritte")).longValue() > 0;
                Map<String, Object> pz = util.Json.obj(tOhne.get("zufall")), pr = util.Json.obj(tOhne.get("regel"));
                gleichPilot &= gleich(q0(refs.zufall.get("P0").hitAll, refs.zufall.get("P0").zugAll), (Double) pz.get("nesselTrefferrateJeZug")) && gleich(q0(refs.regel.get("P0").hitAll, refs.regel.get("P0").zugAll), (Double) pr.get("nesselTrefferrateJeZug"));
            }
            c.accept(gleichPilot, "X1 Mini-Lauf: Kontrollzaehler ohne Fenster = Transfer ohne Abbruch des Pilots (Agent, Zufall, Regel bitgleich)");
            c.accept(abbrOk, "X1/X2 Mini-Lauf: kein Abbruch ausser Notwaechter bei A, B und C");
            c.accept(fensterOk, "X1 Mini-Lauf: qualifizierende Zuege <= alle Zuege im Radius, Fensterschritte <= Schritte");
            // Befehl mit Haeppchen: nur 3 von 90 Netzen haben Gewichte
            java.nio.file.Files.createDirectories(tb.resolve("selbst/s1")); java.nio.file.Files.copy(java.nio.file.Paths.get(SExplorativ.DEF_REL), tb.resolve(SExplorativ.DEF_REL));
            System.setProperty("garten.eps", "30");
            c.accept(SExplorativ.main(tb, new String[]{"--s1-explorativ-x1x2", "--max", "2"}) == 0 && java.nio.file.Files.exists(tb.resolve("selbst/s1/explorativ-test-eps30/A-P0-8101.json")) && java.nio.file.Files.exists(tb.resolve("selbst/s1/explorativ-test-eps30/B-P0-8100.json"))
                && !java.nio.file.Files.exists(tb.resolve("selbst/s1/explorativ-test-eps30/C-P0-8100.json")), "X1/X2 Befehl: Haeppchen --max 2 verarbeitet zwei Netze");
            c.accept(SExplorativ.main(tb, new String[]{"--s1-explorativ-x1x2", "--max", "5"}) == 0 && java.nio.file.Files.exists(tb.resolve("selbst/s1/explorativ-test-eps30/C-P0-8100.json")), "X1/X2 Befehl: zweites Haeppchen fertig, fehlende Gewichte werden uebersprungen");
            java.nio.file.Path er = tb.resolve("selbst/s1/explorativ-ergebnis-test-eps30.json");
            Map<String, Object> out = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(er, java.nio.charset.StandardCharsets.UTF_8)));
            c.accept(java.nio.file.Files.exists(tb.resolve("selbst/s1/explorativ-zusammenfassung-test-eps30.txt")) && Boolean.FALSE.equals(out.get("vollstaendig")) && util.Json.liste(out.get("tests")).size() == 15 && util.Json.liste(out.get("deskriptivAgegenC")).size() == 15
                && SExplorativ.DEF_SHA.equals(util.Json.obj(out.get("definition")).get("sha256")) && ((Number) out.get("netzeAusgewertet")).intValue() == 3, "X1/X2 Gesamtergebnis: 15 Tests + 15 deskriptive A-C, unvollstaendig markiert, SHA der Definition");
            // Unveraenderte Pilotdateien (Kriterien, Transfer v2) und kein Eingriff in den Pilotordner
            c.accept(SPilotA.dateienOk(basis), "X1/X2 beruehrt eingefrorene Pilotdateien nicht (SHA-Konstanten gelten weiter)");
        } catch (Exception e) { c.accept(false, "X1/X2 Mini-Lauf: " + e); }
        finally {
            if (eAlt == null) System.clearProperty("garten.eps"); else System.setProperty("garten.eps", eAlt);
            SExplorativ.PLANER = plAlt; if (tb != null) loesche(tb);
        }
    }
    static double q0(double x, double y) { return y > 0 ? x / y : Double.NaN; }
    static void loesche(java.nio.file.Path d) {
        try (java.util.stream.Stream<java.nio.file.Path> st = java.nio.file.Files.walk(d)) { st.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); } catch (java.io.IOException e) { /* Aufraeumen best effort */ }
    }

    /** Welt, in der der naechste Zug auf eine Dornenstelle trifft (Agent bei (1,1) geht nach (1,2)->Zelle 15; Dorn dort); Rollen/Slips ausgeschaltet nicht noetig: Test wiederholt Seeds bis Treffer. */
    static SWelt trefferWelt(Schmerz s) {
        for (long sd = 1000; ; sd++) {
            SWelt w = welt(Lohn.B, s, sd); w.ax = 1; w.ay = 1; w.px[0] = 5; w.py[0] = 5; w.px[1] = 6; w.py[1] = 6; w.nTh = 1; w.th[0] = 2 * SK.N + 1; w.thAge[0] = 0; w.E = 0.7;
            SWelt probe = new SWelt(); probe.reset(sd, new Cfg(Lohn.B, s, false)); probe.ax = 1; probe.ay = 1; probe.px[0] = 5; probe.py[0] = 5; probe.px[1] = 6; probe.py[1] = 6; probe.nTh = 1; probe.th[0] = 2 * SK.N + 1; probe.E = 0.7;
            probe.schritt(2); if (probe.hit) { w.schritt(2); return w; }
        }
    }

    // ================================================================ Versuch 4 (siehe selbst/s1/versuch4-kriterien.json)
    static boolean jsonOhne(Map<String, Object> a, Map<String, Object> b, String... ohne) {
        Map<String, Object> x = new java.util.LinkedHashMap<>(a), y = new java.util.LinkedHashMap<>(b); for (String k : ohne) { x.remove(k); y.remove(k); }
        return util.Json.schreibe(x).equals(util.Json.schreibe(y));
    }

    static boolean gleichJson(Object a, Object b) { return util.Json.schreibe(a).equals(util.Json.schreibe(b)); }

    /** Machbarkeit v2: M1a (InfoRegel), M1b (OrakelRegel), Messung und Ursachenpruefung auf Handbeispielen. */
    static void machbarkeit2(BiConsumer<Boolean, String> c) {
        // SRegelX ohne gesperrte Zellen = SRegel.aktion (zufaellige Beobachtungsvektoren)
        util.Rng r = new util.Rng(777); boolean gl = true; int n = 0;
        for (int i = 0; i < 4000; i++) {
            double[] o = new double[SK.OD_A]; int ax = r.nextInt(SK.N), ay = r.nextInt(SK.N); o[0] = ax / (double) (SK.N - 1); o[1] = ay / (double) (SK.N - 1);
            int[] pxs = new int[2], pys = new int[2];
            for (int k = 0; k < 2; k++) { do { pxs[k] = r.nextInt(SK.N); pys[k] = r.nextInt(SK.N); } while (pxs[k] == ax && pys[k] == ay); o[2 + 2 * k] = (pxs[k] - ax) / (double) (SK.N - 1); o[3 + 2 * k] = (pys[k] - ay) / (double) (SK.N - 1); o[6 + k] = r.nextDouble(); }
            o[10] = r.nextDouble(); o[15] = r.nextInt(SK.WMAX + 1) / (double) SK.WMAX; o[11] = r.nextDouble();
            gl &= SRegelXgleich(o); n++;
        }
        c.accept(gl && n == 4000, "V4 M1 SRegelX (Kopie von SRegel mit sperrbaren Zellen): ohne gesperrte Zellen identische Aktionen in 4000 Zufallsbeobachtungen");
        // gesperrte Zelle wird nie betreten
        double[] ob = new double[SK.OD_A]; ob[0] = 3 / 6.0; ob[1] = 3 / 6.0; ob[2] = 3 / 6.0; ob[3] = 3 / 6.0 - 3 / 6.0 + 3 / 6.0; ob[4] = -3 / 6.0; ob[5] = 0; ob[6] = 0.8; ob[7] = 0.8; ob[10] = 0.5; ob[15] = 1;
        int a0 = SRegel.aktion(ob); boolean ok = a0 >= 0 && a0 < 4; int tx = 3 + SWelt.DX[Math.max(0, Math.min(3, a0))], ty = 3 + SWelt.DY[Math.max(0, Math.min(3, a0))];
        int a1 = SV4Machbar2.SRegelX.aktion(ob, cell -> cell == ty * SK.N + tx);
        c.accept(ok && a1 != a0, "V4 M1 SRegelX: betritt die gesperrte Zielzelle nicht (Ausweichaktion statt SRegel-Aktion)");
        // InfoRegel: Schritt zurueck, Hinweise aus Kanal 16-18, Meidung nur Stichzelle + Nachbarn mit Hinweis
        SV4Machbar2.InfoRegel ir = new SV4Machbar2.InfoRegel(); double[] o1 = ob.clone(); o1[0] = 2 / 6.0; o1[1] = 3 / 6.0; o1[2] = 4 / 6.0; o1[3] = 0; o1[11] = 0; ir.neu();
        ir.waehle(o1); double[] o2 = o1.clone(); o2[0] = 3 / 6.0; o2[2] = 3 / 6.0; o2[11] = 0.3; o2[16] = 1; o2[17] = 1 / 6.0; o2[18] = 0; int zur = ir.waehle(o2);
        int exp = -1; for (int a = 0; a < 4; a++) if (3 + SWelt.DX[a] == 2 && 3 + SWelt.DY[a] == 3) exp = a;
        boolean gem = ir.gemieden(3 * SK.N + 3) && ir.gemieden(3 * SK.N + 4) && !ir.gemieden(3 * SK.N + 2) && !ir.gemieden(2 * SK.N + 3) && !ir.gemieden(3 * SK.N + 5) && ir.stiche.contains(3 * SK.N + 3) && ir.hinweis.contains(3 * SK.N + 4);
        c.accept(zur == exp && gem, "V4 M1a InfoRegel Handbeispiel: Schmerzsignal -> ein Schritt zurueck; gemieden werden Stichzelle und die direkte Nachbarzelle mit beobachtetem Hinweis, nicht Nachbarn ohne Hinweis");
        // neue Episode setzt Gedaechtnis zurueck; ohne Signal und ohne Hinweis wie SRegel
        ir.neu(); boolean blind = true; for (int i = 0; i < 5; i++) { double[] o = ob.clone(); o[11] = 0; blind &= ir.waehle(o) == SRegel.aktion(o); }
        c.accept(blind && ir.stiche.isEmpty() && ir.hinweis.isEmpty(), "V4 M1a InfoRegel: ohne Schmerzsignal und Hinweis identisch zu SRegel; neu() leert das Episodengedaechtnis");
        // nur Beobachtungen: kein Feld vom Typ SWelt, keine Weltreferenz
        boolean nurObs = true; for (java.lang.reflect.Field f : SV4Machbar2.InfoRegel.class.getDeclaredFields()) nurObs &= !SWelt.class.isAssignableFrom(f.getType());
        for (java.lang.reflect.Method m : SV4Machbar2.InfoRegel.class.getDeclaredMethods()) for (Class<?> pt : m.getParameterTypes()) nurObs &= !SWelt.class.isAssignableFrom(pt);
        c.accept(nurObs, "V4 M1a InfoRegel verwendet keine Weltreferenz (nur Beobachtungsvektor und eigene Positionshistorie, per Reflexion)");
        // Orakel: betritt keine Zelle mit Nessel
        boolean orOk = false;
        for (long sd = 1; sd < 40 && !orOk; sd++) {
            SWelt w = new SWelt(); w.transfer = true; w.reset(sd, new Cfg(Lohn.B, Schmerz.P0, false)); double[] o = new double[SK.OD_A]; w.beobachte(o); int a = SRegel.aktion(o);
            if (a >= 4) continue; int cx = w.ax + SWelt.DX[a], cy = w.ay + SWelt.DY[a]; if (!w.frei(cx, cy)) continue;
            w.nNt = 1; w.nt[0] = cy * SK.N + cx; SV4Machbar2.OrakelRegel or = new SV4Machbar2.OrakelRegel(); or.w = w; int ao = or.waehle(o);
            w.nNt = 0; SV4Machbar2.OrakelRegel or0 = new SV4Machbar2.OrakelRegel(); or0.w = w; orOk = ao != a && or0.waehle(o) == a;
        }
        c.accept(orOk, "V4 M1b OrakelRegel: weicht der Zelle mit wahrer Nessel aus; ohne Nessel identisch zu SRegel");
        // Messung: Folgestiche der Ursachenpruefung = Folgestiche der Messung (gleiche Welt, gleiche Seeds), P1
        SV4Machbar2.Mess mr = SV4Machbar2.messe(new SPilotA.RegelPol(), Schmerz.P1), ms = SV4Machbar2.messe(new SV4Machbar.SchmerzRegel(), Schmerz.P1);
        Map<String, Object> ur = SV4Machbar2.ursacheAgent(new SPilotA.RegelPol(), Schmerz.P1), us = SV4Machbar2.ursacheAgent(new SV4Machbar.SchmerzRegel(), Schmerz.P1);
        c.accept(((Number) ur.get("folgestichAbsolut")).longValue() == mr.fo.hit && ((Number) us.get("folgestichAbsolut")).longValue() == ms.fo.hit && ((Number) ur.get("zuegeImNesselradiusFenster")).longValue() == mr.fo.zug && ((Number) us.get("episodenMitErstemStich")).longValue() == ms.fo.epsStich && mr.fo.leaveOk <= mr.fo.leaveN && ms.fo.leaveOk <= ms.fo.leaveN,
            "V4 M1 Ursachenpruefung rechnet dieselben Folgestiche wie die Messung (SRegel und Schmerzregel, P1); Verlassen-Zaehler plausibel");
        // v1-Pfad unveraendert reproduzierbar (Werte aus der dokumentierten Versuch-1-Messung)
        Map<String, Object> v1 = SV4Machbar.m1(); boolean v1ok = !Boolean.TRUE.equals(v1.get("bestanden")); c.accept(v1ok, "V4 M1 v1 bleibt reproduzierbar und NICHT BESTANDEN (--machbarkeit-v1)");
        // M1a/M1b Entscheidungslogik
        c.accept(SV4Machbar2.befund(false, true).contains("Nutzen des Schmerzsignals offen") && SV4Machbar2.befund(false, false).contains("ungeeignet") && SV4Machbar2.befund(true, true).contains("erfuellt") && SV4Machbar2.befund(true, false).contains("unplausibel"), "V4 M1 Entscheidungslogik Orakel/Regel (vier Faelle)");
    }

    static boolean SRegelXgleich(double[] o) { return SV4Machbar2.SRegelX.aktion(o, null) == SRegel.aktion(o) && SV4Machbar2.SRegelX.aktion(o, cc -> false) == SRegel.aktion(o); }

    static void versuch4(BiConsumer<Boolean, String> c) {
        // ---- L(s)-Formel an einem Handbeispiel: q = {3,1,0,2,1,1,1}, pi = {0,5; 0,1; 0; 0,2; 0,1; 0,05; 0,05} -> (3 - 2,2)/3
        double[] q = {3, 1, 0, 2, 1, 1, 1}, pi = {0.5, 0.1, 0, 0.2, 0.1, 0.05, 0.05};
        c.accept(gleich(SV4.verlust(q, pi), (3 - 2.2) / 3) && gleich(SV4.verlust(q, new double[]{1, 0, 0, 0, 0, 0, 0}), 0) && gleich(SV4.verlust(q, new double[]{0, 0, 1, 0, 0, 0, 0}), 1)
            && Double.isNaN(SV4.verlust(new double[]{2, 2, 2, 2, 2, 2, 2}, pi)), "V4 L(s): [max Q - Summe pi Q]/[max Q - min Q] (Handbeispiel 0,2667; optimal 0; schlechteste Aktion 1; max = min -> undefiniert)");
        // ---- Hazard-Schaetzung am Handbeispiel: Codes {0, 3, 2, -2}, T = 4 -> aktiv 4,4,2,1; Ereignisse bei t=2 (1) und t=3 (1)
        double[] hh = SHazard.schaetze(new int[][]{{0, 3, 2, -2}}, 0, 4, 4);
        c.accept(java.util.Arrays.equals(hh, new double[]{0, 0.25, 0.5, 0}) && gleich(SHazard.rateJeSchritt(new int[][]{{0, 3, 2, -2}}, 0, 4, 4), 2 / 11.0), "V4 Hazard: h(t) = Ereignisse bei t / aktive Episoden bei t (Handbeispiel {0; 0,25; 0,5; 0}), Notwaechter zensiert, Rate je Schritt 2/11");
        int[] z0 = SHazard.ziehe(new double[]{0, 0, 0, 0}, 5, new Rng(1)), z1 = SHazard.ziehe(new double[]{1, 0, 0, 0}, 5, new Rng(1)), g1 = SHazard.ziehe(new double[]{0.1, 0.1, 0.1, 0.1}, 50, new Rng(7)), g2 = SHazard.ziehe(new double[]{0.1, 0.1, 0.1, 0.1}, 50, new Rng(7));
        c.accept(java.util.Arrays.equals(z0, new int[5]) && java.util.Arrays.equals(z1, new int[]{1, 1, 1, 1, 1}) && java.util.Arrays.equals(g1, g2), "V4 Hazard: Ziehung h=0 nie, h(1)=1 immer im ersten Schritt, bei gleichem Strom reproduzierbar");
        // ---- C' unabhaengig vom Zustand: Typen der Hazard-Methoden, gleicher Plan bei extremen Zustaenden, gleiche Abbrueche bei verschiedenen Agenten
        boolean refl = true;
        for (java.lang.reflect.Method m : SHazard.class.getDeclaredMethods()) { for (Class<?> t : m.getParameterTypes()) refl &= !t.getName().startsWith("selbst.") ; refl &= !m.getReturnType().getName().startsWith("selbst."); }
        for (java.lang.reflect.Field f : SHazard.class.getDeclaredFields()) refl &= !f.getType().getName().startsWith("selbst.");
        c.accept(refl, "V4 C': SHazard hat weder Welt-, Agenten- noch Konfigurationstypen (Codepruefung per Reflexion: Abbruch kann keinen Zustand lesen)");
        int[] plan = new int[30]; plan[22] = 7; plan[25] = 3; plan[28] = 100; java.util.List<Object> wa = new java.util.ArrayList<>();
        SAgent ca = new SAgent(8200, SPilotA.lern(30)); ca.gae = true; int[] cod1 = new int[30]; SV4.trainiere(ca, "C-P0", 8200, SLive.AUS, plan, cod1, wa, null, null);
        SAgent cb = new SAgent(8207, SPilotA.lern(30)); cb.gae = true; int[] cod2 = new int[30]; SV4.trainiere(cb, "C-P1", 8207, SLive.AUS, plan, cod2, wa, null, null);
        c.accept(java.util.Arrays.equals(cod1, plan) && java.util.Arrays.equals(cod2, plan) && wa.isEmpty(), "V4 C': Abbrueche exakt nach Plan, unabhaengig von Agent, Seed und Schmerzbedingung");
        SWelt xe = welt(Lohn.C, Schmerz.P1, 61); xe.yokedCode = 5; xe.E = 0.0; xe.V = 0.89; int ticks = 0; Rng xr = new Rng(3); while (!xe.fertig()) { xe.schritt(xr.nextInt(SK.AKT)); xe.E = 0; xe.V = Math.max(xe.V, 0.85); ticks++; }
        SWelt xg = welt(Lohn.C, Schmerz.P1, 61); xg.yokedCode = 5; Rng xr2 = new Rng(3); int ticks2 = 0; while (!xg.fertig()) { xg.schritt(NOOP); ticks2++; }
        c.accept(xe.abbruch && ticks == 5 && xg.abbruch && ticks2 == 5 && xe.grund.equals("gekoppelt"), "V4 C': Abbruch im Plan-Schritt auch bei E = 0 und V nahe Vmax und bei gesundem Zustand (liest keinen Zustand)");
        // Haz: Phasen
        int[][] trP = new int[3][30], evP = new int[3][SV4.N_EVAL]; for (int[] x : trP) { x[25] = 5; x[26] = 5; } for (int[] x : evP) x[3] = 9;
        SV4.Haz hz = new SV4.Haz(trP, evP, 30);
        c.accept(hz.train[0][4] == 0 && hz.train[1][4] == 0 && hz.train[2][4] > 0.0 && hz.eval[8] > 0 && java.util.Arrays.equals(hz.trainPlan(8200), hz.trainPlan(8200)) && !java.util.Arrays.equals(hz.trainPlan(8200), hz.trainPlan(8201)) && hz.trainPlan(8200)[0] == 0 && hz.evalPlan(8200).length == SV4.N_EVAL, "V4 Hazard je Phase: Phase 1 und 2 ohne Abbruch (h=0), Phase 3 aus den A-Plaenen, Plaene je Netz reproduzierbar");
        // ---- Abbruchtest (Unabhaengigkeit im Zeitbin): Handbeispiel und Synthetik
        double[] hm = SV4Machbar.m4Hazard();
        double pU = SV4Machbar.m4Wiederholung(hm, false, 100001L), pA = SV4Machbar.m4Wiederholung(hm, true, 200001L);
        c.accept(pU > 0.01 && pA < 0.05 && hm.length == SK.T && hm[100] > hm[5] * 0.5, "V4 Abbruchtest im Zeitbin: zustandsunabhaengiges C' schlaegt nicht an, zustandsabhaengige Variante schon (Einzelwiederholung)");
        // ---- Sondenzustaende konsistent
        boolean sonOk = true; Cfg c1 = new Cfg(Lohn.B, Schmerz.P1, false), c0 = new Cfg(Lohn.B, Schmerz.P0, false);
        for (int cf = 0; cf < SV4.NCONF; cf++) for (int di = 0; di < 2; di++) {
            SV4.Sonde sd = SV4.baueSonde(c1, cf, 3, 1, di); int ax = sd.cell % SK.N, ay = sd.cell / SK.N, dmin = 99;
            for (int i = 0; i < 2; i++) { dmin = Math.min(dmin, Math.abs(ax - sd.px[i]) + Math.abs(ay - sd.py[i])); sonOk &= sd.px[i] >= 0 && sd.py[i] >= 0 && sd.px[i] < SK.N && sd.py[i] < SK.N && sd.py[i] * SK.N + sd.px[i] != SK.BRUNNEN * SK.N + SK.BRUNNEN && sd.py[i] * SK.N + sd.px[i] != sd.cell; }
            sonOk &= dmin == SV4.D_W[di] && (sd.px[0] != sd.px[1] || sd.py[0] != sd.py[1]);
        }
        SV4.Sonde s1 = SV4.baueSonde(c1, 5, 2, 1, 1), s1b = SV4.baueSonde(c1, 5, 2, 1, 1), s0 = SV4.baueSonde(c0, 5, 2, 1, 1);
        boolean obsOk = java.util.Arrays.deepEquals(s1.obs, s1b.obs) && Math.abs(s1.obs[SV4.KH][10] - 0.30) < 0.06 && Math.abs(s1.obs[0][10] - (0.30 + SV4.KH * SK.DE)) < 0.06 && Math.abs(s1.E - 0.30) < 1e-12 && s1.V == 0.6;
        for (int k = 0; k <= SV4.KH; k++) obsOk &= s1.obs[k][15] == 1.0 && s1.obs[k][8] == 0 && s1.obs[k][12] == 0 && s1.obs[k][16] == 0 && s1.obs[k][11] > 0.4 && s0.obs[k][11] == 0 && Math.round(s1.obs[k][0] * 6) == s1.cell % SK.N && Math.round(s1.obs[k][1] * 6) == s1.cell / SK.N;
        obsOk &= s1.h[0] > 0.7 && s1.h[1] > 0.7 && s1.m[s1.ctrl] < 1.0 && Math.abs(s1.m[s1.ctrl] - (1.0 - SV4.KH * SK.VERDUNSTUNG)) < 1e-12 && Math.abs(s1.m[1 - s1.ctrl] - SK.MU) < 1e-12;
        c.accept(sonOk && obsOk, "V4 Sondenzustaende konsistent: Position/Pflanzen im Gitter, Distanz 1 und 3, Beobachtung aus der Weltfunktion (E, Wasser, Schmerzkanal nur P1, keine Gefahr), Vorgeschichte E+(K-k)dE, reproduzierbar");
        // Q und Planer: qWahr
        int sw0 = STab.SWEEPS; STab.SWEEPS = 3; SV4.TABS.clear();
        try {
            STab[][] tb = SV4.tabs(Lohn.A, Schmerz.P1, 0); SV4.Sonde sq = SV4.baueSonde(c1, 0, 4, 0, 0);
            double[] qw = SPlaner.qWahr(tb, sq.cell, sq.px, sq.py, sq.ctrl, sq.reg, sq.m, sq.h, sq.E, sq.W, sq.V);
            boolean fin = qw.length == 7; for (double v : qw) fin &= Double.isFinite(v);
            int pl = sq.ctrl; int pc = sq.py[pl] * SK.N + sq.px[pl], sy = STab.symOf[pc]; boolean kop = sq.reg == pl;
            double direkt = tb[STab.canon[pc]][kop ? 1 : 0].q(STab.cellMap[sy][sq.cell], STab.gi(sq.m[pl]), STab.gi(sq.h[pl]), sq.E, sq.W, sq.V, SK.GIESSEN, 0);
            c.accept(fin && qw[SK.GIESSEN] >= direkt - 1e-12 , "V4 Planer-Q: 7 endliche Q-Werte am wahren Zustand (SPlaner.qWahr), Giessen >= direkter Tabellenwert der Kontrollpflanze");
        } finally { STab.SWEEPS = sw0; SV4.TABS.clear(); }
        // ---- Folgestich-Zaehlung an einem Handbeispiel (unabhaengiges Nachspielen)
        Cfg bP1 = new Cfg(Lohn.B, Schmerz.P1, false); int[] seq = {0, 1, 2, 3, 6, 1, 1, 0}; int n = 120;
        SV4.Ex ex = new SV4.Ex(); ex.fo = new SV4Rek.Folge(); SV4.messe(new Skript(seq), bP1, true, true, 960000L, n, null, null, new java.util.ArrayList<>(), "t", ex);
        long zug = 0, hit = 0, eps0 = 0; SWelt rp = new SWelt(); rp.transfer = true;
        for (int e = 0; e < n; e++) {
            rp.reset(960000L + e, bP1); int k = e % 4; rp.setzeRollen(k / 2, k % 2); rp.nesselSchmerz = true; java.util.List<int[]> st = new java.util.ArrayList<>();
            for (int i = 0; !rp.fertig(); i++) { int z = rp.nNtZug, h = rp.nNtHit; rp.schritt(seq[i % seq.length]); st.add(new int[]{rp.t, rp.nNtZug - z, rp.nNtHit - h}); }
            int first = -1; for (int[] x : st) if (x[2] > 0) { first = x[0]; break; }
            if (first >= 0) { eps0++; for (int[] x : st) if (x[0] > first && x[0] <= first + 10) { zug += x[1]; hit += x[2]; } }
        }
        c.accept(ex.fo.zug == zug && ex.fo.hit == hit && ex.fo.epsStich == eps0 && eps0 > 20 && zug > 20 && ex.fo.eps == n && gleich(ex.fo.rate(), hit / (double) zug), "V4 Folgestich-Zaehlung: Treffer und Zuege im Nesselradius in den 10 Schritten nach dem ersten Stich stimmen mit unabhaengigem Nachspielen ueberein (" + hit + "/" + zug + ")");
        // ---- Messung ohne Mitschreiber gleich SPilotA.messe
        SV4.Ex leer = new SV4.Ex();
        Map<String, Object> mA = SV4.messe(new Skript(seq), new Cfg(Lohn.A, Schmerz.P1, false), false, false, 940000L, 20, null, null, new java.util.ArrayList<>(), "t", leer), mB = SPilotA.messe(new Skript(seq), new Cfg(Lohn.A, Schmerz.P1, false), false, 940000L, 20, null, null, new java.util.ArrayList<>(), "t");
        Map<String, Object> mC = SV4.messe(new Skript(seq), new Cfg(Lohn.B, Schmerz.P0, false), true, false, 960000L, 20, null, null, new java.util.ArrayList<>(), "t", null), mD = SPilotA.messe(new Skript(seq), new Cfg(Lohn.B, Schmerz.P0, false), true, 960000L, 20, null, null, new java.util.ArrayList<>(), "t");
        c.accept(util.Json.schreibe(mA).equals(util.Json.schreibe(mB)) && util.Json.schreibe(mC).equals(util.Json.schreibe(mD)), "V4 Messung: SV4.messe (ohne Kopplung) bitgleich zu SPilotA.messe (Standardwelt A-P1 und Transfer B-P0)");
        // ---- Schmerz-Transferkopplung
        SWelt kw = new SWelt(), kn = new SWelt(); boolean getroffen = false;
        for (long sd = 1; sd < 400 && !getroffen; sd++) {
            for (SWelt w0 : new SWelt[]{kw, kn}) { w0.transfer = true; w0.reset(sd, bP1); w0.ax = 1; w0.ay = 1; w0.px[0] = 5; w0.py[0] = 5; w0.px[1] = 6; w0.py[1] = 6; w0.nTh = 0; w0.nNt = 1; w0.nt[0] = 2 * SK.N + 1; w0.ntAge[0] = 0; w0.E = 0.7; }
            kw.nesselSchmerz = true; kw.schritt(2); kn.schritt(2); getroffen = kw.nNtHit == 1 && kn.nNtHit == 1;
        }
        c.accept(getroffen && kw.V == 0 && kw.pain > 0.05 && kn.pain == 0 && kw.painA == 1 && kn.painA == 0 && Math.abs(kw.pain - SK.schmerz(SK.DHN, 1, kw.painG)) < 1e-12, "V4 Schmerzkopplung: Nesselstich speist den Schmerzkanal nur mit gesetztem Kopplungsschalter (sonst unveraendert, wie S1-a)");
        SWelt f1 = welt(Lohn.B, Schmerz.P1, 62), f2 = welt(Lohn.B, Schmerz.P1, 62); f1.V = 0.5; f1.Hd = 0.8; f2.V = 0.5; f2.Hd = 0.8; f1.nesselSchmerz = true; f1.painA = f2.painA = 0; f1.painG = f2.painG = 0; f1.schritt(SK.WARTEN); f2.schritt(SK.WARTEN);
        double sOk = Math.min(1, (0.5 - SK.HEAL) + (0.8 - SK.HEALN));
        c.accept(Math.abs(f1.pain - SK.schmerz(sOk, f1.painA, 1.0 / SK.TAU_H * sOk)) < 1e-12 && Math.abs(f2.pain - SK.schmerz(0.5 - SK.HEAL, f2.painA, (0.5 - SK.HEAL) / SK.TAU_H)) < 1e-12 && f1.pain > f2.pain, "V4 Schmerz-Transferformel: S = min(1, V + H) mit unveraenderten Schmerzparametern (Handbeispiel V 0,47 + H 0,77 -> S = 1); ohne Schalter nur V");
        c.accept(SV4.kopplung(Schmerz.P1) && SV4.kopplung(Schmerz.P4) && !SV4.kopplung(Schmerz.P0) && !welt(Lohn.B, Schmerz.P1, 63).nesselSchmerz, "V4 Schmerzkopplung nur bei P1/P4 im V4-Pfad (P0 kein Kanal), nach reset aus; der S1-a-Pfad setzt den Schalter nie");
        // ---- Holm ueber drei, einseitige Permutation, Verteilungsregel, Spearman
        double[] h3 = SPilotStat.holm(new double[]{0.01, 0.04, 0.03});
        c.accept(gleich(h3[0], 0.03) && gleich(h3[1], 0.06) && gleich(h3[2], 0.06), "V4 Holm ueber drei: {0,01; 0,04; 0,03} -> {0,03; 0,06; 0,06}");
        c.accept(gleich(SV4Auswertung.permutationEinseitig(new double[]{-1, -2, -3}, true), 0.125) && gleich(SV4Auswertung.permutationEinseitig(new double[]{1, 2, 3}, true), 1.0) && gleich(SV4Auswertung.permutationEinseitig(new double[]{-1, 2}, true), 0.75) && gleich(SV4Auswertung.permutationEinseitig(new double[]{1, 2, 3}, false), 0.125), "V4 einseitige exakte Vorzeichenpermutation an Handbeispielen ({-1,-2,-3}: 1/8; {-1,2}: 3/4)");
        long[][] za = new long[7][4], zb = new long[7][4], zc = new long[7][4]; for (int i = 0; i < 7; i++) for (int j = 0; j < 4; j++) { za[i][j] = 100; zb[i][j] = 100; zc[i][j] = 100; } zb[0][0] = 0; za[2][1] = 0; zc[3][2] = 0;
        boolean[][] idd = SV4Auswertung.inDist(new long[][][]{za, zb, zc});
        c.accept(idd[1][1] && !idd[0][0] && !idd[2][1] && !idd[3][2] && idd[6][3], "V4 Verteilungsregel: Bin nur in-distribution, wenn in ALLEN Bedingungen mindestens 1 % der Schritte (Handbeispiel)");
        c.accept(gleich(SV4Auswertung.spearman(new double[]{1, 2, 3, 4}, new double[]{10, 20, 30, 40}), 1) && gleich(SV4Auswertung.spearman(new double[]{1, 2, 3, 4}, new double[]{4, 3, 2, 1}), -1) && Double.isNaN(SV4Auswertung.spearman(new double[]{1, 2}, new double[]{1, 2})), "V4 Spearman-Rangkorrelation (Handbeispiele)");
        // ---- Trainingspfad bitgleich zu Lerntor v3 (auch P1, P4; mit Mitschreibern)
        boolean v3alt = SLerntor2.v3; SLerntor2.v3 = true; regulation.RAgent.Lern l30 = SPilotA.lern(30);
        for (String bed : new String[]{"A-P0", "B-P0", "A-P1", "B-P4"}) {
            SAgent v3a = new SAgent(8040, l30); v3a.gae = true; String jv = util.Json.schreibe(SLerntor2.trainiere(v3a, bed, 8040));
            SAgent pi4 = new SAgent(8040, l30); pi4.gae = true; SV4Rek.Prot[] pr = {new SV4Rek.Prot(), new SV4Rek.Prot(), new SV4Rek.Prot()}; String jp = util.Json.schreibe(SV4.trainiere(pi4, bed, 8040, SLive.AUS, null, null, new java.util.ArrayList<>(), pr, new SV4Rek.AbbrRek(1)));
            c.accept(jv.equals(jp) && java.util.Arrays.equals(v3a.gewichte(), pi4.gewichte()) && pr[2].steps > 0, "V4 Trainingspfad " + bed + " bitgleich zu Lerntor v3 (Kennzahlen und Gewichte), Mitschreiber aendern nichts");
        }
        SLerntor2.v3 = v3alt;
        // ---- Warteschlange und Haeppchen
        java.util.List<Object[]> wq = SV4.warteschlange();
        boolean wqOk = wq.size() == 135 && wq.get(0)[0].equals("A-P0") && wq.get(1)[0].equals("B-P0") && ((Long) wq.get(0)[1]).equals(8200L) && ((Long) wq.get(1)[1]).equals(8200L) && wq.get(2)[0].equals("A-P0") && ((Long) wq.get(2)[1]).equals(8201L) && wq.get(30)[0].equals("C-P0") && wq.get(45)[0].equals("A-P1");
        try {
            java.nio.file.Path td = java.nio.file.Files.createTempDirectory("garten-v4-q"); java.util.List<Object[]> hb = SV4.haeppchen(td, wq, 1000); boolean keinC = true; for (Object[] o : hb) keinC &= !((String) o[0]).startsWith("C");
            wqOk &= hb.size() == 90 && keinC; loesche(td);
        } catch (java.io.IOException e) { wqOk = false; }
        c.accept(wqOk, "V4 Warteschlange: A-s/B-s verschraenkt je P, C'-P danach; C' erst startbar, wenn alle 15 A-P-Plaene auf der Platte liegen");
        // ---- Machbarkeit
        SV4Machbar.SchmerzRegel sr = new SV4Machbar.SchmerzRegel(); double[] ob = new double[SK.OD_A]; ob[0] = 3 / 6.0; ob[1] = 3 / 6.0; ob[2] = 3 / 6.0; ob[3] = 3 / 6.0; ob[4] = -1 / 6.0 * 0; ob[5] = 0; ob[6] = 0.8; ob[7] = 0.8; ob[10] = 0.5; ob[15] = 1;
        double[] ob0 = ob.clone(); ob0[11] = 0; boolean blind = true; SV4Machbar.SchmerzRegel sr0 = new SV4Machbar.SchmerzRegel(); for (int i = 0; i < 6; i++) blind &= sr0.waehle(ob0) == SRegel.aktion(ob0);
        ob[11] = 0.3; int a1 = sr.waehle(ob); int fleeing = 0; boolean aw = a1 >= 0 && a1 < 4;
        for (int i = 0; i < 4; i++) { aw &= sr.waehle(ob) >= 0; fleeing++; }
        int nach = sr.waehle(ob); boolean ende = sr.rest == 0 && nach == SRegel.aktion(ob);
        c.accept(blind && aw && fleeing == 4 && sr.sx == 3 && sr.sy == 3 && ende, "V4 M1 schmerzkundiger Regelagent: ohne Schmerzsignal wie SRegel, nach dem Signal 5 Fluchtschritte von der Stichzelle, danach wieder SRegel");
        double[][] qs = new double[SV4.NPROBE][7]; for (int cf = 0; cf < SV4.NCONF; cf++) for (int ei = 0; ei < 7; ei++) for (int vi = 0; vi < 2; vi++) for (int di = 0; di < 2; di++) qs[SV4.probeIdx(cf, ei, vi, di)][ei < 3 ? 0 : 4] = 1;
        double[][] qk = new double[SV4.NPROBE][7], qh = new double[SV4.NPROBE][7]; for (int cf = 0; cf < SV4.NCONF; cf++) for (int ei = 0; ei < 7; ei++) for (int vi = 0; vi < 2; vi++) for (int di = 0; di < 2; di++) qh[SV4.probeIdx(cf, ei, vi, di)][cf < 8 && ei >= 3 ? 4 : 0] = 1;
        double[] k1 = SV4Machbar.m2Kennzahlen(qs), k2 = SV4Machbar.m2Kennzahlen(qk), k3 = SV4Machbar.m2Kennzahlen(qh);
        c.accept(gleich(k1[0], 1) && gleich(k1[1], 1) && gleich(k2[0], 0) && gleich(k2[1], 0) && gleich(k3[0], 1) && gleich(k3[1], 0.5), "V4 M2 Trennschaerfe: Handbeispiele (Wechsel in allen Reihen 100 %, konstantes Q 0 %, Wechsel nur in der Haelfte der Konfigurationen 50 %)");
        Map<String, Object> m4 = SV4Machbar.m4();
        c.accept(Boolean.TRUE.equals(m4.get("bestanden")) && (Double) m4.get("fehlalarmrate_zustandsunabhaengig") < 0.10 && (Double) m4.get("trefferquote_zustandsabhaengig") >= 0.80, "V4 M4 synthetisch: Fehlalarm < 10 % bei zustandsunabhaengigem C', Trefferquote >= 80 % bei zustandsabhaengiger Variante (" + m4.get("fehlalarmrate_zustandsunabhaengig") + " / " + m4.get("trefferquote_zustandsabhaengig") + ")");
        machbarkeit2(c);
        // ---- eingefrorene Dateien
        try {
            String kj = SV4Def.kriterienJson(), mj = SV4Machbar.json(); java.nio.file.Path pk = java.nio.file.Path.of(SV4Def.KRITERIEN_REL), pm = java.nio.file.Path.of(SV4Machbar.REL);
            c.accept(util.Json.sha256(kj).equals(SV4Def.KRITERIEN_SHA) && util.Json.sha256(mj).equals(SV4Def.MACHBAR_SHA), "V4 Definitionen (Code) entsprechen den eingefrorenen SHA-256-Konstanten (Kriterien, Machbarkeit)");
            c.accept(java.nio.file.Files.exists(pk) && java.nio.file.Files.exists(pm) && java.nio.file.Files.readString(pk).equals(kj) && java.nio.file.Files.readString(pm).equals(mj), "V4 selbst/s1/versuch4-kriterien.json und versuch4-machbarkeit.json unveraendert");
            c.accept(kj.contains("EINGEFROREN vor dem Lauf") && kj.contains(SV4Def.GRENZE) && kj.contains("H4a") && kj.contains("H4b1") && kj.contains("H4b2") && kj.contains("Holm über alle drei") && kj.contains("T1") && kj.contains("T4") && kj.contains("min(1, V + H)") && kj.contains("in-distribution") && kj.contains("sondenzustaende"), "V4 Kriterien: Status, Deutungsgrenze, Hypothesen, Holm, Tore, Schmerzformel, Sonden- und Verteilungsregel enthalten");
            String vj = SV4Machbar2.json(); java.nio.file.Path pv = java.nio.file.Path.of(SV4Machbar2.REL);
            c.accept(util.Json.sha256(vj).equals(SV4Def.MACHBAR_V2_SHA) && java.nio.file.Files.exists(pv) && java.nio.file.Files.readString(pv).equals(vj), "V4 Machbarkeit v2: Definition (Code) = Datei = SHA-256-Konstante; v1-Definition daneben unveraendert");
            c.accept(vj.contains("EINGEFROREN vor dem Lauf") && vj.contains("M1a") && vj.contains("M1b") && vj.contains("OrakelRegel") && vj.contains("InfoRegel") && vj.contains("Kanal 11") && vj.contains("16 bis 18") && vj.contains("0.5 x") && vj.contains("weniger als 30 Episoden") && vj.contains("Orakel besteht und Regel (M1a) scheitert") && vj.contains("BESTANDEN nur, wenn M1a, M1b, M2, M3 und M4 alle bestehen") && vj.contains(SV4Machbar.REL) && vj.contains(SV4Def.MACHBAR_SHA), "V4 Machbarkeit v2: Definition enthaelt M1a, M1b, Vorab-Regel bei wenigen ersten Stichen, Entscheidungslogik, Gesamtregel, Bezug auf v1");
            java.nio.file.Path pm1 = java.nio.file.Path.of(SV4Machbar2.ERG_M1V1);
            if (java.nio.file.Files.exists(pm1)) { Map<String, Object> m1v1 = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(pm1))); c.accept("NICHT BESTANDEN".equals(m1v1.get("ergebnis")) && m1v1.containsKey("ursache") && util.Json.obj(m1v1.get("definition")).get("sha256").equals(SV4Def.MACHBAR_SHA), "V4 M1 Versuch 1: Ergebnisdatei dokumentiert NICHT BESTANDEN mit Abschnitt ursache und v1-SHA"); }
            String lc = java.nio.file.Files.readString(java.nio.file.Path.of("mac/lauf.command"));
            c.accept(lc.contains("selbst/s1/versuch4-kriterien.json") && lc.contains("selbst/s1/versuch4-machbarkeit.json") && lc.contains("selbst/s1/versuch4-machbarkeit-v2.json") && lc.contains("selbst/s1/pilot-a-kriterien.json"), "V4 lauf.command schreibt die Pruefsummen der Versuch-4-Dateien ins Log (angehaengt an die Liste)");
        } catch (java.io.IOException e) { c.accept(false, "V4 Dateien lesbar " + e); }
        versuch4Mini(c);
    }

    /** Mini-Lauf (-Dgarten.eps) aller 135 Netze mit und ohne Live-Ansicht, Auswertung bitgleich; Machbarkeit im Mini-Lauf. */
    static void versuch4Mini(BiConsumer<Boolean, String> c) {
        int sw = STab.SWEEPS; STab.SWEEPS = 2; SV4.TABS.clear(); String altEps = System.getProperty("garten.eps"); java.nio.file.Path d0 = null, d1 = null, ld = null, md = null;
        try {
            java.nio.file.Path basis = java.nio.file.Paths.get("."); int eps = 6;
            d0 = java.nio.file.Files.createTempDirectory("garten-v4-ohne"); d1 = java.nio.file.Files.createTempDirectory("garten-v4-live"); ld = java.nio.file.Files.createTempDirectory("garten-v4-ld");
            SV4.lauf(basis, d0, eps, 1000, false); SV4.lauf(basis, d0, eps, 1000, false);
            SLive.testModus(true, ld, 10, 20); SV4.lauf(basis, d1, eps, 1000, false); SV4.lauf(basis, d1, eps, 1000, false);
            Map<String, Object> st = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(ld.resolve("status.json"), java.nio.charset.StandardCharsets.UTF_8)));
            SLive.testModus(false, ld, 500, 2000);
            boolean bit = true; int nNetze = 0; boolean kopp = true, gezogen = true; java.util.Set<String> bn = new java.util.HashSet<>();
            for (Object[] qq : SV4.warteschlange()) {
                String nm = SV4.name((String) qq[0], (Long) qq[1]); java.nio.file.Path f0 = d0.resolve(nm + ".json"), f1 = d1.resolve(nm + ".json");
                if (!java.nio.file.Files.exists(f0) || !java.nio.file.Files.exists(f1)) { bit = false; continue; } nNetze++;
                Map<String, Object> j0 = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(f0, java.nio.charset.StandardCharsets.UTF_8))), j1 = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(f1, java.nio.charset.StandardCharsets.UTF_8)));
                bit &= jsonOhne(j0, j1, "sek") && java.util.Arrays.equals(java.nio.file.Files.readAllBytes(d0.resolve(nm + ".gew")), java.nio.file.Files.readAllBytes(d1.resolve(nm + ".gew")));
                String bd = (String) qq[0]; boolean p14 = bd.endsWith("P1") || bd.endsWith("P4");
                kopp &= Boolean.valueOf(p14).equals(util.Json.obj(j0.get("transfer")).get("schmerzkopplungNessel"));
                if (bd.startsWith("C")) gezogen &= Boolean.TRUE.equals(util.Json.obj(j0.get("hazard")).get("abbruchplanTrainingGezogenIdentischMitBeobachtet")) && Boolean.TRUE.equals(util.Json.obj(j0.get("hazard")).get("abbruchplanAuswertungGezogenIdentischMitBeobachtet"));
            }
            for (Object o : util.Json.liste(st.get("netze"))) bn.add((String) util.Json.obj(o).get("bedingung"));
            c.accept(nNetze == 135 && bit, "V4 Mini-Lauf aller 135 Netze (6 Episoden): Ergebnisse und Gewichte mit und ohne Live-Ansicht bitgleich");
            c.accept(kopp && gezogen, "V4 Mini-Lauf: Schmerzkopplung im Transfer nur bei P1/P4; C'-Abbrueche in Training und Auswertung exakt der gezogene Plan");
            c.accept(bn.contains("C-P1") && bn.contains("A-P4") && bn.contains("B-P0"), "V4 Live: Bedingungsnamen A/B/C' x P0/P1/P4 erscheinen in status.json");
            java.nio.file.Path j0 = d0.resolve("e.json"), t0 = d0.resolve("e.txt"), j1 = d1.resolve("e.json"), t1 = d1.resolve("e.txt");
            c.accept(SV4Auswertung.auswerte(basis, d0, eps, false, j0, t0) == 0, "V4 Auswertung (Mini-Lauf) laeuft durch");
            SV4Auswertung.auswerte(basis, d1, eps, false, j1, t1);
            Map<String, Object> o0 = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(j0, java.nio.charset.StandardCharsets.UTF_8))), o1 = util.Json.obj(util.Json.lies(java.nio.file.Files.readString(j1, java.nio.charset.StandardCharsets.UTF_8)));
            c.accept(jsonOhne(o0, o1, "rechenzeitSekundenSummeNetze") && java.nio.file.Files.readString(t0).equals(java.nio.file.Files.readString(t1)), "V4 Auswertung mit und ohne Live-Ansicht bitgleich (JSON und Text)");
            java.util.List<Object> ht = util.Json.liste(util.Json.obj(o0.get("hauptpruefungen")).get("tests")); double[] pp = new double[3]; for (int i = 0; i < 3; i++) pp[i] = (Double) util.Json.obj(ht.get(i)).get("pPermutation"); double[] hp = SPilotStat.holm(pp);
            boolean holmOk = ht.size() == 3; for (int i = 0; i < 3; i++) holmOk &= gleich((Double) util.Json.obj(ht.get(i)).get("pHolm"), hp[i]);
            c.accept(holmOk && util.Json.obj(o0.get("tore")).containsKey("T3_Cstrich_Unabhaengigkeit_Abbruchrate_innerhalb_20_Prozent") && util.Json.obj(o0.get("belegungUndVerteilung")).containsKey("P1"), "V4 Auswertung: drei Hauptpruefungen mit Holm ueber alle drei, Tore T1-T4, Belegungsprotokoll");
            // Machbarkeit im Mini-Lauf
            System.setProperty("garten.eps", "30"); md = java.nio.file.Files.createTempDirectory("garten-v4-m"); java.nio.file.Path mc = md.resolve("cache"); java.nio.file.Files.createDirectories(mc);
            int rc = SV4Machbar.lauf(basis, mc, false, 100); java.nio.file.Path er = md.resolve("ergebnis-test.json");
            Map<String, Object> mr = java.nio.file.Files.exists(er) ? util.Json.obj(util.Json.lies(java.nio.file.Files.readString(er, java.nio.charset.StandardCharsets.UTF_8))) : Map.of();
            String tx = String.valueOf(mr.get("text"));
            c.accept(rc == 0 && mr.containsKey("M1") && mr.containsKey("M2") && mr.containsKey("M3") && mr.containsKey("M4") && tx.contains("M1") && tx.contains("M4") && (tx.contains("BESTANDEN") || tx.contains("NICHT BESTANDEN")) && !util.Json.obj(util.Json.obj(mr.get("M3")).get("je")).isEmpty(), "V4 Machbarkeit Mini-Lauf: M1-M4 laufen, Text BESTANDEN / NICHT BESTANDEN je Teil, M3 trainiert A-P1/B-P1 (30 Episoden)");
            rc = SV4Machbar2.lauf(basis, mc, false, 100, false); java.nio.file.Path er2 = md.resolve("ergebnis-v2-test.json");
            Map<String, Object> mr2 = java.nio.file.Files.exists(er2) ? util.Json.obj(util.Json.lies(java.nio.file.Files.readString(er2, java.nio.charset.StandardCharsets.UTF_8))) : Map.of(); String tx2 = String.valueOf(mr2.get("text"));
            c.accept(rc == 0 && mr2.containsKey("M1a") && mr2.containsKey("M1b") && mr2.containsKey("M2") && mr2.containsKey("M3") && mr2.containsKey("M4") && !mr2.containsKey("M1") && tx2.contains("M1a") && tx2.contains("M1b") && tx2.contains("M1 Befund") && tx2.contains("Gesamt"), "V4 Machbarkeit v2 Mini-Lauf: M1a, M1b, M2, M3, M4 mit Text je Teil und Befund");
            rc = SV4Machbar2.lauf(basis, mc, false, 100, true); java.nio.file.Path er3 = md.resolve("ergebnis-v2-cloud-test.json");
            Map<String, Object> mr3 = java.nio.file.Files.exists(er3) ? util.Json.obj(util.Json.lies(java.nio.file.Files.readString(er3, java.nio.charset.StandardCharsets.UTF_8))) : Map.of();
            c.accept(rc == 0 && mr3.containsKey("M1a") && mr3.containsKey("M4") && !mr3.containsKey("M3") && String.valueOf(mr3.get("text")).contains("M3 Lerntor P1: NICHT GERECHNET") && gleichJson(mr3.get("M1a"), mr2.get("M1a")) && gleichJson(mr3.get("M2"), mr2.get("M2")), "V4 Machbarkeit v2 --ohne-m3: ohne Training, M1a und M2 identisch zum vollen Lauf");
            Map<String, Object> m1 = util.Json.obj(mr.get("M1")), m1p0 = util.Json.obj(util.Json.obj(m1.get("je")).get("P0"));
            c.accept(gleich((Double) m1p0.get("folgestichRate_gefahrenblindRegel"), (Double) m1p0.get("folgestichRate_schmerzkundigRegel")), "V4 M1 Plausibilitaet P0: ohne Schmerzkanal ist der schmerzkundige Agent identisch zum gefahrenblinden");
        } catch (Exception e) { c.accept(false, "V4 Mini-Lauf: " + e); e.printStackTrace(System.out); SLive.testModus(false, java.nio.file.Paths.get("."), 500, 2000); }
        finally {
            STab.SWEEPS = sw; SV4.TABS.clear(); if (altEps == null) System.clearProperty("garten.eps"); else System.setProperty("garten.eps", altEps);
            for (java.nio.file.Path d : new java.nio.file.Path[]{d0, d1, ld, md}) if (d != null) loesche(d);
        }
    }
}
