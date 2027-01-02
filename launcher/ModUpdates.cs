using System.IO;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using System.Windows;

namespace FlintClient;

/// <summary>Ein Wechsel bei einem Update. Alt: die aufgehobene Datei, null = kam neu dazu. Projekt und Neu: was jetzt da ist, null = fiel dabei weg.</summary>
public sealed record Tausch(string? Alt, Mod? AltMod, Source Quelle, string? Projekt, string? Neu);

/// <summary>Updates für Mods, Texturen und Shader. Gesucht wird mit den Prüfsummen der Dateien, so kennt Modrinth auch selbst hineingelegte. Installiert wird nur auf Klick, und die alten Dateien bleiben bis zum nächsten Update liegen.</summary>
public sealed partial class Core
{
    string UpdateDatei(string id) => Path.Combine(InstanceDir(id), "flint-updates.json");
    string Altes(string id, string ordner) => Path.Combine(InstanceDir(id), "flint-rueckgaengig", ordner);
    string Wechsel(string id, string ordner) => Path.Combine(Altes(id, ordner), "wechsel.json");

    static string Blank(string pfad) { var n = Path.GetFileName(pfad); return n.EndsWith(Aus, StringComparison.OrdinalIgnoreCase) ? n[..^Aus.Length] : n; }
    public static string OhneAus(string pfad) => Blank(pfad);
    static string Summe(string datei) { using var s = new FileStream(datei, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete); return Convert.ToHexString(SHA1.HashData(s)).ToLowerInvariant(); }

    List<string> Dateien(string id, string ordner) => Path.Combine(InstanceDir(id), ordner) is var o && Directory.Exists(o) ? [.. Directory.GetFiles(o).Where(f => Blank(f).EndsWith(ordner == "mods" ? ".jar" : ".zip", StringComparison.OrdinalIgnoreCase))] : [];

