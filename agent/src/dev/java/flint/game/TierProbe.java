package flint.game;

import java.util.function.Predicate;

/** Prüft Tier ohne Minecraft in einer kleinen Klötzchenwelt. java -cp <Klassen> flint.game.TierProbe */
final class TierProbe {
    /** Blöcke als "x y z" in ganzen Zahlen: fest und Wasser */
    static final class Klotz implements Tier.Welt {
        final Predicate<int[]> fest, nass; long calls;
        Klotz(Predicate<int[]> fest, Predicate<int[]> nass) { this.fest = fest; this.nass = nass; }
        private boolean any(Predicate<int[]> was, double x, double y, double z, double r, double h) {
            calls++;
            for (int a = (int) Math.floor(x - r + 1e-7); a <= Math.floor(x + r - 1e-7); a++) for (int b = (int) Math.floor(y + 1e-7); b <= Math.floor(y + h - 1e-7); b++) for (int c = (int) Math.floor(z - r + 1e-7); c <= Math.floor(z + r - 1e-7); c++) if (was.test(new int[] {a, b, c})) return true;
            return false;
        }
        @Override public boolean free(double x, double y, double z, double r, double h) { return !any(fest, x, y, z, r, h); }
        @Override public boolean water(double x, double y, double z, double r, double h) { return any(nass, x, y, z, r, h); }
    }

    static int fehler;
    static void soll(boolean ok, String was) { if (!ok) fehler++; System.out.println((ok ? "ok      " : "FALSCH  ") + was); }

    static Tier tier; static Klotz w; static double[] p; static double maxStep, maxUp, nearest; static boolean stuckIn, jumped; static int warps;
    static void neu(Klotz k, boolean flies, double x, double y, double z) { w = k; tier = new Tier(k, flies, 1); p = new double[] {x, y, z}; tier.place(p, 0); reset(); }
    static void reset() { maxStep = maxUp = 0; nearest = 99; stuckIn = jumped = false; warps = 0; }
    /** Lässt den Spieler so viele Schritte mit diesem Tempo laufen. */
    static void lauf(int n, double vx, double vy, double vz, double yaw, boolean busy) {
        for (int i = 0; i < n; i++) {
            p[0] += vx * .05; p[1] += vy * .05; p[2] += vz * .05; double x = tier.x, y = tier.y, z = tier.z; tier.tick(.05f, p, yaw, busy);
            double d = Math.hypot(tier.x - x, tier.z - z); if (d > 1) warps++; else { maxStep = Math.max(maxStep, d); maxUp = Math.max(maxUp, tier.y - y); }
            nearest = Math.min(nearest, far()); if (!w.free(tier.x, tier.y + .03, tier.z, .2, .5)) stuckIn = true;
        }
    }
    static double far() { return Math.hypot(tier.x - p[0], tier.z - p[2]); }

