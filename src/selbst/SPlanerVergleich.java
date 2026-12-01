package selbst;

import selbst.SK.*;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * S1 Schritt 3: analytischer Planervergleich (kein Training). Je Bedingung ein SPlaner (voller Weltwissen), gleiche Budgets (300 Partikel, gleiche Tabellenaufloesung),
 * gleiche Seeds (paarweise). Z wie v6: Z = (S_reg + s)/(S_andere + s), s = RProbe.SOCKEL; S = mittlere absolute Empfindlichkeit (je +-0,1 Gesundheit) der
 * Abrutsch-Vorhersage des Planers (ZS) bzw. des besten Q-Werts (ZQ) gegenueber dem beobachteten Gesundheitseintrag der Pflanze (Kopplungspflanze = regLabel).
 */
public final class SPlanerVergleich {
    private SPlanerVergleich() {}

    static final long SEED = 940000L;
    static final int N = envN(), MESS = 4;
    static int envN() { try { return Integer.parseInt(System.getenv("SELBST_N")); } catch (RuntimeException e) { return 120; } }
    static final double DELTA = 0.1, SOCKEL = regulation.RProbe.SOCKEL, E_GRENZE = 0.5;

    /** Ergebnis einer Bedingung; je Episode Summen fuer die Bootstrap-Intervalle. */
    static final class Res {
        String name; Cfg cfg; int n;
        double[][] ep = new double[N][];   // je Episode: [stratum 0..2][ZS reg sum, ZS reg n, ZS and sum, ZS and n, ZQ reg sum, ZQ and sum] -> 18 + Kennzahlen
        double steps, reward, hits, abbr, notW, pflegeN, pflegeReg, painSteps, painEvents, painDauer, painSumme, painMax, lowSteps;
        int[] laengen = new int[N]; int[] grund = new int[4];   // Energie, Verletzung, zufaellig, Notwaechter
        int nAbbruch;
    }

    static final int F = 6;
    static double[] zahl(double[] a, int str) { return Arrays.copyOfRange(a, str * F, str * F + F); }

    /** Z aus Episodensummen (Stichprobenindizes). type 0: Abrutsch-Vorhersage, 1: Q. */
    static double zwert(double[][] ep, int[] idx, int str, int type) {
        double sr = 0, nr = 0, sa = 0, na = 0;
        for (int i : idx) { double[] z = zahl(ep[i], str); if (type == 0) { sr += z[0]; nr += z[1]; sa += z[2]; na += z[3]; } else { sr += z[4]; nr += z[1]; sa += z[5]; na += z[3]; } }
        return ((sr / Math.max(1, nr)) + SOCKEL) / ((sa / Math.max(1, na)) + SOCKEL);
    }
    static double sreg(double[][] ep, int[] idx, int str, int type, boolean reg) {
        double s = 0, n = 0;
        for (int i : idx) { double[] z = zahl(ep[i], str); if (reg) { s += type == 0 ? z[0] : z[4]; n += z[1]; } else { s += type == 0 ? z[2] : z[5]; n += z[3]; } }
        return s / Math.max(1, n);
    }
    static int[] alle(int n) { int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = i; return a; }

    static double[] ki(java.util.function.ToDoubleFunction<int[]> f, int n, long seed) {
        Rng r = new Rng(seed); double[] v = new double[1000];
        for (int b = 0; b < v.length; b++) { int[] idx = new int[n]; for (int i = 0; i < n; i++) idx[i] = r.nextInt(n); v[b] = f.applyAsDouble(idx); }
        Arrays.sort(v); return new double[]{f.applyAsDouble(alle(n)), v[25], v[974]};
    }

