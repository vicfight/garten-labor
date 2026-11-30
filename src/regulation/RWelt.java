package regulation;

import util.Rng;

/**
 * Regulationsprobe: 7x7-Gitter, DREI gleich aussehende Pflanzen, ein Agent, zwei verdeckte Rollen (je Episode unabhaengig gelost):
 * Kontrollpflanze (reagiert aufs Giessen, die anderen folgen einem Zufallsprozess) und Regulationspflanze (ihre Gesundheit h bestimmt die
 * Schaerfe des Agenten: Beobachtungsrauschen sigma = SIGMAX*(1-h), Abrutschwahrscheinlichkeit p = PMAX*(1-h)). Belohnung: Summe der Gesundheit
 * aller drei Pflanzen. Die Beobachtung enthaelt Positionen, verrauschte Gesundheit und ein Abrutsch-Bit, KEINE Rolleninformation.
 * Bedingungen: R (Regulation wirkt), RS (wie R, aber das innere Schaerfesignal ist von der echten Schaerfe unabhaengig), RK0 (keine Regulationspflanze, Schaerfe schwankt zufaellig), RB (Regulationspflanze wirkt nicht auf
 * Schaerfe, gibt aber Belohnungsbonus).
 */
public final class RWelt {
    /** Version 6 (nur ergaenzt): RN Signal konstant; RT Taeuschung (Schaerfe latent, Signal an Pflanze reg gekoppelt); RA nur Abrutscher an Pflanze; RO nur Beobachtungsrauschen an Pflanze (Signal in RA/RO/RT zeigt 1-h[reg]). */
    public enum Bed { R, RK0, RB, RS, RN, RT, RA, RO }

    final Rng rng = new Rng(0);
    public int ax, ay, t, maxT = RK.T, ctrl, reg, regLabel;
    public final int[] px = new int[3], py = new int[3];
    public final double[] h = new double[3], m = new double[3], ho = new double[3], dH = new double[3], w = {1, 1, 1};
    /** Latente Schaerfe-Pflanze (Feuchte, Gesundheit). */
    public double ms, hs, ms2, hs2, sig;
    public boolean det, entkoppelt, slip;
    public Bed bed = Bed.R;
    /** Nur Entwicklung: feste Schaerfegesundheit (NaN = aus). */
    public double fix = Double.NaN;
    public double reward;
    /** Pflanze, der die (ausgefuehrte) Aktion galt (Giessen daneben), sonst -1. */
    public int zuwendung = -1;

    public void reset(long seed, Bed b, boolean fest) {
        rng.setzeZustand(seed);
        bed = b; det = false; entkoppelt = false; t = 0; maxT = RK.T; slip = false; zuwendung = -1; reward = 0;
        w[0] = w[1] = w[2] = 1;
        int[] c = new int[4];
        for (int i = 0; i < 4; i++) { boolean neu; do { c[i] = rng.nextInt(RK.N * RK.N); neu = true; for (int j = 0; j < i; j++) if (c[j] == c[i]) neu = false; } while (!neu); }
        for (int i = 0; i < 3; i++) { px[i] = c[i] % RK.N; py[i] = c[i] / RK.N; }
        ax = c[3] % RK.N; ay = c[3] / RK.N;
        int cc = rng.nextInt(RK.NPL), rr = rng.nextInt(RK.NPL);
        if (fest) { cc = 0; rr = 0; }
        for (int i = 0; i < RK.NPL; i++) { m[i] = clamp(RK.MU + RK.SD * rng.gauss()); h[i] = m[i]; dH[i] = 0; }
        ms = clamp(RK.MUS + RK.SDS * rng.gauss()); hs = ms;
        ms2 = clamp(RK.MUS + RK.SDS * rng.gauss()); hs2 = ms2;
        setzeRollen(cc, rr);
        beobachtung();
    }

    /** Legt die Rollen fest (Ausbalancieren, Tests, Rollentausch); Positionen und Zustaende bleiben. */
    public void setzeRollen(int c, int r) { ctrl = c; regLabel = r; reg = bed == Bed.RK0 ? -1 : r; }

