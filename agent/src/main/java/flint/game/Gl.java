package flint.game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.opengl.*;

/** Zeichnet Canvas-Bilder und abgerundete Flächen als Quads. Nutzt nur GL-Aufrufe, deren Signatur in LWJGL 2 und 3 gleich ist. */
final class Gl {
    private static final int[] CAPS = {0x0BE2, 0x0B71, 0x0B44, 0x0C11, 0x0B90, 0x8DB9, 0x0BF2, 0x0BC0}; // BLEND DEPTH_TEST CULL_FACE SCISSOR_TEST STENCIL_TEST FRAMEBUFFER_SRGB COLOR_LOGIC_OP ALPHA_TEST
    private static final int[] UNPACK = {0x0CF2, 0x0CF3, 0x0CF4, 0x0CF5}; // ROW_LENGTH SKIP_ROWS SKIP_PIXELS ALIGNMENT
    private final Platform p;
    private final IntBuffer box = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asIntBuffer(), mask = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asIntBuffer(), scissor = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asIntBuffer();
    private final boolean[] caps = new boolean[CAPS.length];
    private final int[] unpack = new int[4];
    private boolean loads, clips;
    final boolean core;
    private final boolean samplers;
    private final int program, vao, uRect, uColor, uColor2, uShape, uSkew;
    private int oldProgram, oldVao, oldUnit, oldTex, oldSampler, oldFbo, oldPbo, srcRgb, dstRgb, srcA, dstA, eqRgb, eqA;
    private ByteBuffer pixels = ByteBuffer.allocateDirect(1 << 16).order(ByteOrder.nativeOrder());

