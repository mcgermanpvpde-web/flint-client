package flint.game;

import flint.Hooks;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * Umhang, Flügel, Hut, Rückenstück und Haustier. Alles besteht aus einfarbigen Flächen, deshalb braucht es keine eigenen Texturen.
 * Die Auswahl und der Name des Tiers stehen in kosmetik.txt im Flint-Ordner. Launcher und Spiel schreiben sie beide, der andere übernimmt es sofort. Wer es außer einem selbst sieht, regelt Leute.
 */
final class Kosmetik {
    static final int UMHANG = 0, FLUEGEL = 1, HAUSTIER = 2, KOPF = 3, RUECKEN = 4;
    /** So heißen sie in kosmetik.txt, und so zeigt sie das Menü. Die ersten drei kennt auch ein alter Vermittler. */
    static final String[] ARTEN = {"umhang", "fluegel", "haustier", "kopf", "ruecken"}, NAMEN = {"Umhang", "Flügel", "Haustier", "Kopf", "Rücken"};
    private static final String[] NICHTS = {"Keiner", "Keine", "Keins", "Nichts", "Nichts"};
    /** Der Umhang aus einem eigenen Bild. Ihn sieht nur der Spieler selbst, andere bekommen ihn nie geschickt. */
    static final String EIGEN = "eigen";
    /** Länge des Namens für das Haustier */
    static final int NAME = 16;
    /** Weiter entfernte Spieler tragen für dich nichts, das spart Rechenzeit. Blöcke */
    private static final double FAR = 48;

    /** Je Art: Platz 0 ist "nichts" */
    private final List<List<Stuecke.Thing>> all;
    final Wearer me = new Wearer();
    private final int[] chosen = me.chosen;
    private final Overlay o;
    private final Game g;
    private final Path file;
    private final int[] drawn = new int[3];
    private final Tier.Welt welt;
    private String petName = "";
    /** Lieblingsstücke als "umhang:eis" und gemerkte Kombinationen, beide stehen auch in kosmetik.txt */
    private final java.util.Set<String> favoriten = new java.util.LinkedHashSet<>();
    final List<Outfit> outfits = new ArrayList<>();
    static final int OUTFITS = 12;
    private long seen = -1, nextLook, last = System.nanoTime(), busyUntil;
    /** Rechenzeit fürs Zeichnen in diesem Bild und im Schnitt, Nanosekunden */
    private long spent; private double cost;

    Kosmetik(Overlay o, String dir) throws IOException {
        this.o = o; g = o.game; file = Paths.get(dir, "kosmetik.txt");
        all = Stuecke.read(ARTEN, NICHTS);
        Stuecke.Thing own = Stuecke.own(); own.id = EIGEN; own.name = "Eigener"; all.get(UMHANG).add(own);
        welt = new Tier.Welt() {
            @Override public boolean free(double x, double y, double z, double r, double h) { return !Boolean.FALSE.equals(g.free(x, y, z, r, h)); }
            @Override public boolean water(double x, double y, double z, double r, double h) { return g.liquid(x, y, z, r, h); }
        };
    }

    // ---- Auswahl ----

    String label(int kind) { return all.get(kind).get(chosen[kind]).name; }

    void step(int kind, int d) { int n = all.get(kind).size(); do chosen[kind] = Math.floorMod(chosen[kind] + d, n); while (!there(kind, chosen[kind])); save(kind); }

    /** So viele Plätze hat diese Art, 0 ist immer "nichts". */
    int count(int kind) { return all.get(kind).size(); }
    String label(int kind, int i) { return all.get(kind).get(i).name; }
    /** Welcher Platz gerade gewählt ist */
    int chosen(int kind) { return chosen[kind]; }
    /** false beim eigenen Umhang, solange im Launcher kein Bild gewählt ist, und bei Umhängen, die dieses Konto nicht freigeschaltet hat */
    boolean there(int kind, int i) { Stuecke.Thing t = all.get(kind).get(i); return t.sonder ? frei.contains(t.id) : !t.id.equals(EIGEN) || t.mesh != null; }

    /** Freigeschaltete Umhänge dieses Kontos. Die Liste holt der Launcher vom Vermittler, der bei anderen Spielern auch selbst darauf achtet. */
    private final java.util.Set<String> frei = new java.util.HashSet<>();
    private long freiSeen = -1; private String freiFuer = "";

    private void lookFrei() throws IOException {
        Path p = file.resolveSibling("freigaben.txt"); long t = Waechter.zeit(p); String ich = g.uuid();
        if (t == freiSeen && ich.equals(freiFuer)) return;
        frei.clear();
        if (t > 0 && ich.length() == 32) for (String l : Files.readAllLines(p)) { List<String> w = Arrays.asList(l.trim().split(" ")); if (w.indexOf(ich) > 0) frei.add(w.get(0)); }
        freiSeen = t; freiFuer = ich;
    }
    /** Zieht es an und merkt es sich. Der Launcher übernimmt es. */
    void pick(int kind, int i) { if (i != chosen[kind] && there(kind, i)) { chosen[kind] = i; save(kind); } }

    /** Für die Tests */
    void choose(int kind, String id) { chosen[kind] = find(kind, id); if (kind == HAUSTIER) me.pet = null; }

    private int find(int kind, String id) { List<Stuecke.Thing> l = all.get(kind); for (int i = 1; i < l.size(); i++) if (l.get(i).id.equals(id)) return i; return 0; }

    // ---- Favoriten, Outfits und Zufall ----

    /** Eine gemerkte Kombination: Name und je Art eine Kennung, leer = nichts */
    static final class Outfit {
        String name; final String[] ids = new String[ARTEN.length];
        Outfit(String name) { this.name = name; Arrays.fill(ids, ""); }
    }

    private String marke(int kind, int i) { return ARTEN[kind] + ":" + all.get(kind).get(i).id; }

    boolean favorit(int kind, int i) { return i > 0 && favoriten.contains(marke(kind, i)); }

    void favorisiere(int kind, int i) { if (i == 0) return; String m = marke(kind, i); if (!favoriten.remove(m)) favoriten.add(m); save("favoriten", String.join(",", favoriten)); }

    /** Alle Plätze dieser Art, wie man sie zeigt: erst "nichts", dann die Favoriten, dann der Rest */
    List<Integer> folge(int kind) {
        List<Integer> r = new ArrayList<>(); r.add(0);
        for (int f = 0; f < 2; f++) for (int i = 1; i < count(kind); i++) if (there(kind, i) && favorit(kind, i) == (f == 0)) r.add(i);
        return r;
    }

