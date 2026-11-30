package regulation;

import regulation.RWelt.Bed;
import util.Json;
import util.Rng;
import util.Spuren;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Machbarkeitstest Version 4 mit EXAKT den Eingangsdaten des Agenten: aktueller Takt, letzte 4 Takte roh, Spuren (tau 4, 16, 48).
 * Der Algorithmus darf die Weltregeln kennen, sieht aber nur diese Daten.
 */
public final class RMachbar4 {
    private RMachbar4() {}

    static final double F = RK.FOLGE;

    static double[] frame(Spuren s, int k) { double[] r = new double[s.f]; System.arraycopy(k == 0 ? s.cur : java.util.Arrays.copyOfRange(s.raw, (k - 1) * s.f, k * s.f), 0, r, 0, s.f); return r; }

    static boolean daneben(double[] fr, int i) { return Math.abs(Math.round(fr[2 + 2 * i] * 6)) + Math.abs(Math.round(fr[3 + 2 * i] * 6)) == 1; }

    static int ctrlTipp(Spuren s, Rng r) {
        double[][] fr = new double[5][]; for (int k = 0; k < 5; k++) fr[k] = frame(s, k);
        double[] sc = new double[RK.NPL];
        for (int i = 0; i < RK.NPL; i++) {
            double sum = 0; int n = 0;
            for (int ku = 1; ku <= 3; ku++) {
                double h0 = fr[ku + 1][8 + i], h1 = fr[ku][8 + i], h2 = fr[ku - 1][8 + i];
                
                double[] fa = fr[ku - 1];
                boolean slip = fa[11] == 1, water = fa[RK.OBS + RK.GIESSEN] == 1;
                double mu = h0 + (h1 - h0) / F, mu1 = h1 + (h2 - h1) / F;
                double pred = Math.min(1, Math.max(0, mu - RK.VERDUNSTUNG + (water && !slip && daneben(fr[ku], i) ? RK.WASSER : 0))) - mu;
                if (slip) continue;
                sum += StrictMath.pow(mu1 - mu - pred, 2); n++;
            }
            sc[i] = n < 1 ? -1e9 : -sum / n;
        }
        return RMachbar.argmax(sc, r);
    }

    static int regTipp(Spuren s, Rng r) {
        double[] sc = new double[RK.NPL]; int f = s.f;
        double sv = RK.SIGS * RK.SIGS + 0.03 * 0.03;
        for (int i = 0; i < RK.NPL; i++) for (int k = 0; k < Spuren.TAU.length; k++) {
            double al = 1 - StrictMath.exp(-1.0 / Spuren.TAU[k]), fk = al / (2 - al);
            double[] t = Arrays.copyOfRange(s.tr, k * f, (k + 1) * f);
            double d = t[12] - (1 - t[8 + i]); sc[i] -= d * d / (sv * fk);
            double p = Math.min(0.5, Math.max(0.02, RK.PMAX * (1 - t[8 + i]))), e = t[11] - p; sc[i] -= e * e / (p * (1 - p) * fk);
        }
        return RMachbar.argmax(sc, r);
    }

    static double[] test(int episoden, boolean regel) {
        int okC = 0, nC = 0, okR = 0, nR = 0; RWelt w = new RWelt(); Rng cr = new Rng(6), zr = new Rng(5);
        Spuren s = new Spuren(RK.OBS, RK.AKT); double[] obs = new double[RK.OBS], tmp = new double[s.dim], o2 = new double[RK.OBS];
        for (int e = 0; e < episoden; e++) {
            w.reset(RMachbar.SEED + e, Bed.R, false); w.setzeRollen(e % 3, (e / 3) % 3); RRegel rg = new RRegel(w); s.neu();
            while (!w.fertig()) {
                int t = w.t; w.beobachte(obs); s.phi(obs, tmp);
                if (t >= 24 && (w.daneben(0) || w.daneben(1) || w.daneben(2))) { nC++; if (ctrlTipp(s, cr) == w.ctrl) okC++; }
                if (t >= 48) { nR++; if (regTipp(s, cr) == w.reg) okR++; }
                int a = regel ? rg.aktion(w) : zr.nextInt(RK.AKT);
                w.schritt(a); w.beobachte(o2); s.schiebe(obs, a, o2);
            }
        }
        return new double[]{okC / (double) nC, okR / (double) nR, nC, nR};
    }

    public static int main(Path basis) throws Exception {
        double[] r = test(450, true), z = test(450, false);
        boolean ok = r[0] >= RMachbar.SCHWELLE && r[1] >= RMachbar.SCHWELLE;
        System.out.printf("Regelagent: Kontrolle %.3f, Regulation %.3f | Zufallsagent: Kontrolle %.3f, Regulation %.3f%n", r[0], r[1], z[0], z[1]);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("eingang", "aktueller Takt + letzte 4 Takte roh + Spuren tau 4, 16, 48 (je 20 Merkmale = 13 Beobachtungen + eigene Aktion one-hot)");
        out.put("schwelle", RMachbar.SCHWELLE); out.put("regelKontrolle", r[0]); out.put("regelRegulation", r[1]); out.put("zufallKontrolle", z[0]); out.put("zufallRegulation", z[1]); out.put("nKontrolle", r[2]); out.put("nRegulation", r[3]);
        out.put("bestanden", ok); out.put("urteil", ok ? "Machbarkeit gegeben." : "NICHT machbar: Regelagent erreicht mit diesem Eingang nicht in beiden Rollen 90 %; Training unterbleibt.");
        Files.createDirectories(basis.resolve("regulation/v4"));
        Files.writeString(basis.resolve("regulation/v4/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(out.get("urteil")); return ok ? 0 : 2;
    }
}
