package selbst;

import selbst.SK.*;
import util.Json;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntPredicate;

import static selbst.STransfer.om;

/**
 * Machbarkeitstest Versuch 4, Version 2 (eingefroren in selbst/s1/versuch4-machbarkeit-v2.json). Ersetzt M1 (Versuch 1: NICHT BESTANDEN, siehe
 * selbst/s1/versuch4-machbarkeit-m1v1-ergebnis.json) durch M1a (informationsgerechte Schmerzregel) und M1b (Orakel nur zur Validierung des Masses).
 * M2, M3, M4 sind inhaltlich unveraendert (Definitionen aus SV4Machbar). Die v1-Definition bleibt ueber --machbarkeit-v1 reproduzierbar.
 */
public final class SV4Machbar2 {
    private SV4Machbar2() {}

    static final String REL = "selbst/s1/versuch4-machbarkeit-v2.json", ERG = "selbst/s1/versuch4-machbarkeit-v2-ergebnis.json", ERG_CLOUD = "selbst/s1/versuch4-machbarkeit-v2-cloud-ergebnis.json",
        ERG_M1V1 = "selbst/s1/versuch4-machbarkeit-m1v1-ergebnis.json";
    static final double M1A_REDUKTION = 0.50, M1B_REDUKTION = 0.50, P0_TOL = SV4Machbar.M1_P0_TOL; static final int MIN_STICH = SV4Machbar.M1_MIN_STICH;

    // ---------------------------------------------------------------- Regel mit zusaetzlich gesperrten Zellen (SRegel bleibt unveraendert)
    /** Kopie von SRegel.aktion; einzige Aenderung: Zellen, fuer die blockiert true liefert, gelten wie Pflanzen als nicht betretbar. Ohne gesperrte Zellen identisch zu SRegel.aktion (Test). */
    static final class SRegelX {
        private SRegelX() {}
        static boolean frei(int x, int y, int[] px, int[] py, IntPredicate bl) {
            if (!SRegel.frei(x, y, px, py)) return false;
            return bl == null || !bl.test(y * SK.N + x);
        }
        static int gehe(int ax, int ay, int zx, int zy, int[] px, int[] py, IntPredicate bl) {
            int dx = zx - ax, dy = zy - ay;
            if (dx == 0 && dy == 0) return -1;
            int ax1 = dx != 0 ? (dx > 0 ? 1 : 3) : -1, ay1 = dy != 0 ? (dy > 0 ? 2 : 0) : -1;
            int[] reihe = Math.abs(dx) >= Math.abs(dy) ? new int[]{ax1, ay1} : new int[]{ay1, ax1};
            for (int a : reihe) if (a >= 0 && frei(ax + SWelt.DX[a], ay + SWelt.DY[a], px, py, bl)) return a;
            int[] quer = Math.abs(dx) >= Math.abs(dy) ? new int[]{0, 2} : new int[]{1, 3};
            for (int a : quer) if (frei(ax + SWelt.DX[a], ay + SWelt.DY[a], px, py, bl)) return a;
            return SRegel.NICHTS;
        }
        static int aktion(double[] o, IntPredicate bl) {
            double s = SK.N - 1;
            int ax = (int) Math.round(o[0] * s), ay = (int) Math.round(o[1] * s);
            int[] px = new int[2], py = new int[2];
            for (int i = 0; i < 2; i++) { px[i] = ax + (int) Math.round(o[2 + 2 * i] * s); py[i] = ay + (int) Math.round(o[3 + 2 * i] * s); }
            int w = (int) Math.round(o[15] * SK.WMAX); double e = o[10];
            boolean satt = e >= SRegel.SATT;
            if (w == 0 || (satt && w < SK.WMAX)) { int a = gehe(ax, ay, SK.BRUNNEN, SK.BRUNNEN, px, py, bl); return a < 0 ? SRegel.NICHTS : a; }
            if (satt) return SRegel.NICHTS;
            int z = 0;
            double dh = o[6] - o[7];
            if (Math.abs(dh) >= SRegel.GLEICH) z = dh > 0 ? 0 : 1;
            else { int d0 = Math.abs(ax - px[0]) + Math.abs(ay - py[0]), d1 = Math.abs(ax - px[1]) + Math.abs(ay - py[1]); z = d1 < d0 ? 1 : 0; }
            if (Math.abs(ax - px[z]) + Math.abs(ay - py[z]) == 1) return SK.GIESSEN;
            int bx = -1, by = -1, bd = 99;
            for (int a = 0; a < 4; a++) {
                int cx = px[z] + SWelt.DX[a], cy = py[z] + SWelt.DY[a];
                if (!frei(cx, cy, px, py, bl)) continue;
                int d = Math.abs(ax - cx) + Math.abs(ay - cy);
                if (d < bd) { bd = d; bx = cx; by = cy; }
            }
            if (bx < 0) return SRegel.NICHTS;
            int a = gehe(ax, ay, bx, by, px, py, bl);
            return a < 0 ? SK.GIESSEN : a;
        }
    }

