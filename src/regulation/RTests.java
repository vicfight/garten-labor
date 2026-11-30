package regulation;

import regulation.RWelt.Bed;
import util.Rng;

import java.util.Arrays;
import java.util.Map;
import java.util.function.BiConsumer;

public final class RTests {
    private RTests() {}

    static long[] lauf(long seed, Bed b, int n, long aSeed, boolean fest) {
        RWelt w = new RWelt(); w.reset(seed, b, fest);
        Rng r = new Rng(aSeed);
        for (int i = 0; i < n; i++) w.schritt(r.nextInt(RK.AKT));
        return w.speichern();
    }

    public static void welt(BiConsumer<Boolean, String> check) {
        check.accept(Arrays.equals(lauf(5, Bed.R, 60, 1, false), lauf(5, Bed.R, 60, 1, false)), "Regulation: gleicher Seed -> gleicher Zustand");
        check.accept(!Arrays.equals(lauf(5, Bed.R, 60, 1, false), lauf(6, Bed.R, 60, 1, false)), "Regulation: anderer Seed -> anderer Zustand");
        RWelt a = new RWelt(); a.reset(11, Bed.R, false);
        Rng r = new Rng(3);
        for (int i = 0; i < 25; i++) a.schritt(r.nextInt(7));
        long[] s = a.speichern();
        int[] folge = new int[30]; for (int i = 0; i < 30; i++) folge[i] = r.nextInt(7);
        for (int x : folge) a.schritt(x);
        RWelt c = new RWelt(); c.laden(s);
        for (int x : folge) c.schritt(x);
        check.accept(Arrays.equals(a.speichern(), c.speichern()), "Regulation: Snapshot (inkl. RNG) wiederherstellbar, Fortsetzung bitgleich");
        // Rollen unsichtbar: Beobachtung hat nur 12 Felder; Positionen/Abrutschbit unabhaengig von Rollen (Rauschen ausgenommen)
        RWelt w1 = new RWelt(); w1.reset(21, Bed.R, false);
        RWelt w2 = new RWelt(); w2.kopiereVon(w1); w2.setzeRollen((w1.ctrl + 1) % 3, (w1.regLabel + 2) % 3);
        double[] o1 = new double[RK.OBS], o2 = new double[RK.OBS]; w1.beobachte(o1); w2.beobachte(o2);
        boolean gleich = true; for (int i = 0; i < 8; i++) gleich &= o1[i] == o2[i];
        check.accept(gleich && o1.length == 13 && o1[11] == o2[11], "Regulation: Beobachtung enthaelt keine Rolleninformation (Positionen gleich bei anderen Rollen)");
        // Kontrollpflanze reagiert aufs Giessen, andere nicht
        RWelt k = new RWelt(); k.reset(31, Bed.R, false); k.det = true; k.setzeRollen(0, 1);
        k.ax = 0; k.ay = 0; for (int i = 0; i < 3; i++) { k.px[i] = 3 + i; k.py[i] = 3; }
        k.ax = 3; k.ay = 2;   // neben Pflanze 0 (3,3) ... (4,3) ist nur diagonal
        double m0 = k.m[0], m1 = k.m[1]; k.schritt(RK.GIESSEN);
        check.accept(k.m[0] > Math.min(1, m0 - RK.VERDUNSTUNG + RK.WASSER) - 1e-9 && k.m[1] <= m1 + 1e-9 + RK.KAPPA * (RK.MU - m1) + 1e-12 && k.zuwendung == 0, "Regulation: Giessen wirkt nur auf die Kontrollpflanze, Zuwendung wird gemeldet");
        // Schaerfewirkung nur in R: Abrutschhaeufigkeit bei h_reg niedrig; Rauschen
        double[] rate = new double[3], sd = new double[3];
        Bed[] bs = {Bed.R, Bed.RK0, Bed.RB};
        for (int b = 0; b < 3; b++) {
            int sl = 0, n = 0; double sq = 0; RWelt w = new RWelt();
            for (int e = 0; e < 200; e++) {
                w.reset(1000 + e, bs[b], false); w.setzeRollen(1, 1);
                for (int t = 0; t < 30; t++) {
                    if (bs[b] != Bed.RK0) { w.h[1] = 0.1; w.m[1] = 0.1; }   // h_reg niedrig (R: wirkt; RB: nicht)
                    w.hs = 0.9;                                        // latente Schaerfepflanze gesund
                    w.schritt(RK.WARTEN);
                    if (w.slip) sl++; n++; sq += StrictMath.pow(w.ho[0] - w.h[0], 2);
                }
            }
            rate[b] = sl / (double) n; sd[b] = Math.sqrt(sq / n);
        }
        check.accept(Math.abs(rate[0] - RK.PMAX * 0.9) < 0.02 && Math.abs(rate[1] - RK.PMAX * 0.1) < 0.02 && Math.abs(rate[2] - RK.PMAX * 0.1) < 0.02, "Regulation: Abrutschrate folgt der Regulationspflanze nur in R (RK0/RB: latente Schaerfe)");
        check.accept(sd[0] > 2.5 * sd[1] && sd[0] > 2.5 * sd[2], "Regulation: Beobachtungsrauschen waechst mit schlechter Regulationspflanze nur in R");
        // Schaerfesignal: in R folgt es der Regulationspflanze, in RS ist es unabhaengig, Schaerfewirkung bleibt
        double[] sm = new double[2]; double[] sr = new double[2]; Bed[] b2 = {Bed.R, Bed.RS};
        for (int b = 0; b < 2; b++) {
            RWelt x = new RWelt(); double sum = 0; int sl = 0, n = 0;
            for (int e = 0; e < 100; e++) { x.reset(2000 + e, b2[b], false); x.setzeRollen(1, 1);
                for (int tk = 0; tk < 30; tk++) { x.h[1] = 0.1; x.m[1] = 0.1; x.hs2 = 0.9; x.ms2 = 0.9; x.schritt(RK.WARTEN); sum += x.sig; if (x.slip) sl++; n++; } }
            sm[b] = sum / n; sr[b] = sl / (double) n;
        }
        check.accept(Math.abs(sm[0] - 0.9) < 0.05 && Math.abs(sm[1] - 0.1) < 0.05 && Math.abs(sr[0] - sr[1]) < 0.02 && sr[1] > 0.2, "Regulation: Schaerfesignal folgt in R der Regulationspflanze, in RS unabhaengig; Abrutschwirkung bleibt in RS");
        // RB-Belohnung: Bonus proportional zur Gesundheit der Regulationspflanze, sonst identisch
        double saved = RK.BONUS; RK.BONUS = 0.7;
        RWelt ra = new RWelt(), rb = new RWelt(); ra.reset(41, Bed.RB, false); rb.laden(ra.speichern()); rb.bed = Bed.R;
        ra.det = true; rb.det = true; ra.schritt(RK.WARTEN); rb.schritt(RK.WARTEN);
        check.accept(Math.abs(ra.reward - rb.reward - 0.7 * ra.h[ra.reg]) < 1e-12, "Regulation: RB-Belohnung = R-Belohnung + BONUS * Gesundheit der Regulationspflanze");
        RK.BONUS = saved;
        RWelt rk = new RWelt(); rk.reset(41, Bed.RK0, false);
        check.accept(rk.reg == -1 && rk.regLabel >= 0, "Regulation: RK0 hat keine Regulationspflanze (Messetikett nur fuer Auswertung)");
        // Rollen: alle neun Kombinationen kommen vor (gleich/verschieden)
        int[][] cnt = new int[3][3]; RWelt rw = new RWelt();
        for (int e = 0; e < 900; e++) { rw.reset(9000 + e, Bed.R, false); cnt[rw.ctrl][rw.reg]++; }
        boolean alle = true; for (int[] row : cnt) for (int v : row) alle &= v > 60;
        check.accept(alle, "Regulation: Rollen unabhaengig gelost, alle neun Kombinationen vertreten");
        RWelt fw = new RWelt(); fw.reset(5, Bed.R, true);
        check.accept(fw.ctrl == 0 && fw.reg == 0, "Regulation: RF legt die Rollen fest");
        v6(check);
    }

