package flint.game;

import java.util.List;

/** Der Reiter Garderobe: links die eigene Figur zum Drehen, rechts alle Stücke einer Art mit Bild. Was es gibt und wie es aussieht, kommt nur aus Kosmetik. */
final class Kleiderschrank extends Menu.Seite {
    /** Breite der Figurfläche, Kacheln je Zeile mit Breite, Höhe und Abstand */
    private static final int BREIT = 88, REIHE = 3, KB = 68, KH = 48, LUECKE = 3, BILDB = 60, BILDH = 32, FH = Menu.LH - 42, BODEN = 117;
    /** Die Seite mit den gemerkten Kombinationen, sie zählt wie eine weitere Art */
    private static final int OUTFITS = Kosmetik.ARTEN.length;
    private static final String STERN = "...#... ...#... ####### .#####. ..###.. .##.##. .#...#.", PLUS = "....#.... ....#.... ....#.... ....#.... ######### ....#.... ....#.... ....#.... ....#....";
    private static final String KREUZ = "##.....## ###...### .###.###. ..#####.. ...###... ..#####.. .###.###. ###...### ##.....##";
    private final Overlay o;
    private final Kosmetik k;
    private final Menu menu;
    private int art;
    /** Der Name des Haustiers */
    private final Eingabe name = new Eingabe();
    private boolean laeuft, zieht, eigener;
    private float drehung = 25, ziel = 25, platz, tempo, schritt, zeit, gross = 3, breite = 10;
    private double griff;
    private long letzte, gemalt;
    private Gl owner;
    private Gl.Tex bild;
    private Gl.Tex[][] klein;
    /** Diese Bilder stimmen noch. Der eigene Umhang kann sich im Launcher ändern, deshalb gelten sie nur, solange das Menü offen ist. */
    private boolean[][] fertig = new boolean[Kosmetik.ARTEN.length][];
    private final java.util.Map<String, Gl.Tex> ganze = new java.util.HashMap<>();
    private final java.util.Set<String> frisch = new java.util.HashSet<>();
    private int fein;
    private Figur figur;

    Kleiderschrank(Overlay o, Menu menu) { this.o = o; this.menu = menu; k = o.kosmetik; x = Menu.X + Menu.LW - REIHE * (KB + LUECKE) + LUECKE; w = REIHE * (KB + LUECKE) - LUECKE; waehle(0); ziel = 25; }

    /** Über den Tieren ist noch Platz für den Namen. */
    private void waehle(int a) { art = a; ziel = hinten(a) ? 205 : 25; y = Menu.Y + (a == Kosmetik.HAUSTIER || a == OUTFITS ? 41 : 21); h = Menu.Y + Menu.LH - y; menu.oben(); }

    @Override String titel() { return "Garderobe"; }

    @Override String zeile() { return o.mods.kosmetik.available.getAsBoolean() ? "Ziehe die Figur mit der Maus, um sie zu drehen" : "Ohne Mod-Loader siehst du das nur hier, nicht im Spiel"; }

    @Override String tipp() { return name.an ? "Enter übernimmt, Esc verwirft" : art == OUTFITS ? "Ein Klick zieht das ganze Outfit an" : "Rechtsklick macht ein Stück zum Favoriten, Favoriten stehen vorn"; }

    @Override int hoechstens() { return ((art == OUTFITS ? Kosmetik.OUTFITS + 1 : k.count(art)) + REIHE - 1) / REIHE * (KH + LUECKE) + 12; }

    /** Umhang, Flügel und was auf dem Rücken sitzt, sieht man von hinten. */
    private static boolean hinten(int art) { return art == Kosmetik.UMHANG || art == Kosmetik.FLUEGEL || art == Kosmetik.RUECKEN; }

