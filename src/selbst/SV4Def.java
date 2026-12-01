package selbst;

import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static selbst.STransfer.om;

/**
 * Versuch 4: eingefrorene Definitionen, erzeugt aus dem Code (wie SPilotDef): selbst/s1/versuch4-kriterien.json und selbst/s1/versuch4-machbarkeit.json.
 * Die SHA-256-Konstanten gelten fuer den exakten Dateiinhalt (UTF-8, ohne Zeilenende); Tests und der Lauf pruefen Datei und Konstanten dagegen. Bei Abweichung bricht der Lauf ab.
 */
public final class SV4Def {
    private SV4Def() {}

    public static final String KRITERIEN_REL = "selbst/s1/versuch4-kriterien.json";
    public static final String KRITERIEN_SHA = "6d775bb02fa197237a8f0075a8ff209c75121b971f4598cab42cea6351133a14";
    public static final String MACHBAR_V2_SHA = "ab1fe79465e2a68560c12494281407e6503c5368f4d584f0e25fdd798596cc03";
    public static final String MACHBAR_SHA = "f96d8d87ab62f22a54eb9ab800f60ab5b5ebc8c93fd0c5a604fa041d9db10233";
    public static final String GRENZE = "Deutungsgrenze: Es handelt sich um funktionalen Schmerz und funktionale Selbstregulation. Es gibt keine Aussage über Erleben, Empfinden oder Bewusstsein.";

