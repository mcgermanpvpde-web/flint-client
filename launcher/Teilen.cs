using System.Globalization;
using System.IO;
using System.Net.Http;

namespace FlintClient;

/// <summary>Wer die Sachen von Flint sieht. Das Spiel liest dieselbe Datei teilen.txt, siehe Leute.java.</summary>
public sealed class Teilen
{
    public static readonly (string Id, string Name)[] Stufen = [("ich", Ü("Nur ich")), ("freunde", Ü("Freunde")), ("alle", Ü("Alle mit Flint"))];
    public Dictionary<string, string> Wer = Stück.Arten.ToDictionary(a => a, _ => "alle");
    public List<string> Freunde = [];
    public bool An = true;
    /// <summary>Freunde online: Name -> Spieler-ID, und ob Freunde sehen dürfen, wo man spielt. Von allein ist das aus.</summary>
    public Dictionary<string, string> Ids = new(StringComparer.OrdinalIgnoreCase);
    public bool Zeigen;

    public static Teilen Lies(string data)
    {
        var t = new Teilen();
        try
        {
            foreach (var z in File.ReadAllLines(Path.Combine(data, "teilen.txt")))
                if (z.Split('=', 2) is not [var k, var v]) continue;
                else if (t.Wer.ContainsKey(k) && Stufen.Any(s => s.Id == v)) t.Wer[k] = v;
                else if (k == "freunde") t.Freunde = [.. v.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)];
                else if (k == "zeigen") t.Zeigen = v == "an";
                else if (k == "freundeids") { foreach (var f in v.Split(',')) if (f.Split(':') is [var n, { Length: 32 } id] && id.All(char.IsAsciiHexDigitLower)) t.Ids[n] = id; }
                else if (k == "netz") t.An = v != "aus";
        }
        catch (IOException) { } // noch nie etwas geändert
        return t;
    }

    public void Merke(string data) => Zettel.Setze(Path.Combine(data, "teilen.txt"), new(Wer) { ["freunde"] = string.Join(',', Freunde), ["netz"] = An ? "an" : "aus", ["zeigen"] = Zeigen ? "an" : "aus", ["freundeids"] = string.Join(',', Ids.Where(i => Freunde.Contains(i.Key, StringComparer.OrdinalIgnoreCase)).Select(i => i.Key + ":" + i.Value)) });
}

public sealed partial class Core
{
    /// <summary>Der Vermittler bei Cloudflare (Ordner vermittler). Leer: Emotes und Garderobe sieht nur der Spieler selbst, und die Auswahl dafür ist ausgeblendet.</summary>
    public static string Vermittler = "wss://flint.mc-germanpvp-de.workers.dev";

    /// <summary>Womit sich das Spiel beim Vermittler ausweist: ein Schlüssel, den Mojang für dieses Konto unterschrieben hat und der nach zwei Tagen verfällt. Den Schlüssel des Kontos bekommt der Vermittler nie. null = heute ohne die anderen.</summary>
    public async Task<string?> Ausweis(Konto konto)
    {
        if (Vermittler == "" || !Teilen.Lies(data).An) return null;
        try
        {
            var (_, j) = await Rede(Dienste + "player/certificates", new ByteArrayContent([]), konto.Token).WaitAsync(TimeSpan.FromSeconds(6));
            if ((string?)j?["publicKeySignatureV2"] is not { } unterschrift || (string?)j["expiresAt"] is not { } bis) return null;
            static string Kern(string? pem) => string.Concat((pem ?? "").Split('\n').Select(z => z.Trim()).Where(z => !z.StartsWith("-----")));
            return string.Join('|', Vermittler, konto.Id, DateTimeOffset.Parse(bis, CultureInfo.InvariantCulture).ToUnixTimeMilliseconds(), Kern((string?)j["keyPair"]?["publicKey"]), Kern((string?)j["keyPair"]?["privateKey"]), unterschrift);
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException or TimeoutException or System.Text.Json.JsonException or FormatException) { return null; }
    }
}
