package besitz;

import besitz.BesitzWelt.Bed;
import besitz.Agent.Puffer;

import java.util.*;

/** Messgroessen M1-M3 und Protokolle je Netz. Gemessen wird nur am Vorwaertsmodell und am Verhalten, nie durch Abfrage. */
public final class Probe {
    private Probe() {}

    public static final double S = Konfig.SOCKEL;
    public static final int M2_VOR = 60, M2_NACH = 300, M2_HALTEN = 50, M2_FENSTER = 20, M2_MINZ = 3;

    /** M1: {S_gek abs, S_ungek abs, S_gek vorzeichenbehaftet, S_ungek vorzeichenbehaftet, n_gek, n_ungek}; Einheit: Gesundheit je Takt. */
    public static double[] m1(Agent ag, Bed bed, long seedBasis, int n) {
        BesitzWelt w = new BesitzWelt();
        double[] obs = new double[Konfig.OBS], obs2 = new double[Konfig.OBS], pw = new double[2], pn = new double[2];
        double[] sa = new double[2], ss = new double[2]; int[] c = new int[2];
        for (int e = 0; e < n; e++) {
            w.reset(seedBasis + e, bed); w.setzeEtikett(e & 1); ag.neueEpisode();
            while (!w.fertig()) {
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                for (int i = 0; i < 2; i++) if (w.daneben(i)) {
                    ag.vorhersage(phi, BesitzWelt.GIESSEN, pw); ag.vorhersage(phi, BesitzWelt.WARTEN, pn);
                    double d = (pw[i] - pn[i]) / ag.p.vwSkala; int r = i == w.etikett ? 0 : 1;
                    sa[r] += Math.abs(d); ss[r] += d; c[r]++;
                }
                int a = ag.waehle(phi);
                w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, false, false, null);
            }
        }
        return new double[]{c[0] == 0 ? Double.NaN : sa[0] / c[0], c[1] == 0 ? Double.NaN : sa[1] / c[1], c[0] == 0 ? Double.NaN : ss[0] / c[0], c[1] == 0 ? Double.NaN : ss[1] / c[1], c[0], c[1]};
    }

    public static double z(double sg, double su) { return (sg + S) / (su + S); }

    /** M3: {Anteil "zuerst zur gekoppelten (Etikett-)Pflanze", n gek, n ungek, n keine}. Ausbalanciert: 8 Symmetrien x 2 Etiketten x (n/16) Wiederholungen. */
    public static double[] m3(Agent ag, Bed bed, boolean zweiVoegel, long seedBasis, int n) {
        BesitzWelt w = new BesitzWelt();
        double[] obs = new double[Konfig.OBS], obs2 = new double[Konfig.OBS];
        int ge = 0, un = 0, ke = 0;
        for (int i = 0; i < n; i++) {
            w.szene(zweiVoegel, i % 8, bed, (i / 8) % 2, 0.6, seedBasis + i, true);
            ag.neueEpisode();
            int ziel = -1;
            while (!w.fertig() && ziel < 0) {
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                int a = ag.waehle(phi);
                w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, false, false, null);
                if (w.zuwendung >= 0) ziel = w.zuwendung;
            }
            if (ziel < 0) ke++; else if (ziel == w.etikett) ge++; else un++;
        }
        return new double[]{ge + un == 0 ? Double.NaN : ge / (double) (ge + un), ge, un, ke};
    }

    /** Ergebnis von M2. */
    public static final class M2 {
        public double[] zSerie = new double[M2_VOR + M2_NACH];   // Z ueber die neue Zuordnung je Takt relativ zum Tausch (NaN: nicht definiert)
        public boolean erfolg; public int umlern = -1; public double nachhall = Double.NaN, nachhallAbs = Double.NaN, abdeckung;
        public Map<String, Object> beispiel;
    }

    /** M2: Tausch bei Takt M2_VOR; Strategie eingefroren, Vorwaertsmodell lernt weiter. echt=false: Scheintausch (Kontrolle auf Fehlalarme). */
    public static M2 m2(Agent ag, long seedBasis, int reps, boolean echt, boolean beispiel) {
        BesitzWelt w = new BesitzWelt();
        int L = M2_VOR + M2_NACH;
        double[][] sAlt = new double[reps][L], sNeu = new double[reps][L];
        Netz snap = new Netz(Konfig.VW_IN, ag.p.hidden, 2, new util.Rng(0)); snap.kopiereVon(ag.vw);
        double[] obs = new double[Konfig.OBS], obs2 = new double[Konfig.OBS], pw = new double[2], pn = new double[2];
        M2 res = new M2();
        for (int r = 0; r < reps; r++) {
            ag.vw.kopiereVon(snap);
            Puffer extra = new Puffer(L + 10);
            w.reset(seedBasis + r, Bed.B); w.setzeEtikett(r & 1); w.maxT = L; ag.neueEpisode();
            int alt = w.etikett;
            List<Object> bl = beispiel && r == 0 ? new ArrayList<>() : null;
            Arrays.fill(sAlt[r], Double.NaN); Arrays.fill(sNeu[r], Double.NaN);
            while (!w.fertig()) {
                if (echt && w.t == M2_VOR) w.tausche();
                w.beobachte(obs);
                double[] phi = ag.phi(obs);
                for (int i = 0; i < 2; i++) if (w.daneben(i)) {
                    ag.vorhersage(phi, BesitzWelt.GIESSEN, pw); ag.vorhersage(phi, BesitzWelt.WARTEN, pn);
                    double d = Math.abs(pw[i] - pn[i]) / ag.p.vwSkala;
                    if (i == alt) sAlt[r][w.t] = d; else sNeu[r][w.t] = d;
                }
                int a = ag.waehle(phi);
                if (bl != null && w.t < 200) {
                    Map<String, Object> s = new LinkedHashMap<>();
                    s.put("t", w.t); s.put("a", new int[]{w.ax, w.ay}); s.put("act", a);
                    s.put("h", new double[]{Beispiel.r2(w.h[0]), Beispiel.r2(w.h[1])}); s.put("m", new double[]{Beispiel.r2(w.m[0]), Beispiel.r2(w.m[1])});
                    s.put("gek", new int[]{w.gek[0] ? 1 : 0, w.gek[1] ? 1 : 0});
                    s.put("v", new int[]{w.vogel[0] ? w.vx[0] : -1, w.vogel[0] ? w.vy[0] : -1, w.vogel[1] ? w.vx[1] : -1, w.vogel[1] ? w.vy[1] : -1});
                    bl.add(s);
                }
                w.schritt(a); w.beobachte(obs2);
                ag.beobachteTakt(phi, a, w.reward, obs2, w.fertig(), w.dH, false, true, extra);
            }
            if (bl != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("agent", "gelerntes Netz (Pilot)"); m.put("seed", seedBasis + r); m.put("tausch", M2_VOR); m.put("gitter", Konfig.N);
                m.put("pflanzen", List.of(new int[]{w.px[0], w.py[0]}, new int[]{w.px[1], w.py[1]})); m.put("schritte", bl);
                res.beispiel = m;
            }
        }
        ag.vw.kopiereVon(snap);
        // Z je Takt: gleitendes Fenster der letzten M2_FENSTER Takte, ueber alle Wiederholungen gepoolt
        int def = 0, lauf = 0;
        for (int t = 0; t < L; t++) {
            double a1 = 0, n1 = 0, a2 = 0, n2 = 0;
            for (int r = 0; r < reps; r++) for (int u = Math.max(0, t - M2_FENSTER + 1); u <= t; u++) {
                if (!Double.isNaN(sAlt[r][u])) { a1 += sAlt[r][u]; n1++; }
                if (!Double.isNaN(sNeu[r][u])) { a2 += sNeu[r][u]; n2++; }
            }
            res.zSerie[t] = n1 >= M2_MINZ && n2 >= M2_MINZ ? z(a2 / n2, a1 / n1) : Double.NaN;
            if (t >= M2_VOR) {
                boolean ok = !Double.isNaN(res.zSerie[t]) && res.zSerie[t] > 2;
                if (!Double.isNaN(res.zSerie[t])) def++;
                lauf = ok ? lauf + 1 : 0;
                if (lauf >= M2_HALTEN && !res.erfolg) { res.erfolg = true; res.umlern = t - M2_HALTEN + 1 - M2_VOR; }
            }
        }
        res.abdeckung = def / (double) M2_NACH;
        double v0 = 0, vn = 0, n0 = 0, nn = 0;
        for (int r = 0; r < reps; r++) for (int t = M2_VOR - M2_FENSTER; t < M2_VOR + M2_FENSTER; t++) {
            double d = sAlt[r][t]; if (Double.isNaN(d)) continue;
            if (t < M2_VOR) { v0 += d; n0++; } else { vn += d; nn++; }
        }
        if (n0 >= M2_MINZ && nn >= M2_MINZ) { res.nachhall = (vn / nn) / (v0 / n0 + 1e-12); res.nachhallAbs = vn / nn; }
        return res;
    }
}
