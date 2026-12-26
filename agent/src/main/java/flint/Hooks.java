package flint;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.jar.JarFile;

/** Wird aus den umgeschriebenen LWJGL-Klassen aufgerufen. Darf das Spiel niemals zum Absturz bringen. */
public final class Hooks {
    /** Gesetzt, während das Overlay selbst LWJGL aufruft. */
    public static boolean own;
    static String config;
    static JarFile core;
    static ClassLoader loader;
    static String platform;
    private static Client client;
    private static boolean dead;

    private static Client client() {
        if (client == null && !dead) try {
            client = (Client) new OverlayLoader(loader).loadClass("flint.game.Overlay").getConstructor(String.class, String.class).newInstance(platform, config);
        } catch (Throwable t) { die(t); }
        return dead ? null : client;
    }

    private static void die(Throwable t) {
        dead = true;
        System.err.println("[Flint] Overlay abgeschaltet, das Spiel läuft normal weiter:");
        t.printStackTrace();
    }

    public static void frame(long window) {
        Client c = client();
        if (c != null) try { c.frame(window); } catch (Throwable t) { die(t); }
    }

    public static Object wrap(Object callback, String setter) {
        Client c = client();
        if (c != null && callback != null) try { return c.wrap(setter, callback); } catch (Throwable t) { die(t); }
        return callback;
    }

    public static boolean blocked() { return !dead && !own && client != null && client.blocked(); }

    public static boolean cursor(long window, boolean grab) {
        if (own) return false;
        Client c = client();
        if (c != null) try { return c.cursor(window, grab); } catch (Throwable t) { die(t); }
        return false;
    }

    public static boolean inputMode(long window, int mode, int value) { return mode == 0x33001 && cursor(window, value == 0x34003); } // GLFW_CURSOR, GLFW_CURSOR_DISABLED

    public static boolean event(Object sdlEvent, int kind) {
        Client c = client();
        if (c != null) try { return c.event(sdlEvent, kind); } catch (Throwable t) { die(t); }
        return false;
    }

    /** Lädt flint.game.* als Kind des Klassenladers, der LWJGL geladen hat. */
    private static final class OverlayLoader extends ClassLoader {
        OverlayLoader(ClassLoader parent) { super(parent); }

        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("flint.game.")) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> c = findLoadedClass(name);
                if (c != null) return c;
                ZipEntry e = core.getEntry(name.replace('.', '/') + ".class");
                if (e == null) throw new ClassNotFoundException(name);
                try (InputStream in = core.getInputStream(e)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] b = new byte[8192];
                    for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                    return defineClass(name, out.toByteArray(), 0, out.size());
                } catch (java.io.IOException x) { throw new ClassNotFoundException(name, x); }
            }
        }
    }
}