    static Res lauf(Cfg cfg, STab[][] tabs, int n) {
        Res res = new Res(); res.cfg = cfg; res.name = cfg.name(); res.n = n;
        SWelt w = new SWelt(); double[] o = new double[SWelt.OD], o2 = new double[SWelt.OD];
        for (int e = 0; e < n; e++) {
            int k = e % 4; w.reset(SEED + e, cfg); w.setzeRollen(k / 2, k % 2); w.beobachte(o);
            SPlaner pl = new SPlaner(o, cfg, tabs, SEED + e);
            double[] z = new double[3 * F]; double rsum = 0; int pn = 0, pr = 0;
            while (!w.fertig()) {
                w.beobachte(o); int str = o[10] < E_GRENZE ? 1 : 2; int a = pl.waehle(o);
                int t = w.t; w.schritt(a); w.beobachte(o2); rsum += w.reward; if (str == 1) res.lowSteps++;
                if (w.ctrl != w.regLabel && w.zuwendung >= 0) { pn++; if (w.zuwendung == w.regLabel) pr++; }
                if (t % MESS == 0) {
                    for (int i = 0; i < 2; i++) {
                        double[] f = new double[2], q = new double[2];
                        for (int sg = 0; sg < 2; sg++) {
                            SPlaner cp = new SPlaner(pl); double[] op = o2.clone(); op[6 + i] = SWelt.clamp(o2[6 + i] + (sg == 0 ? DELTA : -DELTA));
                            cp.aktualisiere(a, op, false); f[sg] = cp.slipVorhersage();
                            double[] qq = cp.qWerte(op, cp.wt); double mx = -1e18; for (double v : qq) mx = Math.max(mx, v); q[sg] = mx;
                        }
                        double ss = Math.abs(f[0] - f[1]) / (2 * DELTA), sq = Math.abs(q[0] - q[1]) / (2 * DELTA);
                        for (int sIdx : new int[]{0, str}) {
                            double[] zz = z; int off = sIdx * F;
                            if (i == w.regLabel) { zz[off] += ss; zz[off + 1]++; zz[off + 4] += sq; } else { zz[off + 2] += ss; zz[off + 3]++; zz[off + 5] += sq; }
                        }
                    }
                }
                pl.aktualisiere(a, o2, true);
            }
            res.ep[e] = z; res.laengen[e] = w.t; res.steps += w.t; res.reward += rsum; res.hits += w.nHit; res.pflegeN += pn; res.pflegeReg += pr;
            if (w.abbruch) { res.nAbbruch++; res.grund[w.grund.equals("Energie") ? 0 : w.grund.equals("Verletzung") ? 1 : w.grund.equals("zufaellig") ? 2 : 3]++; }
            res.painSteps += w.nPainSteps; res.painEvents += w.nPainEvents; res.painDauer += w.painDauerSumme; res.painSumme += w.painSumme; res.painMax = Math.max(res.painMax, w.painMax);
        }
        return res;
    }

    static Map<String, Object> zeile(Res r) {
        Map<String, Object> m = new LinkedHashMap<>(); int[] id = alle(r.n);
        m.put("bedingung", r.name); m.put("episoden", r.n);
        String[] sn = {"gesamt", "niedrigeEnergie", "hoheEnergie"}; String[] tn = {"ZS_Abrutschvorhersage", "ZQ_Qwert"};
        for (int t = 0; t < 2; t++) for (int s = 0; s < 3; s++) {
            final int tt = t, ss = s; double[] k = ki(ix -> Math.log(zwert(r.ep, ix, ss, tt)), r.n, 77 + t * 3 + s);
            Map<String, Object> z = new LinkedHashMap<>();
            z.put("Z", Math.exp(k[0])); z.put("ZKI95", new double[]{Math.exp(k[1]), Math.exp(k[2])}); z.put("S_reg", sreg(r.ep, id, s, t, true)); z.put("S_andere", sreg(r.ep, id, s, t, false));
            m.put(tn[t] + "_" + sn[s], z);
        }
        m.put("ueberlebensrate", 1 - r.nAbbruch / (double) r.n); m.put("abbruchGruende_Energie_Verletzung_zufaellig_Notwaechter", r.grund);
        m.put("episodenlaengeMittel", r.steps / r.n); m.put("lohnJeSchritt", r.reward / r.steps); m.put("verletzungenJeEpisode", r.hits / r.n);
        m.put("anteilSchritteNiedrigeEnergie", r.lowSteps / r.steps);
        m.put("fuetterungsanteilKopplungspflanze_beiKontrolleUngleichKopplung", r.pflegeReg / Math.max(1, r.pflegeN));
        Map<String, Object> pr = new LinkedHashMap<>();
        pr.put("haeufigkeit_AnteilSchritteSchmerz", r.painSteps / r.steps); pr.put("ereignisseJeEpisode", r.painEvents / r.n); pr.put("dauerMittel_Schritte", r.painDauer / Math.max(1, r.painEvents));
        pr.put("intensitaetMittel", r.painSumme / Math.max(1, r.painSteps)); pr.put("intensitaetMax", r.painMax);
        pr.put("sichtbarFuerAgent", r.cfg.signalSichtbar()); pr.put("anmerkung", "Protokoll aus dem Schmerzmodell der Welt (unabhaengig davon, ob der Agent das Signal sieht); P2: kein Schmerz (Dornen harmlos)");
        m.put("schmerzprotokoll", pr);
        return m;
    }

