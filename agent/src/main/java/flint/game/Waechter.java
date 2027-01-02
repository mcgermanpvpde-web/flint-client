package flint.game;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Schaut nebenher nach, wann sich Flints Dateien zuletzt geändert haben. Beim Zeichnen nachzusehen ließe das Bild stocken, erst recht auf einer langsamen Festplatte. */
final class Waechter {
    private static final Map<Path, Long> ZEITEN = new ConcurrentHashMap<>();
    private static Thread thread;

    private Waechter() { }

    /** Änderungszeit in Millisekunden, 0 = fehlt. Nur die erste Frage nach einer Datei schaut selbst nach. */
    static long zeit(Path p) {
        Long t = ZEITEN.get(p);
        if (t != null) return t;
        merke(p, t = nach(p, 0));
        if (thread == null) { thread = new Thread(Waechter::runden, "Flint-Dateien"); thread.setDaemon(true); thread.start(); }
        return t;
    }

    /** Nach eigenem Schreiben, sonst läse Flint seine Datei gleich noch einmal. */
    static void merke(Path p, long t) { ZEITEN.put(p, t); }

    private static long nach(Path p, long sonst) { try { return Files.exists(p) ? Files.getLastModifiedTime(p).toMillis() : 0; } catch (IOException e) { return sonst; } }

    private static void runden() {
        try { while (true) { Thread.sleep(300); ZEITEN.replaceAll((p, t) -> nach(p, t)); } } catch (InterruptedException e) { }
    }
}
