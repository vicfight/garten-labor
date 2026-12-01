package selbst;

import regulation.RAgent;
import selbst.SK.*;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * S1 Versuch 3: Lernverfahrensdiagnose (nur Messung; Welt, Schmerzparameter, Tor unveraendert). Je Netz (A-P0, B-P0; Seeds 8020, 8021):
 * Stufe 1 = nur Phase 1 (Energie/Fruechte, keine Dornen, Lohnbedingung des Netzes: A mit Abbruch bei E <= 0, B ohne) ueber 20000 Episoden (Kurve je 2000),
 * danach Auswertung gegen Planer derselben Teilwelt; Stufe 2 = 2000 Episoden volle Welt (Dornen, Bedingung A/B) direkt im Anschluss.
 * Messfenster (je 2000 Episoden): Stufe 1 Anfang, Stufe 1 Ende, Stufe 2: Lohn je Schritt, TD-Fehler, Wert gegen diskontierte Rendite, Gradientennormen, Aktionsentropie/-verteilung, Nahrungsaufnahmen.
 * Option --vorteilsnorm (Property garten.vorteilsnorm): Vorteilsnormierung im Akteur-Anteil (SAgent.vorteilsnorm).
 */
public final class SDiagnose {
    private SDiagnose() {}

    static long seed0() { return Long.getLong("garten.diag.seed0", 8020L); }
    static boolean gae() { return Boolean.getBoolean("garten.gae"); }
    static boolean nurP1() { return Boolean.getBoolean("garten.diag.nurP1"); }
    static final int NETZE = 2, BLK = 2000, EVAL_N = 60;
    static final String[] BEDS = {"A-P0", "B-P0"};
    static final String OUT = "selbst/s1/diagnose";
    static int eps1() { return Integer.getInteger("garten.diag.eps", 20000); }
    static int eps2() { return Math.max(1, eps1() / 10); }
    static boolean norm() { return Boolean.getBoolean("garten.vorteilsnorm"); }

