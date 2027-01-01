package flint.game;

import java.util.ArrayDeque;
import java.util.Random;

/**
 * Wie sich ein Haustier bewegt. Es hat seinen eigenen Platz in der Welt: Wer sich nur umsieht, bewegt es nicht. Es läuft schräg hinter dir her, springt Stufen hinauf und hinunter,
 * weicht aus, setzt sich, wenn du stehst, und schläft nach einer Weile ein. Gerechnet wird 20-mal in der Sekunde wie in Minecraft, gezeichnet dazwischen.
 */
final class Tier {
    /** Was es von der Welt wissen muss. So lässt sich alles ohne Minecraft prüfen. */
    interface Welt {
        /** Platz für einen Kasten mit halber Breite r und Höhe h, der auf y steht? */
        boolean free(double x, double y, double z, double r, double h);
        boolean water(double x, double y, double z, double r, double h);
    }

    private static final double R = .22, H = .6, STEP = .05;
    private static final int SIT = 90, LAND = 240, SLEEP = 1200;

    private final Welt w;
    private final boolean flies;
    private final Random random;
    /** Ort und der davor */
    double x, y, z; private double ox, oy, oz, vx, vy, vz;
    /** false = gerade kein Platz bei dir */
    boolean there;
    private boolean ground, swims;
    private double px, py, pz, headX, headZ = 1, side = 1, pvx, pvz;
    private double[] spot;
    private final ArrayDeque<double[]> trail = new ArrayDeque<>();
    private int still, rest, stuck, wait, glance, away;
    private float time, yaw, oldYaw, look, tilt, oldLook, oldTilt, lookTo, tiltTo;
    /** 0 bis 1: läuft, sitzt, schläft, schwimmt. Schritt zählt die Beine mit. */
    private float moves, sits, sleeps, swim, step; private final float[] old = new float[5], out = new float[5];

    Tier(Welt w, boolean flies, long seed) { this.w = w; this.flies = flies; random = new Random(seed); }

    // ---- Was das Zeichnen braucht, t = Anteil bis zum nächsten Schritt ----

    private float t() { return Math.min(1, time / (float) STEP); }
    double[] at() { double t = t(); return new double[] {ox + (x - ox) * t, oy + (y - oy) * t, oz + (z - oz) * t}; }
    float yaw() { return oldYaw + wrap(yaw - oldYaw) * t(); }
    float look() { return oldLook + (look - oldLook) * t(); }
    float tilt() { return oldTilt + (tilt - oldTilt) * t(); }
    /** läuft, sitzt, schläft, schwimmt, Schritt */
    float[] state() { float t = t(); float[] now = {moves, sits, sleeps, swim, step}; for (int i = 0; i < 5; i++) out[i] = old[i] + (now[i] - old[i]) * t; return out; }
    boolean sitting() { return sits > .5f; }
    boolean sleeping() { return sleeps > .5f; }

    /** Setzt es schräg hinter den Spieler, yaw in Grad. false = dort ist kein Platz. */
    boolean place(double[] p, double yaw) {
        double a = Math.toRadians(yaw); headX = -Math.sin(a); headZ = Math.cos(a);
        double[] s = near(p, true);
        if (s == null) { there = false; return false; }
        x = ox = s[0]; y = oy = s[1]; z = oz = s[2]; vx = vy = vz = 0; spot = s; trail.clear(); stuck = 0; there = true; still = 0; rest = 0; away = 0;
        this.yaw = oldYaw = (float) Math.toDegrees(Math.atan2(-(p[0] - x), p[2] - z));
        px = p[0]; py = p[1]; pz = p[2]; pvx = pvz = 0;
        return true;
    }

    /** busy: Der Spieler schlägt zu oder baut ab und schaut dabei in Richtung yaw. */
    void tick(float dt, double[] p, double yaw, boolean busy) {
        time += dt;
        if (!there) { if (time < .5f) return; time = 0; place(p, yaw); return; }
        for (int i = 0; time >= STEP; i++) { time -= (float) STEP; if (i < 4) step(p, yaw, busy); }
    }

