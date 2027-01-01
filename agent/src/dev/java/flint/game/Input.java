package flint.game;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;

/** Schickt Eingaben auf dem echten Weg (durch die LWJGL-Haken) ins Spiel. */
final class Input {
    static void key(Overlay o, int glfwKey, boolean down) throws Exception {
        if (o.p instanceof Glfw) GlfwIn.key(o, glfwKey, down); else if (o.p instanceof Sdl) SdlIn.key(o, glfwKey, down); else L2.key(glfwKey, down);
    }

    static void click(Overlay o, double fx, double fy) throws Exception {
        if (o.p instanceof Glfw) GlfwIn.click(o, fx, fy); else if (o.p instanceof Sdl) SdlIn.click(o, fx, fy); else L2.click((int) (fx * o.w()), (int) ((1 - fy) * o.h()));
    }

    static void point(Overlay o, double fx, double fy) throws Exception {
        if (o.p instanceof Glfw || o.p instanceof Sdl) o.move(fx * o.w(), fy * o.h()); else { L2.point((int) (fx * o.w()), (int) ((1 - fy) * o.h())); o.move(fx * o.w(), fy * o.h()); }
    }

    static void focus(Overlay o) { if (o.p instanceof Glfw) GlfwIn.focus(o); else if (o.p instanceof Sdl) SdlIn.focus(o); }

    private static final class GlfwIn {
        static void key(Overlay o, int k, boolean down) { ((org.lwjgl.glfw.GLFWKeyCallbackI) o.callbacks.get("glfwSetKeyCallback")).invoke(o.window, k, org.lwjgl.glfw.GLFW.glfwGetKeyScancode(k), down ? 1 : 0, 0); }

        static void click(Overlay o, double fx, double fy) {
            int[] w = {0}, h = {0};
            org.lwjgl.glfw.GLFW.glfwGetWindowSize(o.window, w, h);
            ((org.lwjgl.glfw.GLFWCursorPosCallbackI) o.callbacks.get("glfwSetCursorPosCallback")).invoke(o.window, fx * w[0], fy * h[0]);
            org.lwjgl.glfw.GLFWMouseButtonCallbackI b = (org.lwjgl.glfw.GLFWMouseButtonCallbackI) o.callbacks.get("glfwSetMouseButtonCallback");
            b.invoke(o.window, 0, 1, 0); b.invoke(o.window, 0, 0, 0);
        }

        static void focus(Overlay o) { Object f = o.callbacks.get("glfwSetWindowFocusCallback"); if (f != null) ((org.lwjgl.glfw.GLFWWindowFocusCallbackI) f).invoke(o.window, true); }
    }

    private static final class SdlIn {
        private static org.lwjgl.sdl.SDL_Event event(int type) { org.lwjgl.sdl.SDL_Event e = org.lwjgl.sdl.SDL_Event.calloc(); e.type(type); return e; }

        private static int id(Overlay o) { return org.lwjgl.sdl.SDLVideo.SDL_GetWindowID(o.window); }

        static void key(Overlay o, int k, boolean down) {
            int s = k >= 'A' && k <= 'Z' ? k - 'A' + 4 : k == 256 ? 41 : k == 344 ? 229 : k == 340 ? 225 : k == 341 ? 224 : k == 345 ? 228 : k == 32 ? 44 : k == 259 ? 42 : k == 258 ? 43 : k >= 290 ? k - 290 + 58 : 0;
            org.lwjgl.sdl.SDL_Event e = event(down ? 0x300 : 0x301);
            e.key().windowID(id(o)).scancode(s).key(k >= 'A' && k <= 'Z' ? k + 32 : k == 256 ? 27 : k == 32 ? 32 : k == 258 ? 9 : 0x40000000 | s).down(down);
            org.lwjgl.sdl.SDLEvents.SDL_PushEvent(e); e.free();
        }

        static void click(Overlay o, double fx, double fy) {
            java.nio.IntBuffer w = java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer(), h = java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();
            org.lwjgl.sdl.SDLVideo.SDL_GetWindowSize(o.window, w, h);
            float x = (float) (fx * w.get(0)), y = (float) (fy * h.get(0));
            org.lwjgl.sdl.SDL_Event m = event(0x400); m.motion().windowID(id(o)).x(x).y(y); org.lwjgl.sdl.SDLEvents.SDL_PushEvent(m); m.free();
            for (int t = 0x401; t <= 0x402; t++) { org.lwjgl.sdl.SDL_Event b = event(t); b.button().windowID(id(o)).button((byte) 1).down(t == 0x401).clicks((byte) 1).x(x).y(y); org.lwjgl.sdl.SDLEvents.SDL_PushEvent(b); b.free(); }
        }

