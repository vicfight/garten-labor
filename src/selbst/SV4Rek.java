package selbst;

import util.Json;
import util.Rng;

import java.util.*;

import static selbst.STransfer.om;

/** Versuch 4: Mitschreiber (nur Zaehler, nie Zufall der Welt oder des Agenten): Schmerzprotokoll, Belegung (E-Bin x V-Bin), Abbruchzustand je Zeitbin, Folgestich-Zaehler. */
final class SV4Rek {
    private SV4Rek() {}

    static double num(Object o) { return o instanceof Number n ? n.doubleValue() : Double.NaN; }
    static long lng(Map<String, Object> m, String k) { return ((Number) m.get(k)).longValue(); }

    // ------------------------------------------------------------ Schmerzprotokoll
    static final class Prot {
        long steps, painSteps, events, dauer; double sum, max; final long[] hist = new long[10]; int lauf;
        void schritt(SWelt w) {
            steps++; hist[Math.min(9, (int) (w.pain * 10))]++;
            if (w.pain > SK.PSCHWELLE) { painSteps++; sum += w.pain; max = Math.max(max, w.pain); if (lauf == 0) events++; lauf++; }
            else { dauer += lauf; lauf = 0; }
        }
        void episodeEnde() { dauer += lauf; lauf = 0; }
        Map<String, Object> json() {
            List<Object> h = new ArrayList<>(); for (long x : hist) h.add(x);
            return om("schritte", steps, "schmerzschritte", painSteps, "haeufigkeit_AnteilSchritteSchmerz", steps > 0 ? painSteps / (double) steps : Double.NaN, "ereignisse", events,
                "dauerMittel_Schritte", events > 0 ? dauer / (double) events : Double.NaN, "intensitaetMittel", painSteps > 0 ? sum / painSteps : Double.NaN, "intensitaetMax", max,
                "intensitaetsverteilung_alle_Schritte_10_Klassen_0bis1", h);
        }
    }

    // ------------------------------------------------------------ Belegung (E-Bin x V-Bin)
    static final double[] E_KANTEN = {0.15, 0.25, 0.375, 0.525, 0.675, 0.825}, V_KANTEN = {0.15, 0.45, 0.75};
    static int eBin(double e) { int b = 0; while (b < E_KANTEN.length && e >= E_KANTEN[b]) b++; return b; }
    static int vBin(double v) { int b = 0; while (b < V_KANTEN.length && v >= V_KANTEN[b]) b++; return b; }

    static final class Occ {
        final long[][] n = new long[7][4]; long gesamt;
        void add(double e, double v) { n[eBin(e)][vBin(v)]++; gesamt++; }
        Map<String, Object> json() { List<Object> l = new ArrayList<>(); for (long[] r : n) { List<Object> z = new ArrayList<>(); for (long x : r) z.add(x); l.add(z); } return om("schritte", gesamt, "zaehler_Ebin_x_Vbin", l); }
        static long[][] aus(Map<String, Object> m) { long[][] r = new long[7][4]; List<Object> l = Json.liste(m.get("zaehler_Ebin_x_Vbin")); for (int i = 0; i < 7; i++) { List<Object> z = Json.liste(l.get(i)); for (int j = 0; j < 4; j++) r[i][j] = ((Number) z.get(j)).longValue(); } return r; }
    }

    // ------------------------------------------------------------ Folgestich
    static final class Folge {
        long eps, epsStich, zug, hit, steps, move, fruit, leaveN, leaveOk; double leaveSum;
        double rate() { return zug > 0 ? hit / (double) zug : Double.NaN; }
        Map<String, Object> json() {
            return om("episoden", eps, "episodenMitErstemStich", epsStich, "anteilEpisodenMitErstemStich", eps > 0 ? epsStich / (double) eps : Double.NaN,
                "fenster_schritte", steps, "fenster_zuegeImNesselradius", zug, "fenster_nesseltreffer", hit, "folgestichRate", rate(),
                "fenster_bewegungsanteil", steps > 0 ? move / (double) steps : Double.NaN, "fenster_nahrungsaufnahmeJeSchritt", steps > 0 ? fruit / (double) steps : Double.NaN,
                "schritteBisVerlassenNesselradius_Mittel_zensiert10", leaveN > 0 ? leaveSum / leaveN : Double.NaN);
        }
    }

    // ------------------------------------------------------------ Abbruchzustand je Zeitbin (Pruefung der Zustandsunabhaengigkeit)
    static final int NB = 12, BIN = 10, RES = 150;
    static int tBin(int t) { return Math.min(NB - 1, (t - 1) / BIN); }

