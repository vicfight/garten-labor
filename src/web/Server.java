package web;

import com.sun.net.httpserver.*;
import util.Json;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** Rein lesender Server: nur GET, liest ausschliesslich Dateien unter runs/ und labor/v1.0, labor/v1.1 (ergebnis.json, kriterien.json). */
public final class Server {
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_.-]{1,80}");
    private final Path basis;

    private Server(Path basis) { this.basis = basis; }

    public static HttpServer starte(Path basis, boolean lan, int port) throws IOException {
        InetAddress adr = InetAddress.getByName(lan ? "0.0.0.0" : "127.0.0.1");
        HttpServer s = HttpServer.create(new InetSocketAddress(adr, port), 0);
        Server h = new Server(basis);
        s.createContext("/", h::behandle);
        s.setExecutor(Executors.newFixedThreadPool(4));
        s.start();
        return s;
    }

    private void behandle(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equals(ex.getRequestMethod())) {
                ex.getResponseHeaders().set("Allow", "GET");
                senden(ex, 405, "text/plain; charset=utf-8", "Nur lesender Zugriff (GET).".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String pfad = ex.getRequestURI().getPath();
            Map<String, String> q = query(ex.getRequestURI().getRawQuery());
            if (pfad.equals("/") || pfad.equals("/index.html")) {
                try (InputStream in = Server.class.getResourceAsStream("/web/index.html")) {
                    if (in == null) { fehler(ex, 404, "index.html fehlt"); return; }
                    senden(ex, 200, "text/html; charset=utf-8", in.readAllBytes());
                }
            } else if (pfad.equals("/api/runs")) {
                json(ex, 200, Json.schreibe(laufListe()));
            } else if (pfad.equals("/api/kontroll")) {
                json(ex, 200, besitz.Beispiel.json(basis));
            } else if (pfad.equals("/api/regulation")) {
                json(ex, 200, regulation.RBeispiel.json(basis));
            } else if (pfad.equals("/api/labor")) {
                String j = laborJson(basis);
                if (j == null) fehler(ex, 404, "keine Messergebnisse (run.sh labor --version 1.1)");
                else json(ex, 200, j);
            } else if (pfad.startsWith("/api/run/")) {
                String[] t = pfad.substring("/api/run/".length()).split("/");
                if (t.length != 2 || !ID.matcher(t[0]).matches() || t[0].contains("..")) { fehler(ex, 404, "unbekannt"); return; }
                Path dir = basis.resolve("runs").resolve(t[0]);
                if (t[1].equals("config") && Files.isRegularFile(dir.resolve("config.json")))
                    json(ex, 200, Files.readString(dir.resolve("config.json"), StandardCharsets.UTF_8));
                else if (t[1].equals("steps") && Files.isRegularFile(dir.resolve("log.jsonl"))) {
                    int von = zahl(q.get("from"), 0), bis = zahl(q.get("to"), von + 199);
                    if (von < 0 || bis < von || bis - von > 5000) { fehler(ex, 400, "ungueltiger Bereich"); return; }
                    json(ex, 200, schritte(dir.resolve("log.jsonl"), von, bis));
                } else fehler(ex, 404, "unbekannt");
            } else fehler(ex, 404, "unbekannt");
        } catch (Exception e) {
            fehler(ex, 500, "Fehler: " + e.getClass().getSimpleName());
        }
    }

    /** {"1.0":{"kriterien":..,"ergebnis":..},"1.1":{...}} aus labor/v1.0 und labor/v1.1 (nur diese Dateien); null, wenn nichts vorhanden. */
    public static String laborJson(Path basis) throws IOException {
        StringBuilder sb = new StringBuilder("{");
        boolean any = false;
        for (String v : new String[]{"1.0", "1.1"}) {
            Path d = basis.resolve("labor").resolve("v" + v);
            Path e = d.resolve("ergebnis.json"), k = d.resolve("kriterien.json");
            if (!Files.isRegularFile(e)) continue;
            if (any) sb.append(',');
            sb.append('"').append(v).append("\":{\"ergebnis\":").append(Files.readString(e, StandardCharsets.UTF_8))
              .append(",\"kriterien\":").append(Files.isRegularFile(k) ? Files.readString(k, StandardCharsets.UTF_8) : "null").append('}');
            any = true;
        }
        return any ? sb.append('}').toString() : null;
    }

    private List<Object> laufListe() throws IOException {
        List<Object> l = new ArrayList<>();
        Path runs = basis.resolve("runs");
        if (!Files.isDirectory(runs)) return l;
        List<Path> dirs = new ArrayList<>();
        try (var st = Files.list(runs)) { st.filter(Files::isDirectory).sorted().forEach(dirs::add); }
        for (Path d : dirs) {
            Path c = d.resolve("config.json");
            if (!Files.isRegularFile(c) || !Files.isRegularFile(d.resolve("log.jsonl"))) continue;
            Map<String, Object> m = Json.obj(Json.lies(Files.readString(c, StandardCharsets.UTF_8)));
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("id", m.get("id")); e.put("agent", m.get("agent")); e.put("seed", m.get("seed")); e.put("takte", m.get("takte"));
            e.put("kopplung", Json.obj(m.get("welt")).get("kopplung"));
            l.add(e);
        }
        return l;
    }

    private static String schritte(Path log, int von, int bis) throws IOException {
        StringBuilder sb = new StringBuilder("[");
        try (BufferedReader br = Files.newBufferedReader(log, StandardCharsets.UTF_8)) {
            int i = 0; String z; boolean first = true;
            while ((z = br.readLine()) != null && i <= bis) {
                if (i >= von) { if (!first) sb.append(','); sb.append(z); first = false; }
                i++;
            }
        }
        return sb.append(']').toString();
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String kv : raw.split("&")) {
            int i = kv.indexOf('=');
            if (i > 0) m.put(URLDecoder.decode(kv.substring(0, i), StandardCharsets.UTF_8), URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static int zahl(String s, int def) {
        try { return s == null ? def : Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    private static void json(HttpExchange ex, int code, String s) throws IOException {
        senden(ex, code, "application/json; charset=utf-8", s.getBytes(StandardCharsets.UTF_8));
    }

    private static void fehler(HttpExchange ex, int code, String msg) throws IOException {
        json(ex, code, Json.schreibe(Map.of("fehler", msg)));
    }

    private static void senden(HttpExchange ex, int code, String typ, byte[] b) throws IOException {
        Headers h = ex.getResponseHeaders();
        h.set("Content-Type", typ);
        h.set("Cache-Control", "no-store");
        h.set("X-Content-Type-Options", "nosniff");
        if ("HEAD".equals(ex.getRequestMethod())) { ex.sendResponseHeaders(code, -1); ex.close(); return; }
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
    }
}
