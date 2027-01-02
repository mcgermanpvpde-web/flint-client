using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Text;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;

namespace FlintClient;

/// <summary>Startet Minecraft selbst. Die Spieldateien liegen dort, wo auch der offizielle Launcher sie ablegt, beide teilen sie sich.</summary>
public sealed partial class Core
{
    sealed record Datei(string Url, string Pfad, string Sha1, long? Größe);

    public async Task<Process> Starte(Profil p, int ramGb, Konto konto, IProgress<string> log, string? server = null)
    {
        string id = File.ReadAllText(Path.Combine(InstanceDir(p.Id), "flint-version.txt")), spiel = InstanceDir(p.Id), libs = Path.Combine(mc, "libraries"), natives = Path.Combine(data, "natives", id);
        string Version(string v, string endung) => Path.Combine(mc, "versions", v, v + endung);
        log.Report(Ü("Prüfe die Spieldateien …"));
        OhneDoppelte(p);

        // Die Versionsdatei des Mod-Loaders und dahinter die von Mojang, von der sie erbt
        await LadeAlle([new(p.V.Url, Version(p.V.Id, ".json"), new Uri(p.V.Url).Segments[^2].TrimEnd('/'), null)], log);
        List<JsonNode> kette = [JsonNode.Parse(File.ReadAllText(Version(id, ".json")))!];
        if (kette[0]["inheritsFrom"] != null) kette.Add(JsonNode.Parse(File.ReadAllText(Version(p.V.Id, ".json")))!);
        JsonNode? Erbe(string feld) => kette.Select(j => j[feld]).FirstOrDefault(x => x != null);

        // Bibliotheken
        var dateien = new List<Datei>(); var classpath = new List<string>(); var entpacken = new List<string>(); var da = new HashSet<string>();
        foreach (var version in kette)
        {
            var liste = version["libraries"]!.AsArray().Where(l => Gilt(l!["rules"]) && (bool?)l["clientreq"] != false).ToList();
            string Name(JsonNode? l) => string.Join(':', ((string)l!["name"]!).Split(':').Where((_, i) => i != 2)); // ohne Versionsnummer
            foreach (var l in liste.Where(l => !da.Contains(Name(l))))
            {
                void Nimm(JsonNode? d, string name, List<string> ziel)
                {
                    var pfad = Unter(libs, (string?)d?["path"] ?? MavenPath(name));
                    if (!ziel.Contains(pfad)) ziel.Add(pfad);
                    if ((string?)d?["url"] != "") dateien.Add(new((string?)d?["url"] ?? ((string?)l!["url"] ?? "https://libraries.minecraft.net/").Replace("http://", "https://") + MavenPath(name).Replace('\\', '/'), pfad, (string?)(d ?? l!)["sha1"] ?? "", (long?)(d ?? l!)["size"])); // ohne Adresse hat sie der Installer hingelegt
                }
                var (name, teile) = ((string)l!["name"]!, l["downloads"]); var nativ = ((string?)l["natives"]?["windows"])?.Replace("${arch}", "64");
                if (nativ != null && (teile == null || teile["classifiers"]?[nativ] != null)) Nimm(teile?["classifiers"]?[nativ], name + ":" + nativ, entpacken);
                if (teile == null ? nativ == null : teile["artifact"] != null) Nimm(teile?["artifact"], name, classpath);
            }
            da.UnionWith(liste.Select(Name));
        }

        // Das Spiel selbst, die Einstellung fürs Protokoll (schließt in alten Versionen die Log4j-Lücke) und die Assets
        var client = kette[^1]["downloads"]!["client"]!; var jar = Version(p.V.Id, ".jar");
        dateien.Add(new((string)client["url"]!, jar, (string)client["sha1"]!, (long)client["size"]!));
        var protokoll = kette.Select(j => j["logging"]?["client"]).FirstOrDefault(x => x != null); var protokollDatei = "";
        if (protokoll?["file"] is { } f) dateien.Add(new((string)f["url"]!, protokollDatei = Unter(Path.Combine(mc, "assets", "log_configs"), (string)f["id"]!), (string)f["sha1"]!, (long)f["size"]!));
        var index = Erbe("assetIndex")!; string assets = Path.Combine(mc, "assets"), indexDatei = Unter(Path.Combine(assets, "indexes"), (string)index["id"]! + ".json");
        dateien.Add(new((string)index["url"]!, indexDatei, (string)index["sha1"]!, (long)index["size"]!));
        await LadeAlle(dateien, log);
        var inhalt = JsonNode.Parse(File.ReadAllText(indexDatei))!; var objekte = inhalt["objects"]!.AsObject().Select(o => (Name: o.Key, Hash: (string)o.Value!["hash"]!, Größe: (long)o.Value["size"]!)).ToList();
        string Objekt(string hash) => Path.Combine(mc, "assets", "objects", hash[..2], hash);
        await LadeAlle(objekte.Select(o => new Datei($"https://resources.download.minecraft.net/{o.Hash[..2]}/{o.Hash}", Objekt(o.Hash), o.Hash, o.Größe)), log);
        if ((bool?)inhalt["virtual"] == true || (bool?)inhalt["map_to_resources"] == true) // bis 1.7.2 will das Spiel echte Dateinamen
        {
            var ziel = (bool?)inhalt["map_to_resources"] == true ? Path.Combine(spiel, "resources") : assets = Path.Combine(assets, "virtual", (string)index["id"]!);
            foreach (var o in objekte) Kopiere(Objekt(o.Hash), Unter(ziel, o.Name));
        }
        if (id != p.V.Id) { Kopiere(jar, Version(id, ".jar")); jar = Version(id, ".jar"); } // Forge erkennt die Datei am Namen
        classpath.Add(jar);
        Directory.CreateDirectory(natives);
        foreach (var zip in entpacken)
        {
            using var z = ZipFile.OpenRead(zip);
            foreach (var e in z.Entries.Where(e => e.Name.EndsWith(".dll")))
            {
                var ziel = new FileInfo(Path.Combine(natives, e.Name));
                if (!ziel.Exists || ziel.Length != e.Length) e.ExtractToFile(ziel.FullName, true); // ein laufendes Spiel hält sie offen
            }
        }
        var java = await Java((string?)Erbe("javaVersion")?["component"] ?? "jre-legacy", log);

        var werte = new Dictionary<string, string>
        {
            ["natives_directory"] = natives, ["launcher_name"] = "FlintClient", ["launcher_version"] = Fassung.ToString(), ["classpath"] = string.Join(';', classpath), ["classpath_separator"] = ";", ["library_directory"] = libs,
            ["version_name"] = id, ["version_type"] = p.V.Type, ["game_directory"] = spiel, ["assets_root"] = assets, ["game_assets"] = assets, ["assets_index_name"] = (string)index["id"]!, ["user_properties"] = "{}", ["path"] = protokollDatei,
            ["auth_player_name"] = konto.Name, ["auth_uuid"] = konto.Id, ["auth_access_token"] = konto.Token, ["auth_session"] = $"token:{konto.Token}:{konto.Id}", ["user_type"] = "msa", ["auth_xuid"] = "", ["clientid"] = "",
        };
        IEnumerable<string> Liste(string art)
        {
            foreach (var a in Enumerable.Reverse(kette).SelectMany(j => j["arguments"]?[art]?.AsArray() ?? []))
                if (a is JsonValue) yield return (string)a!;
                else if (Gilt(a!["rules"])) foreach (var x in a["value"] as JsonArray ?? [a["value"]!.DeepClone()]) yield return (string)x!;
        }
        var neu = Erbe("arguments") != null;
        var (vorn, hinten) = server != null && Server.Zerlege(server) is { } dorthin ? await Task.Run(() => NachServer(dorthin, kette.Any(j => j.ToJsonString().Contains("quickPlayMultiplayer")), p)) : ([], []);
        string[] vorlage =
        [
            .. Argumente(p, ramGb, (int?)Erbe("javaVersion")?["majorVersion"] ?? 8).Split(' '), .. vorn, .. protokollDatei != "" ? [(string)protokoll!["argument"]!] : Array.Empty<string>(),
            .. neu ? Liste("jvm") : ["-XX:HeapDumpPath=MojangTricksIntelDriversForPerformance_javaw.exe_minecraft.exe.heapdump", "-Djava.library.path=${natives_directory}", "-cp", "${classpath}"], // der seltsame Name schaltet im Intel-Treiber die schnellen Einstellungen ein
            (string)Erbe("mainClass")!, .. (string?)Erbe("minecraftArguments") is { } alte ? alte.Split(' ') : Liste("game"), .. hinten,
        ];
        var start = new ProcessStartInfo(java[..^"java.exe".Length] + "javaw.exe") { WorkingDirectory = spiel, UseShellExecute = false };
        foreach (var a in vorlage) start.ArgumentList.Add(Regex.Replace(a, @"\$\{(\w+)\}", m => werte.GetValueOrDefault(m.Groups[1].Value, m.Value)));
        if (p.Flint && await Ausweis(konto) is { } ausweis) start.Environment["FLINT_NETZ"] = ausweis; // nicht als Argument, die stehen in Protokollen
        TrageServerEin(p);
        Ab.ThrowIfCancellationRequested();
        var lauf = Process.Start(start)!; MerkeLauf(p.Id, lauf);
        return lauf;
    }

