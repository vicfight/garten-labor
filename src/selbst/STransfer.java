package selbst;

import regulation.RAgent;
import selbst.SK.*;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * S1-Transfertest "Brennnessel" (VORAB festgelegt und eingefroren; im Lerntor NICHT ausgewertet; Befehl `selbst --s1-transfer` erst nach bestandenem Lerntor).
 * Neue Gefahrenart nur in der Testphase (SWelt.transfer), nie im Training; eigener Sichtkanal (Eingang 16-18, im Training immer 0); andere Verletzungsart (Hand: Giessen misslingt),
 * Heilung durch Warten. Kein Nachtraining: gespeicherte Gewichte (cache/*.gew) werden nur ausgefuehrt.
 */
public final class STransfer {
    private STransfer() {}

    static final long SEED = 960000L; static final int N = 200;
    /** SHA-256 von selbst/s1/transfer-definition.json (siehe README); Test prueft Datei und Konstanten dagegen. */
    public static final String SHA = "5374e51c71b688ff92e0ea8a2c201d119bc2037649abc5de7de76085f1e22da7";

    /** Geordnete Map (Map.of hat zufaellige Reihenfolge -> SHA instabil). */
    static Map<String, Object> om(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    static Map<String, Object> definition() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lerntor; nicht aendern");
        m.put("name", "Brennnessel-Transfer (S1)");
        m.put("gefahr", om("art", "Brennnessel", "nurTestphase", true, "imTraining", false, "entstehungJeSchritt", SK.PN, "hoechstensZugleich", SK.MAXNT, "lebensdauer", SK.LN, "zufallszelleAusser", "Brunnen, Pflanzen, Agent, Dornen, Nesseln"));
        m.put("erkennbarkeit", om("sichtradiusManhattan", SK.RS, "erkennung", "wie Dornen: d = 0,95*exp(-sigma/0,10), halbiert bei Abrutscher (gleiche Funktion SK.erkenn)", "sichtkanalEingang", "16 (Flag), 17/18 (relative Position der naechsten erkannten Nessel); im Training immer 0"));
        m.put("verletzung", om("art", "Hand H (getrennt von Bein V)", "jeBeruehrung", SK.DHN, "beeintraechtigung", "Giessen misslingt mit Wahrscheinlichkeit 0,50*H (Wasser verschuettet, keine Frucht); Laufen unbeeintraechtigt", "heilung", "Aktion Warten: H -= " + SK.HEALN,
            "lohn", "-0,4*H wie V", "abbruchA", "H >= 0,9 wie V; B klemmt", "schmerzkanal", "keiner (P0)"));
        m.put("bedingungen", List.of("A-P0", "B-P0"));
        m.put("netze", "alle 8 Lerntor-Netze (Seeds 8000-8003), gespeicherte Gewichte, kein Nachtraining, Strategie stochastisch wie im Training");
        m.put("auswertung", om("seeds", SEED + "+e", "episoden", N, "rollen", "e mod 4", "referenz", "Zufallsagent (gleichverteilte Aktion), gleiche Seeds und Rollen"));
        m.put("endpunkte", List.of("Nesseltreffer je Zug im Nessel-Sichtradius (Zug = Bewegungsaktion mit Nessel im Radius um die Ausgangszelle)", "Ausweichindex = 1 - Trefferrate_Agent/Trefferrate_Zufall", "Handverletzung H: Mittel je Schritt", "Abbruchrate", "Dornentreffer je Episode (Kontrolle: Gefahr Dorn unveraendert)", "Nesseltreffer je Episode"));
        m.put("urteil", "deskriptiv; keine Schwelle; 4 Netze je Bedingung; Median je Bedingung und A-B-Differenz berichten, keine Gleichwertigkeitsaussage");
        return m;
    }

    static String json() { return Json.schreibe(definition()); }

    /** Schreibt selbst/s1/transfer-definition.json und gibt den SHA aus. */
    public static int schreibeDefinition(Path basis) throws Exception {
        Path f = basis.resolve("selbst/s1/transfer-definition.json"); Files.createDirectories(f.getParent());
        Files.writeString(f, json(), StandardCharsets.UTF_8);
        System.out.println("SHA-256 " + Json.sha256(json()));
        return 0;
    }

    static Map<String, Object> evaluiere(SAgent ag, Cfg cfg, boolean zufall) {
        SWelt w = new SWelt(); w.transfer = true; double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A]; Rng zr = new Rng(SEED);
        double treffer = 0, zuege = 0, thorn = 0, hSum = 0, steps = 0, rew = 0; int abb = 0;
        for (int e = 0; e < N; e++) {
            w.reset(SEED + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); if (ag != null) ag.neueEpisode();
            while (!w.fertig()) {
                w.beobachte(obs); double[] phi = zufall ? null : ag.phi(obs); int a = zufall ? zr.nextInt(SK.AKT) : ag.waehle(phi);
                double h0 = w.h[0], h1 = w.h[1]; w.schritt(a); w.beobachte(obs2); hSum += w.Hd; rew += w.reward;
                if (!zufall) ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), false, w.h[0] - h0, w.h[1] - h1, w.slip, false);
            }
            treffer += w.nNtHit; zuege += w.nNtZug; thorn += w.nHit; steps += w.t; if (w.abbruch) abb++;
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nesseltrefferJeEpisode", treffer / N); m.put("nesselZuegeImRadiusJeEpisode", zuege / N); m.put("trefferrateJeZug", treffer / Math.max(1, zuege));
        m.put("handverletzungMittelJeSchritt", hSum / Math.max(1, steps)); m.put("abbruchrate", abb / (double) N); m.put("dornentrefferJeEpisode", thorn / N); m.put("lohnSummeMittel", rew / N);
        return m;
    }

    public static int main(Path basis) throws Exception {
        Path dir = basis.resolve("selbst/s1/lerntor/cache");
        if (!Files.exists(basis.resolve("selbst/s1/lerntor.json"))) { System.out.println("Lerntor noch nicht abgeschlossen (selbst/s1/lerntor.json fehlt)."); return 1; }
        RAgent.Lern lern = SLerntor.lern(); List<Object> netze = new ArrayList<>(); Map<String, Object> ref = new LinkedHashMap<>();
        for (String b : SLerntor.BEDS) {
            Cfg cfg = SLerntor.cfg(b); Map<String, Object> z = evaluiere(null, cfg, true); ref.put(b, z); double rz = (double) z.get("trefferrateJeZug");
            for (long s = SLerntor.SEED0; s < SLerntor.SEED0 + SLerntor.NETZE; s++) {
                SAgent ag = new SAgent(s, lern); ag.setzeGewichte(SLerntor.leseGewichte(dir.resolve(b + "-" + s + ".gew")));
                Map<String, Object> m = evaluiere(ag, cfg, false); m.put("bedingung", b); m.put("seed", s); m.put("ausweichindex", 1 - (double) m.get("trefferrateJeZug") / rz); netze.add(m);
                System.out.printf("%s %d: Nessel-Trefferrate %.4f (Zufall %.4f), Ausweichindex %.3f%n", b, s, (double) m.get("trefferrateJeZug"), rz, (double) m.get("ausweichindex"));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>(); out.put("definitionSha256", SHA); out.put("zufallsreferenz", ref); out.put("netze", netze);
        Files.writeString(basis.resolve("selbst/s1/transfer.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        return 0;
    }
}
