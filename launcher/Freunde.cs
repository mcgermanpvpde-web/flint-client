using System.IO;
using System.Net.Http;
using System.Net.WebSockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Threading;

namespace FlintClient;

/// <summary>Ein Freund, der gerade mit Flint spielt. Wo ist leer, wenn man nicht dazukommen kann.</summary>
public sealed record Freund(string Name, string Version, string Wo)
{
    /// <summary>Die Antwort auf „wo“, Zeile für Zeile. Sie kommt vom Spiel eines anderen: Nur was genau passt, wird gezeigt.</summary>
    public static Freund? Lies(string zeile, Dictionary<string, string> ids)
    {
        if (zeile.Split(' ') is not ["da", var id, var version, var wo] || ids.FirstOrDefault(i => i.Value == id).Key is not { } name) return null;
        return new(name, Regex.IsMatch(version, @"^\d[\w.+-]{0,31}$") ? version : "", wo.Length <= 100 && Regex.IsMatch(wo, @"^[a-z0-9.:_-]+\.[a-z0-9.:_-]+$") && Server.Zerlege(wo) != null ? wo : "");
    }

    /// <summary>Für --selbsttest</summary>
    public static IEnumerable<string> Prüfe()
    {
        var a = new string('a', 32); var ids = new Dictionary<string, string> { ["Ben"] = a };
        foreach (var (zeile, soll) in new[] { ($"da {a} 1.21.11 germanpvp.de", "Ben 1.21.11 germanpvp.de"), ($"da {a} 26.4.1 -", "Ben 26.4.1 "), ($"da {a} - a.de:25570", "Ben  a.de:25570"), ($"da {new string('b', 32)} 1.21 a.de", ""), ($"da {a} 1.21 --help", "Ben 1.21 "), ($"da {a} 1.21", ""), ("ende", "") })
            if ((Lies(zeile, ids) is { } f ? $"{f.Name} {f.Version} {f.Wo}" : "") is var ist && ist != soll) yield return $"Freund {zeile}: {ist}";
        if (string.Join(' ', Stück.LiesFrei($"meister {a} {new string('b', 32)}\nlegende\nteam {a}\n", a)) != "meister team" || Stück.LiesFrei("meister", "meister").Count > 0 || !Stück.Alle.Exists(s => s.Id == "meister" && s.Gesperrt) || Stück.Alle.Exists(s => s.Id == "eis" && s.Gesperrt)) yield return "Freigeschaltete Umhänge";
    }
}

public sealed partial class Core
{
    string? ausweis; string ausweisFür = "";

    /// <summary>Wer welchen Umhang freigeschaltet hat, siehe Stück.LiesFrei. null = gerade nicht zu erfahren.</summary>
    public async Task<string?> Freigaben()
    {
        try
        {
            using var zeit = new CancellationTokenSource(TimeSpan.FromSeconds(10));
            var t = await Http.GetStringAsync("http" + Vermittler[2..] + "/freigaben", zeit.Token); return t.Length < 1_000_000 && t.Split('\n').All(z => Regex.IsMatch(z, "^([a-z]{1,20}( [0-9a-f]{32})*)?$")) ? t : null;
        }
        catch (Exception e) when (e is HttpRequestException or OperationCanceledException or UriFormatException or InvalidOperationException) { return null; }
    }

