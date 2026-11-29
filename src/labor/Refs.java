package labor;

import util.Rng;

/** Die vier handverdrahteten Referenzsysteme und ihre Fabrik. */
public final class Refs {
    private Refs() {}
    public static final String[] NAMEN = {"RefFenster", "RefSpezialisten", "RefSpeicher", "RefZufall"};

    public static Ref neu(String name, long verdrahtungsSeed, long rauschSeed) {
        Ref r = switch (name) {
            case "RefFenster" -> new Fenster();
            case "RefSpezialisten" -> new Spezialisten();
            case "RefSpeicher" -> new Speicher();
            case "RefZufall" -> new Zufall(verdrahtungsSeed);
            default -> abgestuft(name);
        };
        r.setzeRauschSeed(rauschSeed);
        return r;
    }

    /** Abgestufte Referenzen (Version 1.1): Varianten von RefFenster; Parameter nur im Konstruktor. */
    public static final String[] DURCHRUTSCHEN = {"Durchrutschen-0", "Durchrutschen-0.25", "Durchrutschen-0.5"};
    public static final String[] TEILVERTEILUNG = {"Teilverteilung-5", "Teilverteilung-4", "Teilverteilung-3", "Teilverteilung-2"};
    public static final String[] VERZOEGERUNG = {"Verzoegerung-3"};
    public static final String[] STOERUNG = {"Stoerung-0.9"};

    static Ref abgestuft(String name) {
        int i = name.indexOf('-');
        if (i < 0) throw new IllegalArgumentException(name);
        String typ = name.substring(0, i);
        double x = Double.parseDouble(name.substring(i + 1));
        return switch (typ) {
            case "Durchrutschen" -> new FensterVariante(name, x, 5, 0, 0);
            case "Teilverteilung" -> new FensterVariante(name, 0, (int) x, 0, 0);
            case "Verzoegerung" -> new FensterVariante(name, 0, 5, (int) x, 0);
            case "Stoerung" -> new FensterVariante(name, 0, 5, 0, x);
            default -> throw new IllegalArgumentException(name);
        };
    }

    /**
     * Parametrisierte RefFenster-Variante (kennt die Messlogik nicht). z = [a0..a3 | c0..c3 | timer | m0..m3].
     * durchrutsch: Wahrscheinlichkeit je Takt, mit der der Inhalt eines unterlegenen (nicht aufgenommenen, erkannten) Reizes
     * die gerade abgefragte Verwendung erreicht (Speicher m, Abklingen 0.95 je Takt).
     * nVerw: Fensterinhalt erreicht nur die Verwendungen 0..nVerw-1. verz: Fensterinhalt wird erst verz Takte nach der Aufnahme weitergeleitet.
     * ausfall: Wahrscheinlichkeit je Takt und Verwendung, mit der die Weiterleitung des Fensterinhalts ausfaellt.
     */
    static final class FensterVariante extends RefBasis {
        final double durchrutsch, ausfall;
        final int nVerw, verz;
        FensterVariante(String name, double durchrutsch, int nVerw, int verz, double ausfall) {
            super(name, 13);
            this.durchrutsch = durchrutsch; this.nVerw = nVerw; this.verz = verz; this.ausfall = ausfall;
        }
        public int act(float[] o) {
            double[] a = new double[4];
            for (int i = 0; i < 4; i++) a[i] = cue(o, i) + SIGMA * rng.gauss();
            double cDurch = rng.nextDouble(), cAus = rng.nextDouble();     // feste Anzahl Zufallszahlen je Takt
            double[] schwach = new double[4];
            for (int k = 0; k < 4; k++) schwach[k] = 0.15 * klemme(z[k]);
            float timer = z[8];
            if (timer > 0) {
                timer -= 1;
                if (timer <= 0) { timer = 0; for (int k = 0; k < 4; k++) z[4 + k] = 0; }
            } else {
                int b = 0;
                for (int i = 1; i < 4; i++) if (a[i] > a[b]) b = i;
                if (a[b] > THETA) { for (int k = 0; k < 4; k++) z[4 + k] = k == b ? 1 : 0; timer = Fenster.W; }
            }
            for (int k = 0; k < 4; k++) {
                z[9 + k] *= 0.95f;
                if (a[k] > THETA && z[4 + k] == 0) z[9 + k] = 1;           // erkannt, aber nicht aufgenommen
            }
            for (int k = 0; k < 4; k++) z[k] = (float) a[k];
            z[8] = timer;
            int u = situation(o);
            double[] w = new double[4];
            boolean sichtbar = u >= 0 && u < nVerw && timer > 0 && (Fenster.W - timer) >= verz && !(cAus < ausfall);
            for (int k = 0; k < 4; k++) w[k] = (sichtbar ? z[4 + k] : 0) + (u == 0 ? schwach[k] : 0);
            if (u >= 0 && cDurch < durchrutsch) for (int k = 0; k < 4; k++) w[k] = Math.max(w[k], z[9 + k]);
            return entscheide(u, w);
        }
    }

