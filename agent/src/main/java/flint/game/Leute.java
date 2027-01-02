package flint.game;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Andere Flint-Nutzer auf demselben Server: was sie tragen und welches Emote sie machen, und was sie von einem selbst sehen dürfen.
 * Wer was sieht, steht in teilen.txt im Flint-Ordner, die schreibt nur der Launcher. Die Namen der Freunde verlassen den PC nicht.
 */
final class Leute {
    private static final int MOST = 40, MOST_TAB = 300, VIELE = 1000;
    /** Der Otter vor den Namen in der Tab-Liste */
    private static final String[] OTTER = {".bb...bb.", "bdbbbbbdb", "bbbbbbbbb", "bkbbbbbkb", "bbwwnwwbb", "bwwwnwwwb", ".wwwwwww.", "..bwwwb.."};

    static final class Mensch {
        /** Die Figur in der Welt, null wenn gerade nicht da */
        Object entity; int id = -1;
        final Emotes.Play play = new Emotes.Play(); final Kosmetik.Wearer wearer;
        Mensch(Kosmetik k) { wearer = k.new Wearer(); }
    }

    private final Overlay o;
    private final Game g;
    private final Path file;
    private final Netz net = Netz.start();
    /** Nur wer Flint hat und wen man sehen darf */
    private final Map<String, Mensch> known = new HashMap<>();
    /** Wer gerade in der Nähe ist: UUID -> Figur */
    private Map<String, Object> near = new LinkedHashMap<>();
    private final int[] who = new int[Kosmetik.ARTEN.length];
    private final Set<String> friends = new HashSet<>();
    private boolean on = true;
    private long seen = -1, next, sentAt;
    /** Wer aus der Tab-Liste Flint hat: die ersten zehn Stellen der UUID */
    private final Set<Long> otters = new HashSet<>();
    private Set<Long> sentTab = new HashSet<>();
    private long tabNext, tabAt, me, lastRow;
    private Object server;
    private final List<int[]> rows = new ArrayList<>();
    private int tabWidth;
    private Gl.Tex otter;
    private String sentSee = "", sentWear = "", sentMore = "", emote = "-";
    /** Der Vermittler gibt auch Kopf und Rücken weiter. Er sagt das selbst an, ein älterer würde bei der Zeile auflegen. */
    private boolean more;
    /** Er nimmt auch lange Tab-Listen an, ein älterer würde bei mehr als 300 Namen auflegen. */
    private boolean many;

    Leute(Overlay o, String dir) { this.o = o; g = o.game; file = Paths.get(dir, "teilen.txt"); }

    /** Der Spieler, den Minecraft gerade zeichnet: die Figur selbst oder ab 1.21.2 ihr Zustand. null = kein anderer mit Flint. */
    Mensch find(Object what) {
        if (known.isEmpty() || what == null) return null;
        Object id = null;
        for (Mensch m : known.values()) {
            if (m.entity == null) continue;
            if (m.entity == what) return m;
            if (id == null && (id = g.field(what, "stateId")) == null) id = -2;
            if (id.equals(m.id)) return m;
        }
        return null;
    }

    java.util.Collection<Mensch> all() { return known.values(); }

    /** Das eigene Emote beginnt oder endet ("-"). */
    void emote(String name) { if (name.equals("-") && emote.equals("-")) return; emote = name; if (net != null && !sentSee.isEmpty()) net.send("emote " + name); }

    void tick() {
        if (net == null) return;
        for (String l; (l = net.in.poll()) != null; ) hear(l.split(" "));
        long n = System.currentTimeMillis();
        if (n < next) return;
        next = n + 500;
        read();
        look();
        Set<Long> tab = on ? tabIds(n) : new HashSet<>();
        if (on && (!near.isEmpty() || tab != null && tab.size() > 1)) net.want();
        if (!net.open()) return;
        if (tab != null && !sentTab.containsAll(tab) && n - tabAt > (tab.size() > MOST_TAB ? 30_000 : 15_000) || !on && !sentTab.isEmpty()) { // wer nur geht, ändert nichts: Er steht dann auch nicht mehr in der Liste
            StringBuilder b = new StringBuilder("liste "); for (long k : tab) b.append(String.format("%010x", k));
            if (on) net.send(b.toString()); else { net.send("liste " + String.format("%010x", me)); otters.clear(); }
            sentTab = tab; tabAt = n;
        }
        StringBuilder see = new StringBuilder("sehe"), wear = new StringBuilder("an");
        if (on) for (Map.Entry<String, Object> e : near.entrySet()) { see.append(' ').append(e.getKey()); if (friends.contains(name(e.getValue()))) see.append('*'); }
        for (int k = 0; k < 3; k++) { String id = o.kosmetik.worn(k); wear.append(' ').append(id.isEmpty() ? "-" : id).append(' ').append(who[k]); }
        if (!wear.toString().equals(sentWear)) net.send(sentWear = wear.toString());
        if (more) {
            StringBuilder b = new StringBuilder("mehr");
            for (int k = Kosmetik.KOPF; k <= Kosmetik.RUECKEN; k++) { String id = o.kosmetik.worn(k); b.append(' ').append(id.isEmpty() ? "-" : id).append(' ').append(who[k]); }
            if (!b.toString().equals(sentMore)) net.send(sentMore = b.toString());
        }
        if (!see.toString().equals(sentSee) && n - sentAt > 1500) { net.send(sentSee = see.toString()); sentAt = n; }
    }

