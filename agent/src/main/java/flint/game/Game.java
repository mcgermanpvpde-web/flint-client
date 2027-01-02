package flint.game;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Liest Spielwerte per Reflection. Die Namen je Laufzeit-Namensraum kommen aus dev/names.mjs und sind innerhalb eines Namensraums über alle Versionen stabil.
 * Fehlt etwas, liefern alle Zugriffe null und das zugehörige Modul zeigt "nicht verfügbar".
 */
final class Game {
    // Mojang (ab 26.1) | Fabric intermediary (1.14-1.21) | Legacy Fabric (1.3-1.13) | Forge SRG (bis 1.16: func_/field_, 1.17 bis 1.20.4: m_/f_; danach Mojang)
    private static final String[] NAMES = {
        "Minecraft|net.minecraft.client.Minecraft|net.minecraft.class_310|net.minecraft.class_1600,net.minecraft.client.Minecraft|net.minecraft.client.Minecraft",
        "chatScreen|net.minecraft.client.gui.screens.ChatScreen|net.minecraft.class_408|net.minecraft.class_359|net.minecraft.client.gui.GuiChat,net.minecraft.client.gui.screen.ChatScreen,net.minecraft.client.gui.screens.ChatScreen",
        "titleScreen|net.minecraft.client.gui.screens.TitleScreen|net.minecraft.class_442|net.minecraft.class_624|net.minecraft.client.gui.GuiMainMenu,net.minecraft.client.gui.screen.MainMenuScreen,net.minecraft.client.gui.screens.TitleScreen",
        "getInstance|getInstance|method_1551|method_2965|func_71410_x,m_91087_",
        "player|player|field_1724|field_10310,field_3805|field_71439_g,f_91074_",
        "level|level|field_1687|field_3803|field_71441_e,f_91073_",
        "options|options|field_1690|field_3823|field_71474_y,f_91066_",
        "screen|screen|field_1755|field_3816|field_71462_r,f_91080_",
        "gui|gui|||", "hud|hud|||", "isHidden|isHidden|||",
        "connection|getConnection|method_1562|method_2960|func_147114_u,m_91403_",
        "server|getCurrentServer|method_1558|method_6625|func_147104_D,m_91089_",
        "ip|ip|field_3761|field_1687|field_78845_b,f_105363_",
        "fov|fov|field_1826|field_958,field_19984|field_74334_X,f_92068_",
        "gamma|gamma|field_1840|field_959,field_19985|field_74333_Y,f_92071_",
        "sensitivity|sensitivity|field_1843|field_972,field_19988|field_74341_c,f_92053_",
        "sprint|keySprint|field_1867|field_7657|field_151444_V,f_92091_",
        "sneak|keyShift|field_1832|field_939|field_74311_E,f_92090_,field_228046_af_",
        "hideGui|hideGui|field_1842|field_948|field_74319_N,f_92062_",
        "value|value|field_37868||f_231481_",
        "pressed|isDown|field_1653|field_908|field_74513_e,f_90817_",
        "getX|getX|method_23317||m_20185_,func_226277_ct_", "getY|getY|method_23318||m_20186_,func_226278_cu_", "getZ|getZ|method_23321||m_20189_,func_226281_cx_",
        "x||field_5987|field_3252|field_70165_t", "y||field_6010|field_3253|field_70163_u", "z||field_6035|field_3254|field_70161_v",
        "bodyYaw|yBodyRot|field_6283||field_70761_aq,f_20883_", "yaw|yRot|field_6031|field_3258|field_70177_z,f_19857_", "pitch|xRot|field_5965|field_3193|field_70125_A,f_19858_",
        "uuid|getUUID|method_5667|method_6099|func_110124_au,m_20148_,m_142081_",
        "playerInfo|getPlayerInfo|method_2871|method_9655|func_175102_a,m_104949_",
        "latency|getLatency|method_2959|method_9683|func_178853_c,m_105330_",
        "slot|getItemBySlot|method_6118|method_13043,method_4484|func_184582_a,func_71124_b,m_6844_",
        "maxDamage|getMaxDamage|method_7936|method_3441|func_77958_k,m_41776_",
        "damage|getDamageValue|method_7919|method_3439|func_77952_i,func_77960_j,m_41773_",
        "effects|getActiveEffects|method_6026|method_6120|func_70651_bq,m_21220_",
        "duration|getDuration|method_5584|method_2453|func_76459_b,m_19557_",
        "amplifier|getAmplifier|method_5578|method_2455|func_76458_c,m_19564_",
        "effectName|getDescriptionId|method_5586|method_2456|func_76453_d,m_19576_",
        "biome|getBiome|method_31081,method_23753,method_8310|method_8577,method_3773|func_242406_i,m_45837_,m_204166_,func_226691_t_,func_180494_b,func_72807_a",
        "biomeId|getDescriptionId|method_8689|method_11506,method_16446|func_185359_l,func_210773_k", "biomeName|||field_4660|field_76791_y",
        "light|getBrightness|method_8314|method_16370,method_8501,method_3667|func_175642_b,func_72972_b,m_45517_,func_226658_a_",
        "health|getHealth|method_6032|method_6122|func_110143_aJ,m_21223_",
        "food|getFoodData|method_7344|method_3188|func_71024_bL,m_36324_", "saturation|getSaturationLevel|method_7589|method_3249|func_75115_e,m_38722_",
        "dayTime|getDefaultClockTime,getDayTime|method_8532|method_3583|func_72820_D,m_46468_", "gameTime|getGameTime|method_8510,method_75260|method_4678|func_82737_E,m_46467_",
        "rain|rainLevel|field_9235|field_4550|field_73004_o,f_46438_", "rainOld|oRainLevel|field_9253|field_4549|field_73003_n,f_46437_",
        "getInventory|getInventory|method_31548||m_150109_", "inventory||field_7514|field_3999|field_71071_by",
        "inventorySize|getContainerSize|method_5439|method_2388|func_70302_i_,m_6643_", "inventorySlot|getItem|method_5438|method_2381|func_70301_a,m_8020_",
        "item|getItem|method_7909|method_3421|func_77973_b,m_41720_", "count|getCount|method_7947|method_13652|func_190916_E,m_41613_", "countField|||field_4376|field_77994_a",
        "players|getOnlinePlayers|method_2880|method_9656|func_175106_d,m_105142_",
        "gameRenderer|gameRenderer|field_1773||field_71460_t,f_91063_", "mainCamera|mainCamera|field_18765||field_215317_L,f_109054_", "cameraPos|position|field_18712||field_216792_d,f_90552_",
        "xo|xo|field_6014|field_3249|field_70169_q", "yo|yo|field_6036|field_3250|field_70167_r", "zo|zo|field_5969|field_3251|field_70166_s",
        "renderBuffers|renderBuffers|field_20951||field_228415_m_,f_109464_", "bufferSource|bufferSource|method_23000||func_228487_b_,m_110104_", "last|last|method_23760||func_227866_c_,m_85850_",
        "dispatcher|entityRenderDispatcher|field_1731||field_175616_W,f_90994_", "packedLight|getPackedLightCoords|method_23839||func_229085_a_,m_114394_",
        "renderTypes|net.minecraft.client.renderer.rendertype.RenderTypes,net.minecraft.client.renderer.RenderType|net.minecraft.class_12249,net.minecraft.class_1921||net.minecraft.client.renderer.RenderType", "cutout|entityCutoutNoCull,entityCutout|method_75994,method_23578||func_228640_c_,m_110458_",
        "noCollision|noCollision|method_18026||func_217351_c,func_226664_a_,m_45772_", "collisions|||method_3608,method_3665|func_184144_a,func_147461_a", "liquid|containsAnyLiquid|method_22345,method_8599|method_3685|func_72953_d,m_46855_",
        "skinLocation||method_3117|method_5725|func_110306_p,m_108560_", "getSkin|getSkin|method_52814||m_294544_", "skinBody|body,texture|comp_1626||f_290339_", "texturePath|texturePath|comp_3627||",
        "textures|getTextureManager|method_1531|method_5570|func_110434_K,m_91097_", "getTexture|getTexture|method_4619|method_5852|func_110581_b,func_229267_b_,m_118506_", "textureId|getId|method_4624|method_5855|func_110552_b,m_117963_", "gpuTexture|texture,getTexture|method_68004||", "glId|glId|method_68427||",
        "brightness||method_5718|method_2533|func_70013_c", "invisible|isInvisible|method_5767|method_4446|func_82150_aj,m_20145_",
        "people|players|field_18226|field_4544|field_73010_i,field_217431_w,f_104566_", "profile|getGameProfile|method_7334|method_8429|func_146103_bH,m_36316_", "profileName|getName,name|getName,name|getName|getName,name",
        "infoProfile|getProfile|method_2966|method_9671|func_178845_a,m_105312_", "profileId|id,getId|id,getId|id,getId|id,getId",
        "stateView|viewRotationMatrix|||", "statePos|pos|||", // CameraRenderState ab 26.1
        "singleServer|singleplayerServer|field_1766|field_3784|field_71437_Z,f_91007_", "storage|storageSource|field_23784||field_71310_m,f_129744_", "levelId|levelId|field_23769||field_237280_d_,f_78272_", "folder||method_3865|method_2028|func_71270_I",
        "dimension|dimension|method_27983||func_234923_W_,m_46472_", "dimensionOld||field_6026|field_5323,field_16696|field_71093_bK",
        "biomes|biomeManager|field_20639||field_226689_w_,f_46420_", "seed|biomeZoomSeed|field_20641||field_226833_b_,f_47863_",
        "loading|overlay|field_18175||field_213279_p,f_91081_", "show||method_1507||func_147108_a", "connectScreen|net.minecraft.client.gui.screens.ConnectScreen|net.minecraft.class_412||net.minecraft.client.gui.screen.ConnectingScreen,net.minecraft.client.gui.screens.ConnectScreen",
        "skinModel|model|comp_1629||f_290793_", "modelName||method_3121|method_9716|func_175154_l,m_108564_",
        "component|net.minecraft.network.chat.Component|net.minecraft.class_2561||net.minecraft.network.chat.Component", "literal|literal|method_43470||m_237113_", "textComponent||net.minecraft.class_2585||net.minecraft.util.text.StringTextComponent,net.minecraft.network.chat.TextComponent", "append|append|method_10852||func_230529_a_,func_150257_a,m_7220_",
        "camera|cameraType|field_26677,field_1850|field_949|field_243228_bb,field_74320_O,f_92111_", "getId|getId|method_5628|method_8365|func_145782_y,m_142049_,m_19879_", "stateId|id|field_53528||",
        "head|head|field_3398|field_1473|field_78116_c,f_102808_", "hat|hat|field_3394|field_1474|field_178720_f,field_78114_d,f_102809_", "body|body|field_3391|field_1475|field_78115_e,f_102810_",
        "rightArm|rightArm|field_3401|field_10556,field_1476|field_178723_h,field_78112_f,f_102811_", "leftArm|leftArm|field_27433,field_3390|field_10557,field_1477|field_178724_i,field_78113_g,f_102812_",
        "rightLeg|rightLeg|field_3392|field_10558,field_1478|field_178721_j,field_78123_h,f_102813_", "leftLeg|leftLeg|field_3397|field_10559,field_1479|field_178722_k,field_78124_i,f_102814_",
        "px|x|field_3657|field_1597|field_78800_c,f_104200_", "py|y|field_3656|field_1598|field_78797_d,f_104201_", "pz|z|field_3655|field_1599|field_78798_e,f_104202_",
        "xRot|xRot|field_3654|field_1600|field_78795_f,f_104203_", "yRot|yRot|field_3675|field_1601|field_78796_g,f_104204_", "zRot|zRot|field_3674|field_1602|field_78808_h,f_104205_",
        "overlay|overlayTexture|field_20949||field_228375_t_,f_109075_", "hurtPixels|texture,textureView|field_21013||field_229197_b_,f_118084_", // ab hier für Bild, die Matrix ab 1.21.6 kommt aus JOML und heißt überall gleich
        "pose|pose|method_51448||m_280168_", "push|pushPose,pushMatrix|method_22903,pushMatrix||func_227860_a_,m_85836_", "pop|popPose,popMatrix|method_22909,popMatrix||func_227865_b_,m_85849_", "move|translate|method_22904,translate||func_227861_a_,m_85837_", "grow|scale|method_22905,scale||func_227862_a_,m_85841_",
        "publish|publishServer|method_3763||m_7386_", "published|isPublished|method_3860||m_6992_", "unpublish|unpublishServer|||", "pinger|lanPinger|field_5519||f_120018_", // ab 1.18, für Gastgeber
    };
    private static final Object NONE = new Object();
    private static final java.util.regex.Pattern BIOME = java.util.regex.Pattern.compile("biome(?: / |\\.)[a-z0-9_-]+[:.]([a-z0-9_/.-]+)");
    private final Map<String, String[]> names = new HashMap<>();
    private final Map<Class<?>, Map<String, Object>> members = new HashMap<>();
    private Object mc;
    private long nextTry;
    private int tries;
    Object player, options, screen, level;
    boolean world, hidden, chat, title;