    /// <summary>Fragt den Vermittler, wer von diesen Freunden gerade spielt. Er nennt nur, wer den Fragenden selbst eingetragen und „Freunde online“ an hat. null = nicht zu erfahren.</summary>
    public async Task<List<Freund>?> FreundeOnline(Dictionary<string, string> ids)
    {
        if (Vermittler == "" || ids.Count == 0) return [];
        try
        {
            using var zeit = new CancellationTokenSource(TimeSpan.FromSeconds(15));
            if (ausweis == null || ausweisFür != Angemeldet()?.Id || long.Parse(ausweis.Split('|')[2]) < DateTimeOffset.UtcNow.AddMinutes(10).ToUnixTimeMilliseconds())
            {
                var konto = await Frisch(); (ausweis, ausweisFür) = (await Ausweis(konto), konto.Id); if (ausweis == null) return null;
            }
            var a = ausweis.Split('|'); var ort = new Uri(a[0]);
            using var ws = new ClientWebSocket(); ws.Options.SetRequestHeader("User-Agent", "Flint"); await ws.ConnectAsync(new Uri(ort, "/v1"), zeit.Token);
            var da = new List<Freund>(); var puffer = new byte[4096];
            while (true)
            {
                var n = 0; WebSocketReceiveResult r;
                do { r = await ws.ReceiveAsync(new ArraySegment<byte>(puffer, n, puffer.Length - n), zeit.Token); n += r.Count; } while (!r.EndOfMessage && n < puffer.Length);
                if (r.MessageType == WebSocketMessageType.Close) { if ((int?)ws.CloseStatus == 4003) ausweis = null; return null; }
                var t = Encoding.UTF8.GetString(puffer, 0, n);
                if (t.StartsWith("frage "))
                {
                    using var k = RSA.Create(); k.ImportPkcs8PrivateKey(Convert.FromBase64String(a[4]), out _);
                    await Sende($"schau {a[1]} {a[2]} {a[3]} {a[5]} {Convert.ToBase64String(k.SignData(Encoding.UTF8.GetBytes($"flint-vermittler {ort.Authority} {t[6..]}"), HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1))}");
                }
                else if (t == "ok") await Sende("wo " + string.Join(' ', ids.Values.Take(50)));
                else if (t == "ende") { try { await ws.CloseAsync(WebSocketCloseStatus.NormalClosure, null, zeit.Token); } catch (Exception e) when (e is WebSocketException or OperationCanceledException) { } return da; }
                else if (Freund.Lies(t, ids) is { } f) da.Add(f);
            }
            Task Sende(string s) => ws.SendAsync(Encoding.UTF8.GetBytes(s), WebSocketMessageType.Text, true, zeit.Token);
        }
        catch (Exception e) when (e is WebSocketException or HttpRequestException or OperationCanceledException or IOException or FormatException or CryptographicException or IndexOutOfRangeException or UriFormatException) { return null; }
    }
}

/// <summary>Freunde online: auf der Startseite stehen Freunde, die gerade mit Flint spielen. Beide müssen es einschalten und sich gegenseitig eintragen.</summary>
public partial class Hauptfenster
{
    readonly DispatcherTimer freundeUhr = new() { Interval = TimeSpan.FromSeconds(60) };
    DateTime freundeWann; bool freundeFragt; List<Freund>? freundeZuletzt;

    void BaueFreunde() { freundeUhr.Tick += (_, _) => FrageFreunde(); freundeUhr.Start(); FrageFreunde(); }

    /// <summary>Nur wenn man die Startseite auch sieht.</summary>
    async void FrageFreunde()
    {
        if (Favorit.Visibility != Visibility.Visible) { FreundeDa.Visibility = Visibility.Collapsed; return; }
        var t = Teilen.Lies(data);
        if (!t.An || !t.Zeigen || core.Angemeldet() == null || Core.Vermittler == "") { FreundeDa.Visibility = Visibility.Collapsed; freundeZuletzt = null; return; }
        ZeigeFreundeDa(freundeZuletzt);
        if (freundeFragt || !Favorit.IsVisible || !IsActive || DateTime.Now - freundeWann < TimeSpan.FromSeconds(45)) return;
        freundeFragt = true; freundeWann = DateTime.Now;
        try { await FindeIds(t); ZeigeFreundeDa(freundeZuletzt = await core.FreundeOnline(t.Ids)); } finally { freundeFragt = false; }
    }

