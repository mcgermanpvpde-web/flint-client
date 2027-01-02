package flint.game;

import java.util.List;

/** Im Menü: die eigene Welt für Freunde öffnen, die nicht im selben Haus sitzen. */
final class Freundeseite extends Menu.Seite {
    private final Overlay o;
    private final Menu menu;
    private final Gastgeber w;
    private long next, sagtBis;
    private String sagt = "";

    Freundeseite(Overlay o, Menu menu) { this.o = o; this.menu = menu; w = o.gastgeber; }

    @Override String titel() { return "Für Freunde"; }

    @Override String zeile() { return w.stand() == Gastgeber.Stand.OFFEN ? "Deine Welt ist offen, auch übers Internet" : "Freunde spielen in deiner Welt mit, egal wo sie wohnen"; }

    @Override String tipp() { return "Die Verbindung macht der Mod e4mc von skyevg"; }

    @Override String sagt() { return System.currentTimeMillis() < sagtBis ? sagt : ""; }

    @Override int hoechstens() { return 8 * 25; }

    private int y;

    private void text(Canvas c, int farbe, String... s) { for (String z : s) { menu.fits(z, Menu.LW - 9); c.text(z, 9, y + 3, farbe); y += 12; } y += 5; }

    private void knopf(Canvas c, String titel, String tipp, String knopf, Runnable r) { int i = (y + 24) / 25; menu.button(c, i, titel, tipp, knopf, () -> { r.run(); menu.neu(); }); y = i * 25 + 25; }

    @Override int bauen(Canvas fest, Canvas c) {
        y = 0;
        switch (w.stand()) {
            case OHNE_MOD:
                text(c, 0xFFFFFF, "In diesem Profil fehlt der Mod e4mc");
                text(c, Menu.TEXT, "Klicke im Launcher beim Profil auf Neu einrichten,", "dann holt Flint ihn dazu.");
                text(c, Menu.DIM, "Es gibt ihn für Minecraft 1.18 bis 26.3", "mit Fabric, NeoForge oder Forge."); break;
            case OHNE_WELT: text(c, 0xFFFFFF, "Öffne zuerst eine eigene Welt"); text(c, Menu.TEXT, "Das geht nur im Einzelspieler, nicht auf einem Server."); break;
            case ZU:
                knopf(c, "Deine Welt", "Du bekommst eine Adresse, die du Freunden schickst", "Öffnen", w::oeffne);
                if (!w.imNetz()) knopf(c, "Befehle für Gäste", "Gäste dürfen dann zum Beispiel den Spielmodus ändern", w.cheats ? "An" : "Aus", () -> w.cheats = !w.cheats);
                text(c, Menu.TEXT, "Jeder mit der Adresse kann beitreten. Gib sie nur weiter,", "wenn du jemandem vertraust.", "Offen ist die Welt nur, solange du darin spielst.");
                text(c, Menu.DIM, "Die Daten laufen über Server von e4mc.link."); break;
            case STARTET:
                knopf(c, "Verbindung wird aufgebaut", "Bricht das Öffnen ab", "Abbrechen", w::schliesse);
                text(c, Menu.DIM, "Das dauert meist nur ein paar Sekunden."); break;
            case OFFEN: {
                knopf(c, Punkteseite.kurz(Sprache.roh(w.adresse()), 184), "Kopiert die Adresse, schicke sie deinen Freunden", "Kopieren", () -> { o.p.copy(w.adresse()); sagt = "Kopiert. Schicke die Adresse deinen Freunden"; sagtBis = System.currentTimeMillis() + 4000; });
                List<String> l = w.gaeste();
                knopf(c, l.isEmpty() ? "Noch niemand da" : Punkteseite.kurz(Sprache.roh(String.join(", ", l)), 184), "Trennt alle, die übers Internet da sind", "Schließen", w::schliesse);
                text(c, Menu.TEXT, "Freunde klicken auf Mehrspieler, Direkt verbinden und", "fügen die Adresse ein. Flint brauchen sie dafür nicht.");
                text(c, Menu.DIM, "Nötig ist dieselbe Minecraft-Version. Mods mit neuen", "Blöcken oder Tieren brauchen sie auch."); break;
            }
            case FEHLER:
                knopf(c, "Das hat nicht geklappt", "Baut die Verbindung neu auf", "Noch mal", w::oeffne);
                text(c, Menu.TEXT, "Prüfe dein Internet und versuche es noch einmal.", "Manche Schul- und Firmennetze sperren so etwas."); break;
        }
        return y;
    }

    @Override void rest(Gl gl, int x, int y, int u, float f) { long n = System.currentTimeMillis(); if (n >= next) { next = n + 500; menu.neu(); } }
}
