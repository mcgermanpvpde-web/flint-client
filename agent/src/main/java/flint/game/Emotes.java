package flint.game;

import flint.Hooks;
import java.util.IdentityHashMap;
import java.util.Map;

/** Emotes: das Auswahlrad und die Bewegungen. Sie drehen nur das Modell. Andere sehen sie, wenn sie auch Flint haben, siehe Leute. */
final class Emotes {
    /** Körperteile, danach zwei Gruppen: WAIST dreht alles über der Hüfte, ROOT die ganze Figur. */
    private static final int HEAD = 0, BODY = 1, RA = 2, LA = 3, RL = 4, LL = 5, WAIST = 6, ROOT = 7;
    private static final String[] PARTS = {"head", "body", "rightArm", "leftArm", "rightLeg", "leftLeg"}, AXES = {"xRot", "yRot", "zRot", "px", "py", "pz"};
    /** Drehpunkte der Körperteile, 16 Einheiten sind ein Block. y zeigt nach unten, vorn ist -z, die rechte Hand hat negatives x. */
    private static final float[][] PIVOT = {{0, 0, 0}, {0, 0, 0}, {-5, 2, 0}, {5, 2, 0}, {-1.9f, 12, 0}, {1.9f, 12, 0}};
    private static final float HIP = 12, IN = .18f, OUT = .25f;

    /** Setzt je Teil Drehung x, y, z in Grad und Verschiebung x, y, z. t läuft in Sekunden. */
    interface Move { void at(float t, float[][] p); }

    /** Was ein Spieler gerade macht */
    static final class Play {
        Emote now; float time, weight; boolean stopping; private long start; float[][] pose = new float[8][6];
        /** Wie der Oberkörper zuletzt stand, damit Umhang und Flügel jede Bewegung mitmachen: Drehung, Drehpunkt */
        float[] body, /** Genauso der Kopf, darauf sitzt der Hut */ head;

        void begin(Emote e, float at) { now = e; time = at; stopping = false; }

        /** false = vorbei */
        boolean move(float dt) {
            time += dt;
            if (now.secs > 0 && time >= now.secs) { time = now.secs; stopping = true; }
            weight = Math.max(0, Math.min(1, weight + (stopping ? -dt / OUT : dt / IN)));
            if (stopping && weight == 0) { now = null; return false; }
            pose = Emotes.pose(now, time);
            return true;
        }
    }

    static final class Emote {
        /** secs = 0: läuft, bis man sich bewegt. look: Der Kopf folgt weiter dem Blick. */
        final String name; final float secs; final boolean look; final Move move;
        Emote(String name, float secs, boolean look, Move move) { this.name = name; this.secs = secs; this.look = look; this.move = move; }
    }