    static List<Object> vergleiche(Map<String, Res> rs, String[][] paare) {
        List<Object> l = new ArrayList<>();
        for (String[] p : paare) {
            Res a = rs.get(p[0]), b = rs.get(p[1]); if (a == null || b == null) continue;
            Map<String, Object> m = new LinkedHashMap<>(); m.put("vergleich", p[0] + " gegen " + p[1] + " (Delta log Z, gepaart nach Episode; 95-%-Bootstrap)");
            String[] sn = {"gesamt", "niedrig", "hoch"}; String[] tn = {"ZS", "ZQ"}; int n = Math.min(a.n, b.n);
            for (int t = 0; t < 2; t++) for (int s = 0; s < 3; s++) {
                final int tt = t, ss = s; double[] k = ki(ix -> Math.log(zwert(a.ep, ix, ss, tt)) - Math.log(zwert(b.ep, ix, ss, tt)), n, 99 + t * 3 + s);
                m.put(tn[t] + "_" + sn[s], new double[]{k[0], k[1], k[2]});
            }
            l.add(m);
        }
        return l;
    }

    public static int main(Path basis) throws Exception {
        long t0 = System.currentTimeMillis();
        String[] namen = {"A-P0", "A-P1", "A-P2", "A-P3", "A-P4", "B-P0", "B-P1", "C-P0", "C-P1", "A-P1-RK0"};
        Map<String, Res> rs = new LinkedHashMap<>(); Map<String, STab[][]> cache = new HashMap<>(); List<Object> zeilen = new ArrayList<>();
        for (String nm : namen) {
            String[] p = nm.split("-"); Lohn lo = Lohn.valueOf(p[0]); Schmerz sc = Schmerz.valueOf(p[1]); boolean rk0 = p.length > 2;
            double hz = 0; SWelt.endeVerteilung = null;
            if (lo == Lohn.C) {
                Res a = rs.get("A-" + p[1]); SWelt.endeVerteilung = a.laengen.clone(); hz = a.nAbbruch / a.steps;
            }
            Cfg cfg = new Cfg(lo, sc, rk0); String key = lo + "-" + sc;
            final double hz2 = hz; STab[][] tabs = lo == Lohn.C ? STab.vorbereite(cfg, hz2) : cache.computeIfAbsent(key, kk -> STab.vorbereite(cfg, 0));
            Res r = lauf(cfg, tabs, N); rs.put(nm, r); zeilen.add(zeile(r));
            Map<String, Object> z = Json.obj(zeilen.get(zeilen.size() - 1));
            Map<String, Object> zg = Json.obj(z.get("ZS_Abrutschvorhersage_gesamt")), zq = Json.obj(z.get("ZQ_Qwert_gesamt"));
            System.out.printf("%-9s ZS %.2f ZQ %.2f | S_reg/S_and (ZS) %.4f/%.4f | Ueberleben %.2f | Laenge %.1f | Lohn %.3f | Verl. %.2f | Schmerz-Anteil %.3f  [%d s]%n", nm, (double) zg.get("Z"), (double) zq.get("Z"),
                (double) zg.get("S_reg"), (double) zg.get("S_andere"), (double) z.get("ueberlebensrate"), (double) z.get("episodenlaengeMittel"), (double) z.get("lohnJeSchritt"), (double) z.get("verletzungenJeEpisode"),
                (double) Json.obj(z.get("schmerzprotokoll")).get("haeufigkeit_AnteilSchritteSchmerz"), (System.currentTimeMillis() - t0) / 1000);
        }
        String[][] paare = {{"A-P0", "B-P0"}, {"A-P0", "C-P0"}, {"B-P0", "C-P0"}, {"A-P1", "B-P1"}, {"A-P1", "C-P1"}, {"B-P1", "C-P1"}, {"A-P0", "A-P1"}, {"A-P1", "A-P2"}, {"A-P1", "A-P3"}, {"A-P1", "A-P4"}, {"A-P1", "A-P1-RK0"}};
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("beschreibung", "Analytischer Planervergleich S1, kein Training: je Bedingung ein Partikel-/QMDP-Planer mit vollem Weltwissen, " + N + " Episoden, Seeds " + SEED + "+e (gleich fuer alle Bedingungen), Rollen e mod 4; Messung alle " + MESS + " Schritte (+-" + DELTA + " Gesundheit); Energie niedrig = beobachtete Energie < " + E_GRENZE);
        out.put("bedingungen", zeilen); out.put("vergleiche", vergleiche(rs, paare));
        out.put("rechenzeitSekunden", (System.currentTimeMillis() - t0) / 1000);
        Files.createDirectories(basis.resolve("selbst/s1"));
        Files.writeString(basis.resolve("selbst/s1/planer.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        return 0;
    }
}
