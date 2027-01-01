package flint.game;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Eine Datei aus Zeilen "name=wert", die Launcher und Spiel beide schreiben. Geändert wird nur, was man nennt. Alles andere bleibt stehen, auch was diese Fassung nicht kennt. */
final class Zettel {
    private Zettel() { }

    static List<String> lies(Path file) throws IOException {
        List<String> l = new ArrayList<>();
        if (Files.exists(file)) for (String s : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\\r?\\n")) if (!s.isEmpty()) l.add(s);
        return l;
    }

    /** Der Wert oder leer. Getrennt wird am ersten Gleichheitszeichen. */
    static String wert(List<String> zeilen, String name) { String r = ""; for (String l : zeilen) if (l.startsWith(name + "=")) r = l.substring(name.length() + 1).trim(); return r; }

    static List<String> mit(List<String> zeilen, Map<String, String> neu) {
        List<String> r = new ArrayList<>();
        for (String l : zeilen) { int i = l.indexOf('='); if (i < 0 || !neu.containsKey(l.substring(0, i))) r.add(l); }
        for (Map.Entry<String, String> e : neu.entrySet()) r.add(e.getKey() + "=" + e.getValue());
        return r;
    }

    static void setze(Path file, Map<String, String> neu) throws IOException {
        StringBuilder b = new StringBuilder(); for (String l : mit(lies(file), neu)) b.append(l).append('\n');
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, b.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
