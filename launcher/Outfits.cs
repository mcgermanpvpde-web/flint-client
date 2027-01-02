using System.IO;
using System.Windows;
using System.Windows.Controls;

namespace FlintClient;

/// <summary>Eine gemerkte Kombination: je Art eine Kennung, leer = nichts. Alle stehen in der Zeile „outfits“ von kosmetik.txt, das Spiel liest und schreibt sie auch, siehe Kosmetik.java.</summary>
public sealed record Outfit(string Name, string[] Ids)
{
    public const int Höchstens = 12;

    /// <summary>Die drei Zeichen trennen in der Datei.</summary>
    public static string Sauber(string s) => Stück.Tiername(string.Concat(s.Where(c => c is not (':' or ';' or ','))));

    public static List<Outfit> Lies(string zeile)
    {
        var r = new List<Outfit>();
        foreach (var s in zeile.Split(';'))
            if (s.IndexOf(':') is > 0 and var i && Sauber(s[..i]) is { Length: > 0 } name && r.Count < Höchstens)
            {
                var ids = s[(i + 1)..].Split(',').Select(x => x.Trim()).ToList(); while (ids.Count < Stück.Arten.Length) ids.Add("");
                r.Add(new(name, [.. ids.Take(Stück.Arten.Length)]));
            }
        return r;
    }

    public static string Zeile(IEnumerable<Outfit> alle) => string.Join(';', alle.Select(o => o.Name + ":" + string.Join(',', o.Ids)));

    public static HashSet<string> Favoriten(string zeile) => [.. zeile.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)];

    /// <summary>Von jeder Art irgendetwas, am liebsten ein Favorit. Ohne Favoriten bleibt ab und zu etwas frei.</summary>
    public static Dictionary<string, string> Zufall(HashSet<string> favoriten, bool eigenes) => Stück.Arten.ToDictionary(a => a, a =>
    {
        List<string> da = [.. Stück.Alle.Where(s => s.Art == a && !s.Gesperrt).Select(s => s.Id)]; if (a == "umhang" && eigenes) da.Add(Eigenbild.Id);
        var gut = da.FindAll(id => favoriten.Contains(a + ":" + id));
        return gut.Count > 0 ? gut[Random.Shared.Next(gut.Count)] : Random.Shared.Next(4) == 0 ? "" : da[Random.Shared.Next(da.Count)];
    });

    /// <summary>Für --selbsttest</summary>
    public static IEnumerable<string> Prüfe()
    {
        foreach (var (ein, soll) in new[] { ("", ""), ("PvP:eis,,biene,krone,", "PvP:eis,,biene,krone,"), ("A:eis;:x;kaputt;B,;C:a,b,c,d,e,f", "A:eis,,,,;C:a,b,c,d,e"), (string.Join(';', Enumerable.Range(0, 20).Select(i => i + ":,,,,")), string.Join(';', Enumerable.Range(0, Höchstens).Select(i => i + ":,,,,"))) })
            if (Zeile(Lies(ein)) is var ist && ist != soll) yield return $"Outfits {ein}: {ist}";
        if (Sauber(" Mo:;,ritz ") != "Moritz") yield return "Outfit-Name";
        for (var i = 0; i < 200; i++)
        {
            var z = Zufall(["kopf:krone", "fluegel:gibtsnicht"], false);
            if (z["kopf"] != "krone" || z.Any(w => w.Value != "" && !Stück.Alle.Exists(s => s.Art == w.Key && s.Id == w.Value))) { yield return "Zufall: " + string.Join(' ', z.Values); break; }
        }
    }
}

public partial class Hauptfenster
{
    string[] Getragene => [.. Stück.Arten.Select(a => wahl[a])];

    bool IstFavorit(string art, string id) => Outfit.Favoriten(wahl["favoriten"]).Contains(art + ":" + id);

