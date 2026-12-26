package flint;

import java.io.File;
import java.lang.instrument.Instrumentation;
import java.util.jar.JarFile;

/** -javaagent:flint.jar=ORDNER, ORDNER enthält die gemeinsame flint.properties aller Instanzen. */
public final class Agent {
    public static void premain(String config, Instrumentation inst) throws Exception {
        try {
            // In den Boot-Klassenlader, damit die Haken aus jedem Klassenlader (Fabric Knot, Forge LaunchWrapper) sichtbar sind.
            String self = new File(Agent.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getPath();
            JarFile core = new JarFile(self.replaceAll("\\.jar$", "-core.jar"));
            inst.appendToBootstrapClassLoaderSearch(core);
            Class.forName("flint.Transformer", true, null).getMethod("install", String.class, JarFile.class, Instrumentation.class).invoke(null, config, core, inst);
        } catch (Throwable t) {
            System.err.println("[Flint] Start ohne Overlay:");
            t.printStackTrace();
        }
    }
}