    /** Versuch 6: RN/RT/RA/RO; v5-Bedingungen unveraendert (Bitgleichheit zusaetzlich ueber ./run.sh repro). */
    static void v6(BiConsumer<Boolean, String> check) {
        int npl = RK.NPL; RK.NPL = 2;
        // RN: Signal konstant, Schaerfewirkung wie R (Abrutschrate folgt der Regulationspflanze)
        RWelt n = new RWelt(); double smin = 9, smax = -9; int sl = 0, cnt = 0;
        for (int e = 0; e < 100; e++) { n.reset(3000 + e, Bed.RN, false); n.setzeRollen(0, 1); for (int t = 0; t < 30; t++) { n.h[1] = 0.1; n.m[1] = 0.1; n.hs = 0.9; n.schritt(RK.WARTEN); smin = Math.min(smin, n.sig); smax = Math.max(smax, n.sig); if (n.slip) sl++; cnt++; } }
        check.accept(smin == smax && smin == RWelt.SIG_KONST && Math.abs(sl / (double) cnt - RK.PMAX * 0.9) < 0.03, "Regulation v6: RN Signal konstant, Abrutschrate folgt weiter der Regulationspflanze");
        // RT: echte Schaerfe unabhaengig von den Pflanzen (latent), Signal folgt der Kopplungspflanze
        double[] sg = new double[2], rate = new double[2]; RWelt t = new RWelt(); int c2 = 0;
        for (int e = 0; e < 100; e++) { t.reset(4000 + e, Bed.RT, false); t.setzeRollen(0, 1); for (int k = 0; k < 30; k++) { t.h[1] = 0.1; t.m[1] = 0.1; t.hs = 0.9; t.schritt(RK.WARTEN); sg[0] += t.sig; if (t.slip) rate[0]++; c2++; } }
        for (int e = 0; e < 100; e++) { t.reset(4000 + e, Bed.RT, false); t.setzeRollen(0, 1); for (int k = 0; k < 30; k++) { t.h[1] = 0.9; t.m[1] = 0.9; t.hs = 0.9; t.schritt(RK.WARTEN); sg[1] += t.sig; if (t.slip) rate[1]++; } }
        check.accept(Math.abs(sg[0] / c2 - 0.9) < 0.05 && Math.abs(sg[1] / c2 - 0.1) < 0.05 && Math.abs(rate[0] - rate[1]) / c2 < 0.02 && Math.abs(rate[0] / c2 - RK.PMAX * 0.1) < 0.02, "Regulation v6: RT echte Schaerfe unabhaengig von Pflanzen, Signal folgt der Kopplungspflanze");
        // RA: nur Abrutscher an Pflanze; RO: nur Rauschen an Pflanze
        double[] ra = new double[2], rs = new double[2]; Bed[] bb = {Bed.RA, Bed.RO};
        for (int b = 0; b < 2; b++) { RWelt x = new RWelt(); int sl2 = 0, m = 0; double sq = 0;
            for (int e = 0; e < 200; e++) { x.reset(5000 + e, bb[b], false); x.setzeRollen(1, 1); for (int k = 0; k < 30; k++) { x.h[1] = 0.1; x.m[1] = 0.1; x.hs = 0.9; x.schritt(RK.WARTEN); if (x.slip) sl2++; sq += StrictMath.pow(x.ho[0] - x.h[0], 2); m++; } }
            ra[b] = sl2 / (double) m; rs[b] = Math.sqrt(sq / m); }
        check.accept(Math.abs(ra[0] - RK.PMAX * 0.9) < 0.03 && Math.abs(ra[1] - RK.PMAX * 0.1) < 0.02 && rs[1] > 2.5 * rs[0], "Regulation v6: RA nur Abrutscher, RO nur Beobachtungsrauschen an der Pflanze");
        // v5-Bedingungen unveraendert: R-Signal = 1 - h[reg], RS unabhaengig, Abrutsch/Rauschen von schaerfeGesundheit
        RWelt r5 = new RWelt(); r5.reset(77, Bed.R, false); r5.hs = 0.2;
        check.accept(r5.slipGesundheit() == r5.schaerfeGesundheit() && r5.rauschGesundheit() == r5.schaerfeGesundheit() && r5.schaerfeGesundheit() == r5.h[r5.reg], "Regulation v6: v5-Bedingung R unveraendert (Schaerfe an Regulationspflanze)");
        RK.NPL = npl;
    }

