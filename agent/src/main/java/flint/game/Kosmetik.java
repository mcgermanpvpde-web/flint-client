package flint.game;

import flint.Hooks;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * Umhang, Flügel und Haustier. Alles besteht aus einfarbigen Flächen, deshalb braucht es keine eigenen Texturen.
 * Die Auswahl steht in kosmetik.txt im Flint-Ordner. Launcher und Spiel schreiben sie beide, der andere übernimmt es sofort. Wer es außer einem selbst sieht, regelt Leute.
 */
final class Kosmetik {
    static final int UMHANG = 0, FLUEGEL = 1, HAUSTIER = 2, KOPF = 3, RUECKEN = 4;
    /** So heißen sie in kosmetik.txt, und so zeigt sie das Menü. Die ersten drei kennt auch ein alter Vermittler. */
    static final String[] ARTEN = {"umhang", "fluegel", "haustier", "kopf", "ruecken"}, NAMEN = {"Umhang", "Flügel", "Haustier", "Kopf", "Rücken"};
    private static final String[] NICHTS = {"Keiner", "Keine", "Keins", "Nichts", "Nichts"};

    /** Flächen zu je vier Ecken und einer Normalen, dazu Farben. */
    private static final class Mesh { float[] v = new float[1500]; int[] rgb = new int[100]; int n; }

    private static final class Part { String name; float x, y, z; final Mesh mesh = new Mesh(); }

    static final class Thing { String id, name; boolean flies; Mesh mesh; /** Umhang: Farben je Bild und Bilder in der Sekunde */ int[][] frames; float rate; final List<Part> parts = new ArrayList<>(); }

    /** Je Art: Platz 0 ist "nichts" */
    private final List<List<Thing>> all = new ArrayList<>();
    private final Wearer me = new Wearer();
    private final int[] chosen = me.chosen;
    private final Overlay o;
    private final Game g;
    private final Path file;
    private final int[] drawn = new int[2];
    private long seen = -1, nextLook, last = System.nanoTime();