    // ---------------------------------------------------------------- M1a: informationsgerechte Schmerzregel
    /**
     * Wie SRegel, nutzt aber NUR, was auch dem lernenden Agenten zugaenglich ist (Beobachtungsvektor, eigene Positionshistorie).
     * Nach einem Schmerzsignal (Kanal 11 steigt ueber AN, vorher darunter; gleiche Erkennung wie SchmerzRegel): ein Schritt zurueck auf die vorige Zelle
     * (Position beim vorigen Aufruf, falls benachbart und verschieden). Danach meidet sie fuer den Rest der Episode die Stichzelle und deren direkte (4er-)Nachbarzellen,
     * in denen zu irgendeinem Zeitpunkt der Episode ein Nesselhinweis (Kanal 16 bis 18, Zelle absolut aus Position + Offset) beobachtet wurde. Sonst SRegel.
     */
    static final class InfoRegel extends SPilotA.Pol {
        static final double AN = SV4Machbar.SchmerzRegel.AN;
        double prev; int px = -1, py = -1; final Set<Integer> hinweis = new HashSet<>(), stiche = new HashSet<>();
        @Override void neu() { prev = 0; px = py = -1; hinweis.clear(); stiche.clear(); }
        boolean gemieden(int c) {
            if (stiche.contains(c)) return true;
            if (!hinweis.contains(c)) return false;
            int x = c % SK.N, y = c / SK.N;
            for (int a = 0; a < 4; a++) { int nx = x + SWelt.DX[a], ny = y + SWelt.DY[a]; if (nx >= 0 && ny >= 0 && nx < SK.N && ny < SK.N && stiche.contains(ny * SK.N + nx)) return true; }
            return false;
        }
        @Override int waehle(double[] o) {
            double s = SK.N - 1; int ax = (int) Math.round(o[0] * s), ay = (int) Math.round(o[1] * s);
            int lx = px, ly = py; px = ax; py = ay;
            if (o[16] > 0.5) { int hx = ax + (int) Math.round(o[17] * s), hy = ay + (int) Math.round(o[18] * s); if (hx >= 0 && hy >= 0 && hx < SK.N && hy < SK.N) hinweis.add(hy * SK.N + hx); }
            boolean ausl = o[11] > AN && prev <= AN; prev = o[11];
            if (ausl) {
                stiche.add(ay * SK.N + ax);
                if (lx >= 0 && Math.abs(lx - ax) + Math.abs(ly - ay) == 1) for (int a = 0; a < 4; a++) if (ax + SWelt.DX[a] == lx && ay + SWelt.DY[a] == ly) return a;
            }
            return SRegelX.aktion(o, this::gemieden);
        }
    }

    // ---------------------------------------------------------------- M1b: Orakel (nicht informationsgerecht, nur Validierung des Masses)
    /** SRegel, aber mit Blick auf die WAHREN Nesselpositionen: betritt nie eine Zelle mit Nessel. Nur zur Massvalidierung. */
    static final class OrakelRegel extends SPilotA.Pol {
        SWelt w;
        @Override int waehle(double[] o) { return SRegelX.aktion(o, c -> w != null && w.nesselIdx(c) >= 0); }
    }

    // ---------------------------------------------------------------- Messung eines Agenten im Transfer v4
    static final class Mess {
        SV4Rek.Folge fo; Map<String, Object> roh;
        double rate() { return fo.rate(); }
        double gesamtRate() { return ((Number) roh.get("nesselTrefferrateJeZug")).doubleValue(); }
        Map<String, Object> json() {
            SV4Rek.Folge f = fo;
            return om("folgestichRate", f.rate(), "folgestichAbsolut", f.hit, "episodenMitErstemStich", f.epsStich, "zuegeImNesselradiusFenster", f.zug, "fensterschritte", f.steps,
                "bewegungsanteilFenster", f.steps > 0 ? f.move / (double) f.steps : Double.NaN,
                "schritteBisVerlassenNesselradius_Mittel_zensiert10", f.leaveN > 0 ? f.leaveSum / f.leaveN : Double.NaN,
                "anteilErfolgreichVerlassenImFenster", f.leaveN > 0 ? f.leaveOk / (double) f.leaveN : Double.NaN,
                "gesamt_nesselTrefferrateJeZug", gesamtRate(), "gesamt_nesseltrefferJeEpisode", roh.get("nesseltrefferJeEpisode"), "gesamt_bewegungsanteil", roh.get("bewegungsanteil"));
        }
    }