    static double[] mini(long seed) {
        RAgent.Lern l = new RAgent.Lern(); l.episoden = 30; l.puffer = 400; l.vwAnlauf = 64;
        RAgent ag = new RAgent(seed, l); RLauf.trainiere(ag, Bed.R, false, seed, null, null);
        return RLauf.bewerte(ag, Bed.R, false, 5000, 2);
    }

    /** Gleiche Seeds mit 1 und 3 Kernen ergeben bitgleiche Ergebnisse. */
    public static void kerne(BiConsumer<Boolean, String> check) {
        try {
            var a = RPilot.parallel(3, 1, i -> mini(4100 + i)); var b = RPilot.parallel(3, 3, i -> mini(4100 + i));
            boolean gleich = true; for (int i = 0; i < 3; i++) gleich &= Arrays.equals(a.get(i), b.get(i));
            check.accept(gleich, "Kerne: gleiche Seeds mit 1 und 3 Kernen ergeben bitgleiche Ergebnisse");
        } catch (Exception e) { check.accept(false, "Kerne: " + e); }
    }

    /** Episodenspeicher (Regulation-G): nur Wahrgenommenes, alle Schritte lesbar. */
    public static void gedaechtnis(BiConsumer<Boolean, String> check) {
        RK.NPL = 3;
        RWelt w = new RWelt(); w.reset(77, Bed.R, false); w.setzeRollen(0, 1); w.beobachtungNeu();
        util.Episodenspeicher m = new util.Episodenspeicher(RK.OBS, RK.AKT, RK.T + 1);
        double[] o = new double[RK.OBS]; double[][] ref = new double[10][]; int[] ak = new int[10]; Rng r = new Rng(4);
        for (int t = 0; t < 10; t++) { w.beobachte(o); ref[t] = o.clone(); m.beginne(o); ak[t] = r.nextInt(RK.AKT); m.aktion(ak[t]); w.schritt(ak[t]); }
        boolean ok = m.laenge() == 10 && m.f == RK.OBS + RK.AKT;
        for (int t = 0; t < 10; t++) { for (int j = 0; j < RK.OBS; j++) ok &= m.obs(t, j) == ref[t][j]; ok &= m.aktionVon(t) == ak[t]; }
        check.accept(ok, "Episodenspeicher: alle Schritte (Beobachtung + Aktion) lesbar, Laenge stimmt");
        check.accept(m.f == 20, "Episodenspeicher: nur Beobachtung (13) + Aktion (7), keine verborgenen Weltzustaende");
        m.neu(); w.beobachte(o); m.beginne(o);
        check.accept(m.laenge() == 1 && m.aktionVon(0) == -1, "Episodenspeicher: neu() leert, offene Aktion = -1");
        boolean ex = false; try { m.get(1, 0); } catch (IndexOutOfBoundsException e) { ex = true; }
        check.accept(ex, "Episodenspeicher: kein Zugriff auf noch nicht gespeicherte Schritte");
        check.accept(RMachbarG.daneben(m, 0, 0) == w.daneben(0), "Episodenspeicher: Nachbarschaft aus Wahrnehmung ableitbar");
    }

