package labor;

import util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Hilfsfunktionen der Aggregation (Version 1.0 wurde mit diesem Code und Commit 41f9642 gemessen; siehe labor/v1.0/). Der Messlauf 1.1 steht in {@link Labor11}. */
public final class LaborMain {
    private LaborMain() {}

    static double mw(List<Double> l) {
        double s = 0; int n = 0;
        for (double d : l) if (!Double.isNaN(d)) { s += d; n++; }
        return n == 0 ? Double.NaN : s / n;
    }

    private static String verworfenText(Map<String, Object> m) {
        Map<String, Object> v = Json.obj(m.get("verworfen"));
        int ges = 0, lf = 0;
        for (String key : new String[]{"dosis", "zufall", "andererTyp", "entfernen", "wiederherstellen"}) {
            Map<String, Object> e = Json.obj(v.get(key));
            ges += ((Number) e.get("verworfen")).intValue(); lf += ((Number) e.get("laeufe")).intValue();
        }
        return ges + "/" + lf;
    }

    static List<Double> col(List<Messung.SeedErgebnis> es, java.util.function.ToDoubleFunction<Messung.SeedErgebnis> f) {
        List<Double> l = new ArrayList<>();
        for (Messung.SeedErgebnis e : es) l.add(f.applyAsDouble(e));
        return l;
    }

    static List<Double> arr(List<Messung.SeedErgebnis> es, int i, java.util.function.Function<Messung.SeedErgebnis, double[]> f) {
        List<Double> l = new ArrayList<>();
        for (Messung.SeedErgebnis e : es) l.add(f.apply(e)[i]);
        return l;
    }

    static Map<String, Object> aggregiere(String name, List<Messung.SeedErgebnis> es, Messung.Konfig k) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        List<Double> vks = new ArrayList<>();
        List<Object> proSeed = new ArrayList<>();
        for (Messung.SeedErgebnis e : es) {
            if (e.vk != null) vks.add(e.vk);
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("seed", e.seed); s.put("breiteGewinner", e.breiteG); s.put("breiteVerlierer", e.breiteV); s.put("vk", e.vk);
            s.put("gewinnerSignifikant", e.sigG); s.put("verliererSignifikant", e.sigV);
            s.put("trialsMitGewinner", e.mitGewinner); s.put("trialsOhneGewinner", e.ohneGewinner);
            proSeed.add(s);
        }
        double[] vka = vks.stream().mapToDouble(Double::doubleValue).toArray();
        m.put("gueltigeSeeds", vks.size());
        m.put("vkMittel", vks.isEmpty() ? null : Stats.mittel(vka));
        m.put("vkSd", vks.isEmpty() ? null : Stats.sd(vka));
        m.put("breiteGewinner", mw(col(es, e -> e.breiteG)));
        m.put("breiteVerlierer", mw(col(es, e -> e.breiteV)));
        m.put("reaktion", mw(col(es, e -> e.reaktion)));
        double[] rg = new double[5], rv = new double[5], cz = new double[5], ca = new double[5], sg = new double[5], sv = new double[5];
        for (int u = 0; u < 5; u++) {
            final int uu = u;
            rg[u] = mw(arr(es, u, e -> e.rateG)); rv[u] = mw(arr(es, u, e -> e.rateV));
            cz[u] = mw(arr(es, u, e -> e.ctrlZufall)); ca[u] = mw(arr(es, u, e -> e.ctrlAnderer));
            double a = 0, b = 0;
            for (Messung.SeedErgebnis e : es) { if (e.sigG[uu]) a++; if (e.sigV[uu]) b++; }
            sg[u] = a / es.size(); sv[u] = b / es.size();
        }
        Map<String, Object> vw = new LinkedHashMap<>();
        vw.put("namen", new String[]{"Sofortreaktion", "verzoegerte Nutzung", "Umweg", "Wette", "Revision"});
        vw.put("gewinnerRate", rg); vw.put("verliererRate", rv);
        vw.put("kontrolleZufallsrichtung", cz); vw.put("kontrolleAndererTyp", ca);
        vw.put("gewinnerSignifikantAnteil", sg); vw.put("verliererSignifikantAnteil", sv);
        m.put("verwendungen", vw);
        double[] dg = new double[k.dosen.length], dv = new double[k.dosen.length];
        for (int d = 0; d < dg.length; d++) { dg[d] = mw(arr(es, d, e -> e.doseG)); dv[d] = mw(arr(es, d, e -> e.doseV)); }
        Map<String, Object> ds = new LinkedHashMap<>();
        ds.put("alpha", k.dosen); ds.put("gewinner", dg); ds.put("verlierer", dv);
        m.put("dosiskurve", ds);
        Map<String, Object> kt = new LinkedHashMap<>();
        kt.put("typFolgtImplantiert", mw(col(es, e -> e.typImpl)));
        kt.put("typFolgtOriginal", mw(col(es, e -> e.typOrig)));
        kt.put("typFolgtBasis", mw(col(es, e -> e.typBasis)));
        kt.put("mitHinweisRate", mw(col(es, e -> e.mitRate)));
        kt.put("entferntRate", mw(col(es, e -> e.entfRate)));
        kt.put("wiederhergestelltRate", mw(col(es, e -> e.wiedRate)));
        m.put("kontrollen", kt);
        Map<String, Object> vd = new LinkedHashMap<>();
        String[] kn = {"dosis", "zufall", "andererTyp", "entfernen", "wiederherstellen"};
        for (int i = 0; i < 5; i++) {
            int v = 0, l = 0;
            for (Messung.SeedErgebnis e : es) { v += e.verworfen[i]; l += e.laeufe[i]; }
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("verworfen", v); x.put("laeufe", l);
            vd.put(kn[i], x);
        }
        m.put("verworfen", vd);
        m.put("natuerlichkeitsGrenze", k.natGrenze);
        int tr = 0, mg = 0, og = 0, eg = 0;
        for (Messung.SeedErgebnis e : es) { tr += e.trialsGesamt; mg += e.mitGewinner; og += e.ohneGewinner; eg += e.ersterGewinnt; }
        Map<String, Object> va = new LinkedHashMap<>();
        va.put("trials", tr); va.put("mitGewinner", mg); va.put("ohneGewinner", og);
        va.put("anteilErsterReizGewinnt", mg == 0 ? null : (double) eg / mg);
        m.put("verfahrenA", va);
        m.put("proSeed", proSeed);
        return m;
    }
}