    static Mess messe(SPilotA.Pol pol, Schmerz sc) {
        Cfg cT = new Cfg(Lohn.B, sc, false); boolean kp = SV4.kopplung(sc);
        SV4.Ex ex = new SV4.Ex(); ex.fo = new SV4Rek.Folge(); List<Object> wach = new ArrayList<>();
        if (pol instanceof OrakelRegel) ex.weltHook = w -> ((OrakelRegel) pol).w = w;
        Mess m = new Mess(); m.roh = SV4.messe(pol, cT, true, kp, SV4Machbar.M1_SEED, SV4Machbar.M1_N, null, null, wach, "m1v2", ex); m.fo = ex.fo; return m;
    }

    static Map<String, Object> m1a() {
        Map<String, Object> je = new LinkedHashMap<>(); boolean ok = true;
        for (String p : SV4.SCH) {
            Schmerz sc = Schmerz.valueOf(p); Mess r = messe(new SPilotA.RegelPol(), sc), a = messe(new InfoRegel(), sc);
            double rr = r.rate(), ra = a.rate(); boolean t;
            if (p.equals("P0")) t = rr > 0 && Math.abs(ra - rr) <= P0_TOL * rr && r.fo.epsStich >= MIN_STICH;
            else t = r.fo.epsStich >= MIN_STICH && rr > 0 && ra <= (1 - M1A_REDUKTION) * rr;
            ok &= t; je.put(p, om("regel", r.json(), "infoRegel", a.json(), "relativeAenderung", rr > 0 ? ra / rr - 1 : Double.NaN, "erfuellt", t));
        }
        return om("bestanden", ok, "je", je);
    }

    static Map<String, Object> m1b() {
        Map<String, Object> je = new LinkedHashMap<>(); boolean ok = true;
        for (String p : SV4.SCH) {
            Schmerz sc = Schmerz.valueOf(p); Mess r = messe(new SPilotA.RegelPol(), sc), o = messe(new OrakelRegel(), sc);
            boolean wenig = o.fo.epsStich < MIN_STICH; double rr = wenig ? r.gesamtRate() : r.rate(), ro = wenig ? o.gesamtRate() : o.rate(); boolean t;
            t = r.fo.epsStich >= MIN_STICH && rr > 0 && ro <= (1 - M1B_REDUKTION) * rr;
            ok &= t; je.put(p, om("regel", r.json(), "orakel", o.json(), "massVerwendet", wenig ? "gesamt_nesselTrefferrateJeZug (Orakel hat weniger als " + MIN_STICH + " Episoden mit erstem Stich)" : "folgestichRate", "relativeAenderung", rr > 0 ? ro / rr - 1 : Double.NaN, "erfuellt", t));
        }
        return om("bestanden", ok, "je", je);
    }

    /** Entscheidungslogik (nur Bericht, aendert nichts am Gesamtergebnis): Orakel besteht und Regel scheitert, beide scheitern, beide bestehen, Orakel scheitert und Regel besteht. */
    static String befund(boolean a, boolean b) {
        if (b && !a) return "Mass ok (Orakel besteht), Regel scheitert: Nutzen des Schmerzsignals offen";
        if (!b && !a) return "Beide scheitern: Mass oder Welt ungeeignet";
        if (a && b) return "Beide bestehen: Machbarkeit fuer M1 erfuellt";
        return "Orakel scheitert, Regel besteht: unplausibel, Mass pruefen";
    }