    private static final Emote[] ALL = {
        new Emote("Winken", 2.8f, true, (t, p) -> {
            float up = k(t, 0, 0, .35, 1, 2.3, 1, 2.8, 0);
            set(p[RA], 0, 0, up * (150 + 22 * sin(t * 2.2f))); set(p[LA], 0, 0, -4 * up); set(p[HEAD], 0, 0, -8 * up); set(p[WAIST], 0, 0, -3 * up);
        }),
        new Emote("Klatschen", 0, true, (t, p) -> {
            float c = Math.abs(sin(t * 1.5f)), in = 27 - 36 * c;
            set(p[RA], -72, -in, 0); set(p[LA], -72, in, 0); set(p[HEAD], 4 * c, 0, 0); p[ROOT][4] = -.4f * c;
        }),
        new Emote("Jubeln", 0, true, (t, p) -> {
            float j = Math.abs(sin(t * .9f)), s = sin(t * 3.6f);
            set(p[RA], 0, 0, 158 + 14 * s); set(p[LA], 0, 0, -158 + 14 * s); set(p[HEAD], -14, 0, 0);
            p[ROOT][4] = -7 * j; set(p[RL], 14 * j, 0, 7 * j); set(p[LL], 14 * j, 0, -7 * j);
        }),
        new Emote("Verbeugen", 2.6f, false, (t, p) -> {
            float b = k(t, 0, 0, .7, 1, 1.7, 1, 2.6, 0);
            set(p[WAIST], 52 * b, 0, 0); set(p[HEAD], 16 * b, 0, 0); set(p[RA], -48 * b, -62 * b, 0); set(p[LA], 38 * b, 0, -16 * b); p[RA][5] = -1.5f * b; set(p[RL], 10 * b, 0, 0);
        }),
        new Emote("Salutieren", 2.6f, true, (t, p) -> {
            float b = k(t, 0, 0, .25, 1, 2.1, 1, 2.6, 0);
            set(p[RA], -144 * b, -14 * b, 8 * b); set(p[LA], 0, 0, 0); set(p[HEAD], -4 * b, 0, 0); set(p[RL], 0, 0, -2 * b); set(p[LL], 0, 0, 2 * b);
        }),
        new Emote("Tanzen", 0, true, (t, p) -> {
            float a = sin(t), b = sin(t * 2), up = Math.abs(a);
            set(p[ROOT], 0, 20 * a, 0); p[ROOT][3] = 2.4f * a; p[ROOT][4] = -1.6f * Math.abs(b);
            set(p[WAIST], 0, 16 * a, 7 * a); set(p[HEAD], 7 * Math.abs(b), 0, -9 * a);
            set(p[RA], -30 - 105 * Math.max(0, a), 0, 18 + 20 * up); set(p[LA], -30 - 105 * Math.max(0, -a), 0, -18 - 20 * up);
            set(p[RL], -26 * Math.max(0, b), 0, 5); set(p[LL], -26 * Math.max(0, -b), 0, -5);
        }),
        new Emote("Roboter", 0, false, (t, p) -> {
            float[] r = {-90, -90, 0, -150}, l = {0, -90, -90, -20}, h = {0, 32, -32, 0}, w = {0, 14, -14, 0}; // vier ruckartige Posen
            set(p[RA], step(t, r), 0, 4); set(p[LA], step(t, l), 0, -4); set(p[HEAD], 0, step(t, h), 0); set(p[WAIST], 0, step(t, w), 0); p[ROOT][4] = .25f * sin(t * 6);
        }),
        new Emote("Hampelmann", 0, true, (t, p) -> {
            float o = .5f - .5f * (float) Math.cos(t * 1.3f * 2 * Math.PI), j = Math.abs(sin(t * 1.3f));
            set(p[RA], 0, 0, 8 + 150 * o); set(p[LA], 0, 0, -8 - 150 * o); set(p[RL], 0, 0, 22 * o); set(p[LL], 0, 0, -22 * o); p[ROOT][4] = -4 * j + 1.1f * o;
        }),
        new Emote("Salto", 1.7f, false, (t, p) -> {
            float crouch = k(t, 0, 0, .3, 1, .45, 0, 1.15, 0, 1.3, 1, 1.7, 0), air = Math.max(0, Math.min(1, (t - .42f) / .75f)), tuck = k(t, .45, 0, .65, 1, .95, 1, 1.15, 0);
            p[ROOT][4] = 2.6f * crouch - 20 * 4 * air * (1 - air); p[ROOT][0] = -k(t, .46, 0, 1.13, 360);
            set(p[WAIST], 22 * crouch + 14 * tuck, 0, 0); set(p[HEAD], -14 * crouch + 20 * tuck, 0, 0);
            float arms = 40 * crouch - 70 * tuck - k(t, .3, 0, .48, 150, .65, 0); set(p[RA], arms, 0, 6); set(p[LA], arms, 0, -6);
            float legs = -38 * crouch - 88 * tuck; set(p[RL], legs, 0, 0); set(p[LL], legs, 0, 0);
        }),
        new Emote("Meditieren", 0, false, (t, p) -> {
            float f = k(t, 0, 0, 1.2, 1), s = sin(t * .3f);
            p[ROOT][4] = 9 * k(t, 0, 0, .6, 1) - (13 + 1.6f * s) * f; set(p[RL], -80, -36, 0); set(p[LL], -88, 36, 0);
            set(p[RA], -38, 0, 24 + 2 * s); set(p[LA], -38, 0, -24 - 2 * s); set(p[HEAD], 9 + 2 * s, 0, 0);
        }),
        new Emote("Sitzen", 0, true, (t, p) -> {
            float s = sin(t * .25f);
            p[ROOT][4] = 10; set(p[LL], -86, -14, 0); set(p[WAIST], -10 + s, 0, 0); set(p[RA], 26, 0, 14); set(p[LA], 26, 0, -14); set(p[RL], -86, 14, 3 * sin(t * .8f)); set(p[HEAD], 8, 0, 0);
        }),
        new Emote("Otter", 0, false, (t, p) -> { // treibt auf dem Rücken, klopft eine Muschel auf und rollt sich ab und zu
            float s = sin(t * .35f), u = t % 7, roll = k(u, 4.8, 0, 6, 360), knock = u < 4.5f ? Math.max(0, sin(t * 2.4f)) : 0;
            set(p[ROOT], -90 + 4 * s, roll, 0); p[ROOT][4] = 8.5f + .8f * s; p[ROOT][5] = -4;
            set(p[RA], -72 - 34 * knock, -40, 0); set(p[LA], -72, 40, 0); set(p[HEAD], 24, 0, 6 * s);
            set(p[RL], -12 + 11 * sin(t * .9f), 0, 4); set(p[LL], -12 - 11 * sin(t * .9f), 0, -4);
        }),
    };

