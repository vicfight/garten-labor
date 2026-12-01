package genesis;

import util.Json;

import java.nio.file.*;
import java.util.*;

/** Machbarkeitstest M1 (Welt macht Lernen nuetzlich, nur dort), M2 (Drift als Referenz, ohne Bestehensschwelle), M3 (Rechenzeit). Schwellen: siehe GDef, unveraendert aus dem Design. */
public final class GMachbar {
    private GMachbar() {}

    public static final String ERG_REL = "selbst/genesis/machbarkeit-ergebnis.json", CACHE_REL = "selbst/genesis/machbarkeit/cache";
    public static final int M1_LEBEN = 1000, M2_LAEUFE = 12;
    public static final double M1_W2_MIN = 0.20, M1_W4_MAX = 0.05, M3_MAX_SEK = 120.0;
    public static final double LR_HOCH = 0.6, PAIN_H = 0.3, INFO_H = 0.3;

    static double med(double[] x) { return GStat.median(x); }

    /** M1 fuer eine Welt: Median-Lebensdauer (Takte plus Restenergie als Gleichstandsbrecher) des Handagenten mit g_lr hoch gegen g_lr = 0, gleiche Welten (gepaart), Kostenstufe niedrig. */
    static Map<String, Object> m1Welt(int welt, int n) { return m1Welt(welt, n, i -> GK.strom(GK.SEED_M, i).nextLong(), GGenom.VORSICHT, GLeben.Opt.INTAKT); }

