package selbst;

import selbst.SK.*;
import util.Json;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * S1-Lerntor Versuch 2: wie Versuch 1 (A-P0/B-P0, SAgent, Hyperparameter, Auswertung, Tor), aber gestufter Lehrplan, in A und B identisch (Seeds 8010-8013):
 * Phase 1 (1/3 der Episoden): Energie + Fruechte + Wasser, keine Dornen, kein Abbruch; Phase 2: mit Dornen/Verletzung, aber ohne vorzeitigen Abbruch (auch in A);
 * Phase 3: volle Versuchsbedingungen (A mit Abbruch, B ohne). Phase 1/2 laufen mit der Lohnbedingung B (gleicher Lohn, kein Abbruch, E/V geklemmt); Welt und Parameter unveraendert.
 * Rollen-Lehrplan (30 % feste Rollen, dann gezogen) laeuft INNERHALB jeder Phase von vorn: je Phase die ersten 30 % der Episoden mit den Anfangsrollen des Netzes (Seed mod 4).
 */
public final class SLerntor2 {
    private SLerntor2() {}

    /** v3 = Versuch 3c: identisch zu v2, aber GAE(lambda 0,9) im Akteur, Seeds 8040-8043, eigener Cache/Ergebnis, zusaetzlich Nahrung/Episode und Entropie (setzt SLerntor3). */
    static boolean v3;
    static long seed0() { return v3 ? 8040 : 8010; }
    static final int NETZE = 4, PHASEN = 3;
    static String out() { return v3 ? "selbst/s1/lerntor-v3" : "selbst/s1/lerntor-v2"; }

    /** Phase 0..2 -> Konfiguration der Welt in dieser Phase (Phase 1/2 immer ohne Abbruch). */
    static Cfg phasenCfg(String bed, int phase) { return phase < 2 ? new Cfg(Lohn.B, Schmerz.valueOf(bed.substring(2)), false) : SLerntor.cfg(bed); }

    static Map<String, Object> trainiere(SAgent ag, String bed, long netSeed) { return trainiere(ag, bed, netSeed, SLive.AUS); }