    /// <summary>Was es Neueres gibt, je Dateiname. Die Antwort gilt eine Stunde, solange dieselben Dateien im Ordner liegen.</summary>
    public async Task<Dictionary<string, Mod>> Updates(Profil p, string ordner)
    {
        if (p.Paket || ordner == "mods" && p.Loader == Loader.Vanilla) return []; // die Fassungen eines Modpacks sind aufeinander abgestimmt
        try { return await Task.Run(() => Suche(p, ordner)); }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException or UnauthorizedAccessException or JsonException or InvalidOperationException or InvalidDataException or NullReferenceException) { return []; } // ohne Netz gibt es eben keinen Hinweis
    }

    async Task<Dictionary<string, Mod>> Suche(Profil p, string ordner)
    {
        var liste = ordner == "mods" ? Mods(p.Id) : []; var fest = p.Loader == Loader.Forge && ForgeMods.ContainsKey(p.V.Id); // diese Performance-Mods sind genau aufeinander abgestimmt
        var gesperrt = Broken.Where(b => b.Item1 == p.V.Id || b.Item1 == $"{p.V.Id}-{p.Loader}").Select(b => b.Item2.Replace("-", "")).ToList();
        bool Gesperrt(string datei) { if (gesperrt.Count == 0) return false; using var s = File.OpenRead(datei); return Inspect(s, p.Loader, true).Ids.Any(i => gesperrt.Contains(i.Replace("-", "").Replace("_", ""))); }
        var alle = Dateien(p.Id, ordner).Select(f => (Name: Blank(f), Pfad: f, M: liste.Find(m => m.File.Equals(Blank(f), StringComparison.OrdinalIgnoreCase)))).DistinctBy(x => x.Name.ToLowerInvariant()).Where(x => x.M is not { Source: Source.NoRisk } && !(fest && x.M?.Preset == true)).OrderBy(x => x.Name)
            .Select(x => (x.Name, x.M, x.Pfad, Sha: Summe(x.Pfad))).ToList();
        if (alle.Count == 0) return [];

        var stand = Hash(Encoding.UTF8.GetBytes($"{p.V.Id} {p.Loader} {HasCurseKey} {string.Join(' ', alle.Select(x => x.Name + x.Sha))}")); var merk = Merk(p.Id); var hier = merk[ordner] as JsonObject;
        var nicht = (hier?["nicht"] as JsonArray ?? []).Select(x => (string)x!).ToHashSet(); // passten beim letzten Versuch nicht zu den anderen Mods
        if ((string?)hier?["stand"] == stand && DateTimeOffset.UtcNow.ToUnixTimeSeconds() - (long)hier!["wann"]! is >= 0 and < 3600) return hier["neu"].Deserialize<Dictionary<string, Mod>>()!;

        var neu = new Dictionary<string, Mod>(); var beiModrinth = alle.Where(x => x.M is not { Source: Source.CurseForge }).ToList();
        var jetzt = (await Post("version_files", new() { ["hashes"] = new JsonArray([.. beiModrinth.Select(x => (JsonNode)x.Sha)]), ["algorithm"] = "sha1" })).AsObject();
        foreach (var gruppe in beiModrinth.Where(x => jetzt[x.Sha] != null).GroupBy(x => (string)jetzt[x.Sha]!["version_type"]!)) // eine Beta nur, wenn schon eine drin ist
        {
            var frage = new JsonObject { ["hashes"] = new JsonArray([.. gruppe.Select(x => (JsonNode)x.Sha)]), ["algorithm"] = "sha1", ["game_versions"] = new JsonArray(p.V.Id), ["version_types"] = new JsonArray([.. Arten(gruppe.Key).Select(a => (JsonNode)a)]) };
            if (ordner == "mods") frage["loaders"] = new JsonArray(ModrinthLoader(p.Loader));
            var antwort = (await Post("version_files/update", frage)).AsObject();
            foreach (var x in gruppe) if (antwort[x.Sha] is { } n && Neuer(jetzt[x.Sha]!, n) && FromModrinth(n) is var m && m.Sha1 != x.Sha) neu[x.Name] = m with { Preset = x.M?.Preset == true };
        }
        if (HasCurseKey)
            foreach (var x in alle.Where(x => x.M is { Source: Source.CurseForge }))
                if (await Fassungen(p, x.M!) is [{ Url: not null } n, ..] f && n.Id != x.M!.Id && f.Find(a => a.Id == x.M.Id) is { } da && n.Datum > da.Datum) neu[x.Name] = n with { Preset = x.M.Preset };
        foreach (var x in alle) if (neu.TryGetValue(x.Name, out var n) && (nicht.Contains(n.Id) || Gesperrt(x.Pfad))) neu.Remove(x.Name);

        merk[ordner] = new JsonObject { ["stand"] = stand, ["wann"] = DateTimeOffset.UtcNow.ToUnixTimeSeconds(), ["neu"] = JsonSerializer.SerializeToNode(neu), ["nicht"] = new JsonArray([.. nicht.Select(x => (JsonNode)x)]) };
        WriteAtomic(UpdateDatei(p.Id), merk.ToJsonString());
        return neu;
    }

    JsonObject Merk(string id) { try { return File.Exists(UpdateDatei(id)) ? JsonNode.Parse(File.ReadAllText(UpdateDatei(id)))!.AsObject() : []; } catch (Exception e) when (e is JsonException or InvalidOperationException) { return []; } }

    /// <summary>Welche Arten zu einer installierten passen: zu einem Release nur Releases</summary>
    internal static string[] Arten(string installiert) => installiert switch { "release" => ["release"], "beta" => ["release", "beta"], _ => ["release", "beta", "alpha"] };

    internal static bool Neuer(JsonNode jetzt, JsonNode neu) => (string)jetzt["project_id"]! == (string)neu["project_id"]! && (string)jetzt["id"]! != (string)neu["id"]! && (DateTime)neu["date_published"]! > (DateTime)jetzt["date_published"]!;

    static async Task<JsonNode> Post(string weg, JsonObject frage)
    {
        using var a = await Http.PostAsync($"{Modrinth}/{weg}", new StringContent(frage.ToJsonString(), Encoding.UTF8, "application/json"));
        return JsonNode.Parse(await a.EnsureSuccessStatusCode().Content.ReadAsStringAsync())!;
    }

    // ---- Einspielen ----

    /// <summary>Spielt Updates ein, alle zusammen und mit neuen Abhängigkeiten. Liefert einen Hinweis, wenn etwas nicht passt.</summary>
    public async Task<string> Aktualisiere(Profil p, string ordner, Dictionary<string, Mod> was, IProgress<string> log)
    {
        log.Report(Ü("Lade die Updates …"));
        if (ordner != "mods") { await AktualisierePakete(p, ordner, was, log); return ""; }
        var ids = was.Values.Where(m => m.Source == Source.Modrinth).Select(m => $"\"{Uri.EscapeDataString(m.Id)}\"").ToList(); // mit den Abhängigkeiten, die stehen nicht in der gemerkten Antwort
        var voll = ids.Count == 0 ? [] : (await Json($"{Modrinth}/versions?ids=[{string.Join(',', ids)}]")).AsArray().Select(x => FromModrinth(x!)).ToList();
        var hinweis = await MitSicherung(p, was, async () =>
        {
            var liste = Mods(p.Id); var eigene = was.Where(w => !liste.Any(m => m.File.Equals(w.Key, StringComparison.OrdinalIgnoreCase))).ToList(); // selbst hineingelegt, ab jetzt kennt Flint sie
            var aus = eigene.Where(w => !File.Exists(Path.Combine(InstanceDir(p.Id), "mods", w.Key))).Select(w => w.Value.Id).ToHashSet();
            var neu = was.Values.Select(w => (voll.Find(m => m.Id == w.Id) ?? w) with { Preset = w.Preset, Aus = aus.Contains(w.Id) }).ToList(); var rest = liste.Where(m => !neu.Any(n => n.Key == m.Key)).ToList();
            var dazu = new List<Mod>();
            foreach (var g in neu.GroupBy(n => n.Preset).OrderBy(g => g.Key)) dazu.AddRange((await Resolve(p.V, p.Loader, g, [.. rest.Concat(dazu).Select(m => m.Key)])).Where(d => !neu.Any(n => n.Key == d.Key)).Select(d => d with { Preset = g.Key }));
            foreach (var w in eigene) foreach (var f in new[] { w.Key, w.Key + Aus }) File.Delete(Path.Combine(InstanceDir(p.Id), "mods", f)); // liegt in der Sicherung
            var h = await Apply(p, [.. neu, .. rest, .. dazu], log);
            var jetzt = Mods(p.Id); var raus = liste.Where(a => neu.Find(n => n.Key == a.Key) is { } n && !jetzt.Any(j => j.Id == n.Id)).ToList(); // passte nicht dazu: dann lieber genau die Fassung von vorher
            return raus.Count == 0 ? h : await Apply(p, [.. raus, .. jetzt.Where(j => !raus.Any(r => r.Key == j.Key))], log);
        });
        var da = Mods(p.Id).Select(m => m.Id).ToHashSet(); var nicht = was.Values.Where(w => !da.Contains(w.Id)).ToList();
        if (nicht.Count > 0)
        {
            var merk = Merk(p.Id); if (merk[ordner] is JsonObject hier) { var l = hier["nicht"] as JsonArray ?? []; foreach (var n in nicht) l.Add(n.Id); hier["nicht"] = l.DeepClone(); WriteAtomic(UpdateDatei(p.Id), merk.ToJsonString()); }
            if (hinweis == "") return Üf($"{string.Join(", ", nicht.Select(n => n.File))} verträgt sich nicht mit den anderen Mods, dort bleibt die alte Fassung.");
        }
        return hinweis != "" ? hinweis + Ü(" Mit „Rückgängig“ ist alles wie vorher.") : "";
    }

    /// <summary>Führt etwas aus, das den Mods-Ordner ändert, und hebt auf, was dabei verschwindet.</summary>
    internal async Task<string> MitSicherung(Profil p, Dictionary<string, Mod> übernommen, Func<Task<string>> tun)
    {
        if (Läuft(p.Id)) throw new IOException(Ü("In diesem Profil läuft noch ein Spiel. Schließe es zuerst."));
        string mods = Path.Combine(InstanceDir(p.Id), "mods"), neu = Altes(p.Id, "mods") + ".neu"; if (Directory.Exists(neu)) Directory.Delete(neu, true);
        Directory.CreateDirectory(mods); Directory.CreateDirectory(neu);
        var vorher = Mods(p.Id); var lose = übernommen.Where(u => !vorher.Any(m => m.File.Equals(u.Key, StringComparison.OrdinalIgnoreCase))).ToList(); // Flint noch unbekannt
        foreach (var f in Dateien(p.Id, "mods").OrderBy(f => f.EndsWith(Aus))) if (Path.Combine(neu, Blank(f)) is var ziel && !File.Exists(ziel) && !CreateHardLink(ziel, f, 0)) File.Copy(f, ziel); // derselbe Inhalt unter zwei Namen kostet keinen Platz
        string hinweis;
        try { hinweis = await tun(); }
        catch
        {
            foreach (var u in lose) if (!Dateien(p.Id, "mods").Any(f => Blank(f).Equals(u.Key, StringComparison.OrdinalIgnoreCase))) File.Copy(Path.Combine(neu, u.Key), Path.Combine(mods, u.Key + (u.Value.Aus ? Aus : "")));
            Directory.Delete(neu, true); throw;
        }
        var nachher = Mods(p.Id); var wechsel = new List<Tausch>();
        foreach (var a in vorher) { var n = nachher.Find(m => m.Key == a.Key); if (File.Exists(Path.Combine(neu, a.File)) && (n == null || n.File != a.File || n.Sha1 != a.Sha1)) wechsel.Add(new(a.File, a, a.Source, n == null ? null : a.Project, n?.File)); }
        foreach (var u in lose) wechsel.Add(new(u.Key, null, u.Value.Source, u.Value.Project, nachher.Find(m => m.Key == u.Value.Key)?.File));
        foreach (var n in nachher.Where(n => !vorher.Any(a => a.Key == n.Key) && !lose.Any(u => u.Value.Key == n.Key))) wechsel.Add(new(null, null, n.Source, n.Project, n.File));
        Hebe(p.Id, "mods", neu, wechsel);
        return hinweis;
    }

    /// <summary>Behält von der Sicherung nur, was wirklich ersetzt wurde. Die vorige Sicherung verschwindet, es gibt immer nur eine.</summary>
    void Hebe(string id, string ordner, string neu, List<Tausch> wechsel)
    {
        if (wechsel.Count == 0) { Directory.Delete(neu, true); return; }
        foreach (var f in Directory.GetFiles(neu)) if (!wechsel.Any(t => t.Alt != null && t.Alt.Equals(Path.GetFileName(f), StringComparison.OrdinalIgnoreCase))) File.Delete(f);
        File.WriteAllText(Path.Combine(neu, "wechsel.json"), JsonSerializer.Serialize(wechsel, Pretty));
        if (Directory.Exists(Altes(id, ordner))) Directory.Delete(Altes(id, ordner), true);
        Directory.Move(neu, Altes(id, ordner));
    }

    /// <summary>Was sich zurücknehmen lässt: wann es war und wie viele Dateien dabei ersetzt wurden</summary>
    public (DateTime Wann, int Zahl)? Rücknehmbar(string id, string ordner)
    {
        try { return File.Exists(Wechsel(id, ordner)) ? (File.GetLastWriteTime(Wechsel(id, ordner)), Math.Max(1, Lies(id, ordner).Count(t => t.Alt != null))) : null; } catch (Exception e) when (e is IOException or JsonException) { return null; }
    }

    List<Tausch> Lies(string id, string ordner) => JsonSerializer.Deserialize<List<Tausch>>(File.ReadAllText(Wechsel(id, ordner)))!;

    /// <summary>Holt die Dateien vor dem letzten Update zurück. Was der Spieler seitdem selbst geändert hat, bleibt: Ein entfernter Mod kommt nicht wieder, ein ausgeschalteter bleibt aus.</summary>
    public void Nimm(Profil p, string ordner)
    {
        if (Läuft(p.Id)) throw new IOException(Ü("In diesem Profil läuft noch ein Spiel. Schließe es zuerst."));
        string ziel = Path.Combine(InstanceDir(p.Id), ordner), alt = Altes(p.Id, ordner); var liste = ordner == "mods" ? Mods(p.Id) : [];
        foreach (var t in Lies(p.Id, ordner))
        {
            var jetzt = liste.Find(m => t.Projekt != null && m.Key == (t.Quelle, t.Projekt)); var name = jetzt?.File ?? t.Neu;
            var da = name == null ? null : Dateien(p.Id, ordner).Find(f => Blank(f).Equals(name, StringComparison.OrdinalIgnoreCase));
            if (t.Neu != null && da == null || t.Neu == null && t.AltMod is { } weg && liste.Any(m => m.Key == weg.Key)) continue;
            var aus = da != null ? da.EndsWith(Aus, StringComparison.OrdinalIgnoreCase) : t.AltMod?.Aus == true;
            if (t.Alt != null) File.Copy(Path.Combine(alt, t.Alt), Path.Combine(ziel, t.Alt + (aus ? Aus : "")), true);
            if (da != null && !(t.Alt ?? "").Equals(Blank(da), StringComparison.OrdinalIgnoreCase)) File.Delete(da);
            if (jetzt != null) liste.Remove(jetzt);
            if (t.AltMod != null) liste.Add(t.AltMod with { Aus = aus });
            if (ordner != "mods" && t is { Alt: not null, Neu: not null }) Umbenannt(p.Id, ordner, t.Neu, t.Alt);
        }
        if (ordner == "mods") WriteAtomic(ModList(p.Id), JsonSerializer.Serialize(liste, Pretty));
        Directory.Delete(alt, true);
    }

    async Task AktualisierePakete(Profil p, string ordner, Dictionary<string, Mod> was, IProgress<string> log)
    {
        if (Läuft(p.Id)) throw new IOException(Ü("In diesem Profil läuft noch ein Spiel. Schließe es zuerst."));
        string ziel = Path.Combine(InstanceDir(p.Id), ordner), neu = Altes(p.Id, ordner) + ".neu"; if (Directory.Exists(neu)) Directory.Delete(neu, true);
        Directory.CreateDirectory(neu); var geladen = Directory.CreateDirectory(Path.Combine(neu, "geladen")).FullName;
        try { foreach (var m in was.Values) { log.Report(Üf($"Lade {m.File} …")); await Download(Adresse(m), Path.Combine(geladen, SafeName(m.File, ".zip")), m.Sha1); } } catch { Directory.Delete(neu, true); throw; }
        TauschePakete(p, ordner, was, ziel, neu, geladen);
    }

    /// <summary>Die alte Datei geht erst, wenn die neue an ihrem Platz liegt. Klemmt eine, etwa weil ein Spiel sie offen hat, bleiben die schon getauschten getauscht und lassen sich zurücknehmen.</summary>
    void TauschePakete(Profil p, string ordner, Dictionary<string, Mod> was, string ziel, string neu, string geladen)
    {
        var wechsel = new List<Tausch>();
        try
        {
            foreach (var (alt, m) in was)
            {
                if (Dateien(p.Id, ordner).Find(f => Blank(f).Equals(alt, StringComparison.OrdinalIgnoreCase)) is not { } da) continue;
                string merk = Path.Combine(neu, alt), wohin = Path.Combine(ziel, m.File + (da.EndsWith(Aus, StringComparison.OrdinalIgnoreCase) ? Aus : "")); var selbe = wohin.Equals(da, StringComparison.OrdinalIgnoreCase);
                if (!CreateHardLink(merk, da, 0)) File.Copy(da, merk); // derselbe Inhalt unter zwei Namen kostet keinen Platz
                File.Move(Path.Combine(geladen, m.File), wohin, true);
                if (!selbe) try { File.Delete(da); } catch { File.Delete(wohin); throw; }
                wechsel.Add(new(alt, null, m.Source, m.Project, m.File)); Umbenannt(p.Id, ordner, alt, m.File);
            }
        }
        finally { Directory.Delete(geladen, true); Hebe(p.Id, ordner, neu, wechsel); }
    }

    /// <summary>Das gewählte Paket steht mit seinem Dateinamen in den Einstellungen. Damit es nach einem Update gewählt bleibt, zieht der neue Name dort mit ein.</summary>
    void Umbenannt(string id, string ordner, string von, string nach)
    {
        if (von == nach) return; var dir = InstanceDir(id);
        foreach (var f in ordner == "resourcepacks" ? ["options.txt"] : new[] { "optionsshaders.txt", "config/iris.properties", "config/oculus.properties" })
            if (Path.Combine(dir, f) is var d && File.Exists(d) && File.ReadAllText(d) is var t && Regex.Replace(t, $@"(?<=[""/=]){Regex.Escape(von)}(?=[""\r\n]|$)", nach.Replace("$", "$$")) is var n && n != t) WriteAtomic(d, n);
        if (Path.Combine(dir, ordner, von + ".txt") is var einst && File.Exists(einst)) File.Move(einst, Path.Combine(dir, ordner, nach + ".txt"), true); // Einstellungen eines Shaders
        if (File.Exists(PaketListe(id))) File.WriteAllLines(PaketListe(id), File.ReadAllLines(PaketListe(id)).Select(z => z.EndsWith("|" + von) ? z[..^von.Length] + nach : z));
    }

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern bool CreateHardLink(string neu, string da, nint sicherheit);

    /// <summary>Für --selbsttest: Update und Rücknahme in einem Wegwerf-Ordner, ohne Netz</summary>
    internal IEnumerable<string> PrüfeUpdates(McVersion v)
    {
        JsonNode F(string id, string tag, string projekt = "p") => JsonNode.Parse($$"""{"id":"{{id}}","project_id":"{{projekt}}","date_published":"2026-01-{{tag}}T00:00:00Z"}""")!;
        if (!Neuer(F("a", "01"), F("b", "02")) || Neuer(F("a", "01"), F("a", "02")) || Neuer(F("a", "02"), F("b", "01")) || Neuer(F("a", "01"), F("b", "02", "q")) || string.Join(' ', Arten("release").Concat(Arten("beta"))) != "release release beta") yield return "Updates: neuer";
        var p = new Profil("updates", "U", v, Loader.Fabric, "", "stone"); var mods = Path.Combine(InstanceDir(p.Id), "mods"); Directory.CreateDirectory(mods);
        Mod M(string projekt, string datei, bool aus = false) => new(Source.Modrinth, projekt, datei, datei, null, Hash(Encoding.UTF8.GetBytes(datei)), false, aus);
        void Lege(params Mod[] alle) { foreach (var f in Directory.GetFiles(mods).Where(f => !f.Contains("fremd"))) File.Delete(f); foreach (var m in alle) File.WriteAllText(Path.Combine(mods, m.Datei), m.File); WriteAtomic(ModList(p.Id), JsonSerializer.Serialize(alle)); }
        string Stand() => string.Join(' ', Directory.GetFiles(mods).Select(f => Path.GetFileName(f) + (File.ReadAllText(f) == Blank(f) ? "" : "!")).Order(StringComparer.Ordinal)) + " | " + string.Join(' ', Mods(p.Id).Select(m => m.Datei).Order(StringComparer.Ordinal));
        void Update(Dictionary<string, Mod> was, params Mod[] nachher) => MitSicherung(p, was, () => { foreach (var w in was.Keys.Where(k => k.Contains("lose"))) File.Delete(Path.Combine(mods, w)); Lege(nachher); return Task.FromResult(""); }).GetAwaiter().GetResult();
        string[] Lauf(Action ändern) { Lege(M("a", "a1.jar"), M("b", "b1.jar", true), M("c", "c1.jar")); File.WriteAllText(Path.Combine(mods, "fremd.jar"), "fremd.jar"); Update([], M("a", "a2.jar"), M("b", "b2.jar", true), M("c", "c1.jar"), M("d", "d1.jar")); var mitte = Stand(); ändern(); Nimm(p, "mods"); return [mitte, Stand(), "" + Directory.Exists(Altes(p.Id, "mods"))]; }
        foreach (var (name, ist, soll) in new[]
        {
            ("hin und zurück", string.Join(" / ", Lauf(() => { })), "a2.jar b2.jar.disabled c1.jar d1.jar fremd.jar | a2.jar b2.jar.disabled c1.jar d1.jar / a1.jar b1.jar.disabled c1.jar fremd.jar | a1.jar b1.jar.disabled c1.jar / False"),
            ("seitdem entfernt und dazugekommen", Lauf(() => { File.WriteAllText(Path.Combine(mods, "e1.jar"), "e1.jar"); File.Delete(Path.Combine(mods, "a2.jar")); WriteAtomic(ModList(p.Id), JsonSerializer.Serialize(Mods(p.Id).Where(m => m.Project != "a").Append(M("e", "e1.jar")))); })[1], "b1.jar.disabled c1.jar e1.jar fremd.jar | b1.jar.disabled c1.jar e1.jar"),
            ("seitdem umgeschaltet", Lauf(() => { File.Move(Path.Combine(mods, "a2.jar"), Path.Combine(mods, "a2.jar.disabled")); File.Move(Path.Combine(mods, "b2.jar.disabled"), Path.Combine(mods, "b2.jar")); WriteAtomic(ModList(p.Id), JsonSerializer.Serialize(Mods(p.Id).Select(m => m.Project is "a" or "b" ? m with { Aus = !m.Aus } : m))); })[1], "a1.jar.disabled b1.jar c1.jar fremd.jar | a1.jar.disabled b1.jar c1.jar"),
        }) if (ist != soll) yield return $"Updates {name}: {ist}";
        Lege(M("c", "c1.jar")); File.WriteAllText(Path.Combine(mods, "lose1.jar"), "lose1.jar"); Update(new() { ["lose1.jar"] = M("l", "lose2.jar") }, M("c", "c1.jar"), M("l", "lose2.jar")); Nimm(p, "mods");
        if (Stand() != "c1.jar fremd.jar lose1.jar | c1.jar") yield return "Updates lose Datei: " + Stand();
        try { MitSicherung(p, new() { ["lose1.jar"] = M("l", "lose2.jar") }, () => { File.Delete(Path.Combine(mods, "lose1.jar")); throw new IOException(); }).GetAwaiter().GetResult(); } catch (IOException) { }
        if (Stand() != "c1.jar fremd.jar lose1.jar | c1.jar" || Rücknehmbar(p.Id, "mods") != null) yield return "Updates nach einem Fehler: " + Stand();
        var o = Path.Combine(InstanceDir(p.Id), "options.txt"); File.WriteAllText(o, "resourcePacks:[\"vanilla\",\"file/Alt 1.zip\",\"file/x Alt 1.zip\"]\n"); Umbenannt(p.Id, "resourcepacks", "Alt 1.zip", "Neu $1.zip");
        if (File.ReadAllText(o) != "resourcePacks:[\"vanilla\",\"file/Neu $1.zip\",\"file/x Alt 1.zip\"]\n") yield return "Updates Paketname: " + File.ReadAllText(o);
        // Pakete: gleicher Name, neuer Name, ausgeschaltet, und eines klemmt
        var rp = Path.Combine(InstanceDir(p.Id), "resourcepacks"); var halb = Altes(p.Id, "resourcepacks") + ".neu"; var gel = Path.Combine(halb, "geladen"); Directory.CreateDirectory(rp); Directory.CreateDirectory(gel);
        foreach (var n in new[] { "a.zip", "b1.zip", "c1.zip.disabled", "d1.zip" }) File.WriteAllText(Path.Combine(rp, n), "alt"); foreach (var n in new[] { "a.zip", "b2.zip", "c2.zip" }) File.WriteAllText(Path.Combine(gel, n), "neu"); // d2.zip fehlt
        string Pakete() => string.Join(' ', Directory.GetFiles(rp).Order(StringComparer.Ordinal).Select(f => Path.GetFileName(f) + "=" + File.ReadAllText(f)));
        var klemmt = false; try { TauschePakete(p, "resourcepacks", new() { ["a.zip"] = M("a", "a.zip"), ["b1.zip"] = M("b", "b2.zip"), ["c1.zip"] = M("c", "c2.zip"), ["d1.zip"] = M("d", "d2.zip") }, rp, halb, gel); } catch (IOException) { klemmt = true; }
        if (!klemmt || Pakete() != "a.zip=neu b2.zip=neu c2.zip.disabled=neu d1.zip=alt") yield return "Updates Pakete: " + Pakete();
        Nimm(p, "resourcepacks"); if (Pakete() != "a.zip=alt b1.zip=alt c1.zip.disabled=alt d1.zip=alt") yield return "Updates Pakete zurück: " + Pakete();
    }
}

