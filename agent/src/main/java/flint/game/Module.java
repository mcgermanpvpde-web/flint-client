package flint.game;

import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

final class Module {
    /** Startplätze: Ecken werden von selbst gestapelt, damit nichts überlappt. */
    static final int LO = 0, RO = 1, LU = 2, RU = 3, OBEN = 4;
    final String id, name, desc, sample;
    /** HUD-Text, null = gerade nichts anzuzeigen. "links|rechts" setzt den zweiten Teil in eine rechte Spalte. Selbst null bei Modulen ohne HUD. */
    final Supplier<String> text;
    final BooleanSupplier available;
    /** Reiter im Menü, siehe Menu.TABS */
    final int home, tab;
    boolean on;
    Function<String, Canvas> paint;
    /** Folgt der Kamera oder den Tasten und wird deshalb in jedem Frame geprüft. */
    boolean live;
    /** Verschoben: Position als Anteil des freien Platzes, passt so bei jeder Auflösung. x &lt; 0 = Startplatz. */
    float x = -1, y;
    /** Größe in Pixelstufen gegenüber der allgemeinen HUD-Größe */
    int size;
    /** Zuletzt gezeichnete Fläche */
    int px, py, pw, ph;
    Gl.Tex tex;
    String shown;

    Module(int tab, String id, String name, String desc, boolean on, int home, String sample, Supplier<String> text, BooleanSupplier available) {
        this.tab = tab; this.id = id; this.name = name; this.desc = desc; this.on = on; this.home = home; this.sample = sample; this.text = text; this.available = available;
    }

    boolean hud() { return sample != null; }

    boolean visible() { return on && hud() && pw > 0; }
}
