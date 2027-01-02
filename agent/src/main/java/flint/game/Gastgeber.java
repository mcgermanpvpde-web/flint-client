package flint.game;

import flint.Hooks;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.List;

/** Öffnet die eigene Welt für Freunde übers Internet. Die Verbindung macht der Mod e4mc (MIT, github.com/vgskye), Flint bedient ihn nur. Alles läuft im Spiel-Thread. */
final class Gastgeber {
    enum Stand { OHNE_MOD, OHNE_WELT, ZU, STARTET, OFFEN, FEHLER }
    private static final long GEDULD = 25_000;
    private final Game g;
    private boolean gesucht;
    /** E4mcClient.session und Config.hostEnabled */
    private Field sitzung;
    private Object schalter;
    private long seit;
    /** In dieser Welt ging es schief */
    private Object kaputt;
    /** Dürfen Gäste Befehle benutzen? */
    boolean cheats;

    Gastgeber(Game g) { this.g = g; }

    private boolean mod() {
        if (!gesucht && g.found()) {
            gesucht = true;
            try {
                ClassLoader l = g.loader();
                Field s = Class.forName("link.e4mc.E4mcClient", true, l).getDeclaredField("session"); s.setAccessible(true);
                Class<?> c = Class.forName("link.e4mc.Config", true, l);
                Field h = c.getDeclaredField("hostEnabled"); h.setAccessible(true);
                schalter = h.get(c.getDeclaredField("INSTANCE").get(null)); sitzung = s;
            } catch (ClassNotFoundException e) { /* nicht dabei */ } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { System.err.println("[Flint] e4mc ist anders als erwartet: " + e); }
        }
        return sitzung != null;
    }

    private Object session() { try { return sitzung.get(null); } catch (IllegalAccessException e) { return null; } }

    private static Object lies(Object o, String name) {
        try { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); } catch (ReflectiveOperationException e) { return null; }
    }

    private static void rufe(Object o, String name) throws ReflectiveOperationException { Method m = o.getClass().getMethod(name); m.setAccessible(true); m.invoke(o); }

    Stand stand() {
        if (!mod()) return Stand.OHNE_MOD;
        Object welt = g.eigeneWelt();
        if (welt == null) { kaputt = null; return Stand.OHNE_WELT; }
        Object s = session(), z = s == null ? null : lies(s, "state");
        if (z != null) switch (z.toString()) {
            case "STARTING": if (seit == 0) seit = System.currentTimeMillis(); return System.currentTimeMillis() - seit > GEDULD ? Stand.FEHLER : Stand.STARTET; // seit 0: nicht über Flint geöffnet
            case "STARTED": return !lebt(s) ? Stand.FEHLER : adresse().isEmpty() ? Stand.STARTET : Stand.OFFEN;
            case "UNHEALTHY": return Stand.FEHLER;
            default:
        }
        return welt == kaputt ? Stand.FEHLER : Stand.ZU;
    }

    /** e4mc merkt selbst nicht, wenn die Leitung später abreißt, etwa nach dem Ruhezustand. */
    private boolean lebt(Object s) {
        Object k = lies(s, "quicChannel");
        try { return k == null || (Boolean) Class.forName("io.netty.channel.Channel", false, k.getClass().getClassLoader()).getMethod("isOpen").invoke(k); } catch (ReflectiveOperationException | RuntimeException e) { return true; }
    }

    String adresse() { String a = Hooks.adresse; return a == null ? "" : a; }

    /** Ist die Welt schon im eigenen Netz offen? Dann stehen die Regeln für Gäste fest. */
    boolean imNetz() { return Boolean.TRUE.equals(g.call(g.eigeneWelt(), "published")); }

    /** Namen der Gäste, ohne einen selbst */
    List<String> gaeste() {
        List<String> r = new ArrayList<>(); Object ich = g.call(g.player, "uuid");
        for (Object p : g.tabList()) { Object n = g.call(g.call(p, "infoProfile"), "profileName"); if (n instanceof String && (ich == null || !ich.equals(g.tabId(p)))) r.add((String) n); }
        return r;
    }

    void oeffne() {
        Object welt = g.eigeneWelt();
        if (welt == null || !mod()) return;
        kaputt = null; Hooks.adresse = null; seit = System.currentTimeMillis();
        try {
            Object alt = session();
            if (alt != null && imNetz()) { // wie /e4mc restart: derselbe Anschluss, neue Leitung
                rufe(alt, "stop");
                for (Constructor<?> c : alt.getClass().getDeclaredConstructors()) if (c.getParameterTypes().length == 2) {
                    c.setAccessible(true); Object neu = c.newInstance(lies(alt, "handler"), lies(alt, "group"));
                    sitzung.set(null, neu); rufe(neu, "startAsync"); return;
                }
            }
            schalte(true);
            try { g.veroeffentliche(welt, cheats, port()); } finally { schalte(false); }
            if (session() == null) throw new IllegalStateException("e4mc hat nicht angefangen");
        } catch (Exception | LinkageError e) { kaputt = welt; System.err.println("[Flint] Welt nicht geöffnet:"); e.printStackTrace(); }
    }

    /** Nur im Speicher und nur, solange die Welt geöffnet wird. Sonst wäre jede im LAN geöffnete Welt auch im Internet. */
    private void schalte(boolean an) throws ReflectiveOperationException {
        for (Method m : schalter.getClass().getMethods()) if (m.getName().equals(an ? "setOverride" : "removeOverride") && m.getParameterTypes().length == (an ? 1 : 0)) {
            m.setAccessible(true); if (an) m.invoke(schalter, true); else m.invoke(schalter); return;
        }
        throw new NoSuchMethodException("setOverride");
    }

    private static int port() throws java.io.IOException { try (ServerSocket s = new ServerSocket(0)) { return s.getLocalPort(); } }

    /** Trennt alle Gäste aus dem Internet. Ab 26.2 ist die Welt danach ganz zu, davor bleibt sie im eigenen Netz offen, das kann Minecraft dort nicht zurücknehmen. */
    void schliesse() {
        kaputt = null; Hooks.adresse = null; seit = 0;
        try { Object s = mod() ? session() : null; if (s != null) rufe(s, "stop"); g.call(g.eigeneWelt(), "unpublish"); } catch (ReflectiveOperationException e) { System.err.println("[Flint] e4mc lässt sich nicht beenden: " + e); }
    }
}
