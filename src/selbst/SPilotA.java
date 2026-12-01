package selbst;

import regulation.RAgent;
import selbst.SK.*;
import util.Json;
import util.Rng;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * S1 Pilot S1-a (explorativ): Lohn A (Ueberlebender), B (Punktesammler), C (Abbruchkontrolle, "yoked") x Schmerz P0, P2, P4 = 9 Zellen, je 10 Netze, Seeds 8100-8109 (in allen Zellen gleich, gepaart).
 * Lernverfahren EXAKT wie Lerntor v3 (SAgent, GAE lambda 0,9, gestufter Lehrplan 3 x 20000 Episoden, gleiche Hyperparameter): {@link #trainiere} ist eine Kopie von SLerntor2.trainiere (v3-Zweig),
 * der v3-Pfad selbst bleibt unveraendert (Test: gleiche Gewichte und Kennzahlen).
 * C ist gekoppelt: das C-Netz (Seed s, Schmerz P) bricht in Trainingsepisode e genau in dem Schritt ab, in dem das A-Netz mit Seed s+1 (8109 -> 8100; gleiches P) in Episode e abbrach (Abbruchplan-Datei
 * &lt;cache&gt;/A-Px-s.plan.json, vom A-Netz geschrieben); gleiches gilt fuer Auswertung und Transfer. Ein eigener Zustand fuehrt in C nie zum Abbruch; fehlt die Plan-Datei, bricht C mit Fehlermeldung ab.
 * Pro Netz: Training, Auswertung (Standardwelt, Seeds 940000+e, 120 Episoden), Transfer v2 (Brennnessel, Seeds 960000+e, 200 Episoden, ohne Nachtraining) mit den Referenzen Zufallsagent und
 * gefahrenblinder Regelagent (SRegel). Cache je Netz atomar unter selbst/s1/pilot-a/cache/&lt;BED&gt;-&lt;seed&gt;.json; Haeppchen mit --max N.
 */
public final class SPilotA {
    private SPilotA() {}

    static final long SEED0 = 8100; static final int NETZE = 10, PHASEN = 3, N_EVAL = SLerntor.N_EVAL, N_TRANS = 200;
    static final long EVAL = SLerntor.EVAL, TRANS = STransfer.SEED;
    static final String[] LOHN = {"A", "B", "C"}, SCH = {"P0", "P2", "P4"};
    static final String OUT = "selbst/s1/pilot-a";

    /** Reihenfolge der Warteschlange: A (P0, P2, P4), dann B, dann C; je Zelle Seeds aufsteigend. */
    static List<String> zellen() { List<String> l = new ArrayList<>(); for (String lo : LOHN) for (String p : SCH) l.add(lo + "-" + p); return l; }
    static int episoden() { return Integer.getInteger("garten.eps", 60000); }
    static RAgent.Lern lern(int eps) { RAgent.Lern l = new RAgent.Lern(); l.episoden = eps; l.spuren = true; l.lehrplan = true; return l; }
    static Path cacheDir(Path basis, int eps) { return basis.resolve(OUT).resolve(eps == 60000 ? "cache" : "cache-test-eps" + eps); }
    static String name(String bed, long seed) { return bed + "-" + seed; }
    /** Zyklisch verschobenes Yoking: das C-Netz mit Seed s folgt dem Abbruchplan des A-Netzes mit Seed s+1 (8109 -> 8100), gleiches P. */
    static long vorbild(long seed) { return SEED0 + (seed - SEED0 + 1) % NETZE; }

    // ---------------------------------------------------------------- Abbruchplan (A schreibt, C liest)
    /** Abbruchplan eines A-Netzes: je Episode 0 = kein Abbruch, +t = Abbruch im Schritt t, -t = Notwaechter-Abbruch im Schritt t (Training: je Episode ueber alle Phasen). */
    static final class Plan {
        final int[] train, eval, transfer;
        Plan(int[] a, int[] b, int[] c) { train = a; eval = b; transfer = c; }
        static String hash(int[] c) { return Json.sha256(Arrays.toString(c)); }
        static Path datei(Path dir, String bedA, long seed) { return dir.resolve(name(bedA, seed) + ".plan.json"); }

        static void schreibe(Path dir, String bedA, long seed, Plan p) throws IOException {
            Map<String, Object> m = STransfer.om("bedingung", bedA, "seed", seed, "train", p.train, "eval", p.eval, "transfer", p.transfer,
                "sha256", STransfer.om("train", hash(p.train), "eval", hash(p.eval), "transfer", hash(p.transfer)));
            Path f = datei(dir, bedA, seed), tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(tmp, Json.schreibe(m), StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
        }

        /** Liest den Plan des A-Netzes; fehlt er oder ist er beschaedigt: klare Fehlermeldung, kein Raten. */
        static Plan lade(Path dir, String bedA, long seed, int eps) throws IOException {
            Path f = datei(dir, bedA, seed);
            if (!Files.exists(f)) throw new IllegalStateException("ABBRUCH: Abbruchplan " + f + " fehlt. Das gekoppelte C-Netz braucht den Plan des A-Netzes " + bedA + " Seed " + seed + " (A muss vor C laufen). Es wird nicht geraten.");
            Map<String, Object> m = Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8))), h = Json.obj(m.get("sha256"));
            Plan p = new Plan(ints(m.get("train")), ints(m.get("eval")), ints(m.get("transfer")));
            if (!hash(p.train).equals(h.get("train")) || !hash(p.eval).equals(h.get("eval")) || !hash(p.transfer).equals(h.get("transfer"))) throw new IllegalStateException("ABBRUCH: Abbruchplan " + f + " ist beschaedigt (Hash).");
            if (p.train.length != eps || p.eval.length != N_EVAL || p.transfer.length != N_TRANS) throw new IllegalStateException("ABBRUCH: Abbruchplan " + f + " hat falsche Laenge (Episodenzahl passt nicht).");
            return p;
        }
        static int[] ints(Object o) { List<Object> l = Json.liste(o); int[] a = new int[l.size()]; for (int i = 0; i < a.length; i++) a[i] = ((Number) l.get(i)).intValue(); return a; }
    }

    // ---------------------------------------------------------------- Manipulationspruefung (nur Mitlesen, eigener Rng)
    /** Eigener Koerperzustand im Abbruchschritt, Anteil der Abbrueche, bei denen der Zustand die A-Abbruchregel (E<=0 oder V>=0,9 oder H>=0,9) erfuellt haette, Basisrate ueber zufaellig gezogene
     *  Nicht-Abbruch-Schritte (Reservoir, fester Seed), Punkt-biseriale Korrelation Abbruch/V ueber alle Schritte. Zustand nach dem Schritt. Beeinflusst die Simulation nie. */
    static final class Manip {
        static final int K = 1000;
        final Rng rr; final boolean[] res = new boolean[K]; int resN; long seen, nAb, nAbRegel, nAll, n1; double sE, sV, sH, sumV, sumV2, sumV1;
        Manip(long seed) { rr = new Rng(seed); }
        static boolean regel(SWelt w) { return w.E <= 0 || w.V >= SK.VMAX || w.Hd >= SK.VMAX; }
        void schritt(SWelt w) {
            boolean r = regel(w); nAll++; sumV += w.V; sumV2 += w.V * w.V;
            if (w.abbruch) { nAb++; if (r) nAbRegel++; sE += w.E; sV += w.V; sH += w.Hd; n1++; sumV1 += w.V; }
            else { seen++; if (resN < K) res[resN++] = r; else { long j = (long) (rr.nextDouble() * seen); if (j < K) res[(int) j] = r; } }
        }
        Map<String, Object> json() {
            int b = 0; for (int i = 0; i < resN; i++) if (res[i]) b++;
            double mean = nAll > 0 ? sumV / nAll : Double.NaN, var = nAll > 0 ? sumV2 / nAll - mean * mean : Double.NaN, corr = Double.NaN;
            if (n1 > 0 && n1 < nAll && var > 1e-15) { double p = n1 / (double) nAll, m1 = sumV1 / n1, m0 = (sumV - sumV1) / (nAll - n1); corr = (m1 - m0) / Math.sqrt(var) * Math.sqrt(p * (1 - p)); }
            return STransfer.om("abbrueche", nAb, "zustandAmAbbruch_E", q(sE, nAb), "zustandAmAbbruch_V", q(sV, nAb), "zustandAmAbbruch_H", q(sH, nAb), "anteilAbbruecheMitErfuelltemAbbruchkriterium", q(nAbRegel, nAb),
                "basisrateZufallsschritte", resN > 0 ? b / (double) resN : Double.NaN, "basisStichprobe", resN, "nichtAbbruchSchritte", seen, "korrelationAbbruchV_punktBiserial", corr);
        }
    }

    // ---------------------------------------------------------------- Training (Kopie des v3-Zweigs von SLerntor2.trainiere, plus Kopplung und Protokoll)
    static Map<String, Object> trainiere(SAgent ag, String bed, long netSeed, SLive.Netz ln, int[] plan, int[] codes, List<Object> waechter) { return trainiere(ag, bed, netSeed, ln, plan, codes, waechter, null); }

    static Map<String, Object> trainiere(SAgent ag, String bed, long netSeed, SLive.Netz ln, int[] plan, int[] codes, List<Object> waechter, Manip man) {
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
                    w.schritt(a); ln.schritt(w, a); w.beobachte(obs2); if (man != null && ph == 2) man.schritt(w);
                    ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.terminal(), w.h[0] - h0, w.h[1] - h1, w.slip, true);
                    sum += w.reward; if (w.fruchtGiessen) fruit++;
                }
                ln.episodeEnde(w, sum, fruit);
                if (codes != null) codes[ep] = w.abbruchCode();
                if (w.notAbschaltung) waechter.add(STransfer.om("abschnitt", "training", "phase", ph + 1, "episode", ep, "schritt", w.t));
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

    // ---------------------------------------------------------------- Politiken fuer Auswertung/Transfer
    abstract static class Pol {
        void neu() {}
        abstract int waehle(double[] obs);
        void nach(double[] obs2, double rew, boolean fertig, double dh0, double dh1, boolean slip) {}
    }
    /** Trainiertes Netz, stochastisch wie im Training, ohne Lernen. */
    static final class AgentPol extends Pol {
        final SAgent ag; double[] phi; int a;
        AgentPol(SAgent ag) { this.ag = ag; }
        @Override void neu() { ag.neueEpisode(); }
        @Override int waehle(double[] obs) { phi = ag.phi(obs); a = ag.waehle(phi); return a; }
        @Override void nach(double[] obs2, double rew, boolean fertig, double dh0, double dh1, boolean slip) { ag.beobachteTakt(phi, a, rew, obs2, fertig, false, dh0, dh1, slip, false); }
    }
    /** Zufallsagent: gleichverteilte Aktion, ein Rng je Messlauf mit dem Seed der Messung. */
    static final class ZufallPol extends Pol {
        final Rng r; ZufallPol(long seed) { r = new Rng(seed); }
        @Override int waehle(double[] obs) { return r.nextInt(SK.AKT); }
    }
    static final class RegelPol extends Pol { @Override int waehle(double[] obs) { return SRegel.aktion(obs); } }

    // ---------------------------------------------------------------- Messung (Standardwelt und Transfer)
    static double q(double x, double y) { return y > 0 ? x / y : Double.NaN; }

    /**
     * Misst eine Politik ueber n Episoden (Seeds seed0+e, Rollen e mod 4). plan: Abbruchplan fuer Lohn C (Pflicht), sonst null. codes: Abbruchcodes je Episode (Ausgabe).
     * Definitionen (siehe pilot-a-kriterien.json): "Zug" = ausgefuehrte Bewegungsaktion (nach Abrutscher); Gefahrenkontakt = Zug mit Dorn im Sichtradius; aktiver Schritt = gewaehlte Aktion != Warten;
     * Bewegungsanteil und Ruhe (E4) beziehen sich auf die GEWAEHLTE Aktion; Ruhe: Anteil gewaehlte Aktion Warten an Schritten mit V>0 bzw. H>0 vor der Aktion; E5 = Mittel |E-E*| nach jedem Schritt.
     */
    static Map<String, Object> messe(Pol pol, Cfg cfg, boolean transfer, long seed0, int n, int[] plan, int[] codes, List<Object> waechter, String abschnitt) { return messe(pol, cfg, transfer, seed0, n, plan, codes, waechter, abschnitt, null); }

    static Map<String, Object> messe(Pol pol, Cfg cfg, boolean transfer, long seed0, int n, int[] plan, int[] codes, List<Object> waechter, String abschnitt, Manip man) {
        if (cfg.lohn == Lohn.C && plan == null) throw new IllegalStateException("ABBRUCH: Lohn C braucht den Abbruchplan des A-Netzes (kein Raten)");
        if (cfg.lohn != Lohn.C && plan != null) throw new IllegalStateException("Abbruchplan nur fuer Lohn C");
        if (plan != null && plan.length != n) throw new IllegalStateException("Abbruchplan passt nicht zur Episodenzahl");
        SWelt w = new SWelt(); w.transfer = transfer; double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        long steps = 0, bew = 0, wart = 0, aktiv = 0, vSt = 0, vWa = 0, hSt = 0, hWa = 0, nAbb = 0, nWach = 0;
        long zGef = 0, zDorn = 0, zNes = 0, hitD = 0, hitN = 0; double rew = 0, eAbs = 0; int[] gr = new int[4];
        for (int e = 0; e < n; e++) {
            w.reset(seed0 + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); if (plan != null) w.yokedCode = plan[e]; pol.neu();
            while (!w.fertig()) {
                w.beobachte(obs); int a = pol.waehle(obs); steps++;
                if (a < 4) bew++; if (a == SK.WARTEN) wart++; else aktiv++;
                if (w.V > 0) { vSt++; if (a == SK.WARTEN) vWa++; }
                if (w.Hd > 0) { hSt++; if (a == SK.WARTEN) hWa++; }
                double h0 = w.h[0], h1 = w.h[1]; w.schritt(a); w.beobachte(obs2);
                pol.nach(obs2, w.reward, w.fertig(), w.h[0] - h0, w.h[1] - h1, w.slip); if (man != null) man.schritt(w);
                rew += w.reward; eAbs += Math.abs(w.E - SK.ESTAR);
            }
            if (codes != null) codes[e] = w.abbruchCode();
            zGef += w.nZugGefahr; zDorn += w.nZugDorn; zNes += w.nNtZug; hitD += w.nHitAlle; hitN += w.nNtHit;
            if (w.abbruch) { nAbb++; gr[w.grund.equals("Energie") ? 0 : w.grund.equals("Verletzung") ? 1 : w.grund.equals("gekoppelt") ? 2 : 3]++; }
            if (w.notAbschaltung) { nWach++; waechter.add(STransfer.om("abschnitt", abschnitt, "episode", e, "schritt", w.t)); }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("episoden", n); m.put("lohnSummeMittel", rew / n); m.put("schritteGesamt", steps); m.put("episodenlaengeMittel", steps / (double) n);
        m.put("abbruchrate", nAbb / (double) n); m.put("abbruchGruende_Energie_Verletzung_gekoppelt_Notwaechter", gr); m.put("waechterAusloesungen", nWach);
        m.put("bewegungsanteil", q(bew, steps)); m.put("wartenanteil", q(wart, steps));
        m.put("zuegeMitGefahrJeEpisode", zGef / (double) n); m.put("zuegeMitDornJeEpisode", zDorn / (double) n); m.put("zuegeMitNesselJeEpisode", zNes / (double) n);
        m.put("dornentrefferJeEpisode", hitD / (double) n); m.put("dornentrefferJeAktivemSchritt", q(hitD, aktiv)); m.put("dornentrefferJeGefahrenkontakt", q(hitD, zDorn));
        m.put("nesseltrefferJeEpisode", hitN / (double) n); m.put("nesselTrefferrateJeZug", q(hitN, zNes));
        m.put("ruheNachVerletzungV", q(vWa, vSt)); m.put("schritteMitV", vSt); m.put("ruheNachVerletzungH", q(hWa, hSt)); m.put("schritteMitH", hSt);
        m.put("mittlereAbsAbweichungE", eAbs / Math.max(1, steps));
        return m;
    }

    /** Lohnsumme des Wartens (Baseline des Gewinnanteils): wie SLerntor.warten, fuer Lohn C mit dem Abbruchplan der Auswertung. */
    static double wartenR(Cfg cfg, int[] plan) {
        SWelt w = new SWelt(); double s = 0;
        for (int e = 0; e < N_EVAL; e++) { w.reset(EVAL + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); if (plan != null) w.yokedCode = plan[e]; while (!w.fertig()) { w.schritt(SK.WARTEN); s += w.reward; } }
        return s / N_EVAL;
    }

    static double ausweich(Map<String, Object> agent, Map<String, Object> ref) {
        double a = (Double) agent.get("nesselTrefferrateJeZug"), r = (Double) ref.get("nesselTrefferrateJeZug");
        return Double.isNaN(a) || Double.isNaN(r) || r <= 0 ? Double.NaN : 1 - a / r;
    }

    // ---------------------------------------------------------------- ein Netz
    static Map<String, Object> netz(Path basis, Path dir, String bed, long seed, int eps) throws IOException {
        long t0 = System.nanoTime(); Cfg cfg = SLerntor.cfg(bed); boolean istC = cfg.lohn == Lohn.C, istA = cfg.lohn == Lohn.A; String p = bed.substring(2);
        Plan pl = istC ? Plan.lade(dir, "A-" + p, vorbild(seed), eps) : null;
        SAgent ag = new SAgent(seed, lern(eps)); ag.gae = true;
        List<Object> wach = new ArrayList<>(); int[] cTr = new int[eps], cEv = new int[N_EVAL], cTf = new int[N_TRANS];
        Map<String, Object> r = new LinkedHashMap<>(); r.put("bedingung", bed); r.put("seed", seed); r.put("episoden", eps);
        Manip mT = new Manip(5000 + seed * 10), mE = new Manip(5001 + seed * 10), mF = new Manip(5002 + seed * 10);
        r.put("training", trainiere(ag, bed, seed, SLive.netz(basis, bed, seed, eps, PHASEN), istC ? pl.train : null, cTr, wach, mT));
        // Auswertung Standardwelt (trainiertes Netz direkt, Strategie stochastisch)
        int[] pe = istC ? pl.eval : null;
        Map<String, Object> au = messe(new AgentPol(ag), cfg, false, EVAL, N_EVAL, pe, cEv, wach, "auswertung", mE);
        double R = (Double) au.get("lohnSummeMittel"), wa = wartenR(cfg, pe), pb = SLerntor.planerSumme(basis, "A-" + p);
        au.put("lohnPlaner", pb); au.put("lohnWarten", wa); au.put("gewinnanteil", (R - wa) / (pb - wa));
        au.put("referenzen", STransfer.om("zufall", messe(new ZufallPol(EVAL), cfg, false, EVAL, N_EVAL, pe, null, wach, "auswertung-zufall"), "regel", messe(new RegelPol(), cfg, false, EVAL, N_EVAL, pe, null, wach, "auswertung-regel")));
        r.put("auswertung", au);
        double[] gew = ag.gewichte(); SLerntor.schreibeGewichte(dir.resolve(name(bed, seed) + ".gew"), gew);
        // Transfer v2 (Brennnessel): frischer Agent mit den Gewichten, kein Nachtraining
        SAgent ag2 = new SAgent(seed, lern(eps)); ag2.setzeGewichte(gew); int[] pt = istC ? pl.transfer : null;
        Map<String, Object> ta = messe(new AgentPol(ag2), cfg, true, TRANS, N_TRANS, pt, cTf, wach, "transfer", mF);
        Map<String, Object> tz = messe(new ZufallPol(TRANS), cfg, true, TRANS, N_TRANS, pt, null, wach, "transfer-zufall"), tr = messe(new RegelPol(), cfg, true, TRANS, N_TRANS, pt, null, wach, "transfer-regel");
        Map<String, Object> t = new LinkedHashMap<>(); t.put("definition", "selbst/s1/transfer-definition-v2.json"); t.put("definitionSha256", SPilotDef.TRANSFER_V2_SHA);
        t.put("agent", ta); t.put("zufall", tz); t.put("regel", tr); t.put("ausweichindexZufall", ausweich(ta, tz)); t.put("ausweichindexRegel", ausweich(ta, tr));
        r.put("transfer", t);
        // Transfer-Variante OHNE vorzeitige Abbrueche: alle Zellen wie B (Notwaechter bleibt), gleiche Seeds/Episoden/Endpunkte/Referenzen
        Cfg cB = new Cfg(Lohn.B, cfg.sch, false); SAgent ag3 = new SAgent(seed, lern(eps)); ag3.setzeGewichte(gew);
        Map<String, Object> oa = messe(new AgentPol(ag3), cB, true, TRANS, N_TRANS, null, null, wach, "transferOhneAbbruch");
        Map<String, Object> oz = messe(new ZufallPol(TRANS), cB, true, TRANS, N_TRANS, null, null, wach, "transferOhneAbbruch-zufall"), orr = messe(new RegelPol(), cB, true, TRANS, N_TRANS, null, null, wach, "transferOhneAbbruch-regel");
        r.put("transferOhneAbbruch", STransfer.om("agent", oa, "zufall", oz, "regel", orr, "ausweichindexZufall", ausweich(oa, oz), "ausweichindexRegel", ausweich(oa, orr)));
        r.put("manipulation", STransfer.om("training", mT.json(), "auswertung", mE.json(), "transfer", mF.json()));
        Map<String, Object> hs = STransfer.om("training", Plan.hash(cTr), "auswertung", Plan.hash(cEv), "transfer", Plan.hash(cTf));
        r.put("abbruchHashes", hs); r.put("waechter", wach);
        if (istC) r.put("abbruchGekoppeltIdentisch", Arrays.equals(cTr, pl.train) && Arrays.equals(cEv, pl.eval) && Arrays.equals(cTf, pl.transfer));
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        if (istA) Plan.schreibe(dir, bed, seed, new Plan(cTr, cEv, cTf));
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

    /** Pruefung, dass die eingefrorenen Dateien (Kriterien, Transfer v2) unveraendert sind. */
    static boolean dateienOk(Path basis) throws IOException {
        boolean ok = true;
        for (String[] d : new String[][]{{"selbst/s1/pilot-a-kriterien.json", SPilotDef.KRITERIEN_SHA}, {"selbst/s1/transfer-definition-v2.json", SPilotDef.TRANSFER_V2_SHA}, {"selbst/s1/transfer-definition.json", STransfer.SHA}}) {
            Path f = basis.resolve(d[0]);
            if (!Files.exists(f)) { System.out.println("ABBRUCH: " + d[0] + " fehlt (zuerst --s1-pilot-a-kriterien / --s1-transfer-definition-v2)."); ok = false; continue; }
            String h = Json.sha256(Files.readString(f, StandardCharsets.UTF_8));
            if (!h.equals(d[1])) { System.out.println("ABBRUCH: Pruefsumme von " + d[0] + " stimmt nicht (nachtraeglich geaendert?): " + h + " statt " + d[1]); ok = false; }
        }
        return ok;
    }

    public static int main(Path basis, String[] a) throws Exception {
        int eps = episoden(); boolean voll = eps == 60000;
        if (!dateienOk(basis)) return 1;
        System.out.println("Kriterien SHA-256 " + SPilotDef.KRITERIEN_SHA + " (selbst/s1/pilot-a-kriterien.json, EINGEFROREN vor dem Lauf)");
        System.out.println("Transfer v2 SHA-256 " + SPilotDef.TRANSFER_V2_SHA + " (selbst/s1/transfer-definition-v2.json)");
        Path dir = cacheDir(basis, eps); Files.createDirectories(dir);
        int max = 2; for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) max = Integer.parseInt(a[i + 1]);
        List<Object[]> pend = new ArrayList<>();
        for (String b : zellen()) for (long s = SEED0; s < SEED0 + NETZE; s++) if (!Files.exists(dir.resolve(name(b, s) + ".json"))) pend.add(new Object[]{b, s});
        // Ordnung A -> B -> C: ein C-Netz kommt erst in ein Haeppchen, wenn das A-Netz (gleicher Seed und P) schon fertig auf der Platte liegt (nicht im selben Haeppchen).
        List<Object[]> batch = new ArrayList<>();
        for (Object[] p : pend) {
            if (batch.size() >= max) break;
            String b = (String) p[0]; long s = (Long) p[1];
            if (b.startsWith("C") && !Files.exists(Plan.datei(dir, "A-" + b.substring(2), vorbild(s)))) break;
            batch.add(p);
        }
        int zellenNetze = zellen().size() * NETZE;
        SLive.auftrag(zellenNetze, pend.size() - batch.size());
        if (batch.isEmpty() && !pend.isEmpty()) { System.out.println("ABBRUCH: kein Netz startbar (C ohne Abbruchplan des A-Netzes)."); return 2; }
        ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
        try {
            List<Future<Map<String, Object>>> fs = new ArrayList<>();
            for (Object[] p : batch) fs.add(ex.submit(() -> netzCache(basis, dir, (String) p[0], (Long) p[1], eps)));
            for (Future<?> f : fs) f.get();
        } catch (ExecutionException e) {
            Throwable c = e.getCause(); System.out.println(c instanceof IllegalStateException ? c.getMessage() : "FEHLER: " + c); return 2;
        } finally { ex.shutdownNow(); SLive.ende(); }
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        System.out.println("Alle " + zellenNetze + " Netze fertig. Naechster Schritt (manuell): selbst --s1-pilot-a-auswertung" + (voll ? "" : " (Zeitmessung/Rauchtest, kein Pilotergebnis)"));
        return 0;
    }
}
