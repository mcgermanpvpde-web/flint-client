using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace FlintClient;

public enum Loader { Fabric, NeoForge, Forge, LegacyFabric, Vanilla }

/// <summary>Loaders: was es für die Version gibt, der empfohlene zuerst.</summary>
public sealed record McVersion(string Id, string Type, string Url, DateTime Date, Loader[] Loaders)
{
    /// <summary>Name für diese Version mit diesem Loader im Minecraft Launcher, alle Profile teilen ihn sich. Der empfohlene Loader steht nicht im Namen.</summary>
    public string Key(Loader l) => l == Loaders[0] ? Id : $"{Id}-{l.ToString().ToLowerInvariant()}";
}

/// <summary>Legt Instanzen an: Mod-Loader, Mods, Einstellungen und ein Profil im offiziellen Minecraft Launcher. Mods.cs enthält alles zu Mods.</summary>
public sealed partial class Core(string mc, string data)
{
    const string Manifest = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json", FabricMeta = "https://meta.fabricmc.net/v2/versions", LegacyMeta = "https://meta.legacyfabric.net/v2/versions",
        ForgeMaven = "https://maven.minecraftforge.net/net/minecraftforge/forge", ForgeFiles = "https://files.minecraftforge.net/net/minecraftforge/forge", NeoMaven = "https://maven.neoforged.net", Runtimes = "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json";

    static readonly HttpClient Http = new(new SocketsHttpHandler { AutomaticDecompression = System.Net.DecompressionMethods.All, MaxConnectionsPerServer = 16 }) { Timeout = TimeSpan.FromMinutes(3), DefaultRequestHeaders = { { "User-Agent", "FlintClient/1.0" } } };

    public string InstanceDir(string key) => Path.Combine(data, "instances", key);

    // ---- Versionen ----

    public async Task<List<McVersion>> Versions()
    {
        var cache = Path.Combine(data, "versions.json");
        try
        {
            var mojang = Json(Manifest); var fabric = Json(FabricMeta + "/game"); var legacy = Json(LegacyMeta + "/game"); var forge = Json(ForgeFiles + "/promotions_slim.json"); var neo = NeoVersions();
            var fab = (await fabric).AsArray().Select(v => (string)v!["version"]!).ToHashSet();
            var leg = (await legacy).AsArray().Select(v => (string)v!["version"]!).ToHashSet();
            var fml = (await forge)["promos"]!.AsObject().Select(p => p.Key[..p.Key.LastIndexOf('-')]).Where(v => InRange(v, "1.6.4", "")).ToHashSet(); // davor hatte Forge keinen Installer mit Profil
            var nf = await neo;
            Loader[] For(string id)
            {
                var l = new List<Loader>();
                if (fab.Contains(id)) l.Add(Loader.Fabric);
                if (nf.Any(n => n.StartsWith(NeoPrefix(id)))) l.Add(Loader.NeoForge);
                if (fml.Contains(id)) l.Add(Loader.Forge);
                if (leg.Contains(id)) l.Insert(ForgeMods.ContainsKey(id) ? l.Count : 0, Loader.LegacyFabric); // 1.7.10, 1.8.9, 1.12.2: Forge hat dort die besseren Mods
                return [.. l, Loader.Vanilla];
            }
            var list = (await mojang)["versions"]!.AsArray().Select(v => new McVersion((string)v!["id"]!, (string)v["type"]!, (string)v["url"]!, (DateTime)v["releaseTime"]!, For((string)v["id"]!))).ToList();
            Directory.CreateDirectory(data);
            WriteAtomic(cache, JsonSerializer.Serialize(list));
            return list;
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException && File.Exists(cache)) { return JsonSerializer.Deserialize<List<McVersion>>(File.ReadAllText(cache))!; } // offline
    }

    static async Task<string[]> NeoVersions() => [.. (await Json(NeoMaven + "/api/maven/versions/releases/net/neoforged/neoforge"))["versions"]!.AsArray().Select(v => (string)v!)];

    /// <summary>1.21.1 -> "21.1.", 1.21 -> "21.0.", 26.4.1 -> "26.4.1.", 26.4 -> "26.4.0."</summary>
    static string NeoPrefix(string id)
    {
        if (!Version.TryParse(id, out var v)) return "-";
        return v.Major == 1 ? $"{v.Minor}.{Math.Max(0, v.Build)}." : $"{v.Major}.{v.Minor}.{Math.Max(0, v.Build)}.";
    }

