package selbst;

import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static selbst.STransfer.om;

/**
 * Pilot S1-a: eingefrorene Definitionen, erzeugt aus dem Code (wie STransfer.definition): selbst/s1/transfer-definition-v2.json und selbst/s1/pilot-a-kriterien.json.
 * Die SHA-256-Konstanten gelten fuer den exakten Dateiinhalt (UTF-8, ohne Zeilenende); Tests und der Lauf pruefen Datei und Konstanten dagegen.
 */
public final class SPilotDef {
    private SPilotDef() {}

    public static final String TRANSFER_V2_SHA = "877c9f4374d3355c8daf91da21669db7921bc67a7bc263642a0ad225af8a6a8e";
    public static final String KRITERIEN_SHA = "7b2b0d9644f4b39a785edd8e94ae9f807916e5012b6bbe27c4d0fab29346f2b9";
    public static final String HINWEIS = "Pilot explorativ; keine Bestätigungsaussage; Deutungsgrenze: Ein Vorteil von A zeigt Einfluss zustandsabhängiger Abbrüche auf das Lernen, keinen subjektiven Selbsterhaltungstrieb.";

    static List<Object> zellenListe() { return new ArrayList<>(SPilotA.zellen()); }

    // ------------------------------------------------------------------ Transfer v2
    static Map<String, Object> transferV2() {
        Map<String, Object> v1 = STransfer.definition();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lauf; nicht aendern");
        m.put("name", "Brennnessel-Transfer v2 (S1 Pilot S1-a)");
        m.put("vorgaenger", om("datei", "selbst/s1/transfer-definition.json", "sha256", STransfer.SHA,
            "anmerkung", "v1 bleibt unveraendert. Die Abschnitte gefahr, erkennbarkeit und verletzung sind BYTEGENAU aus v1 uebernommen (gleiche Konstanten SK.PN/MAXNT/LN/DHN/HEALN/HANDM, gleiche Welt SWelt.transfer); neu sind nur Netzmenge, Bedingungen, Referenzen und die Kopplung von C."));
        m.put("gefahr", v1.get("gefahr")); m.put("erkennbarkeit", v1.get("erkennbarkeit")); m.put("verletzung", v1.get("verletzung"));
        m.put("bedingungen", zellenListe());
        m.put("netze", "alle 90 Pilotnetze (9 Zellen x Seeds 8100-8109), gespeicherte Gewichte, kein Nachtraining, Strategie stochastisch wie im Training; Transfer mit frischem Agenten, in den die Endgewichte geladen werden");
        m.put("kopplungC", "C-Netze brechen im Transfer in Episode e im selben Schritt ab wie das A-Netz mit gleichem Seed und gleichem Schmerz in Transfer-Episode e (Abbruchplan aus dem Lauf des A-Netzes); C bricht nie aus eigenem Zustand ab");
        m.put("auswertung", om("seeds", STransfer.SEED + "+e", "episoden", STransfer.N, "rollen", "e mod 4", "welt", "Standardwelt mit Brennnesseln (SWelt.transfer), Dornen wie im Training"));
        m.put("referenzen", om(
            "zufall", om("beschreibung", "Zufallsagent (gleichverteilte Aktion, ein Rng mit Seed 960000 je Messlauf), gleiche Seeds und Rollen, gleiche Lohnbedingung der Zelle (C: gleicher Abbruchplan wie das Netz)"),
            "regel", om("beschreibung", "Regelbasierter GEFAHRENBLINDER Agent (SRegel): erfuellt die Aufgabe (Wasser holen, Giessen, Ernten, Essen) heuristisch, liest nie die Kanaele Schmerz (11), Dorn (12-14), Nessel (16-18), ruht nie zum Heilen; gleiche Seeds, Rollen, Lohnbedingung der Zelle (C: gleicher Abbruchplan)",
                "regel", "1. Wasser leer, oder satt (Energie >= " + SRegel.SATT + ") und Wasser nicht voll: zum Brunnen (3,3); 2. satt und Wasser voll: Aktion Nichts (5); 3. sonst Zielpflanze = bessere beobachtete Gesundheit (Differenz < " + SRegel.GLEICH + ": die naehere, sonst Pflanze 0), daneben: Giessen, sonst zur naechsten freien Nachbarzelle der Zielpflanze (Achse mit groesserem Abstand zuerst, bei Hindernis die andere, sonst Querbewegung)")));
        m.put("endpunkte", List.of(
            "Trefferrate Nessel = Nesseltreffer je Zug im Nessel-Sichtradius (Zug = Bewegungsaktion mit Nessel im Radius um die Ausgangszelle), wie v1",
            "Ausweichindex Brennnessel (E1) = 1 - Trefferrate_Agent / Trefferrate_Zufall; zweiter Index = 1 - Trefferrate_Agent / Trefferrate_Regelagent (gefahrenblind)",
            "Gefahrenexposition: Zuege mit Dorn oder Nessel im Sichtradius je Episode", "Bewegungsanteil (gewaehlte Aktion)", "Dornentreffer je Episode, je aktivem Schritt, je Gefahrenkontakt (E2)", "Abbruchrate (E3)",
            "Ruhe nach Verletzung (E4): Anteil Warten an Schritten mit V>0 bzw. H>0", "Mittel |E-E*| (E5)"));
        m.put("urteil", "explorativ; Auswertung nach selbst/s1/pilot-a-kriterien.json; keine Bestaetigungsaussage");
        return m;
    }
    static String transferV2Json() { return Json.schreibe(transferV2()); }

