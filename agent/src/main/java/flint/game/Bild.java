package flint.game;

import flint.Sicht;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Properties;
import org.lwjgl.opengl.GL11;

/** Low Fire, Low Shield, Hit Color und Scoreboard: die Einstellungen und was davon im Klassenlader des Spiels passieren muss. Der Umbau von Minecraft steht in flint.Sicht. */
final class Bild implements Sicht.Tafel {
    final Module fire, shield, hit, board;
    /** In Prozent: so hoch reichen Feuer und Schild, 100 = wie in Minecraft. Deckkraft der Trefferfarbe, Minecraft hat 30. Größe des Scoreboards. */
    int fireHeight = 70, shieldHeight = 70, hitPower = 50, boardSize = 100;
    boolean boardBox, boardNumbers = true;
    private final Modules m;
    private final Game g;
    private boolean core = true;
    private Object pose;
    private Method pop;
    /** Die Textur mit den Farben für Treffer (ab 1.15), ihre Pixel vor der ersten Änderung, die Farbe darin (0 = Original) */
    private int texture, now;
    private int[] original;
    private long lookAt;

    Bild(Modules m, Game g) {
        this.m = m; this.g = g;
        int SICHT = 2, KAMPF = 3; // Reiter im Menü
        fire = m.mod(SICHT, "lowfire", "Low Fire", "Das Feuer vor deinen Augen sitzt tiefer, wenn du brennst", false, () -> Sicht.fire);
        shield = m.mod(KAMPF, "lowshield", "Low Shield", "Dein Schild sitzt tiefer, auch beim Blocken", false, () -> Sicht.shield);
        hit = m.mod(KAMPF, "hitcolor", "Hit Color", "Getroffene Wesen leuchten in deiner Farbe statt in Rot", false, () -> Sicht.hit || g.hurtTexture() != 0);
        hit.rgb = 2;
        board = m.mod(SICHT, "scoreboard", "Scoreboard", "Größe, Hintergrund und Zahlen der Liste rechts", false, () -> Sicht.board && (g.found() || !core)); // ohne Namen geht es nur bis 1.16
    }

    /** Einmal pro Frame */
    void tick() {
        if (Sicht.tafel == null) Sicht.tafel = this;
        Sicht.fireOwn = fire.on;
        Sicht.fireDown = fire.on ? (100 - fireHeight) * .0055f : 0; // vom unteren Bildrand bis zur Flammenspitze sind es 0.55
        Sicht.shieldDown = shield.on ? (100 - shieldHeight) * .01f : 0;
        Sicht.boardPlain = board.on && !boardBox; Sicht.boardBare = board.on && !boardNumbers;
        float[] c = null;
        if (hit.on) { int rgb = m.color(hit); c = new float[] {(rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, hitPower / 100f}; }
        Sicht.hitColor = c;
    }

    /** Ab 1.15 steht die Trefferfarbe in den oberen acht Zeilen einer Textur mit 16 mal 16 Pixeln, darunter das weiße Blitzen der Creeper. Nur zwischen gl.begin() und gl.end(). */
    void paint(Gl gl) {
        core = gl.core;
        long t = System.currentTimeMillis();
        int want = hit.on ? (100 - hitPower) * 255 / 100 << 24 | m.color(hit) : 0; // das Alpha ist hier der Anteil, der vom Wesen übrig bleibt
        if (Sicht.hit || !g.world || want == now && t - lookAt < 1000) return;
        lookAt = t;
        int id = g.hurtTexture();
        if (id != texture) { texture = id; original = null; now = 0; }
        if (id == 0 || want == now) return;
        if (original == null && (original = gl.read(id, 16, 16)) == null) { now = want; return; } // eine fremde Textur bleibt, wie sie ist
        int[] rows = Arrays.copyOf(original, 16 * 8);
        if (want != 0) Arrays.fill(rows, want);
        gl.write(id, rows, 16, 8);
        now = want;
    }

    /** Vergrößert um den rechten Rand und die Mitte des Bildes. Unten steht es um ein Drittel seiner Zeilen unter der Mitte, daraus ergibt sich die Höhe des Bildes. */
    @Override public boolean begin(Object first, int x0, int y0, int x1, int y1) {
        if (!board.on || boardSize == 100) return false;
        float middle = y1 - (y1 - y0 - 10) / 3f, right = x1 + 1, s = Math.min(boardSize / 100f, Math.min(2 * middle / (y1 - y0), right / (right - x0))); // passt immer ganz ins Bild
        float y = middle * (1 - s), top = y + y0 * s, bottom = y + y1 * s;
        y = Math.round(top < 0 ? y - top : bottom > 2 * middle ? y - bottom + 2 * middle : y);
        float x = Math.round(right * (1 - s));
        Method of = g.method(first, "pose");
        try {
            pose = of == null ? first : of.invoke(first);
            Method push = g.method(pose, "push"), move = g.method(pose, "move"), grow = g.method(pose, "grow");
            pop = g.method(pose, "pop");
            if (push == null || pop == null || move == null || grow == null) {
                if (core) return false;
                pose = null; GL11.glPushMatrix(); GL11.glTranslatef(x, y, 0); GL11.glScalef(s, s, 1);
                return true;
            }
            push.invoke(pose);
            if (move.getParameterTypes().length == 2) move.invoke(pose, x, y); else move.invoke(pose, x, y, 0f);
            if (grow.getParameterTypes().length == 2) grow.invoke(pose, s, s); else grow.invoke(pose, s, s, 1f);
            return true;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    @Override public void end() {
        if (pose == null) { GL11.glPopMatrix(); return; }
        try { pop.invoke(pose); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        pose = null;
    }

    @Override public Object empty() { return g.text(""); }

    void load(Properties p) {
        fireHeight = percent(p, "lowfire.height", fireHeight, 10, 90); shieldHeight = percent(p, "lowshield.height", shieldHeight, 10, 90); hitPower = percent(p, "hitcolor.power", hitPower, 10, 100); boardSize = percent(p, "scoreboard.size", boardSize, 50, 150);
        boardBox = "true".equals(p.getProperty("scoreboard.background")); boardNumbers = !"false".equals(p.getProperty("scoreboard.numbers"));
    }

    private static int percent(Properties p, String key, int normal, int low, int high) { return Math.max(low, Math.min(high, Integer.parseInt(p.getProperty(key, "" + normal)))); }

    void save(Properties p) {
        p.setProperty("lowfire.height", "" + fireHeight); p.setProperty("lowshield.height", "" + shieldHeight); p.setProperty("hitcolor.power", "" + hitPower); p.setProperty("scoreboard.size", "" + boardSize);
        p.setProperty("scoreboard.background", "" + boardBox); p.setProperty("scoreboard.numbers", "" + boardNumbers);
    }
}
