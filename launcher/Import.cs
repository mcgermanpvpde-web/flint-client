using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;

namespace FlintClient;

/// <summary>Ein Profil aus einem anderen Launcher. Ordner ist sein Minecraft-Ordner mit Mods und Welten.</summary>
public sealed record Fremd(string Name, string Version, Loader Loader, string LoaderVersion, string Ordner, string Herkunft) { public override string ToString() => Name; }

public sealed partial class Core
{
    /// <summary>Profilbild kommt aus dieser Datei im Profilordner statt aus einer Blocktextur.</summary>
    public const string EigenesBild = "flint-bild";

    // ---- Modpacks ----

    /// <summary>Neueste Fassung eines Modpacks als neues Profil. Liefert dazu einen Hinweis, falls etwas von Hand zu laden ist.</summary>
    public async Task<(Profil, string)> InstallPack(Hit h, List<McVersion> versionen, int ramGb, IProgress<string> log)
    {
        log.Report(Üf($"Suche {h.Title} …"));
        Mod datei;
        if (h.Source == Source.Modrinth) datei = (await Json($"{Modrinth}/project/{h.Project}/version?include_changelog=false")).AsArray().OrderBy(v => (string)v!["version_type"]! == "release" ? 0 : 1).Select(v => FromModrinth(v!)).FirstOrDefault() ?? throw new IOException(Ü("Dieses Modpack hat noch keine Datei."));
        else datei = (await Curse($"/v1/mods/{h.Project}/files?pageSize=50"))["data"]!.AsArray().Select(f => f!).Where(f => (bool?)f["isServerPack"] != true).OrderByDescending(f => (DateTime)f["fileDate"]!).OrderBy(f => (int)f["releaseType"]! == 1 ? 0 : 1).Select(f => FromCurse(f, h.Project)).FirstOrDefault() ?? throw new IOException(Ü("Dieses Modpack hat noch keine Datei."));
        foreach (var rest in Directory.Exists(data) ? Directory.GetFiles(data, "paket-*.tmp") : []) File.Delete(rest); // von einem Abbruch mittendrin
        var temp = Path.Combine(data, "paket-" + Guid.NewGuid().ToString("N") + ".tmp");
        try
        {
            await DownloadBig(Adresse(datei), temp, datei.Sha1, h.Title, log);
            var (p, hinweis) = await InstallFile(temp, h.Title, versionen, ramGb, log);
            if (h.Icon != null && Uri.TryCreate(h.Icon, UriKind.Absolute, out var u) && u.Scheme == "https" && (u.Host == "cdn.modrinth.com" || u.Host.EndsWith(".forgecdn.net")))
                try { File.WriteAllBytes(Path.Combine(InstanceDir(p.Id), EigenesBild), await Http.GetByteArrayAsync(u)); Save(p = p with { Bild = EigenesBild }); } catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException) { } // dann eben mit Block
            return (p, hinweis);
        }
        finally { File.Delete(temp); }
    }

    /// <summary>Modpacks können Hunderte Megabyte haben, deshalb direkt auf die Platte und mit Fortschritt.</summary>
    async Task DownloadBig(string url, string file, string hash, string name, IProgress<string> log)
    {
        using var a = await Hole(url, HttpCompletionOption.ResponseHeadersRead);
        Directory.CreateDirectory(Path.GetDirectoryName(file)!);
        using (var von = await a.Content.ReadAsStreamAsync()) using (var nach = File.Create(file))
        {
            var b = new byte[1 << 17]; long da = 0, gemeldet = 0;
            for (int n; (n = await von.ReadAsync(b, Ab)) > 0;) { await nach.WriteAsync(b.AsMemory(0, n)); da += n; if (da - gemeldet > 2_000_000) { gemeldet = da; log.Report(Üf($"Lade {name}: {da >> 20}") + (a.Content.Headers.ContentLength is { } ganz ? Üf($" von {ganz >> 20} MB") : " MB")); } }
        }
        if (!await Stimmt(file, hash)) throw new InvalidDataException(Ü("Der Download ist beschädigt angekommen, bitte versuche es noch einmal."));
    }

    /// <summary>GitHub nennt SHA-256, alle anderen SHA-1.</summary>
    static async Task<bool> Stimmt(string file, string hash)
    {
        if (!File.Exists(file)) return false;
        using var s = File.OpenRead(file);
        return Convert.ToHexString(hash.Length == 64 ? await System.Security.Cryptography.SHA256.HashDataAsync(s) : await System.Security.Cryptography.SHA1.HashDataAsync(s)).ToLowerInvariant() == hash;
    }

    /// <summary>Eine Datei, die ein Paket mitbringt oder nachlädt. Mod ist gesetzt, wenn Flint sie später aktualisieren kann.</summary>
    sealed record Teil(string Pfad, string Url, string Sha1, Mod? Mod);

    /// <summary>Macht aus einem .mrpack, einem .noriskpack, einem CurseForge-Modpack oder einem Export von Prism und MultiMC ein neues Profil.</summary>
    public async Task<(Profil, string)> InstallFile(string datei, string? name, List<McVersion> versionen, int ramGb, IProgress<string> log)
    {
        ZipArchive zip;
        try { zip = ZipFile.OpenRead(datei); } catch (InvalidDataException) { throw new IOException(Ü("Diese Datei ist kein Modpack.")); }
        using var _ = zip;
        var teile = new List<Teil>(); var fehlt = new List<string>(); string[] eigenes; string version, titel, lv, nachricht = "", warum = Ü("Die Autoren erlauben das nur über die CurseForge-Seite."); Loader loader; Func<string, string?> ort = pfad => pfad;
        if (zip.GetEntry("modrinth.index.json") != null)
        {
            var i = Read(zip, "modrinth.index.json"); var braucht = i["dependencies"]!.AsObject();
            if (braucht.ContainsKey("quilt-loader")) throw new IOException(Ü("Dieses Modpack braucht Quilt, das unterstützt Flint nicht."));
            version = (string)braucht["minecraft"]!; titel = (string?)i["name"] ?? "Modpack"; eigenes = ["overrides/", "client-overrides/"];
            (loader, lv) = braucht.Select(b => (b.Key switch { "fabric-loader" => Loader.Fabric, "forge" => Loader.Forge, "neoforge" => Loader.NeoForge, _ => Loader.Vanilla }, (string)b.Value!)).FirstOrDefault(b => b.Item1 != Loader.Vanilla, (Loader.Vanilla, ""));
            foreach (var f in i["files"]!.AsArray().Where(f => (string?)f!["env"]?["client"] != "unsupported"))
            {
                string pfad = (string)f!["path"]!, url = (string)f["downloads"]![0]!, sha1 = (string)f["hashes"]!["sha1"]!;
                if (new Uri(url) is not { Scheme: "https", Host: "cdn.modrinth.com" or "github.com" or "raw.githubusercontent.com" or "gitlab.com" }) throw new InvalidDataException(Ü("Unerwartete Download-Adresse: ") + url); // mehr erlaubt das Format nicht
                teile.Add(new(pfad, url, sha1, Regex.Match(url, @"^https://cdn\.modrinth\.com/data/([^/]+)/versions/([^/]+)/") is { Success: true } m && Regex.IsMatch(pfad, @"^mods/[^/]+\.jar$") ? new Mod(Source.Modrinth, m.Groups[1].Value, m.Groups[2].Value, Path.GetFileName(pfad), url, sha1, false) : null));
            }
        }
        else if (zip.GetEntry("manifest.json") != null && Read(zip, "manifest.json") is var i && i["minecraft"] is { } mcTeil)
        {
            version = (string)mcTeil["version"]!; titel = (string?)i["name"] ?? "Modpack"; eigenes = [((string?)i["overrides"] ?? "overrides") + "/"];
            (loader, lv) = Lader((string?)mcTeil["modLoaders"]!.AsArray().FirstOrDefault()?["id"]);
            var ids = i["files"]!.AsArray().Select(f => (long)f!["fileID"]!).ToArray(); var projekte = i["files"]!.AsArray().Select(f => (long)f!["projectID"]!).Distinct().ToArray();
            if (ids.Length > 0)
            {
                var dateien = Curse("/v1/mods/files", new JsonObject { ["fileIds"] = new JsonArray([.. ids.Select(x => (JsonNode)x)]) }); var infos = Curse("/v1/mods", new JsonObject { ["modIds"] = new JsonArray([.. projekte.Select(x => (JsonNode)x)]) });
                var art = (await infos)["data"]!.AsArray().ToDictionary(p => "" + p!["id"], p => (Klasse: (int?)p!["classId"], Name: (string?)p["name"] ?? ""));
                foreach (var f in (await dateien)["data"]!.AsArray())
                {
                    var m = FromCurse(f!, "" + f!["modId"]); var was = art.GetValueOrDefault(m.Project); var ordner = was.Klasse switch { 12 => "resourcepacks", 6552 => "shaderpacks", _ => "mods" };
                    if (m.Url == null) fehlt.Add(was.Name ?? m.File); else teile.Add(new($"{ordner}/{SafeName(m.File, "")}", Adresse(m), m.Sha1, ordner == "mods" && m.File.EndsWith(".jar") ? m : null));
                }
            }
        }
        else if (zip.Entries.FirstOrDefault(e => e.Name == "mmc-pack.json") is { } mmc)
        {
            var wurzel = mmc.FullName[..^mmc.Name.Length];
            (version, loader, lv) = Komponenten(Read(zip, mmc.FullName));
            titel = zip.GetEntry(wurzel + "instance.cfg") is { } cfg ? InstanzName(new StreamReader(cfg.Open()).ReadToEnd()) ?? "Import" : "Import"; eigenes = [wurzel + ".minecraft/", wurzel + "minecraft/"];
        }
        else if (zip.GetEntry("profile.json") != null && Read(zip, "profile.json") is var n && n["game_version"] != null)
        {
            version = (string)n["game_version"]!; titel = (string?)n["name"] ?? "NoRisk-Pack"; eigenes = ["overrides/"]; warum = Ü("Flint kann sie nicht selbst holen.");
            var s = n["settings"]; var lader = (string?)n["loader"] ?? "vanilla"; var fest = (bool?)s?["use_overwrite_loader_version"] == true ? (string?)s["overwrite_loader_version"] : null;
            loader = lader == "vanilla" ? Loader.Vanilla : Lader(lader).Item1; lv = (fest ?? (string?)n["loader_version"] ?? "").Replace("(stable)", "").Trim();
            var dabei = zip.Entries.Select(e => NoRiskOrt(e.FullName.StartsWith("overrides/") ? e.FullName["overrides/".Length..] : "", version)).OfType<string>().ToHashSet(StringComparer.OrdinalIgnoreCase); var aus = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            foreach (var m in n["mods"]?.AsArray() ?? [])
            {
                var q = m!["source"]!; var art = (string)q["type"]!; if (art == "embedded") continue;
                string[] Liste(string feld) => [.. (m[feld]?.AsArray() ?? []).Select(x => (string)x!)];
                // für eine andere Version oder einen anderen Loader: das lädt auch der NoRisk Launcher nicht
                var passt = (Liste("game_versions") is not { Length: > 0 } geht || geht.Concat(Liste("force_include_versions")).Contains(version)) && (Liste("mod_loaders") is { Length: > 0 } alle ? alle : [(string?)m["associated_loader"] ?? lader]).Contains(lader);
                var an = (bool?)m["enabled"] != false && passt; var jar = (string?)m["file_name_override"] ?? (string?)q["file_name"]; var url = (string?)q["download_url"]; var sha1 = (string?)q["file_hash_sha1"] ?? "";
                if (jar != null && (dabei.Contains("mods/" + jar) || dabei.Contains("mods/" + jar + Aus))) { if (!an) aus.Add("mods/" + jar); continue; } // liegt im Pack selbst
                var da = art switch { "modrinth" => new Mod(Source.Modrinth, (string)q["project_id"]!, (string)q["version_id"]!, SafeName(jar!), url, sha1, false, !an), "curseforge" when HasCurseKey && url != null => new Mod(Source.CurseForge, (string)q["project_id"]!, (string)q["file_id"]!, SafeName(jar!), url, sha1, false, !an), _ => null };
                if (da != null) teile.Add(new("mods/" + da.Datei, Adresse(da), sha1, da)); else if (an) fehlt.Add((string?)m["display_name"] ?? jar ?? art);
            }
            teile = [.. teile.DistinctBy(t => t.Pfad.ToLowerInvariant())];
            ort = pfad => NoRiskOrt(pfad, version) is { } z ? aus.Contains(z) ? z + Aus : z : null;
            if (n["selected_norisk_pack_id"] != null) nachricht = Ü("Deine Mods sind da. Der NoRisk Client selbst steckt nicht in der Datei.");
        }
        else throw new IOException(Ü("Diese Datei ist kein Modpack. Flint kennt .mrpack von Modrinth, .noriskpack von NoRisk, .zip von CurseForge und Exporte von Prism und MultiMC."));

        var p = await Aufnehmen(name ?? titel, version, loader, lv, "Modpacks", versionen, ramGb, log, async dir =>
        {
            var n = 0;
            string Ziel(string pfad)
            {
                var z = Path.GetFullPath(Path.Combine(dir, pfad));
                if (!z.StartsWith(Path.GetFullPath(dir) + Path.DirectorySeparatorChar)) throw new InvalidDataException(Ü("Unerlaubter Pfad im Modpack: ") + pfad);
                Directory.CreateDirectory(Path.GetDirectoryName(z)!);
                return z;
            }
            await Parallel.ForEachAsync(teile, new ParallelOptions { MaxDegreeOfParallelism = 8 }, async (t, _) => { await Download(t.Url, Ziel(t.Pfad), t.Sha1); log.Report(Üf($"Lade Datei {Interlocked.Increment(ref n)} von {teile.Count} …")); });
            log.Report(Ü("Packe das Modpack aus …"));
            await Task.Run(() => { foreach (var vor in eigenes) foreach (var e in zip.Entries.Where(e => e.FullName.StartsWith(vor) && e.Name != "" && !e.Name.StartsWith("flint-"))) { Ab.ThrowIfCancellationRequested(); if (ort(e.FullName[vor.Length..]) is { } wohin) e.ExtractToFile(Ziel(wohin), true); } });
            return [.. teile.Select(t => t.Mod).OfType<Mod>()];
        });
        return (p, fehlt.Count == 0 ? nachricht : Üf($"Von Hand laden musst du noch: {string.Join(", ", fehlt)}. {warum} Lege die Dateien über „Ordner“ zu den Mods."));
    }

    /// <summary>Wohin eine Datei aus einem .noriskpack gehört, null = weglassen. Der NoRisk Launcher sammelt unter „mods“ je Version einen Ordner mit geladenen Dateien, oft Hunderte Megabyte und von anderen Versionen. Was davon zum Profil gehört, steht in profile.json.</summary>
    internal static string? NoRiskOrt(string pfad, string version)
    {
        if (pfad.StartsWith("custom_mods/")) return "mods/" + pfad["custom_mods/".Length..]; // so hieß der Ordner für eigene Mods früher
        var t = pfad.Split('/');
        return pfad == "" || t.Length > 2 && t[0] == "mods" && t[1] != version && (t[1] == "mcef-libraries" || Regex.IsMatch(t[1], @"^(nrc-)?\d[\w.-]*-(fabric|forge|neoforge|quilt|vanilla)(-[0-9a-f]+)?$")) ? null : pfad;
    }

    /// <summary>Gemeinsamer Rahmen für alles, was von außen kommt. Klappt etwas nicht, bleibt nichts Halbes liegen.</summary>
    async Task<Profil> Aufnehmen(string name, string version, Loader loader, string lv, string gruppe, List<McVersion> versionen, int ramGb, IProgress<string> log, Func<string, Task<List<Mod>>> fülle, bool flint = true)
    {
        var v = versionen.Find(x => x.Id == version) ?? throw new IOException(Üf($"Minecraft {version} gibt es bei Mojang nicht."));
        if (loader == Loader.Fabric && !v.Loaders.Contains(Loader.Fabric) && v.Loaders.Contains(Loader.LegacyFabric)) loader = Loader.LegacyFabric;
        name = name.Trim() is { Length: > 40 } lang ? lang[..40].Trim() : name.Trim();
        var p = new Profil(NeueId(name), name, v, loader, gruppe, Blöcke[Random.Shared.Next(Blöcke.Length)], loader == Loader.Vanilla ? "" : lv, Paket: true, Flint: flint); var dir = InstanceDir(p.Id);
        try
        {
            Directory.CreateDirectory(Path.Combine(dir, "mods"));
            log.Report(Üf($"Hole {(loader == Loader.Vanilla ? "Minecraft" : loader)} für {v.Id} …"));
            var start = await InstallLoader(p, log);
            var mods = await fülle(dir);
            WriteAtomic(ModList(p.Id), JsonSerializer.Serialize(mods.DistinctBy(m => m.Key), Pretty));
            if (Directory.GetFiles(Path.Combine(dir, "mods"), "*.jar").Length > 60) p = p with { Ram = Empfohlen(v, Loader.Fabric) }; // große Modpacks laufen sonst voll, deshalb so viel wie mit Fabric
            log.Report(Ü("Suche passende Mods …"));
            if (flint) try { await InstallMods(p, log, false); } catch (Exception e) when (!Ab.IsCancellationRequested && e is HttpRequestException or TaskCanceledException or IOException or InvalidDataException or JsonException or InvalidOperationException) { } // das Modpack läuft auch ohne die Mods von Flint, „Neu einrichten“ holt sie später
            await Abschluss(p, start, ramGb);
            return p;
        }
        catch { if (Directory.Exists(dir)) Directory.Delete(dir, true); throw; }
    }

    // ---- Andere Launcher ----

    /// <summary>Wo Prism und die CurseForge-App ihre Instanzen von Haus aus ablegen</summary>
    public static readonly string[] Launcherordner = [Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "PrismLauncher", "instances"), Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "curseforge", "minecraft", "Instances")];

    /// <summary>Sucht Instanzen in diesem Ordner, eine Ebene tiefer und unter „instances“.</summary>
    public static List<Fremd> Instanzen(IEnumerable<string> ordner)
    {
        static IEnumerable<string> Unter(string d) => Directory.Exists(d) ? Directory.GetDirectories(d) : [];
        var liste = new List<Fremd>();
        foreach (var d in ordner.Where(Directory.Exists).SelectMany(o => new[] { o }.Concat(Unter(o)).Concat(Unter(Path.Combine(o, "instances")))).Distinct(StringComparer.OrdinalIgnoreCase))
            try
            {
                string mmc = Path.Combine(d, "mmc-pack.json"), curse = Path.Combine(d, "minecraftinstance.json"), cfg = Path.Combine(d, "instance.cfg");
                if (File.Exists(mmc))
                {
                    var (version, loader, lv) = Komponenten(JsonNode.Parse(File.ReadAllText(mmc))!); var spiel = new[] { ".minecraft", "minecraft" }.Select(n => Path.Combine(d, n)).FirstOrDefault(Directory.Exists);
                    if (spiel != null) liste.Add(new((File.Exists(cfg) ? InstanzName(File.ReadAllText(cfg)) : null) ?? Path.GetFileName(d), version, loader, lv, spiel, Ü("Prism oder MultiMC")));
                }
                else if (File.Exists(curse))
                {
                    var j = JsonNode.Parse(File.ReadAllText(curse))!; var (loader, lv) = Lader((string?)j["baseModLoader"]?["name"]);
                    liste.Add(new((string?)j["name"] ?? Path.GetFileName(d), (string)j["gameVersion"]!, loader, lv, d, "CurseForge"));
                }
            }
            catch (Exception e) when (e is IOException or JsonException or InvalidOperationException or ArgumentException) { } // beschädigt oder mit einem Loader, den Flint nicht kennt: nicht anbieten
        return liste;
    }

    public Task<Profil> Übernimm(Fremd f, List<McVersion> versionen, int ramGb, IProgress<string> log) => Aufnehmen(f.Name, f.Version, f.Loader, f.LoaderVersion, "", versionen, ramGb, log, async dir => { await Kopiere(f.Ordner, dir, log); return []; });

    /// <summary>„forge-47.2.0“ wird zu Forge und 47.2.0.</summary>
    static (Loader, string) Lader(string? id)
    {
        if (string.IsNullOrEmpty(id)) return (Loader.Vanilla, "");
        var t = id.Split('-');
        return (t[0].ToLowerInvariant() switch { "forge" => Loader.Forge, "neoforge" => Loader.NeoForge, "fabric" => Loader.Fabric, _ => throw new IOException(Üf($"Den Mod-Loader „{t[0]}“ unterstützt Flint nicht.")) }, t.Length > 1 ? t[1] : "");
    }

    static (string Version, Loader, string) Komponenten(JsonNode j)
    {
        var teile = j["components"]!.AsArray().ToDictionary(c => (string)c!["uid"]!, c => (string?)c!["version"] ?? "");
        if (teile.ContainsKey("org.quiltmc.quilt-loader")) throw new IOException(Ü("Quilt unterstützt Flint nicht."));
        var (loader, lv) = teile.TryGetValue("net.fabricmc.fabric-loader", out var f) ? (Loader.Fabric, f) : teile.TryGetValue("net.neoforged", out var n) ? (Loader.NeoForge, n) : teile.TryGetValue("net.minecraftforge", out var m) ? (Loader.Forge, m) : (Loader.Vanilla, "");
        return (teile["net.minecraft"], loader, lv);
    }

    static string? InstanzName(string cfg) => Regex.Match(cfg, @"^name=(.+?)\r?$", RegexOptions.Multiline) is { Success: true } m ? m.Groups[1].Value.Trim('"') : null;
}
