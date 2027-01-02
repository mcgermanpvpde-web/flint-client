using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Controls;

namespace FlintClient;

/// <summary>Ein Profil als Text zum Verschicken: Version, Mod-Loader und welche Mods, Texturen und Shader. Alles steht im Code selbst, einen Server braucht es nicht. Dateien stecken keine darin, die holt Flint beim Freund von Modrinth und CurseForge.</summary>
public sealed record Teilcode(string Name, string Version, Loader Loader, string LoaderVersion, string Bild, bool Flint, bool Paket, List<Teilcode.Stück> Mods, List<Teilcode.Stück> Pakete)
{
    /// <summary>Art: m und c sind Mods von Modrinth und CurseForge, r und s Texturen und Shader</summary>
    public sealed record Stück(Source Quelle, string Projekt, string Id, bool Aus, Art Art);
    const string Anfang = "FLINT1-"; const int Meiste = 500;

    public override string ToString()
    {
        static string Kurz(Stück x) => (x.Aus ? "-" : "") + (x.Quelle == Source.Modrinth ? "m" : "c") + (x.Art == Art.Mods ? "" : x.Art == Art.Resourcepacks ? "r" : "s") + ":" + x.Projekt + ":" + x.Id;
        var j = new JsonObject { ["n"] = Name, ["v"] = Version, ["l"] = "" + Loader, ["f"] = LoaderVersion, ["b"] = Bild, ["c"] = Flint, ["p"] = Paket, ["m"] = new JsonArray([.. Mods.Concat(Pakete).Select(x => (JsonNode)Kurz(x))]) };
        var m = new MemoryStream(); using (var d = new DeflateStream(m, CompressionLevel.SmallestSize, true)) d.Write(Encoding.UTF8.GetBytes(j.ToJsonString()));
        return Anfang + Convert.ToBase64String(m.ToArray()).TrimEnd('=').Replace('+', '-').Replace('/', '_');
    }

    /// <summary>Den Code schreibt ein Fremder, deshalb wird alles darin geprüft. null = kein Code von Flint oder nicht vollständig kopiert</summary>
    public static Teilcode? Lies(string text)
    {
        text = Regex.Replace(text, @"[\s`*]", ""); if (!text.StartsWith(Anfang) || text.Length > 60_000) return null; // Discord und Briefe brechen lange Zeilen um
        try
        {
            var b = text[Anfang.Length..].Replace('-', '+').Replace('_', '/'); using var d = new DeflateStream(new MemoryStream(Convert.FromBase64String(b.PadRight((b.Length + 3) / 4 * 4, '='))), CompressionMode.Decompress);
            var roh = new byte[200_000]; var n = d.ReadAtLeast(roh, roh.Length, false); if (n == roh.Length) return null; // eine Bombe
            var j = JsonNode.Parse(roh.AsSpan(0, n))!; string S(string k) => (string?)j[k] ?? "";
            var teile = j["m"]!.AsArray().Select(x => Regex.Match((string)x!, @"^(-?)([mc])([rs]?):([A-Za-z0-9_-]{1,64}):([A-Za-z0-9]{0,16})$")).ToList();
            if (teile.Count > Meiste || teile.Any(t => !t.Success) || !Regex.IsMatch(S("v"), @"^[\w.+ -]{1,40}$") || !Regex.IsMatch(S("f"), @"^[\w.+-]{0,60}$") || !Enum.TryParse<Loader>(S("l"), out var loader) || !Enum.IsDefined(loader)) return null;
            var alle = teile.Select(t => new Stück(t.Groups[2].Value == "m" ? Source.Modrinth : Source.CurseForge, t.Groups[4].Value, t.Groups[5].Value, t.Groups[1].Value != "", t.Groups[3].Value switch { "r" => Art.Resourcepacks, "s" => Art.Shaderpacks, _ => Art.Mods })).ToList();
            var name = Regex.Replace(S("n"), @"\p{C}", "").Trim(); name = name.Length > 40 ? name[..40].Trim() : name == "" ? "Profil" : name;
            return new(name, S("v"), loader, S("f"), Core.Blöcke.Contains(S("b")) ? S("b") : Core.Blöcke[0], (bool?)j["c"] ?? true, (bool?)j["p"] ?? false, [.. alle.Where(x => x.Art == Art.Mods && x.Id != "")], [.. alle.Where(x => x.Art != Art.Mods)]);
        }
        catch (Exception e) when (e is FormatException or InvalidDataException or JsonException or InvalidOperationException or NullReferenceException) { return null; }
    }

