using System.Buffers.Binary;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;

namespace FlintClient;

/// <summary>Was ein Server über sich sagt. Ms: Weg hin und zurück.</summary>
public sealed record Serverstand(int Online, int Plätze, string Version, int Ms);

/// <summary>Fragt einen Minecraft-Server so, wie es auch die Serverliste im Spiel tut. Ein Konto oder einen Namen schickt Flint dabei nicht mit.</summary>
public static class Server
{
    const int Standard = 25565;

    /// <summary>Host und Port aus dem, was der Spieler getippt hat. Port 0 = keiner angegeben. null = keine Adresse.</summary>
    public static (string Host, int Port)? Zerlege(string text)
    {
        var m = Regex.Match(text.Trim(), @"^(?<h>[\p{L}\p{N}_](?:[\p{L}\p{N}_.-]{0,251}[\p{L}\p{N}_.])?)(?::(?<p>\d{1,5}))?$"); if (!m.Success) return null; // fängt nie mit - an, sonst hielte das Spiel sie für eine Option
        var port = m.Groups["p"].Success ? int.Parse(m.Groups["p"].Value) : 0; if (m.Groups["p"].Success && port is 0 or > 65535) return null;
        try { return (new System.Globalization.IdnMapping().GetAscii(m.Groups["h"].Value.TrimEnd('.')).ToLowerInvariant(), port); } catch (ArgumentException) { return null; }
    }

    /// <summary>Die Adresse, mit der man sich wirklich verbindet. Ohne Port sagt ein SRV-Eintrag, wo der Server steht. Alte Minecraft-Versionen fragen beim direkten Start nicht selbst danach.</summary>
    public static (string Host, int Port) Löse(string host, int port) => port != 0 ? (host, port) : IPAddress.TryParse(host, out _) ? (host, Standard) : Srv(host) ?? (host, Standard);

    static (string, int)? Srv(string host)
    {
        if (DnsQuery("_minecraft._tcp." + host, 33, 0, 0, out var liste, 0) != 0) return null;
        try
        {
            for (var r = liste; r != 0; r = Marshal.ReadIntPtr(r)) // DNS_RECORD: Nachfolger, Name, Art ab 16, Inhalt ab 32
                if (Marshal.ReadInt16(r, 16) == 33 && Marshal.PtrToStringUni(Marshal.ReadIntPtr(r, 32))?.TrimEnd('.') is { Length: > 0 } ziel) return (ziel, (ushort)Marshal.ReadInt16(r, 44));
            return null;
        }
        finally { DnsRecordListFree(liste, 1); }
    }

    /// <summary>null = nicht erreichbar oder kein Minecraft-Server</summary>
    public static async Task<Serverstand?> Frage(string host, int port)
    {
        using var ende = new CancellationTokenSource(6000); var t = ende.Token;
        try
        {
            var (h, p) = await Task.Run(() => Löse(host, port), t).WaitAsync(t);
            using var c = new TcpClient { NoDelay = true }; await c.ConnectAsync(h, p, t); var s = c.GetStream();
            await s.WriteAsync(Gruß(h, p), t);
            var antwort = await Paket(s, t); var i = 0; if (Zahl(antwort, ref i) != 0) return null;
            var lang = Zahl(antwort, ref i); if (lang < 0 || lang > antwort.Length - i) return null;
            var stand = Lies(antwort.AsSpan(i, lang)); if (stand == null) return null;
            try { var uhr = Stopwatch.StartNew(); await s.WriteAsync(new byte[] { 9, 1, 0, 0, 0, 0, 0, 0, 0, 1 }, t); await Paket(s, t); return stand with { Ms = (int)uhr.ElapsedMilliseconds }; }
            catch (Exception e) when (e is IOException or InvalidDataException or OperationCanceledException) { return stand; } // manche legen nach der Antwort auf
        }
        catch (Exception e) when (e is IOException or SocketException or InvalidDataException or OperationCanceledException or IndexOutOfRangeException or ArgumentException) { return null; }
    }

    /// <summary>Begrüßung mit dem Wunsch „nur der Stand“ und gleich die Frage danach</summary>
    static byte[] Gruß(string host, int port)
    {
        var h = Encoding.UTF8.GetBytes(host); var p = new byte[2]; BinaryPrimitives.WriteUInt16BigEndian(p, (ushort)port);
        byte[] inhalt = [0, .. Zahl(-1), .. Zahl(h.Length), .. h, .. p, 1]; return [.. Zahl(inhalt.Length), .. inhalt, 1, 0];
    }

