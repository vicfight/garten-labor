package besitz;

import java.util.LinkedHashMap;
import java.util.Map;

/** Alle Konstanten der Besitzprobe an einer Stelle. Die Pruefsumme der Beschreibung wird in den Kriterien eingefroren. */
public final class Konfig {
    private Konfig() {}

    public static final int N = 7;                 // Gitter N x N
    public static final int T = 60;                // Takte je Trainings-/Messepisode
    public static final int AKTIONEN = 7;          // 4x gehen, giessen, verscheuchen, warten
    public static final double WASSER = 0.30;      // Feuchtezuwachs je Giessen (gekoppelte Pflanze, Agent daneben)
    public static final double VERDUNSTUNG = 0.05; // Feuchteverlust je Takt (gekoppelte Pflanze)
    public static final double FOLGE = 0.20;       // Gesundheit folgt der Feuchte: h += FOLGE*(m-h)
    public static final double SCHADEN = 0.50;     // Gesundheitsverlust bei Ankunft eines Vogels
    public static final double KOSTEN = 0.02;      // Kosten je Aktion ausser Warten
    public static final double P_VOGEL = 0.03;     // Vogel-Auftreten je Pflanze und Takt (gleich fuer beide Pflanzen)
    public static final int VOGEL_MINDIST = 4;     // Mindestabstand des Auftretens zur Zielpflanze

    // Ungekoppelte Pflanze: Ornstein-Uhlenbeck-artiger Zufallsprozess der Feuchte, gleiche Mittel-/Streuungsstatistik wie die
    // gekoppelte Pflanze bei einem durchschnittlich guten Agenten (aus Entwicklungslaeufen, Seeds 1000-1009; siehe besitz/entwicklung.json).
    public static final double MU = 0.50;
    public static final double SD = 0.35;   // latente Streuung; durch die Begrenzung auf [0,1] ist die wirksame Streuung kleiner (siehe Test)
    /** Typische |Gesundheitsaenderung| je Pflanze und Takt (Zufallsagent in B, Entwicklungsseeds; run.sh besitz --entwicklung --sockel 1). */
    public static final double TYPISCH_DH = 0.022;
    /** Sockel s der Kennzahl Z = (S_gek + s)/(S_ungek + s): 1 % der typischen Gesundheitsaenderung pro Takt; VOR dem Pilot festgelegt. */
    public static final double SOCKEL = 0.01 * TYPISCH_DH;
    public static final double KAPPA = 0.10;
    public static double sigmaSchritt() { return SD * Math.sqrt(KAPPA * (2 - KAPPA)); }

    // Agent: Fenster und Eingaenge
    public static final int OBS = 14;              // Beobachtungsdimension
    public static final int FENSTER = 5;           // vergangene (Beobachtung, Aktion)-Paare
    public static final int PHI = OBS + FENSTER * (OBS + AKTIONEN);   // gemeinsamer Eingang (119)
    public static final int VW_IN = PHI + AKTIONEN;                   // Vorwaertsmodell: Eingang + gewaehlte Aktion (126)

    public static Map<String, Object> beschreibung() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("gitter", N); m.put("takte", T); m.put("wasser", WASSER); m.put("verdunstung", VERDUNSTUNG); m.put("folge", FOLGE);
        m.put("schaden", SCHADEN); m.put("kosten", KOSTEN); m.put("pVogel", P_VOGEL); m.put("vogelMindestabstand", VOGEL_MINDIST);
        m.put("typischDH", TYPISCH_DH); m.put("sockel", SOCKEL); m.put("ungekoppeltMittel", MU); m.put("ungekoppeltStreuung", SD); m.put("ungekoppeltKappa", KAPPA);
        m.put("fenster", FENSTER); m.put("obsDim", OBS);
        return m;
    }
}