    // ---- Instanz ----

    /// <summary>wechsel: Das Profil hatte vorher eine andere Version oder einen anderen Loader. Liefert einen Hinweis, falls ein selbst ausgesuchter Mod Ärger macht.</summary>
    public async Task<string> Install(Profil p, int ramGb, IProgress<string> log, bool wechsel = false)
    {
        var (v, loader) = (p.V, p.Loader); var dir = InstanceDir(p.Id);
        Directory.CreateDirectory(Path.Combine(dir, "mods"));
        log.Report($"Hole {(loader == Loader.Vanilla ? "Einstellungen" : loader)} für {v.Id} …");
        var profile = await InstallLoader(p, log);
        log.Report("Suche passende Mods …");
        var hint = await InstallMods(p, log, wechsel);
        await Abschluss(p, profile, ramGb);
        return hint;
    }

    /// <summary>Schreibt Startwerte, das Profil und seinen Eintrag im Minecraft Launcher. Erst danach gilt es als installiert.</summary>
    async Task Abschluss(Profil p, string start, int ramGb)
    {
        var dir = InstanceDir(p.Id);
        var options = Path.Combine(dir, "options.txt");
        if (!File.Exists(options)) File.WriteAllText(options, Options);
        var modernfix = Path.Combine(dir, "config", "modernfix-mixins.properties"); // sonst hält es unter Forge bei jedem Start mit einem Hinweis auf LazyDFU an
        if (!File.Exists(modernfix)) WriteAtomic(modernfix, "mixin.feature.warn_missing_perf_mods=false\n");
        if (Mods(p.Id).Any(m => m.Source == Source.NoRisk))
        {
            var update = Path.Combine(dir, "NoRiskClient", "standalone-update.properties"); // sonst tauscht der Mod seine Datei selbst aus, und Flint kennt sie nicht mehr
            if (!File.Exists(update)) WriteAtomic(update, "autoUpdate=false\n");
            foreach (var o in new[] { "resourcepacks", "screenshots", "shaderpacks" }) // leere Ordner ersetzt er durch Verknüpfungen, falls jemand die Java-Argumente ändert
                if (Directory.CreateDirectory(Path.Combine(dir, o)) is { LinkTarget: null } d && !d.EnumerateFileSystemInfos().Any()) File.WriteAllText(Path.Combine(d.FullName, ".flint"), "");
            const string taste = "key_norisk.ui.modules:"; // liegt sonst wie Flints Menü auf Rechts-Shift und wäre nicht zu öffnen
            var alt = File.ReadAllText(options); // ohne version-Zeile hält Minecraft die Datei für uralt und versteht nur die Zahl, beim Namen verwirft es alle Einstellungen
            if (!alt.Contains(taste)) File.AppendAllText(options, (alt.EndsWith('\n') ? "" : "\n") + taste + (InRange(p.V.Id, "1.13", "") && ("\n" + alt).Contains("\nversion:") ? "key.keyboard.right.control" : "157") + "\n");
        }
        Save(p);
        WriteAtomic(Path.Combine(dir, "flint-version.txt"), start);
        await WriteProfile(p, ramGb);
    }

    static string SafeName(string n, string endung = ".jar") => Path.GetFileName(n) is { Length: > 0 } s && s == n && s.EndsWith(endung, StringComparison.OrdinalIgnoreCase) ? s : throw new InvalidDataException("Ungültiger Dateiname: " + n);

    // Schnelle Startwerte. Minecraft ignoriert Schlüssel, die eine Version nicht kennt. useVbo bringt 1.8.9 auf einer Intel-GPU von 26 auf 204 FPS.
    const string Options = "useVbo:true\nrenderDistance:10\nsimulationDistance:6\nmaxFps:260\nfpsLimit:0\nenableVsync:false\ngraphicsMode:0\nfancyGraphics:false\nrenderClouds:\"false\"\nparticles:1\nentityShadows:false\nbiomeBlendRadius:1\nentityDistanceScaling:0.75\n";

