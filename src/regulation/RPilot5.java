package regulation;

import java.nio.file.Path;
import java.util.Arrays;

/** Pilot Version 5 (zwei Pflanzen, Gedaechtnisspuren, Lehrplan, 60000 Episoden, Seeds 5200-5219, Bedingungen R, RK0, RB, RS, RU, RF); Ausgabe in regulation/v5/pilot. */
public final class RPilot5 {
    private RPilot5() {}

    public static int main(Path basis, String[] a) throws Exception {
        RK.NPL = 2; RPilot.SEED0 = 5200; RPilot.CONDS = new String[]{"R", "RK0", "RB", "RS", "RU", "RF"}; RPilot.OUT = "regulation/v5/pilot";
        RPilot.LERN = () -> { RAgent.Lern l = new RAgent.Lern(); l.episoden = Integer.getInteger("garten.eps", 60000); l.spuren = true; l.lehrplan = true; return l; };
        String[] b = a;
        if (Arrays.asList(a).contains("--v5-pilot-auswerten")) { b = Arrays.copyOf(a, a.length + 2); b[a.length] = "--max"; b[a.length + 1] = "0"; }
        return RPilot.main(basis, b);
    }
}
