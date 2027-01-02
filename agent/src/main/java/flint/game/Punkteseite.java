package flint.game;

import java.util.List;

/** Die Wegpunkte im Menü: alle Punkte dieser Welt oder ein einzelner zum Ändern. */
final class Punkteseite extends Menu.Seite {
    private static final int KEINS = 0, NAME = 1; // danach x, y, z
    private static final String LEER = "Noch keine Punkte. Wo du stirbst, entsteht einer";
    private final Overlay o;
    private final Menu menu;
    private final Wegpunkte w;
    /** Dieser Punkt wird geändert, null = die Liste */
    private Wegpunkte.Punkt p;
    private int feld;
    private final Eingabe e = new Eingabe();
    private long next, sagtBis;
    /** Antwort auf Kopieren und Einfügen */
    private String sagt = "";

    Punkteseite(Overlay o, Menu menu, Wegpunkte.Punkt p) { this.o = o; this.menu = menu; this.p = p; w = o.punkte; }

    @Override Menu.Seite davor() { return p == null ? null : new Punkteseite(o, menu, null); }

    @Override String titel() { return p == null ? "Wegpunkte" : kurz(Wegpunkte.roh(p), 120); }

    @Override String zeile() {
        if (p == null) return kurz(w.weltName(), 200) + (w.dim == null ? "" : ", " + Wegpunkte.ort(w.dim));
        String d = w.weit(p);
        if (!w.da(p)) return "Liegt in einem anderen Bereich dieses Servers";
        return Wegpunkte.ort(p.dim) + (d.isEmpty() ? "" : ", " + d + " " + Sprache.t("entfernt"));
    }

    private void sage(String s) { sagt = s; sagtBis = System.currentTimeMillis() + 4000; menu.neu(); }

    @Override String sagt() { return System.currentTimeMillis() < sagtBis ? sagt : ""; }

    @Override String tipp() { return feld != KEINS ? "Enter übernimmt, Esc verwirft" : p != null ? "Esc führt zurück zur Liste" : "Nur du siehst diese Punkte"; }

    @Override int hoechstens() { return (p == null ? w.hier().size() + 5 : 7) * 25; }

    @Override int bauen(Canvas fest, Canvas c) {
        if (p != null) { Wegpunkte.Punkt q = w.finde(p); if (q != null) { p = q; return einer(c) * 25; } p = null; feld = KEINS; } // inzwischen erreicht oder woanders gelöscht
        int i = 0;
        if (!o.mods.points.on) menu.button(c, i++, "Die Anzeige ist aus", "Schaltet das Modul Wegpunkte ein", "Einschalten", () -> { o.mods.points.on = true; o.mods.save(); });
        menu.button(c, i++, "Neuer Punkt", "Setzt einen Punkt genau hier", "Hier setzen", () -> { Wegpunkte.Punkt n = w.setze(); if (n != null) menu.open(new Punkteseite(o, menu, n)); });
        menu.button(c, i++, "Punkt von Freunden", "Erst den geteilten Text im Chat oder in Discord kopieren", "Einfügen", () -> { Wegpunkte.Punkt n = w.einfuegen(o.p.paste()); if (n == null) sage("In der Zwischenablage steht kein Wegpunkt"); else { Punkteseite s = new Punkteseite(o, menu, n); menu.open(s); s.sage("Eingefügt"); } });
        if (w.weg != null) menu.button(c, i++, kurz(Wegpunkte.roh(w.weg), 110) + " " + Sprache.t("gelöscht"), "Holt den gelöschten Punkt zurück", "Rückgängig", w::zurueck);
        List<Wegpunkte.Punkt> l = w.hier();
        if (l.isEmpty()) { c.text(LEER, 9, i * 25 + 7, Menu.DIM); menu.fits(LEER, Menu.LW - 9); return ++i * 25; }
        for (Wegpunkte.Punkt q : l) {
            int y = i++ * 25; String d = w.weit(q), name = Wegpunkte.name(q); boolean da = w.da(q); if (!da) d = "woanders"; else if (d.isEmpty()) d = kurz(Wegpunkte.ort(q.dim), 60);
            menu.add(Menu.ROW, 0, y, Menu.LW, 22, name, "", false, null);
            c.rect(9, y + 7, 8, 8, 0xFF000000 | Modules.COLORS[q.rgb]); c.frame(8, y + 6, 10, 10, 0x60000000);
            c.text(kurz(Sprache.roh(name), 190 - Canvas.width(d) - 28), 23, y + 7, q.an && da ? 0xFFFFFF : Menu.DIM); c.text(d, 192 - Canvas.width(d), y + 7, Menu.DIM);
            menu.add(Menu.BUTTON, 199, y + 3, 34, 16, "Zeigen " + name, q.an ? "Blendet den Punkt aus" : "Zeigt den Punkt in der Welt", q.an, () -> w.aendere(q, z -> z.an = !z.an)); Menu.label(c, q.an ? "An" : "Aus", 216, y + 7, q.an);
            menu.add(Menu.BUTTON, 237, y + 3, 64, 16, "Ändern " + name, q.x + " " + q.y + " " + q.z + ", " + Wegpunkte.ort(q.dim), false, () -> menu.open(new Punkteseite(o, menu, q))); c.center("Ändern", 269, y + 7, 0xFFFFFF);
        }
        return i * 25 - 3;
    }