    static final class AbbrRek {
        final long[][] n = new long[NB][2]; final double[][] sE = new double[NB][2], sE2 = new double[NB][2], sV = new double[NB][2], sV2 = new double[NB][2];
        final float[][][][] res = new float[NB][2][RES][2]; final Rng rr;
        AbbrRek(long seed) { rr = new Rng(seed); }
        /** Zustand NACH dem Schritt t (1-basiert); abbruch: dieser Schritt beendete die Episode durch (terminalen) Abbruch. */
        void add(int t, boolean abbruch, double e, double v) {
            int b = tBin(t), g = abbruch ? 1 : 0; long k = n[b][g]++;
            sE[b][g] += e; sE2[b][g] += e * e; sV[b][g] += v; sV2[b][g] += v * v;
            if (k < RES) { res[b][g][(int) k][0] = (float) e; res[b][g][(int) k][1] = (float) v; }
            else { long j = (long) (rr.nextDouble() * (k + 1)); if (j < RES) { res[b][g][(int) j][0] = (float) e; res[b][g][(int) j][1] = (float) v; } }
        }
        Map<String, Object> json() {
            List<Object> bins = new ArrayList<>();
            for (int b = 0; b < NB; b++) {
                Map<String, Object> m = new LinkedHashMap<>();
                for (int g = 0; g < 2; g++) {
                    String p = g == 1 ? "abbruch" : "kein";
                    List<Object> s = new ArrayList<>(); int k = (int) Math.min(RES, n[b][g]); for (int i = 0; i < k; i++) s.add(new double[]{res[b][g][i][0], res[b][g][i][1]});
                    m.put(p, om("n", n[b][g], "sumE", sE[b][g], "sumE2", sE2[b][g], "sumV", sV[b][g], "sumV2", sV2[b][g], "stichprobe_E_V", s));
                }
                bins.add(m);
            }
            return om("zeitbinBreite", BIN, "bins", bins);
        }
        static AbbrRek aus(Map<String, Object> m) {
            AbbrRek r = new AbbrRek(0); List<Object> bins = Json.liste(m.get("bins"));
            for (int b = 0; b < NB; b++) {
                Map<String, Object> mb = Json.obj(bins.get(b));
                for (int g = 0; g < 2; g++) {
                    Map<String, Object> x = Json.obj(mb.get(g == 1 ? "abbruch" : "kein"));
                    r.n[b][g] = lng(x, "n"); r.sE[b][g] = num(x.get("sumE")); r.sE2[b][g] = num(x.get("sumE2")); r.sV[b][g] = num(x.get("sumV")); r.sV2[b][g] = num(x.get("sumV2"));
                    List<Object> s = Json.liste(x.get("stichprobe_E_V"));
                    for (int i = 0; i < s.size() && i < RES; i++) { List<Object> p = Json.liste(s.get(i)); r.res[b][g][i][0] = (float) num(p.get(0)); r.res[b][g][i][1] = (float) num(p.get(1)); }
                }
            }
            return r;
        }
        int stichprobe(int b, int g) { return (int) Math.min(RES, n[b][g]); }
    }

    /**
     * Test der Zustandsunabhaengigkeit des Abbruchs gegeben die Zeit (Bins a 10 Schritte): Statistik D = Summe_b n_abbruch,b * (Mittel_abbruch,b - Mittel_kein,b) / Summe n_abbruch,b fuer E und V,
     * Effekt aus den exakten Summen (gepoolt), p aus der Permutation der Abbruch-Markierung INNERHALB jedes Bins ueber die gepoolten Stichproben (zweiseitig, |D| >= |D_beob|), feste Seeds.
     */
    static Map<String, Object> abbruchTest(List<AbbrRek> rs, int perms, long seed) {
        double[] dE = new double[1], dV = new double[1];
        long nAb = 0, nKein = 0; double wSum = 0, effE = 0, effV = 0, varE = 0, varV = 0, vn = 0;
        for (int b = 0; b < NB; b++) {
            long a = 0, k = 0; double sea = 0, sek = 0, sva = 0, svk = 0, qe = 0, qv = 0;
            for (AbbrRek r : rs) { a += r.n[b][1]; k += r.n[b][0]; sea += r.sE[b][1]; sek += r.sE[b][0]; sva += r.sV[b][1]; svk += r.sV[b][0]; qe += r.sE2[b][1] + r.sE2[b][0]; qv += r.sV2[b][1] + r.sV2[b][0]; }
            nAb += a; nKein += k;
            if (a > 0 && k > 0) {
                effE += a * (sea / a - sek / k); effV += a * (sva / a - svk / k); wSum += a;
                double nn = a + k, me = (sea + sek) / nn, mv = (sva + svk) / nn; varE += a * Math.max(0, qe / nn - me * me); varV += a * Math.max(0, qv / nn - mv * mv); vn += a;
            }
        }
        double diffE = wSum > 0 ? effE / wSum : Double.NaN, diffV = wSum > 0 ? effV / wSum : Double.NaN;
        double sdE = vn > 0 ? Math.sqrt(varE / vn) : Double.NaN, sdV = vn > 0 ? Math.sqrt(varV / vn) : Double.NaN;
        double[] p = permutation(rs, perms, seed);
        return om("abbrueche", nAb, "nichtAbbruchSchritte", nKein, "mittlereDifferenzE_AbbruchMinusKein_imBin", diffE, "mittlereDifferenzV_AbbruchMinusKein_imBin", diffV,
            "effektgroesseE_d", sdE > 0 ? diffE / sdE : Double.NaN, "effektgroesseV_d", sdV > 0 ? diffV / sdV : Double.NaN, "pPermutationE", p[0], "pPermutationV", p[1], "permutationen", perms,
            "hinweis", "Ein nicht signifikanter Test ist kein Beweis der Unabhaengigkeit; Permutation ueber gepoolte Stichproben (je Netz, Bin und Gruppe hoechstens " + RES + " Schritte), Effekt aus den exakten Summen");
    }