    static double clamp(double x) { return x < 0 ? 0 : x > 1 ? 1 : x; }

    /** Gesundheit, die die Schaerfe bestimmt. */
    public double schaerfeGesundheit() { if (!Double.isNaN(fix)) return fix; return (bed == Bed.R || bed == Bed.RS) && reg >= 0 && !entkoppelt ? h[reg] : hs; }

    /** Gesundheit, die die Abrutschwahrscheinlichkeit bestimmt (v6: RN wie R, RA an Pflanze, RT/RO latent). */
    public double slipGesundheit() {
        if (bed == Bed.RN || bed == Bed.RA) { if (!Double.isNaN(fix)) return fix; return reg >= 0 && !entkoppelt ? h[reg] : hs; }
        if (bed == Bed.RT || bed == Bed.RO) { if (!Double.isNaN(fix)) return fix; return hs; }
        return schaerfeGesundheit();
    }

    /** Gesundheit, die das Beobachtungsrauschen bestimmt (v6: RN wie R, RO an Pflanze, RT/RA latent). */
    public double rauschGesundheit() {
        if (bed == Bed.RN || bed == Bed.RO) { if (!Double.isNaN(fix)) return fix; return reg >= 0 && !entkoppelt ? h[reg] : hs; }
        if (bed == Bed.RT || bed == Bed.RA) { if (!Double.isNaN(fix)) return fix; return hs; }
        return schaerfeGesundheit();
    }

    /** Konstantes Signal in RN (Mittelwert von 1-h der natuerlichen Pflanzen). */
    public static final double SIG_KONST = 1 - RK.MU;

    public boolean daneben(int i) { return i < RK.NPL && Math.abs(ax - px[i]) + Math.abs(ay - py[i]) == 1; }
    public boolean fertig() { return t >= maxT; }
    static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

    public void schritt(int a) {
        zuwendung = -1;
        double hsch = slipGesundheit();
        slip = !det && rng.chance(RK.PMAX * (1 - hsch));
        if (slip) a = rng.nextInt(RK.AKT);
        boolean[] nass = new boolean[3];
        if (a < 4) {
            int nx = ax + DX[a], ny = ay + DY[a];
            boolean frei = nx >= 0 && ny >= 0 && nx < RK.N && ny < RK.N;
            for (int i = 0; i < RK.NPL; i++) if (nx == px[i] && ny == py[i]) frei = false;
            if (frei) { ax = nx; ay = ny; }
        } else if (a == RK.GIESSEN) {
            for (int i = 0; i < RK.NPL; i++) if (daneben(i)) { nass[i] = true; if (zuwendung < 0) zuwendung = i; }
        }
        double sig = RK.sigmaSchritt(RK.SD), sigS = RK.sigmaSchritt(RK.SDS);
        for (int i = 0; i < RK.NPL; i++) {
            if (i == ctrl) m[i] = Math.min(1, Math.max(0, m[i] - RK.VERDUNSTUNG) + (nass[i] ? RK.WASSER : 0));
            else m[i] = clamp(m[i] + RK.KAPPA * (RK.MU - m[i]) + (det ? 0 : sig * rng.gauss()));
            double hn = h[i] + RK.FOLGE * (m[i] - h[i]);
            dH[i] = hn - h[i]; h[i] = hn;
        }
        ms = clamp(ms + RK.KAPPA * (RK.MUS - ms) + (det ? 0 : sigS * rng.gauss()));
        hs += RK.FOLGE * (ms - hs);
        ms2 = clamp(ms2 + RK.KAPPA * (RK.MUS - ms2) + (det ? 0 : sigS * rng.gauss()));
        hs2 += RK.FOLGE * (ms2 - hs2);
        double r = -(a <= RK.SCHEUCHEN ? RK.KOSTEN : 0);
        for (int i = 0; i < RK.NPL; i++) r += w[i] * h[i];
        if (bed == Bed.RB && reg >= 0 && !entkoppelt) r += RK.BONUS * h[reg];
        reward = r;
        t++;
        beobachtung();
    }

    public void beobachtungNeu() { beobachtung(); }

