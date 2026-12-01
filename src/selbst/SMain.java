package selbst;

import java.nio.file.Path;

/** Befehle: run.sh selbst --s1-machbarkeit | --s1-planer | --s1-lerntor [--max N] | --s1-lerntor-v2 [--max N] | --s1-lerntor-v3 [--max N] | --s1-diagnose [--vorteilsnorm] [--gae] [--max N] | --s1-transfer-definition | --s1-transfer | --s1-transfer-definition-v2 | --s1-pilot-a-kriterien | --s1-pilot-a [--max N] | --s1-pilot-a-auswertung | --s1-explorativ-x1x2-definition | --s1-explorativ-x1x2 [--max N] | --s1-versuch4-kriterien | --s1-versuch4-machbarkeit-definition | --s1-versuch4-machbarkeit [--max N] | --s1-versuch4 [--max N] | --s1-versuch4-auswertung */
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
        for (String s : a) if (s.equals("--s1-transfer-definition-v2")) return SPilotDef.schreibeTransferV2(basis);
        for (String s : a) if (s.equals("--s1-pilot-a-kriterien")) return SPilotDef.schreibeKriterien(basis);
        for (String s : a) if (s.equals("--s1-pilot-a")) return SPilotA.main(basis, a);
        for (String s : a) if (s.equals("--s1-pilot-a-auswertung")) return SPilotAuswertung.main(basis);
        for (String s : a) if (s.equals("--s1-explorativ-x1x2-definition")) return SExplorativ.schreibeDefinition(basis);
        for (String s : a) if (s.equals("--s1-explorativ-x1x2")) return SExplorativ.main(basis, a);
        for (String s : a) if (s.equals("--s1-versuch4-kriterien")) return SV4Def.schreibeKriterien(basis);
        for (String s : a) if (s.equals("--s1-versuch4-machbarkeit-definition")) return SV4Machbar.schreibeDefinition(basis);
        for (String s : a) if (s.equals("--s1-versuch4-machbarkeit-v2-definition")) return SV4Machbar2.schreibeDefinition(basis);
        for (String s : a) if (s.equals("--s1-versuch4-machbarkeit-m1v1")) return SV4Machbar2.m1v1(basis);
        for (String s : a) if (s.equals("--s1-versuch4-machbarkeit")) { for (String t : a) if (t.equals("--machbarkeit-v1")) return SV4Machbar.main(basis, a); return SV4Machbar2.main(basis, a); }
        for (String s : a) if (s.equals("--s1-versuch4-auswertung")) return SV4Auswertung.main(basis);
        for (String s : a) if (s.equals("--s1-versuch4")) return SV4.main(basis, a);
        System.out.println("Benutzung: run.sh selbst --s1-machbarkeit | --s1-planer | --s1-lerntor [--max N] | --s1-lerntor-v2 [--max N] | --s1-lerntor-v3 [--max N] | --s1-diagnose [--vorteilsnorm] [--gae] [--max N] | --s1-transfer-definition | --s1-transfer | --s1-transfer-definition-v2 | --s1-pilot-a-kriterien | --s1-pilot-a [--max N] | --s1-pilot-a-auswertung | --s1-explorativ-x1x2-definition | --s1-explorativ-x1x2 [--max N] | --s1-versuch4-kriterien | --s1-versuch4-machbarkeit-definition | --s1-versuch4-machbarkeit [--max N] | --s1-versuch4 [--max N] | --s1-versuch4-auswertung");
        return 1;
    }
}
