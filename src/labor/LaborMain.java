package labor;

import util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Haltepunkt 1: Messung aller Referenzsysteme ueber mehrere Seeds, Kriterienpruefung, labor/ergebnis.json. */
public final class LaborMain {
    private LaborMain() {}

    static double mw(List<Double> l) {
        double s = 0; int n = 0;
        for (double d : l) if (!Double.isNaN(d)) { s += d; n++; }
        return n == 0 ? Double.NaN : s / n;
    }

    public static int main(Path basis, int seeds) throws IOException {
        Path ldir = basis.resolve("labor");
        Messung.Konfig k = Files.exists(ldir.resolve("konfig.json"))
                ? Messung.Konfig.ausMap(Json.obj(Json.lies(Files.readString(ldir.resolve("konfig.json")))))
                : new Messung.Konfig();
        Map<String, Object> krit = Json.obj(Json.lies(Files.readString(ldir.resolve("kriterien.json"))));
        List<Object> systeme = new ArrayList<>();
        Map<String, Map<String, Object>> agg = new LinkedHashMap<>();
        System.out.printf("%-16s %6s %8s %8s %8s %8s %8s%n", "System", "gueltig", "B_Gew", "B_Verl", "VK", "Reakt.", "verworfen");
        for (String name : Refs.NAMEN) {
            List<Messung.SeedErgebnis> es = new ArrayList<>();
            for (int s = 1; s <= seeds; s++) es.add(new Messung(k, name, s).messe());
            Map<String, Object> m = aggregiere(name, es, k);
            systeme.add(m);
            agg.put(name, m);
            System.out.printf("%-16s %3d/%-3d %8.2f %8.2f %8s %8.2f %8s%n", name, ((Number) m.get("gueltigeSeeds")).intValue(), seeds,
                    ((Number) m.get("breiteGewinner")).doubleValue(), ((Number) m.get("breiteVerlierer")).doubleValue(),
                    m.get("vkMittel") == null ? "n.d." : String.format("%.2f", ((Number) m.get("vkMittel")).doubleValue()),
                    ((Number) m.get("reaktion")).doubleValue(), verworfenText(m));
        }
        List<Object> kr = new ArrayList<>();
        boolean alle = true;
        for (String name : Refs.NAMEN) {
            Map<String, Object> m = agg.get(name), c = Json.obj(krit.get(name));
            boolean ok;
            String grund;
            Double vk = m.get("vkMittel") == null ? null : ((Number) m.get("vkMittel")).doubleValue();
            int gueltig = ((Number) m.get("gueltigeSeeds")).intValue();
            switch (name) {
                case "RefFenster" -> {
                    double vmin = ((Number) c.get("vk_min")).doubleValue(), anteil = ((Number) c.get("gueltige_seeds_min_anteil")).doubleValue();
                    ok = vk != null && vk >= vmin && gueltig >= anteil * seeds;
                    grund = String.format("VK=%s (Soll >= %.2f), gueltige Seeds %d/%d (Soll >= %.0f%%)", vk == null ? "n.d." : String.format("%.3f", vk), vmin, gueltig, seeds, anteil * 100);
                }
                case "RefSpezialisten", "RefSpeicher" -> {
                    double vmax = ((Number) c.get("vk_max")).doubleValue();
                    ok = vk == null || vk <= vmax;
                    grund = String.format("VK=%s (Soll <= %.2f oder nicht definiert), gueltige Seeds %d/%d, mittlere Breite Gewinner %.2f", vk == null ? "n.d." : String.format("%.3f", vk), vmax, gueltig, seeds, ((Number) m.get("breiteGewinner")).doubleValue());
                }
                default -> {
                    double bmax = ((Number) c.get("breite_gewinner_max")).doubleValue(), rmin = ((Number) c.get("reaktion_min")).doubleValue();
                    double b = ((Number) m.get("breiteGewinner")).doubleValue(), r = ((Number) m.get("reaktion")).doubleValue();
                    ok = b <= bmax && r >= rmin;
                    grund = String.format("mittlere Breite Gewinner %.2f (Soll <= %.1f), Reaktionsstaerke %.2f (Soll >= %.2f)", b, bmax, r, rmin);
                }
            }
            alle &= ok;
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("system", name); e.put("erfuellt", ok); e.put("begruendung", grund);
            kr.add(e);
            System.out.println((ok ? "  [erfuellt]       " : "  [NICHT erfuellt] ") + name + ": " + grund);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("erstellt", Instant.now().toString());
        out.put("stufe", "A - gemessen");
        out.put("seeds", seeds);
        out.put("konfig", k.toMap());
        out.put("systeme", systeme);
        Map<String, Object> hp = new LinkedHashMap<>();
        hp.put("bestanden", alle); hp.put("kriterien", kr);
        out.put("haltepunkt", hp);
        Files.createDirectories(ldir);
        Files.writeString(ldir.resolve("ergebnis.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(alle ? "HALTEPUNKT 1: BESTANDEN" : "HALTEPUNKT 1: NICHT BESTANDEN");
        return alle ? 0 : 3;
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
