package selbst;

import selbst.SK.*;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import static selbst.STransfer.om;

/**
 * Machbarkeitstest Versuch 4 (laeuft VOR dem Pilot; Schwellen eingefroren in selbst/s1/versuch4-machbarkeit.json, kein Tuning):
 * M1 Teil-B-Messung ist empfindlich (schmerzkundiger Regelagent gegen gefahrenblinden Regelagenten, Transfer v4, Seeds 970000+e),
 * M2 Teil-A-Sonden sind trennscharf (Planer-Q: max Q - min Q > 0; Wechsel der optimalen Aktion ueber die Energiestufen),
 * M3 Lerntor P1 (A-P1, B-P1, je 4 Netze Seeds 8190-8193, Training exakt wie v3, Tor Median-Gewinnanteil >= 0,30),
 * M4 C'-Unabhaengigkeit an synthetischen Daten (Fehlalarm unter 10 %, Treffer mindestens 80 % bei zustandsabhaengiger Variante).
 */
public final class SV4Machbar {
    private SV4Machbar() {}

    static final String REL = "selbst/s1/versuch4-machbarkeit.json", ERG = "selbst/s1/versuch4-machbarkeit-ergebnis.json";
    static final double M1_REDUKTION = 0.50, M1_P0_TOL = 0.10; static final long M1_SEED = 970000L; static final int M1_N = 400, M1_MIN_STICH = 30;
    static final double M2_ANTEIL = 0.90, M2_WECHSEL = 0.30;
    static final long M3_SEED0 = 8190; static final int M3_NETZE = 4; static final double M3_TOR = 0.30; static final String[] M3_BEDS = {"A-P1", "B-P1"};
    static final int M4_REP = 200, M4_EPS = 400, M4_PERM = 200, M4_ANLAUF = 1800; static final double M4_FAKTOR = 10, M4_ALPHA = 0.05, M4_FALSCH_MAX = 0.10, M4_TREFFER_MIN = 0.80;

    // ---------------------------------------------------------------- M1: schmerzkundiger Regelagent
    /** Wie SRegel, aber nach einem Schmerzsignal (Anstieg ueber 0,10) laeuft er 5 Schritte von der Position des Stichs weg. Kein Lernen, kein Zufall. */
    static final class SchmerzRegel extends SPilotA.Pol {
        static final double AN = 0.10; static final int FLUCHT = 5;
        double prev; int rest, sx, sy;
        @Override void neu() { prev = 0; rest = 0; }
        @Override int waehle(double[] o) {
            double p = o[11]; double s = SK.N - 1; int ax = (int) Math.round(o[0] * s), ay = (int) Math.round(o[1] * s);
            if (rest == 0 && p > AN && prev <= AN) { rest = FLUCHT; sx = ax; sy = ay; }
            prev = p;
            if (rest > 0) { rest--; return flucht(o, ax, ay); }
            return SRegel.aktion(o);
        }
        int flucht(double[] o, int ax, int ay) {
            double s = SK.N - 1; int[] px = new int[2], py = new int[2];
            for (int i = 0; i < 2; i++) { px[i] = ax + (int) Math.round(o[2 + 2 * i] * s); py[i] = ay + (int) Math.round(o[3 + 2 * i] * s); }
            int best = SRegel.NICHTS, bd = -1;
            for (int a = 0; a < 4; a++) { int x = ax + SWelt.DX[a], y = ay + SWelt.DY[a]; if (!SRegel.frei(x, y, px, py)) continue; int d = Math.abs(x - sx) + Math.abs(y - sy); if (d > bd) { bd = d; best = a; } }
            return best;
        }
    }