    /// <summary>Liefert den Versionsnamen, unter dem der Minecraft Launcher die Instanz startet.</summary>
    async Task<string> InstallLoader(Profil p, IProgress<string> log)
    {
        var (v, kind, fest) = (p.V, p.Loader, p.LoaderVersion);
        if (kind == Loader.Vanilla) return v.Id;
        JsonNode profile;
        if (kind is Loader.Forge or Loader.NeoForge)
        {
            var bytes = await Http.GetByteArrayAsync(kind == Loader.Forge ? await ForgeInstaller(v.Id, fest) : await NeoInstaller(v.Id, fest));
            using var zip = new ZipArchive(new MemoryStream(bytes));
            var install = Read(zip, "install_profile.json");
            if (install["processors"]?.AsArray().Count > 0) { await RunInstaller(bytes, log); return (string)install["version"]!; } // ab 1.13 baut der Installer das Spiel um
            if (install["versionInfo"] is { } info) // altes Installer-Format (1.7.10, 1.8.9)
            {
                profile = info.DeepClone();
                Extract(zip.GetEntry((string)install["install"]!["filePath"]!)!, Path.Combine(mc, "libraries", MavenPath((string)install["install"]!["path"]!)));
            }
            else
            {
                profile = Read(zip, "version.json");
                foreach (var e in zip.Entries.Where(e => e.FullName.StartsWith("maven/") && e.FullName.EndsWith(".jar"))) Extract(e, Path.GetFullPath(Path.Combine(mc, "libraries", e.FullName[6..])));
            }
        }
        else
        {
            var meta = kind == Loader.Fabric ? FabricMeta : LegacyMeta;
            var loader = fest != "" ? fest : (string)(await Json(meta + "/loader")).AsArray().First(l => (bool)l!["stable"]!)!["version"]!;
            profile = await Json($"{meta}/loader/{Uri.EscapeDataString(v.Id)}/{loader}/profile/json");
        }
        var id = "flint-" + v.Key(kind) + (fest != "" ? "-" + fest : "");
        if (kind == Loader.LegacyFabric && await Json(v.Url) is var vanilla && vanilla["libraries"]!.AsArray() is var libs && libs.FirstOrDefault(OldAsm) is { } asm)
        {
            // 1.3 bis 1.5.2 bringen ein altes ASM mit, das Fabric ablehnt. Geerbte Bibliotheken lassen sich nicht entfernen, deshalb das ganze Profil ausschreiben.
            libs.Remove(asm);
            foreach (var l in profile["libraries"]!.AsArray()) libs.Add(l!.DeepClone());
            vanilla["mainClass"] = (string)profile["mainClass"]!;
            profile = vanilla;
        }
        else profile["inheritsFrom"] = v.Id;
        profile["id"] = id;
        WriteAtomic(Path.Combine(mc, "versions", id, id + ".json"), profile.ToJsonString(Pretty));
        return id;
    }

    /// <summary>Alle Fassungen eines Mod-Loaders für diese Minecraft-Version, die neueste zuerst</summary>
    public static async Task<List<string>> LoaderVersions(McVersion v, Loader l) => l switch
    {
        Loader.Fabric or Loader.LegacyFabric => [.. (await Json($"{(l == Loader.Fabric ? FabricMeta : LegacyMeta)}/loader/{Uri.EscapeDataString(v.Id)}")).AsArray().Select(x => (string)x!["loader"]!["version"]!)],
        Loader.Forge => [.. (await Json(ForgeFiles + "/maven-metadata.json"))[v.Id]!.AsArray().Select(x => ((string)x!).Split('-')[1]).Reverse()],
        Loader.NeoForge => [.. (await NeoVersions()).Where(n => n.StartsWith(NeoPrefix(v.Id))).Reverse()],
        _ => [],
    };

    static async Task<string> ForgeInstaller(string id, string fest)
    {
        var all = Json(ForgeFiles + "/maven-metadata.json");
        var promos = (await Json(ForgeFiles + "/promotions_slim.json"))["promos"]!;
        var build = fest != "" ? fest : (string)(promos[id + "-recommended"] ?? promos[id + "-latest"])!;
        var full = (await all)[id]!.AsArray().Select(x => (string)x!).LastOrDefault(x => x == $"{id}-{build}" || x.StartsWith($"{id}-{build}-")) ?? throw new IOException($"Forge {build} für {id} gibt es nicht."); // manche tragen die Minecraft-Version noch einmal hinten
        return $"{ForgeMaven}/{full}/forge-{full}-installer.jar";
    }

