package regulation;

import java.nio.file.Path;

/** Befehle: run.sh regulation --machbar | ... */
public final class RMain {
    private RMain() {}

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) if (s.equals("--machbar")) return RMachbar.main(basis);
        System.out.println("Benutzung: run.sh regulation --machbar");
        return 1;
    }
}
