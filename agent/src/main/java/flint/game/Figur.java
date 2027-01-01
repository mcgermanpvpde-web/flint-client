package flint.game;

import java.util.Arrays;

/**
 * Zeichnet eine Minecraft-Figur mit Skin, Haltung und Kleidung in ein Bild, ganz ohne Minecraft und OpenGL, deshalb sieht sie in jeder Version gleich aus.
 * Einheiten und Richtungen wie im Spielermodell: 16 sind ein Block, y zeigt nach unten, vorn ist -z, die rechte Hand hat negatives x, die Füße stehen auf y = 24.
 * Es gibt keine Fluchtpunkte, darum ist jede Fläche auf dem Bild ein Parallelogramm und lässt sich Punkt für Punkt zurückrechnen. Der vorderste Punkt gewinnt.
 */
final class Figur {
    /** 64 × 64 Punkte ARGB */
    static final class Skin {
        final int[] px; final boolean schmal;
        Skin(int[] px, boolean schmal) { this.px = px; this.schmal = schmal; }
    }

    /** Je Teil: Quader und Platz im Skin für beide Schichten. Die Arme sind hier die breiten. */
    private static final int[][] TEILE = {{-4, -8, -4, 8, 8, 8, 0, 0, 32, 0}, {-4, 0, -2, 8, 12, 4, 16, 16, 16, 32}, {-3, -2, -2, 4, 12, 4, 40, 16, 40, 32}, {-1, -2, -2, 4, 12, 4, 32, 48, 48, 48}, {-2, 0, -2, 4, 12, 4, 0, 16, 0, 32}, {-2, 0, -2, 4, 12, 4, 16, 48, 0, 48}};
    private static final int RECHTS = 2, LINKS = 3;

    final Canvas bild;
    private final int w, h;
    private final float[] tiefe;
    /** Kamera: erst drehen, dann auf den Bildschirm. Spaltenweise wie alle Matrizen hier. */
    private float[] kamera = EINS;
    /** Kästchen um alles, was bisher gezeichnet wurde */
    private float links, oben, rechts, unten;
    private boolean messen;
    static final float[] EINS = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    Figur(int w, int h) { bild = new Canvas(w, h); this.w = bild.w; this.h = bild.h; tiefe = new float[bild.px.length]; }

    /** So viele Bildpunkte je Schriftpixel lohnen sich bei dieser Vergrößerung. Auf 4K wird gröber gerechnet, sonst kostet es zu viel Zeit. */
    static int fein(int u) { return u < 6 ? u : u % 2 == 0 ? u / 2 : u % 3 == 0 ? u / 3 : 5; }

    /**
     * Fängt ein neues Bild an. drehung: 0 zeigt die Figur von vorn, 180 von hinten, neigung &gt; 0 schaut von oben, beides in Grad.
     * mass = Bildpunkte je Einheit. Der Punkt (0, hoehe, 0) des Modells landet bei (x, y).
     */
    void neu(float drehung, float neigung, float mass, float x, float y, float hoehe) {
        Arrays.fill(bild.px, 0); Arrays.fill(tiefe, 1e9f);
        kamera = blick(drehung, neigung, mass, x, y, hoehe);
    }

    private static float[] blick(float drehung, float neigung, float mass, float x, float y, float hoehe) {
        float[] m = mal(dreh(0, rad(neigung)), dreh(1, rad(drehung)));
        for (int i = 0; i < 12; i++) m[i] *= mass;
        m[12] = x - m[4] * hoehe; m[13] = y - m[5] * hoehe; m[14] = -m[6] * hoehe;
        return m;
    }