    /// <summary>Argumente, mit denen Minecraft gleich auf einen Server geht: für Java und fürs Spiel. Ab 1.20 sucht es ihn selbst, vorher braucht es den aufgelösten Ort. Von 1.14 bis 1.19 verbindet Flint im Spiel, weil --server dort vor dem Ende des Ladens losrennt. Vor 1.6 geht es noch nicht.</summary>
    internal static (string[] Java, string[] Spiel) NachServer((string Host, int Port) a, bool schnell, Profil p)
    {
        var adresse = a.Port == 0 ? a.Host : $"{a.Host}:{a.Port}";
        if (schnell) return ([], ["--quickPlayMultiplayer", adresse]);
        if (p.V.Date < new DateTime(2013, 7, 1)) return ([], []);
        var spät = p.V.Date >= new DateTime(2018, 10, 24); if (spät && !p.Flint) return ([], []);
        var (host, port) = Server.Löse(a.Host, a.Port); if (spät) return (["-Dflint.server=" + adresse, $"-Dflint.beitreten={adresse} {host} {port}"], []);
        return (p.Flint ? ["-Dflint.server=" + adresse] : [], ["--server", host, "--port", "" + port]); // das Spiel merkt sich dort keine Adresse, Flints Wegpunkte brauchen sie
    }

