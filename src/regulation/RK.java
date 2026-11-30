package regulation;

/** Konstanten der Regulationsprobe (Welt wie Besitzprobe Versuch 2, aber drei Pflanzen, keine Voegel). */
public final class RK {
    private RK() {}

    /** Anzahl aktiver Pflanzen (3; Version 5: 2). Vor dem Start setzen. */
    public static int NPL = 3;
    public static final int N = 7, T = 120, AKT = 7, GIESSEN = 4, SCHEUCHEN = 5, WARTEN = 6, NP = 3, FENSTER = 48;
    public static final double WASSER = 0.40, VERDUNSTUNG = 0.05, FOLGE = 0.60, KAPPA = 0.03, MU = 0.84, SD = 0.34, KOSTEN = 0.02;
    /** Beobachtungsdimension: Agentenposition 2, relative Pflanzenpositionen 6, beobachtete Gesundheit 3, Abrutsch-Bit 1, Schaerfesignal 1. */
    public static final int OBS = 13;
    /** Fenstereintrag: beobachtete Gesundheit 3, Aktion 7, beobachtete Aenderung 3, Abrutsch-Bit 1, Signal 1. */
    public static final int EDIM = 15, PHI = OBS + FENSTER * EDIM, VW_IN = PHI + AKT, VW_OUT = 4;
    /** Schaerfe: Beobachtungsrauschen sigma = SIGMAX*(1-h), Abrutschwahrscheinlichkeit p = PMAX*(1-h). Vorab festgelegt (siehe regulation/v1/konstanten.json). */
    public static double SIGMAX = 0.15, PMAX = 0.30;
    /** Rauschstaerke des inneren Schaerfesignals s_obs = (1-h_schaerfe) + SIGS*N(0,1) (Version 2). */
    public static double SIGS = 0.10;
    /** Zusaetzlicher Belohnungsterm in RB: BONUS * Gesundheit der "Regulationspflanze" je Takt. */
    public static double BONUS = 0.5;
    /** Latente Schaerfe-Pflanze (RK0, RB, entkoppelt): Ornstein-Uhlenbeck mit diesen Mittel-/Streuungswerten. */
    public static double MUS = 1.1, SDS = 0.45;

    public static double sigmaSchritt(double sd) { return sd * Math.sqrt(KAPPA * (2 - KAPPA)); }
}