    /** Wie neu, aber so groß und so verschoben, dass alles aus was genau in die Fläche mit diesem Rand passt. */
    void passend(float drehung, float neigung, float rand, java.util.function.Consumer<Figur> was) {
        kamera = blick(drehung, neigung, 1, 0, 0, 0); links = oben = 1e9f; rechts = unten = -1e9f;
        messen = true; was.accept(this); messen = false;
        float b = rechts - links, t = unten - oben;
        if (b <= 0 || t <= 0) { Arrays.fill(bild.px, 0); return; }
        float mass = Math.min((w - 2 * rand) / b, (h - 2 * rand) / t);
        neu(drehung, neigung, mass, w / 2f - (links + rechts) / 2 * mass, h / 2f - (oben + unten) / 2 * mass, 0);
        was.accept(this);
    }

    // ---- Körper ----

    /** Zeichnet den Körper. haltung wie Emotes.pose, staerke blendet von der ruhigen Haltung dorthin über. */
    void koerper(Skin s, float[][] haltung, float staerke) { for (int i = 0; i < 6; i++) teil(s, i, lage(i, haltung, staerke)); }

    /** Lage eines Körperteils: 0 Kopf, 1 Rumpf, 2 rechter Arm, 3 linker Arm, 4 rechtes Bein, 5 linkes Bein */
    static float[] lage(int teil, float[][] haltung, float staerke) {
        float[] v = new float[6], p = Emotes.PIVOT[teil];
        Emotes.place(teil, new float[] {0, 0, 0, p[0], p[1], p[2]}, haltung, staerke, false, v);
        return mal(mal(mal(schieb(EINS, v[3], v[4], v[5]), dreh(2, v[2])), dreh(1, v[1])), dreh(0, v[0]));
    }

    void teil(Skin s, int i, float[] m) {
        int[] t = TEILE[i]; boolean arm = i == RECHTS || i == LINKS, schmal = arm && s.schmal;
        float[] q = {t[0] + (schmal && i == RECHTS ? 1 : 0), t[1], t[2], schmal ? 3 : t[3], t[4], t[5]};
        quader(s.px, q, 0, t[6], t[7], m, false);
        quader(s.px, q, i == 0 ? .5f : .25f, t[8], t[9], m, true);
    }

    /** Ein Quader mit Minecrafts Aufteilung im Skin. Die obere Schicht hat Löcher, durch die man ihre Rückseiten sieht. */
    private void quader(int[] px, float[] q, float dick, int u, int v, float[] m, boolean schicht) {
        int b = (int) q[3], hoch = (int) q[4], t = (int) q[5];
        float x0 = q[0] - dick, y0 = q[1] - dick, z0 = q[2] - dick, x1 = q[0] + b + dick, y1 = q[1] + hoch + dick, z1 = q[2] + t + dick, B = x1 - x0, H = y1 - y0, T = z1 - z0;
        skin(px, m, x0, y0, z0, B, 0, 0, 0, H, 0, 0, 0, -1, u + t, v + t, b, hoch, schicht); // vorn
        skin(px, m, x1, y0, z1, -B, 0, 0, 0, H, 0, 0, 0, 1, u + t + b + t, v + t, b, hoch, schicht); // hinten
        skin(px, m, x0, y0, z1, 0, 0, -T, 0, H, 0, -1, 0, 0, u, v + t, t, hoch, schicht); // rechte Hand
        skin(px, m, x1, y0, z0, 0, 0, T, 0, H, 0, 1, 0, 0, u + t + b, v + t, t, hoch, schicht);
        skin(px, m, x0, y0, z1, B, 0, 0, 0, 0, -T, 0, -1, 0, u + t, v, b, t, schicht); // oben
        skin(px, m, x0, y1, z1, B, 0, 0, 0, 0, -T, 0, 1, 0, u + t + b, v, b, t, schicht);
    }

    private final float[] e = new float[12];

    private void skin(int[] px, float[] m, float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz, float nx, float ny, float nz, int u, int v, int b, int t, boolean schicht) {
        float[] k = mal(kamera, m);
        punkt(k, x, y, z, 0); punkt(k, x + ax, y + ay, z + az, 3); punkt(k, x + bx, y + by, z + bz, 6); richtung(k, nx, ny, nz);
        if (!schicht && e[11] >= 0) return; // zeigt weg
        male(px, u, v, b, t, 0, licht(), 2);
    }

