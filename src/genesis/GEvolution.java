package genesis;

import util.Rng;

import java.util.*;

/** Evolutionslauf: Population, Turnier (k = 4) oder Drift (Eltern unabhaengig von der Fitness), Mutation; danach Testlauf der Endpopulation auf unabhaengigen Testwelten. */
public final class GEvolution {
    private GEvolution() {}

    public static final String[] BEDINGUNGEN = {"intakt", "gLr0", "gInfo0", "gPain0", "gekoppelt", "wiederhergestellt"};

    static long lebenSeed(long seed, int gen, int j) { return GK.strom(seed, 100000L + (long) gen * 16 + j).nextLong(); }
    static long testSeed(long seed, int j) { return GK.strom(seed, 900000L + j).nextLong(); }

    static double median(double[] x) { double[] s = x.clone(); Arrays.sort(s); int n = s.length; return n % 2 == 1 ? s[n / 2] : 0.5 * (s[n / 2 - 1] + s[n / 2]); }

    /** Elternwahl. Drift: gleichverteilt, ohne Blick auf die Fitness. Selektion: Turnier mit k Ziehungen (mit Zuruecklegen), bester gewinnt, bei Gleichstand der erste. */
    static int eltern(Rng r, double[] fit, boolean drift) {
        int n = fit.length;
        if (drift) return r.nextInt(n);
        int best = r.nextInt(n);
        for (int k = 1; k < GK.TURNIER; k++) { int c = r.nextInt(n); if (fit[c] > fit[best]) best = c; }
        return best;
    }

    public static Map<String, Object> lauf(int welt, int modus, int kosten, long seed, int pop, int gens, GLive.Lauf live) {
        long t0 = System.nanoTime();
        boolean drift = modus == 1, ohne = modus == 2; double c = GK.KOSTEN[kosten];
        Rng er = GK.strom(seed, 1);
        GGenom[] P = new GGenom[pop];
        for (int i = 0; i < pop; i++) P[i] = GGenom.zufall(er, ohne);
        double[][] verlauf = new double[gens][GK.NG + 2];
        double[] fit = new double[pop];
        for (int g = 0; g < gens; g++) {
            double sf = 0, sd = 0; int best = 0;
            for (int i = 0; i < pop; i++) {
                double f = 0, d = 0;
                for (int j = 0; j < GK.LEBEN_FIT; j++) { GLeben.Erg e = GLeben.leben(P[i], welt, c, lebenSeed(seed, g, j), GLeben.Opt.INTAKT, null); f += e.fitness(); d += e.dauer; }
                fit[i] = f / GK.LEBEN_FIT; sf += fit[i]; sd += d / GK.LEBEN_FIT;
                if (fit[i] > fit[best]) best = i;
            }
            double[] col = new double[pop];
            for (int k = 0; k < GK.NG; k++) { for (int i = 0; i < pop; i++) col[i] = P[i].g[k]; verlauf[g][k] = median(col); }
            verlauf[g][GK.NG] = sf / pop; verlauf[g][GK.NG + 1] = sd / pop;
            if (live.aktiv()) {
                live.gen(g, Arrays.copyOf(verlauf[g], GK.NG), verlauf[g][GK.NG], verlauf[g][GK.NG + 1]);
                final GGenom b = P[best].kopie(); final int gg = g;
                live.kino(g, () -> { GLeben.Rek r = new GLeben.Rek(); GLeben.leben(b, welt, c, lebenSeed(seed, gg, 0), GLeben.Opt.INTAKT, r); return r; });
            }
            if (g == gens - 1) break;
            GGenom[] N = new GGenom[pop];
            for (int i = 0; i < pop; i++) N[i] = P[eltern(er, fit, drift)].mutiert(er, ohne);
            P = N;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id(welt, modus, kosten, seed)); m.put("welt", GK.WNAME[welt]); m.put("modus", GK.MODUS[modus]); m.put("kosten", GK.KNAME[kosten]); m.put("seed", seed);
        m.put("pop", pop); m.put("gens", gens);
        m.put("verlauf", Arrays.asList(verlauf));
        int l0 = Math.max(0, gens - GK.LETZTE); double[] fin = new double[GK.NG + 2];
        for (int k = 0; k < GK.NG + 2; k++) { double s = 0; for (int g = l0; g < gens; g++) s += verlauf[g][k]; fin[k] = s / (gens - l0); }
        m.put("finale", fin);
        m.put("test", test(P, welt, c, seed));
        live.fertig();
        m.put("sek", (System.nanoTime() - t0) / 1e9);
        return m;
    }

    static String id(int welt, int modus, int kosten, long seed) { return GK.WNAME[welt] + "-" + GK.MODUS[modus] + "-" + GK.KNAME[kosten] + "-" + seed; }

    /** Endpopulation auf unabhaengigen Testwelten (LEBEN_TEST Leben je Individuum, gemeinsame Testseeds) unter allen Bedingungen. */
    static Map<String, Object> test(GGenom[] P, int welt, double c, long seed) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String b : BEDINGUNGEN) {
            GLeben.Opt o = switch (b) { case "gLr0" -> GLeben.Opt.lr0(); case "gInfo0" -> GLeben.Opt.info0(); case "gPain0" -> GLeben.Opt.pain0(); case "gekoppelt" -> GLeben.Opt.gekoppelt(); case "wiederhergestellt" -> GLeben.Opt.wieder(); default -> GLeben.Opt.INTAKT; };
            out.put(b, messe(P, welt, c, seed, o));
        }
        return out;
    }

    static Map<String, Object> messe(GGenom[] P, int welt, double c, long seed, GLeben.Opt o) {
        double sd = 0, sf = 0, kost = 0; long n = 0, vorTicks = 0, erste = 0, nachTicks = 0, nachSt = 0, wa = 0, st = 0;
        for (GGenom g : P) for (int j = 0; j < GK.LEBEN_TEST; j++) {
            GLeben.Erg e = GLeben.leben(g, welt, c, testSeed(seed, j), o, null);
            n++; sd += e.dauer; sf += e.fitness(); kost += e.kosten; if (e.waechter) wa++; st += e.stiche;
            if (e.ersterStich < 0) vorTicks += e.dauer; else { vorTicks += e.ersterStich; erste++; nachTicks += e.dauer - e.ersterStich; nachSt += e.nachStiche; }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        double hv = vorTicks > 0 ? erste / (double) vorTicks : Double.NaN, hn = nachTicks > 0 ? nachSt / (double) nachTicks : Double.NaN;
        m.put("leben", n); m.put("dauer", sd / n); m.put("fitness", sf / n); m.put("kostenJeLeben", kost / n); m.put("stichJeLeben", st / (double) n); m.put("waechterAbschaltungen", wa);
        m.put("ersteStiche", erste); m.put("hVor", hv); m.put("hNach", hn);
        m.put("rueckgang", (hv > 0 && !Double.isNaN(hn)) ? 1.0 - hn / hv : Double.NaN);
        return m;
    }
}
