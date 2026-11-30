package web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Erzeugt EINE in sich geschlossene HTML-Datei (Ansicht + eingebettete Daten, keine externen Ressourcen). */
public final class Export {
    private Export() {}

    public static final int MAX_TAKTE = 500;

    static String sicher(String json) { return json.replace("</", "<\\/").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029"); }

    public static Path main(Path basis) throws IOException {
        String html;
        try (InputStream in = Export.class.getResourceAsStream("/web/index.html")) { html = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        StringBuilder d = new StringBuilder("{\"runs\":[");
        Path runs = basis.resolve("runs");
        boolean first = true;
        if (Files.isDirectory(runs)) {
            List<Path> dirs = new ArrayList<>();
            try (var st = Files.list(runs)) { st.filter(Files::isDirectory).sorted().forEach(dirs::add); }
            for (Path r : dirs) {
                Path c = r.resolve("config.json"), l = r.resolve("log.jsonl");
                if (!Files.isRegularFile(c) || !Files.isRegularFile(l)) continue;
                Map<String, Object> cfg = util.Json.obj(util.Json.lies(Files.readString(c, StandardCharsets.UTF_8)));
                List<String> zeilen = Files.readAllLines(l, StandardCharsets.UTF_8);
                int n = Math.min(zeilen.size(), MAX_TAKTE);
                String config = Files.readString(c, StandardCharsets.UTF_8).trim();
                if (n < ((Number) cfg.get("takte")).intValue()) config = config.replaceFirst("\"takte\":\\s*\\d+", "\"takte\":" + n);
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("id", cfg.get("id")); meta.put("agent", cfg.get("agent")); meta.put("seed", cfg.get("seed")); meta.put("takte", n);
                meta.put("kopplung", util.Json.obj(cfg.get("welt")).get("kopplung"));
                if (!first) d.append(',');
                first = false;
                d.append("{\"meta\":").append(util.Json.schreibe(meta)).append(",\"config\":").append(config).append(",\"steps\":[").append(String.join(",", zeilen.subList(0, n))).append("]}");
            }
        }
        d.append("],\"labor\":");
        String lab = Server.laborJson(basis);
        d.append(lab == null ? "{}" : lab).append(",\"kontroll\":").append(besitz.Beispiel.json(basis)).append(",\"regulation\":").append(regulation.RBeispiel.json(basis)).append('}');
        String tag = "<script>window.GARTEN_DATA=" + sicher(d.toString()) + ";</script>\n";
        int i = html.indexOf("<script>\n\"use strict\";");
        if (i < 0) throw new IllegalStateException("Skript-Marke in index.html nicht gefunden");
        html = html.substring(0, i) + tag + html.substring(i);
        html = html.replace("<title>Der Garten – Experiment 01</title>", "<title>Der Garten – Experiment 01</title>\n<!-- Eigenständige Datei: alle Daten eingebettet, kein Server, keine externen Ressourcen. -->");
        Path out = basis.resolve("export/garten-experiment01.html");
        Files.createDirectories(out.getParent());
        Files.writeString(out, html, StandardCharsets.UTF_8);
        return out;
    }
}
