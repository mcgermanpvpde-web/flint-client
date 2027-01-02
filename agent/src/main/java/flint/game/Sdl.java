package flint.game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.sdl.*;

/** Minecraft ab 26.3 */
final class Sdl extends Platform {
    private final IntBuffer a = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer(), b = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
    private double sx = 1, sy = 1;

    Sdl(Overlay o) { super(o); }

    @Override void size(long window) {
        SDLVideo.SDL_GetWindowSize(window, a, b);
        int ww = a.get(0), wh = b.get(0);
        SDLVideo.SDL_GetWindowSizeInPixels(window, a, b);
        w = a.get(0); h = b.get(0);
        if (ww > 0 && wh > 0) { sx = w / (double) ww; sy = h / (double) wh; }
    }

    @Override void grab(long window, boolean on) {
        SDLMouse.SDL_SetWindowRelativeMouseMode(window, on);
        if (!on) { SDLMouse.SDL_WarpMouseInWindow(window, (float) (w / sx / 2), (float) (h / sy / 2)); mx = w / 2d; my = h / 2d; }
    }

    @Override void ints(int pname, IntBuffer out) { GL11.glGetIntegerv(pname, out); }
    @Override void floats(int pname, java.nio.FloatBuffer out) { GL11.glGetFloatv(pname, out); }

    @Override String paste() { return SDLClipboard.SDL_GetClipboardText(); }
    @Override void copy(String s) { SDLClipboard.SDL_SetClipboardText(s); }

    @Override boolean event(Object event, int kind) {
        SDL_Event e = (SDL_Event) event;
        switch (e.type()) {
            case 0x300: case 0x301: { SDL_KeyboardEvent k = e.key(); int c = k.key(); return o.key(glfw(k.scancode()), e.type() == 0x301 ? 0 : k.repeat() ? 2 : 1, c >= 32 && c < 256 && c != 127 ? c : 0); }
            case 0x302: case 0x303: return o.open(); // Texteingabe
            case 0x400: return o.move(e.motion().x() * sx, e.motion().y() * sy);
            case 0x401: case 0x402: { int n = e.button().button(); return o.button(n == 2 ? 2 : n == 3 ? 1 : n - 1, e.type() == 0x401); }
            case 0x403: return o.scroll(e.wheel().y());
            default: return false;
        }
    }

    private static int glfw(int s) {
        if (s >= 4 && s <= 29) return 'A' + s - 4;
        if (s >= 30 && s <= 38) return '1' + s - 30;
        if (s >= 58 && s <= 69) return 290 + s - 58; // F1..F12
        switch (s) {
            case 39: return '0'; case 40: return 257; case 41: return 256; case 42: return 259; case 43: return 258; case 44: return 32;
            case 224: return 341; case 225: return 340; case 226: return 342; case 228: return 345; case 229: return 344; case 230: return 346;
            default: return -1;
        }
    }
}