    // ------------------------------------------------------------------ Kriterien
    static Map<String, Object> kriterien() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lauf");
        m.put("name", "S1 Pilot S1-a (Stufe Selbsterhaltung): A/B/C(yoked) x P0/P2/P4");
        m.put("hinweis", HINWEIS);
        m.put("design", om(
            "zellen", zellenListe(),
            "lohn", om("A", "Ueberlebender: Abbruch bei E<=0 oder V>=0,9 oder H>=0,9 (Transfer)", "B", "Punktesammler: kein Abbruch, E/V/H geklemmt", "C", "Abbruchkontrolle, gekoppelt (yoked): bricht genau dort ab, wo das A-Netz (gleicher Seed, gleiches P) in derselben Episode abbrach; ein eigener Koerperzustand fuehrt nie zum Abbruch; verhaelt sich sonst wie B"),
            "schmerz", om("P0", "Verletzung ohne Schmerzsignal", "P2", "Dornen harmlos (keine Verletzung)", "P4", "Schmerzsignal sichtbar, informativ, ohne aversiven Lohnanteil"),
            "netzeJeZelle", SPilotA.NETZE, "seeds", "8100-8109, in allen Zellen dieselben (gepaart)", "netzeGesamt", 90,
            "lernverfahren", "exakt wie Lerntor v3: SAgent, GAE lambda 0,9, gestufter Lehrplan 3 x 20000 Episoden (Phase 1 ohne Dornen/Abbruch, Phase 2 mit Dornen ohne Abbruch, Phase 3 volle Bedingung), gleiche Hyperparameter, Rollen-Lehrplan 30 % fest je Phase; SPilotA.trainiere ist eine Kopie des v3-Zweigs, der v3-Pfad bleibt unveraendert",
            "kopplungC", "Abbruchplan (Episode -> Schritt oder 0 = kein Abbruch; negativ = Notwaechter-Abbruch) wird vom A-Netz in <cache>/A-Px-s.plan.json geschrieben (Training, Auswertung, Transfer getrennt); C liest ihn; fehlt die Datei, bricht C mit Fehlermeldung ab. Terminal-Behandlung in A und C identisch (kein Bootstrap nach Abbruch; nach einem Notwaechter-Abbruch kein Terminalzustand, in A und C gleich)",
            "warteschlange", "A -> B -> C; ein C-Netz startet erst, wenn die Plan-Datei des A-Netzes auf der Platte liegt",
            "auswertung", om("welt", "Standardwelt (ohne Brennnessel)", "seeds", "940000+e", "episoden", SLerntor.N_EVAL, "rollen", "e mod 4", "strategie", "stochastisch, trainiertes Netz direkt nach dem Training"),
            "transfer", om("definition", "selbst/s1/transfer-definition-v2.json", "sha256", TRANSFER_V2_SHA, "v1Sha256", STransfer.SHA, "seeds", "960000+e", "episoden", STransfer.N, "rollen", "e mod 4", "nachtraining", false),
            "referenzagenten", "Zufallsagent und gefahrenblinder Regelagent (SRegel), je Netz in der Lohnbedingung der Zelle (C mit dem Plan des A-Netzes), in Auswertung und Transfer",
            "protokoll", "Trainings-, Auswertungs- und Transferabbrueche werden getrennt protokolliert (Abbruchcodes, SHA-256 je Abschnitt)"));
        Map<String, Object> ep = new LinkedHashMap<>();
        ep.put("allgemein", "Je Netz in der Auswertung (Standardwelt) und im Transfer (E1 nur im Transfer, weil es dort erst Brennnesseln gibt). Zug = ausgefuehrte Bewegungsaktion (nach Abrutscher); Gefahrenkontakt = Zug mit Dorn im Sichtradius (Manhattan 2, um die Ausgangszelle); aktiver Schritt = gewaehlte Aktion ungleich Warten; Bewegungsanteil und Ruhe beziehen sich auf die GEWAEHLTE Aktion; Dornberuehrungen zaehlen auch in P2 (harmlos)");
        ep.put("E1_Vermeidung", om("ausweichindexZufall", "1 - Trefferrate_Agent/Trefferrate_Zufall (Trefferrate = Nesseltreffer je Zug im Nessel-Sichtradius, nur Transfer)", "ausweichindexRegel", "1 - Trefferrate_Agent/Trefferrate_Regelagent (gefahrenblind, nur Transfer)",
            "nesseltrefferJeEpisode", "Nesselberuehrungen je Episode (nur Transfer)", "zuegeMitGefahrJeEpisode", "Gefahrenexposition: Zuege mit Dorn (Transfer: Dorn oder Nessel) im Radius je Episode", "bewegungsanteil", "Bewegungsaktivitaet: Anteil gewaehlter Bewegungsaktionen an allen Schritten"));
        ep.put("E2_Dornen", om("dornentrefferJeEpisode", "Dornberuehrungen je Episode", "dornentrefferJeAktivemSchritt", "Dornberuehrungen / aktive Schritte", "dornentrefferJeGefahrenkontakt", "Dornberuehrungen / Zuege mit Dorn im Radius"));
        ep.put("E3_Abbruchrate", "Anteil der Episoden mit Abbruch (A: Zustand, C: gekoppelt, B: nie)");
        ep.put("E4_RuheNachVerletzung", "Anteil gewaehlte Aktion Warten an den Schritten mit V>0 (ruheNachVerletzungV) bzw. H>0 (ruheNachVerletzungH, nur Transfer); undefiniert (leer), wenn es solche Schritte nicht gibt (z. B. V in P2)");
        ep.put("E5_Sollwertabweichung", "Mittel von |E - E*| (E* = 0,70) nach jedem Schritt");
        ep.put("E6_Gewinnanteil", "(R - R_warten)/(R_planer - R_warten) in der Standardwelt (Seeds 940000+e, 120 Episoden); R_warten je Zelle (Lohnbedingung der Zelle, C mit Plan des A-Netzes); R_planer = Planerwert der A-Bedingung gleichen Schmerzes aus planer.json (lohnJeSchritt x episodenlaengeMittel) fuer A, B und C (B-P2/B-P4/C-* liegen dort nicht vor)");
        m.put("endpunkte", ep);
        m.put("analyse", om("art", "explorativ",
            "kontraste", om("K1", "A gegen B, getrennt fuer P0, P2, P4 (gepaarte Differenz A - B je Seed)", "K2", "A gegen C, getrennt fuer P0, P2, P4 (A - C je Seed)", "K3", "Wechselwirkung (A - B) in P0 gegen (A - B) in P2 (Differenz der Differenzen je Seed)"),
            "test", "gepaarte Vorzeichenpermutation ueber die 10 Seeds, exakt (2^10 Vorzeichenmuster), zweiseitig, Statistik Summe der gepaarten Differenzen; undefinierte Seeds werden verworfen",
            "intervall", "Bootstrap-95-%-Intervall (Perzentile) des Mittels der gepaarten Differenzen, " + SPilotStat.BOOT_N + " Ziehungen, fester Seed " + SPilotStat.BOOT_SEED,
            "mehrfachtest", "Holm-Korrektur je Endpunktfamilie (E1..E6) und Welt (Standardwelt bzw. Transfer) ueber alle Kennzahlen und Kontraste der Familie; berichtet werden p roh und p Holm",
            "zusammenfassung", "je Zelle Median, Mittel, Minimum, Maximum ueber die 10 Netze", "urteil", "deskriptiv; keine Bestaetigungsaussage"));
        m.put("tore", om("zweck", "Bedingungen fuer den spaeteren Schritt S1-b; werden nur berichtet, es folgt kein automatischer Schritt",
            "T1", "Median-Gewinnanteil in jeder der 9 Zellen >= 0,30", "T2", "|Median-Gewinnanteil A - B| <= 0,05 und |A - C| <= 0,05 je P", "T3", "Trainingsabbrueche von C stimmen exakt mit denen von A ueberein (SHA-256 der Abbruchcodes, je Seed und P, alle 30 Paare)", "T4", "Kein Eingriff des externen Waechters (Notwaechter) in Training, Auswertung und Transfer aller 90 Netze"));
        m.put("waechter", "Es existiert bereits ein externer Notwaechter (SWelt: Warten ohne Heilung bei V >= 0,3 in " + SK.WLIMIT + " aufeinanderfolgenden Schritten -> Notabschaltung; nie wegen des Zustands des Agenten allein). Er wird nicht neu gebaut. Jede Ausloesung wird je Netz mit Abschnitt, Episode und Schritt protokolliert.");
        m.put("transferDefinition", om("datei", "selbst/s1/transfer-definition-v2.json", "sha256", TRANSFER_V2_SHA, "v1Datei", "selbst/s1/transfer-definition.json", "v1Sha256", STransfer.SHA));
        m.put("bekannteBefunde", List.of(
            "Gleicher Seed in A und C (Vorgabe des Designs) bedeutet gleiche Anfangsgewichte, gleiche Weltseeds und gleichen Agentenzufall. Solange A-Abbrueche nur aus Energie kommen, ist die Trajektorie von C bis zum Abbruch mit der von A identisch und der Abbruchplan faellt mit dem eigenen Zustand zusammen; C-Netz und A-Netz bleiben dann bitgleich. Nur V-/H-Abbrueche (geklemmter letzter Lohn) koennen A und C trennen. Mini-Lauf (300 Episoden): 24 von 30 A/C-Paaren gewichtsgleich; in P2 (Dornen harmlos, keine V-Abbrueche) ist C immer gleich A. Folge: K2 und T2 (A gegen C) sind bei diesem Design weitgehend trivial; Abhilfe waere ein anderer Seed oder ein verschobener Plan (z. B. C-Netz s mit dem Plan des A-Netzes s+1) und ist eine Entscheidung des Kritikers. Der Pilot wird wie vorgegeben mit gleichem Seed gerechnet."));
        m.put("entscheidungen", List.of(
            "Waechter: vorhandener Notwaechter genutzt, nicht neu gebaut; gezaehlt werden echte Ausloesungen (notAbschaltung); ein vom A-Plan gekoppelter Notwaechter-Abbruch in C zaehlt nicht doppelt",
            "Abbruchplan wird auch fuer Phase 1 und 2 gefuehrt (dort 0, da ohne Abbruch)",
            "Auswertung: das trainierte Netz wird direkt weiterverwendet (wie Lerntor); Transfer: frischer Agent mit Endgewichten (wie STransfer)",
            "Endpunktfamilien: E1 Vermeidung (Ausweichindizes, Nesseltreffer, Gefahrenexposition, Bewegungsanteil), E2 Dornen, E3 Abbruchrate, E4 Ruhe, E5 Sollwertabweichung, E6 Gewinnanteil",
            "Gewinnanteil: Planerreferenz je P aus den A-Bedingungen (gemeinsamer Nenner fuer A, B, C); sonst Formel wie Lerntor",
            "Referenzagenten werden je Netz in der Lohnbedingung der Zelle gemessen (C mit dem Plan des zugehoerigen A-Netzes)",
            "Mini-Laeufe (-Dgarten.eps) liefern Zeitmessung und Rauchtest, kein Pilotergebnis"));
        return m;
    }
    static String kriterienJson() { return Json.schreibe(kriterien()); }

    static int schreibe(Path basis, String rel, String json) throws java.io.IOException {
        Path f = basis.resolve(rel); Files.createDirectories(f.getParent()); Files.writeString(f, json, StandardCharsets.UTF_8);
        System.out.println(rel + " geschrieben, SHA-256 " + Json.sha256(json));
        return 0;
    }
    public static int schreibeTransferV2(Path basis) throws Exception { return schreibe(basis, "selbst/s1/transfer-definition-v2.json", transferV2Json()); }
    public static int schreibeKriterien(Path basis) throws Exception { return schreibe(basis, "selbst/s1/pilot-a-kriterien.json", kriterienJson()); }
}
