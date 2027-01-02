package flint.game;

import java.util.ArrayList;
import java.util.List;

/** Das Rechts-Shift-Menü und der HUD-Editor. Die Flächen zeichnet der Shader in jedem Bild, die Pixeltexte werden nur bei Änderungen neu gemalt. */
final class Menu {
    /** Maße in Schriftpixeln: Fenster und darin der Ausschnitt mit den Karten */
    static final int W = 416, H = 234, X = 104, Y = 46, LW = 304, LH = 166, TABH = 18, CARDW = 98, CARDH = 32, STEP = 36;
    /** Farben: Feuerstein und Funken. INK ist die Schrift auf GLOW. */
    static final int TEXT = 0xD6D0CA, DIM = 0x8F877F, INK = 0x2A1304, ACCENT = 0xFFA24D;
    private static final int PANEL1 = 0xF2242120, PANEL2 = 0xF6131211, EDGE1 = 0x40FFFFFF, EDGE2 = 0x12FFFFFF, SIDE = 0x40000000, FACE = 0x16FFFFFF, HOVER = 0x16FFFFFF, GLOW1 = 0xFFFFA24D, GLOW2 = 0xFFF2762E;
    static final int TAB = 0, CARD = 1, ROW = 2, BUTTON = 3, COLOR = 4, SEARCH = 5, BACK = 6, TILE = 7, FIELD = 8, GEAR = 9; // Arten von Flächen
    private static final int INFOS = 5, WARDROBE = 6, SETTINGS = 7;
    private static final String[] TABS = {"Start", "Welt", "Sicht", "Kampf", "Bewegung", "Infos", "Garderobe", "Optionen"};
    private static final String[] INFO = {"Tippe einfach los, um ein Modul zu suchen", "Wo du bist und wie du zurückfindest", "Sehen, was sonst verborgen bleibt", "Alles Wichtige, wenn es ernst wird", "Laufen und Schleichen ohne Krampf im Finger", "Zeit, Leistung und Server auf einen Blick", "", "Anzeigen, Farbe und Tasten"};
    private static final String[] ICONS = {
        "....#.... ...###... ..#####.. .#######. ######### .#######. .##...##. .##...##. .##...##.",
        "..#####.. .##.#.##. ##..#..## ######### #...#...# ######### ##..#..## .##.#.##. ..#####..",
        "......... ..#####.. .#.....#. #..###..# #..###..# #..###..# .#.....#. ..#####..",
        ".......## ......### .....###. ....###.. .#.###... .####.... ..##..... .#.##.... #........",
        "......... ##..##... .##..##.. ..##..##. ...##..## ..##..##. .##..##.. ##..##...",
        ".....##.. ....##... ...##.... ..##..... .#######. .....##.. ....##... ...##.... ..##.....",
        ".##...##. ####.#### ######### #.#####.# ..#####.. ..#####.. ..#####.. ..#####.. ..#####..",
        "......... ..##..... ######### ..##..... ......... .....##.. ######### .....##.."};
    private static final String ZAHNRAD = "....#.... .#.###.#. ..#####.. .###.###. ###...### .###.###. ..#####.. .#.###.#. ....#....", PFEILE = "....#.... ...###... ....#.... .#..#..#. ######### .#..#..#. ....#.... ...###... ....#....",
        FAHNE = ".##...... .#####... .#######. .#######. .#####... .##...... .##...... .##...... .##......", LEUTE = "..#...... .###..#.. .###.###. ..#..###. .###..#.. #####.##. #####.### #####.### .........";
    private static final String TIPP = "Ein Klick schaltet um, das Zahnrad öffnet die Einstellungen";
    boolean open, edit;
    private final Overlay o;
    private final Modules m;
    private final List<Area> areas = new ArrayList<>();
    private final Kleiderschrank wardrobe;
    /** Offene Unterseite, null = keine */
    private Seite page;
    /** Der scrollbare Ausschnitt, Seiten dürfen ihn verkleinern */
    private int vx = X, vy = Y, vw = LW, vh = LH;
    /** Für die Tests: Beschriftungen, die breiter sind als ihr Platz */
    private final java.util.Set<String> wide = new java.util.TreeSet<>();

    /** Eine Seite, die sich selbst aufbaut: Garderobe und Wegpunkte. */
    abstract static class Seite {
        /** Ausschnitt mit dem scrollbaren Teil */
        int x = X, y = Y, w = LW, h = LH;

        abstract String titel();

        abstract String zeile();

        /** Steht unten, solange die Maus über nichts liegt */
        abstract String tipp();

        /** Kurze Rückmeldung nach einem Klick, geht jedem Tipp vor. Leer: keine. */
        String sagt() { return ""; }

        /** Baut alle Flächen und malt die Texte, liefert die Höhe des scrollbaren Teils. liste ist dafür hoch genug. */
        abstract int bauen(Canvas fest, Canvas liste);

        abstract int hoechstens();

        /** Bilder auf den Flächen im Ausschnitt. x und y sind dessen Ecke samt Scrollen in Bildschirmpixeln, u = Pixel je Schriftpixel. */
        void bilder(Gl gl, float x, float y, int u, float f) { }

        /** Alles neben dem Ausschnitt, x und y ist die Ecke des Fensters */
        void rest(Gl gl, int x, int y, int u, float f) { }

        boolean taste(int k, int ch) { return false; }

        void maus(boolean an, int x, int y) { }

        void zu() { }

