package flint.game;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import javax.imageio.ImageIO;
import org.lwjgl.opengl.GL11;

/** Fernsteuerung für automatische Tests über Dateien im Ordner aus -Dflint.dev=ORDNER: liest cmd.txt, schreibt out.txt und PNGs. */
final class Dev implements Runnable {
    private final Overlay o;
    private final Path dir = Paths.get(System.getProperty("flint.dev"));
    private final ArrayDeque<String> todo = new ArrayDeque<>();
    private long since, wait, poll, frames, t0 = System.nanoTime();
    private boolean announced;

    Dev(Overlay o) { this.o = o; }

    private int[] ecken;
    /** Je Bild die wirkliche Vergrößerung aus der Matrix des Spiels, null = misst gerade nicht */
    private StringBuilder zoom;

    /** Der oberste feste Block neben dem Spieler */
    private int[] boden(int dx, int dz) {
        double[] p = o.game.position(); int x = (int) Math.floor(p[0]) + dx, z = (int) Math.floor(p[2]) + dz, y = (int) Math.floor(p[1]) + 4;
        while (y > p[1] - 20 && !Boolean.FALSE.equals(o.game.free(x + .5, y + .3, z + .5, .2, .3))) y--;
        return new int[] {x, y, z};
    }

    /** Liegen die Kanten genau auf dem Block, stimmt die Rechnung von Blick. */
    private void kanten() {
        Gl.Tex t = o.gl.new Tex(); Canvas c = new Canvas(1, 1); c.px[0] = 0xFFFFFFFF;
        o.gl.begin(); t.set(c);
        for (int e = 0; e < 12; e++) for (int i = 0; i <= 24; i++) {
            double[] q = new double[3]; int a = e / 4; q[a] = i / 24d; q[(a + 1) % 3] = e & 1; q[(a + 2) % 3] = e >> 1 & 1;
            double[] p = o.punkte.blick.punkt(ecken[0] + q[0], ecken[1] + q[1], ecken[2] + q[2], o.w(), o.h());
            if (p != null) o.gl.tint(t, Math.round(p[0]), Math.round(p[1]), 2, 2, 0xFF2020, 1);
        }
        o.gl.end(); GL11.glDeleteTextures(t.id);
    }

    @Override public void run() {
        frames++;
        if (zoom != null) zoom.append(String.format(java.util.Locale.ROOT, " %.4f", o.punkte.blick.zoom));
        if (ecken != null && o.gl != null && o.punkte.blick.auge() != null) kanten();
        long now = System.currentTimeMillis();
        try {
            if (!announced) { announced = true; if (!(o.p instanceof Glfw || o.p instanceof Sdl)) java.awt.EventQueue.invokeLater(() -> { for (java.awt.Frame f : java.awt.Frame.getFrames()) f.setLocation(-4000, -4000); }); /* bis 1.5 steckt das Spiel in einem AWT-Fenster */ Input.focus(o); Files.createDirectories(dir); out("ready " + GL11.glGetString(GL11.GL_VERSION)); }
            if (now >= poll) { poll = now + 100; Path c = dir.resolve("cmd.txt"); if (Files.exists(c)) { todo.addAll(Files.readAllLines(c)); Files.delete(c); } }
            while (now >= wait && !todo.isEmpty()) {
                String[] c = todo.peek().trim().split(" ");
                if (c[0].equals("until")) { // until screen|world MAX_MS
                    if (since == 0) since = now;
                    boolean ok = c[1].equals("world") ? o.game.world && o.game.screen == null : o.game.screen != null && !loading();
                    if (!ok && now - since < Long.parseLong(c[2])) return;
                    out((ok ? "ok " : "ZEIT UM ") + c[1] + " " + (now - since) + " ms"); since = 0;
                }
                todo.poll(); step(c);
            }
        } catch (Throwable t) { try { out("error " + t); } catch (Exception e) { t.printStackTrace(); } todo.clear(); }
    }

    private void out(String s) throws Exception { Files.write(dir.resolve("out.txt"), (s + "\n").getBytes("UTF-8"), java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND); }

