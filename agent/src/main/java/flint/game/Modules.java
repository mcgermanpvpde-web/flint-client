package flint.game;

import flint.Hooks;
import flint.Sicht;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Alle Module samt Einstellungen. */
final class Modules {
    static final int[] COLORS = {0xFFFFFF, 0xFFAA00, 0x55FFFF, 0x55FF55, 0xFF55FF, 0xFF5555, 0xFFFF55};
    private static final String[] DIRS = Sprache.englisch() ? new String[] {"S", "SW", "W", "NW", "N", "NE", "E", "SE"} : new String[] {"S", "SW", "W", "NW", "N", "NO", "O", "SO"};
    private static final int BOX = 0x78000000;
    private static final String[][] EFFECTS = { // Teil des Effektnamens (neu/alt) -> Anzeige
        {"slowness", "Langsamkeit"}, {"moveSlowdown", "Langsamkeit"}, {"speed", "Tempo"}, {"moveSpeed", "Tempo"}, {"haste", "Eile"}, {"digSpeed", "Eile"}, {"mining_fatigue", "Abbaulähmung"}, {"digSlowDown", "Abbaulähmung"},
        {"strength", "Stärke"}, {"damageBoost", "Stärke"}, {"jump", "Sprungkraft"}, {"regeneration", "Regeneration"}, {"fire_resistance", "Feuerschutz"}, {"fireResistance", "Feuerschutz"}, {"resistance", "Resistenz"},
        {"water_breathing", "Unterwasseratmung"}, {"waterBreathing", "Unterwasseratmung"}, {"invisibility", "Unsichtbarkeit"}, {"night_vision", "Nachtsicht"}, {"nightVision", "Nachtsicht"}, {"weakness", "Schwäche"},
        {"poison", "Vergiftung"}, {"wither", "Verwitterung"}, {"absorption", "Absorption"}, {"slow_falling", "Sanfter Fall"}, {"saturation", "Sättigung"}, {"blindness", "Blindheit"}, {"hunger", "Hunger"}};
    private static final int W = 87, A = 65, S = 83, D = 68, SPACE = 32;

    final List<Module> all = new ArrayList<>();
    final Module zoom, bright, sprint, sneak, cross, rain, danger, death, watch, frametime, distance, fog, coords, emotes, kosmetik, points, ping, apple;
    /** hudSize 0 = automatisch nach Fensterhöhe */
    int accent = 0, zoomKey = 67, watchKey = 74, emoteKey = 66, hudSize = 0;
    /** Fullbright: Helligkeit wie im Spiel gerechnet, dort ist 1 das Höchste. Lebenswarnung: ab so vielen Herzen */
    int gamma = 15, hearts = 3;
    float zoomFactor = 4;
    boolean background = true, biome = true;
    final Bild bild;
    /** Wegpunkte: Taste für einen neuen, Lichtstrahl, so viele Tode bleiben (0 = keine), Nether und Oberwelt umrechnen, Tode auch auf Servern, Lobby und Spielwelten eines Servers trennen */
    private static final int POINT_KEY = 78; // N
    private static final int PING_KEY = 72; // H
    int pingKey = PING_KEY, pointKey = POINT_KEY, pointDeaths = 3;
    boolean pointBeam = true, pointNether, pointServer = true, pointSplit = true;
    private final Overlay o;
    private final Game g;
    private final Path file;
    private final long start = System.currentTimeMillis();
    private final ArrayDeque<Long> left = new ArrayDeque<>(), right = new ArrayDeque<>();
    private final ArrayDeque<long[]> ticks = new ArrayDeque<>();
    private final float[] frameMs = new float[1024];
    private int frames, fps, frameAt;
    private long fpsAt = System.nanoTime(), speedAt, lowAt, blindAt, taktAt, last = System.nanoTime(), watchStart, watchTime;
    private double speed, zoomNow = 1, zoomAt, zoomSpeed, baseFov, baseSens, wheel = 1, walked;
    private double[] speedPos, lastPos;
    private double savedGamma = Double.NaN;
    private boolean brightSet, paused, blind;
    private String low = "";
    private final Toggle sprinting, sneaking;
    private Gl owner;
    private Gl.Tex vignette;

    /** Taste, die nach einmaligem Tippen gehalten bleibt. */
    private static final class Toggle {
        final Module m; final String key; boolean on; int releases;
        Toggle(Module m, String key) { this.m = m; this.key = key; }
    }

