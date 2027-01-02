using System.IO;
using System.IO.Compression;
using System.Text.RegularExpressions;
using System.Windows;

namespace FlintClient;

/// <summary>Kopien der Welten, bevor sich die Minecraft-Version eines Profils ändert. Sie liegen als Zip in „backups“, so wie die von Minecraft selbst, und heißen am Ende „-Flint-1.21.11.zip“.</summary>
public sealed partial class Core
{
    const int Behalten = 3;
    static readonly Regex Sicherungsname = new(@"^(\d{4}-\d\d-\d\d_\d\d-\d\d-\d\d)_(.+)-Flint-([^-][\w.-]*)\.zip$");

    string Sicherungen(string id) => Path.Combine(InstanceDir(id), "backups");

    /// <summary>Welt, Zeitpunkt und Version aus dem Namen einer Sicherung, null = keine von Flint</summary>
    public static (string Welt, DateTime Wann, string Version)? Sicherung(string datei) =>
        Sicherungsname.Match(Path.GetFileName(datei)) is { Success: true } m && DateTime.TryParseExact(m.Groups[1].Value, "yyyy-MM-dd_HH-mm-ss", null, default, out var wann) ? (m.Groups[2].Value, wann, m.Groups[3].Value) : null;

    public List<string> AlleSicherungen(string id) => Directory.Exists(Sicherungen(id)) ? [.. Directory.GetFiles(Sicherungen(id), "*.zip").Where(f => Sicherung(f) != null).OrderByDescending(Path.GetFileName, StringComparer.Ordinal)] : [];

    /// <summary>Packt jede Welt des Profils ein. Klappt das nicht, etwa weil die Platte voll ist, kommt eine Ausnahme, und die Version bleibt, wie sie ist.</summary>
    public Task SichereWelten(Profil p, IProgress<string> log) => Task.Run(() =>
    {
        if (Läuft(p.Id)) throw new IOException(Ü("In diesem Profil läuft noch ein Spiel. Schließe es zuerst."));
        var saves = Path.Combine(InstanceDir(p.Id), "saves"); if (!Directory.Exists(saves)) return;
        var ziel = Sicherungen(p.Id); Directory.CreateDirectory(ziel); foreach (var rest in Directory.GetFiles(ziel, "*.zip.tmp")) File.Delete(rest); // von einem Abbruch mittendrin
        foreach (var welt in Directory.GetDirectories(saves).Where(w => File.Exists(Path.Combine(w, "level.dat"))))
        {
            var name = Path.GetFileName(welt); var dateien = new DirectoryInfo(welt).GetFiles("*", System.IO.SearchOption.AllDirectories).Where(f => f.Name != "session.lock").ToList();
            var alte = AlleSicherungen(p.Id).Where(f => Sicherung(f)!.Value.Welt == name).ToList();
            if (alte.FirstOrDefault() is { } letzte && Sicherung(letzte)!.Value.Version == p.V.Id && dateien.All(f => f.LastWriteTime < Sicherung(letzte)!.Value.Wann)) continue; // seitdem nicht mehr gespielt
            long ganz = dateien.Sum(f => f.Length), da = 0, gemeldet = 0;
            if (new DriveInfo(Path.GetPathRoot(Path.GetFullPath(ziel))!).AvailableFreeSpace < ganz + (200L << 20)) throw new IOException(Üf($"Für die Sicherung der Welt „{name}“ ist auf der Festplatte nicht genug Platz. Die Version bleibt deshalb, wie sie ist."));
            var datei = Path.Combine(ziel, $"{DateTime.Now:yyyy-MM-dd_HH-mm-ss}_{name}-Flint-{p.V.Id}.zip");
            try
            {
                using (var zip = ZipFile.Open(datei + ".tmp", ZipArchiveMode.Create))
                    foreach (var f in dateien)
                    {
                        Ab.ThrowIfCancellationRequested();
                        var e = zip.CreateEntry(name + "/" + Path.GetRelativePath(welt, f.FullName).Replace('\\', '/'), CompressionLevel.Fastest); if (f.LastWriteTime.Year is >= 1980 and < 2108) e.LastWriteTime = f.LastWriteTime;
                        using var von = new FileStream(f.FullName, FileMode.Open, FileAccess.Read, FileShare.ReadWrite); using var nach = e.Open(); von.CopyTo(nach);
                        if ((da += f.Length) - gemeldet > 8_000_000) { gemeldet = da; log.Report(Üf($"Sichere die Welt „{name}“: {da >> 20} von {ganz >> 20} MB")); }
                    }
                File.Move(datei + ".tmp", datei);
            }
            catch { File.Delete(datei + ".tmp"); throw; }
            foreach (var zuviel in alte.Skip(Behalten - 1)) File.Delete(zuviel);
        }
    });