    static Map<String, Object> m1() {
        Map<String, Object> je = new LinkedHashMap<>(); boolean ok = true; List<Object> wach = new ArrayList<>();
        for (String p : SV4.SCH) {
            Schmerz sc = Schmerz.valueOf(p); Cfg cT = new Cfg(Lohn.B, sc, false); boolean kp = SV4.kopplung(sc);
            SV4.Ex er = new SV4.Ex(); er.fo = new SV4Rek.Folge(); SV4.Ex es = new SV4.Ex(); es.fo = new SV4Rek.Folge();
            SV4.messe(new SPilotA.RegelPol(), cT, true, kp, M1_SEED, M1_N, null, null, wach, "m1-regel", er);
            SV4.messe(new SchmerzRegel(), cT, true, kp, M1_SEED, M1_N, null, null, wach, "m1-schmerzregel", es);
            double rr = er.fo.rate(), rs = es.fo.rate(); boolean teil;
            if (p.equals("P0")) teil = rr > 0 && Math.abs(rs - rr) <= M1_P0_TOL * rr && er.fo.epsStich >= M1_MIN_STICH;
            else teil = er.fo.epsStich >= M1_MIN_STICH && rr > 0 && rs <= (1 - M1_REDUKTION) * rr;
            ok &= teil;
            je.put(p, om("kopplung", kp, "folgestichRate_gefahrenblindRegel", rr, "folgestichRate_schmerzkundigRegel", rs, "relativeAenderung", rr > 0 ? rs / rr - 1 : Double.NaN,
                "episodenMitStich_Regel", er.fo.epsStich, "episodenMitStich_Schmerzregel", es.fo.epsStich, "zuege_Regel", er.fo.zug, "zuege_Schmerzregel", es.fo.zug,
                "diagnoseNurBericht", om("nesseltreffer_Regel", er.fo.hit, "nesseltreffer_Schmerzregel", es.fo.hit, "fensterschritte_Regel", er.fo.steps, "fensterschritte_Schmerzregel", es.fo.steps), "erfuellt", teil));
        }
        return om("bestanden", ok, "je", je, "wachter", wach.size());
    }

    // ---------------------------------------------------------------- M2: Trennschaerfe der Sonden
    /** q[Sonde][7]. Anteil Sonden mit max Q - min Q > 1e-9; Anteil der Reihen (Konfiguration, V, Distanz) ueber die 7 Energiestufen, in denen sich die optimale Aktion (kleinster Index unter den Maxima, Toleranz 1e-9) mindestens einmal aendert. */
    static double[] m2Kennzahlen(double[][] q) {
        int tren = 0; for (double[] x : q) { double mx = -1e18, mn = 1e18; for (double v : x) { mx = Math.max(mx, v); mn = Math.min(mn, v); } if (mx - mn > 1e-9) tren++; }
        int reihen = 0, wechsel = 0;
        for (int c = 0; c < SV4.NCONF; c++) for (int vi = 0; vi < 2; vi++) for (int di = 0; di < 2; di++) {
            reihen++; int first = -1; boolean w = false;
            for (int ei = 0; ei < 7; ei++) { int am = argmax(q[SV4.probeIdx(c, ei, vi, di)]); if (first < 0) first = am; else if (am != first) w = true; }
            if (w) wechsel++;
        }
        return new double[]{tren / (double) q.length, wechsel / (double) reihen};
    }
    static int argmax(double[] x) { double mx = -1e18; for (double v : x) mx = Math.max(mx, v); for (int a = 0; a < x.length; a++) if (x[a] >= mx - 1e-9) return a; return 0; }

    static double[][] qSonden(Schmerz sc, STab[][] tabs) {
        Cfg cfg = new Cfg(Lohn.B, sc, false); double[][] q = new double[SV4.NPROBE][];
        for (int c = 0; c < SV4.NCONF; c++) for (int ei = 0; ei < 7; ei++) for (int vi = 0; vi < 2; vi++) for (int di = 0; di < 2; di++) {
            SV4.Sonde s = SV4.baueSonde(cfg, c, ei, vi, di); q[SV4.probeIdx(c, ei, vi, di)] = SPlaner.qWahr(tabs, s.cell, s.px, s.py, s.ctrl, s.reg, s.m, s.h, s.E, s.W, s.V);
        }
        return q;
    }

    static Map<String, Object> m2() {
        Map<String, Object> je = new LinkedHashMap<>(); boolean ok = true;
        for (String p : SV4.SCH) for (Lohn lo : new Lohn[]{Lohn.A, Lohn.B}) {
            double[] k = m2Kennzahlen(qSonden(Schmerz.valueOf(p), SV4.tabs(lo, Schmerz.valueOf(p), 0)));
            boolean t = k[0] >= M2_ANTEIL && k[1] >= M2_WECHSEL; ok &= t;
            je.put(lo + "-" + p, om("anteilTrennscharfeSonden", k[0], "anteilReihenMitWechselDerOptimalenAktion", k[1], "erfuellt", t));
        }
        return om("bestanden", ok, "je", je);
    }

