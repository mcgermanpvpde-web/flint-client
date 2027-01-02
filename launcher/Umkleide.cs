using System.IO;
using System.Net.Http;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace FlintClient;

/// <summary>Die Seite „Garderobe“. Alles gilt sofort: Skin und Minecraft-Umhang speichert Mojang, die Sachen von Flint stehen in kosmetik.txt, und ein laufendes Spiel übernimmt beides.</summary>
public partial class Hauptfenster
{
    Kleidung? kleidung;
    /// <summary>Farben der Umhänge des Kontos, je Adresse</summary>
    readonly Dictionary<string, List<int[]>> umhänge = [];
    readonly Dictionary<string, ImageSource> stückBilder = [];
    Dictionary<string, string> wahl = Stück.Leer();
    bool zieht;
    int spiele;

    Dictionary<string, Panel> Regale => new() { ["umhang"] = FlintUmhänge, ["fluegel"] = FlintFlügel, ["haustier"] = FlintTiere, ["kopf"] = FlintKopf, ["ruecken"] = FlintRücken };

    /// <summary>Liest die Auswahl neu, sie kann auch im Spiel geändert worden sein.</summary>
    void LiesWahl(bool immer = true) { var neu = Stück.Auswahl(data); if (!immer && neu.All(w => wahl[w.Key] == w.Value)) return; wahl = neu; if (bereit) ZeigeKleider(); if (PGarderobe.IsVisible) ZeigeRegale(); }

    void ZeigeKleider()
    {
        Stück? Hat(string art) => Stück.Alle.Find(s => s.Art == art && s.Id == wahl[art]);
        var vomKonto = kleidung?.Umhänge.Find(u => u.An) is { } u && umhänge.TryGetValue(u.Bild, out var f) ? f : null;
        var meiner = wahl["umhang"] == Eigenbild.Id && Eigenbild.Zeilen(data) is { } bild ? new() { Zeilen = bild } : Hat("umhang");
        Bühne.ZeigeKleider(meiner?.Zeilen ?? vomKonto, meiner?.Tempo ?? 0, Hat("fluegel"), Hat("haustier"), Hat("kopf"), Hat("ruecken"));
        if (!läuft) Bühne.Bewege(0);
    }

    string FreiDatei => Path.Combine(data, "freigaben.txt");

    /// <summary>Welche Umhänge das gewählte Konto freigeschaltet hat, nach der zuletzt geholten Liste</summary>
    void LiesFrei()
    {
        HashSet<string> neu = []; try { neu = Stück.LiesFrei(File.ReadAllText(FreiDatei), core.Angemeldet()?.Id); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } // noch nie geholt
        if (neu.SetEquals(Stück.Frei)) return;
        Stück.Frei = neu; LiesWahl(); if (PGarderobe.IsVisible) ZeigeRegale();
    }

    DateTime freiWann;