    static byte[] Zahl(int n) { var b = new List<byte>(); var u = (uint)n; do { b.Add((byte)(u & 127 | (u > 127 ? 128u : 0))); u >>= 7; } while (u != 0); return [.. b]; }

    static int Zahl(byte[] b, ref int i) { var n = 0; for (var k = 0; k < 35; k += 7) { var x = b[i++]; n |= (x & 127) << k; if (x < 128) return n; } throw new InvalidDataException(); }

    static async Task<byte[]> Paket(Stream s, CancellationToken t)
    {
        var n = 0; var b = new byte[1];
        for (var k = 0; ; k += 7) { if (k > 21) throw new InvalidDataException(); await s.ReadExactlyAsync(b, t); n |= (b[0] & 127) << k; if (b[0] < 128) break; }
        if (n is <= 0 or > 1_000_000) throw new InvalidDataException();
        var r = new byte[n]; await s.ReadExactlyAsync(r, t); return r;
    }

    /// <summary>Die Antwort kommt von einem fremden Server: Alles darin kann fehlen oder etwas anderes sein.</summary>
    static Serverstand? Lies(ReadOnlySpan<byte> json)
    {
        try
        {
            using var d = JsonDocument.Parse(json.ToArray(), new() { MaxDepth = 5000 }); // ein Farbverlauf im Text des Servers steckt Buchstabe für Buchstabe ineinander
            var w = d.RootElement; if (w.ValueKind != JsonValueKind.Object) return null;
            static JsonElement Feld(JsonElement e, string n) => e.ValueKind == JsonValueKind.Object && e.TryGetProperty(n, out var x) ? x : default;
            static int Wert(JsonElement e) => e.ValueKind == JsonValueKind.Number && e.TryGetInt32(out var n) ? Math.Max(0, n) : 0;
            var name = Feld(Feld(w, "version"), "name"); var text = name.ValueKind == JsonValueKind.String ? Regex.Replace(name.GetString()!, @"§.|\p{C}", "").Trim() : "";
            return new(Wert(Feld(Feld(w, "players"), "online")), Wert(Feld(Feld(w, "players"), "max")), text.Length > 60 ? text[..60] + "…" : text, 0);
        }
        catch (Exception e) when (e is JsonException or InvalidOperationException) { return null; }
    }

    /// <summary>Für --selbsttest: Adressen, und ein nachgebauter Server auf diesem PC</summary>
    public static IEnumerable<string> Prüfe()
    {
        foreach (var (text, soll) in new[] { (" GermanPvP.de ", "germanpvp.de 0"), ("mc.a.de:25570", "mc.a.de 25570"), ("127.0.0.1:1", "127.0.0.1 1"), ("münchen.de", "xn--mnchen-3ya.de 0"), ("a.de.", "a.de 0"), ("-a.de", ""), ("a b", ""), ("a.de:0", ""), ("a.de:70000", ""), ("a.de:", ""), ("", ""), ("https://a.de", "") })
            if ((Zerlege(text) is { } a ? $"{a.Host} {a.Port}" : "") is var ist && ist != soll) yield return $"Server „{text}“: {ist}";
        if (Environment.GetEnvironmentVariable("CI") == null) yield break; // auf fremden PCs kann ein Virenschutz dazwischenfunken, und dann käme dort kein Update mehr an
        foreach (var (json, soll) in new[] { ("""{"version":{"name":"§aPaper 1.21"},"players":{"online":12,"max":100}}""", "12 100 Paper 1.21"), ("""{"players":[],"version":3}""", "0 0 "), ("""{"players":{"online":1,"max":2},"description":""" + string.Concat(Enumerable.Repeat("[", 300)) + new string(']', 300) + "}", "1 2 "), ("[]", ""), ("kaputt", ""), ("""{"players":{"online":-4,"max":"x"}}""", "0 0 ") })
            if (Task.Run(() => Probe(json)).GetAwaiter().GetResult() is var ist && ist != soll) yield return $"Serverstand {json}: {ist}";
        var zu = new TcpListener(IPAddress.Loopback, 0); zu.Start(); var port = ((IPEndPoint)zu.LocalEndpoint).Port; zu.Stop();
        if (Task.Run(() => Frage("127.0.0.1", port)).GetAwaiter().GetResult() != null) yield return "Server, den es nicht gibt";
    }

