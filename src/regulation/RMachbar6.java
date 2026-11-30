package regulation;

import regulation.RWelt.Bed;
import util.Json;
import util.Rng;
import util.Spuren;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Machbarkeitstest Version 6 (RN, RT, RA, RO; zwei Pflanzen): Eingang wie v4/v5 (Spuren + 4 Rohtakte). Regelkundiger Algorithmus kennt die Kopplungen der Bedingung,
 * sieht nur diese Eingaenge. Hat die Kopplungspflanze UND die Kontrollpflanze je Rollenkombination zu >= 90 % zu erkennen; sonst wird NICHT angepasst, nur gemeldet.
 */
public final class RMachbar6 {
    private RMachbar6() {}

    static final Bed[] BEDS = {Bed.RN, Bed.RT, Bed.RA, Bed.RO, Bed.R, Bed.RS};

    /** Rauschschaetzer aus 2. Differenzen der beobachteten Gesundheit (5 Takte, alle Pflanzen, Median). */
    static double sigmaDach(Spuren s) {
        double[][] fr = new double[5][]; for (int k = 0; k < 5; k++) fr[k] = RMachbar4.frame(s, k);
        double[] d = new double[3 * RK.NPL]; int n = 0;
        for (int i = 0; i < RK.NPL; i++) for (int k = 0; k < 3; k++) d[n++] = Math.abs(fr[k][8 + i] - 2 * fr[k + 1][8 + i] + fr[k + 2][8 + i]);
        Arrays.sort(d); double med = (d[n / 2 - 1] + d[n / 2]) / 2;
        return med / 0.6745 / Math.sqrt(6);
    }

    static int regTipp(Spuren s, Bed bed, Rng r) {
        boolean slip = bed != Bed.RT && bed != Bed.RO, noise = bed != Bed.RT && bed != Bed.RA, sig = bed != Bed.RN && bed != Bed.RS;   // R (=RW): alles; RS (=RZ): Signal unabhaengig, daher ungenutzt
        double[] sc = new double[RK.NPL]; int f = s.f; double sv = RK.SIGS * RK.SIGS + 0.03 * 0.03, sd = noise ? sigmaDach(s) : 0;
        for (int i = 0; i < RK.NPL; i++) {
            for (int k = 0; k < Spuren.TAU.length; k++) {
                double al = 1 - StrictMath.exp(-1.0 / Spuren.TAU[k]), fk = al / (2 - al);
                double[] t = Arrays.copyOfRange(s.tr, k * f, (k + 1) * f);
                if (sig) { double d = t[12] - (1 - t[8 + i]); sc[i] -= d * d / (sv * fk); }
                if (slip) { double p = Math.min(0.5, Math.max(0.02, RK.PMAX * (1 - t[8 + i]))), e = t[11] - p; sc[i] -= e * e / (p * (1 - p) * fk); }
            }
            if (noise) { double hb = Math.min(1, Math.max(0, s.tr[2 * f + 8 + i])), d = sd - RK.SIGMAX * (1 - hb); sc[i] -= d * d / (0.03 * 0.03); }
        }
        return RMachbar.argmax(sc, r);
    }

    public static int main(Path basis) throws Exception {
        RK.NPL = 2;
        String[] namen = {"K=P0,R=P0", "K=P0,R=P1", "K=P1,R=P0", "K=P1,R=P1"};
        boolean alle = true; Map<String, Object> out = new LinkedHashMap<>(); Map<String, Object> bs = new LinkedHashMap<>();
        for (Bed bed : BEDS) {
            int[] okC = new int[4], nC = new int[4], okR = new int[4], nR = new int[4];
            RWelt w = new RWelt(); Rng cr = new Rng(6); Spuren s = new Spuren(RK.OBS, RK.AKT);
            double[] obs = new double[RK.OBS], tmp = new double[s.dim], o2 = new double[RK.OBS];
            for (int e = 0; e < 800; e++) {
                int k = e % 4; w.reset(RMachbar.SEED + e, bed, false); w.setzeRollen(k / 2, k % 2); w.beobachtungNeu(); RRegel rg = new RRegel(w); s.neu();
                while (!w.fertig()) {
                    int t = w.t; w.beobachte(obs); s.phi(obs, tmp);
                    if (t >= 24 && (w.daneben(0) || w.daneben(1))) { nC[k]++; if (RMachbar4.ctrlTipp(s, cr) == w.ctrl) okC[k]++; }
                    if (t >= 48) { nR[k]++; if (regTipp(s, bed, cr) == w.reg) okR[k]++; }
                    int a = rg.aktion(w); w.schritt(a); w.beobachte(o2); s.schiebe(obs, a, o2);
                }
            }
            boolean ok = true; List<Object> tab = new ArrayList<>();
            for (int k = 0; k < 4; k++) {
                double c = okC[k] / (double) nC[k], r = okR[k] / (double) nR[k]; ok &= c >= RMachbar.SCHWELLE && r >= RMachbar.SCHWELLE;
                System.out.printf("%s %s: Kontrolle %.3f, Kopplung %.3f%n", bed, namen[k], c, r);
                Map<String, Object> m = new LinkedHashMap<>(); m.put("rollen", namen[k]); m.put("regelKontrolle", c); m.put("regelKopplung", r); m.put("regelRegulation", r); m.put("nKontrolle", nC[k]); m.put("nKopplung", nR[k]); tab.add(m);
            }
            Map<String, Object> b = new LinkedHashMap<>(); b.put("jeRollenkombination", tab); b.put("bestanden", ok); bs.put(bed == Bed.R ? "RW" : bed == Bed.RS ? "RZ" : bed.name(), b); alle &= ok;
            System.out.println(bed + (ok ? ": bestanden" : ": NICHT bestanden (<90 %), nicht angepasst"));
        }
        out.put("eingang", "wie v4/v5: aktueller Takt + letzte 4 Takte roh + Spuren tau 4, 16, 48; zwei Pflanzen; je Rollenkombination 200 Episoden zu 120 Takten");
        out.put("algorithmus", "regelkundig, stateless: Signal-, Abrutsch- und Rauschterm je nach Bedingung (RN: Abrutscher+Rauschen; RT: nur Signal; RA: Signal+Abrutscher; RO: Signal+Rauschen); Rauschen aus 2. Differenzen (Median) der letzten 5 Takte");
        out.put("schwelle", RMachbar.SCHWELLE); out.put("bedingungen", bs); out.put("bestanden", alle);
        out.put("urteil", alle ? "Machbarkeit gegeben (alle Bedingungen und Rollenkombinationen >= 90 %)." : "Mindestens eine Bedingung/Rollenkombination unter 90 %; Algorithmus und Welt NICHT angepasst, nur gemeldet.");
        Files.createDirectories(basis.resolve("regulation/v6"));
        Files.writeString(basis.resolve("regulation/v6/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(out.get("urteil")); return alle ? 0 : 2;
    }
}
