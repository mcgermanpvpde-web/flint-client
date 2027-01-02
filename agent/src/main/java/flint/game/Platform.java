package flint.game;

import java.nio.IntBuffer;

/** Fenster und Eingabe je LWJGL-Generation. Tasten und Maustasten werden auf GLFW-Codes normalisiert. */
abstract class Platform {
    final Overlay o;
    /** Framebuffer-Größe und Mausposition in Pixeln. */
    int w, h;
    double mx, my;

    Platform(Overlay o) { this.o = o; }

    abstract void size(long window);

    abstract void grab(long window, boolean on);

    abstract void ints(int pname, IntBuffer out);
    abstract void floats(int pname, java.nio.FloatBuffer out);

    /** Zwischenablage. null = geht hier nicht oder es steht kein Text darin */
    abstract String paste();
    abstract void copy(String s);

    Object wrap(String setter, Object callback) { return callback; }

    boolean event(Object event, int kind) { return false; }
}
