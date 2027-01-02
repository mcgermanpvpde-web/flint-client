package flint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/**
 * Feuer und Schild im eigenen Bild, Trefferfarbe bis 1.14 und Minecrafts Scoreboard: der Umbau der Klassen und die Haken dafür.
 * Gefunden wird alles an Zahlen und Parametern, die es nur an dieser einen Stelle gibt. Deshalb geht das meiste auch ohne Mod-Loader mit verschlüsselten Namen.
 */
public final class Sicht implements Opcodes {
    /** In dieser Version gefunden und angepasst */
    public static boolean fire, shield, hit, board;
    /** So viel tiefer sitzen Feuer und Schild, 0 = wie in Minecraft */
    public static float fireDown, shieldDown;
    /** Low Fire ist an: Dann gilt nur die Höhe von Flint, nicht zusätzlich die vom Low Fire im NRC Mini */
    public static boolean fireOwn;
    /** Trefferfarbe: rot, grün, blau, Stärke. null = wie in Minecraft */
    public static float[] hitColor;
    /** Scoreboard: Hintergrund weglassen, Zahlen weglassen */
    public static boolean boardPlain, boardBare;
    public static Tafel tafel;
    /** Fläche des Scoreboards im letzten und in diesem Bild, in Minecrafts Menügröße */
    private static int x0, y0, x1, y1, nx0, ny0, nx1, ny1;
    private static boolean open;

    /** Das Sichtfeld lässt sich beim Zeichnen ändern. Ab 1.19 kennt die Einstellung nur ganze Grad, damit würde der Zoom ruckeln. */
    public static boolean fov;
    /** So viel kleiner ist das Sichtfeld gerade, 1 = kein Zoom */
    public static float fovScale = 1;

    /** Die Seite im Klassenlader des Spiels */
    public interface Tafel {
        /** Minecraft zeichnet gleich das Scoreboard. first ist der erste Parameter: PoseStack, GuiGraphics oder bis 1.15 etwas ohne Matrix. true = verschoben und vergrößert, danach kommt end(). */
        boolean begin(Object first, int x0, int y0, int x1, int y1);

        void end();

        /** Ein leerer Text oder null */
        Object empty();
    }

    // ---- Haken ----

    public static float fov(float degrees) { return degrees * fovScale; }

    public static double fov(double degrees) { return degrees * fovScale; }

    public static float fire(float y) { return y - fireDown; }

    public static double fire(double y) { return y - fireDown; }

    /** Die Höhe der Hand: 0 = oben, 1 = ganz weggesteckt */
    public static float shield(float height, Object stack) { return shieldDown != 0 && isShield(stack) ? height + shieldDown : height; }

    private static Object lastStack;
    private static boolean lastShield;

    /** "1 minecraft:shield", bis 1.12 "1xitem.shield@0" */
    private static boolean isShield(Object stack) {
        if (stack != lastStack) { lastShield = false; try { lastShield = String.valueOf(stack).contains("shield"); } catch (RuntimeException e) { } lastStack = stack; } // fremdes Item mit kaputtem Namen: kein Schild
        return lastShield;
    }

    /** 1.8 bis 1.14: part = rot, grün, blau, Stärke */
    public static float hit(float v, int part) { float[] c = hitColor; return c == null ? v : c[part]; }

    /** Bis 1.7 hängt die Farbe von der Helligkeit ab. */
    public static float hitOld(float bright, int part) { float[] c = hitColor; return c == null ? part == 0 ? bright : 0 : bright * c[part]; }

    public static void boardBegin(Object first) {
        nx0 = ny0 = Integer.MAX_VALUE; nx1 = ny1 = Integer.MIN_VALUE;
        if (board && tafel != null && x1 > x0) try { open = tafel.begin(first, x0, y0, x1, y1); } catch (Throwable t) { off(t); }
    }

    public static void boardEnd() {
        if (nx1 > nx0) { x0 = nx0; y0 = ny0; x1 = nx1; y1 = ny1; }
        if (open) try { open = false; tafel.end(); } catch (Throwable t) { off(t); }
    }

