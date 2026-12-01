package genesis;

import util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Hauptlauf: alle Bedingungen, je 24 Laeufe; Cache je Lauf (atomar), Haeppchen mit --max N, Wiederaufnahme. */
public final class GLauf {
    private GLauf() {}

    public static final String CACHE_REL = "selbst/genesis/cache";

    /** Ein Lauf der Warteschlange. */
    public static final class Spec {
        final int welt, modus, kosten, r; final long seed;
        Spec(int welt, int modus, int kosten, int r, long seed) { this.welt = welt; this.modus = modus; this.kosten = kosten; this.r = r; this.seed = seed; }
        String id() { return GEvolution.id(welt, modus, kosten, seed); }
    }

    /** Alle Bedingungszellen des Hauptlaufs: 5 Welten x (Selektion, Drift) x 3 Kostenstufen sowie "ohne Gedaechtnis" (W1-W4, Kosten niedrig). */
    public static List<int[]> zellen() {
        List<int[]> z = new ArrayList<>();
        for (int w = 0; w < GK.NWELT; w++) for (int m = 0; m < 2; m++) for (int k = 0; k < 3; k++) z.add(new int[]{w, m, k});
        for (int w = 1; w < GK.NWELT; w++) z.add(new int[]{w, 2, 1});
        return z;
    }

    /** Warteschlange: nach Laufnummer r geordnet (jede Zelle bekommt frueh erste Laeufe). */
    public static List<Spec> warteschlange() {
        List<Spec> l = new ArrayList<>(); List<int[]> z = zellen();
        for (int r = 0; r < GK.LAEUFE; r++) for (int[] c : z) l.add(new Spec(c[0], c[1], c[2], r, GK.laufSeed(c[0], c[1], c[2], r)));
        return l;
    }

    static int maxArg(String[] a, int def) { for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) return Integer.parseInt(a[i + 1]); return def; }

    static void schreibeAtomar(Path f, String json) throws IOException {
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp"); Files.writeString(tmp, json, StandardCharsets.UTF_8);
        try { Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); } catch (AtomicMoveNotSupportedException e) { Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING); }
    }

    /** Fuehrt ein Haeppchen aus; liefert die Zahl der noch offenen Laeufe oder -1 bei Fehler. */
    static int haeppchen(Path basis, Path dir, List<Spec> alle, int max, int pop, int gens) throws Exception {
        Files.createDirectories(dir);
        List<Spec> offen = new ArrayList<>();
        for (Spec s : alle) if (!Files.exists(dir.resolve(s.id() + ".json"))) offen.add(s);
        List<Spec> batch = offen.subList(0, Math.min(max, offen.size()));
        GLive.auftrag(alle.size(), offen.size() - batch.size());
        ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (Spec s : batch) fs.add(ex.submit(() -> {
                GLive.Lauf lv = GLive.lauf(basis, s.id(), s.welt, s.modus, s.kosten, s.seed, gens);
                Map<String, Object> m = GEvolution.lauf(s.welt, s.modus, s.kosten, s.seed, pop, gens, lv);
                schreibeAtomar(dir.resolve(s.id() + ".json"), Json.schreibe(m)); return null;
            }));
            for (Future<?> f : fs) f.get();
        } catch (ExecutionException e) { System.out.println("FEHLER: " + e.getCause()); return -1; }
        finally { ex.shutdownNow(); GLive.ende(); }
        System.out.printf("Haeppchen: %d Laeufe fertig, %d offen%n", batch.size(), offen.size() - batch.size());
        return offen.size() - batch.size();
    }

    public static int main(Path basis, String[] a) throws Exception {
        if (!GDef.pruefe(basis)) return 1;
        int rest = haeppchen(basis, basis.resolve(CACHE_REL), warteschlange(), maxArg(a, 2), GK.POP, GK.GENS);
        if (rest < 0) return 2;
        if (rest == 0) System.out.println("Alle " + warteschlange().size() + " Laeufe fertig. Naechster Schritt (manuell): genesis --g1-auswertung");
        return 0;
    }
}