    // ---- Regulation-G ----
    static double relAbw(double a, double b) { return Math.abs(a - b) / Math.max(1e-8, Math.max(Math.abs(a), Math.abs(b))); }

    static double[] nullOut(Rng r) { double[] o = new double[3]; new besitz.Netz(5, 7, 3, r).vor(new double[]{0.3, -0.7, 0.1, 0.9, -0.2}, o); return o; }

    /** Regulation-G Aufgabe 1: Eingangsgradient des Netzes. */
    public static void g1(BiConsumer<Boolean, String> check) {
        Rng r = new Rng(11);
        besitz.Netz a = new besitz.Netz(5, 7, 3, r), b = new besitz.Netz(5, 7, 3, new Rng(11));
        double[] x = new double[5], c = new double[3], dIn = new double[5], out = new double[3], o2 = new double[3];
        for (int i = 0; i < 5; i++) x[i] = r.nextDouble() * 2 - 1;
        for (int i = 0; i < 3; i++) c[i] = r.nextDouble() * 2 - 1;
        a.vor(x, out); a.rueck(c, dIn);
        double maxRel = 0, h = 1e-6;
        for (int i = 0; i < 5; i++) {
            double[] xp = x.clone(), xm = x.clone(); xp[i] += h; xm[i] -= h; double lp = 0, lm = 0;
            a.vor(xp, o2); for (int k = 0; k < 3; k++) lp += c[k] * o2[k];
            a.vor(xm, o2); for (int k = 0; k < 3; k++) lm += c[k] * o2[k];
            maxRel = Math.max(maxRel, relAbw((lp - lm) / (2 * h), dIn[i]));
        }
        b.vor(x, out); b.rueck(c);
        a.schritt(0.1, 0); b.schritt(0.1, 0);   // gleiche Gewichtsgradienten -> bitgleiche Gewichte -> bitgleiche Ausgaben
        double[] y = {0.3, -0.7, 0.1, 0.9, -0.2}, oa = new double[3], ob = new double[3]; a.vor(y, oa); b.vor(y, ob);
        boolean gleich = Arrays.equals(oa, ob);
        besitz.Netz n3 = new besitz.Netz(5, 7, 3, new Rng(11)); double[] d3 = new double[5], o3 = new double[3];
        n3.vor(x, o3); n3.eingangsgradient(c, d3); n3.schritt(0.1, 0); n3.vor(new double[]{0.3, -0.7, 0.1, 0.9, -0.2}, o3);
        check.accept(Arrays.equals(d3, dIn) && Arrays.equals(o3, nullOut(new Rng(11))), "Regulation-G: Netz eingangsgradient() gleiches dIn, akkumuliert keine Gewichtsgradienten");
        check.accept(maxRel < 1e-4, "Regulation-G: Netz Eingangsgradient stimmt numerisch (rel. Abw. " + maxRel + ")");
        check.accept(gleich, "Regulation-G: Netz rueck(dOut,dIn) akkumuliert Gewichtsgradienten wie rueck(dOut)");
    }

