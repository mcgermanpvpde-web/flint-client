using System.IO;
using System.IO.Compression;
using System.Net;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;

namespace FlintClient;

public enum Source { Modrinth, CurseForge, NoRisk }

/// <summary>Eine Mod-Datei. Preset: kommt aus unserer Liste, sonst hat der Nutzer sie ausgesucht. Url ist null, wenn der Autor nur Downloads über die CurseForge-Seite erlaubt.</summary>
public sealed record Mod(Source Source, string Project, string Id, string File, string? Url, string Sha1, bool Preset, bool Aus = false)
{
    /// <summary>So heißt die Datei im Mods-Ordner, ausgeschaltete lädt Minecraft nicht.</summary>
    [JsonIgnore] public string Datei => File + (Aus ? Core.Aus : "");
    [JsonIgnore] public DateTime Datum { get; init; }
    /// <summary>Pflicht-Abhängigkeiten: Projekt oder eine fest verlangte Version.</summary>
    [JsonIgnore] public List<(string? Project, string? Id)> Needs { get; init; } = [];
    [JsonIgnore] public List<string> Conflicts { get; init; } = [];
    [JsonIgnore] public (Source, string) Key => (Source, Project);
}

/// <summary>Ein Treffer im Mod-Browser.</summary>
public sealed record Hit(Source Source, string Project, string Title, string Text, long Downloads, string? Icon, string Page, bool Blocked);

public sealed partial class Core
{
    const string Modrinth = "https://api.modrinth.com/v2";
    const string CurseForgeApi = "https://api.curseforge.com";
    const string FabricApi = "P7dR8mSH", E4mc = "qANg5Jrr", Krypton = "fQEb0iXm";
    /// <summary>Nur zum Testen gegen einen eigenen Server. Dorthin wird nie der echte Schlüssel geschickt.</summary>
    public static string CurseForge = CurseForgeApi;

    /// <summary>Getestete Kombinationen als feste Modrinth-Versionen, samt Abhängigkeiten. Die Mods für 1.7.10 erscheinen fast täglich neu und passen nicht immer zusammen.</summary>
    static readonly Dictionary<string, string[]> ForgeMods = new()
    {
        // UniMixins, GTNHLib, Angelica, Hodgepodge, ArchaicFix, EntityCulling
        ["1.7.10"] = ["SeOh2lEZ", "MzQxXQwD", "MQ7KocFH", "vLbPKQUk", "HagnT2ce", "SLiFyIon"],
        // EntityCulling, FoamFix, Phosphor
        ["1.8.9"] = ["WiIRU3UP", "MqLKfrk2", "EoRB0IqD"],
        // MixinBooter, Red Core, Relictium (Sodium), VintageFix, Alfheim (Licht), EntityCulling, Gnetum (HUD), AI Improvements, Clumps, Ksyxis, Fullscreen Windowed, AppleSkin
        ["1.12.2"] = ["Sxi2Z9wV", "Y54POAPw", "tZMrs1hh", "CutuuVKA", "CbatFFab", "knltv3Vh", "a3gijsQd", "kOyZhvg3", "nZvGITpT", "kzLBJQLn", "EMFjX5cf", "Tsz4BT2X"],
    };

    /// <summary>Modrinth-Namen, der erste vorhandene gewinnt (Embeddium, Radium, Oculus sind die Forge-Fassungen), und in welchen Versionen der Mod sinnvoll ist.</summary>
    static readonly (string Slugs, string From, string To)[] Performance =
    [
        ("fabric-api", "", ""), ("sodium|embeddium", "", ""), ("lithium|radium|canary", "", ""), ("ferrite-core", "", ""), ("entityculling", "", ""), ("immediatelyfast", "", ""), ("modernfix", "", ""), ("moreculling", "", ""),
        ("krypton", "", ""), ("badoptimizations", "", ""), ("dynamic-fps", "", ""), ("ksyxis", "", ""), ("clumps", "", ""), ("iris|oculus", "", ""), ("modmenu", "", ""), ("appleskin", "", ""), ("cubes-without-borders", "", ""),
        ("phosphor", "", "1.16.5"), ("starlight|starlight-forge", "1.17", "1.19.4"), ("scalablelux", "1.21", ""), // immer nur eine Licht-Engine
        ("lazydfu", "", "1.19.3"), // danach in Minecraft selbst behoben
        ("e4mc", "1.18", ""), // die eigene Welt für Freunde im Internet, bedient von Gastgeber.java. Ältere Fassungen lassen sich nicht abschalten
    ];

    /// <summary>Mods für dieselbe Aufgabe, davon läuft immer nur einer. Kennungen ohne Striche, so wie Glatt sie liefert.</summary>
    static readonly string[][] Gleichwertig =
    [
        ["sodium", "embeddium", "rubidium", "magnesium", "relictium", "optifine", "optifabric"], ["iris", "oculus", "optifine", "optifabric"], ["moreculling", "optifine", "optifabric"], ["immediatelyfast", "optifine", "optifabric"],
        ["lithium", "radium", "canary"], ["phosphor", "starlight", "scalablelux"],
    ];

    static string Glatt(string id) => id.Replace("-", "").Replace("_", "").ToLowerInvariant();

    /// <summary>Gibt es diesen Mod oder einen für dieselbe Aufgabe schon unter den eigenen? Dann bleibt der von Flint weg.</summary>
    internal static bool SchonDa(IEnumerable<string> flint, IEnumerable<string> eigene)
    {
        var da = eigene.Select(Glatt).ToHashSet();
        return flint.Select(Glatt).Any(f => da.Contains(f) || Gleichwertig.Any(g => g.Contains(f) && g.Any(da.Contains)));
    }

    /// <summary>Was eine selbst mitgebrachte Datei ersetzen kann. OptiFine nennt sich nur im Dateinamen.</summary>
    static IEnumerable<string> Kennungen(Info i, string datei) => datei.Contains("optifine", StringComparison.OrdinalIgnoreCase) ? [.. i.Ids, .. i.Bietet, "optifine"] : i.Ids.Concat(i.Bietet);

