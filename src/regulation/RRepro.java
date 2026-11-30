package regulation;

import regulation.RWelt.Bed;
import util.Json;

/** run.sh repro: kleine Konfiguration (2 Netze Regulationsprobe v5, 1500 Episoden); gibt SHA-256 der Rohwerte aus (Plattformvergleich). */
public final class RRepro {
    private RRepro() {}

    public static int main() {
        RK.NPL = 2; StringBuilder all = new StringBuilder();
        for (long seed = 4040; seed <= 4041; seed++) {
            RAgent.Lern l = new RAgent.Lern(); l.episoden = 1500; l.spuren = true; l.lehrplan = true;
            RAgent ag = new RAgent(seed, l); double[] kurve = new double[15];
            RLauf.trainiere(ag, Bed.R, false, seed, kurve, null);
            double[] bw = RLauf.bewerte(ag, Bed.R, false, 760000L, 10);
            StringBuilder sb = new StringBuilder();
            for (double d : kurve) sb.append(Long.toHexString(Double.doubleToLongBits(d))).append(',');
            for (double d : bw) sb.append(Long.toHexString(Double.doubleToLongBits(d))).append(',');
            System.out.printf("Netz %d: Belohnung %.6f, SHA-256 %s%n", seed, bw[0], Json.sha256(sb.toString()));
            all.append(sb);
        }
        System.out.println("REPRO SHA-256 gesamt: " + Json.sha256(all.toString()));
        return 0;
    }
}