public partial class Hauptfenster
{
    static string Updateordner(string bereich) => bereich switch { "mods" or "flint" => "mods", "resourcepacks" or "shaderpacks" => bereich, _ => "" };

    /// <summary>Die Zeile über den Kacheln: wie viele Updates es gibt und ob sich das letzte zurücknehmen lässt</summary>
    void ZeigeUpdates(Profil p, bool zeigen)
    {
        var ordner = Updateordner(bereich); var n = ordner == "" ? 0 : updates.GetValueOrDefault(p.Id + "/" + ordner)?.Count ?? 0;
        var zurück = ordner == "" ? null : core.Rücknehmbar(p.Id, ordner); if (zurück is { } z && DateTime.Now - z.Wann > TimeSpan.FromDays(7)) zurück = null; // danach will das niemand mehr
        Updateleiste.Visibility = zeigen && (n > 0 || zurück != null) ? Visibility.Visible : Visibility.Collapsed;
        AlleUpdates.Visibility = n > 0 ? Visibility.Visible : Visibility.Collapsed; Rückgängig.Visibility = zurück != null ? Visibility.Visible : Visibility.Collapsed;
        var (eins, viele) = ordner switch { "mods" => (Ü("Ein Mod"), "Mods"), "resourcepacks" => (Ü("Ein Paket"), Ü("Pakete")), _ => (Ü("Ein Shader"), Ü("Shader")) };
        var dort = ordner == "mods" && n > 0 ? updates[p.Id + "/mods"].Values.Count(m => m.Preset != (bereich == "flint")) : 0; var unter = bereich == "flint" ? Ü("unter „Mods“") : Ü("unter „Flint Client“"); // eigene und mitgelieferte Mods liegen in einem Ordner, stehen aber auf zwei Seiten
        UpdateText.Text = n > 0 ? (n == 1 ? Ü("Ein Update ist da") : Üf($"{n} Updates sind da")) + (dort == 0 ? "." : dort == n ? $", {unter}." : Üf($", {dort} davon {unter}.")) : zurück is { } w ? w.Zahl == 1 ? Üf($"{eins} wurde aktualisiert. {Vor(w.Wann)}.") : Üf($"{w.Zahl} {viele} wurden aktualisiert. {Vor(w.Wann)}.") : "";
    }

