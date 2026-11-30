package regulation;

import regulation.RWelt.Bed;
import util.Rng;

import java.util.Arrays;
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
}