    /// <summary>Ersetzt diese eigene Mod eine, die Flint für diese Version sonst mitbringt?</summary>
    static bool StattFlint(Profil p, IEnumerable<string> eigene) => SchonDa(Performance.Where(m => InRange(p.V.Id, m.From, m.To)).SelectMany(m => m.Slugs.Split('|')), eigene);

    /// <summary>In Modpacks für ganz alte Forge-Versionen mischt Flint nichts: Die Mods von damals verraten nicht, womit sie sich nicht vertragen.</summary>
    public static bool Unberührt(Profil p) => p.Paket && p.Loader == Loader.Forge && !InRange(p.V.Id, "1.15.2", "");

    /// <summary>Nimmt die Mods von Flint heraus, die inzwischen jemand selbst in den Ordner gelegt hat. Doppelt startet das Spiel oft nicht.</summary>
    internal void OhneDoppelte(Profil p)
    {
        try
        {
            var liste = Mods(p.Id); var ordner = Path.Combine(InstanceDir(p.Id), "mods");
            if (!liste.Any(m => m.Preset) || !Directory.Exists(ordner)) return;
            Info Lesen(string f) { using var s = File.OpenRead(f); return Inspect(s, p.Loader, true); }
            var eigene = Directory.GetFiles(ordner, "*.jar").Where(f => !liste.Any(m => m.File.Equals(Path.GetFileName(f), StringComparison.OrdinalIgnoreCase))).SelectMany(f => Kennungen(Lesen(f), Path.GetFileName(f))).ToHashSet();
            if (eigene.Count == 0) return;
            var weg = liste.Where(m => m.Preset && Path.Combine(ordner, SafeName(m.File) + (m.Aus ? Aus : "")) is var f && File.Exists(f) && SchonDa(Lesen(f).Ids, eigene)).ToList();
            if (weg.Count == 0) return;
            foreach (var m in weg) File.Delete(Path.Combine(ordner, m.Datei));
            WriteAtomic(ModList(p.Id), JsonSerializer.Serialize(liste.Except(weg), Pretty));
        }
        catch (Exception e) when (e is JsonException or IOException or UnauthorizedAccessException) { } // dann beim nächsten Einrichten
    }

    string ModList(string key) => Path.Combine(InstanceDir(key), "flint-mods.json");
    string Removed(string key) => Path.Combine(InstanceDir(key), "flint-entfernt.txt");

    public bool Installed(string key) => File.Exists(Path.Combine(InstanceDir(key), "flint-version.txt"));

    public List<Mod> Mods(string key) => File.Exists(ModList(key)) ? JsonSerializer.Deserialize<List<Mod>>(File.ReadAllText(ModList(key)))! : [];

    /// <summary>NRC Mini hat Flint bis 1.6 selbst mitinstalliert, jetzt kommt er aus alten Profilen wieder heraus. Selbst hineingelegte Dateien bleiben.</summary>
    void OhneNrcMini(string key)
    {
        try
        {
            var liste = Mods(key); var weg = liste.Where(m => m.Source == Source.NoRisk).ToList(); if (weg.Count == 0) return;
            foreach (var m in weg) File.Delete(Path.Combine(InstanceDir(key), "mods", SafeName(m.File) + (m.Aus ? Aus : ""))); // erst die Datei, dann die Liste: ist sie gesperrt, bleibt beides
            WriteAtomic(ModList(key), JsonSerializer.Serialize(liste.Except(weg), Pretty));
        }
        catch (Exception e) when (e is JsonException or IOException or UnauthorizedAccessException) { } // das Spiel läuft gerade: beim nächsten Mal
    }

    /// <summary>e4mc macht von sich aus jede im LAN geöffnete Welt auch im Internet auf. Bei uns nur, wenn man es im Flint-Menü will. Wer den Mod selbst ausgesucht oder eingestellt hat, behält seine Einstellung.</summary>
    void LanBleibtLan(string key)
    {
        try
        {
            var datei = Path.Combine(InstanceDir(key), "config", "e4mc", "e4mc.toml");
            if (File.Exists(datei) || !Mods(key).Any(m => m.Preset && m.Project == E4mc)) return;
            Directory.CreateDirectory(Path.GetDirectoryName(datei)!); WriteAtomic(datei, "hostEnabled = false\n");
        }
        catch (Exception e) when (e is JsonException or IOException or UnauthorizedAccessException) { }
    }

    // ---- Installieren ----

    /// <summary>Holt die neuesten Fassungen: unsere Performance-Mods und die selbst ausgesuchten. In einem Modpack bleiben dessen Mods, wie sie sind.</summary>
    async Task<string> InstallMods(Profil p, IProgress<string> log, bool wechsel)
    {
        var (key, v, loader) = (p.Id, p.V, p.Loader);
        if (loader == Loader.Vanilla) return "";
        var own = await Task.WhenAll(Mods(key).Where(m => !m.Preset).Select(async m =>
        {
            if (p.Paket && !wechsel) return m;
            try { if (await Latest(m.Source, m.Project, v, loader, true) is { Url: not null } n) return n; }
            catch (Exception e) when (e is HttpRequestException or IOException) { } // z. B. kein CurseForge-Schlüssel mehr: alte Datei behalten
            return wechsel ? m with { Aus = true } : m; // die alte Datei passt nicht zur neuen Version
        }));
        var without = File.Exists(Removed(key)) ? File.ReadAllLines(Removed(key)) : [];
        var presets = !p.Flint || Unberührt(p) ? [] : (await Presets(v, loader)).Where(m => !without.Contains(m.Project)).ToList();
        if (presets.Any(m => m.Project == E4mc)) presets.RemoveAll(m => m.Project == Krypton); // mit beiden lädt keine Welt
        if (!ForgeMods.ContainsKey(v.Id) || loader != Loader.Forge) presets = await Resolve(v, loader, presets, [.. own.Select(m => m.Key)]);
        var needed = await Resolve(v, loader, own, [.. presets.Select(m => m.Key)]);
        var hint = await Apply(p, [.. own, .. presets.Select(m => m with { Preset = true }), .. needed], log, p.Paket && !wechsel);
        return wechsel && own.Where(m => m.Aus).Select(m => m.File).ToList() is { Count: > 0 } ohne ? Üf($"Für {v.Id} mit {loader} gibt es {string.Join(", ", ohne)} nicht. Das bleibt ausgeschaltet.") : hint;
    }

