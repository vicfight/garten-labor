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
    }

    /** Welt, in der der naechste Zug auf eine Dornenstelle trifft (Agent bei (1,1) geht nach (1,2)->Zelle 15; Dorn dort); Rollen/Slips ausgeschaltet nicht noetig: Test wiederholt Seeds bis Treffer. */
    static SWelt trefferWelt(Schmerz s) {
        for (long sd = 1000; ; sd++) {
            SWelt w = welt(Lohn.B, s, sd); w.ax = 1; w.ay = 1; w.px[0] = 5; w.py[0] = 5; w.px[1] = 6; w.py[1] = 6; w.nTh = 1; w.th[0] = 2 * SK.N + 1; w.thAge[0] = 0; w.E = 0.7;
            SWelt probe = new SWelt(); probe.reset(sd, new Cfg(Lohn.B, s, false)); probe.ax = 1; probe.ay = 1; probe.px[0] = 5; probe.py[0] = 5; probe.px[1] = 6; probe.py[1] = 6; probe.nTh = 1; probe.th[0] = 2 * SK.N + 1; probe.E = 0.7;
            probe.schritt(2); if (probe.hit) { w.schritt(2); return w; }
        }
    }
}
