package genesis;

import util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;

/**
 * Live-Ansicht GENESIS-1. Aktiv NUR mit GARTEN_LIVE=1; sonst liefert {@link #lauf} einen Leerlauf-Melder (kein Speicher, keine Rechnung).
 * Reproduzierbarkeit: kein Zufallsgenerator, kein Zugriff auf Zustand der Evolution; die Kino-Aufnahme ist eine neue, unabhaengige Nachrechnung
 * eines Lebens der besten Kopie (reine Funktion). Ein Daemon-Thread schreibt alle 2 s mac/live/status.json atomar. Fehler werden verschluckt.
 * Nur fuer Tests: GARTEN_LIVE_DIR, GARTEN_LIVE_TAKT_MS.
 */
public final class GLive {
    private GLive() {}

    static volatile boolean an = "1".equals(System.getenv("GARTEN_LIVE"));
    static final int KINO_ALLE = 10;
    static final Lauf AUS = new Lauf(null, null, 0, 0, 0, 0, 0, false);
    private static final Object LOCK = new Object();
    private static Path datei; private static Thread schreiber; private static volatile boolean beendet;
    private static final Map<String, Lauf> laeufe = new LinkedHashMap<>();
    private static String start, auftrag; private static int gesamt, offen; private static boolean fertig;

    static int envInt(String k, int d) { try { return Math.max(1, Integer.parseInt(System.getenv(k).trim())); } catch (RuntimeException e) { return d; } }

    public static boolean aktiv() { return an; }

    public static Lauf lauf(Path basis, String id, int welt, int modus, int kosten, long seed, int gens) {
        if (!an) return AUS;
        try {
            synchronized (LOCK) {
                if (datei == null) init(basis);
                Lauf l = new Lauf(id, id, welt, modus, kosten, seed, gens, true);
                laeufe.put(id, l); return l;
            }
        } catch (RuntimeException | IOException e) { return AUS; }
    }

    public static void auftrag(int g, int o) { if (!an) return; synchronized (LOCK) { gesamt = g; offen = o; } }

    public static void ende() {
        if (!an) return;
        synchronized (LOCK) { if (datei == null) return; fertig = true; beendet = true; }
        schreibe(); if (schreiber != null) schreiber.interrupt();
    }

    static void testModus(boolean ein, Path dir) {
        synchronized (LOCK) {
            beendet = true; if (schreiber != null) schreiber.interrupt(); schreiber = null; datei = null; laeufe.clear(); gesamt = offen = 0; fertig = false; start = auftrag = null;
            an = ein; if (ein) { beendet = false; datei = dir.resolve("status.json"); start = "test"; auftrag = "genesis test"; }
        }
    }

    private static void init(Path basis) throws IOException {
        Path dir = System.getenv("GARTEN_LIVE_DIR") != null ? Paths.get(System.getenv("GARTEN_LIVE_DIR")) : basis.resolve("mac/live");
        Files.createDirectories(dir); datei = dir.resolve("status.json");
        String s = System.getenv("GARTEN_START"), a = System.getenv("GARTEN_AUFTRAG");
        start = s != null && !s.isBlank() ? s : java.time.Instant.now().toString(); auftrag = a != null && !a.isBlank() ? a : "genesis";
        beendet = false; fertig = false;
        final int takt = envInt("GARTEN_LIVE_TAKT_MS", 2000);
        schreiber = new Thread(() -> { while (!beendet) { try { Thread.sleep(takt); } catch (InterruptedException e) { return; } schreibe(); } }, "genesis-live-schreiber");
        schreiber.setDaemon(true); schreiber.start();
    }

    static void schreibe() {
        try {
            Path d; String json;
            synchronized (LOCK) {
                d = datei; if (d == null) return;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("version", 2); m.put("genesis", true); m.put("zeitstempelMs", System.currentTimeMillis()); m.put("start", start); m.put("auftrag", auftrag); m.put("fertig", fertig);
                m.put("netzeGesamt", Math.max(gesamt, laeufe.size())); m.put("netzeOffenNachHaeppchen", offen); m.put("raster", GK.N); m.put("maxSchritte", GK.TMAX); m.put("generationen", GK.GENS);
                List<Object> l = new ArrayList<>(); for (Lauf x : laeufe.values()) l.add(x.schnappschuss()); m.put("laeufe", l);
                json = Json.schreibe(m);
            }
            Path tmp = d.resolveSibling("status.json.tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try { Files.move(tmp, d, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); } catch (AtomicMoveNotSupportedException e) { Files.move(tmp, d, StandardCopyOption.REPLACE_EXISTING); }
        } catch (RuntimeException | IOException e) { /* nie den Lauf stoeren */ }
    }

    /** Melder eines Evolutionslaufs. Im Leerlauf-Zustand sofortige Rueckkehr. */
    public static final class Lauf {
        final boolean aktiv; final String id, name; final int welt, modus, kosten, gens; final long seed;
        int gen; boolean fertigLauf; final List<double[]> verlauf = new ArrayList<>(); Map<String, Object> kino;
        Lauf(String id, String name, int welt, int modus, int kosten, long seed, int gens, boolean aktiv) { this.aktiv = aktiv; this.id = id; this.name = name; this.welt = welt; this.modus = modus; this.kosten = kosten; this.seed = seed; this.gens = gens; }

        public boolean aktiv() { return aktiv; }
        /** Werte einer Generation: Median je Gen (5), mittlere Fitness, mittlere Lebensdauer. */
        public void gen(int g, double[] med, double fit, double dauer) {
            if (!aktiv) return;
            double[] z = new double[GK.NG + 2]; System.arraycopy(med, 0, z, 0, GK.NG); z[GK.NG] = fit; z[GK.NG + 1] = dauer;
            synchronized (this) { verlauf.add(z); gen = g + 1; }
        }
        /** Kino-Aufnahme (Nachrechnung eines Lebens des besten Individuums der Generation g). */
        public void kino(int g, Supplier<GLeben.Rek> aufnahme) {
            if (!aktiv || !(g % KINO_ALLE == KINO_ALLE - 1 || g == gens - 1)) return;
            GLeben.Rek r = aufnahme.get();
            Map<String, Object> k = new LinkedHashMap<>(); k.put("generation", g + 1); k.put("pflanzen", r.pflanzen); k.put("schritte", r.frames);
            synchronized (this) { kino = k; }
        }
        public void fertig() { if (!aktiv) return; synchronized (this) { fertigLauf = true; gen = gens; } }

        synchronized Map<String, Object> schnappschuss() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id); m.put("welt", GK.WNAME[welt]); m.put("modus", GK.MODUS[modus]); m.put("kosten", GK.KNAME[kosten]); m.put("seed", seed);
            m.put("generation", gen); m.put("generationen", gens); m.put("fertig", fertigLauf); m.put("verlauf", new ArrayList<>(verlauf)); m.put("kino", kino);
            return m;
        }
    }
}
