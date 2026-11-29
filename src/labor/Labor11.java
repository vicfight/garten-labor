package labor;

import util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Haltepunkt 1, Version 1.1: genau ein Messlauf mit den eingefrorenen Kriterien (labor/v1.1/kriterien.json). */
public final class Labor11 {
    private Labor11() {}

    static final String ERF = "erfuellt", NERF = "nicht erfuellt", UNG = "ungueltig", NDEF = "nicht definiert";

    /** Messdaten eines Systems ueber alle Seeds. */
    static final class Sys {
        String name;
        List<Messung.SeedErgebnis> es = new ArrayList<>();
        double[] vk, bG, bV, reakt;
        int vl, vv, kl, kv;
        double qV, qK;
        boolean gueltig;
        Map<String, Object> agg;
    }

    static Sys messen(String name, long von, long bis, Messung.Konfig k, double nennerMin, boolean mitReaktion) {
        Sys s = new Sys();
        s.name = name;
        int n = (int) (bis - von + 1);
        for (long sd = von; sd <= bis; sd++) s.es.add(new Messung(k, name, sd).messe());
        List<Double> vk = new ArrayList<>();
        s.bG = new double[n]; s.bV = new double[n];
        for (int i = 0; i < n; i++) {
            Messung.SeedErgebnis e = s.es.get(i);
            s.bG[i] = e.breiteG; s.bV[i] = e.breiteV;
            if (e.vk != null) vk.add(e.vk);
            s.vl += e.versuchLaeufe; s.vv += e.versuchVerworfen; s.kl += e.kontrollLaeufe; s.kv += e.kontrollVerworfen;
        }
        s.vk = vk.stream().mapToDouble(Double::doubleValue).toArray();
        s.qV = 1 - s.vv / (double) Math.max(s.vl, 1);
        s.qK = 1 - s.kv / (double) Math.max(s.kl, 1);
        s.gueltig = Annahme.gueltig(s.qV, s.qK);
        if (mitReaktion) {
            s.reakt = new double[n];
            for (int i = 0; i < n; i++) s.reakt[i] = Kalibrierung.reaktion(name, von + i, nennerMin);
        }
        s.agg = LaborMain.aggregiere(name, s.es, k);
        s.agg.remove("reaktion");   // alte Definition (Handlungswechsel) gehoert zu 1.0
        return s;
    }

    static List<Double> liste(double[] x) { List<Double> l = new ArrayList<>(); for (double d : x) l.add(d); return l; }

    static Map<String, Object> ci(double[] x) {
        double[] b = Auswertung.bootstrap(x);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mittel", b[0]); m.put("untere", b[1]); m.put("obere", b[2]); m.put("n", x.length);
        return m;
    }