    private final Overlay o;
    private final Game g;
    /** Das Rad ist offen. */
    boolean open;
    private int hover = -1;
    private long openedAt, previewAt, last = System.nanoTime();
    private double openX, openY;
    private final float[] hot = new float[ALL.length];
    private final Play me = new Play();
    private Emote preview;
    private float previewTime;
    private double[] start;
    private Object camera;
    private int self, posed;
    /** Modelle teilen sich alle Spieler. Was gerade verstellt ist, kommt vor der nächsten Figur zurück: [Teil][Achse], Stelle 6 ist die Hutschicht. */
    private final Map<Object, float[][]> changed = new IdentityHashMap<>();
    private Gl owner;
    private Gl.Tex figure, title;
    private Gl.Tex[] names;
    private String titleShown;

    Emotes(Overlay o) { this.o = o; g = o.game; }

    boolean available() { return Hooks.poses && g.field(g.options, "camera") != null; }

    // ---- Ablauf ----

    void play(int i) { me.begin(ALL[i], 0); o.leute.emote(ALL[i].name); start = g.position(); if (view() == 0) { camera = g.field(g.options, "camera"); view(2); } }

    void stop() { if (me.now == null || me.stopping) return; me.stopping = true; o.leute.emote("-"); }

    /** Ein anderer Spieler macht seit secs Sekunden dieses Emote. Dieselbe Nachricht kommt auch, wenn er sich nur umzieht. */
    void other(Play p, String name, float secs) {
        long at = System.currentTimeMillis() - (long) (secs * 1000);
        if (name.equals("-")) { p.stopping = true; p.start = 0; return; }
        if (Math.abs(at - p.start) < 1500 && (p.now == null || p.now.name.equals(name))) return;
        for (Emote e : ALL) if (e.name.equals(name) && (e.secs == 0 || secs < e.secs)) { p.begin(e, Math.max(0, secs)); p.start = at; }
    }

    /** Für die Tests: wie oft das eigene Modell verstellt wurde und aus welcher Sicht man schaut */
    String state() { return "modelle=" + posed + " sicht=" + view(); }

    String playing() { return me.now == null ? null : me.now.name; }

    /** 0 = aus den Augen, 1 = von hinten, 2 = von vorn */
    private int view() { Object c = g.field(g.options, "camera"); return c instanceof Enum ? ((Enum<?>) c).ordinal() : c instanceof Integer ? (Integer) c : 0; }

