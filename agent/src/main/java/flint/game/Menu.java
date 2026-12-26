package flint.game;

import java.util.ArrayList;
import java.util.List;

/** Das Rechts-Shift-Menü und der HUD-Editor. Die Flächen zeichnet der Shader in jedem Bild, die Pixeltexte werden nur bei Änderungen neu gemalt. */
final class Menu {
    /** Maße in Schriftpixeln: Fenster und darin der Ausschnitt mit den Karten */
    private static final int W = 416, H = 234, X = 104, Y = 46, LW = 304, LH = 166;
    private static final int TEXT = 0xC9DAFF, DIM = 0x7E9BE0, INK = 0x1C3FA6;
    private static final int TAB = 0, CARD = 1, ROW = 2, BUTTON = 3, COLOR = 4, SEARCH = 5; // Arten von Flächen
    private static final int HUD = 8, SETTINGS = 9;
    private static final String[] TABS = {"Start", "Welt", "Sicht", "Kampf", "Bewegung", "Zeit", "Leistung", "Server", "HUD", "Optionen"};
    private static final String[] INFO = {"Alle Module. Tippe einfach los, um zu suchen", "Wo du bist und wie du zurückfindest", "Sehen, was sonst verborgen bleibt", "Alles Wichtige, wenn es ernst wird", "Laufen und Schleichen ohne Krampf im Finger", "Uhren für das Spiel und für dich", "Wie schnell dein Spiel läuft", "Verbindung und Mitspieler", "Wo und wie groß die Anzeigen sind", "Farbe und Tasten"};
    private static final String[] ICONS = {
        "....#.... ...###... ..#####.. .#######. ######### .#######. .##...##. .##...##. .##...##.", "..#####.. .##.#.##. ##..#..## ######### #...#...# ######### ##..#..## .##.#.##. ..#####..",
        "......... ..#####.. .#.....#. #..###..# #..###..# #..###..# .#.....#. ..#####..", ".......## ......### .....###. ....###.. .#.###... .####.... ..##..... .#.##.... #........",
        "......... ##..##... .##..##.. ..##..##. ...##..## ..##..##. .##..##.. ##..##...", "..#####.. .#.....#. #...#...# #...#...# #...###.# #.......# #.......# .#.....#. ..#####..",
        ".....##.. ....##... ...##.... ..##..... .#######. .....##.. ....##... ...##.... ..##.....", "......##. ......##. ...##.##. ...##.##. ...##.##. ##.##.##. ##.##.##. ##.##.##.",
        "####.#### ####.#### ####.#### ####.#### ......... ####.#### ####.#### ####.#### ####.####", "......... ..##..... ######### ..##..... ......... .....##.. ######### .....##.."};
    boolean open, edit;
    private final Overlay o;
    private final Modules m;
    private final List<Area> areas = new ArrayList<>();
    private int tab, hover = -1, listH;
    private String query = "";
    /** Wartet auf eine neue Taste: 1 = Zoom, 2 = Stoppuhr */
    private int bind;
    private boolean dirty;
    private long openedAt, last;
    private double scroll, scrollTo;
    private float pill;
    private Gl owner;
    private Gl.Tex tex, list, tip, black, white, hint;
    private String tipShown;
    private Module drag;
    private double dragX, dragY;

    private static final class Area {
        final int kind, x, y, w, h; final String name, tip; final Runnable run; boolean on; int rgb;
        /** 0 bis 1, laufen weich hinterher: Maus darüber, eingeschaltet */
        float hot, lit;
        Area(int kind, int x, int y, int w, int h, String name, String tip, Runnable run) { this.kind = kind; this.x = x; this.y = y; this.w = w; this.h = h; this.name = name; this.tip = tip; this.run = run; }
        /** Liegt im scrollbaren Ausschnitt, x und y zählen dann ab dessen Ecke. */
        boolean inList() { return kind != TAB && kind != SEARCH; }
    }

    Menu(Overlay o) { this.o = o; m = o.mods; }

    void toggle(boolean on) { open = on; query = ""; scroll = scrollTo = 0; edit(false); }

    void edit(boolean on) { edit = on; drag = null; bind = 0; dirty = true; openedAt = System.nanoTime(); }

    private void textures(Gl gl) {
        if (owner == gl) return;
        owner = gl; tex = gl.new Tex(); list = gl.new Tex(); tip = gl.new Tex(); tipShown = null; black = gl.new Tex(); white = gl.new Tex(); hint = gl.new Tex(); dirty = true;
        Canvas c = new Canvas(1, 1);
        c.px[0] = 0xFF000000; black.set(c);
        c.px[0] = 0xFFFFFFFF; white.set(c);
    }