    /** Zieht von jeder Art irgendetwas an. Gibt es dort Favoriten, dann einen davon. */
    void zufall() {
        java.util.Random z = new java.util.Random(); int[] neu = new int[ARTEN.length];
        for (int k = 0; k < neu.length; k++) {
            List<Integer> l = folge(k), gut = new ArrayList<>();
            for (int i : l) if (favorit(k, i)) gut.add(i);
            if (gut.isEmpty() && l.size() > 1 && z.nextInt(4) > 0) gut = l.subList(1, l.size()); // ohne Favoriten bleibt ab und zu etwas frei
            neu[k] = gut.isEmpty() ? 0 : gut.get(z.nextInt(gut.size()));
        }
        trage(neu);
    }

    private void trage(int[] neu) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int k = 0; k < neu.length; k++) { chosen[k] = neu[k]; m.put(ARTEN[k], all.get(k).get(neu[k]).id); }
        save(m);
    }

    private int[] plaetze(Outfit a) { int[] r = new int[ARTEN.length]; for (int k = 0; k < r.length; k++) { int i = find(k, a.ids[k]); r[k] = there(k, i) ? i : 0; } return r; }

    void trage(Outfit a) { trage(plaetze(a)); }

    /** Trägt man gerade genau das? */
    boolean an(Outfit a) { return Arrays.equals(plaetze(a), chosen); }

    /** Merkt sich, was man gerade trägt. null = schon voll */
    Outfit merke() {
        if (outfits.size() >= OUTFITS) return null;
        int n = 1; while (outfit("Outfit " + n) != null) n++;
        Outfit a = new Outfit("Outfit " + n); for (int k = 0; k < a.ids.length; k++) a.ids[k] = all.get(k).get(chosen[k]).id;
        outfits.add(a); sichere(); return a;
    }

    Outfit outfit(String name) { for (Outfit a : outfits) if (a.name.equalsIgnoreCase(name)) return a; return null; }

    void loesche(Outfit a) { outfits.remove(a); sichere(); }

    void nenne(Outfit a, String name) { name = outfitName(name); if (name.isEmpty() || outfit(name) != null && outfit(name) != a) return; a.name = name; sichere(); }

    /** Die drei Zeichen trennen in der Datei */
    static String outfitName(String s) { return clean(s.replaceAll("[:;,]", "")); }

    private void sichere() { StringBuilder b = new StringBuilder(); for (Outfit a : outfits) b.append(b.length() == 0 ? "" : ";").append(a.name).append(':').append(String.join(",", a.ids)); save("outfits", b.toString()); }

    private void liesMehr(List<String> l) {
        favoriten.clear(); outfits.clear();
        for (String s : Zettel.wert(l, "favoriten").split(",")) if (!s.trim().isEmpty()) favoriten.add(s.trim());
        for (String s : Zettel.wert(l, "outfits").split(";")) {
            int i = s.indexOf(':'); if (i < 1 || outfits.size() >= OUTFITS) continue;
            Outfit a = new Outfit(outfitName(s.substring(0, i))); String[] ids = s.substring(i + 1).split(",", -1);
            for (int k = 0; k < ids.length && k < a.ids.length; k++) a.ids[k] = ids[k].trim();
            if (!a.name.isEmpty()) outfits.add(a);
        }
    }

    /** Was zu einer Kombination gehört, für ihr Bild */
    List<Lage> bild(Outfit a) { List<Lage> r = new ArrayList<>(); int[] p = plaetze(a); for (int k = 0; k < p.length; k++) if (k != HAUSTIER) r.addAll(einzeln(k, p[k])); return r.isEmpty() ? einzeln(HAUSTIER, p[HAUSTIER]) : r; }

    String name() { return petName; }

    /** Gibt dem Haustier einen Namen und merkt ihn sich, leer = keiner. */
    void name(String s) { petName = clean(s); save("name", petName); }

    String state() {
        StringBuilder b = new StringBuilder(); for (int k = 0; k < ARTEN.length; k++) b.append(k == 0 ? "" : "/").append(label(k));
        b.append(" gezeichnet=").append(Arrays.toString(drawn)).append(String.format(Locale.ROOT, " us=%.0f", cost / 1000)); Arrays.fill(drawn, 0);
        if (me.pet != null && me.before != null) { Tier t = me.pet; b.append(String.format(Locale.ROOT, " tier=%.1f da=%b sitzt=%b schläft=%b", dist(t.at(), me.before), t.there, t.sitting(), t.sleeping())); }
        return b.toString();
    }

    /** Kennung des eigenen Stücks oder leer, auch wenn das Modul aus ist. Der eigene Umhang bleibt hier, andere sollen kein fremdes Bild sehen. */
    String worn(int kind) { Stuecke.Thing t = me.thing(kind); return t == null || t.id.equals(EIGEN) ? "" : t.id; }

    private void save(int kind) { save(ARTEN[kind], all.get(kind).get(chosen[kind]).id); }

    private void save(String what, String value) { Map<String, String> m = new LinkedHashMap<>(); m.put(what, value); save(m); }

    private void save(Map<String, String> m) {
        try {
            Zettel.setze(file, m); // alles andere, auch den Namen, hat vielleicht gerade der Launcher geändert
            Waechter.merke(file, seen = Files.getLastModifiedTime(file).toMillis());
        } catch (IOException e) { System.err.println("[Flint] Garderobe nicht gespeichert: " + e); }
    }

    /** Was im Namen stehen darf: 1 bis 16 Zeichen aus Minecrafts Schrift */
    static String clean(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) if ((c >= ' ' && c < 127 || "äöüÄÖÜß".indexOf(c) >= 0) && (c != ' ' || b.length() > 0 && b.charAt(b.length() - 1) != ' ')) b.append(c);
        return b.substring(0, Math.min(NAME, b.length())).trim();
    }

    private void look() {
        long n = System.currentTimeMillis();
        if (n < nextLook) return;
        nextLook = n + 400;
        me.dress(g.player);
        for (Leute.Mensch m : o.leute.all()) m.wearer.dress(m.entity);
        try {
            lookSkin(); lookCape(); lookFrei();
            long t = Waechter.zeit(file);
            if (t == seen) return;
            List<String> l = Zettel.lies(file);
            for (int k = 0; k < ARTEN.length; k++) { int i = find(k, Zettel.wert(l, ARTEN[k])); if (k == HAUSTIER && i != chosen[k]) me.pet = null; chosen[k] = i; }
            petName = clean(Zettel.wert(l, "name")); liesMehr(l);
            seen = t;
        } catch (IOException e) { } // der Launcher schreibt gerade, beim nächsten Mal klappt es
    }

    private long capeSeen = -1;

    Path ownCape() { return file.resolveSibling("umhang.png"); }

    /** Der Launcher legt das eigene Bild fertig zugeschnitten als umhang.png ab: 20 x 32 Punkte. Alles andere gilt nicht. */
    private void lookCape() {
        Path p = ownCape();
        long t = Waechter.zeit(p);
        if (t == capeSeen) return;
        capeSeen = t; // auch ein kaputtes Bild nur einmal versuchen
        Stuecke.Thing own = all.get(UMHANG).get(all.get(UMHANG).size() - 1); java.awt.image.BufferedImage b = null;
        try { if (t > 0 && Files.size(p) < 100_000) try (java.io.InputStream in = Files.newInputStream(p)) { b = javax.imageio.ImageIO.read(in); } }
        catch (IOException | RuntimeException e) { System.err.println("[Flint] umhang.png ist kaputt: " + e); }
        own.mesh = b == null || b.getWidth() != 20 || b.getHeight() != 32 ? null : Stuecke.cape(b.getRGB(0, 0, 20, 32, null, 0, 20));
    }

    private long skinSeen = -1;
    private int[] skin;
    private int skinId;

    /** Der Launcher legt einen neuen Skin als skin-UUID.png ab. Beim ersten Blick zählt nur das Datum: diesen Skin hat Minecraft beim Start schon selbst geladen. Zwischen gl.begin() und gl.end(). */
    void skin(Gl gl) {
        if (skin == null || !g.world) return;
        int id = skinId;
        if (id == 0) return; // noch nicht geladen oder ein mitgelieferter
        System.out.println("[Flint] Skin gewechselt: " + gl.replace(id, skin, 64, 64));
        skin = null; o.skins.neu();
    }

    private void lookSkin() throws IOException {
        if (!g.world) return;
        Path p = file.resolveSibling("skin-" + g.uuid() + ".png");
        long t = Waechter.zeit(p);
        if (t == skinSeen) return;
        if (skinSeen >= 0 && t > 0) try (java.io.InputStream in = Files.newInputStream(p)) {
            java.awt.image.BufferedImage b = javax.imageio.ImageIO.read(in);
            if (b != null && b.getWidth() == 64 && b.getHeight() == 64) {
                int[] px = b.getRGB(0, 0, 64, 64, null, 0, 64);
                for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) if (y < 16 ? x < 32 && y < 16 : y < 32 || y >= 48 && x >= 16 && x < 48) px[y * 64 + x] |= 0xFF000000; // die unterste Schicht ist nie durchsichtig, wie in Minecraft
                skin = px;
            }
        }
        skinSeen = t;
    }

    boolean available() { return Hooks.world || Hooks.cape; }

    // ---- Bewegung, einmal pro Frame ----

    private float clock;
    private Object level;

    void tick() {
        long n = System.nanoTime();
        float dt = Math.min(.1f, (n - last) / 1e9f);
        last = n; clock += dt; drawn[2]++; cost += (spent - cost) * .05; spent = 0;
        look();
        if (skin != null) skinId = g.skinTexture(); // schon hier: dabei lädt Minecraft manchmal selbst etwas und stellt OpenGL um
        boolean moved = level != g.level; level = g.level;
        if (moved) me.gone();
        if (o.grabbed() && (o.mouse(0) || o.mouse(1))) busyUntil = n + 900_000_000L;
        if (me.wears() || !o.leute.all().isEmpty()) me.tick(g.world ? g.player : null, dt, n < busyUntil); else me.gone();
        for (Leute.Mensch m : o.leute.all()) { if (moved) m.wearer.gone(); m.wearer.tick(m.entity, dt, false); }
        spent += System.nanoTime() - n;
    }

    /** Ein Spieler mit dem, was er trägt, und seinem Tier */
    final class Wearer {
        private final int[] chosen = new int[ARTEN.length];
        private boolean elytra, helmet, armor, air;
        private double[] before;
        private float back, rise, fall, phase, beat, wind; // Takte zählen mit: Zeit mal Tempo spränge bei jedem Tempowechsel
        /** Umhang: Winkel jeder Zeile zur Senkrechten, und das daraus gebogene Netz */
        private final float[] bend = new float[Stuecke.CAPE];
        private final Stuecke.Mesh cloth = new Stuecke.Mesh(), feathers = new Stuecke.Mesh();
        private final Schwinge wing = new Schwinge();
        /** Rückenstück: wie weit es hinterherhängt, und sein Takt */
        private float push, sway;
        private long nextAir, asked;
        private Tier pet;
        private float wag, flap;

        private Stuecke.Thing thing(int kind) { return chosen[kind] == 0 || !o.mods.kosmetik.on || this == me && !there(kind, chosen[kind]) ? null : all.get(kind).get(chosen[kind]).ready(); }

        /** Was ein anderer trägt. Kennt diese Fassung das Stück nicht, bleibt der Platz leer. Ein eigenes Bild hat hier nichts zu suchen. */
        void wear(int kind, String id) { int n = id.equals(EIGEN) ? 0 : find(kind, id); if (kind == HAUSTIER && n != chosen[kind]) pet = null; chosen[kind] = n; }

        String label() { StringBuilder b = new StringBuilder(); for (int k = 0; k < ARTEN.length; k++) b.append(k == 0 ? "" : "/").append(all.get(k).get(chosen[k]).name); return b.toString(); }

        private void gone() { before = null; pet = null; }

        /** Gibt es an dieser Figur irgendetwas zu zeichnen? */
        boolean wears() { for (int k = 0; k < chosen.length; k++) if (thing(k) != null) return true; return false; }

        private void dress(Object who) { elytra = String.valueOf(g.item(who, "CHEST")).toLowerCase(Locale.ROOT).contains("elytra"); helmet = g.wears(who, "HEAD"); armor = !elytra && g.wears(who, "CHEST"); }

        private void tick(Object who, float dt, boolean busy) {
            double[] p = who == null ? null : g.position(who);
            if (p == null) { gone(); return; }
            long now = System.nanoTime(); boolean seen = now - asked < 500_000_000L; // nur solange ihn jemand sieht, aus den eigenen Augen also nicht
            if (before == null) before = p.clone();
            double dx = p[0] - before[0], dy = p[1] - before[1], dz = p[2] - before[2], far = Math.sqrt(dx * dx + dz * dz);
            before = p.clone();
            if (far < 8 && dt > 0) { // die Position springt 20-mal in der Sekunde, geglättet wird daraus Tempo
                float k = 1 - (float) Math.exp(-dt * 5);
                back += ((float) (far / dt) - back) * k; rise += ((float) (dy / dt) - rise) * k; fall = -rise; phase += far * 3;
                if (seen) sway(dt);
            }
            if (this != me && me.before != null && dist(p, me.before) > FAR) { pet = null; return; }
            Stuecke.Thing w = thing(FLUEGEL), t = thing(HAUSTIER);
            if (seen && w != null && w.wings != null) {
                if (now > nextAir) { nextAir = now + 100_000_000L; air = Boolean.TRUE.equals(g.free(p[0], p[1] - .4, p[2], .25, .35)) && !g.liquid(p[0], p[1], p[2], .25, .5); }
                wing.tick(dt, back, rise, air, sneaks(body()));
                wing.stelle(w.wings, clock, feathers);
            }
            if (t == null) { pet = null; return; }
            if (pet == null) { pet = new Tier(welt, t.flies, System.identityHashCode(this)); pet.place(p, p[3]); }
            pet.tick(dt, p, p[3], busy);
            float m = pet.state()[0]; wag += dt * (.45f + .9f * m); flap += dt * (pet.sitting() ? .25f : 1.5f + m);
        }

        private float[] body() { return this == me ? o.emotes.body() : play().body; }
        private float[] head() { return this == me ? o.emotes.head() : play().head; }
        private Emotes.Play play() { for (Leute.Mensch m : o.leute.all()) if (m.wearer == this) return m.play; return NONE; }

        /** Wellen laufen durch den Stoff nach unten und werden dabei größer. Die unteren Zeilen folgen träger, so schwingt er nach. */
        private void sway(float dt) {
            float speed = Math.min(1, back / 6), hang = 6 + speed * 48 + Math.max(-4, Math.min(70, fall * 6)) + 2 * sin(clock * .32f) + speed * 5 * sin(phase * .09f);
            wind += dt * (.45f + .9f * speed); beat += dt * (.42f + .5f * speed + (Math.abs(fall) > 2 ? 1.1f : 0));
            for (int i = 0; i < bend.length; i++) bend[i] += (Math.max(0, hang + (4 + 9 * speed) * i / bend.length * sin(wind - i * .055f)) - bend[i]) * (1 - (float) Math.exp(-dt * (16 - i * .7f)));
            push += (Math.min(1, back / 7) * .10f - Math.max(-.18f, Math.min(.12f, rise / 12)) - push) * (1 - (float) Math.exp(-dt * 7)); sway += dt * (4 + back * 1.6f);
        }

        /** Hängt etwas über dem Umhang, hält es ihn fest. */
        private float bent(int i, boolean held) { return held ? 13 * (1 - (float) Math.exp(-bend[i] / 13)) : bend[i]; }

        /** Der Umhang, wie er gerade hängt: Jede Ecke wandert mit ihrer Zeile, deshalb reißt nichts auf. */
        private Stuecke.Mesh cloth(Stuecke.Thing t, boolean held) {
            int rows = bend.length; Stuecke.Mesh s = t.mesh; float[] y = new float[rows + 2], z = new float[rows + 2], sin = new float[rows + 2], cos = new float[rows + 2], v = s.v, c = cloth.v;
            for (int i = 0; i <= rows; i++) {
                if (i > 0) { float a = rad(bent(i - 1, held)); y[i] = y[i - 1] + (float) Math.cos(a); z[i] = z[i - 1] + (float) Math.sin(a); }
                float a = rad((bent(Math.max(0, i - 1), held) + bent(Math.min(rows - 1, i), held)) / 2); sin[i] = (float) Math.sin(a); cos[i] = (float) Math.cos(a);
            }
            if (c.length != v.length) c = cloth.v = new float[v.length];
            for (int q = 0; q < s.n * 15; q += 15) {
                for (int e = q; e < q + 12; e += 3) { int r = (int) v[e + 1]; float f = v[e + 1] - r, d = v[e + 2], si = sin[r] + (sin[r + 1] - sin[r]) * f, co = cos[r] + (cos[r + 1] - cos[r]) * f; c[e] = v[e]; c[e + 1] = y[r] + (y[r + 1] - y[r]) * f - d * si; c[e + 2] = z[r] + (z[r + 1] - z[r]) * f + d * co; }
                int r = (int) v[q + 1]; float ny = v[q + 13], nz = v[q + 14];
                c[q + 12] = v[q + 12]; c[q + 13] = ny * cos[r] - nz * sin[r]; c[q + 14] = ny * sin[r] + nz * cos[r];
            }
            cloth.n = s.n; cloth.rgb = t.frames == null ? s.rgb : t.frames[(int) (clock * t.rate) % t.frames.length];
            return cloth;
        }

        /** Umhang, Flügel und Rückenstück. m ist der Oberkörper: Nullpunkt im Nacken, 16 = ein Block, y nach unten, vorn ist -z. */
        private void onBack(Sink d, float[] m, Stuecke.Thing cape, Stuecke.Thing wings, Stuecke.Thing pack) {
            float plate = armor ? 1 : 0, speed = Math.min(1, back / 6);
            if (cape != null) d.add(cloth(cape, pack != null), move(m, 0, 0, 2.1f + plate));
            if (pack != null) {
                float lean = cape == null ? push : rad((bent(0, true) + bent(7, true)) / 2), s = (float) Math.sin(sway), h = (float) Math.sin(sway * .5f);
                float[] p = mul(mul(move(m, 0, 0, 2 + plate + (cape == null ? 0 : 1)), turn(0, lean)), turn(2, -s * Math.min(.045f, back * .007f)));
                for (Stuecke.Part x : pack.parts) {
                    if (x.name.equals("gurt")) { if (!armor) d.add(x.mesh, m); continue; } // liegt fest an, unter der Rüstung sieht man ihn nicht
                    float[] q = x.name.equals("laterne") ? mul(mul(move(p, x.x, x.y, x.z - 2), turn(0, -lean * 1.6f + h * .07f)), turn(2, -(float) Math.sin(sway * .5f + 1) * .07f)) : p;
                    d.add(x.mesh, x.name.equals("laterne") ? move(q, -x.x, -x.y, -x.z) : move(q, 0, 0, -2));
                }
            }
            if (wings == null) return;
            float wide = pack == null ? 0 : 2.6f, deep = plate + (cape == null ? 0 : 1.1f); // neben dem Rückenstück, nicht darin
            for (int s = -1; s <= 1; s += 2) {
                if (wings.wings != null) {
                    float[] w = mul(move(m, s * (.77f + wide), 4.6f, 2.9f + deep), new float[] {s, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1});
                    d.add(feathers, mul(mul(w, turn(1, wing.swing())), turn(2, wing.raise())));
                } else {
                    float open = 34 - 14 * speed + (11 + 9 * speed + Math.min(14, Math.abs(fall) * 2)) * sin(beat);
                    float[] w = mul(mul(move(m, s * (.6f + wide), 2.5f, 2.5f + deep), turn(1, rad(-s * open))), turn(2, rad(-s * 7)));
                    d.add(wings.mesh, mul(w, new float[] {s * .95f, 0, 0, 0, 0, .95f, 0, 0, 0, 0, .95f, 0, 0, 0, 0, 1}));
                }
            }
        }

        /** m ist der Kopf: Nullpunkt im Nacken. Über einem Helm sitzt der Hut etwas größer. */
        private void onHead(Sink d, float[] m, Stuecke.Thing hat) {
            if (helmet) m = move(scale(move(m, 0, -4, 0), 1.13f), 0, 4, 0);
            for (Stuecke.Part x : hat.parts) d.add(x.mesh, m);
        }
    }

    private static final Emotes.Play NONE = new Emotes.Play();

    private static boolean sneaks(float[] body) { return body != null && body[0] > .35f && body[0] < .75f; }

    static double dist(double[] a, double[] b) { double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2]; return Math.sqrt(x * x + y * y + z * z); }

    private static float sin(float turns) { return (float) Math.sin(turns * 2 * Math.PI); }

    // ---- Für Vorschaubilder im Menü ----

    /** Wer Flächen entgegennimmt */
    interface Sink { void add(Stuecke.Mesh mesh, float[] m); }

    /**
     * Ein Netz mit seiner Lage. v: je Fläche 15 Zahlen, vier Ecken und die Normale, rgb: ihre Farbe, n: wie viele Flächen, licht: so hell leuchtet es mindestens (0 bis 15).
     * m: Matrix mit 16 Zahlen, spaltenweise (x' = m[0]*x + m[4]*y + m[8]*z + m[12]). Danach gelten die Maße der Spielerfigur: 16 = ein Block, y nach unten, vorn ist -z, der Nacken liegt bei 0, die Füße bei y = 24.
     * kopf: gehört zum Kopf. Dreht die Figur ihn, kommt diese Drehung um den Nacken noch dazu, also mal(kopfdrehung, m).
     * Die Felder gehören Flint und ändern sich in jedem Bild: nur lesen und gleich verwenden.
     */
    static final class Lage { final float[] v, m; final int[] rgb; final int n, licht; final boolean kopf; Lage(Stuecke.Mesh s, float[] m, boolean kopf) { v = s.v; rgb = s.rgb; n = s.n; licht = s.licht; this.m = m; this.kopf = kopf; } }

    /** Alles, was man gerade trägt, an einer Figur, die still steht. Umhang und Flügel bewegen sich dabei weiter. tier: auch das Haustier, es steht dann neben der Figur. Ist das Modul aus, kommt nichts. */
    List<Lage> getragen(boolean tier) {
        List<Lage> r = new ArrayList<>(); Stuecke.Thing w = me.thing(FLUEGEL), hat = me.thing(KOPF), pet = me.thing(HAUSTIER);
        me.asked = System.nanoTime();
        if (w != null && w.wings != null && me.feathers.n == 0) me.wing.stelle(w.wings, clock, me.feathers);
        boolean helmet = me.helmet, armor = me.armor; me.helmet = me.armor = false;
        me.onBack((s, m) -> r.add(new Lage(s, m, false)), ONE, me.thing(UMHANG), w, me.thing(RUECKEN));
        if (hat != null) me.onHead((s, m) -> r.add(new Lage(s, m, true)), ONE, hat);
        me.helmet = helmet; me.armor = armor;
        if (tier && pet != null) animal((s, m) -> r.add(new Lage(s, m, false)), pet, scale(mul(move(ONE, 15, pet.flies ? 12 : 24, -3), turn(2, (float) Math.PI)), pet.flies ? .6f : .68f), null, clock, clock * .45f, clock * 1.5f);
        return r;
    }

    /** Ein einzelnes Stück oder Tier, wie es eine Figur tragen würde, zum Beispiel für eine Kachel. Platz 0 und ein fehlendes eigenes Bild ergeben eine leere Liste. Das Tier steht mit den Füßen bei y = 24. */
    List<Lage> einzeln(int kind, int i) {
        List<Lage> r = new ArrayList<>(); if (i == 0 || !there(kind, i)) return r;
        Stuecke.Thing t = all.get(kind).get(i).ready(); Wearer w = new Wearer(); Arrays.fill(w.bend, 7);
        if (kind == HAUSTIER) animal((s, m) -> r.add(new Lage(s, m, false)), t, scale(mul(move(ONE, 0, 24, 0), turn(2, (float) Math.PI)), t.flies ? .6f : .68f), null, 0, 0, 0);
        else if (kind == KOPF) w.onHead((s, m) -> r.add(new Lage(s, m, true)), ONE, t);
        else { if (t.wings != null) { w.wing.open = .9f; w.wing.stelle(t.wings, 0, w.feathers); } w.onBack((s, m) -> r.add(new Lage(s, m, false)), ONE, kind == UMHANG ? t : null, kind == FLUEGEL ? t : null, kind == RUECKEN ? t : null); }
        return r;
    }

    // ---- Zeichnen ----

    /** Statt oder nach dem Umhang des Spiels. Das Koordinatensystem ist das des Spielermodells: 1 = ein Block, y nach unten, vorn ist -z. true = Minecrafts Umhang weglassen. */
    boolean cape(Object pose, Object out, int light, Object who) {
        boolean own = o.emotes.own(who);
        Leute.Mensch m0 = own ? null : o.leute.find(who);
        if (!own && m0 == null) return false;
        Wearer w = own ? me : m0.wearer; Object entity = own ? g.player : m0.entity;
        Stuecke.Thing hat = w.thing(KOPF), cape = null, wings = null, pack = null;
        if (!w.elytra) { cape = w.thing(UMHANG); wings = w.thing(FLUEGEL); pack = w.thing(RUECKEN); }
        float[] body = w.body(), head = w.head();
        if (head == null) hat = null;
        if (hat == null && cape == null && wings == null && pack == null || Boolean.TRUE.equals(g.call(entity, "invisible"))) return false;
        if (!own && w.before != null && me.before != null && dist(w.before, me.before) > FAR) return false;
        long t0 = System.nanoTime(); w.asked = t0;
        Draw d = new Draw(pose, out, light, entity);
        float[] m = scale(d.start, 1 / 16f);
        if (pose == null && sneaks(body) && body[4] == 0) m = move(m, 0, 3.2f, 0); // bis 1.14 rückt Minecraft beim Schleichen das ganze Modell, aber nicht die Schichten darüber
        if (cape != null || wings != null || pack != null) w.onBack(d, body == null ? m : joint(m, body), cape, wings, pack);
        if (hat != null) w.onHead(d, joint(m, head), hat);
        d.finish(); drawn[0]++; spent += System.nanoTime() - t0;
        return cape != null;
    }

    /** Ein Körperteil von Minecraft: Drehung x, y, z und Drehpunkt */
    private static float[] joint(float[] m, float[] b) { return mul(mul(mul(move(m, b[3], b[4], b[5]), turn(2, b[2])), turn(1, b[1])), turn(0, b[0])); }

    /** Hat gerade jemand ein Haustier? */
    boolean tiere() { if (me.pet != null) return true; for (Leute.Mensch m : o.leute.all()) if (m.wearer.pet != null) return true; return false; }

    /** Beim Zeichnen der Welt, Nullpunkt ist die Kamera. cam ist nur bis 1.13 bekannt, danach kommt sie aus dem Spiel. */
    void world(Object pose, Object out, double[] cam) {
        if (pose == null && g.secondPass()) return;
        if (cam == null) cam = g.cameraPosition();
        if (cam == null) return;
        long t0 = System.nanoTime();
        pet(me, g.player, pose, out, cam);
        for (Leute.Mensch m : o.leute.all()) if (!Boolean.TRUE.equals(g.call(m.entity, "invisible"))) pet(m.wearer, m.entity, pose, out, cam);
        spent += System.nanoTime() - t0;
    }

    private void pet(Wearer w, Object who, Object pose, Object out, double[] cam) {
        Stuecke.Thing t = w.thing(HAUSTIER); Tier a = w.pet;
        if (t == null || a == null || !a.there || who == null) return;
        double[] at = a.at(); double far = dist(at, cam);
        if (far > FAR) return;
        Draw d = new Draw(pose, out, pose == null ? 0 : g.packedLight(who), who);
        float[] m = move(d.start, (float) (at[0] - cam[0]), (float) (at[1] - cam[1]), (float) (at[2] - cam[2]));
        animal(d, t, scale(mul(m, turn(1, rad(180 - a.yaw()))), (t.flies ? .6f : .68f) / 16), a, clock, w.wag, w.flap);
        if (w == me && !petName.isEmpty() && !g.hidden && far < 24) sign(d, m, pose == null ? eye(cam) : cam, at, t);
        d.finish(); drawn[1]++;
    }

    private final java.nio.FloatBuffer view = java.nio.ByteBuffer.allocateDirect(64).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();

    /** Bis 1.13 ist der Nullpunkt der Welt der Spieler, der Abstand zur Kamera steckt nur in OpenGLs Matrix. */
    private double[] eye(double[] cam) {
        view.clear(); o.p.floats(0x0BA6, view); // MODELVIEW_MATRIX
        double[] r = cam.clone();
        for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) r[i] -= view.get(i * 4 + k) * view.get(12 + k);
        return r;
    }

    private final Stuecke.Mesh sign = new Stuecke.Mesh();
    private String signed = "";

    /** Der Name über dem Tier, immer zum Betrachter gedreht */
    private void sign(Draw d, float[] m, double[] cam, double[] at, Stuecke.Thing t) {
        if (!petName.equals(signed)) {
            signed = petName; sign.n = 0; sign.licht = 15; sign.plain = true; int wide = Canvas.width(petName), h = 9;
            for (int layer = 0; layer < 2; layer++) { // hinten der Schatten, einen Punkt weiter rechts unten
                Canvas c = new Canvas(wide + 1, h); c.plain(Sprache.roh(petName), layer == 0 ? 1 : 0, layer == 0 ? 1 : 0, 0xFFFFFF);
                for (int y = 0; y < h; y++) for (int x = 0; x < c.w; x++) {
                    int from = x; while (x < c.w && c.px[y * c.w + x] != 0) x++;
                    if (x > from) Stuecke.quad(sign, from - wide / 2f, h - y, layer * .4f, x - from, 0, 0, 0, -1, 0, 0, 0, 1, layer == 0 ? 0x3F3F3F : 0xFFFFFF);
                }
            }
        }
        double top = height(t) * (t.flies ? .6 : .68) / 16 + .18, x = cam[0] - at[0], y = cam[1] - at[1] - top - .1, z = cam[2] - at[2], l = Math.max(1e-4, Math.sqrt(x * x + y * y + z * z));
        float s = .013f * (float) Math.max(.25, Math.min(1, l / 5)); // aus der Nähe nicht größer als aus fünf Blöcken, sonst deckt der Name alles zu
        Object yaw = g.field(g.player, "yaw"), pitch = g.field(g.player, "pitch");
        if (yaw instanceof Float && pitch instanceof Float) { // gleichlaufend mit dem Bildschirm wie Minecrafts Namen, sonst steht er am Rand schief. Schaut die Kamera woanders hin, bleibt es beim Platz der Kamera.
            double b = Math.toRadians((Float) yaw), c = Math.toRadians(Math.max(-89.9f, Math.min(89.9f, (Float) pitch))), lx = Math.sin(b) * Math.cos(c), ly = Math.sin(c), lz = -Math.cos(b) * Math.cos(c), along = (x * lx + y * ly + z * lz) / l;
            if (Math.abs(along) > .4) { l = Math.signum(along); x = lx; y = ly; z = lz; }
        }
        double f = Math.max(1e-4, Math.sqrt(x * x + z * z)) * Math.signum(l);
        float fx = (float) (x / l), fy = (float) (y / l), fz = (float) (z / l), rx = (float) (z / f), rz = (float) (-x / f);
        d.add(sign, mul(move(m, 0, (float) top, 0), new float[] {rx * s, 0, rz * s, 0, fy * rz * s, (fz * rx - fx * rz) * s, -fy * rx * s, 0, fx * s, fy * s, fz * s, 0, 0, 0, 0, 1}));
    }

    private static float height(Stuecke.Thing t) { if (t.top == 0) for (Stuecke.Part p : t.parts) for (int i = 0; i < p.mesh.n; i++) for (int e = 1; e < 12; e += 3) t.top = Math.max(t.top, p.mesh.v[i * 15 + e]); return t.top; }

    /** Ein Tier. m: Füße im Nullpunkt, y nach oben, vorn ist -z. a = null: steht still. */
    private static void animal(Sink d, Stuecke.Thing t, float[] m, Tier a, float clock, float wag, float flap) {
        float[] st = a == null ? new float[5] : a.state(); float moves = st[0], sits = st[1], sleeps = st[2], swims = st[3], look = a == null ? 0 : a.look(), tilt = a == null ? 0 : a.tilt(), s = (float) Math.sin(st[4]), breath = sin(clock * (.3f - .14f * sleeps));
        boolean penguin = t.parts.size() > 4 && !t.flies && t.parts.get(2).name.startsWith("fluegel");
        Stuecke.Part front = null, hind = null; for (Stuecke.Part p : t.parts) if (p.name.equals("beinVR")) front = p; else if (p.name.equals("beinHR")) hind = p;
        float walk = moves * 38 * (1 - sits) + swims * 26, sit = sits - sleeps, leg = front == null ? 0 : front.y, lean = 0;
        if (penguin) m = mul(m, turn(2, rad(9 * moves * s)));
        else if (t.flies) m = mul(m, turn(0, rad(-10 * moves)));
        else m = move(m, 0, Math.abs(s) * .6f * moves * (1 - swims), 0);
        if (hind != null && hind.z > front.z + 1) { // sitzt auf dem Hinterteil, die Vorderbeine bleiben gerade. Im Schlaf liegt es ganz am Boden.
            lean = (float) Math.toDegrees(Math.asin(Math.min(.6f, hind.y * .8f / (hind.z - front.z)))) * sit;
            m = move(mul(move(m, 0, front.y - leg * .78f * sleeps, front.z), turn(0, rad(lean))), 0, -front.y, -front.z);
        } else m = move(m, 0, -leg * .7f * sleeps - leg * .4f * sit, 0);
        for (Stuecke.Part p : t.parts) {
            float x = 0, y = 0, z = 0, down = 0;
            switch (p.name) {
                case "kopf": x = tilt - lean * .8f - 16 * sleeps + 2 * breath; y = -look; down = sleeps * 1.4f; break;
                case "schwanz": y = 14 * sin(wag) * (1 - sleeps) + 34 * sleeps; x = 4 * breath - lean * .6f; break;
                case "beinVR": x = (t.flies ? 18 * (1 - sits) + 6 * breath * (1 - sits) : walk * s) - lean + 80 * sleeps; break;
                case "beinVL": x = (t.flies ? 18 * (1 - sits) - 6 * breath * (1 - sits) : -walk * s) - lean + 80 * sleeps; break;
                case "beinHR": x = (t.flies ? 18 * (1 - sits) - 6 * breath * (1 - sits) : -walk * s) + (80 - lean) * sit + 80 * sleeps; break;
                case "beinHL": x = (t.flies ? 18 * (1 - sits) + 6 * breath * (1 - sits) : walk * s) + (80 - lean) * sit + 80 * sleeps; break;
                case "fluegelR": case "fluegelL":
                    z = penguin ? 8 + 22 * moves * Math.abs(s) + 30 * swims : t.id.equals("biene") ? 28 * sin(clock * 9) * (1 - sits) + 14 * sits : t.id.equals("geist") ? 14 * sin(clock * .7f) : 8 + (32 - 26 * sits) * sin(flap);
                    if (p.name.equals("fluegelR")) z = -z; break;
            }
            d.add(p.mesh, move(mul(mul(mul(move(m, p.x, p.y - down, p.z), turn(2, rad(z))), turn(1, rad(y))), turn(0, rad(x))), -p.x, -p.y, -p.z));
        }
    }

    private static float rad(float deg) { return (float) Math.toRadians(deg); }

    /** Die Zeichenwege: bis 1.14 direkt OpenGL, bis 1.21.8 ein VertexConsumer, danach sammelt das Spiel Aufträge und ruft später zurück. Gefunden wird alles an den Typen, die Namen wechseln zu oft. */
    private final class Draw implements Sink {
        final Object pose, out, who; final int light; final float[] start;
        final List<Stuecke.Mesh> meshes = new ArrayList<>(8); final List<float[]> at = new ArrayList<>(8);

        Draw(Object pose, Object out, int light, Object who) { this.who = who; this.pose = pose; this.out = out; this.light = light; start = pose == null ? ONE : matrix(g.call(pose, "last")); }

        @Override public void add(Stuecke.Mesh mesh, float[] m) { meshes.add(mesh); at.add(m); }

        void finish() {
            if (pose == null) { direct(); return; }
            if (type == null) bind(out);
            try {
                if (submit == null) emit(buffer.invoke(out, type));
                // der Lader der Spielklasse, denn Flints eigener sieht sie unter NeoForge nicht
                else submit.invoke(out, pose, type, Proxy.newProxyInstance(submit.getParameterTypes()[2].getClassLoader(), new Class<?>[] {submit.getParameterTypes()[2]}, (proxy, m, a) -> {
                    if (a != null && a.length == 2) { long t0 = System.nanoTime(); emit(a[1]); spent += System.nanoTime() - t0; }
                    else if (m.getName().equals("hashCode")) return System.identityHashCode(proxy);
                    else if (m.getName().equals("equals")) return proxy == a[0];
                    else if (m.getName().equals("toString")) return "Flint";
                    return null;
                }));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }

        void emit(Object vc) {
            try {
                if (vertex == null) bindVertex(vc.getClass());
                float[] q = new float[12];
                for (int k = 0; k < meshes.size(); k++) {
                    Stuecke.Mesh s = meshes.get(k); float[] m = at.get(k); int light = this.light & ~0xFF | Math.max(this.light & 0xFF, s.licht << 4);
                    for (int i = 0; i < s.n; i++) {
                        float nx = normal(s, m, i, q), ny = norm[1], nz = norm[2]; int c = s.rgb[i];
                        if (s.plain) { nx = nz = 0; ny = 1; }
                        for (int e = 0; e < 12; e += 3)
                            if (packed) vertex.invokeExact(vc, q[e], q[e + 1], q[e + 2], 0xFF000000 | c, .5f, .5f, 655360, light, nx, ny, nz);
                            else vertex.invokeExact(vc, q[e], q[e + 1], q[e + 2], (c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f, 1f, .5f, .5f, 655360, light, nx, ny, nz);
                    }
                }
            } catch (RuntimeException | Error e) { throw e; } catch (Throwable e) { throw new IllegalStateException(e); }
        }

        void direct() {
            float around = .25f + .75f * g.brightness(who);
            float[] q = new float[12];
            GL11.glPushAttrib(0x00002000 | 0x00000001 | 0x00040000 | 0x00000008); // ENABLE, CURRENT, TEXTURE, POLYGON
            GL13.glActiveTexture(0x84C1); GL11.glDisable(0x0DE1); GL13.glActiveTexture(0x84C0); GL11.glDisable(0x0DE1); // Lichtkarte und Textur aus
            GL11.glDisable(0x0B50); GL11.glDisable(0x0B44); GL11.glDisable(0x0BE2); GL11.glEnable(0x0B71); // LIGHTING, CULL_FACE, BLEND aus, DEPTH_TEST an
            GL11.glBegin(7);
            for (int k = 0; k < meshes.size(); k++) {
                Stuecke.Mesh s = meshes.get(k); float[] m = at.get(k); float bright = Math.max(around, .25f + .75f * s.licht / 15);
                for (int i = 0; i < s.n; i++) {
                    normal(s, m, i, q);
                    float up = out == null ? norm[1] : -norm[1], a = s.plain ? 1 : bright * (.72f + .22f * up + .1f * Math.abs(norm[2])); int c = s.rgb[i];
                    GL11.glColor4f((c >> 16 & 255) / 255f * a, (c >> 8 & 255) / 255f * a, (c & 255) / 255f * a, 1);
                    for (int e = 0; e < 12; e += 3) GL11.glVertex3f(q[e], q[e + 1], q[e + 2]);
                }
            }
            GL11.glEnd();
            GL11.glPopAttrib();
        }
    }

    private final float[] norm = new float[3];

    /** Rechnet die vier Ecken nach q und die Normale nach norm. */
    private float normal(Stuecke.Mesh s, float[] m, int i, float[] q) {
        int b = i * 15; float[] v = s.v;
        for (int e = 0; e < 4; e++) for (int r = 0; r < 3; r++) q[e * 3 + r] = m[r] * v[b + e * 3] + m[4 + r] * v[b + e * 3 + 1] + m[8 + r] * v[b + e * 3 + 2] + m[12 + r];
        float l = 0;
        for (int r = 0; r < 3; r++) { norm[r] = m[r] * v[b + 12] + m[4 + r] * v[b + 13] + m[8 + r] * v[b + 14]; l += norm[r] * norm[r]; }
        l = (float) Math.sqrt(l);
        for (int r = 0; r < 3; r++) norm[r] /= l;
        return norm[0];
    }

    private Object type;
    private Method buffer, submit;
    private MethodHandle vertex;
    private boolean packed;
    private Field matrixField;
    private Field[] cells;

    private void bind(Object out) {
        try {
            for (Method m : out.getClass().getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3 && p[2].isInterface() && p[2].getMethods().length == 1 && p[2].getMethods()[0].getParameterTypes().length == 2 && flat(p[2].getMethods()[0].getParameterTypes()[1]) != null) submit = m;
                else if (p.length == 1 && !p[0].isPrimitive() && flat(m.getReturnType()) != null) buffer = m;
            }
            if (submit != null) submit.setAccessible(true); else buffer.setAccessible(true);
            Method make = g.renderType(out.getClass().getClassLoader());
            type = make.invoke(null, id(make.getParameterTypes()[0], "textures/block/snow.png")); // fast reines Weiß, die Farbe kommt aus den Ecken
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** ResourceLocation: bis 1.20 ein Konstruktor, danach statische Methoden */
    private static Object id(Class<?> c, String path) throws ReflectiveOperationException {
        try { return c.getConstructor(String.class).newInstance(path); } catch (NoSuchMethodException e) { }
        for (Method m : c.getMethods()) if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == c && m.getParameterTypes().length == 1 && m.getParameterTypes()[0] == String.class) { Object r = m.invoke(null, path); if (r != null) return r; }
        throw new NoSuchMethodException(c.getName());
    }

    /** Die Methode, die eine Ecke mit allem auf einmal nimmt */
    private static Method flat(Class<?> c) {
        if (c.isPrimitive()) return null;
        for (Method m : c.getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (m.getReturnType() != void.class || p.length != 11 && p.length != 14) continue;
            StringBuilder s = new StringBuilder();
            for (Class<?> x : p) s.append(x == float.class ? 'F' : x == int.class ? 'I' : '?');
            if (s.toString().equals("FFFIFFIIFFF") || s.toString().equals("FFFFFFFFFIIFFF")) return m;
        }
        return null;
    }

    private void bindVertex(Class<?> c) throws IllegalAccessException {
        Method m = flat(c);
        m.setAccessible(true);
        packed = m.getParameterTypes().length == 11;
        MethodType t = MethodType.methodType(void.class, m.getParameterTypes()).insertParameterTypes(0, Object.class);
        for (Class<?> i = c; ; i = i.getSuperclass()) { // über die Schnittstelle, denn nicht jeder Zeichner hat dieselbe Klasse
            if (i == null) { vertex = MethodHandles.lookup().unreflect(m).asType(t); return; }
            for (Class<?> f : i.getInterfaces()) { Method n = flat(f); if (n != null) { n.setAccessible(true); vertex = MethodHandles.lookup().unreflect(n).asType(t); return; } }
        }
    }

    /** Liest die Matrix spaltenweise. JOML (ab 1.19.3) legt sie so ab, Minecrafts eigene Klasse davor zeilenweise. */
    private float[] matrix(Object last) {
        try {
            if (matrixField == null) for (Field f : last.getClass().getDeclaredFields()) {
                List<Field> l = new ArrayList<>();
                for (Field x : f.getType().getDeclaredFields()) if (x.getType() == float.class && !Modifier.isStatic(x.getModifiers())) { x.setAccessible(true); l.add(x); }
                if (l.size() == 16) { f.setAccessible(true); matrixField = f; cells = l.toArray(new Field[0]); }
            }
            Object m = matrixField.get(last);
            float[] r = new float[16];
            boolean joml = matrixField.getType().getName().startsWith("org.joml.");
            for (int i = 0; i < 16; i++) r[joml ? i : i % 4 * 4 + i / 4] = cells[i].getFloat(m);
            return r;
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    private static final float[] ONE = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    private static float[] mul(float[] a, float[] b) { float[] r = new float[16]; for (int c = 0; c < 4; c++) for (int w = 0; w < 4; w++) for (int i = 0; i < 4; i++) r[c * 4 + w] += a[i * 4 + w] * b[c * 4 + i]; return r; }

    private static float[] move(float[] m, float x, float y, float z) { float[] r = m.clone(); for (int i = 0; i < 4; i++) r[12 + i] += m[i] * x + m[4 + i] * y + m[8 + i] * z; return r; }

    private static float[] scale(float[] m, float s) { float[] r = m.clone(); for (int i = 0; i < 12; i++) r[i] *= s; return r; }

    private static float[] turn(int axis, float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        return axis == 0 ? new float[] {1, 0, 0, 0, 0, c, s, 0, 0, -s, c, 0, 0, 0, 0, 1} : axis == 1 ? new float[] {c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1} : new float[] {c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    }
}
