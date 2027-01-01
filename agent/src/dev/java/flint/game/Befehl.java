package flint.game;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Führt für die Tests einen Befehl auf dem eingebauten Server der Testwelt aus, mit allen Rechten. Mojang, Fabric und Forge ab 1.8. */
final class Befehl {
    private static Method method(Object at, int args, String... names) {
        for (String n : names) for (Class<?> c = at.getClass(); c != null; c = c.getSuperclass()) for (Method m : c.getDeclaredMethods()) if (m.getName().equals(n) && m.getParameterTypes().length == args) { m.setAccessible(true); return m; }
        for (String n : names) for (Method m : at.getClass().getMethods()) if (m.getName().equals(n) && m.getParameterTypes().length == args) { m.setAccessible(true); return m; }
        return null;
    }

    static void run(Overlay o, String s) throws Exception {
        Field f = Game.class.getDeclaredField("mc"); f.setAccessible(true);
        Object mc = f.get(o.game), server = method(mc, 0, "getSingleplayerServer", "method_1576", "m_91092_", "func_71401_C").invoke(mc);
        Method source = method(server, 0, "createCommandSourceStack", "method_3739", "m_129893_", "func_195573_aM");
        Runnable run = () -> {
            try {
                if (source == null) { Object c = method(server, 0, "func_71187_D").invoke(server); method(c, 2, "func_71556_a").invoke(c, server, s); return; } // bis 1.12
                Object c = method(server, 0, "getCommands", "method_3734", "m_129892_", "func_195571_aL").invoke(server), who = source.invoke(server);
                for (Method m : c.getClass().getDeclaredMethods()) { Class<?>[] p = m.getParameterTypes(); if (p.length == 2 && p[0].isInstance(who) && p[1] == String.class) { m.setAccessible(true); m.invoke(c, who, s); return; } }
                throw new NoSuchMethodException("Befehl");
            } catch (Exception e) { System.err.println("[Flint] Befehl " + s + ": " + e + " " + e.getCause()); }
        };
        if (server instanceof java.util.concurrent.Executor) ((java.util.concurrent.Executor) server).execute(run); else method(server, 1, "func_152344_a").invoke(server, run);
    }
}
