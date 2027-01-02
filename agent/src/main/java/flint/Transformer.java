package flint;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** Hängt sich in LWJGL ein. LWJGL ist nie verschleiert, deshalb passt das zu jeder Minecraft-Version. */
public final class Transformer implements ClassFileTransformer, Opcodes {
    private static final boolean DEV = System.getProperty("flint.dev") != null;
    private static final String HOOKS = "flint/Hooks", GRAPHICS = "net/minecraft/client/PreferredGraphicsApi"; // ab 26.2, unverschleiert
    /** Hier laufen die Nebelwerte durch. Ohne Mod-Loader sind manche dieser Namen verschlüsselt, dann gibt es NoFog nicht. */
    private static final List<String> FOG = Arrays.asList("org/lwjgl/opengl/GL11", "com/gtnewhorizons/angelica/glsm/GLSMFog", // bis 1.7.10
        "net/minecraft/client/renderer/GlStateManager", "net/minecraft/class_2403", "com/mojang/blaze3d/platform/GlStateManager", // 1.8 bis 1.14
        "com/mojang/blaze3d/systems/RenderSystem", // 1.15 bis 1.21.1
        "net/minecraft/client/renderer/FogParameters", "net/minecraft/class_9958", // 1.21.2 bis 1.21.5
        "net/minecraft/client/renderer/fog/FogRenderer", "net/minecraft/class_758"); // ab 1.21.6

    /** Das Modell aller menschlichen Figuren und die Methode, die ihm die Haltung gibt. Ohne Mod-Loader erst ab 26.1 zu erkennen. */
    private static final List<String> MODEL = Arrays.asList("net/minecraft/client/model/HumanoidModel", "net/minecraft/class_572", "net/minecraft/class_440", // Mojang, Fabric, Legacy Fabric
        "net/minecraft/client/model/ModelBiped", "net/minecraft/client/renderer/entity/model/BipedModel"); // Forge bis 1.12, bis 1.16
    private static final List<String> SETUP = Arrays.asList("setupAnim", "method_17087", "method_1173", "func_78087_a", "func_212844_a_", "func_225597_a_", "m_6973_");

    /** Zeichnet den Umhang des Spielers, seit 1.8 eine eigene Klasse. */
    private static final List<String> CAPE = Arrays.asList("net/minecraft/client/renderer/entity/layers/CapeLayer", "net/minecraft/class_972", "net/minecraft/class_2496", "net/minecraft/client/renderer/entity/layers/LayerCape");
    /** Zeichnet die Welt. Die Methoden: erst wer alle Wesen zeichnet, dann für 1.15 bis 1.21.1 die Prüfung direkt danach. */
    private static final List<String> LEVEL = Arrays.asList("net/minecraft/client/renderer/LevelRenderer", "net/minecraft/class_761", "net/minecraft/class_530", "net/minecraft/client/renderer/WorldRenderer", "net/minecraft/client/renderer/RenderGlobal"),
        ENTITIES = Arrays.asList("submitEntities", "method_72916", "renderEntities", "method_62207", "method_3271", "func_215326_a", "func_180446_a", "method_9908", "func_147589_a", "method_6887"),
        CHECK = Arrays.asList("checkPoseStack", "method_22979", "func_228423_a_", "m_109588_");

    /** Bekommt ab 1.15 die Matrizen der Welt übergeben. Ab 26.1 schickt das Spiel die endgültige Projektion über PROJECTION an die Grafikkarte. */
    private static final List<String> RENDER = Arrays.asList("renderLevel", "render", "method_22710", "func_228426_a_", "m_109599_");
    private static final String PROJECTION = "net/minecraft/client/renderer/ProjectionMatrixBuffer";

    /** Zeichnet die Tab-Liste, seit 1.8 eine eigene Klasse. Ihre Methoden sind an den Parametern zu erkennen. */
    private static final List<String> TAB = Arrays.asList("net/minecraft/client/gui/components/PlayerTabOverlay", "net/minecraft/class_355", "net/minecraft/class_2308", "net/minecraft/client/gui/GuiPlayerTabOverlay", "net/minecraft/client/gui/overlay/PlayerTabOverlayGui");

