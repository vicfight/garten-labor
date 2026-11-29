package welt;

import java.lang.reflect.Field;
import java.util.*;

/** Alle Weltparameter. Oeffentliche Felder werden (alphabetisch) in config.json geschrieben. */
public final class Config {
    public int groesse = 16;
    public int nPflanzen = 10;
    public int nLampen = 5;
    public int nHindernisse = 14;
    public int nVogel = 1;
    public int sichtTakte = 3;      // Takte, in denen ein Hinweisreiz sichtbar ist
    public int wirkTakte = 20;      // Takte, in denen ein Hinweis die Regeln aendert
    public double wachstum = 0.012; // mittleres Bedarfswachstum je Takt
    public double vogelBew = 0.6;
    public double pHinweis = 0.02;
    public double hinweisStaerke = 1.0;
    public double flackerP = 0.03;
    public double schwelleGelb = 0.4;
    public double schwelleBraun = 0.75;
    public String kopplung = "lokal"; // lokal | verteilt | situativ
    public boolean festePosition = false; // true: Gehen bewegt nicht (Messlabor)

    private static List<Field> felder() {
        List<Field> l = new ArrayList<>(Arrays.asList(Config.class.getFields()));
        l.sort(Comparator.comparing(Field::getName));
        return l;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        try { for (Field f : felder()) m.put(f.getName(), f.get(this)); } catch (IllegalAccessException e) { throw new RuntimeException(e); }
        return m;
    }

    public static Config ausMap(Map<String, Object> m) {
        Config c = new Config();
        try {
            for (Field f : felder()) {
                if (!m.containsKey(f.getName())) continue;
                Object v = m.get(f.getName());
                if (f.getType() == int.class) f.setInt(c, ((Number) v).intValue());
                else if (f.getType() == double.class) f.setDouble(c, ((Number) v).doubleValue());
                else if (f.getType() == boolean.class) f.setBoolean(c, (Boolean) v);
                else f.set(c, v);
            }
        } catch (IllegalAccessException e) { throw new RuntimeException(e); }
        return c;
    }
}
