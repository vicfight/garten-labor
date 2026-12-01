package tests;

import labor.*;
import lauf.Simulation;
import util.*;
import web.Server;
import welt.*;

import com.sun.net.httpserver.HttpServer;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;

/** Mini-Testrunner: Exit-Code != 0 bei Fehlern. */
public final class Tests {
    static int ok, fehler;

    public static void check(boolean b, String name) {
        if (b) ok++; else { fehler++; System.out.println("FEHLER: " + name); }
    }

    static String hash(Simulation s, int von, int bis) {
        StringBuilder sb = new StringBuilder();
        for (int t = 0; t < bis; t++) { String z = s.schritt(); if (t >= von) sb.append(z).append('\n'); }
        return Json.sha256(sb.toString());
    }

    public static void main(String[] args) throws Exception {
        determinismus();
        snapshot();
        beobachtung();
        json();
        statistik();
        server();
        LaborTests.run(Tests::check);
        besitz.BesitzTests.welt(Tests::check);
        besitz.BesitzTests.agent(Tests::check);
        besitz.BesitzTests.cache(Tests::check);
        regulation.RTests.welt(Tests::check);
        regulation.RTests.kerne(Tests::check);
        regulation.RTests.gedaechtnis(Tests::check);
        regulation.RTests.g1(Tests::check);
        regulation.RTests.g2(Tests::check);
        regulation.RTests.g3(Tests::check);
        regulation.RTests.g4(Tests::check);
        regulation.RTests.g5(Tests::check);
        selbst.STests.alle(Tests::check);
        genesis.GTests.alle(Tests::check);
        System.out.println(fehler == 0 ? "TESTS OK: " + ok + " Pruefungen bestanden, 0 Fehler" : "TESTS FEHLGESCHLAGEN: " + fehler + " Fehler, " + ok + " bestanden");
        System.exit(fehler == 0 ? 0 : 1);
    }

    static void determinismus() {
        for (String ag : new String[]{"zufall", "regel"}) {
            String h1 = hash(new Simulation(new Config(), 5, ag), 0, 500), h2 = hash(new Simulation(new Config(), 5, ag), 0, 500);
            String h3 = hash(new Simulation(new Config(), 6, ag), 0, 500);
            check(h1.equals(h2), "gleicher Seed -> identisches Protokoll (" + ag + ")");
            check(!h1.equals(h3), "anderer Seed -> anderes Protokoll (" + ag + ")");
        }
        for (String kop : new String[]{"lokal", "verteilt", "situativ"}) {
            Config c = new Config(); c.kopplung = kop;
            check(hash(new Simulation(c, 9, "regel"), 0, 300).equals(hash(new Simulation(c, 9, "regel"), 0, 300)), "deterministisch, Kopplung " + kop);
        }
    }

    static void snapshot() {
        for (String ag : new String[]{"zufall", "regel"}) {
            Config c = new Config(); c.kopplung = "situativ"; c.pHinweis = 0.1;
            Simulation voll = new Simulation(c, 3, ag);
            String hVoll = hash(voll, 200, 500);
            Simulation a = new Simulation(c, 3, ag);
            for (int t = 0; t < 200; t++) a.schritt();
            byte[] snap = a.snapshot();
            Simulation b = new Simulation(c, 999, ag); // anderer Seed: Zustand muss voll aus dem Snapshot kommen
            b.wiederherstellen(snap);
            StringBuilder sb = new StringBuilder();
            for (int t = 200; t < 500; t++) sb.append(b.schritt()).append('\n');
            check(hVoll.equals(Json.sha256(sb.toString())), "Snapshot bei Takt 200: Protokoll ab 200 bitgleich (" + ag + ")");
        }
    }

