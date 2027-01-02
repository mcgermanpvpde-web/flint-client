package flint.game;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** Kleine Zeichenfläche im Minecraft-Look: Rechtecke und Text in Minecrafts eigener Pixelschrift. Vergrößert wird erst beim Zeichnen mit OpenGL. */
final class Canvas {
    private static final int[] SHARP_S = {0x06, 0x09, 0x09, 0x05, 0x09, 0x09, 0x05};
    private static final int[][] GLYPHS = new int[256][8]; // je Zeile ein Bitmuster, Bit 0 = links
    private static final int[] WIDTH = new int[256];
    final int w, h;
    /** ARGB mit vormultipliziertem Alpha */
    final int[] px;

    static {
        BufferedImage a = atlas();
        int cell = a.getWidth() / 16;
        for (int c = 0; c < 128; c++) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++)
            if (a.getRGB(c % 16 * cell + x * cell / 8, c / 16 * cell + y * cell / 8) >>> 24 > 16) { GLYPHS[c][y] |= 1 << x; WIDTH[c] = Math.max(WIDTH[c], x + 2); }
        WIDTH[' '] = 4;
        System.arraycopy(SHARP_S, 0, GLYPHS['ß'], 0, 7); WIDTH['ß'] = 5;
        for (String p : new String[] {"äa", "öo", "üu", "ÄA", "ÖO", "ÜU"}) { // die Schriftdatei neuerer Versionen hat keine Umlaute mehr
            int[] g = GLYPHS[p.charAt(0)] = GLYPHS[p.charAt(1)].clone(); WIDTH[p.charAt(0)] = WIDTH[p.charAt(1)];
            boolean upper = Character.isUpperCase(p.charAt(1));
            if (upper) System.arraycopy(g, 0, g, 1, 5); // eine Zeile nach unten, Platz für die Punkte
            g[0] = upper ? 0x11 : 0x0A;
        }
    }

    Canvas(int w, int h) { this.w = Math.max(1, w); this.h = Math.max(1, h); px = new int[this.w * this.h]; }

    private static BufferedImage atlas() {
        for (String f : new String[] {"assets/minecraft/textures/font/ascii.png", "font/default.png", "default.png"})
            for (ClassLoader l : new ClassLoader[] {Thread.currentThread().getContextClassLoader(), ClassLoader.getSystemClassLoader()})
                if (l != null) try (InputStream in = l.getResourceAsStream(f)) { BufferedImage b = in == null ? null : ImageIO.read(in); if (b != null && b.getWidth() >= 128) return b; } catch (Exception e) { /* nächster Ort */ }
        BufferedImage b = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = b.createGraphics();
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 9)); g.setColor(Color.WHITE);
        for (int c = 33; c < 127; c++) g.drawString(String.valueOf((char) c), c % 16 * 8, c / 16 * 8 + 7);
        g.dispose();
        return b;
    }

    static int width(String s) { s = Sprache.t(s); int n = 0; for (int i = 0; i < s.length(); i++) n += WIDTH[s.charAt(i) & 255]; return n - 1; }

    void clear() { Arrays.fill(px, 0); }

    void rect(int x, int y, int rw, int rh, int argb) {
        int a = argb >>> 24;
        if (a == 255) { // deckt ganz, das ist jeder Buchstabe
            int from = Math.max(0, x), to = Math.min(w, x + rw);
            if (from < to) for (int j = Math.max(0, y); j < Math.min(h, y + rh); j++) Arrays.fill(px, j * w + from, j * w + to, argb);
            return;
        }
        int src = a << 24 | (argb >> 16 & 255) * a / 255 << 16 | (argb >> 8 & 255) * a / 255 << 8 | (argb & 255) * a / 255;
        for (int j = Math.max(0, y); j < Math.min(h, y + rh); j++) for (int i = Math.max(0, x); i < Math.min(w, x + rw); i++) {
            int d = px[j * w + i], r = 0;
            for (int s = 0; s < 32; s += 8) r |= (src >>> s & 255) + (d >>> s & 255) * (255 - a) / 255 << s;
            px[j * w + i] = r;
        }
    }

    void frame(int x, int y, int rw, int rh, int argb) { rect(x, y, rw, 1, argb); rect(x, y + rh - 1, rw, 1, argb); rect(x, y + 1, 1, rh - 2, argb); rect(x + rw - 1, y + 1, 1, rh - 2, argb); }

    /** Text mit Minecraft-Schatten, y ist die Oberkante. */
    void text(String s, int x, int y, int rgb) { text(s, x, y, rgb, 1); }

    void text(String s, int x, int y, int rgb, int size) { s = Sprache.t(s); glyphs(s, x + size, y + size, 0xFF000000 | rgb >> 2 & 0x3F3F3F, size); glyphs(s, x, y, 0xFF000000 | rgb, size); }

    /** Dunkler Text auf heller Fläche, ohne Schatten */
    void plain(String s, int x, int y, int rgb) { glyphs(Sprache.t(s), x, y, 0xFF000000 | rgb, 1); }

    /** Symbol aus Zeilen mit # und Punkt */
    void icon(String rows, int x, int y, int rgb) { String[] r = rows.split(" "); for (int j = 0; j < r.length; j++) for (int i = 0; i < r[j].length(); i++) if (r[j].charAt(i) == '#') rect(x + i, y + j, 1, 1, 0xFF000000 | rgb); }

    void center(String s, int x, int y, int rgb) { text(s, x - width(s) / 2, y, rgb); }

    private void glyphs(String s, int x, int y, int argb, int size) {
        for (int i = 0; i < s.length(); i++) {
            int c = s.charAt(i) & 255;
            for (int j = 0; j < 8; j++) for (int k = 0; k < 8; k++) if ((GLYPHS[c][j] >> k & 1) != 0) rect(x + k * size, y + j * size, size, size, argb);
            x += WIDTH[c] * size;
        }
    }
}
