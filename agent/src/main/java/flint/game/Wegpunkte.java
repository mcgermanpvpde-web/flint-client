package flint.game;

import flint.Hooks;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Wegpunkte: selbst gesetzte Orte und die letzten Tode, je Welt und Dimension. Sie stehen in wegpunkte.txt im Flint-Ordner, alle Instanzen teilen sich die Datei.
 * Gezeigt werden nur diese eigenen Punkte, nie Spieler oder Blöcke.
 */
final class Wegpunkte {
    static final int WEITESTE = 30_000_000, NAME = 24;
    private static final int TOD = 5, MOST = 40;
    private static final String KOPF = "# Flint Wegpunkte: Welt, Dimension, x, y, z, Farbe, an, Art, Zeit, Name";

    static final class Punkt {
        String welt, dim, name; int x, y, z, rgb; boolean an = true, tod; long zeit;
        /** Erst wer einmal weit weg war, kann wieder ankommen: gestorben ist man ja genau hier. */
        private boolean fort;
        private Gl.Tex tex; private String shown; private long next; private float hell; private boolean nah; /** Wo er hier liegt, und wie weit weg von der Kamera */ private double[] at; private double weit;

        boolean gleich(Punkt p) { return zeit == p.zeit && welt.equals(p.welt) && tod == p.tod; }
    }

    private final Overlay o;
    private final Game g;
    final Blick blick;
    private final Path file;
    private List<Punkt> alle = new ArrayList<>();
    /** Zeilen, die diese Fassung nicht versteht, bleiben stehen */
    private List<String> fremd = new ArrayList<>();
    /** Woran man die Welt erkennt, in der man gerade ist, und die Dimension. null = keine */
    String welt, dim;
    Punkt weg;
    private long seen = -1, nextLook, nextWorld, noteAt;
    private boolean dead, broken, halb;
    private Object wer, wo;
    private double[] zuletzt, tatort;
    private long wegBis, takt;
    /** Die eigenen Punkte, die hier zu sehen sind */
    private List<Punkt> sicht = new ArrayList<>();
    private String note;
    private Gl owner;
    private Gl.Tex noteTex, raute;
    private String noteShown;
    private Object level;
    private Punkt ziel;

    Wegpunkte(Overlay o, String dir) { this.o = o; g = o.game; file = Paths.get(dir, "wegpunkte.txt"); blick = new Blick(g); }

    boolean available() { return Hooks.view; }

    // ---- Liste ----

    /** Die Punkte dieser Welt, die eigene Dimension zuerst, neue oben */
    List<Punkt> hier() {
        List<Punkt> r = new ArrayList<>();
        for (Punkt p : alle) if (dort(p)) r.add(p);
        r.sort((a, b) -> da(a) != da(b) ? da(a) ? -1 : 1 : a.dim.equals(dim) != b.dim.equals(dim) ? a.dim.equals(dim) ? -1 : 1 : a.dim.equals(b.dim) ? Long.compare(b.zeit, a.zeit) : a.dim.compareTo(b.dim));
        return r;
    }

    /** Adresse ohne den Bereich dahinter */
    private static String basis(String w) { int i = w.startsWith("server:") ? w.indexOf('#') : -1; return i < 0 ? w : w.substring(0, i); }

    /** Gehört der Punkt zu diesem Server oder dieser Welt? */
    private boolean dort(Punkt p) { return welt != null && (p.welt.equals(welt) || basis(p.welt).equals(basis(welt))); }

    /** Liegt er auch im selben Bereich? Punkte von früher haben keinen und gelten überall auf dem Server. */
    boolean da(Punkt p) { return dort(p) && (!o.mods.pointSplit || p.welt.equals(welt) || p.welt.equals(basis(p.welt)) || welt.equals(basis(welt))); }

    /** Merkt sich Flint hier Tode? */
    private boolean tode() { return o.mods.pointDeaths > 0 && (o.mods.pointServer || welt != null && !welt.startsWith("server:")); }