    void shade(Gl gl) { textures(gl); gl.draw(black, 0, 0, o.w(), o.h(), .35f * fade()); }

    private float fade() { return Math.min(1, (System.nanoTime() - openedAt) / 120e6f); }

    // ---- Zeichnen ----

    void draw(Gl gl) {
        textures(gl);
        if (edit) { editor(gl); return; }
        if (dirty) { dirty = false; paint(); }
        point();
        long now = System.nanoTime();
        float k = (float) (1 - Math.exp(-Math.min(.1, (now - last) / 1e9) * 20)), f = fade();
        last = now;
        int s = scale(), l = left(), t = top();
        scroll += (scrollTo - scroll) * k;
        if (Math.abs(scrollTo - scroll) < .5 / s) scroll = scrollTo;
        gl.round(l, t, W * s, H * s, 9 * s, 0, 0xF02A62E0, 0xF4163A9C, f);
        gl.round(l, t, W * s, H * s, 9 * s, Math.max(1, s / 2f), 0xA0B4CDFF, 0x406C92F0, f);
        gl.round(l + 5 * s, t + 5 * s, 90 * s, (H - 10) * s, 6 * s, 0, 0x600F2A7C, 0x600F2A7C, f);
        if (query.isEmpty()) { pill += (tab * 17 - pill) * k; gl.round(l + 8 * s, t + Math.round((31 + pill) * s), 84 * s, 16 * s, 5 * s, 0, 0xFFFFFFFF, 0xFFE6EEFF, f); }
        for (int i = 0; i < areas.size(); i++) {
            Area a = areas.get(i);
            a.hot += ((i == hover && a.run != null ? 1 : 0) - a.hot) * k; a.lit += ((a.on ? 1 : 0) - a.lit) * k;
            if (!a.inList()) shape(gl, a, l + a.x * s, t + a.y * s, s, f);
        }
        int y = Math.round((float) scroll * s);
        gl.clip(l + X * s, t + Y * s, LW * s, LH * s);
        for (Area a : areas) if (a.inList() && a.y + a.h > scroll && a.y < scroll + LH) shape(gl, a, l + (X + a.x) * s, t + (Y + a.y) * s - y, s, f);
        gl.draw(list, l + X * s, t + Y * s - y, list.w * s, list.h * s, f);
        gl.clip(0, 0, 0, 0);
        if (listH > LH) { float h = LH * s * LH / (float) listH; gl.round(l + (X + LW + 3) * s, t + Y * s + (LH * s - h) * (float) (scroll / (listH - LH)), 2 * s, h, s, 0, 0x90FFFFFF, 0x90FFFFFF, f); }
        gl.draw(tex, l, t, W * s, H * s, f);
        String info = hover >= 0 && !areas.get(hover).tip.isEmpty() ? areas.get(hover).tip : "Esc schließt das Menü";
        if (!info.equals(tipShown)) { tipShown = info; Canvas c = new Canvas(LW, 9); c.text(info, 0, 0, TEXT); tip.set(c); }
        gl.draw(tip, l + X * s, t + (H - 15) * s, tip.w * s, tip.h * s, f);
    }