        /** Seite davor, null = die Module */
        Seite davor() { return null; }
    }
    private int tab, hover = -1, listH;
    private String query = "";
    /** Dieses Modul wird gerade eingestellt, null = keins */
    private Module set;
    /** Wartet auf eine neue Taste: 1 = Zoom, 2 = Stoppuhr, 3 = das Modul aus set, 4 = Emotes */
    private int bind;
    private boolean dirty;
    private long openedAt, last;
    private double scroll, scrollTo, davor;
    /** Was beim Öffnen von Start eingeschaltet war. Wer dort etwas ausschaltet, soll die Karte nicht unter der Maus verlieren. */
    private final List<Module> an = new ArrayList<>();
    /** So weit nach unten sind die Zeilen durch Überschriften gerückt */
    private int schub;
    private float pill;
    private Gl owner;
    private Gl.Tex tex, list, tip, black, white, hint;
    private String tipShown;
    private Module drag;
    private double dragX, dragY;

    static final class Area {
        final int kind, x, y, w, h; final String name, tip; final Runnable run; /** Rechtsklick */ Runnable right; boolean on, still; int rgb; Module mod;
        /** 0 bis 1, laufen weich hinterher: Maus darüber, eingeschaltet */
        float hot, lit;
        Area(int kind, int x, int y, int w, int h, String name, String tip, Runnable run) { this.kind = kind; this.x = x; this.y = y; this.w = w; this.h = h; this.name = name; this.tip = tip; this.run = run; }
        /** Liegt im scrollbaren Ausschnitt, x und y zählen dann ab dessen Ecke. */
        boolean inList() { return kind != TAB && kind != SEARCH && kind != BACK && !still; }
    }

    Menu(Overlay o) { this.o = o; m = o.mods; wardrobe = new Kleiderschrank(o, this); }

    void toggle(boolean on) { if (on) o.skins.neu(); open = on; query = ""; set = null; show(null); edit(false); }

    /** Die Seite, die gerade zu sehen ist */
    private Seite page() { return !open || edit ? null : page != null ? page : set == null && query.isEmpty() && tab == WARDROBE ? wardrobe : null; }

    void open(Seite s) { if (page != null) page.zu(); set = null; query = ""; page = s; bind = 0; scroll = scrollTo = 0; dirty = true; }

    void neu() { dirty = true; }

    void oben() { scroll = scrollTo = 0; }

    void garderobe() { show(null); query = ""; tab = WARDROBE; }

    /** Öffnet die Einstellungen eines Moduls. null = zurück zu den Karten, dorthin, wo man war */
    void show(Module x) {
        double hin = x == null && set != null ? davor : 0;
        if (x != null && set == null) davor = scrollTo;
        if (page != null) page.zu(); page = null; wardrobe.zu(); set = x; bind = 0; scroll = scrollTo = hin; dirty = true;
        an.clear(); for (Module y : m.all) if (y.on && y != m.kosmetik) an.add(y);
    }

    /** Oberkante eines Reiters. Garderobe und Optionen stehen etwas abgesetzt, darin sind keine Module. */
    private static int tabY(int i) { return 31 + i * TABH + (i >= WARDROBE ? 7 : 0); }

    private static int reiter(Module x) { return Math.min(x.tab, INFOS); }

    /** Überschrift, unter der ein Modul steht */
    private static String gruppe(Module x) { return x.tab == 5 ? "Zeit" : x.tab == 6 ? "Leistung" : x.tab == 7 ? "Server" : x.hud() ? "Auf dem Bildschirm" : "Funktionen"; }

    void edit(boolean on) { edit = on; drag = null; bind = 0; dirty = true; openedAt = System.nanoTime(); }

    private void textures(Gl gl) {
        if (owner == gl) return;
        owner = gl; tex = gl.new Tex(); list = gl.new Tex(); tip = gl.new Tex(); tipShown = null; black = gl.new Tex(); white = gl.new Tex(); hint = gl.new Tex(); dirty = true;
        Canvas c = new Canvas(1, 1);
        c.px[0] = 0xFF000000; black.set(c);
        c.px[0] = 0xFFFFFFFF; white.set(c);
    }

    void shade(Gl gl) { textures(gl); gl.draw(black, 0, 0, o.w(), o.h(), .45f * fade()); }

    private float fade() { return Math.min(1, (System.nanoTime() - openedAt) / 120e6f); }

    // ---- Zeichnen ----

