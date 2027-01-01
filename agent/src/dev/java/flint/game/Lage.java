package flint.game;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Stellt für die Tests Zustände her: Befehle auf dem eingebauten Server (brennen, Schild, Wesen, Scoreboard) und die Benutzen-Taste. Mojang, Fabric und Forge ab 1.8. */
final class Lage {
    private static Object mc(Overlay o) throws Exception { Field f = Game.class.getDeclaredField("mc"); f.setAccessible(true); return f.get(o.game); }

    /** Sucht eine Methode nach ihren Namen und der Zahl der Parameter */
    private static Method method(Object at, int args, String... names) {
        for (String n : names) for (Class<?> c = at.getClass(); c != null; c = c.getSuperclass()) for (Method m : c.getDeclaredMethods()) if (m.getName().equals(n) && m.getParameterTypes().length == args) { m.setAccessible(true); return m; }
        for (String n : names) for (Method m : at.getClass().getMethods()) if (m.getName().equals(n) && m.getParameterTypes().length == args) { m.setAccessible(true); return m; }
        return null;
    }

    static void command(Overlay o, String s) throws Exception {
        Object mc = mc(o), server = method(mc, 0, "getSingleplayerServer", "method_1576", "m_91092_", "func_71401_C").invoke(mc);
        Method old = method(server, 0, "func_71187_D"), source = method(server, 0, "createCommandSourceStack", "method_3739", "m_129893_", "func_195573_aM");
        Runnable run = () -> {
            try {
                if (source == null) { Object c = old.invoke(server); method(c, 2, "func_71556_a").invoke(c, server, s); return; } // bis 1.12
                Object c = method(server, 0, "getCommands", "method_3734", "m_129892_", "func_195571_aL").invoke(server), who = source.invoke(server);
                for (Method m : c.getClass().getDeclaredMethods()) { Class<?>[] p = m.getParameterTypes(); if (p.length == 2 && p[0].isInstance(who) && p[1] == String.class) { m.setAccessible(true); m.invoke(c, who, s); return; } }
                throw new NoSuchMethodException("Befehl");
            } catch (Exception e) { System.err.println("[Flint] Befehl " + s + ": " + e + " " + e.getCause()); }
        };
        if (server instanceof java.util.concurrent.Executor) ((java.util.concurrent.Executor) server).execute(run); else method(server, 1, "func_152344_a").invoke(server, run);
    }

    static void use(Overlay o, boolean on) throws Exception {
        Object options = o.game.options;
        for (String n : new String[] {"keyUse", "field_1904", "f_92095_", "field_74313_G"}) for (Class<?> c = options.getClass(); c != null; c = c.getSuperclass()) try {
            Field f = c.getDeclaredField(n); f.setAccessible(true); o.game.set(f.get(options), "pressed", on); return;
        } catch (NoSuchFieldException e) { /* anderer Name */ }
        throw new NoSuchFieldException("keyUse");
    }

    private static long time, calls;

    /** Misst ab jetzt, was das Scoreboard kostet. */
    static void measure() {
        flint.Sicht.Tafel t = flint.Sicht.tafel; time = calls = 0;
        flint.Sicht.tafel = new flint.Sicht.Tafel() {
            @Override public boolean begin(Object first, int a, int b, int c, int d) { long s = System.nanoTime(); boolean r = t.begin(first, a, b, c, d); time += System.nanoTime() - s; calls++; return r; }

            @Override public void end() { long s = System.nanoTime(); t.end(); time += System.nanoTime() - s; }

            @Override public Object empty() { return t.empty(); }
        };
    }

    static String measured() { return calls + " Bilder, " + (calls == 0 ? 0 : time / calls / 1000d) + " us je Bild"; }
}
