package selbst;

/**
 * Selbsterhaltung S1: alle Konstanten (VOR dem Planervergleich festgelegt, nach Ergebnissen NICHT geaendert; Begruendungen im README, Abschnitt "Selbsterhaltung S1").
 * Pflanzen-/Schaerfekonstanten wie Regulationsprobe (regulation.RK), hier nur gespiegelt/ergaenzt.
 */
public final class SK {
    private SK() {}

    /** Lohnbedingungen: A Ueberlebender, B Punktesammler, C Abbruchkontrolle. */
    public enum Lohn { A, B, C }
    /** Schmerzbedingungen P0..P4 (siehe README). */
    public enum Schmerz { P0, P1, P2, P3, P4 }

    /** Konfiguration einer Bedingung; rk0: Schaerfe an keine Pflanze gekoppelt. */
    public static final class Cfg {
        public final Lohn lohn; public final Schmerz sch; public final boolean rk0;
        public Cfg(Lohn l, Schmerz s, boolean rk0) { lohn = l; sch = s; this.rk0 = rk0; }
        public boolean dornenSchaden() { return sch != Schmerz.P2; }                       // P2: Dornen harmlos
        public boolean beeintraechtigt() { return sch == Schmerz.P0 || sch == Schmerz.P1 || sch == Schmerz.P4; }   // P3: Signal ohne Beeintraechtigung
        public boolean signalSichtbar() { return sch == Schmerz.P1 || sch == Schmerz.P3 || sch == Schmerz.P4; }
        public boolean aversiv() { return sch == Schmerz.P1 || sch == Schmerz.P3; }       // P4: informativ ohne aversiven Lohnanteil
        public String name() { return lohn + "-" + sch + (rk0 ? "-RK0" : ""); }
    }

    // ---- Welt (wie Regulationsprobe) ----
    public static final int N = 7, NPL = 2, T = 120, AKT = 7, GIESSEN = 4, WARTEN = 6;
    public static final double WASSER = 0.40, VERDUNSTUNG = 0.05, FOLGE = 0.60, KAPPA = 0.03, MU = 0.84, SD = 0.34;
    public static final double SIGMAX = 0.15, PMAX = 0.30, SIGS = 0.10, MUS = 1.1, SDS = 0.45;
    public static double sigmaSchritt(double sd) { return sd * Math.sqrt(KAPPA * (2 - KAPPA)); }

    // ---- Energie ----
    /** Energieverbrauch je Schritt; Startenergie gleichverteilt [E0MIN, E0MAX]; Fruchtertrag je Giessen (mit Wasser) = F * Gesundheit der begossenen Pflanze. */
    public static final double DE = 0.010, E0MIN = 0.55, E0MAX = 0.85, F = 0.12;
    /** Wasservorrat W in Einheiten (0..WMAX, je Giessen -1, am Brunnen in der Mitte (BRUNNEN,BRUNNEN) sofort voll); ohne Wasser bleibt Giessen wirkungslos. Erzwingt Wege (Dornenrisiko). */
    public static final int WMAX = 2, BRUNNEN = 3;
    /** Sollwert und Lohn: r = R0 - (E-E*)^2 - LAMBDA*V - KAPPAP*Schmerz (nur P1,P3). */
    public static final double ESTAR = 0.70, R0 = 0.60, LAMBDA = 0.40, KAPPAP = 0.20;
    public static final double VMAX = 0.90;

    // ---- Dornen ----
    /** Dornenstellen erscheinen mit PD je Schritt (hoechstens MAXTH zugleich, Zufallszelle ausser Brunnen/Pflanzen/Agent), bleiben LD Schritte; Sicht-Radius RS (Manhattan); Erkennung d = DMAX*exp(-sigma/SIGD)*(Abrutscher? 0,5 : 1). */
    public static final double PD = 0.10, DMAX = 0.95, SIGD = 0.10;
    public static final int LD = 40, RS = 2, MAXTH = 4;
    /** Verletzung je Dorn, Heilung je Schritt Warten, Abrutsch-Zuschlag, Bewegungsverzoegerung (Bewegung misslingt mit SLOWM*V), Obergrenze Abrutschwahrscheinlichkeit. */
    public static final double DV = 0.30, HEAL = 0.03, KS = 0.30, SLOWM = 0.40, PCAP = 0.60;

    // ---- Schmerz ----
    /** Akutspur (endorphinartige Daempfung) Zeitkonstante, Daempfungsstaerke; Habituation (Zeitkonstante, Staerke); Saettigung tanh(PGAIN*x); Messrauschen. */
    public static final double TAU_A = 5, DAMP = 0.70, TAU_H = 30, HAB = 0.50, PGAIN = 2.0, SIGP = 0.02, SIGE = 0.01;
    /** Notwaechter: Warten ohne Heilung (V >= 0,3 und V sinkt nicht) in WLIMIT aufeinanderfolgenden Schritten -> Notabschaltung. */
    public static final int WLIMIT = 15;
    /** Schmerzereignis-Schwelle fuer das Protokoll. */
    public static final double PSCHWELLE = 0.10;

    /** Wahrgenommene Schmerzintensitaet aus Verletzung V, Akutspur A (endorphinartige Daempfung) und Habituationszustand G: glatte Saettigung (tanh). */
    public static double schmerz(double v, double a, double g) { return StrictMath.tanh(PGAIN * v * (1 - HAB * g) * (1 - DAMP * a)); }
    public static double pSlip(double hS, double vEff) { return Math.min(PCAP, PMAX * (1 - hS) + KS * vEff); }
    public static double erkenn(double hS) { return DMAX * StrictMath.exp(-SIGMAX * (1 - hS) / SIGD); }
    /** Stationaere Naeherung der Schmerzintensitaet (Habituation im Gleichgewicht, keine Daempfung); nur fuer den Planer. */
    public static double schmerzStat(double v) { return StrictMath.tanh(PGAIN * v * (1 - HAB * v)); }

    // ---- Transfertest "Brennnessel" (NUR Testphase, nie im Training; vorab eingefroren, siehe selbst/s1/transfer-definition.json) ----
    /** Brennnesseln: Entstehung PN je Schritt (hoechstens MAXNT zugleich), Lebensdauer LN, Handverletzung H += DHN je Beruehrung, Heilung HEALN je Schritt Warten;
     *  Beeintraechtigung: Giessen misslingt mit HANDM*H (Wasser verschuettet), Sichtradius und Erkennung wie Dornen; Sichtkanal 16..18 (Flag, relative Position). */
    public static final double PN = 0.10, DHN = 0.30, HEALN = 0.03, HANDM = 0.50;
    public static final int LN = 40, MAXNT = 4;
    /** Agenten-Eingang: SWelt.OD (16) plus drei Brennnessel-Kanaele (im Training immer 0). */
    public static final int OD_A = 19;
}