    void draw(Gl gl) {
        textures(gl);
        if (edit) { editor(gl); return; }
        if (dirty) { dirty = false; paint(); }
        Seite p = page();
        point();
        long now = System.nanoTime();
        float k = (float) (1 - Math.exp(-Math.min(.1, (now - last) / 1e9) * 20)), f = fade();
        last = now;
        int s = scale(), l = left(), t = top();
        scroll += (scrollTo - scroll) * k;
        if (Math.abs(scrollTo - scroll) < .5 / s) scroll = scrollTo;
        for (int i = 4; i > 0; i--) gl.round(l - i * s, t, (W + 2 * i) * s, (H + i) * s, (9 + i) * s, 0, 0x1C000000, 0x1C000000, f); // Schatten
        gl.round(l, t, W * s, H * s, 9 * s, 0, PANEL1, PANEL2, f);
        gl.round(l, t, W * s, H * s, 9 * s, Math.max(1, s / 2f), EDGE1, EDGE2, f);
        gl.round(l + 5 * s, t + 5 * s, 90 * s, (H - 10) * s, 6 * s, 0, SIDE, SIDE, f);
        if (query.isEmpty() && (p == null || p == wardrobe)) { pill += (tabY(tab) - 31 - pill) * k; gl.round(l + 8 * s, t + Math.round((31 + pill) * s), 84 * s, (TABH - 1) * s, 5 * s, 0, GLOW1, GLOW2, f); }
        gl.round(l + 14 * s, t + (tabY(WARDROBE) - 4) * s, 72 * s, Math.max(1, s / 2f), 0, 0, 0x28FFFFFF, 0x28FFFFFF, f);
        for (int i = 0; i < areas.size(); i++) {
            Area a = areas.get(i);
            a.hot += ((i == hover && a.run != null ? 1 : 0) - a.hot) * k; a.lit += ((a.on ? 1 : 0) - a.lit) * k;
            if (!a.inList()) shape(gl, a, l + a.x * s, t + a.y * s, s, f);
        }
        int y = Math.round((float) scroll * s);
        gl.clip(l + vx * s, t + vy * s, vw * s, vh * s);
        for (Area a : areas) if (a.inList() && a.y + a.h > scroll && a.y < scroll + vh) shape(gl, a, l + (vx + a.x) * s, t + (vy + a.y) * s - y, s, f);
        if (p != null) p.bilder(gl, l + vx * s, t + vy * s - y, s, f);
        gl.draw(list, l + vx * s, t + vy * s - y, list.w * s, list.h * s, f);
        gl.clip(0, 0, 0, 0);
        if (p != null) p.rest(gl, l, t, s, f);
        if (listH > vh) { float h = vh * s * vh / (float) listH; gl.round(l + (vx + vw + 3) * s, t + vy * s + (vh * s - h) * (float) (scroll / (listH - vh)), 2 * s, h, s, 0, 0x60FFFFFF, 0x60FFFFFF, f); }
        gl.draw(tex, l, t, W * s, H * s, f);
        String info = p != null && !p.sagt().isEmpty() ? p.sagt() : hover >= 0 && !areas.get(hover).tip.isEmpty() ? areas.get(hover).tip : p != null ? p.tipp() : set != null ? "Esc führt zurück zu den Modulen" : tab != SETTINGS || !query.isEmpty() ? TIPP : "Esc schließt das Menü";
        if (!info.equals(tipShown)) { tipShown = info; Canvas c = new Canvas(LW, 9); c.text(info, 0, 0, DIM); tip.set(c); }
        gl.draw(tip, l + X * s, t + (H - 15) * s, tip.w * s, tip.h * s, f);
    }

    /** Fläche ohne Text, u = Bildschirmpixel je Schriftpixel. */
    private void shape(Gl gl, Area a, float x, float y, int u, float f) {
        float w = a.w * u, h = a.h * u, r = 5 * u, line = Math.max(1, u / 2f);
        switch (a.kind) {
            case TAB: gl.round(x, y, w, h, r, 0, HOVER, HOVER, f * a.hot); break;
            case GEAR: gl.round(x, y, w, h, 4 * u, 0, 0x38FFFFFF, 0x38FFFFFF, f * a.hot); break;
            case SEARCH: gl.round(x, y, w, h, r, 0, FACE, FACE, f); gl.round(x, y, w, h, r, line, GLOW1, GLOW2, f * a.lit); break;
            case ROW: gl.round(x, y, w, h, r, 0, 0x0EFFFFFF, 0x0EFFFFFF, f); break;
            case COLOR: gl.round(x + 2 * u, y + 2 * u, w - 4 * u, h - 4 * u, 3 * u, 0, 0xFF000000 | a.rgb, 0xFF000000 | a.rgb, f); gl.round(x, y, w, h, 4 * u, u, 0xFFFFFFFF, 0xFFFFFFFF, f * Math.max(a.lit, a.hot * .5f)); break;
            case FIELD: gl.round(x, y, w, h, 4 * u, 0, 0x50000000, 0x40000000, f); gl.round(x, y, w, h, 4 * u, line, 0x38FFFFFF, 0x20FFFFFF, f * (1 - a.lit)); gl.round(x, y, w, h, 4 * u, line, 0x60FFFFFF, 0x60FFFFFF, f * a.hot * (1 - a.lit)); gl.round(x, y, w, h, 4 * u, line, GLOW1, GLOW2, f * a.lit); break;
            case TILE: gl.round(x, y, w, h, r, 0, FACE, 0x0CFFFFFF, f); gl.round(x, y, w, h, r, 0, 0x50FFA24D, 0x28F2762E, f * a.lit); gl.round(x, y, w, h, r, 0, HOVER, HOVER, f * a.hot); gl.round(x, y, w, h, r, Math.max(1, u * .75f), 0xFFFFA24D, 0xD0F2762E, f * a.lit); break;
            case BUTTON: case BACK: gl.round(x, y, w, h, r, 0, 0x20FFFFFF, 0x18FFFFFF, f); gl.round(x, y, w, h, r, 0, GLOW1, GLOW2, f * a.lit); gl.round(x, y, w, h, r, 0, 0x28FFFFFF, 0x28FFFFFF, f * a.hot); break;
            default: // Karte mit Schalter
                gl.round(x, y, w, h, r, 0, FACE, 0x0CFFFFFF, f * (a.run == null ? .5f : 1));
                gl.round(x, y, w, h, r, 0, 0x30FFA24D, 0x18F2762E, f * a.lit);
                gl.round(x, y, w, h, r, line, 0xB0FFA24D, 0x60F2762E, f * a.lit);
                gl.round(x, y, w, h, r, 0, HOVER, HOVER, f * a.hot);
                if (a.run == null) break;
                float sx = x + w - 25 * u, sy = y + h - 15 * u;
                gl.round(sx, sy, 18 * u, 9 * u, 4.5f * u, 0, 0x30FFFFFF, 0x30FFFFFF, f); gl.round(sx, sy, 18 * u, 9 * u, 4.5f * u, 0, GLOW1, GLOW2, f * a.lit);
                gl.round(sx + (1 + 9 * a.lit) * u, sy + u, 7 * u, 7 * u, 3.5f * u, 0, 0xFFFFFFFF, 0xFFE8E2DC, f);
        }
    }

