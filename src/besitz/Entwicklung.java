package besitz;

import besitz.BesitzWelt.Bed;

import java.nio.file.*;
import java.util.*;

/** Entwicklungslaeufe (nur Seeds 1000-1009): Aufgabenbelohnung, Vorhersagefehler. KEINE Messgroessen M1-M3. */
public final class Entwicklung {
    private Entwicklung() {}

    public static final long EVAL_SEED = 800000L;

    /** Typische |Gesundheitsaenderung| je Pflanze und Takt eines zufaellig handelnden Agenten in B (Entwicklungsseeds). Grundlage des Sockels s in M1. */
    static double typischeAenderung() {
        BesitzWelt w = new BesitzWelt(); util.Rng r = new util.Rng(99);
        double sum = 0; long n = 0;
        for (int e = 0; e < 300; e++) {
            w.reset(EVAL_SEED + 5000 + e, Bed.B);
            while (!w.fertig()) { w.schritt(r.nextInt(Konfig.AKTIONEN)); sum += Math.abs(w.dH[0]) + Math.abs(w.dH[1]); n += 2; }
        }
        return sum / n;
    }

    public static int main(Path basis, String[] a) throws Exception {
        if (BesitzMain.arg(a, "--sockel", null) != null) { System.out.printf("typische |dH| je Pflanze und Takt (Zufallsagent, B): %.5f%n", typischeAenderung()); return 0; }
        Bed bed = Bed.valueOf(BesitzMain.arg(a, "--bedingung", "B"));
        Agent.Lern lern = new Agent.Lern();
        lern.episoden = Integer.parseInt(BesitzMain.arg(a, "--episoden", "" + lern.episoden));
        lern.hidden = Integer.parseInt(BesitzMain.arg(a, "--hidden", "" + lern.hidden));
        lern.lrPol = Double.parseDouble(BesitzMain.arg(a, "--lrPol", "" + lern.lrPol));
        lern.lrVw = Double.parseDouble(BesitzMain.arg(a, "--lrVw", "" + lern.lrVw));
        lern.entropie = Double.parseDouble(BesitzMain.arg(a, "--entropie", "" + lern.entropie));
        lern.gamma = Double.parseDouble(BesitzMain.arg(a, "--gamma", "" + lern.gamma));
        lern.rSkala = Double.parseDouble(BesitzMain.arg(a, "--rSkala", "" + lern.rSkala));
        lern.acBatch = Integer.parseInt(BesitzMain.arg(a, "--acBatch", "" + lern.acBatch));
        final long seed0 = Long.parseLong(BesitzMain.arg(a, "--seed0", "1000"));
        int nSeeds = Integer.parseInt(BesitzMain.arg(a, "--seeds", "10"));
        int nEval = 40;
        long t0 = System.nanoTime();
        // Referenzen auf denselben Evaluationsepisoden
        double planer = 0, warten = 0, planB = 0;
        for (int e = 0; e < nEval; e++) { planer += Planer.episode(EVAL_SEED + e, bed) / nEval; warten += Planer.wartend(EVAL_SEED + e, bed) / nEval; planB += PlanerB.episode(EVAL_SEED + e, bed) / nEval; }
        System.out.printf("Bedingung %s: Planer(a) %.2f, Planer(b) %.2f, Warten %.2f (%d Bewertungsepisoden)%n", bed, planer, planB, warten, nEval);
        final double pb = planB;
        final double pl = planer, wa = warten;
        List<double[]> res = BesitzMain.parallel(nSeeds, util.Kerne.n(), i -> {
            long seed = seed0 + i;
            Agent ag = new Agent(seed, lern);
            double[] kurve = new double[lern.episoden / Lauf.BLOCK];
            long s0 = System.nanoTime();
            double[] hist = new double[6];
            Lauf.trainiere(ag, bed, seed, kurve, hist);
            Lauf.Bewertung b = Lauf.bewerte(ag, bed, EVAL_SEED, nEval);
            return new double[]{seed, b.belohnung, b.belohnung / pb, (b.belohnung - wa) / (pb - wa), b.scheuchAnteil, b.vwFehler / b.vwVarianz, (System.nanoTime() - s0) / 1e9,
                    b.mittelFeuchteGekoppelt, b.sdFeuchteGekoppelt, kurve[0], kurve[kurve.length / 2], kurve[kurve.length - 1], hist[4] / Math.max(1, hist[4] + hist[5]), hist[4] + hist[5]};
        });
        double[] med = new double[res.size()];
        System.out.println("seed  Belohn.  /Planer(b)  Gewinnanteil(b)  Scheuchanteil  VW-Fehler/Var  sek   Feuchte(gek.) mw/sd   Kurve Anfang/Mitte/Ende  Giessanteil gek.(letzte 20%)  Giessen gesamt");
        for (double[] r : res)
            System.out.printf("%4.0f  %7.2f  %6.2f  %6.2f        %6.2f         %6.3f       %5.0f   %.3f/%.3f   %.1f / %.1f / %.1f   %.2f   %.0f%n", r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[7], r[8], r[9], r[10], r[11], r[12], r[13]);
        System.out.printf("Gesamtzeit %.0f s%n", (System.nanoTime() - t0) / 1e9);
        return 0;
    }
}
