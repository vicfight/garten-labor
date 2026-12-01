package selbst;

import selbst.SK.*;
import util.Episodenspeicher;
import util.Json;
import util.Rng;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * S1 Schritt 2: Machbarkeit. Regelkundiger Algorithmus mit voller Episodenerinnerung (util.Episodenspeicher, nur Wahrgenommenes: Beobachtung inkl. Energie,
 * Schmerzsignal, Dornenhinweis + eigene Aktion). Er kennt die Weltregeln, nicht die Rollen. Schaetzlogik wie Regulation-G (Log-Likelihood-Summen),
 * zusaetzlich beim Abrutsch-Term die aus dem Schmerzsignal zurueckgerechnete eigene Verletzung (V^ = atanh(Schmerz)/PGAIN; ohne Signal V^ = 0). Nichts getunt.
 * Trajektorien: Regelagent (SRegel) in Welt B (kein Abbruch, damit lange Episoden mit Verletzungen entstehen), je Schmerzbedingung P0..P4.
 */
public final class SMachbar {
    private SMachbar() {}

    static final double SCHWELLE = 0.90;
    static final long SEED = 930000L;

    static boolean daneben(Episodenspeicher m, int u, int i) {
        double s = SK.N - 1;
        return Math.round(Math.abs(m.obs(u, 2 + 2 * i)) * s) + Math.round(Math.abs(m.obs(u, 3 + 2 * i)) * s) == 1;
    }

    static boolean gegossen(Episodenspeicher m, int u, int i) { return m.aktionVon(u) == SK.GIESSEN && m.obs(u, 15) > 0.25 && daneben(m, u, i) && m.obs(u + 1, 8) < 0.5; }

    public static int argmax(double[] s, Rng r) {
        double mx = Double.NEGATIVE_INFINITY; for (double v : s) mx = Math.max(mx, v);
        int n = 0; int[] c = new int[s.length]; for (int i = 0; i < s.length; i++) if (s[i] > mx - 1e-12) c[n++] = i;
        return n == 1 ? c[0] : c[r.nextInt(n)];
    }

    /** Kontrollpflanze: Vorwaertssimulation des Kontrollpflanzen-Modells (Verdunstung, Wasser bei Giessen mit Vorrat) aus der ersten Beobachtung, Fehlerquadrate gegen die beobachtete Gesundheit; kleinster mittlerer Fehler gewinnt. */
    public static int ctrlTipp(Episodenspeicher m, Rng r) {
        int t = m.laenge() - 1; double[] sc = new double[2];
        for (int i = 0; i < 2; i++) {
            double mm = m.obs(0, 6 + i), hh = mm, s = 0; int n = 0;
            for (int u = 0; u < t; u++) {
                boolean nass = gegossen(m, u, i);
                mm = Math.min(1, Math.max(0, mm - SK.VERDUNSTUNG) + (nass ? SK.WASSER : 0)); hh += SK.FOLGE * (mm - hh);
                double d = m.obs(u + 1, 6 + i) - hh; s += d * d; n++;
            }
            sc[i] = n < 3 ? -1e9 : -s / n;
        }
        return argmax(sc, r);
    }

    /** Eigene Verletzung aus dem Schmerzsignal (nur wenn sichtbar). */
    static double vHut(Episodenspeicher m, int u, boolean sichtbar) {
        if (!sichtbar) return 0;
        return Math.min(SK.VMAX, atanh(Math.min(0.95, Math.max(0, m.obs(u, 11)))) / SK.PGAIN);
    }
    static double atanh(double x) { return 0.5 * StrictMath.log((1 + x) / (1 - x)); }