    private int scale() { return Math.max(1, Math.min(o.w() / (W + 8), o.h() / (H + 4))); }

    private int left() { return (o.w() - W * scale()) / 2; }

    private int top() { return (o.h() - H * scale()) / 2; }

    /** Sucht die Fläche unter der Maus. */
    private void point() {
        int s = scale(), x = Math.floorDiv((int) o.p.mx - left(), s), y = Math.floorDiv((int) o.p.my - top(), s);
        boolean in = x >= vx && x < vx + vw && y >= vy && y < vy + vh;
        hover = -1;
        for (int i = 0; i < areas.size(); i++) {
            Area a = areas.get(i); int ax = x, ay = y;
            if (a.kind == ROW || a.inList() && !in) continue;
            if (a.inList()) { ax -= vx; ay = (int) (ay - vy + scroll); }
            if (ax >= a.x && ay >= a.y && ax < a.x + a.w && ay < a.y + a.h) hover = i;
        }
    }

    // ---- Aufbau, nur nach Klicks und Eingaben ----

    Area add(int kind, int x, int y, int w, int h, String name, String tip, boolean on, Runnable run) {
        Area a = new Area(kind, x, y, w, h, name, tip, run);
        a.on = on; areas.add(a);
        return a;
    }

    private void paint() {
        List<Area> old = new ArrayList<>(areas);
        areas.clear(); wide.clear(); schub = 0; vx = X; vy = Y; vw = LW; vh = LH;
        Canvas c = new Canvas(W, H), l;
        c.text("Flint", 14, 11, ACCENT, 2);
        for (int i = 0; i < TABS.length; i++) {
            int t = i, y = tabY(i); boolean here = tab == i && query.isEmpty() && (page == null || page == wardrobe);
            add(TAB, 8, y, 84, TABH - 1, TABS[i], "", false, () -> { tab = t; query = ""; set = null; show(null); });
            c.icon(ICONS[i], 13, y + 4, here ? INK : DIM);
            if (here) c.plain(TABS[i], 26, y + 5, INK); else c.text(TABS[i], 26, y + 5, TEXT);
            fits(TABS[i], 64);
        }
        add(SEARCH, 8, H - 26, 84, 17, "Suche", "Tippe einfach los. Ein Klick leert die Suche", !query.isEmpty(), () -> { query = ""; show(null); });
        c.text(query.isEmpty() ? "Suchen" : Sprache.roh(query + "_"), 14, H - 21, query.isEmpty() ? DIM : 0xFFFFFF);
        String find = query.trim();
        Seite p = page();
        if (p != null) {
            vx = p.x; vy = p.y; vw = p.w; vh = p.h;
            l = new Canvas(vw, p.hoechstens());
            listH = p.bauen(c, l); scrollTo = Math.max(0, Math.min(listH - vh, scrollTo));
            if (p != wardrobe) { add(BACK, X + LW - 56, 11, 56, 17, "Zurück", "Zurück", false, () -> { if (p.davor() == null) show(null); else open(p.davor()); }); c.center("Zurück", X + LW - 28, 16, 0xFFFFFF); }
            c.text(p.titel(), X, 11, 0xFFFFFF, 2); c.text(p.zeile(), X, 31, TEXT);
            fits(p.titel(), (LW - 60) / 2); fits(p.zeile(), LW);
            finish(c, l, old);
            return;
        }
        if (set != null) {
            l = new Canvas(LW, 8 * 25);
            listH = moduleRows(l, set) * 25;
            add(BACK, X + LW - 56, 11, 56, 17, "Zurück", "Zurück zu den Modulen", false, () -> show(null));
            c.center("Zurück", X + LW - 28, 16, 0xFFFFFF);
            c.text(set.name, X, 11, 0xFFFFFF, 2); c.text(set.desc, X, 31, TEXT);
            finish(c, l, old);
            return;
        }
        boolean suche = !find.isEmpty(), start = tab == 0 && !suche;
        List<Module> show = new ArrayList<>();
        for (Module x : start ? an : m.all) if (start || (suche ? sucht(x).contains(find) : reiter(x) == tab && x != m.kosmetik)) show.add(x); // die Garderobe hat ihren eigenen Reiter
        if (tab != SETTINGS || suche) {
            if (!suche) show.sort((a, b) -> a.tab != b.tab ? a.tab - b.tab : Boolean.compare(a.hud(), b.hud()));
            l = new Canvas(LW, listH = karten(null, show, start, suche));
            karten(l, show, start, suche);
        } else {
            l = new Canvas(LW, listH = 10 * 25 + 2 * KOPF);
            options(l);
        }
        scrollTo = Math.max(0, Math.min(listH - vh, scrollTo));
        c.text(suche ? "Suche" : TABS[tab], X, 11, 0xFFFFFF, 2);
        c.text(!suche ? INFO[tab] : show.isEmpty() ? "Kein Modul gefunden" : show.size() == 1 ? "1 Modul gefunden" : show.size() + " Module gefunden", X, 31, TEXT);
        if (!suche) fits(INFO[tab], LW);
        finish(c, l, old);
    }