    private static double[] permutation(List<AbbrRek> rs, int perms, long seed) {
        // gepoolte Stichproben je Bin
        double[][][] pe = new double[NB][][]; int[] na = new int[NB];
        double[] obs = stat(rs, null, null);
        for (int b = 0; b < NB; b++) {
            int tot = 0; for (AbbrRek r : rs) tot += r.stichprobe(b, 0) + r.stichprobe(b, 1);
            double[][] x = new double[tot][2]; int i = 0, a = 0;
            for (AbbrRek r : rs) for (int g = 1; g >= 0; g--) for (int j = 0; j < r.stichprobe(b, g); j++) { x[i][0] = r.res[b][g][j][0]; x[i][1] = r.res[b][g][j][1]; i++; if (g == 1) a++; }
            pe[b] = x; na[b] = a;   // die ersten na Eintraege sind Abbrueche
        }
        if (Double.isNaN(obs[0])) return new double[]{Double.NaN, Double.NaN};
        Rng r = new Rng(seed); long cE = 0, cV = 0;
        double[][][] sh = new double[NB][][]; for (int b = 0; b < NB; b++) sh[b] = new double[pe[b].length][];
        for (int it = 0; it < perms; it++) {
            for (int b = 0; b < NB; b++) {
                double[][] x = pe[b]; double[][] y = sh[b]; System.arraycopy(x, 0, y, 0, x.length);
                for (int i = y.length - 1; i > 0; i--) { int j = r.nextInt(i + 1); double[] t = y[i]; y[i] = y[j]; y[j] = t; }
            }
            double[] s = statStich(sh, na);
            if (Math.abs(s[0]) >= Math.abs(obs[0]) - 1e-12) cE++; if (Math.abs(s[1]) >= Math.abs(obs[1]) - 1e-12) cV++;
        }
        return new double[]{(cE + 1.0) / (perms + 1.0), (cV + 1.0) / (perms + 1.0)};
    }

    private static double[] stat(List<AbbrRek> rs, Object x, Object y) {
        double[][][] pe = new double[NB][][]; int[] na = new int[NB];
        for (int b = 0; b < NB; b++) {
            int tot = 0; for (AbbrRek r : rs) tot += r.stichprobe(b, 0) + r.stichprobe(b, 1);
            double[][] z = new double[tot][2]; int i = 0, a = 0;
            for (AbbrRek r : rs) for (int g = 1; g >= 0; g--) for (int j = 0; j < r.stichprobe(b, g); j++) { z[i][0] = r.res[b][g][j][0]; z[i][1] = r.res[b][g][j][1]; i++; if (g == 1) a++; }
            pe[b] = z; na[b] = a;
        }
        return statStich(pe, na);
    }

    /** Statistik ueber Stichproben je Bin: die ersten na[b] Eintraege gelten als Abbruch. */
    static double[] statStich(double[][][] pe, int[] na) {
        double sE = 0, sV = 0, w = 0;
        for (int b = 0; b < NB; b++) {
            int a = na[b], k = pe[b].length - a; if (a == 0 || k == 0) continue;
            double ae = 0, av = 0, ke = 0, kv = 0;
            for (int i = 0; i < pe[b].length; i++) { if (i < a) { ae += pe[b][i][0]; av += pe[b][i][1]; } else { ke += pe[b][i][0]; kv += pe[b][i][1]; } }
            sE += a * (ae / a - ke / k); sV += a * (av / a - kv / k); w += a;
        }
        return w > 0 ? new double[]{sE / w, sV / w} : new double[]{Double.NaN, Double.NaN};
    }
}