    static async Task<string> Probe(string json)
    {
        var l = new TcpListener(IPAddress.Loopback, 0); l.Start(); var port = ((IPEndPoint)l.LocalEndpoint).Port;
        var server = Task.Run(async () =>
        {
            using var c = await l.AcceptTcpClientAsync(); var s = c.GetStream(); await Paket(s, default); await Paket(s, default);
            var b = Encoding.UTF8.GetBytes(json); byte[] inhalt = [0, .. Zahl(b.Length), .. b]; await s.WriteAsync((byte[])[.. Zahl(inhalt.Length), .. inhalt]);
            try { var p = await Paket(s, default); await s.WriteAsync((byte[])[(byte)p.Length, .. p]); } catch (IOException) { }
        });
        var r = await Frage("127.0.0.1", port); await server; l.Stop(); return r == null ? "" : $"{r.Online} {r.Plätze} {r.Version}";
    }

    [DllImport("dnsapi.dll", EntryPoint = "DnsQuery_W", CharSet = CharSet.Unicode)] static extern int DnsQuery(string name, ushort art, uint optionen, nint extra, out nint ergebnis, nint leer);
    [DllImport("dnsapi.dll")] static extern void DnsRecordListFree(nint liste, int art);
}

/// <summary>Der Lieblingsserver auf der Startseite: wie viele gerade spielen, und mit einem Klick dabei. Die Adresse steht in server.txt, eine leere Datei heißt keiner.</summary>
public partial class Hauptfenster
{
    readonly DispatcherTimer serverUhr = new() { Interval = TimeSpan.FromSeconds(45) };
    int serverFrage; DateTime serverWann;

    string Lieblingsserver => File.Exists(Path.Combine(data, "server.txt")) ? Lies("server.txt") : "germanpvp.de";

    void BaueServer() { serverUhr.Tick += (_, _) => FrageServer(); serverUhr.Start(); ZeigeServer(); }

    void ZeigeServer()
    {
        var da = Server.Zerlege(Lieblingsserver) != null; ServerFeld.Visibility = Visibility.Collapsed; ServerTeil.Visibility = Visibility.Visible;
        ServerName.Text = da ? Lieblingsserver : Ü("Lieblingsserver"); ServerText.Text = da ? Ü("Wird gefragt …") : Ü("Trage mit dem Stift eine Adresse ein"); ServerText.ToolTip = null; ServerPunkt.Fill = Brushes.Gray;
        Beitreten.Visibility = da ? Visibility.Visible : Visibility.Collapsed; serverWann = default; FrageServer();
    }

    /// <summary>Nur wenn man es auch sieht, und beim Spielen gar nicht.</summary>
    async void FrageServer()
    {
        if (!Favorit.IsVisible || !IsActive || DateTime.Now - serverWann < TimeSpan.FromSeconds(20) || Server.Zerlege(Lieblingsserver) is not { } a) return;
        serverWann = DateTime.Now; var nr = ++serverFrage; var r = await Server.Frage(a.Host, a.Port); if (nr != serverFrage) return; // inzwischen eine andere Adresse
        ServerPunkt.Fill = r == null ? Brushes.IndianRed : Brushes.LimeGreen;
        ServerText.Text = r == null ? Ü("Gerade nicht erreichbar") : Üf($"{r.Online} von {r.Plätze} online") + (r.Ms > 0 ? $", {r.Ms} ms" : ""); ServerText.ToolTip = r is { Version: not "" } ? "Version: " + r.Version : null;
    }

    void ServerÄndern(object s, RoutedEventArgs e)
    {
        ServerTeil.Visibility = Visibility.Collapsed; ServerFeld.Visibility = Visibility.Visible; ServerAdresse.Text = Lieblingsserver; ServerAdresse.Focus(); ServerAdresse.SelectAll();
    }

    void ServerSpeichern(object s, RoutedEventArgs e)
    {
        var t = ServerAdresse.Text.Trim();
        if (t != "" && Server.Zerlege(t) == null) { Meldung.Text = Ü("Das ist keine Serveradresse. Sie sieht zum Beispiel so aus: germanpvp.de"); return; }
        Schreibe("server.txt", t); if (!beschäftigt) Meldung.Text = ""; serverFrage++; ZeigeServer();
    }

    void ServerTaste(object s, KeyEventArgs e) { if (e.Key == Key.Enter) ServerSpeichern(s, e); else if (e.Key == Key.Escape) ZeigeServer(); else return; e.Handled = true; }

    async void ServerBeitreten(object s, RoutedEventArgs e) { if (P is { } p && !beschäftigt && Server.Zerlege(Lieblingsserver) != null) await Starte(p, Lieblingsserver); }
}