    private static final int KOPF = 15;

    /** Karten in drei Spalten, neue Gruppen bekommen eine Überschrift. Liefert die Höhe, mit c = null nur die. */
    private int karten(Canvas c, List<Module> show, boolean start, boolean suche) {
        int y = 0, spalte = 0; String jetzt = "";
        if (start) { if (c != null) schnell(c); y = CARDH + 8; }
        boolean eine = !start; for (Module x : show) eine &= gruppe(x).equals(gruppe(show.get(0)));
        for (Module x : show) {
            String g = start ? "Eingeschaltet" : suche || eine ? "" : gruppe(x);
            if (!g.equals(jetzt)) {
                if (spalte > 0) { spalte = 0; y += STEP; }
                if (!jetzt.isEmpty()) y += 4;
                if (c != null) c.text(g, 2, y + 2, DIM);
                jetzt = g; y += KOPF;
            }
            if (c != null) card(c, x, spalte * 103, y);
            if (++spalte == 3) { spalte = 0; y += STEP; }
        }
        if (start && show.isEmpty()) { if (c != null) c.text("Noch ist nichts an. Links stehen alle Module nach Themen", 2, y + 2, DIM); return y + 12; }
        return spalte > 0 ? y + CARDH : Math.max(1, y - STEP + CARDH);
    }

    /** Die drei Wege, für die man das Menü sonst noch öffnet */
    private void schnell(Canvas c) {
        boolean punkte = o.game.world && m.points.available.getAsBoolean(), welt = o.game.eigeneWelt() != null;
        kachel(c, 0, PFEILE, "HUD anordnen", "Verschieben", "Elemente verschieben, sie rasten aneinander ein", () -> edit(true));
        kachel(c, 1, FAHNE, "Wegpunkte", punkte ? "Verwalten" : "Geht hier nicht", "Punkte setzen, ändern und löschen", punkte ? () -> open(new Punkteseite(o, this, null)) : null);
        kachel(c, 2, LEUTE, "Für Freunde", welt ? "Welt öffnen" : "Eigene Welt nötig", "Freunde spielen in deiner Welt mit, auch übers Internet", welt ? () -> open(new Freundeseite(o, this)) : null);
    }

    private void kachel(Canvas c, int i, String bild, String titel, String zeile, String tipp, Runnable r) {
        int x = i * 103; add(TILE, x, 0, CARDW, CARDH, "Knopf " + titel, tipp, false, r);
        c.icon(bild, x + 8, 11, r == null ? DIM : ACCENT); c.text(titel, x + 23, 7, r == null ? DIM : 0xFFFFFF); c.text(zeile, x + 23, 19, DIM);
        fits(titel, CARDW - 26); fits(zeile, CARDW - 26);
    }

    /** Worin die Suche sucht, auf Englisch zählen beide Sprachen */
    private static String sucht(Module x) {
        StringBuilder b = new StringBuilder();
        for (String s : new String[] {x.name, x.desc, TABS[reiter(x)], gruppe(x), x.hud() ? "Größe" : "", x.hud() ? "Hintergrund" : "", x.hud() ? "Farbe" : ""}) b.append(s).append(' ').append(Sprache.t(s)).append(' ');
        return b.toString().toLowerCase();
    }

    private void finish(Canvas c, Canvas l, List<Area> old) {
        tex.set(c); list.set(l);
        for (Area a : areas) { a.lit = a.on ? 1 : 0; for (Area b : old) if (b.kind == a.kind && b.name.equals(a.name)) { a.hot = b.hot; a.lit = b.lit; } }
    }

    private void card(Canvas c, Module x, int cx, int cy) {
        boolean ok = x.available.getAsBoolean() || o.game.found() && !o.game.world, on = x.on && ok; // ohne Welt noch nicht entscheidbar
        add(CARD, cx, cy, CARDW, CARDH, x.name, ok ? x.desc : "In dieser Version nicht verfügbar", on, ok ? () -> x.on = !x.on : null).mod = x;
        c.text(x.name, cx + 7, cy + 7, !ok ? DIM : 0xFFFFFF);
        if (ok) { // liegt über der Karte, ein Klick darauf schaltet das Modul also nicht um
            add(GEAR, cx + CARDW - 45, cy + 16, 16, 14, "Zahnrad " + x.name, "Einstellungen: " + x.name, false, () -> show(x));
            c.icon(ZAHNRAD, cx + CARDW - 41, cy + 18, 0xA8A098);
        }
        c.text(!ok ? "Geht hier nicht" : on ? "An" : "Aus", cx + 7, cy + 19, on ? ACCENT : DIM);
    }

