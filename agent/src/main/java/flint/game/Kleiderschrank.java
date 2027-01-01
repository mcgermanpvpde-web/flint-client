package flint.game;

import java.util.List;

/** Der Reiter Garderobe: links die eigene Figur zum Drehen, rechts alle Stücke einer Art mit Bild. Was es gibt und wie es aussieht, kommt nur aus Kosmetik. */
final class Kleiderschrank extends Menu.Seite {
    /** Breite der Figurfläche, Kacheln je Zeile mit Breite, Höhe und Abstand */
    private static final int BREIT = 88, REIHE = 3, KB = 68, KH = 48, LUECKE = 3, BILDB = 60, BILDH = 32, BODEN = 130;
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
    private int fein;
    private Figur figur;

    Kleiderschrank(Overlay o, Menu menu) { this.o = o; this.menu = menu; k = o.kosmetik; x = Menu.X + Menu.LW - REIHE * (KB + LUECKE) + LUECKE; w = REIHE * (KB + LUECKE) - LUECKE; waehle(0); ziel = 25; }

    /** Über den Tieren ist noch Platz für den Namen. */
    private void waehle(int a) { art = a; ziel = hinten(a) ? 205 : 25; y = Menu.Y + (a == Kosmetik.HAUSTIER ? 41 : 21); h = Menu.Y + Menu.LH - y; menu.oben(); }

    @Override String titel() { return "Garderobe"; }

    @Override String zeile() { return o.mods.kosmetik.available.getAsBoolean() ? "Ziehe die Figur mit der Maus, um sie zu drehen" : "Ohne Mod-Loader siehst du das nur hier, nicht im Spiel"; }

    @Override String tipp() { return name.an ? "Enter übernimmt, Esc verwirft" : "Skin und eigene Umhänge wählst du im Launcher"; }

    @Override int hoechstens() { return (k.count(art) + REIHE - 1) / REIHE * (KH + LUECKE) + 12; }

    /** Umhang, Flügel und was auf dem Rücken sitzt, sieht man von hinten. */
    private static boolean hinten(int art) { return art == Kosmetik.UMHANG || art == Kosmetik.FLUEGEL || art == Kosmetik.RUECKEN; }

    @Override int bauen(Canvas fest, Canvas l) {
        if (!o.mods.kosmetik.on) { menu.add(Menu.BACK, Menu.X + Menu.LW - 72, 11, 72, 17, "Anziehen", "Das Modul Garderobe ist aus, im Spiel trägst du gerade nichts davon", false, () -> { o.mods.kosmetik.on = true; o.mods.save(); }); fest.center("Einschalten", Menu.X + Menu.LW - 36, 16, 0xFFFFFF); }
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
        menu.add(Menu.BACK, Menu.X + 4, Menu.Y + Menu.LH - 20, BREIT - 8, 16, "Laufen", "Lässt die Figur laufen oder stehen", laeuft, () -> laeuft = !laeuft);
        Menu.label(fest, "Laufen", Menu.X + BREIT / 2, Menu.Y + Menu.LH - 16, laeuft);
        if (art == Kosmetik.HAUSTIER) {
            fest.text("Name", x + 2, Menu.Y + 24, Menu.TEXT);
            menu.add(Menu.FIELD, x + 32, Menu.Y + 20, w - 32, 16, "Feld Tiername", "So heißt dein Haustier. Klicken und tippen", name.an, () -> name.rein(k.name())).still = true;
            menu.fits(name.male(fest, x + 32, Menu.Y + 20, name.an, k.name(), "Noch kein Name"), w - 38);
        }
        int nr = 0;
        for (int i = 0; i < k.count(art); i++) {
            if (!k.there(art, i)) continue;
            int a = art, c = i, kx = nr % REIHE * (KB + LUECKE), ky = nr++ / REIHE * (KH + LUECKE); String name = k.label(art, i); boolean an = k.chosen(art) == i;
            menu.add(Menu.TILE, kx, ky, KB, KH, name, "", an, () -> { k.pick(a, c); breite = 10; if (c > 0 && !o.mods.kosmetik.on) { o.mods.kosmetik.on = true; o.mods.save(); } ziel = hinten(a) ? 205 : 25; });
            if (i == 0) l.icon(KREUZ, kx + KB / 2 - 4, ky + 14, Menu.DIM);
            menu.fits(name, KB - 1);
            l.center(Punkteseite.kurz(name, KB - 1), kx + KB / 2, ky + KH - 11, an ? Menu.ACCENT : Menu.TEXT);
        }
        if (nr == 1) l.text("Hier kommt bald etwas", 0, KH + 8, Menu.DIM);
        return (nr + REIHE - 1) / REIHE * (KH + LUECKE) - LUECKE;
    }

    private void texturen(Gl gl, int u) {
        int f = Figur.fein(u);
        if (owner == gl && fein == f) return;
        owner = gl; fein = f; bild = gl.new Tex(); klein = new Gl.Tex[Kosmetik.ARTEN.length][]; figur = new Figur(BREIT * f, (Menu.LH - 24) * f); gemalt = 0;
        for (int i = 0; i < klein.length; i++) { klein[i] = new Gl.Tex[k.count(i)]; fertig[i] = new boolean[k.count(i)]; }
    }

    /** Die kleinen Bilder entstehen erst, wenn man sie sieht, je Bild des Spiels nur wenige. */
    @Override void bilder(Gl gl, float x, float y, int u, float f) {
        texturen(gl, u);
        long t = System.nanoTime(); int nr = 1;
        for (int i = 1; i < klein[art].length; i++) {
            if (!k.there(art, i)) continue;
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

    private void fertig() { if (name.an && !name.text.trim().equals(k.name())) k.name(name.text); name.an = false; }

    @Override boolean taste(int t, int ch) {
        if (!name.an) return false;
        if (t == 256) name.an = false;
        else if (t == 257 || t == 335) fertig();
        else name.tippe(o, t, ch, s -> s.length() <= Kosmetik.NAME && !s.startsWith(" ") && !s.contains("  ") && Kosmetik.clean(s).equals(s.trim()));
        return true;
    }

    @Override void maus(boolean an, int x, int y) { if (an) fertig(); zieht = an && x >= Menu.X && x < Menu.X + BREIT && y >= Menu.Y && y < Menu.Y + Menu.LH - 22; griff = o.p.mx; }

    @Override void zu() { fertig(); zieht = false; for (boolean[] b : fertig) if (b != null) java.util.Arrays.fill(b, false); }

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
        gl.draw(bild, px, py, BREIT * u, (Menu.LH - 24) * u, f);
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
    String state() { return "art=" + Kosmetik.NAMEN[art] + " drehung=" + Math.round(drehung) + " skin=" + o.skins.woher; }
}