    /// <summary>Holt eine Sicherung als neue Welt zurück, neben der jetzigen. Liefert den Namen ihres Ordners.</summary>
    public Task<string> HoleWelt(Profil p, string datei, IProgress<string> log) => Task.Run(() =>
    {
        var (welt, wann, _) = Sicherung(datei)!.Value; var saves = Path.Combine(InstanceDir(p.Id), "saves"); var temp = Path.Combine(InstanceDir(p.Id), "flint-welt.tmp");
        if (Directory.Exists(temp)) Directory.Delete(temp, true);
        try
        {
            log.Report(Üf($"Hole die Welt „{welt}“ zurück …")); ZipFile.ExtractToDirectory(datei, temp); // lässt keine Pfade nach draußen zu
            var innen = Path.Combine(temp, welt); if (!File.Exists(Path.Combine(innen, "level.dat"))) throw new InvalidDataException(Ü("In dieser Sicherung steckt keine Welt."));
            var basis = $"{welt} {wann:yyyy-MM-dd}"; var name = basis; for (var n = 2; Directory.Exists(Path.Combine(saves, name)); n++) name = $"{basis} ({n})";
            Directory.CreateDirectory(saves); Directory.Move(innen, Path.Combine(saves, name)); return name;
        }
        finally { if (Directory.Exists(temp)) Directory.Delete(temp, true); }
    });

    /// <summary>Für --selbsttest: sichern, nicht doppelt sichern, aufräumen, zurückholen</summary>
    internal IEnumerable<string> PrüfeSicherung(McVersion v)
    {
        var p = new Profil("welten", "W", v, Loader.Fabric, "", "stone"); var welt = Path.Combine(InstanceDir(p.Id), "saves", "Neue Welt-1"); var log = new Progress<string>();
        Directory.CreateDirectory(Path.Combine(welt, "region")); Directory.CreateDirectory(Path.Combine(InstanceDir(p.Id), "saves", "keine")); Directory.CreateDirectory(Sicherungen(p.Id));
        File.WriteAllText(Path.Combine(welt, "level.dat"), "eins"); File.WriteAllText(Path.Combine(welt, "region", "r.0.0.mca"), "zwei"); File.WriteAllText(Path.Combine(welt, "session.lock"), "x");
        foreach (var f in Directory.GetFiles(welt, "*", System.IO.SearchOption.AllDirectories)) File.SetLastWriteTime(f, DateTime.Now.AddMinutes(-5));
        File.WriteAllText(Path.Combine(Sicherungen(p.Id), "2026-01-01_10-00-00_Neue Welt-1.zip"), "von Minecraft"); foreach (var n in new[] { 1, 2, 3 }) File.WriteAllText(Path.Combine(Sicherungen(p.Id), $"2026-01-0{n}_10-00-00_Neue Welt-1-Flint-1.20.zip"), "");
        SichereWelten(p, log).GetAwaiter().GetResult(); SichereWelten(p, log).GetAwaiter().GetResult();
        var alle = AlleSicherungen(p.Id);
        if (alle.Count != Behalten || Directory.GetFiles(Sicherungen(p.Id)).Length != Behalten + 1 || Sicherung(alle[0]) is not { Welt: "Neue Welt-1" } s || s.Version != v.Id) { yield return "Sicherung: " + string.Join(' ', Directory.GetFiles(Sicherungen(p.Id)).Select(Path.GetFileName)); yield break; }
        File.WriteAllText(Path.Combine(welt, "level.dat"), "kaputt"); var neu = Path.Combine(InstanceDir(p.Id), "saves", HoleWelt(p, alle[0], log).GetAwaiter().GetResult());
        if (neu == welt || File.ReadAllText(Path.Combine(neu, "level.dat")) != "eins" || File.ReadAllText(Path.Combine(neu, "region", "r.0.0.mca")) != "zwei" || File.Exists(Path.Combine(neu, "session.lock")) || File.ReadAllText(Path.Combine(welt, "level.dat")) != "kaputt") yield return "Sicherung zurückholen";
        static async Task Weg(Core c, Profil p, IProgress<string> log) { using var a = new CancellationTokenSource(); a.Cancel(); Ab = a.Token; await c.SichereWelten(p, log); }
        File.WriteAllText(Path.Combine(welt, "level.dat"), "drei"); File.SetLastWriteTime(Path.Combine(welt, "level.dat"), DateTime.Now.AddMinutes(5)); var ab = false; try { Weg(this, p, log).GetAwaiter().GetResult(); } catch (OperationCanceledException) { ab = true; }
        if (!ab || Directory.GetFiles(Sicherungen(p.Id), "*.tmp").Length > 0 || !AlleSicherungen(p.Id).SequenceEqual(alle)) yield return "Sicherung abbrechen";
    }
}

public partial class Hauptfenster
{
    void WeltZurückholen(Profil p, string datei)
    {
        var (welt, wann, version) = Core.Sicherung(datei)!.Value;
        Frage(Ü("Welt zurückholen?"), Üf($"Die Sicherung vom {wann.ToString("d. MMMM yyyy, HH:mm", Sprache.Land)} Uhr kommt als neue Welt dazu. „{welt}“ bleibt, wie sie jetzt ist. Die Sicherung stammt aus Minecraft {version}: Öffne sie mit dieser oder einer neueren Version."), Ü("Zurückholen"), async () =>
        {
            var name = ""; if (await Arbeite(async () => name = await core.HoleWelt(p, datei, Fortschritt))) Meldung.Text = Üf($"Die Welt liegt jetzt im Ordner „{name}“. Im Spiel heißt sie wie vorher, darunter steht dieser Ordner.");
        });
    }
}