    private int einer(Canvas c) {
        menu.row(c, 0, "Name"); feld(c, NAME, 120, 3, 181, "Name", p.name, p.tod ? Wegpunkte.name(p) : "");
        menu.row(c, 1, "Koordinaten");
        for (int i = 0; i < 3; i++) feld(c, 2 + i, 120 + i * 62, 28, 57, "xyz".substring(i, i + 1), "" + wert(i), "");
        menu.colors(c, 2, "Farbe der Markierung und des Strahls", p.rgb, n -> w.aendere(p, q -> q.rgb = n));
        menu.button(c, 3, "Anzeigen", "Zeigt den Punkt in der Welt", p.an ? "An" : "Aus", () -> w.aendere(p, q -> q.an = !q.an));
        menu.button(c, 4, "Verschieben", "Setzt den Punkt dahin, wo du gerade stehst", "Hierher", () -> { double[] at = o.game.position(); if (at != null && w.dim != null && w.welt != null) w.umzug(p, q -> { q.x = (int) Math.floor(at[0]); q.y = (int) Math.floor(at[1] + .01); q.z = (int) Math.floor(at[2]); q.dim = w.dim; }); });
        menu.button(c, 5, "Teilen", "Als Text, den Freunde bei sich einfügen können", "Kopieren", () -> { o.p.copy(Wegpunkte.text(p)); sage("Kopiert. Füge es mit Strg+V im Chat oder in Discord ein"); });
        menu.button(c, 6, "Entfernen", "Lässt sich danach in der Liste rückgängig machen", "Löschen", () -> { w.loesche(p); menu.open(new Punkteseite(o, menu, null)); });
        return 7;
    }

    private int wert(int achse) { return achse == 0 ? p.x : achse == 1 ? p.y : p.z; }

    private void feld(Canvas c, int f, int x, int y, int b, String name, String wert, String leer) {
        boolean an = feld == f;
        menu.add(Menu.FIELD, x, y, b, 16, "Feld " + name, f == NAME ? "Klicken und tippen" : "Klicken und die Zahl tippen", an, () -> rein(f));
        menu.fits(e.male(c, x, y, an, wert, leer), b - 6);
    }

    private void rein(int f) { Wegpunkte.Punkt q = w.finde(p); if (q != null) p = q; feld = f; e.rein(f == NAME ? p.name : "" + wert(f - 2)); } // der Klick hat das alte Feld gerade erst übernommen

    /** Übernimmt, was im Feld steht. Unsinn lässt den alten Wert stehen. */
    private void fertig() {
        int f = feld; String t = e.text.trim();
        feld = KEINS;
        if (f == KEINS || p == null) return;
        if (f == NAME) { if (!t.isEmpty() || p.tod) w.aendere(p, q -> q.name = t); return; }
        try {
            int n = Integer.parseInt(t);
            if (Math.abs((long) n) <= Wegpunkte.WEITESTE) w.aendere(p, q -> { if (f == 2) q.x = n; else if (f == 3) q.y = n; else q.z = n; });
        } catch (NumberFormatException x) { }
    }

    @Override boolean taste(int k, int ch) {
        if (feld == KEINS) return false;
        if (k == 256) feld = KEINS;
        else if (k == 257 || k == 335) fertig();
        else if (k == 258) { int f = feld % 4 + 1; fertig(); rein(f); return true; }
        else e.tippe(o, k, ch, t -> feld == NAME ? t.length() <= Wegpunkte.NAME && Canvas.width(t) < 166 : t.matches("-?[0-9]{0,8}"));
        return true; // auch Rechts-Shift gehört beim Tippen zum Großbuchstaben
    }

    @Override void maus(boolean an, int x, int y) { if (an) fertig(); }

    @Override void zu() { fertig(); }

    /** Die Entfernungen laufen mit. */
    @Override void rest(Gl gl, int x, int y, int u, float f) { long n = System.currentTimeMillis(); if (n >= next) { next = n + 500; menu.neu(); } }

    static String kurz(String s, int room) {
        if (Canvas.width(s) <= room) return s;
        s = Sprache.t(s);
        while (!s.isEmpty() && Canvas.width(Sprache.roh(s + "..")) > room) s = s.substring(0, s.length() - 1);
        return Sprache.roh(s + "..");
    }
}