    @Override int bauen(Canvas fest, Canvas l) {
        boolean da = o.mods.kosmetik.on;
        menu.add(Menu.BACK, Menu.X + Menu.LW - 72, 11, 72, 17, da ? "Ausziehen" : "Anziehen", da ? "Blendet im Spiel alles aus der Garderobe aus, auch bei anderen" : "Die Garderobe ist aus, im Spiel trägst du gerade nichts davon", false, () -> { o.mods.kosmetik.on = !da; o.mods.save(); });
        fest.center(da ? "Ausschalten" : "Einschalten", Menu.X + Menu.LW - 36, 16, 0xFFFFFF);
        int breit = 0, n = Kosmetik.NAMEN.length;
        for (String s : Kosmetik.NAMEN) breit += Canvas.width(s);
        int rand = Math.max(2, (w - breit - 2 * (n - 1)) / n), at = x; // rechts und links zusammen
        for (int i = 0; i < n; i++) {
            int a = i, b = i == n - 1 ? x + w - at : Canvas.width(Kosmetik.NAMEN[i]) + rand;
            menu.add(Menu.BACK, at, Menu.Y, b, 16, Kosmetik.NAMEN[i], "", art == i, () -> waehle(a));
            Menu.label(fest, Kosmetik.NAMEN[i], at + b / 2, Menu.Y + 4, art == i);
            at += b + 2;
        }
        menu.fits(String.join("", Kosmetik.NAMEN), w - 2 * n - 2 * (n - 1));
        int u = Menu.Y + Menu.LH - 38, halb = (BREIT - 10) / 2;
        menu.add(Menu.BACK, Menu.X + 4, u, halb, 16, "Laufen", "Lässt die Figur laufen oder stehen", laeuft, () -> laeuft = !laeuft);
        Menu.label(fest, "Laufen", Menu.X + 4 + halb / 2, u + 4, laeuft); menu.fits("Laufen", halb - 2);
        menu.add(Menu.BACK, Menu.X + 6 + halb, u, halb, 16, "Zufall", "Würfelt ein Outfit, am liebsten aus deinen Favoriten", false, () -> { k.zufall(); angezogen(); });
        Menu.label(fest, "Zufall", Menu.X + 6 + halb + halb / 2, u + 4, false); menu.fits("Zufall", halb - 2);
        menu.add(Menu.BACK, Menu.X + 4, u + 18, BREIT - 8, 16, "Outfits", "Ganze Kombinationen merken und mit einem Klick wechseln", art == OUTFITS, () -> waehle(OUTFITS));
        Menu.label(fest, "Outfits", Menu.X + BREIT / 2, u + 22, art == OUTFITS);
        if (art == OUTFITS) return outfits(fest, l);
        if (art == Kosmetik.HAUSTIER) {
            fest.text("Name", x + 2, Menu.Y + 24, Menu.TEXT);
            menu.add(Menu.FIELD, x + 32, Menu.Y + 20, w - 32, 16, "Feld Tiername", "So heißt dein Haustier. Klicken und tippen", name.an, () -> name.rein(k.name())).still = true;
            menu.fits(name.male(fest, x + 32, Menu.Y + 20, name.an, k.name(), "Noch kein Name"), w - 38);
        }
        int nr = 0;
        for (int i : k.folge(art)) {
            int a = art, c = i, kx = nr % REIHE * (KB + LUECKE), ky = nr++ / REIHE * (KH + LUECKE); String name = k.label(art, i); boolean an = k.chosen(art) == i;
            menu.add(Menu.TILE, kx, ky, KB, KH, name, "", an, () -> { k.pick(a, c); breite = 10; if (c > 0 && !o.mods.kosmetik.on) { o.mods.kosmetik.on = true; o.mods.save(); } ziel = hinten(a) ? 205 : 25; }).right = () -> k.favorisiere(a, c);
            if (k.favorit(art, i)) l.icon(STERN, kx + KB - 11, ky + 4, Menu.ACCENT);
            if (i == 0) l.icon(KREUZ, kx + KB / 2 - 4, ky + 14, Menu.DIM);
            menu.fits(name, KB - 1);
            l.center(Punkteseite.kurz(name, KB - 1), kx + KB / 2, ky + KH - 11, an ? Menu.ACCENT : Menu.TEXT);
        }
        if (nr == 1) l.text("Hier kommt bald etwas", 0, KH + 8, Menu.DIM);
        return (nr + REIHE - 1) / REIHE * (KH + LUECKE) - LUECKE;
    }