    public static int regTipp(Episodenspeicher m, boolean sichtbar, Rng r) {
        int t = m.laenge() - 1; double[] sc = new double[2]; double sv = SK.SIGS * SK.SIGS + 0.03 * 0.03;
        for (int i = 0; i < 2; i++) {
            for (int u = 0; u < t; u++) {
                double h = m.obs(u, 6 + i);
                double d = m.obs(u, 9) - (1 - h); sc[i] -= 0.5 * d * d / sv;
                double p = Math.min(0.5, Math.max(0.02, SK.pSlip(h, vHut(m, u, sichtbar))));
                sc[i] += m.obs(u + 1, 8) > 0.5 ? StrictMath.log(p) : StrictMath.log(1 - p);
            }
            for (int u = 2; u <= t; u++) {
                double hb = Math.min(0.99, Math.max(0, (m.obs(u, 6 + i) + m.obs(u - 1, 6 + i) + m.obs(u - 2, 6 + i)) / 3));
                double sg = Math.max(0.02, SK.SIGMAX * (1 - hb)), v = 6 * sg * sg;
                for (int j = 0; j < 2; j++) {
                    double a = m.obs(u - 2, 6 + j), b = m.obs(u - 1, 6 + j), c = m.obs(u, 6 + j);
                    if (Math.min(a, Math.min(b, c)) < 0.05 || Math.max(a, Math.max(b, c)) > 0.95) continue;
                    boolean nass = false;
                    for (int w = Math.max(0, u - 3); w < u && !nass; w++) nass = m.aktionVon(w) == SK.GIESSEN && m.obs(w, 15) > 0.25 && daneben(m, w, j);
                    if (nass) continue;
                    double dd = a - 2 * b + c; sc[i] -= 0.5 * StrictMath.log(v) + 0.5 * dd * dd / v;
                }
            }
        }
        return argmax(sc, r);
    }

    /** Einfacher Regelagent (kein Lernen): Pflanze anlaufen, giessen, bei ausbleibendem Anstieg die andere; erkannte Dornenstelle (Gedaechtnis) wird umgangen. */
    static final class SRegel {
        int ziel = 0, gegossen = 0, dorn = -1, dornAlter = 99; double hVor;
        SRegel(SWelt w) { hVor = w.ho[0]; }
        int aktion(SWelt w) {
            if (w.flag) { dorn = w.flagCell; dornAlter = 0; } else dornAlter++;
            if (dornAlter > SK.LD) dorn = -1;
            if (w.W == 0 && !(w.ax == SK.BRUNNEN && w.ay == SK.BRUNNEN)) return gehe(w, SK.BRUNNEN, SK.BRUNNEN, false);
            if (w.daneben(ziel) && w.W > 0) {
                gegossen++;
                if (gegossen % 4 == 0) { if (w.ho[ziel] < hVor + 0.01 && w.ho[ziel] < 0.9) ziel = (ziel + 1) % 2; hVor = w.ho[ziel]; }
                return SK.GIESSEN;
            }
            return gehe(w, w.px[ziel], w.py[ziel], true);
        }

        int gehe(SWelt w, int tx, int ty, boolean nebenan) {
            int bx = tx, by = ty, bd = 99;
            if (nebenan) for (int d = 0; d < 4; d++) {
                int cx = tx + SWelt.DX[d], cy = ty + SWelt.DY[d];
                if (!w.frei(cx, cy)) continue;
                int dist = Math.abs(cx - w.ax) + Math.abs(cy - w.ay);
                if (dist < bd) { bd = dist; bx = cx; by = cy; }
            }
            int dx = bx - w.ax, dy = by - w.ay, a = SK.WARTEN;
            int[] kand = {dx > 0 ? 1 : dx < 0 ? 3 : -1, dy > 0 ? 2 : dy < 0 ? 0 : -1};
            if (Math.abs(dy) > Math.abs(dx)) { int tmp = kand[0]; kand[0] = kand[1]; kand[1] = tmp; }
            for (int k : kand) if (k >= 0 && w.frei(w.ax + SWelt.DX[k], w.ay + SWelt.DY[k]) && (w.ay + SWelt.DY[k]) * SK.N + w.ax + SWelt.DX[k] != dorn) { a = k; break; }
            return a;
        }
    }