    private void step(String[] c) throws Exception {
        switch (c[0]) {
            case "": case "until": break;
            case "wait": wait = System.currentTimeMillis() + Long.parseLong(c[1]); break;
            case "menu": o.toggleMenu(true); break;
            case "close": o.toggleMenu(false); break;
            case "edit": o.menu.edit(true); break;
            case "all": for (Module m : o.mods.all) m.on = true; break;
            case "nichts": for (Module m : o.mods.all) m.on = false; break;
            case "standard": for (Module m : new Modules(o, o.game, null).all) for (Module x : o.mods.all) if (x.id.equals(m.id)) x.on = m.on; break; // null: Ordner ohne gespeicherte Einstellungen
            case "down": case "up": o.button(0, c[0].equals("down")); break;
            case "fass": for (Module m : o.mods.all) if (m.id.equals(c[1])) Input.point(o, (m.px + m.pw / 2d) / o.w(), (m.py + m.ph / 2d) / o.h()); o.button(0, true); break; // Element beim Anordnen greifen
            case "lage": for (Module m : o.mods.all) if (m.visible()) out(String.format(java.util.Locale.ROOT, "lage %s %d %d %d %d %s", m.id, m.px, m.py, m.pw, m.ph, m.docked() ? "an " + m.to.id : "frei")); break;
            case "gespeichert": for (Module m : new Modules(o, o.game, dir.toString()).all) if (m.to != null) out("gespeichert " + m.id + " an " + m.to.id + " " + m.ax + m.bx + m.ox + " " + m.ay + m.by + m.oy); break;
            case "scroll": o.scroll(Double.parseDouble(c[1])); break;
            case "on": case "off": for (Module m : o.mods.all) if (m.id.equals(c[1])) m.on = c[0].equals("on"); break;
            case "key": o.key(Integer.parseInt(c[1]), Integer.parseInt(c[2]), 0); break; // Code, 1/0
            case "klick": case "rechts": case "zeige": { // Fläche im Menü nach ihrem Namen
                double[] p = o.menu.find(String.join(" ", java.util.Arrays.copyOfRange(c, 1, c.length)));
                if (p == null) { out("FEHLT " + String.join(" ", c)); break; }
                Input.point(o, p[0] / o.w(), p[1] / o.h()); if (!c[0].equals("zeige")) { int b = c[0].equals("rechts") ? 1 : 0; o.button(b, true); o.button(b, false); } wait = System.currentTimeMillis() + 150; break; // das Menü baut sich im nächsten Bild neu auf
            }
            case "punkt": { Wegpunkte.Punkt p = o.punkte.setze(); if (p == null || c.length < 3) break; int[] b = boden(Integer.parseInt(c[1]), Integer.parseInt(c[2])); o.punkte.aendere(p, q -> { q.x = b[0]; q.y = b[1]; q.z = b[2]; if (c.length > 3) q.name = String.join(" ", java.util.Arrays.copyOfRange(c, 3, c.length)); }); break; } // punkt DX DZ NAME: auf den Bodenblock dort, sonst hier
            case "ecken": ecken = c.length < 3 ? null : boden(Integer.parseInt(c[1]), Integer.parseInt(c[2])); if (ecken != null) out("ecken " + java.util.Arrays.toString(ecken)); break; // Kanten dieses Bodenblocks
            case "blick": o.game.set(o.game.player, "yaw", Float.parseFloat(c[1])); o.game.set(o.game.player, "pitch", Float.parseFloat(c[2])); break;
            case "schau": { // schau DYAW DPITCH: auf den Block von ecken, um so viel daneben
                double[] at = o.game.position(); double x = ecken[0] + .5 - at[0], y = ecken[1] + 1 - at[1] - 1.62, z = ecken[2] + .5 - at[2];
                o.game.set(o.game.player, "yaw", (float) Math.toDegrees(Math.atan2(-x, z)) + Float.parseFloat(c[1])); o.game.set(o.game.player, "pitch", (float) Math.toDegrees(-Math.atan2(y, Math.hypot(x, z))) + Float.parseFloat(c[2])); break;
            }
            case "zoommessen": if (zoom == null) zoom = new StringBuilder("zoom"); else { out(zoom + " haken=" + flint.Sicht.fov); zoom = null; } break; // zweimal aufrufen, braucht einen Wegpunkt
            case "neuladen": java.nio.file.Files.setLastModifiedTime(dir.resolve("wegpunkte.txt"), java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000)); break; // als hätte ein anderes Spiel geschrieben
            case "punkte": out("punkte " + o.punkte.state() + " datei=" + (Wegpunkte.pruefe().isEmpty() ? "ok" : Wegpunkte.pruefe())); break;
            case "trage": o.kosmetik.choose(Integer.parseInt(c[1]), c.length > 2 ? c[2] : ""); break;
            case "tiername": o.kosmetik.name(String.join(" ", java.util.Arrays.copyOfRange(c, 1, c.length))); break;
            case "drehe": o.game.set(o.game.player, "yaw", ((Number) o.game.field(o.game.player, "yaw")).floatValue() + Float.parseFloat(c[1])); break; // Blick um so viel Grad nach rechts
            case "sicht": o.emotes.view(Integer.parseInt(c[1])); break;
            case "befehl": { Wegpunkte.Punkt t = o.punkte.tod(); Befehl.run(o, String.join(" ", java.util.Arrays.copyOfRange(c, 1, c.length)).replace("%tod", t == null ? "~ ~ ~" : t.x + " " + t.y + " " + t.z)); break; }
            case "skin": out("skin " + o.menu.kleider()); break;
            case "garderobe": out("garderobe umhang=" + flint.Hooks.cape + " welt=" + flint.Hooks.world + " " + o.kosmetik.state() + " uuid=" + o.game.uuid()); break;
            case "hoer": o.leute.hear(java.util.Arrays.copyOfRange(c, 1, c.length)); break; // eine Zeile, als käme sie vom Vermittler
            case "eigenbild": { // legt einen Umhang hin, wie ihn der Launcher schreibt, und trägt ihn
                BufferedImage b = new BufferedImage(20, 32, BufferedImage.TYPE_INT_RGB);
                for (int y = 0; y < 32; y++) for (int x = 0; x < 20; x++) { double d = Math.hypot(x - 9.5, y - 13.5); b.setRGB(x, y, d < 7 ? d < 4 ? 0xF04040 : 0xFFFFFF : x < 2 || x > 17 || y > 29 ? 0xFFD24A : 0x2050A0 + y * 3); }
                ImageIO.write(b, "png", o.kosmetik.ownCape().toFile()); break;
            }
            case "leute": out("leute " + o.leute.state()); break;
            case "adresse": out("adresse " + Leute.oeffentlich(c.length > 1 ? c[1] : null)); break;
            case "radseite": o.emotes.scroll(1); break;
            case "emote": o.emotes.play(Integer.parseInt(c[1])); break;
            case "emotes": out("emotes geht=" + o.emotes.available() + " rad=" + o.emotes.open + " läuft=" + o.emotes.playing() + " " + o.emotes.state()); break;
            case "passt": out("zu breit: " + o.menu.tooWide()); break;
            case "tippe": for (char z : String.join(" ", java.util.Arrays.copyOfRange(c, 1, c.length)).toCharArray()) o.key(z == '<' ? 259 : z == '>' ? 257 : 0, 1, z == '<' || z == '>' ? 0 : z); break; // < löscht, > ist Enter
            case "press": Input.key(o, Integer.parseInt(c[1]), c[2].equals("1")); break; // geht den echten Weg durch die Haken
            case "mouse": Input.point(o, Double.parseDouble(c[1]), Double.parseDouble(c[2])); break;
            case "cmd": Lage.command(o, String.join(" ", java.util.Arrays.copyOfRange(c, 1, c.length)).replace("%1", "\u00a7")); break; // Befehl auf dem Server der Testwelt
            case "nutzen": Lage.use(o, c[1].equals("1")); break; // rechte Maustaste halten
            case "brett": Lage.measure(); wait = System.currentTimeMillis() + 2000; todo.addFirst("brettzeit"); break;
            case "brettzeit": out("scoreboard " + Lage.measured()); break;
            case "bild": { Bild b = o.mods.bild; int n = Integer.parseInt(c[2]); switch (c[1]) { case "feuer": b.fireHeight = n; break; case "schild": b.shieldHeight = n; break; case "farbe": b.hit.rgb = n; break; case "staerke": b.hitPower = n; break; case "groesse": b.boardSize = n; break; case "grund": b.boardBox = n == 1; break; default: b.boardNumbers = n == 1; } break; }
            case "gemerkt": { Modules x = new Modules(o, o.game, dir.toString()); Bild b = x.bild; out("gemerkt an=" + b.fire.on + b.shield.on + b.hit.on + b.board.on + " feuer=" + b.fireHeight + " schild=" + b.shieldHeight + " farbe=" + b.hit.rgb + " staerke=" + b.hitPower + " groesse=" + b.boardSize + " grund=" + b.boardBox + " zahlen=" + b.boardNumbers + " hud=" + x.background); break; }
            case "sichtstand": out("sicht feuer=" + flint.Sicht.fire + " schild=" + flint.Sicht.shield + " treffer=" + flint.Sicht.hit + "/" + o.game.hurtTexture() + " scoreboard=" + flint.Sicht.board); break;
            case "tap": { int b = c.length > 1 ? Integer.parseInt(c[1]) : 0; o.button(b, true); o.button(b, false); break; } // tap 1 = Rechtsklick
            case "click": Input.click(o, Double.parseDouble(c[1]), Double.parseDouble(c[2])); break; // GUI-Klick ins Spiel, Anteil der Fenstergröße
            case "fps": t0 = System.nanoTime(); frames = 0; break;
            case "stat": out(String.format(java.util.Locale.ROOT, "stat fps=%.0f cost_us=%.1f err=%d ns=%b world=%b screen=%s ping=%s pos=%s fov=%s gamma=%s sprint=%s sneak=%s off=%s", frames * 1e9 / (System.nanoTime() - t0), o.cost / 1000, GL11.glGetError(), o.game.found(), o.game.world, o.game.screen == null ? null : o.game.screen.getClass().getName(), o.game.ping(), java.util.Arrays.toString(o.game.position()), o.game.option("fov"), o.game.option("gamma"), o.game.pressed("sprint"), o.game.pressed("sneak"), off())); break;
            case "texts": for (Module m : o.mods.all) if (m.hud()) { String t = m.text.get(); out("text " + m.id + " = " + (t == null ? "-" : t.replace("\n", " / ")) + (m.available.getAsBoolean() ? "" : "  (nicht verfügbar)")); } break;
            case "shot": shot(c[1]); out("shot " + c[1]); break;
            case "freunde": out("freunde " + o.gastgeber.stand() + " adresse=" + o.gastgeber.adresse() + " imNetz=" + o.gastgeber.imNetz() + " gaeste=" + o.gastgeber.gaeste()); break;
            case "lan": o.game.veroeffentliche(o.game.eigeneWelt(), false, 25599); break; // wie der Knopf „Im LAN öffnen“
            case "gl": { StringBuilder b = new StringBuilder("gl"); for (int e; (e = GL11.glGetError()) != 0;) b.append(" fehler=").append(e); // was ein anderer Mod verstellt haben könnte
                for (int k : new int[] {0x8CA6, 0x8CAA, 0x0C01, 0x0C02, 0x8B8D, 0x84E0, 0x84E1, 0x8069, 0x88EB, 0x88EF, 0x8894, 0x85B5, 0x0BA0, 0x0B54, 0x0BA3, 0x0BA4, 0x0CF2, 0x0CF5, 0x0D02, 0x0D05}) b.append(' ').append(Integer.toHexString(k)).append('=').append(GL11.glGetInteger(k));
                for (int k : new int[] {0x0DE1, 0x0BE2, 0x0B71, 0x0BC0, 0x0B50, 0x0B60, 0x0C11, 0x0BF2, 0x0B90}) b.append(GL11.glIsEnabled(k) ? " +" : " -").append(Integer.toHexString(k));
                out(b.toString()); break; }
            case "quit": out("quit"); Runtime.getRuntime().halt(0); break;
            default: out("unbekannt: " + c[0]);
        }
    }

    /** Ladebildschirm ab 1.14 liegt über dem Titelbild und schluckt Klicks. */
    private boolean loading() throws Exception {
        java.lang.reflect.Field mf = Game.class.getDeclaredField("mc"); mf.setAccessible(true);
        Object mc = mf.get(o.game);
        for (Object h : new Object[] {mc, o.game.field(mc, "gui")}) if (h != null) for (java.lang.reflect.Field f : h.getClass().getDeclaredFields())
            if (f.getType().getName().matches("net\\.minecraft\\.(class_4071|client\\.gui\\.screens\\.Overlay)")) { f.setAccessible(true); if (f.get(h) != null) return true; }
        return false;
    }

    private String off() { StringBuilder b = new StringBuilder(); for (Module m : o.mods.all) if (!m.available.getAsBoolean()) b.append(m.id).append(','); return b.toString(); }

    private void shot(String name) throws Exception {
        int w = o.w(), h = o.h();
        ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        int pack = GL11.glGetInteger(0x0D05), fbo = GL11.glGetInteger(0x8CAA), pbo = GL11.glGetInteger(0x88ED);
        org.lwjgl.opengl.GL30.glBindFramebuffer(0x8CA8, 0); org.lwjgl.opengl.GL15.glBindBuffer(0x88EB, 0);
        GL11.glPixelStorei(0x0D05, 4);
        GL11.glReadPixels(0, 0, w, h, 0x80E1, 0x8367, b);
        GL11.glPixelStorei(0x0D05, pack);
        org.lwjgl.opengl.GL30.glBindFramebuffer(0x8CA8, fbo); org.lwjgl.opengl.GL15.glBindBuffer(0x88EB, pbo);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setRGB(x, h - 1 - y, b.getInt((y * w + x) * 4));
        ImageIO.write(img, "png", new File(dir.toFile(), name + ".png"));
    }
}