    /// <summary>Gezeigt wird höchstens, was über den Lieblingsserver passt. null: gerade nicht zu erfahren, dann lieber nichts zeigen als etwas Altes.</summary>
    void ZeigeFreundeDa(List<Freund>? da)
    {
        FreundeListe.Children.Clear(); FreundeDa.Visibility = da is { Count: > 0 } && Favorit.Visibility == Visibility.Visible ? Visibility.Visible : Visibility.Collapsed;
        if (da == null) return;
        foreach (var f in da.OrderByDescending(f => f.Wo != "").ThenBy(f => f.Name).Take(3))
        {
            var zeile = new DockPanel { Margin = new(0, 3, 0, 3), MinHeight = 34 };
            if (f.Wo != "")
            {
                var b = new Button { Content = Ü("Beitreten"), VerticalAlignment = VerticalAlignment.Center, Margin = new(10, 0, 0, 0), ToolTip = Üf($"Startet Minecraft und geht gleich zu {f.Name}") };
                System.Windows.Automation.AutomationProperties.SetName(b, Üf($"Zu {f.Name} beitreten")); b.Click += (_, _) => _ = GeheZu(f); DockPanel.SetDock(b, Dock.Right); zeile.Children.Add(b);
            }
            zeile.Children.Add(new System.Windows.Shapes.Ellipse { Width = 8, Height = 8, Fill = Brushes.LimeGreen, VerticalAlignment = VerticalAlignment.Center, Margin = new(0, 0, 12, 0) });
            var wo = f.Wo == "" ? Ü("Spielt gerade") : f.Wo.EndsWith(".e4mc.link") ? Ü("Eigene Welt, offen für Freunde") : f.Wo;
            zeile.Children.Add(new StackPanel { VerticalAlignment = VerticalAlignment.Center, Children = { new TextBlock { Text = f.Name, FontWeight = FontWeights.SemiBold, TextTrimming = TextTrimming.CharacterEllipsis }, new TextBlock { Text = wo + (f.Version != "" ? " · " + f.Version : ""), Style = (Style)Resources["Klein"], FontSize = 12.5, TextWrapping = TextWrapping.NoWrap, TextTrimming = TextTrimming.CharacterEllipsis } } });
            FreundeListe.Children.Add(zeile);
        }
        if (da.Count > 3) FreundeListe.Children.Add(new TextBlock { Text = Üf($"und {da.Count - 3} weitere"), Style = (Style)Resources["Klein"], Margin = new(20, 2, 0, 2) });
    }

    /// <summary>Am liebsten mit dem gewählten Profil. Hat es eine andere Version als der Freund, dann mit einem, das passt. Große Server lassen auch andere Versionen zu, die Welt eines Freundes nicht.</summary>
    async Task GeheZu(Freund f)
    {
        if (beschäftigt || f.Wo == "") return;
        var p = P is { } q && (f.Version == "" || q.V.Id == f.Version) ? q : core.Profile(await core.Versions()).FirstOrDefault(x => x.V.Id == f.Version) ?? (f.Wo.EndsWith(".e4mc.link") ? null : P);
        if (p == null) { Meldung.Text = Üf($"{f.Name} spielt Minecraft {f.Version}. Erstelle dafür zuerst ein Profil mit dieser Version."); return; }
        await Starte(p, f.Wo);
    }

    /// <summary>Sucht die Spieler-IDs zu Namen, die noch keine haben. Liefert die Namen, die Mojang nicht kennt.</summary>
    async Task<List<string>> FindeIds(Teilen t)
    {
        var ohne = new List<string>(); var neu = false;
        foreach (var n in t.Freunde.Where(n => !t.Ids.ContainsKey(n)).ToList())
            try { t.Ids[n] = (await core.FindPlayer(n)).Replace("-", "").ToLowerInvariant(); neu = true; }
            catch (IOException) { ohne.Add(n); }
            catch (Exception e) when (e is HttpRequestException or TaskCanceledException) { break; } // später noch einmal
        if (neu) { var jetzt = Teilen.Lies(data); foreach (var (n, id) in t.Ids) if (jetzt.Freunde.Contains(n, StringComparer.OrdinalIgnoreCase)) jetzt.Ids[n] = id; try { jetzt.Merke(data); teilen.Ids = jetzt.Ids; } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { } }
        return ohne;
    }

    async void ZeigenGeklickt(object s, RoutedEventArgs e)
    {
        var an = ZeigenAn.IsChecked == true; if (an == teilen.Zeigen) return;
        teilen.Zeigen = an; MerkeTeilen(); freundeWann = default; freundeZuletzt = null;
        if (!an) { FreundeDa.Visibility = Visibility.Collapsed; return; }
        await PrüfeNamen();
    }

    async Task PrüfeNamen() { if (teilen.Zeigen && await FindeIds(teilen) is { Count: > 0 } ohne) FreundMeldung.Text = Üf($"Den Namen „{ohne[0]}“ kennt Mojang nicht."); }
}
