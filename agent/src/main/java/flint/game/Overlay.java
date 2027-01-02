package flint.game;

import flint.Client;
import flint.Hooks;

/** Verbindet Haken, Module und Menü. */
public final class Overlay implements Client {
    private static final int RSHIFT = 344, ESC = 256;
    final Platform p;
    final Game game = new Game();
    final Modules mods;
    final Menu menu;
    final Emotes emotes;
    final Kosmetik kosmetik;
    final Leute leute;
    final Wegpunkte punkte;
    final Gastgeber gastgeber;
    final Skinleser skins;
    private final boolean[] down = new boolean[512], mouse = new boolean[8];
    Gl gl;
    private Thread glThread;
    long window;
    private final boolean[] tap = new boolean[512], click = new boolean[8];
    private boolean grabbed, regrab, typing;
    private int lastKey;
    private static final String PATH = System.getProperty("java.class.path", "").replace('\\', '/');
    private static final boolean FORGE = PATH.contains("/net/minecraftforge/") || PATH.contains("/net/neoforged/");
    /** Ohne Mod-Loader sind die Klassennamen vor 26.1 verschlüsselt, dann zählt nur, ob die Maus gefangen ist. */
    private static final boolean VANILLA = !FORGE && !PATH.contains("/net/fabricmc/");
    private Gl.Tex cross, brand;
    private int crossColor = -1;
    private Runnable dev;
    final java.util.Map<String, Object> callbacks = new java.util.HashMap<>(); // nur im Testmodus gefüllt
    /** Mittlere Overlay-Kosten pro Frame in Nanosekunden. */
    double cost;

    public Overlay(String platform, String config) throws Exception {
        p = (Platform) Class.forName("flint.game." + platform, true, Overlay.class.getClassLoader()).getDeclaredConstructor(Overlay.class).newInstance(this);
        emotes = new Emotes(this);
        kosmetik = new Kosmetik(this, config);
        leute = new Leute(this, config);
        punkte = new Wegpunkte(this, config);
        gastgeber = new Gastgeber(game);
        skins = new Skinleser(this, config);
        mods = new Modules(this, game, config);
        menu = new Menu(this);
        if (System.getProperty("flint.dev") != null) dev = (Runnable) Class.forName("flint.game.Dev", true, Overlay.class.getClassLoader()).getDeclaredConstructor(Overlay.class).newInstance(this);
        if (!platform.equals("Lwjgl2") && System.getProperty("java.awt.headless") == null) System.setProperty("java.awt.headless", "true");
        Thread t = new Thread(() -> Canvas.width("Flint"), "Flint-Schrift"); // Schrift laden dauert, nicht im ersten Frame
        t.setDaemon(true);
        t.start();
        String profil = System.getProperty("flint.profil");
        if (profil != null) countTime(java.nio.file.Paths.get(config, "instances", profil, "flint-spielzeit.txt"));
    }

    /** Schreibt alle halbe Minute die gespielten Sekunden dieses Profils mit, der Launcher zeigt sie an. */
    private static void countTime(java.nio.file.Path file) {
        Thread t = new Thread(() -> {
            try {
                long before = 0, start = System.nanoTime();
                try { before = Long.parseLong(new String(java.nio.file.Files.readAllBytes(file)).trim()); } catch (java.io.IOException | NumberFormatException e) { } // erster Start
                java.nio.file.Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                while (true) {
                    try {
                        java.nio.file.Files.write(tmp, Long.toString(before + (System.nanoTime() - start) / 1_000_000_000L).getBytes());
                        java.nio.file.Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } catch (java.io.IOException e) { System.err.println("[Flint] Spielzeit nicht gespeichert: " + e); } // der Launcher liest gerade, beim nächsten Mal klappt es
                    Thread.sleep(30_000);
                }
            } catch (InterruptedException e) { }
        }, "Flint-Spielzeit");
        t.setDaemon(true);
        t.start();
    }

    int w() { return p.w; }

    int h() { return p.h; }

    boolean open() { return menu.open || emotes.open; }

    boolean down(int key) { return key >= 0 && key < 512 && down[key]; }

    boolean mouse(int b) { return mouse[b]; }

    /** Die Maus steuert gerade den Blick. */
    boolean grabbed() { return grabbed; }

