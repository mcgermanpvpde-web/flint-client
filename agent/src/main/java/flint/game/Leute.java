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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Andere Flint-Nutzer auf demselben Server: was sie tragen und welches Emote sie machen, und was sie von einem selbst sehen dürfen.
 * Wer was sieht, steht in teilen.txt im Flint-Ordner, die schreibt nur der Launcher. Die Namen der Freunde verlassen den PC nicht.
 */
final class Leute {
    private static final int MOST = 40;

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
    private final int[] who = new int[3];
    private final Set<String> friends = new HashSet<>();
    private boolean on = true;
    private long seen = -1, next, sentAt;
    private String sentSee = "", sentWear = "", emote = "-";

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
        if (!near.isEmpty() && on) net.want();
        if (!net.open()) return;
        StringBuilder see = new StringBuilder("sehe"), wear = new StringBuilder("an");
        if (on) for (Map.Entry<String, Object> e : near.entrySet()) { see.append(' ').append(e.getKey()); if (friends.contains(name(e.getValue()))) see.append('*'); }
        for (int k = 0; k < 3; k++) { String id = o.kosmetik.worn(k); wear.append(' ').append(id.isEmpty() ? "-" : id).append(' ').append(who[k]); }
        if (!wear.toString().equals(sentWear)) net.send(sentWear = wear.toString());
        if (!see.toString().equals(sentSee) && n - sentAt > 1500) { net.send(sentSee = see.toString()); sentAt = n; }
    }

    private void hear(String[] s) {
        if (s[0].equals("getrennt")) known.clear();
        else if (s[0].equals("da")) { sentSee = sentWear = ""; sentAt = 0; next = 0; if (!emote.equals("-")) net.send("emote " + emote); }
        else if (s[0].equals("weg") && s.length == 2) known.remove(s[1]);
        else if (s[0].equals("von") && s.length == 7) {
            Mensch m = known.get(s[1]);
            if (m == null) { known.put(s[1], m = new Mensch(o.kosmetik)); place(s[1], m); }
            for (int k = 0; k < 3; k++) m.wearer.wear(k, s[2 + k]);
            try { o.emotes.other(m.play, s[5], Float.parseFloat(s[6])); } catch (NumberFormatException e) { } // dann ohne Emote
        }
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
            Arrays.fill(who, 0); friends.clear(); on = true;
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
        StringBuilder b = new StringBuilder("netz=" + (net == null ? "ohne" : net.open()) + " nah=" + near.size() + " flint=" + known.size());
        for (Mensch m : known.values()) b.append(" [da=").append(m.entity != null).append(' ').append(m.wearer.label()).append(' ').append(m.play.now == null ? "-" : m.play.now.name).append(']');
        return b.toString();
    }
}
