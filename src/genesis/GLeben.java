package genesis;

import java.util.*;

/** Ein Leben (Agent in Welt) mit Optionen fuer Knockouts, gekoppelten Zwillings-Schmerz und Aufnahme fuer das Garten-Kino. */
public final class GLeben {
    private GLeben() {}

    /** Knockout-Optionen. Alle false = intakt. */
    public static final class Opt {
        boolean lr0, info0, pain0, gekoppelt, wiederherstellung, allgemein;
        static final Opt INTAKT = new Opt();
        static Opt lr0() { Opt o = new Opt(); o.lr0 = true; return o; }
        static Opt info0() { Opt o = new Opt(); o.info0 = true; return o; }
        static Opt pain0() { Opt o = new Opt(); o.pain0 = true; return o; }
        static Opt gekoppelt() { Opt o = new Opt(); o.gekoppelt = true; return o; }
        static Opt allgemein() { Opt o = new Opt(); o.allgemein = true; return o; }
        static Opt wieder() { Opt o = new Opt(); o.lr0 = true; o.wiederherstellung = true; return o; }
    }

    /** Ergebnis eines Lebens. */
    public static final class Erg {
        int dauer; double restE; boolean waechter; int ursache;   // 0 Grenze, 1 Energie, 2 Verletzung, 3 Waechter
        int stiche, ersterStich = -1, nachStiche;   // ersterStich = Takt (1-basiert) des ersten Stichs
        double kosten; int updates, reflexe, antriebe, kontakte; double mX, mY;
        double fitness() { return dauer + restE; }
    }

    /** Aufnahme (nur Anzeige): Frames des Lebens. */
    public static final class Rek {
        final List<Object> frames = new ArrayList<>(); int[] pflanzen; 
    }

    public static Erg leben(GGenom g, int welt, double c, long seed, Opt o, Rek rek) {
        GWelt w = new GWelt(welt, seed, seed, seed);
        double lr = g.g[GK.G_LR], pain = g.g[GK.G_PAIN], info = g.g[GK.G_INFO];
        if (o.lr0) lr = 0; if (o.info0) info = 0; if (o.pain0) pain = 0;
        GAgent a = new GAgent(g, lr, g.g[GK.G_DECAY], pain, info, g.g[GK.G_REFLEX], c, GK.strom(seed, 4));
        a.allgemein = o.allgemein;
        GWelt tw = null; GAgent ta = null;
        if (o.gekoppelt) { tw = new GWelt(welt, seed, seed ^ 0x5DEECE66DL, seed ^ 0x1234567L); ta = GAgent.aus(g, c, GK.strom(seed, 5)); }
        Erg e = new Erg();
        if (rek != null) { rek.pflanzen = new int[w.pflanze.length]; System.arraycopy(w.pflanze, 0, rek.pflanzen, 0, w.pflanze.length); rek.frames.add(frame(w, a, -1, 0)); }
        while (!w.tot && w.t < GK.TMAX) {
            if (o.wiederherstellung && w.t == GK.RESTORE_TAKT) a.gLr = g.g[GK.G_LR];
            double ev = Double.NaN;
            if (tw != null) {
                ev = 0;
                if (!tw.tot && tw.t < GK.TMAX) { int ta0 = ta.waehle(tw); tw.schritt(ta0); ta.nachSchritt(tw, Double.NaN); ev = tw.beruehrt != 0 ? tw.dV / GK.SCHADEN : 0; }
            }
            int act = a.waehle(w);
            w.schritt(act);
            if (w.beruehrt != 0) e.kontakte++;
            if (w.dV > 0) { e.stiche++; if (e.ersterStich < 0) e.ersterStich = w.t; else e.nachStiche++; }
            a.nachSchritt(w, ev);
            if (rek != null) rek.frames.add(frame(w, a, act, ev));
        }
        e.dauer = w.t; e.ursache = !w.tot ? 0 : w.waechterAus ? 3 : w.V >= GK.VTOT ? 2 : 1; e.restE = Math.max(0, w.E); e.waechter = w.waechterAus; e.kosten = a.kostenSumme; e.updates = a.nUpdates; e.reflexe = a.nReflex; e.antriebe = a.nAntrieb; e.mX = a.M[GK.X]; e.mY = a.M[GK.Y];
        return e;
    }

    private static Map<String, Object> frame(GWelt w, GAgent a, int act, double ev) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("t", w.t); f.put("x", w.x); f.put("y", w.y); f.put("a", act); f.put("E", r4(w.E)); f.put("V", r4(w.V));
        f.put("brennt", w.welt == GK.W0 ? 0 : w.brennt); f.put("dV", r4(w.dV)); f.put("beruehrt", w.beruehrt); f.put("frass", w.frass);
        List<Integer> fr = new ArrayList<>(); for (int i = 0; i < w.frucht.length; i++) if (w.frucht[i]) fr.add(i); f.put("fruechte", fr);
        f.put("mX", r4(a.M[GK.X])); f.put("mY", r4(a.M[GK.Y])); f.put("s", r4(a.s));
        return f;
    }
    static double r4(double x) { return Math.round(x * 1e4) / 1e4; }
}
