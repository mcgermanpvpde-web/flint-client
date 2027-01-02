using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using Microsoft.Win32;

namespace FlintClient;

/// <summary>Installiert Flint für den angemeldeten Nutzer, ohne Administratorrechte. Dieselbe exe heißt dafür FlintSetup.exe. Profile und Welten liegen woanders (Program.Data), die fasst hier nichts an.</summary>
/// <param name="Schlüssel">unter HKEY_CURRENT_USER, daraus baut Windows die Liste „Apps und Features“</param>
public sealed record Einrichtung(string Desktop, string Startmenü, string Schlüssel)
{
    public static readonly Einrichtung Windows = new(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Environment.GetFolderPath(Environment.SpecialFolder.Programs), @"Software\Microsoft\Windows\CurrentVersion\Uninstall\FlintClient");
    public static readonly string Vorschlag = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "Flint Client");
    const string Name = "FlintClient.exe", Link = "Flint Client.lnk";

    public static bool Gemeint(string exe) => Path.GetFileName(exe).Contains("setup", StringComparison.OrdinalIgnoreCase);

    /// <summary>Wo Flint schon installiert ist, null = nirgends</summary>
    public string? Ort() { using var k = Registry.CurrentUser.OpenSubKey(Schlüssel); return k?.GetValue("InstallLocation") is string o && File.Exists(Path.Combine(o, Name)) ? o : null; }

    /// <summary>Ein gewählter Ordner, in dem schon etwas anderes liegt, bekommt einen Unterordner.</summary>
    public static string Ordner(string gewählt) => !Directory.Exists(gewählt) || File.Exists(Path.Combine(gewählt, Name)) || !Directory.EnumerateFileSystemEntries(gewählt).Any() ? gewählt : Path.Combine(gewählt, "Flint Client");

    /// <summary>Liefert die installierte exe. Eine ältere darf dabei laufen.</summary>
    public string Installiere(string quelle, string ordner, bool desktop, bool startmenü)
    {
        var exe = Path.Combine(ordner, Name);
        Directory.CreateDirectory(ordner);
        if (!Path.GetFullPath(quelle).Equals(Path.GetFullPath(exe), StringComparison.OrdinalIgnoreCase))
        {
            using (var von = File.OpenRead(quelle)) using (var nach = File.Create(exe + ".tmp")) von.CopyTo(nach);
            if (File.Exists(exe)) File.Move(exe, exe + ".alt", true); // eine laufende exe lässt sich umbenennen, aber nicht überschreiben
            try { File.Move(exe + ".tmp", exe); } catch { if (File.Exists(exe + ".alt")) File.Move(exe + ".alt", exe, true); throw; }
            Weg(exe + ".alt"); Weg(exe + ".neu");
        }
        foreach (var (an, wo) in new[] { (desktop, Desktop), (startmenü, Startmenü) })
            if (an) { Directory.CreateDirectory(wo); Verknüpfe(Path.Combine(wo, Link), exe); } else Weg(Path.Combine(wo, Link));
        using var k = Registry.CurrentUser.CreateSubKey(Schlüssel);
        foreach (var (n, w) in new (string, object)[]
        {
            ("DisplayName", "Flint Client"), ("DisplayIcon", exe), ("Publisher", "germanpvp.de"), ("URLInfoAbout", "https://germanpvp.de/flint/"), ("InstallLocation", ordner), ("DisplayVersion", Core.Fassung.ToString(3)),
            ("UninstallString", $"\"{exe}\" --entfernen"), ("EstimatedSize", (int)(new FileInfo(exe).Length / 1024)), ("NoModify", 1), ("NoRepair", 1),
        }) k.SetValue(n, w);
        return exe;
    }

    /// <summary>Flint aktualisiert sich selbst, in der Liste von Windows soll trotzdem die richtige Nummer stehen.</summary>
    public void Merke(string exe)
    {
        try { if (Ort() is { } o && Path.GetFullPath(Path.Combine(o, Name)).Equals(exe, StringComparison.OrdinalIgnoreCase)) { using var k = Registry.CurrentUser.OpenSubKey(Schlüssel, true); k!.SetValue("DisplayVersion", Core.Fassung.ToString(3)); } }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or System.Security.SecurityException) { }
    }

    /// <summary>Entfernt Programm, Verknüpfungen und den Eintrag in Windows. Was sonst noch im Ordner liegt, bleibt.</summary>
    public void Entferne(string ordner)
    {
        var exe = Path.Combine(ordner, Name);
        foreach (var wo in new[] { Desktop, Startmenü }) if (Ziel(Path.Combine(wo, Link))?.Equals(exe, StringComparison.OrdinalIgnoreCase) == true) Weg(Path.Combine(wo, Link));
        foreach (var endung in new[] { ".neu", ".tmp", ".alt" }) Weg(exe + endung);
        if (!Selbst(exe)) { File.Delete(exe); if (Directory.Exists(ordner) && !Directory.EnumerateFileSystemEntries(ordner).Any()) Directory.Delete(ordner); }
        Registry.CurrentUser.DeleteSubKeyTree(Schlüssel, false);
    }

    static bool Selbst(string exe) => exe.Equals(Environment.ProcessPath, StringComparison.OrdinalIgnoreCase);

    /// <summary>Läuft Flint noch einmal aus diesem Ordner?</summary>
    public static bool Läuft(string ordner) => Process.GetProcessesByName(Path.GetFileNameWithoutExtension(Name)).Any(p =>
    {
        using (p) try { return p.Id != Environment.ProcessId && Path.Combine(ordner, Name).Equals(p.MainModule?.FileName, StringComparison.OrdinalIgnoreCase); } catch (Exception e) when (e is System.ComponentModel.Win32Exception or InvalidOperationException) { return false; }
    });

    /// <summary>Sich selbst kann kein Programm löschen, das macht Windows, sobald dieses hier zu ist. Die Pfade stehen in Variablen, damit Sonderzeichen darin nichts auslösen.</summary>
    public static void LöscheMich(string ordner)
    {
        if (!Selbst(Path.Combine(ordner, Name))) return;
        var cmd = new ProcessStartInfo(Path.Combine(Environment.SystemDirectory, "cmd.exe"), "/d /s /c \"for /l %i in (1,1,20) do if exist \"%FLINTEXE%\" (ping -n 2 127.0.0.1 >nul & del /f /q \"%FLINTEXE%\" 2>nul & rmdir \"%FLINTORDNER%\" 2>nul)\"") { CreateNoWindow = true, UseShellExecute = false, WorkingDirectory = Path.GetTempPath() };
        cmd.Environment["FLINTEXE"] = Path.Combine(ordner, Name); cmd.Environment["FLINTORDNER"] = ordner; Process.Start(cmd)?.Dispose();
    }

    static void Weg(string datei) { try { File.Delete(datei); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } } // läuft noch oder gibt es nicht

    // ---- Verknüpfungen ----

    static void Verknüpfe(string link, string exe)
    {
        var l = (IShellLinkW)new ShellLink(); l.SetPath(exe); l.SetWorkingDirectory(Path.GetDirectoryName(exe)!); l.SetIconLocation(exe, 0); l.SetDescription("Flint Client");
        ((System.Runtime.InteropServices.ComTypes.IPersistFile)l).Save(link, true);
    }

    /// <summary>Wohin eine Verknüpfung zeigt. Eine selbst angelegte zu einer anderen Flint-Datei soll beim Entfernen bleiben.</summary>
    public static string? Ziel(string link)
    {
        if (!File.Exists(link)) return null;
        try { var l = (IShellLinkW)new ShellLink(); ((System.Runtime.InteropServices.ComTypes.IPersistFile)l).Load(link, 0); var s = new char[1024]; l.GetPath(s, s.Length, 0, 4); return new string(s).Split('\0')[0]; } catch (COMException) { return null; } // 4: der Pfad, wie er darin steht
    }

    [ComImport, Guid("00021401-0000-0000-C000-000000000046")] class ShellLink { }
    [ComImport, InterfaceType(ComInterfaceType.InterfaceIsIUnknown), Guid("000214F9-0000-0000-C000-000000000046")]
    interface IShellLinkW
    {
        void GetPath([Out, MarshalAs(UnmanagedType.LPArray, SizeParamIndex = 1)] char[] file, int max, nint data, uint flags);
        void GetIDList(out nint list); void SetIDList(nint list);
        void GetDescription(nint name, int max); void SetDescription([MarshalAs(UnmanagedType.LPWStr)] string name);
        void GetWorkingDirectory(nint dir, int max); void SetWorkingDirectory([MarshalAs(UnmanagedType.LPWStr)] string dir);
        void GetArguments(nint args, int max); void SetArguments([MarshalAs(UnmanagedType.LPWStr)] string args);
        void GetHotkey(out short key); void SetHotkey(short key); void GetShowCmd(out int cmd); void SetShowCmd(int cmd);
        void GetIconLocation(nint path, int max, out int icon); void SetIconLocation([MarshalAs(UnmanagedType.LPWStr)] string path, int icon);
        void SetRelativePath([MarshalAs(UnmanagedType.LPWStr)] string path, uint reserved); void Resolve(nint window, uint flags); void SetPath([MarshalAs(UnmanagedType.LPWStr)] string file);
    }

    // ---- Selbsttest ----

    /// <summary>Alles in einem Wegwerf-Ordner und unter einem eigenen Schlüssel, am PC ändert sich nichts.</summary>
    internal static IEnumerable<string> Prüfe()
    {
        var w = Directory.CreateTempSubdirectory("flint-einrichtung & é").FullName; var wurzel = "FlintClient-Test-" + Guid.NewGuid().ToString("N");
        var e = new Einrichtung(Path.Combine(w, "Desktop"), Path.Combine(w, "Start"), @"Software\" + wurzel); var ordner = Path.Combine(w, "Programme", "Flint Client");
        string S(string n) => Path.Combine(ordner, n); string D = Path.Combine(w, "Desktop", Link), M = Path.Combine(w, "Start", Link); object? R(string n) { using var k = Registry.CurrentUser.OpenSubKey(e.Schlüssel); return k?.GetValue(n); }
        try
        {
            if (!Gemeint(@"C:\x\FlintSetup (1).exe") || Gemeint(@"C:\setup\FlintClient.exe")) yield return "Name der Setup-Datei";
            var q = Path.Combine(w, "FlintSetup.exe"); File.WriteAllText(q, "eins");
            if (e.Ort() != null) yield return "schon installiert";
            var exe = e.Installiere(q, ordner, true, true);
            if (exe != S(Name) || File.ReadAllText(exe) != "eins" || e.Ort() != ordner || Ziel(D) != exe || Ziel(M) != exe || (string?)R("UninstallString") != $"\"{exe}\" --entfernen") yield return $"Installieren: {Ziel(D)}, {R("UninstallString")}";
            if (Ordner(w) != Path.Combine(w, "Flint Client") || Ordner(ordner) != ordner || Ordner(S("neu")) != S("neu")) yield return "Ordnerwahl";
            File.WriteAllText(q, "zwei"); File.WriteAllText(S(Name + ".neu"), "x");
            using (File.Open(exe, FileMode.Open, FileAccess.Read, FileShare.Read | FileShare.Delete)) e.Installiere(q, ordner, false, true); // wie bei laufendem Programm
            if (File.ReadAllText(exe) != "zwei" || File.Exists(D) || !File.Exists(M) || File.Exists(S(Name + ".neu"))) yield return "Drüber installieren";
            e.Installiere(exe, ordner, true, true); if (File.ReadAllText(exe) != "zwei") yield return "Aus dem eigenen Ordner";
            File.WriteAllText(S("fremd.txt"), "bleibt"); File.Delete(D); Verknüpfe(D, q); e.Entferne(ordner);
            if (File.Exists(exe) || !File.Exists(S("fremd.txt")) || !File.Exists(D) || File.Exists(M) || e.Ort() != null || R("DisplayName") != null) yield return "Entfernen";
            File.Delete(S("fremd.txt")); e.Installiere(q, ordner, false, false); e.Entferne(ordner); if (Directory.Exists(ordner)) yield return "Leerer Ordner bleibt";
        }
        finally { Registry.CurrentUser.DeleteSubKeyTree(e.Schlüssel, false); Directory.Delete(w, true); }
    }
}