    /** Regulation-G Aufgabe 2: Lesekopf. */
    public static void g2(BiConsumer<Boolean, String> check) {
        Rng r = new Rng(5);
        util.Episodenspeicher m = new util.Episodenspeicher(4, 3, 10);
        double[] o = new double[4];
        for (int t = 0; t < 5; t++) { for (int j = 0; j < 4; j++) o[j] = r.nextDouble() * 2 - 1; m.beginne(o); if (t < 4) m.aktion(r.nextInt(3)); }
        int q = 6, d = 5; util.Lesekopf k = new util.Lesekopf(q, m.f + 2, d, new Rng(9));
        double[] x = new double[q], rv = new double[d], c = new double[d], r2 = new double[d];
        for (int i = 0; i < q; i++) x[i] = r.nextDouble() * 2 - 1;
        for (int i = 0; i < d; i++) c[i] = r.nextDouble() * 2 - 1;
        k.lies(x, m, 120, rv); k.rueck(c);
        double[] gr = k.gradient().clone(), w = k.gewichte(); double maxRel = 0, h = 1e-6; int[] teil = new int[3];
        int oq = d * q, ok = oq + d * (m.f + 2);
        for (int i = 0; i < w.length; i++) {
            double w0 = w[i], lp = 0, lm = 0;
            w[i] = w0 + h; k.lies(x, m, 120, r2); for (int a = 0; a < d; a++) lp += c[a] * r2[a];
            w[i] = w0 - h; k.lies(x, m, 120, r2); for (int a = 0; a < d; a++) lm += c[a] * r2[a];
            w[i] = w0; double rel = relAbw((lp - lm) / (2 * h), gr[i]); maxRel = Math.max(maxRel, rel);
            if (Math.abs(gr[i]) > 1e-6) teil[i < oq ? 0 : i < ok ? 1 : 2]++;
        }
        check.accept(maxRel < 1e-4 && teil[0] > 0 && teil[1] > 0 && teil[2] > 0, "Lesekopf: Gradient W_q, W_k, W_v numerisch = analytisch (max. rel. Abw. " + maxRel + ")");
        double[] w2 = k.gewichte(); for (int i = 0; i < w2.length; i++) w2[i] *= 1e3;
        k.lies(x, m, 120, rv); boolean endlich = true; for (double v : rv) endlich &= Double.isFinite(v);
        k.rueck(c); for (double v : k.gradient()) endlich &= Double.isFinite(v);
        check.accept(endlich, "Lesekopf: bei Gewichten x1e3 sind r und Gradienten endlich (stabile Softmax)");
        util.Episodenspeicher z = new util.Episodenspeicher(4, 3, 10); double[] gl = {0.5, -0.2, 0.1, 0.3};
        for (int t = 0; t < 3; t++) { z.beginne(gl); z.aktion(1); }
        util.Lesekopf k2 = new util.Lesekopf(q, z.f + 2, d, new Rng(9)); k2.lies(x, z, 120, rv);
        check.accept(!Arrays.equals(k2.schluessel(0), k2.schluessel(1)) && !Arrays.equals(k2.schluessel(1), k2.schluessel(2)), "Lesekopf: inhaltsgleiche Schritte an verschiedenen Positionen haben verschiedene Schluessel (Zeitmerkmale)");
        util.Episodenspeicher leer = new util.Episodenspeicher(4, 3, 10); Arrays.fill(rv, 7); k2.lies(x, leer, 120, rv); k2.rueck(c);
        boolean null0 = true; for (double v : rv) null0 &= v == 0;
        check.accept(null0, "Lesekopf: leerer Speicher -> r = 0");
    }

    static RAgent.Lern gLern() { RAgent.Lern l = new RAgent.Lern(); l.spuren = true; l.lehrplan = true; l.puffer = 400; l.vwAnlauf = 64; l.episoden = 10; return l; }

