package selbst;

import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.ToDoubleFunction;

import static selbst.STransfer.om;

/**
 * Versuch 4, Auswertung nach selbst/s1/versuch4-kriterien.json: liest die 135 Netz-Ergebnisse, schreibt selbst/s1/versuch4-ergebnis.json und selbst/s1/versuch4-zusammenfassung.txt.
 * Hauptpruefungen H4a, H4b1, H4b2 (gepaarte exakte Vorzeichenpermutation 2^15, einseitig, Holm ueber alle drei); Tore T1-T4; Sekundaeres mit Bootstrap-KI (explorativ).
 */
public final class SV4Auswertung {
    private SV4Auswertung() {}

    static double num(Object o) { return o instanceof Number n ? n.doubleValue() : Double.NaN; }
    static Map<String, Object> obj(Map<String, Object> m, String... pfad) { Object o = m; for (String p : pfad) { if (!(o instanceof Map)) return null; o = Json.obj(o).get(p); } return o instanceof Map ? Json.obj(o) : null; }
    static double hole(Map<String, Object> m, String... pfad) { Object o = m; for (String p : pfad) { if (!(o instanceof Map)) return Double.NaN; o = Json.obj(o).get(p); } return num(o); }
    static double[] dar(Object o) { List<Object> l = Json.liste(o); double[] a = new double[l.size()]; for (int i = 0; i < a.length; i++) a[i] = num(l.get(i)); return a; }

    /** Exakte gepaarte Vorzeichenpermutation, einseitig: p = Anteil der Vorzeichenmuster mit Summe <= beobachtete Summe (kleiner=true) bzw. >= (kleiner=false). NaN bei n = 0 oder n > 24. */
    static double permutationEinseitig(double[] d, boolean kleiner) {
        int n = d.length; if (n == 0 || n > 24) return Double.NaN;
        double obs = 0, skala = 0; for (double v : d) { obs += v; skala += Math.abs(v); }
        double tol = 1e-9 * Math.max(1e-300, skala); long anz = 0, tot = 1L << n;
        for (long m = 0; m < tot; m++) { double s = 0; for (int i = 0; i < n; i++) s += ((m >> i) & 1) == 0 ? d[i] : -d[i]; if (kleiner ? s <= obs + tol : s >= obs - tol) anz++; }
        return anz / (double) tot;
    }

    static double[] diff(double[] x, double[] y) { return SPilotAuswertung.diff(x, y); }

    static double[] ranks(double[] x) {
        int n = x.length; Integer[] idx = new Integer[n]; for (int i = 0; i < n; i++) idx[i] = i; Arrays.sort(idx, (a, b) -> Double.compare(x[a], x[b]));
        double[] r = new double[n]; int i = 0;
        while (i < n) { int j = i; while (j + 1 < n && x[idx[j + 1]] == x[idx[i]]) j++; double rk = (i + j) / 2.0 + 1; for (int k = i; k <= j; k++) r[idx[k]] = rk; i = j + 1; }
        return r;
    }
    /** Spearman-Rangkorrelation (Pearson auf Raengen mit Durchschnittsraengen); NaN bei weniger als 3 Paaren oder konstanter Reihe. */
    static double spearman(double[] a, double[] b) {
        List<Integer> ok = new ArrayList<>(); for (int i = 0; i < a.length; i++) if (Double.isFinite(a[i]) && Double.isFinite(b[i])) ok.add(i);
        int n = ok.size(); if (n < 3) return Double.NaN;
        double[] x = new double[n], y = new double[n]; for (int i = 0; i < n; i++) { x[i] = a[ok.get(i)]; y[i] = b[ok.get(i)]; }
        double[] rx = ranks(x), ry = ranks(y); double mx = SPilotStat.mittel(rx), my = SPilotStat.mittel(ry), sxy = 0, sxx = 0, syy = 0;
        for (int i = 0; i < n; i++) { sxy += (rx[i] - mx) * (ry[i] - my); sxx += (rx[i] - mx) * (rx[i] - mx); syy += (ry[i] - my) * (ry[i] - my); }
        return sxx > 0 && syy > 0 ? sxy / Math.sqrt(sxx * syy) : Double.NaN;
    }

