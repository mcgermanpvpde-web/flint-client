package flint;

/** Brücke zwischen den Haken in LWJGL (Boot-Klassenlader) und dem Overlay (Klassenlader des Spiels). */
public interface Client {
    void frame(long window);

    Object wrap(String setter, Object callback);

    /** true = Spiel soll gedrückte Tasten gerade nicht sehen. */
    boolean blocked();

    /** true = das Spiel darf den Mauszeiger gerade nicht umschalten. */
    boolean cursor(long window, boolean grab);

    /** kind: 0 = SDL-Event, 1 = LWJGL-2-Tastatur, 2 = LWJGL-2-Maus. true = Event verschlucken. */
    boolean event(Object sdlEvent, int kind);

    /** Anfang und Ende von setupAnim: Hier bekommt ein Spielermodell seine Haltung. */
    void pose(Object model, Object who, boolean begin);

    /** Ein Spieler bekommt seinen Umhang. Bis 1.14 sind pose und out null, dann zeichnet OpenGL direkt. true = Minecrafts Umhang weglassen. */
    boolean cape(Object pose, Object out, int light, Object who);

    /** Minecraft zeichnet die Tab-Liste, width ist die Breite des Bildes in seiner Menügröße. */
    void tab(int width);

    /** Der Name einer Zeile der Tab-Liste (String oder Component), zurück kommt der Name mit Platz für den Otter. */
    Object tabName(Object name, Object info);

    /** Eine Zeile der Tab-Liste wird gezeichnet, x ist der Anfang des Namens. */
    void tabRow(int x, int y, Object info);

    /** Ab 1.15: Die Welt wird gleich gezeichnet, unter args sind Matrizen und Kamera. */
    void view(Object[] args);

    /** Ab 26.1: diese Projektion geht an die Grafikkarte. */
    void projection(Object matrix);

    /** Die Welt zeichnet ihre Wesen. Bis 1.14 ohne pose und out, dafür mit dem Betrachter und dem Bruchteil des Ticks. */
    void world(Object pose, Object out, Object viewer, float part);
}