    static async Task<string> NeoInstaller(string id, string fest)
    {
        var all = (await NeoVersions()).Where(n => n.StartsWith(NeoPrefix(id))).ToList();
        var n = fest != "" ? fest : all.LastOrDefault(x => !x.Contains('-')) ?? all.Last();
        return $"{NeoMaven}/releases/net/neoforged/neoforge/{n}/neoforge-{n}-installer.jar";
    }

    /// <summary>Lässt den offiziellen Installer ohne Fenster laufen. Sein eigenes Profil im Launcher wird wieder entfernt, wir legen ja unseres an.</summary>
    async Task RunInstaller(byte[] jar, IProgress<string> log)
    {
        var java = await Java(Installer, log);
        log.Report("Der Installer richtet den Mod-Loader ein, das dauert etwa eine Minute …");
        var temp = Directory.CreateTempSubdirectory("flint").FullName;
        var profiles = Path.Combine(mc, "launcher_profiles.json");
        var before = File.Exists(profiles) ? await File.ReadAllTextAsync(profiles) : "{\"profiles\":{},\"settings\":{},\"version\":3}";
        Directory.CreateDirectory(mc);
        if (!File.Exists(profiles)) await File.WriteAllTextAsync(profiles, before); // ohne diese Datei bricht der Installer ab
        try
        {
            await File.WriteAllBytesAsync(Path.Combine(temp, "installer.jar"), jar);
            var start = new ProcessStartInfo(java) { WorkingDirectory = temp, UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, RedirectStandardError = true };
            foreach (var a in new[] { "-Djava.awt.headless=true", "-jar", "installer.jar", "--installClient", mc }) start.ArgumentList.Add(a);
            using var p = Process.Start(start)!;
            var output = p.StandardOutput.ReadToEndAsync(); var error = p.StandardError.ReadToEndAsync();
            await p.WaitForExitAsync();
            if (p.ExitCode != 0) throw new IOException("Der Installer des Mod-Loaders ist gescheitert: " + string.Join(" ", ((await error) + (await output)).Split('\n', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries).TakeLast(3)));
        }
        finally { WriteAtomic(profiles, before); Directory.Delete(temp, true); }
    }

    const string Installer = "java-runtime-delta";

    /// <summary>Mojangs eigene Java-Laufzeit für die Installer und fürs Spiel</summary>
    async Task<string> Java(string art, IProgress<string> log)
    {
        var dir = Path.Combine(data, art == Installer ? "java" : art); var exe = Path.Combine(dir, "bin", "java.exe"); var ok = Path.Combine(dir, "ok");
        if (File.Exists(ok)) return exe;
        var files = (await Json((string)(await Json(Runtimes))["windows-x64"]![art]![0]!["manifest"]!["url"]!))["files"]!.AsObject().Where(f => (string)f.Value!["type"]! == "file").ToList();
        await LadeAlle(files.Select(f => (f.Key, Raw: f.Value!["downloads"]!["raw"]!)).Select(f => new Datei((string)f.Raw["url"]!, Unter(dir, f.Key), (string)f.Raw["sha1"]!, (long)f.Raw["size"]!)), log, "Java");
        File.WriteAllText(ok, "");
        return exe;
    }

    static bool OldAsm(JsonNode? lib) => ((string)lib!["name"]!).StartsWith("org.ow2.asm:asm-all:");

    void Extract(ZipArchiveEntry e, string file)
    {
        file = Unter(Path.Combine(mc, "libraries"), file);
        Directory.CreateDirectory(Path.GetDirectoryName(file)!);
        e.ExtractToFile(file, true);
    }

    static JsonNode Read(ZipArchive zip, string name) { using var s = zip.GetEntry(name)!.Open(); return JsonNode.Parse(s)!; }

    static string MavenPath(string name) { var p = name.Split(':'); return Path.Combine(p[0].Replace('.', '/'), p[1], p[2], $"{string.Join('-', p[1..])}.jar"); }

    static bool InRange(string id, string from, string to)
    {
        if (from == "" && to == "") return true;
        if (!Version.TryParse(id, out var v)) return false; // Snapshots: nur Mods ohne Einschränkung
        return (from == "" || v >= Version.Parse(from)) && (to == "" || v <= Version.Parse(to));
    }

    // ---- Profil im offiziellen Launcher ----