    /// <summary>Holt die Liste vom Vermittler, höchstens alle zehn Minuten. Der Launcher fragt nicht nach einem bestimmten Konto, sondern sucht selbst darin.</summary>
    async Task HoleFrei()
    {
        LiesFrei();
        if (Core.Vermittler == "" || !Teilen.Lies(data).An || DateTime.Now - freiWann < TimeSpan.FromMinutes(10)) return;
        freiWann = DateTime.Now;
        if (await core.Freigaben() is not { } liste) return;
        try { Core.Tausche(FreiDatei, System.Text.Encoding.UTF8.GetBytes(liste)); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { return; }
        LiesFrei();
    }

    RadioButton Teil(string gruppe, string name, ImageSource? bild, bool an, Action tun)
    {
        var b = new RadioButton { Style = (Style)Resources["Kleidung"], GroupName = gruppe, Content = name, Tag = bild, IsChecked = an };
        System.Windows.Automation.AutomationProperties.SetName(b, name);
        b.Checked += (_, _) => tun();
        return b;
    }

    Teilen teilen = new();

    Dictionary<string, Panel> WerRegale => new() { ["umhang"] = WerUmhang, ["fluegel"] = WerFlügel, ["haustier"] = WerHaustier, ["kopf"] = WerKopf, ["ruecken"] = WerRücken };

    void MerkeTeilen() { try { teilen.Merke(data); FreundMeldung.Text = ""; } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { FreundMeldung.Text = Ü("Das ließ sich nicht speichern: ") + e.Message; } }

    /// <summary>Wer was sieht. Ohne Vermittler gibt es nichts auszuwählen.</summary>
    void ZeigeTeilen()
    {
        if (Core.Vermittler == "") return;
        teilen = Teilen.Lies(data); TeilenTeil.Visibility = Visibility.Visible;
        FlintHinweis.Text = Ü("Läuft Minecraft gerade, wechseln die Sachen dort sofort mit. Daneben stellst du ein, wer sie sieht. Deine Emotes sehen alle mit Flint.");
        foreach (var (art, regal) in WerRegale)
        {
            regal.Children.Clear(); regal.IsEnabled = teilen.An;
            foreach (var (id, name) in Teilen.Stufen) { var b = Wahl("wer" + art, name, teilen.Wer[art] == id, () => { teilen.Wer[art] = id; MerkeTeilen(); }); System.Windows.Automation.AutomationProperties.SetName(b, $"{art}: {name}"); regal.Children.Add(b); }
        }
        NetzAn.IsChecked = teilen.An; ZeigenAn.IsChecked = teilen.Zeigen; ZeigenAn.IsEnabled = teilen.An; ZeigeFreunde();
    }

    void ZeigeFreunde()
    {
        Freunde.Children.Clear();
        foreach (var f in teilen.Freunde)
        {
            var b = new Button { Content = f + "  ×", ToolTip = f + " entfernen", Margin = new(0, 0, 6, 6) };
            b.Click += (_, _) => { teilen.Freunde.Remove(f); teilen.Ids.Remove(f); MerkeTeilen(); ZeigeFreunde(); };
            Freunde.Children.Add(b);
        }
    }

    void FreundGetippt(object s, TextChangedEventArgs e) => FreundHinweis.Visibility = FreundName.Text == "" ? Visibility.Visible : Visibility.Collapsed;

    void FreundTaste(object s, System.Windows.Input.KeyEventArgs e) { if (e.Key == System.Windows.Input.Key.Enter) FreundGeklickt(s, e); }

    void FreundGeklickt(object s, RoutedEventArgs e)
    {
        var name = FreundName.Text.Trim();
        if (name.Length is < 3 or > 16 || name.Any(c => !(char.IsAsciiLetterOrDigit(c) || c == '_'))) { FreundMeldung.Text = Ü("Ein Minecraft-Name hat 3 bis 16 Buchstaben, Ziffern oder Unterstriche."); return; }
        if (!teilen.Freunde.Contains(name, StringComparer.OrdinalIgnoreCase)) teilen.Freunde.Add(name);
        FreundName.Text = ""; MerkeTeilen(); ZeigeFreunde(); freundeWann = default; _ = PrüfeNamen();
    }

    void NetzGeklickt(object s, RoutedEventArgs e)
    {
        var an = NetzAn.IsChecked == true; if (an == teilen.An) return;
        teilen.An = an; ZeigenAn.IsEnabled = an; MerkeTeilen(); foreach (var r in WerRegale.Values) r.IsEnabled = an;
        if (an && spiele > 0 && FreundMeldung.Text == "") FreundMeldung.Text = Ü("Gilt spätestens, wenn du Minecraft neu startest.");
    }

    void ZeigeRegale()
    {
        ZeigeTeilen();
        foreach (var (art, regal) in Regale)
        {
            regal.Children.Clear();
            void Nimm(string id) { wahl[art] = id; MerkeStück(art, id); Drehe(art is not ("haustier" or "kopf")); ZeigeKleider(); ZeigeOutfits(); }
            regal.Children.Add(Teil(art, art switch { "umhang" or "kopf" => Ü("Keiner"), "fluegel" => Ü("Keine"), _ => Ü("Keins") }, null, wahl[art] == "", () => Nimm("")));
            foreach (var s in Stück.Alle.Where(s => s.Art == art && !s.Gesperrt).OrderByDescending(s => IstFavorit(art, s.Id))) regal.Children.Add(MitHerz(Teil(art, Ü(s.Name), Kachelbild(s), wahl[art] == s.Id, () => Nimm(s.Id)), art, s.Id));
            if (art == "umhang" && Eigenbild.Zeilen(data) is { } meiner) regal.Children.Add(Teil(art, Ü("Eigener"), Schneider.Bildchen(new() { Art = art, Zeilen = meiner }), wahl[art] == Eigenbild.Id, () => Nimm(Eigenbild.Id)));
            foreach (var s in Stück.Alle.Where(s => s.Art == art && s.Gesperrt && Core.Vermittler != ""))
            {
                var b = Teil(art, Ü(s.Name), Kachelbild(s), false, () => { }); b.IsEnabled = false; b.Opacity = .45; ToolTipService.SetShowOnDisabled(b, true);
                b.ToolTip = s.Id switch { "meister" => Ü("Gesperrt. Den bekommen Turniersieger auf germanpvp.de"), "legende" => Ü("Gesperrt. Den bekommen besonders treue Spieler"), _ => Ü("Gesperrt. Den trägt nur das Team von Flint") }; regal.Children.Add(b);
            }
        }
        EigenWeg.Visibility = Eigenbild.Da(data) ? Visibility.Visible : Visibility.Collapsed; EigenWählen.Content = Eigenbild.Da(data) ? Ü("Eigenes Bild austauschen") : Ü("Eigenes Bild auswählen");
        if (Stück.Tiername(TierName.Text) != wahl["name"]) TierName.Text = wahl["name"];
        ZeigeOutfits(); ZeigeSkins(); ZeigeKontoumhänge();
    }

    ImageSource Kachelbild(Stück s) => stückBilder.TryGetValue(s.Art + s.Id, out var b) ? b : stückBilder[s.Art + s.Id] = Schneider.Bildchen(s);

    void MerkeStück(string art, string wert) => MerkeStücke(new() { [art] = wert });

    void MerkeStücke(Dictionary<string, string> neu)
    {
        try { Stück.Merke(data, neu); KleiderMeldung.Text = ""; }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException) { KleiderMeldung.Text = Ü("Das ließ sich nicht speichern: ") + e.Message; }
    }