    /** Einmal pro Frame. */
    void update() {
        if (mc == null) { find(); return; }
        if (options == null) options = field(mc, "options");
        player = field(mc, "player");
        level = field(mc, "level"); world = player != null && level != null;
        Object gui = null, holder = mc;
        if (member(mc.getClass(), "screen", false) == null) holder = gui = field(mc, "gui"); // ab 26.2 in Gui
        Object before = screen;
        screen = field(holder, "screen");
        if (screen != before) { chat = shows("chatScreen"); title = shows("titleScreen"); }
        Object hide = options == null ? null : field(options, "hideGui");
        if (hide == null && (gui != null || (gui = field(mc, "gui")) != null)) hide = field(field(gui, "hud"), "isHidden");
        hidden = Boolean.TRUE.equals(hide);
        if (ziel != null) { if (world) ziel = null; else if (title && field(mc, "loading") == null) { String[] z = ziel.split(" "); ziel = null; try { verbinde(z[0], z[1], Integer.parseInt(z[2])); } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { System.err.println("[Flint] Beitreten geht hier nicht: " + e); } } }
    }

    /** 1.14 bis 1.19: Dort verbindet sich --server schon, während noch geladen wird, und das Spiel stürzt dann gern ab. Deshalb geht Flint erst vom Titelbild aus auf den Server. Adresse, Host und Port. */
    private String ziel = System.getProperty("flint.beitreten");

