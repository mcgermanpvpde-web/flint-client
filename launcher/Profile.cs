using System.IO;
using System.IO.Compression;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;
using Microsoft.VisualBasic.FileIO;

namespace FlintClient;

/// <summary>Ein Profil mit eigenen Mods, Welten und Einstellungen. Id ist der Ordnername und ändert sich nie, denn darin liegen die Welten. Bild ist der Name einer Blocktextur.
/// LoaderVersion leer = immer die neueste. Ram in GB, 0 = automatisch. Flint: mit Performance-Mods und Menü. Paket: kommt aus einem Modpack oder anderen Launcher, dann bleiben dessen Mods, wie sie sind, und Flint legt nur dazu, was fehlt.</summary>
public sealed record Profil(string Id, string Name, McVersion V, Loader Loader, string Gruppe, string Bild, string LoaderVersion = "", int Ram = 0, bool Flint = true, bool Paket = false);

/// <summary>Was es im Browser gibt und in welchem Ordner es landet</summary>
public enum Art { Mods, Resourcepacks, Shaderpacks, Modpacks }

/// <summary>Ein Eintrag auf der Profilseite: Mod, Paket, Welt, Screenshot oder Protokoll. An ist null, wenn es nichts zum Umschalten gibt. Bild: Dateiinhalt oder Pfad.</summary>
public sealed record Inhalt(string Pfad, string Name, string Zusatz, object? Bild, bool? An, Mod? Mod, bool Ersetzt = false);

public sealed partial class Core
{
    /// <summary>Hängt an ausgeschalteten Dateien, Minecraft übersieht sie dann.</summary>
    public const string Aus = ".disabled";

    /// <summary>Auswahl für das Profilbild, der erste Block ist der Standard.</summary>
    public static readonly string[] Blöcke = "grass_block_side grass_block_snow stone bricks bookshelf crafting_table_front tnt_side diamond_ore redstone_block gold_block emerald_block amethyst_block obsidian netherrack glowstone carved_pumpkin honeycomb_block cherry_planks".Split(' ');

    // ---- Anlegen, kopieren, löschen ----

    /// <summary>Das Profil, das es ohne eigenes Zutun für eine Version gibt. Der Ordnername ist derselbe wie früher, als es je Version nur eines gab.</summary>
    public static Profil Standard(McVersion v, Loader l) => new(v.Key(l), $"Minecraft {v.Id}{(l == v.Loaders[0] ? "" : " " + l)}", v, l, "", Blöcke[0]);

    string ProfilDatei(string id) => Path.Combine(InstanceDir(id), "flint-profil.json");

    public List<Profil> Profile(List<McVersion> versionen)
    {
        var ordner = Path.Combine(data, "instances"); var liste = new List<Profil>();
        foreach (var id in Directory.Exists(ordner) ? Directory.GetDirectories(ordner).Select(d => Path.GetFileName(d)!) : [])
            try
            {
                OhneNrcMini(id); LanBleibtLan(id);
                if (File.Exists(ProfilDatei(id)))
                {
                    var j = JsonNode.Parse(File.ReadAllText(ProfilDatei(id)))!;
                    if (versionen.Find(v => v.Id == (string?)j["version"]) is { } v) liste.Add(new(id, (string)j["name"]!, v, Enum.Parse<Loader>((string)j["loader"]!), (string?)j["gruppe"] ?? "", (string?)j["bild"] ?? Blöcke[0], (string?)j["loaderVersion"] ?? "", (int?)j["ram"] ?? 0, (bool?)j["flint"] ?? true, (bool?)j["paket"] ?? false));
                }
                else if (Installed(id) && versionen.SelectMany(v => v.Loaders.Select(l => (V: v, L: l))).FirstOrDefault(x => x.V.Key(x.L) == id) is { V: not null } alt) liste.Add(Standard(alt.V, alt.L));
            }
            catch (Exception e) when (e is JsonException or InvalidOperationException or ArgumentException or IOException) { } // von Hand kaputtbearbeitet: auslassen statt gar nicht zu starten
        return liste;
    }

    public void Save(Profil p) => WriteAtomic(ProfilDatei(p.Id), new JsonObject { ["name"] = p.Name, ["version"] = p.V.Id, ["loader"] = "" + p.Loader, ["gruppe"] = p.Gruppe, ["bild"] = p.Bild, ["loaderVersion"] = p.LoaderVersion, ["ram"] = p.Ram, ["flint"] = p.Flint, ["paket"] = p.Paket }.ToJsonString(Pretty));

