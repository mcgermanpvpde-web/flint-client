package flint.game;

import java.util.List;

/**
 * Flügel aus Oberarm, Unterarm und einzelnen Federn. Gerechnet wird in der Ebene des rechten Flügels: x nach außen, y nach unten, z nach hinten, 16 = ein Block.
 * Aufbau und Bewegung stammen aus dem Sumi Client (MIT, siehe LICENSE_sumi). Der Launcher rechnet dasselbe, siehe Schwinge.cs.
 */
final class Schwinge {
    /** So lang sind Oberarm und Unterarm. */
    private static final float K = 16 / .9375f, UP = .40f * K, LOW = .56f * K;

    /** Ein Flügel, wie ihn die Datei beschreibt. Jeder Punkt gehört zu einem Glied oder ist eine Mischung aus schon berechneten Punkten (Haut). */
    static final class Bau {
        final int licht; /** Farbbilder in der Sekunde */ final float takt; /** So stark züngelt jede Feder, in Bogenmaß */ final float zuck;
        /** je Glied: Art, Stelle auf dem Arm, Versatz x und y, Winkel zu, Winkel dazu je Öffnung, erster Punkt, letzter Punkt */
        private float[][] glieder = new float[16][]; private int ng;
        private float[] p = new float[600]; private int np;
        private float[][] haut = new float[16][]; private int nh;
        int[] ecken; int[][] farben;

        Bau(int licht, float takt, float zuck) { this.licht = licht; this.takt = takt; this.zuck = zuck; }

        void glied(String[] s) { if (ng == glieder.length) glieder = java.util.Arrays.copyOf(glieder, ng * 2); float[] g = glieder[ng++] = new float[8]; for (int i = 0; i < 6; i++) g[i] = Float.parseFloat(s[i + 1]); g[6] = g[7] = np; }

        void punkte(String[] s) { for (int i = 1; i < s.length; i++) put(Integer.parseInt(s[i]) / 100f); np += (s.length - 1) / 3; glieder[ng - 1][7] = np; }

        private int fill;
        private void put(float f) { if (fill == p.length) p = java.util.Arrays.copyOf(p, fill * 2); p[fill++] = f; }

        /** Je Punkt: vier Nummern mit Anteil, Abstand nach hinten, Bauch */
        void haut(String[] s) {
            for (int i = 1; i < s.length; i += 10) { if (nh == haut.length) haut = java.util.Arrays.copyOf(haut, nh * 2); float[] h = haut[nh++] = new float[11]; for (int k = 0; k < 10; k++) h[k] = Float.parseFloat(s[i + k]); h[10] = np++; for (int k = 0; k < 3; k++) put(0); }
        }

        void fertig(String[] s, List<String[]> bilder) {
            int n = (s.length - 1) / 5; ecken = new int[n * 4]; farben = new int[bilder.size()][n];
            for (int i = 0; i < n; i++) { for (int e = 0; e < 4; e++) ecken[i * 4 + e] = Integer.parseInt(s[1 + i * 5 + e]); int f = Integer.parseInt(s[5 + i * 5]); for (int b = 0; b < farben.length; b++) farben[b][i] = Integer.parseInt(bilder.get(b)[1 + f], 16); }
        }
    }

    float open = .6f;
    private float lift, fold, phase, last, drag;
    private float[] at = new float[0];

    /** tempo waagerecht und steigt in Blöcken je Sekunde */
    void tick(float dt, float tempo, float steigt, boolean air, boolean sneak) {
        if (dt <= 0) return;
        float k = 1 - (float) Math.exp(-8 * dt), rate = .42f, wide = .72f, up = 0;
        if (air) { boolean glide = steigt < -4; rate = glide ? .25f : steigt > .5f ? 2.6f : 1.5f; wide = 1.05f; up = glide ? .35f : .10f; } // in der Luft kräftig, beim Fallen weit offen
        else if (tempo > 4.6f) { wide *= .72f; rate = .9f; }
        if (sneak) wide = Math.min(wide, .25f);
        open += (wide - open) * k * .6f; lift += (up - lift) * k * .6f; fold += ((air ? 1 : .30f) - fold) * k * .7f;
        phase += dt * rate;
        float flap = flap(); drag += ((flap - last) / dt * .10f - drag) * k; last = flap;
    }