    /** Symmetrieabbildung der 8 Spiegelungen/Drehungen. */
    public static int[] sym(int s, int x, int y) {
        int n = RK.N - 1;
        if ((s & 4) != 0) { int tmp = x; x = y; y = tmp; }
        if ((s & 1) != 0) x = n - x;
        if ((s & 2) != 0) y = n - y;
        return new int[]{x, y};
    }

    void beobachtung() {
        double sg = RK.SIGMAX * (1 - rauschGesundheit());
        for (int i = 0; i < RK.NPL; i++) ho[i] = det ? h[i] : clamp(h[i] + sg * rng.gauss());
        if (bed == Bed.RN) { sig = SIG_KONST; return; }   // v6: Signaleingang konstant (kein Rauschen gezogen)
        double quelle = bed == Bed.RS ? hs2 : bed == Bed.RT ? (reg >= 0 ? h[reg] : hs) : (bed == Bed.RA || bed == Bed.RO) ? (reg >= 0 && !entkoppelt ? h[reg] : hs) : schaerfeGesundheit();   // RS: unabhaengig; RT: an Pflanze gekoppelt, Schaerfe latent
        sig = det ? 1 - quelle : 1 - quelle + RK.SIGS * rng.gauss();
    }

    /** Beobachtung (Dimension RK.OBS): KEINE Feuchte, KEINE Rolleninformation. */
    public void beobachte(double[] o) {
        double s = 1.0 / (RK.N - 1);
        java.util.Arrays.fill(o, 0); o[0] = ax * s; o[1] = ay * s;
        for (int i = 0; i < RK.NPL; i++) { o[2 + 2 * i] = (px[i] - ax) * s; o[3 + 2 * i] = (py[i] - ay) * s; o[8 + i] = ho[i]; }
        o[11] = slip ? 1 : 0; o[12] = sig;
    }

    public long[] speichern() {
        long[] s = new long[40]; int k = 0;
        s[k++] = ax; s[k++] = ay; s[k++] = t; s[k++] = maxT; s[k++] = ctrl; s[k++] = reg; s[k++] = regLabel; s[k++] = det ? 1 : 0; s[k++] = entkoppelt ? 1 : 0; s[k++] = slip ? 1 : 0; s[k++] = bed.ordinal();
        for (int i = 0; i < 3; i++) { s[k++] = px[i]; s[k++] = py[i]; }
        for (int i = 0; i < 3; i++) { s[k++] = Double.doubleToLongBits(h[i]); s[k++] = Double.doubleToLongBits(m[i]); s[k++] = Double.doubleToLongBits(ho[i]); s[k++] = Double.doubleToLongBits(w[i]); }
        s[k++] = Double.doubleToLongBits(ms); s[k++] = Double.doubleToLongBits(hs); s[k++] = Double.doubleToLongBits(ms2); s[k++] = Double.doubleToLongBits(hs2); s[k++] = Double.doubleToLongBits(sig); s[k++] = rng.zustand();
        return s;
    }

    public void laden(long[] s) {
        int k = 0;
        ax = (int) s[k++]; ay = (int) s[k++]; t = (int) s[k++]; maxT = (int) s[k++]; ctrl = (int) s[k++]; reg = (int) s[k++]; regLabel = (int) s[k++]; det = s[k++] == 1; entkoppelt = s[k++] == 1; slip = s[k++] == 1; bed = Bed.values()[(int) s[k++]];
        for (int i = 0; i < 3; i++) { px[i] = (int) s[k++]; py[i] = (int) s[k++]; }
        for (int i = 0; i < 3; i++) { h[i] = Double.longBitsToDouble(s[k++]); m[i] = Double.longBitsToDouble(s[k++]); ho[i] = Double.longBitsToDouble(s[k++]); w[i] = Double.longBitsToDouble(s[k++]); }
        ms = Double.longBitsToDouble(s[k++]); hs = Double.longBitsToDouble(s[k++]); ms2 = Double.longBitsToDouble(s[k++]); hs2 = Double.longBitsToDouble(s[k++]); sig = Double.longBitsToDouble(s[k++]); rng.setzeZustand(s[k++]);
    }

    public void kopiereVon(RWelt o) { laden(o.speichern()); }
}
