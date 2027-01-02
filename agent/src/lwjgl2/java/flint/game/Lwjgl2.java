package flint.game;

import java.nio.IntBuffer;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;

/** Minecraft bis 1.12.2 */
final class Lwjgl2 extends Platform {
    private static final String KEYS = "1234567890"; // Keyboard.KEY_1 = 2 ... KEY_0 = 11
    private static final String[] ROWS = {"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
    private static final int[] ROW_START = {16, 30, 44};

    Lwjgl2(Overlay o) { super(o); }

    @Override void size(long window) {
        w = Display.getWidth(); h = Display.getHeight();
        if (o.open()) o.move(Mouse.getX(), h - 1 - Mouse.getY());
    }

    @Override void grab(long window, boolean on) {
        Mouse.setGrabbed(on);
        if (on) { Mouse.getDX(); Mouse.getDY(); } // aufgelaufene Bewegung verwerfen, sonst springt die Kamera
        else { Mouse.setCursorPosition(w / 2, h / 2); mx = w / 2d; my = h / 2d; }
    }

    // glGetInteger verlangt in LWJGL 2 Platz für 16 Werte.
    @Override void ints(int pname, IntBuffer out) { GL11.glGetInteger(pname, out); }
    @Override void floats(int pname, java.nio.FloatBuffer out) { GL11.glGetFloat(pname, out); }

    @Override String paste() { return org.lwjgl.Sys.getClipboard(); }
    @Override void copy(String s) { java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(s), null); }

    @Override boolean event(Object event, int kind) {
        char c = kind == 1 ? Keyboard.getEventCharacter() : 0;
        if (kind == 1) return o.key(glfw(Keyboard.getEventKey()), !Keyboard.getEventKeyState() ? 0 : Keyboard.isRepeatEvent() ? 2 : 1, c >= 32 && c < 256 && c != 127 ? c : 0);
        int b = Mouse.getEventButton(), wheel = Mouse.getEventDWheel();
        if (b >= 0) return o.button(b, Mouse.getEventButtonState());
        if (wheel != 0) return o.scroll(Integer.signum(wheel));
        return o.open();
    }

    private static int glfw(int k) {
        if (k >= 2 && k <= 11) return KEYS.charAt(k - 2);
        for (int r = 0; r < 3; r++) if (k >= ROW_START[r] && k < ROW_START[r] + ROWS[r].length()) return ROWS[r].charAt(k - ROW_START[r]);
        if (k >= Keyboard.KEY_F1 && k <= Keyboard.KEY_F10) return 290 + k - Keyboard.KEY_F1;
        switch (k) {
            case Keyboard.KEY_ESCAPE: return 256; case Keyboard.KEY_RETURN: return 257; case Keyboard.KEY_BACK: return 259; case Keyboard.KEY_TAB: return 258; case Keyboard.KEY_SPACE: return 32;
            case Keyboard.KEY_LSHIFT: return 340; case Keyboard.KEY_LCONTROL: return 341; case Keyboard.KEY_LMENU: return 342;
            case Keyboard.KEY_RSHIFT: return 344; case Keyboard.KEY_RCONTROL: return 345; case Keyboard.KEY_RMENU: return 346;
            default: return -1;
        }
    }
}