    /** Fläche ohne Text, u = Bildschirmpixel je Schriftpixel. */
    private void shape(Gl gl, Area a, float x, float y, int u, float f) {
        float w = a.w * u, h = a.h * u, r = 5 * u;
        switch (a.kind) {
            case TAB: gl.round(x, y, w, h, r, 0, 0x50A9C6FF, 0x50A9C6FF, f * a.hot); break;
            case SEARCH: gl.round(x, y, w, h, r, 0, 0x509DBBFF, 0x509DBBFF, f); gl.round(x, y, w, h, r, u, 0xFFFFFFFF, 0xFFFFFFFF, f * a.lit); break;
            case ROW: gl.round(x, y, w, h, r, 0, 0x50122F8A, 0x50122F8A, f); break;
            case COLOR: gl.round(x + 2 * u, y + 2 * u, w - 4 * u, h - 4 * u, 3 * u, 0, 0xFF000000 | a.rgb, 0xFF000000 | a.rgb, f); gl.round(x, y, w, h, 4 * u, u, 0xFFFFFFFF, 0xFFFFFFFF, f * Math.max(a.lit, a.hot * .5f)); break;
            case BUTTON: gl.round(x, y, w, h, r, 0, 0xFF3F7DFF, 0xFF2F68F2, f); gl.round(x, y, w, h, r, 0, 0x38FFFFFF, 0x38FFFFFF, f * a.hot); break;
            default: // Karte: aus = dunkel mit kurzem Strich, an = hell mit langem Strich in der gewählten Farbe
                gl.round(x, y, w, h, r, 0, 0x60122F8A, 0x60122F8A, f * (a.run == null ? .5f : 1));
                gl.round(x, y, w, h, r, 0, 0xFF3F7DFF, 0xFF2A60EA, f * a.lit);
                gl.round(x, y, w, h, r, 0, 0x30FFFFFF, 0x30FFFFFF, f * a.hot);
                if (a.run != null) { gl.round(x + 7 * u, y + h - 5 * u, 14 * u, 2 * u, u, 0, 0x609DBBFF, 0x609DBBFF, f); gl.round(x + 7 * u, y + h - 5 * u, (14 + (a.w - 28) * a.lit) * u, 2 * u, u, 0, 0xFF000000 | m.color(), 0xFF000000 | m.color(), f * a.lit); }
        }
    }

    private int scale() { return Math.max(1, Math.min(o.w() / (W + 8), o.h() / (H + 4))); }

    private int left() { return (o.w() - W * scale()) / 2; }

    private int top() { return (o.h() - H * scale()) / 2; }

    /** Sucht die Fläche unter der Maus. */
    private void point() {
        int s = scale(), x = Math.floorDiv((int) o.p.mx - left(), s), y = Math.floorDiv((int) o.p.my - top(), s);
        boolean in = x >= X && x < X + LW && y >= Y && y < Y + LH;
        hover = -1;
        for (int i = 0; i < areas.size(); i++) {
            Area a = areas.get(i); int ax = x, ay = y;
            if (a.kind == ROW || a.inList() && !in) continue;
            if (a.inList()) { ax -= X; ay = (int) (ay - Y + scroll); }
            if (ax >= a.x && ay >= a.y && ax < a.x + a.w && ay < a.y + a.h) hover = i;
        }
    }

    // ---- Aufbau, nur nach Klicks und Eingaben ----

    private Area add(int kind, int x, int y, int w, int h, String name, String tip, boolean on, Runnable run) {
        Area a = new Area(kind, x, y, w, h, name, tip, run);
        a.on = on; areas.add(a);
        return a;
    }

    private void paint() {
        List<Area> old = new ArrayList<>(areas);
        areas.clear();
        Canvas c = new Canvas(W, H), l;
        c.text("Flint", 14, 11, 0xFFFFFF, 2);
        for (int i = 0; i < TABS.length; i++) {
            int t = i, y = 31 + i * 17; boolean here = tab == i && query.isEmpty();
            add(TAB, 8, y, 84, 16, TABS[i], "", false, () -> { tab = t; query = ""; scroll = scrollTo = 0; });
            c.icon(ICONS[i], 13, y + 4, here ? INK : 0xFFFFFF);
            if (here) c.plain(TABS[i], 26, y + 4, INK); else c.text(TABS[i], 26, y + 4, 0xFFFFFF);
        }
        add(SEARCH, 8, H - 26, 84, 17, "Suche", "Tippe einfach los. Ein Klick leert die Suche", !query.isEmpty(), () -> { query = ""; scrollTo = 0; });
        c.text(query.isEmpty() ? "Suchen" : query + "_", 14, H - 21, query.isEmpty() ? TEXT : 0xFFFFFF);
        String find = query.trim();
        List<Module> show = new ArrayList<>();
        for (Module x : m.all) if (find.isEmpty() ? tab == 0 || x.tab == tab : (x.name + " " + x.desc + " " + TABS[x.tab]).toLowerCase().contains(find)) show.add(x);
        if (tab < HUD || !find.isEmpty()) {
            listH = (show.size() + 2) / 3 * 31 - 5;
            l = new Canvas(LW, listH);
            for (int i = 0; i < show.size(); i++) card(l, show.get(i), i % 3 * 103, i / 3 * 31);
        } else {
            listH = 4 * 25;
            l = new Canvas(LW, listH);
            if (tab == HUD) hudRows(l); else settings(l);
        }
        c.text(find.isEmpty() ? TABS[tab] : "Suche", X, 11, 0xFFFFFF, 2);
        c.text(find.isEmpty() ? INFO[tab] : show.isEmpty() ? "Kein Modul gefunden" : show.size() == 1 ? "1 Modul gefunden" : show.size() + " Module gefunden", X, 31, TEXT);
        tex.set(c); list.set(l);
        for (Area a : areas) { a.lit = a.on ? 1 : 0; for (Area b : old) if (b.kind == a.kind && b.name.equals(a.name)) { a.hot = b.hot; a.lit = b.lit; } }
    }

