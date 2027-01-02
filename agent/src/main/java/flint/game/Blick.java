package flint.game;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wo ein Punkt der Welt auf dem Bildschirm liegt. Rechnet mit den Matrizen, mit denen das Spiel dieses Bild gerade zeichnet, deshalb stimmt es auch beim Sprinten, Zoomen, Wippen und in jeder Ansicht.
 * Bis 1.14 stehen sie in OpenGL, bis 1.21.11 bekommt sie renderLevel übergeben. Ab 26.1 kommt das Wippen erst danach dazu, dort zählt die Projektion, die das Spiel der Grafikkarte schickt.
 * Alle Matrizen sind hier spaltenweise.
 */
final class Blick {
    private static final double NAH = .05;
    private final Game g;
    private final Map<Class<?>, Field[]> cells = new HashMap<>();
    /** Was renderLevel sonst noch bekommt, daran ist nichts zu holen */
    private final java.util.Set<Class<?>> fremd = new java.util.HashSet<>();
    /** JOML gibt alle 16 Zahlen auf einmal her, das geht viel schneller als Feld für Feld */
    private final Map<Class<?>, java.lang.reflect.Method> ganz = new HashMap<>();
    private final FloatBuffer buffer = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private float[] sent;
    private double[] all, cam;
    private boolean fresh;
    /** Bildpunkte, so groß ein Block in einem Block Entfernung ist, geteilt durch die halbe Fensterhöhe */
    double zoom = 1;

    Blick(Game g) { this.g = g; }

    /** Gilt nur für das Bild, in dem die Welt gezeichnet wurde. */
    boolean bereit() { return fresh; }

    void fertig() { fresh = false; }

    /** Bis 1.14, beim Zeichnen der Wesen. cam = Nullpunkt der Zeichnung in der Welt */
    void alt(Platform p, double[] cam) {
        if (cam == null) return;
        float[] proj = new float[16], view = new float[16];
        p.floats(0x0BA7, buffer); for (int i = 0; i < 16; i++) proj[i] = buffer.get(i);
        p.floats(0x0BA6, buffer); for (int i = 0; i < 16; i++) view[i] = buffer.get(i);
        set(proj, view, cam);
    }

    /** Ab 26.1: die Projektion samt Wippen, kurz bevor die Welt gezeichnet wird. Später in diesem Bild kommen noch andere, die zählen nicht. */
    void projektion(Object m) { sent = matrix(m); }

    /** Ab 1.15, am Anfang von renderLevel: was davon Matrix, Blickrichtung oder Kamera ist, zeigt der Inhalt. */
    void sicht(Object[] args) {
        float[] proj = null, view = null; double[] at = null;
        for (Object a : args) {
            if (a == null || fremd.contains(a.getClass())) continue;
            float[] m = matrix(a);
            if (m == null) { Object last = g.call(a, "last"); if (last != null) m = inner(last); }
            if (m == null) { Object v = g.field(a, "stateView"); if (v != null) { m = matrix(v); at = Game.vector(g.field(a, "statePos")); proj = sent; } }
            if (m == null) { if (g.method(a, "last") == null && g.field(a, "stateView") == null) fremd.add(a.getClass()); continue; }
            if (Math.abs(m[11]) > .5 && Math.abs(m[15]) < .5) { if (proj == null) proj = m; } else if (view == null) view = m; // nur die Projektion teilt durch die Tiefe
        }
        if (at == null) at = g.cameraPosition();
        if (proj != null && view != null && at != null) set(proj, view, at);
    }

    private void set(float[] p, float[] v, double[] at) {
        double[] r = new double[16];
        for (int c = 0; c < 4; c++) for (int w = 0; w < 4; w++) for (int i = 0; i < 4; i++) r[c * 4 + w] += (double) p[i * 4 + w] * v[c * 4 + i];
        for (double d : r) if (Double.isNaN(d) || Double.isInfinite(d)) return;
        all = r; cam = at; zoom = Math.sqrt(r[1] * r[1] + r[5] * r[5] + r[9] * r[9]); fresh = true;
    }

    /** x und y wie OpenGL noch ungeteilt, dahinter die Tiefe in Blöcken. Negativ liegt hinter einem. */
    double[] roh(double x, double y, double z) {
        x -= cam[0]; y -= cam[1]; z -= cam[2];
        return new double[] {all[0] * x + all[4] * y + all[8] * z + all[12], all[1] * x + all[5] * y + all[9] * z + all[13], all[3] * x + all[7] * y + all[11] * z + all[15]};
    }

