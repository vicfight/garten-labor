package selbst;

import java.nio.file.Path;

/** Versuch 3c: Lerntor v3 = Lerntor v2 (gestufter Lehrplan 3 x 20000, A-P0/B-P0, gleiches Tor) mit GAE(lambda 0,9), Seeds 8040-8043, Cache selbst/s1/lerntor-v3/cache/, Ergebnis selbst/s1/lerntor-v3.json. */
public final class SLerntor3 {
    private SLerntor3() {}
    public static int main(Path basis, String[] a) throws Exception { SLerntor2.v3 = true; return SLerntor2.main(basis, a); }
}
