package flint.game;

import java.util.function.Predicate;

/** Ein Textfeld im Menü. Gleich nach dem Klick ist alles ausgewählt, das erste Zeichen ersetzt es. */
final class Eingabe {
    String text = "";
    boolean an;
    private boolean alles;

    void rein(String s) { an = true; text = s; alles = !s.isEmpty(); }

    /** darf entscheidet über den Text, wie er mit dem neuen Zeichen wäre. */
    void tippe(Overlay o, int k, int ch, Predicate<String> darf) {
        if (k == 259) text = alles || text.isEmpty() ? "" : text.substring(0, text.length() - 1);
        else if (ch >= 32 && ch < 256 && ch != 127) {
            String neu = (alles ? "" : text) + (o.down(340) || o.down(344) ? ch == 'ß' ? '?' : Character.toUpperCase((char) ch) : (char) ch);
            if (!darf.test(neu)) return;
            text = neu;
        }
        else return;
        alles = false;
    }

    /** wert steht da, solange niemand tippt, leer blass, wenn es keinen gibt. Liefert, was zu sehen ist. */
    String male(Canvas c, int x, int y, boolean an, String wert, String leer) {
        String s = an ? Sprache.roh(alles ? text : text + "_") : wert.isEmpty() ? leer : Sprache.roh(wert);
        if (an && alles) c.rect(x + 4, y + 3, Canvas.width(s) + 2, 10, 0x80F2762E);
        c.text(s, x + 5, y + 4, an || !wert.isEmpty() ? 0xFFFFFF : Menu.DIM);
        return s;
    }
}