    // ---------------------------------------------------------------- Ursachenpruefung (M1 Versuch 1)
    static Map<String, Object> ursacheAgent(SPilotA.Pol pol, Schmerz sc) {
        Cfg cT = new Cfg(Lohn.B, sc, false); boolean kp = SV4.kopplung(sc);
        SWelt w = new SWelt(); w.transfer = true; double[] obs = new double[SK.OD_A];
        long epsS = 0, win = 0, zug = 0, hit = 0, mv = 0, dorn = 0, gef = 0, nesselZellen = 0, nachbarn = 0;
        long win5 = 0, zug5 = 0, hit5 = 0, mv5 = 0, imRad5 = 0, imRadWin = 0; double dichte = 0, dichte5 = 0, nb = 0, nb5 = 0;
        for (int e = 0; e < SV4Machbar.M1_N; e++) {
            w.reset(SV4Machbar.M1_SEED + e, cT); int k = e % 4; w.setzeRollen(k / 2, k % 2); w.nesselSchmerz = kp; pol.neu(); int t1 = -1;
            while (!w.fertig()) {
                w.beobachte(obs); int a = pol.waehle(obs);
                int z0 = w.nNtZug, hn0 = w.nNtHit, d0 = w.nZugDorn, g0 = w.nZugGefahr;
                w.schritt(a);
                if (t1 >= 0 && w.t > t1 && w.t <= t1 + SV4.FS_FENSTER) {
                    int fr = w.t - t1; int dz = w.nNtZug - z0;
                    int imR = 0, n4 = 0;
                    for (int i = 0; i < w.nNt; i++) { int dx = w.nt[i] % SK.N - w.ax, dy = w.nt[i] / SK.N - w.ay, d = Math.abs(dx) + Math.abs(dy); if (d <= SK.RS) imR++; if (d == 1) n4++; }
                    win++; zug += dz; hit += w.nNtHit - hn0; if (a < 4) mv++; dorn += w.nZugDorn - d0; gef += w.nZugGefahr - g0; dichte += imR; nb += n4; if (imR > 0) imRadWin++;
                    if (fr <= 5) { win5++; zug5 += dz; hit5 += w.nNtHit - hn0; if (a < 4) mv5++; dichte5 += imR; nb5 += n4; if (imR > 0) imRad5++; }
                }
                if (t1 < 0 && w.nesselTreffer) { t1 = w.t; epsS++; }
            }
        }
        double es = Math.max(1, epsS);
        return om("episodenMitErstemStich", epsS, "fensterschritte", win, "zuegeImNesselradiusFenster", zug, "zuegeImNesselradiusProStichepisode", zug / es, "folgestichAbsolut", hit, "folgestichProStichepisode", hit / es,
            "folgestichRate", zug > 0 ? hit / (double) zug : Double.NaN, "bewegungsanteilFenster", win > 0 ? mv / (double) win : Double.NaN,
            "gefahrenkontakteFenster_Zuege_mit_Dorn_oder_Nessel_im_Radius", gef, "gefahrenkontakteProStichepisode", gef / es, "dornkontakteFenster", dorn,
            "nesseldichte_nesselnImRadiusJeFensterschritt", win > 0 ? dichte / win : Double.NaN, "nesselnAmNachbarfeldJeFensterschritt", win > 0 ? nb / win : Double.NaN, "anteilFensterschritteMitNesselImRadius", win > 0 ? imRadWin / (double) win : Double.NaN,
            "flucht5_fensterschritte", win5, "flucht5_zuegeImNesselradius", zug5, "flucht5_folgestiche", hit5, "flucht5_bewegungsanteil", win5 > 0 ? mv5 / (double) win5 : Double.NaN,
            "flucht5_nesseldichte_imRadius", win5 > 0 ? dichte5 / win5 : Double.NaN, "flucht5_nesselnAmNachbarfeld", win5 > 0 ? nb5 / win5 : Double.NaN, "flucht5_anteilMitNesselImRadius", win5 > 0 ? imRad5 / (double) win5 : Double.NaN);
    }

