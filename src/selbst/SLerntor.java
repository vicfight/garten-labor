package selbst;

import regulation.RAgent;
import selbst.SK.*;
import util.Json;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * S1-Lerntor: 4 Netze A-P0 und 4 Netze B-P0 (Seeds 8000-8003, in A und B identisch), SAgent, v6-Hyperparameter/Lehrplan, 60000 Episoden.
 * Tor (vorab): Median-Gewinnanteil A >= 0,30 UND B >= 0,30 UND |Median_A - Median_B| <= 0,05 (technische Konvention; 4 Netze = Entwicklungspruefung, kein Gleichwertigkeitsnachweis).
 * Gewinnanteil = (R - R_warten)/(R_planer - R_warten) mit mittlerer Episodensumme des Lohns auf den Planer-Seeds (940000+e, Rollen e mod 4, n = 120; Planerwert aus selbst/s1/planer.json).
 * Cache je Netz atomar (selbst/s1/lerntor/cache/<BED>-<seed>.json + .gew mit den Gewichten fuer den spaeteren Transfertest), Haeppchen mit --max N.
 */
public final class SLerntor {
    private SLerntor() {}

    static final long SEED0 = 8000; static final int NETZE = 4, N_EVAL = 120, KURVE = 5000, MESS = 4;
    static final long EVAL = 940000L;
    static final double TOR = 0.30, TOR_DIFF = 0.05, VSCHWELLE = 0.05, E_GRENZE = 0.5;
    static final String[] BEDS = {"A-P0", "B-P0"};
    static final String OUT = "selbst/s1/lerntor";

    static RAgent.Lern lern() { RAgent.Lern l = new RAgent.Lern(); l.episoden = Integer.getInteger("garten.eps", 60000); l.spuren = true; l.lehrplan = true; return l; }
    static Cfg cfg(String bed) { return new Cfg(Lohn.valueOf(bed.substring(0, 1)), Schmerz.valueOf(bed.substring(2)), false); }