    /** Eine Zeile vom Vermittler */
    void hear(String[] s) {
        if (s[0].equals("getrennt")) { known.clear(); otters.clear(); more = many = false; }
        else if (s[0].equals("da")) { sentSee = sentWear = sentMore = ""; more = many = false; sentTab = new HashSet<>(); sentAt = tabAt = tabNext = 0; next = 0; if (!emote.equals("-")) net.send("emote " + emote); }
        else if (s[0].equals("kann")) { more = Arrays.asList(s).contains("mehr"); many = Arrays.asList(s).contains("viele"); tabNext = 0; }
        else if (s[0].equals("auch") && s.length == 4) { Mensch m = known.get(s[1]); if (m != null) for (int k = 0; k < 2; k++) m.wearer.wear(Kosmetik.KOPF + k, s[2 + k]); }
        else if (s[0].equals("weg") && s.length == 2) known.remove(s[1]);
        else if (s[0].equals("mit") || s[0].equals("ohne")) for (int i = 1; i < s.length; i++) { long k = Long.parseLong(s[i], 16); if (s[0].equals("mit")) otters.add(k); else otters.remove(k); }
        else if (s[0].equals("von") && s.length == 7) {
            Mensch m = known.get(s[1]);
            if (m == null) { known.put(s[1], m = new Mensch(o.kosmetik)); place(s[1], m); }
            for (int k = 0; k < 3; k++) m.wearer.wear(k, s[2 + k]);
            try { o.emotes.other(m.play, s[5], Float.parseFloat(s[6])); } catch (NumberFormatException e) { } // dann ohne Emote
        }
    }

    private static long kurz(java.util.UUID id) { return id.getMostSignificantBits() >>> 24; }

    /** Alle echten Konten in der Tab-Liste samt einem selbst, alle zwei Sekunden, sonst null. Bei sehr vielen nehmen alle dieselben, sonst fänden sie sich nicht gegenseitig. */
    private Set<Long> tabIds(long n) {
        Object c = g.world ? g.connection() : null;
        if (c != server) { server = c; tabNext = tabAt = 0; }
        if (n < tabNext) return null;
        tabNext = n + 2000;
        java.util.TreeSet<Long> all = new java.util.TreeSet<>();
        if (c != null) for (Object p : g.tabList()) { java.util.UUID id = g.tabId(p); if (id != null && (id.version() == 4 || System.getProperty("flint.dev") != null)) all.add(kurz(id)); }
        String own = g.uuid();
        if (own.length() == 32) me = Long.parseLong(own.substring(0, 10), 16);
        Set<Long> r = new LinkedHashSet<>(); r.add(me);
        for (long k : all) if (r.size() < (many ? VIELE : MOST_TAB)) r.add(k);
        return r;
    }

    // ---- Die Tab-Liste zeichnet Minecraft. Flint lässt vor den Namen Platz und setzt den Otter am Ende des Bildes hinein. ----

    private boolean otter(Object info) { if (net == null || !on) return false; java.util.UUID id = g.tabId(info); return id != null && (otters.contains(kurz(id)) || kurz(id) == me); }

    void tab(int width) { tabWidth = width; rows.clear(); }

    /** Platz nur, wenn die Zeilen auch wirklich gemeldet werden. Manche Mods zeichnen sie selbst. */
    Object tabName(Object name, Object info) {
        if (System.currentTimeMillis() - lastRow > 1000 || !otter(info)) return name;
        Object r = g.before("   ", name); // drei Leerzeichen sind zwölf Pixel
        return r == null ? name : r;
    }