    private void step(double[] p, double view, boolean busy) {
        ox = x; oy = y; oz = z; oldYaw = yaw; oldLook = look; oldTilt = tilt; old[0] = moves; old[1] = sits; old[2] = sleeps; old[3] = swim; old[4] = step;
        double dx = p[0] - px, dy = p[1] - py, dz = p[2] - pz; px = p[0]; py = p[1]; pz = p[2];
        pvx += (dx / STEP - pvx) * .4; pvz += (dz / STEP - pvz) * .4;
        double pace = Math.hypot(pvx, pvz), far = Math.hypot(x - px, z - pz), high = y - py;
        if (pace > .8) { // Blickrichtung zählt nicht, nur wohin man läuft
            still = 0; double k = Math.min(1, pace * .05); headX += (pvx / pace - headX) * k; headZ += (pvz / pace - headZ) * k;
            double l = Math.hypot(headX, headZ); if (l > .01) { headX /= l; headZ /= l; }
        } else still++;
        if (far > 20 || Math.abs(high) > 12 || far + Math.abs(high) > 7 && stuck > 50 || stuck > 100 && far > 2.5) { if (++away > 4 || far > 20) { if (!place(p, Math.toDegrees(Math.atan2(-headX, headZ)))) there = far < 40; away = 0; if (!there) return; } }
        else away = 0;
        double last = trail.isEmpty() ? 9 : Math.hypot(trail.peekLast()[0] - px, trail.peekLast()[2] - pz);
        if (last > .35) { trail.addLast(new double[] {px, py, pz}); if (trail.size() > 40) trail.pollFirst(); }

        double[] to = goal(p, pace, far, view, busy);
        double gx = to[0] - x, gz = to[2] - z, d = Math.hypot(gx, gz), want = d < .12 ? 0 : pace < .8 && d < 2.4 ? Math.min(2.4, d * 4) : Math.min(8.5, Math.max(2.4, Math.min(d * 5, pace + (d - .8) * 2.4)));
        if (sits > .3f && want > 0) { want = 0; if (d > .5) rest = 0; } // erst aufstehen
        double ax = d < 1e-6 ? 0 : gx / d * want * STEP, az = d < 1e-6 ? 0 : gz / d * want * STEP;
        if (flies) fly(to, ax, az); else walk(to, ax, az, d);
        double mx = x - ox, mz = z - oz, went = Math.hypot(mx, mz);
        stuck = d > .9 && want > 1 && went < want * STEP * .25 ? stuck + 1 : Math.max(0, stuck - 2);

        // ---- Haltung ----
        boolean calm = went < .01 && d < .5 && pace < .8;
        rest = calm ? rest + 1 : went > .03 ? 0 : rest;
        boolean sit = calm && rest > (flies ? LAND : SIT) && (ground || flies && !w.free(x, y - .15, z, R, .1)), sleep = sit && rest > SLEEP;
        moves += ((float) Math.min(1, went / STEP / 3.2) - moves) * .35f; step += (float) went * (flies ? 3 : 5.2f) + (swims ? .22f : 0);
        sits += ((sit ? 1 : 0) - sits) * .18f; sleeps += ((sleep ? 1 : 0) - sleeps) * .08f; swim += ((swims ? 1 : 0) - swim) * .25f;
        float turn = went > .02 ? (float) Math.toDegrees(Math.atan2(-mx, mz)) : yaw;
        yaw += Math.max(-24, Math.min(24, wrap(turn - yaw) * .35f));
        float back = (float) Math.toDegrees(Math.atan2(-(px - x), pz - z));
        if (calm && !sit && Math.abs(wrap(back - yaw)) > 100) yaw += Math.max(-9, Math.min(9, wrap(back - yaw) * .2f));
        if (--glance < 0) { // schaut sich um, öfter zum Spieler
            glance = 30 + random.nextInt(70); int was = random.nextInt(5);
            lookTo = was < 2 ? 999 : was == 2 ? 0 : random.nextInt(90) - 45; tiltTo = was < 2 ? 0 : random.nextInt(26) - 13;
        }
        boolean watch = lookTo > 900; float l = watch ? Math.max(-60, Math.min(60, wrap(back - yaw))) : lookTo, n = watch ? (float) Math.toDegrees(Math.atan2(py + 1.5 - y - .45, Math.max(.6, far))) * .8f : tiltTo;
        if (moves > .5f) { l *= .3f; n *= .3f; }
        if (sleep) { l = 0; n = 0; }
        look += (l - look) * .22f; tilt += (Math.max(-30, Math.min(45, n)) - tilt) * .22f;
    }