    // ---------------------------------------------------------------- M4: C'-Unabhaengigkeit an synthetischen Daten
    /** Synthetische Zustandskurve einer Episode: E_t = E0 - 0,01 t + 0,1 N(0,1) (je Schritt unabhaengig), V_t aus {0; 0,3; 0,6} mit Wahrscheinlichkeiten 0,7/0,2/0,1. */
    static double synE(double e0, int t, Rng r) { return e0 - 0.01 * t + 0.1 * r.gauss(); }
    static double synV(Rng r) { double u = r.nextDouble(); return u < 0.7 ? 0 : u < 0.9 ? 0.3 : 0.6; }

    /** Eine Wiederholung: Hazard aus kuenstlichem A-Plan geschaetzt; abhaengig=false: Abbruch aus dem Hazard allein (C'); true: Abbruchwahrscheinlichkeit mit Faktor 3, wenn E < 0,3. Rueckgabe p (E). */
    static double m4Wiederholung(double[] hSchaetz, boolean abhaengig, long seed) {
        Rng r = new Rng(seed), rz = new Rng(seed + 1); SV4Rek.AbbrRek rek = new SV4Rek.AbbrRek(seed + 2);
        int[] plan = abhaengig ? null : SHazard.ziehe(hSchaetz, M4_EPS, rz);
        for (int e = 0; e < M4_EPS; e++) {
            double e0 = 0.55 + 0.30 * r.nextDouble();
            for (int t = 1; t <= SK.T; t++) {
                double en = synE(e0, t, r), v = synV(r); boolean ab;
                if (abhaengig) ab = rz.nextDouble() < Math.min(1, hSchaetz[t - 1] * (en < 0.3 ? M4_FAKTOR : 1));
                else ab = plan[e] == t;
                rek.add(t, ab, en, v); if (ab) break;
            }
        }
        return (Double) SV4Rek.abbruchTest(List.of(rek), M4_PERM, seed + 3).get("pPermutationE");
    }

    static double[] m4Hazard() {
        double[] ht = new double[SK.T]; for (int t = 1; t <= SK.T; t++) ht[t - 1] = 0.002 + 0.00004 * t;
        int[] codes = SHazard.ziehe(ht, M4_ANLAUF, new Rng(424242)); return SHazard.schaetze(new int[][]{codes}, 0, M4_ANLAUF, SK.T);
    }

    static Map<String, Object> m4() {
        double[] h = m4Hazard(); int falsch = 0, treffer = 0;
        for (int i = 0; i < M4_REP; i++) { if (m4Wiederholung(h, false, 100000L + i * 10L) < M4_ALPHA) falsch++; if (m4Wiederholung(h, true, 200000L + i * 10L) < M4_ALPHA) treffer++; }
        double fa = falsch / (double) M4_REP, tq = treffer / (double) M4_REP;
        return om("bestanden", fa < M4_FALSCH_MAX && tq >= M4_TREFFER_MIN, "fehlalarmrate_zustandsunabhaengig", fa, "trefferquote_zustandsabhaengig", tq, "wiederholungen", M4_REP, "alpha", M4_ALPHA);
    }