    private void card(Canvas c, Module x, int cx, int cy) {
        boolean ok = x.available.getAsBoolean() || o.game.found() && !o.game.world, on = x.on && ok; // ohne Welt noch nicht entscheidbar
        add(CARD, cx, cy, 98, 26, x.name, ok ? x.desc : "In dieser Version nicht verfügbar", on, ok ? () -> x.on = !x.on : null);
        c.center(x.name, cx + 49, cy + 8, !ok ? DIM : on ? 0xFFFFFF : TEXT);
    }

    private void hudRows(Canvas c) {
        button(c, 0, "Anordnen", "Elemente mit der Maus verschieben", "Starten", () -> edit(true));
        stepper(c, 1, "Größe", "Einzelne Elemente änderst du beim Anordnen mit dem Mausrad", m.hudSize == 0 ? "Auto" : m.hudSize + "x", d -> m.hudSize = Math.max(0, Math.min(8, m.hudSize + d)));
        button(c, 2, "Hintergrund", "Dunkle Fläche hinter den Texten", m.background ? "An" : "Aus", () -> m.background = !m.background);
        button(c, 3, "Positionen", "Alle Elemente zurück an ihren Startplatz", "Zurücksetzen", () -> { for (Module x : m.all) { x.x = -1; x.size = 0; } });
    }

    private void settings(Canvas c) {
        row(c, 0, "Farbe");
        for (int i = 0; i < Modules.COLORS.length; i++) { int n = i; add(COLOR, 299 - (Modules.COLORS.length - i) * 17, 3, 16, 16, "Farbe " + i, "Gilt für HUD, Fadenkreuz und eingeschaltete Karten", m.accent == i, () -> m.accent = n).rgb = Modules.COLORS[i]; }
        button(c, 1, "Zoom-Taste", "Klicken und dann die neue Taste drücken", bind == 1 ? "Taste drücken" : name(m.zoomKey), () -> bind = 1);
        stepper(c, 2, "Zoom-Stärke", "Beim Zoomen geht das auch mit dem Mausrad", Math.round(m.zoomFactor) + "x", d -> m.zoomFactor = Math.max(2, Math.min(10, m.zoomFactor + d)));
        button(c, 3, "Stoppuhr-Taste", "Klicken und dann die neue Taste drücken", bind == 2 ? "Taste drücken" : name(m.watchKey), () -> bind = 2);
    }

    private void row(Canvas c, int i, String title) { add(ROW, 0, i * 25, LW, 22, title, "", false, null); c.text(title, 9, i * 25 + 7, 0xFFFFFF); }

    private void button(Canvas c, int i, String title, String tip, String label, Runnable r) {
        row(c, i, title);
        add(BUTTON, 199, i * 25 + 3, 102, 16, title, tip, false, r);
        c.center(label, 250, i * 25 + 7, 0xFFFFFF);
    }

    private void stepper(Canvas c, int i, String title, String tip, String label, java.util.function.IntConsumer r) {
        row(c, i, title);
        for (int d = -1; d <= 1; d += 2) {
            int n = d, x = d < 0 ? 199 : 281;
            add(BUTTON, x, i * 25 + 3, 20, 16, title + (d < 0 ? " -" : " +"), tip, false, () -> r.accept(n));
            c.center(d < 0 ? "-" : "+", x + 10, i * 25 + 7, 0xFFFFFF);
        }
        c.center(label, 250, i * 25 + 7, 0xFFFFFF);
    }

    private static String name(int k) {
        if (k > 32 && k < 128) return String.valueOf((char) k);
        if (k >= 290 && k <= 301) return "F" + (k - 289);
        switch (k) { case 32: return "Leertaste"; case 258: return "Tab"; case 340: return "Links-Shift"; case 341: return "Links-Strg"; case 342: return "Links-Alt"; case 345: return "Rechts-Strg"; case 346: return "Rechts-Alt"; default: return "Taste " + k; }
    }

    // ---- HUD anordnen ----