    /** Wohin es gerade will */
    private double[] goal(double[] p, double pace, double far, double view, boolean busy) {
        if (wait > 0) wait--;
        double toX = x - px, toZ = z - pz;
        if (pace > .8 && far < 2.2) { // kommt der Spieler auf es zu, geht es zur Seite
            double ahead = (toX * pvx + toZ * pvz) / pace, off = (toX * -pvz + toZ * pvx) / pace;
            if (ahead > .1 && Math.abs(off) < .95) { double s = off >= 0 ? 1 : -1; for (int i = 0; i < 2; i++, s = -s) { double[] q = {x - pvz / pace * s * 1.3, y, z + pvx / pace * s * 1.3}; if (flies ? w.free(q[0], y, q[2], R, H) : stand(q)) { side = headX * (q[2] - pz) - headZ * (q[0] - px) > 0 ? 1 : -1; spot = null; return q; } } }
        }
        if (busy && wait == 0 && far < 4.5) { // steht es beim Abbauen oder Kämpfen im Bild, sucht es sich einen Platz hinter dem Rücken
            double a = Math.toRadians(view), fx = -Math.sin(a), fz = Math.cos(a);
            if (far > .2 && (toX * fx + toZ * fz) / far > .55) { headX = fx; headZ = fz; spot = near(p, false); rest = 0; wait = 20; }
        }
        if (pace <= .8 && still > 4) { // Platz bleibt, wo er ist
            if (spot == null || Math.hypot(spot[0] - px, spot[2] - pz) > 3.4 || Math.abs(spot[1] - py) > 3.2 || Math.hypot(spot[0] - px, spot[2] - pz) < .7) { if (wait == 0) { spot = far > .9 && far < 2.6 && Math.abs(y - py) < 1.3 && (flies || ground) ? new double[] {x, y, z} : near(p, false); wait = 10; } }
            if (spot == null) return new double[] {x, y, z};
            if (flies && rest > LAND / 2) { double f = floor(spot[0], y, spot[2], 3); if (f > -1e8) return new double[] {spot[0], f, spot[2]}; }
            return flies ? new double[] {spot[0], Math.max(spot[1], py + 1.05 + .1 * Math.sin(still * .11)), spot[2]} : spot;
        }
        spot = null;
        double[] s = null;
        for (int i = 0; i < 2 && s == null; i++) { double k = i == 0 ? side : -side, tx = px - headZ * -1.15 * k - headX * 1.15, tz = pz + headX * -1.15 * k - headZ * 1.15; s = flies ? w.free(tx, py + 1.1, tz, R, H) ? new double[] {tx, py + 1.1, tz} : null : reach(tx, tz); if (s != null && i == 1) side = -side; }
        if (s != null && far < 7) return s;
        for (double[] q : trail) if (Math.hypot(q[0] - px, q[2] - pz) < 1.3) break; else if (Math.hypot(q[0] - x, q[2] - z) < 1.1) s = q; // auf dem Weg des Spielers hinterher, dort kommt man sicher durch
        if (s != null) { double[] next = null; boolean past = false; for (double[] q : trail) { if (past && Math.hypot(q[0] - x, q[2] - z) > .8) { next = q; break; } if (q == s) past = true; } return next != null ? flies ? new double[] {next[0], next[1] + .8, next[2]} : next : new double[] {px - headX, py, pz - headZ}; }
        double[] first = trail.peekFirst(); return first != null && far > 5 && Math.hypot(first[0] - x, first[2] - z) < far ? first : new double[] {px - headX, py + (flies ? 1.1 : 0), pz - headZ};
    }

    /** Ein fester Platz beim Spieler, eher hinten und seitlich. warp: auch über Hindernisse hinweg */
    private double[] near(double[] p, boolean warp) {
        for (double[] o : new double[][] {{1.5, -.9}, {-1.5, -.9}, {1.1, -1.7}, {-1.1, -1.7}, {1.7, 0}, {-1.7, 0}, {0, -1.8}, {.9, -.6}, {-.9, -.6}, {1.4, 1}, {-1.4, 1}}) {
            double a = p[0] - headZ * o[0] * side + headX * o[1], b = p[2] + headX * o[0] * side + headZ * o[1];
            if (flies) { double h = p[1] + 1.1; if (w.free(a, h, b, R, H) && w.free((a + p[0]) / 2, h, (b + p[2]) / 2, .15, .4)) return new double[] {a, h, b}; continue; }
            for (double up : new double[] {0, .5, 1, -.5, -1, -2}) {
                double h = p[1] + up + .02;
                if (!w.free(a, h, b, R, H)) continue;
                double f = floor(a, h, b, .6); if (f < -1e8) continue;
                if (w.free((a + p[0]) / 2, Math.max(f, p[1]) + .1, (b + p[2]) / 2, .15, .5)) return new double[] {a, f, b};
            }
        }
        return null;
    }

