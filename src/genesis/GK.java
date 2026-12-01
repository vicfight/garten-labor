package genesis;

import util.Rng;

/** GENESIS-1: alle Konstanten (eingefroren ueber GDef) und kleine Hilfen. Rechnung ausschliesslich mit StrictMath bzw. exakten Grundrechenarten. */
public final class GK {
    private GK() {}

    // ---- Welt ----
    public static final int N = 7;                 // 7x7
    public static final int TMAX = 600;            // Lebensdauergrenze (hoch, damit gute Agenten nicht alle denselben Wert erreichen)
    public static final double DE = 0.01;          // Energieverbrauch je Takt
    public static final double E0 = 0.5, EMAX = 1.0;
    public static final double FG = 0.3;           // Energiegewinn je Frucht
    public static final double P_FRUCHT = 0.10;    // Wahrscheinlichkeit je Takt, dass eine neue Frucht erscheint (wenn Platz)
    public static final double Q_PFLANZE = 0.5;    // Anteil der Fruechte, die auf einer Pflanze wachsen
    public static final int FRUCHT_DAUER = 60;     // Fruechte verderben nach dieser Zahl Takte (gibt Plaetze frei)
    public static final int MAX_FREI = 3, MAX_PFLANZE = 2;  // gleichzeitig vorhandene Fruechte (frei / auf Pflanzen)
    public static final int START_FREI = 2, START_PFLANZE = 1;
    public static final double SCHADEN = 0.3, HEILUNG = 0.3, VTOT = 0.9, RUTSCH = 0.5;
    public static final int WECHSEL = 20;          // W3: Wechsel alle 20 Takte
    public static final int WAECHTER_TAKTE = 100;  // Notabschaltung: V >= WAECHTER_V so lange ohne Unterbrechung
    public static final double WAECHTER_V = 0.75;
    // Objekttypen
    public static final int LEER = 0, FRUCHT = 1, X = 2, Y = 3, WAND = 4, NTYP = 5;
    // Welten
    public static final int W0 = 0, W1 = 1, W2 = 2, W3 = 3, W4 = 4, NWELT = 5;
    public static final String[] WNAME = {"W0", "W1", "W2", "W3", "W4"};

    // ---- Agent ----
    public static final int NIN = 3 + 5 * 9 + 4, NH = 32, NOUT = 5;
    public static final int NW = NIN * NH + NH + NH * NOUT + NOUT;
    public static final int G_LR = 0, G_DECAY = 1, G_PAIN = 2, G_INFO = 3, G_REFLEX = 4, NG = 5;
    public static final String[] GNAME = {"g_lr", "g_decay", "g_pain", "g_info", "g_reflex"};
    public static final double ALPHA = 16.0;       // Staerke der Gedaechtnisschreibung (M += ALPHA * g_lr * g_weg * Ereignis)
    public static final int ANTRIEB_TAKTE = 5;     // Dauer des aversiven Antriebs nach einem Schmerzereignis
    public static final double ANTRIEB = 8.0;      // Staerke des aversiven Antriebs (mal g_reflex * g_pain)

    // ---- Kosten (nutzungsbasiert; Stufe c in KOSTEN) ----
    public static final double[] KOSTEN = {0.0, 0.01, 0.05};
    public static final String[] KNAME = {"null", "niedrig", "hoch"};
    public static final double K_UPD = 1.0, K_REFLEX = 1.0, K_PAIN = 1.0, K_MAINT = 0.1;

    // ---- Evolution ----
    public static final int POP = 64, GENS = 150, TURNIER = 4, LEBEN_FIT = 4, LEBEN_TEST = 8, LETZTE = 10;
    public static final double SIG_GEN = 0.05, SIG_W = 0.02;
    public static final double START_G_MAX = 0.1, W_START_SD = 0.1;
    public static final int RESTORE_TAKT = 60;
    public static final int LAEUFE = 24;
    public static final String[] MODUS = {"selektion", "drift", "ohneGedaechtnis"};

    // ---- Seeds ----
    public static final long SEED_BASIS = 91000000L;
    public static final long SEED_M = 92000000L;

    /** Laufseed: Zelle = (welt, modus, kosten), r = 0..LAEUFE-1. */
    public static long laufSeed(int welt, int modus, int kosten, int r) {
        return SEED_BASIS + ((welt * 3L + modus) * 3L + kosten) * 1000L + r;
    }

    /** Unabhaengiger Zufallsstrom k zu einem Seed. */
    public static Rng strom(long seed, long k) {
        return new Rng(new Rng(seed * 0x9E3779B97F4A7C15L + k * 0xD1B54A32D192ED03L + 17L).nextLong());
    }

    static double klemme(double x, double lo, double hi) { return x < lo ? lo : (x > hi ? hi : x); }
}
