package genesis;

import java.nio.file.Path;

/** Befehle: run.sh genesis --g1-machbarkeit [--max N] | --g1-machbarkeit-unabhaengig | --g1-machbarkeit-unabhaengig-definition | --g1-lauf [--max N] | --g1-auswertung | --g1-definition */
public final class GMain {
    private GMain() {}

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) {
            switch (s) {
                case "--g1-definition": return GDef.schreibe(basis);
                case "--g1-machbarkeit-unabhaengig-definition": return GUnabh.schreibeDefinition(basis);
                case "--g1-machbarkeit-unabhaengig": return GUnabh.main(basis, a);
                case "--g1-machbarkeit": return GMachbar.main(basis, a);
                case "--g1-lauf": return GLauf.main(basis, a);
                case "--g1-auswertung": return GAuswertung.main(basis);
                default: break;
            }
        }
        System.out.println("Benutzung: run.sh genesis --g1-machbarkeit [--max N] | --g1-machbarkeit-unabhaengig | --g1-machbarkeit-unabhaengig-definition | --g1-lauf [--max N] | --g1-auswertung | --g1-definition");
        return 1;
    }
}