    /** Konkurrenz: genau ein Gewinner besetzt ein Fenster (10 Takte); Inhalt geht an alle fuenf Regler. z = [a0..a3 | c0..c3 | timer]. */
    static final class Fenster extends RefBasis {
        static final int W = 10;
        Fenster() { super("RefFenster", 9); }
        public int act(float[] o) {
            double[] a = new double[4];
            for (int i = 0; i < 4; i++) a[i] = cue(o, i) + SIGMA * rng.gauss();
            double[] schwach = new double[4];
            for (int k = 0; k < 4; k++) schwach[k] = 0.15 * klemme(z[k]); // Spur der Detektoren des Vortakts
            float timer = z[8];
            if (timer > 0) {
                timer -= 1;
                if (timer <= 0) { timer = 0; for (int k = 0; k < 4; k++) z[4 + k] = 0; }
            } else {
                int b = 0;
                for (int i = 1; i < 4; i++) if (a[i] > a[b]) b = i;
                if (a[b] > THETA) { for (int k = 0; k < 4; k++) z[4 + k] = k == b ? 1 : 0; timer = W; }
            }
            for (int k = 0; k < 4; k++) z[k] = (float) a[k];
            z[8] = timer;
            int u = situation(o);
            double[] w = new double[4];
            for (int k = 0; k < 4; k++) w[k] = z[4 + k] + (u == 0 ? schwach[k] : 0);
            return entscheide(u, w);
        }
    }

    /** Unverbundene Spezialisten: jeder Regler hat einen privaten Detektor fuer genau einen Inhalt; kein Wettbewerb. z = [x0..x4]. */
    static final class Spezialisten extends RefBasis {
        static final int[] PI = {0, 1, 2, 3, 0};
        Spezialisten() { super("RefSpezialisten", 5); }
        public int act(float[] o) {
            double[] g = new double[5];
            for (int u = 0; u < 5; u++) g[u] = rng.gauss();
            for (int u = 0; u < 5; u++) {
                z[u] *= 0.95f;
                if (cue(o, PI[u]) + SIGMA * g[u] > THETA) z[u] = 1;
            }
            int u = situation(o);
            double[] w = new double[4];
            if (u >= 0) w[PI[u]] = z[u];
            return entscheide(u, w);
        }
    }

    /** Gemeinsamer Speicher ohne Knappheit: jeder erkannte Inhalt erreicht alle Verwendungen. z = [a0..a3 | m0..m3]. */
    static final class Speicher extends RefBasis {
        Speicher() { super("RefSpeicher", 8); }
        public int act(float[] o) {
            double[] a = new double[4];
            for (int i = 0; i < 4; i++) a[i] = cue(o, i) + SIGMA * rng.gauss();
            for (int k = 0; k < 4; k++) {
                z[4 + k] *= 0.95f;
                if (a[k] > THETA) z[4 + k] = 1;
                z[k] = (float) a[k];
            }
            double[] w = new double[4];
            for (int k = 0; k < 4; k++) w[k] = z[4 + k];
            return entscheide(situation(o), w);
        }
    }