    public static string ProfileName(Profil p) => "Flint: " + p.Name;

    IEnumerable<string> LauncherFiles() => new[] { "launcher_profiles.json", "launcher_profiles_microsoft_store.json" }.Select(n => Path.Combine(mc, n));

    /// <summary>Legt Flints Teil fürs Spiel bereit und liefert die Java-Argumente.</summary>
    string Argumente(Profil p, int ramGb, int java)
    {
        foreach (var n in new[] { "flint-core.jar", "flint.jar" })
        {
            var bytes = Resource(n); var file = Path.Combine(data, n);
            if (!File.Exists(file) || !File.ReadAllBytes(file).AsSpan().SequenceEqual(bytes)) File.WriteAllBytes(file, bytes);
        }
        if (Mods(p.Id).Any(m => m.Source == Source.NoRisk)) Directory.CreateDirectory(Path.Combine(InstanceDir(p.Id), "mods", ".index")); // daran erkennt NRC Mini, dass ein Launcher seine Datei verwaltet, und meldet keine Updates mehr
        return JavaArgs(java, p.Ram != 0 ? p.Ram : ramGb != 0 ? ramGb : Empfohlen(p.V, p.Loader), (p.Flint ? $"-javaagent:{Plain(Path.Combine(data, "flint.jar"))}={Plain(data)} -Dflint.profil={p.Id} " : "") + "-Dnorisk.link.resourcepacks=false -Dnorisk.link.screenshots=false -Dnorisk.link.shaderpacks=false "); // sonst verknüpft NRC Mini diese Ordner mit dem echten .minecraft
    }

    /// <summary>Trägt das Profil ein und macht es zum zuletzt benutzten, damit der Launcher es vorauswählt.</summary>
    public async Task WriteProfile(Profil p, int ramGb)
    {
        var java = (int?)(await Json(p.V.Url))["javaVersion"]?["majorVersion"] ?? 8;
        var entry = new JsonObject
        {
            ["created"] = DateTime.UtcNow.ToString("yyyy-MM-ddTHH:mm:ss.fffZ"), ["lastUsed"] = DateTime.UtcNow.ToString("yyyy-MM-ddTHH:mm:ss.fffZ"), ["type"] = "custom", ["name"] = ProfileName(p),
            ["lastVersionId"] = File.ReadAllText(Path.Combine(InstanceDir(p.Id), "flint-version.txt")), ["gameDir"] = InstanceDir(p.Id), ["javaArgs"] = Argumente(p, ramGb, java), ["icon"] = "data:image/png;base64," + Convert.ToBase64String(Resource("icon.png")),
        };
        foreach (var f in LauncherFiles().Where(File.Exists).DefaultIfEmpty(LauncherFiles().First()))
        {
            var root = File.Exists(f) ? JsonNode.Parse(File.ReadAllText(f))!.AsObject() : new JsonObject { ["profiles"] = new JsonObject(), ["settings"] = new JsonObject(), ["version"] = 3 };
            if (root["profiles"] is not JsonObject profiles) root["profiles"] = profiles = [];
            if (File.Exists(f) && !File.Exists(f + ".vor-flint")) File.Copy(f, f + ".vor-flint"); // Original einmalig sichern
            profiles["flint-" + p.Id] = entry.DeepClone();
            WriteAtomic(f, root.ToJsonString(Pretty));
        }
    }

    /// <summary>So viel Arbeitsspeicher hat der PC, in Byte</summary>
    public static long PcRam => GC.GetGCMemoryInfo().TotalAvailableMemoryBytes;

    /// <summary>Empfohlener Arbeitsspeicher in GB: höchstens die Hälfte des PCs. Mit Fabric sonst immer 6, ohne Fabric 2 und ab 1.18 4, weil Minecraft dort mehr braucht.</summary>
    public static int Empfohlen(McVersion v, Loader l, long pc = 0) => (int)Math.Clamp((pc != 0 ? pc : PcRam) >> 31, 1, l is Loader.Fabric or Loader.LegacyFabric ? 6 : v.Date >= new DateTime(2021, 11, 1) ? 4 : 2);

