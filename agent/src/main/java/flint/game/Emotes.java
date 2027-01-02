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
    static final float[][] PIVOT = {{0, 0, 0}, {0, 0, 0}, {-5, 2, 0}, {5, 2, 0}, {-1.9f, 12, 0}, {1.9f, 12, 0}};
    private static final float HIP = 12, IN = .18f, OUT = .25f;

    /** Setzt je Teil Drehung x, y, z in Grad und Verschiebung x, y, z. t läuft in Sekunden. */
    interface Move { void at(float t, float[][] p); }

    /** Was ein Spieler gerade macht */
    static final class Play {
        Emote now; float time, weight; boolean stopping; private long start; float[][] pose = new float[8][6];
        /** Zu zweit: der Partner, wie lange es schon gemeinsam läuft, wie weit man zueinander gerückt ist (0 bis 1), Drehung in Grad und Verschiebung dorthin, und wer welche Rolle hat */
        Play mit; float gemeinsam = -1, nah, dreh, mx, mz; int rolle; private double[] ort; private double rumpf;
        /** Wie der Oberkörper zuletzt stand, damit Umhang und Flügel jede Bewegung mitmachen: Drehung, Drehpunkt */
        float[] body, /** Genauso der Kopf, darauf sitzt der Hut */ head;

        void begin(Emote e, float at) { now = e; time = at; stopping = false; mit = null; gemeinsam = -1; nah = 0; }

        /** false = vorbei */
        boolean move(float dt) {
            time += dt;
            if (now.warte != null) {
                if (gemeinsam >= 0) { gemeinsam += dt; if (now.secs > 0 && gemeinsam >= now.secs + VORLAUF) stopping = true; }
                nah = Math.max(0, Math.min(1, nah + (gemeinsam >= 0 ? dt : -dt) / NAH));
            } else if (now.secs > 0 && time >= now.secs) { time = now.secs; stopping = true; }
            weight = Math.max(0, Math.min(1, weight + (stopping ? -dt / OUT : dt / IN)));
            if (stopping && weight == 0) { now = null; return false; }
            pose = now.warte == null ? Emotes.pose(now, time) : zuZweit(this);
            return true;
        }
    }

    static final class Emote {
        /** secs = 0: läuft, bis man sich bewegt. look: Der Kopf folgt weiter dem Blick. */
        final String name; final float secs; final boolean look; final Move move;
        /** Nur bei Emotes zu zweit: die Haltung, bis der andere mitmacht, die Bewegung je Rolle und wie weit beide dabei auseinander stehen, in Blöcken. moment: daran erkennt man es auf dem Bild */
        Move warte; Move[] paar; float abstand, moment;
        Emote(String name, float secs, boolean look, Move move) { this.name = name; this.secs = secs; this.look = look; this.move = move; }
        Emote(String name, float secs, float abstand, float moment, Move warte, Move a, Move b) { this(name, secs, false, a); this.abstand = abstand; this.moment = moment; this.warte = warte; paar = new Move[] {a, b}; }
    }

    static final Emote[] ALL = {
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

    // ---- Zu zweit: Beide machen nebeneinander dasselbe Emote, dann drehen sie sich zueinander, und es geht los. ROOT darf hier nur y drehen und verschieben. ----

    /** So nah muss jemand stehen, in Blöcken, so lange rücken beide zusammen, und so viel später geht es los */
    private static final float NEBENAN = 3.5f, NAH = .45f, VORLAUF = .4f;

    private static final Move KLATSCH = (t, p) -> {
        float aus = k(t, 0, 0, .3, 1, .5, 1, .62, 0), hin = k(t, .45, 0, .62, 1, .95, 1, 1.5, 0), stoss = k(t, .6, 0, .66, 1, .9, 0);
        set(p[RA], -150 * hin - 165 * aus, -24 * hin, 10 * aus); p[RA][5] = -1.5f * hin; set(p[WAIST], -8 * aus + 4 * hin, 16 * aus - 14 * hin, 0); set(p[LA], 14 * aus, 0, -8 * hin); set(p[HEAD], -14 * hin, 14 * hin, 0);
        p[ROOT][4] = -2.2f * hin + 1.2f * stoss; set(p[RL], 8 * hin, 0, 0); set(p[LL], -8 * hin, 0, 0);
    };
    private static final Move FAUST = (t, p) -> {
        float aus = k(t, 0, 0, .35, 1, .5, 1, .65, 0), hin = k(t, .45, 0, .65, 1, 1, 1, 1.15, 0), weg = k(t, 1, 0, 1.25, 1, 1.9, 1, 2.2, 0), f = sin(t * 5) * weg;
        set(p[RA], 20 * aus - 88 * hin - 120 * weg, -26 * hin + 20 * weg, 22 * weg + 8 * f); set(p[WAIST], 0, 12 * aus - 12 * hin, 0); set(p[HEAD], -4 * hin - 8 * weg, 8 * hin, 0); set(p[LA], 0, 0, -6);
    };
    private static final Move DRUECK = (t, p) -> {
        float a = k(t, 0, 0, .5, 1, 3.3, 1, 3.9, 0), s = sin(t * .45f) * a;
        set(p[RA], -98 * a, -34 * a, -10 * a); set(p[LA], -74 * a, 36 * a, 8 * a); set(p[WAIST], 7 * a, 0, 3 * s); set(p[HEAD], 10 * a, -26 * a, 8 * a); p[ROOT][3] = .5f * s;
    };
    private static final Move SCHUETTEL = (t, p) -> {
        float a = k(t, 0, 0, .4, 1, 2.2, 1, 2.7, 0), u = t > .4f && t < 2.1f ? sin((t - .4f) * 2.4f) : 0;
        set(p[RA], (-62 + 10 * u) * a, -28 * a, 0); set(p[WAIST], 7 * a, -6 * a, 0); set(p[HEAD], (6 + 3 * u) * a, 6 * a, 0); set(p[LA], 4 * a, 0, -5 * a);
    };
    /** Paartanz: einer führt, der andere spiegelt ihn. Beide kreisen dabei um die Mitte. */
    private static Move tanz(int r) {
        return (t, p) -> {
            float a = k(t, 0, 0, .5, 1), s = sin(t * .5f) * a, u = Math.abs(sin(t)) * a, d = r == 0 ? 1 : -1;
            set(p[r == 0 ? LA : RA], -86 * a, d * 10 * a, d * -38 * a); set(p[r == 0 ? RA : LA], -58 * a, d * -30 * a, d * 8 * a);
            set(p[WAIST], 0, 0, d * 5 * s); set(p[HEAD], -3 * a, d * -12 * a, d * 4 * s); p[ROOT][3] = d * 2.6f * s; p[ROOT][4] = -.8f * u;
            set(p[RL], 16 * s, 0, 3 * a); set(p[LL], -16 * s, 0, -3 * a);
        };
    }
    /** Ringelreihen: Hände fassen und hüpfen */
    private static final Move HUEPF = (t, p) -> {
        float a = k(t, 0, 0, .4, 1), h = Math.abs(sin(t * 1.1f)) * a, b = sin(t * 1.1f) * a;
        set(p[RA], (-76 - 14 * h) * a, 2 * a, 12 * a); set(p[LA], (-76 - 14 * h) * a, -2 * a, -12 * a); p[ROOT][4] = -4.5f * h; set(p[HEAD], -8 * h, 0, 5 * b); set(p[RL], 26 * Math.max(0, b), 0, 4 * h); set(p[LL], 26 * Math.max(0, -b), 0, -4 * h);
    };

    static final Emote[] PAAR = {
        new Emote("Highfive", 1.5f, 1.1f, .68f, (t, p) -> { float a = k(t, 0, 0, .35, 1); set(p[RA], (-158 + 5 * sin(t * .8f)) * a, 0, 8 * a); set(p[HEAD], -4 * a, 0, 0); set(p[WAIST], 0, 5 * a, 0); }, KLATSCH, KLATSCH),
        new Emote("Faustgruß", 2.2f, 1.25f, .8f, (t, p) -> { float a = k(t, 0, 0, .35, 1); set(p[RA], (-80 + 3 * sin(t * .8f)) * a, -8 * a, 0); }, FAUST, FAUST),
        new Emote("Umarmen", 3.9f, .46f, 1.5f, (t, p) -> { float a = k(t, 0, 0, .45, 1), s = sin(t * .6f); set(p[RA], (-62 + 5 * s) * a, 0, 40 * a); set(p[LA], (-62 + 5 * s) * a, 0, -40 * a); set(p[HEAD], -6 * a, 0, 5 * s * a); }, DRUECK, DRUECK),
        new Emote("Handschlag", 2.7f, 1.2f, 1, (t, p) -> { float a = k(t, 0, 0, .35, 1); set(p[RA], (-58 + 3 * sin(t * .8f)) * a, -12 * a, 0); set(p[WAIST], 4 * a, 0, 0); }, SCHUETTEL, SCHUETTEL),
        new Emote("Paartanz", 0, .78f, 1.6f, (t, p) -> { float a = k(t, 0, 0, .4, 1), s = sin(t * .5f); set(p[LA], -80 * a, 8 * a, -34 * a); set(p[RA], -50 * a, -26 * a, 0); p[ROOT][3] = 1.4f * s * a; set(p[WAIST], 0, 0, 3 * s * a); }, tanz(0), tanz(1)),
        new Emote("Ringelreihen", 0, 1.2f, .7f, (t, p) -> { float a = k(t, 0, 0, .4, 1), h = Math.abs(sin(t * .8f)); set(p[RA], -72 * a, 0, 12 * a); set(p[LA], -72 * a, 0, -12 * a); p[ROOT][4] = -1.4f * h * a; }, HUEPF, HUEPF),
    };
    /** Die beiden Seiten des Rads */
    static final Emote[][] SEITEN = {ALL, PAAR};

    /** So schnell kreisen beide umeinander, in Umdrehungen je Sekunde */
    private static float kreis(Emote e) { return e.name.equals("Paartanz") ? .09f : e.name.equals("Ringelreihen") ? .22f : 0; }

    /** Haltung zu zweit: erst warten, dann gedreht und gerückt die gemeinsame Bewegung */
    private static float[][] zuZweit(Play p) {
        float[][] w = new float[8][6]; p.now.warte.at(p.time, w);
        float f = p.nah * p.nah * (3 - 2 * p.nah);
        if (f == 0) return w;
        float[][] a = new float[8][6]; p.now.paar[p.rolle].at(Math.max(0, p.gemeinsam - VORLAUF), a);
        for (int i = 0; i < 8; i++) for (int k = 0; k < 6; k++) a[i][k] = w[i][k] + (a[i][k] - w[i][k]) * f;
        double r = Math.toRadians(p.dreh * f), x = a[ROOT][3], z = a[ROOT][5]; // die eigene Bewegung zeigt danach auch zum Partner
        a[ROOT][1] += p.dreh * f; a[ROOT][3] = (float) (x * Math.cos(r) + z * Math.sin(r)) + p.mx * f; a[ROOT][5] = (float) (z * Math.cos(r) - x * Math.sin(r)) + p.mz * f;
        return a;
    }

    private static double grad(double d) { return ((d + 180) % 360 + 360) % 360 - 180; }

    /** Sucht für jeden den Nächsten, der dasselbe macht, und rechnet aus, wie beide sich dafür drehen und verschieben. Alle sehen dasselbe, denn alle rechnen mit denselben Orten. */
    private void paare() {
        if (me.now == null && o.leute.all().isEmpty()) return;
        java.util.List<Play> l = new java.util.ArrayList<>();
        if (me.now != null) stelle(me, g.player, l);
        for (Leute.Mensch m : o.leute.all()) if (m.entity != null) stelle(m.play, m.entity, l);
        for (Play p : l) if (p.mit != null && (!l.contains(p.mit) || p.mit.mit != p || p.mit.now != p.now || p.ort == null || weit(p, p.mit) > NEBENAN + 1)) loese(p);
        while (true) {
            Play a = null, b = null; double best = NEBENAN;
            for (Play p : l) if (p.mit == null && p.gemeinsam < 0) for (Play q : l) if (q != p && q.mit == null && q.gemeinsam < 0 && q.now == p.now && weit(p, q) < best) { best = weit(p, q); a = p; b = q; }
            if (a == null) break;
            if (a == me || b == me) o.punkte.melde(null);
            a.mit = b; b.mit = a; float seit = Math.max(0, Math.min(a.time, b.time)); if (a.now.secs == 0 && seit < 1.5f) seit = 0;
            a.gemeinsam = b.gemeinsam = a.now.secs > 0 ? 0 : seit;
            boolean vorn = a.ort[0] != b.ort[0] ? a.ort[0] < b.ort[0] : a.ort[2] < b.ort[2]; a.rolle = vorn ? 0 : 1; b.rolle = vorn ? 1 : 0;
        }
        for (Play p : l) if (p.mit != null) {
            double dx = p.mit.ort[0] - p.ort[0], dz = p.mit.ort[2] - p.ort[2], d = Math.hypot(dx, dz), richtung = d < .05 ? p.rolle * 180 : Math.toDegrees(Math.atan2(-dx, dz));
            double um = kreis(p.now) * Math.max(0, p.gemeinsam - VORLAUF) * 360, r = Math.toRadians(richtung + um), mitteX = dx / 2, mitteZ = dz / 2; // um die Mitte kreisen
            double ox = mitteX + Math.sin(r) * p.now.abstand / 2, oz = mitteZ - Math.cos(r) * p.now.abstand / 2, y = Math.toRadians(p.rumpf), m = 16 / .9375;
            float neu = (float) grad(richtung + um - p.rumpf); p.dreh = p.nah > 0 && p.nah < 1 ? p.dreh + (float) grad(neu - p.dreh) : neu;
            p.mx = (float) ((ox * Math.cos(y) + oz * Math.sin(y)) * m); p.mz = (float) ((ox * Math.sin(y) - oz * Math.cos(y)) * m);
        }
    }

    private void stelle(Play p, Object wer, java.util.List<Play> l) {
        if (p.now == null || p.now.warte == null || p.stopping) { if (p.mit != null && p.stopping) { Play q = p.mit; p.mit = null; if (q.mit == p) loese(q); } return; }
        p.ort = g.position(wer); if (p.ort == null) return;
        Object b = g.field(wer, "bodyYaw"); p.rumpf = b instanceof Float ? (Float) b : p.ort[3];
        l.add(p);
    }

    /** Der Partner ist weg. Ein kurzes Emote läuft zu Ende, ein Tanz wartet wieder auf jemanden. */
    private static void loese(Play p) { p.mit = null; if (p.now == null || p.now.secs == 0) p.gemeinsam = -1; }

    private static double weit(Play a, Play b) { return Math.abs(a.ort[1] - b.ort[1]) > 1.2 ? 1e9 : Math.hypot(a.ort[0] - b.ort[0], a.ort[2] - b.ort[2]); }

    private final Overlay o;
    private final Game g;
    private int seite;
    /** Das Rad ist offen. */
    boolean open;
    private int hover = -1;
    private long openedAt, previewAt, last = System.nanoTime();
    private double openX, openY;
    private final float[] hot = new float[12];
    private final Play me = new Play();
    private Emote preview;
    private float previewTime;
    private double[] start;
    private Object camera;
    private int self, posed;
    private Object selfOf;
    private long selfAt;
    /** Modelle teilen sich alle Spieler. Was gerade verstellt ist, kommt vor der nächsten Figur zurück: [Teil][Achse], Stelle 6 ist die Hutschicht. */
    private final Map<Object, float[][]> changed = new IdentityHashMap<>();
    private Gl owner;
    private Gl.Tex figure, title, tabs;
    private Gl.Tex[] names, small;
    private Figur.Skin skin;
    private Figur big;
    private int fine;
    private long painted;
    private String titleShown;

    Emotes(Overlay o) { this.o = o; g = o.game; }

    boolean available() { return Hooks.poses && g.field(g.options, "camera") != null; }

    // ---- Ablauf ----

    /** Für die Tests: hinter den zwölf alleine kommen die zu zweit. */
    void play(int i) { play(i < ALL.length ? ALL[i] : PAAR[i - ALL.length]); }

    void play(Emote e) { if (e.warte != null) o.punkte.melde("Jetzt muss jemand neben dir dasselbe machen"); me.begin(e, 0); o.leute.emote(e.name); start = g.position(); if (view() == 0) { camera = g.field(g.options, "camera"); view(2); } }

    void stop() { if (me.now == null || me.stopping) return; me.stopping = true; o.leute.emote("-"); }

    /** Ein anderer Spieler macht seit secs Sekunden dieses Emote. Dieselbe Nachricht kommt auch, wenn er sich nur umzieht. */
    void other(Play p, String name, float secs) {
        long at = System.currentTimeMillis() - (long) (secs * 1000);
        if (name.equals("-")) { p.stopping = true; p.start = 0; return; }
        if (Math.abs(at - p.start) < 1500 && (p.now == null || p.now.name.equals(name))) return;
        for (Emote[] s : SEITEN) for (Emote e : s) if (e.name.equals(name) && (e.secs == 0 || e.warte != null || secs < e.secs)) { p.begin(e, Math.max(0, secs)); p.start = at; }
    }

    /** Für die Tests: wie oft das eigene Modell verstellt wurde und aus welcher Sicht man schaut */
    String state() { StringBuilder b = new StringBuilder("modelle=" + posed + " sicht=" + view() + paar(me)); for (Leute.Mensch m : o.leute.all()) b.append(" /").append(paar(m.play)); return b.toString(); }

    private static String paar(Play p) { return p.now == null ? " -" : String.format(java.util.Locale.ROOT, " %s mit=%b t=%.1f nah=%.1f dreh=%.0f schub=%.1f/%.1f", p.now.name, p.mit != null, p.gemeinsam, p.nah, p.dreh, p.mx, p.mz); }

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
        Object who = g.world ? g.player : null;
        if (who != selfOf || n - selfAt > 500_000_000L) { selfOf = who; selfAt = n; Object id = g.call(who, "getId"); self = id instanceof Integer ? (Integer) id : -1; }
        paare();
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
        if (p.now == null && !(own ? o.kosmetik.me : m.wearer).wears()) { p.body = p.head = null; return; } // Kopf und Rücken braucht nur, wer etwas trägt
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

    static float[][] pose(Emote e, float t) { float[][] p = new float[8][6]; e.move.at(t, p); return p; }

    /** Fürs Bild: einer der beiden, um die Mitte gestellt */
    private static float[][] halb(Emote e, float t, int rolle) {
        float[][] p = new float[8][6]; e.paar[rolle].at(t, p);
        double r = Math.toRadians(90 + 180 * rolle), x = p[ROOT][3], z = p[ROOT][5] + e.abstand * 8 / .9375;
        p[ROOT][1] += 90 + 180 * rolle; p[ROOT][3] = (float) (x * Math.cos(r) + z * Math.sin(r)); p[ROOT][5] = (float) (z * Math.cos(r) - x * Math.sin(r));
        return p;
    }

    /** Ergebnis out: Drehung im Bogenmaß und Drehpunkt für Minecraft. old ist, was das Spiel selbst gesetzt hat, w blendet dazwischen über. */
    static void place(int i, float[] old, float[][] p, float w, boolean look, float[] out) {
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

    /** Maße in Schriftpixeln: halbe Achsen des Rads, Größe eines Felds, Radius der Mitte, Bild der Figur dort und in den Feldern */
    private static final int RX = 134, RY = 88, TW = 62, TH = 30, MID = 50, FW = 92, FH = 92, KW = 44, KH = 24;

    private static final float[] MOMENT = {1, .5f, .3f, 1.3f, 1.3f, .3f, .3f, .3f, .6f, 1, 1, 1};

    private void blaettere() { seite ^= 1; java.util.Arrays.fill(hot, 0); owner = null; }

    void scroll(double d) { if (d != 0 && System.nanoTime() - gedreht > 200_000_000L) { gedreht = System.nanoTime(); blaettere(); } }

    private long gedreht;

    private Emote[] rad() { return SEITEN[seite]; }

    void opened() { o.skins.neu(); openedAt = System.nanoTime(); openX = o.p.mx; openY = o.p.my; hover = -1; preview = null; java.util.Arrays.fill(hot, 0); }

    private int scale() { return Math.max(1, Math.min(o.w() / (2 * RX + TW + 8), o.h() / (2 * RY + TH + 30))); }

    /** Auf welchem der beiden Reiter unten die Maus steht, sonst -1 */
    private int reiter = -1;

    private void point() {
        double x = (o.p.mx - o.w() / 2d) / RX, y = (o.p.my - o.h() / 2d) / RY, s = scale();
        int n = rad().length, ty = o.h() / 2 + (RY + TH / 2 + 4) * (int) s;
        reiter = o.p.my >= ty && o.p.my < ty + 14 * s && Math.abs(o.p.mx - o.w() / 2d) < 62 * s ? o.p.mx < o.w() / 2d ? 0 : 1 : -1;
        hover = reiter >= 0 || Math.hypot(x, y) < .55 * s ? -1 : Math.floorMod((int) Math.round(Math.atan2(x, -y) / (2 * Math.PI) * n), n);
    }

    /** Klick: außen startet das Emote, in der Mitte hört es auf. */
    void choose() { point(); int i = hover; if (reiter >= 0) { if (reiter != seite) blaettere(); return; } Emote e = i < 0 ? null : rad()[i]; o.toggleWheel(false); if (e != null) play(e); else stop(); }

    /** Taste losgelassen. Wer sie gehalten und die Maus bewegt hat, wählt damit aus. */
    void released() { point(); if (hover >= 0 && System.nanoTime() - openedAt > 250_000_000L && Math.hypot(o.p.mx - openX, o.p.my - openY) > 8) choose(); }

    /** Steht da und atmet */
    static float[][] still(double t) {
        float[][] p = new float[8][6]; float a = (float) Math.sin(t * 1.6);
        p[HEAD][0] = 1.5f * a; p[HEAD][1] = 5 * (float) Math.sin(t * .7); p[2][0] = 2 * a; p[3][0] = -2 * a; p[2][2] = 3 + 1.2f * a; p[3][2] = -p[2][2];
        return p;
    }

    /** Standbild für ein Feld: ein Augenblick, an dem man das Emote erkennt */
    static Figur small(Figur.Skin skin, int i, int s) { return small(skin, ALL[i], MOMENT[i], s); }

    private static Figur small(Figur.Skin skin, Emote e, float moment, int s) {
        Figur f = new Figur(KW * s, KH * s);
        if (e.warte != null) { f.passend(16, 10, 0, z -> { z.koerper(skin, halb(e, e.moment, 0), 1); z.koerper(skin, halb(e, e.moment, 1), 1); }); return f; }
        f.passend(28, 12, 0, z -> z.koerper(skin, pose(e, moment), 1));
        return f;
    }

    void draw(Gl gl) {
        if (owner != gl) {
            owner = gl; figure = gl.new Tex(); title = gl.new Tex(); titleShown = null; skin = null; names = new Gl.Tex[rad().length]; tabs = gl.new Tex(); painted = 0;
            Canvas r = new Canvas(124, 14); for (int i = 0; i < 2; i++) { r.rect(i * 63, 0, 61, 14, i == seite ? 0xFFF2762E : 0xE0242120); r.center(i == 0 ? "Allein" : "Zu zweit", i * 63 + 30, 3, 0xFFFFFF); } tabs.set(r);
            for (int i = 0; i < names.length; i++) { Canvas c = new Canvas(TW, 9); c.center(rad()[i].name, TW / 2, 0, 0xFFFFFF); (names[i] = gl.new Tex()).set(c); }
        }
        point();
        long t = System.nanoTime();
        float dt = Math.min(.1f, (t - previewAt) / 1e9f), fade = Math.min(1, (t - openedAt) / 120e6f), k = 1 - (float) Math.exp(-dt * 20);
        previewAt = t;
        int s = scale(), cx = o.w() / 2, cy = o.h() / 2, made = 0;
        Figur.Skin now = o.skins.skin(gl);
        if (now != skin || Figur.fein(s) != fine) { skin = now; fine = Figur.fein(s); big = new Figur(FW * fine, FH * fine); small = new Gl.Tex[rad().length]; painted = 0; }
        gl.round(0, 0, o.w(), o.h(), 0, 0, 0x50000000, 0x50000000, fade);
        for (int i = 0; i < names.length; i++) {
            hot[i] += ((i == hover ? 1 : 0) - hot[i]) * k;
            double a = i * 2 * Math.PI / names.length, grow = .9 + .1 * fade;
            float x = Math.round(cx + Math.sin(a) * RX * s * grow) - TW * s / 2f, y = Math.round(cy - Math.cos(a) * RY * s * grow) - TH * s / 2f;
            gl.round(x, y, TW * s, TH * s, 6 * s, 0, 0xF2242120, 0xF6131211, fade);
            gl.round(x, y, TW * s, TH * s, 6 * s, 0, 0xFFFFA24D, 0xFFF2762E, fade * hot[i]);
            gl.round(x, y, TW * s, TH * s, 6 * s, Math.max(1, s / 2f), 0x40FFFFFF, 0x12FFFFFF, fade);
            if (small[i] == null && made++ < 2) (small[i] = gl.new Tex()).set(small(skin, rad()[i], seite == 0 ? MOMENT[i] : 0, fine).bild);
            if (small[i] != null) gl.draw(small[i], x + (TW - KW) / 2 * s, y + (TH - 11 - KH) * s, KW * s, KH * s, fade);
            gl.draw(names[i], x, y + (TH - 10) * s, TW * s, 9 * s, fade);
        }
        gl.round(cx - MID * s, cy - MID * s, 2 * MID * s, 2 * MID * s, MID * s, 0, 0xF2242120, 0xF6131211, fade);
        gl.round(cx - MID * s, cy - MID * s, 2 * MID * s, 2 * MID * s, MID * s, Math.max(1, s / 2f), 0x80FFA24D, 0x30F2762E, fade);
        Emote e = hover >= 0 ? rad()[hover] : null;
        if (e != preview) { preview = e; previewTime = 0; }
        previewTime += dt;
        if (e != null && e.secs > 0 && previewTime > e.secs + .4f) previewTime = 0;
        if (t - painted >= 25_000_000L) { // flüssig genug und kostet so nur jedes zweite Bild etwas
            painted = t;
            float[][] p = e == null ? still(t / 1e9) : pose(e, e.secs > 0 ? Math.min(e.secs, previewTime) : previewTime);
            float w = e == null ? 1 : Math.min(1, previewTime / IN);
            big.neu(28, 12, 1.72f * fine, FW * fine / 2f, FH * fine / 2f, 8 + p[ROOT][4] * w * .6f); // die Kamera geht beim Springen und Sitzen etwas mit
            if (e != null && e.warte != null) { float z = e.secs > 0 ? Math.min(e.secs, previewTime) : previewTime; big.neu(16 + 360 * kreis(e) * z, 10, 1.5f * fine, FW * fine / 2f, FH * fine / 2f, 8); big.koerper(skin, halb(e, z, 0), 1); big.koerper(skin, halb(e, z, 1), 1); }
            else big.koerper(skin, p, w);
            figure.set(big.bild);
        }
        gl.draw(figure, cx - FW * s / 2f, cy - FH * s / 2f, FW * s, FH * s, fade);
        String text = e != null ? seite == 1 ? "Jemand neben dir macht dasselbe" : "Klicken zum Starten" : me.now != null ? "Mitte: Aufhören" : "Wähle ein Emote";
        if (!text.equals(titleShown)) { titleShown = text; Canvas c = new Canvas(200, 9); c.center(text, 100, 0, 0xFFFFFF); title.set(c); }
        gl.draw(title, cx - 100 * s, cy - (RY + TH / 2 + 15) * s, 200 * s, 9 * s, fade);
        gl.draw(tabs, cx - 62 * s, cy + (RY + TH / 2 + 4) * s, 124 * s, 14 * s, fade);
    }
}
