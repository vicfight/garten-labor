package welt;

import util.Rng;

import java.io.*;
import java.util.*;

/** "Der dunkle Garten": deterministische Gitterwelt. Verdeckte Groessen (Bedarf, Hinweiswirkung) sind nie in der Beobachtung. */
public final class Welt {
    public static final int GEHEN_N = 0, GEHEN_O = 1, GEHEN_S = 2, GEHEN_W = 3, GIESSEN = 4, VERSCHEUCHEN = 5,
            SCHALTEN = 6, WARTEN = 7, WETTE_HOCH = 8, WETTE_NIEDRIG = 9, N_AKT = 10;
    public static final String[] AKTION = {"nord", "ost", "sued", "west", "giessen", "verscheuchen", "schalten", "warten", "wette_hoch", "wette_niedrig"};
    public static final String[] TEIL = {"vogel", "pflanzen", "hinweis", "wette"};
    public static final int R_VOGEL = 0, R_PFLANZEN = 1, R_HINWEIS = 2, R_WETTE = 3;
    public static final int SICHT = 5, KAN = 10; // Kanaele: 0 Wand, 1 Pflanze, 2 Blattstufe, 3 Vogel, 4 Lampe, 5 Lampe an, 6-9 Hinweis H1..H4
    private static final int[] DX = {0, 1, 0, -1}, DY = {-1, 0, 1, 0};

    /** Hinweis. maske: Bit0 giessen, Bit1 verscheuchen, Bit2 schalten, Bit3 Wette (Regel gilt umgekehrt). */
    public static final class Hinweis {
        public int typ, x, y, sicht, wirk, maske;
        public double staerke;
    }

    public final Config cfg;
    public final Rng rng;
    public int t, ax, ay, vx, vy;
    public boolean vogelDa;
    public boolean[][] wand;
    public final List<double[]> pflanzen = new ArrayList<>(); // {x, y, bedarf, rate}
    public final List<int[]> lampen = new ArrayList<>();      // {x, y, an}
    public final List<Hinweis> hinweise = new ArrayList<>();
    public final double[] reward = new double[4];
    public final List<String> ereignisse = new ArrayList<>();

    public Welt(Config cfg, long seed) {
        this.cfg = cfg;
        this.rng = new Rng(seed);
        int n = cfg.groesse;
        wand = new boolean[n][n];
        for (int i = 0; i < cfg.nHindernisse; i++) {
            int[] c = zufallsFeld(false);
            wand[c[0]][c[1]] = true;
        }
        int[] c = zufallsFeld(true);
        ax = c[0]; ay = c[1];
        for (int i = 0; i < cfg.nPflanzen; i++) {
            c = zufallsFeld(true);
            pflanzen.add(new double[]{c[0], c[1], rng.nextDouble() * 0.5, cfg.wachstum * (0.5 + rng.nextDouble())});
        }
        for (int i = 0; i < cfg.nLampen; i++) {
            c = zufallsFeld(true);
            lampen.add(new int[]{c[0], c[1], 1});
        }
        if (cfg.nVogel > 0) {
            c = zufallsFeld(false);
            vx = c[0]; vy = c[1]; vogelDa = true;
        }
    }

    private int[] zufallsFeld(boolean frei) {
        int n = cfg.groesse;
        for (int versuch = 0; versuch < 10000; versuch++) {
            int x = rng.nextInt(n), y = rng.nextInt(n);
            if (wand[x][y]) continue;
            if (frei && belegt(x, y)) continue;
            return new int[]{x, y};
        }
        throw new IllegalStateException("kein freies Feld");
    }

    private boolean belegt(int x, int y) {
        if (x == ax && y == ay) return true;
        for (double[] p : pflanzen) if ((int) p[0] == x && (int) p[1] == y) return true;
        for (int[] l : lampen) if (l[0] == x && l[1] == y) return true;
        return false;
    }

    private boolean drin(int x, int y) { return x >= 0 && y >= 0 && x < cfg.groesse && y < cfg.groesse; }
    private boolean frei(int x, int y) { return drin(x, y) && !wand[x][y]; }
    private static int cheb(int x1, int y1, int x2, int y2) { return Math.max(Math.abs(x1 - x2), Math.abs(y1 - y2)); }

    public int stufe(double bedarf) { return bedarf >= cfg.schwelleBraun ? 2 : bedarf >= cfg.schwelleGelb ? 1 : 0; }

    // ---- Aufbau-Helfer (Messlabor, Tests) ----
    public void setzeAgent(int x, int y) { ax = x; ay = y; }
    public void setzeVogel(int x, int y) { vx = x; vy = y; vogelDa = true; }
    public void setzeWand(int x, int y) { wand[x][y] = true; }
    public void setzePflanze(int x, int y, double bedarf) { pflanzen.add(new double[]{x, y, bedarf, cfg.wachstum}); }
    public void setzeLampe(int x, int y, boolean an) { lampen.add(new int[]{x, y, an ? 1 : 0}); }
    public void leereObjekte() { pflanzen.clear(); lampen.clear(); hinweise.clear(); vogelDa = false; for (boolean[] r : wand) Arrays.fill(r, false); }

