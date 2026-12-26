using System.Diagnostics;
using System.IO;

namespace FlintClient;

/// <summary>Neue Fassungen von GitHub. Sie liegen fertig neben der exe und kommen erst beim Schließen an ihre Stelle, denn eine offene exe lädt noch Teile aus ihrer eigenen Datei.</summary>
public sealed partial class Core
{
    /// <summary>Zum Testen austauschbar, siehe dev/update.mjs</summary>
    public static string UpdateAdresse = "https://api.github.com/repos/mcgermanpvpde-web/flint-client/releases/latest";
    /// <summary>Die Nummer setzt GitHub beim Veröffentlichen. 0.0.0 ist ein eigener Bau, der aktualisiert sich nicht.</summary>
    public static readonly Version Fassung = new(typeof(Core).Assembly.GetName().Version!.ToString(3));
    static readonly string Exe = Environment.ProcessPath!; // kann auch „FlintClient (1).exe“ heißen
    bool geladen;

    /// <summary>Lädt die neueste Fassung, wenn es eine gibt, und liefert dann ihre Nummer.</summary>
    public async Task<string?> LadeFassung()
    {
        if (Fassung == new Version(0, 0, 0)) return null;
        try { File.Delete(Exe + ".alt"); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } // dann beim nächsten Mal
        var r = await Json(UpdateAdresse); var nummer = ((string)r["tag_name"]!).TrimStart('v');
        if (Version.Parse(nummer) <= Fassung) return null;
        var datei = r["assets"]!.AsArray().First(a => (string)a!["name"]! == "FlintClient.exe")!; var sha = ((string)datei["digest"]!)["sha256:".Length..];
        string neu = Exe + ".neu", tmp = Exe + ".tmp";
        if (!await Stimmt(neu, sha))
        {
            if (!await Stimmt(tmp, sha)) await DownloadBig((string)datei["browser_download_url"]!, tmp, sha, "Flint " + nummer, new Progress<string>());
            using var probe = Process.Start(new ProcessStartInfo(tmp, "--selbsttest") { CreateNoWindow = true })!; // läuft sie auf diesem PC nicht, bleibt die alte
            await probe.WaitForExitAsync();
            if (probe.ExitCode != 0) throw new InvalidDataException($"Flint {nummer} startet hier nicht.");
            File.Move(tmp, neu, true);
        }
        geladen = true;
        return nummer;
    }

    /// <summary>Erst aufrufen, wenn das Fenster zu ist.</summary>
    public void Tausche()
    {
        if (!geladen) return;
        try
        {
            File.Move(Exe, Exe + ".alt", true);
            try { File.Move(Exe + ".neu", Exe); } catch { File.Move(Exe + ".alt", Exe); throw; }
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } // die alte bleibt, beim nächsten Schließen klappt es vielleicht
    }
}
