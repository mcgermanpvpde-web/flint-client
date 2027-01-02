package flint.game;

import java.nio.IntBuffer;
import org.lwjgl.glfw.*;
import org.lwjgl.opengl.GL11;

/** Minecraft 1.13 bis 26.2 */
final class Glfw extends Platform {
    private final int[] a = {0}, b = {0};
    private final double[] x = {0}, y = {0};
    private double sx = 1, sy = 1, savedX, savedY;
    private long win;
    private int seit;

    Glfw(Overlay o) { super(o); }

    @Override void size(long window) {
        win = window;
        GLFW.glfwGetFramebufferSize(window, a, b);
        if (w == a[0] && h == b[0] && ++seit < 30) return; // das Verhältnis zur Fenstergröße ändert sich nur mit dem Bildschirm
        seit = 0; w = a[0]; h = b[0];
        GLFW.glfwGetWindowSize(window, a, b);
        int ww = a[0], wh = b[0];
        if (ww > 0 && wh > 0) { sx = w / (double) ww; sy = h / (double) wh; }
    }

    @Override void grab(long window, boolean on) {
        if (!on) { GLFW.glfwGetCursorPos(window, x, y); savedX = x[0]; savedY = y[0]; }
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, on ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
        if (on) GLFW.glfwSetCursorPos(window, savedX, savedY); // sonst springt die Kamera
        else { GLFW.glfwGetCursorPos(window, x, y); mx = x[0] * sx; my = y[0] * sy; }
    }

    @Override void ints(int pname, IntBuffer out) { GL11.glGetIntegerv(pname, out); }
    @Override void floats(int pname, java.nio.FloatBuffer out) { GL11.glGetFloatv(pname, out); }

    @Override String paste() { return win == 0 ? null : GLFW.glfwGetClipboardString(win); }
    @Override void copy(String s) { if (win != 0) GLFW.glfwSetClipboardString(win, s); }

    private static int typed(int k, int scan) { String n = k == 32 ? " " : GLFW.glfwGetKeyName(k, scan); return n == null ? 0 : n.charAt(0); }

    @Override Object wrap(String setter, Object cb) {
        switch (setter) {
            case "glfwSetKeyCallback": { GLFWKeyCallbackI c = (GLFWKeyCallbackI) cb; return (GLFWKeyCallbackI) (w, k, s, act, m) -> { if (!o.key(k, act, o.open() && act != 0 ? typed(k, s) : 0)) c.invoke(w, k, s, act, m); }; }
            case "glfwSetCharCallback": { GLFWCharCallbackI c = (GLFWCharCallbackI) cb; return (GLFWCharCallbackI) (w, p) -> { if (!o.open()) c.invoke(w, p); }; }
            case "glfwSetCharModsCallback": { GLFWCharModsCallbackI c = (GLFWCharModsCallbackI) cb; return (GLFWCharModsCallbackI) (w, p, m) -> { if (!o.open()) c.invoke(w, p, m); }; }
            case "glfwSetMouseButtonCallback": { GLFWMouseButtonCallbackI c = (GLFWMouseButtonCallbackI) cb; return (GLFWMouseButtonCallbackI) (w, btn, act, m) -> { if (!o.button(btn, act != 0)) c.invoke(w, btn, act, m); }; }
            case "glfwSetCursorPosCallback": { GLFWCursorPosCallbackI c = (GLFWCursorPosCallbackI) cb; return (GLFWCursorPosCallbackI) (w, px, py) -> { if (!o.move(px * sx, py * sy)) c.invoke(w, px, py); }; }
            case "glfwSetScrollCallback": { GLFWScrollCallbackI c = (GLFWScrollCallbackI) cb; return (GLFWScrollCallbackI) (w, dx, dy) -> { if (!o.scroll(dy)) c.invoke(w, dx, dy); }; }
            default: return cb;
        }
    }
}
