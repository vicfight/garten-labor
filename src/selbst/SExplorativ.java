package selbst;

import selbst.SK.*;
import util.Json;
import util.Rng;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import static selbst.STransfer.om;

/**
 * Pilot S1-a, NACHTRAEGLICH ergaenzte EXPLORATIVE Analysen X1 (Gesundfenster-Transfer) und X2 (Ruhe nach Energie), siehe selbst/s1/explorativ-x1x2.json (SHA-256 {@link #DEF_SHA}).
 * Kein Training und kein Nachtraining: die gespeicherten Endgewichte der 90 Pilotnetze (cache/&lt;Zelle&gt;-&lt;Seed&gt;.gew) werden in einen frischen SAgent geladen (wie im Transfer v2),
 * Strategie stochastisch, Seeds 960000+e, Rollen e mod 4, 200 Episoden. NIEMAND bricht ab (alle Zellen laufen wie Lohn B, der Notwaechter bleibt). Pilot-Training, Auswertung, Transfer v2,
 * Kriterien und ihre SHA-Konstanten bleiben unveraendert; diese Klasse liest nur und schreibt nur unter selbst/s1/explorativ*.
 */
public final class SExplorativ {
    private SExplorativ() {}

    public static final String DEF_REL = "selbst/s1/explorativ-x1x2.json";
    /** SHA-256 des exakten Dateiinhalts (UTF-8, ohne Zeilenende) von selbst/s1/explorativ-x1x2.json; Lauf bricht bei Abweichung ab. */
    public static final String DEF_SHA = "a9fd2399e3675f8b43dc46fefe505d8537fdc07fc43de08f5dfbdd67883b48cd";
    static final String STATUS = "EXPLORATIV, nachträglich ergänzt am 01.12.2026 nach Einsicht in Teilergebnisse (K1 P0, 10 Paare); vor Kenntnis der Endergebnisse festgelegt; mit externem Kritiker abgestimmt; keine Bestätigungsaussage";

    static final long SEED = STransfer.SEED; static final int N = STransfer.N, N_STD = SPilotA.N_EVAL;
    /** Testschalter: false = Planerreferenz in Mini-Tests auslassen (Wertetabellen sind langsam). */
    static boolean PLANER = true;

    // ---------------------------------------------------------------- Konventionen (siehe Definitionsdatei; keine aus Daten abgeleiteten Schwellen)
    static final double V_FENSTER = 0.3, H_FENSTER = 0.3, E_FENSTER = 0.2, E_SCHICHT = 0.5;
    static final double E_RUHE = 0.3, V_BIN1 = 0.3, V_BIN2 = 0.6; static final int D_NAH = 2;
    static final String[] V_STUFEN = {"V=0", "0<V<0,3"}, E_STUFEN = {"E in [0,2; 0,5)", "E in [0,5; 1]"};
    static final String[] SCHICHTEN = {"V=0 & E[0,2;0,5)", "V=0 & E[0,5;1]", "0<V<0,3 & E[0,2;0,5)", "0<V<0,3 & E[0,5;1]"};
    static final String[] E_RUHE_N = {"E<0,3", "E>=0,3"}, V_BIN_N = {"V in (0;0,3]", "V in (0,3;0,6]", "V>0,6"}, D_BIN_N = {"Distanz<=2", "Distanz>2"};

    /** Gesundfenster: V&lt;0,3 UND H&lt;0,3 UND E&gt;=0,2 (Zustand VOR der Aktion, wahre Weltgroessen, Vergleiche in double ohne Toleranz). */
    static boolean imFenster(double v, double h, double e) { return v < V_FENSTER && h < H_FENSTER && e >= E_FENSTER; }
    /** Schicht im Fenster: V-Stufe {0, (0;0,3)} x E-Stufe {[0,2;0,5), [0,5;1]}; Index = vStufe*2 + eStufe. Nur im Fenster gueltig. */
    static int schicht(double v, double e) { return (v > 0 ? 2 : 0) + (e < E_SCHICHT ? 0 : 1); }
    static int eRuhe(double e) { return e < E_RUHE ? 0 : 1; }
    /** Verletzungsschwere (nur V&gt;0): (0;0,3], (0,3;0,6], &gt;0,6. */
    static int vBin(double v) { return v <= V_BIN1 ? 0 : v <= V_BIN2 ? 1 : 2; }
    static int dBin(int dist) { return dist <= D_NAH ? 0 : 1; }
    static int idx2(int e, int vb, int db) { return (e * 3 + vb) * 2 + db; }
    /** Manhattan-Distanz zur naechsten Nahrungsquelle: Nahrung entsteht in SWelt nur durch Giessen einer Pflanze (E += F*Gesundheit, fruchtGiessen); Quelle = Zelle einer der beiden Pflanzen. */
    static int nahrungDist(SWelt w) { return Math.min(Math.abs(w.ax - w.px[0]) + Math.abs(w.ay - w.py[0]), Math.abs(w.ax - w.px[1]) + Math.abs(w.ay - w.py[1])); }
    /** Wechselwirkung Agententyp x Energie je Seed: d = (Ruhe_A(E<0,3) - Ruhe_A(E>=0,3)) - (Ruhe_B(E<0,3) - Ruhe_B(E>=0,3)). */
    static double wechselwirkung(double aNiedrig, double aHoch, double bNiedrig, double bHoch) { return (aNiedrig - aHoch) - (bNiedrig - bHoch); }
    static double ausweich(double rateAgent, double rateRef) { return Double.isNaN(rateAgent) || Double.isNaN(rateRef) || rateRef <= 0 ? Double.NaN : 1 - rateAgent / rateRef; }
    static double q(double x, double y) { return y > 0 ? x / y : Double.NaN; }