    static string JavaArgs(int java, int ramGb, string flint)
    {
        const string g1 = "-XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M";
        // Ab Java 25 dieselben Schalter, die Mojang für 26.x vorgibt; ZGC braucht Windows 10 1803.
        var gc = java < 25 ? g1 : "-XX:+UseCompactObjectHeaders -XX:+AlwaysPreTouch -XX:+UseStringDeduplication " + (Environment.OSVersion.Version.Build >= 17134 ? "-XX:+UseZGC" : g1);
        return $"{flint}-Xmx{ramGb}G {gc}";
    }

    /// <summary>Der Launcher trennt Java-Argumente an Leerzeichen, deshalb notfalls der kurze 8.3-Pfad.</summary>
    static string Plain(string path)
    {
        if (path.All(c => c > ' ' && c < 127)) return path;
        var b = new StringBuilder(260);
        return GetShortPathName(path, b, b.Capacity) > 0 && !b.ToString().Contains(' ') ? b.ToString() : throw new IOException($"Der Ordner „{path}“ enthält Leerzeichen oder Umlaute, mit denen Java-Argumente nicht umgehen können.");
    }

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern uint GetShortPathName(string path, StringBuilder buffer, int size);

    static byte[] Resource(string name)
    {
        using var s = typeof(Core).Assembly.GetManifestResourceStream(name)!;
        var b = new byte[s.Length]; s.ReadExactly(b);
        return b;
    }

    // ---- Texturen und Skin ----

    static string[] TextureFiles => [.. Blöcke.Concat("loom_front anvil smithing_table_front snow dirt spruce_log spruce_log_top spruce_leaves nether_portal campfire_fire campfire_log campfire_log_lit lantern".Split(' ')).Select(n => $"textures/block/{n}.png"),
        "textures/entity/player/wide/steve.png", "textures/environment/celestial/moon/full_moon.png", "models/block/template_campfire.json", "models/block/template_lantern.json"];

    /// <summary>Ordner mit den Minecraft-Texturen für die Startseite und die Profilbilder. Sie kommen aus einer Minecraft-Datei auf diesem PC, gibt es keine passende, einmalig von Mojang. Flint selbst enthält keine.</summary>
    public async Task<string> Textures()
    {
        var dir = Path.Combine(data, "texturen");
        if (TextureFiles.All(f => File.Exists(Path.Combine(dir, Path.GetFileName(f))))) return dir;
        bool Unpack(string jar)
        {
            using var zip = ZipFile.OpenRead(jar);
            var found = TextureFiles.Select(f => zip.GetEntry("assets/minecraft/" + f)).ToList();
            if (found.Contains(null)) return false; // ältere Version, der Mond hatte früher eine andere Datei
            Directory.CreateDirectory(dir);
            foreach (var e in found) e!.ExtractToFile(Path.Combine(dir, e.Name), true);
            return true;
        }
        var versions = Path.Combine(mc, "versions");
        foreach (var jar in Directory.Exists(versions) ? Directory.GetFiles(versions, "*.jar", SearchOption.AllDirectories).OrderByDescending(File.GetLastWriteTimeUtc) : Enumerable.Empty<string>())
            try { if (Unpack(jar)) return dir; } catch (Exception e) when (e is IOException or InvalidDataException) { } // unvollständig oder gerade in Benutzung: nächste
        var list = await Json(Manifest);
        var client = (await Json((string)list["versions"]!.AsArray().First(v => (string)v!["id"]! == (string)list["latest"]!["release"]!)!["url"]!))["downloads"]!["client"]!;
        var temp = Path.Combine(data, "texturen.jar");
        Directory.CreateDirectory(data);
        await Download((string)client["url"]!, temp, (string)client["sha1"]!);
        try { return Unpack(temp) ? dir : throw new IOException("Die neueste Minecraft-Version hat ihre Texturen umbenannt."); } finally { File.Delete(temp); }
    }

    public (string Id, string Name)? Account() => AppId == "" ? LauncherKonto() : Angemeldet() is { } k ? (k.Id, k.Name) : null;

    /// <summary>Das Microsoft-Konto, das im Minecraft Launcher angemeldet ist. Gelesen werden nur Spielername und Spieler-ID, keine Anmeldedaten.</summary>
    public (string Id, string Name)? LauncherKonto()
    {
        foreach (var f in new[] { "launcher_accounts_microsoft_store.json", "launcher_accounts.json" }.Select(n => Path.Combine(mc, n)).Where(File.Exists).OrderByDescending(File.GetLastWriteTimeUtc))
            try
            {
                var root = JsonNode.Parse(File.ReadAllText(f))!;
                if (root["accounts"]?[(string?)root["activeAccountLocalId"] ?? ""]?["minecraftProfile"] is { } p && (string?)p["id"] is { Length: 32 } id && (string?)p["name"] is { Length: > 0 } name) return (id, name);
            }
            catch (Exception e) when (e is IOException or JsonException or InvalidOperationException) { } // der Launcher schreibt gerade oder das Format ist neu
        return null;
    }