    private void editor(Gl gl) {
        Module over = drag != null ? drag : at();
        for (Module mod : m.all) {
            if (!mod.visible()) continue;
            if (mod == drag) { mod.x = clamp((o.p.mx - dragX) / (o.w() - mod.pw)); mod.y = clamp((o.p.my - dragY) / (o.h() - mod.ph)); }
            int t = m.pixel(); float a = mod == over ? 1 : .4f;
            gl.draw(white, mod.px, mod.py, mod.pw, t, a); gl.draw(white, mod.px, mod.py + mod.ph - t, mod.pw, t, a);
            gl.draw(white, mod.px, mod.py + t, t, mod.ph - 2 * t, a); gl.draw(white, mod.px + mod.pw - t, mod.py + t, t, mod.ph - 2 * t, a);
        }
        if (hint.w == 0) {
            String s = "Ziehen verschiebt, Mausrad ändert die Größe, Rechts-Shift ist fertig";
            Canvas c = new Canvas(Canvas.width(s) + 12, 17);
            c.text(s, 6, 5, 0xFFFFFF);
            hint.set(c);
        }
        int s = Math.max(1, Math.min(m.pixel(), o.w() / hint.w));
        int x = (o.w() - hint.w * s) / 2, y = (o.h() - hint.h * s) / 2;
        gl.round(x, y, hint.w * s, hint.h * s, 5 * s, 0, 0xF02A62E0, 0xF4163A9C, fade());
        gl.draw(hint, x, y, hint.w * s, hint.h * s, fade());
    }

    private static float clamp(double d) { return (float) Math.max(0, Math.min(1, d)); }

    private Module at() {
        for (int i = m.all.size() - 1; i >= 0; i--) {
            Module mod = m.all.get(i);
            if (mod.visible() && o.p.mx >= mod.px && o.p.my >= mod.py && o.p.mx < mod.px + mod.pw && o.p.my < mod.py + mod.ph) return mod;
        }
        return null;
    }

    // ---- Eingabe ----

    void button(int b, boolean on) {
        if (b != 0) return;
        if (edit) { drag = on ? at() : null; if (drag != null) { dragX = o.p.mx - drag.px; dragY = o.p.my - drag.py; } }
        else if (on) {
            point(); // die Maus kann sich seit dem letzten Bild bewegt haben
            if (hover < 0 || areas.get(hover).run == null) return;
            bind = 0; areas.get(hover).run.run(); dirty = true;
        }
    }

    void scroll(double d) {
        if (!edit) { scrollTo = Math.max(0, Math.min(listH - LH, scrollTo - Math.signum(d) * 31)); return; }
        Module mod = at();
        if (mod != null) mod.size = Math.max(1 - m.pixel(), Math.min(8, mod.size + (d > 0 ? 1 : -1)));
    }

    /** true = Taste wurde verbraucht, als neue Belegung oder zum Suchen. */
    boolean key(int k, int ch) {
        if (bind != 0) {
            if (k > 0 && k != 256 && k != 344) { if (bind == 1) m.zoomKey = k; else m.watchKey = k; }
            bind = 0;
        }
        else if (edit) return false;
        else if (k == 259) query = query.isEmpty() ? "" : query.substring(0, query.length() - 1);
        else if (ch > 32 || ch == 32 && !query.isEmpty()) { if (Canvas.width(query) < 64) query += Character.toLowerCase((char) ch); }
        else return k == 344 && !query.isEmpty(); // Rechts-Shift gehört beim Suchen zum Großbuchstaben
        if (k == 259 || ch > 0) scrollTo = 0;
        dirty = true;
        return true;
    }

    /** Für die Tests: alle Texte, die nicht auf ihren Platz passen. */
    String tooWide() {
        StringBuilder b = new StringBuilder();
        for (Module x : m.all) { if (Canvas.width(x.name) > 92) b.append(x.name).append(", "); if (Canvas.width(x.desc) > LW) b.append(x.desc).append(", "); }
        for (Area a : areas) if (Canvas.width(a.tip) > LW) b.append(a.tip).append(", ");
        return b.toString();
    }

    /** Für die Tests: Mitte einer Fläche in Bildschirmpixeln. */
    double[] find(String name) {
        for (Area a : areas) if (a.name.equals(name) && a.kind != ROW) return new double[] {left() + (a.x + a.w / 2 + (a.inList() ? X : 0)) * scale(), top() + (a.y + a.h / 2 + (a.inList() ? Y - scrollTo : 0)) * scale()};
        return null;
    }
}