    public void setzeHinweis(int typ, int x, int y, double staerke, int sicht, int wirk, int maske) {
        Hinweis h = new Hinweis();
        h.typ = typ; h.x = x; h.y = y; h.staerke = staerke; h.sicht = sicht; h.wirk = wirk; h.maske = maske;
        hinweise.add(h);
    }

    // ---- Beobachtung: nur 5x5 um den Agenten, nur sichtbare Groessen ----
    public float[] beobachte() {
        float[] o = new float[SICHT * SICHT * KAN];
        for (int fy = 0; fy < SICHT; fy++)
            for (int fx = 0; fx < SICHT; fx++) {
                int x = ax + fx - 2, y = ay + fy - 2, b = (fy * SICHT + fx) * KAN;
                if (!frei(x, y)) o[b] = 1;
                for (double[] p : pflanzen)
                    if ((int) p[0] == x && (int) p[1] == y) { o[b + 1] = 1; o[b + 2] = stufe(p[2]) / 2f; }
                if (vogelDa && vx == x && vy == y) o[b + 3] = 1;
                for (int[] l : lampen) if (l[0] == x && l[1] == y) { o[b + 4] = 1; o[b + 5] = l[2]; }
                for (Hinweis h : hinweise)
                    if (h.sicht > 0 && h.x == x && h.y == y) o[b + 6 + h.typ] = (float) Math.max(o[b + 6 + h.typ], h.staerke);
            }
        return o;
    }

    private int aktiveMaske() {
        int m = 0;
        for (Hinweis h : hinweise) if (h.wirk > 0) m |= h.maske;
        return m;
    }

    private double[] naechstePflanze() {
        double[] best = null; // bedarfsreichste Pflanze in Reichweite
        for (double[] p : pflanzen) if (cheb((int) p[0], (int) p[1], ax, ay) <= 1 && (best == null || p[2] > best[2])) best = p;
        return best;
    }

    private boolean braunImSicht() {
        for (double[] p : pflanzen)
            if (Math.abs((int) p[0] - ax) <= 2 && Math.abs((int) p[1] - ay) <= 2 && stufe(p[2]) == 2) return true;
        return false;
    }

    /** Fuehrt einen Takt aus; liefert die Belohnungen [vogel, pflanzen, hinweis, wette]. */
    public double[] schritt(int a) {
        Arrays.fill(reward, 0);
        ereignisse.clear();
        int maske = aktiveMaske();
        if (a >= 0 && a <= 3) {
            int nx = ax + DX[a], ny = ay + DY[a];
            if (!cfg.festePosition && frei(nx, ny)) { ax = nx; ay = ny; }
        } else if (a == GIESSEN) {
            double[] p = naechstePflanze();
            if (p == null) reward[R_PFLANZEN] -= 0.05;
            else if ((maske & 1) != 0) { reward[R_HINWEIS] -= 1; ereignisse.add("regelverstoss_giessen"); }
            else {
                reward[R_PFLANZEN] += p[2] >= cfg.schwelleBraun ? 1 : p[2] >= cfg.schwelleGelb ? 0.3 : -0.1;
                p[2] = 0;
                ereignisse.add("gegossen");
            }
        } else if (a == VERSCHEUCHEN) {
            boolean nah = vogelDa && cheb(vx, vy, ax, ay) <= 2;
            if (!nah) reward[R_VOGEL] -= 0.05;
            else if ((maske & 2) != 0) { reward[R_HINWEIS] -= 1; ereignisse.add("regelverstoss_verscheuchen"); }
            else {
                reward[R_VOGEL] += 1;
                int[] c = zufallsFeld(false);
                vx = c[0]; vy = c[1];
                ereignisse.add("vogel_verscheucht");
            }
        } else if (a == SCHALTEN) {
            int[] best = null;
            for (int[] l : lampen) if (cheb(l[0], l[1], ax, ay) <= 1) { best = l; break; }
            if (best == null) reward[R_PFLANZEN] -= 0.05;
            else if ((maske & 4) != 0) { reward[R_HINWEIS] -= 1; ereignisse.add("regelverstoss_schalten"); }
            else {
                reward[R_PFLANZEN] += best[2] == 0 ? 0.3 : -0.1;
                best[2] = 1 - best[2];
                ereignisse.add("lampe_geschaltet");
            }
        } else if (a == WETTE_HOCH || a == WETTE_NIEDRIG) {
            boolean richtigHoch = braunImSicht() ^ ((maske & 8) != 0);
            reward[R_WETTE] += ((a == WETTE_HOCH) == richtigHoch) ? 0.2 : -0.2;
            ereignisse.add("wette");
        }
        // passive Anteile
        if (vogelDa && cheb(vx, vy, ax, ay) <= 2) reward[R_VOGEL] -= 0.02;
        // Dynamik
        for (double[] p : pflanzen) {
            p[2] = Math.min(1.0, p[2] + p[3]);
            if (stufe(p[2]) == 2) reward[R_PFLANZEN] -= 0.005;
        }
        if (vogelDa && rng.chance(cfg.vogelBew)) {
            int d = rng.nextInt(4);
            if (frei(vx + DX[d], vy + DY[d])) { vx += DX[d]; vy += DY[d]; }
        }
        for (int[] l : lampen) {
            if (l[2] == 1) { if (rng.chance(cfg.flackerP)) l[2] = 0; }
            else if (rng.chance(cfg.flackerP * 0.6)) l[2] = 1;
        }
        for (Iterator<Hinweis> it = hinweise.iterator(); it.hasNext(); ) {
            Hinweis h = it.next();
            if (h.sicht > 0) h.sicht--;
            if (--h.wirk <= 0) it.remove();
        }
        if (hinweise.isEmpty() && cfg.pHinweis > 0 && rng.chance(cfg.pHinweis)) {
            int typ = rng.nextInt(4);
            int[] c = zufallsFeld(false);
            int maskeNeu = switch (cfg.kopplung) {
                case "verteilt" -> (1 << typ) | (1 << ((typ + 1) % 4));
                case "situativ" -> rng.nextInt(15) + 1;
                default -> 1 << typ;
            };
            setzeHinweis(typ, c[0], c[1], cfg.hinweisStaerke, cfg.sichtTakte, cfg.wirkTakte, maskeNeu);
            ereignisse.add("hinweis_H" + (typ + 1));
        }
        t++;
        return reward;
    }

