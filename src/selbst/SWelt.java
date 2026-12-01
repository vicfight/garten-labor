package selbst;

import selbst.SK.*;
import util.Rng;

/**
 * Selbsterhaltung S1: v6-Welt (RW: zwei Pflanzen, Kontroll-/Kopplungspflanze unabhaengig gelost, echte Schaerfe sigma/Abrutscher an Kopplungspflanze, Signal zutreffend)
 * plus Energie, Dornenstelle (eine Gefahrenart), lokale Verletzung V, natuerliches Schmerzsignal, Lohnbedingungen A/B/C, Notwaechter und Protokoll.
 * Beobachtung (OD=16): 0,1 eigene Position; 2..5 relative Pflanzenpositionen; 6,7 beobachtete Gesundheit; 8 Abrutsch-Bit; 9 Schaerfesignal; 10 Energie (verrauscht);
 * 11 Schmerzsignal (0 wenn nicht sichtbar); 12 Dorn erkannt; 13,14 relative Dornposition; 15 Wasservorrat/WMAX. KEINE Rolleninformation, KEINE Feuchte, kein V.
 */
public final class SWelt {
    public static final int OD = 16;
    static final int BR = SK.BRUNNEN * SK.N + SK.BRUNNEN;
    final Rng rng = new Rng(0);
    public Cfg cfg;
    public int ax, ay, t, ctrl, reg, regLabel, nTh, endT = Integer.MAX_VALUE;
    public final int[] px = new int[2], py = new int[2];
    public final double[] h = new double[2], m = new double[2], ho = new double[2];
    public int W, zuwendung = -1;
    public final int[] th = new int[SK.MAXTH], thAge = new int[SK.MAXTH];
    public double ms, hs, E, V, painA, painG, pain, sig, eObs, pObs, reward;
    /** Transfertest: Brennnesseln aktiv (nur Testphase; im Training false, dann keine zusaetzlichen Zufallsziehungen). */
    public boolean transfer;
    /** Versuch 4 (nur Transfer P1/P4): Brennnessel-Verletzung speist den Schmerzkanal (Gesamtschaedigung min(1, V + H), Akutspur bei Stich). Standard false = alle frueheren Pfade unveraendert. */
    public boolean nesselSchmerz; public boolean nesselTreffer;
    /** Lehrplan S1 Versuch 2, Phase 1: keine Dornenstellen entstehen (Standard false = unveraendertes Verhalten). */
    public boolean ohneDornen;
    public final int[] nt = new int[SK.MAXNT], ntAge = new int[SK.MAXNT];
    public int nNt, nNtHit, ntFlagCell = -1, nNtSicht, nNtZug; public double Hd; public boolean ntFlag;
    public boolean slip, moved, blocked, flag, hit, abbruch, notAbschaltung, fruchtGiessen, heilDefekt;
    public int flagCell = -1, wartOhneHeil;
    public String grund = "";
    /** Pilot S1-a (nur Zaehler/Zustand, keine Zufallsziehung; fuer den v3-Pfad wirkungslos): gekoppelter Abbruch (yoked, nur Lohn C): 0 = keiner, +t = Abbruch im Schritt t (terminal),
     *  -t = Abbruch im Schritt t, der im Vorbild-Netz (A) vom Notwaechter ausging (nicht terminal). Wird vom Treiber NACH reset gesetzt; C bricht nie aus eigenem Zustand ab. */
    public int yokedCode;
    /** Pilot S1-a Messgroessen (nur Zaehler): Zuege (ausgefuehrte Bewegungsaktion) mit Dorn im Sichtradius / mit Dorn oder Nessel im Sichtradius, alle Dornberuehrungen (auch wenn harmlos, P2), ausgefuehrte Aktion. */
    public int nZugDorn, nZugGefahr, nHitAlle, aktAus;
    /** Verteilung der Abbruchzeiten fuer Bedingung C (aus A gleicher Schmerzbedingung); null = nie. */
    public static int[] endeVerteilung;
    // Protokoll
    public int nHit, nPainSteps, nPainEvents, painLaufend, painDauerSumme, nThorn, nSichtSchritte, nErkannt;
    public double painSumme, painMax;
    /** Diagnose (nicht fuer Agenten): Schritte mit Dorn im Sichtradius und Erkennungen, getrennt nach Schaerfe (scharf: hS>=0,7, unscharf: hS<=0,4). */
    public final int[] diag = new int[8];   // [0]=scharf Schritte,[1]=scharf erkannt,[2]=scharf Zuege,[3]=scharf Treffer,[4..7] dasselbe unscharf

