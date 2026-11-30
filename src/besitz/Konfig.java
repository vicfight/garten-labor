package besitz;

import java.util.LinkedHashMap;
import java.util.Map;

/** Alle Konstanten der Besitzprobe an einer Stelle. Die Pruefsumme der Beschreibung wird in den Kriterien eingefroren. */
public final class Konfig {
    private Konfig() {}

    public static final int N = 7;                 // Gitter N x N
    public static int VERSION = 1;                 // 1 = Versuch 1 (abgebrochen), 2 = Versuch 2; setze(...) VOR dem Start von Threads aufrufen
    public static int T = 60;                      // Takte je Trainings-/Messepisode
    public static final int AKTIONEN = 7;          // 4x gehen, giessen, verscheuchen, warten
    public static double WASSER = 0.30;      // Feuchtezuwachs je Giessen (gekoppelte Pflanze, Agent daneben)
    public static double VERDUNSTUNG = 0.05; // Feuchteverlust je Takt (gekoppelte Pflanze)
    public static double FOLGE = 0.20;       // Gesundheit folgt der Feuchte: h += FOLGE*(m-h)
    public static final double SCHADEN = 0.50;     // Gesundheitsverlust bei Ankunft eines Vogels
    public static final double KOSTEN = 0.02;      // Kosten je Aktion ausser Warten
    public static double P_VOGEL = 0.03;     // Vogel-Auftreten je Pflanze und Takt (gleich fuer beide Pflanzen)
    public static final int VOGEL_MINDIST = 4;     // Mindestabstand des Auftretens zur Zielpflanze

    // Ungekoppelte Pflanze: Ornstein-Uhlenbeck-artiger Zufallsprozess der Feuchte, gleiche Mittel-/Streuungsstatistik wie die
    // gekoppelte Pflanze bei einem durchschnittlich guten Agenten (aus Entwicklungslaeufen, Seeds 1000-1009; siehe besitz/entwicklung.json).
    public static double MU = 0.50;
    public static double SD = 0.35;   // latente Streuung; durch die Begrenzung auf [0,1] ist die wirksame Streuung kleiner (siehe Test)
    /** Typische |Gesundheitsaenderung| je Pflanze und Takt (Zufallsagent in B, Entwicklungsseeds; run.sh besitz --entwicklung --sockel 1). */
    public static double TYPISCH_DH = 0.022;
    /** Sockel s der Kennzahl Z = (S_gek + s)/(S_ungek + s): 1 % der typischen Gesundheitsaenderung pro Takt; VOR dem Pilot festgelegt. */
    public static double SOCKEL = 0.01 * TYPISCH_DH;
    public static double KAPPA = 0.10;
    public static double sigmaSchritt() { return SD * Math.sqrt(KAPPA * (2 - KAPPA)); }

    // Agent: Fenster und Eingaenge
    public static final int OBS = 14;              // Beobachtungsdimension
    public static int FENSTER = 5;                 // vergangene Schritte im Fenster
    public static int EDIM = OBS + AKTIONEN;       // Dimension eines Fenstereintrags (v1: Beobachtung + Aktion; v2 kompakt)
    public static int PHI = OBS + FENSTER * EDIM;  // gemeinsamer Eingang
    public static int VW_IN = PHI + AKTIONEN;      // Vorwaertsmodell: Eingang + gewaehlte Aktion

    /** Versuch 2: Giessen wirkt deutlicher und schneller; keine Voegel; ungekoppelte Pflanze mit langsamem Zufallsprozess (kleines Schrittrauschen). */
    public static final double V2_MU = 0.84, V2_SD = 0.34, V2_TYPISCH_DH = 0.028;   // werden vor dem Pilot aus Entwicklungslaeufen festgelegt (siehe besitz/v2/konfig.txt)

    /** Trainingsmaximum Versuch 2 (vorab festgelegt). */
    public static final int TRAIN_MAX_V2 = 20000;

    public static void setze(int version, int fenster) {
        VERSION = version; FENSTER = fenster;
        if (version == 1) {
            T = 60; WASSER = 0.30; VERDUNSTUNG = 0.05; FOLGE = 0.20; P_VOGEL = 0.03; KAPPA = 0.10; MU = 0.50; SD = 0.35; TYPISCH_DH = 0.022; EDIM = OBS + AKTIONEN;
        } else {
            T = 60; WASSER = 0.40; VERDUNSTUNG = 0.05; FOLGE = 0.60; P_VOGEL = 0.0; KAPPA = 0.03; MU = V2_MU; SD = V2_SD; TYPISCH_DH = V2_TYPISCH_DH; EDIM = 4 + 2 + AKTIONEN + 2;
        }
        SOCKEL = 0.01 * TYPISCH_DH;
        PHI = OBS + FENSTER * EDIM; VW_IN = PHI + AKTIONEN;
    }

    public static Map<String, Object> beschreibung() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gitter", N); m.put("takte", T); m.put("wasser", WASSER); m.put("verdunstung", VERDUNSTUNG); m.put("folge", FOLGE);
        m.put("schaden", SCHADEN); m.put("kosten", KOSTEN); m.put("pVogel", P_VOGEL); m.put("vogelMindestabstand", VOGEL_MINDIST);
        m.put("typischDH", TYPISCH_DH); m.put("sockel", SOCKEL); m.put("ungekoppeltMittel", MU); m.put("ungekoppeltStreuung", SD); m.put("ungekoppeltKappa", KAPPA);
        m.put("version", VERSION); m.put("fenster", FENSTER); m.put("obsDim", OBS);
        return m;
    }
}
