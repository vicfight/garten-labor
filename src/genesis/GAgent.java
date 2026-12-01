package genesis;

import util.Rng;

/** Agent: Basisnetz (Instinkt), schnelles Gedaechtnis M ueber Objekttypen, zwei Ereigniswege (Information g_info, Schmerz g_pain), Reflex/Antrieb. */
public final class GAgent {
    final GGenom gen;
    double gLr; final double gDecay, gPain, gInfo, gReflex;     // wirksame Gene (Knockouts duerfen sie aendern)
    final double c;                                      // Kostenstufe
    final double[] M = new double[GK.NTYP];             // positiv = schlecht
    final Rng rng;
    final double[] h = new double[GK.NH], logit = new double[GK.NOUT];
    final boolean[] fr = new boolean[4];
    boolean allgemein;                                   // nur Analyse: Update wirkt auf X und Y gleich (objektunabhaengige Risikoerinnerung)
    double s;                                            // Schmerzsignal des letzten Takts (Eingang)
    int reflexAktion = -1;                               // vorgemerkter Schritt zurueck
    int antriebRest; int antriebDir;                     // aversiver Antrieb: Richtung zum Ereignisort
    double antriebStaerke;
    double kostenSumme;                                  // gesamte Nutzungskosten (Protokoll)
    int nUpdates, nReflex, nAntrieb;

    GAgent(GGenom g, double lr, double decay, double pain, double info, double reflex, double c, Rng rng) {
        gen = g; gLr = lr; gDecay = decay; gPain = pain; gInfo = info; gReflex = reflex; this.c = c; this.rng = rng;
    }

    static GAgent aus(GGenom g, double c, Rng rng) { return new GAgent(g, g.g[GK.G_LR], g.g[GK.G_DECAY], g.g[GK.G_PAIN], g.g[GK.G_INFO], g.g[GK.G_REFLEX], c, rng); }

    /** Rohe Netzausgaben plus Gedaechtnis- und Antriebsterm (additiv auf die Bewegungsaktionen). */
    void berechne(GWelt w) {
        double[] W = gen.w;
        for (int j = 0; j < GK.NH; j++) h[j] = W[GGenom.O_B1 + j];
        add(W, 0, w.E); add(W, 1, w.V); add(W, 2, s);
        // Sicht 3x3: je Feld Art (leer, X, Y, Wand) als One-hot und ein Fruchtbit
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int k = (dy + 1) * 3 + (dx + 1); int tp = w.typ(w.x + dx, w.y + dy);
            add(W, 3 + 5 * k + (tp == GK.LEER ? 0 : tp == GK.X ? 1 : tp == GK.Y ? 2 : 3), 1.0);
            if (w.hatFrucht(w.x + dx, w.y + dy)) add(W, 3 + 5 * k + 4, 1.0);
        }
        w.fruchtRichtung(fr);
        for (int d = 0; d < 4; d++) if (fr[d]) add(W, 48 + d, 1.0);
        for (int j = 0; j < GK.NH; j++) h[j] = StrictMath.tanh(h[j]);
        for (int a = 0; a < GK.NOUT; a++) {
            double z = W[GGenom.O_B2 + a];
            for (int j = 0; j < GK.NH; j++) z += h[j] * W[GGenom.O_W2 + j * GK.NOUT + a];
            logit[a] = z;
        }
        for (int a = 0; a < 4; a++) {
            int tp = w.typ(w.x + GWelt.DX[a], w.y + GWelt.DY[a]);
            logit[a] -= M[tp];
            if (antriebRest > 0 && a == antriebDir) logit[a] += antriebStaerke;
        }
    }

    private void add(double[] W, int in, double v) { if (v == 0) return; int o = in * GK.NH; for (int j = 0; j < GK.NH; j++) h[j] += v * W[o + j]; }

    /** Aktion waehlen (Softmax-Ziehung). Ein vorgemerkter Reflex hat Vorrang. */
    int waehle(GWelt w) {
        if (reflexAktion >= 0) { int a = reflexAktion; reflexAktion = -1; nReflex++; w.kosten(zahle(GK.K_REFLEX * c)); if (antriebRest > 0) antriebRest--; return a; }
        berechne(w);
        double mx = logit[0]; for (int a = 1; a < GK.NOUT; a++) mx = Math.max(mx, logit[a]);
        double sum = 0; double[] p = new double[GK.NOUT];
        for (int a = 0; a < GK.NOUT; a++) { p[a] = StrictMath.exp(logit[a] - mx); sum += p[a]; }
        double u = rng.nextDouble() * sum, acc = 0; int wahl = GK.NOUT - 1;
        for (int a = 0; a < GK.NOUT; a++) { acc += p[a]; if (u < acc) { wahl = a; break; } }
        if (antriebRest > 0) antriebRest--;
        return wahl;
    }

    double zahle(double k) { kostenSumme += k; return k; }

    /**
     * Nach dem Weltschritt: Zerfall, Ereigniswege, Reflex, Kosten. evExtern = Schmerzereignis vom Zwilling (NaN: eigener Koerper).
     * Ereignis ev = dV / SCHADEN (+1 Schaden, negativ Linderung), nur bei Kontakt mit X oder Y.
     */
    void nachSchritt(GWelt w, double evExtern) {
        for (int i = 0; i < GK.NTYP; i++) M[i] *= (1.0 - gDecay);
        double evOwn = w.beruehrt != 0 ? w.dV / GK.SCHADEN : 0;
        double evPain = Double.isNaN(evExtern) ? evOwn : evExtern;
        double k = 0;
        if (w.beruehrt != 0 && (gInfo * evOwn != 0 || gPain * evPain != 0) && gLr > 0) {
            double dInfo = gLr * gInfo * evOwn, dPain = gLr * gPain * evPain;
            if (allgemein) { M[GK.X] += GK.ALPHA * (dInfo + dPain); M[GK.Y] += GK.ALPHA * (dInfo + dPain); } else M[w.beruehrt] += GK.ALPHA * (dInfo + dPain);
            k += GK.K_UPD * c * (Math.abs(dInfo) + Math.abs(dPain)); nUpdates++;
        }
        s = gPain * evPain;
        if (evPain > 0 && gPain > 0) {
            k += GK.K_PAIN * c * gPain * evPain;
            boolean roll = rng.nextDouble() < gReflex;
            if (roll && (w.x != w.vorX || w.y != w.vorY)) {
                int dx = w.vorX - w.x, dy = w.vorY - w.y;
                for (int a = 0; a < 4; a++) if (GWelt.DX[a] == dx && GWelt.DY[a] == dy) reflexAktion = a;
            }
            double st = gReflex * gPain;
            if (st > 0 && (w.x != w.vorX || w.y != w.vorY)) {
                // Antrieb: kurzzeitig erhoehte Praeferenz, sich vom Ereignisort wegzubewegen (Schritt zurueck auf das vorige Feld), skaliert mit g_reflex * g_pain
                antriebRest = GK.ANTRIEB_TAKTE; antriebStaerke = GK.ANTRIEB * st; antriebDir = -1;
                int bx = w.vorX - w.x, by = w.vorY - w.y;
                for (int a = 0; a < 4; a++) if (GWelt.DX[a] == bx && GWelt.DY[a] == by) antriebDir = a;
                nAntrieb++; k += GK.K_REFLEX * c * st;
            }
        }
        double sm = 0; for (int i = 0; i < GK.NTYP; i++) sm += Math.abs(M[i]);
        k += GK.K_MAINT * c * sm / GK.ALPHA;
        if (k > 0) { zahle(k); w.kosten(k); }
    }
}