    void view(int v) { Object c = g.field(g.options, "camera"); if (c != null) g.set(g.options, "camera", c instanceof Enum ? c.getClass().isEnum() ? c.getClass().getEnumConstants()[v] : c.getClass().getSuperclass().getEnumConstants()[v] : (Object) v); }

    /** Einmal pro Frame. */
    void tick() {
        long n = System.nanoTime();
        float dt = Math.min(.1f, (n - last) / 1e9f);
        last = n;
        if (open && (!g.world || g.screen != null)) o.toggleWheel(false);
        Object id = g.world ? g.call(g.player, "getId") : null;
        self = id instanceof Integer ? (Integer) id : -1;
        for (Leute.Mensch m : o.leute.all()) if (m.play.now != null) m.play.move(dt);
        if (me.now == null) return;
        if (!g.world) { if (camera != null) view(0); stop(); me.now = null; camera = null; me.weight = 0; return; }
        double[] p = g.position();
        boolean first = view() == 0; // mit F5 zurück in die eigenen Augen
        if (first || p == null || start == null || Math.abs(p[0] - start[0]) + Math.abs(p[1] - start[1]) + Math.abs(p[2] - start[2]) > .3 || moving() || Boolean.TRUE.equals(g.pressed("sneak")) || !o.mods.emotes.on) stop();
        if (first) camera = null;
        if (first) { me.now = null; me.weight = 0; }
        else if (!me.move(dt)) { if (camera != null) view(0); camera = null; o.leute.emote("-"); }
    }

    /** Auch wer gegen eine Wand läuft, will weg. Andere Tasten als die üblichen erkennt die Position. */
    private boolean moving() { return !open && (o.down('W') || o.down('A') || o.down('S') || o.down('D') || o.down(' ')); }

    /** Aus den Haken am Anfang und Ende von setupAnim. who ist je nach Version die Figur selbst oder ab 1.21.2 ihr Zustand mit der Nummer. */
    void pose(Object model, Object who, boolean begin) {
        if (begin) {
            float[][] old = changed.isEmpty() ? null : changed.remove(model);
            if (old != null) for (int i = 0; i < 7; i++) { Object part = g.field(model, i < 6 ? PARTS[i] : "hat"); if (part != null && old[i] != null) write(part, old[i]); }
            return;
        }
        boolean own = own(who);
        Leute.Mensch m = own ? null : o.leute.find(who);
        if (!own && m == null) return;
        Play p = own ? me : m.play;
        if (p.now == null || !own && !o.mods.emotes.on) { Object b = g.field(model, "body"), h = g.field(model, "head"); p.body = b == null ? null : read(b); p.head = h == null ? null : read(h); return; }
        boolean entity = own ? who == g.player : who == m.entity;
        Object[] part = new Object[7];
        for (int i = 0; i < 6; i++) if ((part[i] = g.field(model, PARTS[i])) == null) return;
        if (entity) part[6] = g.field(model, "hat"); // ab 1.21.2 hängt sie am Kopf
        float[][] old = new float[7][];
        for (int i = 0; i < 7; i++) if (part[i] != null) old[i] = read(part[i]);
        changed.put(model, old); posed++;
        float[] v = new float[6];
        for (int i = 0; i < 6; i++) { place(i, old[i], p.pose, p.weight, p.now.look, v); write(part[i], v); if (i == BODY) p.body = v.clone(); if (i == HEAD) p.head = v.clone(); if (i == 0 && part[6] != null) write(part[6], v); }
    }

    /** Ist das der eigene Spieler oder sein Zustand? */
    boolean own(Object who) {
        if (who == null || who == g.player) return who != null;
        Object id = g.field(who, "stateId");
        return id instanceof Integer && (Integer) id == self;
    }

    float[] body() { return me.body; }

    float[] head() { return me.head; }

    private float[] read(Object part) { float[] v = new float[6]; for (int a = 0; a < 6; a++) v[a] = (Float) g.field(part, AXES[a]); return v; }

