package flint.game;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Verbindung zum Vermittler (Ordner vermittler), ein kleiner WebSocket ohne fremde Bibliothek. Läuft in eigenen Threads und hält das Spiel nie auf.
 * Der Launcher gibt in FLINT_NETZ mit: Adresse|UUID|gültig bis|Schlüssel|privater Schlüssel|Mojangs Unterschrift. Der Schlüssel des Kontos ist nicht dabei.
 */
final class Netz {
    /** Zeilen vom Vermittler, dazu "da" nach dem Ausweisen und "getrennt". Gelesen werden sie im Takt der Bilder. */
    final Queue<String> in = new ConcurrentLinkedQueue<>();
    private final LinkedBlockingQueue<String> out = new LinkedBlockingQueue<>(200);
    private final String[] pass;
    private final URI uri;
    private final String host;
    private final SecureRandom random = new SecureRandom();
    private volatile long wanted;
    private volatile boolean open;
    private boolean windows;

    /** null, wenn der Launcher nichts mitgegeben hat */
    static Netz start() {
        String s = System.getenv("FLINT_NETZ");
        if (s == null) s = System.getProperty("flint.netz"); // nur für die Tests
        String[] p = s == null ? new String[0] : s.split("\\|");
        return p.length == 6 ? new Netz(p) : null;
    }

    private Netz(String[] pass) {
        this.pass = pass; uri = URI.create(pass[0]); host = uri.getPort() < 0 ? uri.getHost() : uri.getHost() + ":" + uri.getPort();
        Thread t = new Thread(this::run, "Flint-Netz"); t.setDaemon(true); t.start();
    }

    /** Jemand ist in der Nähe. Ohne diesen Ruf bleibt die Verbindung aus, im Einzelspieler also immer. */
    void want() { wanted = System.currentTimeMillis(); }

    private boolean wanted() { return System.currentTimeMillis() - wanted < 120_000; }

    boolean open() { return open; }

    void send(String s) { if (open) out.offer(s); }

    private void run() {
        long pause = 0;
        try {
            while (Long.parseLong(pass[2]) > System.currentTimeMillis()) {
                if (!wanted()) { Thread.sleep(500); continue; }
                int code = 0; long since = System.currentTimeMillis();
                try { code = talk(); }
                catch (IOException | GeneralSecurityException | RuntimeException e) { if (pause == 0) System.err.println("[Flint] Vermittler nicht erreichbar: " + e); }
                open = false; in.add("getrennt");
                if (code == 4003) { System.err.println("[Flint] Der Vermittler nimmt den Ausweis nicht an."); return; }
                pause = code == 4001 ? 300_000 : System.currentTimeMillis() - since > 60_000 ? 5_000 : Math.min(300_000, Math.max(5_000, pause * 2)); // 4001: dasselbe Konto spielt noch einmal
                Thread.sleep(pause + random.nextInt(3000));
            }
        } catch (InterruptedException e) { }
    }

    private Socket connect() throws IOException, GeneralSecurityException {
        boolean tls = uri.getScheme().equals("wss");
        int port = uri.getPort() > 0 ? uri.getPort() : tls ? 443 : 80;
        for (int i = 0; ; i++) {
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress(uri.getHost(), port), 10_000); s.setSoTimeout(100_000); s.setTcpNoDelay(true);
                if (!tls) return s;
                SSLSocket t = (SSLSocket) (windows ? windows() : (SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(s, uri.getHost(), port, true);
                SSLParameters p = t.getSSLParameters(); p.setEndpointIdentificationAlgorithm("HTTPS"); t.setSSLParameters(p);
                t.startHandshake();
                return t;
            } catch (IOException | GeneralSecurityException e) {
                s.close();
                if (i > 0 || windows || !(e instanceof javax.net.ssl.SSLException) || !System.getProperty("os.name", "").startsWith("Windows")) throw e;
                windows = true; // das alte Java von Minecraft kennt neue Zertifikate nicht, Windows schon
            }
        }
    }