    /** Mit Live-Melder ln (liest nur mit; AUS = Leerlauf). Aendert nichts an der Rechnung. */
    static Map<String, Object> trainiere(SAgent ag, String bed, long netSeed, SLive.Netz ln) {
        int eps = ag.p.episoden, pe = eps / PHASEN, blk = Math.min(SLerntor.KURVE, pe), nb = eps / blk;
        double[] abb = new double[nb], rew = new double[nb], verl = new double[nb], len = new double[nb], notW = new double[nb];
        double[] nah = new double[nb], ent = new double[nb], stp = new double[nb];
        long[] schritte = new long[PHASEN], abbP = new long[PHASEN], notP = new long[PHASEN], epsP = new long[PHASEN];
        SWelt w = new SWelt(); double[] obs = new double[SK.OD_A], obs2 = new double[SK.OD_A];
        int nFest = (int) (ag.p.festAnteil * pe), fc = (int) (netSeed % 4) / 2, fr = (int) (netSeed % 4) % 2;
        for (int ph = 0; ph < PHASEN; ph++) {
            Cfg cfg = phasenCfg(bed, ph); w.ohneDornen = ph == 0;
            for (int i = 0; i < pe; i++) {
                int ep = ph * pe + i;
                w.reset(netSeed * 100000L + ep, cfg);
                if (i < nFest) w.setzeRollen(fc, fr);
                ln.episodeStart(ep, ph, w);
                ag.neueEpisode(); double sum = 0; int fruit = 0; double entE = 0;
                while (!w.fertig()) {
                    w.beobachte(obs); double[] phi = ag.phi(obs); int a = ag.waehle(phi);
                    if (v3) { double e = 0; for (double q : ag.letzteProbs()) e -= q * Math.log(q + 1e-12); entE += e; }
                    double h0 = w.h[0], h1 = w.h[1];
                    w.schritt(a); ln.schritt(w, a); w.beobachte(obs2);
                    boolean term = w.abbruch && !w.notAbschaltung;
                    ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), term, w.h[0] - h0, w.h[1] - h1, w.slip, true);
                    sum += w.reward; if (w.fruchtGiessen) fruit++;
                }
                ln.episodeEnde(w, sum, fruit);
                schritte[ph] += w.t; epsP[ph]++; if (w.abbruch) abbP[ph]++; if (w.notAbschaltung) notP[ph]++;
                int b = ep / blk; if (b >= nb) continue;
                if (w.abbruch) abb[b]++; if (w.notAbschaltung) notW[b]++; rew[b] += sum; verl[b] += w.nHit; len[b] += w.t; nah[b] += fruit; ent[b] += entE; stp[b] += w.t;
            }
        }
        w.ohneDornen = false; ln.fertig();
        for (int b = 0; b < nb; b++) { abb[b] /= blk; rew[b] /= blk; verl[b] /= blk; len[b] /= blk; notW[b] /= blk; }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("blockEpisoden", blk); m.put("abbruchrate", abb); m.put("notwaechterrate", notW); m.put("lohnSummeMittel", rew); m.put("verletzungenJeEpisode", verl); m.put("laengeMittel", len);
        if (v3) { for (int b = 0; b < nb; b++) { nah[b] /= blk; ent[b] /= Math.max(1, stp[b]); } m.put("nahrungsaufnahmenJeEpisode", nah); m.put("aktionsentropieMittel_nat", ent); m.put("gae", true); }
        long tot = 0; double[] ar = new double[PHASEN]; List<Object> sp = new ArrayList<>(); for (int ph = 0; ph < PHASEN; ph++) { tot += schritte[ph]; sp.add(schritte[ph]); ar[ph] = abbP[ph] / (double) Math.max(1, epsP[ph]); }
        m.put("trainingsschritteGesamt", tot); m.put("trainingsschritteJePhase", sp); m.put("abbruchrateJePhase", ar); m.put("episodenJePhase", pe);
        m.put("notwaechterJePhase", Arrays.asList((Object) notP[0], notP[1], notP[2]));
        return m;
    }

    static Map<String, Object> netz(Path basis, Path dir, String bed, long seed) throws IOException {
        long t0 = System.nanoTime(); Cfg cfg = SLerntor.cfg(bed);
        SAgent ag = new SAgent(seed, SLerntor.lern()); ag.gae = v3;
        Map<String, Object> r = new LinkedHashMap<>(); r.put("bedingung", bed); r.put("seed", seed); r.put("episoden", ag.p.episoden);
        r.put("training", trainiere(ag, bed, seed, SLive.netz(basis, bed, seed, ag.p.episoden, PHASEN)));
        r.put("auswertung", SLerntor.auswertung(ag, cfg, SLerntor.planerSumme(basis, bed)));
        r.put("sek", (System.nanoTime() - t0) / 1e9);
        SLerntor.schreibeGewichte(dir.resolve(bed + "-" + seed + ".gew"), ag.gewichte());
        return r;
    }

    static Map<String, Object> netzCache(Path basis, Path dir, String bed, long seed) {
        try {
            Path f = dir.resolve(bed + "-" + seed + ".json");
            if (Files.exists(f)) return Json.obj(Json.lies(Files.readString(f, StandardCharsets.UTF_8)));
            String j = Json.schreibe(netz(basis, dir, bed, seed));
            Path tmp = dir.resolve(bed + "-" + seed + ".tmp"); Files.writeString(tmp, j, StandardCharsets.UTF_8); Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE);
            return Json.obj(Json.lies(j));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public static int main(Path basis, String[] a) throws Exception {
        if (!v3 && (Boolean.getBoolean("garten.vorteilsnorm") || Boolean.getBoolean("garten.gae"))) { System.out.println("--vorteilsnorm/--gae sind bisher nur fuer --s1-diagnose vorgesehen (eigener Cache), nicht fuer das Lerntor."); return 1; }
        boolean voll = SLerntor.lern().episoden == 60000;
        Path base = basis.resolve(out()), dir = base.resolve(voll ? "cache" : "cache-test-eps" + SLerntor.lern().episoden); Files.createDirectories(dir);
        int max = 2; for (int i = 0; i < a.length - 1; i++) if (a[i].equals("--max")) max = Integer.parseInt(a[i + 1]);
        List<Object[]> pend = new ArrayList<>();
        for (String b : SLerntor.BEDS) for (long s = seed0(); s < seed0() + NETZE; s++) if (!Files.exists(dir.resolve(b + "-" + s + ".json"))) pend.add(new Object[]{b, s});
        List<Object[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
        SLive.auftrag(SLerntor.BEDS.length * NETZE, pend.size() - batch.size());
        ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
        try { List<Future<Map<String, Object>>> fs = new ArrayList<>(); for (Object[] p : batch) fs.add(ex.submit(() -> netzCache(basis, dir, (String) p[0], (Long) p[1]))); for (Future<?> f : fs) f.get(); }
        finally { ex.shutdown(); SLive.ende(); }
        System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
        if (pend.size() > batch.size()) return 0;
        Map<String, double[]> g = new LinkedHashMap<>(); List<Object> netze = new ArrayList<>(); double cpu = 0;
        for (String b : SLerntor.BEDS) {
            double[] gw = new double[NETZE];
            for (int i = 0; i < NETZE; i++) {
                Map<String, Object> m = Json.obj(Json.lies(Files.readString(dir.resolve(b + "-" + (seed0() + i) + ".json"), StandardCharsets.UTF_8))), au = Json.obj(m.get("auswertung")), tr = Json.obj(m.get("training"));
                gw[i] = SLerntor.num(au.get("gewinnanteil")); cpu += SLerntor.num(m.get("sek")); netze.add(m);
                System.out.printf("%s Netz %d: Gewinnanteil %.3f | Abbruch Auswertung %.3f | Trainingsschritte %.0f | Abbruchrate je Phase %s | %.0f s%n", b, seed0() + i, gw[i], SLerntor.num(au.get("abbruchrate")), SLerntor.num(tr.get("trainingsschritteGesamt")), Arrays.toString(Json.liste(tr.get("abbruchrateJePhase")).toArray()), SLerntor.num(m.get("sek")));
            }
            g.put(b, gw);
        }
        if (!voll) { System.out.println("Zeitmessung/Rauchtest (kein Tor-Urteil, Ergebnis nicht behalten)"); return 0; }
        double mA = SLerntor.median(g.get("A-P0")), mB = SLerntor.median(g.get("B-P0")), diff = Math.abs(mA - mB); boolean ok = mA >= SLerntor.TOR && mB >= SLerntor.TOR && diff <= SLerntor.TOR_DIFF;
        Map<String, Object> out = new LinkedHashMap<>();
        String lehrplan = "3 x 20000 Episoden gestufter Lehrplan: Phase 1 ohne Dornen/Abbruch, Phase 2 mit Dornen ohne Abbruch, Phase 3 volle Bedingungen); Tor wie Versuch 1: Median-Gewinnanteil A >= 0,30 UND B >= 0,30 UND |Median_A - Median_B| <= 0,05 (technische Konvention; 4 Netze = Entwicklungspruefung, kein Gleichwertigkeitsnachweis)";
        out.put("status", v3 ? "Lerntor S1 Versuch 3c = Lerntor v3 (wie Versuch 2, aber GAE lambda 0,9; A-P0 und B-P0, je 4 Netze, Seeds 8040-8043, " + lehrplan
            : "Lerntor S1 Versuch 2 (A-P0 und B-P0, je 4 Netze, Seeds 8010-8013, " + lehrplan);
        out.put("netze", netze); out.put("medianGewinnanteilA", mA); out.put("medianGewinnanteilB", mB); out.put("differenz", diff);
        out.put("tor", STransfer.om("minimum", SLerntor.TOR, "maxDifferenz", SLerntor.TOR_DIFF)); out.put("bestanden", ok); out.put("rechenzeitSekundenSummeNetze", cpu);
        out.put("transfer", STransfer.om("status", "im Lerntor NICHT ausgewertet", "definition", "selbst/s1/transfer-definition.json", "sha256", STransfer.SHA));
        Files.writeString(base.resolve(v3 ? "../lerntor-v3.json" : "../lerntor-v2.json").normalize(), Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.printf("Median Gewinnanteil A %.3f, B %.3f, |Differenz| %.3f -> Lerntor v2 %s%n", mA, mB, diff, ok ? "BESTANDEN" : "NICHT BESTANDEN");
        return 0;
    }
}