    /// <summary>Ein Rechtsklick macht ein Stück zum Favoriten, Favoriten stehen vorn.</summary>
    RadioButton MitHerz(RadioButton b, string art, string id)
    {
        var an = IstFavorit(art, id); var punkt = new MenuItem { Header = an ? Ü("Kein Favorit mehr") : Ü("Als Favorit merken") };
        punkt.Click += (_, _) => { var f = Outfit.Favoriten(wahl["favoriten"]); if (!f.Remove(art + ":" + id)) f.Add(art + ":" + id); MerkeStück("favoriten", wahl["favoriten"] = string.Join(',', f)); ZeigeRegale(); };
        b.ContextMenu = new ContextMenu { Items = { punkt } }; if (an) b.Content = "★ " + b.Content;
        return b;
    }

    void ZiehAn(IEnumerable<KeyValuePair<string, string>> neu)
    {
        var da = neu.ToDictionary(n => n.Key, n => n.Value != "" && (n.Key == "umhang" && n.Value == Eigenbild.Id ? Eigenbild.Da(data) : Stück.Alle.Exists(s => s.Art == n.Key && s.Id == n.Value && !s.Gesperrt)) ? n.Value : "");
        foreach (var (art, id) in da) wahl[art] = id;
        MerkeStücke(da); Drehe(da["umhang"] + da["fluegel"] + da["ruecken"] != ""); ZeigeKleider(); ZeigeRegale();
    }

    void ZufallGeklickt(object s, RoutedEventArgs e) => ZiehAn(Outfit.Zufall(Outfit.Favoriten(wahl["favoriten"]), Eigenbild.Da(data)));

    void ZeigeOutfits()
    {
        Outfits.Children.Clear();
        var alle = Outfit.Lies(wahl["outfits"]); var jetzt = Getragene;
        foreach (var o in alle)
        {
            var bild = new[] { 1, 0, 4, 3, 2 }.Select(i => o.Ids[i] == Eigenbild.Id ? null : Stück.Alle.Find(s => s.Art == Stück.Arten[i] && s.Id == o.Ids[i])).FirstOrDefault(s => s != null);
            var b = Teil("outfit", o.Name, bild is { } s ? Kachelbild(s) : null, o.Ids.SequenceEqual(jetzt), () => ZiehAn(Stück.Arten.Zip(o.Ids, (a, id) => new KeyValuePair<string, string>(a, id))));
            var weg = new MenuItem { Header = Ü("Outfit löschen") }; weg.Click += (_, _) => { MerkeStück("outfits", wahl["outfits"] = Outfit.Zeile(alle.Where(x => x != o))); ZeigeOutfits(); };
            b.ContextMenu = new ContextMenu { Items = { weg } }; Outfits.Children.Add(b);
        }
    }

    void OutfitGetippt(object s, TextChangedEventArgs e) => OutfitHinweis.Visibility = OutfitName.Text == "" ? Visibility.Visible : Visibility.Collapsed;

    void OutfitTaste(object s, System.Windows.Input.KeyEventArgs e) { if (e.Key == System.Windows.Input.Key.Enter) OutfitGemerkt(s, e); }

    /// <summary>Derselbe Name ersetzt das alte Outfit, ohne Namen zählt Flint durch.</summary>
    void OutfitGemerkt(object s, RoutedEventArgs e)
    {
        var alle = Outfit.Lies(wahl["outfits"]); var name = Outfit.Sauber(OutfitName.Text);
        for (var n = 1; name == ""; n++) if (!alle.Exists(o => o.Name.Equals("Outfit " + n, StringComparison.OrdinalIgnoreCase))) name = "Outfit " + n;
        var neu = new Outfit(name, Getragene); var i = alle.FindIndex(o => o.Name.Equals(name, StringComparison.OrdinalIgnoreCase));
        if (i >= 0) alle[i] = neu; else if (alle.Count < Outfit.Höchstens) alle.Add(neu); else { KleiderMeldung.Text = Üf($"Mehr als {Outfit.Höchstens} Outfits gehen nicht. Lösche zuerst eines mit einem Rechtsklick."); return; }
        OutfitName.Text = ""; MerkeStück("outfits", wahl["outfits"] = Outfit.Zeile(alle)); ZeigeOutfits();
    }
}