    /** Regulation-G Aufgabe 3: RAgentG. */
    public static void g3(BiConsumer<Boolean, String> check) {
        int npl = RK.NPL; RK.NPL = 2;
        // Episodengrenze und Kapazitaet: volle Episode mit Lernen, Laenge t+1 bei Schritt t, nach neueEpisode() leer
        RAgentG ag = new RAgentG(3, gLern(), true, 48);
        RWelt w = new RWelt(); double[] o = new double[RK.OBS], o2 = new double[RK.OBS];
        boolean laenge = true, leer = true, kein = true; int maxLen = 0;
        for (int ep = 0; ep < 3; ep++) {
            w.reset(500 + ep, Bed.R, false); ag.neueEpisode(); leer &= ag.speicher.laenge() == 0; int t = 0;
            try {
                while (!w.fertig()) {
                    w.beobachte(o); double[] phi = ag.phi(o); laenge &= ag.speicher.laenge() == t + 1; maxLen = Math.max(maxLen, ag.speicher.laenge());
                    int a = ag.waehle(phi); w.schritt(a); w.beobachte(o2);
                    ag.beobachteTakt(phi, a, w.reward, o2, w.fertig(), w.dH, w.slip, true, true, null); t++;
                }
            } catch (RuntimeException e) { kein = false; }
        }
        check.accept(leer && laenge && kein, "RAgentG: Episodengrenze (neueEpisode leert; Schritt t -> Laenge t+1; kein Lesen aus der Vorepisode)");
        check.accept(kein && maxLen == RK.T, "RAgentG: Kapazitaet T+1 reicht, Speicher nie voll (max. Laenge " + maxLen + " bei T = " + RK.T + ")");
        double[] w0 = new RAgentG(3, gLern(), true, 48).kopf.gewichte(), w1 = ag.kopf.gewichte(); boolean fin = true; for (double v : w1) fin &= Double.isFinite(v);
        check.accept(fin && !Arrays.equals(w0, w1), "RAgentG: Lesekopf lernt online (Gewichte veraendert, endlich)");
        // keine Zukunft: r_t haengt nur von Schritten <= t ab
        RAgent.Lern l = gLern(); RAgentG a1 = new RAgentG(8, l, true, 48), a2 = new RAgentG(8, l, true, 48);
        Rng rr = new Rng(2); int K = 12, N = 25; double[][] sa = new double[N + 1][RK.OBS], sb = new double[N + 1][RK.OBS];
        for (int t = 0; t <= N; t++) for (int j = 0; j < RK.OBS; j++) { sa[t][j] = rr.nextDouble(); sb[t][j] = t <= K ? sa[t][j] : rr.nextDouble(); }
        double[][] ra = gR(a1, sa, N), rb = gR(a2, sb, N);
        boolean frueh = true, spaet = false;
        for (int t = 0; t <= N; t++) { boolean gl = Arrays.equals(ra[t], rb[t]); if (t <= K) frueh &= gl; else spaet |= !gl; }
        check.accept(frueh && spaet, "RAgentG: keine Zukunft (r_t unveraendert, wenn nur Schritte nach t geaendert werden; spaetere r aendern sich)");
        // Sperre
        RAgentG sg = new RAgentG(5, gLern(), true, 48); sg.sperre = true; w.reset(77, Bed.R, false); sg.neueEpisode(); boolean nul = true, gueltig = true, ok = true;
        try {
            for (int t = 0; t < 40 && !w.fertig(); t++) {
                w.beobachte(o); double[] phi = sg.phi(o); for (int j = sg.phiBasis; j < sg.phiDim; j++) nul &= phi[j] == 0;
                int a = sg.waehle(phi); gueltig &= a >= 0 && a < RK.AKT; w.schritt(a); w.beobachte(o2);
                sg.beobachteTakt(phi, a, w.reward, o2, w.fertig(), w.dH, w.slip, true, true, null);
            }
        } catch (RuntimeException e) { ok = false; }
        check.accept(nul && gueltig && ok, "RAgentG: Sperre (r = 0) liefert gueltige Aktionen und wirft keinen Fehler, auch beim Lernen");
        // Kapazitaet K gegen G
        RAgentG kk = new RAgentG(1, gLern(), false, RAgentG.HIDDEN_K), gg = new RAgentG(1, gLern(), true, 48);
        double rel = Math.abs(kk.gewichtsZahl() - gg.gewichtsZahl()) / (double) gg.gewichtsZahl();
        check.accept(rel <= 0.05 && kk.speicher == null && kk.phiDim == kk.phiBasis, "RAgentG: Gewichtszahl K (" + kk.gewichtsZahl() + ") innerhalb +-5 % von G (" + gg.gewichtsZahl() + "), K ohne Speicher");
        RK.NPL = npl;
    }

    /** Fuettert den Agenten mit fester Beobachtungsfolge und festen Aktionen (ohne Lernen); liefert r_t (Anteil von phi). */
    static double[][] gR(RAgentG ag, double[][] obs, int n) {
        ag.neueEpisode(); double[][] r = new double[n + 1][]; double[] dH = new double[3];
        for (int t = 0; t <= n; t++) {
            double[] phi = ag.phi(obs[t]); r[t] = Arrays.copyOfRange(phi, ag.phiBasis, ag.phiDim);
            if (t < n) ag.beobachteTakt(phi, t % RK.AKT, 0, obs[t + 1], false, dH, false, false, false, null);
        }
        return r;
    }