    public static void main(String[] a) {
        Predicate<int[]> nie = b -> false, flach = b -> b[1] < 0;
        for (boolean flies : new boolean[] {false, true}) {
            String n = flies ? "fliegt: " : "läuft: ";
            neu(new Klotz(flach, nie), flies, .5, 0, .5); soll(tier.z < p[2] && far() < 2.5, n + "erscheint schräg hinter dir");
            lauf(20, 0, 0, 0, 0, false); double x = tier.x, z = tier.z; for (int i = 0; i < 80; i++) lauf(1, 0, 0, 0, i * 30, false); soll(Math.hypot(tier.x - x, tier.z - z) < .05, n + "Umsehen bewegt es nicht");
            lauf(200, 0, 0, 0, 0, false); soll(tier.sitting(), n + "setzt sich"); lauf(1200, 0, 0, 0, 0, false); soll(tier.sleeping(), n + "schläft ein");
            reset(); lauf(100, 0, 0, 4.3, 0, false); soll(warps == 0 && far() < 3.2 && !tier.sitting(), n + "folgt beim Gehen, Abstand " + r(far())); soll(tier.z < p[2] - .3, n + "bleibt dabei hinter dir");
            reset(); lauf(100, 0, 0, 5.6, 0, false); soll(warps == 0 && far() < 4, n + "folgt beim Rennen, Abstand " + r(far()) + ", höchstens " + r(maxStep * 20) + " Blöcke/s");
            lauf(40, 0, 0, 0, 0, false); double dx = tier.x - p[0], dz = tier.z - p[2], d = Math.hypot(dx, dz); reset(); double[] weg = {tier.x, tier.z}; lauf((int) (d / 4.3 * 20) + 6, dx / d * 4.3, 0, dz / d * 4.3, 0, false); soll(nearest > .45 && Math.hypot(tier.x - weg[0], tier.z - weg[1]) > .5, n + "weicht aus, am nächsten " + r(nearest));
            neu(new Klotz(flach, nie), flies, .5, 0, .5); tier.x = .5; tier.z = 2.3; tier.y = flies ? 1.1 : 0; lauf(10, 0, 0, 0, 0, false); lauf(60, 0, 0, 0, 0, true); soll(tier.z < p[2] + .6, n + "räumt beim Abbauen das Bild, steht bei " + r(tier.x) + " " + r(tier.z));
            neu(new Klotz(b -> b[1] < 0 || b[2] >= 6 && b[1] < 1 || b[2] >= 12 && b[1] < 2, nie), flies, .5, 0, .5); reset(); lauf(28, 0, 0, 4, 0, false); lauf(5, 0, 4, 4, 0, false); lauf(25, 0, 0, 4, 0, false); lauf(5, 0, 4, 4, 0, false); lauf(40, 0, 0, 4, 0, false); lauf(40, 0, 0, 0, 0, false);
            soll(warps == 0 && Math.abs(tier.y - 2) < (flies ? 1.6 : .05) && !stuckIn && maxUp < .5, n + "springt zwei Stufen hinauf, steht auf " + r(tier.y) + ", höchstens " + r(maxUp) + " je Schritt, neu gesetzt " + warps + "-mal, in der Wand " + stuckIn);
            reset(); lauf(40, 0, 0, -4, 180, false); p[1] = 1; lauf(30, 0, 0, -4, 180, false); p[1] = 0; lauf(40, 0, 0, -4, 180, false); lauf(40, 0, 0, 0, 0, false); soll(warps == 0 && Math.abs(tier.y) < (flies ? 1.6 : .05) && !stuckIn, n + "und wieder hinunter, steht auf " + r(tier.y));
            neu(new Klotz(b -> b[1] < 0 || b[2] == 8 && b[0] != 3 && b[1] < 4, nie), flies, .5, 0, .5); reset(); lauf(30, 2, 0, 4, 0, false); lauf(12, 0, 0, 4, 0, false); lauf(80, 0, 0, 4, 0, false); lauf(60, 0, 0, 0, 0, false); soll(!stuckIn && far() < 3.5 && tier.z > 9, n + "kommt durch die Lücke in der Wand, neu gesetzt " + warps + "-mal");
            neu(new Klotz(b -> b[1] < 0 && (b[2] < 5 || b[2] > 9), nie), false, .5, 0, .5); reset(); double low = 9; for (int i = 0; i < 60; i++) { lauf(1, 0, 0, 5, 0, false); low = Math.min(low, tier.y); } lauf(140, 0, 0, 0, 0, false); soll(low > -.1 && tier.z > 9 && warps == 1, n + "läuft nicht in den Abgrund, sondern kommt danach hinterher");
        }
        Klotz see = new Klotz(b -> b[1] < -4 || b[1] < 0 && b[2] < 3, b -> b[1] < 0 && b[1] >= -4 && b[2] >= 3);
        neu(see, false, .5, 0, .5); lauf(40, 0, 0, 4, 0, false); lauf(60, 0, 0, 1.5, 0, false); soll(tier.y > -.75 && tier.y < .1 && warps == 0 && tier.state()[3] > .8, "schwimmt an der Oberfläche, Höhe " + r(tier.y)); double tief = tier.y; lauf(30, 0, 0, 1, 0, false); soll(Math.abs(tier.y - tief) < .2, "und liegt ruhig im Wasser");
        neu(new Klotz(flach, nie), false, .5, 0, .5); long c = w.calls; lauf(200, 0, 0, 4, 0, false); System.out.println("Abfragen der Welt je Schritt: laufen " + (w.calls - c) / 200.0); lauf(300, 0, 0, 0, 0, false); c = w.calls; lauf(200, 0, 0, 0, 0, false); System.out.println("sitzen " + (w.calls - c) / 200.0);
        System.out.println(fehler == 0 ? "ALLES OK" : fehler + " FEHLER"); if (fehler > 0) System.exit(1);
    }
    static String r(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }
}