    /// <summary>Stürzen beim Start ab oder bleiben im Ladebild hängen, ohne dass die Mod-Datei es verrät. Gefunden, indem jede Version einmal gestartet wurde.</summary>
    static readonly HashSet<(string, string)> Broken = [("1.16", "entityculling"), ("1.16.2", "dynamic-fps"), ("1.16.3", "dynamic-fps"), ("1.17", "iris"), ("1.18-Forge", "dynamic-fps"), ("1.18.1-Forge", "dynamic-fps"), ("1.19", "immediatelyfast"), ("1.20", "moreculling"), ("1.21.2", "moreculling"), ("1.21.3", "moreculling"), ("1.21-NeoForge", "moreculling"), ("1.21.9-NeoForge", "badoptimizations"), ("26.1-NeoForge", "iris"), ("26.1.1-NeoForge", "iris")];

    async Task<List<Mod>> Presets(McVersion v, Loader loader)
    {
        if (loader == Loader.Forge && !InRange(v.Id, "1.15.2", "")) // davor bringt Forge kein Mixin mit, da helfen nur handverlesene Kombinationen
            return !ForgeMods.TryGetValue(v.Id, out var ids) ? [] : [.. (await Json($"{Modrinth}/versions?ids=[{string.Join(',', ids.Select(i => $"\"{i}\""))}]")).AsArray().Select(x => FromModrinth(x!))];
        var slugs = loader == Loader.LegacyFabric ? ["legacy-fabric-api", "ksyxis"] : Performance.Where(m => InRange(v.Id, m.From, m.To) && !Broken.Contains((v.Id, m.Slugs.Split('|')[0])) && !Broken.Contains(($"{v.Id}-{loader}", m.Slugs.Split('|')[0]))).Select(m => m.Slugs);
        return [.. (await Task.WhenAll(slugs.Select(async s =>
        {
            foreach (var slug in s.Split('|')) if (await Latest(Source.Modrinth, slug, v, loader, false) is { } m) return m;
            return null;
        }))).OfType<Mod>()];
    }

    /// <summary>Ein Klick im Mod-Browser: neueste passende Datei samt Pflicht-Abhängigkeiten.</summary>
    public async Task<string> AddMod(Profil p, Source source, string project, int ramGb, IProgress<string> log)
    {
        var (key, v, loader) = (p.Id, p.V, p.Loader);
        if (!Installed(key)) await Install(p, ramGb, log);
        log.Report(Ü("Suche die passende Datei …"));
        var m = await Latest(source, project, v, loader, true) ?? throw new IOException(Üf($"Für {v.Id} mit {loader} gibt es davon keine Datei."));
        var old = Mods(key);
        if (old.FirstOrDefault(o => o.Source == source && m.Conflicts.Contains(o.Project)) is { } c) throw new IOException(Üf($"{m.File} verträgt sich laut Autor nicht mit {c.File}. Entferne zuerst diesen Mod."));
        var all = await Resolve(v, loader, [m], [.. old.Select(o => o.Key)]);
        var hint = await Apply(p, [m, .. old, .. all.Skip(1)], log);
        if (!Mods(key).Any(k => k.Key == m.Key)) throw new IOException(Üf($"{m.File} liegt schon als eigene Datei im Mods-Ordner."));
        return hint != "" ? hint : Fehlt(p);
    }

    public async Task RemoveMod(Profil p, Mod m, IProgress<string> log)
    {
        if (m.Preset) File.AppendAllLines(Removed(p.Id), [m.Project]); // sonst käme er beim nächsten Aktualisieren wieder
        await Apply(p, [.. Mods(p.Id).Where(o => o.Key != m.Key)], log);
    }

    /// <summary>Alle Fassungen eines Mods für dieses Profil, die beste zuerst</summary>
    public Task<List<Mod>> Fassungen(Profil p, Mod m) => Files(m.Source, m.Project, p.V, p.Loader, !m.Preset);

    /// <summary>Tauscht einen Mod gegen eine andere Fassung.</summary>
    public async Task<string> ChangeMod(Profil p, Mod alt, Mod neu, IProgress<string> log)
    {
        var rest = Mods(p.Id).Where(o => o.Key != alt.Key).ToList();
        var dazu = await Resolve(p.V, p.Loader, [neu], [.. rest.Select(o => o.Key)]);
        var hint = await Apply(p, [neu with { Preset = alt.Preset }, .. rest, .. dazu.Skip(1).Select(m => m with { Preset = alt.Preset })], log);
        return hint != "" || Mods(p.Id).Any(m => m.Id == neu.Id) ? hint : Üf($"{neu.File} verträgt sich nicht mit den anderen Mods, es bleibt bei der alten Fassung.");
    }

    /// <summary>Ergänzt Pflicht-Abhängigkeiten. Was in have steht, ist schon da und bleibt, wie es ist.</summary>
    async Task<List<Mod>> Resolve(McVersion v, Loader loader, IEnumerable<Mod> roots, HashSet<(Source, string)> have)
    {
        var picked = new Dictionary<(Source, string), Mod>();
        foreach (var r in roots) if (!have.Contains(r.Key)) picked[r.Key] = r;
        var queue = picked.Values.ToList();
        for (var i = 0; i < queue.Count; i++)
            foreach (var (project, id) in queue[i].Needs)
            {
                var source = queue[i].Source;
                if (project != null && (have.Contains((source, project)) || id == null && picked.ContainsKey((source, project)))) continue;
                Mod? dep;
                if (id == null) dep = await Latest(source, project!, v, loader, true);
                else dep = await Json($"{Modrinth}/version/{id}") is var x && x["game_versions"]!.AsArray().Any(g => (string)g! == v.Id) ? FromModrinth(x) : null; // z. B. Iris -> Sodium
                if (dep == null || have.Contains(dep.Key) || picked.TryGetValue(dep.Key, out var cur) && (cur.Id == dep.Id || dep.Project == FabricApi)) continue; // Fabric API ist abwärtskompatibel, da bleibt die neuere
                picked[dep.Key] = dep;
                queue.Add(dep);
            }
        return [.. picked.Values];
    }

    /// <summary>Bringt den Mods-Ordner auf genau diesen Stand. Gibt es einen Mod doppelt, gewinnt der frühere in der Liste, vor allen aber selbst in den Ordner gelegte Dateien. Liefert einen Hinweis, falls einem selbst ausgesuchten Mod etwas fehlt. nurFlint: fasst nur unsere Mods an.</summary>
    async Task<string> Apply(Profil p, List<Mod> wanted, IProgress<string> log, bool nurFlint = false)
    {
        var (key, v, loader) = (p.Id, p.V, p.Loader); var mods = Path.Combine(InstanceDir(key), "mods"); var stage = Path.Combine(InstanceDir(key), "neue-mods");
        Directory.CreateDirectory(mods); Directory.CreateDirectory(stage);
        var old = Mods(key);
        var aus = old.Where(o => o.Aus).Select(o => o.Key).ToHashSet(); // Ausgeschaltetes bleibt aus, auch in der neuen Fassung
        var list = wanted.DistinctBy(m => m.Key).DistinctBy(m => m.File.ToLowerInvariant()).Select(m => aus.Contains(m.Key) ? m with { Aus = true } : m).ToList();
        string Now(Mod m) { SafeName(m.File); return Path.Combine(mods, m.Datei); }
        string New(Mod m) => Path.Combine(stage, SafeName(m.File));
        var n = 0; var infos = new System.Collections.Concurrent.ConcurrentDictionary<Mod, Info>();
        async Task Load(Mod m)
        {
            var url = Adresse(m);
            if (!File.Exists(Now(m)) || !(p.Paket && !m.Preset && old.Any(o => o.Id == m.Id)) && Hash(File.ReadAllBytes(Now(m))) != m.Sha1)
            {
                await Download(url, New(m), m.Sha1);
                log.Report(Üf($"Mod {Interlocked.Increment(ref n)} geladen: {m.File}"));
            }
            using var file = File.OpenRead(File.Exists(New(m)) ? New(m) : Now(m));
            infos[m] = Inspect(file, loader);
        }
        try
        {
            await Parallel.ForEachAsync(list, new ParallelOptions { MaxDegreeOfParallelism = 8 }, async (m, _) => await Load(m));
            var managed = old.Concat(p.Paket ? [] : list).Select(m => m.File).ToHashSet(StringComparer.OrdinalIgnoreCase); // im Modpack gehört jede Datei, die schon da liegt, zum Pack
            List<(string Datei, Info I)> Selbst(string endung) => [.. Directory.GetFiles(mods).Where(f => f.EndsWith(endung, StringComparison.OrdinalIgnoreCase)).Select(f => (F: f, D: Path.GetFileName(f)[..^(endung.Length - 4)])).Where(x => !managed.Contains(x.D)).Select(x => { using var s = File.OpenRead(x.F); return (x.D, Inspect(s, loader)); })];
            var selbst = Selbst(".jar"); var own = selbst.Select(x => x.I).ToList();

            // Was schon da ist, bringt Flint nicht noch einmal mit. Im Modpack zählt auch Ausgeschaltetes, das hat jemand mit Absicht getan.
            if (p.Paket) selbst.AddRange(Selbst(".jar" + Aus));
            bool Da(Mod m, Info i) => selbst.Any(x => x.Datei.Equals(m.File, StringComparison.OrdinalIgnoreCase)) || SchonDa(i.Ids, selbst.SelectMany(x => Kennungen(x.I, x.Datei)).Concat(list.Where(o => !o.Preset && (p.Paket || !o.Aus)).SelectMany(o => Kennungen(infos[o], o.File))));

            // Nicht jeder Autor trägt seine Abhängigkeiten auf der Seite ein, maßgeblich ist die Mod-Datei selbst.
            (string, string)[] game = loader is Loader.Fabric or Loader.LegacyFabric && Regex.IsMatch(v.Id, @"^\d+(\.\d+)+$") ? [("minecraft", v.Id)] : []; // Forge und NeoForge nehmen es damit nicht genau
            var fest = p.LoaderVersion.Replace(v.Id + "-", ""); string[] lader = loader switch { Loader.Forge => ["forge"], Loader.NeoForge => ["neoforge"], _ => ["fabricloader", "fabric-loader"] }; // Modpacks legen oft eine ältere Fassung fest
            IEnumerable<string> Versions(string id, bool mitAus = true, bool fürFlint = false) => own.Concat(infos.Where(i => (mitAus || !i.Key.Aus) && !(fürFlint && i.Key is { Aus: true, Preset: false })).Select(i => i.Value)).SelectMany(i => i.Has).Concat(game).Where(h => h.Item1 == id).Select(h => h.Item2);
            var hint = ""; var dropped = new HashSet<(Source, string)>(); var older = new Dictionary<(Source, string), Queue<Mod>>();
            // Lieber eine ältere Fassung oder ein Performance-Mod weniger als ein Spiel, das nicht startet. Selbst ausgesuchte Mods bleiben, dann gibt es einen Hinweis.
            async Task<bool> Drop(Mod m, string why)
            {
                if (!m.Preset) { hint = $"{m.File} {why}"; return false; }
                if (!older.TryGetValue(m.Key, out var files)) older[m.Key] = files = new((await Files(m.Source, m.Project, v, loader)).SkipWhile(f => f.Id != m.Id).Skip(1).Take(5));
                infos.TryRemove(m, out _);
                if (files.TryDequeue(out var next)) { await Load(next = next with { Preset = true }); list[list.IndexOf(m)] = next; return true; }
                list.Remove(m); dropped.Add(m.Key); log.Report($"{m.File} ausgelassen: {why}");
                return true;
            }
            foreach (var m in list.Where(m => m.Preset && Da(m, infos[m])).ToList()) { list.Remove(m); infos.TryRemove(m, out _); dropped.Add(m.Key); log.Report(Üf($"{m.File} bleibt weg, das hast du schon.")); }
            var festesSodium = own.Concat(list.Where(m => p.Paket && !m.Preset && !m.Aus).Select(m => infos[m])).Any(i => i.Ids.Contains("sodium")); // vielleicht ein altes, das Flint nicht erneuert
            async Task<bool> Changed()
            {
                if (festesSodium && list.Find(m => m.Preset && !m.Aus && infos[m].FürSodium && !infos[m].Needs.Any(n => n.Id == "sodium")) is { } neuesSodium && await Drop(neuesSodium, Ü("braucht ein neueres „sodium“, sagt es aber nicht."))) return true; // baut auf die neueste Einstellungsseite von Sodium, ohne es in der Datei zu sagen
                foreach (var i in own) foreach (var (id, ranges) in i.Breaks)
                    if (list.Find(o => o.Preset && !o.Aus && infos[o].Has.Any(h => h.Id == id && Fits(h.Version, ranges, false))) is { } x && await Drop(x, Üf($"verträgt sich nicht mit {i.Name ?? i.Ids.FirstOrDefault()}."))) return true;
                foreach (var m in list.Where(m => !m.Aus))
                {
                    foreach (var (id, ranges) in infos[m].Needs)
                    {
                        if (nurFlint && !m.Preset) break; // die Mods eines Modpacks sind aufeinander abgestimmt
                        if (m.Preset && fest != "" && lader.Contains(id) && !Fits(fest, ranges)) { if (await Drop(m, Üf($"braucht „{id}“ {string.Join(Ü(" oder "), ranges)}, das hier nicht dabei ist."))) return true; }
                        var there = Versions(id, fürFlint: m.Preset).ToList();
                        if (id == "minecraft" ? there.Count == 0 || Fits(v.Id, ranges) : BuiltIn.Contains(id) || there.Any(x => Fits(x, ranges))) continue;
                        if (there.Count == 0)
                        {
                            Mod? dep = null;
                            try { dep = await Latest(Source.Modrinth, id.Replace('_', '-'), v, loader, true); } catch (HttpRequestException) { } // kein Projekt mit diesem Namen
                            if (dep != null && !dropped.Contains(dep.Key) && !list.Any(o => o.Key == dep.Key))
                            {
                                await Load(dep = dep with { Preset = m.Preset });
                                if (infos[dep].Has.Any(h => h.Id == id && Fits(h.Version, ranges)) && !(dep.Preset && Da(dep, infos[dep]))) { list.Add(dep); return true; }
                                infos.TryRemove(dep, out _);
                            }
                        }
                        if (await Drop(m, Üf($"braucht „{id}“ {string.Join(Ü(" oder "), ranges)}, das hier nicht dabei ist."))) return true;
                    }
                    foreach (var (id, ranges) in infos[m].Breaks)
                    {
                        if (!Versions(id, false).Any(x => Fits(x, ranges, false))) continue;
                        var other = list.FirstOrDefault(o => !o.Aus && infos[o].Ids.Contains(id));
                        var weaker = list.LastOrDefault(x => x.Preset && (x == m || x == other)) ?? m; // vorn in der Liste steht das Wichtige
                        if (await Drop(weaker, Üf($"verträgt sich nicht mit {(weaker == m ? Üf($"„{id}“") : m.File)}."))) return true;
                    }
                }
                return false;
            }
            while (await Changed()) { }

            var taken = own.SelectMany(i => i.Ids).ToHashSet();
            var keep = new List<Mod>();
            foreach (var m in list) if (m.Aus || p.Paket && !m.Preset && old.Any(o => o.Key == m.Key)) { keep.Add(m); if (!m.Aus) taken.UnionWith(infos[m].Ids); } else if (!infos[m].Ids.Any(taken.Contains)) { taken.UnionWith(infos[m].Ids); keep.Add(m); }
            try
            {
                foreach (var m in old.Where(o => !keep.Any(k => k.Datei.Equals(o.Datei, StringComparison.OrdinalIgnoreCase)))) File.Delete(Now(m));
                foreach (var m in keep.Where(m => File.Exists(New(m)))) File.Move(New(m), Now(m), true);
            }
            catch (Exception e) when (e is IOException or UnauthorizedAccessException) { throw new IOException(Ü("Der Mods-Ordner ist in Benutzung. Schließe zuerst das Spiel."), e); }
            WriteAtomic(ModList(key), JsonSerializer.Serialize(keep, Pretty));
            LanBleibtLan(key);
            return hint;
        }
        finally { Directory.Delete(stage, true); }
    }

    /// <summary>Was eine Mod-Datei über sich sagt. Ids: ihre Kennungen. Has: dazu alles, was sie eingebettet mitbringt. Needs: Mods, ohne die das Spiel nicht startet. Breaks: Mods, mit denen es nicht startet.</summary>
    sealed record Info(HashSet<string> Ids, List<(string Id, string Version)> Has, List<(string Id, string[] Versions)> Needs, List<(string Id, string[] Versions)> Breaks) { public string? Name; public byte[]? Bild; public List<string> Bietet = []; public bool FürSodium; }

    /// <summary>zeigen: nur für die Liste, also mit Bild, aber ohne die eingebetteten Mods.</summary>
    static Info Inspect(Stream jar, Loader loader, bool zeigen = false)
    {
        var x = new Info([], [], [], []);
        try
        {
            using var zip = new ZipArchive(jar);
            string? bild = null;
            string? Text(string name) { if (zip.GetEntry(name) is not { } e) return null; using var r = new StreamReader(e.Open()); return r.ReadToEnd(); }
            if (loader is Loader.Fabric or Loader.LegacyFabric && Text("fabric.mod.json") is { } f)
            {
                var m = JsonNode.Parse(Regex.Replace(f, @"[\n\r\t]", " "), null, new() { AllowTrailingCommas = true, CommentHandling = JsonCommentHandling.Skip })!; // manche haben Umbrüche in Texten
                x.Ids.Add((string)m["id"]!); x.Name = (string?)m["name"]; bild = m["icon"] is JsonObject o ? (string?)o.LastOrDefault().Value : (string?)m["icon"];
                x.Has.AddRange((m["provides"] as JsonArray ?? []).Select(p => (string)p!).Append((string)m["id"]!).Select(id => (id, (string?)m["version"] ?? "")));
                x.Bietet.AddRange((m["provides"] as JsonArray ?? []).Select(p => (string)p!));
                static IEnumerable<(string, string[])> List(JsonNode? n) => (n as JsonObject ?? []).Select(d => (d.Key, d.Value is JsonArray a ? a.Select(v => (string)v!).ToArray() : [(string)d.Value!]));
                x.Needs.AddRange(List(m["depends"])); x.Breaks.AddRange(List(m["breaks"]));
            }
            if (loader is Loader.Forge or Loader.NeoForge)
            {
                var section = ""; var entry = new Dictionary<string, string>();
                void Close()
                {
                    if (entry.GetValueOrDefault("modId") is { } id)
                        if (section.StartsWith("[[mods]]"))
                        {
                            x.Ids.Add(id); x.Name ??= entry.GetValueOrDefault("displayName"); bild ??= entry.GetValueOrDefault("logoFile");
                            var version = entry.GetValueOrDefault("version", "");
                            x.Has.Add((id, version.StartsWith("${") ? Regex.Match(Text("META-INF/MANIFEST.MF") ?? "", @"Implementation-Version:\s*(\S+)").Groups[1].Value : version));
                        }
                        else if (section.StartsWith("[[dependencies") && entry.GetValueOrDefault("side") != "SERVER")
                        {
                            string[] range = [entry.GetValueOrDefault("versionRange", "")];
                            var dep = (id, range[0].StartsWith('[') || range[0].StartsWith('(') ? range : []); // ohne Klammern ist es nur eine Empfehlung
                            if (entry.GetValueOrDefault("type") == "required" || entry.GetValueOrDefault("mandatory") == "true") x.Needs.Add(dep);
                            else if (entry.GetValueOrDefault("type") == "incompatible") x.Breaks.Add(dep);
                        }
                    entry.Clear();
                }
                foreach (var line in ((loader == Loader.NeoForge ? Text("META-INF/neoforge.mods.toml") : null) ?? Text("META-INF/mods.toml") ?? "").Split('\n').Select(l => l.Trim()))
                    if (line.StartsWith('[')) { Close(); section = line; }
                    else if (Regex.Match(line, "^(\\w+)\\s*=\\s*[\"']?([^\"'#]*)") is { Success: true } m) entry.TryAdd(m.Groups[1].Value, m.Groups[2].Value.Trim());
                Close();
                var alt = Text("mcmod.info") ?? "";
                foreach (Match m in Regex.Matches(alt, "\"modid\"\\s*:\\s*\"([^\"]+)\"")) if (x.Ids.Add(m.Groups[1].Value)) x.Has.Add((m.Groups[1].Value, ""));
                if (Regex.Match(alt, "\"name\"\\s*:\\s*\"([^\"]+)\"") is { Success: true } n) x.Name ??= n.Groups[1].Value;
                if (Regex.Match(alt, "\"logoFile\"\\s*:\\s*\"([^\"]+)\"") is { Success: true } l) bild ??= l.Groups[1].Value;
            }
            x.FürSodium = ((Text("fabric.mod.json") ?? "") + Text("META-INF/neoforge.mods.toml")).Contains("sodium:config_api_user");
            if (zeigen) { if (bild != null && zip.GetEntry(bild.TrimStart('.', '/')) is { } b) x.Bild = Lies(b); return x; }
            if (x.Ids.Contains("e4mc")) x.Breaks.Add(("krypton", ["*"])); // steht nicht in der Datei: beide ändern dieselbe Stelle der Anmeldung, dann lädt keine Welt
            foreach (var e in zip.Entries.Where(e => Regex.IsMatch(e.FullName, @"^META-INF/(jars|jarjar)/.*\.jar$")))
            {
                var copy = new MemoryStream(); using (var s = e.Open()) s.CopyTo(copy);
                x.Has.AddRange(Inspect(copy, loader).Has);
            }
        }
        catch (Exception e) when (e is InvalidDataException or JsonException or InvalidOperationException) { } // unlesbar: dann ohne Prüfung
        return x;
    }

    /// <summary>Passt die Version zu einer der Bedingungen? Kennt die Schreibweisen von Fabric (">=1.2 <2", "~1.2", "0.9.x") und Forge ("[1.2,2)"). Was es nicht versteht, ergibt unknown.</summary>
    internal static bool Fits(string version, string[] ranges, bool unknown = true)
    {
        if (ranges.Length == 0 || ranges.Contains("*")) return true;
        if (Parse(version) is not { } have) return unknown;
        return ranges.Any(range => Regex.Match(range, @"^([\[(])\s*([^,]*?)\s*(,?)\s*([^,]*?)\s*[\])]$") is { Success: true } f
            ? f.Groups[3].Value == "" ? Test("=" + f.Groups[2].Value + f.Groups[4].Value) : (f.Groups[2].Value == "" || Test((range[0] == '[' ? ">=" : ">") + f.Groups[2].Value)) && (f.Groups[4].Value == "" || Test((range[^1] == ']' ? "<=" : "<") + f.Groups[4].Value))
            : range.Contains(',') ? unknown : range.Split(' ', StringSplitOptions.RemoveEmptyEntries).All(Test));

        bool Test(string part)
        {
            var op = Regex.Match(part, "^(>=|<=|>|<|=|~|\\^)?").Value; var text = part[op.Length..].Trim();
            if (Regex.Match(text, @"^((?:\d+\.)*)[xX*]") is { Success: true } wild)
                return wild.Groups[1].Value == "" || Within(Parse(wild.Groups[1].Value.TrimEnd('.') + "-")!.Value, wild.Groups[1].Value.Count(c => c == '.'));
            if (Parse(text) is not { } want) return unknown;
            var c = Compare(have, want);
            return op switch { ">=" => c >= 0, "<=" => c <= 0, ">" => c > 0, "<" => c < 0, "~" => Within(want, 2), "^" => Within(want, 1), _ => c == 0 };
        }
        bool Within((int[] N, string? Pre) from, int fixedParts) => Compare(have, from) >= 0 && Enumerable.Range(0, fixedParts).All(i => have.N.ElementAtOrDefault(i) == from.N.ElementAtOrDefault(i));
        static (int[] N, string? Pre)? Parse(string v)
        {
            var m = Regex.Match(v, @"^v?(\d{1,9}(?:\.\d{1,9})*)(?:-([^+]*))?(?:\+.*)?$");
            return m.Success ? (m.Groups[1].Value.Split('.').Select(int.Parse).ToArray(), m.Groups[2].Success ? m.Groups[2].Value : null) : null;
        }
        static int Compare((int[] N, string? Pre) a, (int[] N, string? Pre) b)
        {
            for (var i = 0; i < Math.Max(a.N.Length, b.N.Length); i++) if (a.N.ElementAtOrDefault(i).CompareTo(b.N.ElementAtOrDefault(i)) is not 0 and var c) return c;
            if (a.Pre == null || b.Pre == null) return (a.Pre == null).CompareTo(b.Pre == null); // 1.2-beta liegt vor 1.2
            string[] x = a.Pre.Split('.', StringSplitOptions.RemoveEmptyEntries), y = b.Pre.Split('.', StringSplitOptions.RemoveEmptyEntries);
            for (var i = 0; i < Math.Min(x.Length, y.Length); i++) if ((int.TryParse(x[i], out var m) && int.TryParse(y[i], out var n) ? m.CompareTo(n) : string.CompareOrdinal(x[i], y[i])) is not 0 and var c) return c;
            return x.Length.CompareTo(y.Length);
        }
    }

    /// <summary>Bringen Spiel und Loader selbst mit.</summary>
    static readonly HashSet<string> BuiltIn = ["minecraft", "java", "fabricloader", "fabric-loader", "mixinextras", "forge", "neoforge", "fml", "javafml", "lowcodefml"];

    // ---- Modrinth und CurseForge ----

    static string ModrinthLoader(Loader l) => l switch { Loader.LegacyFabric => "legacy-fabric", _ => l.ToString().ToLowerInvariant() };

    /// <summary>Ältere Forge-Dateien tragen auf CurseForge oft keinen Loader, deshalb dort ohne diesen Filter.</summary>
    static string CurseLoader(McVersion v, Loader l) => l switch { Loader.NeoForge => "&modLoaderType=6", Loader.Forge => InRange(v.Id, "1.13", "") ? "&modLoaderType=1" : "", _ => "&modLoaderType=4" };

    public const int PageSize = 20;

    static string Adresse(Mod m)
    {
        if (m.Url == null) throw new IOException(Üf($"{m.File} gibt es nur direkt auf der CurseForge-Seite. Lade die Datei dort und lege sie selbst in den Ordner."));
        return new Uri(m.Url) is var u && (u is { Scheme: "https", Host: "cdn.modrinth.com" or "maven.norisk.gg" } || VonCurse(u)) ? m.Url : throw new InvalidDataException(Ü("Unerwartete Download-Adresse: ") + m.Url);
    }

    public async Task<List<Hit>> Search(Source source, string text, McVersion v, Loader loader, int offset, Art art = Art.Mods)
    {
        var q = Uri.EscapeDataString(text.Trim());
        if (source == Source.Modrinth)
        {
            var typ = art switch { Art.Mods => "mod", Art.Resourcepacks => "resourcepack", Art.Modpacks => "modpack", _ => "shader" };
            var facets = Uri.EscapeDataString($"[[\"project_type:{typ}\"],{(art == Art.Mods ? $"[\"categories:{ModrinthLoader(loader)}\"]," : "")}{(art == Art.Modpacks ? "[\"client_side:required\",\"client_side:optional\"]" : $"[\"versions:{v.Id}\"]")}]");
            var hits = (await Json($"{Modrinth}/search?facets={facets}&query={q}&index={(q == "" ? "downloads" : "relevance")}&limit={PageSize}&offset={offset}"))["hits"]!.AsArray();
            return [.. hits.Select(h => new Hit(source, (string)h!["project_id"]!, (string)h["title"]!, (string)h["description"]!, (long)h["downloads"]!, (string?)h["icon_url"], $"https://modrinth.com/{typ}/" + Uri.EscapeDataString((string)h["slug"]!), false))];
        }
        var data = (await Curse($"/v1/mods/search?gameId=432&classId={art switch { Art.Mods => 6, Art.Resourcepacks => 12, Art.Modpacks => 4471, _ => 6552 }}{(art == Art.Modpacks ? "" : "&gameVersion=" + Uri.EscapeDataString(v.Id))}{(art == Art.Mods ? CurseLoader(v, loader) : "")}&searchFilter={q}&sortField={(q == "" ? 6 : 2)}&sortOrder=desc&pageSize={PageSize}&index={offset}"))["data"]!.AsArray();
        return [.. data.Select(h => new Hit(source, "" + h!["id"], (string)h["name"]!, (string?)h["summary"] ?? "", (long)(double)h["downloadCount"]!, (string?)h["logo"]?["thumbnailUrl"], (string?)h["links"]?["websiteUrl"] ?? "https://www.curseforge.com/minecraft/mc-mods", (bool?)h["allowModDistribution"] == false))];
    }

    /// <summary>Neueste Datei für genau diese Minecraft-Version und diesen Loader: Release vor Beta, Alpha nur auf Wunsch.</summary>
    async Task<Mod?> Latest(Source source, string project, McVersion v, Loader loader, bool alpha) => (await Files(source, project, v, loader, alpha)).FirstOrDefault();

    /// <summary>Alle passenden Dateien, die beste zuerst.</summary>
    async Task<List<Mod>> Files(Source source, string project, McVersion v, Loader loader, bool alpha = true, Art art = Art.Mods)
    {
        IEnumerable<JsonNode> Sorted(IEnumerable<JsonNode?> newestFirst, Func<JsonNode, int> kind) => newestFirst.Select(f => f!).Where(f => alpha || kind(f) < 3).OrderBy(kind);
        if (source == Source.NoRisk) return [];
        if (source == Source.Modrinth)
        {
            var all = (await Json($"{Modrinth}/project/{project}/version?include_changelog=false{(art == Art.Mods ? $"&loaders=[\"{ModrinthLoader(loader)}\"]" : "")}&game_versions=[\"{Uri.EscapeDataString(v.Id)}\"]")).AsArray();
            return [.. Sorted(all, f => (string)f["version_type"]! switch { "release" => 1, "beta" => 2, _ => 3 }).Select(FromModrinth)];
        }
        var files = (await Curse($"/v1/mods/{project}/files?gameVersion={Uri.EscapeDataString(v.Id)}{(art == Art.Mods ? CurseLoader(v, loader) : "")}&pageSize=50"))["data"]!.AsArray().OrderByDescending(f => (DateTime)f!["fileDate"]!);
        return [.. Sorted(files, f => (int)f["releaseType"]!).Select(y => FromCurse(y, project))];
    }

    static Mod FromCurse(JsonNode y, string project) => new(Source.CurseForge, project, "" + y["id"], (string)y["fileName"]!, (string?)y["downloadUrl"], (string?)y["hashes"]!.AsArray().FirstOrDefault(h => (int)h!["algo"]! == 1)?["value"] ?? "", false)
    {
        Datum = (DateTime)y["fileDate"]!,
        Needs = [.. y["dependencies"]!.AsArray().Where(d => (int)d!["relationType"]! == 3).Select(d => ((string?)("" + d!["modId"]), (string?)null))],
        Conflicts = [.. y["dependencies"]!.AsArray().Where(d => (int)d!["relationType"]! == 5).Select(d => "" + d!["modId"])],
    };

    static Mod FromModrinth(JsonNode x)
    {
        var file = x["files"]!.AsArray().FirstOrDefault(f => (bool)f!["primary"]!) ?? x["files"]![0]!;
        var deps = x["dependencies"]!.AsArray();
        return new Mod(Source.Modrinth, (string)x["project_id"]!, (string)x["id"]!, (string)file["filename"]!, (string)file["url"]!, (string)file["hashes"]!["sha1"]!, false)
        {
            Datum = (DateTime)x["date_published"]!,
            Needs = [.. deps.Where(d => (string)d!["dependency_type"]! == "required" && (d["project_id"] ?? d["version_id"]) != null).Select(d => ((string?)d!["project_id"], (string?)d["version_id"]))],
            Conflicts = [.. deps.Where(d => (string)d!["dependency_type"]! == "incompatible" && d["version_id"] == null && d["project_id"] != null).Select(d => (string)d!["project_id"]!)],
        };
    }

    // ---- CurseForge-Schlüssel, mit dem Windows-Konto verschlüsselt ----

    string KeyFile => Path.Combine(data, "curseforge.key");
    public bool HasCurseKey => CurseForge != CurseForgeApi || File.Exists(KeyFile);

    public void SaveCurseKey(string key) => Verschlüssele(KeyFile, key.Trim());

    static bool VonCurse(Uri u) => u.Scheme == "https" && u.Host.EndsWith(".forgecdn.net") || CurseForge != CurseForgeApi && u.AbsoluteUri.StartsWith(CurseForge + "/");

    /// <summary>Holt eine Datei. CurseForge will den Schlüssel laut Ankündigung vom Juni 2026 auch dafür (Ende 2026 geht es noch ohne), andere Server bekommen ihn nicht.</summary>
    async Task<HttpResponseMessage> Hole(string url, HttpCompletionOption wann = HttpCompletionOption.ResponseContentRead)
    {
        using var r = new HttpRequestMessage(HttpMethod.Get, url);
        if (VonCurse(r.RequestUri!)) return await MitSchlüssel(r, wann);
        var a = await Http.SendAsync(r, wann, Ab);
        return a.EnsureSuccessStatusCode();
    }

    async Task<HttpResponseMessage> MitSchlüssel(HttpRequestMessage r, HttpCompletionOption wann = HttpCompletionOption.ResponseContentRead)
    {
        if (!HasCurseKey) throw new IOException(Ü("Für CurseForge fehlt noch der API-Schlüssel."));
        string key;
        try { key = CurseForge != CurseForgeApi ? "test" : Entschlüssele(KeyFile); }
        catch (CryptographicException) { throw new IOException(Ü("Der gespeicherte CurseForge-Schlüssel ist nicht lesbar. Bitte gib ihn neu ein.")); } // anderes Windows-Konto
        if (!r.Headers.TryAddWithoutValidation("x-api-key", key)) throw new IOException(Ü("Der CurseForge-Schlüssel enthält ungültige Zeichen."));
        var a = await Http.SendAsync(r, wann, Ab);
        if (a.StatusCode is HttpStatusCode.Forbidden or HttpStatusCode.Unauthorized) throw new IOException(Ü("CurseForge hat den Schlüssel abgelehnt. Bitte gib ihn neu ein."));
        return a.EnsureSuccessStatusCode();
    }

    async Task<JsonNode> Curse(string path, JsonNode? frage = null)
    {
        using var r = new HttpRequestMessage(frage == null ? HttpMethod.Get : HttpMethod.Post, CurseForge + path);
        if (frage != null) r.Content = new StringContent(frage.ToJsonString(), Encoding.UTF8, "application/json");
        using var a = await MitSchlüssel(r);
        return JsonNode.Parse(await a.Content.ReadAsStringAsync())!;
    }
}