    // ---- Kleidung ----

    /** Einfarbige Flächen: je 15 Zahlen sind vier Ecken und die Richtung nach außen, dazu eine Farbe. */
    void flaechen(float[] v, int[] rgb, int n, float[] m) {
        float[] k = mal(kamera, m);
        for (int i = 0, q = 0; i < n; i++, q += 15) {
            richtung(k, v[q + 12], v[q + 13], v[q + 14]);
            if (e[11] > 0) { e[9] = -e[9]; e[10] = -e[10]; } // Federn haben nur eine Fläche, man sieht sie von beiden Seiten
            float hell = licht(), schief = 0;
            for (int a = q; a < q + 3; a++) schief += Math.abs(v[a + 3] + v[a + 9] - v[a] - v[a + 6]);
            punkt(k, v[q], v[q + 1], v[q + 2], 0); punkt(k, v[q + 3], v[q + 4], v[q + 5], 3); punkt(k, v[q + 9], v[q + 10], v[q + 11], 6);
            if (schief < .02f) { male(null, 0, 0, 0, 0, rgb[i], hell, 2); continue; }
            punkt(k, v[q + 6], v[q + 7], v[q + 8], 6); male(null, 0, 0, 0, 0, rgb[i], hell, 1); // kein Parallelogramm: zwei Dreiecke
            punkt(k, v[q + 9], v[q + 10], v[q + 11], 3); male(null, 0, 0, 0, 0, rgb[i], hell, 1);
        }
    }

    // ---- Rechnen und Malen ----

    private void punkt(float[] k, float x, float y, float z, int at) {
        for (int r = 0; r < 3; r++) e[at + r] = k[r] * x + k[4 + r] * y + k[8 + r] * z + k[12 + r];
    }

    private void richtung(float[] k, float x, float y, float z) {
        float l = 0;
        for (int r = 0; r < 3; r++) { e[9 + r] = k[r] * x + k[4 + r] * y + k[8 + r] * z; l += e[9 + r] * e[9 + r]; }
        l = (float) Math.sqrt(l);
        for (int r = 9; r < 12; r++) e[r] /= l;
    }

    /** Licht von vorn oben links */
    private float licht() { float nz = -Math.abs(e[11]); return Math.max(.42f, Math.min(1.08f, .66f - .32f * e[10] - .28f * nz - .1f * e[9])); }

