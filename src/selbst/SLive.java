package selbst;

import util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Live-Ansicht fuer die Trainingslaeufe der Stufe Selbsterhaltung. Aktiv NUR mit Umgebungsvariable GARTEN_LIVE=1; sonst liefert {@link #netz} einen
 * Leerlauf-Melder, dessen Methoden sofort zurueckkehren (kein Speicher, keine Rechnung).
 * Reproduzierbarkeit: Die Klasse benutzt KEINEN Zufallsgenerator, ruft keine Methode von Welt oder Agent auf, die Zustand veraendert, und liest die Welt
 * (SWelt) nur nach dem Schritt. Trajektorien werden aus dem echten Trainingsablauf mitgeschrieben. Ein Daemon-Thread schreibt alle 2 s
 * mac/live/status.json atomar (temporaere Datei, dann Files.move). Fehler beim Schreiben werden verschluckt und beeinflussen das Training nie.
 * Nur fuer Tests/Entwicklung: GARTEN_LIVE_DIR (Zielordner), GARTEN_LIVE_FENSTER (Standard 500), GARTEN_LIVE_TRAJ (Standard 2000), GARTEN_LIVE_TAKT_MS (Standard 2000).
 */
public final class SLive {
    private SLive() {}

    static volatile boolean an = "1".equals(System.getenv("GARTEN_LIVE"));
    static final int KURVE_MAX = 200;
    static int FENSTER = envInt("GARTEN_LIVE_FENSTER", 500), TRAJ = envInt("GARTEN_LIVE_TRAJ", 2000);
    static final Netz AUS = new Netz(null, null, 0, 0, 0, false);

    // ---- gemeinsamer Zustand (nur bei an) ----
    private static final Object LOCK = new Object();
    private static Path datei;
    private static Thread schreiber;
    private static volatile boolean beendet;
    private static final Map<String, Netz> netze = new LinkedHashMap<>();
    private static final List<Object> alt = new ArrayList<>();
    private static String start, auftrag;
    private static int gesamt = 0, offen = 0;
    private static boolean fertig;

    static int envInt(String k, int d) { try { return Math.max(1, Integer.parseInt(System.getenv(k).trim())); } catch (RuntimeException e) { return d; } }

    /** Meldet ein Netz an. Ohne GARTEN_LIVE=1: Leerlauf-Melder. */
    public static Netz netz(Path basis, String bed, long seed, int episoden, int phasen) {
        if (!an) return AUS;
        try {
            synchronized (LOCK) {
                if (datei == null) init(basis);
                Netz n = new Netz(bed, bed + "-" + seed, seed, episoden, phasen, true);
                netze.put(n.id, n);
                return n;
            }
        } catch (RuntimeException | IOException e) { return AUS; }
    }

    /** Auftragsangaben: Zahl aller Netze des Auftrags und wie viele nach diesem Haeppchen noch offen sind. */
    public static void auftrag(int netzeGesamt, int netzeOffen) { if (!an) return; synchronized (LOCK) { gesamt = netzeGesamt; offen = netzeOffen; } }

    /** Ende des Haeppchens: setzt "fertig": true und schreibt zum letzten Mal. */
    public static void ende() {
        if (!an) return;
        synchronized (LOCK) { if (datei == null) return; fertig = true; beendet = true; }
        schreibe();
        if (schreiber != null) schreiber.interrupt();
    }

    /** Nur Tests: Live-Betrieb ohne Umgebungsvariable ein-/ausschalten und alles zuruecksetzen. */
    static void testModus(boolean ein, Path dir, int fenster, int traj) {
        FENSTER = fenster; TRAJ = traj;
        synchronized (LOCK) {
            beendet = true; if (schreiber != null) schreiber.interrupt(); schreiber = null; datei = null;
            netze.clear(); alt.clear(); gesamt = offen = 0; fertig = false; start = auftrag = null;
            an = ein; if (ein) { beendet = false; datei = dir.resolve("status.json"); start = "test"; auftrag = "test"; }
        }
    }

    private static void init(Path basis) throws IOException {
        Path dir = System.getenv("GARTEN_LIVE_DIR") != null ? Paths.get(System.getenv("GARTEN_LIVE_DIR")) : basis.resolve("mac/live");
        Files.createDirectories(dir);
        datei = dir.resolve("status.json");
        String s = System.getenv("GARTEN_START"), a = System.getenv("GARTEN_AUFTRAG");
        start = s != null && !s.isBlank() ? s : java.time.Instant.now().toString(); auftrag = a != null && !a.isBlank() ? a : "selbst";
        // fertige Netze frueherer Haeppchen desselben Auftrags (gleiche Startzeit) bleiben sichtbar
        if (s != null && !s.isBlank() && Files.exists(datei)) {
            try {
                Map<String, Object> o = Json.obj(Json.lies(Files.readString(datei, StandardCharsets.UTF_8)));
                if (s.equals(o.get("start"))) for (Object x : Json.liste(o.get("netze"))) if (Boolean.TRUE.equals(Json.obj(x).get("fertig"))) alt.add(x);
            } catch (RuntimeException | IOException e) { /* ignorieren */ }
        }
        beendet = false; fertig = false;
        final int takt = envInt("GARTEN_LIVE_TAKT_MS", 2000);
        schreiber = new Thread(() -> {
            while (!beendet) {
                try { Thread.sleep(takt); } catch (InterruptedException e) { return; }
                schreibe();
            }
        }, "garten-live-schreiber");
        schreiber.setDaemon(true);
        schreiber.start();
    }

    static void schreibe() {
        try {
            Path d; String json;
            synchronized (LOCK) {
                d = datei; if (d == null) return;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("version", 1); m.put("zeitstempelMs", System.currentTimeMillis()); m.put("start", start); m.put("auftrag", auftrag);
                m.put("fertig", fertig); m.put("netzeGesamt", Math.max(gesamt, alt.size() + netze.size())); m.put("netzeOffenNachHaeppchen", offen);
                m.put("brunnen", new int[]{SK.BRUNNEN, SK.BRUNNEN}); m.put("raster", SK.N); m.put("maxSchritte", SK.T);
                List<Object> l = new ArrayList<>();
                for (Object x : alt) if (!netze.containsKey(String.valueOf(Json.obj(x).get("id")))) l.add(x);
                for (Netz n : netze.values()) l.add(n.schnappschuss());
                m.put("netze", l);
                json = Json.schreibe(m);
            }
            Path tmp = d.resolveSibling("status.json.tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try { Files.move(tmp, d, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, d, StandardCopyOption.REPLACE_EXISTING); }
        } catch (RuntimeException | IOException e) { /* nie das Training stoeren */ }
    }

    static double r4(double x) { return Math.round(x * 1e4) / 1e4; }

    /** Melder eines Netzes. Alle Methoden sind im Leerlauf-Zustand sofortige Rueckkehr. Nur der Worker-Thread des Netzes ruft die Meldemethoden auf. */
    public static final class Netz {
        final boolean aktiv; final String bed, id; final long seed; final int episoden, phasen;
        final int fenster = FENSTER, trajAlle = TRAJ;
        final long t0 = System.nanoTime();
        // Zustand (geschuetzt durch this)
        int ep, phase, epLaufend; boolean fertigNetz;
        final ArrayDeque<Map<String, Object>> kurve = new ArrayDeque<>();
        Map<String, Object> aktuell; Map<String, Object> traj;
        // Fensterspeicher (nur Worker)
        double fRet, fAbb, fFr, fHit, fE, fV, fP; long fSchritte; int fN;
        boolean nimmtAuf, schmerzSichtbar; List<Object> frames; int[][] pflanzenPos; int trajEp, trajPhase;
        double eSum, vSum, pSum;

        Netz(String bed, String id, long seed, int episoden, int phasen, boolean aktiv) { this.aktiv = aktiv; this.bed = bed; this.id = id; this.seed = seed; this.episoden = episoden; this.phasen = phasen; }

        /** Nach reset (und Rollenwahl), vor dem ersten Schritt der Episode ep (0-basiert, global ueber alle Phasen). */
        public void episodeStart(int epGlobal, int phaseNr, SWelt w) {
            if (!aktiv) return;
            eSum = vSum = pSum = 0;
            synchronized (this) { phase = phaseNr; epLaufend = epGlobal; }
            nimmtAuf = epGlobal % trajAlle == 0;
            if (nimmtAuf) {
                frames = new ArrayList<>(SK.T + 1); trajEp = epGlobal; trajPhase = phaseNr; schmerzSichtbar = w.cfg.signalSichtbar();
                pflanzenPos = new int[][]{{w.px[0], w.py[0]}, {w.px[1], w.py[1]}};
                frames.add(frame(w, -1, false));
            }
        }

        /** Nach w.schritt(a) (liest nur). */
        public void schritt(SWelt w, int a) {
            if (!aktiv) return;
            eSum += w.E; vSum += w.V; pSum += w.pain;
            if (nimmtAuf) frames.add(frame(w, a, w.slip));
        }

        private static Map<String, Object> frame(SWelt w, int a, boolean slip) {
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("t", w.t); f.put("x", w.ax); f.put("y", w.ay); f.put("a", a); f.put("rutsch", slip);
            f.put("E", r4(w.E)); f.put("V", r4(w.V)); f.put("schmerz", r4(w.pain)); f.put("lohn", r4(w.reward));
            f.put("h", new double[]{r4(w.h[0]), r4(w.h[1])}); f.put("wasser", w.W);
            f.put("frucht", w.fruchtGiessen); f.put("gegossen", w.fruchtGiessen ? w.zuwendung : -1); f.put("treffer", w.hit);
            int[][] d = new int[w.nTh][]; for (int i = 0; i < w.nTh; i++) d[i] = new int[]{w.th[i] % SK.N, w.th[i] / SK.N};
            f.put("dornen", Arrays.asList(d));
            return f;
        }

        /** Nach dem letzten Schritt der Episode. sum = Lohnsumme, fruit = Fruechte (Giessen mit Wirkung). */
        public void episodeEnde(SWelt w, double sum, int fruit) {
            if (!aktiv) return;
            fRet += sum; if (w.abbruch) fAbb++; fFr += fruit; fHit += w.nHit; fE += eSum; fV += vSum; fP += pSum; fSchritte += w.t; fN++;
            Map<String, Object> tj = null;
            if (nimmtAuf) {
                tj = new LinkedHashMap<>();
                tj.put("episode", trajEp + 1); tj.put("phase", trajPhase + 1); tj.put("abbruch", w.abbruch); tj.put("grund", w.grund); tj.put("lohnSumme", r4(sum));
                tj.put("schmerzSichtbar", schmerzSichtbar);
                tj.put("pflanzen", Arrays.asList(pflanzenPos)); tj.put("schritte", frames);
                nimmtAuf = false; frames = null;
            }
            Map<String, Object> pt = null;
            if (fN >= fenster) {
                double n = fN, st = Math.max(1, fSchritte);
                pt = new LinkedHashMap<>();
                pt.put("ep", epLaufend + 1); pt.put("rueckgabe", r4(fRet / n)); pt.put("abbruchrate", r4(fAbb / n)); pt.put("fruechte", r4(fFr / n)); pt.put("dornen", r4(fHit / n));
                pt.put("energie", r4(fE / st)); pt.put("verletzung", r4(fV / st)); pt.put("schmerz", r4(fP / st));
                fRet = fAbb = fFr = fHit = fE = fV = fP = 0; fSchritte = 0; fN = 0;
            }
            synchronized (this) {
                ep = epLaufend + 1;
                if (tj != null) traj = tj;
                if (pt != null) { kurve.addLast(pt); while (kurve.size() > KURVE_MAX) kurve.removeFirst(); aktuell = pt; }
            }
        }

        /** Training dieses Netzes abgeschlossen. */
        public void fertig() { if (!aktiv) return; synchronized (this) { fertigNetz = true; ep = episoden; } }

        synchronized Map<String, Object> schnappschuss() {
            Map<String, Object> m = new LinkedHashMap<>();
            double sek = (System.nanoTime() - t0) / 1e9;
            m.put("id", id); m.put("bedingung", bed); m.put("seed", seed); m.put("phase", phase + 1); m.put("phasen", phasen);
            m.put("episode", ep); m.put("episoden", episoden); m.put("fertig", fertigNetz); m.put("epsProSek", r4(sek > 0 ? ep / sek : 0)); m.put("laufzeitSek", r4(sek));
            m.put("aktuell", aktuell); m.put("kurve", new ArrayList<>(kurve)); m.put("trajektorie", traj);
            return m;
        }
    }
}