    Punkt finde(Punkt p) { for (Punkt q : alle) if (q.gleich(p)) return q; return null; }

    /** Setzt einen Punkt, wo man steht. null = geht gerade nicht. */
    Punkt setze() {
        double[] at = g.position();
        if (at == null || welt == null || dim == null) { melde("Hier geht das nicht"); return null; }
        Punkt p = neu(at, false);
        look(true);
        p.name = frei();
        int[] zahl = new int[Modules.COLORS.length];
        for (Punkt q : hier()) if (!q.tod && da(q)) zahl[q.rgb]++;
        int best = 1;
        for (int i = 1; i < zahl.length; i++) if (i != TOD && zahl[i] < zahl[best]) best = i;
        p.rgb = best; // die Farbe, die hier am seltensten vorkommt, Rot gehört den Toden
        alle.add(p); save(); melde(Sprache.roh(p.name + " " + Sprache.t("gesetzt")));
        return p;
    }

    private static final String ZEICHEN = "Flint-Punkt";
    private static final java.util.regex.Pattern GETEILT = java.util.regex.Pattern.compile(ZEICHEN + " \\[([^\\]]*)\\] (-?\\d{1,8}) (-?\\d{1,8}) (-?\\d{1,8}) ([a-z0-9_:./-]{1,80}) ([0-6])"),
        ZAHLEN = java.util.regex.Pattern.compile("\\s*(?:[xX][:=]?\\s*)?(-?\\d{1,8})[\\s,;/|]+(?:[yY][:=]?\\s*)?(-?\\d{1,8})[\\s,;/|]+(?:[zZ][:=]?\\s*)?(-?\\d{1,8})\\s*");

    /** Ein Punkt als eine Zeile Text, kurz genug für den Chat. Der Server steht nicht dabei. */
    static String text(Punkt p) { return ZEICHEN + " [" + name(p).replace('[', '(').replace(']', ')') + "] " + p.x + " " + p.y + " " + p.z + " " + p.dim + " " + p.rgb; }

    /** Der erste geteilte Punkt in einem Text oder drei bloße Zahlen. Er gehört danach in die Welt, in der man steht. null = nichts gefunden */
    Punkt einfuegen(String s) {
        if (s == null || s.length() > 10_000 || welt == null || dim == null) return null;
        java.util.regex.Matcher m = GETEILT.matcher(s); boolean unserer = m.find();
        if (!unserer && !(m = ZAHLEN.matcher(s)).matches()) return null;
        int a = unserer ? 2 : 1, x = Integer.parseInt(m.group(a)), y = Integer.parseInt(m.group(a + 1)), z = Integer.parseInt(m.group(a + 2));
        if (Math.abs(x) > WEITESTE || Math.abs(y) > WEITESTE || Math.abs(z) > WEITESTE) return null;
        look(true);
        Punkt p = neu(new double[] {x, y, z}, false);
        if (unserer) { p.dim = m.group(5); p.rgb = Integer.parseInt(m.group(6)); for (char c : m.group(1).toCharArray()) if (c >= 32 && c < 256 && c != 127 && p.name.length() < NAME) p.name += c; p.name = p.name.trim(); }
        else p.rgb = 1;
        if (p.name.isEmpty()) p.name = frei();
        for (Punkt q : hier()) if (da(q) && !q.tod && q.x == x && q.y == y && q.z == z && q.dim.equals(p.dim) && q.name.equals(p.name)) return q; // schon eingefügt
        alle.add(p); save();
        return p;
    }

    private String frei() { int n = 1; String s = Sprache.t("Punkt") + " "; while (gibt(s + n)) n++; return s + n; }

    private boolean gibt(String name) { for (Punkt p : alle) if (da(p) && p.name.equals(name)) return true; return false; }