    /// <summary>Freier Ordnername zu einem beliebigen Profilnamen, ohne Umlaute und Leerzeichen, weil er auch in den Java-Argumenten steht.</summary>
    public string NeueId(string name)
    {
        var s = Regex.Replace(Regex.Replace(name.Replace("ß", "ss").Normalize(NormalizationForm.FormD), @"\p{Mn}", ""), "[^A-Za-z0-9.]+", "-").ToLowerInvariant();
        s = (s.Length > 40 ? s[..40] : s).Trim('-', '.');
        if (s == "" || Regex.IsMatch(s, @"^(con|prn|aux|nul|com\d|lpt\d)(\.|$)")) s = ("profil-" + s).TrimEnd('-'); // solche Namen verbietet Windows
        var id = s;
        for (var n = 2; Directory.Exists(InstanceDir(id)); n++) id = $"{s}-{n}";
        return id;
    }

    public async Task<Profil> Copy(Profil p, IProgress<string> log)
    {
        var neu = p with { Name = p.Name + " Kopie", Id = NeueId(p.Name + " Kopie") };
        string von = InstanceDir(p.Id), nach = InstanceDir(neu.Id);
        try { await Kopiere(von, nach, log); Save(neu); }
        catch { if (Directory.Exists(nach)) Directory.Delete(nach, true); throw; } // die halbe Kopie, nicht das Original
        return neu;
    }

    static Task Kopiere(string von, string nach, IProgress<string> log) => Task.Run(() =>
    {
        var alle = Directory.GetFiles(von, "*", System.IO.SearchOption.AllDirectories).Select(f => Path.GetRelativePath(von, f)).Where(f => !Regex.IsMatch(f, @"^(logs|crash-reports|flint-rueckgaengig)\\") && f is not (Spielzeit or LäuftDatei)).ToList();
        for (var i = 0; i < alle.Count; i++)
        {
            Ab.ThrowIfCancellationRequested(); if (i % 50 == 0) log.Report(Üf($"Kopiere Datei {i + 1} von {alle.Count} …"));
            Directory.CreateDirectory(Path.GetDirectoryName(Path.Combine(nach, alle[i]))!);
            File.Copy(Path.Combine(von, alle[i]), Path.Combine(nach, alle[i]), true);
        }
    });

    /// <summary>In den Papierkorb, denn im Profil liegen auch die Welten. Passt es dort nicht hinein, fragt Windows nach.</summary>
    public void Delete(Profil p)
    {
        if (Directory.Exists(InstanceDir(p.Id))) FileSystem.DeleteDirectory(InstanceDir(p.Id), UIOption.AllDialogs, RecycleOption.SendToRecycleBin);
        Vergiss(p.Id);
    }

    /// <summary>Nimmt ein Profil aus der Liste des offiziellen Launchers.</summary>
    void Vergiss(string id)
    {
        foreach (var f in LauncherFiles().Where(File.Exists))
            if (JsonNode.Parse(File.ReadAllText(f)) is JsonObject root && root["profiles"] is JsonObject alle && alle.Remove("flint-" + id)) WriteAtomic(f, root.ToJsonString(Pretty));
    }

    // ---- Statistik ----

    const string Spielzeit = "flint-spielzeit.txt";

    /// <summary>Die gespielten Sekunden schreibt Flint im Spiel mit, wann das zuletzt war, steht im Datum der Datei.</summary>
    public (DateTime? Zuletzt, TimeSpan Dauer) Gespielt(string id)
    {
        var f = Path.Combine(InstanceDir(id), Spielzeit); var log = Path.Combine(InstanceDir(id), "logs", "latest.log");
        try { if (File.Exists(f)) return (File.GetLastWriteTime(f), TimeSpan.FromSeconds(long.TryParse(File.ReadAllText(f), out var s) ? s : 0)); } catch (IOException) { } // das Spiel schreibt gerade
        return (File.Exists(log) ? File.GetLastWriteTime(log) : null, default);
    }

    public long Größe(string id) => Directory.Exists(InstanceDir(id)) ? new DirectoryInfo(InstanceDir(id)).EnumerateFiles("*", new EnumerationOptions { RecurseSubdirectories = true, IgnoreInaccessible = true }).Sum(f => f.Length) : 0;

    // ---- Inhalte ----

    /// <summary>Zerlegt „sodium-fabric-0.6.jar“ in Name und Version.</summary>
    static (string Name, string Version) Zerlege(string datei) { var m = Regex.Match(datei, @"^(.+?)(?:[-_+ ]((?:mc|v)?\d.*))?$"); return (m.Groups[1].Value, m.Groups[2].Value); }

    static string OhneEndung(string pfad) => Path.GetFileNameWithoutExtension(pfad.EndsWith(Aus) ? pfad[..^Aus.Length] : pfad);