    public static void install(String config, JarFile core, Instrumentation inst) {
        Hooks.config = config;
        Hooks.core = core;
        inst.addTransformer(new Transformer());
    }

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> redefined, ProtectionDomain pd, byte[] bytes) {
        if (name != null && FOG.contains(name)) return fog(name, bytes);
        if (name != null && MODEL.contains(name)) return model(name, bytes);
        if (name != null && (CAPE.contains(name) || LEVEL.contains(name))) return wardrobe(name, bytes);
        if (name != null && TAB.contains(name)) return tab(name, bytes);
        if (PROJECTION.equals(name)) return projection(name, bytes);
        if (name != null && name.startsWith("link/e4mc/QuiclimeSession$")) return adresse(name, bytes);
        if (name != null && name.matches("squeek/appleskin/client/(HUD|Tooltip)OverlayHandler")) return appleSkin(name, bytes);
        byte[] view = name == null ? null : Sicht.transform(name, bytes);
        if (view != null) return view;
        if (name == null || !name.startsWith("org/lwjgl/") && !name.equals(GRAPHICS)) return null;
        String platform = name.equals("org/lwjgl/glfw/GLFW") ? "Glfw" : name.equals("org/lwjgl/sdl/SDLVideo") ? "Sdl" : name.equals("org/lwjgl/opengl/Display") ? "Lwjgl2" : null;
        if (platform == null && !name.equals(GRAPHICS) && !name.equals("org/lwjgl/sdl/SDLEvents") && !name.equals("org/lwjgl/sdl/SDLMouse") && !name.equals("org/lwjgl/input/Keyboard") && !name.equals("org/lwjgl/input/Mouse")) return null;
        try {
            if (platform != null) { Hooks.platform = platform; Hooks.loader = loader; }
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            for (MethodNode m : c.methods.toArray(new MethodNode[0])) patch(c, m);
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    /** Schickt die Nebelwerte durch Hooks. Liest auch mit, was Sodium in FogRenderer ergänzt hat: Mixins sind hier schon eingebaut. */
    private static byte[] fog(String name, byte[] bytes) {
        try {
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            boolean found = false;
            for (MethodNode m : c.methods) {
                if (m.instructions.size() == 0) continue; // LWJGL 3 ruft hier direkt den Treiber
                InsnList in = new InsnList();
                switch (m.name + m.desc) {
                    case "glFogf(IF)V": in.add(new VarInsnNode(ILOAD, 0)); fog(in, 1, "fogf", "(IF)F"); break;
                    case "fogStart(F)V": case "setShaderFogStart(F)V": case "func_179102_b(F)V": case "method_9815(F)V": fog(in, 0, "fogStart", "(F)F"); break;
                    case "fogEnd(F)V": case "setShaderFogEnd(F)V": case "func_179153_c(F)V": case "method_9823(F)V": fog(in, 0, "fogEnd", "(F)F"); break;
                    case "fogDensity(F)V": case "func_179095_a(F)V": case "method_9798(F)V": fog(in, 0, "fogDensity", "(F)F"); break;
                    default:
                        if (m.name.equals("<init>") && m.desc.startsWith("(FF")) { fog(in, 1, "fogStart", "(F)F"); fog(in, 2, "fogEnd", "(F)F"); } // FogParameters
                        else for (AbstractInsnNode i : m.instructions.toArray()) if (i.getOpcode() == GETFIELD) {
                            boolean near = false;
                            switch (((FieldInsnNode) i).name) { // FogData, der Himmel behält seinen Verlauf
                                case "environmentalStart": case "renderDistanceStart": case "field_60582": case "field_60583": near = true;
                                case "environmentalEnd": case "renderDistanceEnd": case "cloudEnd": case "field_60584": case "field_60585": case "field_60100":
                                    InsnList far = new InsnList();
                                    far.add(new LdcInsnNode(near ? 1e6f : 2e6f)); hook(far, "fogFar", "(FF)F"); m.instructions.insert(i, far); found = true;
                            }
                        }
                }
                if (in.size() > 0) { m.instructions.insert(in); found = true; }
            }
            if (!found) return null;
            Hooks.fog = true;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    /** Ausgeschaltet zeichnet AppleSkin nichts und ergänzt nichts an den Hinweisen. Seine eigenen Einstellungen bleiben dabei unberührt. */
    private static byte[] appleSkin(String name, byte[] bytes) {
        try {
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            boolean found = false;
            for (MethodNode m : c.methods) if (m.desc.endsWith(")V") && (m.access & ACC_ABSTRACT) == 0 && m.name.matches("on(Pre)?Render.*|onItemTooltip|gatherTooltips|draw\\w+Overlay")) { InsnList in = new InsnList(); hook(in, "noAppleSkin", "()Z"); returnIf(c, m, in); m.instructions.insert(in); found = true; }
            if (!found) return null;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            Hooks.appleSkin = true;
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    /** e4mc zeigt die Adresse der Welt nur im Chat. Hier liest Flint sie mit, sobald e4mc sie liest. */
    private static byte[] adresse(String name, byte[] bytes) {
        try {
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            boolean found = false;
            for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions.toArray()) if (i.getOpcode() == GETFIELD && ((FieldInsnNode) i).owner.endsWith("$DomainAssignmentCompleteMessageClientbound") && ((FieldInsnNode) i).name.equals("domain")) {
                InsnList in = new InsnList(); in.add(new InsnNode(DUP)); hook(in, "adresse", "(Ljava/lang/String;)V"); m.instructions.insert(i, in); found = true;
            }
            if (!found) return null;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    /** Ruft am Anfang und Ende von setupAnim die Haken auf. Das Spielermodell überträgt seine Haltung erst danach auf Ärmel und Hosenbeine. */
    private static byte[] model(String name, byte[] bytes) {
        try {
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            boolean found = false;
            for (MethodNode m : c.methods.toArray(new MethodNode[0])) {
                Type[] args = Type.getArgumentTypes(m.desc);
                int who = 1;
                for (Type t : args) if (t.getSort() == Type.OBJECT) break; else who++; // davor stehen höchstens floats
                if (!SETUP.contains(m.name) || (m.access & (ACC_BRIDGE | ACC_SYNTHETIC | ACC_STATIC | ACC_ABSTRACT)) != 0 || who > args.length) continue;
                MethodNode n = new MethodNode(m.access, m.name, m.desc, m.signature, m.exceptions.toArray(new String[0])); // umhüllt das Original, denn an dessen Ende sind die Variablen nicht mehr sicher da
                m.name = "flint$" + m.name; m.access = ACC_PRIVATE | ACC_SYNTHETIC; m.signature = null;
                InsnList in = n.instructions;
                model(in, who, "poseBegin");
                in.add(new VarInsnNode(ALOAD, 0));
                int at = 1;
                for (Type t : args) { in.add(new VarInsnNode(t.getOpcode(ILOAD), at)); at += t.getSize(); }
                in.add(new MethodInsnNode(INVOKESPECIAL, c.name, m.name, m.desc, false));
                model(in, who, "poseEnd");
                in.add(new InsnNode(RETURN));
                c.methods.add(n);
                found = true;
            }
            if (!found) return null;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            Hooks.poses = true;
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    /** Haken für Umhang, Flügel und Haustiere. */
    private static byte[] wardrobe(String name, byte[] bytes) {
        try {
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            boolean cape = CAPE.contains(name), found = false, view = false;
            if (!cape) for (MethodNode m : c.methods) view |= view(m);
            for (MethodNode m : c.methods) {
                if ((m.access & (ACC_BRIDGE | ACC_SYNTHETIC | ACC_STATIC | ACC_ABSTRACT)) != 0 || !m.desc.endsWith(")V") || m.name.indexOf('$') >= 0) continue; // $: von Mixins anderer Mods eingefügt, sonst käme der Haken je Bild mehrmals
                Type[] a = Type.getArgumentTypes(m.desc);
                InsnList in = new InsnList();
                if (cape) {
                    if (a.length >= 6 && a[2] == Type.INT_TYPE && a[3].getSort() == Type.OBJECT) { in.add(new VarInsnNode(ALOAD, 1)); in.add(new VarInsnNode(ALOAD, 2)); in.add(new VarInsnNode(ILOAD, 3)); in.add(new VarInsnNode(ALOAD, 4)); }
                    else if (a.length == 8 && a[0].getSort() == Type.OBJECT && a[1] == Type.FLOAT_TYPE) { in.add(new InsnNode(ACONST_NULL)); in.add(new InsnNode(ACONST_NULL)); in.add(new InsnNode(ICONST_0)); in.add(new VarInsnNode(ALOAD, 1)); }
                    else continue;
                    hook(in, "cape", "(Ljava/lang/Object;Ljava/lang/Object;ILjava/lang/Object;)Z"); returnIf(c, m, in);
                } else if (ENTITIES.contains(m.name) && a.length == 3 && a[2] == Type.FLOAT_TYPE) { in.add(new VarInsnNode(ALOAD, 1)); in.add(new VarInsnNode(FLOAD, 3)); hook(in, "worldOld", "(Ljava/lang/Object;F)V"); view = true; }
                else if (ENTITIES.contains(m.name) && a.length >= 3) { in.add(new VarInsnNode(ALOAD, 1)); in.add(new VarInsnNode(ALOAD, a.length == 3 ? 3 : 2)); hook(in, "world", "(Ljava/lang/Object;Ljava/lang/Object;)V"); }
                if (in.size() > 0) { m.instructions.insert(in); found = true; }
            }
            if (!cape && !found) for (MethodNode m : c.methods) for (AbstractInsnNode i : m.instructions.toArray()) // die erste Prüfung in renderLevel
                if (!found && i instanceof MethodInsnNode && CHECK.contains(((MethodInsnNode) i).name) && Type.getArgumentTypes(((MethodInsnNode) i).desc).length == 1) {
                    InsnList in = new InsnList();
                    in.add(new InsnNode(DUP2)); hook(in, "worldOf", "(Ljava/lang/Object;Ljava/lang/Object;)V"); m.instructions.insertBefore(i, in); found = true;
                }
            if (!found && !view) return null;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            if (cape) Hooks.cape = true; else { Hooks.world |= found; Hooks.view |= view; }
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    /** Reicht am Anfang von renderLevel alles weiter, was ein Objekt ist: darunter sind Matrizen und Kamera. */
    private static boolean view(MethodNode m) {
        if (!RENDER.contains(m.name) || (m.access & (ACC_BRIDGE | ACC_SYNTHETIC | ACC_STATIC | ACC_ABSTRACT)) != 0 || !m.desc.endsWith(")V") || !m.desc.matches(".*/(Camera|class_4184|ActiveRenderInfo|CameraRenderState);.*")) return false;
        InsnList in = new InsnList();
        Type[] a = Type.getArgumentTypes(m.desc);
        in.add(new IntInsnNode(BIPUSH, a.length)); in.add(new TypeInsnNode(ANEWARRAY, "java/lang/Object"));
        for (int i = 0, at = 1; i < a.length; at += a[i++].getSize()) if (a[i].getSort() == Type.OBJECT) { in.add(new InsnNode(DUP)); in.add(new IntInsnNode(BIPUSH, i)); in.add(new VarInsnNode(ALOAD, at)); in.add(new InsnNode(AASTORE)); }
        hook(in, "view", "([Ljava/lang/Object;)V"); m.instructions.insert(in);
        return true;
    }

    private static byte[] projection(String name, byte[] bytes) {
        try {
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            boolean found = false;
            for (MethodNode m : c.methods) if (m.name.equals("getBuffer") && m.desc.startsWith("(Lorg/joml/Matrix4f;)")) { InsnList in = new InsnList(); in.add(new VarInsnNode(ALOAD, 1)); hook(in, "projection", "(Ljava/lang/Object;)V"); m.instructions.insert(in); found = true; }
            if (!found) return null;
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    /** Haken für den Otter vor den Namen: am Anfang der Liste, bei jedem Namen und bei jeder Zeile. */
    private static byte[] tab(String name, byte[] bytes) {
        try {
            ClassNode c = new ClassNode();
            new ClassReader(bytes).accept(c, 0);
            MethodNode ping = null; // (..., Breite, x, y, Spieler)
            for (MethodNode m : c.methods) if ((m.access & ACC_STATIC) == 0 && m.desc.matches("\\((L[^;]+;)?IIIL[^;]+;\\)V")) ping = m;
            if (ping == null) return null;
            Type[] a = Type.getArgumentTypes(ping.desc);
            String info = a[a.length - 1].getDescriptor();
            boolean names = false, list = false;
            for (MethodNode m : c.methods) {
                if ((m.access & (ACC_STATIC | ACC_SYNTHETIC | ACC_ABSTRACT)) != 0) continue;
                if (m.desc.startsWith("(" + info + ")L")) for (AbstractInsnNode i : m.instructions.toArray()) if (i.getOpcode() == ARETURN) {
                    InsnList in = new InsnList();
                    in.add(new VarInsnNode(ALOAD, 1)); hook(in, "tabName", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"); in.add(new TypeInsnNode(CHECKCAST, Type.getReturnType(m.desc).getInternalName()));
                    m.instructions.insertBefore(i, in); names = true;
                }
                int width = 1;
                for (Type t : Type.getArgumentTypes(m.desc)) if (t == Type.INT_TYPE) break; else width += t.getSize();
                for (AbstractInsnNode i : m.instructions.toArray()) if (m != ping && i instanceof MethodInsnNode && ((MethodInsnNode) i).name.equals(ping.name) && ((MethodInsnNode) i).desc.equals(ping.desc) && m.desc.matches("\\((L[^;]+;)?I.*")) {
                    java.util.Set<Integer> near = new java.util.HashSet<>(); // die Variable mit x ist hier dabei, und nur sie rückt für den Kopf um neun weiter
                    AbstractInsnNode b = i;
                    for (int n = 0; n < 14 && b != null; b = b.getPrevious()) if (b.getOpcode() >= 0) { n++; if (b.getOpcode() == ILOAD) near.add(((VarInsnNode) b).var); }
                    for (AbstractInsnNode k : m.instructions.toArray()) if (k.getOpcode() == IINC && ((IincInsnNode) k).incr == 9 && near.contains(((IincInsnNode) k).var)) { InsnList in = new InsnList(); hook(in, "tabHead", "()V"); m.instructions.insert(k, in); }
                    InsnList in = new InsnList();
                    in.add(new VarInsnNode(ILOAD, width)); hook(in, "tab", "(I)V"); m.instructions.insert(in); list = true;
                    break;
                }
            }
            if (!names || !list) return null;
            InsnList in = new InsnList();
            int at = a.length == 5 ? 2 : 1;
            for (int n = 0; n < 3; n++) in.add(new VarInsnNode(ILOAD, at + n));
            in.add(new VarInsnNode(ALOAD, at + 3)); hook(in, "tabRow", "(IIILjava/lang/Object;)V"); ping.instructions.insert(in);
            ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            c.accept(w);
            Hooks.tab = true;
            return w.toByteArray();
        } catch (Throwable t) {
            System.err.println("[Flint] " + name + " nicht angepasst: " + t);
            return null;
        }
    }

    private static void model(InsnList in, int who, String hook) { in.add(new VarInsnNode(ALOAD, 0)); in.add(new VarInsnNode(ALOAD, who)); hook(in, hook, "(Ljava/lang/Object;Ljava/lang/Object;)V"); }

    private static void fog(InsnList in, int var, String name, String desc) { in.add(new VarInsnNode(FLOAD, var)); hook(in, name, desc); in.add(new VarInsnNode(FSTORE, var)); }

    private static void patch(ClassNode c, MethodNode m) {
        String cls = c.name.substring(c.name.lastIndexOf('/') + 1), id = cls + "." + m.name + m.desc;
        InsnList in = new InsnList();
        if (c.name.equals(GRAPHICS) && m.name.equals("getBackendsToTry")) { // Das Overlay braucht OpenGL: "Standard" probiert es zuerst. Ausdrücklich gewähltes Vulkan bleibt.
            LabelNode go = new LabelNode();
            in.add(new VarInsnNode(ALOAD, 0)); in.add(new FieldInsnNode(GETSTATIC, c.name, "DEFAULT", "L" + c.name + ";")); in.add(new JumpInsnNode(IF_ACMPNE, go));
            in.add(new FieldInsnNode(GETSTATIC, c.name, "OPENGL", "L" + c.name + ";")); in.add(new MethodInsnNode(INVOKEVIRTUAL, c.name, m.name, m.desc, false)); in.add(new InsnNode(ARETURN));
            in.add(go); same(c, in);
        } else switch (id) {
            case "GLFW.glfwSwapBuffers(J)V":
            case "SDLVideo.SDL_GL_SwapWindow(J)Z": in.add(new VarInsnNode(LLOAD, 0)); hook(in, "frame", "(J)V"); break;
            case "Display.swapBuffers()V": in.add(new InsnNode(LCONST_0)); hook(in, "frame", "(J)V"); break;
            case "GLFW.glfwSetInputMode(JII)V":
                in.add(new VarInsnNode(LLOAD, 0)); in.add(new VarInsnNode(ILOAD, 2)); in.add(new VarInsnNode(ILOAD, 3));
                hook(in, "inputMode", "(JII)Z"); returnIf(c, m, in); break;
            case "SDLMouse.SDL_SetWindowRelativeMouseMode(JZ)Z":
                in.add(new VarInsnNode(LLOAD, 0)); in.add(new VarInsnNode(ILOAD, 2)); hook(in, "cursor", "(JZ)Z"); returnIf(c, m, in); break;
            case "Mouse.setGrabbed(Z)V":
                in.add(new InsnNode(LCONST_0)); in.add(new VarInsnNode(ILOAD, 0)); hook(in, "cursor", "(JZ)Z"); returnIf(c, m, in);
                if (DEV) { m.instructions.clear(); m.tryCatchBlocks.clear(); m.localVariables = null; in.add(new InsnNode(RETURN)); } break;
            case "GLFW.glfwGetKey(JI)I":
            case "Keyboard.isKeyDown(I)Z":
            case "Mouse.isButtonDown(I)Z":
            case "Mouse.getDX()I":
            case "Mouse.getDY()I": hook(in, "blocked", "()Z"); returnIf(c, m, in); break;
            case "Keyboard.next()Z": loop(c, m, 1); return;
            case "Mouse.next()Z": loop(c, m, 2); return;
            case "SDLEvents.SDL_PollEvent(Lorg/lwjgl/sdl/SDL_Event;)Z": loop(c, m, 0); return;
            default:
                if (cls.equals("GLFW") && m.name.matches("glfwSet(Key|Char|CharMods|MouseButton|CursorPos|Scroll" + (DEV ? "|WindowFocus" : "") + ")Callback")) {
                    in.add(new VarInsnNode(ALOAD, 2)); in.add(new LdcInsnNode(m.name)); hook(in, "wrap", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;");
                    in.add(new TypeInsnNode(CHECKCAST, Type.getArgumentTypes(m.desc)[1].getInternalName())); in.add(new VarInsnNode(ASTORE, 2));
                } else if (DEV) hidden(c, m, id, in);
        }
        if (in.size() > 0) m.instructions.insert(in);
    }

    /** Nur im Testmodus: Fenster unsichtbar halten, damit automatische Tests den Desktop nicht stören. */
    private static void hidden(ClassNode c, MethodNode m, String id, InsnList in) {
        if (id.startsWith("GLFW.glfwCreateWindow(II")) {
            in.add(new LdcInsnNode(0x20004)); in.add(new InsnNode(ICONST_0)); in.add(new MethodInsnNode(INVOKESTATIC, c.name, "glfwWindowHint", "(II)V", false)); // GLFW_VISIBLE
        } else if (id.startsWith("SDLVideo.SDL_CreateWindow(")) {
            in.add(new VarInsnNode(LLOAD, 3)); in.add(new LdcInsnNode(8L)); in.add(new InsnNode(LOR)); in.add(new VarInsnNode(LSTORE, 3)); // SDL_WINDOW_HIDDEN
        } else if (id.equals("SDLVideo.SDL_ShowWindow(J)Z") || id.equals("Display.isActive()Z")) { m.instructions.clear(); m.tryCatchBlocks.clear(); m.localVariables = null; in.add(new InsnNode(ICONST_1)); in.add(new InsnNode(IRETURN)); }
        else if (id.startsWith("Display.create(Lorg/lwjgl/opengl/PixelFormat;Lorg/lwjgl/opengl/Drawable;Lorg/lwjgl/opengl/ContextAttribs;)")) {
            in.add(new LdcInsnNode(-4000)); in.add(new LdcInsnNode(-4000)); in.add(new MethodInsnNode(INVOKESTATIC, c.name, "setLocation", "(II)V", false));
        }
    }

    private static void hook(InsnList in, String name, String desc) { in.add(new MethodInsnNode(INVOKESTATIC, HOOKS, name, desc, false)); }

    /** if (Haken) return 0/false; */
    private static void returnIf(ClassNode c, MethodNode m, InsnList in) {
        LabelNode go = new LabelNode();
        in.add(new JumpInsnNode(IFEQ, go));
        if (m.desc.endsWith("V")) in.add(new InsnNode(RETURN));
        else { in.add(new InsnNode(ICONST_0)); in.add(new InsnNode(IRETURN)); }
        in.add(go); same(c, in);
    }

    /** next()/PollEvent(): vom Menü verschluckte Events überspringen. */
    private static void loop(ClassNode c, MethodNode m, int kind) {
        MethodNode n = new MethodNode(m.access, m.name, m.desc, null, m.exceptions.toArray(new String[0]));
        m.name = "flint$" + m.name; m.access = ACC_PRIVATE | ACC_STATIC;
        InsnList in = n.instructions;
        LabelNode top = new LabelNode(), end = new LabelNode();
        in.add(top); same(c, in);
        if (kind == 0) in.add(new VarInsnNode(ALOAD, 0));
        in.add(new MethodInsnNode(INVOKESTATIC, c.name, m.name, m.desc, false));
        in.add(new JumpInsnNode(IFEQ, end));
        in.add(kind == 0 ? new VarInsnNode(ALOAD, 0) : new InsnNode(ACONST_NULL)); in.add(new InsnNode(ICONST_0 + kind)); hook(in, "event", "(Ljava/lang/Object;I)Z");
        in.add(new JumpInsnNode(IFNE, top));
        in.add(new InsnNode(ICONST_1)); in.add(new InsnNode(IRETURN));
        in.add(end); same(c, in);
        in.add(new InsnNode(ICONST_0)); in.add(new InsnNode(IRETURN));
        c.methods.add(n);
    }

    private static void same(ClassNode c, InsnList in) { if ((c.version & 0xffff) >= V1_6) in.add(new FrameNode(F_SAME, 0, null, 0, null)); }
}