    /// <summary>Der Umhang aus einem eigenen Bild. Er gilt sofort, ein laufendes Spiel schaut alle paar Zehntelsekunden nach.</summary>
    void EigenGewählt(object s, RoutedEventArgs e)
    {
        var d = new Microsoft.Win32.OpenFileDialog { Title = Ü("Bild für deinen Umhang auswählen"), Filter = Ü("Bilder (*.png, *.jpg, *.bmp)|*.png;*.jpg;*.jpeg;*.bmp") };
        if (d.ShowDialog(this) != true) return;
        try { Eigenbild.Übernimm(data, d.FileName); EigenMeldung.Text = ""; wahl["umhang"] = Eigenbild.Id; MerkeStück("umhang", Eigenbild.Id); Drehe(true); ZeigeKleider(); ZeigeRegale(); }
        catch (Exception x) when (x is InvalidDataException or IOException or UnauthorizedAccessException) { EigenMeldung.Text = x.Message; }
    }

    void EigenEntfernt(object s, RoutedEventArgs e)
    {
        try
        {
            if (wahl["umhang"] == Eigenbild.Id) { wahl["umhang"] = ""; MerkeStück("umhang", ""); }
            Eigenbild.Entferne(data); EigenMeldung.Text = "";
        }
        catch (Exception x) when (x is IOException or UnauthorizedAccessException) { EigenMeldung.Text = Ü("Das Bild ließ sich nicht entfernen: ") + x.Message; }
        ZeigeKleider(); ZeigeRegale();
    }

    void TierGetippt(object s, TextChangedEventArgs e)
    {
        TierHinweis.Visibility = TierName.Text == "" ? Visibility.Visible : Visibility.Collapsed;
        var name = Stück.Tiername(TierName.Text); if (name == wahl["name"]) return;
        wahl["name"] = name; MerkeStück("name", name);
    }

    void Drehe(bool hinten) { Bühne.Hinten = hinten; Umdrehen.Content = hinten ? Ü("Von vorn zeigen") : Ü("Von hinten zeigen"); if (!läuft) Bühne.Bewege(0); }