    static void beobachtung() {
        Welt w = new Welt(new Config(), 11);
        float[] o1 = w.beobachte();
        check(o1.length == 5 * 5 * Welt.KAN, "Beobachtung hat 5x5xKanaele Eintraege");
        // verdeckter Bedarf innerhalb derselben Blattstufe darf die Beobachtung nicht aendern
        for (double[] p : w.pflanzen) {
            int st = w.stufe(p[2]);
            p[2] = st == 0 ? 0.1 : st == 1 ? 0.6 : 0.9;
        }
        float[] o2 = w.beobachte();
        for (double[] p : w.pflanzen) p[2] = Math.min(1, p[2] + 0.04 * (w.stufe(p[2]) == 0 ? 1 : 0));
        float[] o3 = w.beobachte();
        check(Arrays.equals(o2, o3), "Bedarf innerhalb der Blattstufe aendert die Beobachtung nicht");
        // Hinweiswirkung (Maske, Restdauer) ist unsichtbar
        Welt a = new Welt(new Config(), 12), b = new Welt(new Config(), 12);
        a.setzeHinweis(1, a.ax, a.ay, 0.5, 0, 20, 1);
        b.setzeHinweis(1, b.ax, b.ay, 0.5, 0, 3, 14);
        check(Arrays.equals(a.beobachte(), b.beobachte()), "Hinweiswirkung (Maske/Dauer) ist nicht beobachtbar");
        // Alles ausserhalb des 5x5-Felds ist unsichtbar
        Config kc = new Config(); kc.nVogel = 0;
        Welt c = new Welt(kc, 13);
        float[] v1 = c.beobachte();
        c.setzeVogel(c.ax + (c.ax + 3 < 16 ? 3 : -3), c.ay);
        check(Arrays.equals(v1, c.beobachte()), "Vogel ausserhalb des Sichtfelds taucht nicht auf");
        c.setzeVogel(c.ax + (c.ax + 2 < 16 ? 2 : -2), c.ay);
        check(!Arrays.equals(v1, c.beobachte()), "Vogel im Sichtfeld taucht auf");
        // Werte liegen in [0,1]
        boolean bereich = true;
        for (float f : o1) bereich &= f >= 0 && f <= 1;
        check(bereich, "Beobachtungswerte in [0,1]");
        // Hinweisreiz sichtbar nur, solange sicht > 0
        Welt d = new Welt(new Config(), 14);
        d.setzeHinweis(2, d.ax, d.ay, 0.7, 1, 20, 4);
        check(d.beobachte()[(2 * 5 + 2) * Welt.KAN + 6 + 2] > 0.69f, "Hinweisreiz sichtbar in seiner Sichtphase");
        d.schritt(Welt.WARTEN);
        check(d.beobachte()[(2 * 5 + 2) * Welt.KAN + 6 + 2] == 0f, "Hinweisreiz danach nicht mehr sichtbar, Wirkung laeuft weiter");
    }

    static void json() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("a", 1); m.put("b", new double[]{1.5, 2}); m.put("c", "x\"y\n"); m.put("d", null); m.put("e", List.of(true, false));
        Object o = Json.lies(Json.schreibe(m));
        check(Json.schreibe(o).equals("{\"a\":1,\"b\":[1.5,2.0],\"c\":\"x\\\"y\\n\",\"d\":null,\"e\":[true,false]}"), "JSON Rundlauf");
        Rng r = new Rng(77);
        r.nextLong();
        float[] f = new float[3];
        r.inFloats(f, 0);
        Rng r2 = new Rng(0);
        r2.ausFloats(f, 0);
        check(r.zustand() == r2.zustand(), "RNG-Zustand verlustfrei in floats");
        check(Json.sha256("abc").equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"), "SHA-256 Testvektor");
    }