    private static void off(Throwable t) { board = false; System.err.println("[Flint] Scoreboard bleibt wie in Minecraft:"); t.printStackTrace(); }

    public static int boardFill(int a, int b, int c, int d, int color) {
        nx0 = Math.min(nx0, Math.min(a, c)); nx1 = Math.max(nx1, Math.max(a, c)); ny0 = Math.min(ny0, Math.min(b, d)); ny1 = Math.max(ny1, Math.max(b, d));
        return boardPlain ? color & 0xFFFFFF : color;
    }

    public static String boardText(String s) { return boardBare ? "" : s; }

    public static StringBuilder boardAppend(StringBuilder b, int n) { return boardBare ? b : b.append(n); }

    public static Object boardValue(Object text) {
        if (boardBare && tafel != null) try { Object e = tafel.empty(); if (e != null && e.getClass() == text.getClass()) return e; } catch (Throwable t) { boardBare = false; off(t); }
        return text;
    }

    // ---- Umbau ----

    private static final List<String> OBJECTIVE = Arrays.asList("net/minecraft/world/scores/Objective", "net/minecraft/class_266", "net/minecraft/scoreboard/ScoreObjective"), VALUE = Arrays.asList("formatValue", "method_55386", "m_304640_");
    private static final int F024 = 1, F03N = 2, F052N = 4, F03 = 8, F04 = 16, TINT = 32, COLON = 64, BUFFER = 128, COLOR = 256, GOAL = 512, F70 = 1024, INT = 2048;

