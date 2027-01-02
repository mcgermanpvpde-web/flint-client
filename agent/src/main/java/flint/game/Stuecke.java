package flint.game;

import flint.Hooks;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Die Stücke der Garderobe aus flint/kosmetik.txt (erzeugt von dev/kosmetik.py). Beim Start werden nur die Namen gelesen, die Formen erst, wenn jemand das Stück trägt. */
final class Stuecke {
    /** Flächen zu je vier Ecken und einer Normalen, dazu Farben. licht: So hell leuchtet es mindestens, 0 bis 15 */
    static final class Mesh { float[] v = new float[1500]; int[] rgb = new int[100]; int n, licht; /** ohne Schatten, für Schrift */ boolean plain; }

    /** x, y, z ist der Drehpunkt. */
    static final class Part { String name; float x, y, z; final Mesh mesh = new Mesh(); }

    static final class Thing {
        String id, name; boolean flies, /** Nur für Spieler, die in freigaben.txt stehen */ sonder; Mesh mesh; /** Umhang: Farben je Bild und Bilder in der Sekunde */ int[][] frames; float rate; final List<Part> parts = new ArrayList<>(); Schwinge.Bau wings;
        /** Haustier: oberster Punkt, 0 = noch nicht gesucht */
        float top;
        private List<String> raw = new ArrayList<>();

        /** Baut die Formen beim ersten Mal. */
        Thing ready() {
            if (raw == null) return this;
            List<String[]> rows = new ArrayList<>(), farben = new ArrayList<>(); Part p = null; float[] points = null;
            for (String l : raw) {
                String[] s = l.split(" ");
                switch (s[0]) {
                    case "teil": parts.add(p = new Part()); p.name = s[1]; p.x = num(s[2]); p.y = num(s[3]); p.z = num(s[4]); if (s.length > 5) p.mesh.licht = Integer.parseInt(s[5]); farben.clear(); break;
                    case "quader": { float[] q = new float[6]; for (int i = 0; i < 6; i++) q[i] = num(s[i + 1]); box(p, q, Integer.parseInt(s[7], 16)); break; }
                    case "flaeche": face(p, s); break;
                    case "schwinge": wings = new Schwinge.Bau(Integer.parseInt(s[1]), num(s[2]), num(s[3])); break;
                    case "glied": wings.glied(s); break;
                    case "haut": wings.haut(s); break;
                    case "punkte": if (wings != null) wings.punkte(s); else { points = new float[s.length - 1]; for (int i = 1; i < s.length; i++) points[i - 1] = Integer.parseInt(s[i]) / 100f; } break;
                    case "farben": farben.add(s); break;
                    case "vierecke": if (wings != null) wings.fertig(s, farben); else quads(p.mesh, points, farben.get(0), s); break;
                    default: rows.add(s);
                }
            }
            raw = null;
            if (!rows.isEmpty()) weave(rows, this);
            return this;
        }
    }

    private static float num(String s) { return Float.parseFloat(s); }