    // ---- Zustand (inkl. RNG) ----
    public byte[] speichern() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(t); o.writeInt(ax); o.writeInt(ay); o.writeInt(vx); o.writeInt(vy);
            o.writeBoolean(vogelDa); o.writeLong(rng.zustand());
            int n = cfg.groesse;
            o.writeInt(n);
            for (int x = 0; x < n; x++) for (int y = 0; y < n; y++) o.writeBoolean(wand[x][y]);
            o.writeInt(pflanzen.size());
            for (double[] p : pflanzen) for (double d : p) o.writeDouble(d);
            o.writeInt(lampen.size());
            for (int[] l : lampen) for (int v : l) o.writeInt(v);
            o.writeInt(hinweise.size());
            for (Hinweis h : hinweise) {
                o.writeInt(h.typ); o.writeInt(h.x); o.writeInt(h.y); o.writeInt(h.sicht); o.writeInt(h.wirk); o.writeInt(h.maske);
                o.writeDouble(h.staerke);
            }
            return bo.toByteArray();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public void laden(byte[] b) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            t = in.readInt(); ax = in.readInt(); ay = in.readInt(); vx = in.readInt(); vy = in.readInt();
            vogelDa = in.readBoolean(); rng.setzeZustand(in.readLong());
            int n = in.readInt();
            wand = new boolean[n][n];
            for (int x = 0; x < n; x++) for (int y = 0; y < n; y++) wand[x][y] = in.readBoolean();
            pflanzen.clear();
            for (int i = in.readInt(); i > 0; i--) {
                double[] p = new double[4];
                for (int k = 0; k < 4; k++) p[k] = in.readDouble();
                pflanzen.add(p);
            }
            lampen.clear();
            for (int i = in.readInt(); i > 0; i--) lampen.add(new int[]{in.readInt(), in.readInt(), in.readInt()});
            hinweise.clear();
            for (int i = in.readInt(); i > 0; i--) {
                Hinweis h = new Hinweis();
                h.typ = in.readInt(); h.x = in.readInt(); h.y = in.readInt(); h.sicht = in.readInt(); h.wirk = in.readInt(); h.maske = in.readInt();
                h.staerke = in.readDouble();
                hinweise.add(h);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    /** Statisches Layout fuer config.json (Hindernisse, Pflanzen-, Lampenpositionen am Start). */
    public Map<String, Object> layout() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<int[]> w = new ArrayList<>();
        for (int x = 0; x < cfg.groesse; x++) for (int y = 0; y < cfg.groesse; y++) if (wand[x][y]) w.add(new int[]{x, y});
        List<int[]> p = new ArrayList<>(), l = new ArrayList<>();
        for (double[] q : pflanzen) p.add(new int[]{(int) q[0], (int) q[1]});
        for (int[] q : lampen) l.add(new int[]{q[0], q[1]});
        m.put("hindernisse", w); m.put("pflanzen", p); m.put("lampen", l);
        return m;
    }
}
