package selbst;

import java.nio.file.Path;

/** Befehle: run.sh selbst --s1-machbarkeit | --s1-planer | --s1-lerntor [--max N] | --s1-lerntor-v2 [--max N] | --s1-lerntor-v3 [--max N] | --s1-diagnose [--vorteilsnorm] [--gae] [--max N] | --s1-transfer-definition | --s1-transfer */
public final class SMain {
    private SMain() {}

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) if (s.equals("--vorteilsnorm")) System.setProperty("garten.vorteilsnorm", "true");
        for (String s : a) if (s.equals("--gae")) System.setProperty("garten.gae", "true");
        for (String s : a) if (s.equals("--s1-diagnose")) return SDiagnose.main(basis, a);
        for (String s : a) if (s.equals("--s1-machbarkeit")) return SMachbar.main(basis);
        for (String s : a) if (s.equals("--s1-planer")) return SPlanerVergleich.main(basis);
        for (String s : a) if (s.equals("--s1-lerntor")) return SLerntor.main(basis, a);
        for (String s : a) if (s.equals("--s1-lerntor-v2")) return SLerntor2.main(basis, a);
        for (String s : a) if (s.equals("--s1-lerntor-v3")) return SLerntor3.main(basis, a);
        for (String s : a) if (s.equals("--s1-transfer-definition")) return STransfer.schreibeDefinition(basis);
        for (String s : a) if (s.equals("--s1-transfer")) return STransfer.main(basis);
        System.out.println("Benutzung: run.sh selbst --s1-machbarkeit | --s1-planer | --s1-lerntor [--max N] | --s1-lerntor-v2 [--max N] | --s1-lerntor-v3 [--max N] | --s1-diagnose [--vorteilsnorm] [--gae] [--max N] | --s1-transfer-definition | --s1-transfer");
        return 1;
    }
}