    private Punkt neu(double[] at, boolean tod) {
        Punkt p = new Punkt();
        p.welt = welt; p.dim = dim; p.x = ganz(at[0]); p.y = ganz(at[1] + .01); p.z = ganz(at[2]); p.tod = tod; p.zeit = System.currentTimeMillis(); p.name = ""; p.rgb = tod ? TOD : 0;
        while (finde(p) != null) p.zeit++;
        return p;
    }

    private static int ganz(double d) { return (int) Math.max(-WEITESTE, Math.min(WEITESTE, Math.floor(d))); }

    /** Ändert einen Punkt auf dem neuesten Stand der Datei, ein anderes Spiel kann sie inzwischen geändert haben. */
    void aendere(Punkt p, java.util.function.Consumer<Punkt> wie) { look(true); Punkt q = finde(p); if (q == null) return; wie.accept(q); q.shown = null; save(); }

    /** Wie aendere, der Punkt gehört danach in die Welt, in der man steht. */
    void umzug(Punkt p, java.util.function.Consumer<Punkt> wie) { aendere(p, wie.andThen(q -> q.welt = p.welt = welt)); }

    void loesche(Punkt p) { look(true); Punkt q = finde(p); if (q == null) return; alle.remove(q); weg = q; save(); }

    void zurueck() { if (weg == null) return; look(true); if (finde(weg) == null) alle.add(weg); weg = null; save(); }

    /** Der letzte Tod in dieser Welt, den man noch nicht wieder erreicht hat */
    Punkt tod() { Punkt r = null; if (tode()) for (Punkt p : alle) if (p.tod && da(p) && (r == null || p.zeit > r.zeit)) r = p; return r; }

    /** Zeile für das Modul Todespunkt */
    String todText() {
        Punkt p = tod();
        return p == null ? null : "Tod: " + p.x + " " + p.y + " " + p.z + " (" + (p.dim.equals(dim) ? weit(p) : ort(p.dim)) + ")";
    }

    /** Entfernung als Text, leer in einer anderen Dimension */
    String weit(Punkt p) {
        double[] at = g.position();
        if (at == null || !p.dim.equals(dim) || !da(p)) return "";
        return meter(Math.sqrt(Math.pow(p.x + .5 - at[0], 2) + Math.pow(p.y - at[1], 2) + Math.pow(p.z + .5 - at[2], 2)));
    }

    private static String meter(double d) { return d < 9999.5 ? Math.round(d) + " m" : String.format(Locale.ROOT, "%.1f km", d / 1000); }