    /// <summary>Wartet, bis das Spiel ein Fenster hat. Bis 1.8.9 schreibt Minecraft beim Starten den Schlüssel des Kontos in sein Protokoll. Weil man Protokolle gern weitergibt, wird er dort überschrieben, das Spiel schreibt dahinter weiter.</summary>
    public async Task WarteAufFenster(Process spiel, Profil p, Konto konto)
    {
        for (var i = 0; i < 360 && !spiel.HasExited && !HatFenster(spiel); i++) await Task.Delay(500, Ab);
        var token = Encoding.ASCII.GetBytes(konto.Token);
        foreach (var f in new[] { "", "logs" }.Select(o => Path.Combine(InstanceDir(p.Id), o)).Where(Directory.Exists).SelectMany(o => Directory.GetFiles(o, "*.log")))
            try
            {
                using var s = new FileStream(f, FileMode.Open, FileAccess.ReadWrite, FileShare.ReadWrite | FileShare.Delete);
                var b = new byte[s.Length]; s.ReadExactly(b);
                for (int i = 0, n; (n = b.AsSpan(i).IndexOf(token)) >= 0; i += n + token.Length) { s.Position = i + n; s.Write(Enumerable.Repeat((byte)'*', token.Length).ToArray()); }
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { }
    }

    /// <summary>Regeln für Windows mit 64 Bit. Regeln mit features (Demo, feste Fenstergröße) nutzt Flint nicht. ^10\. ist die einzige Windows-Version, die vorkommt, und gilt auch für Windows 11.</summary>
    static bool Gilt(JsonNode? regeln) => regeln == null || regeln.AsArray().LastOrDefault(r => r!["features"] == null && (string?)r["os"]?["name"] is null or "windows" && (string?)r["os"]?["arch"] is null or "x64") is { } r && (string?)r["action"] == "allow";

    static void Kopiere(string von, string nach)
    {
        if (File.Exists(nach) && new FileInfo(nach).Length == new FileInfo(von).Length) return;
        Directory.CreateDirectory(Path.GetDirectoryName(nach)!); File.Copy(von, nach, true);
    }

    /// <summary>Lädt, was fehlt. Ohne bekannte Größe entscheidet bei vorhandenen Dateien die Prüfsumme, ohne beides reicht es, dass sie da sind.</summary>
    async Task LadeAlle(IEnumerable<Datei> alle, IProgress<string> log, string was = "Spieldateien")
    {
        var fehlt = alle.DistinctBy(d => d.Pfad, StringComparer.OrdinalIgnoreCase).Where(d => !(new FileInfo(d.Pfad) is { Exists: true } da && (d.Größe != null ? da.Length == d.Größe : d.Sha1 == "" || Hash(File.ReadAllBytes(d.Pfad)) == d.Sha1))).ToList(); var fertig = 0;
        await Parallel.ForEachAsync(fehlt, new ParallelOptions { MaxDegreeOfParallelism = 16, CancellationToken = Ab }, async (d, _) =>
        {
            Directory.CreateDirectory(Path.GetDirectoryName(d.Pfad)!);
            await Download(d.Url, d.Pfad, d.Sha1);
            if (Interlocked.Increment(ref fertig) % 10 == 0) log.Report(Üf($"Lade {Ü(was)}: {fertig} von {fehlt.Count}"));
        });
    }

    /// <summary>Pfade aus fremden Listen dürfen ihren Ordner nicht verlassen.</summary>
    static string Unter(string ordner, string pfad) => Path.GetFullPath(Path.Combine(ordner, pfad)) is var ganz && ganz.StartsWith(Path.GetFullPath(ordner) + Path.DirectorySeparatorChar) ? ganz : throw new InvalidDataException(pfad);
}
