package flint;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;

/** Prüft ohne Spiel, ob Sicht in einer Minecraft-Version jede Stelle genau einmal findet: java -cp flint-dev-core.jar flint.Probe 1.21.11.jar … */
public final class Probe {
    public static void main(String[] jars) throws Exception {
        for (String path : jars) try (JarFile jar = new JarFile(path)) {
            Sicht.fire = Sicht.shield = Sicht.hit = Sicht.board = false;
            StringBuilder found = new StringBuilder(); long time = 0; int n = 0;
            for (JarEntry e : Collections.list(jar.entries())) if (e.getName().endsWith(".class")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[65536];
                try (InputStream in = jar.getInputStream(e)) { for (int k; (k = in.read(b)) > 0; ) out.write(b, 0, k); }
                String name = e.getName().substring(0, e.getName().length() - 6);
                long start = System.nanoTime(); byte[] r = Sicht.transform(name, out.toByteArray()); time += System.nanoTime() - start; n++;
                if (r == null) continue;
                ClassNode c = new ClassNode(); new ClassReader(r).accept(c, 0);
                for (MethodNode m : c.methods) {
                    Map<String, Integer> hooks = new TreeMap<>();
                    for (AbstractInsnNode i : m.instructions.toArray()) if (i instanceof MethodInsnNode && ((MethodInsnNode) i).owner.equals("flint/Sicht")) hooks.merge(((MethodInsnNode) i).name, 1, Integer::sum);
                    if (!hooks.isEmpty()) found.append("   ").append(name).append('.').append(m.name).append(hooks).append('\n');
                }
            }
            System.out.println(path + ": Feuer " + Sicht.fire + ", Schild " + Sicht.shield + ", Treffer " + Sicht.hit + ", Scoreboard " + Sicht.board + ", " + n + " Klassen in " + time / 1000000 + " ms\n" + found);
        }
    }
}