    /// <summary>Für --selbsttest</summary>
    internal static IEnumerable<string> Prüfe()
    {
        var c = new Teilcode("Mit Füchsin", "1.21.11", Loader.Fabric, "0.18.1", "tnt_side", true, false, [new(Source.Modrinth, "AANobbMI", "abcdEFGH", false, Art.Mods), new(Source.CurseForge, "238222", "1234567", true, Art.Mods)], [new(Source.Modrinth, "pack", "", false, Art.Resourcepacks)]);
        var text = "" + c; var da = Lies("  " + text[..30] + "\r\n" + text[30..] + "\n");
        if (da == null || da with { Mods = c.Mods, Pakete = c.Pakete } != c || !da.Mods.SequenceEqual(c.Mods) || !da.Pakete.SequenceEqual(c.Pakete)) yield return "Teilcode: " + da;
        static string Böse(string json) { var m = new MemoryStream(); using (var d = new DeflateStream(m, CompressionLevel.Fastest, true)) d.Write(Encoding.UTF8.GetBytes(json)); return Anfang + Convert.ToBase64String(m.ToArray()); }
        foreach (var t in new[] { "", "FLINT1-", "hallo", text[..40], Böse("[]"), Böse("{}"), Böse("""{"v":"1.21","l":"Fabric","m":["m:../../x:abc"]}"""), Böse("""{"v":"../1.21","l":"Fabric","m":[]}"""), Böse("""{"v":"1.21","l":"99","m":[]}"""), Böse("""{"v":"1.21","l":"Fabric","m":[1]}"""), Böse("{\"n\":\"" + new string('a', 300_000) + "\"}") })
            if (Lies(t) != null) yield return "Teilcode nimmt an: " + (t.Length > 80 ? t[..80] : t);
    }
}

public sealed partial class Core
{
    /// <summary>Was ein Freund braucht, um dasselbe Profil zu bekommen. Eigene: so viele selbst hineingelegte Mods kann der Code nicht mitnehmen.</summary>
    public (Teilcode Code, int Eigene) Teile(Profil p)
    {
        var mods = Mods(p.Id); var ordner = Path.Combine(InstanceDir(p.Id), "mods");
        var eigene = Directory.Exists(ordner) ? Directory.GetFiles(ordner).Where(f => f.EndsWith(".jar") || f.EndsWith(".jar" + Aus)).Count(f => !mods.Any(m => m.Datei.Equals(Path.GetFileName(f), StringComparison.OrdinalIgnoreCase))) : 0;
        var pakete = new[] { Art.Resourcepacks, Art.Shaderpacks }.SelectMany(a => Vorhanden(p, a).Select(x => new Teilcode.Stück(x.Item1, x.Item2, "", false, a)));
        return (new(p.Name, p.V.Id, p.Loader, p.LoaderVersion, p.Bild == EigenesBild ? Blöcke[0] : p.Bild, p.Flint, p.Paket, [.. mods.Where(m => !m.Preset && m.Source is Source.Modrinth or Source.CurseForge).Select(m => new Teilcode.Stück(m.Source, m.Project, m.Id, m.Aus, Art.Mods))], [.. pakete]), eigene);
    }

    /// <summary>Baut das Profil aus dem Code eines Freundes. Liefert dazu, was nicht zu bekommen war.</summary>
    public async Task<(Profil, string)> AusCode(Teilcode c, List<McVersion> versionen, int ramGb, IProgress<string> log)
    {
        var v = versionen.Find(x => x.Id == c.Version) ?? throw new IOException(Üf($"Minecraft {c.Version} gibt es bei Mojang nicht."));
        if (!v.Loaders.Contains(c.Loader)) throw new IOException(Üf($"{c.Loader} gibt es für {v.Id} nicht."));
        log.Report(Ü("Suche die Mods aus dem Code …"));
        var mods = new List<Mod>(); var fehlt = 0;
        foreach (var teil in c.Mods.Where(m => m.Quelle == Source.Modrinth).Chunk(100))
            mods.AddRange((await Json($"{Modrinth}/versions?ids=[{string.Join(',', teil.Select(m => $"\"{m.Id}\""))}]")).AsArray().Select(x => FromModrinth(x!)));
        var curse = c.Mods.Where(m => m.Quelle == Source.CurseForge && long.TryParse(m.Id, out _)).ToList();
        if (curse.Count > 0 && HasCurseKey) mods.AddRange((await Curse("/v1/mods/files", new JsonObject { ["fileIds"] = new JsonArray([.. curse.Select(m => (JsonNode)long.Parse(m.Id))]) }))["data"]!.AsArray().Select(f => FromCurse(f!, "" + f!["modId"])).Where(m => m.Url != null));
        mods = [.. mods.Where(m => m.File.EndsWith(".jar", StringComparison.OrdinalIgnoreCase)).DistinctBy(m => m.Key).Select(m => m with { Aus = c.Mods.Any(x => x.Id == m.Id && x.Aus) })]; fehlt += c.Mods.Count - mods.Count;

