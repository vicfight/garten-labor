package besitz;

import besitz.BesitzWelt.Bed;
import util.Json;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Befehle: run.sh besitz --entwicklung | --messung */
public final class BesitzMain {
    private BesitzMain() {}

    static String arg(String[] a, String name, String def) {
        for (int i = 0; i < a.length - 1; i++) if (a[i].equals(name)) return a[i + 1];
        return def;
    }

    public static int main(Path basis, String[] a) throws Exception {
        for (String s : a) {
            if (s.equals("--v2")) return Machbar.main(basis, a);
            if (s.equals("--entwicklung")) return Entwicklung.main(basis, a);
            if (s.equals("--pilot")) return Pilot.main(basis, a);
        }
        System.out.println("Benutzung: run.sh besitz --entwicklung [--bedingung B] [--episoden N] | --pilot [--netze N] [--episoden N]");
        return 1;
    }

    static <T> List<T> parallel(int n, int kerne, java.util.function.IntFunction<T> f) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(kerne);
        try {
            List<Future<T>> fs = new ArrayList<>();
            for (int i = 0; i < n; i++) { final int k = i; fs.add(ex.submit(() -> f.apply(k))); }
            List<T> r = new ArrayList<>();
            for (Future<T> fu : fs) r.add(fu.get());
            return r;
        } finally { ex.shutdown(); }
    }
}