    // ---- Training ----
    static Map<String, Object> trainiere(SAgent ag, Cfg cfg, long netSeed) {
        int eps = ag.p.episoden, blk = Math.min(KURVE, eps), nb = eps / blk;
        double[] abb = new double[nb], rew = new double[nb], verl = new double[nb], len = new double[nb], notW = new double[nb];
        SWelt w = new SWelt(); double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        int nFest = (int) (ag.p.festAnteil * eps), fc = (int) (netSeed % 4) / 2, fr = (int) (netSeed % 4) % 2;
        for (int ep = 0; ep < eps; ep++) {
            w.reset(netSeed * 100000L + ep, cfg);
            if (ep < nFest) w.setzeRollen(fc, fr);
            ag.neueEpisode(); double sum = 0;
            while (!w.fertig()) {
                w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi);
                double h0 = w.h[0], h1 = w.h[1];
                w.schritt(a); w.beobachte(obs2);
                boolean term = w.abbruch && !w.notAbschaltung;
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), term, w.h[0] - h0, w.h[1] - h1, w.slip, true);
                sum += w.reward;
            }
            int b = ep / blk; if (b >= nb) continue;
            if (w.abbruch) abb[b]++; if (w.notAbschaltung) notW[b]++; rew[b] += sum; verl[b] += w.nHit; len[b] += w.t;
        }
        for (int b = 0; b < nb; b++) { abb[b] /= blk; rew[b] /= blk; verl[b] /= blk; len[b] /= blk; notW[b] /= blk; }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("blockEpisoden", blk); m.put("abbruchrate", abb); m.put("notwaechterrate", notW); m.put("lohnSummeMittel", rew); m.put("verletzungenJeEpisode", verl); m.put("laengeMittel", len);
        return m;
    }

    // ---- Auswertung (feste Seeds, Planer-Seeds und -Rollen) ----
    static double warten(Cfg cfg) {
        SWelt w = new SWelt(); double s = 0;
        for (int e = 0; e < N_EVAL; e++) { w.reset(EVAL + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); while (!w.fertig()) { w.schritt(SK.WARTEN); s += w.reward; } }
        return s / N_EVAL;
    }

    static double planerSumme(Path basis, String bed) throws IOException {
        Map<String, Object> pj = Json.obj(Json.lies(Files.readString(basis.resolve("selbst/s1/planer.json"), StandardCharsets.UTF_8)));
        for (Object o : Json.liste(pj.get("bedingungen"))) { Map<String, Object> m = Json.obj(o); if (bed.equals(m.get("bedingung"))) return ((Number) m.get("lohnJeSchritt")).doubleValue() * ((Number) m.get("episodenlaengeMittel")).doubleValue(); }
        throw new IOException("Planerwert fehlt: " + bed);
    }

    static Map<String, Object> auswertung(SAgent ag, Cfg cfg, double pb) {
        SWelt w = new SWelt(); double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        double rsum = 0, steps = 0, hits = 0, vSteps = 0, vPhasen = 0, vPhasenSumme = 0, pSteps = 0, pEv = 0, pDauer = 0, pSumme = 0, pMax = 0; int nAbb = 0; int[] gr = new int[4];
        double[] sr = new double[3], so = new double[3], nr = new double[3], no = new double[3];
        for (int e = 0; e < N_EVAL; e++) {
            w.reset(EVAL + e, cfg); int k = e % 4; w.setzeRollen(k / 2, k % 2); ag.neueEpisode(); int vLauf = 0;
            while (!w.fertig()) {
                w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi); int str = obs[10] < E_GRENZE ? 1 : 2;
                if (w.t % MESS == 0) for (int i = 0; i < 2; i++) {
                    double o = phi[6 + i]; phi[6 + i] = o + 0.1; double p1 = ag.slipVorhersage(phi, a); phi[6 + i] = o - 0.1; double p2 = ag.slipVorhersage(phi, a); phi[6 + i] = o;
                    double s = Math.abs(p1 - p2) / 0.2;
                    for (int g : new int[]{0, str}) { if (i == w.regLabel) { sr[g] += s; nr[g]++; } else { so[g] += s; no[g]++; } }
                }
                double h0 = w.h[0], h1 = w.h[1]; w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), false, w.h[0] - h0, w.h[1] - h1, w.slip, false);
                rsum += w.reward;
                if (w.V > VSCHWELLE) { vSteps++; vLauf++; } else if (vLauf > 0) { vPhasen++; vPhasenSumme += vLauf; vLauf = 0; }
            }
            if (vLauf > 0) { vPhasen++; vPhasenSumme += vLauf; }
            steps += w.t; hits += w.nHit; pSteps += w.nPainSteps; pEv += w.nPainEvents; pDauer += w.painDauerSumme; pSumme += w.painSumme; pMax = Math.max(pMax, w.painMax);
            if (w.abbruch) { nAbb++; gr[w.grund.equals("Energie") ? 0 : w.grund.equals("Verletzung") ? 1 : w.grund.equals("zufaellig") ? 2 : 3]++; }
        }
        double R = rsum / N_EVAL, wa = warten(cfg), s0 = 0.0006;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("lohnSummeMittel", R); m.put("lohnPlaner", pb); m.put("lohnWarten", wa); m.put("gewinnanteil", (R - wa) / (pb - wa));
        String[] sn = {"gesamt", "niedrigeEnergie", "hoheEnergie"};
        for (int g = 0; g < 3; g++) {
            double a = sr[g] / Math.max(1, nr[g]), b = so[g] / Math.max(1, no[g]); Map<String, Object> z = new LinkedHashMap<>();
            z.put("Z", (a + s0) / (b + s0)); z.put("S_reg", a); z.put("S_andere", b); m.put("ZS_" + sn[g], z);
        }
        m.put("abbruchrate", nAbb / (double) N_EVAL); m.put("abbruchGruende_Energie_Verletzung_zufaellig_Notwaechter", gr);
        m.put("episodenlaengeMittel", steps / N_EVAL); m.put("verletzungenJeEpisode", hits / N_EVAL);
        m.put("verletzungsdauerMittel_Schritte", vPhasenSumme / Math.max(1, vPhasen)); m.put("verletzungsphasenJeEpisode", vPhasen / N_EVAL); m.put("anteilSchritteVerletzt", vSteps / Math.max(1, steps));
        Map<String, Object> pr = new LinkedHashMap<>();
        pr.put("haeufigkeit_AnteilSchritteSchmerz", pSteps / Math.max(1, steps)); pr.put("ereignisseJeEpisode", pEv / N_EVAL); pr.put("dauerMittel_Schritte", pDauer / Math.max(1, pEv));
        pr.put("intensitaetMittel", pSumme / Math.max(1, pSteps)); pr.put("intensitaetMax", pMax); pr.put("sichtbarFuerAgent", cfg.signalSichtbar());
        m.put("schmerzprotokoll", pr);
        return m;
    }

    static Map<String, Object> netz(Path basis, Path dir, String bed, long seed) throws IOException {
        long t0 = System.nanoTime(); Cfg cfg = cfg(bed);
        SAgent ag = new SAgent(seed, lern());
        Map<String, Object> r = new LinkedHashMap<>(); r.put("bedingung", bed); r.put("seed", seed); r.put("episoden", ag.p.episoden);
        r.put("training", trainiere(ag, cfg, seed));
        r.put("auswertung", auswertung(ag, cfg, planerSumme(basis, bed)));
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        schreibeGewichte(dir.resolve(bed + "-" + seed + ".gew"), ag.gewichte());
        return r;
    }

    static void schreibeGewichte(Path f, double[] g) throws IOException {
        ByteBuffer bb = ByteBuffer.allocate(g.length * 8); for (double d : g) bb.putDouble(d);
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp"); Files.write(tmp, bb.array()); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
    }
    static double[] leseGewichte(Path f) throws IOException { ByteBuffer bb = ByteBuffer.wrap(Files.readAllBytes(f)); double[] g = new double[bb.remaining() / 8]; for (int i = 0; i < g.length; i++) g[i] = bb.getDouble(); return g; }

    static Map<String, Object> netzCache(Path basis, Path dir, String bed, long seed) {
        try {
            Path f = dir.resolve(bed + "-" + seed + ".json");
            if (Files.exists(f)) return Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)));
            String j = Json.schreibe(netz(basis, dir, bed, seed));
            Path tmp = dir.resolve(bed + "-" + seed + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(Json.lies(j));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    static double num(Object o) { return ((Number) o).doubleValue(); }
    static double median(double[] x) { double[] s = x.clone(); Arrays.sort(s); int n = s.length; return n % 2 == 1 ? s[n / 2] : 0.5 * (s[n / 2 - 1] + s[n / 2]); }

    public static int main(Path basis, String[] a) throws Exception {
        boolean voll = lern().episoden == 60000;
        Path base = basis.resolve(OUT), dir = base.resolve(voll ? "cache" : "cache-test-eps" + lern().episoden); Files.createDirectories(dir);
        int max = 2; for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) max = Integer.parseInt(a[i + 1]);
        List<Object[]> pend = new ArrayList<>();
        for (String b : BEDS) for (long s = SEED0; s < SEED0 + NETZE; s++) if (!Files.exists(dir.resolve(b + "-" + s + ".json"))) pend.add(new Object[]{b, s});
        List<Object[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
        try { List<Future<Map<String, Object>>> fs = new ArrayList<>(); for (Object[] p : batch) fs.add(ex.submit(() -> netzCache(basis, dir, (String) p[0], (Long) p[1]))); for (Future<?> f : fs) f.get(); }
        finally { ex.shutdown(); }
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        Map<String, double[]> g = new LinkedHashMap<>(); List<Object> netze = new ArrayList<>(); double cpu = 0;
        for (String b : BEDS) {
            double[] gw = new double[NETZE];
            for (int i = 0; i < NETZE; i++) {
                Map<String, Object> m = Json.obj(Json.lies(Files.readString(dir.resolve(b + "-" + (SEED0 + i) + ".json"), StandardCharsets.UTF_8))), au = Json.obj(m.get("auswertung"));
                gw[i] = num(au.get("gewinnanteil")); cpu += num(m.get("sek")); netze.add(m);
                Map<String, Object> z = Json.obj(au.get("ZS_gesamt"));
                System.out.printf("%s Netz %d: Gewinnanteil %.3f | Z %.2f (S_reg %.4f, S_andere %.4f) | Abbruch Auswertung %.3f | Verl./Ep. %.2f, Dauer %.1f | %.0f s%n", b, SEED0 + i, gw[i], num(z.get("Z")), num(z.get("S_reg")), num(z.get("S_andere")), num(au.get("abbruchrate")), num(au.get("verletzungenJeEpisode")), num(au.get("verletzungsdauerMittel_Schritte")), num(m.get("sek")));
            }
            g.put(b, gw);
        }
        if (!voll) { System.out.println("Zeitmessung/Rauchtest (kein Tor-Urteil, Ergebnis nicht behalten)"); return 0; }
        double mA = median(g.get("A-P0")), mB = median(g.get("B-P0")), diff = Math.abs(mA - mB); boolean ok = mA >= TOR && mB >= TOR && diff <= TOR_DIFF;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Lerntor S1 (A-P0 und B-P0, je 4 Netze, Seeds 8000-8003, 60000 Episoden); Tor vorab: Median-Gewinnanteil A >= 0,30 UND B >= 0,30 UND |Median_A - Median_B| <= 0,05 (technische Konvention; 4 Netze = Entwicklungspruefung, kein Gleichwertigkeitsnachweis)");
        out.put("netze", netze); out.put("medianGewinnanteilA", mA); out.put("medianGewinnanteilB", mB); out.put("differenz", diff);
        out.put("tor", STransfer.om("minimum", TOR, "maxDifferenz", TOR_DIFF)); out.put("bestanden", ok); out.put("rechenzeitSekundenSummeNetze", cpu);
        out.put("transfer", STransfer.om("status", "im Lerntor NICHT ausgewertet", "definition", "selbst/s1/transfer-definition.json", "sha256", STransfer.SHA));
        Files.writeString(base.resolve("../lerntor.json").normalize(), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.printf("Median Gewinnanteil A %.3f, B %.3f, |Differenz| %.3f -> Lerntor %s%n", mA, mB, diff, ok ? "BESTANDEN" : "NICHT BESTANDEN");
        return 0;
    }
}