    private float flap() { return (float) Math.sin(phase * 2 * Math.PI); }

    /** Drehung des ganzen Flügels um die Hochachse und um die Achse nach hinten, für die rechte Seite im Bogenmaß */
    float swing() { return -(mix(1.25f, .52f, Math.min(1, open)) + .10f * fold * (float) Math.cos(phase * 2 * Math.PI)); }
    float raise() { return -(fold * .62f * flap() + lift); }

    private static float mix(float a, float b, float k) { return a + (b - a) * k; }

    /** Stellt alle Federn und schreibt die Flächen nach m. */
    void stelle(Bau b, float zeit, Stuecke.Mesh m) {
        float o = Math.max(0, Math.min(1.4f, open)), a1 = mix(1.45f, 1.02f, o), a2 = mix(-1.05f, .40f, o) - .25f * fold * Math.max(0, -flap());
        float ex = (float) Math.cos(a1) * UP, ey = -(float) Math.sin(a1) * UP, wx = (float) Math.cos(a2) * LOW, wy = -(float) Math.sin(a2) * LOW, curve = .16f / K * (1 + drag);
        if (at.length < b.np * 3) at = new float[b.np * 3];
        float[] q = at, p = b.p;
        for (int i = 0; i < b.ng; i++) {
            float[] g = b.glieder[i]; int art = (int) g[0]; float s = g[1], x = g[2], y = g[3], a = g[4] + g[5] * o, wide = 1;
            if (art == 0) { x += ex * s; y += ey * s; } // Oberarm
            else if (art == 1) { x += ex + wx * s; y += ey + wy * s; } // Unterarm
            else if (art == 2) { a = 0; wide = mix(.55f, 1, Math.min(1, o)); } // steife Fläche, die sich nur zusammenschiebt
            else if (art == 3) a = a1;
            else { a = a2; x += ex; y += ey; }
            if (b.zuck > 0) a += b.zuck * (float) Math.sin(zeit * 5 + i * 2.4);
            float c = (float) Math.cos(a), d = (float) Math.sin(a);
            for (int k = (int) g[6] * 3, end = (int) g[7] * 3; k < end; k += 3) { float u = x + p[k] * c * wide + p[k + 1] * d; q[k] = u; q[k + 1] = y - p[k] * d + p[k + 1] * c; q[k + 2] = p[k + 2] + curve * u * u; }
        }
        for (int i = 0; i < b.nh; i++) {
            float[] h = b.haut[i]; float x = 0, y = 0; int k = (int) h[10] * 3;
            for (int e = 0; e < 8; e += 2) { int n = (int) h[e] * 3; x += q[n] * h[e + 1]; y += q[n + 1] * h[e + 1]; }
            q[k] = x; q[k + 1] = y; q[k + 2] = h[8] + curve * x * x - h[9] * (.05f + .10f * drag);
        }
        int n = b.ecken.length / 4;
        if (m.rgb.length != n) { m.rgb = new int[n]; m.v = new float[n * 15]; }
        m.n = n; m.licht = b.licht;
        for (int i = 0; i < n; i++) { for (int e = 0; e < 4; e++) System.arraycopy(q, b.ecken[i * 4 + e] * 3, m.v, i * 15 + e * 3, 3); Stuecke.normal(m.v, i * 15); }
        float t = zeit * b.takt; int f = (int) t % b.farben.length, k = (int) ((t - (int) t) * 256);
        int[] von = b.farben[f], zu = b.farben[(f + 1) % b.farben.length];
        if (von == zu) System.arraycopy(von, 0, m.rgb, 0, n);
        else for (int i = 0; i < n; i++) { int c = von[i], d = zu[i]; m.rgb[i] = blend(c, d, k, 16) | blend(c, d, k, 8) | blend(c, d, k, 0); }
    }

    private static int blend(int a, int b, int k, int s) { int x = a >> s & 255, y = b >> s & 255; return x + ((y - x) * k >> 8) << s; }
}