    private void write(Object part, float[] v) { for (int a = 0; a < 6; a++) g.set(part, AXES[a], v[a]); }

    // ---- Rechnen ----

    private static float sin(float turns) { return (float) Math.sin(turns * 2 * Math.PI); }

    private static void set(float[] p, float x, float y, float z) { p[0] = x; p[1] = y; p[2] = z; }

    /** Weicher Verlauf durch Paare aus Zeit und Wert */
    private static float k(float t, double... p) {
        if (t <= p[0]) return (float) p[1];
        for (int i = 2; i < p.length; i += 2) if (t < p[i]) { double f = (t - p[i - 2]) / (p[i] - p[i - 2]); return (float) (p[i - 1] + (p[i + 1] - p[i - 1]) * f * f * (3 - 2 * f)); }
        return (float) p[p.length - 1];
    }

    /** Springt alle 0.6 Sekunden zur nächsten Stellung, die Bewegung selbst dauert nur kurz. */
    private static float step(float t, float[] v) { int i = (int) (t / .6f); float f = Math.min(1, t % .6f / .14f); return v[(i + v.length - 1) % v.length] * (1 - f) + v[i % v.length] * f; }

    private static float[][] pose(Emote e, float t) { float[][] p = new float[8][6]; e.move.at(t, p); return p; }

    /** Ergebnis out: Drehung im Bogenmaß und Drehpunkt für Minecraft. old ist, was das Spiel selbst gesetzt hat, w blendet dazwischen über. */
    private static void place(int i, float[] old, float[][] p, float w, boolean look, float[] out) {
        double rad = Math.PI / 180;
        double[] r = new double[3], at = new double[3];
        for (int a = 0; a < 3; a++) { r[a] = old[a] * (i == HEAD && look ? 1 : 1 - w) + p[i][a] * rad * w; at[a] = old[a + 3] + p[i][a + 3] * w; }
        double[] m = mul(mul(rot(2, r[2]), rot(1, r[1])), rot(0, r[0]));
        for (int group = WAIST; group <= ROOT; group++) {
            if (group == WAIST && i >= RL) continue;
            double[] q = new double[3];
            for (int a = 0; a < 3; a++) q[a] = ((p[group][a] + 180) % 360 + 360) % 360 - 180; // eine volle Drehung ist wieder gerade
            double[] n = mul(mul(rot(0, q[0] * w * rad), rot(1, q[1] * w * rad)), rot(2, q[2] * w * rad));
            at = turn(n, at[0], at[1] - HIP, at[2]);
            at[1] += HIP;
            for (int a = 0; a < 3; a++) at[a] += p[group][a + 3] * w;
            m = mul(n, m);
        }
        double y = Math.asin(Math.max(-1, Math.min(1, -m[6])));
        boolean lock = Math.abs(m[6]) > .99999;
        out[0] = (float) (lock ? Math.atan2(-m[5], m[4]) : Math.atan2(m[7], m[8])); out[1] = (float) y; out[2] = (float) (lock ? 0 : Math.atan2(m[3], m[0]));
        for (int a = 0; a < 3; a++) out[a + 3] = (float) at[a];
    }

    private static double[] rot(int axis, double a) {
        double c = Math.cos(a), s = Math.sin(a);
        return axis == 0 ? new double[] {1, 0, 0, 0, c, -s, 0, s, c} : axis == 1 ? new double[] {c, 0, s, 0, 1, 0, -s, 0, c} : new double[] {c, -s, 0, s, c, 0, 0, 0, 1};
    }

    private static double[] mul(double[] a, double[] b) { double[] r = new double[9]; for (int i = 0; i < 9; i++) for (int j = 0; j < 3; j++) r[i] += a[i / 3 * 3 + j] * b[j * 3 + i % 3]; return r; }

    private static double[] turn(double[] m, double x, double y, double z) { return new double[] {m[0] * x + m[1] * y + m[2] * z, m[3] * x + m[4] * y + m[5] * z, m[6] * x + m[7] * y + m[8] * z}; }