    private static SSLSocketFactory windows() throws GeneralSecurityException, IOException {
        KeyStore k = KeyStore.getInstance("Windows-ROOT"); k.load(null, null);
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); f.init(k);
        SSLContext c = SSLContext.getInstance("TLS"); c.init(null, f.getTrustManagers(), null);
        return c.getSocketFactory();
    }

    /** Eine Verbindung von Anfang bis Ende. Liefert, mit welcher Nummer der Vermittler aufgelegt hat. */
    private int talk() throws IOException, GeneralSecurityException, InterruptedException {
        try (Socket s = connect()) {
            OutputStream o = s.getOutputStream(); DataInputStream i = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            byte[] b = new byte[16]; random.nextBytes(b);
            String key = Base64.getEncoder().encodeToString(b);
            o.write(("GET /v1 HTTP/1.1\r\nHost: " + host + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: " + key + "\r\nUser-Agent: Flint\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); o.flush();
            String first = line(i), accept = "";
            for (String l; !(l = line(i)).isEmpty(); ) if (l.toLowerCase(java.util.Locale.ROOT).startsWith("sec-websocket-accept:")) accept = l.substring(21).trim();
            if (!first.contains(" 101")) throw new IOException(first);
            if (!accept.equals(Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII))))) throw new IOException("kein WebSocket");
            out.clear();
            Thread w = new Thread(() -> write(s, o), "Flint-Netz-Senden"); w.setDaemon(true); w.start();
            try {
                while (true) {
                    int head = i.readUnsignedByte(), n = i.readUnsignedByte(), op = head & 15;
                    if (n == 126) n = i.readUnsignedShort();
                    if (n > 65535 || n == 127 || (head & 128) == 0) throw new IOException("unerwartete Antwort");
                    byte[] d = new byte[n]; i.readFully(d);
                    if (op == 8) return n < 2 ? 1000 : (d[0] & 255) << 8 | d[1] & 255;
                    if (op == 9) { frame(o, 10, d); continue; }
                    if (op != 1) continue;
                    String t = new String(d, StandardCharsets.UTF_8);
                    if (t.startsWith("frage ")) frame(o, 1, ("ich " + pass[1] + " " + pass[2] + " " + pass[3] + " " + pass[5] + " " + sign(t.substring(6))).getBytes(StandardCharsets.UTF_8));
                    else if (t.equals("ok")) { open = true; in.add("da"); }
                    else if (in.size() < 2000) in.add(t);
                }
            } catch (EOFException e) { return 1006; }
            finally { open = false; w.interrupt(); }
        }
    }

    private String sign(String ask) throws GeneralSecurityException {
        PrivateKey k = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pass[4])));
        Signature s = Signature.getInstance("SHA256withRSA"); s.initSign(k); s.update(("flint-vermittler " + host + " " + ask).getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(s.sign());
    }

    /** Schickt die Warteschlange, in ruhigen Zeiten alle 40 Sekunden ein Lebenszeichen, und legt auf, wenn lange niemand mehr da war. */
    private void write(Socket s, OutputStream o) {
        try {
            while (!s.isClosed()) {
                String t = out.poll(40, TimeUnit.SECONDS);
                if (t != null) frame(o, 1, t.getBytes(StandardCharsets.UTF_8));
                else if (!wanted()) { frame(o, 8, new byte[] {3, (byte) 232}); s.close(); return; }
                else frame(o, 9, new byte[0]);
            }
        } catch (IOException | InterruptedException e) { try { s.close(); } catch (IOException x) { } } // der Leser merkt es und fängt neu an
    }

    private void frame(OutputStream o, int op, byte[] d) throws IOException {
        byte[] mask = new byte[4]; random.nextBytes(mask);
        int head = d.length < 126 ? 2 : 4;
        byte[] f = new byte[head + 4 + d.length];
        f[0] = (byte) (128 | op); f[1] = (byte) (128 | (head == 2 ? d.length : 126));
        if (head == 4) { f[2] = (byte) (d.length >> 8); f[3] = (byte) d.length; }
        System.arraycopy(mask, 0, f, head, 4);
        for (int i = 0; i < d.length; i++) f[head + 4 + i] = (byte) (d[i] ^ mask[i & 3]);
        synchronized (this) { o.write(f); o.flush(); }
    }

    private static String line(DataInputStream i) throws IOException {
        byte[] b = new byte[4096]; int n = 0;
        for (int c; (c = i.readUnsignedByte()) != '\n'; ) { if (n == b.length) throw new IOException("zu lang"); if (c != '\r') b[n++] = (byte) c; }
        return new String(Arrays.copyOf(b, n), StandardCharsets.ISO_8859_1);
    }
}