    Gl(Platform p) {
        this.p = p;
        String v = GL11.glGetString(GL11.GL_VERSION);
        int ver = (v.charAt(0) - '0') * 10 + v.charAt(2) - '0';
        if (ver < 30) throw new IllegalStateException("OpenGL 3.0 nötig, vorhanden: " + v);
        core = ver >= 32 && (GL11.glGetInteger(0x9126) & 1) != 0; // CONTEXT_PROFILE_MASK
        samplers = ver >= 33;
        String head = ver >= 32 ? "#version 150\n#define VIN in\n#define VOUT out\n#define FIN in\n#define TEX texture\nout vec4 color;\n" : "#version 120\n#define VIN attribute\n#define VOUT varying\n#define FIN varying\n#define TEX texture2D\n#define color gl_FragColor\n";
        program = GL20.glCreateProgram();
        shader(GL20.GL_VERTEX_SHADER, head.replace("out vec4 color;\n", "") + "VIN vec2 pos; VOUT vec2 uv; uniform vec4 rect; uniform vec2 skew; void main(){ uv = pos; gl_Position = vec4(rect.xy + pos * rect.zw + vec2(skew.x * pos.y, skew.y * pos.x), 0.0, 1.0); }");
        shader(GL20.GL_FRAGMENT_SHADER, head + "FIN vec2 uv; uniform sampler2D tex; uniform vec4 tint; uniform vec4 tint2; uniform vec4 shape;" // shape = Breite, Höhe, Radius (-1 = Textur), Randbreite (0 = gefüllt)
            + "void main(){ if (shape.z < -1.5) { float d = abs(uv.x - 0.5) * 2.0; color = mix(tint, tint2, uv.y) * (pow(1.0 - d, 2.0) * 0.55 + (1.0 - smoothstep(0.22, 0.34, d)) * 0.45); return; } if (shape.z < 0.0) { color = TEX(tex, uv) * tint; return; }"
            + "vec2 d = abs(uv - 0.5) * shape.xy - shape.xy * 0.5 + shape.z; float l = length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - shape.z;"
            + "float a = clamp(0.5 - l, 0.0, 1.0); if (shape.w > 0.0) a *= clamp(l + shape.w + 0.5, 0.0, 1.0); color = mix(tint, tint2, uv.y) * a; }");
        GL20.glBindAttribLocation(program, 0, "pos");
        GL20.glLinkProgram(program);
        uRect = GL20.glGetUniformLocation(program, "rect"); uColor = GL20.glGetUniformLocation(program, "tint"); uColor2 = GL20.glGetUniformLocation(program, "tint2"); uShape = GL20.glGetUniformLocation(program, "shape"); uSkew = GL20.glGetUniformLocation(program, "skew");
        int prevVao = GL11.glGetInteger(0x85B5), prevBuf = GL11.glGetInteger(0x8894);
        vao = GL30.glGenVertexArrays();
        GL30.glBindVertexArray(vao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, GL15.glGenBuffers());
        FloatBuffer q = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        q.put(new float[] {0, 0, 1, 0, 0, 1, 1, 1}).flip();
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, q, GL15.GL_STATIC_DRAW);
        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, 0, 0L);
        GL30.glBindVertexArray(prevVao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevBuf);
    }

    private void shader(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) throw new IllegalStateException(GL20.glGetShaderInfoLog(s, 2000));
        GL20.glAttachShader(program, s);
    }

    void begin() {
        oldProgram = GL11.glGetInteger(0x8B8D); oldVao = GL11.glGetInteger(0x85B5);
        oldFbo = GL11.glGetInteger(0x8CA6); oldUnit = GL11.glGetInteger(0x84E0);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        oldTex = GL11.glGetInteger(0x8069);
        if (samplers) { oldSampler = GL11.glGetInteger(0x8919); GL33.glBindSampler(0, 0); }
        srcRgb = GL11.glGetInteger(0x80C9); dstRgb = GL11.glGetInteger(0x80C8); srcA = GL11.glGetInteger(0x80CB); dstA = GL11.glGetInteger(0x80CA);
        eqRgb = GL11.glGetInteger(0x8009); eqA = GL11.glGetInteger(0x883D);
        p.ints(0x0BA2, box); p.ints(0x0C23, mask); // VIEWPORT, COLOR_WRITEMASK
        for (int i = 0; i < CAPS.length - (core ? 1 : 0); i++) if (caps[i] = GL11.glIsEnabled(CAPS[i])) GL11.glDisable(CAPS[i]);

        GL30.glBindFramebuffer(0x8CA9, 0);
        GL11.glViewport(0, 0, p.w, p.h);
        GL11.glColorMask(true, true, true, true);
        GL11.glEnable(GL11.GL_BLEND);
        GL20.glBlendEquationSeparate(0x8006, 0x8006);
        GL14.glBlendFuncSeparate(1, 0x0303, 1, 0x0303); // vormultipliziertes Alpha
        GL20.glUseProgram(program);
        GL30.glBindVertexArray(vao);
    }

    void end() {
        for (int i = 0; i < CAPS.length - (core ? 1 : 0); i++) if (caps[i]) GL11.glEnable(CAPS[i]); else GL11.glDisable(CAPS[i]);
        GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
        GL20.glBlendEquationSeparate(eqRgb, eqA);
        GL11.glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
        GL11.glViewport(box.get(0), box.get(1), box.get(2), box.get(3));
        if (clips) { clips = false; GL11.glScissor(scissor.get(0), scissor.get(1), scissor.get(2), scissor.get(3)); }
        if (loads) {
            loads = false;
            for (int i = 0; i < 4; i++) GL11.glPixelStorei(UNPACK[i], unpack[i]);
            GL15.glBindBuffer(0x88EC, oldPbo);
        }
        if (samplers) GL33.glBindSampler(0, oldSampler);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTex);
        GL13.glActiveTexture(oldUnit);
        GL30.glBindFramebuffer(0x8CA9, oldFbo);
        GL30.glBindVertexArray(oldVao);
        GL20.glUseProgram(oldProgram);
    }

    /** Vor jedem Hochladen von Pixeln. Was dafür umzustellen ist, fragt Flint erst hier ab, denn in den meisten Bildern wird nichts hochgeladen, und jede Abfrage kostet. */
    private void load() {
        if (loads) return;
        loads = true; oldPbo = GL11.glGetInteger(0x88EF);
        for (int i = 0; i < 4; i++) { unpack[i] = GL11.glGetInteger(UNPACK[i]); GL11.glPixelStorei(UNPACK[i], i == 3 ? 4 : 0); }
        GL15.glBindBuffer(0x88EC, 0);
    }

    /** Nur zwischen begin() und end() aufrufen. */
    void draw(Tex t, float x, float y, float w, float h, float alpha) {
        if (t.id == 0) return;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, t.id);
        uniform(uColor, alpha, alpha, alpha, alpha);
        uniform(uShape, 0, 0, -1, 0);
        quad(x, y, w, h);
    }

    /** Abgerundete Fläche mit Farbverlauf von oben nach unten (ARGB). line &gt; 0 zeichnet nur einen Rand in dieser Breite. */
    void round(float x, float y, float w, float h, float r, float line, int top, int bottom, float alpha) {
        color(uColor, top, alpha); color(uColor2, bottom, alpha);
        uniform(uShape, w, h, r, line);
        quad(x, y, w, h);
    }

    /** Wie draw, aber Weiß wird zu dieser Farbe. */
    void tint(Tex t, float x, float y, float w, float h, int rgb, float alpha) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, t.id);
        color(uColor, 0xFF000000 | rgb, alpha); uniform(uShape, 0, 0, -1, 0);
        quad(x, y, w, h);
    }

    /** Weicher Lichtstrahl von (x0, y0) nach (x1, y1), läuft am zweiten Ende aus. */
    void strahl(float x0, float y0, float x1, float y1, float breit, int rgb, float alpha) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (l < 1) return;
        float nx = -dy / l * breit, ny = dx / l * breit; // quer zum Strahl
        color(uColor, 0xFF000000 | rgb, alpha); color(uColor2, rgb, 0);
        uniform(uShape, 0, 0, -2, 0); GL20.glUniform2f(uSkew, dx / p.w * 2, -ny / p.h * 2);
        quad(x0 - nx / 2, y0 - ny / 2, nx, dy);
        GL20.glUniform2f(uSkew, 0, 0);
    }

    private final float[][] sent = new float[16][4];

    /** Die Werte gehören zu Flints eigenem Programm und bleiben darin stehen. Gleiche noch einmal zu schicken kostet nur Zeit. */
    private void uniform(int u, float a, float b, float c, float d) {
        if (u >= 0 && u < sent.length) { float[] s = sent[u]; if (s[0] == a && s[1] == b && s[2] == c && s[3] == d) return; s[0] = a; s[1] = b; s[2] = c; s[3] = d; }
        GL20.glUniform4f(u, a, b, c, d);
    }

    private void color(int uniform, int argb, float alpha) { float a = (argb >>> 24) / 255f * alpha; uniform(uniform, (argb >> 16 & 255) / 255f * a, (argb >> 8 & 255) / 255f * a, (argb & 255) / 255f * a, a); }

    private void quad(float x, float y, float w, float h) {
        uniform(uRect, x / p.w * 2 - 1, 1 - y / p.h * 2, w / p.w * 2, -h / p.h * 2);
        GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, 4);
    }

    /** Tauscht die Pixel einer fremden Textur (ARGB). false = andere Größe, dann bleibt sie, wie sie ist. Nur zwischen begin() und end() aufrufen. */
    boolean replace(int id, int[] argb, int w, int h) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, 0x1000) != w || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, 0x1001) != h) return false;
        ByteBuffer b = ByteBuffer.allocateDirect(argb.length * 4).order(ByteOrder.nativeOrder());
        b.asIntBuffer().put(argb); load();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h, 0x80E1, 0x8367, b);
        return true;
    }

    /** Dasselbe, wenn die Größe feststeht. null auch bei einer anderen Größe. */
    int[] read(int id, int w, int h) { int[] mass = new int[2], r = read(id, mass); return mass[0] == w && mass[1] == h ? r : null; }

    /** Liest die Punkte einer fremden Textur (ARGB), mass bekommt Breite und Höhe. null = zu groß oder leer. Nur zwischen begin() und end() aufrufen. */
    int[] read(int id, int[] mass) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        int w = mass[0] = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, 0x1000), h = mass[1] = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, 0x1001);
        if (w < 1 || h < 1 || w > 1024 || h > 1024) return null;
        int pbo = GL11.glGetInteger(0x88ED); int[] old = new int[4];
        GL15.glBindBuffer(0x88EB, 0);
        for (int i = 0; i < 4; i++) { old[i] = GL11.glGetInteger(0x0D02 + i); GL11.glPixelStorei(0x0D02 + i, i == 3 ? 4 : 0); } // PACK_ROW_LENGTH, SKIP_ROWS, SKIP_PIXELS, ALIGNMENT
        ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, 0x80E1, 0x8367, b);
        for (int i = 0; i < 4; i++) GL11.glPixelStorei(0x0D02 + i, old[i]);
        GL15.glBindBuffer(0x88EB, pbo);
        int[] r = new int[w * h];
        b.asIntBuffer().get(r);
        return r;
    }

    /** Ersetzt die oberen h Zeilen einer fremden Textur (ARGB). Nur zwischen begin() und end() aufrufen. */
    void write(int id, int[] argb, int w, int h) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        ByteBuffer b = ByteBuffer.allocateDirect(argb.length * 4).order(ByteOrder.nativeOrder());
        b.asIntBuffer().put(argb); load();
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h, 0x80E1, 0x8367, b);
    }

    /** Zeichnet ab hier nur noch in diesem Ausschnitt, w = 0 hebt das auf. */
    void clip(int x, int y, int w, int h) {
        if (!clips) { clips = true; p.ints(0x0C10, scissor); } // SCISSOR_BOX
        if (w == 0) { GL11.glDisable(GL11.GL_SCISSOR_TEST); return; }
        GL11.glEnable(GL11.GL_SCISSOR_TEST); GL11.glScissor(x, p.h - y - h, w, h);
    }

    final class Tex {
        int id, w, h;
        /** Weich vergrößern statt in harten Pixeln */
        boolean smooth;

        void set(Canvas img) {
            int[] src = img.px;
            if (pixels.capacity() < src.length * 4) pixels = ByteBuffer.allocateDirect(src.length * 4).order(ByteOrder.nativeOrder());
            pixels.clear();
            pixels.asIntBuffer().put(src);
            pixels.limit(src.length * 4); load();
            boolean fresh = id == 0;
            if (fresh) id = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            if (fresh) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, smooth ? GL11.GL_LINEAR : GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, smooth ? GL11.GL_LINEAR : GL11.GL_NEAREST);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 0x812F);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 0x812F);
            }
            // BGRA + 8_8_8_8_REV entspricht dem Speicherlayout von ARGB-int
            if (w == img.w && h == img.h) GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h, 0x80E1, 0x8367, pixels);
            else GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, 0x8058, w = img.w, h = img.h, 0, 0x80E1, 0x8367, pixels);
        }
    }
}