    /** Einstellungen eines Moduls, liefert die Zahl der Zeilen. */
    private int moduleRows(Canvas c, Module x) {
        int i = 0;
        button(c, i++, "Modul", "Ein- und ausschalten", x.on ? "An" : "Aus", () -> x.on = !x.on);
        button(c, i++, "Taste", "Schaltet das Modul im Spiel um. Esc entfernt die Taste", bind == 3 ? "Taste drücken" : name(x.key), () -> bind = 3);
        if (x == m.zoom) i = zoomRows(c, i);
        if (x == m.watch) taste(c, i++, "Stoppuhr-Taste", "Klicken und dann die neue Taste drücken", 2, m.watchKey);
        if (x == m.emotes) taste(c, i++, "Emote-Taste", "Klicken und dann die neue Taste drücken", 4, m.emoteKey);
        if (x == m.kosmetik) button(c, i++, "Umziehen", "Im Reiter Garderobe mit Figur und Bildern", "Zur Garderobe", this::garderobe);
        if (x == m.points) i = pointRows(c, i);
        if (x == m.ping) taste(c, i++, "Ping-Taste", "Zeigt Freunden auf demselben Server, wohin du schaust", 6, m.pingKey);
        if (x == m.coords) button(c, i++, "Biom", "Zeigt unter den Koordinaten das Biom", m.biome ? "An" : "Aus", () -> m.biome = !m.biome);
        if (x == m.bright) stepper(c, i++, "Helligkeit", "15 ist taghell, 2 nur etwas heller als sonst", "" + m.gamma, d -> m.gamma = Math.max(2, Math.min(15, m.gamma + d)));
        if (x == m.danger) stepper(c, i++, "Warnen ab", "So viele Herzen hast du dann noch", m.hearts == 1 ? "1 Herz" : m.hearts + " Herzen", d -> m.hearts = Math.max(1, Math.min(9, m.hearts + d)));
        i = viewRows(c, i, x);
        if (x.hud() || x == m.cross || x == m.bild.hit) {
            colors(c, i, "Nur für dieses Modul", x.rgb, n -> x.rgb = n);
            boolean own = x.rgb < 0;
            add(BUTTON, 114, i * 25 + 3, 62, 16, "Farbe wie HUD", "Nimmt die Farbe aus den Optionen", own, () -> x.rgb = -1);
            label(c, "Wie HUD", 145, i++ * 25 + 7, own);
        }
        if (!x.hud()) return i;
        stepper(c, i++, "Größe", "Gegenüber der allgemeinen HUD-Größe", x.size == 0 ? "Normal" : (x.size > 0 ? "+" : "") + x.size, d -> x.size = Math.max(1 - m.pixel(), Math.min(8, x.size + d)));
        button(c, i++, "Hintergrund", "Dunkle Fläche hinter dem Text", x.box < 0 ? "Wie HUD" : x.box == 1 ? "An" : "Aus", () -> x.box = x.box == 1 ? -1 : x.box + 1);
        button(c, i++, "Position", "Zurück an den Startplatz", "Zurücksetzen", () -> { x.x = -1; x.to = null; });
        return i;
    }

    private int viewRows(Canvas c, int i, Module x) {
        Bild b = m.bild;
        if (x == b.fire) stepper(c, i++, "Höhe", "So hoch reichen die Flammen, 100 % wäre wie in Minecraft", b.fireHeight + " %", d -> b.fireHeight = Math.max(10, Math.min(90, b.fireHeight + 10 * d)));
        if (x == b.shield) stepper(c, i++, "Höhe", "100 % wäre wie in Minecraft", b.shieldHeight + " %", d -> b.shieldHeight = Math.max(10, Math.min(90, b.shieldHeight + 10 * d)));
        if (x == b.hit) stepper(c, i++, "Stärke", "Wie stark die Farbe deckt, in Minecraft sind es 30 %", b.hitPower + " %", d -> b.hitPower = Math.max(10, Math.min(100, b.hitPower + 10 * d)));
        if (x == b.board) {
            stepper(c, i++, "Größe", "100 % ist wie in Minecraft", b.boardSize + " %", d -> b.boardSize = Math.max(50, Math.min(150, b.boardSize + 10 * d)));
            button(c, i++, "Hintergrund", "Dunkle Fläche hinter dem Scoreboard", b.boardBox ? "An" : "Aus", () -> b.boardBox = !b.boardBox);
            button(c, i++, "Zahlen", "Die roten Zahlen am rechten Rand", b.boardNumbers ? "An" : "Aus", () -> b.boardNumbers = !b.boardNumbers);
        }
        return i;
    }

    private int pointRows(Canvas c, int i) {
        button(c, i++, "Deine Punkte", "Punkte setzen, ändern und löschen", "Verwalten", () -> open(new Punkteseite(o, this, null)));
        taste(c, i++, "Neuer Punkt", "Diese Taste setzt im Spiel einen Punkt, wo du stehst", 5, m.pointKey);
        button(c, i++, "Lichtstrahl", "Ein Strahl bis in den Himmel über jedem Punkt", m.pointBeam ? "An" : "Aus", () -> m.pointBeam = !m.pointBeam);
        stepper(c, i++, "Todespunkte", "So viele bleiben je Welt, gilt ab dem nächsten Tod", m.pointDeaths == 0 ? "Keine" : "" + m.pointDeaths, d -> { m.pointDeaths = Math.max(0, Math.min(5, m.pointDeaths + d)); });
        button(c, i++, "Tode auf Servern", "Aus: Todespunkte gibt es nur in deinen eigenen Welten", m.pointServer ? "An" : "Aus", () -> m.pointServer = !m.pointServer);
        button(c, i++, "Bereiche trennen", "Punkte aus der Lobby eines Servers bleiben in der Lobby", !o.game.trennbar() ? "Hier nicht möglich" : m.pointSplit ? "An" : "Aus", () -> m.pointSplit = !m.pointSplit);
        button(c, i++, "Nether umrechnen", "Zeigt Punkte der Oberwelt auch im Nether und umgekehrt", m.pointNether ? "An" : "Aus", () -> m.pointNether = !m.pointNether);
        return i;
    }