    /// <summary>Alles, was in einem Bereich der Profilseite steht. Name, Version und Bild kommen aus den Dateien selbst, das geht auch ohne Netz.</summary>
    public List<Inhalt> Inhalte(Profil p, string bereich)
    {
        var dir = InstanceDir(p.Id);
        IEnumerable<string> Dateien(string ordner, params string[] endungen) => Directory.Exists(Path.Combine(dir, ordner)) ? Directory.GetFiles(Path.Combine(dir, ordner)).Where(f => endungen.Any(e => f.EndsWith(e, StringComparison.OrdinalIgnoreCase))) : [];
        IEnumerable<string> Ordner(string ordner, string kennzeichen) => Directory.Exists(Path.Combine(dir, ordner)) ? Directory.GetDirectories(Path.Combine(dir, ordner)).Where(d => File.Exists(Path.Combine(d, kennzeichen)) || Directory.Exists(Path.Combine(d, kennzeichen))) : [];
        IEnumerable<Inhalt> Pakete(string ordner, string kennzeichen, string zusatz) => Dateien(ordner, ".zip", ".zip" + Aus).Select(f => new Inhalt(f, OhneEndung(f), zusatz, AusZip(f, "pack.png"), !f.EndsWith(Aus), null))
            .Concat(Ordner(ordner, kennzeichen).Select(d => new Inhalt(d, Path.GetFileName(d), zusatz, Falls(Path.Combine(d, "pack.png")), null, null))).OrderBy(x => x.Name);
        IEnumerable<Inhalt> Neueste(IEnumerable<string> dateien, bool bild) => dateien.OrderByDescending(File.GetLastWriteTime).Take(60).Select(f => new Inhalt(f, bild ? File.GetLastWriteTime(f).ToString("d. MMMM yyyy", Sprache.Land) : Path.GetFileName(f), File.GetLastWriteTime(f).ToString(bild ? "HH:mm 'Uhr'" : "d. MMMM, HH:mm 'Uhr'", Sprache.Land), bild ? f : null, null, null));
        switch (bereich)
        {
            case "mods" or "flint":
                var liste = Mods(p.Id);
                return [.. Dateien("mods", ".jar", ".jar" + Aus).Select(f => (F: f, M: liste.Find(m => m.Datei.Equals(Path.GetFileName(f), StringComparison.OrdinalIgnoreCase)))).Where(x => x.M?.Preset == true == (bereich == "flint") || bereich == "flint" && p.Flint && !Unberührt(p)).AsParallel().Select(x =>
                {
                    Info i; try { using var s = File.OpenRead(x.F); i = Inspect(s, p.Loader, true); } catch (IOException) { i = new([], [], [], []); }
                    var (name, version) = Zerlege(OhneEndung(x.F));
                    if (bereich == "flint" && x.M?.Preset != true) return StattFlint(p, Kennungen(i, Path.GetFileName(x.F))) ? new Inhalt(x.F, i.Name ?? name, Ü("aus, du hast sie schon selbst"), i.Bild, null, null, true) : null;
                    return new Inhalt(x.F, i.Name ?? name, i.Has.FirstOrDefault().Version is { Length: > 0 } v && char.IsLetterOrDigit(v[0]) ? v : version, i.Bild, !x.F.EndsWith(Aus), x.M);
                }).OfType<Inhalt>().OrderBy(x => x.Ersetzt).ThenBy(x => x.Name, StringComparer.CurrentCultureIgnoreCase)];
            case "resourcepacks": return [.. Pakete(bereich, "pack.mcmeta", "")];
            case "shaderpacks": return [.. Pakete(bereich, "shaders", "")];
            case "datapacks": return [.. Ordner("saves", "level.dat").SelectMany(w => Pakete(Path.Combine("saves", Path.GetFileName(w), "datapacks"), "pack.mcmeta", "in " + Path.GetFileName(w)))];
            case "saves": return [.. Ordner(bereich, "level.dat").Select(d => (D: d, Z: File.GetLastWriteTime(Path.Combine(d, "level.dat")))).OrderByDescending(x => x.Z).Select(x => new Inhalt(x.D, Path.GetFileName(x.D), Ü("zuletzt am ") + x.Z.ToString("d. MMMM yyyy", Sprache.Land), Falls(Path.Combine(x.D, "icon.png")), null, null))
                .Concat(AlleSicherungen(p.Id).Select(f => (F: f, S: Sicherung(f)!.Value)).Select(x => new Inhalt(x.F, x.S.Welt, Üf($"Sicherung vom {x.S.Wann.ToString("d. MMM yyyy", Sprache.Land)}, aus {x.S.Version}"), null, null, null)))];
            case "screenshots": return [.. Neueste(Dateien(bereich, ".png"), true)];
            default: return [.. Neueste(Dateien("logs", ".log").Concat(Dateien("crash-reports", ".txt")), false)];
        }
    }