    static void statistik() {
        check(Stats.vk(5, 0) == 1.0, "VK 5/0 = 1");
        check(Math.abs(Stats.vk(5, 1) - 4.0 / 6.0) < 1e-12, "VK 5/1 = 4/6");
        check(Stats.vk(3, 3) == 0.0, "VK 3/3 = 0");
        check(Stats.vk(2, 0) == null && Stats.vk(1, 1) == null && Stats.vk(0, 0) == null, "VK ungueltig bei Breite Gewinner < 3");
        check(Stats.vk(3, 5) != null && Stats.vk(3, 5) < 0, "VK kann negativ sein, wenn gueltig");
        double[] x = new double[30], y = new double[30];
        Arrays.fill(x, 1);
        check(Stats.permutationsP(x, y, new Rng(1), 1000) < 0.01, "Permutationstest: klarer Unterschied signifikant");
        double[] g = new double[30], h = new double[30];
        for (int i = 0; i < 30; i++) { g[i] = i % 2; h[i] = i % 2; }
        check(Stats.permutationsP(g, h, new Rng(1), 1000) > 0.2, "Permutationstest: kein Unterschied nicht signifikant");
    }

    static void server() throws Exception {
        Path tmp = Files.createTempDirectory("garten-test");
        String id = Simulation.fuehreAus(new Config(), 1, "regel", 30, tmp.resolve("runs"), "testlauf");
        Files.createDirectories(tmp.resolve("labor"));
        Files.createDirectories(tmp.resolve("labor/v1.1"));
        Files.writeString(tmp.resolve("labor/v1.1/ergebnis.json"), "{\"systeme\":[]}");
        HttpServer s = Server.starte(tmp, false, 0);
        try {
            check(s.getAddress().getAddress().isLoopbackAddress(), "Server bindet standardmaessig nur an 127.0.0.1");
            HttpClient cl = HttpClient.newBuilder().proxy(ProxySelector.of(null)).build();
            String base = "http://127.0.0.1:" + s.getAddress().getPort();
            for (String m : new String[]{"POST", "PUT", "DELETE", "PATCH", "OPTIONS"}) {
                HttpResponse<String> r = cl.send(HttpRequest.newBuilder(URI.create(base + "/api/runs")).method(m, HttpRequest.BodyPublishers.ofString("x")).build(), HttpResponse.BodyHandlers.ofString());
                check(r.statusCode() == 405, "Methode " + m + " -> 405 (war " + r.statusCode() + ")");
            }
            HttpResponse<String> hd = cl.send(HttpRequest.newBuilder(URI.create(base + "/")).method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
            check(hd.statusCode() == 405, "Methode HEAD -> 405");
            HttpResponse<String> g = cl.send(HttpRequest.newBuilder(URI.create(base + "/")).build(), HttpResponse.BodyHandlers.ofString());
            check(g.statusCode() == 200 && g.body().contains("Stufe A") && g.body().contains("keine Aussage"), "GET / liefert Seite mit Etikett und Fusszeile");
            g = cl.send(HttpRequest.newBuilder(URI.create(base + "/api/runs")).build(), HttpResponse.BodyHandlers.ofString());
            check(g.statusCode() == 200 && g.body().contains(id), "GET /api/runs listet den Lauf");
            g = cl.send(HttpRequest.newBuilder(URI.create(base + "/api/run/" + id + "/config")).build(), HttpResponse.BodyHandlers.ofString());
            check(g.statusCode() == 200 && g.body().contains("sha256"), "GET config");
            g = cl.send(HttpRequest.newBuilder(URI.create(base + "/api/run/" + id + "/steps?from=5&to=9")).build(), HttpResponse.BodyHandlers.ofString());
            check(g.statusCode() == 200 && Json.liste(Json.lies(g.body())).size() == 5, "GET steps from/to liefert 5 Takte");
            g = cl.send(HttpRequest.newBuilder(URI.create(base + "/api/run/..%2F..%2Fetc/config")).build(), HttpResponse.BodyHandlers.ofString());
            check(g.statusCode() == 404, "Pfadausbruch -> 404");
            g = cl.send(HttpRequest.newBuilder(URI.create(base + "/api/labor")).build(), HttpResponse.BodyHandlers.ofString());
            check(g.statusCode() == 200, "GET /api/labor");
        } finally { s.stop(0); }
        check(!Server.class.getDeclaredMethods().toString().isEmpty(), "Server-Klasse vorhanden");
    }
}
