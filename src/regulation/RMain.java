package regulation;

import java.nio.file.Path;

/** Befehle: run.sh regulation --machbar | ... */
public final class RMain {
    private RMain() {}

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) if (s.equals("--machbar")) return RMachbar.main(basis);
        for (String s : a) if (s.equals("--konstanten")) {
            java.util.Map<String, Object> k = RPilot.konstanten(new RAgent.Lern());
            k.put("entwicklung", "Seeds 4010-4019 nur fuer Belohnung/Lernparameter und Weltkonstanten (Regelagent, Planer, Evaluationsseeds 800000+); BONUS aus Regelagent-Vergleich Schaerfe 0,9 vs 0,5; latente Schaerfe an Regelagent-Statistik angepasst; Sockel = 10 % der typischen Empfindlichkeit eines untrainierten Netzes");
            java.nio.file.Files.createDirectories(basis.resolve("regulation/v2"));
            java.nio.file.Files.writeString(basis.resolve("regulation/v2/konstanten.json"), util.Json.schreibe(k)); return 0;
        }
        for (String s : a) if (s.equals("--g-lerntor") || s.equals("--g-pilot") || s.equals("--g-pilot-auswerten")) return RPilotG.main(basis, a);
        for (String s : a) if (s.equals("--g-machbarkeit")) return RMachbarG.main(basis);
        for (String s : a) if (s.equals("--v6-machbarkeit")) { return RMachbar6.main(basis); }
        for (String s : a) if (s.equals("--v6-pilot") || s.equals("--v6-pilot-auswerten")) return RPilot6.main(basis, a);
        for (String s : a) if (s.equals("--v5-pilot") || s.equals("--v5-pilot-auswerten")) return RPilot5.main(basis, a);
        for (String s : a) if (s.equals("--v5-lerntor") || s.equals("--v5-lerntor-auswerten")) return RV5.main(basis, a);
        for (String s : a) if (s.equals("--machbar5")) return RMachbar5.main(basis);
        for (String s : a) if (s.equals("--machbar4")) return RMachbar4.main(basis);
        for (String s : a) if (s.equals("--v3")) return RV3.main(basis, a);
        for (String s : a) if (s.equals("--pilot")) return RPilot.main(basis, a);
        for (String s : a) if (s.equals("--entwicklung")) return RDev.main(a);
        System.out.println("Benutzung: run.sh regulation --machbar");
        return 1;
    }
}