    /** Auch wer kürzer drückt, als die Anzeige wartet, sieht den Druck. Tippen im Chat und Klicks in Fenstern zählen nicht. */
    boolean tapped(int key) { boolean t = grabbed && down[key] || tap[key]; tap[key] = false; return t; }

    boolean clicked(int b) { boolean c = grabbed && mouse[b] || click[b]; click[b] = false; return c; }

    /** Minecrafts eigene Menügröße bei "Auto" */
    private int gui() { return Math.max(1, Math.min(p.w / 320, p.h / 240)); }

    @Override public void frame(long win) {
        if (gl != null && Thread.currentThread() != glThread) return; // z. B. Ladebildschirm von Forge
        long t0 = System.nanoTime();
        window = win;
        p.size(win);
        if (p.w <= 0 || p.h <= 0) return;
        game.update();
        mods.tick();
        punkte.tick();
        leute.tick();
        emotes.tick();
        kosmetik.tick();
        if (open()) skins.tick();
        boolean chat = game.found() ? game.chat : typing, screen = !menu.open && !chat && (game.found() ? game.screen != null : VANILLA && !grabbed);
        if (gl == null && FORGE && !(p instanceof Glfw || p instanceof Sdl) && Thread.currentThread().getId() != 1) screen = false; // der Ladebildschirm von Forge bis 1.12 zeichnet in einem eigenen Thread, der bekäme sonst das Overlay
        boolean hud = (game.found() ? game.world && (game.screen == null || chat) && !game.hidden : grabbed || chat) || menu.open && (game.world || menu.edit);
        if (hud || open() || screen || leute.rows()) {
            if (gl == null) { gl = new Gl(p); glThread = Thread.currentThread(); }
            gl.begin();
            try {
                kosmetik.skin(gl);
                mods.bild.paint(gl);
                leute.drawTab(gl);
                if (menu.open && !menu.edit) menu.shade(gl);
                if (hud && (!menu.open || menu.edit)) { if (!menu.open) punkte.draw(gl); mods.draw(gl, menu.edit, chat && !menu.open ? 14 * gui() : 0); if (mods.cross.on && !menu.open) crosshair(); }
                if (menu.open) menu.draw(gl);
                if (emotes.open) emotes.draw(gl);
                if (screen) brand();
            } finally { gl.end(); }
        }
        cost += (System.nanoTime() - t0 - cost) * .02;
        punkte.blick.fertig();
        if (dev != null) dev.run();
    }

    /** Schriftzug unten links in allen Fenstern des Spiels. Im Startmenü steht dort schon die Version, bei Forge in mehreren Zeilen. */
    private void brand() {
        if (brand == null) { brand = gl.new Tex(); Canvas c = new Canvas(Canvas.width("Flint Client") + 1, 9); c.text("Flint Client", 0, 0, 0xFFFFFF); brand.set(c); }
        int s = gui(), lines = game.found() && !game.title ? 0 : FORGE ? 5 : 1;
        gl.draw(brand, 2 * s, p.h - (10 + lines * 10) * s, brand.w * s, brand.h * s, 1);
    }

    private void crosshair() {
        if (cross == null) cross = gl.new Tex();
        if (crossColor != mods.color(mods.cross)) {
            crossColor = mods.color(mods.cross);
            Canvas c = new Canvas(13, 13);
            c.rect(5, 0, 3, 13, 0xA0000000); c.rect(0, 5, 5, 3, 0xA0000000); c.rect(8, 5, 5, 3, 0xA0000000);
            c.rect(6, 1, 1, 11, 0xFF000000 | crossColor); c.rect(1, 6, 11, 1, 0xFF000000 | crossColor);
            cross.set(c);
        }
        int s = mods.pixel();
        gl.draw(cross, (p.w - 13 * s) / 2, (p.h - 13 * s) / 2, 13 * s, 13 * s, 1);
    }

    void toggleMenu(boolean open) {
        if (open == menu.open) return; if (open) toggleWheel(false);
        menu.toggle(open);
        if (open) { regrab = grabbed; if (grabbed) grab(false); }
        else { mods.save(); if (regrab) grab(true); }
    }

    void toggleWheel(boolean open) {
        if (open == emotes.open || menu.open) return;
        emotes.open = open;
        if (open) { emotes.opened(); regrab = grabbed; if (grabbed) grab(false); }
        else if (regrab) grab(true);
    }