    /** Bildschirmpixel und Tiefe, null = hinter einem */
    double[] punkt(double x, double y, double z, int w, int h) { double[] r = roh(x, y, z); return r[2] < NAH ? null : pixel(r, w, h); }

    private static double[] pixel(double[] r, int w, int h) { return new double[] {(r[0] / r[2] + 1) / 2 * w, (1 - r[1] / r[2]) / 2 * h, r[2]}; }

    /** Eine Strecke von unten nach oben, vorn abgeschnitten, damit nichts hinter der Kamera auf den Bildschirm klappt: x, y unten und oben, Tiefe unten und oben. */
    double[] strecke(double x, double z, double unten, double oben, int w, int h) {
        double[] a = roh(x, unten, z), b = roh(x, oben, z);
        if (a[2] < NAH && b[2] < NAH) return null;
        double[] va = a.clone(), vb = b.clone();
        if (a[2] < NAH) { double f = (NAH - a[2]) / (b[2] - a[2]); for (int i = 0; i < 3; i++) va[i] = a[i] + (b[i] - a[i]) * f; }
        if (b[2] < NAH) { double f = (NAH - b[2]) / (a[2] - b[2]); for (int i = 0; i < 3; i++) vb[i] = b[i] + (a[i] - b[i]) * f; }
        double[] p = pixel(va, w, h), q = pixel(vb, w, h);
        return new double[] {p[0], p[1], q[0], q[1], p[2], q[2]};
    }

    /** Wo die Kamera steht, null = noch nie gezeichnet */
    double[] auge() { return cam; }

    double weit(double x, double y, double z) { return Math.sqrt((x - cam[0]) * (x - cam[0]) + (y - cam[1]) * (y - cam[1]) + (z - cam[2]) * (z - cam[2])); }

    // ---- Matrizen lesen ----

    private static final Field[] NONE = {};

    /** Die 16 Zahlen einer Matrixklasse oder NONE. Nach außen ist nur der Typ bekannt, der Name wechselt. */
    private Field[] cells(Class<?> c) {
        Field[] r = cells.get(c);
        if (r != null) return r;
        r = NONE;
        for (Class<?> k = c; k != null && r == NONE && !k.getName().startsWith("java."); k = k.getSuperclass()) { // Matrix4fStack erbt
            List<Field> l = new ArrayList<>();
            for (Field f : k.getDeclaredFields()) if (f.getType() == float.class && !Modifier.isStatic(f.getModifiers())) l.add(f);
            if (l.size() == 16) { for (Field f : l) f.setAccessible(true); r = l.toArray(NONE); }
        }
        cells.put(c, r);
        return r;
    }

    /** JOML (ab 1.19.3) legt sie spaltenweise ab, Minecrafts eigene Klasse davor zeilenweise. */
    private float[] matrix(Object m) {
        Field[] f = cells(m.getClass());
        if (f == NONE) return null;
        boolean joml = f[0].getDeclaringClass().getName().startsWith("org.joml.");
        float[] r = new float[16];
        if (joml) try {
            java.lang.reflect.Method all = ganz.get(m.getClass());
            if (all == null) ganz.put(m.getClass(), all = m.getClass().getMethod("get", float[].class));
            all.invoke(m, (Object) r); return r;
        } catch (ReflectiveOperationException | RuntimeException e) { } // dann eben einzeln
        try { for (int i = 0; i < 16; i++) r[joml ? i : i % 4 * 4 + i / 4] = f[i].getFloat(m); } catch (IllegalAccessException e) { return null; }
        return r;
    }

    private final Map<Class<?>, Field> poses = new HashMap<>();

    /** Die Matrix im obersten Eintrag eines PoseStack */
    private float[] inner(Object pose) {
        Field f = poses.get(pose.getClass());
        if (f == null) for (Field x : pose.getClass().getDeclaredFields()) if (!x.getType().isPrimitive() && cells(x.getType()) != NONE) { x.setAccessible(true); poses.put(pose.getClass(), f = x); break; }
        try { return f == null ? null : matrix(f.get(pose)); } catch (IllegalAccessException e) { return null; }
    }
}
