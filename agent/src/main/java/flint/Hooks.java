package flint;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.jar.JarFile;

/** Wird aus den umgeschriebenen LWJGL-Klassen aufgerufen. Darf das Spiel niemals zum Absturz bringen. */
public final class Hooks {
    /** Gesetzt, während das Overlay selbst LWJGL aufruft. */
    public static boolean own;
    /** fog: Nebel lässt sich in dieser Version abschalten. noFog: gerade abgeschaltet. */
    public static boolean fog, noFog;
    /** Das Spielermodell ist angepasst, Emotes gehen. */
    public static boolean poses;
    /** Umhang und Flügel gehen, Haustiere gehen. */
    public static boolean cape, world;
    /** Die Matrizen der Welt sind zu haben, Wegpunkte gehen. */
    public static boolean view;
    /** Die Tab-Liste ist angepasst, der Otter vor den Namen geht. */
    public static boolean tab;
    /** Unter dieser Adresse ist die eigene Welt im Internet zu erreichen, null = noch keine. Kommt aus einem Netzwerk-Thread. */
    public static volatile String adresse;
    /** AppleSkin ist da. noAppleSkin: im Flint-Menü gerade ausgeschaltet. */
    public static boolean appleSkin, noAppleSkin;
    private static boolean cut, head;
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

    public static void poseBegin(Object model, Object who) { pose(model, who, true); }

    public static void poseEnd(Object model, Object who) { pose(model, who, false); }

    private static void pose(Object model, Object who, boolean begin) {
        if (poses && client != null && !dead) try { client.pose(model, who, begin); } catch (Throwable t) { poses = false; System.err.println("[Flint] Emotes abgeschaltet:"); t.printStackTrace(); }
    }

    public static boolean cape(Object pose, Object out, int light, Object who) {
        if (cape && client != null && !dead) try { return client.cape(pose, out, light, who); } catch (Throwable t) { cape = false; off(t); }
        return false;
    }

    public static void world(Object pose, Object out) { world(pose, out, null, 0); }

    public static void worldOld(Object viewer, float part) { world(null, null, viewer, part); }

    /** 1.15 bis 1.21.1: mitten in renderLevel ist nur der Zeichner der Welt zur Hand, sein Puffer wird drüben gesucht. */
    public static void worldOf(Object renderer, Object pose) { world(pose, renderer, renderer, 0); }

    private static void world(Object pose, Object out, Object viewer, float part) {
        if (world && client != null && !dead) try { client.world(pose, out, viewer, part); } catch (Throwable t) { world = false; off(t); }
    }

    public static void view(Object[] args) { if (view && client != null && !dead) try { client.view(args); } catch (Throwable t) { noView(t); } }

    public static void projection(Object matrix) { if (view && client != null && !dead) try { client.projection(matrix); } catch (Throwable t) { noView(t); } }

    public static boolean noAppleSkin() { return noAppleSkin; }

    /** Die Adresse, die e4mc gerade bekommen hat */
    public static void adresse(String s) { adresse = s; }

    public static void noView(Throwable t) { view = false; System.err.println("[Flint] Wegpunkte abgeschaltet:"); t.printStackTrace(); }

    public static void tab(int width) { head = false; if (tab && client != null && !dead) try { client.tab(width); } catch (Throwable t) { noTab(t); } }

    /** Vor dem Namen steht ein Kopf, das sind neun Pixel. */
    public static void tabHead() { head = true; }

    public static Object tabName(Object name, Object info) {
        if (tab && client != null && !dead) try { return client.tabName(name, info); } catch (Throwable t) { noTab(t); }
        return name;
    }

    public static void tabRow(int width, int x, int y, Object info) {
        if (tab && client != null && !dead) try { client.tabRow(head ? x + 9 : x, y, info); } catch (Throwable t) { noTab(t); }
        head = false;
    }

    private static void noTab(Throwable t) { tab = false; System.err.println("[Flint] Otter in der Tab-Liste abgeschaltet:"); t.printStackTrace(); }

    private static void off(Throwable t) { System.err.println("[Flint] Garderobe abgeschaltet:"); t.printStackTrace(); }

    /** Eine Datei aus flint-core.jar */
    public static InputStream resource(String name) throws java.io.IOException { return core.getInputStream(core.getEntry(name)); }

    /** 0 als Anfang hat nur der Himmel, ohne dessen Verlauf gäbe es am Horizont eine harte Kante. */
    public static float fogStart(float v) { cut = noFog && v != 0; return cut ? 1e6f : v; }

    public static float fogEnd(float v) { return cut && noFog ? 2e6f : v; }

    public static float fogDensity(float v) { return noFog ? 0 : v; }

    public static float fogf(int what, float v) { return what == 0x0B63 ? fogStart(v) : what == 0x0B64 ? fogEnd(v) : what == 0x0B62 ? fogDensity(v) : v; } // GL_FOG_START, END, DENSITY

    public static float fogFar(float v, float far) { return noFog ? far : v; }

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