    private void verbinde(String adresse, String host, int port) throws ReflectiveOperationException {
        Class<?> c = null;
        for (String n : names.get("connectScreen")) try { c = Class.forName(n, false, mc.getClass().getClassLoader()); break; } catch (ClassNotFoundException e) { /* anderer Name */ }
        if (c == null) throw new ClassNotFoundException("ConnectScreen");
        for (java.lang.reflect.Constructor<?> k : c.getDeclaredConstructors()) { Class<?>[] p = k.getParameterTypes(); if (p.length == 4 && p[2] == String.class && p[3] == int.class) { k.setAccessible(true); call(mc, "show", k.newInstance(screen, mc, host, port)); return; } } // bis 1.16
        for (Method m : c.getDeclaredMethods()) { // ab 1.17: startConnecting(Screen, Minecraft, ServerAddress, ServerData)
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 4 || !java.lang.reflect.Modifier.isStatic(m.getModifiers()) || !p[1].isInstance(mc)) continue;
            Object a = null;
            for (Method q : p[2].getDeclaredMethods()) if (java.lang.reflect.Modifier.isStatic(q.getModifiers()) && q.getReturnType() == p[2] && q.getParameterTypes().length == 1 && q.getParameterTypes()[0] == String.class) { q.setAccessible(true); a = q.invoke(null, adresse); }
            java.lang.reflect.Constructor<?> k = p[3].getDeclaredConstructor(String.class, String.class, boolean.class); k.setAccessible(true); m.setAccessible(true);
            m.invoke(null, screen, mc, a, k.newInstance(adresse, adresse, false)); return;
        }
        throw new NoSuchMethodException("ConnectScreen");
    }

    boolean found() { return mc != null; }

    ClassLoader loader() { return mc.getClass().getClassLoader(); }

    /** Der eingebaute Server der eigenen Welt, null = keine offen */
    Object eigeneWelt() { return field(mc, "singleServer"); }

    /** Wie „Im LAN öffnen“. Die Parameter wechseln: bis 26.1 (Spielmodus, Befehle, Port), ab 26.2 mit Reichweite davor, ab 26.3 ohne Spielmodus. Ohne Spielmodus gilt der der Welt. */
    void veroeffentliche(Object welt, boolean befehle, int port) throws ReflectiveOperationException {
        if (Boolean.TRUE.equals(call(welt, "published"))) { call(welt, "unpublish"); Object p = field(welt, "pinger"); if (p instanceof Thread) ((Thread) p).interrupt(); } // sonst rufen zwei ins Netz
        Method m = method(welt, "publish");
        if (m == null) throw new NoSuchMethodException("publishServer");
        Class<?>[] t = m.getParameterTypes(); Object[] a = new Object[t.length];
        for (int i = 0; i < t.length; i++) if (t[i] == boolean.class) a[i] = befehle; else if (t[i] == int.class) a[i] = port; else for (Object e : t[i].getEnumConstants()) if (((Enum<?>) e).name().equals("LAN")) a[i] = e;
        if (!Boolean.TRUE.equals(m.invoke(welt, a))) throw new IllegalStateException("Minecraft hat die Welt nicht geöffnet");
    }

    private boolean shows(String key) {
        if (screen != null) for (Class<?> c = screen.getClass(); c != null; c = c.getSuperclass()) for (String n : names.get(key)) if (c.getName().equals(n)) return true;
        return false;
    }

    private void find() {
        long now = System.currentTimeMillis();
        if (now < nextTry || tries > 120) return;
        nextTry = now + 500; tries++;
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        for (int ns = 1; ns <= 4 && mc == null; ns++) {
            names.clear(); members.clear();
            for (String n : NAMES) { String[] s = n.split("\\|", -1); names.put(s[0], s[ns].split(",")); }
            for (String cn : names.get("Minecraft")) try {
                Method m = (Method) member(Class.forName(cn, false, cl), "getInstance", true);
                if (m != null) mc = m.invoke(null);
            } catch (ReflectiveOperationException | LinkageError e) { /* anderer Namensraum */ }
        }
    }

    /** Wo die Kamera steht, ab 1.14 */
    double[] cameraPosition() { return vector(field(field(field(mc, "gameRenderer"), "mainCamera"), "cameraPos")); }

    private static final String[] OLD = {"xo", "yo", "zo"}, NOW = {"x", "y", "z"};

    /** Bis 1.13 liegt der Nullpunkt an den Füßen des Betrachters. */
    double[] between(Object e, float part) {
        double[] r = new double[3];
        for (int i = 0; i < 3; i++) { Object a = field(e, OLD[i]), b = field(e, NOW[i]); if (a == null || b == null) return null; r[i] = (Double) a + ((Double) b - (Double) a) * part; }
        return r;
    }

    /** x, y, z eines Vec3: seine ersten drei Kommazahlen */
    static double[] vector(Object v) {
        if (v == null) return null;
        Field[] f = AXES.get(v.getClass());
        if (f == null) {
            java.util.List<Field> l = new java.util.ArrayList<>();
            for (Field x : v.getClass().getDeclaredFields()) if (l.size() < 3 && x.getType() == double.class && !Modifier.isStatic(x.getModifiers())) { x.setAccessible(true); l.add(x); }
            AXES.put(v.getClass(), f = l.toArray(new Field[0]));
        }
        try { return f.length == 3 ? new double[] {f[0].getDouble(v), f[1].getDouble(v), f[2].getDouble(v)} : null; } catch (IllegalAccessException e) { return null; }
    }

    private static final Map<Class<?>, Field[]> AXES = new HashMap<>();

    private static java.lang.reflect.Constructor<?> box(Class<?> c) { try { return c.getConstructor(double.class, double.class, double.class, double.class, double.class, double.class); } catch (NoSuchMethodException e) { return null; } }

    /** Ist dort Platz? r = halbe Breite, h = Höhe. null = nicht herauszufinden. */
    Boolean free(double x, double y, double z, double r, double h) {
        Method m = level == null ? null : (Method) member(level.getClass(), "noCollision", true);
        if (m == null && level != null) m = (Method) member(level.getClass(), "collisions", true);
        if (m == null) return null;
        Class<?>[] t = m.getParameterTypes();
        try {
            Object b = box(t[t.length - 1]).newInstance(x - r, y, z - r, x + r, y + h, z + r), v = t.length == 1 ? m.invoke(level, b) : m.invoke(level, null, b);
            return v instanceof Boolean ? (Boolean) v : v instanceof java.util.Collection ? (Boolean) ((java.util.Collection<?>) v).isEmpty() : null;
        } catch (ReflectiveOperationException e) { return null; }
    }

    /** Steht in diesem Kasten Wasser oder Lava? */
    boolean liquid(double x, double y, double z, double r, double h) {
        Method m = level == null ? null : (Method) member(level.getClass(), "liquid", true);
        try { return m != null && Boolean.TRUE.equals(m.invoke(level, box(m.getParameterTypes()[0]).newInstance(x - r, y, z - r, x + r, y + h, z + r))); } catch (ReflectiveOperationException e) { return false; }
    }

    /** Helligkeit am Spieler von 0 bis 1 mit Tageszeit, bis 1.14 */
    float brightness(Object who) {
        Method m = who == null ? null : (Method) member(who.getClass(), "brightness", true);
        Object b = m == null ? null : m.getParameterTypes().length == 0 ? call(who, "brightness") : call(who, "brightness", 1f);
        return b instanceof Float ? (Float) b : 1;
    }

    /** OpenGL-Nummer der eigenen Skin-Textur oder 0. Mitgelieferte Skins (Steve, Alex …) bleiben außen vor, die teilen sich mehrere Spieler. */
    int skinTexture() { return skinTexture(false); }

    /** Schmale Arme? null = nicht herauszufinden */
    Boolean slim() {
        Object m = call(player, "modelName");
        if (m == null) m = call(call(player, "getSkin"), "skinModel");
        return m == null ? null : m.toString().equalsIgnoreCase("slim");
    }

    /** jeder: auch einen mitgelieferten, nur zum Ansehen */
    int skinTexture(boolean jeder) {
        Object at = call(player, "skinLocation");
        if (at == null) { Object s = call(player, "getSkin"); at = field(s, "skinBody"); Object p = call(at, "texturePath"); if (p != null) at = p; }
        if (at == null || !jeder && !at.toString().contains("skins/") && System.getProperty("flint.dev") == null) return 0;
        return texture(call(call(mc, "textures"), "getTexture", at));
    }

    /** Die Textur, aus der getroffene Wesen ihr Rot bekommen, 0 = gibt es nicht (bis 1.14) */
    int hurtTexture() { return texture(field(field(field(mc, "gameRenderer"), "overlay"), "hurtPixels")); }

    private int texture(Object t) {
        Object id = call(t, "textureId");
        if (id == null) id = call(call(t, "gpuTexture"), "glId");
        return id instanceof Integer ? (Integer) id : 0;
    }

    String uuid() { return uuid(player); }

    String uuid(Object who) { return String.valueOf(call(who, "uuid")).replace("-", ""); }

    /** Licht am Spieler, so gepackt, wie Minecraft es zum Zeichnen braucht */
    int packedLight(Object who) { Object l = call(field(mc, "dispatcher"), "packedLight", who, 1f); return l instanceof Integer ? (Integer) l : 0xF000F0; }

    /** Statische Methode, die aus einer Textur die Zeichenart für Figuren macht */
    Method renderType(ClassLoader cl) throws NoSuchMethodException {
        for (String cn : names.get("renderTypes")) try {
            Class<?> c = Class.forName(cn, false, cl);
            for (String n : names.get("cutout")) for (Method m : c.getDeclaredMethods()) if (m.getName().equals(n) && m.getParameterTypes().length == 1) { m.setAccessible(true); return m; }
        } catch (ClassNotFoundException e) { /* ältere Version */ }
        throw new NoSuchMethodException("cutout");
    }

    private java.lang.reflect.Method pass;
    private boolean noPass;

    /** Forge zeichnet bis 1.12 alle Wesen zweimal, das zweite Mal nur für halb Durchsichtiges. */
    boolean secondPass() {
        if (noPass || player == null) return false;
        try {
            if (pass == null) pass = Class.forName("net.minecraftforge.client.MinecraftForgeClient", false, player.getClass().getClassLoader()).getMethod("getRenderPass");
            return Integer.valueOf(1).equals(pass.invoke(null));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) { noPass = true; return false; }
    }

    /** Trägt er dort etwas? Ab 1.11 steckt auch in einem leeren Platz ein Stapel. */
    boolean wears(Object who, String slot) {
        Object s = stack(who, slot); if (s == null) return false;
        Object c = call(s, "count"); if (c == null) c = field(s, "countField");
        return !(c instanceof Integer) || (Integer) c > 0;
    }

    Object item(Object who, String slot) { return call(stack(who, slot), "item"); }

    private Object member(Class<?> c, String key, boolean method) {
        Map<String, Object> m = members.get(c);
        if (m == null) members.put(c, m = new HashMap<>());
        Object r = m.get(key);
        if (r == null) m.put(key, r = lookup(c, key, method));
        return r == NONE ? null : r;
    }

    private Object lookup(Class<?> c, String key, boolean method) {
        for (String n : names.get(key)) if (!n.isEmpty()) for (Class<?> k = c; k != null; k = k.getSuperclass()) try {
            AccessibleObject found = null;
            if (!method) found = k.getDeclaredField(n);
            else for (Method m : k.getDeclaredMethods()) if (m.getName().equals(n) && fits(key, m)) found = m;
            if (found != null) { found.setAccessible(true); return found; }
        } catch (NoSuchFieldException e) { /* Oberklasse prüfen */ }
        if (method) for (String n : names.get(key)) for (Method m : c.getMethods()) if (m.getName().equals(n) && fits(key, m)) { m.setAccessible(true); return m; } // Standardmethoden aus Interfaces
        return NONE;
    }

    private static boolean fits(String key, Method m) {
        Class<?>[] p = m.getParameterTypes();
        if (key.equals("biome") || key.equals("light")) { for (Class<?> c : p) if (c != int.class && !c.isEnum() && blockPos(c) == null) return false; return p.length > 0; }
        if (key.equals("inventorySlot")) return p.length == 1 && p[0] == int.class;
        if (key.equals("slot")) return p.length == 1 && (p[0].isEnum() || p[0] == int.class);
        if (key.equals("packedLight")) return p.length == 2 && p[1] == float.class && !p[0].isPrimitive();
        if (key.equals("brightness")) return p.length == 0 || p.length == 1 && p[0] == float.class;
        if (key.equals("noCollision") || key.equals("liquid")) return p.length == 1 && box(p[0]) != null;
        if (key.equals("collisions")) return p.length > 0 && p.length < 3 && box(p[p.length - 1]) != null;
        if (key.equals("getTexture")) return p.length == 1 && !p[0].isPrimitive();
        if (key.equals("literal")) return p.length == 1 && p[0] == String.class && Modifier.isStatic(m.getModifiers());
        if (key.equals("append")) return p.length == 1 && p[0].isInterface() && !m.isBridge();
        if (key.equals("move") || key.equals("grow")) { for (Class<?> c : p) if (c != p[0] || c != float.class && c != double.class) return false; return p.length == 3 || p.length == 2; }
        if (key.equals("publish")) return p.length > 2 && p[p.length - 2] == boolean.class && p[p.length - 1] == int.class;
        if (key.equals("playerInfo")) return p.length == 1 && p[0] == UUID.class;
        return p.length == 0 && !m.isBridge() && (key.equals("getInstance") == Modifier.isStatic(m.getModifiers()));
    }

    private static java.lang.reflect.Constructor<?> blockPos(Class<?> c) { try { return c.getConstructor(int.class, int.class, int.class); } catch (NoSuchMethodException e) { return null; } }

    /** Weltmethode an der Spielerposition. Die Parameter sind je nach Version (x, z), (x, y, z) oder BlockPos, dazu eventuell die Lichtart. */
    private Object at(String key) {
        double[] p = position();
        Method m = level == null || p == null ? null : (Method) member(level.getClass(), key, true);
        if (m == null) return null;
        int x = (int) Math.floor(p[0]), y = (int) Math.floor(p[1]), z = (int) Math.floor(p[2]), n = 0, ints = 0;
        Class<?>[] t = m.getParameterTypes();
        Object[] a = new Object[t.length];
        for (Class<?> c : t) if (c == int.class) ints++;
        int[] v = ints == 2 ? new int[] {x, z} : new int[] {x, y, z};
        try {
            for (int i = 0; i < t.length; i++)
                if (t[i] == int.class) a[i] = v[n++];
                else if (t[i].isEnum()) { for (Object e : t[i].getEnumConstants()) if (((Enum<?>) e).name().equalsIgnoreCase("block")) a[i] = e; }
                else a[i] = blockPos(t[i]).newInstance(x, y, z);
            return m.invoke(level, a);
        } catch (ReflectiveOperationException e) { return null; }
    }

    Integer light() { return (Integer) at("light"); }

    /** "Sunflower Plains" aus "ResourceKey[minecraft:worldgen/biome / minecraft:sunflower_plains]", "biome.minecraft.sunflower_plains" oder dem alten Klartextnamen. */
    String biome() {
        Object b = at("biome"), n = call(b, "biomeId");
        if (b == null) return null;
        if (n == null) n = field(b, "biomeName");
        java.util.regex.Matcher m = BIOME.matcher(n == null ? b.toString() : n.toString());
        String s = m.find() ? m.group(1) : n == null ? null : n.toString();
        if (s == null) return null;
        StringBuilder r = new StringBuilder();
        for (String w : s.split("[_/ ]")) if (!w.isEmpty()) r.append(r.length() > 0 ? " " : "").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return r.toString();
    }

    Float health() { return (Float) call(player, "health"); }

    Float saturation() { return (Float) call(call(player, "food"), "saturation"); }

    /** Wirkt gerade ein Trank, dessen Name das enthält? */
    boolean effect(String name) {
        Object list = call(player, "effects");
        if (list instanceof java.util.Collection) for (Object e : ((java.util.Collection<?>) list).toArray()) if (String.valueOf(call(e, "effectName")).contains(name)) return true;
        return false;
    }

    Long time(String key) { return (Long) call(level, key); }

    /** Alle in der Tab-Liste */
    Object[] tabList() { Object l = call(connection(), "players"); return l instanceof java.util.Collection ? ((java.util.Collection<?>) l).toArray() : new Object[0]; }

    Object connection() { return call(mc, "connection"); }

    /** UUID eines Eintrags der Tab-Liste */
    UUID tabId(Object info) { Object id = call(call(info, "infoProfile"), "profileId"); return id instanceof UUID ? (UUID) id : null; }

    /** Setzt Text vor einen Namen, der je nach Version ein String oder eine Component ist. null = geht hier nicht. */
    Object before(String text, Object name) {
        if (name instanceof String) return text + name;
        if (name == null) return null;
        Object t = null; ClassLoader cl = name.getClass().getClassLoader();
        for (String key : new String[] {"component", "textComponent"}) for (String n : names.get(key)) if (t == null && !n.isEmpty()) try {
            Class<?> c = Class.forName(n, false, cl);
            if (key.equals("component")) { Method m = (Method) member(c, "literal", true); if (m != null) t = m.invoke(null, text); }
            else t = c.getConstructor(String.class).newInstance(text);
        } catch (ReflectiveOperationException e) { /* andere Version */ }
        Object r = call(t, "append", name);
        return r == null ? null : t;
    }

    /** Ein Text als Component, ab 1.19. null = geht hier nicht */
    Object text(String s) {
        for (String n : names.get("component")) if (!n.isEmpty()) try { return ((Method) member(Class.forName(n, false, mc.getClass().getClassLoader()), "literal", true)).invoke(null, s); } catch (ReflectiveOperationException | RuntimeException e) { /* andere Version */ }
        return null;
    }

    Integer players() { Object l = call(call(mc, "connection"), "players"); return l instanceof java.util.Collection ? (Integer) ((java.util.Collection<?>) l).size() : null; }

    /** Wie oft das Item in der Hand im ganzen Inventar steckt, 0 bei leerer Hand, null = nicht verfügbar. */
    Integer held() {
        if (player == null || member(player.getClass(), "slot", true) == null) return null;
        Object item = call(stack("MAINHAND"), "item"), inv = call(player, "getInventory");
        if (inv == null) inv = field(player, "inventory");
        Integer size = (Integer) call(inv, "inventorySize");
        if (size == null) return null;
        int sum = 0;
        if (item != null) for (int i = 0; i < size; i++) {
            Object s = call(inv, "inventorySlot", i);
            if (s == null || call(s, "item") != item) continue;
            Object c = call(s, "count");
            sum += (Integer) (c == null ? field(s, "countField") : c);
        }
        return sum;
    }

    private float savedRain;
    private Object rainLevel;

    /** Regen nur für die eigene Ansicht ausblenden. */
    void rain(boolean hide) {
        if (!hide && savedRain == 0) return;
        Object r = field(level, "rain");
        if (!(r instanceof Float)) return;
        if (hide && (Float) r > 0) { savedRain = (Float) r; rainLevel = level; set(level, "rain", 0f); set(level, "rainOld", 0f); }
        else if (!hide && savedRain > 0) { if (rainLevel == level) { set(level, "rain", savedRain); set(level, "rainOld", savedRain); } savedRain = 0; rainLevel = null; }
    }

    boolean hasRain() { return field(level, "rain") instanceof Float; }

    Object field(Object o, String key) {
        if (o == null) return null;
        Field f = (Field) member(o.getClass(), key, false);
        try { return f == null ? null : f.get(o); } catch (IllegalAccessException e) { return null; }
    }

    Method method(Object o, String key) { return o == null || mc == null ? null : (Method) member(o.getClass(), key, true); }

    Object call(Object o, String key, Object... args) {
        if (o == null) return null;
        Method m = (Method) member(o.getClass(), key, true);
        try { return m == null ? null : m.invoke(o, args); } catch (ReflectiveOperationException e) { return null; }
    }

    void set(Object o, String key, Object v) {
        try { ((Field) member(o.getClass(), key, false)).set(o, v); } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    /** Option als Zahl, egal ob float, double oder OptionInstance (ab 1.19). NaN = nicht vorhanden. */
    double option(String key) {
        Object v = field(options, key);
        if (v != null && !(v instanceof Number)) v = field(v, "value");
        return v instanceof Number ? ((Number) v).doubleValue() : Double.NaN;
    }

    void option(String key, double d) {
        Object v = field(options, key);
        if (v instanceof Float) set(options, key, (float) d);
        else if (v instanceof Double) set(options, key, d);
        else if (v != null) set(v, "value", field(v, "value") instanceof Integer ? (Object) (int) Math.round(d) : (Object) d);
    }

    Boolean pressed(String key) { return (Boolean) field(field(options, key), "pressed"); }

    void press(String key, boolean on) { Object k = field(options, key); if (k != null) set(k, "pressed", on); }

    /** x, y, z, Blickrichtung oder null. */
    double[] position() { return position(player); }

    double[] position(Object who) {
        Object x = call(who, "getX"), y = call(who, "getY"), z = call(who, "getZ"), yaw = field(who, "yaw");
        if (x == null) { x = field(who, "x"); y = field(who, "y"); z = field(who, "z"); }
        return x == null || y == null || z == null || yaw == null ? null : new double[] {(Double) x, (Double) y, (Double) z, (Float) yaw};
    }

    Integer ping() {
        Object id = call(player, "uuid"), info = id == null ? null : call(call(mc, "connection"), "playerInfo", id);
        return (Integer) call(info, "latency");
    }

    /** Bis 1.19 kennt Minecraft die Adresse nicht, wenn der Launcher es gleich auf den Server schickt. Dann gilt, was der Launcher sagt. */
    String server() {
        Object s = call(mc, "server");
        if (s != null) { direkt = null; return (String) field(s, "ip"); } // danach selbst verbunden
        return direkt == null || direkt.isEmpty() || !world || field(mc, "singleServer") != null ? null : direkt;
    }

    private String direkt = System.getProperty("flint.server");

    /** Woran man diese Welt wiedererkennt: bei einer eigenen Profil und Ordner, sonst die Adresse des Servers, dahinter #Bereich. null = nicht herauszufinden. */
    String welt() {
        Object own = field(mc, "singleServer");
        if (own != null) {
            Object id = field(field(own, "storage"), "levelId");
            if (id == null) id = call(own, "folder");
            return id instanceof String ? "welt:" + System.getProperty("flint.profil", "") + "/" + id : null;
        }
        String ip = server();
        if (ip == null || ip.trim().isEmpty()) return null;
        ip = ip.trim().toLowerCase(java.util.Locale.ROOT);
        return "server:" + (ip.endsWith(":25565") ? ip.substring(0, ip.length() - 6) : ip) + bereich();
    }

    boolean trennbar() { return level != null && member(level.getClass(), "biomes", false) != null; }

    /** Hinter einer Adresse liegen oft mehrere Welten, etwa Lobby und Survival. Ab 1.15 schickt der Server zu jeder eine Prüfzahl ihres Startwerts, ab 26.4 behält Minecraft sie nicht mehr. Leer = nicht zu unterscheiden. */
    private String bereich() {
        Object s = field(field(level, "biomes"), "seed");
        return s instanceof Long && (Long) s != 0 ? "#" + Long.toHexString((Long) s) : "";
    }

    /** overworld, nether, end oder der volle Name einer fremden Dimension */
    String dimension() {
        Object d = call(level, "dimension");
        if (d == null) d = field(player, "dimensionOld");
        if (d == null) return null;
        String s = d.toString();
        s = s.substring(s.lastIndexOf(' ') + 1).replace("]", "").replace("minecraft:", "");
        return s.equals("0") ? "overworld" : s.equals("-1") || s.equals("the_nether") ? "nether" : s.equals("1") || s.equals("the_end") ? "end" : s.indexOf('@') >= 0 ? "andere" : s;
    }

    /** Slots: HEAD, CHEST, LEGS, FEET, MAINHAND */
    private Object stack(String slot) { return stack(player, slot); }

    private Object stack(Object who, String slot) {
        Method m = who == null ? null : (Method) member(who.getClass(), "slot", true);
        if (m == null) return null;
        Object arg = null;
        Class<?> t = m.getParameterTypes()[0];
        if (t == int.class) arg = "MAINHAND FEET LEGS CHEST HEAD".substring(0, "MAINHAND FEET LEGS CHEST HEAD".indexOf(slot)).split(" ", -1).length - 1;
        else for (Object e : t.getEnumConstants()) if (((Enum<?>) e).name().equals(slot)) arg = e;
        return call(who, "slot", arg);
    }

    /** Verbleibende Haltbarkeit in Prozent oder -1 */
    int durability(String slot) {
        Object stack = stack(slot);
        Integer max = (Integer) call(stack, "maxDamage"), dmg = (Integer) call(stack, "damage");
        return max == null || dmg == null || max <= 0 ? -1 : Math.max(0, 100 * (max - dmg) / max);
    }

    boolean has(String key, boolean method) { return player != null && member(player.getClass(), key, method) != null; }
}
