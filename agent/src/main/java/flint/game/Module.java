package flint.game;

import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class Module {
    /** Startplätze: Ecken werden von selbst gestapelt, damit nichts überlappt. */
    static final int LO = 0, RO = 1, LU = 2, RU = 3, OBEN = 4;
    final String id, name, desc, sample;
    /** HUD-Text, null = gerade nichts anzuzeigen. "links|rechts" setzt den zweiten Teil in eine rechte Spalte. Selbst null bei Modulen ohne HUD. */
    final Supplier<String> text;
    final BooleanSupplier available;
    /** Reiter im Menü, siehe Menu.reiter und Menu.gruppe */
    final int home, tab;
    boolean on;
    BiFunction<Module, String, Canvas> paint;
    /** Taste zum Umschalten, 0 = keine */
    int key;
    /** Eigene Farbe (Stelle in Modules.COLORS) und Hintergrund (0 = aus, 1 = an), -1 = wie allgemein eingestellt */
    int rgb = -1, box = -1;
    /** Verschoben: Position als Anteil des freien Platzes, passt so bei jeder Auflösung. x &lt; 0 = Startplatz. */
    float x = -1, y;
    /** Eingerastet an diesem Element und folgt ihm, null = frei. ax, ay = Kante dort (0 oder 1), bx, by = Kante hier, ox, oy = Abstand in Schriftpixeln */
    Module to;
    float ax, bx, ox, ay, by, oy;
    /** Größe in Pixelstufen gegenüber der allgemeinen HUD-Größe */
    int size;
    /** Zuletzt gezeichnete Fläche */
    int px, py, pw, ph;
    boolean seen, placed;
    Gl.Tex tex;
    String shown;
    /** In welcher Runde der Text zuletzt geprüft wurde */
    long runde;

    Module(int tab, String id, String name, String desc, boolean on, int home, String sample, Supplier<String> text, BooleanSupplier available) {
        this.tab = tab; this.id = id; this.name = name; this.desc = desc; this.on = on; this.home = home; this.sample = sample; this.text = text; this.available = available;
    }

    boolean hud() { return sample != null; }

    boolean visible() { return on && hud() && seen; }

    boolean docked() { return to != null && to.on; }

    /** Hängt direkt oder über andere an m. */
    boolean hangsOn(Module m) { for (Module t = to; t != null; t = t.to) if (t == m) return true; return false; }
}