    private void grab(boolean on) {
        Hooks.own = true;
        try { p.grab(window, on); } finally { Hooks.own = false; }
    }

    // ---- Eingabe. true = Spiel bekommt das Event nicht. Loslassen geht immer durch, damit keine Taste hängen bleibt. ----

    /** ch = Zeichen der Taste nach der Tastaturbelegung, 0 = keins */
    boolean key(int k, int action, int ch) {
        if (k >= 0 && k < 512) { down[k] = action != 0; tap[k] |= action != 0 && grabbed; }
        if (action == 1) lastKey = k;
        if (action != 0 && menu.open) {
            if (!menu.key(k, ch) && action == 1 && (k == RSHIFT || k == ESC)) { if (menu.edit) menu.edit(false); else toggleMenu(false); }
            return true;
        }
        if (emotes.open) {
            if (k == mods.emoteKey && action == 0) emotes.released();
            else if (action == 1 && (k == mods.emoteKey || k == ESC)) toggleWheel(false);
            return action != 0;
        }
        if (action == 1 && k == mods.emoteKey && grabbed && mods.emotes.on && emotes.available() && game.world && game.screen == null) { toggleWheel(true); return true; }
        if (action == 1 && k == RSHIFT && grabbed) { toggleMenu(true); return true; } // nur im Spiel, nicht beim Tippen im Chat
        if (action == 1 && grabbed) mods.key(k);
        return false;
    }

    boolean button(int b, boolean on) {
        if (b >= 0 && b < 8) { mouse[b] = on; click[b] |= on && grabbed; }
        if (menu.open) { menu.button(b, on); return on; }
        if (emotes.open) { if (on) { if (b == 0) emotes.choose(); else toggleWheel(false); } return on; }
        if (on) emotes.stop();
        if (on && grabbed) mods.click(b);
        return false;
    }

    boolean scroll(double d) {
        if (menu.open) { menu.scroll(d); return true; }
        if (emotes.open) { emotes.scroll(d); return true; }
        if (mods.zooming()) { mods.zoomWheel(d); return true; }
        return false;
    }

    boolean move(double x, double y) {
        if (!open()) return false;
        p.mx = x; p.my = y;
        return true;
    }

    @Override public Object wrap(String setter, Object callback) {
        Object r = p.wrap(setter, callback);
        if (dev != null) callbacks.put(setter, r);
        return r;
    }

    @Override public boolean blocked() { return open(); }

    @Override public boolean cursor(long win, boolean grab) {
        if (grabbed != grab) typing = !grab && (lastKey == 'T' || lastKey == '/'); // shortcut: nur die Standardtasten für den Chat, wer sie ändert, braucht einen Mod-Loader
        grabbed = grab;
        if (grab) java.util.Arrays.fill(mouse, false); // das Loslassen nach dem Klick auf "Welt erstellen" geht beim Laden verloren
        if (!open()) return false;
        regrab = grab; // das Spiel schaltet um, während das Menü offen ist: merken und beim Schließen nachholen
        return true;
    }

    @Override public void pose(Object model, Object who, boolean begin) { emotes.pose(model, who, begin); }

    @Override public boolean cape(Object pose, Object out, int light, Object who) { return kosmetik.cape(pose, out, light, who); }

    @Override public void tab(int width) { leute.tab(width); }

    @Override public Object tabName(Object name, Object info) { return leute.tabName(name, info); }

    @Override public void tabRow(int x, int y, Object info) { leute.tabRow(x, y, info); }

    @Override public void view(Object[] args) { if (punkte.zeigt()) punkte.blick.sicht(args); }

    @Override public void projection(Object matrix) { if (punkte.zeigt()) punkte.blick.projektion(matrix); }

    @Override public void world(Object pose, Object out, Object viewer, float part) {
        if (pose == null && Hooks.view && punkte.zeigt()) try { double[] at = game.between(viewer, part); punkte.blick.alt(p, at == null ? game.cameraPosition() : at); } catch (RuntimeException e) { Hooks.noView(e); }
        if (!kosmetik.tiere()) return;
        if (pose != null && viewer != null) out = game.call(game.field(viewer, "renderBuffers"), "bufferSource");
        kosmetik.world(pose, out, pose == null ? game.between(viewer, part) : null);
    }

    @Override public boolean event(Object sdlEvent, int kind) { return p.event(sdlEvent, kind); }
}
