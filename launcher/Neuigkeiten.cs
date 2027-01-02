using System.IO;
using System.Windows;

namespace FlintClient;

/// <summary>Nach einem Update steht einmal auf der Startseite, was neu ist. Der Text kommt aus FASSUNG.txt: Nummer, deutsch und, wenn es sie gibt, eine dritte Zeile auf Englisch.</summary>
public partial class Hauptfenster
{
    bool neues;

    /// <summary>null = nichts zu sagen: eigener Bau, schon gezeigt, oder FASSUNG.txt gehört zu einer anderen Nummer</summary>
    internal static string? WasIstNeu(string fassung, string gesehen, bool neuling, string datei, bool englisch)
    {
        var z = datei.Split('\n', StringSplitOptions.TrimEntries | StringSplitOptions.RemoveEmptyEntries);
        return fassung == "0.0.0" || gesehen == fassung || neuling || z.Length < 2 || z[0] != fassung ? null : englisch && z.Length > 2 ? z[2] : z[1];
    }

    void ZeigeNeues()
    {
        var fassung = Core.Fassung.ToString(3); using var t = new StreamReader(typeof(Hauptfenster).Assembly.GetManifestResourceStream("FASSUNG.txt")!);
        var text = WasIstNeu(fassung, Lies("gesehen.txt"), profile.Count == 0, t.ReadToEnd(), Englisch);
        if (fassung != "0.0.0" && Lies("gesehen.txt") != fassung) try { Schreibe("gesehen.txt", fassung); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } // dann steht es beim nächsten Mal noch einmal da
        if (text == null) return;
        NeuesTitel.Text = Üf($"Neu in Flint {fassung}"); NeuesText.Text = text; neues = true; Ordne();
    }

    void NeuesGelesen(object s, RoutedEventArgs e) { neues = false; Ordne(); }

    /// <summary>Für --selbsttest</summary>
    internal static IEnumerable<string> PrüfeNeues()
    {
        const string d = "2.5.0\r\nDeutsch\r\nEnglish\r\n";
        foreach (var (ist, soll) in new[] { (WasIstNeu("2.5.0", "2.4.0", false, d, false), "Deutsch"), (WasIstNeu("2.5.0", "", false, d, true), "English"), (WasIstNeu("2.5.0", "", false, "2.5.0\nNur so", true), "Nur so"), (WasIstNeu("2.5.0", "2.5.0", false, d, false), null), (WasIstNeu("2.5.0", "", true, d, false), null), (WasIstNeu("2.5.1", "", false, d, false), null), (WasIstNeu("0.0.0", "", false, "0.0.0\nx", false), null) })
            if (ist != soll) yield return $"Neuigkeiten: {ist} statt {soll}";
    }
}