        Profil p; var hinweis = "";
        if (c.Paket)
        {
            p = await Aufnehmen(c.Name, v.Id, c.Loader, c.LoaderVersion, "", versionen, ramGb, log, async dir =>
            {
                var n = 0; await Parallel.ForEachAsync(mods, new ParallelOptions { MaxDegreeOfParallelism = 8 }, async (m, _) => { SafeName(m.File); await Download(Adresse(m), Path.Combine(dir, "mods", m.Datei), m.Sha1); log.Report(Üf($"Lade Datei {Interlocked.Increment(ref n)} von {mods.Count} …")); });
                return mods;
            });
            Save(p = p with { Bild = c.Bild, Flint = c.Flint }); if (!c.Flint) await WriteProfile(p, ramGb);
        }
        else
        {
            p = new Profil(NeueId(c.Name), c.Name, v, c.Loader, "", c.Bild, c.LoaderVersion, 0, c.Flint);
            try { hinweis = await Install(p, ramGb, log); if (mods.Count > 0 && await Apply(p, [.. mods, .. Mods(p.Id)], log) is { Length: > 0 } h) hinweis = h; }
            catch { if (Directory.Exists(InstanceDir(p.Id))) Directory.Delete(InstanceDir(p.Id), true); Vergiss(p.Id); throw; } // nichts Halbes
        }
        foreach (var x in c.Pakete) try { await AddPack(p, x.Art, x.Quelle, x.Projekt, log); } catch (Exception e) when (!Ab.IsCancellationRequested && e is IOException or HttpRequestException or TaskCanceledException) { fehlt++; } // das Profil läuft auch ohne
        if (fehlt > 0) hinweis = (curse.Count > 0 && !HasCurseKey ? Üf($"{fehlt} Dateien fehlen noch. Für die von CurseForge brauchst du einen eigenen Schlüssel, den trägst du in den Optionen ein.") : Üf($"{fehlt} Dateien aus dem Code gibt es nicht mehr.")) + (hinweis == "" ? "" : " " + hinweis);
        return (p, hinweis);
    }
}

public partial class Hauptfenster
{
    async void ProfilTeilen(object s, RoutedEventArgs e)
    {
        var p = P!; var (code, eigene) = await Task.Run(() => core.Teile(p));
        try { Clipboard.SetDataObject("" + code, true); } catch (System.Runtime.InteropServices.COMException) { Meldung.Text = Ü("Die Zwischenablage ist gerade belegt. Versuche es noch einmal."); return; }
        Meldung.Text = Ü("Der Code ist kopiert. Schicke ihn einem Freund, er wählt in Flint „Erstellen“ und dann „Aus einem Code“.") + (eigene == 0 ? "" : " " + Üf($"Mods, die du selbst hineingelegt hast, sind nicht dabei: {eigene}."));
    }

    void AusCode(object s, RoutedEventArgs e)
    {
        var da = ""; try { da = Clipboard.ContainsText() ? Clipboard.GetText() : ""; } catch (System.Runtime.InteropServices.COMException) { } // dann fügt man ihn selbst ein
        CodeFeld.Text = Teilcode.Lies(da) != null ? da.Trim() : ""; Schritt(WCode); CodeFeld.Focus(); CodeGetippt(s, null!);
    }

    void CodeGetippt(object s, TextChangedEventArgs e)
    {
        var c = Teilcode.Lies(CodeFeld.Text); Fertig.IsEnabled = c != null && !beschäftigt;
        CodeText.Text = c != null ? $"{c.Name}: {c.Version}, {LoaderName(c.Loader)}" + (c.Mods.Count > 0 ? ", " + (c.Mods.Count == 1 ? Ü("ein Mod") : Üf($"{c.Mods.Count} Mods")) : "") + (c.Pakete.Count > 0 ? ", " + (c.Pakete.Count == 1 ? Ü("ein Paket") : Üf($"{c.Pakete.Count} Pakete")) : "")
            : CodeFeld.Text.Trim() == "" ? "" : Ü("Das ist kein vollständiger Code. Er beginnt mit FLINT1- und muss ganz kopiert sein.");
    }

    void CodeNehmen() { if (Teilcode.Lies(CodeFeld.Text) is { } c) Hole(() => core.AusCode(c, versionen, ram, Fortschritt)); }
}
