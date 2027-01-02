using System.IO;
using System.Windows;
using System.Windows.Controls;

namespace FlintClient;

/// <summary>Die Hilfe nach einem Absturz: was wahrscheinlich schuld ist und was man dagegen tun kann. Nichts davon verlässt den PC.</summary>
public partial class Hauptfenster
{
    Absturz? absturz; Konto absturzKonto = null!; string absturzProfil = "";

    void ZeigeAbsturz(Profil p, Absturz a, Konto konto)
    {
        (absturz, absturzKonto, absturzProfil) = (a, konto, p.Id); var b = a.Befund;
        AbsturzText.Text = Üf($"„{p.Name}“ ist abgestürzt. {b.Text}"); AbsturzMeldung.Text = ""; AbsturzTun.Children.Clear();
        Profil Jetzt() => profile.Find(x => x.Id == p.Id) ?? p;
        foreach (var t in b.Schuld.Take(3)) Hilf(Üf($"„{t.Name}“ ausschalten"), k => { k.IsEnabled = false; AbsturzMeldung.Text = Schalte(Jetzt(), t) is { Length: > 0 } h ? h : Üf($"„{t.Name}“ ist aus. Einschalten kannst du ihn auf der Profilseite."); });
        if (b.Ursache == Ursache.Speicher)
        {
            var hat = p.Ram != 0 ? p.Ram : ram != 0 ? ram : Core.Empfohlen(p.V, p.Loader); var neu = (int)Math.Min(hat + 2, Core.PcRam >> 30 >> 1);
            if (neu > hat) Hilf(Üf($"{neu} GB statt {hat} GB geben"), k => { k.IsEnabled = false; core.Save(Jetzt() with { Ram = neu }); LiesProfile(); AbsturzMeldung.Text = Üf($"Das Profil bekommt jetzt {neu} GB."); });
            else AbsturzText.Text += Üf($" Es hat schon {hat} GB, mehr verträgt dieser PC nicht. Nimm eine kleinere Sichtweite oder schalte Mods aus.");
        }
        if (b.Ursache == Ursache.PcSpeicher) Hilf(Ü("Arbeitsspeicher ändern"), _ => { VorDieFrage(); Formular(Jetzt(), WDetails); });
        if (b.Ursache == Ursache.Flint) Hilf(Ü("Flint ausschalten"), _ => { VorDieFrage(); Formular(Jetzt(), WDetails); });
        if (b.Ursache == Ursache.Lader) Hilf(Ü("Mod-Loader erneuern"), async k => { var q = Jetzt(); if (await Arbeite(() => core.Install(q with { LoaderVersion = "" }, ram, Fortschritt), true)) { k.IsEnabled = false; AbsturzMeldung.Text = Ü("Der Mod-Loader ist jetzt die empfohlene Fassung."); } else AbsturzMeldung.Text = Meldung.Text; });
        if (b.Seite is { } seite) Hilf(Ü("Treiber holen"), _ => Öffne(seite));
        BerichtAuf.IsEnabled = a.Datei != null; BerichtKopie.IsEnabled = a.Inhalt.Trim() != "";
        Unterbrich(); frageKnopf = Ü("Noch mal starten"); beiJa = () => { Wähle(Jetzt()); Start(this, new RoutedEventArgs()); };
        Schritt(WAbsturz); Meldung.Text = Üf($"{p.Name} ist abgestürzt.");
        if (b.Fehlt is { } fehlt) BieteAn(Jetzt(), a, fehlt);
    }

    void Hilf(string text, Action<Button> tun)
    {
        var k = new Button { Content = text, Margin = new(0, 0, 8, 8) };
        k.Click += (_, _) => { try { tun(k); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { AbsturzMeldung.Text = e.Message; k.IsEnabled = true; } };
        AbsturzTun.Children.Add(k);
    }

    /// <summary>Der Knopf kommt erst, wenn es den Mod wirklich gibt.</summary>
    async void BieteAn(Profil p, Absturz a, string id)
    {
        if (!await core.GibtEs(p, id) || absturz != a) return;
        Hilf(Üf($"„{id}“ installieren"), async k =>
        {
            var hinweis = ""; k.IsEnabled = false;
            if (await Arbeite(async () => hinweis = await core.HoleFehlenden(p, id, ram, Fortschritt), true)) { AbsturzMeldung.Text = hinweis != "" ? hinweis : Üf($"„{id}“ ist installiert. Starte noch einmal."); Meldung.Text = ""; } else { AbsturzMeldung.Text = Meldung.Text; k.IsEnabled = true; }
        });
        var neu = AbsturzTun.Children[^1]; AbsturzTun.Children.Remove(neu); AbsturzTun.Children.Insert(0, neu); // das hilft am besten, deshalb vorn
    }

    string Schalte(Profil p, ModDatei t) => core.Inhalte(p, "mods").Concat(core.Inhalte(p, "flint")).FirstOrDefault(x => x.An == true && Path.GetFileName(x.Pfad).Equals(t.Datei, StringComparison.OrdinalIgnoreCase)) is { } x ? core.Schalte(p, x, false) : throw new IOException(Ü("Die Datei ist nicht mehr da."));

    void BerichtÖffnen(object s, RoutedEventArgs e) { if (absturz?.Datei is { } f && File.Exists(f)) Öffne(f); else AbsturzMeldung.Text = Ü("Die Datei ist nicht mehr da."); }

    void BerichtKopieren(object s, RoutedEventArgs e)
    {
        try { Clipboard.SetDataObject(core.Kopierbar(profile.Find(x => x.Id == absturzProfil) ?? P!, absturz!, absturzKonto), true); AbsturzMeldung.Text = Ü("Kopiert. Dein Name und dein Konto stehen nicht darin."); }
        catch (System.Runtime.InteropServices.COMException) { AbsturzMeldung.Text = Ü("Die Zwischenablage ist gerade belegt, versuche es noch einmal."); }
    }
}
