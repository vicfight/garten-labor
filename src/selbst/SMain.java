package selbst;

import java.nio.file.Path;

/** Befehle: run.sh selbst --s1-machbarkeit | --s1-planer */
public final class SMain {
    private SMain() {}

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) if (s.equals("--s1-machbarkeit")) return SMachbar.main(basis);
        for (String s : a) if (s.equals("--s1-planer")) return SPlanerVergleich.main(basis);
        System.out.println("Benutzung: run.sh selbst --s1-machbarkeit | --s1-planer");
        return 1;
    }
}