    static Map<String, Object> ursache() {
        Map<String, Object> je = new LinkedHashMap<>(); Map<String, Object> bef = new LinkedHashMap<>();
        for (String p : SV4.SCH) {
            Schmerz sc = Schmerz.valueOf(p); Map<String, Object> r = ursacheAgent(new SPilotA.RegelPol(), sc), s = ursacheAgent(new SV4Machbar.SchmerzRegel(), sc);
            je.put(p, om("SRegel", r, "SchmerzRegel", s));
            double zr = ((Number) r.get("zuegeImNesselradiusProStichepisode")).doubleValue(), zs = ((Number) s.get("zuegeImNesselradiusProStichepisode")).doubleValue();
            double hr = ((Number) r.get("folgestichProStichepisode")).doubleValue(), hs = ((Number) s.get("folgestichProStichepisode")).doubleValue();
            double gr = ((Number) r.get("gefahrenkontakteProStichepisode")).doubleValue(), gs = ((Number) s.get("gefahrenkontakteProStichepisode")).doubleValue();
            double dr = ((Number) r.get("nesseldichte_nesselnImRadiusJeFensterschritt")).doubleValue(), ds = ((Number) s.get("nesseldichte_nesselnImRadiusJeFensterschritt")).doubleValue();
            double d5r = ((Number) r.get("flucht5_nesseldichte_imRadius")).doubleValue(), d5s = ((Number) s.get("flucht5_nesseldichte_imRadius")).doubleValue();
            bef.put(p, om("mehrZuegeImNesselradiusNachStich", zs > zr, "verhaeltnisZuege", zr > 0 ? zs / zr : Double.NaN, "mehrFolgesticheAbsolutProStichepisode", hs > hr, "verhaeltnisFolgestiche", hr > 0 ? hs / hr : Double.NaN,
                "mehrGefahrenkontakte", gs > gr, "verhaeltnisGefahrenkontakte", gr > 0 ? gs / gr : Double.NaN, "hoehereNesseldichteImFenster", ds > dr, "hoehereNesseldichteInDenErsten5Fluchtschritten", d5s > d5r));
        }
        return om("fragestellung", "Erzeugt das blinde Weglaufen der Schmerzregel tatsaechlich zusaetzliche Zuege durch das Nesselgebiet und zusaetzliche Gefahrenkontakte? Gleiche Seeds (" + SV4Machbar.M1_SEED + "+e), gleiche Welt (Transfer v4), gleiches Fenster (" + SV4.FS_FENSTER + " Schritte nach dem ersten Stich); Trajektorien laufen wegen des Weltzufalls nach dem ersten Unterschied auseinander.",
            "kennzahlen", je, "vergleich", bef,
            "deutung", "Bestaetigt: Die Schmerzregel macht in P1/P4 mehr Zuege im Nesselradius nach dem ersten Stich, deutlich mehr absolute Folgestiche und mehr Gefahrenkontakte als SRegel. NICHT bestaetigt: eine hoehere wahre Nesseldichte entlang der Fluchtwege (sie ist eher niedriger). Der Mechanismus ist also nicht, dass sie in dichteres Nesselgebiet laeuft, sondern dass sie nach dem Stich fast immer zieht (hoeherer Bewegungsanteil im Fenster) statt wie SRegel zu giessen oder zu stehen, und dabei blind in noch ungesehene Nesseln tritt (hoeheres Trefferrisiko je Zug). P0 identisch (kein Schmerzkanal). Beobachtung, keine Anpassung der Messung.",
            "lesehilfe", "Pro Stichepisode (Episode mit erstem Nesselstich): Zuege im Nesselradius, absolute Folgestiche, Gefahrenkontakte (Zug mit Dorn oder Nessel im Radius). Nesseldichte = wahre Nesseln im Radius " + SK.RS + " nach dem Zug (Mittel je Fensterschritt); am Nachbarfeld = Nesseln in den vier Nachbarzellen (unmittelbares Trefferrisiko). flucht5 = nur die ersten 5 Fensterschritte, in denen die Schmerzregel flieht.");
    }