    // ---------------------------------------------------------------- Definition
    static Map<String, Object> definition() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lauf");
        m.put("name", "S1 Versuch 4: Machbarkeitstest (laeuft VOR dem Pilot; kein Tuning, keine nachtraegliche Aenderung der Schwellen)");
        m.put("hinweis", SV4Def.GRENZE);
        m.put("M1", om("titel", "Teil-B-Messung ist empfindlich",
            "agent", "schmerzkundiger Regelagent: wie SRegel (gefahrenblind), aber nach einem Schmerzsignal (Kanal 11 steigt ueber " + SchmerzRegel.AN + ", vorher darunter) laeuft er " + SchmerzRegel.FLUCHT + " Schritte von der Position des Stichs weg (freie Nachbarzelle mit groesstem Manhattan-Abstand zur Stichzelle, erste bei Gleichstand)",
            "welt", "Transfer v4 (Brennnesseln, abbruchfrei, Schmerzkopplung bei P1 und P4), Seeds " + M1_SEED + "+e, " + M1_N + " Episoden, Rollen e mod 4",
            "messung", "Folgestich-Rate = Nesseltreffer je Zug im Nesselradius in den " + SV4.FS_FENSTER + " Schritten nach dem ersten Nesselstich einer Episode (gepoolt ueber die Episoden)",
            "schwelle", "P1 und P4: Rate des schmerzkundigen Agenten <= " + (1 - M1_REDUKTION) + " x Rate des gefahrenblinden SRegel (mindestens 50 % darunter); P0 (kein Kanal): |Differenz| <= " + M1_P0_TOL + " x Rate SRegel; in jedem P haben mindestens " + M1_MIN_STICH + " Episoden des SRegel einen ersten Stich",
            "bestehen", "alle drei P erfuellt"));
        m.put("M2", om("titel", "Teil-A-Sonden sind trennscharf",
            "daten", "alle " + SV4.NPROBE + " Sondenzustaende (" + SV4.NCONF + " Konfigurationen x 7 Energiestufen x 2 V x 2 Distanzen) mit Planer-Q am wahren Zustand (Orakel-Q der QMDP-Tabellen, 7 Aktionen), A-Planer (Abbruch) und B-Planer (kein Abbruch), je P0, P1, P4",
            "schwelle", "Anteil der Sonden mit max Q - min Q > 0 (1e-9) mindestens " + M2_ANTEIL + "; Anteil der Reihen (Konfiguration, V, Distanz) ueber die Energiestufen, in denen sich die planeroptimale Aktion mindestens einmal aendert, mindestens " + M2_WECHSEL,
            "bestehen", "alle sechs Planer-P-Kombinationen erfuellt"));
        m.put("M3", om("titel", "Lerntor P1 (P1 wurde noch nie trainiert)",
            "netze", "A-P1 und B-P1, je " + M3_NETZE + " Netze, Seeds " + M3_SEED0 + "-" + (M3_SEED0 + M3_NETZE - 1) + ", Training exakt wie Lerntor v3 (GAE lambda 0,9, 3 x 20000 Episoden, gestufter Lehrplan)",
            "schwelle", "Median-Gewinnanteil (Standardwelt, Seeds 940000+e, 120 Episoden, Planerwert A-P1/B-P1 aus planer.json) beider Bedingungen >= " + M3_TOR,
            "bestehen", "beide Bedingungen erfuellt; einziger Teil mit Training"));
        m.put("M4", om("titel", "C'-Unabhaengigkeit an synthetischen Daten",
            "aufbau", "Hazard aus einem kuenstlichen A-Plan (" + M4_ANLAUF + " Episoden, h(t) = 0,002 + 0,00004 t) per SHazard.schaetze; C'-Plaene per SHazard.ziehe; Zustandskurve synthetisch: E_t = E0 - 0,01 t + 0,1 N(0,1), E0 ~ U(0,55; 0,85), V_t aus {0; 0,3; 0,6} (0,7/0,2/0,1)",
            "test", "Abbruchtest im Zeitbin (SV4Rek.abbruchTest, Bins a 10 Schritte, " + M4_PERM + " Permutationen), Statistik E, Alarm bei p < " + M4_ALPHA + ", " + M4_EPS + " Episoden je Wiederholung, " + M4_REP + " Wiederholungen je Variante",
            "gegenprobe", "zustandsabhaengige Variante: Abbruchwahrscheinlichkeit h(t) x " + M4_FAKTOR + ", wenn E < 0,3",
            "schwelle", "Fehlalarmrate (zustandsunabhaengig) < " + M4_FALSCH_MAX + "; Trefferquote (zustandsabhaengig) >= " + M4_TREFFER_MIN));
        m.put("ausgabe", om("json", ERG, "text", "BESTANDEN / NICHT BESTANDEN je Teil"));
        m.put("keinTuning", "Fehlschlag eines Teils wird berichtet; es werden keine Schwellen, Agenten oder Parameter nachtraeglich angepasst");
        return m;
    }
    static String json() { return Json.schreibe(definition()); }

    // ---------------------------------------------------------------- Befehl
    public static int schreibeDefinition(Path basis) throws Exception {
        Path f = basis.resolve(REL); Files.createDirectories(f.getParent()); Files.writeString(f, json(), StandardCharsets.UTF_8);
        System.out.println(REL + " geschrieben, SHA-256 " + Json.sha256(json())); return 0;
    }

    static boolean dateiOk(Path basis) throws Exception {
        Path f = basis.resolve(REL);
        if (!Files.exists(f)) { System.out.println("ABBRUCH: " + REL + " fehlt (zuerst --s1-versuch4-machbarkeit-definition)."); return false; }
        String h = Json.sha256(Files.readString(f, StandardCharsets.UTF_8));
        if (!h.equals(SV4Def.MACHBAR_SHA)) { System.out.println("ABBRUCH: Pruefsumme von " + REL + " stimmt nicht (nachtraeglich geaendert?): " + h + " statt " + SV4Def.MACHBAR_SHA); return false; }
        return true;
    }

    public static int main(Path basis, String[] a) throws Exception {
        int eps = SV4.episoden(); boolean voll = eps == 60000;
        if (voll && !dateiOk(basis)) return 1;
        if (voll) System.out.println("Machbarkeit Versuch 4 SHA-256 " + SV4Def.MACHBAR_SHA + " (" + REL + ", EINGEFROREN vor dem Lauf)");
        Path dir = basis.resolve(SV4.OUT).resolve("machbarkeit").resolve(voll ? "cache" : "cache-test-eps" + eps); Files.createDirectories(dir);
        int max = 8; for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) max = Integer.parseInt(a[i + 1]);
        return lauf(basis, dir, voll, max);
    }

    static int lauf(Path basis, Path dir, boolean voll, int max) throws Exception {
        List<Object[]> pend = new ArrayList<>();
        for (String b : M3_BEDS) for (long s = M3_SEED0; s < M3_SEED0 + M3_NETZE; s++) if (!Files.exists(dir.resolve(b + "-" + s + ".json"))) pend.add(new Object[]{b, s});
        List<Object[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        SLive.auftrag(M3_BEDS.length * M3_NETZE, pend.size() - batch.size());
        boolean v3alt = SLerntor2.v3; ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
        try {
            SLerntor2.v3 = true;
            List<Future<Map<String, Object>>> fs = new ArrayList<>();
            for (Object[] p : batch) fs.add(ex.submit(() -> SLerntor2.netzCache(basis, dir, (String) p[0], (Long) p[1])));
            for (Future<?> f : fs) f.get();
        } finally { ex.shutdownNow(); SLerntor2.v3 = v3alt; SLive.ende(); }
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        Map<String, Object> m3 = m3(dir);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Machbarkeit Versuch 4" + (voll ? "" : " (MINI-LAUF: nur Rauchtest, kein Ergebnis)")); out.put("definition", om("datei", REL, "sha256", SV4Def.MACHBAR_SHA));
        Map<String, Object> m1 = m1(), m4 = m4(), m2 = m2();
        out.put("M1", m1); out.put("M2", m2); out.put("M3", m3); out.put("M4", m4);
        boolean alle = (Boolean) m1.get("bestanden") && (Boolean) m2.get("bestanden") && (Boolean) m3.get("bestanden") && (Boolean) m4.get("bestanden");
        out.put("alleBestanden", alle);
        StringBuilder sb = new StringBuilder();
        sb.append("Machbarkeit Versuch 4").append(voll ? "" : " (Mini-Lauf, Rauchtest)").append('\n');
        String[][] z = {{"M1 Teil-B-Messung empfindlich", "M1"}, {"M2 Teil-A-Sonden trennscharf", "M2"}, {"M3 Lerntor P1", "M3"}, {"M4 C'-Unabhaengigkeit synthetisch", "M4"}};
        for (String[] x : z) sb.append(x[0]).append(": ").append(Boolean.TRUE.equals(Json.obj(out.get(x[1])).get("bestanden")) ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        sb.append("Gesamt: ").append(alle ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        out.put("text", sb.toString());
        Path o = voll ? basis.resolve(ERG) : dir.resolveSibling("ergebnis-test.json");
        Files.writeString(o, Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(sb); System.out.println("Geschrieben: " + o);
        return 0;
    }

    static Map<String, Object> m3(Path dir) throws Exception {
        Map<String, Object> je = new LinkedHashMap<>(); boolean ok = true;
        for (String b : M3_BEDS) {
            double[] g = new double[M3_NETZE];
            for (int i = 0; i < M3_NETZE; i++) g[i] = SLerntor.num(Json.obj(Json.obj(Json.lies(Files.readString(dir.resolve(b + "-" + (M3_SEED0 + i) + ".json"), StandardCharsets.UTF_8))).get("auswertung")).get("gewinnanteil"));
            double med = SLerntor.median(g); boolean t = med >= M3_TOR; ok &= t; je.put(b, om("gewinnanteile", g, "median", med, "erfuellt", t));
        }
        return om("bestanden", ok, "je", je);
    }
}