    private void angezogen() { breite = 10; if (!o.mods.kosmetik.on) { o.mods.kosmetik.on = true; o.mods.save(); } }

    private Kosmetik.Outfit getragen() { for (Kosmetik.Outfit a : k.outfits) if (k.an(a)) return a; return null; }

    private int outfits(Canvas fest, Canvas l) {
        Kosmetik.Outfit jetzt = getragen();
        if (jetzt != null) {
            menu.add(Menu.FIELD, x, Menu.Y + 20, w - 60, 16, "Feld Outfitname", "So heißt dieses Outfit. Klicken und tippen", name.an, () -> name.rein(jetzt.name)).still = true;
            menu.fits(name.male(fest, x, Menu.Y + 20, name.an, jetzt.name, ""), w - 66);
            menu.add(Menu.BACK, x + w - 57, Menu.Y + 20, 57, 16, "Outfit löschen", "Nur die Kombination, die Stücke bleiben", false, () -> k.loesche(jetzt));
            Menu.label(fest, "Löschen", x + w - 29, Menu.Y + 24, false); menu.fits("Löschen", 55);
        } else fest.text("Was du trägst, ist noch nicht gemerkt", x + 2, Menu.Y + 24, Menu.DIM);
        int nr = 0;
        for (Kosmetik.Outfit a : k.outfits) {
            int kx = nr % REIHE * (KB + LUECKE), ky = nr++ / REIHE * (KH + LUECKE);
            menu.add(Menu.TILE, kx, ky, KB, KH, a.name, "", a == jetzt, () -> { k.trage(a); angezogen(); });
            l.center(Punkteseite.kurz(Sprache.roh(a.name), KB - 1), kx + KB / 2, ky + KH - 11, a == jetzt ? Menu.ACCENT : Menu.TEXT);
        }
        if (jetzt == null && nr < Kosmetik.OUTFITS) {
            int kx = nr % REIHE * (KB + LUECKE), ky = nr++ / REIHE * (KH + LUECKE);
            menu.add(Menu.TILE, kx, ky, KB, KH, "Merken", "Merkt sich, was du gerade trägst", false, () -> k.merke());
            l.icon(PLUS, kx + KB / 2 - 4, ky + 14, Menu.ACCENT); l.center("Merken", kx + KB / 2, ky + KH - 11, Menu.TEXT);
        }
        return (nr + REIHE - 1) / REIHE * (KH + LUECKE) - LUECKE;
    }

    /** Je Outfit ein Bild aus allem, was dazugehört. Dieselbe Kombination hat immer dasselbe Bild. */
    private void outfitBilder(Gl gl, float x, float y, int u, float f) {
        int nr = 0; long t = System.nanoTime();
        for (Kosmetik.Outfit a : k.outfits) {
            int p = nr++; String s = String.join(",", a.ids); Gl.Tex b = ganze.get(s);
            if (!frisch.contains(s)) {
                if (System.nanoTime() - t > 3_000_000L) continue;
                Figur g = new Figur(BILDB * fein, BILDH * fein); List<Kosmetik.Lage> alles = k.bild(a);
                g.passend(205, 8, fein, z -> male(z, alles, Figur.EINS, Figur.EINS));
                if (b == null) ganze.put(s, b = gl.new Tex());
                b.set(g.bild); frisch.add(s);
            }
            gl.draw(b, x + (p % REIHE * (KB + LUECKE) + (KB - BILDB) / 2) * u, y + (p / REIHE * (KH + LUECKE) + 3) * u, BILDB * u, BILDH * u, f);
        }
    }

    private void texturen(Gl gl, int u) {
        int f = Figur.fein(u);
        if (owner == gl && fein == f) return;
        owner = gl; fein = f; bild = gl.new Tex(); klein = new Gl.Tex[Kosmetik.ARTEN.length][]; figur = new Figur(BREIT * f, FH * f); gemalt = 0; ganze.clear(); frisch.clear();
        for (int i = 0; i < klein.length; i++) { klein[i] = new Gl.Tex[k.count(i)]; fertig[i] = new boolean[k.count(i)]; }
    }

