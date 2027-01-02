global using static FlintClient.Sprache;
using System.Globalization;
using System.IO;
using System.Windows.Markup;

namespace FlintClient;

/// <summary>Deutsch oder Englisch. Im Code stehen die deutschen Texte, die englischen in agent/src/main/resources/flint/en.txt, das Spiel nutzt dieselbe Liste. Was dort fehlt, bleibt deutsch.</summary>
public static class Sprache
{
    public static readonly (string Id, string Name)[] Alle = [("de", "Deutsch"), ("en", "English")];
    static Dictionary<string, string> liste = [];

    public static bool Englisch { get; private set; }

    /// <summary>Für Datum und Zahlen</summary>
    public static CultureInfo Land { get; private set; } = new("de-DE");

    /// <summary>Was in sprache.txt steht, sonst die Sprache von Windows</summary>
    public static void Lade(string data)
    {
        var id = ""; try { id = File.ReadAllText(Path.Combine(data, "sprache.txt")).Trim(); } catch (IOException) { } // noch nie gewählt
        Stelle(id == "en" || id != "de" && CultureInfo.CurrentUICulture.TwoLetterISOLanguageName != "de");
    }

    public static void Stelle(bool englisch) { Englisch = englisch; Land = new(englisch ? "en-GB" : "de-DE"); liste = englisch ? Lies() : []; }

    static Dictionary<string, string> Lies()
    {
        var r = new Dictionary<string, string>(); using var s = new StreamReader(typeof(Sprache).Assembly.GetManifestResourceStream("en.txt")!);
        while (s.ReadLine() is { } z) if (z.IndexOf(" => ") is > 0 and var i && z[0] != '#') r[z[..i].Trim()] = z[(i + 4)..].Trim();
        return r;
    }

    /// <summary>Übersetzt einen festen Text. Leerzeichen am Rand bleiben.</summary>
    public static string Ü(string s)
    {
        if (!Englisch || !liste.TryGetValue(s.Trim(), out var e)) return s;
        return s[..(s.Length - s.TrimStart().Length)] + e + s[s.TrimEnd().Length..];
    }

    /// <summary>Dasselbe für Texte mit Werten darin. In der Liste steht dafür {0}, {1} und so weiter.</summary>
    public static string Üf(FormattableString s) => string.Format(Land, Ü(s.Format), s.GetArguments());

    /// <summary>Für --selbsttest: In jeder Übersetzung müssen dieselben Stellen vorkommen, sonst fehlt ein Wert oder es knallt.</summary>
    public static IEnumerable<string> Prüfe()
    {
        static string Stellen(string s) => string.Join(' ', System.Text.RegularExpressions.Regex.Matches(s, @"\{[^}]*\}").Select(m => m.Value).Distinct().Order());
        var alle = Lies(); if (alle.Count < 500) yield return "Wortliste";
        foreach (var (de, en) in alle) if (en == "" || Stellen(de) != Stellen(en)) yield return "Übersetzung: " + de;
        Stelle(true); var ist = Ü("Abbrechen") + Ü(" mit ") + Üf($"Vor {5} Minuten") + Ü("gibt es nicht") + Ü("Gespeichert. "); Stelle(false);
        if (ist != "Cancel mit 5 minutes agogibt es nichtSaved. " || Ü("Abbrechen") != "Abbrechen") yield return "Englisch: " + ist;
    }
}

/// <summary>Dasselbe im XAML: Text="{l:Ü 'Zurück'}"</summary>
[MarkupExtensionReturnType(typeof(string))]
public sealed class Ü(string text) : MarkupExtension
{
    public override object ProvideValue(IServiceProvider _) => Sprache.Ü(text);
}
