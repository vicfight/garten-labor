package garten;

import lauf.Simulation;
import web.Server;
import welt.Config;

import java.nio.file.Path;

public final class Main {
    private static String arg(String[] a, String name, String def) {
        for (int i = 0; i < a.length - 1; i++) if (a[i].equals(name)) return a[i + 1];
        return def;
    }

    private static boolean flag(String[] a, String name) {
        for (String s : a) if (s.equals(name)) return true;
        return false;
    }

    public static void main(String[] a) throws Exception {
        if (a.length == 0) { hilfe(); System.exit(1); }
        Path basis = Path.of(".");
        switch (a[0]) {
            case "sim" -> {
                Config c = new Config();
                c.kopplung = arg(a, "--kopplung", "lokal");
                if (!c.kopplung.matches("lokal|verteilt|situativ")) throw new IllegalArgumentException("kopplung: lokal|verteilt|situativ");
                String agent = arg(a, "--agent", "regel");
                long seed = Long.parseLong(arg(a, "--seed", "1"));
                int takte = Integer.parseInt(arg(a, "--takte", "500"));
                String id = Simulation.fuehreAus(c, seed, agent, takte, basis.resolve("runs"), arg(a, "--id", null));
                System.out.println("Lauf geschrieben: runs/" + id);
            }
            case "web" -> {
                boolean lan = flag(a, "--lan");
                int port = Integer.parseInt(arg(a, "--port", "8765"));
                Server.starte(basis, lan, port);
                System.out.println("Weltansicht: http://" + (lan ? "0.0.0.0" : "127.0.0.1") + ":" + port + "/  (nur lesend; Strg+C beendet)");
            }
            case "labor" -> {
                String v = arg(a, "--version", "");
                if (v.equals("1.1")) System.exit(labor.Labor11.main(basis));
                System.out.println("Version 1.0 ist archiviert (labor/v1.0/, Commit 41f9642) und wird nicht neu gerechnet. Benutzung: run.sh labor --version 1.1");
                System.exit(1);
            }
            case "export" -> {
                java.nio.file.Path p = web.Export.main(basis);
                System.out.println("Geschrieben: " + p + " (" + java.nio.file.Files.size(p) / 1024 + " KB)");
            }
            case "besitz" -> System.exit(besitz.BesitzMain.main(basis, a));
            case "repro" -> System.exit(regulation.RRepro.main());
            case "regulation" -> System.exit(regulation.RMain.main(basis, a));
            case "selbst" -> System.exit(selbst.SMain.main(basis, a));
            case "genesis" -> System.exit(genesis.GMain.main(basis, a));
            case "kalibrierung" -> System.exit(labor.Kalibrierung.main(basis, Integer.parseInt(arg(a, "--seeds", "100"))));
            case "annahme" -> System.exit(labor.Annahme.main(basis, Integer.parseInt(arg(a, "--seeds", "5"))));
            default -> { hilfe(); System.exit(1); }
        }
    }

    private static void hilfe() {
        System.out.println("""
                Benutzung:
                  run.sh sim --agent zufall|regel --seed N --takte N --kopplung lokal|verteilt|situativ [--id NAME]
                  run.sh web [--lan] [--port N]
                  run.sh labor --version 1.1
                  run.sh kalibrierung [--seeds N]
                  run.sh besitz --entwicklung | --pilot
                  run.sh genesis --g1-machbarkeit | --g1-lauf [--max N] | --g1-auswertung | --g1-definition
                  run.sh export""");
    }
}
