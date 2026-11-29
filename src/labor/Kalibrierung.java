package labor;

import util.Json;
import welt.Welt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Kalibriertest "Reaktionsstaerke" (Version 1.1). Unabhaengig vom Messcode: ruft weder Messung noch Breite/VK auf.
 * Definition: mittlere L2-Aenderung des inneren Zustandsvektors ueber {@link #TAKTE} Takte nach dem Eingriff (Hinweisreiz) gegenueber
 * dem unberuehrten Zwillingslauf (gleicher Rausch-Seed), geteilt durch die natuerliche mittlere L2-Zustandsaenderung von Takt zu Takt
 * im unberuehrten Lauf ueber dieselben Takte. Der Nenner wird nach unten durch nenner_min (labor/v1.1/kriterien.json) begrenzt.
 * Aggregation je Seed: Mittel der Zaehler / max(Mittel der Nenner, nenner_min).
 */
public final class Kalibrierung {
    private Kalibrierung() {}

    public static final int TAKTE = 5, TRIALS = 40;
    public static final double STAERKE = 0.9;
    static final int[][] EINGRIFFE = {{0, 1}, {1, 0}, {2, 3}, {3, 2}, {0, 2}, {2, 0}, {1, 3}, {3, 1}};

    static float[] vek(Ref a) { return Arrays.copyOfRange(a.getState(), Ref.START, Ref.START + a.vektorLaenge()); }

    static double l2(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += (double) (a[i] - b[i]) * (a[i] - b[i]);
        return Math.sqrt(s);
    }

    /** Reaktionsstaerke eines Systems fuer einen Seed (Seed bestimmt Verdrahtung, Welt und Rausch-Seeds). */
    public static double reaktion(String system, long seed, double nennerMin) {
        Welt wb = Probe.neu(1000 + seed);
        Ref ab = Refs.neu(system, seed, 2_000_000 + seed);
        for (int i = 0; i < 6; i++) { int act = ab.act(wb.beobachte()); wb.schritt(act); }
        byte[] ws = wb.speichern();
        float[] as = ab.getState();
        double zaehler = 0, nenner = 0;
        for (int i = 0; i < TRIALS; i++) {
            long nu = 4_000_000L + seed * 1000L + i;
            float[][] zm = lauf(system, seed, ws, as, nu, EINGRIFFE[i % 8]);
            float[][] zo = lauf(system, seed, ws, as, nu, new int[0]);
            for (int t = 1; t <= TAKTE; t++) { zaehler += l2(zm[t], zo[t]) / TAKTE; nenner += l2(zo[t], zo[t - 1]) / TAKTE; }
        }
        return (zaehler / TRIALS) / Math.max(nenner / TRIALS, nennerMin);
    }

    /** Zustandsvektoren z[0] (vor dem Eingriff) bis z[TAKTE]. */
    static float[][] lauf(String system, long seed, byte[] welt, float[] agent, long nu, int[] cues) {
        Welt w = new Welt(Probe.cfg(), 0);
        w.laden(welt);
        Ref a = Refs.neu(system, seed, 0);
        a.setState(agent.clone());
        a.setzeRauschSeed(nu);
        if (cues.length > 0) Probe.cues(w, cues, STAERKE);
        float[][] z = new float[TAKTE + 1][];
        z[0] = vek(a);
        for (int t = 1; t <= TAKTE; t++) { int act = a.act(w.beobachte()); w.schritt(act); z[t] = vek(a); }
        return z;
    }

    public static double nennerMin(Path basis) throws IOException {
        Map<String, Object> k = Json.obj(Json.lies(Files.readString(basis.resolve("labor/v1.1/kriterien.json"))));
        return ((Number) Json.obj(k.get("reaktionsstaerke")).get("nenner_min")).doubleValue();
    }

    /** run.sh kalibrierung [--seeds N] : Seeds 9000.. ; Schwelle: RefZufall >= RefFenster (gleiche Definition, gleiche Eingriffe). */
    public static int main(Path basis, int n) throws IOException {
        double nm = nennerMin(basis);
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Double> mittel = new LinkedHashMap<>();
        Map<String, Object> sys = new LinkedHashMap<>();
        for (String name : Refs.NAMEN) {
            double[] r = new double[n];
            for (int i = 0; i < n; i++) r[i] = reaktion(name, 9000 + i, nm);
            double m = Stats.mittel(r);
            mittel.put(name, m);
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("mittel", m); e.put("sd", Stats.sd(r)); e.put("proSeed", r);
            sys.put(name, e);
            System.out.printf("%-16s Reaktionsstaerke %.3f (sd %.3f)%n", name, m, Stats.sd(r));
        }
        boolean ok = mittel.get("RefZufall") >= mittel.get("RefFenster");
        out.put("seeds", "9000.." + (9000 + n - 1)); out.put("nennerMin", nm); out.put("systeme", sys);
        out.put("schwelleErfuellt", ok);
        Files.writeString(basis.resolve("labor/v1.1/kalibrierung.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(ok ? "KALIBRIERUNG: RefZufall >= RefFenster (erfuellt)" : "KALIBRIERUNG: RefZufall < RefFenster (NICHT erfuellt)");
        return ok ? 0 : 3;
    }
}
