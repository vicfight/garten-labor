package labor;

import java.nio.file.Path;

/** Entwicklungswerkzeug (nur Kalibrier-Seeds 9000..): Annahmequoten von Versuchs- und Kontrollinjektion; gibt keine Breite/VK aus. */
public final class Annahme {
    private Annahme() {}

    public static final double QUOTE_MIN = 0.8, DIFF_MAX = 0.2;

    public static boolean gueltig(double versuch, double kontrolle) {
        return versuch >= QUOTE_MIN && kontrolle >= QUOTE_MIN && Math.abs(versuch - kontrolle) <= DIFF_MAX + 1e-12;
    }

    public static int main(Path basis, int n) {
        Messung.Konfig k = new Messung.Konfig();
        for (String name : Refs.NAMEN) {
            int vl = 0, vv = 0, kl = 0, kv = 0;
            for (int i = 0; i < n; i++) {
                Messung.SeedErgebnis e = new Messung(k, name, 9000 + i).messe();
                vl += e.versuchLaeufe; vv += e.versuchVerworfen; kl += e.kontrollLaeufe; kv += e.kontrollVerworfen;
            }
            double qv = 1 - vv / (double) Math.max(vl, 1), qk = 1 - kv / (double) Math.max(kl, 1);
            System.out.printf("%-16s Annahme Versuch %.3f (%d/%d)  Kontrolle %.3f (%d/%d)  -> %s%n", name, qv, vl - vv, vl, qk, kl - kv, kl, gueltig(qv, qk) ? "gueltig" : "UNGUELTIG");
        }
        return 0;
    }
}