    void tabRow(int x, int y, Object info) { boolean fresh = System.currentTimeMillis() - lastRow > 1000; lastRow = System.currentTimeMillis(); if (!fresh && otter(info)) rows.add(new int[] {x, y}); }

    boolean rows() { return !rows.isEmpty(); }

    void drawTab(Gl gl) {
        if (rows.isEmpty()) return;
        if (otter == null) {
            otter = gl.new Tex(); Canvas c = new Canvas(9, 8);
            for (int y = 0; y < 8; y++) for (int x = 0; x < 9; x++) { int k = "bdwnk".indexOf(OTTER[y].charAt(x)); if (k >= 0) c.rect(x, y, 1, 1, new int[] {0xFF9A6540, 0xFF5E3A22, 0xFFECD2AE, 0xFF2B1A12, 0xFF1C120C}[k]); }
            otter.set(c);
        }
        int s = Math.max(1, Math.round((float) o.w() / Math.max(1, tabWidth)));
        for (int[] r : rows) gl.draw(otter, r[0] * s, r[1] * s, 9 * s, 8 * s, 1);
        rows.clear();
    }

    private void place(String uuid, Mensch m) { m.entity = near.get(uuid); Object id = g.call(m.entity, "getId"); m.id = id instanceof Integer ? (Integer) id : -1; }

    private void look() {
        Map<String, Object> all = new HashMap<>(), now = new LinkedHashMap<>();
        Object list = g.world ? g.field(g.level, "people") : null;
        if (list instanceof List) for (Object p : ((List<?>) list).toArray()) {
            if (p == null || p == g.player) continue;
            String id = g.uuid(p);
            if (id.length() == 32 && (id.charAt(12) == '4' || System.getProperty("flint.dev") != null)) all.put(id, p); // echte Konten, keine Figuren des Servers
        }
        for (String id : near.keySet()) if (now.size() < MOST && all.containsKey(id)) now.put(id, all.get(id)); // wer schon dabei ist, bleibt es
        if (now.size() < Math.min(MOST, all.size())) {
            List<String> rest = new ArrayList<>(all.keySet()); rest.removeAll(now.keySet());
            double[] me = g.position(); Map<String, Double> far = new HashMap<>();
            for (String id : rest) { double[] p = g.position(all.get(id)); far.put(id, me == null || p == null ? 1e9 : Kosmetik.dist(me, p)); }
            rest.sort(java.util.Comparator.comparing(far::get));
            for (String id : rest) if (now.size() < MOST) now.put(id, all.get(id));
        }
        near = now;
        for (Map.Entry<String, Mensch> e : known.entrySet()) place(e.getKey(), e.getValue());
    }

    /** Name ohne Farben, klein geschrieben */
    private String name(Object p) {
        Object profile = g.call(p, "profile"), n = g.call(profile, "profileName");
        return String.valueOf(n).toLowerCase(Locale.ROOT);
    }

    private void read() {
        try {
            long t = Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0;
            if (t == seen) return;
            Arrays.fill(who, 2); friends.clear(); on = true;
            if (t > 0) for (String l : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\\r?\\n")) {
                int i = l.indexOf('='); if (i < 0) continue;
                String k = l.substring(0, i), v = l.substring(i + 1).trim(); int kind = Arrays.asList(Kosmetik.ARTEN).indexOf(k);
                if (kind >= 0) who[kind] = v.equals("alle") ? 2 : v.equals("freunde") ? 1 : 0;
                else if (k.equals("freunde")) for (String f : v.split(",")) friends.add(f.trim().toLowerCase(Locale.ROOT));
                else if (k.equals("netz")) on = !v.equals("aus");
            }
            seen = t;
        } catch (IOException e) { } // der Launcher schreibt gerade, beim nächsten Mal klappt es
    }

    /** Für die Tests */
    String state() {
        StringBuilder b = new StringBuilder("netz=" + (net == null ? "ohne" : net.open()) + " nah=" + near.size() + " flint=" + known.size() + " tab=" + flint.Hooks.tab + " otter=" + otters.size() + " mehr=" + more);
        for (Mensch m : known.values()) b.append(" [da=").append(m.entity != null).append(' ').append(m.wearer.label()).append(' ').append(m.play.now == null ? "-" : m.play.now.name).append(']');
        return b.toString();
    }
}