    void colors(Canvas c, int i, String tip, int now, java.util.function.IntConsumer r) {
        row(c, i, "Farbe");
        for (int k = 0; k < Modules.COLORS.length; k++) { int n = k; add(COLOR, 299 - (Modules.COLORS.length - k) * 17, i * 25 + 3 + schub, 16, 16, "Farbe " + k, tip, now == k, () -> r.accept(n)).rgb = Modules.COLORS[k]; }
    }

    private int zoomRows(Canvas c, int i) {
        taste(c, i++, "Zoom-Taste", "Klicken und dann die neue Taste drücken", 1, m.zoomKey);
        stepper(c, i++, "Zoom-Stärke", "Beim Zoomen geht das auch mit dem Mausrad", Math.round(m.zoomFactor) + "x", d -> m.zoomFactor = Math.max(2, Math.min(10, m.zoomFactor + d)));
        return i;
    }

    private void kopf(Canvas c, int i, String s) { c.text(s, 2, i * 25 + schub + 2, DIM); schub += KOPF; }

    /** Was für alle Module gilt, und alle Tasten auf einen Blick */
    private void options(Canvas c) {
        int i = 0;
        kopf(c, i, "Auf dem Bildschirm");
        button(c, i++, "Anordnen", "Elemente verschieben, sie rasten aneinander ein", "Starten", () -> edit(true));
        stepper(c, i++, "Größe", "Einzelne Elemente änderst du beim Anordnen per Mausrad", m.hudSize == 0 ? "Auto" : m.hudSize + "x", d -> m.hudSize = Math.max(0, Math.min(8, m.hudSize + d)));
        colors(c, i++, "Gilt für HUD und Fadenkreuz", m.accent, n -> m.accent = n);
        button(c, i++, "Hintergrund", "Gilt für alle. Einzeln geht es mit dem Zahnrad eines Moduls", m.background ? "An" : "Aus", () -> { m.background = !m.background; if (!m.background) for (Module x : m.all) if (x.box == 1) x.box = -1; });
        button(c, i++, "Positionen", "Alle Elemente zurück an ihren Startplatz", "Zurücksetzen", () -> { for (Module x : m.all) { x.x = -1; x.size = 0; x.to = null; } });
        kopf(c, i, "Tasten");
        taste(c, i++, "Zoom-Taste", "Klicken und dann die neue Taste drücken", 1, m.zoomKey);
        taste(c, i++, "Emote-Taste", "Klicken und dann die neue Taste drücken", 4, m.emoteKey);
        taste(c, i++, "Neuer Punkt", "Diese Taste setzt im Spiel einen Punkt, wo du stehst", 5, m.pointKey);
        taste(c, i++, "Ping-Taste", "Zeigt Freunden auf demselben Server, wohin du schaust", 6, m.pingKey);
        taste(c, i, "Stoppuhr-Taste", "Klicken und dann die neue Taste drücken", 2, m.watchKey);
    }

    private void taste(Canvas c, int i, String titel, String tipp, int nr, int jetzt) { button(c, i, titel, tipp, bind == nr ? "Taste drücken" : name(jetzt), () -> bind = nr); }

    /** Merkt für die Tests, was nicht passt. */
    void fits(String s, int room) { if (Canvas.width(s) > room) wide.add(s + " " + Canvas.width(s) + ">" + room); }

    void row(Canvas c, int i, String title) { fits(title, 186); add(ROW, 0, i * 25 + schub, LW, 22, title, "", false, null); c.text(title, 9, i * 25 + 7 + schub, 0xFFFFFF); }

    void button(Canvas c, int i, String title, String tip, String label, Runnable r) {
        row(c, i, title);
        boolean on = label.equals("An"); fits(label, 98);
        add(BUTTON, 199, i * 25 + 3 + schub, 102, 16, title, tip, on, r);
        label(c, label, 250, i * 25 + 7 + schub, on);
    }

    static void label(Canvas c, String s, int x, int y, boolean on) { if (on) c.plain(s, x - Canvas.width(s) / 2, y, INK); else c.center(s, x, y, 0xFFFFFF); }

    void stepper(Canvas c, int i, String title, String tip, String label, java.util.function.IntConsumer r) {
        row(c, i, title); fits(label, 60);
        for (int d = -1; d <= 1; d += 2) {
            int n = d, x = d < 0 ? 199 : 281;
            add(BUTTON, x, i * 25 + 3 + schub, 20, 16, title + (d < 0 ? " -" : " +"), tip, false, () -> r.accept(n));
            c.center(d < 0 ? "-" : "+", x + 10, i * 25 + 7 + schub, 0xFFFFFF);
        }
        c.center(label, 250, i * 25 + 7 + schub, 0xFFFFFF);
    }

    private static String name(int k) {
        if (k > 32 && k < 128) return Sprache.roh(String.valueOf((char) k));
        if (k >= 290 && k <= 301) return "F" + (k - 289);
        switch (k) { case 0: return "Keine"; case 32: return "Leertaste"; case 258: return "Tab"; case 340: return "Links-Shift"; case 341: return "Links-Strg"; case 342: return "Links-Alt"; case 345: return "Rechts-Strg"; case 346: return "Rechts-Alt"; default: return "Taste " + k; }
    }

