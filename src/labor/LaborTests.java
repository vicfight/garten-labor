package labor;

import util.Rng;
import welt.Welt;

import java.util.*;
import java.util.function.BiConsumer;

/** Tests mit Zugriff auf paketinterne Teile des Messlabors. */
public final class LaborTests {
    private LaborTests() {}

    public static void run(BiConsumer<Boolean, String> check) {
        Messung.Konfig k = new Messung.Konfig();
        // Zwillingslaeufe: identisch bis zum Hinweistakt, danach verschieden (alle Systeme)
        for (String sys : Refs.NAMEN) {
            Messung m = new Messung(k, sys, 3);
            Messung.Snap s = m.snap(1003, 2000003);
            Welt w1 = m.weltAus(s), w2 = m.weltAus(s);
            Ref a1 = m.agentAus(s, 42), a2 = m.agentAus(s, 42);
            boolean gleich = true;
            for (int t = 0; t < 5; t++) {
                int x = Messung.tick(w1, a1), y = Messung.tick(w2, a2);
                gleich &= x == y && Arrays.equals(w1.speichern(), w2.speichern()) && Arrays.equals(a1.getState(), a2.getState());
            }
            check.accept(gleich, "Zwillingslauf identisch bis zum Hinweistakt: " + sys);
            Probe.cues(w1, new int[]{0, 1}, 0.9);
            Messung.tick(w1, a1); Messung.tick(w2, a2);
            check.accept(!Arrays.equals(a1.getState(), a2.getState()), "Zwillingslauf unterscheidet sich nach dem Hinweis: " + sys);
        }
        // Kalibrierung (Seeds 9000..9019): RefZufall reagiert mindestens so stark wie RefFenster; Nenner-Untergrenze verhindert Explosion
        double rf = 0, rz = 0;
        for (int sd = 9000; sd < 9020; sd++) { rf += Kalibrierung.reaktion("RefFenster", sd, 0.1) / 20; rz += Kalibrierung.reaktion("RefZufall", sd, 0.1) / 20; }
        check.accept(rz >= rf, "Kalibrierung: Reaktionsstaerke RefZufall >= RefFenster (" + String.format("%.2f", rz) + " vs " + String.format("%.2f", rf) + ")");
        check.accept(Double.isFinite(Kalibrierung.reaktion("RefZufall", 9001, 0.1)) && Kalibrierung.reaktion("RefZufall", 9001, 1e9) < 1e-3, "Kalibrierung: Nenner-Untergrenze wirkt");
        check.accept(Annahme.gueltig(0.95, 0.85) && !Annahme.gueltig(0.95, 0.7) && !Annahme.gueltig(0.7, 0.7) && !Annahme.gueltig(1.0, 0.79) && Annahme.gueltig(1.0, 0.8), "Gueltigkeitsregel Annahmequoten (>= 80 %, Differenz <= 20 Punkte)");
        // Kontrollinjektion: gleiche Norm, andere Richtung
        Rng r = new Rng(5);
        float[] d = new float[9];
        for (int i = 0; i < d.length; i++) d[i] = (float) (r.gauss() * 3);
        float[] z = Messung.normiere(d, 7.5);
        double n1 = 0, n2 = 0;
        for (int i = 0; i < d.length; i++) n1 += d[i] * d[i];
        n2 = Messung.norm(z);
        check.accept(Math.abs(Math.sqrt(n1) - Messung.norm(Messung.normiere(d, Math.sqrt(n1)))) < 1e-4 && Math.abs(n2 - 7.5) < 1e-4, "Normierung: Zielnorm exakt");
        {   // Kontrollrichtung: gleiche Norm wie Versuchsinjektion, stammt aus Differenz zweier hinweisloser Laeufe (nicht beliebig zufaellig)
            Messung mk = new Messung(k, "RefFenster", 9000);
            Messung.Snap sk = mk.snap(1000, 2000000);
            float[] dd = new float[9];
            for (int i = 0; i < 9; i++) dd[i] = (float) (r.gauss() * 3);
            float[] c1 = mk.kontrollRichtung(sk, dd), c2 = mk.kontrollRichtung(sk, dd);
            check.accept(Math.abs(Messung.norm(c1) - Messung.norm(dd)) < 1e-3, "Kontrollrichtung hat die Norm der Versuchsinjektion");
            boolean nurA = true;
            for (int i = 4; i < 9; i++) nurA &= Math.abs(c1[i]) < 1e-6;   // hinweislos: Fenster-Inhalt/Timer unveraendert
            check.accept(nurA && !Arrays.equals(c1, c2), "Kontrollrichtung stammt aus hinweislosen Lauf-Differenzen (RefFenster: nur Eingangsglieder), unterschiedlich je Ziehung");
        }
        // Natuerlichkeitspruefung verwirft (Rueckgabe -1), normale Injektion nicht
        Messung m = new Messung(k, "RefFenster", 1);
        Object[] tr = m.trainiere();
        Messung.Natur nat = (Messung.Natur) tr[1];
        Messung.Snap s = m.snap(1001, 2000001);
        float[] mit = m.zNach(s, 7, new int[]{0}, 0.9), ohne = m.zNach(s, 7, new int[0], 0.9), delta = new float[mit.length];
        for (int i = 0; i < delta.length; i++) delta[i] = mit[i] - ohne[i];
        int ok = m.laufe(s, 0, 11, new int[0], List.of(new Messung.Op(1, delta, 1)), nat);
        int weg = m.laufe(s, 0, 12, new int[0], List.of(new Messung.Op(1, delta, 50)), nat);
        check.accept(ok >= 0, "natuerliche Injektion wird nicht verworfen");
        check.accept(weg == -1, "unnatuerliche Injektion wird verworfen (-1)");
        // Verfahren A: gleiche Lage, gleicher Reiz, anderer Rausch-Seed -> verschiedenes Schicksal
        Messung.Ausleser aus = (Messung.Ausleser) tr[0];
        Set<Integer> klassen = new HashSet<>();
        for (int i = 0; i < 40; i++) klassen.add(aus.klasse(m.zNach(s, 100 + i, new int[]{0, 1}, 0.9)));
        check.accept(klassen.contains(1) && klassen.contains(2), "RefFenster: gleicher Reiz, beide Inhalte setzen sich je nach Rauschen durch");
        // Ausleser kennt einzelne starke Reize
        int richtig = 0;
        for (int c = 0; c < 4; c++) if (aus.klasse(m.zNach(s, 900 + c, new int[]{c}, 1.0)) == c + 1) richtig++;
        check.accept(richtig == 4, "Ausleser erkennt einzelne starke Reize (RefFenster)");
    }
}
