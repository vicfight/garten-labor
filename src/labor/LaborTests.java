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
        // Messlauf 1.1 Ende-zu-Ende in Temp-Verzeichnis mit KALIBRIER-Seeds (nie mit den Messseeds 50000-50019)
        try {
            java.nio.file.Path tmp = java.nio.file.Files.createTempDirectory("lab11"), v = tmp.resolve("labor/v1.1");
            java.nio.file.Files.createDirectories(v);
            String kb = java.nio.file.Files.readString(java.nio.file.Path.of("labor/v1.1/kriterien.json"));
            check.accept(kb.contains("\"mess_von\": 50000, \"mess_bis\": 50019"), "Kriterien 1.1 enthalten Messseeds 50000-50019");
            String kt = kb.replace("\"mess_von\": 50000, \"mess_bis\": 50019", "\"mess_von\": 9090, \"mess_bis\": 9091");
            String cf = "{\"trials\":8,\"trainPerKlasse\":6,\"permutationen\":200,\"lag\":6,\"pSchwelle\":0.01,\"natuerlichkeitsGrenze\":4.0,\"reizStaerke\":0.9,\"trainStaerke\":1.0,\"dosen\":[0,0.5,1]}";
            java.nio.file.Files.writeString(v.resolve("kriterien.json"), kt);
            java.nio.file.Files.writeString(v.resolve("konfig.json"), cf);
            check.accept(Labor11.main(tmp) == 2, "Messlauf ohne Pruefsumme-Datei wird abgelehnt");
            java.nio.file.Files.writeString(v.resolve("PRUEFSUMME.txt"), util.Json.sha256(kt.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "\n" + util.Json.sha256(cf.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "\n");
            int rc = Labor11.main(tmp);
            check.accept(rc == 0 || rc == 3, "Messlauf 1.1 laeuft durch (Testverzeichnis)");
            String er = java.nio.file.Files.readString(v.resolve("ergebnis.json"));
            check.accept(er.contains("HALTEPUNKT 1 (Version 1.1): ") && er.contains("pruefsummeKriterien") && er.contains("Durchrutschen-0.25") && er.contains("quoteKontrolle"), "ergebnis.json 1.1 enthaelt Gesamturteil, Pruefsumme, abgestufte Referenzen, Annahmequoten");
            check.accept(Labor11.main(tmp) == 2, "zweiter Messlauf wird abgelehnt");
            java.nio.file.Files.delete(v.resolve("ergebnis.json"));
            java.nio.file.Files.writeString(v.resolve("kriterien.json"), kt.replace("0.15", "0.16"));
            check.accept(Labor11.main(tmp) == 2, "geaenderte Kriterien (Pruefsumme) werden abgelehnt");
        } catch (java.io.IOException e) { check.accept(false, "Messlauf-Test: " + e); }
        // Auswertungsregeln (Schritt 3): Bootstrap, Monotonie, Soll-Ist, "sinkt aber bleibt"
        {
            double[] x = {0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1.0}, bs = Auswertung.bootstrap(x);
            check.accept(Math.abs(bs[0] - 0.55) < 1e-9 && bs[1] < 0.55 && bs[2] > 0.55 && bs[1] > 0.3 && bs[2] < 0.8 && Arrays.equals(bs, Auswertung.bootstrap(x)), "Bootstrap-Intervall plausibel und reproduzierbar");
            check.accept(Auswertung.monotonFallend(new double[][]{{1, .9, 1}, {.7, .6, .8}, {.4, .3, .5}}), "Monotonie erfuellt bei strikt fallenden Mitteln/Intervallen");
            check.accept(!Auswertung.monotonFallend(new double[][]{{1, .9, 1}, {.7, .6, .8}, {.7, .5, .75}}), "Monotonie verletzt bei gleichem Mittel");
            check.accept(!Auswertung.monotonFallend(new double[][]{{.8, .2, 1.0}, {.7, .4, .9}}), "Monotonie verletzt, wenn ein Intervall das andere enthaelt");
            check.accept(!Auswertung.monotonFallend(new double[][]{{1, .9, 1}, {Double.NaN, Double.NaN, Double.NaN}}), "Monotonie nicht erfuellt bei nicht definierter Stufe");
            check.accept(Auswertung.sollGetroffen(new double[]{5, 4.4, 3.5, 2.0}, new double[]{5, 4, 3, 2}, 0.5) && !Auswertung.sollGetroffen(new double[]{5, 4.6, 3, 2}, new double[]{5, 4, 3, 2}, 0.5), "Soll-Ist-Regel (+-0.5)");
            check.accept(Auswertung.sinktAberBleibt(new double[]{2, 1, 3}, new double[]{5, 4.5, 5}) && !Auswertung.sinktAberBleibt(new double[]{2, 0, 3}, new double[]{5, 4.5, 5}) && !Auswertung.sinktAberBleibt(new double[]{4.8, 4.6, 5}, new double[]{5, 4.5, 5}), "Regel 'sinkt, aber nicht null'");
        }
        // Abgestufte Referenzen: Parameter wirken wie beschrieben (Konstruktor, ohne Messlogik)
        {
            Messung mm = new Messung(k, "Teilverteilung-2", 9001);
            Messung.Snap sa = mm.snap(1000, 2000000);
            int[] hit = new int[5];
            for (int u = 0; u < 5; u++) for (int i = 0; i < 40; i++) {
                Welt w = mm.weltAus(sa); Ref ag = mm.agentAus(sa, 500 + i);
                if (u == 4) { Probe.szene(w, 4); Messung.tick(w, ag); Messung.tick(w, ag); } else if (u != 1) Probe.szene(w, u);
                Probe.cues(w, new int[]{2}, 1.0);
                Messung.tick(w, ag);
                if (u == 1) { for (int t = 0; t < 5; t++) Messung.tick(w, ag); Probe.szene(w, 1); }
                if (ag.act(w.beobachte()) == RefBasis.T[u][2]) hit[u]++;
            }
            check.accept(hit[0] > 30 && hit[1] > 30 && hit[2] < 8 && hit[3] < 8 && hit[4] < 8, "Teilverteilung-2: Inhalt erreicht nur Verwendungen 0 und 1 " + Arrays.toString(hit));
            Messung mv = new Messung(k, "Verzoegerung-3", 9001);
            Messung.Snap sv = mv.snap(1000, 2000000);
            int h0 = 0;
            for (int i = 0; i < 40; i++) {
                Welt w = mv.weltAus(sv); Ref ag = mv.agentAus(sv, 500 + i);
                Probe.szene(w, 0); Probe.cues(w, new int[]{2}, 1.0); Messung.tick(w, ag);
                if (ag.act(w.beobachte()) == RefBasis.T[0][2]) h0++;
            }
            check.accept(h0 < 8, "Verzoegerung-3: direkt nach der Aufnahme noch keine Weiterleitung (" + h0 + "/40)");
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