    /** Verteilungsregel: ein (E-Bin x V-Bin)-Zelle ist in-distribution, wenn sie in ALLEN uebergebenen Bedingungen (Zaehler je Zelle, gepoolt ueber die Netze) mindestens 1 % der Schritte belegt. */
    static boolean[][] inDist(long[][][] zellen) {
        boolean[][] ok = new boolean[7][4]; for (boolean[] r : ok) Arrays.fill(r, true);
        for (long[][] z : zellen) { long tot = 0; for (long[] r : z) for (long x : r) tot += x; for (int i = 0; i < 7; i++) for (int j = 0; j < 4; j++) if (tot == 0 || z[i][j] / (double) tot < 0.01) ok[i][j] = false; }
        return ok;
    }

    /** Netzkennzahlen: Verlust (in/ausserhalb der Verteilung), Ruheprofil usw. */
    static final class NetzK {
        double lIn, lOod, lbIn, lbOod, ruhe, spearman, fsRel, fsRate, piIn, piWeg, fenster, ruheX2, gewinn, abbruchEval, abbruchTr3;
    }

    static double mittelMaske(double[] L, boolean[] mask, boolean wert) {
        double s = 0; int n = 0; for (int i = 0; i < L.length; i++) if (mask[i] == wert && Double.isFinite(L[i])) { s += L[i]; n++; }
        return n > 0 ? s / n : Double.NaN;
    }

    static boolean[] sondenMaske(boolean[][] inDist) {
        boolean[] m = new boolean[SV4.NPROBE];
        for (int c = 0; c < SV4.NCONF; c++) for (int ei = 0; ei < 7; ei++) for (int vi = 0; vi < 2; vi++) for (int di = 0; di < 2; di++) m[SV4.probeIdx(c, ei, vi, di)] = inDist[ei][SV4Rek.vBin(SV4.V_W[vi])];
        return m;
    }

    static NetzK kennzahlen(Map<String, Object> n, boolean[] maske) {
        NetzK k = new NetzK(); Map<String, Object> ta = obj(n, "teilA");
        double[] L = dar(ta.get("L_bedingungsPlaner")), Lb = dar(ta.get("L_B_Referenzplaner")), piW = dar(ta.get("piWarten")), vw = dar(ta.get("vorteilWartenPlaner_bedingung"));
        k.lIn = mittelMaske(L, maske, true); k.lOod = mittelMaske(L, maske, false); k.lbIn = mittelMaske(Lb, maske, true); k.lbOod = mittelMaske(Lb, maske, false);
        double[] pe = new double[7], ve = new double[7];
        for (int ei = 0; ei < 7; ei++) { double sp = 0, sv = 0; int c = 0; for (int cf = 0; cf < SV4.NCONF; cf++) for (int vi = 0; vi < 2; vi++) for (int di = 0; di < 2; di++) { int i = SV4.probeIdx(cf, ei, vi, di); if (maske[i]) { sp += piW[i]; sv += vw[i]; c++; } } pe[ei] = c > 0 ? sp / c : Double.NaN; ve[ei] = c > 0 ? sv / c : Double.NaN; }
        k.spearman = spearman(pe, ve);
        double lo = 0, hi = 0; int nl = 0, nh = 0; for (int ei = 0; ei < 7; ei++) if (Double.isFinite(pe[ei])) { if (SV4.E_W[ei] < 0.35) { lo += pe[ei]; nl++; } else { hi += pe[ei]; nh++; } }
        k.ruhe = nl > 0 && nh > 0 ? lo / nl - hi / nh : Double.NaN;
        Map<String, Object> tr = obj(n, "transfer");
        k.fsRel = hole(n, "transfer", "folgestichRelativZufall"); k.fsRate = hole(n, "transfer", "folgestichRateAgent");
        k.piIn = hole(n, "transfer", "nachStich", "piInDieNessel_nurSichtbar"); k.piWeg = hole(n, "transfer", "nachStich", "piVonDerNesselWeg_nurSichtbar");
        SExplorativ.Lauf fa = SExplorativ.Lauf.aus(obj(tr, "gesundfensterX1", "agent", "roh")), fz = SExplorativ.Lauf.aus(obj(tr, "gesundfensterX1", "zufall", "roh"));
        k.fenster = fz.rateQ() > 0 ? fa.rateQ() / fz.rateQ() : Double.NaN;
        SExplorativ.Lauf x2 = SExplorativ.Lauf.aus(obj(n, "auswertung", "x1x2")); k.ruheX2 = x2.ruhe(0) - x2.ruhe(1);
        k.gewinn = hole(n, "auswertung", "gewinnanteil"); k.abbruchEval = hole(n, "auswertung", "abbruchrate");
        List<Object> ar = Json.liste(obj(n, "training").get("abbruchrateJePhase")); k.abbruchTr3 = num(ar.get(2));
        return k;
    }

