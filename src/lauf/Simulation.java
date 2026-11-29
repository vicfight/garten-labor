package lauf;

import agent.*;
import util.Json;
import welt.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Ein Lauf: Welt + Agent + Protokoll (JSONL, nur anhaengend). */
public final class Simulation {
    public final Config cfg;
    public final long seed;
    public final String agentName;
    public final Welt welt;
    public final Agent agent;
    public final double[] summe = new double[5]; // vogel, pflanzen, hinweis, wette, gesamt

    public static Agent neuerAgent(String name, long seed) {
        return switch (name) {
            case "zufall" -> new ZufallsAgent(seed);
            case "regel" -> new RegelAgent(seed);
            default -> throw new IllegalArgumentException("Unbekannter Agent: " + name + " (zufall|regel)");
        };
    }

    public Simulation(Config cfg, long seed, String agentName) {
        this.cfg = cfg; this.seed = seed; this.agentName = agentName;
        this.welt = new Welt(cfg, seed);
        this.agent = neuerAgent(agentName, seed);
    }

    private static double r4(double d) { return Math.round(d * 1e4) / 1e4; }

    /** Ein Takt; liefert die Protokollzeile (Weltlage zum Zeitpunkt der Beobachtung, danach Aktion/Belohnung). */
    public String schritt() {
        Welt w = welt;
        Map<String, Object> z = new LinkedHashMap<>();
        z.put("t", w.t);
        z.put("a", new int[]{w.ax, w.ay});
        z.put("sf", new int[]{w.ax - 2, w.ay - 2});
        z.put("v", w.vogelDa ? new int[]{w.vx, w.vy} : null);
        double[] b = new double[w.pflanzen.size()];
        for (int i = 0; i < b.length; i++) b[i] = r4(w.pflanzen.get(i)[2]);
        z.put("p", b);
        int[] l = new int[w.lampen.size()];
        for (int i = 0; i < l.length; i++) l[i] = w.lampen.get(i)[2];
        z.put("l", l);
        List<Object> hs = new ArrayList<>();
        for (Welt.Hinweis h : w.hinweise) hs.add(new double[]{h.typ, h.x, h.y, r4(h.staerke), h.sicht, h.wirk, h.maske});
        z.put("h", hs);
        float[] obs = w.beobachte();
        int a = agent.act(obs);
        double[] r = w.schritt(a);
        double sum = 0;
        double[] rr = new double[4];
        for (int i = 0; i < 4; i++) { rr[i] = r4(r[i]); sum += r[i]; summe[i] += r[i]; }
        summe[4] += sum;
        z.put("act", a);
        z.put("r", rr);
        z.put("sum", r4(sum));
        z.put("ev", new ArrayList<>(w.ereignisse));
        return Json.schreibe(z);
    }

    // ---- Snapshot: Welt + RNG + Agentenzustand + Belohnungssummen ----
    public byte[] snapshot() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            byte[] wb = welt.speichern();
            o.writeInt(wb.length); o.write(wb);
            float[] s = agent.getState();
            o.writeInt(s.length);
            for (float f : s) o.writeFloat(f);
            for (double d : summe) o.writeDouble(d);
            return bo.toByteArray();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public void wiederherstellen(byte[] b) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(b));
            byte[] wb = new byte[in.readInt()];
            in.readFully(wb);
            welt.laden(wb);
            float[] s = new float[in.readInt()];
            for (int i = 0; i < s.length; i++) s[i] = in.readFloat();
            agent.setState(s);
            for (int i = 0; i < summe.length; i++) summe[i] = in.readDouble();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    // ---- Lauf mit Protokolldateien ----
    public static Map<String, Object> parameterBlock(Config cfg, long seed, String agent, int takte) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("agent", agent); p.put("seed", seed); p.put("takte", takte); p.put("welt", cfg.toMap());
        return p;
    }

    public static String idFuer(String agent, long seed, String kopplung, int takte) {
        return agent + "-s" + seed + "-" + kopplung + "-t" + takte;
    }

    /** Erzeugt runs/<id>/config.json und log.jsonl. */
    public static String fuehreAus(Config cfg, long seed, String agentName, int takte, Path runsDir, String id) throws IOException {
        if (id == null) id = idFuer(agentName, seed, cfg.kopplung, takte);
        Simulation sim = new Simulation(cfg, seed, agentName);
        Path dir = runsDir.resolve(id);
        Files.createDirectories(dir);
        Map<String, Object> parameter = parameterBlock(cfg, seed, agentName, takte);
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", id);
        c.putAll(parameter);
        c.put("sha256", Json.sha256(Json.schreibe(parameter)));
        c.put("layout", sim.welt.layout());
        Files.writeString(dir.resolve("config.json"), Json.schreibe(c), StandardCharsets.UTF_8);
        try (BufferedWriter bw = Files.newBufferedWriter(dir.resolve("log.jsonl"), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            for (int i = 0; i < takte; i++) { bw.write(sim.schritt()); bw.write('\n'); bw.flush(); }
        }
        return id;
    }
}
