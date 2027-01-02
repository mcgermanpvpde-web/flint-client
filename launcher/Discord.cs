using System.Buffers.Binary;
using System.IO;
using System.IO.Pipes;
using System.Text;
using System.Text.Json;
using System.Windows;

namespace FlintClient;

/// <summary>Zeigt im eigenen Discord-Profil „Spielt Flint Client“. Flint redet dafür nur mit dem Discord auf demselben PC, ein Konto oder eine Anmeldung braucht es nicht.</summary>
public static class Discord
{
    /// <summary>Anwendungs-ID von discord.com/developers, sie ist nicht geheim. Der Name, den Discord anzeigt, steht dort. Leer: Die Funktion ist aus und der Schalter in den Optionen unsichtbar.</summary>
    public static string AppId = "";
    const string Eigener = "germanpvp.de";

    /// <summary>Läuft neben dem Spiel, bis ende abgebrochen wird. Ohne Discord wartet es, vielleicht startet der Spieler es später. server: wo gerade gespielt wird, genannt wird nur der eigene.</summary>
    public static async Task Zeige(string version, Func<string> server, CancellationToken ende, string leitung = "discord-ipc-", int takt = 15_000)
    {
        var seit = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
        while (!ende.IsCancellationRequested)
            try
            {
                using var p = await Verbinde(leitung, ende);
                if (p != null)
                {
                    await Sende(p, 0, new { v = 1, client_id = AppId }, ende); await Lies(p, ende); string? zuletzt = null;
                    while (true)
                    {
                        var dort = server() == Eigener ? Eigener : "";
                        if (dort != zuletzt) { zuletzt = dort; await Sende(p, 1, new { cmd = "SET_ACTIVITY", nonce = Guid.NewGuid().ToString(), args = new { pid = Environment.ProcessId, activity = Stand(version, dort, seit) } }, ende); await Lies(p, ende); }
                        await Task.Delay(takt, ende);
                    }
                }
                await Task.Delay(takt * 2, ende);
            }
            catch (OperationCanceledException) { return; }
            catch (Exception e) when (e is IOException or InvalidDataException or ObjectDisposedException or UnauthorizedAccessException or TimeoutException) { try { await Task.Delay(takt * 2, ende); } catch (OperationCanceledException) { return; } } // Discord wurde geschlossen
    }

    static Dictionary<string, object> Stand(string version, string server, long seit)
    {
        var a = new Dictionary<string, object> { ["details"] = "Minecraft " + version, ["timestamps"] = new { start = seit } };
        if (server != "") a["state"] = Üf($"auf {server}"); return a;
    }

    static async Task<NamedPipeClientStream?> Verbinde(string leitung, CancellationToken ende)
    {
        for (var i = 0; i < 10; i++)
        {
            var p = new NamedPipeClientStream(".", leitung + i, PipeDirection.InOut, PipeOptions.Asynchronous);
            try { await p.ConnectAsync(200, ende); return p; } catch (Exception e) when (e is TimeoutException or IOException or UnauthorizedAccessException) { p.Dispose(); } catch { p.Dispose(); throw; }
        }
        return null;
    }

    /// <summary>Art und Länge, je vier Bytes, dann JSON</summary>
    static async Task Sende(Stream p, int art, object o, CancellationToken ende)
    {
        var b = JsonSerializer.SerializeToUtf8Bytes(o); var r = new byte[8 + b.Length];
        BinaryPrimitives.WriteInt32LittleEndian(r, art); BinaryPrimitives.WriteInt32LittleEndian(r.AsSpan(4), b.Length); b.CopyTo(r, 8);
        await p.WriteAsync(r, ende); await p.FlushAsync(ende);
    }

    static async Task<string> Lies(Stream p, CancellationToken ende)
    {
        var k = new byte[8]; await p.ReadExactlyAsync(k, ende); var n = BinaryPrimitives.ReadInt32LittleEndian(k.AsSpan(4)); if (n is < 0 or > 1_000_000) throw new InvalidDataException();
        var b = new byte[n]; await p.ReadExactlyAsync(b, ende); if (BinaryPrimitives.ReadInt32LittleEndian(k) == 2) throw new IOException("Discord legt auf"); return Encoding.UTF8.GetString(b);
    }

    /// <summary>Für --selbsttest: ein nachgebautes Discord auf diesem PC</summary>
    public static IEnumerable<string> Prüfe()
    {
        if (Environment.GetEnvironmentVariable("CI") == null) yield break; // siehe Server.Prüfe
        if (Task.Run(Probe).GetAwaiter().GetResult() is var ist && ist != "Minecraft 1.21/auf germanpvp.de Minecraft 1.21/- zu") yield return "Discord: " + ist;
    }

    static async Task<string> Probe()
    {
        var name = "flint-test-" + Guid.NewGuid().ToString("N") + "-"; var server = "germanpvp.de"; using var ende = new CancellationTokenSource(); using var uhr = new CancellationTokenSource(20_000); var r = new List<string>();
        using var d = new NamedPipeServerStream(name + "3", PipeDirection.InOut, 1, PipeTransmissionMode.Byte, PipeOptions.Asynchronous);
        var lauf = Zeige("1.21", () => server, ende.Token, name, 50);
        try
        {
            await d.WaitForConnectionAsync(uhr.Token); await Lies(d, uhr.Token); await Sende(d, 1, new { evt = "READY" }, uhr.Token);
            for (var i = 0; i < 2; i++)
            {
                using var j = JsonDocument.Parse(await Lies(d, uhr.Token)); var a = j.RootElement.GetProperty("args").GetProperty("activity"); r.Add(a.GetProperty("details").GetString() + "/" + (a.TryGetProperty("state", out var s) ? s.GetString() : "-"));
                server = "geheim.example"; await Sende(d, 1, new { ok = true }, uhr.Token);
            }
            ende.Cancel(); await lauf.WaitAsync(uhr.Token); r.Add(await d.ReadAsync(new byte[1], uhr.Token) == 0 ? "zu" : "offen"); // danach nimmt Discord die Anzeige von selbst weg
        }
        catch (Exception e) { r.Add(e.GetType().Name); }
        return string.Join(' ', r);
    }
}

public partial class Hauptfenster
{
    bool DiscordAn => Discord.AppId != "" && Lies("discord.txt") != "aus";

    void DiscordGewählt(object s, RoutedEventArgs e) { if (IsLoaded) Schreibe("discord.txt", DiscordSchalter.IsChecked == true ? "an" : "aus"); }

    /// <summary>Beim Start steht dort vielleicht noch etwas vom letzten Mal.</summary>
    void VergissServer(Profil p) { try { File.Delete(Path.Combine(core.InstanceDir(p.Id), "flint-server.txt")); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } }

    /// <summary>Wo das Spiel gerade ist, das schreibt es selbst auf, siehe Leute.java</summary>
    string SpieltAuf(Profil p) { try { return File.ReadAllText(Path.Combine(core.InstanceDir(p.Id), "flint-server.txt")).Trim(); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { return ""; } }
}