    /** null = nichts zu tun. Läuft für jede Klasse von Minecraft und schaut deshalb zuerst nur in ihre Liste der festen Werte. */
    static byte[] transform(String name, byte[] bytes) {
        if (name.indexOf('/') >= 0 && !name.startsWith("net/minecraft/")) return null;
        try {
            int s = constants(bytes);
            boolean f = has(s, F024 | F03N), h = has(s, F052N), t = has(s, F03 | BUFFER) || has(s, F04 | COLOR), b = has(s, COLON) && (has(s, TINT) || has(s, F03 | F04) || has(s, GOAL)), v = has(s, INT) && (has(s, F70) || name.equals("net/minecraft/client/Camera"));
            if (!f && !h && !t && !b && !v) return null;
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            boolean fires = f && fire(c), shields = h && shield(c), hits = t && hit(c), boards = b && board(c), fovs = v && fov(c);
            if (!fires && !shields && !hits && !boards && !fovs) return null;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            byte[] r = w.toByteArray();
            fire |= fires; shield |= shields; hit |= hits; board |= boards; fov |= fovs;
            return r;
        } catch (Throwable x) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + x);
            return null;
        }
    }

    private static boolean has(int s, int all) { return (s & all) == all; }

    /** Welche der gesuchten Werte im Konstantenpool stehen */
    private static int constants(byte[] b) {
        int r = 0, n = (b[8] & 255) << 8 | b[9] & 255, p = 10;
        for (int i = 1; i < n; i++) switch (b[p]) {
            case 1: {
                int len = (b[p + 1] & 255) << 8 | b[p + 2] & 255;
                if (len == 2 && b[p + 3] == ':' && b[p + 4] == ' ') r |= COLON;
                else if (is(b, p + 3, len, "java/nio/FloatBuffer")) r |= BUFFER;
                else if (is(b, p + 3, len, "glColor4f")) r |= COLOR;
                else if (is(b, p + 3, len, "intValue")) r |= INT;
                else for (String o : OBJECTIVE) if (is(b, p + 3, len, o)) r |= GOAL;
                p += 3 + len; break;
            }
            case 3: if (word(b, p + 1) == 0x20FFFFFF) r |= TINT; p += 5; break;
            case 4: {
                float v = Float.intBitsToFloat(word(b, p + 1));
                r |= v == .24f ? F024 : v == -.3f ? F03N : v == -.52f ? F052N : v == .3f ? F03 : v == .4f ? F04 : v == 70 ? F70 : 0; p += 5; break;
            }
            case 5: p += 9; i++; break;
            case 6: float d = (float) Double.longBitsToDouble((long) word(b, p + 1) << 32 | word(b, p + 5) & 0xFFFFFFFFL); r |= d == -.3f ? F03N : d == 70 ? F70 : 0; p += 9; i++; break;
            case 7: case 8: case 16: case 19: case 20: p += 3; break;
            case 15: p += 4; break;
            default: p += 5; // Verweise auf Felder, Methoden und Namen
        }
        return r;
    }

    private static int word(byte[] b, int p) { return (b[p] & 255) << 24 | (b[p + 1] & 255) << 16 | (b[p + 2] & 255) << 8 | b[p + 3] & 255; }

    private static boolean is(byte[] b, int p, int len, String s) {
        if (len != s.length()) return false;
        for (int i = 0; i < len; i++) if (b[p + i] != s.charAt(i)) return false;
        return true;
    }

    /** Ab 1.19: getFov(Kamera, float, boolean) und ab 26.1 Camera.calculateFov(float) holen die Einstellung als ganze Zahl und rechnen dann mit Komma weiter. Genau dazwischen kommt der Zoom. */
    private static boolean fov(ClassNode c) {
        boolean found = false;
        for (MethodNode m : c.methods) {
            if (!m.desc.matches("\\(L[^;]+;FZ\\)[DF]") && !m.name.equals("calculateFov")) continue;
            for (AbstractInsnNode i : m.instructions.toArray()) if ((i.getOpcode() == I2F || i.getOpcode() == I2D) && before(i) instanceof MethodInsnNode && ((MethodInsnNode) before(i)).name.equals("intValue")) {
                m.instructions.insert(i, call("fov", i.getOpcode() == I2F ? "(F)F" : "(D)D")); found = true; break; // nur das erste: danach kommt höchstens das Alter des toten Spielers
            }
        }
        return found;
    }

    /** Beide Flammen werden mit (±0.24, -0.3, 0) an ihren Platz geschoben, die -0.3 läuft ab jetzt durch den Haken. Zurückzunehmen gibt es so nichts. */
    private static boolean fire(ClassNode c) {
        boolean found = false;
        for (MethodNode m : c.methods) {
            if (m.name.equals("<clinit>") || !constant(m, .24f)) continue;
            for (AbstractInsnNode i : m.instructions.toArray()) if (i instanceof LdcInsnNode) {
                Object v = ((LdcInsnNode) i).cst; boolean wide = v instanceof Double;
                if (!(v instanceof Float || wide) || ((Number) v).floatValue() != -.3f) continue;
                m.instructions.insert(i, call("fire", wide ? "(D)D" : "(F)F")); found = true;
            }
        }
        if (found) for (MethodNode m : c.methods) if (m.name.contains("lowFire") && m.desc.endsWith(")V")) { // der NRC Mini schiebt das Feuer selbst 0.3 tiefer, zusammen wäre es weg
            InsnList skip = new InsnList(); LabelNode go = new LabelNode();
            skip.add(new FieldInsnNode(GETSTATIC, "flint/Sicht", "fireOwn", "Z")); skip.add(new JumpInsnNode(IFEQ, go)); skip.add(new InsnNode(RETURN)); skip.add(go); skip.add(new FrameNode(F_SAME, 0, null, 0, null));
            m.instructions.insert(skip);
        }
        return found;
    }

    /** Zeichnet Arm und Gegenstand: (Spieler, [Zustand ab 26.3,] float, float, Hand, Schwung, Gegenstand, Höhe …). Die Höhe schiebt ihn nach unten, beim Blocken genauso wie sonst. */
    private static boolean shield(ClassNode c) {
        for (MethodNode m : c.methods) {
            if ((m.access & (ACC_STATIC | ACC_ABSTRACT)) != 0 || !m.desc.matches("\\((L[^;]+;){1,2}FFL[^;]+;FL[^;]+;F.*\\)V")) continue;
            int stack = m.desc.substring(0, m.desc.indexOf("FF")).split(";").length + 5; // nach this, Spieler [und Zustand], zwei floats, Hand und Schwung
            InsnList in = new InsnList();
            in.add(new VarInsnNode(FLOAD, stack + 1)); in.add(new VarInsnNode(ALOAD, stack)); in.add(call("shield", "(FLjava/lang/Object;)F")); in.add(new VarInsnNode(FSTORE, stack + 1));
            m.instructions.insert(in);
            return true;
        }
        return false;
    }

    private static boolean hit(ClassNode c) {
        boolean found = false;
        for (MethodNode m : c.methods) {
            List<MethodInsnNode> puts = new ArrayList<>();
            for (AbstractInsnNode i : m.instructions.toArray()) if (i instanceof MethodInsnNode) {
                MethodInsnNode k = (MethodInsnNode) i;
                if (k.owner.equals("java/nio/FloatBuffer") && k.name.equals("put") && k.desc.startsWith("(F)")) { // 1.8 bis 1.14: put(1) put(0) put(0) put(0.3)
                    puts.add(k); int n = puts.size();
                    if (n < 4 || !loads(before(k), .3f) || before(puts.get(n - 4)).getOpcode() != FCONST_1 || before(puts.get(n - 3)).getOpcode() != FCONST_0 || before(puts.get(n - 2)).getOpcode() != FCONST_0) continue;
                    for (int p = 0; p < 4; p++) { InsnList in = new InsnList(); in.add(new InsnNode(ICONST_0 + p)); in.add(call("hit", "(FI)F")); m.instructions.insertBefore(puts.get(n - 4 + p), in); }
                    found = true;
                } else if (k.name.equals("glColor4f") && k.desc.equals("(FFFF)V")) { // bis 1.7: glColor4f(Helligkeit, 0, 0, 0.4)
                    AbstractInsnNode a = before(k), b = before(a), g = before(b), r = before(g);
                    if (!loads(a, .4f) || b.getOpcode() != FCONST_0 || g.getOpcode() != FCONST_0 || r.getOpcode() != FLOAD) continue;
                    int var = ((VarInsnNode) r).var;
                    m.instructions.insert(r, old(0));
                    for (int p = 1; p < 3; p++) { InsnList in = old(p); in.insert(new VarInsnNode(FLOAD, var)); m.instructions.insert(p == 1 ? g : b, in); m.instructions.remove(p == 1 ? g : b); }
                    InsnList in = new InsnList(); in.add(new InsnNode(ICONST_3)); in.add(call("hit", "(FI)F")); m.instructions.insert(a, in);
                    found = true;
                }
            }
        }
        return found;
    }

    private static InsnList old(int part) { InsnList in = new InsnList(); in.add(new InsnNode(ICONST_0 + part)); in.add(call("hitOld", "(FI)F")); return in; }

    private static boolean board(ClassNode c) {
        MethodNode m = null; boolean named = false;
        for (MethodNode n : c.methods) {
            if ((n.access & (ACC_STATIC | ACC_SYNTHETIC | ACC_ABSTRACT)) != 0 || !n.desc.startsWith("(L") || !n.desc.endsWith(")V") || !constant(n, ": ")) continue;
            boolean goal = false;
            for (Type t : Type.getArgumentTypes(n.desc)) goal |= t.getSort() == Type.OBJECT && OBJECTIVE.contains(t.getInternalName());
            if ((goal || constant(n, 0x20FFFFFF) || constant(n, .3f) && constant(n, .4f)) && (m == null || goal && !named)) { m = n; named = goal; }
        }
        if (m == null) return false;
        List<MethodNode> all = new ArrayList<>(); // samt den Lambdas darin, in 1.20.3 bis 1.21.1 wird erst dort gezeichnet
        ArrayDeque<MethodNode> todo = new ArrayDeque<>(); todo.add(m);
        boolean fills = false;
        while (!todo.isEmpty()) {
            MethodNode n = todo.poll();
            if (all.contains(n)) continue;
            all.add(n);
            for (AbstractInsnNode i : n.instructions.toArray()) {
                if (i instanceof InvokeDynamicInsnNode) {
                    InvokeDynamicInsnNode d = (InvokeDynamicInsnNode) i;
                    for (Object o : d.bsmArgs) if (o instanceof Handle && ((Handle) o).getOwner().equals(c.name)) for (MethodNode k : c.methods) if ((k.access & ACC_SYNTHETIC) != 0 && k.name.equals(((Handle) o).getName()) && k.desc.equals(((Handle) o).getDesc())) todo.add(k);
                    if (d.name.startsWith("makeConcat") && d.desc.endsWith("I)Ljava/lang/String;")) n.instructions.insert(i, call("boardText", "(Ljava/lang/String;)Ljava/lang/String;")); // ROT + Punkte
                } else if (i instanceof LdcInsnNode && ": ".equals(((LdcInsnNode) i).cst)) n.instructions.insert(i, call("boardText", "(Ljava/lang/String;)Ljava/lang/String;"));
                else if (i instanceof MethodInsnNode) {
                    MethodInsnNode k = (MethodInsnNode) i;
                    if (k.desc.matches("\\((L[^;]+;)?IIIII\\)V")) { fill(n, i); fills = true; }
                    else if (k.owner.equals("java/lang/Integer") && k.name.equals("toString")) n.instructions.insert(i, call("boardText", "(Ljava/lang/String;)Ljava/lang/String;"));
                    else if (k.owner.equals("java/lang/StringBuilder") && k.name.equals("append") && k.desc.startsWith("(I)")) n.instructions.set(i, call("boardAppend", "(Ljava/lang/StringBuilder;I)Ljava/lang/StringBuilder;"));
                    else if (VALUE.contains(k.name)) { InsnList in = new InsnList(); in.add(call("boardValue", "(Ljava/lang/Object;)Ljava/lang/Object;")); in.add(new TypeInsnNode(CHECKCAST, Type.getReturnType(k.desc).getInternalName())); n.instructions.insert(i, in); }
                }
            }
        }
        if (!fills) return false;
        for (AbstractInsnNode i : m.instructions.toArray()) if (i.getOpcode() == RETURN) m.instructions.insertBefore(i, call("boardEnd", "()V"));
        InsnList in = new InsnList();
        in.add(new VarInsnNode(ALOAD, 1)); in.add(call("boardBegin", "(Ljava/lang/Object;)V")); m.instructions.insert(in);
        return true;
    }

    /** Die fünf Zahlen vor fill(x0, y0, x1, y1, Farbe) ansehen und die Farbe tauschen */
    private static void fill(MethodNode m, AbstractInsnNode at) {
        int v = m.maxLocals; m.maxLocals += 5;
        InsnList in = new InsnList();
        for (int i = 4; i >= 0; i--) in.add(new VarInsnNode(ISTORE, v + i));
        for (int i = 0; i < 4; i++) in.add(new VarInsnNode(ILOAD, v + i));
        for (int i = 0; i < 5; i++) in.add(new VarInsnNode(ILOAD, v + i));
        in.add(call("boardFill", "(IIIII)I"));
        m.instructions.insertBefore(at, in);
    }

    private static MethodInsnNode call(String name, String desc) { return new MethodInsnNode(INVOKESTATIC, "flint/Sicht", name, desc, false); }

    private static AbstractInsnNode before(AbstractInsnNode i) { do i = i.getPrevious(); while (i != null && i.getOpcode() < 0); return i == null ? new LabelNode() : i; }

    private static boolean loads(AbstractInsnNode i, Object v) { return i instanceof LdcInsnNode && ((LdcInsnNode) i).cst.equals(v); }

    private static boolean constant(MethodNode m, Object v) { for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) if (loads(i, v)) return true; return false; }
}