    private boolean stand(double[] q) { for (double up : new double[] {0, .6, 1.05}) if (w.free(q[0], q[1] + up + .01, q[2], R, H)) return floor(q[0], q[1] + up + .01, q[2], 2.5) > -1e8; return false; }

    /** Der Platz bei x und z in der Höhe des Spielers oder des Tiers, wenn man dort stehen kann */
    private double[] reach(double a, double b) {
        for (double h : new double[] {py, py + 1, py - 1, py + .5}) if (w.free(a, h + .02, b, R, H)) { double f = floor(a, h + .02, b, 1.1); if (f > -1e8 && w.free((a + px) / 2, Math.max(f, py) + .1, (b + pz) / 2, .15, .4)) return new double[] {a, f, b}; }
        return null;
    }

    /** Höhe des Bodens oder des Wassers unter dem Punkt, höchstens so tief, sonst -1e9 */
    private double floor(double a, double b, double c, double deep) {
        if (w.water(a, b - .3, c, .1, .3)) return b;
        if (w.free(a, b - deep, c, R, deep)) return w.water(a, b - deep, c, .1, deep) ? b - deep : -1e9;
        double lo = 0, hi = deep; // dort stößt es an
        for (int i = 0; i < 7; i++) { double m = (lo + hi) / 2; if (w.free(a, b - m, c, R, m)) lo = m; else hi = m; }
        return b - lo;
    }

    private void walk(double[] to, double ax, double az, double d) {
        swims = w.water(x, y + .25, z, .12, .1);
        if (swims) { ax *= .6; az *= .6; vy += w.water(x, y + .42, z, .12, .1) ? .035 : -.02; vy *= .8; }
        double k = ground || swims ? .45 : .12; vx += (ax - vx) * k; vz += (az - vz) * k;
        if (Math.hypot(vx, vz) < .002) vx = vz = 0;
        if (vx != 0 || vz != 0) {
            double nx = x + vx, nz = z + vz;
            if (w.free(nx, y + .01, nz, R, H)) {
                if (!ground || swims || floor(nx, y + .01, nz, 3.3) > -1e8 || to[1] < y - 3.3 && floor(nx, y + .01, nz, 8) > -1e8) { x = nx; z = nz; }
                else { vx = vz = 0; } // dort geht es tief hinunter
            } else {
                double len = Math.hypot(ax, az), lx = len < 1e-6 ? 0 : ax / len * .3, lz = len < 1e-6 ? 0 : az / len * .3; // springt erst, wenn es an der Stufe steht
                boolean low = w.free(x + lx, y + .56, z + lz, R, H) && w.free(x, y + .01, z, R, H + .5);
                if ((ground || swims && vy > -.05) && len > 1e-6 && (low || w.free(x + lx, y + 1.06, z + lz, R, H) && w.free(x, y + .01, z, R, H + 1))) { vy = low ? .39 : .51; if (swims) vy = .42; ground = false; }
                if (w.free(nx, y + .01, z, R, H)) x = nx; else if (ground) vx = 0;
                if (w.free(x, y + .01, nz, R, H)) z = nz; else if (ground) vz = 0;
            }
        }
        if (ground && !swims && !w.free(x, y - .02, z, R, .02)) { vy = 0; return; } // steht
        if (!swims) { vy = (vy - .08) * .98; }
        double ny = y + vy;
        if (vy <= 0) {
            if (w.free(x, ny, z, R, -vy + .02)) { y = ny; ground = false; }
            else { double f = floor(x, y + .01, z, -vy + .05); y = f > -1e8 ? f : y; vy = 0; ground = true; }
        } else if (w.free(x, y + .01, z, R, H + vy)) { y = ny; ground = false; }
        else vy = 0;
    }

    private void fly(double[] to, double ax, double az) {
        vx += (ax - vx) * .25; vz += (az - vz) * .25; vy += (Math.max(-.35, Math.min(.35, (to[1] - y) * .16)) - vy) * .3; swims = false; ground = false;
        if (w.free(x + vx, y, z + vz, R, H)) { x += vx; z += vz; }
        else if (w.free(x + vx, y, z, R, H)) { x += vx; vz = 0; } else if (w.free(x, y, z + vz, R, H)) { z += vz; vx = 0; }
        else { vx = vz = 0; if (w.free(x, y, z, R, H + .3)) vy = .12; } // steigt über das Hindernis
        if (w.free(x, y + vy, z, R, H)) y += vy; else vy = 0;
    }

    static float wrap(float a) { return ((a + 180) % 360 + 360) % 360 - 180; }
}
