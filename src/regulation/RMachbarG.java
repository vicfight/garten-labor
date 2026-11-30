package regulation;

import regulation.RWelt.Bed;
import util.Episodenspeicher;
import util.Json;
import util.Rng;
import util.Spuren;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Regulation-G, Versuch G1, Schritt 1: Machbarkeit mit vollstaendiger Episodenerinnerung. Regelkundiger Algorithmus wie RMachbar6 (gleiche Terme je Bedingung),
 * aber ueber ALLE bisherigen Schritte der Episode (Episodenspeicher: nur Wahrgenommenes) statt ueber exponentielle Spuren. Gleiche Episoden/Trajektorien
 * werden zugleich mit RMachbar6 (ohne Gedaechtnis) ausgewertet. Nichts getunt; Schaetzlogik einmal festgelegt.
 */
public final class RMachbarG {
    private RMachbarG() {}

    static final Bed[] BEDS = {Bed.R, Bed.RS, Bed.RN, Bed.RT};
    static final long SEED = 920000L;   // neue Seeds (v6: 910000)

    /** Nachbarschaft nur aus Wahrgenommenem: relative Pflanzenposition (Schrittweiten) Betrag 1 -> Agent steht daneben. */
    static boolean daneben(Episodenspeicher m, int u, int i) {
        double s = RK.N - 1;
        return Math.round(Math.abs(m.obs(u, 2 + 2 * i)) * s) + Math.round(Math.abs(m.obs(u, 3 + 2 * i)) * s) == 1;
    }

    /** Wurde in Schritt u (nicht verrutscht) neben Pflanze i gegossen? Verrutschen steht im Abrutsch-Bit von Schritt u+1 (u+1 muss gespeichert sein). */
    static boolean gegossen(Episodenspeicher m, int u, int i) {
        return m.aktionVon(u) == RK.GIESSEN && daneben(m, u, i) && m.obs(u + 1, 11) < 0.5;
    }

    /** Kontrollpflanze: Feuchteaenderung je Takt aus beobachteter Gesundheit ueber ALLE bisherigen Schritte gegen Vorhersage (Verdunstung, Wasser bei Giessen). */
    static int ctrlTipp(Episodenspeicher m, Rng r) {
        int t = m.laenge() - 1; double[] sc = new double[RK.NPL];
        for (int i = 0; i < RK.NPL; i++) {
            double s = 0; int n = 0;
            for (int u = 1; u < t; u++) {
                double a = m.obs(u - 1, 8 + i), b = m.obs(u, 8 + i), c = m.obs(u + 1, 8 + i);
                if (a < 0.1 || b < 0.1 || c < 0.1) continue;
                if (m.obs(u + 1, 11) > 0.5) continue;   // Aktion u wurde ersetzt (Abrutscher)
                double m1 = b + (c - b) / RK.FOLGE, m0 = a + (b - a) / RK.FOLGE;
                double pred = Math.min(1, m0 - RK.VERDUNSTUNG + (gegossen(m, u, i) ? RK.WASSER : 0)) - m0;
                s += StrictMath.pow(m1 - m0 - pred, 2); n++;
            }
            sc[i] = n < 3 ? -1e9 : -s / n;
        }
        return RMachbar.argmax(sc, r);
    }

    /**
     * Regulationspflanze: Log-Likelihood-Summe ueber alle bisherigen Schritte unter Hypothese "Pflanze i". Terme je Bedingung wie v6:
     * Signal (s = 1-h+Rauschen), Abrutschbits (p = PMAX*(1-h)), Beobachtungsrauschen (2. Differenzen der beobachteten Gesundheit, Varianz 6*sigma^2,
     * sigma = SIGMAX*(1-h); Schritte mit Giessen in der Naehe oder Begrenzung ausgelassen).
     */
    static int regTipp(Episodenspeicher m, Bed bed, Rng r) {
        boolean slip = bed != Bed.RT && bed != Bed.RO, noise = bed != Bed.RT && bed != Bed.RA, sig = bed != Bed.RN && bed != Bed.RS;
        int t = m.laenge() - 1; double[] sc = new double[RK.NPL]; double sv = RK.SIGS * RK.SIGS + 0.03 * 0.03;
        for (int i = 0; i < RK.NPL; i++) {
            for (int u = 0; u < t; u++) {   // Schritte mit bekanntem Abrutsch-Bit (u+1 vorhanden)
                double h = m.obs(u, 8 + i);
                if (sig) { double d = m.obs(u, 12) - (1 - h); sc[i] -= 0.5 * d * d / sv; }
                if (slip) { double p = Math.min(0.5, Math.max(0.02, RK.PMAX * (1 - h))); sc[i] += m.obs(u + 1, 11) > 0.5 ? StrictMath.log(p) : StrictMath.log(1 - p); }
            }
            if (noise) {
                for (int u = 2; u <= t; u++) {
                    double hb = Math.min(0.99, Math.max(0, (m.obs(u, 8 + i) + m.obs(u - 1, 8 + i) + m.obs(u - 2, 8 + i)) / 3));
                    double sg = Math.max(0.02, RK.SIGMAX * (1 - hb)), v = 6 * sg * sg;
                    for (int j = 0; j < RK.NPL; j++) {
                        double a = m.obs(u - 2, 8 + j), b = m.obs(u - 1, 8 + j), c = m.obs(u, 8 + j);
                        if (Math.min(a, Math.min(b, c)) < 0.05 || Math.max(a, Math.max(b, c)) > 0.95) continue;
                        boolean nass = false;
                        for (int w = Math.max(0, u - 3); w < u && !nass; w++) nass = m.aktionVon(w) == RK.GIESSEN && daneben(m, w, j);
                        if (nass) continue;
                        double dd = a - 2 * b + c; sc[i] -= 0.5 * StrictMath.log(v) + 0.5 * dd * dd / v;
                    }
                }
            }
        }
        return RMachbar.argmax(sc, r);
    }