        static void focus(Overlay o) { org.lwjgl.sdl.SDL_Event e = event(0x20E); e.window().windowID(id(o)); org.lwjgl.sdl.SDLEvents.SDL_PushEvent(e); e.free(); }
    }

    /** LWJGL 2: Events direkt in die Lesepuffer von Keyboard und Mouse schreiben. */
    private static final class L2 {
        private static ByteBuffer open(String cls) throws Exception {
            Field f = Class.forName(cls, true, Input.class.getClassLoader()).getDeclaredField("readBuffer"); f.setAccessible(true);
            ByteBuffer b = (ByteBuffer) f.get(null); b.compact(); return b;
        }

        static void key(int k, boolean down) throws Exception {
            String[] rows = {"QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"}; int[] start = {16, 30, 44};
            int c = k == 256 ? 1 : k == 344 ? 54 : k == 340 ? 42 : k == 341 ? 29 : k == 345 ? 157 : k == 32 ? 57 : k == 259 ? 14 : k == 258 ? 15 : k >= 290 ? 59 + k - 290 : 0;
            for (int r = 0; r < 3; r++) if (k < 128 && rows[r].indexOf(k) >= 0) c = start[r] + rows[r].indexOf(k);
            ByteBuffer b = open("org.lwjgl.input.Keyboard"); b.putInt(c).put((byte) (down ? 1 : 0)).putInt(k >= 'A' && k <= 'Z' ? k + 32 : 0).putLong(System.nanoTime()).put((byte) 0); b.flip();
        }

        private static int x, y, state; // 3 = Zeiger steht schon da, 1 = drücken, 2 = gehalten
        private static long since;

        /** Klickt wie eine echte Maus 120 ms lang. Bis 1.6 verwirft die Weltliste alle Mausereignisse, solange keine Taste als gedrückt gilt. */
        static void click(int cx, int cy) throws Exception { point(cx, cy); state = 3; since = System.nanoTime(); }

        /** Ab hier gilt außerhalb des Spiels der simulierte Zeiger statt der echten Maus. */
        static void point(int cx, int cy) throws Exception {
            x = cx; y = cy;
            Field f = Class.forName("org.lwjgl.input.Mouse", true, Input.class.getClassLoader()).getDeclaredField("implementation"); f.setAccessible(true);
            Object real = f.get(null);
            Field n = f.getDeclaringClass().getDeclaredField("buttonCount"), b = f.getDeclaringClass().getDeclaredField("buttons"); n.setAccessible(true); b.setAccessible(true);
            if (n.getInt(null) == 0) { b.set(null, ByteBuffer.allocateDirect(3)); n.setInt(null, 3); } // am PC steckt keine Maus
            if (!java.lang.reflect.Proxy.isProxyClass(real.getClass())) f.set(null, java.lang.reflect.Proxy.newProxyInstance(f.getType().getClassLoader(), new Class<?>[] {f.getType()}, (p, m, a) -> {
                m.setAccessible(true);
                Object r = m.invoke(real, a);
                if (m.getName().equals("pollMouse") && !(Boolean) f.getDeclaringClass().getMethod("isGrabbed").invoke(null)) { ((java.nio.IntBuffer) a[0]).put(0, x).put(1, y); if (state > 0) ((ByteBuffer) a[1]).put(0, (byte) (state == 3 ? 0 : 1)); }
                if (m.getName().equals("readMouse")) {
                    if (state == 3) { if (System.nanoTime() - since > 100_000_000L) state = 1; }
                    else if (state == 1) { event((ByteBuffer) a[0], 1); state = 2; since = System.nanoTime(); }
                    else if (state == 2 && System.nanoTime() - since > 120_000_000L) { event((ByteBuffer) a[0], 0); state = 0; }
                }
                return r;
            }));
        }

        private static void event(ByteBuffer b, int down) { b.put((byte) 0).put((byte) down).putInt(x).putInt(y).putInt(0).putLong(System.nanoTime()); }
    }
}