    static Map<String, Object> urteil(String id, String system, String name, String u, Boolean zahlen, String begruendung) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("system", system); m.put("kriterium", name); m.put("urteil", u);
        if (zahlen != null) m.put("zahlenlageErfuellt", zahlen);
        m.put("begruendung", begruendung);
        return m;
    }

    static String f(double d) { return Double.isNaN(d) ? "n.d." : String.format(Locale.ROOT, "%.3f", d); }

    static String mitGueltig(boolean gueltig, boolean ok) { return !gueltig ? UNG : ok ? ERF : NERF; }

    public static int main(Path basis) throws IOException {
        Path vdir = basis.resolve("labor/v1.1");
        Path krit = vdir.resolve("kriterien.json"), konf = vdir.resolve("konfig.json"), pruef = vdir.resolve("PRUEFSUMME.txt"), erg = vdir.resolve("ergebnis.json"), marker = vdir.resolve("LAUF_GESTARTET.txt");
        String kb = Files.readString(krit, StandardCharsets.UTF_8), cb = Files.readString(konf, StandardCharsets.UTF_8);
        String h1 = Json.sha256(kb.getBytes(StandardCharsets.UTF_8)), h2 = Json.sha256(cb.getBytes(StandardCharsets.UTF_8));
        if (!Files.exists(pruef)) { System.out.println("ABBRUCH: labor/v1.1/PRUEFSUMME.txt fehlt (Kriterien nicht eingefroren)."); return 2; }
        String soll = Files.readString(pruef);
        if (!soll.contains(h1) || !soll.contains(h2)) { System.out.println("ABBRUCH: Pruefsumme der Kriterien/Konfiguration stimmt nicht (nachtraeglich geaendert?)."); return 2; }
        if (Files.exists(erg)) { System.out.println("ABBRUCH: labor/v1.1/ergebnis.json existiert bereits; es gibt genau einen Messlauf."); return 2; }
        int starts = 1;
        if (Files.exists(marker)) starts = Files.readAllLines(marker).size() + 1;
        Files.writeString(marker, (Files.exists(marker) ? Files.readString(marker) : "") + "Start " + starts + ": " + Instant.now() + "\n");

        Map<String, Object> K = Json.obj(Json.lies(kb));
        Messung.Konfig k = Messung.Konfig.ausMap(Json.obj(Json.lies(cb)));
        Map<String, Object> sd = Json.obj(K.get("seeds"));
        long von = ((Number) sd.get("mess_von")).longValue(), bis = ((Number) sd.get("mess_bis")).longValue();
        double nm = ((Number) Json.obj(K.get("reaktionsstaerke")).get("nenner_min")).doubleValue();
        Map<String, Object> kr = Json.obj(K.get("kriterien")), ab = Json.obj(K.get("abgestuft"));

        List<String> abNamen = new ArrayList<>();
        for (String[] g : new String[][]{Refs.DURCHRUTSCHEN, Refs.TEILVERTEILUNG, Refs.VERZOEGERUNG, Refs.STOERUNG}) abNamen.addAll(Arrays.asList(g));
        Map<String, Sys> S = new LinkedHashMap<>();
        System.out.printf("%-20s %7s %7s %8s %8s %8s %8s%n", "System", "B_Gew", "B_Verl", "VK", "Reakt.", "A_Versuch", "A_Kontr.");
        for (String name : concat(Refs.NAMEN, abNamen.toArray(new String[0]))) {
            Sys s = messen(name, von, bis, k, nm, Arrays.asList(Refs.NAMEN).contains(name));
            S.put(name, s);
            System.out.printf(Locale.ROOT, "%-20s %7.2f %7.2f %8s %8s %8.3f %8.3f%s%n", name, Stats.mittel(s.bG), Stats.mittel(s.bV), s.vk.length == 0 ? "n.d." : f(Stats.mittel(s.vk)),
                    s.reakt == null ? "-" : f(Stats.mittel(s.reakt)), s.qV, s.qK, s.gueltig ? "" : "  UNGUELTIG");
        }

        List<Object> ur = new ArrayList<>();
        // RefFenster
        Sys F = S.get("RefFenster");
        Map<String, Object> kf = Json.obj(kr.get("RefFenster"));
        Map<String, Object> mb = Json.obj(kf.get("mindestbreite")), kt = Json.obj(kf.get("kontrast"));
        double anteil = F.vk.length / (double) F.es.size();
        ur.add(urteil("F1", "RefFenster", "Mindestbreite", mitGueltig(F.gueltig, anteil >= num(mb, "anteil_seeds_min")), null,
                "Anteil Seeds mit Breite Gewinner >= 3: " + f(anteil) + " (Soll >= " + num(mb, "anteil_seeds_min") + ")"));
        double vkF = F.vk.length == 0 ? Double.NaN : Stats.mittel(F.vk);
        String uF2 = !F.gueltig ? UNG : F.vk.length == 0 ? NDEF : vkF >= num(kt, "vk_min") ? ERF : NERF;
        ur.add(urteil("F2", "RefFenster", "Kontrast", uF2, null, "mittlerer VK " + f(vkF) + " (Soll >= " + num(kt, "vk_min") + ")"));
        // Spezialisten
        Sys Sp = S.get("RefSpezialisten");
        double bsp = Stats.mittel(Sp.bG), bmax = num(Json.obj(kr.get("RefSpezialisten")), "breite_gewinner_max");
        ur.add(urteil("S1", "RefSpezialisten", "Breite Gewinner", mitGueltig(Sp.gueltig, bsp <= bmax), null, "mittlere Breite Gewinner " + f(bsp) + " (Soll <= " + bmax + ")"));
        // Speicher
        Sys Sm = S.get("RefSpeicher");
        double vkM = Sm.vk.length == 0 ? Double.NaN : Stats.mittel(Sm.vk), vmax = num(Json.obj(kr.get("RefSpeicher")), "vk_max");
        String uM = !Sm.gueltig ? UNG : Sm.vk.length == 0 ? NDEF : vkM <= vmax ? ERF : NERF;
        ur.add(urteil("M1", "RefSpeicher", "Kontrast", uM, null, "mittlerer VK " + f(vkM) + " (Soll <= " + vmax + "); gueltige Seeds " + Sm.vk.length + "/" + Sm.es.size()));
        // Zufall
        Sys Z = S.get("RefZufall");
        double bz = Stats.mittel(Z.bG), bzmax = num(Json.obj(kr.get("RefZufall")), "breite_gewinner_max");
        ur.add(urteil("Z1", "RefZufall", "Breite Gewinner", mitGueltig(Z.gueltig, bz <= bzmax), null, "mittlere Breite Gewinner " + f(bz) + " (Soll <= " + bzmax + ")"));
        double rz = Stats.mittel(Z.reakt), rf = Stats.mittel(F.reakt);
        ur.add(urteil("Z2", "RefZufall", "Reaktionsstaerke", mitGueltig(Z.gueltig, rz >= rf), null, "Reaktionsstaerke RefZufall " + f(rz) + " vs. RefFenster " + f(rf) + " (Soll: >=)"));
        // Abgestuft a) Durchrutschen
        List<Object> da = Json.liste(Json.obj(ab.get("durchrutschen")).get("systeme"));
        double[][] stufen = new double[da.size()][];
        boolean gA = true;
        for (int i = 0; i < stufen.length; i++) { Sys s = S.get((String) da.get(i)); stufen[i] = s.vk.length == 0 ? new double[]{Double.NaN, Double.NaN, Double.NaN} : Auswertung.bootstrap(s.vk); gA &= s.gueltig; }
        boolean zA = Auswertung.monotonFallend(stufen);
        ur.add(urteil("A1", "Durchrutschen", "VK faellt monoton", gA ? (zA ? ERF : NERF) : UNG, zA, "mittlerer VK je Stufe " + Arrays.toString(Arrays.stream(stufen).map(x -> f(x[0])).toArray())));
        // b) Teilverteilung
        List<Object> tb = Json.liste(Json.obj(ab.get("teilverteilung")).get("systeme")), soll2 = Json.liste(Json.obj(ab.get("teilverteilung")).get("soll"));
        double[] mt = new double[tb.size()], sl = new double[tb.size()];
        boolean gB = true;
        for (int i = 0; i < mt.length; i++) { Sys s = S.get((String) tb.get(i)); mt[i] = Stats.mittel(s.bG); sl[i] = ((Number) soll2.get(i)).doubleValue(); gB &= s.gueltig; }
        boolean zB = Auswertung.sollGetroffen(mt, sl, num(Json.obj(ab.get("teilverteilung")), "toleranz"));
        ur.add(urteil("B1", "Teilverteilung", "Breite = gebaute Breite +- 0.5", gB ? (zB ? ERF : NERF) : UNG, zB, "gemessen " + Arrays.toString(Arrays.stream(mt).mapToObj(Labor11::f).toArray()) + ", Soll " + Arrays.toString(sl)));
        // c) / d)
        double[] fb = Auswertung.bootstrap(F.bG);
        for (String[] cd : new String[][]{{"verzoegerung", "C1", "Verzoegerte Weiterleitung"}, {"stoerung", "D1", "Stoeranfaellige Verbindungen"}}) {
            Sys v = S.get((String) Json.obj(ab.get(cd[0])).get("system"));
            double[] vb = Auswertung.bootstrap(v.bG);
            boolean z = Auswertung.sinktAberBleibt(vb, fb);
            ur.add(urteil(cd[1], cd[2], "Breite sinkt, bleibt > 0", (v.gueltig && F.gueltig) ? (z ? ERF : NERF) : UNG, z,
                    "Breite " + f(vb[0]) + " [" + f(vb[1]) + "; " + f(vb[2]) + "] vs. RefFenster " + f(fb[0]) + " [" + f(fb[1]) + "; " + f(fb[2]) + "]"));
        }
        boolean alle = true;
        for (Object o : ur) alle &= ERF.equals(Json.obj(o).get("urteil"));
        String gesamt = "HALTEPUNKT 1 (Version 1.1): " + (alle ? "BESTANDEN" : "NICHT BESTANDEN");

        List<Object> systeme = new ArrayList<>();
        for (Sys s : S.values()) {
            Map<String, Object> m = s.agg;
            m.put("vkBootstrap", s.vk.length == 0 ? null : ci(s.vk));
            m.put("breiteGewinnerBootstrap", ci(s.bG)); m.put("breiteVerliererBootstrap", ci(s.bV));
            m.put("reaktionsstaerke", s.reakt == null ? null : ci(s.reakt));
            Map<String, Object> an = new LinkedHashMap<>();
            an.put("versuch", quote(s.vl, s.vv)); an.put("kontrolle", quote(s.kl, s.kv));
            an.put("quoteVersuch", s.qV); an.put("quoteKontrolle", s.qK); an.put("gueltig", s.gueltig);
            m.put("annahme", an);
            m.put("gruppe", Arrays.asList(Refs.NAMEN).contains(s.name) ? "referenz" : "abgestuft");
            systeme.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("version", "1.1"); out.put("erstellt", Instant.now().toString()); out.put("stufe", "A - gemessen");
        out.put("seeds", von + ".." + bis); out.put("nSeeds", bis - von + 1);
        out.put("pruefsummeKriterien", h1); out.put("pruefsummeKonfig", h2);
        out.put("startsDesMesslaufs", starts);
        out.put("konfig", k.toMap());
        out.put("systeme", systeme);
        Map<String, Object> hp = new LinkedHashMap<>();
        hp.put("bestanden", alle); hp.put("gesamturteil", gesamt); hp.put("kriterien", ur);
        out.put("haltepunkt", hp);
        Files.writeString(erg, Json.schreibe(out), StandardCharsets.UTF_8);
        for (Object o : ur) { Map<String, Object> m = Json.obj(o); System.out.println("  [" + m.get("urteil") + "] " + m.get("system") + " / " + m.get("kriterium") + ": " + m.get("begruendung")); }
        System.out.println(gesamt);
        return alle ? 0 : 3;
    }

    static Map<String, Object> quote(int laeufe, int verworfen) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("laeufe", laeufe); m.put("verworfen", verworfen); m.put("angenommen", laeufe - verworfen);
        return m;
    }

    static double num(Map<String, Object> m, String key) { return ((Number) m.get(key)).doubleValue(); }

    static String[] concat(String[] a, String[] b) {
        String[] r = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }
}