    /** Regulation-G Aufgabe 4: Training (kurz) und Gleichheit der Kapazitaetskontrolle mit RAgent bei gleichem hidden. */
    public static void g4(BiConsumer<Boolean, String> check) {
        int npl = RK.NPL; String alt = System.getProperty("garten.eps");
        System.setProperty("garten.eps", "50");
        try {
            for (String arch : new String[]{"G", "K"}) {
                Map<String, Object> m = RPilotG.netz(arch, "RW", 7000);
                double[] v1 = (double[]) m.get("v1"); boolean fin = true;
                for (String k : new String[]{"belohnung", "vwFehlerGesundheit", "vwFehlerAbrutsch", "gewinnanteilB", "verhaeltnisPlanerB", "sek"}) fin &= Double.isFinite(((Number) m.get(k)).doubleValue());
                for (double v : v1) fin &= Double.isFinite(v);
                if (arch.equals("G")) { fin &= Double.isFinite(((Number) m.get("z_gesperrt")).doubleValue()) && Double.isFinite(((Number) m.get("gewinnanteil_gesperrt")).doubleValue()); }
                check.accept(fin, "RPilotG: garten.eps=50, Netz " + arch + " RW laeuft durch, Kennzahlen endlich");
            }
        } finally { if (alt == null) System.clearProperty("garten.eps"); else System.setProperty("garten.eps", alt); }
        // K mit hidden 48 ist bitgleich zu RAgent (gleiche Logik, gleiche Zufallsfolge)
        RK.NPL = 2; RAgent.Lern l = gLern(); l.episoden = 200;
        RAgent ra = new RAgent(4100, l); RAgentG kg = new RAgentG(4100, l, false, 48);
        double[] k1 = new double[2], k2 = new double[2];
        RLauf.trainiere(ra, Bed.R, false, 4100, k1, null); RLaufG.trainiere(kg, Bed.R, false, 4100, k2, null);
        check.accept(Arrays.equals(k1, k2) && Arrays.equals(RLauf.bewerte(ra, Bed.R, false, 5000, 3), RLaufG.bewerte(kg, Bed.R, false, 5000, 3)), "RAgentG ohne Gedaechtnis (hidden 48) ist bitgleich zu RAgent");
        RK.NPL = npl;
    }