    /** Verallgemeinerung: Lebensseeds, Basisinstinkt (Ausgabegewicht der Pflanzenvorsicht) und Optionen des lernenden Agenten (nur Analyse: allgemein). */
    static Map<String, Object> m1Welt(int welt, int n, java.util.function.IntToLongFunction seeds, double vorsicht, GLeben.Opt optLern) {
        double c = GK.KOSTEN[1];
        GGenom lern = GGenom.handgesetzt(LR_HOCH, PAIN_H, INFO_H, 0, 0, vorsicht), basis = GGenom.handgesetzt(0, PAIN_H, INFO_H, 0, 0, vorsicht);
        double[] fl = new double[n], fb = new double[n], dl = new double[n], db = new double[n]; int capL = 0, capB = 0, waL = 0, waB = 0; double stL = 0, stB = 0, koL = 0, koB = 0, mx = 0, my = 0;
        for (int i = 0; i < n; i++) {
            long s = seeds.applyAsLong(i);
            GLeben.Erg a = GLeben.leben(lern, welt, c, s, optLern, null), b = GLeben.leben(basis, welt, c, s, GLeben.Opt.INTAKT, null);
            fl[i] = a.fitness(); fb[i] = b.fitness(); dl[i] = a.dauer; db[i] = b.dauer; if (a.dauer >= GK.TMAX) capL++; if (b.dauer >= GK.TMAX) capB++;
            if (a.waechter) waL++; if (b.waechter) waB++; stL += a.stiche; stB += b.stiche; koL += a.kontakte; koB += b.kontakte; mx += a.mX; my += a.mY;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("welt", GK.WNAME[welt]); m.put("leben", n);
        m.put("medianLernend", med(fl)); m.put("medianOhneLernen", med(fb)); m.put("gewinn", med(fl) / med(fb) - 1.0);
        m.put("medianDauerLernend", med(dl)); m.put("medianDauerOhneLernen", med(db)); m.put("gewinnNurDauer", med(dl) / med(db) - 1.0);
        m.put("anteilGrenzeLernend", capL / (double) n); m.put("anteilGrenzeOhneLernen", capB / (double) n);
        m.put("mittelDauerLernend", GStat.mean(dl)); m.put("mittelDauerOhneLernen", GStat.mean(db));
        m.put("waechterAbschaltungenLernend", waL); m.put("waechterAbschaltungenOhneLernen", waB);
        m.put("stichJeLebenLernend", stL / n); m.put("stichJeLebenOhneLernen", stB / n); m.put("kontakteJeLebenLernend", koL / n); m.put("kontakteJeLebenOhneLernen", koB / n);
        m.put("mittleresMEndeX_lernend", mx / n); m.put("mittleresMEndeY_lernend", my / n);
        return m;
    }

    static List<GLauf.Spec> m2Specs() {
        List<GLauf.Spec> l = new ArrayList<>();
        for (int r = 0; r < M2_LAEUFE; r++) l.add(new GLauf.Spec(GK.W2, 1, 1, r, GK.SEED_M + 100 + r));
        return l;
    }

    /** M2: Verteilung der Genaenderung unter Drift (Endwert minus Startmedian), nur Bericht. */
    static Map<String, Object> m2Bericht(Path dir) throws Exception {
        double[][] dl = new double[GK.NG][M2_LAEUFE], fin = new double[GK.NG][M2_LAEUFE];
        int i = 0;
        for (GLauf.Spec s : m2Specs()) {
            Map<String, Object> m = Json.obj(Json.lies(Files.readString(dir.resolve(s.id() + ".json"), java.nio.charset.StandardCharsets.UTF_8)));
            List<Object> v = Json.liste(m.get("verlauf")), f = Json.liste(m.get("finale")), v0 = Json.liste(v.get(0));
            for (int k = 0; k < GK.NG; k++) { double e = ((Number) f.get(k)).doubleValue(); fin[k][i] = e; dl[k][i] = e - ((Number) v0.get(k)).doubleValue(); }
            i++;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("beschreibung", "Referenz: Verteilung unter Drift (W2, Kosten niedrig), " + M2_LAEUFE + " Laeufe. Aenderung = Mittel der letzten " + GK.LETZTE + " Generationen des Populationsmedians minus Median in Generation 1. Keine Bestehensschwelle; entscheidend ist der Unterschied Selektion gegen Drift.");
        for (int k = 0; k < GK.NG; k++) {
            double[] d = dl[k].clone(), f = fin[k].clone(); Arrays.sort(d); Arrays.sort(f);
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("aenderungMedian", GStat.median(d)); g.put("aenderungMin", d[0]); g.put("aenderungMax", d[d.length - 1]);
            g.put("endwertMedian", GStat.median(f)); g.put("endwertQ25", f[(int) Math.floor(0.25 * (f.length - 1))]); g.put("endwertQ75", f[(int) Math.ceil(0.75 * (f.length - 1))]);
            out.put(GK.GNAME[k], g);
        }
        return out;
    }

    public static int main(Path basis, String[] a) throws Exception {
        if (!GDef.pruefe(basis)) return 1;
        Path dir = basis.resolve(CACHE_REL);
        int rest = GLauf.haeppchen(basis, dir, m2Specs(), GLauf.maxArg(a, 4), GK.POP, GK.GENS);
        if (rest < 0) return 2;
        if (rest > 0) return 0;
        System.out.println("Machbarkeit: M2 (Drift-Referenz) fertig, rechne M1 und M3 ...");
        Map<String, Object> erg = new LinkedHashMap<>();
        erg.put("definitionSha256", GDef.SHA);
        Map<String, Object> m1 = new LinkedHashMap<>();
        Map<String, Object> w2 = m1Welt(GK.W2, M1_LEBEN), w4 = m1Welt(GK.W4, M1_LEBEN);
        boolean ok2 = (Double) w2.get("gewinn") >= M1_W2_MIN, ok4 = (Double) w4.get("gewinn") <= M1_W4_MAX;
        m1.put("W2", w2); m1.put("W4", w4); m1.put("W1_beschreibend", m1Welt(GK.W1, M1_LEBEN)); m1.put("W3_beschreibend", m1Welt(GK.W3, M1_LEBEN));
        m1.put("W2_mindestens20Prozent", ok2); m1.put("W4_hoechstens5Prozent", ok4); m1.put("bestanden", ok2 && ok4);
        erg.put("M1", m1);
        erg.put("M2_DriftReferenz", m2Bericht(dir));
        // M3: ein voller Lauf, allein auf einem Kern, ohne Live-Ansicht
        long t0 = System.nanoTime();
        GEvolution.lauf(GK.W2, 0, 1, GK.SEED_M + 500, GK.POP, GK.GENS, GLive.AUS);
        double sek = (System.nanoTime() - t0) / 1e9;
        int nLaeufe = GLauf.warteschlange().size(); int kerne = 11;
        Map<String, Object> m3 = new LinkedHashMap<>();
        m3.put("sekundenJeLauf", sek); m3.put("grenzeSekunden", M3_MAX_SEK); m3.put("bestanden", sek <= M3_MAX_SEK);
        m3.put("rechner", "Kerne " + Runtime.getRuntime().availableProcessors() + ", " + System.getProperty("os.name") + " " + System.getProperty("os.arch") + ", Java " + System.getProperty("java.version"));
        m3.put("hauptlaufLaeufe", nLaeufe); m3.put("schaetzungStundenBei11Kernen", sek * nLaeufe / kerne / 3600.0);
        m3.put("hinweis", "Hochrechnung: Sekunden je Lauf * Zahl der Laeufe / 11 Kerne, ohne Parallelverlust; auf dem Mac gilt der dort gemessene Wert.");
        erg.put("M3", m3);
        boolean ok = ok2 && ok4 && sek <= M3_MAX_SEK;
        erg.put("gesamt", ok ? "BESTANDEN (M1 und M3; M2 ist nur Referenz)" : "NICHT BESTANDEN");
        Path f = basis.resolve(ERG_REL); Files.createDirectories(f.getParent());
        Files.writeString(f, Json.schreibe(erg), java.nio.charset.StandardCharsets.UTF_8);
        System.out.printf("M1 W2: Gewinn %.1f %% (>= 20 %%: %s) | W4: %.1f %% (<= 5 %%: %s)%n", 100 * (Double) w2.get("gewinn"), ok2 ? "ja" : "NEIN", 100 * (Double) w4.get("gewinn"), ok4 ? "ja" : "NEIN");
        System.out.printf("M3: %.1f s je Lauf (<= 120 s: %s), Hauptlauf %d Laeufe, geschaetzt %.2f Std. bei 11 Kernen%n", sek, sek <= M3_MAX_SEK ? "ja" : "NEIN", nLaeufe, sek * nLaeufe / 11 / 3600.0);
        System.out.println("Machbarkeit gesamt: " + erg.get("gesamt") + "  (" + ERG_REL + ")");
        return 0;
    }
}