    Modules(Overlay o, Game g, String dir) {
        this.o = o; this.g = g; file = Paths.get(dir == null || dir.isEmpty() ? "." : dir, "flint.properties");
        BooleanSupplier ok = () -> true, pos = () -> g.position() != null;
        int WELT = 1, SICHT = 2, KAMPF = 3, LAUF = 4, ZEIT = 5, LEISTUNG = 6, SERVER = 7; // Reiter im Menü, die letzten drei stehen zusammen unter Infos
        int LO = Module.LO, RO = Module.RO, LU = Module.LU, RU = Module.RU;
        coords = hud(WELT, "coords", "Koordinaten", "Position, Biom und Himmelsrichtung", true, LO, "X: 1909|\nY: 72|S\nZ: 963|+\nBiom: Plains", this::coords, pos);
        hud(LEISTUNG, "fps", "FPS", "Bilder pro Sekunde", true, LO, "FPS: 240", () -> "FPS: " + fps, ok);
        frametime = hud(LEISTUNG, "frametime", "Frametime", "Dauer eines Bilds und die langsamsten 1 %", false, LO, "Frametime: 4.2 ms\n1% Low: 180 FPS", () -> low, ok);
        hud(SERVER, "ping", "Ping", "Verzögerung zum Server", false, LO, "Ping: 23 ms", () -> line("Ping: ", g.ping(), " ms"), () -> g.ping() != null);
        hud(SERVER, "tps", "TPS", "Wie schnell der Server rechnet, 20 ist perfekt", false, LO, "TPS: 20.0", this::tps, () -> g.time("gameTime") != null);
        hud(KAMPF, "effects", "Effekte", "Aktive Tränke mit Restzeit", true, LO, "Tempo 2: 1:24\nStärke: 0:42", this::effects, () -> g.has("effects", true));
        hud(ZEIT, "clock", "Uhrzeit", "Echte Uhrzeit", false, RO, "Uhr: 20:15", () -> "Uhr: " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), ok);
        hud(ZEIT, "session", "Spielzeit", "Zeit seit dem Start", false, RO, "Spielzeit: 1:24", () -> { long m = (System.currentTimeMillis() - start) / 60000; return "Spielzeit: " + m / 60 + ":" + two(m % 60); }, ok);
        watch = hud(ZEIT, "watch", "Stoppuhr", "Startet, stoppt und löscht mit einer Taste", false, RO, "Stoppuhr: 0:00.0", this::watch, ok);
        hud(ZEIT, "day", "Tageszeit", "Tag und Uhrzeit in der Welt", false, RO, "Tag 12, 14:30", this::day, () -> g.time("dayTime") != null);
        hud(LEISTUNG, "ram", "Speicher", "Belegter Arbeitsspeicher", false, RO, "RAM: 1.4 / 4.0 GB", Modules::ram, ok);
        hud(SERVER, "server", "Server", "Adresse des Servers", false, RO, "Server: play.beispiel.de", () -> "Server: " + (g.server() == null ? "Einzelspieler" : g.server()), g::found);
        hud(SERVER, "players", "Spieler online", "Spieler in der Tabliste", false, RO, "Spieler: 12", () -> line("Spieler: ", g.players(), ""), () -> g.players() != null);
        hud(KAMPF, "cps", "CPS", "Klicks pro Sekunde, links und rechts", false, RO, "CPS: 8 - 2", () -> "CPS: " + clicks(left) + " - " + clicks(right), ok);
        Module keys = hud(KAMPF, "keys", "Tasten", "WASD, Leertaste und Maustasten", false, RO, "0000000", this::keyState, ok);
        keys.paint = this::paintKeys;
        hud(LAUF, "speed", "Tempo", "Blöcke pro Sekunde", false, LU, "Tempo: 5.6 b/s", () -> speedPos == null ? null : String.format(Locale.ROOT, "Tempo: %.1f b/s", speed), pos);
        distance = hud(LAUF, "distance", "Strecke", "Zurückgelegter Weg seit dem Start", false, LU, "Strecke: 1240 m", () -> "Strecke: " + (long) walked + " m", pos);
        hud(WELT, "nether", "Nether-Koords", "Umgerechnet für Portale, in beide Richtungen", false, LU, "Nether: 238 / 120\nOberwelt: 15272 / 7704", this::nether, pos);
        hud(WELT, "chunk", "Chunk", "Chunk und Stelle darin", false, LU, "Chunk: 119 60 (5 3)", this::chunk, pos);
        hud(WELT, "light", "Blocklicht", "Bei 0 können Monster entstehen, vor 1.18 bis 7", false, LU, "Blocklicht: 7", () -> line("Blocklicht: ", g.light(), ""), () -> g.light() != null);
        hud(LAUF, "status", "Sprint-Status", "Zeigt Sprinten und Schleichen", true, RU, "[Sprinten (umgeschaltet)]", this::status, () -> g.pressed("sneak") != null);
        hud(KAMPF, "health", "Lebenswerte", "Leben und die sonst unsichtbare Sättigung als Zahl", false, RU, "Leben: 20.0\nSättigung: 5.0", this::health, () -> g.health() != null);
        hud(KAMPF, "armor", "Haltbarkeit", "Zustand von Rüstung und Item", true, RU, "Helm: 92%\nBrust: 88%\nHose: 90%\nSchuhe: 71%\nHand: 64%", this::armor, () -> g.has("slot", true));
        hud(KAMPF, "count", "Item-Zähler", "Item in der Hand, im ganzen Inventar gezählt", false, RU, "Anzahl: 320", () -> { Integer n = g.held(); return n == null || n < 2 ? null : "Anzahl: " + n; }, () -> g.held() != null);
        death = hud(WELT, "death", "Todespunkt", "Zeigt, wo du gestorben bist, bis du wieder dort warst", true, RU, "Tod: 120 64 -30 (85 m)", () -> o.punkte.todText(), () -> g.health() != null);
        Module compass = hud(WELT, "compass", "Kompass", "Leiste oben in der Mitte", false, Module.OBEN, "0", () -> { double[] p = g.position(); return p == null ? null : "" + Math.floorMod((int) Math.round(p[3]), 360); }, pos);
        compass.paint = this::paintCompass;
        zoom = mod(SICHT, "zoom", "Zoom", "Taste halten, das Mausrad ändert die Stärke", true, () -> !Double.isNaN(g.option("fov")));
        bright = mod(SICHT, "fullbright", "Fullbright", "Volle Helligkeit auch nachts und in Höhlen", false, () -> !Double.isNaN(g.option("gamma")));
        sprint = mod(LAUF, "sprint", "Toggle-Sprint", "Sprint-Taste einmal tippen statt halten", true, () -> g.pressed("sprint") != null);
        sneak = mod(LAUF, "sneak", "Toggle-Sneak", "Schleich-Taste einmal tippen statt halten", false, () -> g.pressed("sneak") != null);
        cross = mod(SICHT, "crosshair", "Fadenkreuz", "Deutliches Fadenkreuz in deiner Farbe", false, ok);
        rain = mod(SICHT, "rain", "Kein Regen", "Blendet Regen und Schnee nur für dich aus", false, g::hasRain);
        fog = mod(SICHT, "nofog", "NoFog", "Kein Nebel, auch nicht in Wasser und Lava", false, () -> Hooks.fog && g.has("effects", true));
        danger = mod(KAMPF, "danger", "Lebenswarnung", "Roter Rand, wenn du wenig Leben hast", true, () -> g.health() != null);
        kosmetik = mod(SICHT, "kosmetik", "Garderobe", "Umhang, Flügel, Hut, Rücken und Haustier, auch von anderen", true, () -> o.kosmetik.available());
        apple = mod(KAMPF, "appleskin", "AppleSkin", "Zeigt die Sättigung und wie satt dich ein Essen macht", true, () -> Hooks.appleSkin);
        emotes = mod(LAUF, "emotes", "Emotes", "Winken, tanzen, Salto: Taste drücken und im Rad auswählen", true, () -> o.emotes.available());
        bild = new Bild(this, g);
        points = mod(WELT, "points", "Wegpunkte", "Markiert Orte und deine letzten Tode in der Welt", true, () -> o.punkte.available());
        ping = mod(WELT, "pingmark", "Ping-Markierung", "Taste drücken, und Freunde sehen kurz, wohin du schaust", true, () -> o.punkte.available());
        sprinting = new Toggle(sprint, "sprint"); sneaking = new Toggle(sneak, "sneak");
        load();
    }

    private Module hud(int tab, String id, String name, String desc, boolean on, int home, String sample, Supplier<String> text, BooleanSupplier ok) {
        Module m = new Module(tab, id, name, desc, on, home, sample, text, ok); m.paint = this::paintText; all.add(m); return m;
    }

    Module mod(int tab, String id, String name, String desc, boolean on, BooleanSupplier ok) { return hud(tab, id, name, desc, on, 0, null, null, ok); }

    int color(Module m) { return COLORS[m.rgb < 0 ? accent : m.rgb]; }

    private boolean box(Module m) { return m.box < 0 ? background : m.box == 1; }

    /** Bildschirmpixel je Schriftpixel, immer ganzzahlig, damit die Schrift scharf bleibt. */
    int pixel() { return hudSize > 0 ? hudSize : Math.max(1, Math.round(Math.min(o.h() / 540f, o.w() / 960f))); }

    // ---- Verhalten ----

    void click(int button) { if (button == 0) left.add(System.currentTimeMillis()); else if (button == 1) right.add(System.currentTimeMillis()); }

    private static int clicks(ArrayDeque<Long> q) { long t = System.currentTimeMillis() - 1000; while (!q.isEmpty() && q.peek() < t) q.poll(); return q.size(); }

    boolean zooming() { return zoom.on && o.down(zoomKey) && g.world && g.screen == null && !o.open(); }

    void zoomWheel(double d) { wheel = Math.max(.5, Math.min(6, wheel * (d > 0 ? 1.2 : 1 / 1.2))); }

    /** Einmal pro Frame. */
    void tick() {
        long now = System.nanoTime();
        frames++;
        frameMs[frameAt++ & 1023] = (now - last) / 1e6f;
        if (now - fpsAt >= 500_000_000L) { fps = (int) Math.round(frames * 1e9 / (now - fpsAt)); frames = 0; fpsAt = now; }
        double dt = Math.min(.1, (now - last) / 1e9);
        last = now;
        if (g.options == null) return;

        boolean z = zooming();
        if (z || zoomNow > 1) {
            if (zoomNow == 1) { baseFov = g.option("fov"); baseSens = g.option("sensitivity"); wheel = 1; }
            // Gedämpfte Feder auf der Vergrößerung als Logarithmus: fährt weich an und aus, und jede Stufe wirkt gleich schnell
            double target = z ? Math.log(Math.max(1.5, zoomFactor * wheel)) : 0, off = zoomAt - target, push = (zoomSpeed + 24 * off) * dt, fade = Math.exp(-24 * dt);
            zoomSpeed = (zoomSpeed - 24 * push) * fade; zoomAt = target + (off + push) * fade;
            if (!z && zoomAt < .002 || g.screen != null) zoomAt = zoomSpeed = 0;
            zoomNow = zoomAt <= 0 ? z ? 1.0001 : 1 : Math.exp(zoomAt);
            Sicht.fovScale = (float) (1 / zoomNow);
            if (!Sicht.fov) g.option("fov", baseFov <= 1 ? ((70 + 40 * baseFov) / zoomNow - 70) / 40 : baseFov / zoomNow); // bis 1.6: 0 bis 1 statt Grad
            if (!Double.isNaN(baseSens)) g.option("sensitivity", zoomNow == 1 ? baseSens : ((baseSens * .6 + .2) / Math.cbrt(zoomNow) - .2) / .6);
        }

        if (bright.on && !brightSet) {
            double cur = g.option("gamma");
            if (cur <= 1) savedGamma = cur;
            brightSet = true; save();
        }
        boolean takt = now - taktAt >= 50_000_000L; if (takt) taktAt = now; // das Spiel rechnet 20-mal in der Sekunde, öfter ändert sich nichts
        if (takt && bright.on && g.option("gamma") != gamma) g.option("gamma", gamma);
        if (!bright.on && brightSet) { g.option("gamma", Double.isNaN(savedGamma) ? .5 : savedGamma); brightSet = false; }

        g.rain(rain.on);
        if (fog.on && now - blindAt > 200_000_000L) { blindAt = now; blind = g.effect("blindness") || g.effect("darkness"); } // diese Tränke sollen die Sicht nehmen
        Hooks.noAppleSkin = !apple.on;
        Hooks.noFog = fog.on && g.world && !blind && fog.available.getAsBoolean();
        bild.tick();
        if (takt) moved(now);
        boolean play = g.world && g.screen == null && !o.open();
        if (play) { toggle(sprinting); toggle(sneaking); paused = false; } else paused = true; // Fenster öffnen lässt alle Tasten los
    }

    /** Erstes Tippen hält die Taste fest, das nächste löst sie. Das Spiel meldet nur Loslassen: beim zweiten Mal ist Schluss. */
    private void toggle(Toggle t) {
        if (!t.m.on && !t.on) return;
        boolean p = Boolean.TRUE.equals(g.pressed(t.key));
        if (!t.m.on) { if (t.on) g.press(t.key, t.on = false); }
        else if (!t.on) { if (p) { t.on = true; t.releases = 0; } }
        else if (!p) { if (paused || ++t.releases < 2) g.press(t.key, true); else t.on = false; }
    }

    /** Tempo und Strecke */
    private void moved(long now) {
        double[] p = g.world ? g.position() : null;
        if (p != null && lastPos != null) { double d = Math.hypot(p[0] - lastPos[0], p[2] - lastPos[2]); if (d < 8) walked += d; } // größere Sprünge sind Teleports
        lastPos = p;
        if (now - speedAt < 250_000_000L) return;
        if (p != null && speedPos != null) speed = Math.hypot(p[0] - speedPos[0], p[2] - speedPos[2]) * 1e9 / (now - speedAt);
        speedPos = p; speedAt = now;
    }

    void key(int k) {
        boolean changed = false;
        for (Module m : all) if (m.key == k && k > 0 && m.available.getAsBoolean()) { m.on = !m.on; changed = true; }
        if (changed) save();
        if (k == pointKey && k > 0 && points.on && points.available.getAsBoolean()) o.punkte.setze();
        if (k == pingKey && k > 0 && ping.on && ping.available.getAsBoolean()) o.leute.ping();
        if (k != watchKey || !watch.on) return;
        long now = System.currentTimeMillis();
        if (watchStart > 0) { watchTime = now - watchStart; watchStart = 0; } // läuft -> Stopp
        else if (watchTime > 0) watchTime = 0; // steht -> zurücksetzen
        else watchStart = now;
    }

    // ---- HUD-Inhalte, fünfmal pro Sekunde und nur für eingeschaltete Module ----

    private static String line(String label, Object value, String unit) { return value == null ? null : label + value + unit; }

    private static String two(long n) { return n < 10 ? "0" + n : "" + n; }

    /** Rechts steht die Blickrichtung und an welcher Achse es vorwärts geht. */
    private String coords() {
        double[] p = g.position();
        if (p == null) return null;
        int d = Math.floorMod((int) Math.round(p[3] / 45), 8);
        String biome = this.biome ? g.biome() : null, x = d == 0 || d == 4 ? "" : d < 4 ? "-" : "+", z = d == 2 || d == 6 ? "" : d > 2 && d < 6 ? "-" : "+";
        return "X: " + (int) Math.floor(p[0]) + "|" + x + "\nY: " + (int) Math.floor(p[1]) + "|" + DIRS[d] + "\nZ: " + (int) Math.floor(p[2]) + "|" + z + (biome == null ? "" : "\nBiom: " + biome);
    }

    private String nether() {
        double[] p = g.position();
        return p == null ? null : "Nether: " + (int) Math.floor(p[0] / 8) + " / " + (int) Math.floor(p[2] / 8) + "\nOberwelt: " + (int) Math.floor(p[0] * 8) + " / " + (int) Math.floor(p[2] * 8);
    }

    private String chunk() {
        double[] p = g.position();
        if (p == null) return null;
        int x = (int) Math.floor(p[0]), z = (int) Math.floor(p[2]);
        return "Chunk: " + (x >> 4) + " " + (z >> 4) + " (" + (x & 15) + " " + (z & 15) + ")";
    }

    private String status() {
        for (Toggle t : new Toggle[] {sneaking, sprinting}) if (Boolean.TRUE.equals(g.pressed(t.key))) return (t == sneaking ? "[Schleichen" : "[Sprinten") + (t.on ? " (umgeschaltet)]" : " (gehalten)]");
        return null;
    }

    private String health() {
        Float hp = g.health(), sat = g.saturation();
        return hp == null ? null : String.format(Locale.ROOT, "Leben: %.1f", hp) + (sat == null ? "" : String.format(Locale.ROOT, "\nSättigung: %.1f", sat));
    }

    private String day() {
        Long t = g.time("dayTime");
        return t == null ? null : Sprache.t("Tag") + " " + (t / 24000 + 1) + ", " + two((t / 1000 + 6) % 24) + ":" + two(t % 1000 * 60 / 1000);
    }

    /** Die Weltzeit läuft auf dem Client weiter und wird vom Server jede Sekunde gestellt, über 10 Sekunden ergibt das die echte Rate. */
    private String tps() {
        Long t = g.time("gameTime");
        if (t == null) return null;
        long now = System.nanoTime();
        if (!ticks.isEmpty() && (t < ticks.getLast()[0] || t - ticks.getLast()[0] > 200)) ticks.clear(); // andere Welt
        ticks.add(new long[] {t, now});
        while (now - ticks.peek()[1] > 10_000_000_000L) ticks.poll();
        double s = (now - ticks.peek()[1]) / 1e9;
        return s < 2 ? "TPS: ..." : String.format(Locale.ROOT, "TPS: %.1f", Math.min(20, (t - ticks.peek()[0]) / s));
    }

    private String watch() {
        long t = watchStart > 0 ? System.currentTimeMillis() - watchStart : watchTime;
        return "Stoppuhr: " + t / 60000 + ":" + two(t / 1000 % 60) + "." + t / 100 % 10;
    }

    private static String ram() {
        Runtime r = Runtime.getRuntime();
        return String.format(Locale.ROOT, "RAM: %.1f / %.1f GB", (r.totalMemory() - r.freeMemory()) / 1073741824d, r.maxMemory() / 1073741824d);
    }

    /** Mittlere Bilddauer und die langsamsten 1 % der letzten 1024 Bilder */
    private void frametimes() {
        int n = Math.min(frameAt, 1024);
        float[] f = Arrays.copyOf(frameMs, n);
        Arrays.sort(f);
        double sum = 0, slow = 0; int k = Math.max(1, n / 100);
        for (float v : f) sum += v;
        for (int i = n - k; i < n; i++) slow += f[i];
        low = String.format(Locale.ROOT, "Frametime: %.1f ms\n1%% Low: %.0f FPS", sum / n, 1000 * k / slow);
    }

    private String armor() {
        StringBuilder b = new StringBuilder();
        String[] slots = {"HEAD", "CHEST", "LEGS", "FEET", "MAINHAND"}, names = {"Helm", "Brust", "Hose", "Schuhe", "Hand"};
        for (int i = 0; i < 5; i++) { int d = g.durability(slots[i]); if (d >= 0) b.append(b.length() > 0 ? "\n" : "").append(names[i]).append(": ").append(d).append('%'); }
        return b.length() == 0 ? null : b.toString();
    }

    private String effects() {
        StringBuilder b = new StringBuilder();
        Object list = g.call(g.player, "effects");
        if (list instanceof Collection) for (Object e : ((Collection<?>) list).toArray()) {
            Integer dur = (Integer) g.call(e, "duration"), amp = (Integer) g.call(e, "amplifier");
            Object raw = g.call(e, "effectName");
            if (dur == null || amp == null || raw == null) continue;
            String n = raw.toString().substring(raw.toString().lastIndexOf('.') + 1);
            for (String[] t : EFFECTS) if (n.startsWith(t[0])) { n = t[1]; break; }
            int s = dur / 20;
            b.append(b.length() > 0 ? "\n" : "").append(n).append(amp > 0 ? " " + (amp + 1) : "").append(": ").append(dur < 0 || s > 5999 ? "**:**" : s / 60 + ":" + two(s % 60));
        }
        return b.length() == 0 ? null : b.toString();
    }

    /** Aktualisiert Texturen nur bei geändertem Inhalt. Nur zwischen gl.begin() und gl.end(). */
    void draw(Gl gl, boolean edit, int chat) {
        if (owner != gl) { owner = gl; vignette = null; for (Module m : all) { m.tex = null; m.shown = null; } } // Texturen gehören zum GL-Kontext
        long now = System.currentTimeMillis();
        if (frametime.on && now - lowAt >= 500) { lowAt = now; frametimes(); }
        if (danger.on && !edit) danger(gl, now);
        int[] used = new int[5];
        for (int i = 0; i < all.size(); i++) {
            Module m = all.get(i);
            if (!m.on || !m.hud()) continue;
            long runde = now / 200 + (now % 200 + i * 200 / all.size()) / 200; // jedes Modul fünfmal in der Sekunde, aber nicht alle im selben Bild
            if (runde != m.runde || m.shown == null) {
                m.runde = runde;
                String t = m.text.get();
                if (t == null && edit) t = m.sample;
                String key = t == null ? "" : t + "/" + color(m) + box(m);
                if (!key.equals(m.shown)) {
                    m.shown = key;
                    if (t != null) { if (m.tex == null) m.tex = gl.new Tex(); m.tex.set(m.paint.apply(m, t)); }
                }
            }
            m.seen = !m.shown.isEmpty() && m.tex != null;
            int s = Math.max(1, pixel() + m.size);
            m.pw = m.tex == null ? 0 : m.tex.w * s; m.ph = m.seen ? m.tex.h * s : 0; // unsichtbar ohne Höhe: was daran hängt, rückt nach
            m.placed = !m.docked();
            if (!m.placed) continue;
            if (m.x >= 0) { m.px = Math.round(m.x * (o.w() - m.pw)); m.py = Math.round(m.y * (o.h() - m.ph)); }
            else {
                m.px = m.home == Module.OBEN ? (o.w() - m.pw) / 2 : m.home % 2 == 0 ? 0 : o.w() - m.pw;
                m.py = m.home == Module.LU || m.home == Module.RU ? o.h() - m.ph - used[m.home] : used[m.home];
                if (m.seen) used[m.home] += m.ph + s;
            }
        }
        for (Module m : all) {
            if (!m.on || !m.hud()) continue;
            place(m);
            if (m.seen) gl.draw(m.tex, m.px, m.py - (m.py + m.ph / 2 > o.h() / 2 ? chat : 0), m.pw, m.ph, 1);
        }
    }

    /** Eingerastete Elemente an ihren Nachbarn setzen, der kommt zuerst. */
    private void place(Module m) {
        if (m.placed) return;
        m.placed = true;
        Module t = m.to;
        place(t);
        int w = o.w() - m.pw, h = o.h() - m.ph;
        m.px = Math.max(0, Math.min(w, Math.round(t.px + m.ax * t.pw - m.bx * m.pw + m.ox * pixel())));
        m.py = Math.max(0, Math.min(h, Math.round(t.py + m.ay * t.ph - m.by * m.ph + m.oy * pixel())));
        if (w > 0 && h > 0) { m.x = (float) m.px / w; m.y = (float) m.py / h; } // bleibt hier, falls der Nachbar ausgeschaltet wird
    }

    /** Setzt ein gezogenes Element: neben oder unter einen nahen Nachbarn, sonst an Rand oder Mitte, sonst frei. */
    void drag(Module m, double x, double y) {
        int u = pixel(), w = o.w() - m.pw, h = o.h() - m.ph;
        double near = 8 * u, best = near + 1;
        x = Math.max(0, Math.min(w, x)); y = Math.max(0, Math.min(h, y));
        m.to = null;
        for (Module t : all) {
            if (t == m || !t.visible() || t.hangsOn(m)) continue;
            for (int side = 0; side < 4; side++) { // rechts, links, darunter, darüber
                boolean across = side < 2; float a = 1 - side % 2, b = side % 2; int gap = side % 2 == 0 ? u : -u;
                double nx = across ? t.px + a * t.pw - b * m.pw + gap : line(x, m.pw, t.px, t.pw, near), ny = across ? line(y, m.ph, t.py, t.ph, near) : t.py + a * t.ph - b * m.ph + gap;
                double d = across ? Math.abs(nx - x) : Math.abs(ny - y), beside = across ? apart(y, m.ph, t.py, t.ph) : apart(x, m.pw, t.px, t.pw);
                if (d >= best || beside > near || nx < 0 || ny < 0 || nx > w || ny > h || covered(m, nx, ny)) continue;
                best = d; m.to = t;
                boolean endX = !across && nx == t.px + t.pw - m.pw, endY = across && ny == t.py + t.ph - m.ph; // an der hinteren Kante bündig, bleibt es auch bei anderer Breite
                m.ax = across ? a : endX ? 1 : 0; m.bx = across ? b : endX ? 1 : 0; m.ay = across ? endY ? 1 : 0 : a; m.by = across ? endY ? 1 : 0 : b;
                m.ox = (float) (nx - t.px - m.ax * t.pw + m.bx * m.pw) / u; m.oy = (float) (ny - t.py - m.ay * t.ph + m.by * m.ph) / u;
            }
        }
        if (m.to == null) { x = line(x, m.pw, 0, o.w(), near); y = line(y, m.ph, 0, o.h(), near); if (Math.abs(x - w / 2d) <= near) x = w / 2d; if (Math.abs(y - h / 2d) <= near) y = h / 2d; }
        m.x = w > 0 ? (float) (x / w) : 0; m.y = h > 0 ? (float) (y / h) : 0;
    }

    /** Bündig mit der vorderen oder hinteren Kante, wenn eine davon nah ist. */
    private static double line(double p, int size, int at, int atSize, double near) {
        double end = at + atSize - size, a = Math.abs(p - at), b = Math.abs(p - end);
        return Math.min(a, b) > near ? p : a <= b ? at : end;
    }

    /** Lücke zwischen zwei Strecken, 0 bei Überschneidung */
    private static double apart(double p, int size, int at, int atSize) { return Math.max(0, Math.max(at - p - size, p - at - atSize)); }

    private boolean covered(Module m, double x, double y) {
        for (Module t : all) if (t != m && t.visible() && !t.hangsOn(m) && x < t.px + t.pw && x + m.pw > t.px && y < t.py + t.ph && y + m.ph > t.py) return true;
        return false;
    }

    private void danger(Gl gl, long now) {
        Float hp = g.health();
        if (hp == null || hp <= 0 || hp > 2 * hearts) return;
        if (vignette == null) {
            vignette = gl.new Tex(); vignette.smooth = true;
            Canvas c = new Canvas(64, 36);
            for (int y = 0; y < 36; y++) for (int x = 0; x < 64; x++) { double d = Math.max(Math.abs(x - 31.5) / 32, Math.abs(y - 17.5) / 18); if (d > .7) c.rect(x, y, 1, 1, (int) (130 * Math.pow((d - .7) / .3, 2)) << 24 | 0xE00000); }
            vignette.set(c);
        }
        gl.draw(vignette, 0, 0, o.w(), o.h(), (float) (.75 + .25 * Math.sin(now / 200d)));
    }

    private Canvas paintText(Module m, String t) {
        String[] lines = t.split("\n");
        int a = 0, b = 0;
        for (String l : lines) { int i = l.indexOf('|'); a = Math.max(a, Canvas.width(i < 0 ? l : l.substring(0, i))); if (i >= 0) b = 11; }
        Canvas c = new Canvas(a + 8 + (b > 0 ? b + 12 : 0), lines.length * 10 + 5);
        if (box(m)) c.rect(0, 0, c.w, c.h, BOX);
        for (int i = 0; i < lines.length; i++) {
            int bar = lines[i].indexOf('|');
            c.text(bar < 0 ? lines[i] : lines[i].substring(0, bar), 4, 3 + i * 10, color(m));
            if (bar >= 0) c.center(lines[i].substring(bar + 1), c.w - 9, 3 + i * 10, color(m));
        }
        return c;
    }

    /** Text ist der Drehwinkel in Grad, 0 = Süden. */
    private Canvas paintCompass(Module m, String t) {
        int yaw = Integer.parseInt(t.isEmpty() ? "0" : t);
        Canvas c = new Canvas(181, 17);
        if (box(m)) c.rect(0, 0, 181, 17, BOX);
        for (int d = 0; d < 360; d += 15) {
            int x = 90 + Math.floorMod(d - yaw + 180, 360) - 180;
            if (x < 6 || x > 174) continue;
            if (d % 45 == 0) c.center(DIRS[d / 45], x + 1, 4, d % 90 == 0 ? color(m) : 0xAAAAAA); else c.rect(x, 6, 1, 4, 0xA0FFFFFF);
        }
        c.rect(90, 14, 1, 3, 0xFF000000 | color(m));
        return c;
    }

    private String keyState() {
        StringBuilder b = new StringBuilder();
        for (int k : new int[] {W, A, S, D, SPACE}) b.append(o.tapped(k) ? 1 : 0);
        return b.append(o.clicked(0) ? 1 : 0).append(o.clicked(1) ? 1 : 0).toString();
    }

    private Canvas paintKeys(Module m, String st) {
        Canvas c = new Canvas(62, 72);
        int[][] r = {{21, 0, 20, 20}, {0, 21, 20, 20}, {21, 21, 20, 20}, {42, 21, 20, 20}, {0, 60, 62, 12}, {0, 42, 30, 17}, {32, 42, 30, 17}};
        String[] n = {"W", "A", "S", "D", "", "LMB", "RMB"};
        for (int i = 0; i < 7; i++) {
            boolean on = st.charAt(i) == '1';
            c.rect(r[i][0], r[i][1], r[i][2], r[i][3], on ? 0xB0FFFFFF : box(m) ? BOX : 0);
            int rgb = on ? 0x202020 : color(m);
            if (i == 4) c.rect(21, 65, 20, 1, 0xFF000000 | rgb); else c.center(n[i], r[i][0] + r[i][2] / 2, r[i][1] + (r[i][3] - 7) / 2, rgb);
        }
        return c;
    }

    // ---- Einstellungen, von allen Instanzen geteilt ----

    private void load() {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) { p.load(in); } catch (IOException | IllegalArgumentException e) { return; } // erster Start oder defekt: Standardwerte
        try {
            accent = Math.floorMod(Integer.parseInt(p.getProperty("accent", "0")), COLORS.length);
            zoomKey = Integer.parseInt(p.getProperty("zoomKey", "67")); watchKey = Integer.parseInt(p.getProperty("watchKey", "74")); emoteKey = Integer.parseInt(p.getProperty("emoteKey", "66"));
            hudSize = (int) clamp(p.getProperty("hudSize", "0"), 0, 8); zoomFactor = clamp(p.getProperty("zoomFactor", "4"), 2, 10);
            background = !"false".equals(p.getProperty("background")); biome = !"false".equals(p.getProperty("biome"));
            gamma = (int) clamp(p.getProperty("fullbrightGamma", "15"), 2, 15); hearts = (int) clamp(p.getProperty("dangerHearts", "3"), 1, 9);
            bild.load(p);
            pointKey = (int) clamp(p.getProperty("pointKey2", p.getProperty("pointKey", "0")), 0, 511); pointDeaths = (int) clamp(p.getProperty("pointDeaths", "3"), 0, 5); pointServer = !"false".equals(p.getProperty("pointServer")); pointSplit = !"false".equals(p.getProperty("pointSplit")); pointBeam = !"false".equals(p.getProperty("pointBeam")); pointNether = "true".equals(p.getProperty("pointNether"));
            pingKey = (int) clamp(p.getProperty("pingKey", "0"), 0, 511);
            savedGamma = Double.parseDouble(p.getProperty("gamma", "NaN"));
            if (p.getProperty("pingKey") != null && p.getProperty("pingmark") == null) p.setProperty("pingmark", "" + p.remove("ping")); // 2.5.0 speicherte die Markierung über die Ping-Anzeige, die ging dadurch von allein an
            for (Module m : all) {
                m.on = Boolean.parseBoolean(p.getProperty(m.id, "" + m.on));
                m.key = (int) clamp(p.getProperty(m.id + ".key", "0"), 0, 511); m.rgb = (int) clamp(p.getProperty(m.id + ".rgb", "" + m.rgb), -1, COLORS.length - 1); m.box = (int) clamp(p.getProperty(m.id + ".box", "-1"), -1, 1);
                m.x = clamp(p.getProperty(m.id + ".x", "-1"), -1, 1); m.y = clamp(p.getProperty(m.id + ".y", "0"), 0, 1); m.size = (int) clamp(p.getProperty(m.id + ".size", "0"), -8, 8);
            }
            if (pointKey == 0 && p.getProperty("pointKey2") == null) { // bis 2.1 gab es ab Werk keine Taste, die 0 hat also niemand gewählt
                boolean frei = zoomKey != POINT_KEY && watchKey != POINT_KEY && emoteKey != POINT_KEY;
                for (Module m : all) frei &= m.key != POINT_KEY;
                if (frei) pointKey = POINT_KEY;
            }
            if (p.getProperty("pingKey") == null) { // neu in 2.5, belegt niemandem eine Taste weg
                boolean frei = zoomKey != PING_KEY && watchKey != PING_KEY && emoteKey != PING_KEY && pointKey != PING_KEY;
                for (Module m : all) frei &= m.key != PING_KEY;
                if (frei) pingKey = PING_KEY;
            }
            for (Module m : all) {
                String[] d = p.getProperty(m.id + ".dock", "").split(",");
                if (d.length == 7) for (Module t : all) if (t != m && t.hud() && t.id.equals(d[0]) && !t.hangsOn(m)) { // im Kreis hängen geht nicht
                    m.ax = clamp(d[1], 0, 1); m.bx = clamp(d[2], 0, 1); m.ox = clamp(d[3], -4000, 4000); m.ay = clamp(d[4], 0, 1); m.by = clamp(d[5], 0, 1); m.oy = clamp(d[6], -4000, 4000); m.to = t;
                }
            }
        } catch (NumberFormatException e) { System.err.println("[Flint] " + file + ": " + e.getMessage()); }
    }

    private static float clamp(String s, float lo, float hi) { float f = Float.parseFloat(s); return f >= lo ? Math.min(f, hi) : lo; }

    void save() {
        Properties p = new Properties();
        p.setProperty("accent", "" + accent); p.setProperty("zoomKey", "" + zoomKey); p.setProperty("watchKey", "" + watchKey); p.setProperty("emoteKey", "" + emoteKey); p.setProperty("hudSize", "" + hudSize); p.setProperty("zoomFactor", "" + zoomFactor); p.setProperty("background", "" + background);
        p.setProperty("gamma", "" + savedGamma); p.setProperty("biome", "" + biome); p.setProperty("fullbrightGamma", "" + gamma); p.setProperty("dangerHearts", "" + hearts);
        bild.save(p); p.setProperty("pingKey", "" + pingKey);
        p.setProperty("pointKey2", "" + pointKey); p.setProperty("pointServer", "" + pointServer); p.setProperty("pointSplit", "" + pointSplit); p.setProperty("pointDeaths", "" + pointDeaths); p.setProperty("pointBeam", "" + pointBeam); p.setProperty("pointNether", "" + pointNether);
        for (Module m : all) { p.setProperty(m.id, "" + m.on); p.setProperty(m.id + ".key", "" + m.key); p.setProperty(m.id + ".rgb", "" + m.rgb); p.setProperty(m.id + ".box", "" + m.box); if (m.hud()) { p.setProperty(m.id + ".x", "" + m.x); p.setProperty(m.id + ".y", "" + m.y); p.setProperty(m.id + ".size", "" + m.size); if (m.to != null) p.setProperty(m.id + ".dock", m.to.id + "," + m.ax + "," + m.bx + "," + m.ox + "," + m.ay + "," + m.by + "," + m.oy); } }
        try {
            Path tmp = file.resolveSibling("flint.properties." + System.nanoTime() + ".tmp"); // mehrere Instanzen können gleichzeitig laufen
            try (OutputStream out = Files.newOutputStream(tmp)) { p.store(out, "Flint Client"); }
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { System.err.println("[Flint] Einstellungen nicht gespeichert: " + e); }
    }
}