    static String ort(String dim) {
        if (dim == null) return "?";
        switch (dim) { case "overworld": return Sprache.t("Oberwelt"); case "nether": return "Nether"; case "end": return Sprache.t("Ende"); }
        String s = dim.substring(dim.indexOf(':') + 1).replace('_', ' ');
        return s.isEmpty() ? dim : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Name dieser Welt für das Menü */
    String weltName() { return welt == null ? "Diese Welt lässt sich nicht erkennen" : welt.startsWith("server:") ? basis(welt).substring(7) : welt.substring(welt.indexOf('/') + 1); }

    private static final DateTimeFormatter UHR = DateTimeFormatter.ofPattern("HH:mm"), TAG = DateTimeFormatter.ofPattern("d.M.");

    /** Zum Malen: So bleibt ein eigener Name auch auf Englisch, wie er ist. */
    static String roh(Punkt p) { return Sprache.roh(name(p)); }

    /** "Tod 20:15", an späteren Tagen mit Datum */
    static String name(Punkt p) {
        if (!p.tod) return p.name.isEmpty() ? Sprache.t("Ohne Namen") : p.name;
        if (!p.name.isEmpty()) return p.name;
        ZonedDateTime t = Instant.ofEpochMilli(p.zeit).atZone(ZoneId.systemDefault());
        return Sprache.t("Tod") + " " + t.format(t.toLocalDate().equals(LocalDate.now()) ? UHR : TAG);
    }

    void melde(String s) { note = s; noteAt = System.currentTimeMillis(); }

    // ---- Ablauf, einmal pro Frame ----

    void tick() {
        long n = System.currentTimeMillis();
        look(false);
        if (!pings.isEmpty()) pings.values().removeIf(p -> p.zeit < n || !g.world);
        if (!g.world) { sicht = new ArrayList<>(); welt = dim = null; level = wer = wo = null; zuletzt = tatort = null; dead = false; return; }
        if (g.level != level || n >= nextWorld) { level = g.level; nextWorld = n + 500; welt = g.welt(); dim = g.dimension(); }
        if (n - takt < 50 && g.player == wer && g.level == wo) return; // mehr als 20-mal in der Sekunde ändert sich nichts, eine neue Figur oder Welt zählt aber sofort
        takt = n;
        sicht.clear(); if (o.mods.points.on) for (Punkt p : alle) if (zuSehen(p) && (p.at = lage(p)) != null) sicht.add(p);
        Float hp = welt == null || dim == null || !o.mods.points.on && !o.mods.death.on ? null : g.health();
        // Wer sofort wiederbelebt wird, hat nie null Herzen: dann steht in derselben Welt plötzlich eine neue Figur, und zwar woanders.
        if (g.level != wo) halb = g.player == wer; // mitten im Wechsel der Dimension: die Welt ist schon neu, die Figur kommt noch
        else if (wer != null && g.player != wer) {
            if (!halb && !dead && hp != null) { tatort = zuletzt; wegBis = n + 1000; }
            halb = false;
        }
        wer = g.player; wo = g.level;
        if (hp != null) { if (hp <= 0 && !dead) gestorben(g.position()); dead = hp <= 0; }
        double[] at = dead || hp == null ? null : g.position();
        zuletzt = at;
        if (at == null) return;
        if (tatort != null && n > wegBis) { // erst jetzt steht sie sicher an ihrem Platz. Wer nur neu geladen wurde (Skin-Plugins), steht wieder am alten
            if (Math.abs(at[0] - tatort[0]) + Math.abs(at[1] - tatort[1]) + Math.abs(at[2] - tatort[2]) > 10) gestorben(tatort);
            tatort = null;
        }
        Punkt da = null;
        for (Punkt p : alle) {
            if (!p.tod || !da(p) || !tode()) continue;
            double d = p.dim.equals(dim) ? Math.sqrt(Math.pow(p.x + .5 - at[0], 2) + Math.pow(p.y - at[1], 2) + Math.pow(p.z + .5 - at[2], 2)) : 1e9;
            if (d > 10) p.fort = true; else if (p.fort && d < 2.5) da = p;
        }
        if (da != null) { String s = name(da); look(true); Punkt q = finde(da); if (q != null) { alle.remove(q); save(); } melde(Sprache.roh(s + " " + Sprache.t("erreicht"))); }
    }

    private void gestorben(double[] at) {
        if (at == null || !tode()) return;
        look(true);
        alle.add(neu(at, true));
        kuerze(); save();
    }

    /** Nur die letzten Tode dieser Welt bleiben. */
    void kuerze() {
        List<Punkt> tode = new ArrayList<>();
        for (Punkt p : hier()) if (p.tod && da(p)) tode.add(p);
        tode.sort((a, b) -> Long.compare(b.zeit, a.zeit));
        for (int i = o.mods.pointDeaths; i < tode.size(); i++) alle.remove(tode.get(i));
    }

    // ---- Datei: eine Zeile je Punkt, die Felder durch Tabs getrennt ----

    private void look(boolean now) {
        long n = System.currentTimeMillis();
        if (!now && n < nextLook) return;
        nextLook = n + 1000;
        try {
            long t = now ? Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0 : Waechter.zeit(file);
            if (t == seen && !broken) return;
            List<Punkt> neu = new ArrayList<>(); List<String> rest = new ArrayList<>();
            if (t > 0) lies(new String(Files.readAllBytes(file), StandardCharsets.UTF_8), neu, rest);
            for (Punkt p : neu) { Punkt alt = finde(p); if (alt != null) { p.fort = alt.fort; p.hell = alt.hell; p.tex = alt.tex; } }
            alle = neu; fremd = rest; seen = t; broken = false;
        } catch (IOException e) { broken = true; } // ein anderes Spiel schreibt gerade
    }

    private void save() {
        if (broken) { melde("Nicht gespeichert, Datei gesperrt"); return; } // sonst gingen die Punkte verloren, die gerade nicht zu lesen sind
        try {
            Path tmp = file.resolveSibling("wegpunkte.txt." + System.nanoTime() + ".tmp");
            Files.write(tmp, schreibe(alle, fremd).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            Waechter.merke(file, seen = Files.getLastModifiedTime(file).toMillis());
        } catch (IOException e) { System.err.println("[Flint] Wegpunkte nicht gespeichert: " + e); melde("Nicht gespeichert"); }
    }

    static String schreibe(List<Punkt> punkte, List<String> rest) {
        StringBuilder b = new StringBuilder(KOPF).append('\n');
        for (Punkt p : punkte) b.append(sauber(p.welt)).append('\t').append(sauber(p.dim)).append('\t').append(p.x).append('\t').append(p.y).append('\t').append(p.z).append('\t').append(p.rgb).append('\t').append(p.an ? 1 : 0).append('\t').append(p.tod ? "tod" : "punkt").append('\t').append(p.zeit).append('\t').append(sauber(p.name)).append('\n');
        for (String s : rest) b.append(s).append('\n');
        return b.toString();
    }

    private static String sauber(String s) { StringBuilder b = new StringBuilder(); for (char c : s.toCharArray()) b.append(c < ' ' ? ' ' : c); return b.toString(); }

    static void lies(String text, List<Punkt> punkte, List<String> rest) {
        for (String l : text.split("\\r?\\n")) {
            if (l.startsWith("\uFEFF")) l = l.substring(1);
            if (l.trim().isEmpty() || l.startsWith("#")) continue;
            String[] s = l.split("\t", -1);
            try {
                if (s.length != 10 || !s[7].equals("tod") && !s[7].equals("punkt") || s[0].isEmpty() || s[1].isEmpty()) { rest.add(l); continue; }
                Punkt p = new Punkt();
                p.welt = s[0]; p.dim = s[1]; p.x = grenze(s[2]); p.y = grenze(s[3]); p.z = grenze(s[4]); p.rgb = Math.floorMod(Integer.parseInt(s[5]), Modules.COLORS.length);
                p.an = !s[6].equals("0"); p.tod = s[7].equals("tod"); p.zeit = Long.parseLong(s[8]); p.name = s[9];
                for (Punkt q : punkte) if (q.gleich(p)) p.zeit++;
                punkte.add(p);
            } catch (NumberFormatException e) { rest.add(l); }
        }
    }

    private static int grenze(String s) { int i = Integer.parseInt(s); if (Math.abs((long) i) > WEITESTE) throw new NumberFormatException(s); return i; }

    /** Für die Tests: was geschrieben wird, muss genauso wieder herauskommen, auch zwischen kaputten Zeilen. Leer = alles gut. */
    static String pruefe() {
        StringBuilder b = new StringBuilder();
        List<Punkt> l = new ArrayList<>(), n = new ArrayList<>(); List<String> rest = new ArrayList<>();
        Punkt p = new Punkt(); p.welt = "server:mc.beispiel.de"; p.dim = "overworld"; p.name = "Höhle\tam\nFluß"; p.x = -WEITESTE; p.y = -64; p.z = 7; p.rgb = 3; p.zeit = 5; p.an = false; l.add(p);
        Punkt q = new Punkt(); q.welt = "welt:1.21.11/Neue Welt"; q.dim = "mod:tiefe"; q.name = ""; q.tod = true; q.zeit = 5; q.rgb = TOD; l.add(q);
        String s = schreibe(l, rest);
        lies("\uFEFF" + s.replace("\n", "\r\n") + "kaputt\nserver:a\toverworld\t1\tNaN\t3\t0\t1\tpunkt\t1\tx\nserver:a\toverworld\t99999999999\t1\t3\t0\t1\tpunkt\t1\tx\nserver:a\toverworld\t1\t2\t3\t0\t1\tneu\t1\tx\n\n", n, rest);
        if (n.size() != 2 || rest.size() != 4) return "Zahl " + n.size() + "/" + rest.size();
        if (!n.get(0).name.equals("Höhle am Fluß") || n.get(0).x != -WEITESTE || n.get(0).y != -64 || n.get(0).an || n.get(0).rgb != 3) b.append("Punkt 1 ");
        if (!n.get(1).tod || !n.get(1).name.isEmpty() || !n.get(1).dim.equals("mod:tiefe") || !n.get(1).an) b.append("Punkt 2 ");
        List<Punkt> m = new ArrayList<>(); List<String> r2 = new ArrayList<>();
        lies(schreibe(n, rest), m, r2);
        if (!schreibe(m, r2).equals(schreibe(n, rest))) b.append("zweites Lesen ");
        lies("", m, r2);
        return b.toString();
    }

    // ---- Ping: eine Stelle, die man selbst oder ein Freund gerade zeigt ----

    private static final int PINGZEIT = 7000, PINGWEIT = 120;
    /** Je Spieler höchstens einer, der eigene unter "" */
    private final java.util.Map<String, Punkt> pings = new java.util.LinkedHashMap<>();

    void ping(String wer, String name, double[] at, String dim) {
        for (double d : at) if (!(Math.abs(d) <= WEITESTE)) return;
        Punkt p = new Punkt(); p.welt = "ping"; p.dim = dim; p.name = name; p.x = ganz(at[0]); p.y = ganz(at[1]); p.z = ganz(at[2]); p.zeit = System.currentTimeMillis() + PINGZEIT; p.rgb = wer.isEmpty() ? 1 : 2;
        Punkt alt = pings.put(wer, p); if (alt != null) p.tex = alt.tex;
    }

    private boolean zeigtPings() { return o.mods.ping.on && !pings.isEmpty(); }

    /** Die Stelle, auf die man schaut, sonst null. Sie liegt knapp vor dem Block. */
    double[] ziel() {
        double[] p = g.position(); Object yaw = g.field(g.player, "yaw"), pitch = g.field(g.player, "pitch");
        if (p == null || !(yaw instanceof Float) || !(pitch instanceof Float)) return null;
        double a = Math.toRadians((Float) yaw), b = Math.toRadians((Float) pitch), dx = -Math.sin(a) * Math.cos(b), dy = -Math.sin(b), dz = Math.cos(a) * Math.cos(b), y = p[1] + 1.62;
        double[] k = g.cameraPosition(); if (k != null && Math.abs(k[0] - p[0]) + Math.abs(k[2] - p[2]) < .3 && k[1] > p[1] && k[1] < p[1] + 2) y = k[1]; // beim Schleichen und Schwimmen tiefer
        for (double t = .3; t < PINGWEIT; t += .12) {
            Boolean frei = g.free(p[0] + dx * t, y + dy * t, p[2] + dz * t, .02, .04);
            if (frei == null) return null;
            if (!frei) { t -= .12; return new double[] {p[0] + dx * t, y + dy * t, p[2] + dz * t}; }
        }
        return null;
    }

    // ---- Anzeige ----

    /** Wo der Punkt hier liegt. null = hier nicht zu zeigen. Ein Block im Nether sind acht in der Oberwelt. */
    private double[] lage(Punkt p) {
        if (p.dim.equals(dim)) return new double[] {p.x + .5, p.y + .5, p.z + .5};
        if (!o.mods.pointNether) return null;
        double f = p.dim.equals("nether") && "overworld".equals(dim) ? 8 : p.dim.equals("overworld") && "nether".equals(dim) ? .125 : 0;
        return f == 0 ? null : new double[] {(p.x + .5) * f, p.y + .5, (p.z + .5) * f};
    }

    /** Gibt es etwas zu zeichnen? Dann braucht es die Matrizen. */
    boolean zeigt() { return !sicht.isEmpty() || zeigtPings(); }

    private boolean zuSehen(Punkt p) { return o.mods.points.on && p.an && da(p) && (!p.tod || tode()); }

    private static final String[] RAUTE = {"....k....", "...kwk...", "..kwwwk..", ".kwwwwwk.", "kwwwwwwwk", ".kwwwwwk.", "..kwwwk..", "...kwk...", "....k...."};

    void draw(Gl gl) {
        if (owner != gl) { owner = gl; noteTex = gl.new Tex(); noteShown = null; raute = null; pings.clear(); for (Punkt p : alle) { p.tex = null; p.shown = null; } }
        int s = o.mods.pixel(), w = o.w(), h = o.h();
        if (zeigt() && blick.bereit()) {
            List<Punkt> l = new ArrayList<>(sicht);
            if (zeigtPings()) for (Punkt p : pings.values()) if (p.dim.equals(dim)) { p.at = lage(p); l.add(p); }
            for (Punkt p : l) p.weit = blick.weit(p.at[0], p.at[1], p.at[2]);
            if (l.size() > 1) l.sort((a, b) -> Double.compare(b.weit, a.weit)); // ferne zuerst
            if (l.size() > MOST) l = l.subList(l.size() - MOST, l.size());
            Punkt nah = null; double best = 22 * s;
            for (Punkt p : l) { double[] q = blick.punkt(p.at[0], p.at[1], p.at[2], w, h); if (q != null) { double d = Math.hypot(q[0] - w / 2d, q[1] - h / 2d); if (d <= best) { best = d; nah = p; } } }
            ziel = nah;
            for (Punkt p : l) if (o.mods.pointBeam || p.welt.equals("ping")) strahl(gl, p, p.at, s, w, h);
            for (Punkt p : l) if (p != ziel) marke(gl, p, p.at, p.weit, s, w, h);
            if (ziel != null) marke(gl, ziel, ziel.at, ziel.weit, s, w, h);
        }
        long alt = System.currentTimeMillis() - noteAt;
        if (note != null && alt < 2200) {
            if (!note.equals(noteShown)) { noteShown = note; Canvas c = new Canvas(Canvas.width(note) + 13, 15); c.text(note, 6, 4, 0xFFFFFF); noteTex.set(c); }
            float f = Math.min(1, (2200 - alt) / 300f);
            int x = (w - noteTex.w * s) / 2, y = h * 7 / 10;
            gl.round(x, y, noteTex.w * s, noteTex.h * s, 4 * s, 0, 0xD0242120, 0xD0131211, f); gl.draw(noteTex, x, y, noteTex.w * s, noteTex.h * s, f);
        }
    }

    /** Wer davor steht, soll den Ort sehen und nicht das Schild. */
    private static float blass(double d) { return (float) Math.max(0, Math.min(1, (d - 1.5) / 6.5)); }

    private void strahl(Gl gl, Punkt p, double[] at, int s, int w, int h) {
        double d = Math.hypot(at[0] - blick.auge()[0], at[2] - blick.auge()[2]);
        double[] k = blick.strecke(at[0], at[2], at[1] - .5, Math.max(at[1] + 200, 320), w, h);
        if (k == null) return;
        float a = .25f + .75f * blass(d), breit = (float) Math.max(3 * s, Math.min(w / 6d, .55 * blick.zoom * h / 2 / Math.max(1, d)));
        gl.strahl((float) k[0], (float) k[1], (float) k[2], (float) k[3], breit, Modules.COLORS[p.rgb], .6f * a);
    }

    private void marke(Gl gl, Punkt p, double[] at, double d, int s, int w, int h) {
        double[] q = blick.punkt(at[0], at[1], at[2], w, h);
        if (q == null || q[0] < 0 || q[1] < 0 || q[0] >= w || q[1] >= h) { p.hell = 0; return; } // neben dem Bild nichts am Rand ankleben, der Kompass zeigt die Richtung
        boolean an = p == ziel;
        p.hell += ((an ? 1 : 0) - p.hell) * .25f;
        float f = p.welt.equals("ping") ? Math.min(1, Math.max(0, p.zeit - System.currentTimeMillis()) / 600f) : Math.max(an ? .55f : .22f, blass(d)) * (.82f + .18f * p.hell);
        if (raute == null) {
            raute = gl.new Tex(); Canvas c = new Canvas(9, 9);
            for (int y = 0; y < 9; y++) for (int x = 0; x < 9; x++) { char z = RAUTE[y].charAt(x); if (z != '.') c.rect(x, y, 1, 1, z == 'k' ? 0xC0100C0A : 0xFFFFFFFF); }
            raute.set(c);
        }
        long n = System.currentTimeMillis();
        if (p.tex == null || p.shown == null || n >= p.next || an != p.nah) {
            p.next = n + 200; p.nah = an;
            String dist = meter(d) + (p.dim.equals(dim) ? "" : " " + ort(p.dim)), key = name(p) + "\n" + dist + (an ? "\n" + p.x + " " + p.y + " " + p.z : "") + "\n" + p.rgb;
            if (p.tex == null || !key.equals(p.shown)) {
                p.shown = key;
                if (p.tex == null) p.tex = gl.new Tex();
                p.tex.set(schild(roh(p), dist, an ? p.x + " " + p.y + " " + p.z : null, Modules.COLORS[p.rgb]));
            }
        }
        int u = d > 400 && !an && s > 1 ? s - 1 : s, r = 9 * u; // weit weg etwas kleiner
        gl.tint(raute, (float) q[0] - r / 2f, (float) q[1] - r / 2f, r, r, Modules.COLORS[p.rgb], f);
        int tw = p.tex.w * u, th = p.tex.h * u, tx = Math.max(u, Math.min(w - tw - u, (int) Math.round(q[0] - tw / 2d))), ty = (int) Math.round(q[1]) + r / 2 + 2 * u;
        if (ty + th > h - u) ty = (int) Math.round(q[1]) - r / 2 - 2 * u - th;
        gl.draw(p.tex, tx, ty, tw, th, f);
    }

    private static Canvas schild(String name, String dist, String wo, int rgb) {
        int a = Canvas.width(name), b = Canvas.width(dist), w = a + 5 + b;
        if (wo != null) w = Math.max(w, Canvas.width(wo));
        Canvas c = new Canvas(w + 7, wo == null ? 13 : 23);
        c.rect(0, 0, c.w, c.h, 0x8C100C0A); c.rect(0, 0, c.w, 1, 0xE0000000 | rgb);
        int x = (c.w - a - 5 - b) / 2;
        c.text(name, x, 3, 0xFFFFFF); c.text(dist, x + a + 5, 3, 0xC9C1B9);
        if (wo != null) c.text(wo, (c.w - Canvas.width(wo)) / 2, 13, 0xC9C1B9);
        return c;
    }

    /** Für die Tests */
    String state() {
        StringBuilder b = new StringBuilder("pings="); for (Punkt p : pings.values()) b.append(p.name).append('@').append(p.x).append('/').append(p.y).append('/').append(p.z).append(' ');
        b.append("welt=" + welt + " dim=" + dim + " matrix=" + blick.bereit() + " auge=" + (blick.auge() == null ? null : String.format(Locale.ROOT, "%.2f %.2f %.2f", blick.auge()[0], blick.auge()[1], blick.auge()[2])) + " tot=" + dead);
        for (Punkt p : hier()) b.append(" | ").append(name(p)).append(' ').append(p.x).append(' ').append(p.y).append(' ').append(p.z).append(' ').append(p.dim).append(p.an ? "" : " aus").append(da(p) ? "" : " woanders");
        return b.toString();
    }
}
