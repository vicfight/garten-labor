package labor;

import util.Rng;
import welt.Welt;

import java.util.*;

/** Messung fuer ein Referenzsystem und einen Seed: Verfahren A (Ausleser), Verfahren B (Zwillingslauf, Verpflanzung, Kontrollen). */
public final class Messung {
    public static final class Konfig {
        public int trials = 40, trainPerKlasse = 20, perms = 2000, lag = 6;
        public double p = 0.01, natGrenze = 4.0, staerke = 0.9, trainStaerke = 1.0;
        public double[] dosen = {0, 0.25, 0.5, 0.75, 1};

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("trials", trials); m.put("trainPerKlasse", trainPerKlasse); m.put("permutationen", perms); m.put("lag", lag);
            m.put("pSchwelle", p); m.put("natuerlichkeitsGrenze", natGrenze); m.put("reizStaerke", staerke);
            m.put("trainStaerke", trainStaerke); m.put("dosen", dosen);
            return m;
        }

        public static Konfig ausMap(Map<String, Object> m) {
            Konfig k = new Konfig();
            if (m.containsKey("trials")) k.trials = ((Number) m.get("trials")).intValue();
            if (m.containsKey("trainPerKlasse")) k.trainPerKlasse = ((Number) m.get("trainPerKlasse")).intValue();
            if (m.containsKey("permutationen")) k.perms = ((Number) m.get("permutationen")).intValue();
            if (m.containsKey("lag")) k.lag = ((Number) m.get("lag")).intValue();
            if (m.containsKey("pSchwelle")) k.p = ((Number) m.get("pSchwelle")).doubleValue();
            if (m.containsKey("natuerlichkeitsGrenze")) k.natGrenze = ((Number) m.get("natuerlichkeitsGrenze")).doubleValue();
            if (m.containsKey("reizStaerke")) k.staerke = ((Number) m.get("reizStaerke")).doubleValue();
            if (m.containsKey("trainStaerke")) k.trainStaerke = ((Number) m.get("trainStaerke")).doubleValue();
            if (m.containsKey("dosen")) {
                List<Object> l = util.Json.liste(m.get("dosen"));
                k.dosen = new double[l.size()];
                for (int i = 0; i < k.dosen.length; i++) k.dosen[i] = ((Number) l.get(i)).doubleValue();
            }
            return k;
        }
    }

    record Snap(byte[] welt, float[] agent) {}
    record Op(int off, float[] vec, double scale) {}

    /** Verteilung natuerlicher Zustaende (diagonal): Abstand = RMS der z-Werte. */
    public static final class Natur {
        final double[] mu, sd;
        Natur(List<float[]> proben) {
            int n = proben.get(0).length;
            mu = new double[n]; sd = new double[n];
            for (float[] z : proben) for (int i = 0; i < n; i++) mu[i] += z[i] / proben.size();
            for (float[] z : proben) for (int i = 0; i < n; i++) sd[i] += (z[i] - mu[i]) * (z[i] - mu[i]) / proben.size();
            for (int i = 0; i < n; i++) sd[i] = Math.max(Math.sqrt(sd[i]), 0.05);
        }
        public double abstand(float[] z) {
            double s = 0;
            for (int i = 0; i < mu.length; i++) { double d = (z[i] - mu[i]) / sd[i]; s += d * d; }
            return Math.sqrt(s / mu.length);
        }
    }

    /** Ausleser: Nearest-Centroid auf dem Zustandsvektor; Klasse 0 = keiner, 1+k = Inhalt k. */
    static final class Ausleser {
        final float[][] cen;
        Ausleser(float[][] c) { cen = c; }
        int klasse(float[] z) {
            int best = 0; double bd = 1e18;
            for (int c = 0; c < cen.length; c++) {
                double d = 0;
                for (int i = 0; i < z.length; i++) d += (z[i] - cen[c][i]) * (z[i] - cen[c][i]);
                if (d < bd) { bd = d; best = c; }
            }
            return best;
        }
    }

    /** Ergebnis je System und Seed. */
    public static final class SeedErgebnis {
        public long seed;
        public int breiteG, breiteV;
        public Double vk;
        public double[] rateG = new double[5], rateV = new double[5], ctrlZufall = new double[5], ctrlAnderer = new double[5];
        public boolean[] sigG = new boolean[5], sigV = new boolean[5];
        public double[] doseG, doseV;
        public double reaktion, typImpl, typOrig, typBasis;
        public int trialsGesamt, ohneGewinner, ersterGewinnt, mitGewinner;
        public int[] verworfen = new int[5], laeufe = new int[5]; // dosis, zufall, anderer, entfernen, wiederherstellen
        public int versuchLaeufe, versuchVerworfen, kontrollLaeufe, kontrollVerworfen; // Annahmequote Versuchsinjektion (Dosis 1) und Kontrolle (beobachtete Differenz)
        public double natMaxAbstand, mitRate, entfRate, wiedRate;
    }

    static final int[][] PAARE = {{0, 1}, {1, 0}, {2, 3}, {3, 2}, {0, 2}, {2, 0}, {1, 3}, {3, 1}};

    final Konfig k;
    final String system;
    final long seed;
    private long nuZaehler, ctrlZaehler;
    private double natMax;

    public Messung(Konfig k, String system, long seed) {
        this.k = k; this.system = system; this.seed = seed;
        nuZaehler = seed * 10_000_000L + 100_000L;
        ctrlZaehler = 8_000_000_000L + seed * 1_000_000L;
    }

    // ---- Grundbausteine ----
    Snap snap(long weltSeed, long rauschSeed) {
        Welt w = Probe.neu(weltSeed);
        Ref a = Refs.neu(system, seed, rauschSeed);
        for (int i = 0; i < 6; i++) tick(w, a);
        return new Snap(w.speichern(), a.getState());
    }

    static int tick(Welt w, Ref a) {
        int act = a.act(w.beobachte());
        w.schritt(act);
        return act;
    }

    Welt weltAus(Snap s) { Welt w = new Welt(Probe.cfg(), 0); w.laden(s.welt); return w; }

    Ref agentAus(Snap s, long nu) {
        Ref a = Refs.neu(system, seed, 0);
        a.setState(s.agent.clone());
        a.setzeRauschSeed(nu);
        return a;
    }

    static float[] vektor(Ref a) { return Arrays.copyOfRange(a.getState(), Ref.START, Ref.START + a.vektorLaenge()); }

    /** Ein Takt aus dem Snapshot, optional mit Reizen; liefert den Zustandsvektor direkt danach. */
    float[] zNach(Snap s, long nu, int[] cues, double st) {
        Welt w = weltAus(s);
        Ref a = agentAus(s, nu);
        if (cues.length > 0) Probe.cues(w, cues, st);
        tick(w, a);
        return vektor(a);
    }

    boolean anwenden(Ref a, Op op, Natur nat) {
        float[] s = a.getState();
        for (int i = 0; i < op.vec.length; i++) s[Ref.START + i] += (float) (op.scale * op.vec[i]);
        double d = nat.abstand(Arrays.copyOfRange(s, Ref.START, s.length));
        natMax = Math.max(natMax, d);
        if (d > k.natGrenze) return false;
        a.setState(s);
        return true;
    }

    /** Abfragelauf zu Verwendung u. Rueckgabe: Handlung beim Abfragen, -1 = verworfen (unnatuerlich). */
    int laufe(Snap s, int u, long nu, int[] cues, List<Op> ops, Natur nat) {
        Welt w = weltAus(s);
        Ref a = agentAus(s, nu);
        if (u == 4) { Probe.szene(w, 4); tick(w, a); tick(w, a); }
        else if (u != 1) Probe.szene(w, u);
        boolean entfernen = false;
        for (Op op : ops) entfernen |= op.scale < 0;
        // Beim Entfernen/Wiederherstellen ist der Reiz nur im ersten Takt sichtbar, sonst wuerde das System ihn sofort neu erfassen
        if (cues.length > 0) Probe.cues(w, cues, k.staerke, entfernen ? 1 : 2);
        tick(w, a);
        int q = u == 1 ? k.lag : 1;
        for (int off = 1; ; off++) {
            for (Op op : ops) if (op.off == off && !anwenden(a, op, nat)) return -1;
            if (u == 1 && off == q) Probe.szene(w, 1);
            if (off == q) return a.act(w.beobachte());
            tick(w, a);
        }
    }

    // ---- Training: Ausleser und natuerliche Verteilung (eigene Laeufe, eigene Seeds) ----
    Object[] trainiere() {
        Snap s = snap(777 + seed, 888_000 + seed);
        List<float[]> proben = new ArrayList<>();
        int n = -1;
        float[][] cen = new float[5][];
        for (int c = 0; c < 5; c++) {
            float[] sum = null;
            for (int i = 0; i < k.trainPerKlasse; i++) {
                int[] cues = c == 0 ? new int[0] : new int[]{c - 1};
                float[] z = zNach(s, 5_000_000L + seed * 1000L + c * 100L + i, cues, k.trainStaerke);
                proben.add(z);
                if (sum == null) sum = new float[z.length];
                for (int j = 0; j < z.length; j++) sum[j] += z[j] / k.trainPerKlasse;
            }
            cen[c] = sum;
        }
        return new Object[]{new Ausleser(cen), new Natur(proben)};
    }

    private double[] ind(int[] akt, int u, int[] typ) {
        double[] t = new double[akt.length];
        int n = 0;
        for (int i = 0; i < akt.length; i++)
            if (typ[i] >= 0 && akt[i] >= 0) t[n++] = akt[i] == RefBasis.T[u][typ[i]] ? 1 : 0;
        return Arrays.copyOf(t, n);
    }

    private boolean signifikant(double[] x, double[][] ctrl, Rng r) {
        if (x.length < 3) return false;
        boolean any = false;
        for (double[] y : ctrl) {
            if (y.length < 3) continue;
            any = true;
            if (!(Stats.mittel(x) > Stats.mittel(y))) return false;
            if (Stats.permutationsP(x, y, r, k.perms) >= k.p) return false;
        }
        return any;
    }

    /** Skaliert v auf die Euklid-Norm norm (Nullvektor bleibt Nullvektor). */
    static float[] normiere(float[] v, double norm) {
        double n = 0;
        for (float x : v) n += (double) x * x;
        n = Math.sqrt(n);
        float[] r = new float[v.length];
        if (n < 1e-9) return r;
        for (int j = 0; j < r.length; j++) r[j] = (float) (v[j] / n * norm);
        return r;
    }

    static double norm(float[] v) {
        double n = 0;
        for (float x : v) n += (double) x * x;
        return Math.sqrt(n);
    }

    /**
     * Kontrollinjektion (Version 1.1): beobachtete Zustandsdifferenz OHNE Hinweisreiz (zwei natuerliche Folgezustaende derselben Lage S mit
     * verschiedenen Rausch-Seeds), auf die Norm der Versuchsinjektion d gebracht. Bis zu 5 Versuche, falls die Differenz ~0 ist.
     */
    float[] kontrollRichtung(Snap s, float[] d) {
        double nd = norm(d);
        float[] diff = new float[d.length];
        for (int versuch = 0; versuch < 5; versuch++) {
            float[] x = zNach(s, ++ctrlZaehler, new int[0], k.staerke), y = zNach(s, ++ctrlZaehler, new int[0], k.staerke);
            for (int j = 0; j < diff.length; j++) diff[j] = x[j] - y[j];
            if (norm(diff) > 1e-9) break;
        }
        return normiere(diff, nd);
    }

    // ---- Hauptmessung ----
    public SeedErgebnis messe() {
        Object[] tr = trainiere();
        Ausleser aus = (Ausleser) tr[0];
        Natur nat = (Natur) tr[1];
        natMax = 0;
        SeedErgebnis E = new SeedErgebnis();
        E.seed = seed;
        Snap S = snap(1000 + seed, 2_000_000 + seed);
        int nT = k.trials, nD = k.dosen.length;
        int[] win = new int[nT], los = new int[nT];
        float[][] delta = new float[nT][];
        // Phase 1: Verfahren A (gleiche Lage, anderer Rausch-Seed) und Zwillingslaeufe (gleicher Rausch-Seed)
        for (int i = 0; i < nT; i++) {
            int[] p = PAARE[i % 8];
            long nu = 3_000_000L + seed * 1000L + i;
            float[] mit = zNach(S, nu, p, k.staerke), ohne = zNach(S, nu, new int[0], k.staerke);
            delta[i] = new float[mit.length];
            for (int j = 0; j < mit.length; j++) delta[i][j] = mit[j] - ohne[j];
            int cls = aus.klasse(mit) - 1;
            if (cls == p[0] || cls == p[1]) {
                win[i] = cls; los[i] = cls == p[0] ? p[1] : p[0];
                E.mitGewinner++;
                if (cls == p[0]) E.ersterGewinnt++;
            } else { win[i] = -1; los[i] = -1; E.ohneGewinner++; }
        }
        E.trialsGesamt = nT;
        // Phase 2: Verpflanzung, Kontrollen, Entfernen, Wiederherstellen
        int[][][] aD = new int[nD][5][nT];
        int[][] aR = new int[5][nT], aA = new int[5][nT], aE = new int[5][nT], aW = new int[5][nT], aC = new int[5][nT];
        for (int[][] x : aD) for (int[] y : x) Arrays.fill(y, -2);
        for (int[][] x : new int[][][]{aR, aA, aE, aW, aC}) for (int[] y : x) Arrays.fill(y, -2);
        int[] anderer = new int[nT];
        for (int i = 0; i < nT; i++) {
            anderer[i] = -1;
            if (win[i] < 0) continue;
            for (int d = 1; d < nT; d++) {
                int j = (i + d) % nT;
                if (win[j] >= 0 && win[j] != win[i] && win[j] != los[i]) { anderer[i] = j; break; }
            }
        }
        List<Op> leer = new ArrayList<>();
        for (int i = 0; i < nT; i++) {
            if (win[i] < 0) continue;
            for (int u = 0; u < 5; u++) {
                int q = u == 1 ? k.lag : 1;
                for (int d = 0; d < nD; d++) {
                    aD[d][u][i] = laufe(S, u, ++nuZaehler, new int[0], List.of(new Op(1, delta[i], k.dosen[d])), nat);
                    E.laeufe[0]++; if (aD[d][u][i] < 0) E.verworfen[0]++;
                    if (d == nD - 1) { E.versuchLaeufe++; if (aD[d][u][i] < 0) E.versuchVerworfen++; }
                }
                float[] r = kontrollRichtung(S, delta[i]);
                aR[u][i] = laufe(S, u, ++nuZaehler, new int[0], List.of(new Op(1, r, 1)), nat);
                E.laeufe[1]++; if (aR[u][i] < 0) E.verworfen[1]++;
                E.kontrollLaeufe++; if (aR[u][i] < 0) E.kontrollVerworfen++;
                if (anderer[i] >= 0) {
                    aA[u][i] = laufe(S, u, ++nuZaehler, new int[0], List.of(new Op(1, delta[anderer[i]], 1)), nat);
                    E.laeufe[2]++; if (aA[u][i] < 0) E.verworfen[2]++;
                }
                aC[u][i] = laufe(S, u, ++nuZaehler, PAARE[i % 8], leer, nat);
                aE[u][i] = laufe(S, u, ++nuZaehler, PAARE[i % 8], List.of(new Op(1, delta[i], -1)), nat);
                E.laeufe[3]++; if (aE[u][i] < 0) E.verworfen[3]++;
                aW[u][i] = laufe(S, u, ++nuZaehler, PAARE[i % 8], List.of(new Op(1, delta[i], -1), new Op(Math.min(2, q), delta[i], 1)), nat);
                E.laeufe[4]++; if (aW[u][i] < 0) E.verworfen[4]++;
            }
        }
        // Auswertung
        int last = nD - 1;
        Rng pr = new Rng(seed * 977 + 5);
        for (int u = 0; u < 5; u++) {
            double[] xg = ind(aD[last][u], u, win), xv = ind(aD[last][u], u, los);
            double[] rg = ind(aR[u], u, win), rl = ind(aR[u], u, los);
            double[] ag = ind(aA[u], u, win), al = ind(aA[u], u, los);
            E.rateG[u] = Stats.mittel(xg); E.rateV[u] = Stats.mittel(xv);
            E.ctrlZufall[u] = Stats.mittel(rg); E.ctrlAnderer[u] = Stats.mittel(ag);
            E.sigG[u] = signifikant(xg, new double[][]{rg, ag}, pr);
            E.sigV[u] = signifikant(xv, new double[][]{rl, al}, pr);
            if (E.sigG[u]) E.breiteG++;
            if (E.sigV[u]) E.breiteV++;
        }
        E.vk = Stats.vk(E.breiteG, E.breiteV);
        E.doseG = new double[nD]; E.doseV = new double[nD];
        for (int d = 0; d < nD; d++) {
            double sg = 0, sv = 0; int ng = 0, nv = 0;
            for (int u = 0; u < 5; u++) {
                double[] g = ind(aD[d][u], u, win), v = ind(aD[d][u], u, los);
                for (double x : g) { sg += x; ng++; }
                for (double x : v) { sv += x; nv++; }
            }
            E.doseG[d] = ng > 0 ? sg / ng : Double.NaN;
            E.doseV[d] = nv > 0 ? sv / nv : Double.NaN;
        }
        double rs = 0; int rn = 0, tn = 0; double ti = 0, to = 0, tb = 0;
        for (int i = 0; i < nT; i++) {
            if (win[i] < 0) continue;
            for (int u = 0; u < 5; u++) {
                if (aD[last][u][i] >= 0 && aD[0][u][i] >= 0) {
                    rs += (aD[last][u][i] != RefBasis.D[u] ? 1 : 0) - (aD[0][u][i] != RefBasis.D[u] ? 1 : 0);
                    rn++;
                }
                int j = anderer[i];
                if (j >= 0 && aA[u][i] >= 0 && aD[0][u][i] >= 0) {
                    ti += aA[u][i] == RefBasis.T[u][win[j]] ? 1 : 0;
                    to += aA[u][i] == RefBasis.T[u][win[i]] ? 1 : 0;
                    tb += aD[0][u][i] == RefBasis.T[u][win[j]] ? 1 : 0;
                    tn++;
                }
            }
        }
        E.reaktion = rn > 0 ? rs / rn : Double.NaN;
        E.typImpl = tn > 0 ? ti / tn : Double.NaN; E.typOrig = tn > 0 ? to / tn : Double.NaN; E.typBasis = tn > 0 ? tb / tn : Double.NaN;
        E.natMaxAbstand = natMax;
        // Entfernen/Wiederherstellen als Zusatzgroessen (Mittel der Gewinner-Rate ueber Verwendungen)
        E.mitRate = rate(aC, win); E.entfRate = rate(aE, win); E.wiedRate = rate(aW, win);
        return E;
    }

    private double rate(int[][] a, int[] typ) {
        double s = 0; int n = 0;
        for (int u = 0; u < 5; u++) for (double x : ind(a[u], u, typ)) { s += x; n++; }
        return n > 0 ? s / n : Double.NaN;
    }
}