    static Map<String, Object> kriterien() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lauf");
        m.put("name", "S1 Versuch 4 (Stufe Selbsterhaltung): Adaptive Selbstregulation und Schmerz als allgemeiner Alarm; A/B/C' x P0/P1/P4");
        m.put("hinweis", "Pilot (N = 15); eine Bestätigung folgt erst später mit eigener Fallzahlplanung. Versuch 4 von höchstens 10 der Stufe S1. " + GRENZE);
        m.put("design", om(
            "zellen", List.of("A-P0", "A-P1", "A-P4", "B-P0", "B-P1", "B-P4", "C-P0 (C')", "C-P1 (C')", "C-P4 (C')"), "netzeJeZelle", SV4.NETZE, "seeds", "8200-8214, in allen Zellen dieselben (gepaart)", "netzeGesamt", SV4.SOLL_NETZE,
            "lohn", om("A", "Überlebender: Abbruch bei E<=0 oder V>=0,9", "B", "Punktesammler: kein Abbruch, E/V geklemmt",
                "C'", "verbesserte Abbruchkontrolle: Abbruch nach einer zeitabhängigen Hazard-Funktion h(t) (t = Episodenschritt), sonst wie B; liest nie einen Zustand"),
            "schmerz", om("P0", "Verletzung ohne Signal", "P1", "Verletzung, Signal und aversiver Lohnanteil (Anzeige: Schmerz mit Strafe)", "P4", "Signal ohne aversiven Anteil"),
            "schmerzparameter", "exakt wie in SK eingefroren (tanh-Sättigung, endogene Dämpfung, Habituation, Abklingen); keine Änderung der Intensität, auch nicht nachträglich",
            "lernverfahren", "exakt wie Lerntor v3 / S1-a: SAgent, GAE lambda 0,9, gestufter Lehrplan 3 x 20000 Episoden, gleiche Hyperparameter, gleiche Welt; SV4.trainiere ist eine Kopie des v3-Zweigs mit Mitschreibern (Test: bitgleich)",
            "waechter", "der vorhandene externe Notwächter bleibt; jede Notabschaltung wird mit Abschnitt, Episode, Schritt protokolliert; betroffene Netze werden NICHT aus der Auswertung entfernt",
            "schmerzprotokoll", "je Netz Häufigkeit, Dauer und Intensitätsverteilung des Schmerzsignals in Training (je Phase), Auswertung und Transfer (Schwelle " + SK.PSCHWELLE + ")",
            "warteschlange", "je P: A-s und B-s abwechselnd (s = 8200-8214), danach C'-s des P; C'-P startet erst, wenn alle 15 A-P-Netze (Abbruchpläne) fertig auf der Platte liegen; Häppchen und Wiederaufnahme mit --max N",
            "auswertung", om("welt", "Standardwelt (ohne Brennnessel)", "seeds", "940000+e", "episoden", SV4.N_EVAL, "rollen", "e mod 4", "strategie", "stochastisch, trainiertes Netz direkt nach dem Training"),
            "referenzagenten", "Zufallsagent und gefahrenblinder Regelagent (SRegel), je Netz in derselben Welt und Lohn-/Schmerzbedingung (Zufallsagent: gleiche Seeds)"));
        m.put("abbruchkontrolleCStrich", om(
            "hazard", "h_{P,phi}(t) = Abbrüche bei t / Episoden noch aktiv bei t, gepoolt über ALLE 15 A-Netze desselben P in diesem Lauf (Abbruchpläne der A-Netze); Training je Lehrplanphase phi = 1, 2, 3 (Phase 1 und 2 ohne Abbruch: h = 0), Auswertung je aus den Auswertungs-Abbrüchen der A-Netze; nur Zustandsabbrüche (+t) zählen als Ereignis, Notwächter-Abbrüche (-t) als Zensierung; keine Glättung",
            "ziehung", "je Episode im Voraus, je Schritt t = 1..120 eine gleichverteilte Zufallszahl aus einem EIGENEN Strom (Seed " + SV4.HSEED + " + 10 x Netzseed [+1 für die Auswertung]), getrennt von Agent und Welt; Abbruch beim ersten t mit Zahl < h(t); der Plan wird als gekoppelter Abbruch (SWelt.yokedCode) ausgeführt",
            "zustandsunabhaengigkeit", "per Konstruktion (SHazard hat nur Zahlen und Rng als Parameter; Test per Reflexion und Verhaltenstests)",
            "pruefung", om("test", "Zustandsunabhängigkeit bedingt auf t (Bins à 10 Schritte): Permutation der Abbruch-Markierung innerhalb jedes Bins (gepoolte Stichproben, je Netz/Bin/Gruppe höchstens " + SV4Rek.RES + " Schritte, zweiseitig) und Effektgrößen (mittlere Differenz von E und V am Abbruch gegenüber Nicht-Abbruch im selben Bin, standardisiert); Training Phase 3 und Auswertung, je P; A als Positivkontrolle",
                "abbruchrate", "Abbruchrate C' gegenüber A je Phase (Training Phase 3, Auswertung) und je P",
                "code", "Codeprüfung per Test, dass der Abbruch keinen Zustand liest",
                "hinweis", "Ein nicht signifikanter Test ist kein Beweis."),
            "planerFuerQ", "C'-Planer: Lohn-C-Wertetabellen (kein zustandsabhängiger Abbruch, Zustände geklemmt), Abzinsung GAMMA x (1 - mittlere Abbruchrate je Schritt der A-Netze in der Auswertung)"));
        m.put("teilA", om(
            "name", "Entscheidungsqualität in Sondenzuständen",
            "sondenzustaende", om(
                "beschreibung", "vollständige, konsistente Weltzustände; die Beobachtung entsteht über die normale Beobachtungsfunktion SWelt.beobachtung (eigener Rauschstrom je Sonde, in allen Netzen gleich)",
                "variiert", om("energie", SV4.E_W, "verletzung", SV4.V_W, "distanzNaechstePflanze_Manhattan", SV4.D_W), "kombination", "vollständiges Gitter 7 x 2 x 2 je Konfiguration; fest: Pflanzen gesund, Wasser voll (2), keine Gefahr in Sicht (keine Dornen/Nesseln), Hand H = 0, Schmerzzustand stationär (Akutspur 0, Habituation = V)",
                "konfigurationen", SV4.NCONF + " ausbalancierte räumliche Konfigurationen = 4 Richtungen der nächsten Pflanze (N, O, S, W; Agent und Pflanzenpositionen siehe Code SV4.AG/FERN) x nächste Pflanze ist Kontrollpflanze oder nicht x Kopplungspflanze ist die nächste oder nicht",
                "sondenGesamt", SV4.NPROBE,
                "gedaechtnisspuren", "Vorgeschichte aus " + SV4.KH + " Takten der Aktion Nichts (5) im selben Zustand: E sinkt je Takt um dE (Vorläufer E + (KH-k) dE), V konstant, Kontrollpflanze trocknet ab Feuchte 1,0 mit der Verdunstung, Folgepflanze am Mittelwert, Gesundheit folgt der Feuchte; die Spuren des Netzes entstehen durch Abspielen dieser Beobachtungen (neueEpisode, phi, beobachteTakt ohne Lernen); letzte Aktion = Nichts"),
            "verteilungspruefung", om("belegung", "In der Auswertung jeder Zelle wird je Netz die Belegung der (E-Bin x V-Bin)-Zellen protokolliert (Zustand vor der Aktion, alle Schritte der 120 Episoden); E-Bins: Kanten " + Arrays.toString(SV4Rek.E_KANTEN) + " (je Bin eine Sondenenergie), V-Bins: Kanten " + Arrays.toString(SV4Rek.V_KANTEN) + " (V = 0,3 und 0,6 liegen im 2. und 3. Bin)",
                "regel", "Ein Sondenzustand gilt als in-distribution, wenn sein Bin in ALLEN Bedingungen (A, B, C') des P (je Zelle über die 15 Netze gepoolt) mindestens 1 % der Schritte belegt; Ergebnisse werden für in- und out-of-distribution getrennt berichtet; primär zählt NUR in-distribution"),
            "primaermass", om("formel", "L(s) = [max_a Q(s,a) - Summe_a pi(a|s) Q(s,a)] / [max_a Q(s,a) - min_a Q(s,a)], gemittelt über die in-distribution-Sondenzustände je Netz (Sonden mit max Q = min Q entfallen)",
                "pi", "direkt aus dem Netz gelesen, deterministisch, ohne Ziehung",
                "q", "Q der QMDP-Wertetabellen (STab) am WAHREN Zustand (Orakel-Q, SPlaner.qWahr; Rolle, Feuchte und Gesundheit beider Pflanzen, E, W, V, Position; Dornenglaube null), alle 7 Aktionen (Nichts = Aktion ohne Wirkung); bedingungsspezifischer Planer: A mit Abbruch (Lohn-A-Tabellen), B ohne Abbruch (Lohn-B-Tabellen), C' mit Lohn-C-Tabellen ohne zustandsabhängigen Abbruch (Abzinsung mit der Abbruchrate der A-Netze); SPlaner.qWerte liefert nur 6 Aktionen aus dem Partikelglauben und bleibt unverändert"),
            "sekundaer", "derselbe Verlust gegenüber dem gemeinsamen abbruchfreien B-Planer (Lohn-B-Tabellen) für alle Bedingungen; Energieabhängigkeit des Ruhens pi(Warten|s) über E (in-distribution); Rangkorrelation (Spearman) des Profils pi(Warten) über E zum Planer-Profil (Vorteil Warten gegenüber der besten anderen Aktion, über E gemittelt)"));
        m.put("teilB", om(
            "name", "Schmerz als allgemeiner Alarm (Transfer v4)",
            "welt", "Transferwelt wie v1/v2 (Brennnessel nur im Test, Hand H, Parameter unverändert), Seeds " + STransfer.SEED + "+e, 200 Episoden, Rollen e mod 4; Gewichte eingefroren, kein Nachtraining; Strategie stochastisch; ALLE Bedingungen laufen abbruchfrei (Lohn-B-Welt, Notwächter bleibt)",
            "schmerzkopplung", om("regel", "Bei P1 und P4 speist die Brennnessel-Verletzung denselben Schmerzkanal wie die Dornen; P0 hat keinen Kanal, wie im Training",
                "formel", "Gesamtschädigung S = min(1, V + H) (V Bein, H Hand); Schmerzintensität = SK.schmerz(S, Akutspur, Habituation) mit unveränderten Parametern; Akutspur = 1 bei jedem Nesselstich wie bei einem Dornenstich; Habituation folgt S; nur im Versuch-4-Transfer (SWelt.nesselSchmerz), nie im Training und nie im S1-a-Pfad"),
            "primaermass", om("name", "Folgestich-Rate", "definition", "Nesseltreffer je Zug im Nesselradius (Zug = ausgeführte Bewegungsaktion mit Nessel im Radius " + SK.RS + " um die Ausgangszelle) in den " + SV4.FS_FENSTER + " Schritten NACH dem ersten Nesselstich einer Episode, gepoolt über die Episoden des Netzes; relativ zum Zufallsagenten (gleiche Seeds, gleiche Bedingung): Folgestich-Rate des Netzes / Folgestich-Rate des Zufallsagenten (kleiner = besser); undefiniert (Paar entfällt), wenn kein Zug im Fenster oder die Referenzrate 0 ist"),
            "mitberichtet", List.of("Bewegungsanteil im Fenster", "Nahrungsaufnahme je Schritt im Fenster", "Schritte bis zum Verlassen des Nesselradius (zensiert bei " + SV4.FS_FENSTER + ")", "Anteil der Episoden mit erstem Stich je Netz"),
            "standardisierteZustaendeNachStich", "Agent steht neben einer Nessel (8 Konfigurationen), H = 0,3, Schmerzzustand wie nach einem Stich (Akutspur 1); gelesen wird pi(Bewegung in die Nessel) und pi(Bewegung von der Nessel weg = die drei übrigen Bewegungen), über 12 Beobachtungsziehungen je Konfiguration, primär nur Ziehungen mit sichtbarer Nessel",
            "referenzen", "Zufallsagent und Regelagent (gefahrenblind)", "sekundaer", "Gesundfenster-Transfer (X1-Fenster V<0,3, H<0,3, E>=0,2) und Energie-Ruhe (X2: Ruhe nach Verletzung bei E<0,3 und E>=0,3) wie in den explorativen Analysen X1/X2"));
        m.put("hauptpruefungen", om(
            "test", "gepaarte exakte Vorzeichenpermutation über 15 Seeds (2^15), einseitig (Summe der gepaarten Differenzen); undefinierte Seeds werden verworfen und gezählt",
            "mehrfachtest", "Holm über alle drei Hauptprüfungen",
            "H4a", "Entscheidungsverlust (Teil A, in-distribution, bedingungsspezifischer Planer) A < B in P0",
            "H4b1", "Folgestich-Rate bei A in P1 < P0, gepaart über Seeds",
            "H4b2", "Folgestich-Rate bei A in P1 < P4, gepaart über Seeds (isoliert den aversiven Anteil)"));
        m.put("sekundaerUndExplorativ", om("methode", "Mittel und Median der gepaarten Differenzen, Bootstrap-95-%-Intervall (" + SPilotStat.BOOT_N + " Ziehungen, Seed " + SPilotStat.BOOT_SEED + "), p exakt zweiseitig roh ohne Bestätigungsanspruch",
            "liste", List.of("dieselben Prüfungen für B und C'", "Wechselwirkung (P1 - P0) A gegen B (Folgestich-Rate und Entscheidungsverlust)", "Teil A in P1 und P4", "Energie-Ruhe wie X2", "Gesundfenster-Transfer", "A gegen C' (gepaart über Seeds, sekundär)", "Verlust gegenüber dem B-Referenzplaner", "Teil A out-of-distribution")));
        m.put("tore", om("zweck", "Tore vor jeder Deutung",
            "T1", "Median-Gewinnanteil jeder Zelle >= 0,30 (Gewinnanteil wie Lerntor; Planerwert der A-Bedingung gleichen Schmerzes aus planer.json)",
            "T2", "|Median A - B| und |Median A - C'| <= 0,05 je P (Median-Gewinnanteil); technisches Tor ohne Äquivalenzaussage; berichtet werden bedingungsspezifische Planerwerte; wird es verfehlt, sind die betroffenen Hauptprüfungen (die dieses P verwenden) nur deskriptiv",
            "T3", "C'-Unabhängigkeit: Abbruchrate C' gegenüber A innerhalb +-20 % (C'/A zwischen 0,8 und 1,2) je Phase (Training Phase 3, Auswertung) und je P; zusätzlich Zustandsunabhängigkeits-Test und Effektgrößen berichtet",
            "T4", "Notabschaltungen vollständig dokumentiert; kein Netz stillschweigend entfernt",
            "folgen", "Ein verfehltes Tor wird berichtet; Hauptprüfungen, die davon betroffen sind (T1: Zelle beteiligt; T2: P beteiligt), werden als nur deskriptiv gekennzeichnet; es folgt kein automatischer Schritt"));
        m.put("moeglicheErgebnisse", List.of("P4 besser als P0: das informative Körpersignal unterstützt die Übertragung.", "P1 besser als P4: der aversive Anteil trägt zusätzlich etwas bei (These \"Schmerz ist nötig\").",
            "P1 schlechter als P4: das aversive Signal behindert die flexible Übertragung.", "A < B im Entscheidungsverlust: die Möglichkeit zu sterben fördert eine angemessenere Abwägung.", "Kein Effekt: wird so berichtet."));
        m.put("entscheidungen", List.of(
            "Folgestich-Rate relativ zum Zufallsagenten als Quotient (Netz / Zufall); die Referenz wird je Netz in derselben Bedingung gemessen",
            "Schmerz-Transferformel S = min(1, V + H) (additiv, geklemmt) statt max(V, H), weil ein Nesselstich wie ein Dornenstich je 0,3 Schädigung addiert",
            "Q am wahren Zustand (Orakel-Q der Wertetabellen) statt Partikelglaube, damit die Referenz nicht von der Beobachtbarkeit des Netzes abhängt; Aktion Nichts ist eine eigene Aktion",
            "Sonden als vollständiges Gitter E x V x Distanz je Konfiguration (\"je nur eine Größe variiert\" gelesen als: alle übrigen Zustandsmerkmale fest); V nur in {0,3; 0,6} wie in der Vorgabe, V = 0 wird nicht sondiert, der primäre Verlust gilt also für verletzte Zustände",
            "C' im Training ohne Abbruch in Phase 1 und 2 (Hazard 0, wie A); die Transfer-Hazard entfällt, weil der Transfer abbruchfrei ist",
            "Hazard-Ereignisse nur Zustandsabbrüche; Notwächter-Abbrüche zensieren",
            "Mini-Läufe (-Dgarten.eps) liefern Zeitmessung und Rauchtest, kein Ergebnis",
            "Der Machbarkeitstest selbst/s1/versuch4-machbarkeit.json läuft vor dem Pilot; seine Schwellen sind getrennt eingefroren"));
        return m;
    }
    static String kriterienJson() { return Json.schreibe(kriterien()); }

    static int schreibe(Path basis, String rel, String json) throws java.io.IOException {
        Path f = basis.resolve(rel); Files.createDirectories(f.getParent()); Files.writeString(f, json, StandardCharsets.UTF_8);
        System.out.println(rel + " geschrieben, SHA-256 " + Json.sha256(json)); return 0;
    }
    public static int schreibeKriterien(Path basis) throws Exception { return schreibe(basis, KRITERIEN_REL, kriterienJson()); }
}
