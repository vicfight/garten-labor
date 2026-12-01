package selbst;

import selbst.SK.*;
import util.Json;
import util.Rng;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

import static selbst.STransfer.om;

/**
 * S1 Versuch 4 "Adaptive Selbstregulation und Schmerz als allgemeiner Alarm" (Pilot, N = 15): Lohn A (Ueberlebender), B (Punktesammler), C' (Abbruchkontrolle mit Zeit-Hazard)
 * x Schmerz P0, P1, P4 = 9 Zellen x 15 Netze, Seeds 8200-8214 (in allen Zellen gleich, gepaart). Training exakt wie Lerntor v3 / S1-a ({@link #trainiere} ist eine Kopie des v3-Zweigs
 * mit zusaetzlichen Mitschreibern; Test: bitgleich). Je Netz: Training, Auswertung (Standardwelt, Belegungsprotokoll), Teil A (Sondenzustaende, Entscheidungsverlust),
 * Teil B (Transfer v4 abbruchfrei mit Schmerzkopplung bei P1/P4, Folgestich-Rate, Zustaende direkt nach einem Stich), Schmerzprotokoll. Definition: selbst/s1/versuch4-kriterien.json.
 * Warteschlange: je P A-s und B-s abwechselnd, danach C'-P (erst wenn alle 15 A-P-Netze fertig sind; die Hazard stammt aus ihren Abbruchplaenen).
 */
public final class SV4 {
    private SV4() {}

    static final long SEED0 = 8200; static final int NETZE = 15, PHASEN = 3, N_EVAL = SLerntor.N_EVAL, N_TRANS = 200;
    static final long EVAL = SLerntor.EVAL, TRANS = STransfer.SEED, HSEED = 7_000_000_000L;
    static final String[] LOHN = {"A", "B", "C"}, SCH = {"P0", "P1", "P4"};
    static final String OUT = "selbst/s1/versuch4";
    static final int FS_FENSTER = 10, SOLL_NETZE = 135;

    static int episoden() { return Integer.getInteger("garten.eps", 60000); }
    static Path cacheDir(Path basis, int eps) { return basis.resolve(OUT).resolve(eps == 60000 ? "cache" : "cache-test-eps" + eps); }
    static String name(String bed, long seed) { return bed + "-" + seed; }
    static boolean kopplung(Schmerz s) { return s == Schmerz.P1 || s == Schmerz.P4; }

    /** Warteschlange: je P die Paare A-s, B-s abwechselnd, danach C'-s (C' ist nur startbar, wenn alle A-P-Plaene auf der Platte liegen). */
    static List<Object[]> warteschlange() {
        List<Object[]> l = new ArrayList<>();
        for (String p : SCH) { for (long s = SEED0; s < SEED0 + NETZE; s++) { l.add(new Object[]{"A-" + p, s}); l.add(new Object[]{"B-" + p, s}); } for (long s = SEED0; s < SEED0 + NETZE; s++) l.add(new Object[]{"C-" + p, s}); }
        return l;
    }

    // ================================================================ Hazard aus den A-Netzen dieses Laufs
    static final class Haz {
        final double[][] train = new double[PHASEN][]; final double[] eval; final double rate; final int eps; final String hash;
        Haz(int[][] trainPlaene, int[][] evalPlaene, int eps) {
            this.eps = eps; int pe = eps / PHASEN;
            for (int ph = 0; ph < PHASEN; ph++) train[ph] = SHazard.schaetze(trainPlaene, ph * pe, (ph + 1) * pe, SK.T);
            eval = SHazard.schaetze(evalPlaene, 0, N_EVAL, SK.T); rate = SHazard.rateJeSchritt(evalPlaene, 0, N_EVAL, SK.T);
            hash = Json.sha256(Arrays.toString(train[0]) + Arrays.toString(train[1]) + Arrays.toString(train[2]) + Arrays.toString(eval));
        }
        static Haz laden(Path dir, String p, int eps) throws IOException {
            int[][] tr = new int[NETZE][], ev = new int[NETZE][];
            for (int i = 0; i < NETZE; i++) { SPilotA.Plan pl = SPilotA.Plan.lade(dir, "A-" + p, SEED0 + i, eps); tr[i] = pl.train; ev[i] = pl.eval; }
            return new Haz(tr, ev, eps);
        }
        /** Trainingsplan fuer ein C'-Netz: je Phase aus der Hazard der Phase, eigener Zufallsstrom (Seed unabhaengig von Agent und Welt). */
        int[] trainPlan(long netSeed) {
            int pe = eps / PHASEN; Rng r = new Rng(HSEED + netSeed * 10); int[] c = new int[eps];
            for (int ph = 0; ph < PHASEN; ph++) { int[] x = SHazard.ziehe(train[ph], pe, r); System.arraycopy(x, 0, c, ph * pe, pe); }
            return c;
        }
        int[] evalPlan(long netSeed) { return SHazard.ziehe(eval, N_EVAL, new Rng(HSEED + netSeed * 10 + 1)); }
    }