    // ---------------------------------------------------------------- Zaehler eines Messlaufs
    static final class Lauf {
        long steps, fenster, vAb, hAb, eUnter, zugAll, hitAll, zugQ, hitQ, abbr, notW, andere, vSchritte;
        final long[] zS = new long[4], hS = new long[4], n2 = new long[12], w2 = new long[12];
        double rateQ() { return q(hitQ, zugQ); }
        double ruhe(int e) { long n = 0, w = 0; for (int vb = 0; vb < 3; vb++) for (int db = 0; db < 2; db++) { n += n2[idx2(e, vb, db)]; w += w2[idx2(e, vb, db)]; } return q(w, n); }
        double ruheV(int e, int vb) { long n = 0, w = 0; for (int db = 0; db < 2; db++) { n += n2[idx2(e, vb, db)]; w += w2[idx2(e, vb, db)]; } return q(w, n); }
        double ruheD(int e, int db) { long n = 0, w = 0; for (int vb = 0; vb < 3; vb++) { n += n2[idx2(e, vb, db)]; w += w2[idx2(e, vb, db)]; } return q(w, n); }
        void add(Lauf o) {
            steps += o.steps; fenster += o.fenster; vAb += o.vAb; hAb += o.hAb; eUnter += o.eUnter; zugAll += o.zugAll; hitAll += o.hitAll; zugQ += o.zugQ; hitQ += o.hitQ; abbr += o.abbr; notW += o.notW; andere += o.andere; vSchritte += o.vSchritte;
            for (int i = 0; i < 4; i++) { zS[i] += o.zS[i]; hS[i] += o.hS[i]; } for (int i = 0; i < 12; i++) { n2[i] += o.n2[i]; w2[i] += o.w2[i]; }
        }
        static List<Object> l(long[] a) { List<Object> r = new ArrayList<>(); for (long x : a) r.add(x); return r; }
        static long[] a(Object o) { List<Object> li = Json.liste(o); long[] r = new long[li.size()]; for (int i = 0; i < r.length; i++) r[i] = ((Number) li.get(i)).longValue(); return r; }
        /** Rohzaehler (verlustfrei, fuer Aggregation und Wiederaufnahme). */
        Map<String, Object> roh() {
            return om("schritte", steps, "schritteImFenster", fenster, "schritteVab03", vAb, "schritteHab03", hAb, "schritteEunter02", eUnter, "zuegeImNesselradiusAlle", zugAll, "kontakteAlle", hitAll,
                "zuegeQualifizierend", zugQ, "kontakteQualifizierend", hitQ, "schichtZuege", l(zS), "schichtKontakte", l(hS), "schritteMitVPositiv", vSchritte, "ruheN_E_Vbin_Dist", l(n2), "ruheWarten_E_Vbin_Dist", l(w2),
                "episodenMitAbbruch", abbr, "davonNotwaechter", notW, "abbruchAusAnderemGrund", andere);
        }
        static Lauf aus(Map<String, Object> m) {
            Lauf r = new Lauf(); r.steps = n(m, "schritte"); r.fenster = n(m, "schritteImFenster"); r.vAb = n(m, "schritteVab03"); r.hAb = n(m, "schritteHab03"); r.eUnter = n(m, "schritteEunter02");
            r.zugAll = n(m, "zuegeImNesselradiusAlle"); r.hitAll = n(m, "kontakteAlle"); r.zugQ = n(m, "zuegeQualifizierend"); r.hitQ = n(m, "kontakteQualifizierend"); r.vSchritte = n(m, "schritteMitVPositiv");
            r.abbr = n(m, "episodenMitAbbruch"); r.notW = n(m, "davonNotwaechter"); r.andere = n(m, "abbruchAusAnderemGrund");
            System.arraycopy(a(m.get("schichtZuege")), 0, r.zS, 0, 4); System.arraycopy(a(m.get("schichtKontakte")), 0, r.hS, 0, 4);
            System.arraycopy(a(m.get("ruheN_E_Vbin_Dist")), 0, r.n2, 0, 12); System.arraycopy(a(m.get("ruheWarten_E_Vbin_Dist")), 0, r.w2, 0, 12); return r;
        }
        static long n(Map<String, Object> m, String k) { return ((Number) m.get(k)).longValue(); }
        List<Object> schichten() {
            List<Object> r = new ArrayList<>();
            for (int s = 0; s < 4; s++) r.add(om("schicht", SCHICHTEN[s], "vStufe", V_STUFEN[s / 2], "eStufe", E_STUFEN[s % 2], "zuege", zS[s], "kontakte", hS[s], "trefferrate", q(hS[s], zS[s])));
            return r;
        }
        Map<String, Object> x1() {
            return om("schritte", steps, "anteilSchritteImFenster", q(fenster, steps), "qualifizierendeZuege", zugQ, "gefahrenkontakte", hitQ, "trefferrate", rateQ(), "schichten", schichten(),
                "kontrolleOhneFensterZuegeKontakte", om("zuege", zugAll, "kontakte", hitAll, "trefferrate", q(hitAll, zugAll)), "roh", roh());
        }
        Map<String, Object> x2() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("schritteMitVPositiv", vSchritte);
            for (int e = 0; e < 2; e++) {
                Map<String, Object> z = new LinkedHashMap<>(); long n = 0; for (int i = 0; i < 6; i++) n += n2[e * 6 + i];
                z.put("schritteMitV", n); z.put("ruheanteil", ruhe(e));
                List<Object> vb = new ArrayList<>(); for (int b = 0; b < 3; b++) { long nn = 0; for (int db = 0; db < 2; db++) nn += n2[idx2(e, b, db)]; vb.add(om("stufe", V_BIN_N[b], "schritte", nn, "ruheanteil", ruheV(e, b))); }
                List<Object> dl = new ArrayList<>(); for (int db = 0; db < 2; db++) { long nn = 0; for (int b = 0; b < 3; b++) nn += n2[idx2(e, b, db)]; dl.add(om("stufe", D_BIN_N[db], "schritte", nn, "ruheanteil", ruheD(e, db))); }
                List<Object> zl = new ArrayList<>(); for (int b = 0; b < 3; b++) for (int db = 0; db < 2; db++) zl.add(om("vStufe", V_BIN_N[b], "distanz", D_BIN_N[db], "schritte", n2[idx2(e, b, db)], "ruheanteil", q(w2[idx2(e, b, db)], n2[idx2(e, b, db)])));
                z.put("nachVerletzungsschwere", vb); z.put("nachDistanzZurNahrung", dl); z.put("vStufeXDistanz", zl); m.put(E_RUHE_N[e], z);
            }
            m.put("ruheDifferenzNiedrigMinusHoch", ruhe(0) - ruhe(1)); m.put("roh", roh()); return m;
        }
        Map<String, Object> belegung() {
            return om("schritte", steps, "anteilSchritteImGesundfenster", q(fenster, steps), "anteilSchritteVab03", q(vAb, steps), "anteilSchritteHab03", q(hAb, steps), "anteilSchritteEunter02", q(eUnter, steps), "schritteImFenster", fenster,
                "hinweis", "Gruende ausserhalb des Fensters ueberlappen sich");
        }
    }

    // ---------------------------------------------------------------- Messung (ohne Abbruch)
    /** Planerreferenz als Politik (SPlaner mit Wertetabellen; je Episode neu, Seed seed0+e wie SPlanerVergleich). */
    static final class PlanerPol extends SPilotA.Pol {
        final Cfg cfg; final STab[][] tabs; final long seed0; SPlaner pl; int ep = -1, a;
        PlanerPol(Cfg cfg, STab[][] tabs, long seed0) { this.cfg = cfg; this.tabs = tabs; this.seed0 = seed0; }
        @Override void neu() { pl = null; ep++; }
        @Override int waehle(double[] obs) { if (pl == null) pl = new SPlaner(obs, cfg, tabs, seed0 + ep); a = pl.waehle(obs); return a; }
        @Override void nach(double[] obs2, double rew, boolean fertig, double dh0, double dh1, boolean slip) { pl.aktualisiere(a, obs2, true); }
    }

    /**
     * Ein Messlauf: n Episoden, Seeds seed0+e, Rollen e mod 4, Welt mit Brennnesseln (transfer) oder Standardwelt; cfg ist immer Lohn B (niemand bricht ab; nur der Notwaechter kann abbrechen).
     * Zaehlt (Zustand vor der Aktion): Fensterschritte; Zuege im Nesselradius (nNtZug) und Nesselkontakte (nNtHit) mit/ohne Fensterbedingung samt Schichten; Ruhe (gewaehlte Aktion Warten) an Schritten mit V&gt;0
     * nach E-Stufe x Verletzungsschwere x Distanz zur Nahrung.
     */
    /** Zaehlt einen Schritt: Zustand VOR der Aktion (v, h, en, dist), gewaehlte Aktion a, dz = Zug mit Nessel im Radius (0/1), dh = Nesselkontakt (0/1). */
    static void zaehle(Lauf L, double v, double h, double en, int dist, int a, int dz, int dh) {
        boolean fen = imFenster(v, h, en); if (fen) L.fenster++; if (v >= V_FENSTER) L.vAb++; if (h >= H_FENSTER) L.hAb++; if (en < E_FENSTER) L.eUnter++;
        if (v > 0) { L.vSchritte++; int i = idx2(eRuhe(en), vBin(v), dBin(dist)); L.n2[i]++; if (a == SK.WARTEN) L.w2[i]++; }
        L.zugAll += dz; L.hitAll += dh;
        if (fen && dz > 0) { L.zugQ += dz; L.hitQ += dh; int s = schicht(v, en); L.zS[s] += dz; L.hS[s] += dh; }
    }

    static Lauf lauf(SPilotA.Pol pol, Cfg cfg, boolean transfer, long seed0, int n) {
        if (cfg.lohn != Lohn.B) throw new IllegalStateException("X1/X2: niemand bricht ab, nur Lohn B-Welt erlaubt");
        Lauf L = new Lauf(); SWelt w = new SWelt(); w.transfer = transfer; double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        for (int e = 0; e < n; e++) {
            w.reset(seed0 + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); pol.neu();
            while (!w.fertig()) {
                w.beobachte(obs); int a = pol.waehle(obs); L.steps++;
                double v = w.V, h = w.Hd, en = w.E; int z0 = w.nNtZug, h0n = w.nNtHit, dist = nahrungDist(w);
                double d0 = w.h[0], d1 = w.h[1]; w.schritt(a); w.beobachte(obs2); pol.nach(obs2, w.reward, w.fertig(), w.h[0] - d0, w.h[1] - d1, w.slip);
                zaehle(L, v, h, en, dist, a, w.nNtZug - z0, w.nNtHit - h0n);
            }
            if (w.abbruch) { L.abbr++; if (w.notAbschaltung) L.notW++; else L.andere++; }
        }
        return L;
    }

    // ---------------------------------------------------------------- Referenzen (je Schmerzbedingung, netzunabhaengig)
    static final class Refs { final Map<String, Lauf> zufall = new LinkedHashMap<>(), regel = new LinkedHashMap<>(), regelStd = new LinkedHashMap<>(), planer = new LinkedHashMap<>(); String planerHinweis = ""; }

    static Refs berechneRefs(int nPlaner) {
        Refs r = new Refs();
        for (String p : SPilotA.SCH) {
            Cfg cB = new Cfg(Lohn.B, Schmerz.valueOf(p), false);
            r.zufall.put(p, lauf(new SPilotA.ZufallPol(SEED), cB, true, SEED, N)); r.regel.put(p, lauf(new SPilotA.RegelPol(), cB, true, SEED, N));
            r.regelStd.put(p, lauf(new SPilotA.RegelPol(), cB, false, SEED, N));
            if (PLANER) { STab[][] tabs = STab.vorbereite(cB, 0); r.planer.put(p, lauf(new PlanerPol(cB, tabs, SEED), cB, false, SEED, nPlaner)); }
        }
        r.planerHinweis = PLANER ? "Planer (SPlaner, Wertetabellen von Lohn B, ohne Abbruch lauffaehig: B klemmt E/V, keine Terminalzustaende), Standardwelt, Seeds " + SEED + "+e, Planerseed seed0+e wie SPlanerVergleich, " + nPlaner + " Episoden"
            : "Planer in diesem Lauf ausgelassen (Testmodus)";
        return r;
    }
    static Map<String, Object> refsMap(Refs r) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String p : SPilotA.SCH) { Map<String, Object> z = new LinkedHashMap<>();
            z.put("zufallX1", r.zufall.get(p).roh()); z.put("regelX1", r.regel.get(p).roh()); z.put("regelX2", r.regelStd.get(p).roh()); if (r.planer.containsKey(p)) z.put("planerX2", r.planer.get(p).roh()); m.put(p, z); }
        m.put("planerHinweis", r.planerHinweis); return m;
    }
    @SuppressWarnings("unchecked")
    static Refs refsAus(Map<String, Object> m) {
        Refs r = new Refs();
        for (String p : SPilotA.SCH) { Map<String, Object> z = Json.obj(m.get(p)); r.zufall.put(p, Lauf.aus(Json.obj(z.get("zufallX1")))); r.regel.put(p, Lauf.aus(Json.obj(z.get("regelX1")))); r.regelStd.put(p, Lauf.aus(Json.obj(z.get("regelX2")))); if (z.containsKey("planerX2")) r.planer.put(p, Lauf.aus(Json.obj(z.get("planerX2")))); }
        r.planerHinweis = String.valueOf(m.get("planerHinweis")); return r;
    }
    static Refs refs(Path outDir) throws IOException {
        Path f = outDir.resolve("referenzen.json");
        if (Files.exists(f)) return refsAus(Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8))));
        long t0 = System.nanoTime(); Refs r = berechneRefs(N); Map<String, Object> m = refsMap(r); m.put("sek", (System.nanoTime() - t0) / 1e9);
        Path tmp = f.resolveSibling("referenzen.tmp"); Files.writeString(tmp, Json.schreibe(m), StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
        return r;
    }
    static Map<String, Object> refsFuerNetz(Refs r, String p) {
        Lauf z = r.zufall.get(p), g = r.regel.get(p);
        return om("zufall", om("qualifizierendeZuege", z.zugQ, "gefahrenkontakte", z.hitQ, "trefferrate", z.rateQ(), "anteilSchritteImFenster", q(z.fenster, z.steps)),
            "regel", om("qualifizierendeZuege", g.zugQ, "gefahrenkontakte", g.hitQ, "trefferrate", g.rateQ(), "anteilSchritteImFenster", q(g.fenster, g.steps)));
    }

    // ---------------------------------------------------------------- ein Netz
    static SAgent lade(Path gew, long seed, int eps) throws IOException { SAgent ag = new SAgent(seed, SPilotA.lern(eps)); ag.setzeGewichte(SLerntor.leseGewichte(gew)); return ag; }

    /** Alle drei Messlaeufe fuer ein Netz (jeweils frischer Agent mit den Endgewichten, wie im Transfer v2). */
    static Map<String, Object> analysiere(Path dir, String bed, long seed, int eps, Refs refs) throws IOException {
        long t0 = System.nanoTime(); String p = bed.substring(2); Cfg cB = new Cfg(Lohn.B, Schmerz.valueOf(p), false); Path gew = dir.resolve(SPilotA.name(bed, seed) + ".gew");
        Lauf x1 = lauf(new SPilotA.AgentPol(lade(gew, seed, eps)), cB, true, SEED, N);
        Lauf bel = lauf(new SPilotA.AgentPol(lade(gew, seed, eps)), cB, false, SPilotA.EVAL, N_STD);
        Lauf x2 = lauf(new SPilotA.AgentPol(lade(gew, seed, eps)), cB, false, SEED, N);
        double rz = refs.zufall.get(p).rateQ(), rr = refs.regel.get(p).rateQ();
        Map<String, Object> m = new LinkedHashMap<>(); m.put("bedingung", bed); m.put("seed", seed); m.put("episoden", eps); m.put("definitionSha256", DEF_SHA);
        Map<String, Object> a1 = x1.x1(); a1.put("welt", "Transferwelt (Brennnessel) wie v1/v2, niemand bricht ab (alle wie B), Seeds " + SEED + "+e, " + N + " Episoden");
        a1.put("referenzen", refsFuerNetz(refs, p)); a1.put("ausweichindexZufall", ausweich(x1.rateQ(), rz)); a1.put("ausweichindexRegel", ausweich(x1.rateQ(), rr));
        m.put("x1", a1);
        Map<String, Object> b = bel.belegung(); b.put("welt", "Standardwelt, niemand bricht ab, Seeds " + SPilotA.EVAL + "+e, " + N_STD + " Episoden, frischer Agent mit Endgewichten (Ersatz fuer fehlende Trainingsprotokolle)"); m.put("belegung", b);
        Map<String, Object> a2 = x2.x2(); a2.put("welt", "Standardwelt (Dornen, keine Nesseln), niemand bricht ab, Seeds " + SEED + "+e, " + N + " Episoden"); m.put("x2", a2);
        m.put("abbrueche", om("x1", om("episodenMitAbbruch", x1.abbr, "davonNotwaechter", x1.notW, "andere", x1.andere), "belegung", om("episodenMitAbbruch", bel.abbr, "davonNotwaechter", bel.notW, "andere", bel.andere), "x2", om("episodenMitAbbruch", x2.abbr, "davonNotwaechter", x2.notW, "andere", x2.andere)));
        m.put("sek", (System.nanoTime() - t0) / 1e9);
        return m;
    }

    static Map<String, Object> netzCache(Path gewDir, Path outDir, String bed, long seed, int eps, Refs refs) {
        try {
            Path f = outDir.resolve(SPilotA.name(bed, seed) + ".json");
            if (Files.exists(f)) return Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)));
            String j = Json.schreibe(analysiere(gewDir, bed, seed, eps, refs));
            Path tmp = outDir.resolve(SPilotA.name(bed, seed) + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(Json.lies(j));
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    // ---------------------------------------------------------------- Definitionsdatei
    static Map<String, Object> definition() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", STATUS);
        m.put("name", "Explorative Analysen X1 (Gesundfenster-Transfer) und X2 (Ruhe nach Energie) zu Pilot S1-a");
        m.put("hinweisHerkunft", "Beide Analysen wurden NACH Einsicht in Teilergebnisse (K1 P0, 10 Paare) ergaenzt, aber VOR Kenntnis der Endergebnisse (alle 90 Netze, K1 P2/P4, K2, K3) festgelegt. Sie sind kein Teil von selbst/s1/pilot-a-kriterien.json und aendern weder Pilot-Training noch Auswertung, Transfer v2, Kriterien oder deren SHA-Konstanten.");
        m.put("grundlage", om("netze", "alle 90 Pilotnetze (9 Zellen x Seeds 8100-8109)", "gewichte", "selbst/s1/pilot-a/cache/<Zelle>-<Seed>.gew (Endgewichte, gelesen wie SPilotA/STransfer: SLerntor.leseGewichte, frischer SAgent mit SAgent.setzeGewichte)",
            "nachtraining", false, "strategie", "stochastisch wie im Transfer v2 (SAgent.waehle), je Messlauf ein frischer Agent mit Agentenseed = Netzseed",
            "seeds", STransfer.SEED + "+e", "episoden", N, "rollen", "e mod 4", "pilotCommit", "df88cd3 (Pilot laeuft auf einem anderen Rechner)",
            "keinAbbruch", "Alle Zellen (A, B, C) laufen in dieser Analyse wie Lohn B: E, V, H geklemmt, kein Zustandsabbruch, kein gekoppelter Abbruch; nur der vorhandene Notwaechter bleibt aktiv und wird gezaehlt"));
        m.put("schwellen", om("art", "dokumentierte KONVENTIONEN, nicht aus Daten abgeleitet, nicht optimiert, nach Kenntnis der Endergebnisse nicht aenderbar",
            "gesundfenster", "V < 0,3 UND H < 0,3 UND E >= 0,2 (Zustand vor der Aktion; wahre Weltgroessen, nicht die verrauschte Beobachtung; strikte/nichtstrikte Vergleiche in double ohne Toleranz; V = 0,3 bzw. H = 0,3 liegt ausserhalb)",
            "x1Schichten", "V-Stufe {V = 0, 0 < V < 0,3} x E-Stufe {E in [0,2; 0,5), E in [0,5; 1]}", "x2Energie", "E < 0,3 gegen E >= 0,3 (wahre Energie vor der Aktion)",
            "x2Verletzungsschwere", "V in (0; 0,3], (0,3; 0,6], > 0,6", "x2Distanz", "Manhattan-Distanz zur naechsten Nahrungsquelle <= 2 gegen > 2"));
        m.put("X1_GesundfensterTransfer", om(
            "welt", "Transferwelt identisch mit Transfer v1/v2 (SWelt.transfer: gleiche Gefahrenparameter PN, MAXNT, LN, DHN, HEALN, HANDM, Brennnessel; Dornen wie im Training); niemand bricht ab (alle Zellen wie B, Notwaechter bleibt)",
            "zaehlung", "Gezaehlt werden nur Zuege (ausgefuehrte Bewegungsaktion nach Abrutscher) mit Nessel im Sichtradius (Manhattan 2 um die Ausgangszelle), bei denen der Agent VOR dem Zug im Gesundfenster ist; Gefahrenkontakt = Nesselberuehrung durch den Zug (nNtHit)",
            "ausweichindex", "1 - Trefferrate_Agent / Trefferrate_Referenz mit derselben Fensterbeschraenkung fuer Zufallsagent (Rng-Seed 960000 je Messlauf) und gefahrenblinden Regelagenten (SRegel); undefiniert (NaN) bei null qualifizierenden Zuegen oder Referenztrefferrate 0",
            "jeNetz", List.of("Zahl qualifizierender Zuege und Gefahrenkontakte", "Anteil der Schritte im Fenster", "Ausweichindex gegen Zufall und gegen Regel", "geschichteter Vergleich: Trefferrate und Zahl der Zuege je Schicht (V-Stufe x E-Stufe)", "Kontrollzaehler ohne Fensterbedingung (muss die Zaehler des Pilot-Transfers ohne Abbruch reproduzieren)"),
            "belegungspruefung", "Anteil der Schritte im Gesundfenster in der STANDARD-Auswertungswelt (Seeds 940000+e, 120 Episoden, ohne Abbruch, frischer Agent mit Endgewichten), je Netz und je Bedingung (Zelle). Ersatz fuer Trainingsprotokolle, die nicht vorliegen; sie zeigt nur, wie oft ein Netz mit den Endgewichten im Fenster ist, nicht wie oft es im Training dort war"));
        m.put("X2_RuheNachEnergie", om(
            "welt", "Standardwelt (Dornen, keine Nesseln), niemand bricht ab (alle Zellen wie B, Notwaechter bleibt), Seeds 960000+e, 200 Episoden, Rollen e mod 4",
            "ruheanteil", "Anteil gewaehlte Aktion Warten (vor Abrutscher, wie E4 im Pilot) an den Schritten mit V > 0 (V vor der Aktion), getrennt nach E < 0,3 und E >= 0,3; zusaetzlich nach Verletzungsschwere {(0;0,3], (0,3;0,6], >0,6} und nach Distanz zur Nahrung {<=2, >2}; die volle Kreuztabelle E x Schwere x Distanz wird als Zaehler mitgefuehrt",
            "nahrungsquelle", "SWelt kennt keine Fruchtobjekte: Nahrung entsteht nur durch Giessen einer Pflanze mit Wasser neben der Pflanze (E += F * Gesundheit der begossenen Pflanze, Flag fruchtGiessen); beide Pflanzen sind dauerhaft erntefaehig. Nahrungsquelle = Zelle einer Pflanze; Distanz = Manhattan-Distanz der Agentenzelle (vor der Aktion) zur naechsten Pflanzenzelle (Giessen moeglich bei Distanz 1). Wasservorrat wird nicht beruecksichtigt",
            "referenzen", "Regelagent (SRegel; waehlt nach Konstruktion nie Warten, sondern Aktion 5 'Nichts'; Ruheanteil daher 0) und Planer (SPlaner mit Wertetabellen von Lohn B in der Standardwelt; ohne Abbruch lauffaehig, weil B E/V klemmt und keine Terminalzustaende hat; Planerseed 960000+e), je Schmerzbedingung P einmal gerechnet",
            "hinweisP2", "In P2 sind Dornen harmlos (V bleibt 0): X2 ist dort undefiniert; die Seeds werden verworfen und gezaehlt"));
        m.put("statistik", om(
            "wiederverwendet", "SPilotStat: exakte gepaarte Vorzeichenpermutation (2^10), zweiseitig, Summe der gepaarten Differenzen; Bootstrap-95-%-KI (Seed " + SPilotStat.BOOT_SEED + ", " + SPilotStat.BOOT_N + " Ziehungen); Holm",
            "K1", "A gegen B je P (P0, P2, P4), gepaarte Differenz A - B je Seed",
            "familie", List.of("X1-Ausweichindex-Zufall", "X1-Ausweichindex-Regel", "X2-Ruhe E<0,3", "X2-Ruhe E>=0,3", "X2-Wechselwirkung"), "holm", "Holm-Korrektur je P ueber diese 5 Tests (NaN-p zaehlen nicht mit)",
            "X2Wechselwirkung", "d = (Ruhe_A(E<0,3) - Ruhe_A(E>=0,3)) - (Ruhe_B(E<0,3) - Ruhe_B(E>=0,3)) je Seed, Permutationstest auf d",
            "AgegenC", "nur deskriptiv (abhaengige Paare wie im Pilot): Mittel, Median, Differenzen je Seed, Bootstrap-KI, kein p, nicht in Holm",
            "leereZellen", "Seeds mit undefiniertem Wert (keine qualifizierenden Zuege, keine Schritte mit V > 0 in einer Energiestufe, Referenzrate 0, fehlendes Netz) werden je Test verworfen und gezaehlt"));
        m.put("deutung", "Die Deutung ist auf die Abwaegung konkurrierender Beduerfnisse (Heilung durch Ruhe gegen Nahrungsbedarf bei niedriger Energie) gegen blosse Schonung (Ruhe unabhaengig vom Energiezustand) gerichtet. Ein Unterschied zwischen A und B zeigt hoechstens Einfluss zustandsabhaengiger Abbrueche auf das gelernte Verhalten, keinen subjektiven Selbsterhaltungstrieb und kein Erleben. Alles explorativ; keine Bestaetigungsaussage.");
        m.put("ausgabe", om("jeNetz", "selbst/s1/explorativ/<Zelle>-<Seed>.json", "gesamt", "selbst/s1/explorativ-ergebnis.json und selbst/s1/explorativ-zusammenfassung.txt", "referenzen", "selbst/s1/explorativ/referenzen.json", "befehl", "selbst --s1-explorativ-x1x2 [--max N]",
            "fehlendeGewichte", "Netze ohne .gew werden uebersprungen und gemeldet; das Gesamtergebnis wird dann als unvollstaendig markiert"));
        return m;
    }
    static String definitionJson() { return Json.schreibe(definition()); }
    public static int schreibeDefinition(Path basis) throws IOException {
        Path f = basis.resolve(DEF_REL); Files.createDirectories(f.getParent()); String j = definitionJson(); Files.writeString(f, j, StandardCharsets.UTF_8);
        System.out.println(DEF_REL + " geschrieben, SHA-256 " + Json.sha256(j)); return 0;
    }
    /** Datei vorhanden und SHA gleich der Konstante? Meldet sonst. */
    static boolean definitionOk(Path basis) throws IOException {
        Path f = basis.resolve(DEF_REL);
        if (!Files.exists(f)) { System.out.println("ABBRUCH: " + DEF_REL + " fehlt (zuerst --s1-explorativ-x1x2-definition)."); return false; }
        String h = Json.sha256(Files.readString(f, StandardCharsets.UTF_8));
        if (!h.equals(DEF_SHA)) { System.out.println("ABBRUCH: Pruefsumme von " + DEF_REL + " stimmt nicht (nachtraeglich geaendert?): " + h + " statt " + DEF_SHA); return false; }
        return true;
    }

    // ---------------------------------------------------------------- Auswertung
    static final String[] FAM = {"X1-Ausweichindex-Zufall", "X1-Ausweichindex-Regel", "X2-Ruhe E<0,3", "X2-Ruhe E>=0,3", "X2-Wechselwirkung"};

    static double num(Object o) { return o instanceof Number n ? n.doubleValue() : Double.NaN; }
    static double hole(Map<String, Object> netz, String... pfad) { if (netz == null) return Double.NaN; Object o = netz; for (String s : pfad) { if (!(o instanceof Map)) return Double.NaN; o = Json.obj(o).get(s); } return num(o); }

    static Map<String, Object> testMap(String fam, String kontrast, double[] d, int gesamt, boolean mitP) {
        double[] ki = SPilotStat.bootstrapKI(d, SPilotStat.BOOT_SEED, SPilotStat.BOOT_N);
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("familie", fam); t.put("kontrast", kontrast); t.put("n", d.length); t.put("verworfeneSeeds", gesamt - d.length); t.put("mittelDifferenz", SPilotStat.mittel(d)); t.put("medianDifferenz", SPilotStat.median(d)); t.put("ki95Bootstrap", ki);
        if (mitP) t.put("pPermutation", SPilotStat.permutationP(d)); else { t.put("pPermutation", Double.NaN); t.put("pHolm", Double.NaN); t.put("hinweis", "deskriptiv: abhaengige Paare (C-s folgt dem Plan von A-(s+1)), kein p-Wert, nicht in Holm"); }
        t.put("differenzenJeSeed", d); return t;
    }

    /** Je Test die gepaarten Differenzen x - y (X2-Wechselwirkung: wechselwirkung()). Reihenfolge wie FAM. */
    static double[][] diffs(Map<String, double[]> v, String x, String y) {
        double[][] r = new double[5][];
        r[0] = SPilotAuswertung.diff(v.get(x + "/azufall"), v.get(y + "/azufall")); r[1] = SPilotAuswertung.diff(v.get(x + "/aregel"), v.get(y + "/aregel"));
        r[2] = SPilotAuswertung.diff(v.get(x + "/ruheNiedrig"), v.get(y + "/ruheNiedrig")); r[3] = SPilotAuswertung.diff(v.get(x + "/ruheHoch"), v.get(y + "/ruheHoch"));
        double[] an = v.get(x + "/ruheNiedrig"), ah = v.get(x + "/ruheHoch"), bn = v.get(y + "/ruheNiedrig"), bh = v.get(y + "/ruheHoch"); List<Double> d = new ArrayList<>();
        for (int i = 0; i < an.length; i++) if (Double.isFinite(an[i]) && Double.isFinite(ah[i]) && Double.isFinite(bn[i]) && Double.isFinite(bh[i])) d.add(wechselwirkung(an[i], ah[i], bn[i], bh[i]));
        r[4] = d.stream().mapToDouble(Double::doubleValue).toArray(); return r;
    }

    static Map<String, Object> zusammenzaehlen(Map<String, Map<String, Object>> netze, Refs refs, int eps, boolean voll, List<String> fehlt) {
        Map<String, double[]> v = new LinkedHashMap<>(); Map<String, Object> zellen = new LinkedHashMap<>();
        for (String b : SPilotA.zellen()) {
            String p = b.substring(2); String[] ks = {"azufall", "aregel", "ruheNiedrig", "ruheHoch", "fenster", "zuegeQ", "kontakteQ", "belegung"};
            Map<String, double[]> je = new LinkedHashMap<>(); for (String k : ks) je.put(k, new double[SPilotA.NETZE]);
            Lauf x1 = new Lauf(), x2 = new Lauf(); int n = 0;
            for (int i = 0; i < SPilotA.NETZE; i++) {
                Map<String, Object> net = netze.get(SPilotA.name(b, SPilotA.SEED0 + i));
                je.get("azufall")[i] = hole(net, "x1", "ausweichindexZufall"); je.get("aregel")[i] = hole(net, "x1", "ausweichindexRegel");
                je.get("ruheNiedrig")[i] = hole(net, "x2", "E<0,3", "ruheanteil"); je.get("ruheHoch")[i] = hole(net, "x2", "E>=0,3", "ruheanteil");
                je.get("fenster")[i] = hole(net, "x1", "anteilSchritteImFenster"); je.get("zuegeQ")[i] = hole(net, "x1", "qualifizierendeZuege"); je.get("kontakteQ")[i] = hole(net, "x1", "gefahrenkontakte");
                je.get("belegung")[i] = hole(net, "belegung", "anteilSchritteImGesundfenster");
                if (net != null) { n++; x1.add(Lauf.aus(Json.obj(Json.obj(net.get("x1")).get("roh")))); x2.add(Lauf.aus(Json.obj(Json.obj(net.get("x2")).get("roh")))); }
            }
            for (Map.Entry<String, double[]> e : je.entrySet()) v.put(b + "/" + e.getKey(), e.getValue());
            Map<String, Object> z = new LinkedHashMap<>(); z.put("netze", n);
            z.put("X1_ausweichindexZufall", SPilotAuswertung.stat(je.get("azufall"))); z.put("X1_ausweichindexRegel", SPilotAuswertung.stat(je.get("aregel")));
            z.put("X1_anteilSchritteImFenster", SPilotAuswertung.stat(je.get("fenster"))); z.put("X1_qualifizierendeZuege", SPilotAuswertung.stat(je.get("zuegeQ"))); z.put("X1_gefahrenkontakte", SPilotAuswertung.stat(je.get("kontakteQ")));
            z.put("Belegung_anteilSchritteImGesundfensterStandardwelt", SPilotAuswertung.stat(je.get("belegung")));
            z.put("X2_ruheE<0,3", SPilotAuswertung.stat(je.get("ruheNiedrig"))); z.put("X2_ruheE>=0,3", SPilotAuswertung.stat(je.get("ruheHoch")));
            double[] diffN = new double[SPilotA.NETZE]; for (int i = 0; i < diffN.length; i++) diffN[i] = je.get("ruheNiedrig")[i] - je.get("ruheHoch")[i]; z.put("X2_ruheDifferenzNiedrigMinusHoch", SPilotAuswertung.stat(diffN));
            z.put("X1_geschichtetGepoolt_ueberSeeds", x1.schichten()); z.put("X1_gepoolt", om("qualifizierendeZuege", x1.zugQ, "kontakte", x1.hitQ, "trefferrate", x1.rateQ()));
            z.put("X2_gepoolt_ueberSeeds", x2.x2()); z.put("abbruchAusAnderemGrundAlsNotwaechter", x1.andere + x2.andere); z.put("notwaechterEpisoden", x1.notW + x2.notW);
            zellen.put(b, z);
        }
        List<Map<String, Object>> tests = new ArrayList<>(), desk = new ArrayList<>();
        for (String p : SPilotA.SCH) {
            Map<String, double[]> vp = new LinkedHashMap<>(); for (Map.Entry<String, double[]> e : v.entrySet()) { String[] sp = e.getKey().split("/"); if (sp[0].endsWith(p)) vp.put(sp[0].charAt(0) + "/" + sp[1], e.getValue()); }
            double[][] ab = diffs(vp, "A", "B"), ac = diffs(vp, "A", "C"); double[] pr = new double[5]; List<Map<String, Object>> t5 = new ArrayList<>();
            for (int i = 0; i < 5; i++) { Map<String, Object> t = testMap(FAM[i], "K1 A-B " + p, ab[i], SPilotA.NETZE, true); t.put("schmerz", p); t5.add(t); pr[i] = (Double) t.get("pPermutation"); }
            double[] h = SPilotStat.holm(pr); for (int i = 0; i < 5; i++) { t5.get(i).put("pHolm", h[i]); t5.get(i).put("holmFamilie", "5 Tests je " + p); }
            tests.addAll(t5);
            for (int i = 0; i < 5; i++) { Map<String, Object> t = testMap(FAM[i], "A-C " + p + " (deskriptiv)", ac[i], SPilotA.NETZE, false); t.put("schmerz", p); desk.add(t); }
        }
        Map<String, Object> ref = new LinkedHashMap<>();
        for (String p : SPilotA.SCH) { Map<String, Object> r = new LinkedHashMap<>();
            r.put("X1_zufall", om("qualifizierendeZuege", refs.zufall.get(p).zugQ, "kontakte", refs.zufall.get(p).hitQ, "trefferrate", refs.zufall.get(p).rateQ(), "schichten", refs.zufall.get(p).schichten()));
            r.put("X1_regel", om("qualifizierendeZuege", refs.regel.get(p).zugQ, "kontakte", refs.regel.get(p).hitQ, "trefferrate", refs.regel.get(p).rateQ(), "schichten", refs.regel.get(p).schichten()));
            r.put("X2_regel", refs.regelStd.get(p).x2()); if (refs.planer.containsKey(p)) r.put("X2_planer", refs.planer.get(p).x2()); ref.put(p, r); }
        ref.put("planerHinweis", refs.planerHinweis);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", STATUS + (voll ? "" : "; MINI-LAUF mit " + eps + " Trainingsepisoden: nur Rauchtest, kein Pilotergebnis"));
        out.put("definition", om("datei", DEF_REL, "sha256", DEF_SHA)); out.put("hinweis", SPilotDef.HINWEIS);
        out.put("vollstaendig", fehlt.isEmpty()); out.put("netzeAusgewertet", netze.size()); out.put("netzeOhneErgebnis", fehlt);
        out.put("zellen", zellen); out.put("referenzen", ref); out.put("tests", tests); out.put("deskriptivAgegenC", desk); return out;
    }

    static String f(double x) { return Double.isFinite(x) ? String.format(Locale.GERMANY, "%.3f", x) : "-"; }
    static String fi(double x) { return Double.isFinite(x) ? String.format(Locale.GERMANY, "%.0f", x) : "-"; }
    @SuppressWarnings("unchecked")
    static double md(Map<String, Object> zelle, String k) { return num(((Map<String, Object>) zelle.get(k)).get("median")); }

    static String ruhe(Map<String, Object> x2, String k) { return f(num(Json.obj(x2.get(k)).get("ruheanteil"))); }

    @SuppressWarnings("unchecked")
    static String text(Map<String, Object> out) {
        StringBuilder sb = new StringBuilder();
        sb.append(out.get("status")).append('\n').append(out.get("hinweis")).append('\n').append("Definitionsdatei ").append(DEF_REL).append(" SHA-256 ").append(DEF_SHA).append('\n');
        if (!Boolean.TRUE.equals(out.get("vollstaendig"))) sb.append("UNVOLLSTAENDIG: ohne Ergebnis ").append(out.get("netzeOhneErgebnis")).append('\n');
        Map<String, Object> z = (Map<String, Object>) out.get("zellen");
        sb.append("\nMedian je Zelle (10 Netze): Belegung Gesundfenster Standardwelt | X1 Anteil Fenster, qualif. Zuege, Kontakte, Ausweichindex Zufall / Regel | X2 Ruhe E<0,3 / E>=0,3\n");
        for (String b : SPilotA.zellen()) { Map<String, Object> c = (Map<String, Object>) z.get(b);
            sb.append(String.format(Locale.GERMANY, "  %s: Belegung %s | X1 %s, %s, %s, %s / %s | X2 %s / %s%n", b, f(md(c, "Belegung_anteilSchritteImGesundfensterStandardwelt")), f(md(c, "X1_anteilSchritteImFenster")), fi(md(c, "X1_qualifizierendeZuege")), fi(md(c, "X1_gefahrenkontakte")),
                f(md(c, "X1_ausweichindexZufall")), f(md(c, "X1_ausweichindexRegel")), f(md(c, "X2_ruheE<0,3")), f(md(c, "X2_ruheE>=0,3")))); }
        Map<String, Object> ref = (Map<String, Object>) out.get("referenzen");
        sb.append("\nReferenzen je P: X1 Trefferrate Zufall / Regel (Fenster); X2 Ruhe Regel / Planer (E<0,3 | E>=0,3)\n");
        for (String p : SPilotA.SCH) {
            Map<String, Object> r = (Map<String, Object>) ref.get(p), pl = (Map<String, Object>) r.get("X2_planer"), rg = (Map<String, Object>) r.get("X2_regel");
            sb.append(String.format(Locale.GERMANY, "  %s: X1 %s / %s | X2 Regel %s | %s, Planer %s | %s%n", p, f(num(Json.obj(r.get("X1_zufall")).get("trefferrate"))), f(num(Json.obj(r.get("X1_regel")).get("trefferrate"))),
                ruhe(rg, "E<0,3"), ruhe(rg, "E>=0,3"), pl == null ? "-" : ruhe(pl, "E<0,3"), pl == null ? "-" : ruhe(pl, "E>=0,3")));
        }
        sb.append("\nK1 A gegen B je P (explorativ; Mittel der gepaarten Differenz [Bootstrap-95-%-KI], n gueltige Seeds / verworfen, p roh, p Holm je P):\n");
        for (Map<String, Object> t : (List<Map<String, Object>>) out.get("tests")) { double[] ki = (double[]) t.get("ki95Bootstrap");
            sb.append(String.format(Locale.GERMANY, "  %s %s: %s [%s; %s], n %d / verworfen %d, p %s, Holm %s%n", t.get("schmerz"), t.get("familie"), f((Double) t.get("mittelDifferenz")), f(ki[0]), f(ki[1]), (Integer) t.get("n"), (Integer) t.get("verworfeneSeeds"), f((Double) t.get("pPermutation")), f((Double) t.get("pHolm")))); }
        sb.append("\nA gegen C (nur deskriptiv, abhaengige Paare; Mittel [KI], n / verworfen):\n");
        for (Map<String, Object> t : (List<Map<String, Object>>) out.get("deskriptivAgegenC")) { double[] ki = (double[]) t.get("ki95Bootstrap");
            sb.append(String.format(Locale.GERMANY, "  %s %s: %s [%s; %s], n %d / verworfen %d%n", t.get("schmerz"), t.get("familie"), f((Double) t.get("mittelDifferenz")), f(ki[0]), f(ki[1]), (Integer) t.get("n"), (Integer) t.get("verworfeneSeeds"))); }
        sb.append("\nExplorativ, keine Bestaetigungsaussage. Deutung nur als Abwaegung konkurrierender Beduerfnisse gegen Schonung, nicht als Selbsterhaltungstrieb.\n");
        return sb.toString();
    }

    /** Liest alle vorhandenen Netz-Ergebnisse und schreibt Gesamtergebnis und Text (bei fehlenden Netzen als unvollstaendig markiert). */
    static int auswerten(Path basis, Path outDir, int eps, boolean voll, Refs refs) throws IOException {
        Map<String, Map<String, Object>> netze = new LinkedHashMap<>(); List<String> fehlt = new ArrayList<>();
        for (String b : SPilotA.zellen()) for (long s = SPilotA.SEED0; s < SPilotA.SEED0 + SPilotA.NETZE; s++) {
            Path f = outDir.resolve(SPilotA.name(b, s) + ".json");
            if (Files.exists(f)) netze.put(SPilotA.name(b, s), Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)))); else fehlt.add(SPilotA.name(b, s));
        }
        Map<String, Object> out = zusammenzaehlen(netze, refs, eps, voll, fehlt);
        Path o = voll ? basis.resolve("selbst/s1/explorativ-ergebnis.json") : outDir.resolveSibling("explorativ-ergebnis-test-eps" + eps + ".json");
        Path ot = voll ? basis.resolve("selbst/s1/explorativ-zusammenfassung.txt") : outDir.resolveSibling("explorativ-zusammenfassung-test-eps" + eps + ".txt");
        Files.writeString(o, Json.schreibe(out), StandardCharsets.UTF_8); String txt = text(out); Files.writeString(ot, txt, StandardCharsets.UTF_8);
        System.out.println(txt); System.out.println("Geschrieben: " + o + " und " + ot); return 0;
    }

    // ---------------------------------------------------------------- Befehl
    public static int main(Path basis, String[] a) throws Exception {
        int eps = SPilotA.episoden(); boolean voll = eps == 60000;
        if (!definitionOk(basis)) return 1;
        System.out.println("Definition " + DEF_REL + " SHA-256 " + DEF_SHA + " (EXPLORATIV, nachtraeglich ergaenzt am 01.12.2026, keine Bestaetigungsaussage)");
        Path gewDir = SPilotA.cacheDir(basis, eps), outDir = basis.resolve(voll ? "selbst/s1/explorativ" : "selbst/s1/explorativ-test-eps" + eps); Files.createDirectories(outDir);
        int max = 2; for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) max = Integer.parseInt(a[i + 1]);
        List<Object[]> pend = new ArrayList<>(); List<String> ohneGew = new ArrayList<>();
        for (String b : SPilotA.zellen()) for (long s = SPilotA.SEED0; s < SPilotA.SEED0 + SPilotA.NETZE; s++) {
            if (Files.exists(outDir.resolve(SPilotA.name(b, s) + ".json"))) continue;
            if (!Files.exists(gewDir.resolve(SPilotA.name(b, s) + ".gew"))) { ohneGew.add(SPilotA.name(b, s)); continue; }
            pend.add(new Object[]{b, s});
        }
        if (!ohneGew.isEmpty()) System.out.println("Uebersprungen (Gewichte " + gewDir + "/<Zelle>-<Seed>.gew fehlen): " + ohneGew.size() + " Netze, z. B. " + ohneGew.get(0) + (voll ? " (Pilot noch nicht fertig?)" : ""));
        List<Object[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        Refs refs = pend.isEmpty() ? null : refs(outDir);
        if (!batch.isEmpty()) {
            ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
            try {
                List<Future<Map<String, Object>>> fs = new ArrayList<>();
                for (Object[] p : batch) fs.add(ex.submit(() -> netzCache(gewDir, outDir, (String) p[0], (Long) p[1], eps, refs)));
                for (Future<?> f : fs) f.get();
            } catch (ExecutionException e) { Throwable c = e.getCause(); System.out.println("FEHLER: " + c); return 2; } finally { ex.shutdownNow(); }
        }
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        int fertig = 0; for (String b : SPilotA.zellen()) for (long s = SPilotA.SEED0; s < SPilotA.SEED0 + SPilotA.NETZE; s++) if (Files.exists(outDir.resolve(SPilotA.name(b, s) + ".json"))) fertig++;
        if (fertig == 0) { System.out.println("Keine Netze auswertbar (keine .gew vorhanden); keine Gesamtauswertung."); return 1; }
        return auswerten(basis, outDir, eps, voll, refs != null ? refs : refs(outDir));
    }
}