    void EinenAktualisieren(object s, RoutedEventArgs e) { var k = (Kachel)((FrameworkElement)s).Tag; Spiele(new() { [Core.OhneAus(k.X.Pfad)] = k.Neuer! }, Üf($"{k.Titel} ist jetzt {k.Neuer!.File}.")); }

    void AlleAktualisieren(object s, RoutedEventArgs e) { if (updates.GetValueOrDefault(P!.Id + "/" + Updateordner(bereich)) is { Count: > 0 } u) Spiele(u, u.Count == 1 ? Ü("Das Update ist drin.") : Üf($"{u.Count} Updates sind drin.")); }

    async void Spiele(Dictionary<string, Mod> was, string fertig)
    {
        var p = P!; var ordner = Updateordner(bereich); var hinweis = "";
        if (await Arbeite(async () => hinweis = await core.Aktualisiere(p, ordner, was, Fortschritt), true)) Meldung.Text = hinweis != "" ? hinweis : fertig;
    }

    async void ZurückNehmen(object s, RoutedEventArgs e)
    {
        var p = P!; var ordner = Updateordner(bereich);
        if (await Arbeite(() => Task.Run(() => core.Nimm(p, ordner)))) Meldung.Text = Ü("Alles ist wieder wie vor dem Update.");
    }
}