    void UmdrehenGeklickt(object s, RoutedEventArgs e) => Drehe(!Bühne.Hinten);

    // ---- Skins ----

    string Getragen => File.Exists(Path.Combine(data, "skin.png")) ? Path.Combine(data, "skin.png") : "";

    void ZeigeSkins()
    {
        var angemeldet = core.Angemeldet() != null;
        SkinAnmelden.Visibility = angemeldet ? Visibility.Collapsed : Visibility.Visible; SkinTeil.Visibility = angemeldet ? Visibility.Visible : Visibility.Collapsed;
        if (!angemeldet) return;
        Skins.Children.Clear(); Arme.Children.Clear();
        byte[]? trägt = Getragen != "" ? File.ReadAllBytes(Getragen) : null; var schmal = File.Exists(Path.Combine(data, "skin-schmal"));
        foreach (var datei in core.SkinListe())
        {
            ImageSource bild; byte[] png;
            try { png = File.ReadAllBytes(datei); bild = Schneider.Vorderseite(Bild(datei), Core.IstSchmal(datei)); } catch (Exception e) when (e is IOException or NotSupportedException or FormatException or ArgumentException or IndexOutOfRangeException) { continue; } // beschädigt
            var da = trägt != null && png.AsSpan().SequenceEqual(trägt) && Core.IstSchmal(datei) == schmal;
            var b = Teil("skin", da ? Ü("Trägst du") : Ü("Anziehen"), bild, da, () => _ = Zieh(png, Core.IstSchmal(datei)));
            var weg = new MenuItem { Header = Ü("Aus der Sammlung entfernen") }; weg.Click += (_, _) => { File.Delete(datei); ZeigeSkins(); };
            if (!da) b.ContextMenu = new ContextMenu { Items = { weg } };
            Skins.Children.Add(b);
        }
        if (trägt != null) foreach (var s in new[] { false, true }) Arme.Children.Add(Wahl("arme", s ? Ü("Schmale Arme") : Ü("Breite Arme"), s == schmal, () => { var alt = core.SkinListe().Find(d => Core.IstSchmal(d) != s && File.ReadAllBytes(d).AsSpan().SequenceEqual(trägt)); _ = Zieh(trägt, s, alt); }));
    }

    void SkinWählen(object s, RoutedEventArgs e)
    {
        var d = new Microsoft.Win32.OpenFileDialog { Title = Ü("Skin auswählen"), Filter = "Skin (*.png)|*.png" };
        if (d.ShowDialog(this) != true) return;
        try
        {
            var png = File.ReadAllBytes(d.FileName); var b = Bild(d.FileName);
            if (b is not { PixelWidth: 64, PixelHeight: 32 or 64 }) { SkinAntwort.Text = Üf($"Das ist kein Minecraft-Skin. Er muss 64 × 64 Pixel groß sein, dieses Bild hat {b.PixelWidth} × {b.PixelHeight}."); return; }
            _ = Zieh(png, b.PixelHeight == 64 && Szene.Punkte(b)[20 * 64 + 54] >>> 24 == 0); // bei schmalen Armen bleibt dieser Punkt leer
        }
        catch (Exception x) when (x is IOException or UnauthorizedAccessException or NotSupportedException or FormatException) { SkinAntwort.Text = Ü("Das Bild lässt sich nicht öffnen: ") + x.Message; }
    }

    /// <summary>Gibt dem Konto diesen Skin. Erst wenn Mojang zustimmt, gilt er auch hier. alt: derselbe Skin mit anderen Armen, den er in der Sammlung ersetzt.</summary>
    Task Zieh(byte[] png, bool schmal, string? alt = null) => Ändere(SkinAntwort, async () =>
    {
        var vorher = File.Exists(Path.Combine(data, "skin-schmal")); var konto = core.Angemeldet();
        kleidung = await core.SetzeSkin(png, schmal);
        if (core.Angemeldet()?.Id != konto?.Id) return ""; // inzwischen abgemeldet
        core.Sammle(png, schmal); if (alt != null) File.Delete(alt);
        core.MerkeSkin(png, schmal, konto!.Id); Drehe(false); ZeigeSkin();
        return Ü("Angezogen.") + (spiele > 0 ? schmal == vorher ? Ü(" Im laufenden Spiel siehst du ihn gleich, andere Spieler, sobald du den Server neu betrittst.") : Ü(" Die andere Armbreite zeigt das laufende Spiel erst nach einem Neustart.") : "");
    });