    /** Die Ecken 0, 3 und 6 spannen die Fläche auf, summe = 1 malt nur das Dreieck zwischen ihnen. px = null malt rgb, sonst den Ausschnitt aus dem Skin. */
    private void male(int[] px, int u, int v, int b, int t, int rgb, float hell, int summe) {
        float x0 = e[0], y0 = e[1], z0 = e[2], ax = e[3] - x0, ay = e[4] - y0, az = e[5] - z0, bx = e[6] - x0, by = e[7] - y0, bz = e[8] - z0;
        float cx = summe == 1 ? 0 : ax + bx, cy = summe == 1 ? 0 : ay + by;
        float minX = x0 + Math.min(Math.min(0, cx), Math.min(ax, bx)), maxX = x0 + Math.max(Math.max(0, cx), Math.max(ax, bx)), minY = y0 + Math.min(Math.min(0, cy), Math.min(ay, by)), maxY = y0 + Math.max(Math.max(0, cy), Math.max(ay, by));
        if (messen) { links = Math.min(links, minX); rechts = Math.max(rechts, maxX); oben = Math.min(oben, minY); unten = Math.max(unten, maxY); return; }
        float det = ax * by - ay * bx;
        if (Math.abs(det) < 1e-5f) return; // genau von der Seite
        int px0 = Math.max(0, (int) Math.ceil(minX - .5f)), px1 = Math.min(w - 1, (int) Math.floor(maxX - .5f)), py0 = Math.max(0, (int) Math.ceil(minY - .5f)), py1 = Math.min(h - 1, (int) Math.floor(maxY - .5f));
        float ux = by / det, uy = -bx / det, vx = -ay / det, vy = ax / det, eps = 1e-3f;
        int fest = px == null ? farbe(rgb, hell) : 0;
        for (int y = py0; y <= py1; y++) {
            float dx = px0 + .5f - x0, dy = y + .5f - y0, s = dx * ux + dy * uy, r = dx * vx + dy * vy;
            for (int x = px0, i = y * w + px0; x <= px1; x++, i++, s += ux, r += vx) {
                if (s < -eps || r < -eps || s > 1 + eps || r > 1 + eps || s + r > summe + eps) continue;
                float z = z0 + s * az + r * bz;
                if (z >= tiefe[i]) continue;
                if (px == null) { tiefe[i] = z; bild.px[i] = fest; continue; }
                int c = px[(v + Math.max(0, Math.min(t - 1, (int) (r * t)))) * 64 + u + Math.max(0, Math.min(b - 1, (int) (s * b)))], a = c >>> 24;
                if (a < 26) continue;
                if (a < 230) { int o = bild.px[i]; if (o == 0) continue; c = misch(farbe(c, hell), o, a); bild.px[i] = c; continue; } // halb durchsichtig, z. B. eine Brille
                tiefe[i] = z; bild.px[i] = farbe(c, hell);
            }
        }
    }

    private static int farbe(int c, float f) { return 0xFF000000 | Math.min(255, (int) ((c >> 16 & 255) * f)) << 16 | Math.min(255, (int) ((c >> 8 & 255) * f)) << 8 | Math.min(255, (int) ((c & 255) * f)); }

    private static int misch(int c, int d, int a) { int r = 0xFF000000; for (int s = 0; s < 24; s += 8) r |= ((c >> s & 255) * a + (d >> s & 255) * (255 - a)) / 255 << s; return r; }

    static float rad(float grad) { return (float) Math.toRadians(grad); }

    static float[] mal(float[] a, float[] b) { float[] r = new float[16]; for (int c = 0; c < 4; c++) for (int z = 0; z < 4; z++) for (int i = 0; i < 4; i++) r[c * 4 + z] += a[i * 4 + z] * b[c * 4 + i]; return r; }

    static float[] schieb(float[] m, float x, float y, float z) { float[] r = m.clone(); for (int i = 0; i < 4; i++) r[12 + i] += m[i] * x + m[4 + i] * y + m[8 + i] * z; return r; }

    static float[] skaliere(float[] m, float x, float y, float z) { float[] r = m.clone(); for (int i = 0; i < 4; i++) { r[i] *= x; r[4 + i] *= y; r[8 + i] *= z; } return r; }