    /** Messfenster ueber mehrere Episoden. */
    static final class Fenster {
        int eps; long steps, fruechte, epsOhneFrucht, abb, hits; double rew, len, entSum; long[] akt = new long[SK.AKT]; double fruchtEp;
        void episode(SWelt w, double sum, int fruit) { eps++; steps += w.t; rew += sum; len += w.t; fruechte += fruit; if (fruit == 0) epsOhneFrucht++; if (w.abbruch) abb++; hits += w.nHit; }
        Map<String, Object> json(SAgent.Diag d, double gamma) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("episoden", eps); m.put("lohnSummeJeEpisode", rew / eps); m.put("laengeMittel", len / eps); m.put("abbruchrate", abb / (double) eps); m.put("verletzungenJeEpisode", hits / (double) eps);
            m.put("nahrungsaufnahmenJeEpisode", fruechte / (double) eps); m.put("anteilEpisodenOhneNahrung", epsOhneFrucht / (double) eps);
            m.put("aktionsentropieMittel_nat", entSum / Math.max(1, steps)); m.put("aktionsentropieMax_nat", Math.log(SK.AKT));
            double[] ad = new double[SK.AKT]; for (int k = 0; k < SK.AKT; k++) ad[k] = akt[k] / (double) Math.max(1, steps); m.put("aktionsverteilung_N_O_S_W_Giessen_Nichts_Warten", ad);
            if (d != null && d.n > 0) {
                double rm = d.r / d.n, dm = d.d / d.n;
                m.put("lohnJeSchritt_Mittel", rm); m.put("lohnJeSchritt_Varianz", d.rr / d.n - rm * rm);
                m.put("tdFehler_Mittel", dm); m.put("tdFehler_Varianz", d.dd / d.n - dm * dm); m.put("tdFehlerAnteilGekappt", d.nClip / (double) d.n);
                m.put("wertMittel", d.v / d.n);
                if (d.nRet > 2) {
                    double n = d.nRet, mv = d.sv / n, mg = d.sg / n, vv = d.svv / n - mv * mv, vg = d.sgg / n - mg * mg, c = d.svg / n - mv * mg;
                    m.put("wertGegenRendite", om("schritteBisT", SAgent.Diag.RET_T, "n", d.nRet, "korrelation", c / Math.sqrt(Math.max(1e-18, vv * vg)), "bias_WertMinusRendite", mv - mg, "renditeMittel", mg, "wertMittelDort", mv, "renditeStd", Math.sqrt(vg), "wertStd", Math.sqrt(vv),
                        "anmerkung", "skalierter Lohn (x rSkala), gamma " + gamma + ", Rendite am Episodenende abgeschnitten (nur t <= " + SAgent.Diag.RET_T + ")"));
                }
                m.put("gradientNorm_Akteur_vor_Kappung", d.gAkt / Math.max(1, d.nG)); m.put("gradientNorm_Kritiker_vor_Kappung", d.gKrit / Math.max(1, d.nG)); m.put("gradientNorm_gesamt_vor_Kappung", d.gGes / Math.max(1, d.nG));
                m.put("gradientKappungsgrenze", 1.0);
            }
            return m;
        }
    }

    static Map<String, Object> om(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    /** Laeuft eine Episode (Lernen an); stat != null: Messfenster. */
    static double episode(SAgent ag, SWelt w, long seed, Cfg cfg, Integer festC, Integer festR, Fenster stat) {
        double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        w.reset(seed, cfg); if (festC != null) w.setzeRollen(festC, festR);
        ag.neueEpisode(); double sum = 0; int fruit = 0;
        while (!w.fertig()) {
            w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi);
            if (stat != null) { double[] pr = ag.letzteProbs(); double e = 0; for (double q : pr) e -= q * Math.log(q + 1e-12); stat.entSum += e; stat.akt[a]++; }
            double h0 = w.h[0], h1 = w.h[1];
            w.schritt(a); w.beobachte(obs2);
            boolean term = w.abbruch && !w.notAbschaltung;
            ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), term, w.h[0] - h0, w.h[1] - h1, w.slip, true);
            sum += w.reward; if (w.fruchtGiessen) fruit++;
        }
        if (ag.diag != null) ag.diag.endeEpisode(ag.p.gamma);
        if (stat != null) stat.episode(w, sum, fruit);
        return sum;
    }

    static Fenster fensterAn(SAgent ag) { ag.diag = new SAgent.Diag(); return new Fenster(); }

    /** Bewertung (stochastisch, ohne Lernen) und Referenzen auf der Teilwelt; Rollen e mod 4, Seeds 940000+e. */
    static double bewerte(SAgent ag, Cfg cfg, boolean ohneDornen) {
        SWelt w = new SWelt(); w.ohneDornen = ohneDornen; double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A], s = new double[1];
        for (int e = 0; e < EVAL_N; e++) {
            w.reset(SLerntor.EVAL + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); ag.neueEpisode();
            while (!w.fertig()) { w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi); w.schritt(a); w.beobachte(obs2); ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), false, 0, 0, w.slip, false); s[0] += w.reward; }
        }
        return s[0] / EVAL_N;
    }

    static double referenz(Cfg cfg, boolean zufall) {
        SWelt w = new SWelt(); w.ohneDornen = true; Rng r = new Rng(4242); double s = 0;
        for (int e = 0; e < EVAL_N; e++) { w.reset(SLerntor.EVAL + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); while (!w.fertig()) { w.schritt(zufall ? r.nextInt(SK.AKT) : SK.WARTEN); s += w.reward; } }
        return s / EVAL_N;
    }

    /** Planer derselben Teilwelt: SPlaner mit Tabellen der Bedingung (Lohn A/B, P2 = Dornen harmlos, in der Teilwelt ohnehin keine); Welt ohneDornen. */
    static double planer(Cfg cfg, int n) {
        STab[][] tabs = STab.vorbereite(cfg, 0);
        SWelt w = new SWelt(); w.ohneDornen = true; double[] o = new double[SWelt.OD], o2 = new double[SWelt.OD]; double s = 0;
        for (int e = 0; e < n; e++) {
            int k = e % 4; w.reset(SLerntor.EVAL + e, cfg); w.setzeRollen(k / 2, k % 2); w.beobachte(o);
            SPlaner pl = new SPlaner(o, cfg, tabs, SLerntor.EVAL + e);
            while (!w.fertig()) { w.beobachte(o); int a = pl.waehle(o); w.schritt(a); w.beobachte(o2); s += w.reward; pl.aktualisiere(a, o2, true); }
        }
        return s / n;
    }

    static Map<String, Object> netz(String bed, long seed) {
        long t0 = System.nanoTime(); Cfg cfg = SLerntor.cfg(bed);
        RAgent.Lern l = SLerntor.lern(); SAgent ag = new SAgent(seed, l); ag.vorteilsnorm = norm(); ag.gae = gae();
        int e1 = eps1(), e2 = eps2(), nFest = (int) (l.festAnteil * e1), fc = (int) (seed % 4) / 2, fr = (int) (seed % 4) % 2;
        SWelt w = new SWelt(); w.ohneDornen = true;
        List<Object> kurve = new ArrayList<>(); Fenster anfang = null, ende = null; SAgent.Diag dA = null, dE = null; Fenster blk = new Fenster();
        int bs = Math.min(BLK, e1);
        for (int ep = 0; ep < e1; ep++) {
            int b = ep / bs, i = ep % bs; boolean erst = b == 0, letzt = ep >= e1 - bs;
            if (i == 0) { blk = new Fenster(); if (erst || letzt) ag.diag = new SAgent.Diag(); }
            episode(ag, w, seed * 100000L + ep, cfg, ep < nFest ? fc : null, ep < nFest ? fr : null, blk);
            if (i == bs - 1) {
                Map<String, Object> m = blk.json(ag.diag, l.gamma); m.put("blockEnde", ep + 1); kurve.add(m);
                if (erst) { anfang = blk; dA = ag.diag; } if (letzt) { ende = blk; dE = ag.diag; } ag.diag = null;
            }
        }
        Map<String, Object> r = new LinkedHashMap<>(); r.put("bedingung", bed); r.put("seed", seed); r.put("vorteilsnorm", norm()); r.put("gae", gae()); r.put("episodenStufe1", e1);
        r.put("stufe1_kurveJeBlock", kurve);
        r.put("stufe1_fensterAnfang", anfang.json(dA, l.gamma)); r.put("stufe1_fensterEnde", ende.json(dE, l.gamma));
        Cfg teil = new Cfg(cfg.lohn, Schmerz.P2, false);
        r.put("stufe1_auswertung", om("lohnAgent", bewerte(ag, cfg, true), "lohnWarten", referenz(cfg, false), "lohnZufall", referenz(cfg, true), "n", EVAL_N));
        if (nurP1()) { r.put("sek", (System.nanoTime() - t0) / 1e9); return r; }
        // Stufe 2: volle Welt direkt im Anschluss (Dornen, Bedingung des Netzes), Rollen gezogen
        w.ohneDornen = false; Fenster f2 = fensterAn(ag); List<Object> k2 = new ArrayList<>();
        for (int ep = 0; ep < e2; ep++) episode(ag, w, seed * 100000L + e1 + ep, cfg, null, null, f2);
        r.put("stufe2_vollweltFenster", f2.json(ag.diag, l.gamma)); ag.diag = null;
        r.put("stufe2_auswertungVollwelt", om("lohnAgent", bewerte(ag, cfg, false), "n", EVAL_N));
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        return r;
    }

    static Map<String, Object> netzCache(Path dir, String bed, long seed) {
        try {
            Path f = dir.resolve(bed + "-" + seed + ".json");
            if (Files.exists(f)) return Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)));
            String j = Json.schreibe(netz(bed, seed));
            Path tmp = dir.resolve(bed + "-" + seed + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(Json.lies(j));
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    static double num(Object o) { return ((Number) o).doubleValue(); }

    public static int main(Path basis, String[] a) throws Exception {
        boolean full = eps1() == 20000, nm = norm();
        String tag = (nm ? "norm" : gae() ? "gae" : "std") + (seed0() == 8020 ? "" : "-s" + seed0()) + (full ? "" : "-test" + eps1());
        Path base = basis.resolve(OUT), dir = base.resolve("cache-" + tag); Files.createDirectories(dir);
        int max = 2; for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) max = Integer.parseInt(a[i + 1]);
        List<Object[]> pend = new ArrayList<>();
        for (String b : BEDS) for (long s = seed0(); s < seed0() + NETZE; s++) if (!Files.exists(dir.resolve(b + "-" + s + ".json"))) pend.add(new Object[]{b, s});
        List<Object[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
        try { List<Future<Map<String, Object>>> fs = new ArrayList<>(); for (Object[] p : batch) fs.add(ex.submit(() -> netzCache(dir, (String) p[0], (Long) p[1]))); for (Future<?> f : fs) f.get(); }
        finally { ex.shutdown(); }
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        // Planer der Teilwelt (einmalig, zwischengespeichert)
        Path pf = base.resolve("planer-teilwelt" + (full ? "" : "-test") + ".json"); Map<String, Object> pj;
        if (Files.exists(pf)) pj = Json.obj(Json.lies(Files.readString(pf, StandardCharsets.UTF_8)));
        else {
            int n = Integer.getInteger("garten.diag.planerN", EVAL_N); pj = new LinkedHashMap<>(); pj.put("episoden", n);
            for (String b : BEDS) pj.put(b, planer(new Cfg(Lohn.valueOf(b.substring(0, 1)), Schmerz.P2, false), n));
            pj.put("anmerkung", "SPlaner/STab-Tabellen der Bedingung A bzw. B mit P2 (Dornen harmlos; in der Teilwelt gibt es ohnehin keine), Welt ohneDornen, Seeds 940000+e; Lohnformel in Teilwelt identisch zu P0 (V = 0)");
            Files.writeString(pf, Json.schreibe(pj), StandardCharsets.UTF_8);
        }
        List<Object> netze = new ArrayList<>(); double cpu = 0;
        for (String b : BEDS) for (int i = 0; i < NETZE; i++) {
            Map<String, Object> m = Json.obj(Json.lies(Files.readString(dir.resolve(b + "-" + (seed0() + i) + ".json"), StandardCharsets.UTF_8))), au = Json.obj(m.get("stufe1_auswertung"));
            double R = num(au.get("lohnAgent")), wa = num(au.get("lohnWarten")), pl = num(pj.get(b)); au.put("lohnPlaner", pl); au.put("gewinnanteilTeilwelt", (R - wa) / (pl - wa));
            cpu += num(m.get("sek")); netze.add(m);
            System.out.printf("%s Seed %d (Teilwelt): Lohn %.2f | Warten %.2f | Zufall %.2f | Planer %.2f | Gewinnanteil %.3f | Vollwelt-Lohn %.2f | %.0f s%n", b, seed0() + i, R, wa, num(au.get("lohnZufall")), pl, (R - wa) / (pl - wa), m.get("stufe2_auswertungVollwelt") == null ? Double.NaN : num(Json.obj(m.get("stufe2_auswertungVollwelt")).get("lohnAgent")), num(m.get("sek")));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "S1 Versuch 3 Lernverfahrensdiagnose (nur Messung): A-P0/B-P0, Seeds 8020-8021, Stufe 1 = nur Phase 1 (" + eps1() + " Ep.), Stufe 2 = " + eps2() + " Ep. volle Welt; Vorteilsnormierung " + (nm ? "AN" : "aus"));
        out.put("vorteilsnorm", nm); out.put("planerTeilwelt", pj); out.put("netze", netze); out.put("episodenAbschluss", om("terminal", terminalBefund())); out.put("rechenzeitSekundenSummeNetze", cpu);
        Files.writeString(base.resolve(full && seed0() == 8020 ? (nm ? "../diagnose-vorteilsnorm.json" : "../diagnose.json") : "ergebnis-" + tag + ".json").normalize(), Json.schreibe(out), StandardCharsets.UTF_8);
        if (full && seed0() == 8030) gaeVergleich(base);
        return 0;
    }

    /** diagnose-gae.json: Vergleich ohne/mit GAE (Seeds 8030-8031, nur Phase 1), wenn beide Laeufe fertig sind. */
    static void gaeVergleich(Path base) throws java.io.IOException {
        Path fs = base.resolve("ergebnis-std-s8030.json"), fg = base.resolve("ergebnis-gae-s8030.json");
        if (!Files.exists(fs) || !Files.exists(fg)) return;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "S1 Versuch 3b: GAE(lambda 0,9) im Akteur, nur Phase 1 (20000 Ep.), Seeds 8030-8031, A-P0/B-P0, mit und ohne --gae; Planer der Teilwelt wie diagnose.json");
        List<Object> zeilen = new ArrayList<>();
        for (String[] f : new String[][]{{"ohne", fs.toString()}, {"mit", fg.toString()}}) {
            Map<String, Object> j = Json.obj(Json.lies(Files.readString(Path.of(f[1]), StandardCharsets.UTF_8)));
            for (Object o : Json.liste(j.get("netze"))) {
                Map<String, Object> n = Json.obj(o), au = Json.obj(n.get("stufe1_auswertung")), e = Json.obj(n.get("stufe1_fensterEnde")), an = Json.obj(n.get("stufe1_fensterAnfang"));
                List<Object> ent = new ArrayList<>(), nah = new ArrayList<>(); for (Object b : Json.liste(n.get("stufe1_kurveJeBlock"))) { ent.add(Json.obj(b).get("aktionsentropieMittel_nat")); nah.add(Json.obj(b).get("nahrungsaufnahmenJeEpisode")); }
                zeilen.add(om("gae", f[0], "bedingung", n.get("bedingung"), "seed", n.get("seed"), "gewinnanteilTeilwelt", au.get("gewinnanteilTeilwelt"), "lohnAgent", au.get("lohnAgent"), "lohnPlaner", au.get("lohnPlaner"),
                    "nahrungsaufnahmenJeEpisode_Ende", e.get("nahrungsaufnahmenJeEpisode"), "anteilEpisodenOhneNahrung_Ende", e.get("anteilEpisodenOhneNahrung"), "anteilEpisodenOhneNahrung_Anfang", an.get("anteilEpisodenOhneNahrung"),
                    "entropieJeBlock", ent, "nahrungJeBlock", nah));
            }
        }
        out.put("zeilen", zeilen);
        Files.writeString(base.resolve("../diagnose-gae.json").normalize(), Json.schreibe(out), StandardCharsets.UTF_8);
    }

    static Map<String, Object> terminalBefund() {
        return om("befund", "KEIN Bug. Kritiker-Ziel: SAgent.acUpdate (v2 = st[i] ? 0 : V(s')); st = 'terminal' aus SLerntor.trainiere/SLerntor2.trainiere/SDiagnose.episode: term = w.abbruch && !w.notAbschaltung.",
            "A", "Abbruch (E <= 0 oder V >= 0,9; SWelt.schritt) setzt abbruch -> terminal -> V(s') = 0 (korrekt: Sterben beendet die Lohnfolge). Zeitlimit T = 120: fertig() wegen t >= T, abbruch false -> terminal false -> Bootstrap mit V(s') (korrekte Truncation).",
            "B", "Kein Abbruch (SWelt.schritt: Abbruchregeln nur fuer Lohn A; E/V geklemmt) -> terminal nie wahr, nur Zeitlimit -> immer Bootstrap. A und B werden mit demselben Code behandelt; Unterschied nur durch die Welt (A-Abbruch).",
            "Notwaechter", "abbruch true, notAbschaltung true -> terminal false -> Bootstrap (Weltfehler, kein Agentenzustand).",
            "Grenze", "Der Kritiker kennt die Restzeit nicht (kein Zeitkanal): Wert stationaer; bei fester T = 120 und gamma 0,97 (Horizont ca. 33) vernachlaessigbar.");
    }
}