    /// <summary>Spieler-ID zu einem Minecraft-Namen, für den Fall, dass noch kein Konto angemeldet ist</summary>
    public async Task<string> FindPlayer(string name)
    {
        if (!System.Text.RegularExpressions.Regex.IsMatch(name, "^[A-Za-z0-9_]{2,16}$")) throw new IOException("Ein Minecraft-Name hat 2 bis 16 Buchstaben, Ziffern oder Unterstriche.");
        try { return (string)(await Json("https://api.mojang.com/users/profiles/minecraft/" + name))["id"]!; }
        catch (HttpRequestException e) when (e.StatusCode == System.Net.HttpStatusCode.NotFound) { throw new IOException($"Den Namen „{name}“ kennt Mojang nicht."); }
    }

    /// <summary>Holt den Skin eines Spielers von Mojang nach skin.png. skin-schmal gibt es nur bei Skins mit schmalen Armen.</summary>
    public async Task LoadSkin(string id)
    {
        var props = (await Json("https://sessionserver.mojang.com/session/minecraft/profile/" + Uri.EscapeDataString(id)))["properties"]!.AsArray();
        var skin = JsonNode.Parse(Convert.FromBase64String((string)props.First(p => (string)p!["name"]! == "textures")!["value"]!))!["textures"]?["SKIN"];
        string png = Path.Combine(data, "skin.png"), slim = Path.Combine(data, "skin-schmal");
        if (skin == null) { File.Delete(png); File.Delete(slim); return; } // kein eigener Skin, dann zeigt auch Minecraft die Standardfigur
        var url = new UriBuilder((string)skin["url"]!) { Scheme = "https", Port = -1 }.Uri; // Mojang nennt die Adresse mit http
        if (url.Host != "textures.minecraft.net") throw new IOException("Unerwartete Skin-Adresse: " + url.Host);
        var bytes = await Http.GetByteArrayAsync(url);
        Directory.CreateDirectory(data);
        File.WriteAllBytes(png, bytes);
        if ((string?)skin["metadata"]?["model"] == "slim") File.WriteAllText(slim, ""); else File.Delete(slim);
    }

    // ---- Helfer ----

    static readonly JsonSerializerOptions Pretty = new() { WriteIndented = true };

    static async Task<JsonNode> Json(string url)
    {
        for (var i = 0; ; i++)
            try { return JsonNode.Parse(await Http.GetStringAsync(url))!; }
            catch (Exception e) when (i < 3 && e is HttpRequestException { StatusCode: null or >= System.Net.HttpStatusCode.InternalServerError or System.Net.HttpStatusCode.TooManyRequests } or TaskCanceledException) { await Task.Delay(e is HttpRequestException { StatusCode: System.Net.HttpStatusCode.TooManyRequests } ? 20_000 : 1000 << i); } // Modrinth erlaubt 300 Anfragen pro Minute
    }

    async Task Download(string url, string file, string sha1)
    {
        if (File.Exists(file) && Hash(File.ReadAllBytes(file)) == sha1) return;
        for (var i = 0; ; i++)
            try
            {
                using var a = await Hole(url); var b = await a.Content.ReadAsByteArrayAsync();
                if (sha1 != "" && Hash(b) != sha1) throw new InvalidDataException("Prüfsumme falsch: " + url);
                File.WriteAllBytes(file + ".tmp", b);
                File.Move(file + ".tmp", file, true);
                return;
            }
            catch (Exception e) when (i < 3 && (e is HttpRequestException or TaskCanceledException or InvalidDataException)) { await Task.Delay(1000 << i); }
    }

    static string Hash(byte[] b) => Convert.ToHexString(SHA1.HashData(b)).ToLowerInvariant();

    static void WriteAtomic(string file, string text)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(file)!);
        File.WriteAllText(file + ".tmp", text);
        File.Move(file + ".tmp", file, true);
    }
}