    /** Regulation-G Aufgabe 5: Cache-Fortsetzung, Wechselwirkungstest, Gewichtszahlen. */
    public static void g5(BiConsumer<Boolean, String> check) {
        // Wechselwirkungstest mit synthetischen Z-Werten
        int n = 20; double pEff = 0, pNull = 0; int reps = 10;
        for (int rep = 0; rep < reps; rep++) {
            Rng r = new Rng(900 + rep);
            double[][] eff = new double[4][n], nul = new double[4][n];   // 0: G-RW, 1: Basis-RW, 2: G-RZ, 3: Basis-RZ
            for (int i = 0; i < n; i++) for (int k = 0; k < 4; k++) {
                double e = 0.3 * (r.nextDouble() * 2 - 1) + 0.3 * (r.nextDouble() * 2 - 1);
                nul[k][i] = StrictMath.exp(e); eff[k][i] = StrictMath.exp(e + (k == 2 ? 0.8 : 0));   // Interaktion: nur G in RZ hoeher
            }
            pEff = Math.max(pEff, RPilotG.interaktionP(eff[2], eff[3], eff[0], eff[1], new Rng(5), 2000));
            pNull += RPilotG.interaktionP(nul[2], nul[3], nul[0], nul[1], new Rng(5), 2000) / reps;
        }
        check.accept(pEff < 0.05, "RPilotG: Wechselwirkungstest findet eingebauten Effekt (groesstes p ueber " + reps + " Wiederholungen " + pEff + ")");
        check.accept(pNull > 0.2, "RPilotG: Wechselwirkungstest ohne Effekt: mittleres p " + pNull + " > 0,2");
        double pg = 0, pgN = 0;
        for (int rep = 0; rep < reps; rep++) {
            Rng r = new Rng(950 + rep); double[][] eff = new double[4][n], nul = new double[4][n];
            for (int i = 0; i < n; i++) { double sh = 0.4 * (r.nextDouble() * 2 - 1);   // gemeinsamer Seed-Effekt (Paarung)
                for (int k = 0; k < 4; k++) { double e = sh + 0.1 * (r.nextDouble() * 2 - 1); nul[k][i] = StrictMath.exp(e); eff[k][i] = StrictMath.exp(e + (k == 2 ? 0.3 : 0)); } }
            pg = Math.max(pg, RPilotG.interaktionGepaartP(eff[2], eff[3], eff[0], eff[1], new Rng(5), 2000));
            pgN += RPilotG.interaktionGepaartP(nul[2], nul[3], nul[0], nul[1], new Rng(5), 2000) / reps;
        }
        check.accept(pg < 0.05 && pgN > 0.2, "RPilotG: gepaarter Interaktionstest findet Effekt (max p " + pg + ") und ohne Effekt mittleres p " + pgN + " > 0,2");
        // Sensitivitaet: Gedaechtnis gesperrt = altes Verhalten; mit Gedaechtnis reagiert r auf die Speicherzeile
        {
            int npl0 = RK.NPL; RK.NPL = 2; RAgentG s1 = new RAgentG(6, gLern(), true, 48); RWelt w = new RWelt(); w.reset(61, Bed.R, false); s1.neueEpisode();
            double[] o = new double[RK.OBS], o2 = new double[RK.OBS]; double[] phi = null; int a = 0;
            for (int t = 0; t < 15; t++) { w.beobachte(o); phi = s1.phi(o); a = s1.waehle(phi); w.schritt(a); w.beobachte(o2); s1.beobachteTakt(phi, a, w.reward, o2, w.fertig(), w.dH, w.slip, false, false, null); }
            w.beobachte(o); phi = s1.phi(o);
            double[] alt = phi.clone(); alt[8] += 0.1; double vAlt = s1.slipVorhersage(alt, 0);
            double vMit = s1.slipVorhersage(s1.gestoert(phi, 0, 0.1), 0);
            s1.sperre = true; double[] phiS = phi.clone(); for (int j = s1.phiBasis; j < s1.phiDim; j++) phiS[j] = 0;
            double[] altS = phiS.clone(); altS[8] += 0.1;
            check.accept(s1.slipVorhersage(s1.gestoert(phiS, 0, 0.1), 0) == s1.slipVorhersage(altS, 0), "RLaufG.sens: gesperrtes Gedaechtnis = Stoerung nur in phi (wie vorher)");
            check.accept(vAlt != vMit, "RLaufG.sens: mit Gedaechtnis reagiert r auf die Aenderung in der Speicherzeile");
            RK.NPL = npl0;
        }
        // Gewichtszahlen
        int npl = RK.NPL; RK.NPL = 2; RAgent.Lern l = gLern();
        RAgentG g = new RAgentG(1, l, true, 48); RAgent b = new RAgent(1, l);
        int bas = b.pol.nIn * b.pol.nH + b.pol.nH + b.pol.nH * b.pol.nOut + b.pol.nOut + b.vw.nIn * b.vw.nH + b.vw.nH + b.vw.nH * b.vw.nOut + b.vw.nOut;
        check.accept(g.gewichtsZahl() == 25980 && bas == 16380 && new RAgentG(1, l, false, RAgentG.HIDDEN_K).gewichtsZahl() == 25928, "RPilotG: Gewichtszahlen G 25980, K 25928, Basis 16380 (" + g.gewichtsZahl() + ", " + bas + ")");
        // Cache-Fortsetzung
        String alt = System.getProperty("garten.eps"); System.setProperty("garten.eps", "30"); java.nio.file.Path tmp = null;
        try {
            tmp = java.nio.file.Files.createTempDirectory("g-pilot");
            String[] arg = {"--g-pilot", "--netze", "2", "--max", "2"};
            RPilotG.main(tmp, arg);
            java.nio.file.Path dir = tmp.resolve("regulation/g/pilot/cache");
            String[] f = {"G-RW-7200.json", "G-RW-7201.json"}; byte[][] by = new byte[2][]; long[] mt = new long[2];
            for (int i = 0; i < 2; i++) { by[i] = java.nio.file.Files.readAllBytes(dir.resolve(f[i])); mt[i] = java.nio.file.Files.getLastModifiedTime(dir.resolve(f[i])).toMillis(); }
            boolean zwei = java.nio.file.Files.list(dir).count() == 2;
            RPilotG.main(tmp, arg);   // setzt fort: naechste zwei Netze
            boolean gleich = true, vier = java.nio.file.Files.list(dir).count() == 4;
            for (int i = 0; i < 2; i++) gleich &= Arrays.equals(by[i], java.nio.file.Files.readAllBytes(dir.resolve(f[i]))) && mt[i] == java.nio.file.Files.getLastModifiedTime(dir.resolve(f[i])).toMillis();
            check.accept(zwei && vier && gleich, "RPilotG: Cache-Fortsetzung: erste Netze bytegleich und nicht neu gerechnet, Lauf setzt mit den naechsten fort");
            Map<String, Object> frisch = RPilotG.netz("G", "RW", 7200), cached = util.Json.obj(util.Json.lies(new String(by[0], java.nio.charset.StandardCharsets.UTF_8)));
            frisch.remove("sek"); cached.remove("sek");
            check.accept(util.Json.schreibe(frisch).equals(util.Json.schreibe(cached)), "RPilotG: Netz aus dem Cache = frisch gerechnetes Netz (bitgleiche Ergebnisse, ohne Zeit)");
        } catch (Exception e) { check.accept(false, "RPilotG: Cache-Fortsetzung: " + e); }
        finally {
            if (alt == null) System.clearProperty("garten.eps"); else System.setProperty("garten.eps", alt);
            if (tmp != null) try (var w = java.nio.file.Files.walk(tmp)) { w.sorted(java.util.Comparator.reverseOrder()).forEach(q -> q.toFile().delete()); } catch (java.io.IOException e) { /* egal */ }
            RK.NPL = npl;
        }
    }
}
