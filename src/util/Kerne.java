package util;

/** Anzahl paralleler Rechenkerne fuer grosse Laeufe: Umgebungsvariable GARTEN_KERNE, sonst 2. Aendert nie Ergebnisse (je Netz eigene Seeds, kein gemeinsamer Zustand). */
public final class Kerne {
    private Kerne() {}

    public static int n() {
        try { int k = Integer.parseInt(System.getenv("GARTEN_KERNE").trim()); if (k >= 1) return k; } catch (RuntimeException e) { /* Standard */ }
        return 2;
    }
}
