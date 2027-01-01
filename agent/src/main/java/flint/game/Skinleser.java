package flint.game;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import javax.imageio.ImageIO;

/** Der eigene Skin für die Figuren im Menü: aus der Textur, mit der das Spiel einen gerade zeichnet, sonst aus der Datei des Launchers, sonst die gemalte Standardfigur. */
final class Skinleser {
    private final Overlay o;
    private final Path dir;
    private Figur.Skin skin;
    private int id = -1, jetzt;
    private boolean neu = true;
    String woher = "-";

    Skinleser(Overlay o, String dir) { this.o = o; this.dir = Paths.get(dir); }

    /** Beim nächsten Mal neu lesen: das Menü geht auf, oder der Launcher hat den Skin getauscht. Die Nummer der Textur bleibt dabei gleich. */
    void neu() { neu = true; }

    /** Vor gl.begin(): Minecraft lädt den Skin vielleicht erst auf diese Frage hin und stellt dabei OpenGL um. Dann wären die nächsten Texte zerhackt. */
    void tick() { jetzt = o.game.world ? o.game.skinTexture(true) : 0; }

    /** Nur zwischen gl.begin() und gl.end(). */
    Figur.Skin skin(Gl gl) {
        int t = jetzt;
        if (!neu && t == id && skin != null) return skin;
        neu = false; id = t; skin = null;
        int[] mass = new int[2], px = t == 0 ? null : gl.read(t, mass);
        if (px != null) { skin = Figur.skin(px, mass[0], mass[1], o.game.slim()); woher = "spiel " + t; }
        if (skin == null) try {
            Path p = dir.resolve("skin.png");
            BufferedImage b = Files.exists(p) ? ImageIO.read(p.toFile()) : null;
            if (b != null) { skin = Figur.skin(b.getRGB(0, 0, b.getWidth(), b.getHeight(), null, 0, b.getWidth()), b.getWidth(), b.getHeight(), Files.exists(dir.resolve("skin-schmal"))); woher = "datei"; }
        } catch (IOException | RuntimeException e) { } // beschädigt
        if (skin == null) { skin = Figur.standard(); woher = "standard"; }
        return skin;
    }
}