    void ZeigeKontoumhänge()
    {
        KontoUmhänge.Children.Clear();
        KontoUmhangTeil.Visibility = kleidung != null ? Visibility.Visible : Visibility.Collapsed;
        if (kleidung is not { } k) return;
        KontoUmhangText.Text = k.Umhänge.Count == 0 ? Ü("Zu deinem Konto gehört noch keiner. Minecraft verschenkt sie manchmal bei Aktionen.") : Ü("Diese gehören deinem Minecraft-Konto, alle Spieler sehen sie. Ein laufendes Spiel zeigt den Wechsel erst nach einem Neustart.");
        if (k.Umhänge.Count == 0) return;
        KontoUmhänge.Children.Add(Teil("kontoumhang", Ü("Keiner"), null, !k.Umhänge.Any(u => u.An), () => _ = Umhang(null)));
        foreach (var u in k.Umhänge) KontoUmhänge.Children.Add(Teil("kontoumhang", u.Name, umhänge.TryGetValue(u.Bild, out var z) ? Schneider.Bildchen(new() { Art = "umhang", Zeilen = z }) : null, u.An, () => _ = Umhang(u.Id)));
    }

    Task Umhang(string? id) => Ändere(UmhangAntwort, async () => { kleidung = await core.SetzeUmhang(id); Drehe(true); return wahl["umhang"] != "" ? Ü("Gespeichert. Du selbst siehst weiter den Umhang von Flint, bis du dort „Keiner“ wählst.") : Ü("Gespeichert."); });

    /// <summary>Eine Änderung nach der anderen. Klappt sie nicht, springt die Auswahl zurück.</summary>
    async Task Ändere(TextBlock meldung, Func<Task<string>> tun)
    {
        if (zieht) return;
        zieht = true; PGarderobe.IsEnabled = false; meldung.Text = Ü("Einen Moment …");
        try { meldung.Text = await tun(); }
        catch (HttpRequestException e) when (e.StatusCode == System.Net.HttpStatusCode.TooManyRequests) { meldung.Text = Ü("Mojang erlaubt nur wenige Wechsel hintereinander. Warte kurz und versuche es dann noch einmal."); }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException) { meldung.Text = Ü("Mojang ist gerade nicht erreichbar: ") + e.Message; }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or System.Text.Json.JsonException) { meldung.Text = e.Message; }
        finally { zieht = false; PGarderobe.IsEnabled = true; if (PGarderobe.IsVisible) ZeigeRegale(); ZeigeKleider(); }
    }

    /// <summary>Holt Skin und Umhänge des eigenen Kontos. Das ist immer der neueste Stand, die öffentliche Auskunft hinkt nach einem Wechsel etwas hinterher.</summary>
    async Task HoleKleidung(string id)
    {
        var k = await core.HoleKleidung(); var png = k.Skin == "" ? null : await core.HoleTextur(k.Skin);
        foreach (var u in k.Umhänge.Where(u => !umhänge.ContainsKey(u.Bild)))
            try
            {
                var b = BitmapFrame.Create(new MemoryStream(await core.HoleTextur(u.Bild)), BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad); var px = Szene.Punkte(b); var n = b.PixelWidth / 64;
                umhänge[u.Bild] = [.. Enumerable.Range(0, 16).Select(y => Enumerable.Range(0, 10).Select(x => px[(1 + y) * n * b.PixelWidth + (1 + x) * n] & 0xFFFFFF).ToArray())];
            }
            catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException or NotSupportedException or FormatException or IndexOutOfRangeException) { } // dann fehlt nur das Bild
        if (core.Angemeldet()?.Id != id) return; // inzwischen ein anderes Konto
        kleidung = k; core.MerkeSkin(png, k.Schmal); if (png != null) core.Sammle(png, k.Schmal);
    }
}