    /** Die kleinen Bilder entstehen erst, wenn man sie sieht, je Bild des Spiels nur wenige. */
    @Override void bilder(Gl gl, float x, float y, int u, float f) {
        texturen(gl, u);
        if (art == OUTFITS) { outfitBilder(gl, x, y, u, f); return; }
        long t = System.nanoTime(); int nr = 0;
        for (int i : k.folge(art)) {
            if (i == 0) { nr++; continue; }
            int p = nr++, a = art, n = i; Gl.Tex b = klein[art][i];
            if (!fertig[art][i]) {
                if (System.nanoTime() - t > 3_000_000L) { if (b == null) continue; break; }
                Figur g = new Figur(BILDB * fein, BILDH * fein);
                g.passend(hinten(a) ? 180 : 28, hinten(a) ? 0 : 12, fein, z -> male(z, k.einzeln(a, n), Figur.EINS, Figur.EINS));
                if (b == null) b = klein[art][i] = gl.new Tex();
                b.set(g.bild); fertig[art][i] = true;
            }
            gl.draw(b, x + (p % REIHE * (KB + LUECKE) + (KB - BILDB) / 2) * u, y + (p / REIHE * (KH + LUECKE) + 3) * u, BILDB * u, BILDH * u, f);
        }
    }

    /** So weit ragt etwas zur Seite, wie man die Figur auch dreht. Mit großen Flügeln wird sie dann kleiner gezeigt. */
    static float breite(List<Kosmetik.Lage> l) {
        float r = 100;
        for (Kosmetik.Lage s : l) for (int q = 0; q < s.n * 15; q += 15) for (int e = q; e < q + 12; e += 3) {
            float a = s.v[e], b = s.v[e + 1], c = s.v[e + 2], x = s.m[0] * a + s.m[4] * b + s.m[8] * c + s.m[12], z = s.m[2] * a + s.m[6] * b + s.m[10] * c + s.m[14];
            r = Math.max(r, x * x + z * z);
        }
        return (float) Math.sqrt(r);
    }

    private static void male(Figur f, List<Kosmetik.Lage> l, float[] rumpf, float[] kopf) { for (Kosmetik.Lage s : l) f.flaechen(s.v, s.rgb, s.n, Figur.mal(s.kopf ? kopf : rumpf, s.m)); }

    private void fertig() {
        if (name.an && art == OUTFITS) { Kosmetik.Outfit a = getragen(); if (a != null && !name.text.trim().equals(a.name)) k.nenne(a, name.text); }
        else if (name.an && !name.text.trim().equals(k.name())) k.name(name.text);
        name.an = false;
    }

    @Override boolean taste(int t, int ch) {
        if (!name.an) return false;
        if (t == 256) name.an = false;
        else if (t == 257 || t == 335) fertig();
        else name.tippe(o, t, ch, s -> s.length() <= Kosmetik.NAME && !s.startsWith(" ") && !s.contains("  ") && (art == OUTFITS ? Kosmetik.outfitName(s) : Kosmetik.clean(s)).equals(s.trim()));
        return true;
    }

    @Override void maus(boolean an, int x, int y) { if (an) fertig(); zieht = an && x >= Menu.X && x < Menu.X + BREIT && y >= Menu.Y && y < Menu.Y + Menu.LH - 40; griff = o.p.mx; }

    @Override void zu() { fertig(); zieht = false; for (boolean[] b : fertig) if (b != null) java.util.Arrays.fill(b, false); frisch.clear(); }