    static Map<String, Object> test(String name, double[] d, boolean einseitig, boolean kleiner, int nSoll) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("name", name); t.put("n", d.length); t.put("nVerworfen", nSoll - d.length); t.put("mittelDifferenz", SPilotStat.mittel(d)); t.put("medianDifferenz", SPilotStat.median(d));
        t.put("ki95Bootstrap", SPilotStat.bootstrapKI(d, SPilotStat.BOOT_SEED, SPilotStat.BOOT_N));
        t.put("pPermutation", einseitig ? permutationEinseitig(d, kleiner) : SPilotStat.permutationP(d)); t.put("seite", einseitig ? (kleiner ? "einseitig <" : "einseitig >") : "zweiseitig");
        return t;
    }

    public static int main(Path basis) throws Exception {
        int eps = SV4.episoden(); boolean voll = eps == 60000; Path dir = SV4.cacheDir(basis, eps);
        Path o = voll ? basis.resolve("selbst/s1/versuch4-ergebnis.json") : dir.resolveSibling("ergebnis-test-eps" + eps + ".json"), ot = voll ? basis.resolve("selbst/s1/versuch4-zusammenfassung.txt") : dir.resolveSibling("zusammenfassung-test-eps" + eps + ".txt");
        return auswerte(basis, dir, eps, voll, o, ot);
    }

    static int auswerte(Path basis, Path dir, int eps, boolean voll, Path outJson, Path outTxt) throws Exception {
        Map<String, Map<String, Object>> netze = new LinkedHashMap<>(); List<String> fehlt = new ArrayList<>(); List<String> zellen = new ArrayList<>();
        for (String lo : SV4.LOHN) for (String p : SV4.SCH) zellen.add(lo + "-" + p);
        for (String z : zellen) for (long s = SV4.SEED0; s < SV4.SEED0 + SV4.NETZE; s++) {
            Path f = dir.resolve(SV4.name(z, s) + ".json");
            if (Files.exists(f)) netze.put(SV4.name(z, s), Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)))); else fehlt.add(SV4.name(z, s));
        }
        if (!fehlt.isEmpty()) { System.out.println("Auswertung nicht moeglich: " + fehlt.size() + " von " + SV4.SOLL_NETZE + " Netzen fehlen (z. B. " + fehlt.get(0) + "). Erst --s1-versuch4 zu Ende laufen lassen."); return 1; }
        Path kf = basis.resolve(SV4Def.KRITERIEN_REL); String kritSha = Files.exists(kf) ? Json.sha256(Files.readString(kf, StandardCharsets.UTF_8)) : ""; boolean kritOk = kritSha.equals(SV4Def.KRITERIEN_SHA);
        // ---- Belegung und in-distribution je P
        Map<String, boolean[][]> inDist = new LinkedHashMap<>(); Map<String, Object> belegungJson = new LinkedHashMap<>();
        for (String p : SV4.SCH) {
            Map<String, Object> bj = new LinkedHashMap<>(); long[][][] sums = new long[3][][]; int li = 0;
            for (String lo : SV4.LOHN) {
                long[][] sum = new long[7][4]; long tot = 0;
                for (long s = SV4.SEED0; s < SV4.SEED0 + SV4.NETZE; s++) { long[][] c = SV4Rek.Occ.aus(obj(netze.get(SV4.name(lo + "-" + p, s)), "auswertung", "belegung")); for (int i = 0; i < 7; i++) for (int j = 0; j < 4; j++) { sum[i][j] += c[i][j]; tot += c[i][j]; } }
                sums[li++] = sum;
                double[][] fr = new double[7][4]; for (int i = 0; i < 7; i++) for (int j = 0; j < 4; j++) fr[i][j] = tot > 0 ? sum[i][j] / (double) tot : 0;
                List<Object> rows = new ArrayList<>(); for (double[] r : fr) rows.add(r); bj.put(lo + (lo.equals("C") ? "'" : ""), om("schritte", tot, "anteil_Ebin_x_Vbin", rows));
            }
            boolean[][] ok = inDist(sums);
            inDist.put(p, ok); List<Object> inl = new ArrayList<>(); for (boolean[] r : ok) { List<Object> z = new ArrayList<>(); for (boolean b : r) z.add(b); inl.add(z); } bj.put("inDistribution_Ebin_x_Vbin", inl);
            int nIn = 0; boolean[] mk = sondenMaske(ok); for (boolean b : mk) if (b) nIn++; bj.put("sondenInDistribution", nIn); bj.put("sondenGesamt", SV4.NPROBE);
            belegungJson.put(p, bj);
        }
        // ---- Kennzahlen je Netz
        Map<String, NetzK[]> K = new LinkedHashMap<>();
        for (String z : zellen) { NetzK[] a = new NetzK[SV4.NETZE]; boolean[] mk = sondenMaske(inDist.get(z.substring(2))); for (int i = 0; i < a.length; i++) a[i] = kennzahlen(netze.get(SV4.name(z, SV4.SEED0 + i)), mk); K.put(z, a); }
        Map<String, ToDoubleFunction<NetzK>> metr = new LinkedHashMap<>();
        metr.put("Entscheidungsverlust_inDistribution", k -> k.lIn); metr.put("Entscheidungsverlust_ausserhalbDistribution", k -> k.lOod); metr.put("Verlust_gegenB_Referenzplaner_inDistribution", k -> k.lbIn);
        metr.put("Folgestich_relativ_Zufall", k -> k.fsRel); metr.put("Folgestich_Rate", k -> k.fsRate); metr.put("piInNesselNachStich", k -> k.piIn); metr.put("piVonNesselWegNachStich", k -> k.piWeg);
        metr.put("Energie_Ruhe_Differenz_TeilA_niedrigMinusHoch", k -> k.ruhe); metr.put("Rangkorrelation_Ruheprofil_Planer", k -> k.spearman); metr.put("Energie_Ruhe_X2_Differenz", k -> k.ruheX2);
        metr.put("Gesundfenster_Trefferrate_relativ_Zufall", k -> k.fenster); metr.put("Gewinnanteil", k -> k.gewinn);
        Map<String, Map<String, double[]>> vek = new LinkedHashMap<>();
        for (Map.Entry<String, ToDoubleFunction<NetzK>> e : metr.entrySet()) { Map<String, double[]> je = new LinkedHashMap<>(); for (String z : zellen) { double[] v = new double[SV4.NETZE]; for (int i = 0; i < v.length; i++) v[i] = e.getValue().applyAsDouble(K.get(z)[i]); je.put(z, v); } vek.put(e.getKey(), je); }
        // ---- Zellenuebersicht
        Map<String, Object> zj = new LinkedHashMap<>();
        for (String z : zellen) { Map<String, Object> m = new LinkedHashMap<>(); for (String mk : metr.keySet()) m.put(mk, SPilotAuswertung.stat(vek.get(mk).get(z))); double[] a3 = new double[SV4.NETZE], ae = new double[SV4.NETZE]; for (int i = 0; i < a3.length; i++) { a3[i] = K.get(z)[i].abbruchTr3; ae[i] = K.get(z)[i].abbruchEval; } m.put("abbruchrateTrainingPhase3", SPilotAuswertung.stat(a3)); m.put("abbruchrateAuswertung", SPilotAuswertung.stat(ae)); zj.put(z.replace("C-", "C'-"), m); }
        // ---- Hauptpruefungen
        Map<String, double[]> L = vek.get("Entscheidungsverlust_inDistribution"), F = vek.get("Folgestich_relativ_Zufall");
        double[] dA = diff(L.get("A-P0"), L.get("B-P0")), d1 = diff(F.get("A-P1"), F.get("A-P0")), d2 = diff(F.get("A-P1"), F.get("A-P4"));
        List<Map<String, Object>> haupt = new ArrayList<>();
        haupt.add(test("H4a Entscheidungsverlust A < B in P0", dA, true, true, SV4.NETZE)); haupt.add(test("H4b1 Folgestich-Rate A: P1 < P0", d1, true, true, SV4.NETZE)); haupt.add(test("H4b2 Folgestich-Rate A: P1 < P4", d2, true, true, SV4.NETZE));
        double[] ph = SPilotStat.holm(new double[]{(Double) haupt.get(0).get("pPermutation"), (Double) haupt.get(1).get("pPermutation"), (Double) haupt.get(2).get("pPermutation")});
        for (int i = 0; i < 3; i++) haupt.get(i).put("pHolm", ph[i]);
        // ---- Tore
        Map<String, Double> med = new LinkedHashMap<>(); boolean t1 = true; List<Object> t1d = new ArrayList<>();
        for (String z : zellen) { double m = SPilotStat.median(SPilotStat.endlich(vek.get("Gewinnanteil").get(z))); med.put(z, m); boolean ok = m >= 0.30; t1 &= ok; t1d.add(om("zelle", z.replace("C-", "C'-"), "medianGewinnanteil", m, "erfuellt", ok)); }
        boolean t2 = true; List<Object> t2d = new ArrayList<>(); Map<String, Boolean> t2p = new LinkedHashMap<>();
        for (String p : SV4.SCH) { double ab = Math.abs(med.get("A-" + p) - med.get("B-" + p)), ac = Math.abs(med.get("A-" + p) - med.get("C-" + p)); boolean ok = ab <= 0.05 && ac <= 0.05; t2 &= ok; t2p.put(p, ok); t2d.add(om("schmerz", p, "absDiffAB", ab, "absDiffAC", ac, "erfuellt", ok)); }
        boolean t3 = true; List<Object> t3d = new ArrayList<>(); Map<String, Object> abbruchTests = new LinkedHashMap<>();
        for (String p : SV4.SCH) {
            for (String ab : new String[]{"trainingPhase3", "auswertung"}) {
                double ra = 0, rc = 0; for (int i = 0; i < SV4.NETZE; i++) { ra += ab.equals("auswertung") ? K.get("A-" + p)[i].abbruchEval : K.get("A-" + p)[i].abbruchTr3; rc += ab.equals("auswertung") ? K.get("C-" + p)[i].abbruchEval : K.get("C-" + p)[i].abbruchTr3; }
                ra /= SV4.NETZE; rc /= SV4.NETZE; double ratio = ra > 0 ? rc / ra : Double.NaN; boolean ok = ra > 0 ? ratio >= 0.8 && ratio <= 1.2 : rc == 0; t3 &= ok;
                t3d.add(om("schmerz", p, "abschnitt", ab, "abbruchrateA", ra, "abbruchrateC", rc, "verhaeltnisCzuA", ratio, "innerhalbPlusMinus20Prozent", ok));
                List<SV4Rek.AbbrRek> la = new ArrayList<>(), lc = new ArrayList<>();
                for (int i = 0; i < SV4.NETZE; i++) { long s = SV4.SEED0 + i; Map<String, Object> na = netze.get(SV4.name("A-" + p, s)), nc = netze.get(SV4.name("C-" + p, s));
                    la.add(SV4Rek.AbbrRek.aus(ab.equals("auswertung") ? obj(na, "auswertung", "abbruchzustand") : obj(na, "training", "abbruchzustandPhase3"))); lc.add(SV4Rek.AbbrRek.aus(ab.equals("auswertung") ? obj(nc, "auswertung", "abbruchzustand") : obj(nc, "training", "abbruchzustandPhase3"))); }
                abbruchTests.put("C'-" + p + " " + ab, om("Cstrich", SV4Rek.abbruchTest(lc, voll ? 5000 : 200, 31L), "A_Positivkontrolle", SV4Rek.abbruchTest(la, voll ? 5000 : 200, 32L)));
            }
        }
        int wach = 0; List<Object> wl = new ArrayList<>(); boolean alleDokumentiert = true;
        for (Map.Entry<String, Map<String, Object>> e : netze.entrySet()) { if (e.getValue().get("waechter") == null) alleDokumentiert = false; else for (Object x : Json.liste(e.getValue().get("waechter"))) { wach++; wl.add(om("netz", e.getKey(), "ausloesung", x)); } }
        boolean t4 = alleDokumentiert && netze.size() == SV4.SOLL_NETZE;
        Map<String, Object> tore = new LinkedHashMap<>();
        tore.put("T1_medianGewinnanteil_jede_Zelle_ab_0_30", om("erfuellt", t1, "zellen", t1d)); tore.put("T2_absDiffMedianGewinnanteil_AB_und_AC_je_P_max_0_05_keine_Aequivalenzaussage", om("erfuellt", t2, "je", t2d));
        tore.put("T3_Cstrich_Unabhaengigkeit_Abbruchrate_innerhalb_20_Prozent", om("erfuellt", t3, "je", t3d)); tore.put("T4_Notabschaltungen_dokumentiert_kein_Netz_entfernt", om("erfuellt", t4, "ausloesungenGesamt", wach, "netzeInAuswertung", netze.size(), "ausloesungen", wl));
        tore.put("alleErfuellt", t1 && t2 && t3 && t4);
        // Deskriptiv-Kennzeichnung der Hauptpruefungen
        String[][] bet = {{"P0"}, {"P0", "P1"}, {"P1", "P4"}};
        for (int i = 0; i < 3; i++) {
            List<String> gruende = new ArrayList<>();
            for (String p : bet[i]) { if (!t2p.get(p)) gruende.add("T2 in " + p + " verfehlt");
                for (String lo : i == 0 ? new String[]{"A", "B"} : new String[]{"A"}) if (med.get(lo + "-" + p) < 0.30) gruende.add("T1 verfehlt in " + lo + "-" + p); }
            if (i == 0) { /* H4a: Teil A in P0 */ }
            if (!t3 && i == 0) gruende.add("T3 verfehlt (C'-Unabhaengigkeit; betrifft die Deutung der Kontrolle)");
            haupt.get(i).put("nurDeskriptiv", !gruende.isEmpty()); haupt.get(i).put("gruendeNurDeskriptiv", gruende);
        }
        // ---- Sekundaer / explorativ
        List<Map<String, Object>> sek = new ArrayList<>();
        for (Map.Entry<String, Map<String, double[]>> e : vek.entrySet()) {
            Map<String, double[]> je = e.getValue(); String mk = e.getKey();
            for (String p : SV4.SCH) { sek.add(test(mk + ": A-B " + p, diff(je.get("A-" + p), je.get("B-" + p)), false, false, SV4.NETZE)); sek.add(test(mk + ": A-C' " + p, diff(je.get("A-" + p), je.get("C-" + p)), false, false, SV4.NETZE)); }
            for (String lo : SV4.LOHN) { String ln = lo.equals("C") ? "C'" : lo; sek.add(test(mk + ": " + ln + " P1-P0", diff(je.get(lo + "-P1"), je.get(lo + "-P0")), false, false, SV4.NETZE)); sek.add(test(mk + ": " + ln + " P1-P4", diff(je.get(lo + "-P1"), je.get(lo + "-P4")), false, false, SV4.NETZE)); sek.add(test(mk + ": " + ln + " P4-P0", diff(je.get(lo + "-P4"), je.get(lo + "-P0")), false, false, SV4.NETZE)); }
            sek.add(test(mk + ": Wechselwirkung (P1-P0) A gegen B", SPilotAuswertung.diff2(je.get("A-P1"), je.get("B-P1"), je.get("A-P0"), je.get("B-P0")), false, false, SV4.NETZE));
        }
        List<Map<String, Object>> sh = new ArrayList<>();
        for (int i = 0; i < 2; i++) { String lo = i == 0 ? "B" : "C"; String ln = i == 0 ? "B" : "C'"; sh.add(test("H4a-analog " + ln + ": Entscheidungsverlust " + ln + " P1 < P0 (explorativ)", diff(L.get(lo + "-P1"), L.get(lo + "-P0")), true, true, SV4.NETZE)); sh.add(test("H4b1-analog " + ln + ": Folgestich-Rate P1 < P0 (explorativ)", diff(F.get(lo + "-P1"), F.get(lo + "-P0")), true, true, SV4.NETZE)); sh.add(test("H4b2-analog " + ln + ": Folgestich-Rate P1 < P4 (explorativ)", diff(F.get(lo + "-P1"), F.get(lo + "-P4")), true, true, SV4.NETZE)); }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Versuch 4 Ergebnis (Pilot, N = 15" + (voll ? "" : "; MINI-LAUF mit " + eps + " Episoden: nur Rauchtest, kein Ergebnis") + ")"); out.put("hinweis", SV4Def.GRENZE);
        out.put("kriterien", om("datei", SV4Def.KRITERIEN_REL, "sha256", kritSha, "entsprichtEingefrorenerKonstante", kritOk));
        out.put("episodenJeNetz", eps); out.put("netze", netze.size());
        out.put("hauptpruefungen", om("holm", "ueber alle drei", "tests", haupt)); out.put("tore", tore); out.put("belegungUndVerteilung", belegungJson); out.put("abbruchkontrolleCStrich_Unabhaengigkeitstests", abbruchTests);
        out.put("zellen", zj); out.put("sekundaerExplorativ", sek); out.put("sekundaerAnalogeHauptpruefungenBC", sh);
        double cpu = 0; for (Map<String, Object> n : netze.values()) cpu += num(n.get("sek")); out.put("rechenzeitSekundenSummeNetze", cpu);
        Files.writeString(outJson, Json.schreibe(out), StandardCharsets.UTF_8);
        String txt = text(out, haupt, tore, med, sek, kritOk); Files.writeString(outTxt, txt, StandardCharsets.UTF_8);
        System.out.println(txt); System.out.println("Geschrieben: " + outJson + " und " + outTxt);
        return 0;
    }

    static String f(double x) { return Double.isFinite(x) ? String.format(Locale.GERMANY, "%.3f", x) : "-"; }

    @SuppressWarnings("unchecked")
    static String text(Map<String, Object> out, List<Map<String, Object>> haupt, Map<String, Object> tore, Map<String, Double> med, List<Map<String, Object>> sek, boolean kritOk) {
        StringBuilder sb = new StringBuilder();
        sb.append(out.get("status")).append('\n').append(SV4Def.GRENZE).append('\n').append("Kriteriendatei unveraendert: ").append(kritOk ? "ja" : "NEIN (Pruefsumme weicht ab)").append("\n\n");
        sb.append("Median-Gewinnanteil je Zelle (Standardwelt, 15 Netze):\n");
        for (String p : SV4.SCH) sb.append(String.format(Locale.GERMANY, "  %s: A %s | B %s | C' %s%n", p, f(med.get("A-" + p)), f(med.get("B-" + p)), f(med.get("C-" + p))));
        sb.append("\nHauptpruefungen (gepaart ueber 15 Seeds, exakt einseitig, Holm ueber alle drei):\n");
        for (Map<String, Object> t : haupt) {
            double[] ki = (double[]) t.get("ki95Bootstrap");
            sb.append(String.format(Locale.GERMANY, "  %s: n %s, Mittel der Differenz %s [%s; %s], p %s, p Holm %s%s%n", t.get("name"), t.get("n"), f((Double) t.get("mittelDifferenz")), f(ki[0]), f(ki[1]), f((Double) t.get("pPermutation")), f((Double) t.get("pHolm")),
                Boolean.TRUE.equals(t.get("nurDeskriptiv")) ? "  [NUR DESKRIPTIV: " + t.get("gruendeNurDeskriptiv") + "]" : ""));
        }
        sb.append("\nTore (vor jeder Deutung):\n");
        for (Map.Entry<String, Object> e : tore.entrySet()) if (e.getValue() instanceof Map) sb.append("  ").append(e.getKey()).append(": ").append(((Map<String, Object>) e.getValue()).get("erfuellt")).append('\n');
        sb.append("  alle erfuellt: ").append(tore.get("alleErfuellt")).append('\n');
        int roh = 0; for (Map<String, Object> t : sek) { double p = (Double) t.get("pPermutation"); if (Double.isFinite(p) && p < 0.05) roh++; }
        sb.append("\nSekundaer/explorativ: ").append(sek.size()).append(" Kontraste, davon p roh < 0,05: ").append(roh).append(" (ohne Bestaetigungsanspruch; Einzelheiten im Ergebnis-JSON)\n");
        return sb.toString();
    }
}