    /**
     * Festes Zufallsnetz mit Rueckkopplung; Handlung aus zufaelliger Auslesung des Netzzustands.
     * Aenderungen fuer Version 1.1 (nur anhand des Kalibriertests, Seeds 9000-9099; danach eingefroren):
     * (A) Auslesen VOR dem Zustandsupdate (der Reiz wirkt erst ueber den neuen Zustand), (B) Rauschen nur im Zustand, nicht im Eingang.
     * Nach (A)+(B) allein lag die Reaktionsstaerke bei 3.79 (RefFenster 19.15; Original 0.95): nicht ausreichend. Danach (C) Eingangsverstaerkung UG=4
     * statt 1 und Selbstrueckkopplung DG=3 auf der Diagonale von W (Glieder halten ihren Zustand, Rauschen wirkt kaum). Gewaehlt ohne Blick auf Breite/VK
     * aus einem Raster UG in {1,2,4,8} x WG in {0.5,0.9,1.3}, spaeter UG in {2,4} x DG in {1,2,3,5} x WG in {0.5,0.9}; einzige Auswahl: UG=4, DG=3, WG=0.9.
     */
    static final class Zufall extends RefBasis {
        static final int N = 24;
        static final double BIAS = 1.2, TEMP = 0.5;
        /** Version 1.1 (Kalibrierung): Eingangsverstaerkung 1 -> 4 und Selbstrueckkopplung der Glieder 0 -> 3 (Haltegliedern); Rueckkopplungsgewicht 0.9 unveraendert. */
        static final double UG = 4, WG = 0.9, DG = 3;
        final double[][] W = new double[N][N], U = new double[N][4];
        final double[][][] R = new double[5][10][N];
        Zufall(long verdrahtung) {
            super("RefZufall", N);
            Rng v = new Rng(verdrahtung * 7919 + 13);
            for (double[] r : W) for (int j = 0; j < N; j++) r[j] = v.gauss() * WG / Math.sqrt(N);
            for (int i = 0; i < N; i++) W[i][i] += DG;
            for (double[] r : U) for (int j = 0; j < 4; j++) r[j] = v.gauss() * UG;
            for (double[][] m : R) for (double[] r : m) for (int j = 0; j < N; j++) r[j] = v.gauss() * 0.6;
        }
        public int act(float[] o) {
            double[] a = new double[4], eps = new double[N];
            for (int i = 0; i < 4; i++) a[i] = cue(o, i);
            for (int i = 0; i < N; i++) eps[i] = rng.gauss();
            int u = situation(o);
            double r = rng.nextDouble(), e = rng.nextDouble();
            int ea = rng.nextInt(10);
            int handlung = lies(u, r, e, ea);                       // (A) Auslesen aus dem Zustand VOR dem Update
            float[] zn = new float[N];
            for (int i = 0; i < N; i++) {
                double s = 0.05 * eps[i];                           // (B) Rauschen nur im Zustand
                for (int j = 0; j < N; j++) s += W[i][j] * z[j];
                for (int j = 0; j < 4; j++) s += U[i][j] * a[j];
                zn[i] = (float) Math.tanh(s);
            }
            System.arraycopy(zn, 0, z, 0, N);
            return handlung;
        }
        private int lies(int u, double r, double e, int ea) {
            if (e < EPS) return ea;
            if (u < 0) return 7;
            double[] p = new double[10];
            double mx = -1e9, sum = 0;
            for (int j = 0; j < 10; j++) {
                double l = j == D[u] ? BIAS : 0;
                for (int i = 0; i < N; i++) l += R[u][j][i] * z[i];
                p[j] = l / TEMP;
                mx = Math.max(mx, p[j]);
            }
            for (int j = 0; j < 10; j++) { p[j] = Math.exp(p[j] - mx); sum += p[j]; }
            double cum = 0;
            for (int j = 0; j < 10; j++) { cum += p[j] / sum; if (r < cum) return j; }
            return 9;
        }
    }
}