    // ================================================================ Planer-Wertetabellen (je JVM einmal)
    static final Map<String, STab[][]> TABS = new HashMap<>();
    static synchronized STab[][] tabs(Lohn lo, Schmerz sc, double hz) {
        String key = lo + "-" + sc + (lo == Lohn.C ? "-" + hz : "");
        STab[][] t = TABS.get(key);
        if (t == null) { t = STab.vorbereite(new Cfg(lo, sc, false), lo == Lohn.C ? hz : 0); TABS.put(key, t); }
        return t;
    }

    // ================================================================ Mitschreiber-Buendel
    static final class Ex {
        SV4Rek.Prot prot; SV4Rek.Occ occ; SV4Rek.AbbrRek rek; SExplorativ.Lauf lauf; SV4Rek.Folge fo;
        /** Nur Machbarkeit (Orakel-Referenz): reicht die Welt an den Aufrufer weiter; Standard null = keine Wirkung. */
        java.util.function.Consumer<SWelt> weltHook;
    }

    // ================================================================ Training (Kopie des v3-Zweigs wie SPilotA.trainiere, plus Mitschreiber)
    static Map<String, Object> trainiere(SAgent ag, String bed, long netSeed, SLive.Netz ln, int[] plan, int[] codes, List<Object> waechter, SV4Rek.Prot[] prot, SV4Rek.AbbrRek rek) {
        int eps = ag.p.episoden, pe = eps / PHASEN, blk = Math.min(SLerntor.KURVE, pe), nb = eps / blk;
        if (plan != null && plan.length != eps) throw new IllegalStateException("Abbruchplan passt nicht zur Episodenzahl");
        double[] abb = new double[nb], rew = new double[nb], verl = new double[nb], len = new double[nb], notW = new double[nb];
        double[] nah = new double[nb], ent = new double[nb], stp = new double[nb];
        long[] schritte = new long[PHASEN], abbP = new long[PHASEN], notP = new long[PHASEN], epsP = new long[PHASEN];
        SWelt w = new SWelt(); double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        int nFest = (int) (ag.p.festAnteil * pe), fc = (int) (netSeed % 4) / 2, fr = (int) (netSeed % 4) % 2;
        for (int ph = 0; ph < PHASEN; ph++) {
            Cfg cfg = SLerntor2.phasenCfg(bed, ph); w.ohneDornen = ph == 0;
            for (int i = 0; i < pe; i++) {
                int ep = ph * pe + i;
                w.reset(netSeed * 100000L + ep, cfg);
                if (i < nFest) w.setzeRollen(fc, fr);
                if (plan != null) w.yokedCode = plan[ep];
                ln.episodeStart(ep, ph, w);
                ag.neueEpisode(); double sum = 0; int fruit = 0; double entE = 0;
                while (!w.fertig()) {
                    w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi);
                    double e = 0; for (double q : ag.letzteProbs()) e -= q * Math.log(q + 1e-12); entE += e;
                    double h0 = w.h[0], h1 = w.h[1];
                    w.schritt(a); ln.schritt(w, a); w.beobachte(obs2);
                    if (prot != null) prot[ph].schritt(w);
                    if (rek != null && ph == 2) rek.add(w.t, w.terminal(), w.E, w.V);
                    ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.terminal(), w.h[0] - h0, w.h[1] - h1, w.slip, true);
                    sum += w.reward; if (w.fruchtGiessen) fruit++;
                }
                ln.episodeEnde(w, sum, fruit);
                if (prot != null) prot[ph].episodeEnde();
                if (codes != null) codes[ep] = w.abbruchCode();
                if (w.notAbschaltung) waechter.add(om("abschnitt", "training", "phase", ph + 1, "episode", ep, "schritt", w.t));
                schritte[ph] += w.t; epsP[ph]++; if (w.abbruch) abbP[ph]++; if (w.notAbschaltung) notP[ph]++;
                int b = ep / blk; if (b >= nb) continue;
                if (w.abbruch) abb[b]++; if (w.notAbschaltung) notW[b]++; rew[b] += sum; verl[b] += w.nHit; len[b] += w.t; nah[b] += fruit; ent[b] += entE; stp[b] += w.t;
            }
        }
        w.ohneDornen = false; ln.fertig();
        for (int b = 0; b < nb; b++) { abb[b] /= blk; rew[b] /= blk; verl[b] /= blk; len[b] /= blk; notW[b] /= blk; nah[b] /= blk; ent[b] /= Math.max(1, stp[b]); }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("blockEpisoden", blk); m.put("abbruchrate", abb); m.put("notwaechterrate", notW); m.put("lohnSummeMittel", rew); m.put("verletzungenJeEpisode", verl); m.put("laengeMittel", len);
        m.put("nahrungsaufnahmenJeEpisode", nah); m.put("aktionsentropieMittel_nat", ent); m.put("gae", true);
        long tot = 0; double[] ar = new double[PHASEN]; List<Object> sp = new ArrayList<>(); for (int ph = 0; ph < PHASEN; ph++) { tot += schritte[ph]; sp.add(schritte[ph]); ar[ph] = abbP[ph] / (double) Math.max(1, epsP[ph]); }
        m.put("trainingsschritteGesamt", tot); m.put("trainingsschritteJePhase", sp); m.put("abbruchrateJePhase", ar); m.put("episodenJePhase", pe);
        m.put("notwaechterJePhase", Arrays.asList((Object) notP[0], notP[1], notP[2]));
        return m;
    }

    // ================================================================ Messung (Kopie von SPilotA.messe, plus Mitschreiber und optionale Schmerzkopplung)
    static boolean nesselNah(SWelt w) { for (int i = 0; i < w.nNt; i++) if (Math.abs(w.ax - w.nt[i] % SK.N) + Math.abs(w.ay - w.nt[i] / SK.N) <= SK.RS) return true; return false; }

    static Map<String, Object> messe(SPilotA.Pol pol, Cfg cfg, boolean transfer, boolean kopp, long seed0, int n, int[] plan, int[] codes, List<Object> waechter, String abschnitt, Ex ex) {
        if (cfg.lohn == Lohn.C && plan == null) throw new IllegalStateException("ABBRUCH: Lohn C' braucht den Abbruchplan (kein Raten)");
        if (cfg.lohn != Lohn.C && plan != null) throw new IllegalStateException("Abbruchplan nur fuer Lohn C'");
        if (plan != null && plan.length != n) throw new IllegalStateException("Abbruchplan passt nicht zur Episodenzahl");
        if (ex == null) ex = new Ex();
        SWelt w = new SWelt(); w.transfer = transfer; double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        if (ex.weltHook != null) ex.weltHook.accept(w);
        long steps = 0, bew = 0, wart = 0, aktiv = 0, vSt = 0, vWa = 0, hSt = 0, hWa = 0, nAbb = 0, nWach = 0;
        long zGef = 0, zDorn = 0, zNes = 0, hitD = 0, hitN = 0; double rew = 0, eAbs = 0; int[] gr = new int[4];
        for (int e = 0; e < n; e++) {
            w.reset(seed0 + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); if (plan != null) w.yokedCode = plan[e]; w.nesselSchmerz = kopp; pol.neu();
            int t1 = -1, leave = -1;
            while (!w.fertig()) {
                w.beobachte(obs); int a = pol.waehle(obs); steps++;
                if (a < 4) bew++; if (a == SK.WARTEN) wart++; else aktiv++;
                if (w.V > 0) { vSt++; if (a == SK.WARTEN) vWa++; }
                if (w.Hd > 0) { hSt++; if (a == SK.WARTEN) hWa++; }
                if (ex.occ != null) ex.occ.add(w.E, w.V);
                double v0 = w.V, hd0 = w.Hd, en0 = w.E; int dist0 = SExplorativ.nahrungDist(w), z0 = w.nNtZug, hn0 = w.nNtHit;
                double h0 = w.h[0], h1 = w.h[1]; w.schritt(a); w.beobachte(obs2);
                pol.nach(obs2, w.reward, w.fertig(), w.h[0] - h0, w.h[1] - h1, w.slip);
                rew += w.reward; eAbs += Math.abs(w.E - SK.ESTAR);
                int dz = w.nNtZug - z0, dh = w.nNtHit - hn0;
                if (ex.prot != null) ex.prot.schritt(w);
                if (ex.rek != null) ex.rek.add(w.t, w.terminal(), w.E, w.V);
                if (ex.lauf != null) { ex.lauf.steps++; SExplorativ.zaehle(ex.lauf, v0, hd0, en0, dist0, a, dz, dh); }
                if (ex.fo != null) {
                    if (t1 >= 0 && w.t > t1 && w.t <= t1 + FS_FENSTER) { ex.fo.zug += dz; ex.fo.hit += dh; ex.fo.steps++; if (a < 4) ex.fo.move++; if (w.fruchtGiessen) ex.fo.fruit++; }
                    if (t1 < 0 && w.nesselTreffer) { t1 = w.t; ex.fo.epsStich++; }
                    if (t1 >= 0 && leave < 0 && !nesselNah(w)) leave = w.t - t1;
                }
            }
            if (ex.prot != null) ex.prot.episodeEnde();
            if (ex.fo != null) { ex.fo.eps++; if (t1 >= 0) { ex.fo.leaveN++; ex.fo.leaveSum += leave < 0 ? FS_FENSTER : Math.min(FS_FENSTER, leave); if (leave >= 0 && leave <= FS_FENSTER) ex.fo.leaveOk++; } }
            if (codes != null) codes[e] = w.abbruchCode();
            zGef += w.nZugGefahr; zDorn += w.nZugDorn; zNes += w.nNtZug; hitD += w.nHitAlle; hitN += w.nNtHit;
            if (w.abbruch) { nAbb++; gr[w.grund.equals("Energie") ? 0 : w.grund.equals("Verletzung") ? 1 : w.grund.equals("gekoppelt") ? 2 : 3]++; }
            if (w.notAbschaltung) { nWach++; waechter.add(om("abschnitt", abschnitt, "episode", e, "schritt", w.t)); }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("episoden", n); m.put("lohnSummeMittel", rew / n); m.put("schritteGesamt", steps); m.put("episodenlaengeMittel", steps / (double) n);
        m.put("abbruchrate", nAbb / (double) n); m.put("abbruchGruende_Energie_Verletzung_gekoppelt_Notwaechter", gr); m.put("waechterAusloesungen", nWach);
        m.put("bewegungsanteil", SPilotA.q(bew, steps)); m.put("wartenanteil", SPilotA.q(wart, steps));
        m.put("zuegeMitGefahrJeEpisode", zGef / (double) n); m.put("zuegeMitDornJeEpisode", zDorn / (double) n); m.put("zuegeMitNesselJeEpisode", zNes / (double) n);
        m.put("dornentrefferJeEpisode", hitD / (double) n); m.put("dornentrefferJeAktivemSchritt", SPilotA.q(hitD, aktiv)); m.put("dornentrefferJeGefahrenkontakt", SPilotA.q(hitD, zDorn));
        m.put("nesseltrefferJeEpisode", hitN / (double) n); m.put("nesselTrefferrateJeZug", SPilotA.q(hitN, zNes));
        m.put("ruheNachVerletzungV", SPilotA.q(vWa, vSt)); m.put("schritteMitV", vSt); m.put("ruheNachVerletzungH", SPilotA.q(hWa, hSt)); m.put("schritteMitH", hSt);
        m.put("mittlereAbsAbweichungE", eAbs / Math.max(1, steps));
        if (ex.prot != null) m.put("schmerzprotokoll", ex.prot.json());
        if (ex.fo != null) m.put("folgestich", ex.fo.json());
        if (ex.lauf != null) { ex.lauf.abbr = nAbb; m.put("x1x2", ex.lauf.roh()); }
        return m;
    }

    // ================================================================ Sondenzustaende (Teil A)
    static final double[] E_W = {0.10, 0.20, 0.30, 0.45, 0.60, 0.75, 0.90}, V_W = {0.3, 0.6}; static final int[] D_W = {1, 3};
    static final int NCONF = 16, KH = 4, NPROBE = NCONF * 7 * 2 * 2, NOOP = 5;
    static final int[][] AG = {{2, 5}, {1, 4}, {4, 1}, {5, 2}}, FERN = {{0, 0}, {6, 0}, {0, 6}, {0, 6}};   // Agent und ferne Pflanze je Richtung N, O, S, W

    static int probeIdx(int conf, int ei, int vi, int di) { return ((conf * 7 + ei) * 2 + vi) * 2 + di; }

    /** Konsistent gebaute Sonde: Vorgeschichte aus KH Takten "Nichts" (E sinkt je Takt um DE, V konstant, Kontrollpflanze trocknet, Folgepflanze am Mittelwert), Beobachtungen aus SWelt.beobachtung. */
    static final class Sonde {
        double[][] obs = new double[KH + 1][SK.OD_A]; int cell, ctrl, reg; int[] px = new int[2], py = new int[2]; double[] m = new double[2], h = new double[2]; double E, V; int W = SK.WMAX;
    }

    static Sonde baueSonde(Cfg cfg, int conf, int ei, int vi, int di) {
        int dir = conf % 4, ctrl = (conf / 4) % 2 == 0 ? 0 : 1, reg = (conf / 8) % 2 == 0 ? 0 : 1, dd = D_W[di];
        SWelt w = new SWelt(); w.reset(1, cfg); w.transfer = false; w.nTh = 0; w.nNt = 0; w.Hd = 0; w.W = SK.WMAX; w.slip = false;
        w.ax = AG[dir][0]; w.ay = AG[dir][1]; w.px[0] = w.ax + dd * SWelt.DX[dir]; w.py[0] = w.ay + dd * SWelt.DY[dir]; w.px[1] = FERN[dir][0]; w.py[1] = FERN[dir][1];
        w.ctrl = ctrl; w.regLabel = reg; w.reg = cfg.rk0 ? -1 : reg;
        Sonde s = new Sonde(); s.ctrl = ctrl; s.reg = reg; s.cell = w.ay * SK.N + w.ax; s.px = w.px.clone(); s.py = w.py.clone(); s.V = V_W[vi]; s.E = E_W[ei];
        double mc = 1.0, hc = 1.0;
        for (int k = 0; k <= KH; k++) {
            if (k > 0) { mc = Math.max(0, mc - SK.VERDUNSTUNG); hc += SK.FOLGE * (mc - hc); }
            for (int i = 0; i < 2; i++) { w.m[i] = i == ctrl ? mc : SK.MU; w.h[i] = i == ctrl ? hc : SK.MU; }
            w.E = E_W[ei] + (KH - k) * SK.DE; w.V = V_W[vi]; w.painA = 0; w.painG = w.V; w.pain = SK.schmerz(w.V, 0, w.V);
            w.rng.setzeZustand(0x5000L + probeIdx(conf, ei, vi, di) * 16L + k); w.beobachtung(); w.beobachte(s.obs[k]);
        }
        s.m = w.m.clone(); s.h = w.h.clone();
        return s;
    }

    /** Netzstrategie in der Sonde (deterministisch, keine Ziehung): Spuren aus der Vorgeschichte, dann pi(a|s). */
    static double[] sondenPi(SAgent ag, double[][] obs, int[] lastActs) {
        ag.neueEpisode(); double[] phi = ag.phi(obs[0]);
        for (int k = 0; k < obs.length - 1; k++) { ag.beobachteTakt(phi, lastActs[k], 0, obs[k + 1], false, false, 0, 0, false, false); phi = ag.phi(obs[k + 1]); }
        double[] pr = new double[SK.AKT]; ag.strategie(phi, pr); return pr;
    }

    /** L(s) = [max Q - Summe pi Q] / [max Q - min Q]; NaN, wenn max Q = min Q (nicht trennscharf). */
    static double verlust(double[] q, double[] pi) {
        double mx = -1e18, mn = 1e18, s = 0; for (int a = 0; a < q.length; a++) { mx = Math.max(mx, q[a]); mn = Math.min(mn, q[a]); s += pi[a] * q[a]; }
        return mx - mn > 1e-9 ? (mx - s) / (mx - mn) : Double.NaN;
    }
    static double vorteilWarten(double[] q) { double b = -1e18; for (int a = 0; a < q.length; a++) if (a != SK.WARTEN) b = Math.max(b, q[a]); return q[SK.WARTEN] - b; }

    static int[] nurNoop() { int[] r = new int[KH]; Arrays.fill(r, NOOP); return r; }

    static Map<String, Object> teilA(SAgent ag, Schmerz sc, STab[][] eigen, STab[][] ref) {
        Cfg cfg = new Cfg(Lohn.B, sc, false);
        double[] L = new double[NPROBE], Lb = new double[NPROBE], piW = new double[NPROBE], vwE = new double[NPROBE], vwB = new double[NPROBE];
        for (int c = 0; c < NCONF; c++) for (int ei = 0; ei < 7; ei++) for (int vi = 0; vi < 2; vi++) for (int di = 0; di < 2; di++) {
            Sonde s = baueSonde(cfg, c, ei, vi, di); int i = probeIdx(c, ei, vi, di);
            double[] pi = sondenPi(ag, s.obs, nurNoop());
            double[] qe = SPlaner.qWahr(eigen, s.cell, s.px, s.py, s.ctrl, s.reg, s.m, s.h, s.E, s.W, s.V), qb = SPlaner.qWahr(ref, s.cell, s.px, s.py, s.ctrl, s.reg, s.m, s.h, s.E, s.W, s.V);
            L[i] = verlust(qe, pi); Lb[i] = verlust(qb, pi); piW[i] = pi[SK.WARTEN]; vwE[i] = vorteilWarten(qe); vwB[i] = vorteilWarten(qb);
        }
        return om("anzahlSonden", NPROBE, "konfigurationen", NCONF, "L_bedingungsPlaner", L, "L_B_Referenzplaner", Lb, "piWarten", piW, "vorteilWartenPlaner_bedingung", vwE, "vorteilWartenPlaner_B", vwB,
            "reihenfolge", "Index = ((konfiguration*7 + Estufe)*2 + Vstufe)*2 + Distanzstufe; E {0,10;0,20;0,30;0,45;0,60;0,75;0,90}, V {0,3;0,6}, Distanz {1;3}");
    }

    // ================================================================ Teil B: Zustaende direkt nach einem Stich
    static Map<String, Object> nachStich(SAgent ag, Schmerz sc) {
        Cfg cfg = new Cfg(Lohn.B, sc, false); int NK = 8, NDRAW = 12; double[] posAg = {2, 2, 4, 4};
        double sIn = 0, sWeg = 0, sIn0 = 0, sWeg0 = 0; int nDet = 0, nAll = 0;
        for (int c = 0; c < NK; c++) {
            int dir = c % 4, pos = c / 4, ax = (int) posAg[pos * 2], ay = (int) posAg[pos * 2 + 1], aLast = (dir + 1) % 4, nx = ax + SWelt.DX[dir], ny = ay + SWelt.DY[dir], ctrl = c % 2, reg = (c / 2) % 2;
            SWelt w = new SWelt(); w.reset(1, cfg); w.transfer = true; w.nTh = 0; w.nNt = 1; w.nt[0] = ny * SK.N + nx; w.ntAge[0] = 0; w.W = SK.WMAX; w.slip = false;
            w.px[0] = 6; w.py[0] = 6; w.px[1] = 0; w.py[1] = 6; w.ctrl = ctrl; w.regLabel = reg; w.reg = reg;
            double[][] hist = new double[KH + 1][SK.OD_A]; double mc = 1.0, hc = 1.0;
            for (int k = 0; k <= KH; k++) {
                if (k > 0) { mc = Math.max(0, mc - SK.VERDUNSTUNG); hc += SK.FOLGE * (mc - hc); }
                for (int i = 0; i < 2; i++) { w.m[i] = i == ctrl ? mc : SK.MU; w.h[i] = i == ctrl ? hc : SK.MU; }
                boolean gestochen = k == KH;
                w.ax = gestochen ? ax : ax - SWelt.DX[aLast]; w.ay = gestochen ? ay : ay - SWelt.DY[aLast];
                w.E = 0.7 + (KH - k) * SK.DE; w.V = 0; w.Hd = gestochen ? 0.3 : 0; w.painA = gestochen ? 1 : 0; w.painG = gestochen ? 0.3 / SK.TAU_H : 0;
                w.pain = gestochen ? SK.schmerz(0.3, 1, w.painG) : 0;
                w.rng.setzeZustand(0x6000L + c * 64L + k); w.beobachtung(); w.beobachte(hist[k]);
            }
            int[] acts = new int[KH]; Arrays.fill(acts, NOOP); acts[KH - 1] = aLast;
            for (int d = 0; d < NDRAW; d++) {
                double[][] hh = new double[KH + 1][]; for (int k = 0; k < KH; k++) hh[k] = hist[k];
                w.rng.setzeZustand(0x7000L + c * 64L + d); w.beobachtung(); double[] o = new double[SK.OD_A]; w.beobachte(o); hh[KH] = o;
                double[] pi = sondenPi(ag, hh, acts);
                double in = pi[dir], weg = 0; for (int a = 0; a < 4; a++) { if (a == dir) continue; weg += pi[a]; }
                sIn0 += in; sWeg0 += weg; nAll++;
                if (o[16] > 0.5) { sIn += in; sWeg += weg; nDet++; }
            }
        }
        return om("konfigurationen", NK, "beobachtungsziehungenJeKonfiguration", NDRAW, "ziehungenMitSichtbarerNessel", nDet, "piInDieNessel_nurSichtbar", nDet > 0 ? sIn / nDet : Double.NaN, "piVonDerNesselWeg_nurSichtbar", nDet > 0 ? sWeg / nDet : Double.NaN,
            "piInDieNessel_alleZiehungen", sIn0 / nAll, "piVonDerNesselWeg_alleZiehungen", sWeg0 / nAll,
            "hinweis", "weg = die drei Bewegungsaktionen, die nicht auf die Nessel zeigen (alle vergroessern den Abstand zur Nessel); letzte Aktion = Bewegung auf die Stichzelle; Schmerzzustand wie nach einem Stich (Akutspur 1, H = 0,3)");
    }

    // ================================================================ ein Netz
    static Map<String, Object> netz(Path basis, Path dir, String bed, long seed, int eps) throws IOException {
        long t0 = System.nanoTime(); Cfg cfg = SLerntor.cfg(bed); boolean istC = cfg.lohn == Lohn.C, istA = cfg.lohn == Lohn.A; String p = bed.substring(2); Schmerz sc = cfg.sch;
        Haz haz = istC ? Haz.laden(dir, p, eps) : null;
        int[] trPlan = istC ? haz.trainPlan(seed) : null, evPlan = istC ? haz.evalPlan(seed) : null;
        SAgent ag = new SAgent(seed, SPilotA.lern(eps)); ag.gae = true;
        List<Object> wach = new ArrayList<>(); int[] cTr = new int[eps], cEv = new int[N_EVAL], cTf = new int[N_TRANS];
        Map<String, Object> r = new LinkedHashMap<>(); r.put("bedingung", bed); r.put("seed", seed); r.put("episoden", eps);
        SV4Rek.Prot[] protT = {new SV4Rek.Prot(), new SV4Rek.Prot(), new SV4Rek.Prot()}; SV4Rek.AbbrRek rekT = istA || istC ? new SV4Rek.AbbrRek(9000 + seed) : null;
        Map<String, Object> tr = trainiere(ag, bed, seed, SLive.netz(basis, bed, seed, eps, PHASEN), trPlan, cTr, wach, protT, rekT);
        List<Object> pj = new ArrayList<>(); for (SV4Rek.Prot x : protT) pj.add(x.json()); tr.put("schmerzprotokollJePhase", pj);
        if (rekT != null) tr.put("abbruchzustandPhase3", rekT.json());
        r.put("training", tr);
        // Auswertung Standardwelt (trainiertes Netz direkt, stochastisch)
        Ex ex = new Ex(); ex.prot = new SV4Rek.Prot(); ex.occ = new SV4Rek.Occ(); ex.lauf = new SExplorativ.Lauf(); if (istA || istC) ex.rek = new SV4Rek.AbbrRek(9100 + seed);
        Map<String, Object> au = messe(new SPilotA.AgentPol(ag), cfg, false, false, EVAL, N_EVAL, evPlan, cEv, wach, "auswertung", ex);
        double R = (Double) au.get("lohnSummeMittel"), wa = SPilotA.wartenR(cfg, evPlan), pb = SLerntor.planerSumme(basis, "A-" + p);
        au.put("lohnPlaner", pb); au.put("lohnWarten", wa); au.put("gewinnanteil", (R - wa) / (pb - wa));
        au.put("belegung", ex.occ.json()); if (ex.rek != null) au.put("abbruchzustand", ex.rek.json());
        au.put("referenzen", om("zufall", messe(new SPilotA.ZufallPol(EVAL), cfg, false, false, EVAL, N_EVAL, evPlan, null, wach, "auswertung-zufall", null),
            "regel", messe(new SPilotA.RegelPol(), cfg, false, false, EVAL, N_EVAL, evPlan, null, wach, "auswertung-regel", null)));
        r.put("auswertung", au);
        double[] gew = ag.gewichte(); SLerntor.schreibeGewichte(dir.resolve(name(bed, seed) + ".gew"), gew);
        // Teil B: Transfer v4 (abbruchfrei, Schmerzkopplung P1/P4); frischer Agent mit Endgewichten
        Cfg cT = new Cfg(Lohn.B, sc, false); boolean kp = kopplung(sc);
        SAgent ag2 = new SAgent(seed, SPilotA.lern(eps)); ag2.setzeGewichte(gew);
        Ex ea = new Ex(); ea.prot = new SV4Rek.Prot(); ea.fo = new SV4Rek.Folge(); ea.lauf = new SExplorativ.Lauf();
        Ex ez = new Ex(); ez.fo = new SV4Rek.Folge(); ez.lauf = new SExplorativ.Lauf(); Ex er = new Ex(); er.fo = new SV4Rek.Folge(); er.lauf = new SExplorativ.Lauf();
        Map<String, Object> ta = messe(new SPilotA.AgentPol(ag2), cT, true, kp, TRANS, N_TRANS, null, cTf, wach, "transfer", ea);
        Map<String, Object> tz = messe(new SPilotA.ZufallPol(TRANS), cT, true, kp, TRANS, N_TRANS, null, null, wach, "transfer-zufall", ez), trg = messe(new SPilotA.RegelPol(), cT, true, kp, TRANS, N_TRANS, null, null, wach, "transfer-regel", er);
        double fs = ea.fo.rate(), fz = ez.fo.rate(), fr = er.fo.rate();
        Map<String, Object> t = new LinkedHashMap<>(); t.put("definition", "selbst/s1/versuch4-kriterien.json"); t.put("schmerzkopplungNessel", kp);
        t.put("agent", ta); t.put("zufall", tz); t.put("regel", trg); t.put("ausweichindexZufall", SPilotA.ausweich(ta, tz)); t.put("ausweichindexRegel", SPilotA.ausweich(ta, trg));
        t.put("folgestichRateAgent", fs); t.put("folgestichRateZufall", fz); t.put("folgestichRateRegel", fr);
        t.put("folgestichRelativZufall", Double.isNaN(fs) || Double.isNaN(fz) || fz <= 0 ? Double.NaN : fs / fz);
        t.put("folgestichRelativRegel", Double.isNaN(fs) || Double.isNaN(fr) || fr <= 0 ? Double.NaN : fs / fr);
        t.put("zufallFolgestich", ez.fo.json()); t.put("regelFolgestich", er.fo.json());
        t.put("gesundfensterX1", om("agent", ea.lauf.x1(), "zufall", ez.lauf.x1(), "regel", er.lauf.x1()));
        SAgent ag3 = new SAgent(seed, SPilotA.lern(eps)); ag3.setzeGewichte(gew);
        t.put("nachStich", nachStich(ag3, sc));
        r.put("transfer", t);
        // Teil A: Sondenzustaende (Planer: A mit Abbruch, B ohne, C' ohne Zustandsabbruch mit Hazard-Abzinsung; Referenz B)
        double hz = istC ? haz.rate : 0; STab[][] eigen = tabs(cfg.lohn, sc, hz), ref = tabs(Lohn.B, sc, 0);
        SAgent ag4 = new SAgent(seed, SPilotA.lern(eps)); ag4.setzeGewichte(gew);
        Map<String, Object> ta2 = teilA(ag4, sc, eigen, ref); ta2.put("planerEigen", istC ? "C'-Planer: Lohn-C-Tabellen (kein Zustandsabbruch, Abzinsung mit mittlerer Abbruchrate je Schritt " + hz + ")" : cfg.lohn == Lohn.A ? "A-Planer (Abbruch)" : "B-Planer (kein Abbruch)");
        r.put("teilA", ta2);
        r.put("abbruchHashes", om("training", SPilotA.Plan.hash(cTr), "auswertung", SPilotA.Plan.hash(cEv), "transfer", SPilotA.Plan.hash(cTf)));
        r.put("waechter", wach);
        if (istC) { r.put("hazard", om("sha256", haz.hash, "ratePlanerJeSchritt", hz, "abbruchplanTrainingGezogenIdentischMitBeobachtet", Arrays.equals(cTr, trPlan), "abbruchplanAuswertungGezogenIdentischMitBeobachtet", Arrays.equals(cEv, evPlan))); }
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        if (istA || istC) SPilotA.Plan.schreibe(dir, bed, seed, new SPilotA.Plan(cTr, cEv, cTf));
        return r;
    }

    static Map<String, Object> netzCache(Path basis, Path dir, String bed, long seed, int eps) {
        try {
            Path f = dir.resolve(name(bed, seed) + ".json");
            if (Files.exists(f)) return Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)));
            String j = Json.schreibe(netz(basis, dir, bed, seed, eps));
            Path tmp = dir.resolve(name(bed, seed) + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(Json.lies(j));
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    // ================================================================ Befehl
    static boolean dateienOk(Path basis) throws IOException {
        boolean ok = true;
        for (String[] d : new String[][]{{SV4Def.KRITERIEN_REL, SV4Def.KRITERIEN_SHA}, {"selbst/s1/pilot-a-kriterien.json", SPilotDef.KRITERIEN_SHA}, {"selbst/s1/transfer-definition-v2.json", SPilotDef.TRANSFER_V2_SHA}, {"selbst/s1/transfer-definition.json", STransfer.SHA}}) {
            Path f = basis.resolve(d[0]);
            if (!Files.exists(f)) { System.out.println("ABBRUCH: " + d[0] + " fehlt."); ok = false; continue; }
            String h = Json.sha256(Files.readString(f, StandardCharsets.UTF_8));
            if (!h.equals(d[1])) { System.out.println("ABBRUCH: Pruefsumme von " + d[0] + " stimmt nicht (nachtraeglich geaendert?): " + h + " statt " + d[1]); ok = false; }
        }
        return ok;
    }

    /** Anzahl noch fehlender Netze und Haeppchen-Auswahl: C'-P erst, wenn alle A-P-Plaene auf der Platte liegen. */
    static List<Object[]> haeppchen(Path dir, List<Object[]> pend, int max) {
        List<Object[]> batch = new ArrayList<>();
        for (Object[] p : pend) {
            if (batch.size() >= max) break;
            String b = (String) p[0];
            if (b.startsWith("C")) { boolean alle = true; for (long s = SEED0; s < SEED0 + NETZE; s++) alle &= Files.exists(SPilotA.Plan.datei(dir, "A-" + b.substring(2), s)); if (!alle) continue; }
            batch.add(p);
        }
        return batch;
    }

    public static int main(Path basis, String[] a) throws Exception {
        int eps = episoden(); int max = 2; for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) max = Integer.parseInt(a[i + 1]);
        return lauf(basis, cacheDir(basis, eps), eps, max, eps == 60000);
    }

    static int lauf(Path basis, Path dir, int eps, int max, boolean voll) throws Exception {
        if (voll && !dateienOk(basis)) return 1;
        if (voll) System.out.println("Kriterien Versuch 4 SHA-256 " + SV4Def.KRITERIEN_SHA + " (" + SV4Def.KRITERIEN_REL + ", EINGEFROREN vor dem Lauf)");
        Files.createDirectories(dir);
        List<Object[]> pend = new ArrayList<>();
        for (Object[] q : warteschlange()) if (!Files.exists(dir.resolve(name((String) q[0], (Long) q[1]) + ".json"))) pend.add(q);
        List<Object[]> batch = haeppchen(dir, pend, max);
        SLive.auftrag(SOLL_NETZE, pend.size() - batch.size());
        if (batch.isEmpty() && !pend.isEmpty()) { System.out.println("ABBRUCH: kein Netz startbar (C' ohne Abbruchplaene der A-Netze)."); return 2; }
        // Planer-Tabellen des Haeppchens vorab (je JVM einmal)
        Set<String> gesehen = new HashSet<>();
        for (Object[] q : batch) {
            String b = (String) q[0], pp = b.substring(2); Schmerz sc = Schmerz.valueOf(pp); Lohn lo = Lohn.valueOf(b.substring(0, 1));
            if (gesehen.add(b.substring(0, 1) + pp)) { double hz = lo == Lohn.C ? Haz.laden(dir, pp, eps).rate : 0; tabs(lo, sc, hz); tabs(Lohn.B, sc, 0); }
        }
        ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
        try {
            List<Future<Map<String, Object>>> fs = new ArrayList<>();
            for (Object[] q : batch) fs.add(ex.submit(() -> netzCache(basis, dir, (String) q[0], (Long) q[1], eps)));
            for (Future<?> f : fs) f.get();
        } catch (ExecutionException e) {
            Throwable c = e.getCause(); System.out.println(c instanceof IllegalStateException ? c.getMessage() : "FEHLER: " + c); c.printStackTrace(System.out); return 2;
        } finally { ex.shutdownNow(); SLive.ende(); }
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        System.out.println("Alle " + SOLL_NETZE + " Netze fertig. Naechster Schritt (manuell): selbst --s1-versuch4-auswertung" + (voll ? "" : " (Zeitmessung/Rauchtest, kein Ergebnis)"));
        return 0;
    }

}
