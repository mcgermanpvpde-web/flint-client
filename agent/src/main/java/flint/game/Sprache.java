package flint.game;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Im Code stehen die deutschen Texte. Auf Englisch übersetzt Canvas alles, was es malt und misst, nach flint/en.txt. Die Sprache bestimmt der Launcher. */
final class Sprache {
    /** Davor steht ein Text des Spielers, zum Beispiel der Name eines Punkts. Der bleibt, wie er ist. */
    static final char ROH = '\u0001';
    private static final Map<String, String> EN = new HashMap<>();

    private Sprache() { }

    static {
        if ("en".equals(System.getProperty("flint.sprache"))) try (InputStream in = flint.Hooks.resource("flint/en.txt")) {
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String z; (z = r.readLine()) != null; ) { int i = z.indexOf(" => "); if (i > 0 && z.charAt(0) != '#') EN.put(z.substring(0, i).trim(), z.substring(i + 4).trim()); }
        } catch (IOException | RuntimeException e) { System.err.println("[Flint] Englisch fehlt: " + e); }
    }

    static boolean englisch() { return !EN.isEmpty(); }

    static String roh(String s) { return ROH + s; }

    /** Ganze Texte, sonst "Wort: Wert", "3 Wörter" und "Wort 3" in ihren Teilen. Leerzeichen am Rand bleiben. */
    static String t(String s) {
        if (s.indexOf(ROH) >= 0) return s.replace(String.valueOf(ROH), "");
        if (EN.isEmpty() || s.isEmpty()) return s;
        String k = s.trim(), r = EN.get(k);
        if (r == null) r = teile(k);
        if (r == null) return s;
        int a = s.indexOf(k); return s.substring(0, a) + r + s.substring(a + k.length());
    }

    private static String teile(String s) {
        int i = s.indexOf('\n');
        if (i >= 0) return t(s.substring(0, i)) + "\n" + t(s.substring(i + 1));
        i = s.indexOf(": ");
        if (i > 0) { String a = s.substring(0, i), b = s.substring(i + 2), x = EN.get(b); return t(a) + ": " + (x == null ? b : x); }
        i = s.indexOf(' ');
        if (i > 0 && zahl(s.substring(0, i))) return s.substring(0, i + 1) + t(s.substring(i + 1));
        i = s.lastIndexOf(' ');
        return i > 0 && zahl(s.substring(i + 1)) ? t(s.substring(0, i)) + s.substring(i) : null;
    }

    private static boolean zahl(String s) { for (int i = 0; i < s.length(); i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false; return !s.isEmpty(); }
}
