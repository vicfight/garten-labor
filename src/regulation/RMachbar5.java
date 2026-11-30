package regulation;

import regulation.RWelt.Bed;
import util.Json;
import util.Rng;
import util.Spuren;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Machbarkeitstest Version 5 (ZWEI Pflanzen): Eingang wie v4 (Spuren + 4 Rohtakte); >= 90 % fuer Kontroll- UND Regulationsrolle JE Rollenkombination. */
public final class RMachbar5 {
    private RMachbar5() {}

    public static int main(Path basis) throws Exception {
        RK.NPL = 2;
        String[] namen = {"K=P0,R=P0", "K=P0,R=P1", "K=P1,R=P0", "K=P1,R=P1"};
        int[] okC = new int[4], nC = new int[4], okR = new int[4], nR = new int[4];
        RWelt w = new RWelt(); Rng cr = new Rng(6); Spuren s = new Spuren(RK.OBS, RK.AKT);
        double[] obs = new double[RK.OBS], tmp = new double[s.dim], o2 = new double[RK.OBS];
        for (int e = 0; e < 800; e++) {
            int k = e % 4; w.reset(RMachbar.SEED + e, Bed.R, false); w.setzeRollen(k / 2, k % 2); RRegel rg = new RRegel(w); s.neu();
            while (!w.fertig()) {
                int t = w.t; w.beobachte(obs); s.phi(obs, tmp);
                if (t >= 24 && (w.daneben(0) || w.daneben(1))) { nC[k]++; if (RMachbar4.ctrlTipp(s, cr) == w.ctrl) okC[k]++; }
                if (t >= 48) { nR[k]++; if (RMachbar4.regTipp(s, cr) == w.reg) okR[k]++; }
                int a = rg.aktion(w); w.schritt(a); w.beobachte(o2); s.schiebe(obs, a, o2);
            }
        }
        boolean ok = true; List<Object> tab = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            double c = okC[k] / (double) nC[k], r = okR[k] / (double) nR[k]; ok &= c >= RMachbar.SCHWELLE && r >= RMachbar.SCHWELLE;
            System.out.printf("%s: Kontrolle %.3f, Regulation %.3f%n", namen[k], c, r);
            Map<String, Object> m = new LinkedHashMap<>(); m.put("rollen", namen[k]); m.put("regelKontrolle", c); m.put("regelRegulation", r); m.put("nKontrolle", nC[k]); m.put("nRegulation", nR[k]); tab.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("eingang", "wie v4: aktueller Takt + letzte 4 Takte roh + Spuren tau 4, 16, 48; zwei Pflanzen"); out.put("schwelle", RMachbar.SCHWELLE); out.put("jeRollenkombination", tab);
        out.put("bestanden", ok); out.put("urteil", ok ? "Machbarkeit gegeben (in jeder Rollenkombination >= 90 %)." : "NICHT machbar: in mindestens einer Rollenkombination unter 90 %; Training unterbleibt.");
        Files.createDirectories(basis.resolve("regulation/v5"));
        Files.writeString(basis.resolve("regulation/v5/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(out.get("urteil")); return ok ? 0 : 2;
    }
}