    /** Drehung um eine Achse im Bogenmaß */
    static float[] dreh(int achse, float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return achse == 0 ? new float[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1} : achse == 1 ? new float[] {c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1} : new float[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    // ---- Skins ----

    /** Macht aus den Punkten einer Skin-Datei oder Textur einen Skin. schmal = null: selbst nachsehen. Alte Skins (64 × 32) bekommen die linke Seite gespiegelt, wie in Minecraft. null = kein Skin. */
    static Skin skin(int[] px, int b, int t, Boolean schmal) {
        if (b < 64 || b % 64 != 0 || t != b && t * 2 != b) return null;
        int f = b / 64; boolean alt = t != b; int[] r = new int[4096];
        for (int y = 0; y < (alt ? 32 : 64); y++) for (int x = 0; x < 64; x++) r[y * 64 + x] = px[y * f * b + x * f];
        if (alt) {
            int[][] k = {{4, 16, 16, 4, 4}, {8, 16, 16, 4, 4}, {0, 20, 24, 4, 12}, {4, 20, 16, 4, 12}, {8, 20, 8, 4, 12}, {12, 20, 16, 4, 12}, {44, 16, -8, 4, 4}, {48, 16, -8, 4, 4}, {40, 20, 0, 4, 12}, {44, 20, -8, 4, 12}, {48, 20, -16, 4, 12}, {52, 20, -8, 4, 12}};
            for (int[] c : k) for (int y = 0; y < c[4]; y++) for (int x = 0; x < c[3]; x++) r[(c[1] + 32 + y) * 64 + c[0] + c[2] + c[3] - 1 - x] = r[(c[1] + y) * 64 + c[0] + x];
            boolean loch = false;
            for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) if (y < 16 && r[y * 64 + x] >>> 24 < 128) loch = true;
            if (!loch) for (int y = 0; y < 16; y++) Arrays.fill(r, y * 64 + 32, y * 64 + 64, 0); // ganz ausgefüllt ist kein Hut gemeint
        }
        if (schmal == null) { schmal = !alt; for (int y = 20; y < 32 && schmal; y++) for (int x = 54; x < 56; x++) if (r[y * 64 + x] >>> 24 != 0 && (r[y * 64 + x] & 0xFFFFFF) != 0) schmal = false; } // dort bleibt bei schmalen Armen Platz
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) if (y < 16 ? x < 32 : y < 32 || y >= 48 && x >= 16 && x < 48) r[y * 64 + x] |= 0xFF000000; // die untere Schicht ist nie durchsichtig
        return new Skin(r, schmal);
    }

    private static Skin standard;

    /** Selbst gemalte Figur für alle ohne eigenen Skin: orangefarbener Kapuzenpulli, dunkle Hose */
    static Skin standard() {
        if (standard != null) return standard;
        Canvas c = new Canvas(64, 64);
        int haut = 0xFFE0AC7E, haar = 0xFF6B3F22, pulli = 0xFFF2762E, hell = 0xFFFFA24D, hose = 0xFF4A443E, schuh = 0xFF2A2622;
        c.rect(0, 0, 32, 16, haut); c.rect(8, 0, 8, 8, haar); // Kopf, oben Haare
        c.rect(0, 8, 32, 3, haar); c.rect(24, 8, 8, 6, haar); c.rect(0, 11, 2, 2, haar); c.rect(22, 11, 2, 2, haar); c.rect(8, 10, 8, 1, haut); c.rect(8, 10, 2, 1, haar); c.rect(13, 10, 3, 1, haar);
        for (int x : new int[] {9, 13}) { c.rect(x, 12, 2, 1, 0xFFFFFFFF); c.rect(x == 9 ? 10 : 13, 12, 1, 1, 0xFF3E5F8A); }
        c.rect(11, 13, 2, 1, 0xFFC98F63); c.rect(10, 14, 4, 1, 0xFFA8654A);
        c.rect(16, 16, 24, 16, pulli); c.rect(20, 20, 8, 1, hell); c.rect(23, 21, 2, 4, hell); c.rect(22, 27, 4, 3, 0xFFD9611F); c.rect(16, 31, 24, 1, 0xFFC4551A); // Rumpf
        for (int[] a : new int[][] {{40, 16}, {32, 48}}) { c.rect(a[0], a[1], 16, 16, pulli); c.rect(a[0], a[1] + 4, 16, 2, hell); c.rect(a[0], a[1] + 12, 16, 4, haut); c.rect(a[0] + 8, a[1], 4, 4, haut); c.rect(a[0], a[1] + 12, 16, 1, 0xFFC4551A); }
        for (int[] a : new int[][] {{0, 16}, {16, 48}}) { c.rect(a[0], a[1], 16, 16, hose); c.rect(a[0], a[1] + 13, 16, 3, schuh); c.rect(a[0] + 8, a[1], 4, 4, schuh); c.rect(a[0] + 4, a[1] + 5, 4, 1, 0xFF57504A); }
        return standard = new Skin(c.px, false);
    }
}