    static string? Falls(string datei) => File.Exists(datei) ? datei : null;

    static byte[]? AusZip(string datei, string name)
    {
        try { using var zip = ZipFile.OpenRead(datei); return zip.GetEntry(name) is { } e ? Lies(e) : null; } catch (Exception e) when (e is IOException or InvalidDataException) { return null; }
    }

    static byte[] Lies(ZipArchiveEntry e) { var m = new MemoryStream(); using var s = e.Open(); s.CopyTo(m); return m.ToArray(); }

    /// <summary>Schaltet eine Mod- oder Paketdatei ein oder aus. Liefert einen Hinweis, wenn das Spiel so nicht starten würde.</summary>
    public string Schalte(Profil p, Inhalt x, bool an)
    {
        var neu = an ? x.Pfad[..^Aus.Length] : x.Pfad + Aus;
        try { File.Move(x.Pfad, neu); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { throw new IOException(Ü("Die Datei ist in Benutzung. Schließe zuerst das Spiel."), e); }
        if (x.Mod is { } m) WriteAtomic(ModList(p.Id), JsonSerializer.Serialize(Mods(p.Id).Select(o => o.Key == m.Key ? o with { Aus = !an } : o), Pretty));
        return Path.GetFileName(Path.GetDirectoryName(neu)) == "mods" ? Fehlt(p) : "";
    }

    /// <summary>Nennt den ersten eingeschalteten Mod, dem ein anderer fehlt.</summary>
    string Fehlt(Profil p)
    {
        var alle = Directory.GetFiles(Path.Combine(InstanceDir(p.Id), "mods"), "*.jar").Select(f => { using var s = File.OpenRead(f); return Inspect(s, p.Loader); }).ToList();
        var da = alle.SelectMany(i => i.Has).Select(h => h.Id).ToHashSet();
        foreach (var i in alle) foreach (var (id, _) in i.Needs) if (!BuiltIn.Contains(id) && !da.Contains(id)) return Üf($"Achtung: „{i.Name ?? i.Ids.First()}“ braucht „{id}“. Schalte beide aus oder beide ein, sonst startet das Spiel nicht.");
        return "";
    }

    /// <summary>Entfernt ein Paket oder einen selbst hineingelegten Mod.</summary>
    public static void Wirf(Inhalt x)
    {
        if (Directory.Exists(x.Pfad)) FileSystem.DeleteDirectory(x.Pfad, UIOption.AllDialogs, RecycleOption.SendToRecycleBin); else FileSystem.DeleteFile(x.Pfad, UIOption.AllDialogs, RecycleOption.SendToRecycleBin);
    }

    // ---- Texturen und Shader aus dem Browser ----

    string PaketListe(string id) => Path.Combine(InstanceDir(id), "flint-pakete.txt");

    /// <summary>Welche Treffer schon da sind. Pakete ändern am Spielstart nichts, deshalb reicht ihnen eine einfache Liste.</summary>
    public HashSet<(Source, string)> Vorhanden(Profil p, Art art)
    {
        if (art == Art.Mods) return [.. Mods(p.Id).Select(m => m.Key)];
        var ordner = Path.Combine(InstanceDir(p.Id), ("" + art).ToLowerInvariant());
        return [.. (File.Exists(PaketListe(p.Id)) ? File.ReadAllLines(PaketListe(p.Id)) : []).Select(z => z.Split('|', 3)).Where(z => z.Length == 3 && (File.Exists(Path.Combine(ordner, z[2])) || File.Exists(Path.Combine(ordner, z[2] + Aus)))).Select(z => (Enum.Parse<Source>(z[0]), z[1]))];
    }

    public async Task AddPack(Profil p, Art art, Source source, string project, IProgress<string> log)
    {
        log.Report(Ü("Suche die passende Datei …"));
        var m = (await Files(source, project, p.V, p.Loader, true, art)).FirstOrDefault() ?? throw new IOException(Üf($"Für {p.V.Id} gibt es davon keine Datei."));
        var ordner = Path.Combine(InstanceDir(p.Id), ("" + art).ToLowerInvariant()); var ziel = Path.Combine(ordner, SafeName(m.File, ".zip"));
        Directory.CreateDirectory(ordner);
        log.Report(Üf($"Lade {m.File} …"));
        await Download(Adresse(m), ziel, m.Sha1);
        File.AppendAllLines(PaketListe(p.Id), [$"{source}|{project}|{m.File}"]);
    }
}