    // ---- Auswahlrad ----

    /** Maße in Schriftpixeln: halbe Achsen des Rads, Größe eines Felds, Radius der Mitte */
    private static final int RX = 132, RY = 88, TW = 62, TH = 17, MID = 46, FW = 76, FH = 72;

    void opened() { openedAt = System.nanoTime(); openX = o.p.mx; openY = o.p.my; hover = -1; preview = null; java.util.Arrays.fill(hot, 0); }

    private int scale() { return Math.max(1, Math.min(o.w() / (2 * RX + TW + 8), o.h() / (2 * RY + TH + 30))); }

    private void point() {
        double x = (o.p.mx - o.w() / 2d) / RX, y = (o.p.my - o.h() / 2d) / RY, s = scale();
        hover = Math.hypot(x, y) < .55 * s ? -1 : Math.floorMod((int) Math.round(Math.atan2(x, -y) / (2 * Math.PI) * ALL.length), ALL.length);
    }

    /** Klick: außen startet das Emote, in der Mitte hört es auf. */
    void choose() { point(); int i = hover; o.toggleWheel(false); if (i >= 0) play(i); else stop(); }

    /** Taste losgelassen. Wer sie gehalten und die Maus bewegt hat, wählt damit aus. */
    void released() { point(); if (hover >= 0 && System.nanoTime() - openedAt > 250_000_000L && Math.hypot(o.p.mx - openX, o.p.my - openY) > 8) choose(); }

    void draw(Gl gl) {
        if (owner != gl) {
            owner = gl; figure = gl.new Tex(); title = gl.new Tex(); titleShown = null; names = new Gl.Tex[ALL.length];
            for (int i = 0; i < ALL.length; i++) { Canvas c = new Canvas(TW, 9); c.center(ALL[i].name, TW / 2, 0, 0xFFFFFF); (names[i] = gl.new Tex()).set(c); }
        }
        point();
        long t = System.nanoTime();
        float dt = Math.min(.1f, (t - previewAt) / 1e9f), fade = Math.min(1, (t - openedAt) / 120e6f), k = 1 - (float) Math.exp(-dt * 20);
        previewAt = t;
        int s = scale(), cx = o.w() / 2, cy = o.h() / 2;
        gl.round(0, 0, o.w(), o.h(), 0, 0, 0x50000000, 0x50000000, fade);
        for (int i = 0; i < ALL.length; i++) {
            hot[i] += ((i == hover ? 1 : 0) - hot[i]) * k;
            double a = i * 2 * Math.PI / ALL.length, grow = .9 + .1 * fade;
            float x = Math.round(cx + Math.sin(a) * RX * s * grow) - TW * s / 2f, y = Math.round(cy - Math.cos(a) * RY * s * grow) - TH * s / 2f;
            gl.round(x, y, TW * s, TH * s, 6 * s, 0, 0xF2242120, 0xF6131211, fade);
            gl.round(x, y, TW * s, TH * s, 6 * s, 0, 0xFFFFA24D, 0xFFF2762E, fade * hot[i]);
            gl.round(x, y, TW * s, TH * s, 6 * s, Math.max(1, s / 2f), 0x40FFFFFF, 0x12FFFFFF, fade);
            gl.draw(names[i], x, y + 5 * s, TW * s, 9 * s, fade);
        }
        gl.round(cx - MID * s, cy - MID * s, 2 * MID * s, 2 * MID * s, MID * s, 0, 0xF2242120, 0xF6131211, fade);
        gl.round(cx - MID * s, cy - MID * s, 2 * MID * s, 2 * MID * s, MID * s, Math.max(1, s / 2f), 0x80FFA24D, 0x30F2762E, fade);
        Emote e = hover >= 0 ? ALL[hover] : null;
        if (e != preview) { preview = e; previewTime = 0; }
        previewTime += dt;
        if (e != null && e.secs > 0 && previewTime > e.secs + .4f) previewTime = 0;
        figure.set(figure(e == null ? new float[8][6] : pose(e, e.secs > 0 ? Math.min(e.secs, previewTime) : previewTime), e == null ? 1 : Math.min(1, previewTime / IN)));
        gl.draw(figure, cx - FW * s / 2f, cy - FH * s / 2f - 3 * s, FW * s, FH * s, fade);
        String text = e != null ? "Klicken zum Starten" : me.now != null ? "Mitte: Aufhören" : "Wähle ein Emote";
        if (!text.equals(titleShown)) { titleShown = text; Canvas c = new Canvas(120, 9); c.center(text, 60, 0, 0xFFFFFF); title.set(c); }
        gl.draw(title, cx - 60 * s, cy - (RY + TH / 2 + 15) * s, 120 * s, 9 * s, fade);
    }