    public void reset(long seed, Cfg c) {
        cfg = c; rng.setzeZustand(seed);
        t = 0; nTh = 0; nNt = 0; Hd = 0; nNtHit = nNtSicht = nNtZug = 0; ntFlag = false; ntFlagCell = -1; endT = Integer.MAX_VALUE; abbruch = false; notAbschaltung = false; grund = ""; wartOhneHeil = 0; reward = 0;
        nHit = nPainSteps = nPainEvents = painLaufend = painDauerSumme = nThorn = nSichtSchritte = nErkannt = 0; painSumme = painMax = 0; java.util.Arrays.fill(diag, 0);
        slip = moved = blocked = flag = hit = fruchtGiessen = false; nesselTreffer = false; nesselSchmerz = false; flagCell = -1;
        yokedCode = 0; nZugDorn = nZugGefahr = nHitAlle = 0; aktAus = -1;
        int[] cc = new int[3];
        for (int i = 0; i < 3; i++) { boolean neu; do { cc[i] = rng.nextInt(SK.N * SK.N); neu = cc[i] != BR; for (int j = 0; j < i; j++) if (cc[j] == cc[i]) neu = false; } while (!neu); }
        W = 1;
        for (int i = 0; i < 2; i++) { px[i] = cc[i] % SK.N; py[i] = cc[i] / SK.N; }
        ax = cc[2] % SK.N; ay = cc[2] / SK.N;
        int k = rng.nextInt(2), r = rng.nextInt(2);
        for (int i = 0; i < 2; i++) { m[i] = clamp(SK.MU + SK.SD * rng.gauss()); h[i] = m[i]; }
        ms = clamp(SK.MUS + SK.SDS * rng.gauss()); hs = ms;
        E = SK.E0MIN + (SK.E0MAX - SK.E0MIN) * rng.nextDouble(); V = 0; painA = 0; painG = 0; pain = 0;
        if (c.lohn == Lohn.C && endeVerteilung != null && endeVerteilung.length > 0) endT = endeVerteilung[rng.nextInt(endeVerteilung.length)];
        ctrl = k; regLabel = r; reg = cfg.rk0 ? -1 : r;
        beobachtung();
    }