    /** Je Art eine Liste, Platz 0 ist "nichts". */
    static List<List<Thing>> read(String[] kinds, String[] nothing) throws IOException {
        List<List<Thing>> all = new ArrayList<>();
        for (String n : nothing) { Thing none = new Thing(); none.id = ""; none.name = n; none.raw = null; all.add(new ArrayList<>(Arrays.asList(none))); }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(Hooks.resource("flint/kosmetik.txt"), StandardCharsets.UTF_8))) {
            Thing t = null;
            for (String l; (l = r.readLine()) != null; ) {
                if (l.isEmpty() || l.charAt(0) == '#') continue;
                int kind = Arrays.asList(kinds).indexOf(l.substring(0, Math.max(0, l.indexOf(' '))));
                if (kind < 0) { t.raw.add(l); continue; }
                String[] s = l.split(" ");
                t = new Thing(); t.id = s[1]; t.name = s[2].replace('_', ' '); t.flies = s.length > 3 && s[3].equals("fliegt"); if (kind == Kosmetik.UMHANG) { t.rate = num(s[3]); t.sonder = s.length > 4 && s[4].equals("sonder"); }
                all.get(kind).add(t);
            }
        }
        return all;
    }

    // ---- Flächen bauen ----

    /** Freie Vierecke: je vier Nummern von Punkten und eine Farbe. Außen ist, wo sie gegen den Uhrzeiger laufen. */
    private static void quads(Mesh m, float[] p, String[] farben, String[] s) {
        m.n = (s.length - 1) / 5; m.v = new float[m.n * 15]; m.rgb = new int[m.n];
        for (int i = 0; i < m.n; i++) {
            for (int e = 0; e < 4; e++) System.arraycopy(p, Integer.parseInt(s[1 + i * 5 + e]) * 3, m.v, i * 15 + e * 3, 3);
            normal(m.v, i * 15); m.rgb[i] = Integer.parseInt(farben[1 + Integer.parseInt(s[5 + i * 5])], 16);
        }
    }

    /** Setzt die Normale der Fläche ab q aus ihren Diagonalen. */
    static void normal(float[] v, int q) {
        float ax = v[q + 6] - v[q], ay = v[q + 7] - v[q + 1], az = v[q + 8] - v[q + 2], bx = v[q + 9] - v[q + 3], by = v[q + 10] - v[q + 4], bz = v[q + 11] - v[q + 5];
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx, l = (float) Math.sqrt(x * x + y * y + z * z);
        if (l < 1e-7f) { x = y = 0; z = l = 1; }
        v[q + 12] = x / l; v[q + 13] = y / l; v[q + 14] = z / l;
    }

    /** a und b spannen die Fläche von der Ecke aus auf, n zeigt nach außen. */
    static void quad(Mesh m, float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz, float nx, float ny, float nz, int rgb) {
        if (m.n == m.rgb.length) { m.rgb = Arrays.copyOf(m.rgb, m.n * 2); m.v = Arrays.copyOf(m.v, m.n * 30); }
        if ((ay * bz - az * by) * nx + (az * bx - ax * bz) * ny + (ax * by - ay * bx) * nz < 0) { float t = ax; ax = bx; bx = t; t = ay; ay = by; by = t; t = az; az = bz; bz = t; }
        float[] q = {x, y, z, x + ax, y + ay, z + az, x + ax + bx, y + ay + by, z + az + bz, x + bx, y + by, z + bz, nx, ny, nz};
        System.arraycopy(q, 0, m.v, m.n * 15, 15); m.rgb[m.n++] = rgb;
    }

    /** So hoch ist ein Umhang. Jede Zeile ist einen Pixel hoch, bei einem bewegten Muster folgt nach je 16 das nächste Bild. */
    static final int CAPE = 16;

    private static void weave(List<String[]> rows, Thing t) {
        if (t.rate == 0) { t.mesh = grid(rows); return; }
        t.frames = new int[rows.size() / CAPE][];
        for (int i = 0; i < t.frames.length; i++) { Mesh m = grid(rows.subList(i * CAPE, (i + 1) * CAPE)); t.frames[i] = m.rgb; if (i == 0) t.mesh = m; } // überall dieselben Flächen, nur die Farben wechseln
    }

    /** Eine Fläche aus Punkten: Ecke, Schritt nach rechts, Schritt nach unten, Punkte je Zeile, Farben */
    private static void face(Part p, String[] s) {
        float[] f = new float[9]; for (int i = 0; i < 9; i++) f[i] = num(s[i + 1]);
        int w = Integer.parseInt(s[10]); float nx = f[7] * f[5] - f[8] * f[4], ny = f[8] * f[3] - f[6] * f[5], nz = f[6] * f[4] - f[7] * f[3];
        for (int i = 11; i < s.length; i++) if (!s[i].equals("-")) { int x = (i - 11) % w, y = (i - 11) / w; quad(p.mesh, f[0] + x * f[3] + y * f[6], f[1] + x * f[4] + y * f[7], f[2] + x * f[5] + y * f[8], f[3], f[4], f[5], f[6], f[7], f[8], nx, ny, nz, Integer.parseInt(s[i], 16)); }
    }

    /** Umhang (10 breit) mittig am Rücken, Spalte 0 von hinten gesehen links. Flügel von x = 0 nach außen, die Schulter liegt fünf Zeilen unter der Oberkante. */
    private static Mesh grid(List<String[]> rows) {
        Mesh m = new Mesh();
        int w = rows.get(0).length, h = rows.size(); boolean cape = w == 10; float thick = cape ? .8f : .6f;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (rows.get(y)[x].equals("-")) continue;
            int rgb = Integer.parseInt(rows.get(y)[x], 16); float l = cape ? 4 - x : x, o = cape ? y : y - 5;
            quad(m, l, o, thick, 1, 0, 0, 0, 1, 0, 0, 0, 1, rgb); quad(m, l, o, 0, 1, 0, 0, 0, 1, 0, 0, 0, -1, cape ? dim(rgb, .55f) : rgb);
            int left = cape ? x + 1 : x - 1, right = cape ? x - 1 : x + 1, side = dim(rgb, .8f);
            if (empty(rows, left, y)) quad(m, l, o, 0, 0, 1, 0, 0, 0, thick, -1, 0, 0, side);
            if (empty(rows, right, y)) quad(m, l + 1, o, 0, 0, 1, 0, 0, 0, thick, 1, 0, 0, side);
            if (empty(rows, x, y - 1)) quad(m, l, o, 0, 1, 0, 0, 0, 0, thick, 0, -1, 0, side);
            if (empty(rows, x, y + 1)) quad(m, l, o + 1, 0, 1, 0, 0, 0, 0, thick, 0, 1, 0, side);
        }
        return m;
    }

    /** Ein Platz für den Umhang aus einem eigenen Bild */
    static Thing own() { Thing t = new Thing(); t.raw = null; return t; }

    /** Der Umhang aus 20 x 32 Punkten, halb so groß wie ein Pixel. Gleiche Farben nebeneinander werden eine Fläche. Innen reichen 10 x 16 in Dunkel. */
    static Mesh cape(int[] px) {
        Mesh m = new Mesh(); float thick = .8f;
        for (int y = 0; y < 32; y++) {
            for (int x = 0, e; x < 20; x = e) { int c = px[y * 20 + x] & 0xFFFFFF; e = x + 1; while (e < 20 && (px[y * 20 + e] & 0xFFFFFF) == c) e++; quad(m, 5 - e / 2f, y / 2f, thick, (e - x) / 2f, 0, 0, 0, .5f, 0, 0, 0, 1, c); }
            for (int s = 0; s < 2; s++) quad(m, s == 0 ? -5 : 5, y / 2f, 0, 0, .5f, 0, 0, 0, thick, s * 2 - 1, 0, 0, dim(px[y * 20 + (s == 0 ? 19 : 0)], .8f));
        }
        for (int x = 0; x < 10; x++) for (int y = 0; y < CAPE; y++) {
            int[] a = {px[y * 40 + x * 2], px[y * 40 + x * 2 + 1], px[y * 40 + 20 + x * 2], px[y * 40 + 21 + x * 2]}; int c = 0;
            for (int s = 0; s < 24; s += 8) c |= ((a[0] >> s & 255) + (a[1] >> s & 255) + (a[2] >> s & 255) + (a[3] >> s & 255)) / 4 << s;
            quad(m, 4 - x, y, 0, 1, 0, 0, 0, 1, 0, 0, 0, -1, dim(c, .55f));
            if (y == 0 || y == CAPE - 1) quad(m, 4 - x, y == 0 ? 0 : CAPE, 0, 1, 0, 0, 0, 0, thick, 0, y == 0 ? -1 : 1, 0, dim(c, .8f));
        }
        return m;
    }

    private static boolean empty(List<String[]> rows, int x, int y) { return y < 0 || y >= rows.size() || x < 0 || x >= rows.get(y).length || rows.get(y)[x].equals("-"); }

    static int dim(int rgb, float f) { return (int) ((rgb >> 16 & 255) * f) << 16 | (int) ((rgb >> 8 & 255) * f) << 8 | (int) ((rgb & 255) * f); }

    /** Große Flächen bekommen Pixel mit leicht verschiedener Helligkeit, damit es nach Minecraft aussieht. */
    private static void box(Part p, float[] q, int rgb) {
        for (int axis = 0; axis < 3; axis++) for (int side = 0; side < 2; side++) {
            int a = (axis + 1) % 3, b = (axis + 2) % 3, na = Math.max(1, Math.round(q[3 + a])), nb = Math.max(1, Math.round(q[3 + b]));
            float[] n = new float[3], u = new float[3], w = new float[3]; n[axis] = side * 2 - 1; u[a] = q[3 + a] / na; w[b] = q[3 + b] / nb;
            for (int i = 0; i < na; i++) for (int j = 0; j < nb; j++) {
                float[] c = {q[0], q[1], q[2]}; c[axis] += side * q[3 + axis]; c[a] += i * u[a]; c[b] += j * w[b];
                int h = (i * 374761393 + j * 668265263 + (axis * 2 + side) * 1274126177 + (int) (q[0] * 31 + q[1] * 17)) * 1103515245;
                quad(p.mesh, c[0], c[1], c[2], u[0], u[1], u[2], w[0], w[1], w[2], n[0], n[1], n[2], na * nb == 1 ? rgb : dim(rgb, .93f + (h >>> 16 & 255) / 255f * .07f));
            }
        }
    }
}