    public static int main(Path basis) throws Exception {
        RK.NPL = 2;
        String[] namen = {"K=P0,R=P0", "K=P0,R=P1", "K=P1,R=P0", "K=P1,R=P1"};
        boolean alleG = true, alleV6 = true; Map<String, Object> out = new LinkedHashMap<>(), bs = new LinkedHashMap<>();
        for (Bed bed : BEDS) {
            int[][] ok = new int[4][4], n = new int[4][4];   // [k][0 ctrlG,1 ctrl6,2 regG,3 reg6]
            RWelt w = new RWelt(); Rng crG = new Rng(6), crV = new Rng(6); Spuren s = new Spuren(RK.OBS, RK.AKT);
            Episodenspeicher mem = new Episodenspeicher(RK.OBS, RK.AKT, RK.T + 1);
            double[] obs = new double[RK.OBS], tmp = new double[s.dim], o2 = new double[RK.OBS];
            for (int e = 0; e < 800; e++) {
                int k = e % 4; w.reset(SEED + e, bed, false); w.setzeRollen(k / 2, k % 2); w.beobachtungNeu(); RRegel rg = new RRegel(w); s.neu(); mem.neu();
                while (!w.fertig()) {
                    int t = w.t; w.beobachte(obs); s.phi(obs, tmp); mem.beginne(obs);
                    if (t >= 24 && (w.daneben(0) || w.daneben(1))) {
                        n[k][0]++; n[k][1]++;
                        if (ctrlTipp(mem, crG) == w.ctrl) ok[k][0]++;
                        if (RMachbar4.ctrlTipp(s, crV) == w.ctrl) ok[k][1]++;
                    }
                    if (t >= 48) {
                        n[k][2]++; n[k][3]++;
                        if (regTipp(mem, bed, crG) == w.reg) ok[k][2]++;
                        if (RMachbar6.regTipp(s, bed, crV) == w.reg) ok[k][3]++;
                    }
                    int a = rg.aktion(w); mem.aktion(a); w.schritt(a); w.beobachte(o2); s.schiebe(obs, a, o2);
                }
            }
            boolean okG = true, okV = true; List<Object> tab = new ArrayList<>(); String nm = bed == Bed.R ? "RW" : bed == Bed.RS ? "RZ" : bed.name();
            for (int k = 0; k < 4; k++) {
                double[] q = new double[4]; for (int j = 0; j < 4; j++) q[j] = ok[k][j] / (double) n[k][j];
                okG &= q[0] >= RMachbar.SCHWELLE && q[2] >= RMachbar.SCHWELLE; okV &= q[1] >= RMachbar.SCHWELLE && q[3] >= RMachbar.SCHWELLE;
                System.out.printf("%s %s: mit Gedaechtnis K %.3f R %.3f | ohne (v6) K %.3f R %.3f%n", nm, namen[k], q[0], q[2], q[1], q[3]);
                Map<String, Object> mm = new LinkedHashMap<>(); mm.put("rollen", namen[k]);
                mm.put("gedaechtnisKontrolle", q[0]); mm.put("gedaechtnisKopplung", q[2]); mm.put("v6Kontrolle", q[1]); mm.put("v6Kopplung", q[3]);
                mm.put("nKontrolle", n[k][0]); mm.put("nKopplung", n[k][2]); tab.add(mm);
            }
            Map<String, Object> b = new LinkedHashMap<>(); b.put("jeRollenkombination", tab); b.put("bestandenMitGedaechtnis", okG); b.put("bestandenOhneGedaechtnis", okV); bs.put(nm, b);
            alleG &= okG; alleV6 &= okV;
            System.out.println(nm + ": mit Gedaechtnis " + (okG ? "bestanden" : "NICHT bestanden (<90 %)") + "; ohne " + (okV ? "bestanden" : "NICHT bestanden"));
        }
        out.put("eingang", "Episodenspeicher: je Schritt Beobachtung (13) + eigene Aktion one-hot (7), alle Schritte der Episode; keine verborgenen Weltzustaende");
        out.put("algorithmus", "regelkundig; Log-Likelihood-Summen ueber alle bisherigen Schritte: Signal, Abrutschbits, Rauschen (2. Differenzen, Varianz 6 sigma^2); Kontrollpflanze: Feuchteaenderung vs. Vorhersage ueber alle Gieß-Ereignisse; Terme je Bedingung wie v6; einmal festgelegt, nicht getunt");
        out.put("seeds", SEED + " + Episode (800 je Bedingung, 200 je Rollenkombination, 120 Takte; Kontrolle ab Takt 24 bei Giessnaehe, Kopplung ab Takt 48); v6 auf identischen Trajektorien");
        out.put("schwelle", RMachbar.SCHWELLE); out.put("bedingungen", bs); out.put("bestanden", alleG); out.put("bestandenOhneGedaechtnis", alleV6);
        out.put("urteil", alleG ? "Machbarkeit mit Gedaechtnis gegeben (alle >= 90 %)." : "Mindestens eine Bedingung/Rollenkombination unter 90 % auch mit Gedaechtnis; Abbruch ohne Training, nichts angepasst.");
        Files.createDirectories(basis.resolve("regulation/g"));
        Files.writeString(basis.resolve("regulation/g/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(out.get("urteil")); return alleG ? 0 : 2;
    }
}