    @Override void rest(Gl gl, int x, int y, int u, float f) {
        texturen(gl, u);
        long t = System.nanoTime();
        float dt = Math.min(.1f, (t - letzte) / 1e9f), weich = 1 - (float) Math.exp(-dt * 9);
        letzte = t; zeit += dt;
        boolean da = k.there(Kosmetik.UMHANG, k.count(Kosmetik.UMHANG) - 1);
        if (da != eigener) { eigener = da; menu.neu(); } // gerade im Launcher gewählt oder entfernt
        if (zieht) { drehung += (float) (o.p.mx - griff) / u * 2.2f; griff = o.p.mx; ziel = drehung; }
        else drehung += (((ziel - drehung + 180) % 360 + 360) % 360 - 180) * weich; // der kürzere Weg
        boolean tier = o.mods.kosmetik.on && k.chosen(Kosmetik.HAUSTIER) > 0;
        platz += ((tier ? 1 : 0) - platz) * weich; tempo += ((laeuft ? 1 : 0) - tempo) * weich; schritt += dt * (.2f + 1.1f * tempo);
        float px = x + Menu.X * u, py = y + Menu.Y * u;
        gl.round(px, py, BREIT * u, Menu.LH * u, 5 * u, 0, 0x22FFFFFF, 0x0AFFFFFF, f);
        float links = Math.max(breite, 18.5f * platz); // links steht auch noch das Tier
        gross += (Math.max(2.1f, Math.min(3 - .25f * platz, (BREIT - 2) / (breite + links))) - gross) * weich; // die Spitzen großer Flügel dürfen am Rand verschwinden, sonst wird die Figur winzig
        float mitte = Math.max(BREIT / 2f, 1 + 18.5f * platz * gross), boden = BODEN - 16 * (3 - gross);
        gl.round(px + (mitte - 20) * u, py + (boden - 5) * u, 40 * u, 9 * u, 4.5f * u, 0, 0x50000000, 0x50000000, f); // Schatten am Boden
        if (t - gemalt >= 20_000_000L) {
            gemalt = t;
            figur.neu(drehung, 9, gross * fein, mitte * fein, boden * fein, 24);
            float[][] p = haltung(); float[] rumpf = Figur.lage(1, p, 1), kopf = Figur.lage(0, p, 1);
            figur.koerper(o.skins.skin(gl), p, 1);
            List<Kosmetik.Lage> alles = k.getragen(tier), ohne = tier ? k.getragen(false) : alles;
            male(figur, ohne, rumpf, kopf);
            breite = Math.max(breite, breite(ohne)); // das Größte zählt, sonst pumpt die Figur mit dem Flügelschlag
            if (tier) { // bleibt links vorn stehen und dreht sich dort mit. Kosmetik stellt es hinten in der Liste auf die andere Seite
                float[] m = Figur.mal(Figur.dreh(1, -Figur.rad(drehung)), Figur.mal(Figur.schieb(Figur.EINS, -13, 0, -11), Figur.schieb(Figur.dreh(1, Figur.rad(drehung)), -15, 0, 3)));
                male(figur, alles.subList(ohne.size(), alles.size()), m, m);
            }
            bild.set(figur.bild);
        }
        gl.draw(bild, px, py, BREIT * u, FH * u, f);
    }

    /** Steht und atmet oder läuft, tempo blendet dazwischen über. */
    private float[][] haltung() {
        float[][] p = new float[8][6];
        float s = (float) Math.sin(schritt * 2 * Math.PI), a = (float) Math.sin(zeit * 1.6), r = 1 - tempo;
        p[4][0] = 34 * s * tempo; p[5][0] = -p[4][0]; p[2][0] = -30 * s * tempo + 2 * a * r; p[3][0] = 30 * s * tempo - 2 * a * r;
        p[2][2] = 3 + 1.2f * a; p[3][2] = -p[2][2]; p[0][0] = 1.5f * a * r; p[0][1] = 5 * (float) Math.sin(zeit * .7) * r; p[7][4] = -.8f * Math.abs(s) * tempo;
        return p;
    }

    /** Für die Tests */
    String state() { return "art=" + (art == OUTFITS ? "Outfits" : Kosmetik.NAMEN[art]) + " drehung=" + Math.round(drehung) + " skin=" + o.skins.woher; }
}