    Kosmetik(Overlay o, String dir) throws IOException {
        this.o = o; g = o.game; file = Paths.get(dir, "kosmetik.txt");
        for (String n : NICHTS) { Thing none = new Thing(); none.id = ""; none.name = n; all.add(new ArrayList<>(Arrays.asList(none))); }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(Hooks.resource("flint/kosmetik.txt"), StandardCharsets.UTF_8))) {
            Thing t = null; Part p = null; List<String[]> rows = null;
            for (String l; (l = r.readLine()) != null; ) {
                String[] s = l.split(" ");
                int kind = Arrays.asList(ARTEN).indexOf(s[0]);
                if (kind >= 0) { t = new Thing(); t.id = s[1]; t.name = s[2]; t.flies = s.length > 3 && s[3].equals("fliegt"); all.get(kind).add(t); if (kind == UMHANG) t.rate = Float.parseFloat(s[3]); rows = kind == HAUSTIER ? null : new ArrayList<>(); }
                else if (l.isEmpty()) { if (rows != null) weave(rows, t); rows = null; }
                else if (s[0].equals("teil")) { t.parts.add(p = new Part()); p.name = s[1]; p.x = Float.parseFloat(s[2]); p.y = Float.parseFloat(s[3]); p.z = Float.parseFloat(s[4]); }
                else if (s[0].equals("quader")) { float[] q = new float[6]; for (int i = 0; i < 6; i++) q[i] = Float.parseFloat(s[i + 1]); box(p, q, Integer.parseInt(s[7], 16)); }
                else if (s[0].equals("flaeche")) face(p, s);
                else if (rows != null) rows.add(s);
            }
        }
    }

    // ---- Auswahl ----

    String label(int kind) { return all.get(kind).get(chosen[kind]).name; }

    void step(int kind, int d) { chosen[kind] = Math.floorMod(chosen[kind] + d, all.get(kind).size()); save(); }

    /** Für die Tests */
    void choose(int kind, String id) { for (int i = 0; i < all.get(kind).size(); i++) if (all.get(kind).get(i).id.equals(id)) chosen[kind] = i; }

    String state() { return label(0) + "/" + label(1) + "/" + label(2) + " gezeichnet=" + Arrays.toString(drawn) + (me.pet == null ? "" : String.format(" tier=%.1f", dist(me.pet, me.before))); }

    /** Kennung des eigenen Stücks oder leer, auch wenn das Modul aus ist */
    String worn(int kind) { Thing t = me.thing(kind); return t == null ? "" : t.id; }

    private void save() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < ARTEN.length; i++) b.append(ARTEN[i]).append('=').append(all.get(i).get(chosen[i]).id).append('\n');
        try {
            Path tmp = file.resolveSibling("kosmetik.txt.tmp");
            Files.write(tmp, b.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            seen = Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) { System.err.println("[Flint] Garderobe nicht gespeichert: " + e); }
    }

    private void look() {
        long n = System.currentTimeMillis();
        if (n < nextLook) return;
        nextLook = n + 400;
        me.elytra = elytra(g.player);
        for (Leute.Mensch m : o.leute.all()) m.wearer.elytra = elytra(m.entity);
        try {
            lookSkin();
            long t = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0;
            if (t == seen) return;
            int[] neu = new int[ARTEN.length];
            if (t > 0) for (String l : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\\r?\\n"))
                for (int k = 0; k < ARTEN.length; k++) if (l.startsWith(ARTEN[k] + "=")) for (int i = 0; i < all.get(k).size(); i++) if (all.get(k).get(i).id.equals(l.substring(ARTEN[k].length() + 1).trim())) neu[k] = i;
            System.arraycopy(neu, 0, chosen, 0, neu.length);
            seen = t;
        } catch (IOException e) { } // der Launcher schreibt gerade, beim nächsten Mal klappt es
    }

    private long skinSeen = -1;
    private int[] skin;

    /** Der Launcher legt einen neuen Skin als skin-UUID.png ab. Beim ersten Blick zählt nur das Datum: diesen Skin hat Minecraft beim Start schon selbst geladen. Zwischen gl.begin() und gl.end(). */
    void skin(Gl gl) {
        if (skin == null || !g.world) return;
        int id = g.skinTexture();
        if (id == 0) return; // noch nicht geladen oder ein mitgelieferter
        System.out.println("[Flint] Skin gewechselt: " + gl.replace(id, skin, 64, 64));
        skin = null; o.skins.neu();
    }

    private void lookSkin() throws IOException {
        if (!g.world) return;
        Path p = file.resolveSibling("skin-" + g.uuid() + ".png");
        long t = Files.exists(p) ? Files.getLastModifiedTime(p).toMillis() : 0;
        if (t == skinSeen) return;
        if (skinSeen >= 0 && t > 0) try (java.io.InputStream in = Files.newInputStream(p)) {
            java.awt.image.BufferedImage b = javax.imageio.ImageIO.read(in);
            if (b != null && b.getWidth() == 64 && b.getHeight() == 64) {
                int[] px = b.getRGB(0, 0, 64, 64, null, 0, 64);
                for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) if (y < 16 ? x < 32 && y < 16 : y < 32 || y >= 48 && x >= 16 && x < 48) px[y * 64 + x] |= 0xFF000000; // die unterste Schicht ist nie durchsichtig, wie in Minecraft
                skin = px;
            }
        }
        skinSeen = t;
    }

    // ---- Für die Figur im Menü und die Bilder der Stücke ----

    int count(int kind) { return all.get(kind).size(); }

    String label(int kind, int i) { return all.get(kind).get(i).name; }

    int chosen(int kind) { return chosen[kind]; }

    /** false: gibt es gerade nicht, dann hat es auch keine Kachel */
    boolean there(int kind, int i) { return true; }

    /** Zieht es an und merkt es sich. */
    void pick(int kind, int i) { if (i == chosen[kind]) return; if (kind == HAUSTIER) me.pet = null; chosen[kind] = i; save(); }

    /** Flächen mit ihrer Lage an der Figur: v hat je 15 Zahlen, vier Ecken und die Richtung nach außen, m legt sie ins Spielermodell. kopf: dreht sich mit dem Kopf */
    static final class Lage { final float[] v, m; final int[] rgb; final int n; final boolean kopf; Lage(Mesh s, float[] m) { v = s.v; rgb = s.rgb; n = s.n; this.m = m; kopf = false; } Lage(Lage l, float[] vor) { v = l.v; rgb = l.rgb; n = l.n; kopf = l.kopf; m = mul(vor, l.m); } }

    /** Alles, was man trägt. Das Haustier kommt zuletzt und steht neben der Figur. */
    List<Lage> getragen(boolean tier) {
        List<Lage> r = new ArrayList<>();
        if (!o.mods.kosmetik.on) return r;
        zeige(r, me, UMHANG, chosen[UMHANG], false); zeige(r, me, FLUEGEL, chosen[FLUEGEL], chosen[UMHANG] > 0);
        if (tier) for (Lage l : einzeln(HAUSTIER, chosen[HAUSTIER])) r.add(new Lage(l, move(Figur.EINS, 15, fliegt(chosen[HAUSTIER]) ? -12 : 0, -3)));
        return r;
    }

    private boolean fliegt(int i) { return all.get(HAUSTIER).get(i).flies; }

    /** Ein einzelnes Stück an seinem Platz, ein Tier mit den Füßen auf y = 24 */
    List<Lage> einzeln(int kind, int i) { List<Lage> r = new ArrayList<>(); Wearer w = new Wearer(); Arrays.fill(w.bend, 7); zeige(r, w, kind, i, false); return r; }

    private void zeige(List<Lage> r, Wearer w, int kind, int i, boolean umhang) {
        Thing t = all.get(kind).get(i);
        if (i == 0) return;
        if (kind == UMHANG) r.add(new Lage(w.cloth(t), move(Figur.EINS, 0, 0, 2.1f)));
        else if (kind == FLUEGEL) for (int s = -1; s <= 1; s += 2) {
            float open = 30 + 9 * sin(clock * .4f);
            r.add(new Lage(t.mesh, mul(mul(mul(move(Figur.EINS, s * .6f, 2.5f, umhang ? 3.6f : 2.5f), turn(1, rad(-s * open))), turn(2, rad(-s * 7))), new float[] {s * .95f, 0, 0, 0, 0, .95f, 0, 0, 0, 0, .95f, 0, 0, 0, 0, 1})));
        }
        else if (kind == HAUSTIER) for (Part p : t.parts) {
            boolean wing = p.name.startsWith("fluegel"), left = p.name.endsWith("L"); float x = 0, y = 0, a = 0, g = t.flies ? .6f : .68f;
            if (p.name.equals("kopf")) { x = 2 * sin(clock * .3f); y = 9 * sin(clock * .13f); }
            else if (p.name.equals("schwanz")) { x = 4 * sin(clock * .3f); y = 14 * sin(clock * .45f); }
            else if (wing) a = (left ? 1 : -1) * (!t.flies ? 8 : t.id.equals("biene") ? 28 * sin(clock * 9) : t.id.equals("geist") ? 14 * sin(clock * .7f) : 8 + 32 * sin(clock * 1.5f));
            r.add(new Lage(p.mesh, move(mul(mul(mul(move(mul(move(Figur.EINS, 0, 24, 0), new float[] {g, 0, 0, 0, 0, -g, 0, 0, 0, 0, g, 0, 0, 0, 0, 1}), p.x, p.y, p.z), turn(2, rad(a))), turn(1, rad(y))), turn(0, rad(x))), -p.x, -p.y, -p.z)));
        }
    }

    private boolean elytra(Object who) { return String.valueOf(g.item(who, "CHEST")).toLowerCase(java.util.Locale.ROOT).contains("elytra"); }

    boolean available() { return Hooks.world || Hooks.cape; }

    // ---- Bewegung, einmal pro Frame ----

    private float clock;
    private Object level;

    void tick() {
        long n = System.nanoTime();
        float dt = Math.min(.1f, (n - last) / 1e9f);
        last = n; clock += dt;
        look();
        boolean moved = level != g.level; level = g.level;
        if (moved) me.before = me.pet = null;
        me.tick(g.world ? g.player : null, dt);
        for (Leute.Mensch m : o.leute.all()) { if (moved) m.wearer.before = m.wearer.pet = null; m.wearer.tick(m.entity, dt); }
    }

    /** Ein Spieler mit dem, was er trägt, und seinem Tier */
    final class Wearer {
        private final int[] chosen = new int[ARTEN.length];
        private boolean elytra;
        private double[] before;
        private float back, fall, phase, beat, wind, wag, flap; // Takte zählen mit: Zeit mal Tempo spränge bei jedem Tempowechsel
        /** Umhang: Winkel jeder Zeile zur Senkrechten, und das daraus gebogene Netz */
        private final float[] bend = new float[CAPE];
        private final Mesh cloth = new Mesh();
        private double[] spot;
        private long nextSpot;
        private final ArrayDeque<double[]> trail = new ArrayDeque<>();
        private double[] pet;
        private float petYaw, petStep, petMoves, lookYaw, lookPitch;

        private Thing thing(int kind) { return chosen[kind] == 0 || !o.mods.kosmetik.on ? null : all.get(kind).get(chosen[kind]); }

        /** Kennt diese Fassung das Stück nicht, bleibt der Platz leer. */
        void wear(int kind, String id) { int n = 0; for (int i = 1; i < all.get(kind).size(); i++) if (all.get(kind).get(i).id.equals(id)) n = i; if (kind == HAUSTIER && n != chosen[kind]) pet = null; chosen[kind] = n; }

        String label() { return all.get(0).get(chosen[0]).name + "/" + all.get(1).get(chosen[1]).name + "/" + all.get(2).get(chosen[2]).name; }

        void tick(Object who, float dt) {
            double[] p = who == null ? null : g.position(who);
            if (p == null) { before = pet = null; return; }
            if (before == null) before = p.clone();
            double dx = p[0] - before[0], dy = p[1] - before[1], dz = p[2] - before[2], far = Math.sqrt(dx * dx + dz * dz);
            before = p.clone();
            if (far > 8) pet = null;
            else if (dt > 0) { // die Position springt 20-mal in der Sekunde, geglättet wird daraus Tempo
                float k = 1 - (float) Math.exp(-dt * 5);
                back += ((float) (far / dt) - back) * k; fall += ((float) (-dy / dt) - fall) * k; phase += far * 3;
                sway(dt);
            }
            Thing t = thing(HAUSTIER);
            if (t != null) follow(t, p, dt);
            else pet = null;
        }

        /** Wellen laufen durch den Stoff nach unten und werden dabei größer. Die unteren Zeilen folgen träger, so schwingt er nach. */
        private void sway(float dt) {
            float speed = Math.min(1, back / 6), hang = 6 + speed * 48 + Math.max(-4, Math.min(70, fall * 6)) + 2 * sin(clock * .32f) + speed * 5 * sin(phase * .09f);
            wind += dt * (.45f + .9f * speed); beat += dt * (.42f + .5f * speed + (Math.abs(fall) > 2 ? 1.1f : 0));
            for (int i = 0; i < CAPE; i++) bend[i] += (Math.max(0, hang + (4 + 9 * speed) * i / CAPE * sin(wind - i * .055f)) - bend[i]) * (1 - (float) Math.exp(-dt * (16 - i * .7f)));
        }

        /** Der Umhang, wie er gerade hängt: Jede Ecke wandert mit ihrer Zeile, deshalb reißt nichts auf. */
        private Mesh cloth(Thing t) {
            Mesh s = t.mesh; float[] y = new float[CAPE + 1], z = new float[CAPE + 1], sin = new float[CAPE + 1], cos = new float[CAPE + 1];
            for (int i = 0; i <= CAPE; i++) {
                if (i > 0) { float a = rad(bend[i - 1]); y[i] = y[i - 1] + (float) Math.cos(a); z[i] = z[i - 1] + (float) Math.sin(a); }
                float a = rad((bend[Math.max(0, i - 1)] + bend[Math.min(CAPE - 1, i)]) / 2); sin[i] = (float) Math.sin(a); cos[i] = (float) Math.cos(a);
            }
            if (cloth.v.length != s.v.length) cloth.v = new float[s.v.length];
            for (int q = 0; q < s.n * 15; q += 15) {
                for (int e = q; e < q + 12; e += 3) { int r = (int) s.v[e + 1]; float d = s.v[e + 2]; cloth.v[e] = s.v[e]; cloth.v[e + 1] = y[r] - d * sin[r]; cloth.v[e + 2] = z[r] + d * cos[r]; }
                int r = (int) s.v[q + 1]; float ny = s.v[q + 13], nz = s.v[q + 14];
                cloth.v[q + 12] = s.v[q + 12]; cloth.v[q + 13] = ny * cos[r] - nz * sin[r]; cloth.v[q + 14] = ny * sin[r] + nz * cos[r];
            }
            cloth.n = s.n; cloth.rgb = t.frames[(int) (clock * t.rate) % t.frames.length];
            return cloth;
        }

        /** Ein Platz mit Boden neben dem Spieler, möglichst rechts vorn, damit man das Tier auch selbst sieht. Muss von hier aus frei erreichbar sein. */
        private double[] beside(double[] p, double rx, double rz, double fx, double fz) {
            for (double[] w : new double[][] {{1.35, .9}, {-1.35, .9}, {1.3, -.3}, {-1.3, -.3}}) {
                double x = p[0] + rx * w[0] + fx * w[1], z = p[2] + rz * w[0] + fz * w[1];
                for (double up : new double[] {0, .5, 1, -.5, -1}) {
                    double y = p[1] + up + .02;
                    if (!Boolean.TRUE.equals(g.free(x, y, z, .25, .7)) || !Boolean.FALSE.equals(g.free(x, y - .4, z, .1, .3))) continue;
                    if (Boolean.TRUE.equals(g.free((x + p[0]) / 2, Math.max(y, p[1] + .02), (z + p[2]) / 2, .2, .7))) return new double[] {x, y - .02, z};
                }
            }
            return null;
        }

        /** Wer läuft, geht neben dem Spieler, und wo es eng ist, auf dessen Weg hinterher. So bleibt das Tier auf dem Boden und nicht in Wänden. Wer fliegt, schwebt neben der Schulter. */
        private void follow(Thing t, double[] p, float dt) {
            double yaw = Math.toRadians(p[3]), rx = -Math.cos(yaw), rz = -Math.sin(yaw), fx = -Math.sin(yaw), fz = Math.cos(yaw); // rechts und vorn
            if (pet == null || dist(pet, p) > 14) { pet = new double[] {p[0] + rx * 1.3 + fx * .6, p[1] + (t.flies ? 1.3 : 0), p[2] + rz * 1.3 + fz * .6}; trail.clear(); petYaw = (float) p[3]; }
            double ox = pet[0], oz = pet[2];
            if (t.flies) {
                double k = 1 - Math.exp(-dt * 3.2);
                pet[0] += (p[0] + rx * 1.25 + fx * .55 - pet[0]) * k; pet[2] += (p[2] + rz * 1.25 + fz * .55 - pet[2]) * k; pet[1] += (p[1] + 1.25 + .12 * Math.sin(clock * 2.1) - pet[1]) * k;
                trail.clear();
            } else {
                double[] end = trail.isEmpty() ? pet : trail.peekLast();
                if (dist(end, p) > .2) trail.addLast(new double[] {p[0], p[1], p[2]});
                double way = 0; double[] a = p;
                for (java.util.Iterator<double[]> i = trail.descendingIterator(); i.hasNext(); ) { double[] b = i.next(); if (way > 1.7) i.remove(); else { way += dist(a, b); a = b; } }
                long now = System.currentTimeMillis();
                if (now >= nextSpot) { nextSpot = now + 100; double[] s = beside(p, rx, rz, fx, fz); if (s == null || spot == null || dist(s, spot) > .7 || dist(spot, p) > 2.2) spot = s; } // bleibt sitzen, wenn sich der Spieler nur umsieht
                double[] to = spot != null ? spot : way > 1.7 ? trail.peekFirst() : pet;
                double far = Math.hypot(to[0] - pet[0], to[2] - pet[2]), go = far < .05 ? 0 : Math.min(far, Math.max(1.2, far * 4.5) * dt);
                if (go > 0) { pet[0] += (to[0] - pet[0]) * go / far; pet[2] += (to[2] - pet[2]) * go / far; }
                pet[1] += (to[1] - pet[1]) * (1 - Math.exp(-dt * 12));
            }
            double mx = pet[0] - ox, mz = pet[2] - oz, moved = Math.sqrt(mx * mx + mz * mz), tx = p[0] - pet[0], tz = p[2] - pet[2], near = Math.sqrt(tx * tx + tz * tz);
            petStep += moved * 7; petMoves += (Math.min(1, (float) (moved / Math.max(.001, dt)) / 2.5f) - petMoves) * (1 - (float) Math.exp(-dt * 10));
            wag += dt * (.45f + .9f * petMoves); flap += dt * (1.5f + petMoves);
            float to = t.flies ? (float) p[3] : petMoves > .15 ? (float) Math.toDegrees(Math.atan2(-mx, mz)) : petYaw;
            if (!t.flies && petMoves <= .15 && Math.abs(wrap((float) Math.toDegrees(Math.atan2(-tx, tz)) - petYaw)) > 70) to = (float) Math.toDegrees(Math.atan2(-tx, tz)); // dreht sich zum Spieler
            petYaw += wrap(to - petYaw) * (1 - (float) Math.exp(-dt * 7));
            boolean watch = !t.flies && near > .5;
            float k = 1 - (float) Math.exp(-dt * 6);
            lookYaw += ((watch ? Math.max(-60, Math.min(60, wrap((float) Math.toDegrees(Math.atan2(-tx, tz)) - petYaw))) : 12 * sin(clock * .13f)) - lookYaw) * k;
            lookPitch += ((watch ? (float) Math.toDegrees(Math.atan2(p[1] + 1.5 - pet[1] - .4, near)) * .8f : 0) - lookPitch) * k;
        }
    }

    static double dist(double[] a, double[] b) { double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2]; return Math.sqrt(x * x + y * y + z * z); }

    private static float wrap(float a) { return ((a + 180) % 360 + 360) % 360 - 180; }

    private static float sin(float turns) { return (float) Math.sin(turns * 2 * Math.PI); }

    // ---- Zeichnen ----

    /** Statt oder nach dem Umhang des Spiels. Das Koordinatensystem ist das des Spielermodells: 1 = ein Block, y nach unten, vorn ist -z. true = Minecrafts Umhang weglassen. */
    boolean cape(Object pose, Object out, int light, Object who) {
        boolean own = o.emotes.own(who);
        Leute.Mensch m0 = own ? null : o.leute.find(who);
        if (!own && m0 == null) return false;
        Wearer w0 = own ? me : m0.wearer; Object entity = own ? g.player : m0.entity;
        Thing cape = w0.thing(UMHANG), wings = w0.thing(FLUEGEL);
        if (cape == null && wings == null || w0.elytra || Boolean.TRUE.equals(g.call(entity, "invisible"))) return false;
        float back = w0.back, fall = w0.fall;
        Draw d = new Draw(pose, out, light, entity);
        float[] m = scale(d.start, 1 / 16f), body = own ? o.emotes.body() : m0.play.body;
        if (body != null) m = mul(mul(mul(move(m, body[3], body[4], body[5]), turn(2, body[2])), turn(1, body[1])), turn(0, body[0]));
        float speed = Math.min(1, back / 6);
        if (cape != null) d.add(w0.cloth(cape), move(m, 0, 0, 2.1f));
        if (wings != null) for (int s = -1; s <= 1; s += 2) {
            float open = 34 - 14 * speed + (11 + 9 * speed + Math.min(14, Math.abs(fall) * 2)) * sin(w0.beat);
            float[] w = mul(mul(move(m, s * .6f, 2.5f, cape != null ? 3.6f : 2.5f), turn(1, rad(-s * open))), turn(2, rad(-s * 7)));
            d.add(wings.mesh, mul(w, new float[] {s * .95f, 0, 0, 0, 0, .95f, 0, 0, 0, 0, .95f, 0, 0, 0, 0, 1}));
        }
        d.finish(); drawn[0]++;
        return cape != null;
    }

    /** Beim Zeichnen der Welt, Nullpunkt ist die Kamera. cam ist nur bis 1.13 bekannt, danach kommt sie aus dem Spiel. */
    void world(Object pose, Object out, double[] cam) {
        if (cam == null) cam = g.cameraPosition();
        if (cam == null) return;
        pet(me, g.player, pose, out, cam);
        for (Leute.Mensch m : o.leute.all()) if (!Boolean.TRUE.equals(g.call(m.entity, "invisible"))) pet(m.wearer, m.entity, pose, out, cam);
    }

    private void pet(Wearer w, Object who, Object pose, Object out, double[] cam) {
        Thing t = w.thing(HAUSTIER); double[] pet = w.pet;
        if (t == null || pet == null || who == null || dist(pet, cam) > 64) return;
        float petYaw = w.petYaw, petStep = w.petStep, petMoves = w.petMoves, lookYaw = w.lookYaw, lookPitch = w.lookPitch;
        Draw d = new Draw(pose, out, pose == null ? 0 : g.packedLight(who), who);
        boolean penguin = t.parts.size() > 4 && !t.flies && t.parts.get(2).name.startsWith("fluegel");
        float[] m = mul(move(d.start, (float) (pet[0] - cam[0]), (float) (pet[1] - cam[1]), (float) (pet[2] - cam[2])), turn(1, rad(180 - petYaw)));
        m = scale(m, (t.flies ? .6f : .68f) / 16);
        float s = (float) Math.sin(petStep), swing = petMoves * 38;
        if (penguin) m = mul(m, turn(2, rad(9 * petMoves * s)));
        else if (t.flies) m = mul(m, turn(0, rad(-10 * petMoves)));
        else m = move(m, 0, Math.abs(s) * .6f * petMoves, 0);
        for (Part p : t.parts) {
            float x = 0, y = 0, z = 0;
            switch (p.name) {
                case "kopf": x = lookPitch + 2 * sin(clock * .3f); y = -lookYaw; break;
                case "schwanz": y = 14 * sin(w.wag); x = 4 * sin(clock * .3f); break;
                case "beinVR": case "beinHL": x = t.flies ? 18 + 6 * sin(clock * .6f) : swing * s; break;
                case "beinVL": case "beinHR": x = t.flies ? 18 - 6 * sin(clock * .6f) : -swing * s; break;
                case "fluegelR": z = penguin ? -8 - 22 * petMoves * Math.abs(s) : -(t.id.equals("biene") ? 28 * sin(clock * 9) : t.id.equals("geist") ? 14 * sin(clock * .7f) : 8 + 32 * sin(w.flap)); break;
                case "fluegelL": z = penguin ? 8 + 22 * petMoves * Math.abs(s) : t.id.equals("biene") ? 28 * sin(clock * 9) : t.id.equals("geist") ? 14 * sin(clock * .7f) : 8 + 32 * sin(w.flap); break;
            }
            d.add(p.mesh, move(mul(mul(mul(move(m, p.x, p.y, p.z), turn(2, rad(z))), turn(1, rad(y))), turn(0, rad(x))), -p.x, -p.y, -p.z));
        }
        d.finish(); drawn[1]++;
    }

    private static float rad(float deg) { return (float) Math.toRadians(deg); }

    /** Die Zeichenwege: bis 1.14 direkt OpenGL, bis 1.21.8 ein VertexConsumer, danach sammelt das Spiel Aufträge und ruft später zurück. Gefunden wird alles an den Typen, die Namen wechseln zu oft. */
    private final class Draw {
        final Object pose, out, who; final int light; final float[] start;
        final List<Mesh> meshes = new ArrayList<>(8); final List<float[]> at = new ArrayList<>(8);

        Draw(Object pose, Object out, int light, Object who) { this.who = who; this.pose = pose; this.out = out; this.light = light; start = pose == null ? new float[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1} : matrix(g.call(pose, "last")); }

        void add(Mesh mesh, float[] m) { meshes.add(mesh); at.add(m); }

        void finish() {
            if (pose == null) { direct(); return; }
            if (type == null) bind(out);
            try {
                if (submit == null) emit(buffer.invoke(out, type));
                else submit.invoke(out, pose, type, Proxy.newProxyInstance(Kosmetik.class.getClassLoader(), new Class<?>[] {submit.getParameterTypes()[2]}, (proxy, m, a) -> {
                    if (a != null && a.length == 2) emit(a[1]);
                    else if (m.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    else if (m.getName().equals("equals")) return proxy == a[0];
                    else if (m.getName().equals("toString")) return "Flint";
                    return null;
                }));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }

        void emit(Object vc) {
            try {
                if (vertex == null) bindVertex(vc.getClass());
                float[] q = new float[12];
                for (int k = 0; k < meshes.size(); k++) {
                    Mesh s = meshes.get(k); float[] m = at.get(k);
                    for (int i = 0; i < s.n; i++) {
                        float nx = normal(s, m, i, q), ny = norm[1], nz = norm[2]; int c = s.rgb[i];
                        for (int e = 0; e < 12; e += 3)
                            if (packed) vertex.invokeExact(vc, q[e], q[e + 1], q[e + 2], 0xFF000000 | c, .5f, .5f, 655360, light, nx, ny, nz);
                            else vertex.invokeExact(vc, q[e], q[e + 1], q[e + 2], (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1f, .5f, .5f, 655360, light, nx, ny, nz);
                    }
                }
            } catch (RuntimeException | Error e) { throw e; } catch (Throwable e) { throw new IllegalStateException(e); }
        }

        void direct() {
            float bright = .25f + .75f * g.brightness(who);
            float[] q = new float[12];
            GL11.glPushAttrib(0x00002000 | 0x00000001 | 0x00040000 | 0x00000008); // ENABLE, CURRENT, TEXTURE, POLYGON
            GL13.glActiveTexture(0x84C1); GL11.glDisable(0x0DE1); GL13.glActiveTexture(0x84C0); GL11.glDisable(0x0DE1); // Lichtkarte und Textur aus
            GL11.glDisable(0x0B50); GL11.glDisable(0x0B44); GL11.glDisable(0x0BE2); GL11.glEnable(0x0B71); // LIGHTING, CULL_FACE, BLEND aus, DEPTH_TEST an
            GL11.glBegin(7);
            for (int k = 0; k < meshes.size(); k++) {
                Mesh s = meshes.get(k); float[] m = at.get(k);
                for (int i = 0; i < s.n; i++) {
                    normal(s, m, i, q);
                    float up = out == null ? norm[1] : -norm[1], a = bright * (.72f + .22f * up + .1f * Math.abs(norm[2])); int c = s.rgb[i];
                    GL11.glColor4f((c >> 16 & 255) / 255f * a, (c >> 8 & 255) / 255f * a, (c & 255) / 255f * a, 1);
                    for (int e = 0; e < 12; e += 3) GL11.glVertex3f(q[e], q[e + 1], q[e + 2]);
                }
            }
            GL11.glEnd();
            GL11.glPopAttrib();
        }
    }

    private final float[] norm = new float[3];

    /** Rechnet die vier Ecken nach q und die Normale nach norm. */
    private float normal(Mesh s, float[] m, int i, float[] q) {
        int b = i * 15; float[] v = s.v;
        for (int e = 0; e < 4; e++) for (int r = 0; r < 3; r++) q[e * 3 + r] = m[r] * v[b + e * 3] + m[4 + r] * v[b + e * 3 + 1] + m[8 + r] * v[b + e * 3 + 2] + m[12 + r];
        float l = 0;
        for (int r = 0; r < 3; r++) { norm[r] = m[r] * v[b + 12] + m[4 + r] * v[b + 13] + m[8 + r] * v[b + 14]; l += norm[r] * norm[r]; }
        l = (float) Math.sqrt(l);
        for (int r = 0; r < 3; r++) norm[r] /= l;
        return norm[0];
    }

    private Object type;
    private Method buffer, submit;
    private MethodHandle vertex;
    private boolean packed;
    private Field matrixField;
    private Field[] cells;

    private void bind(Object out) {
        try {
            for (Method m : out.getClass().getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3 && p[2].isInterface() && p[2].getMethods().length == 1 && p[2].getMethods()[0].getParameterTypes().length == 2 && flat(p[2].getMethods()[0].getParameterTypes()[1]) != null) submit = m;
                else if (p.length == 1 && !p[0].isPrimitive() && flat(m.getReturnType()) != null) buffer = m;
            }
            if (submit != null) submit.setAccessible(true); else buffer.setAccessible(true);
            Method make = g.renderType(out.getClass().getClassLoader());
            type = make.invoke(null, id(make.getParameterTypes()[0], "textures/block/snow.png")); // fast reines Weiß, die Farbe kommt aus den Ecken
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** ResourceLocation: bis 1.20 ein Konstruktor, danach statische Methoden */
    private static Object id(Class<?> c, String path) throws ReflectiveOperationException {
        try { return c.getConstructor(String.class).newInstance(path); } catch (NoSuchMethodException e) { }
        for (Method m : c.getMethods()) if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == c && m.getParameterTypes().length == 1 && m.getParameterTypes()[0] == String.class) { Object r = m.invoke(null, path); if (r != null) return r; }
        throw new NoSuchMethodException(c.getName());
    }

    /** Die Methode, die eine Ecke mit allem auf einmal nimmt */
    private static Method flat(Class<?> c) {
        if (c.isPrimitive()) return null;
        for (Method m : c.getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (m.getReturnType() != void.class || p.length != 11 && p.length != 14) continue;
            StringBuilder s = new StringBuilder();
            for (Class<?> x : p) s.append(x == float.class ? 'F' : x == int.class ? 'I' : '?');
            if (s.toString().equals("FFFIFFIIFFF") || s.toString().equals("FFFFFFFFFIIFFF")) return m;
        }
        return null;
    }

    private void bindVertex(Class<?> c) throws IllegalAccessException {
        Method m = flat(c);
        m.setAccessible(true);
        packed = m.getParameterTypes().length == 11;
        MethodType t = MethodType.methodType(void.class, m.getParameterTypes()).insertParameterTypes(0, Object.class);
        for (Class<?> i = c; ; i = i.getSuperclass()) { // über die Schnittstelle, denn nicht jeder Zeichner hat dieselbe Klasse
            if (i == null) { vertex = MethodHandles.lookup().unreflect(m).asType(t); return; }
            for (Class<?> f : i.getInterfaces()) { Method n = flat(f); if (n != null) { n.setAccessible(true); vertex = MethodHandles.lookup().unreflect(n).asType(t); return; } }
        }
    }

    /** Liest die Matrix spaltenweise. JOML (ab 1.19.3) legt sie so ab, Minecrafts eigene Klasse davor zeilenweise. */
    private float[] matrix(Object last) {
        try {
            if (matrixField == null) for (Field f : last.getClass().getDeclaredFields()) {
                List<Field> l = new ArrayList<>();
                for (Field x : f.getType().getDeclaredFields()) if (x.getType() == float.class && !Modifier.isStatic(x.getModifiers())) { x.setAccessible(true); l.add(x); }
                if (l.size() == 16) { f.setAccessible(true); matrixField = f; cells = l.toArray(new Field[0]); }
            }
            Object m = matrixField.get(last);
            float[] r = new float[16];
            boolean joml = matrixField.getType().getName().startsWith("org.joml.");
            for (int i = 0; i < 16; i++) r[joml ? i : i % 4 * 4 + i / 4] = cells[i].getFloat(m);
            return r;
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    private static float[] mul(float[] a, float[] b) { float[] r = new float[16]; for (int c = 0; c < 4; c++) for (int w = 0; w < 4; w++) for (int i = 0; i < 4; i++) r[c * 4 + w] += a[i * 4 + w] * b[c * 4 + i]; return r; }

    private static float[] move(float[] m, float x, float y, float z) { float[] r = m.clone(); for (int i = 0; i < 4; i++) r[12 + i] += m[i] * x + m[4 + i] * y + m[8 + i] * z; return r; }

    private static float[] scale(float[] m, float s) { float[] r = m.clone(); for (int i = 0; i < 12; i++) r[i] *= s; return r; }

    private static float[] turn(int axis, float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return axis == 0 ? new float[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1} : axis == 1 ? new float[] {c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1} : new float[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }

    // ---- Flächen bauen ----

    /** a und b spannen die Fläche von der Ecke aus auf, n zeigt nach außen. */
    private static void quad(Mesh m, float x, float y, float z, float ax, float ay, float az, float bx, float by, float bz, float nx, float ny, float nz, int rgb) {
        if (m.n == m.rgb.length) { m.rgb = Arrays.copyOf(m.rgb, m.n * 2); m.v = Arrays.copyOf(m.v, m.n * 30); }
        if ((ay * bz - az * by) * nx + (az * bx - ax * bz) * ny + (ax * by - ay * bx) * nz < 0) { float t = ax; ax = bx; bx = t; t = ay; ay = by; by = t; t = az; az = bz; bz = t; }
        float[] q = {x, y, z, x + ax, y + ay, z + az, x + ax + bx, y + ay + by, z + az + bz, x + bx, y + by, z + bz, nx, ny, nz};
        System.arraycopy(q, 0, m.v, m.n * 15, 15); m.rgb[m.n++] = rgb;
    }

    /** Zeilen eines Umhangs, da folgt nach je 16 das nächste Bild */
    private static final int CAPE = 16;

    private static void weave(List<String[]> rows, Thing t) {
        if (t.rate == 0) { t.mesh = grid(rows); return; }
        t.frames = new int[rows.size() / CAPE][];
        for (int i = 0; i < t.frames.length; i++) { Mesh m = grid(rows.subList(i * CAPE, (i + 1) * CAPE)); t.frames[i] = m.rgb; if (i == 0) t.mesh = m; } // überall dieselben Flächen, nur die Farben wechseln
    }

    /** Eine Fläche aus Punkten: Ecke, Schritt nach rechts, Schritt nach unten, Punkte je Zeile, Farben */
    private static void face(Part p, String[] s) {
        float[] f = new float[9]; for (int i = 0; i < 9; i++) f[i] = Float.parseFloat(s[i + 1]);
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

    private static boolean empty(List<String[]> rows, int x, int y) { return y < 0 || y >= rows.size() || x < 0 || x >= rows.get(y).length || rows.get(y)[x].equals("-"); }

    private static int dim(int rgb, float f) { return (int) ((rgb >> 16 & 255) * f) << 16 | (int) ((rgb >> 8 & 255) * f) << 8 | (int) ((rgb & 255) * f); }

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