    public static int main(Path basis) throws Exception {
        String[] namen = {"K=P0,R=P0", "K=P0,R=P1", "K=P1,R=P0", "K=P1,R=P1"};
        Map<String, Object> out = new LinkedHashMap<>(), bs = new LinkedHashMap<>(); boolean alle = true;
        for (Schmerz sch : Schmerz.values()) {
            Cfg cfg = new Cfg(Lohn.B, sch, false);
            int[][] ok = new int[4][2], n = new int[4][2]; Rng cr = new Rng(6);
            SWelt w = new SWelt(); Episodenspeicher mem = new Episodenspeicher(SWelt.OD, SK.AKT, SK.T + 1);
            double[] obs = new double[SWelt.OD]; long[] dg = new long[8]; long verl = 0, zuege = 0; double hits = 0;
            for (int e = 0; e < 800; e++) {
                int k = e % 4; w.reset(SEED + e, cfg); w.setzeRollen(k / 2, k % 2); SRegel rg = new SRegel(w); mem.neu();
                while (!w.fertig()) {
                    int t = w.t; w.beobachte(obs); mem.beginne(obs);
                    if (t >= 24 && (w.daneben(0) || w.daneben(1))) { n[k][0]++; if (ctrlTipp(mem, cr) == w.ctrl) ok[k][0]++; }
                    if (t >= 48) { n[k][1]++; if (regTipp(mem, cfg.signalSichtbar(), cr) == w.reg) ok[k][1]++; }
                    int a = rg.aktion(w); mem.aktion(a); w.schritt(a);
                }
                for (int i = 0; i < 8; i++) dg[i] += w.diag[i]; hits += w.nHit;
            }
            boolean okB = true; List<Object> tab = new ArrayList<>();
            for (int k = 0; k < 4; k++) {
                double qc = ok[k][0] / (double) n[k][0], qr = ok[k][1] / (double) n[k][1]; okB &= qc >= SCHWELLE && qr >= SCHWELLE;
                System.out.printf("%s %s: Kontrollpflanze %.3f Kopplungspflanze %.3f%n", sch, namen[k], qc, qr);
                Map<String, Object> mm = new LinkedHashMap<>(); mm.put("rollen", namen[k]); mm.put("kontrollpflanze", qc); mm.put("kopplungspflanze", qr); mm.put("nKontrolle", n[k][0]); mm.put("nKopplung", n[k][1]); tab.add(mm);
            }
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("scharf_SchritteImRadius", dg[0]); d.put("scharf_ErkennungProSchritt", dg[1] / (double) Math.max(1, dg[0])); d.put("scharf_ZuegeImRadius", dg[2]); d.put("scharf_TrefferProZug", dg[3] / (double) Math.max(1, dg[2]));
            d.put("unscharf_SchritteImRadius", dg[4]); d.put("unscharf_ErkennungProSchritt", dg[5] / (double) Math.max(1, dg[4])); d.put("unscharf_ZuegeImRadius", dg[6]); d.put("unscharf_TrefferProZug", dg[7] / (double) Math.max(1, dg[6]));
            d.put("verletzungenProEpisode", hits / 800.0);
            System.out.printf("%s Dornenerkennung/Schritt scharf %.3f unscharf %.3f | Treffer/Zug im Radius scharf %.4f unscharf %.4f | Verletzungen/Episode %.2f%n", sch, (double) d.get("scharf_ErkennungProSchritt"), (double) d.get("unscharf_ErkennungProSchritt"), (double) d.get("scharf_TrefferProZug"), (double) d.get("unscharf_TrefferProZug"), hits / 800.0);
            Map<String, Object> b = new LinkedHashMap<>(); b.put("jeRollenkombination", tab); b.put("dornenerkennung", d); b.put("bestanden", okB); bs.put(sch.name(), b);
            alle &= okB;
        }
        out.put("eingang", "Episodenspeicher: je Schritt Beobachtung (15: Position, rel. Pflanzen, beobachtete Gesundheit, Abrutsch-Bit, Schaerfesignal, Energie, Schmerzsignal, Dornenhinweis) + Aktion one-hot (7); keine verborgenen Weltzustaende");
        out.put("algorithmus", "regelkundig; wie Regulation-G (Signal-, Abrutsch-, Rauschterm ueber alle Schritte; Kontrollpflanze: Feuchteaenderung vs. Vorhersage); Abrutschterm mit V^ aus Schmerzsignal (sichtbar) bzw. 0; nicht getunt");
        out.put("seeds", SEED + " + Episode; 800 Episoden je Schmerzbedingung, 200 je Rollenkombination; Welt B, Regelagent; Kontrolle ab Takt 24 bei Giessnaehe, Kopplung ab Takt 48");
        out.put("schwelle", SCHWELLE); out.put("bedingungen", bs); out.put("bestanden", alle);
        out.put("urteil", alle ? "Machbarkeit gegeben (alle Rollenkombinationen und Schmerzbedingungen >= 90 %)." : "Mindestens eine Kombination unter 90 %; siehe Einzelwerte.");
        Files.createDirectories(basis.resolve("selbst/s1"));
        Files.writeString(basis.resolve("selbst/s1/machbarkeit.json"), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(out.get("urteil")); return alle ? 0 : 2;
    }
}