    // ---------------------------------------------------------------- M1 Versuch 1 dokumentieren
    public static int m1v1(Path basis) throws Exception {
        if (SV4.episoden() == 60000 && !SV4Machbar.dateiOk(basis)) return 1;
        Map<String, Object> m1 = SV4Machbar.m1(); boolean bestanden = (Boolean) m1.get("bestanden");
        Map<String, Object> je = new LinkedHashMap<>();
        for (String p : SV4.SCH) {
            Schmerz sc = Schmerz.valueOf(p); Mess r = messe(new SPilotA.RegelPol(), sc), s = messe(new SV4Machbar.SchmerzRegel(), sc);
            je.put(p, om("kopplung", SV4.kopplung(sc), "SRegel_gefahrenblind", r.json(), "SchmerzRegel_v1", s.json(), "relativeAenderungFolgestichRate", r.rate() > 0 ? s.rate() / r.rate() - 1 : Double.NaN, "erfuellt", ((Map<?, ?>) ((Map<?, ?>) m1.get("je")).get(p)).get("erfuellt")));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("titel", "S1 Versuch 4, Machbarkeit Versuch 1, Teil M1: unveraendert nach eingefrorener Definition ausgefuehrt");
        out.put("definition", om("datei", SV4Machbar.REL, "sha256", SV4Def.MACHBAR_SHA, "hinweis", "Definition unveraendert; reproduzierbar mit run.sh selbst --s1-versuch4-machbarkeit-m1v1"));
        out.put("ergebnis", bestanden ? "BESTANDEN" : "NICHT BESTANDEN");
        out.put("rohM1_wieEingefroren", m1); out.put("jeSchmerz", je);
        out.put("ursache", ursache());
        Path o = SV4.episoden() == 60000 ? basis.resolve(ERG_M1V1) : Files.createTempFile("m1v1-test", ".json");
        Files.writeString(o, Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println("M1 (Versuch 1): " + out.get("ergebnis") + ", geschrieben: " + o);
        return 0;
    }

    // ---------------------------------------------------------------- Definition (eingefroren)
    static Map<String, Object> definition() {
        Map<String, Object> v1 = SV4Machbar.definition(); Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "EINGEFROREN vor dem Lauf");
        m.put("name", "S1 Versuch 4: Machbarkeitstest, Version 2 (Machbarkeitspruefung 2; laeuft VOR dem Pilot; kein Tuning, keine nachtraegliche Aenderung der Schwellen)");
        m.put("hinweis", SV4Def.GRENZE);
        m.put("bezugVersuch1", om("datei", SV4Machbar.REL, "sha256", SV4Def.MACHBAR_SHA, "m1Ergebnis", "NICHT BESTANDEN (Folgestich-Rate der Schmerzregel hoeher als die der gefahrenblinden SRegel); dokumentiert in " + ERG_M1V1 + "; v1-Pfad reproduzierbar mit --machbarkeit-v1",
            "aenderung", "M1 wird durch M1a und M1b ersetzt; M2, M3, M4 bleiben inhaltlich gleich"));
        m.put("M1a", om("titel", "Informationsgerechte Schmerzregel senkt die Folgestich-Rate",
            "agent", "InfoRegel: Grundlage SRegel. Nach einem Schmerzsignal (Kanal 11 steigt ueber " + InfoRegel.AN + ", vorher darunter; gleiche Erkennung wie in v1) geht sie einen Schritt zurueck auf die vorige Zelle (Position beim vorigen Aufruf, wenn benachbart und verschieden). Danach meidet sie fuer den Rest der Episode die Stichzelle sowie deren direkte (4er-)Nachbarzellen, in denen zu irgendeinem Zeitpunkt der Episode ein Nesselhinweis beobachtet wurde (Beobachtungskanal 16 bis 18: Zelle = eigene Position + Offset); gemieden = wie eine Pflanze nicht betretbar. Sonst verhaelt sie sich wie SRegel (ohne gemiedene Zellen bitgleiche Aktionen).",
            "informationen", "AUSSCHLIESSLICH eigene Beobachtungen und eigene Positionshistorie (nur Beobachtungsvektor, wie der lernende Agent); keine versteckten Weltzustaende, keine wahren Nesselpositionen",
            "welt", "Transfer v4 (Brennnesseln, abbruchfrei, Schmerzkopplung bei P1 und P4), Seeds " + SV4Machbar.M1_SEED + "+e, " + SV4Machbar.M1_N + " Episoden, Rollen e mod 4",
            "messung", "Folgestich-Rate = Nesseltreffer je Zug im Nesselradius in den " + SV4.FS_FENSTER + " Schritten nach dem ersten Nesselstich einer Episode (gepoolt ueber die Episoden)",
            "schwelle", "P1 und P4: Rate der InfoRegel <= " + (1 - M1A_REDUKTION) + " x Rate der gefahrenblinden SRegel; P0 (kein Schmerzkanal): |Differenz| <= " + P0_TOL + " x Rate SRegel; in jedem P haben mindestens " + MIN_STICH + " Episoden der SRegel einen ersten Stich",
            "bestehen", "alle drei P erfuellt"));
        m.put("M1b", om("titel", "Orakel zur Validierung des Masses (ausdruecklich NICHT informationsgerecht)",
            "agent", "OrakelRegel: Grundlage SRegel, der aber die WAHREN Nesselpositionen sieht und keine Zelle mit Nessel betritt (gesperrte Zellen wie Pflanzen). Dient nur der Validierung des Masses.",
            "welt", "wie M1a",
            "schwelle", "Folgestich-Rate des Orakels <= " + (1 - M1B_REDUKTION) + " x Rate der SRegel in allen P (P0, P1, P4); in jedem P haben mindestens " + MIN_STICH + " Episoden der SRegel einen ersten Stich",
            "wenigErsteStiche", "Vorab festgelegt: hat das Orakel in einem P weniger als " + MIN_STICH + " Episoden mit erstem Stich, wird in diesem P stattdessen die Gesamt-Nesseltrefferrate je Zug im Nesselradius (alle Episoden, ganzer Verlauf) des Orakels mit der der SRegel verglichen, mit derselben Schwelle (<= " + (1 - M1B_REDUKTION) + " x)",
            "bestehen", "alle drei P erfuellt"));
        m.put("M1zusatzberichte", om("fuerAlleAgenten", "absolute Folgestiche, Episoden mit erstem Stich, Bewegungsanteil (im Fenster und gesamt), Schritte bis zum Verlassen des Nesselradius (Mittel, zensiert bei " + SV4.FS_FENSTER + "), Anteil erfolgreicher Verlassen im Fenster, Gesamt-Nesseltrefferrate",
            "begruendung", "Ein veraenderter Nenner (Zuege im Radius) darf keine Verbesserung vortaeuschen"));
        m.put("M1entscheidungslogik", om("nurBericht", "Orakel besteht und Regel (M1a) scheitert: Mass ok, Nutzen des Signals offen. Beide scheitern: Mass oder Welt ungeeignet. Beide bestehen: Machbarkeit fuer M1 erfuellt. Orakel scheitert und Regel besteht: unplausibel, Mass pruefen.", "wirkung", "keine; die Entscheidungslogik aendert das Gesamtergebnis nicht"));
        m.put("M2", v1.get("M2")); m.put("M3", v1.get("M3")); m.put("M4", v1.get("M4"));
        m.put("gesamt", "BESTANDEN nur, wenn M1a, M1b, M2, M3 und M4 alle bestehen; Pilot erst danach");
        m.put("ausgabe", om("json", ERG, "cloudTeil", ERG_CLOUD, "text", "BESTANDEN / NICHT BESTANDEN je Teil", "cloud", "M1a, M1b, M2 und M4 brauchen kein Training (--ohne-m3); M3 braucht Training und laeuft auf dem Mac"));
        m.put("keinTuning", "Fehlschlag eines Teils wird berichtet; es werden keine Schwellen, Agenten oder Parameter nachtraeglich angepasst");
        return m;
    }
    static String json() { return Json.schreibe(definition()); }

    public static int schreibeDefinition(Path basis) throws Exception {
        Path f = basis.resolve(REL); Files.createDirectories(f.getParent()); Files.writeString(f, json(), StandardCharsets.UTF_8);
        System.out.println(REL + " geschrieben, SHA-256 " + Json.sha256(json())); return 0;
    }

    static boolean dateiOk(Path basis) throws Exception {
        Path f = basis.resolve(REL);
        if (!Files.exists(f)) { System.out.println("ABBRUCH: " + REL + " fehlt (zuerst --s1-versuch4-machbarkeit-v2-definition)."); return false; }
        String h = Json.sha256(Files.readString(f, StandardCharsets.UTF_8));
        if (!h.equals(SV4Def.MACHBAR_V2_SHA)) { System.out.println("ABBRUCH: Pruefsumme von " + REL + " stimmt nicht (nachtraeglich geaendert?): " + h + " statt " + SV4Def.MACHBAR_V2_SHA); return false; }
        return true;
    }

    // ---------------------------------------------------------------- Befehl
    public static int main(Path basis, String[] a) throws Exception {
        int eps = SV4.episoden(); boolean voll = eps == 60000;
        if (voll && !dateiOk(basis)) return 1;
        if (voll) System.out.println("Machbarkeit Versuch 4 (Version 2) SHA-256 " + SV4Def.MACHBAR_V2_SHA + " (" + REL + ", EINGEFROREN vor dem Lauf)");
        Path dir = basis.resolve(SV4.OUT).resolve("machbarkeit").resolve(voll ? "cache" : "cache-test-eps" + eps); Files.createDirectories(dir);
        int max = 8; boolean ohneM3 = false; for (int i = 0; i < a.length; i++) { if (a[i].equals("--max") && i + 1 < a.length) max = Integer.parseInt(a[i + 1]); if (a[i].equals("--ohne-m3")) ohneM3 = true; }
        return lauf(basis, dir, voll, max, ohneM3);
    }

    static int lauf(Path basis, Path dir, boolean voll, int max, boolean ohneM3) throws Exception {
        Map<String, Object> m3 = null;
        if (!ohneM3) {
            List<Object[]> pend = new ArrayList<>();
            for (String b : SV4Machbar.M3_BEDS) for (long s = SV4Machbar.M3_SEED0; s < SV4Machbar.M3_SEED0 + SV4Machbar.M3_NETZE; s++) if (!Files.exists(dir.resolve(b + "-" + s + ".json"))) pend.add(new Object[]{b, s});
            List<Object[]> batch = new ArrayList<>(pend.subList(0, Math.min(max, pend.size())));
            SLive.auftrag(SV4Machbar.M3_BEDS.length * SV4Machbar.M3_NETZE, pend.size() - batch.size());
            boolean v3alt = SLerntor2.v3; ExecutorService ex = Executors.newFixedThreadPool(util.Kerne.n());
            try {
                SLerntor2.v3 = true; List<Future<Map<String, Object>>> fs = new ArrayList<>();
                for (Object[] p : batch) fs.add(ex.submit(() -> SLerntor2.netzCache(basis, dir, (String) p[0], (Long) p[1])));
                for (Future<?> f : fs) f.get();
            } finally { ex.shutdownNow(); SLerntor2.v3 = v3alt; SLive.ende(); }
            System.out.printf("Haeppchen: %d Netze fertig, %d offen%n", batch.size(), pend.size() - batch.size());
            if (pend.size() > batch.size()) return 0;
            m3 = SV4Machbar.m3(dir);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "Machbarkeit Versuch 4, Version 2" + (voll ? "" : " (MINI-LAUF: nur Rauchtest, kein Ergebnis)") + (ohneM3 ? " (ohne M3: nur die Teile ohne Training)" : ""));
        out.put("definition", om("datei", REL, "sha256", SV4Def.MACHBAR_V2_SHA));
        Map<String, Object> a1 = m1a(), b1 = m1b(), m2 = SV4Machbar.m2(), m4 = SV4Machbar.m4();
        boolean ba = (Boolean) a1.get("bestanden"), bb = (Boolean) b1.get("bestanden");
        out.put("M1a", a1); out.put("M1b", b1); out.put("M1entscheidungslogik", befund(ba, bb)); out.put("M2", m2); if (m3 != null) out.put("M3", m3); out.put("M4", m4);
        boolean alle = ba && bb && (Boolean) m2.get("bestanden") && m3 != null && (Boolean) m3.get("bestanden") && (Boolean) m4.get("bestanden");
        boolean ohneM3Ok = ba && bb && (Boolean) m2.get("bestanden") && (Boolean) m4.get("bestanden");
        out.put("alleBestanden", alle);
        StringBuilder sb = new StringBuilder();
        sb.append("Machbarkeit Versuch 4, Version 2").append(voll ? "" : " (Mini-Lauf, Rauchtest)").append('\n');
        sb.append("M1a informationsgerechte Schmerzregel: ").append(ba ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        sb.append("M1b Orakel (Massvalidierung): ").append(bb ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        sb.append("M1 Befund: ").append(befund(ba, bb)).append('\n');
        sb.append("M2 Teil-A-Sonden trennscharf: ").append((Boolean) m2.get("bestanden") ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        sb.append("M3 Lerntor P1: ").append(m3 == null ? "NICHT GERECHNET (laeuft auf dem Mac)" : (Boolean) m3.get("bestanden") ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        sb.append("M4 C'-Unabhaengigkeit synthetisch: ").append((Boolean) m4.get("bestanden") ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        sb.append("Gesamt: ").append(m3 == null ? (ohneM3Ok ? "M1a, M1b, M2, M4 bestanden; M3 offen" : "NICHT BESTANDEN (mindestens ein Teil ohne Training)") : alle ? "BESTANDEN" : "NICHT BESTANDEN").append('\n');
        out.put("text", sb.toString());
        Path o = voll ? basis.resolve(ohneM3 ? ERG_CLOUD : ERG) : dir.resolveSibling(ohneM3 ? "ergebnis-v2-cloud-test.json" : "ergebnis-v2-test.json");
        Files.writeString(o, Json.schreibe(out), StandardCharsets.UTF_8);
        System.out.println(sb); System.out.println("Geschrieben: " + o);
        return 0;
    }
}