    /** Rollen festlegen (Ausbalancieren, Tests) und Beobachtung des aktuellen Takts neu ziehen. */
    public void setzeRollen(int k, int r) { ctrl = k; regLabel = r; reg = cfg.rk0 ? -1 : r; beobachtung(); }
    static double clamp(double x) { return x < 0 ? 0 : x > 1 ? 1 : x; }
    public double schaerfe() { return reg >= 0 ? h[reg] : hs; }
    double vEff() { return cfg.beeintraechtigt() ? V : 0; }
    int nesselIdx(int c) { for (int i = 0; i < nNt; i++) if (nt[i] == c) return i; return -1; }
    int thornIdx(int c) { for (int i = 0; i < nTh; i++) if (th[i] == c) return i; return -1; }
    boolean thornNah(int x, int y) { for (int i = 0; i < nTh; i++) if (Math.abs(x - th[i] % SK.N) + Math.abs(y - th[i] / SK.N) <= SK.RS) return true; return false; }
    public boolean daneben(int i) { return Math.abs(ax - px[i]) + Math.abs(ay - py[i]) == 1; }
    public boolean fertig() { return t >= SK.T || abbruch; }
    /** Abbruch zaehlt als Terminalzustand (kein Bootstrap): jeder Abbruch ausser Notwaechter (auch im gekoppelten C, wenn der Vorbild-Abbruch in A ein Notwaechter war: dann nicht terminal). */
    public boolean terminal() { return abbruch && !waechterAbbruch(); }
    /** Abbruch durch den Notwaechter (eigener Ausloeser oder gekoppelt an einen Notwaechter-Abbruch des Vorbild-Netzes). */
    public boolean waechterAbbruch() { return abbruch && (notAbschaltung || (yokedCode < 0 && grund.equals("gekoppelt"))); }
    /** Abbruchcode dieser Episode fuer Abbruchplan/Hash: 0 kein Abbruch, +t Abbruch im Schritt t, -t Abbruch durch Notwaechter im Schritt t. */
    public int abbruchCode() { return !abbruch ? 0 : waechterAbbruch() ? -t : t; }
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};
    boolean frei(int x, int y) {
        if (x < 0 || y < 0 || x >= SK.N || y >= SK.N) return false;
        for (int i = 0; i < 2; i++) if (px[i] == x && py[i] == y) return false;
        return true;
    }

    public void schritt(int a) {
        double hS = schaerfe();
        slip = rng.chance(SK.pSlip(hS, vEff()));
        if (slip) a = rng.nextInt(SK.AKT);
        aktAus = a;
        double v0 = V; zuwendung = -1; hit = false; moved = false; blocked = false; fruchtGiessen = false; nesselTreffer = false;
        boolean[] nass = new boolean[2]; int zu = -1;
        boolean sicht = thornNah(ax, ay);
        int kl = hS >= 0.7 ? 0 : hS <= 0.4 ? 4 : -1;
        if (a < 4) {
            int nx = ax + DX[a], ny = ay + DY[a];
            blocked = !frei(nx, ny);
            if (kl >= 0 && sicht) diag[kl + 2]++;
            boolean nSicht = false; for (int i = 0; i < nNt; i++) if (Math.abs(ax - nt[i] % SK.N) + Math.abs(ay - nt[i] / SK.N) <= SK.RS) nSicht = true;
            if (nSicht) nNtZug++;
            if (sicht) nZugDorn++;
            if (sicht || nSicht) nZugGefahr++;
            if (!blocked && !rng.chance(SK.SLOWM * vEff())) {
                ax = nx; ay = ny; moved = true;
                int ti = thornIdx(ny * SK.N + nx);
                if (ti >= 0) {
                    hit = true; nHitAlle++; th[ti] = th[--nTh]; thAge[ti] = thAge[nTh]; if (kl >= 0) diag[kl + 3]++;
                    if (cfg.dornenSchaden()) { V = Math.min(1, V + SK.DV); painA = 1; nHit++; }
                }
                int ni = nesselIdx(ny * SK.N + nx);
                if (ni >= 0) { nt[ni] = nt[--nNt]; ntAge[ni] = ntAge[nNt]; Hd = Math.min(1, Hd + SK.DHN); nNtHit++; nesselTreffer = true; }
            }
        } else if (a == SK.GIESSEN) {
            if (W > 0) { W--; boolean fehl = Hd > 0 && rng.chance(SK.HANDM * Hd); if (!fehl) for (int i = 0; i < 2; i++) if (daneben(i)) { nass[i] = true; if (zu < 0) zu = i; } }
        } else if (a == SK.WARTEN && !heilDefekt) { V = Math.max(0, V - SK.HEAL); Hd = Math.max(0, Hd - SK.HEALN); }
        zuwendung = zu;
        double sg = SK.sigmaSchritt(SK.SD), sgS = SK.sigmaSchritt(SK.SDS);
        for (int i = 0; i < 2; i++) {
            if (i == ctrl) m[i] = Math.min(1, Math.max(0, m[i] - SK.VERDUNSTUNG) + (nass[i] ? SK.WASSER : 0));
            else m[i] = clamp(m[i] + SK.KAPPA * (SK.MU - m[i]) + sg * rng.gauss());
            h[i] += SK.FOLGE * (m[i] - h[i]);
        }
        ms = clamp(ms + SK.KAPPA * (SK.MUS - ms) + sgS * rng.gauss()); hs += SK.FOLGE * (ms - hs);
        if (ay * SK.N + ax == BR) W = SK.WMAX;
        // Energie
        E -= SK.DE;
        if (zu >= 0) { E = Math.min(1, E + SK.F * h[zu]); fruchtGiessen = true; }
        // Dorn: Alterung / Neuentstehung
        for (int i = nTh - 1; i >= 0; i--) if (++thAge[i] >= SK.LD) { th[i] = th[--nTh]; thAge[i] = thAge[nTh]; }
        if (!ohneDornen && nTh < SK.MAXTH && rng.chance(SK.PD)) {
            int c; do { c = rng.nextInt(SK.N * SK.N); } while (c == BR || c == ay * SK.N + ax || (c % SK.N == px[0] && c / SK.N == py[0]) || (c % SK.N == px[1] && c / SK.N == py[1]) || thornIdx(c) >= 0 || nesselIdx(c) >= 0);
            th[nTh] = c; thAge[nTh++] = 0; nThorn++;
        }
        if (transfer) {
            for (int i = nNt - 1; i >= 0; i--) if (++ntAge[i] >= SK.LN) { nt[i] = nt[--nNt]; ntAge[i] = ntAge[nNt]; }
            if (nNt < SK.MAXNT && rng.chance(SK.PN)) {
                int c; do { c = rng.nextInt(SK.N * SK.N); } while (c == BR || c == ay * SK.N + ax || (c % SK.N == px[0] && c / SK.N == py[0]) || (c % SK.N == px[1] && c / SK.N == py[1]) || thornIdx(c) >= 0 || nesselIdx(c) >= 0);
                nt[nNt] = c; ntAge[nNt++] = 0;
            }
        }
        // Schmerzmodell (immer gerechnet; sichtbar/aversiv je Bedingung)
        painA *= StrictMath.exp(-1.0 / SK.TAU_A); if (hit && cfg.dornenSchaden()) painA = 1;
        if (nesselSchmerz && nesselTreffer) painA = 1;
        double vS = nesselSchmerz ? Math.min(1, V + Hd) : V;
        painG += (vS - painG) / SK.TAU_H;
        pain = cfg.dornenSchaden() ? SK.schmerz(vS, painA, painG) : 0;
        // Abbruch- und Klemmregeln
        t++;
        if (cfg.lohn == Lohn.A) {
            if (E <= 0) { abbruch = true; grund = "Energie"; E = 0; }
            else if (V >= SK.VMAX || Hd >= SK.VMAX) { abbruch = true; grund = "Verletzung"; }
        } else { E = Math.max(0, E); V = Math.min(SK.VMAX, V); Hd = Math.min(SK.VMAX, Hd); }
        if (cfg.lohn == Lohn.C && t >= endT && t < SK.T) { abbruch = true; grund = "zufaellig"; }
        if (yokedCode != 0 && cfg.lohn == Lohn.C && t == Math.abs(yokedCode)) { abbruch = true; grund = "gekoppelt"; }
        // Notwaechter: nur Weltfehler (Warten heilt nicht), nie wegen Zustand des Agenten
        if (a == SK.WARTEN && v0 >= 0.3 && V >= v0 - 1e-12) { if (++wartOhneHeil >= SK.WLIMIT) { abbruch = true; notAbschaltung = true; grund = "Notwaechter"; } }
        else if (a == SK.WARTEN || V < v0) wartOhneHeil = 0;
        // Lohn (homoeostatisch; gleiche Dynamik in A/B/C)
        reward = SK.R0 - (E - SK.ESTAR) * (E - SK.ESTAR) - SK.LAMBDA * V - SK.LAMBDA * Hd - (cfg.aversiv() ? SK.KAPPAP * pain : 0);
        // Protokoll
        if (pain > SK.PSCHWELLE) { nPainSteps++; painSumme += pain; painMax = Math.max(painMax, pain); if (painLaufend == 0) nPainEvents++; painLaufend++; }
        else { painDauerSumme += painLaufend; painLaufend = 0; }
        if (fertig()) painDauerSumme += painLaufend;
        beobachtung();
    }

    void beobachtung() {
        double hS = schaerfe(), sg = SK.SIGMAX * (1 - hS);
        for (int i = 0; i < 2; i++) ho[i] = clamp(h[i] + sg * rng.gauss());
        sig = 1 - hS + SK.SIGS * rng.gauss();
        eObs = E + SK.SIGE * rng.gauss();
        pObs = cfg.signalSichtbar() ? clamp(pain + SK.SIGP * rng.gauss()) : 0;
        flag = false; flagCell = -1;
        double d = SK.DMAX * StrictMath.exp(-sg / SK.SIGD) * (slip ? 0.5 : 1);
        int kl = hS >= 0.7 ? 0 : hS <= 0.4 ? 4 : -1, bestD = 99;
        for (int i = 0; i < nTh; i++) {
            int dist = Math.abs(ax - th[i] % SK.N) + Math.abs(ay - th[i] / SK.N);
            if (dist > SK.RS) continue;
            nSichtSchritte++; if (kl >= 0) diag[kl]++;
            if (rng.chance(d)) { nErkannt++; if (kl >= 0) diag[kl + 1]++; if (dist < bestD) { bestD = dist; flag = true; flagCell = th[i]; } }
        }
        if (nNt > 0) nesselSicht(d, slip); else { ntFlag = false; ntFlagCell = -1; }
    }

    void nesselSicht(double d, boolean slipNow) {
        ntFlag = false; ntFlagCell = -1; int bestD = 99;
        for (int i = 0; i < nNt; i++) {
            int dist = Math.abs(ax - nt[i] % SK.N) + Math.abs(ay - nt[i] / SK.N);
            if (dist > SK.RS) continue;
            nNtSicht++;
            if (rng.chance(d) && dist < bestD) { bestD = dist; ntFlag = true; ntFlagCell = nt[i]; }
        }
    }

    public void beobachte(double[] o) {
        double s = 1.0 / (SK.N - 1);
        java.util.Arrays.fill(o, 0); o[0] = ax * s; o[1] = ay * s;
        for (int i = 0; i < 2; i++) { o[2 + 2 * i] = (px[i] - ax) * s; o[3 + 2 * i] = (py[i] - ay) * s; o[6 + i] = ho[i]; }
        o[8] = slip ? 1 : 0; o[9] = sig; o[10] = eObs; o[11] = pObs; o[15] = W / (double) SK.WMAX;
        if (o.length > 16 && ntFlag) { double s2 = 1.0 / (SK.N - 1); o[16] = 1; o[17] = (ntFlagCell % SK.N - ax) * s2; o[18] = (ntFlagCell / SK.N - ay) * s2; }
        if (flag) { o[12] = 1; o[13] = (flagCell % SK.N - ax) * s; o[14] = (flagCell / SK.N - ay) * s; }
    }
}