    // ---- HUD anordnen ----

    private void editor(Gl gl) {
        Module over = drag != null ? drag : at();
        for (Module mod : m.all) {
            if (!mod.visible()) continue;
            if (mod == drag) m.drag(mod, o.p.mx - dragX, o.p.my - dragY);
            int t = m.pixel(); float a = mod == over || over != null && over.docked() && mod == over.to ? 1 : .4f;
            gl.draw(white, mod.px, mod.py, mod.pw, t, a); gl.draw(white, mod.px, mod.py + mod.ph - t, mod.pw, t, a);
            gl.draw(white, mod.px, mod.py + t, t, mod.ph - 2 * t, a); gl.draw(white, mod.px + mod.pw - t, mod.py + t, t, mod.ph - 2 * t, a);
        }
        if (hint.w == 0) {
            String s = "Ziehen verschiebt, Mausrad ändert die Größe, Rechtsklick öffnet Einstellungen, Rechts-Shift ist fertig";
            Canvas c = new Canvas(Canvas.width(s) + 12, 17);
            c.text(s, 6, 5, 0xFFFFFF);
            hint.set(c);
        }
        int s = Math.max(1, Math.min(m.pixel(), o.w() / hint.w));
        int x = (o.w() - hint.w * s) / 2, y = (o.h() - hint.h * s) / 2;
        gl.round(x, y, hint.w * s, hint.h * s, 5 * s, 0, PANEL1, PANEL2, fade());
        gl.draw(hint, x, y, hint.w * s, hint.h * s, fade());
    }

    private Module at() {
        for (int i = m.all.size() - 1; i >= 0; i--) {
            Module mod = m.all.get(i);
            if (mod.visible() && o.p.mx >= mod.px && o.p.my >= mod.py && o.p.mx < mod.px + mod.pw && o.p.my < mod.py + mod.ph) return mod;
        }
        return null;
    }

    // ---- Eingabe ----

    void button(int b, boolean on) {
        if (b == 1 && on) { // Rechtsklick auf eine Karte oder auf ein Element beim Anordnen
            if (edit) { Module x = at(); if (x != null) { edit(false); show(x); } return; }
            point();
            if (hover >= 0 && areas.get(hover).right != null) { dirty = true; areas.get(hover).right.run(); }
            else if (hover >= 0 && areas.get(hover).mod != null && areas.get(hover).run != null) show(areas.get(hover).mod);
        }
        if (b != 0) return;
        Seite p = page();
        if (p != null) p.maus(on, Math.floorDiv((int) o.p.mx - left(), scale()), Math.floorDiv((int) o.p.my - top(), scale()));
        if (edit) { drag = on ? at() : null; if (drag != null) { dragX = o.p.mx - drag.px; dragY = o.p.my - drag.py; } }
        else if (on) {
            point(); // die Maus kann sich seit dem letzten Bild bewegt haben
            if (hover < 0 || areas.get(hover).run == null) return;
            bind = 0; dirty = true; areas.get(hover).run.run();
        }
    }

    void scroll(double d) {
        if (!edit) { scrollTo = Math.max(0, Math.min(listH - vh, scrollTo - Math.signum(d) * STEP)); return; }
        Module mod = at();
        if (mod != null) mod.size = Math.max(1 - m.pixel(), Math.min(8, mod.size + (d > 0 ? 1 : -1)));
    }

    /** true = Taste wurde verbraucht, als neue Belegung oder zum Suchen. */
    boolean key(int k, int ch) {
        if (bind != 0) {
            if (k > 0 && k != 256 && k != 344) { if (bind == 1) m.zoomKey = k; else if (bind == 2) m.watchKey = k; else if (bind == 4) m.emoteKey = k; else if (bind == 5) m.pointKey = k; else if (bind == 6) m.pingKey = k; else set.key = k; }
            else if (k == 256 && bind == 3) set.key = 0;
            else if (k == 256 && bind == 5) m.pointKey = 0;
            else if (k == 256 && bind == 6) m.pingKey = 0;
            bind = 0; dirty = true; return true;
        }
        else if (edit) return false;
        else if (page() != null && page().taste(k, ch)) { dirty = true; return true; }
        else if (page != null) { if (k != 256) return false; if (page.davor() == null) show(null); else open(page.davor()); }
        else if (set != null && k == 256) show(null);
        else if (set != null) return false;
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
        for (String s : wide) b.append(s).append(", ");
        for (Module x : m.all) { if (Canvas.width(x.name) > CARDW - 14) b.append(x.name).append(", "); if (Canvas.width(x.desc) > LW) b.append(x.desc).append(", "); }
        if (Canvas.width(TIPP) > LW) b.append(TIPP).append(", ");
        for (Area a : areas) if (Canvas.width(a.tip) > LW) b.append(a.tip).append(", ");
        return b.toString();
    }

    String kleider() { return wardrobe.state(); }

    /** Für die Tests: Mitte einer Fläche in Bildschirmpixeln. */
    double[] find(String name) {
        for (Area a : areas) if (a.name.equals(name) && a.kind != ROW) return new double[] {left() + (a.x + a.w / 2 + (a.inList() ? vx : 0)) * scale(), top() + (a.y + a.h / 2 + (a.inList() ? vy - scrollTo : 0)) * scale()};
        return null;
    }
}