    /** Je Teil: Ecke zum Drehpunkt, Größe, Farbe */
    private static final int[][] BOXES = {{-4, -8, -4, 8, 8, 8, 0xE0AC7E}, {-4, 0, -2, 8, 12, 4, 0xF2762E}, {-3, -2, -2, 4, 12, 4, 0xFFA24D}, {-1, -2, -2, 4, 12, 4, 0xFFA24D}, {-2, 0, -2, 4, 12, 4, 0x5A534C}, {-2, 0, -2, 4, 12, 4, 0x4A443E}};

    /** Kleine Figur zur Vorschau, schräg von vorn. Die Quader werden Punkt für Punkt auf die Fläche gesetzt, der vorderste gewinnt. */
    static Canvas figure(float[][] pose, float w) {
        Canvas c = new Canvas(FW, FH);
        float[] depth = new float[c.px.length], v = new float[6];
        java.util.Arrays.fill(depth, 1e9f);
        double[] cam = mul(rot(0, .22), rot(1, .5));
        for (int i = 0; i < 6; i++) {
            float[] old = {0, 0, 0, PIVOT[i][0], PIVOT[i][1], PIVOT[i][2]};
            place(i, old, pose, w, true, v);
            double[] m = mul(mul(rot(2, v[2]), rot(1, v[1])), rot(0, v[0])), q = mul(cam, m), at = turn(cam, v[3], v[4] - 8, v[5]);
            int[] b = BOXES[i];
            for (int side = 0; side < 6; side++) {
                int a = side / 2, a1 = (a + 1) % 3, a2 = (a + 2) % 3;
                double sign = side % 2 * 2 - 1, nx = q[a] * sign, ny = q[3 + a] * sign, nz = q[6 + a] * sign;
                if (nz >= 0) continue; // zeigt weg
                double light = Math.max(.45, Math.min(1.1, .62 - .38 * ny - .25 * nz - .15 * nx));
                double[] u = new double[3];
                u[a] = b[a] + side % 2 * b[3 + a];
                for (double d = .2; d < b[3 + a1]; d += .4) for (double e = .2; e < b[3 + a2]; e += .4) {
                    u[a1] = b[a1] + d; u[a2] = b[a2] + e;
                    double[] r = turn(q, u[0], u[1], u[2]);
                    int x = (int) Math.floor(FW / 2d + (r[0] + at[0]) * 1.35), y = (int) Math.floor(FH / 2d + (r[1] + at[1]) * 1.35);
                    if (x < 0 || y < 0 || x >= FW || y >= FH) continue;
                    float z = (float) (r[2] + at[2]);
                    if (z >= depth[y * FW + x]) continue;
                    depth[y * FW + x] = z;
                    boolean face = i == HEAD && side == 4, eye = face && u[1] > -4.4 && u[1] < -3 && Math.abs(Math.abs(u[0]) - 2) < .9, hair = i == HEAD && (u[1] < -6 || side == 5);
                    int rgb = eye ? 0x2A1304 : hair ? 0x6B3F22 : b[6], o = 0xFF;
                    for (int s = 16; s >= 0; s -= 8) o = o << 8 | (int) Math.min(255, (rgb >> s & 255) * light);
                    c.px[y * FW + x] = o;
                }
            }
        }
        return c;
    }
}
