using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;

namespace FlintClient;

/// <summary>Eine Zeile in der Versionsliste</summary>
public sealed record Eintrag(McVersion V)
{
    public string Titel => V.Id;
    public string Datum => V.Date.ToString("d. MMM yyyy", Sprache.Land);
}

/// <summary>Ein Profil in der Übersicht und in der Auswahl unten</summary>
public sealed record Karte(Profil P, string Kurz, string Status, ImageSource? Bild)
{
    public string Titel => P.Name;
    public BitmapScalingMode Kanten => Für(P);
    /// <summary>Blöcke bleiben pixelig, das Bild eines Modpacks nicht.</summary>
    public static BitmapScalingMode Für(Profil p) => p.Bild == Core.EigenesBild ? BitmapScalingMode.HighQuality : BitmapScalingMode.NearestNeighbor;
    public string SpielenName => Üf($"{Titel} spielen");
    public string BearbeitenName => Üf($"{Titel} bearbeiten");
    // Für Vorleseprogramme: ein lesbarer Name, und gleiche Zeilen gelten nicht als dieselbe, sonst merkt sich Windows die Knöpfe der vorigen Liste
    public bool Equals(Karte? x) => ReferenceEquals(this, x); public override int GetHashCode() => base.GetHashCode();
    public override string ToString() => Titel;
}

/// <summary>Eine Kachel auf der Profilseite. Neuer: die neueste Fassung, falls es eine gibt.</summary>
public sealed record Kachel(Inhalt X, ImageSource? Bild, Mod? Neuer)
{
    static Visibility Wenn(bool da) => da ? Visibility.Visible : Visibility.Collapsed;
    public string Titel => X.Name;
    public string Zusatz => X.Zusatz != "" ? X.Zusatz : Ü("wählen");
    public string Buchstabe => Bild == null && Titel.Length > 0 && Pixel.Kennt(Titel[..1].ToUpper()) ? Titel[..1].ToUpper() : "";
    public bool An => X.An == true;
    public double Deckkraft => X.An == false || X.Ersetzt ? .55 : 1;
    public bool Öffenbar => X.An == null && !X.Ersetzt;
    public double Bildbreite => X.Pfad.EndsWith(".png") ? 80 : 46;
    public Visibility SchalterDa => Wenn(X.An != null);
    public Visibility UpdateDa => Wenn(Neuer != null);
    public Visibility FassungDa => Wenn(X.Mod != null);
    public Visibility ZusatzDa => Wenn(X.Mod == null && X.Zusatz != "");
    public Visibility WegDa => Wenn(X.An != null);
    public string SchalterName => Üf($"{Titel} eingeschaltet");
    public string UpdateName => Üf($"{Titel} aktualisieren auf {Neuer?.File}");
    public string FassungName => Üf($"{Titel}: Fassung wählen");
    public string WegName => Üf($"{Titel} entfernen");
    public bool Equals(Kachel? x) => ReferenceEquals(this, x); public override int GetHashCode() => base.GetHashCode();
    public override string ToString() => Titel;
}

/// <summary>Ein Treffer im Browser von Modrinth oder CurseForge</summary>
public sealed record Zeile(string Titel, string Zusatz, string Text, string? Bild, string Knopf, bool An, Hit Hit)
{
    public string Buchstabe => Titel.Length > 0 && Pixel.Kennt(Titel[..1].ToUpper()) ? Titel[..1].ToUpper() : "";
    public string Aktion => $"{Titel}: {Knopf}";
    public bool Equals(Zeile? x) => ReferenceEquals(this, x); public override int GetHashCode() => base.GetHashCode();
    public override string ToString() => Titel;
}

public partial class Hauptfenster : Window
{
    const string StoreLauncher = "Microsoft.4297127D64EC6_8wekyb3d8bbwe";
    readonly Core core;
    readonly string data;
    List<McVersion> versionen = [];
    readonly List<Hit> treffer = [];
    /// <summary>Wofür treffer gilt: Profil, Anbieter und Suchtext.</summary>
    string gesucht = "";
    /// <summary>Frühere Einstellung für alle Profile, sie gilt weiter für Profile ohne eigene.</summary>
    readonly int ram;
    int suchlauf;
    bool mehrDa, beschäftigt, füllt;
    /// <summary>Alle Profile, zuletzt gestartete zuerst</summary>
    List<Profil> profile = [];
    /// <summary>Das gewählte Profil. Vor dem allerersten Installieren ist es nur ein Vorschlag und liegt noch nicht auf der Platte.</summary>
    Profil? P;
    /// <summary>Was unter „Profile“ zu sehen ist: alle, eines davon oder das Erstellen in Schritten</summary>
    FrameworkElement ansicht = null!;
    /// <summary>Bereich der Profilseite, siehe Core.Inhalte</summary>
    string bereich = "flint";
    string gruppe = "";
    /// <summary>Je Profil und Ordner: zu welcher Datei es etwas Neueres gibt</summary>
    Dictionary<string, Dictionary<string, Mod>> updates = []; DateTime gefragt;

    bool Installiert => P != null && core.Installed(P.Id);
    Source? Anbieter => TModrinth.IsChecked == true ? Source.Modrinth : TCurse.IsChecked == true ? Source.CurseForge : null;

    public Hauptfenster(Core core, string data)
    {
        this.core = core; this.data = data;
        InitializeComponent();
        ansicht = PListe;
        ram = int.TryParse(Lies("ram.txt"), out var r) ? r : 0;
        SchließtAn.IsChecked = Schließt; EintragAn.IsChecked = core.ServerEintragen; DiscordSchalter.IsChecked = Lies("discord.txt") != "aus"; DiscordTeil.Visibility = Discord.AppId == "" ? Visibility.Collapsed : Visibility.Visible;
        foreach (var (id, name) in Sprache.Alle) Sprachen.Children.Add(Wahl("sprache", name, id == (Englisch ? "en" : "de"), () => Schreibe("sprache.txt", id)));
        foreach (var an in new[] { true, false }) Animation.Children.Add(Wahl("bewegt", an ? Ü("Bewegt") : Ü("Standbild"), an == Bewegt, () => { Schreibe("bewegt.txt", an ? "an" : "aus"); Bewegung(); }));
        SpielerName.Text = Lies("spieler.txt"); Datenordner.Text = data;
        ZeigeKonto();
        BaueServer(); BaueFreunde();
        if (Glas.Möglich) Grund.Effect = glas;
        Activated += (_, _) => { Bewegung(); Ordne(); LiesWahl(false); if (bereit) _ = LadeSkin(); if (PProfil.IsVisible) ZeigeKopf(); };
        Deactivated += (_, _) => Bewegung();
        SizeChanged += (_, _) => { springe = true; Ordne(); if (!läuft) Bühne.Bewege(0); };
        LayoutUpdated += (_, _) => { if (!läuft) { glas.Miss(Grund, Draußen); glas.Fließe(); } };
        PreviewKeyDown += (_, e) => { if (e.Key != System.Windows.Input.Key.Escape || !Fänger.IsVisible && !Dialog.IsVisible) return; if (Fänger.IsVisible) Ordne(); else Abbrechen(this, e); e.Handled = true; };
        Loaded += async (_, _) => { await Task.WhenAll(Laden(), LadeSzene()); ZeigeNeues(); await SucheFassung(); };
    }

    RadioButton Wahl(string gruppe, string text, bool an, Action tun)
    {
        var b = new RadioButton { Content = text, GroupName = gruppe, IsChecked = an, Style = (Style)Resources["Wahl"] };
        b.Checked += (_, _) => tun();
        return b;
    }

    void Schreibe(string name, string text) { Directory.CreateDirectory(data); File.WriteAllText(Path.Combine(data, name), text); }

    string Lies(string name) => File.Exists(Path.Combine(data, name)) ? File.ReadAllText(Path.Combine(data, name)).Trim() : "";

    async Task Laden()
    {
        Aktiv(false);
        Meldung.Text = Ü("Lade Versionsliste …");
        try { versionen = await core.Versions(); Meldung.Text = ""; }
        catch (Exception e) { Meldung.Text = Ü("Versionsliste nicht erreichbar: ") + e.Message; }
        LiesProfile();
        if ((profile.FirstOrDefault() ?? (versionen.Find(v => v.Type == "release") is { } neu ? Core.Standard(neu, neu.Loaders[0]) : null)) is { } p) Wähle(p);
        Aktiv(true);
    }

    async Task SucheFassung()
    {
        var text = "";
        try { if (await Task.Run(core.LadeFassung) is { } nummer) text = Üf($"Flint {nummer} ist geladen und beim nächsten Öffnen da."); }
        catch (UnauthorizedAccessException) { text = Ü("Es gibt eine neue Version von Flint. In diesem Ordner darf Flint sich nicht selbst erneuern, lege FlintClient.exe zum Beispiel auf den Desktop."); }
        catch (Exception) { } // kein Internet oder GitHub gestört: Flint läuft einfach so weiter
        if (text != "" && !beschäftigt) Meldung.Text = text;
    }

    // ---- Seiten, Glas und Bewegung ----

    static readonly Point Draußen = new(-9999, -9999);
    readonly GlasEffekt glas = new();
    bool läuft, springe, unterwegs;
    TimeSpan letztes;

    void Seite(object s, RoutedEventArgs e)
    {
        if (Profilliste == null) return; // das Fenster wird noch gebaut
        if (!beschäftigt) Meldung.Text = "";
        Ordne();
        if (SProfile.IsChecked == true && ansicht == PListe) ZeigeProfile();
        if (SGarderobe.IsChecked == true) { SkinAntwort.Text = UmhangAntwort.Text = KleiderMeldung.Text = ""; ZeigeRegale(); }
    }

    /// <summary>Wechselt unter „Profile“ zwischen Übersicht, Profilseite und Erstellen.</summary>
    void Zeig(FrameworkElement neu)
    {
        if (!beschäftigt) Meldung.Text = "";
        ansicht = neu;
        if (SProfile.IsChecked != true) SProfile.IsChecked = true; else Ordne();
        if (neu == PListe) ZeigeProfile();
    }

    void ZurListe(object s, RoutedEventArgs e) => Zeig(PListe);

    /// <summary>Zeigt die Flächen, die zur gewählten Seite gehören, oder statt der großen Fläche die Profilliste.</summary>
    void Ordne(bool liste = false)
    {
        var nr = SStart.IsChecked == true ? 0 : SProfile.IsChecked == true ? 1 : SOptionen.IsChecked == true ? 2 : 3;
        void Sichtbar(FrameworkElement e, bool an)
        {
            if (e.Visibility == Visibility.Visible == an) return;
            e.Visibility = an ? Visibility.Visible : Visibility.Collapsed;
            e.BeginAnimation(OpacityProperty, an && läuft ? new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(380)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseIn } } : null); // erst kommt das Glas, dann die Schrift
        }
        foreach (var x in new[] { PListe, PProfil }) Sichtbar(x, nr == 1 && ansicht == x);
        var dialog = nr == 1 && ansicht == Dialog;
        VersionsRaum.Height = Math.Clamp(ActualHeight - 400, 200, 350); PaketRaum.Height = VersionsRaum.Height + 30;
        Sichtbar(POptionen, nr == 2); Sichtbar(PGarderobe, nr == 3); Sichtbar(Drehknopf, nr == 3); Sichtbar(Dialog, dialog && !liste); Sichtbar(Blatt, nr > 0 && !dialog && !liste); Sichtbar(Ordner, nr == 0 && !liste); Sichtbar(Profilliste, liste); Sichtbar(Fänger, liste); Sichtbar(Neues, neues && nr == 0 && !liste && !Abgemeldet); Sichtbar(LauncherFehlt, nr == 0 && Core.AppId == "" && Launcher() == null); Sichtbar(Favorit, nr == 0 && !liste && Core.AppId != "" && !Abgemeldet); Sichtbar(Willkommen, nr == 0 && !liste && Abgemeldet);
        Lava.Visibility = PProfil.Visibility == Visibility.Visible && !liste ? Visibility.Hidden : Visibility.Visible; // dort sitzt der Knopf oben beim Namen
        Bühne.Streifen = nr == 3 ? ActualWidth < 1200 ? 330 : 400 : 262; // in der Garderobe brauchen Flügel und Haustier Platz
        Blatt.Margin = new(nr == 1 && ActualWidth < 1200 ? 0 : Bühne.Streifen, 74, 0, 86);
        Kennzahlen.Visibility = ActualHeight < 720 ? Visibility.Collapsed : Visibility.Visible;
        Bühne.Fahre(nr == 3 ? 4 : nr == 2 ? 3 : nr == 1 && ansicht == PProfil ? 2 : nr);
        if (!läuft) Bühne.Bewege(0);
        FrageServer(); FrageFreunde(); if (nr == 3) _ = HoleFrei();
    }

    void ListeZu(object s, MouseButtonEventArgs e) => Ordne();
    void ZuOptionen(object s, RoutedEventArgs e) => SOptionen.IsChecked = true;
    void ZurGarderobe(object s, RoutedEventArgs e) => SGarderobe.IsChecked = true;
    void Minimieren(object s, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    void Maximieren(object s, RoutedEventArgs e) => WindowState = WindowState == WindowState.Maximized ? WindowState.Normal : WindowState.Maximized;
    void Schließen(object s, RoutedEventArgs e) => Close();

    bool Bewegt => Lies("bewegt.txt") != "aus";

    /// <summary>Bewegt wird nur, solange das Fenster vorne ist, damit das Spiel die volle Leistung bekommt.</summary>
    void Bewegung()
    {
        var an = IsActive && Bewegt;
        if (an == läuft) return;
        läuft = an;
        if (an) CompositionTarget.Rendering += NächstesBild; else { CompositionTarget.Rendering -= NächstesBild; Bühne.Bewege(0); glas.Miss(Grund, Draußen); glas.Fließe(); }
    }

    void NächstesBild(object? s, EventArgs e)
    {
        var jetzt = ((RenderingEventArgs)e).RenderingTime; var dt = (jetzt - letztes).TotalSeconds;
        if (dt < (unterwegs ? .001 : .03)) return; // in Ruhe reichen 30 Bilder, fließendes Glas bekommt alle
        letztes = jetzt; dt = Math.Min(dt, .1);
        Bühne.Bewege(dt);
        glas.Miss(Grund, IsMouseOver ? Mouse.GetPosition(Grund) : Draußen);
        unterwegs = glas.Fließe(springe ? 0 : dt); springe = false; // beim Ziehen am Fensterrand muss das Glas sofort mit
    }

    // ---- Alle Profile ----

    /// <summary>zuletzt.txt nennt die Profile in der Reihenfolge, in der sie gestartet wurden.</summary>
    void LiesProfile()
    {
        var zuletzt = Lies("zuletzt.txt").Split('\n', StringSplitOptions.TrimEntries).ToList();
        profile = [.. core.Profile(versionen).OrderBy(p => zuletzt.IndexOf(p.Id) is >= 0 and var i ? i : int.MaxValue).ThenBy(p => p.Name)];
        if (P is { } alt) P = profile.Find(p => p.Id == alt.Id) ?? P;
    }

    void Merke(string id) => Schreibe("zuletzt.txt", string.Join('\n', profile.Select(p => p.Id).Prepend(id).Distinct()));

    static string LoaderName(Loader l) => l switch { Loader.LegacyFabric => "Legacy Fabric", _ => "" + l };

    static string Vor(DateTime? wann) => wann is not { } w ? Ü("Noch nie gespielt") : (DateTime.Now - w) switch
    {
        { TotalMinutes: < 2 } => Ü("Gerade eben"), { TotalHours: < 1 } t => Üf($"Vor {(int)t.TotalMinutes} Minuten"), { TotalHours: < 2 } => Ü("Vor einer Stunde"), { TotalDays: < 1 } t => Üf($"Vor {(int)t.TotalHours} Stunden"), { TotalDays: < 2 } => Ü("Gestern"), { TotalDays: < 30 } t => Üf($"Vor {(int)t.TotalDays} Tagen"), _ => "Am " + w.ToString("d. MMMM yyyy", Sprache.Land),
    };

    Karte Zeichne(Profil p) { var (kurz, stand) = ($"{p.V.Id}, {LoaderName(p.Loader)}", core.Installed(p.Id) ? Vor(core.Gespielt(p.Id).Zuletzt) : Ü("Nicht installiert")); return new(p, kurz, $"{kurz}, {char.ToLower(stand[0])}{stand[1..]}", Bildchen(p)); }

    void ProfileFiltern(object s, TextChangedEventArgs e) { ProfilSucheHinweis.Visibility = ProfilSuche.Text == "" ? Visibility.Visible : Visibility.Hidden; ZeigeKarten(); }

    void ZeigeProfile()
    {
        var gruppen = profile.Select(p => p.Gruppe).Where(g => g != "").Distinct().Order().ToList();
        if (!gruppen.Contains(gruppe)) gruppe = "";
        Gruppen.Children.Clear();
        foreach (var g in gruppen.Prepend(""))
        {
            var k = new RadioButton { Style = (Style)Resources["Punkt"], GroupName = "gruppe", Tag = g == "" ? "▦" : "⌸", Content = new TextBlock { Text = g == "" ? Ü("Alle") : g, TextTrimming = TextTrimming.CharacterEllipsis }, DataContext = "" + profile.Count(p => g == "" || p.Gruppe == g), IsChecked = g == gruppe };
            System.Windows.Automation.AutomationProperties.SetName(k, g == "" ? Ü("Alle Profile") : Ü("Gruppe ") + g);
            k.Checked += (_, _) => { gruppe = g; ZeigeKarten(); }; // die Knöpfe bleiben stehen, sonst verliert die Tastatur den Fokus
            Gruppen.Children.Add(k);
        }
        ZeigeKarten();
    }

    void ZeigeKarten()
    {
        Karten.ItemsSource = profile.Where(p => (gruppe == "" || p.Gruppe == gruppe) && (p.Name + " " + p.V.Id + " " + p.Loader).Contains(ProfilSuche.Text.Trim(), StringComparison.OrdinalIgnoreCase)).Select(Zeichne).ToList();
        KeinProfil.Text = Karten.Items.Count > 0 ? "" : profile.Count == 0 ? Ü("Hier erscheinen deine Profile. Jedes hat eigene Mods, Welten und Einstellungen.") : Ü("Dazu gibt es kein Profil.");
    }

    void ProfilÖffnen(object s, RoutedEventArgs e) { Wähle(((Karte)((Button)s).Tag).P); ZeigProfil("mods"); }
    void ProfilSpielen(object s, RoutedEventArgs e) { Wähle(((Karte)((Button)s).Tag).P); Start(s, e); }

    /// <summary>Ab hier gilt alles für dieses Profil: Spielen, Mods, Ordner.</summary>
    void Wähle(Profil p) { P = p; Aktiv(!beschäftigt); if (PProfil.IsVisible) { ZeigeKopf(); ZeigeInhalt(); } }

    void ProfileZeigen(object s, RoutedEventArgs e)
    {
        if (profile.Count == 0) { Erstellen(s, e); return; }
        füllt = true; Profile.ItemsSource = profile.Select(Zeichne).ToList(); Profile.SelectedIndex = profile.FindIndex(p => p.Id == P?.Id); füllt = false;
        Ordne(true);
    }

    void ProfilGewählt(object s, SelectionChangedEventArgs e) { if (!füllt && Profile.SelectedItem is Karte k) { Ordne(); Wähle(k.P); } }

    // ---- Profil erstellen und bearbeiten, Schritt für Schritt ----

    /// <summary>Welches Profil gerade bearbeitet wird, null = ein neues</summary>
    Profil? alt;
    McVersion? neueVersion;
    Loader neuerLoader;
    int neuerRam;
    /// <summary>neueFassung: feste Fassung des Mod-Loaders, leer = die empfohlene. vorschlag: Name, den wir selbst eingetragen haben.</summary>
    string neuesBild = "", neueFassung = "", vorschlag = "";
    FrameworkElement schritt = null!;

    void Erstellen(object s, RoutedEventArgs e) { alt = null; Schritt(WNeu); }
    void EigenesProfil(object s, RoutedEventArgs e) => Formular(null, WVersion);
    /// <summary>Die Knöpfe beim Namen springen gleich zum passenden Schritt, der steht in ihrer Uid.</summary>
    void ProfilBearbeiten(object s, RoutedEventArgs e) => Formular(((Button)s).Tag is Karte k ? k.P : P, ((Button)s).Uid switch { "WVersion" => WVersion, "WLoader" => WLoader, _ => WDetails });
    void Abbrechen(object s, RoutedEventArgs e) { if (schritt == WFrage || schritt == WAbsturz) VorDieFrage(); else Zeig(alt != null && alt.Id == P?.Id ? PProfil : PListe); }
    void ZurückGeklickt(object s, RoutedEventArgs e) { if (schritt == WFrage || schritt == WAbsturz) VorDieFrage(); else Schritt(schritt == WDetails ? WLoader : schritt == WLoader ? WVersion : WNeu); }
    void WeiterGeklickt(object s, RoutedEventArgs e) { if (schritt == WFrage || schritt == WAbsturz) { var tun = beiJa; VorDieFrage(); tun(); } else if (schritt == WCode) CodeNehmen(); else if (alt != null || schritt == WDetails) ProfilSpeichern(); else if (neueVersion != null) Schritt(schritt == WVersion ? WLoader : WDetails); }

    void Formular(Profil? p, FrameworkElement start)
    {
        alt = p; neuesBild = p?.Bild ?? Core.Blöcke[Random.Shared.Next(Core.Blöcke.Length)]; neuerRam = p?.Ram ?? 0; vorschlag = "";
        ProfilName.Text = p?.Name ?? ""; ProfilGruppe.Text = p?.Gruppe ?? gruppe; FlintAn.IsChecked = p?.Flint ?? true; Suche.Text = "";
        Bilder.Children.Clear();
        foreach (var b in p?.Bild == Core.EigenesBild ? Core.Blöcke.Prepend(Core.EigenesBild) : Core.Blöcke)
        {
            var bild = b == Core.EigenesBild ? Bildchen(p!) : Block(b); var k = new RadioButton { Content = bild, IsChecked = b == neuesBild, Style = (Style)Resources["Block"] };
            System.Windows.Automation.AutomationProperties.SetName(k, Ü("Bild ") + b);
            void Nimm() { neuesBild = b; NeuesBild.Source = bild; RenderOptions.SetBitmapScalingMode(NeuesBild, b == Core.EigenesBild ? BitmapScalingMode.HighQuality : BitmapScalingMode.NearestNeighbor); }
            if (b == neuesBild) Nimm();
            k.Checked += (_, _) => Nimm(); Bilder.Children.Add(k);
        }
        neueVersion = null;
        if ((p?.V ?? versionen.Find(v => v.Type == "release")) is { } v) { NimmVersion(v, p?.Loader ?? v.Loaders[0]); neueFassung = p?.LoaderVersion ?? ""; (v.Type == "release" ? FRelease : v.Type == "snapshot" ? FSnapshot : FAlt).IsChecked = true; }
        Schritt(start);
    }

    void Schritt(FrameworkElement neu)
    {
        schritt = neu;
        foreach (FrameworkElement x in Schritte.Children) x.Visibility = x == neu ? Visibility.Visible : Visibility.Collapsed;
        DialogTitel.Text = (string)neu.Tag; var frage = neu == WFrage || neu == WAbsturz; Zurück.Content = neu == WFrage ? Ü("Abbrechen") : neu == WAbsturz ? Ü("Schließen") : Ü("Zurück"); Fertig.IsDefault = !frage; Fertig.Content = frage ? frageKnopf : alt != null ? Ü("Speichern") : neu == WDetails ? Ü("Profil erstellen") : Ü("Weiter");
        if (neu == WCode) Fertig.Content = Ü("Profil erstellen"); Fertig.IsEnabled = !beschäftigt; Fuß.Visibility = neu == WNeu ? Visibility.Collapsed : Visibility.Visible; Zurück.Visibility = alt != null && neu == WVersion ? Visibility.Collapsed : Visibility.Visible; Fertig.Visibility = neu == WPakete || neu == WLauncher ? Visibility.Collapsed : Visibility.Visible;
        if (neu == WVersion) Zeige(); else if (neu == WLoader) ZeigeLoader(); else if (neu == WDetails) ZeigeDetails();
        if (ansicht != Dialog || SProfile.IsChecked != true) Zeig(Dialog);
        if (neu == WVersion) { Suche.Focus(); if (Liste.SelectedItem is { } da) Liste.ScrollIntoView(da); }
        if (neu == WDetails) { ProfilName.Focus(); ProfilName.SelectAll(); }
        if (frage) Zurück.Focus();
        if (neu == WPakete) { PaketSuche.Focus(); ZeigePakete(); }
    }

    // Rückfrage im selben Fenster. Wer stattdessen oben woandershin klickt, hat nichts ausgelöst.
    Action beiJa = null!, vorDieFrage = null!;
    string frageKnopf = "";

    void Frage(string titel, string text, string ja, Action tun)
    {
        Unterbrich(); beiJa = tun; frageKnopf = ja; WFrage.Tag = titel; WFrage.Text = text;
        Schritt(WFrage);
    }

    /// <summary>Merkt sich, was gerade zu sehen ist, auch eine noch offene Rückfrage. vorDieFrage stellt es wieder her.</summary>
    void Unterbrich()
    {
        var (seite, sicht, stand, ja, davor, knopf) = (new[] { SStart, SProfile, SOptionen, SGarderobe }.First(x => x.IsChecked == true), ansicht, schritt, beiJa, vorDieFrage, frageKnopf);
        vorDieFrage = () => { (beiJa, vorDieFrage, frageKnopf) = (ja, davor, knopf); if (sicht == Dialog && seite == SProfile) { Schritt(stand); return; } schritt = stand; ansicht = sicht; if (seite.IsChecked != true) seite.IsChecked = true; else Ordne(); };
    }

    void VorDieFrage() => vorDieFrage();

    void Filtern(object s, RoutedEventArgs e) { if (IsLoaded) Zeige(); }

    void Zeige()
    {
        SucheHinweis.Visibility = Suche.Text == "" ? Visibility.Visible : Visibility.Hidden;
        bool Passt(McVersion v) => FRelease.IsChecked == true ? v.Type == "release" : FSnapshot.IsChecked == true ? v.Type == "snapshot" : v.Type.StartsWith("old_");
        var liste = versionen.Where(v => Passt(v) && v.Id.Contains(Suche.Text.Trim(), StringComparison.OrdinalIgnoreCase)).Select(v => new Eintrag(v)).ToList();
        füllt = true; Liste.ItemsSource = liste; Liste.SelectedItem = liste.Find(e => e.V == neueVersion); füllt = false;
        NichtsGefunden.Text = versionen.Count == 0 ? Ü("Die Versionsliste ist gerade nicht erreichbar. Prüfe dein Internet und öffne Flint noch einmal.") : Ü("Dazu gibt es keine Version.");
        NichtsGefunden.Visibility = liste.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    void VersionGewählt(object s, SelectionChangedEventArgs e) { if (!füllt && Liste.SelectedItem is Eintrag k) NimmVersion(k.V, k.V.Loaders.Contains(neuerLoader) ? neuerLoader : k.V.Loaders[0]); }

    void NimmVersion(McVersion v, Loader l) { if (v != neueVersion || l != neuerLoader) neueFassung = ""; neueVersion = v; neuerLoader = l; }

    /// <summary>Alle Mod-Loader, auch die, die es für diese Version nicht gibt. Legacy Fabric nimmt für alte Versionen den Platz von Fabric ein.</summary>
    void ZeigeLoader()
    {
        var v = neueVersion!; LoaderWahl.Children.Clear();
        foreach (var (l, bild) in new[] { (Loader.Vanilla, "grass_block_side"), (v.Loaders.Contains(Loader.LegacyFabric) ? Loader.LegacyFabric : Loader.Fabric, "loom_front"), (Loader.Forge, "anvil"), (Loader.NeoForge, "smithing_table_front") })
        {
            var da = v.Loaders.Contains(l);
            var k = new RadioButton { Content = LoaderName(l), DataContext = !da ? Ü("Nicht verfügbar") : l == v.Loaders[0] && l != Loader.Vanilla ? Ü("Empfohlen") : l == Loader.Vanilla ? Ü("Ohne Mods") : Ü("Verfügbar"), Tag = Block(bild), IsEnabled = da, IsChecked = l == neuerLoader, Style = (Style)Resources["Loaderkachel"] };
            System.Windows.Automation.AutomationProperties.SetName(k, (string)k.Content);
            k.Checked += (_, _) => { NimmVersion(v, l); ZeigeLoaderText(); }; LoaderWahl.Children.Add(k);
        }
        ZeigeLoaderText();
    }

    void ZeigeLoaderText()
    {
        FassungText.Text = neueFassung == "" ? Üf($"{LoaderName(neuerLoader)}, immer die empfohlene Fassung") : $"{LoaderName(neuerLoader)} {neueFassung}";
        LoaderFassung.Visibility = neuerLoader == Loader.Vanilla ? Visibility.Collapsed : Visibility.Visible;
        Info.Text = neuerLoader switch
        {
            Loader.Forge => Ü("Die passenden Performance-Mods kommen automatisch dazu. Forge lebt von Spenden: patreon.com/LexManos"),
            Loader.LegacyFabric => Ü("Für diese alte Version gibt es kaum Performance-Mods. Das Flint-Menü und schnelle Java-Einstellungen bekommst du trotzdem."),
            Loader.Vanilla => Ü("Minecraft ohne Mods. Das Flint-Menü ist trotzdem dabei") + (neueVersion!.Date > new DateTime(2025, 12, 12) ? "." : Ü(", aber Module wie Koordinaten und Zoom brauchen in dieser Version einen Mod-Loader.")), // erst nach 1.21.11 liefert Mojang lesbare Namen
            _ => Ü("Die passenden Performance-Mods kommen automatisch dazu."),
        };
    }

    async void LoaderFassungWählen(object s, RoutedEventArgs e)
    {
        var (v, l) = (neueVersion!, neuerLoader); var menü = Menü(s);
        void Eintrag(string text, string fassung) { var i = new MenuItem { Header = text, IsEnabled = fassung != neueFassung }; i.Click += (_, _) => { neueFassung = fassung; ZeigeLoaderText(); }; menü.Items.Add(i); }
        try { var alle = await Core.LoaderVersions(v, l); menü.Items.Clear(); Eintrag(Ü("Immer die empfohlene Fassung"), ""); foreach (var f in alle.Take(80)) Eintrag(f, f); }
        catch (Exception f) when (f is HttpRequestException or TaskCanceledException or IOException) { menü.IsOpen = false; Meldung.Text = Ü("Die Fassungen lassen sich nicht laden: ") + f.Message; }
    }

    int Standardram(McVersion v) => ram != 0 ? ram : Core.Empfohlen(v, neuerLoader);

    void ZeigeDetails()
    {
        var v = neueVersion!; var name = $"{LoaderName(neuerLoader)} {v.Id}";
        if (ProfilName.Text == "" || ProfilName.Text == vorschlag) ProfilName.Text = vorschlag = name;
        RamRegler.Maximum = Math.Max(2, Core.PcRam >> 30); RamRegler.Value = neuerRam != 0 ? neuerRam : Standardram(v); ZeigeRam();
        FlintText.Text = (neuerLoader == Loader.Vanilla || alt != null && Core.Unberührt(alt) ? Ü("Das Flint-Menü") : Ü("Performance-Mods und das Flint-Menü")) + Ü(", das du im Spiel mit der rechten Umschalttaste öffnest");
    }

    void RamGewählt(object s, RoutedPropertyChangedEventArgs<double> e) { if (neueVersion is { } v) { neuerRam = (int)e.NewValue == Standardram(v) ? 0 : (int)e.NewValue; ZeigeRam(); } }

    void ZeigeRam() => RamText.Text = $"{(int)RamRegler.Value} GB" + ((int)RamRegler.Value == Core.Empfohlen(neueVersion!, neuerLoader) ? Üf($", empfohlen für deinen PC mit {Math.Round(Core.PcRam / (double)(1 << 30))} GB") : "");

    async void ProfilSpeichern(bool sicher = false)
    {
        if (neueVersion is not { } v || beschäftigt) return;
        var name = ProfilName.Text.Trim() is { Length: > 0 } n ? n : Core.Standard(v, neuerLoader).Name; var vorher = alt;
        var p = new Profil(vorher?.Id ?? core.NeueId(name), name, v, neuerLoader, ProfilGruppe.Text.Trim(), neuesBild, neueFassung, neuerRam, FlintAn.IsChecked == true, vorher?.Paket == true);
        var da = vorher != null && core.Installed(p.Id); var wechsel = da && (vorher!.V != p.V || vorher.Loader != p.Loader); var umbau = wechsel || da && (vorher!.LoaderVersion != p.LoaderVersion || vorher.Flint != p.Flint);
        var sichern = da && vorher!.V != p.V && Directory.Exists(Path.Combine(core.InstanceDir(p.Id), "saves")) && Directory.GetDirectories(Path.Combine(core.InstanceDir(p.Id), "saves")).Length > 0;
        if (!sicher && sichern) { Frage(Ü("Version ändern?"), Üf($"In diesem Profil liegen Welten. Minecraft wandelt sie beim Öffnen in {v.Id} um, und mit einer älteren Version können sie kaputtgehen. Flint macht deshalb vorher von jeder Welt eine Kopie. Du findest sie danach unter „Welten“ und kannst sie dort zurückholen."), Ü("Sichern und ändern"), () => ProfilSpeichern(true)); return; }
        if (!umbau) core.Save(p); // beim Umbau erst, wenn die neue Version wirklich da ist
        if (vorher == null) Merke(p.Id);
        LiesProfile(); Wähle(p); ZeigProfil(vorher == null ? "mods" : bereich);
        if (vorher != null && !umbau) { if (da) await Arbeite(() => core.WriteProfile(p, ram)); return; }
        var hinweis = "";
        if (!await Arbeite(async () => { if (sichern) await core.SichereWelten(vorher!, Fortschritt); hinweis = await core.Install(p, ram, Fortschritt, wechsel); }, true)) return;
        if (wechsel && hinweis == "" && core.Inhalte(p, "mods").Any(x => x.Mod == null && x.An == true)) hinweis = Üf($"Selbst hineingelegte Mods tauscht Flint nicht aus. Prüfe, ob sie zu {v.Id} mit {LoaderName(p.Loader)} passen.");
        Meldung.Text = hinweis != "" ? hinweis : Üf($"{name} ist fertig.");
    }

    // ---- Profile von außen: Modpacks, Dateien, andere Launcher ----

    /// <summary>Holt ein Profil und öffnet es. Bis es so weit ist, zeigt die Übersicht unten den Fortschritt.</summary>
    async void Hole(Func<Task<(Profil, string)>> tun)
    {
        if (beschäftigt) return;
        Zeig(PListe); (Profil P, string Hinweis) neu = default;
        if (!await Arbeite(async () => neu = await tun(), true)) return;
        Merke(neu.P.Id); LiesProfile(); Wähle(neu.P); ZeigProfil("mods");
        Meldung.Text = neu.Hinweis != "" ? neu.Hinweis : Üf($"{neu.P.Name} ist fertig.");
    }

    void AusModpack(object s, RoutedEventArgs e) => Schritt(WPakete);

    void AusDatei(object s, RoutedEventArgs e)
    {
        var wahl = new Microsoft.Win32.OpenFileDialog { Title = Ü("Modpack auswählen"), Filter = "Modpacks|*.mrpack;*.noriskpack;*.zip" };
        if (wahl.ShowDialog(this) == true) Hole(() => core.InstallFile(wahl.FileName, null, versionen, ram, Fortschritt));
    }

    async void AusLauncher(object s, RoutedEventArgs e)
    {
        Schritt(WLauncher); Fremde.ItemsSource = null; FremdHinweis.Text = Ü("Suche …");
        ZeigeFremde(await Task.Run(() => Core.Instanzen(Core.Launcherordner)), Ü("Auf diesem PC liegen keine Profile von CurseForge oder Prism am üblichen Ort. Wähle den Ordner selbst, auch der von MultiMC geht."));
    }

    async void FremdOrdner(object s, RoutedEventArgs e)
    {
        var wahl = new Microsoft.Win32.OpenFolderDialog { Title = Ü("Ordner des Launchers oder eines Profils auswählen") };
        if (wahl.ShowDialog(this) == true) ZeigeFremde(await Task.Run(() => Core.Instanzen([wahl.FolderName])), Üf($"In „{wahl.FolderName}“ gibt es keine Profile von CurseForge, Prism oder MultiMC."));
    }

    void ZeigeFremde(List<Fremd> liste, string keine) { Fremde.ItemsSource = liste; FremdHinweis.Text = liste.Count == 0 ? keine : Ü("Flint kopiert Mods, Welten und Einstellungen. Das Original bleibt, wie es ist."); }

    void FremdÜbernehmen(object s, RoutedEventArgs e) { var f = (Fremd)((Button)s).Tag; Hole(async () => (await core.Übernimm(f, versionen, ram, Fortschritt), "")); }

    readonly List<Hit> pakete = [];
    int paketlauf;

    void PaketeSuchen(object s, RoutedEventArgs e) { if (Dialog?.IsVisible == true) ZeigePakete(); }
    void MehrPaketeLaden(object s, RoutedEventArgs e) => ZeigePakete(true);
    async void PaketeFiltern(object s, TextChangedEventArgs e)
    {
        PaketSucheHinweis.Visibility = PaketSuche.Text == "" ? Visibility.Visible : Visibility.Hidden;
        var lauf = ++paketlauf; await Task.Delay(350);
        if (lauf == paketlauf) ZeigePakete();
    }

    async void ZeigePakete(bool weiter = false)
    {
        var lauf = ++paketlauf; var a = PCurse.IsChecked == true ? Source.CurseForge : Source.Modrinth; var gesperrt = a == Source.CurseForge && !core.HasCurseKey;
        if (!weiter) { pakete.Clear(); Pakete.ItemsSource = null; PaketRaum.ScrollToTop(); }
        MehrPakete.Visibility = Visibility.Collapsed; ZumSchlüssel.Visibility = gesperrt ? Visibility.Visible : Visibility.Collapsed; PaketHinweis.Text = gesperrt ? OhneSchlüssel : Ü("Suche …");
        if (gesperrt || versionen.Count == 0) return;
        try
        {
            var neu = await core.Search(a, PaketSuche.Text, versionen[0], Loader.Vanilla, pakete.Count, Art.Modpacks);
            if (lauf != paketlauf) return;
            pakete.AddRange(neu); PaketHinweis.Text = pakete.Count == 0 ? Ü("Dazu gibt es kein Modpack.") : ""; MehrPakete.Visibility = neu.Count == Core.PageSize ? Visibility.Visible : Visibility.Collapsed;
            Pakete.ItemsSource = pakete.Select(h => Treffer(h, false)).ToList();
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException) { if (lauf == paketlauf) PaketHinweis.Text = Ü("Suche fehlgeschlagen: ") + e.Message; }
    }

    static Zeile Treffer(Hit h, bool da) => new(h.Title, $"   {Zahl(h.Downloads)} Downloads", h.Text, h.Icon is { } i && i.StartsWith("https://") ? i : null, da ? Ü("Installiert") : h.Blocked ? Ü("Seite öffnen") : Ü("Installieren"), !da, h);

    /// <summary>Ein Menü unter dem Knopf, das sich gleich füllt</summary>
    static ContextMenu Menü(object knopf) { var m = new ContextMenu { PlacementTarget = (UIElement)knopf, Placement = System.Windows.Controls.Primitives.PlacementMode.Bottom, IsOpen = true }; m.Items.Add(new MenuItem { Header = Ü("Lade Fassungen …"), IsEnabled = false }); return m; }

    async void ProfilKopieren(object s, RoutedEventArgs e)
    {
        Profil? neu = null;
        if (!await Arbeite(async () => neu = await core.Copy(P!, Fortschritt), true)) return;
        Merke(neu!.Id); LiesProfile(); Wähle(neu); Meldung.Text = Üf($"{neu.Name} ist fertig.");
    }

    void ProfilLöschen(object s, RoutedEventArgs e)
    {
        if (P is { } p) Frage(Ü("Profil löschen?"), Üf($"„{p.Name}“ kommt mit allen Mods, Welten und Screenshots in den Papierkorb."), Ü("Löschen"), () => Lösche(p));
    }

    void Lösche(Profil p)
    {
        if (!LauncherZu(() => Lösche(p))) return;
        try { core.Delete(p); Meldung.Text = Üf($"{p.Name} liegt im Papierkorb."); }
        catch (Exception x) when (x is IOException or UnauthorizedAccessException or OperationCanceledException) { Meldung.Text = Ü("Nicht gelöscht: ") + x.Message; }
        P = null; LiesProfile(); var ergebnis = Meldung.Text;
        if ((profile.FirstOrDefault() ?? (versionen.Find(v => v.Type == "release") is { } neu ? Core.Standard(neu, neu.Loaders[0]) : null)) is { } nächstes) Wähle(nächstes);
        Zeig(PListe); Meldung.Text = ergebnis;
    }

    // ---- Die Seite eines Profils ----

    void ZuBereich(object s, RoutedEventArgs e) => ZeigProfil((string)((Button)s).Tag);

    void ZeigProfil(string b)
    {
        TProfil.IsChecked = true; ModSuche.Text = "";
        var knopf = Bereiche.Children.OfType<RadioButton>().First(k => k.Uid == b);
        ansicht = PProfil;
        if (knopf.IsChecked != true) knopf.IsChecked = true; else bereich = b;
        Zeig(PProfil); ZeigeKopf(); ZeigeInhalt();
    }

    void BereichGewählt(object s, RoutedEventArgs e) { bereich = ((RadioButton)s).Uid; if (!PProfil.IsVisible) return; TProfil.IsChecked = true; ModSuche.Text = ""; ModBereich.ScrollToTop(); ZeigeInhalt(); }

    async void ZeigeKopf()
    {
        if (P is not { } p) return;
        Pfad.Text = "/   " + p.Name; Male(KopfBild, p);
        var fremd = !Pixel.Kennt(p.Name); KopfName.Text = fremd ? "" : p.Name; KopfNameFremd.Text = fremd ? p.Name : "";
        KopfVersion.Content = p.V.Id; KopfLoader.Content = $"{LoaderName(p.Loader)} {p.LoaderVersion}".Trim(); KopfGruppe.Content = p.Gruppe != "" ? p.Gruppe : Ü("Keine Gruppe");
        var (zuletzt, dauer) = core.Gespielt(p.Id);
        ZuletztText.Text = Vor(zuletzt); DauerText.Text = dauer.TotalMinutes < 1 ? Ü("Noch keine") : dauer.TotalHours < 1 ? $"{(int)dauer.TotalMinutes} Minuten" : $"{(int)dauer.TotalHours} Std. {dauer.Minutes} Min.";
        var (eigene, feste, groß) = await Task.Run(() => { var fest = core.Mods(p.Id).Count(m => m.Preset); var ordner = Path.Combine(core.InstanceDir(p.Id), "mods"); return ((Directory.Exists(ordner) ? Directory.GetFiles(ordner).Count(f => f.EndsWith(".jar") || f.EndsWith(".jar" + Core.Aus)) : 0) - fest, fest, core.Größe(p.Id)); });
        if (P?.Id != p.Id) return;
        BMods.DataContext = eigene > 0 ? "" + eigene : ""; BFlint.DataContext = feste > 0 ? "" + feste : "";
        GrößeText.Text = groß >= 1 << 30 ? $"{groß / (double)(1 << 30):0.0} GB" : $"{groß >> 20} MB";
    }

    /// <summary>Was der gewählte Bereich im Browser ist, null = dafür gibt es keinen.</summary>
    Art? Suchbar => bereich switch { "mods" => Art.Mods, "resourcepacks" => Art.Resourcepacks, "shaderpacks" => Art.Shaderpacks, _ => null };

    void Reiter(object s, RoutedEventArgs e) { if (PProfil?.IsVisible == true) { ModBereich.ScrollToTop(); ZeigeInhalt(); } }

    async void ModFiltern(object s, TextChangedEventArgs e)
    {
        ModSucheHinweis.Visibility = ModSuche.Text == "" ? Visibility.Visible : Visibility.Hidden;
        if (!PProfil.IsVisible) return;
        var lauf = ++suchlauf;
        await Task.Delay(Suchbar != null && Anbieter != null ? 350 : 120); // nicht bei jedem Buchstaben suchen
        if (lauf == suchlauf) { ModBereich.ScrollToTop(); ZeigeInhalt(); }
    }

    void MehrLaden(object s, RoutedEventArgs e) => ZeigeInhalt(true);

    async void ZeigeInhalt(bool weiter = false)
    {
        if (P is not { } p) return;
        var lauf = ++suchlauf; var b = bereich; var art = Suchbar; var anbieter = art == null ? null : Anbieter;
        var ohneLoader = b is "mods" or "flint" && p.Loader == Loader.Vanilla;
        Anbieterwahl.Visibility = art != null && !ohneLoader ? Visibility.Visible : Visibility.Collapsed;
        Neu.Visibility = b == "flint" && !ohneLoader && p.Flint && !Core.Unberührt(p) ? Visibility.Visible : Visibility.Collapsed;
        ModOrdner.Visibility = b != "flint" && anbieter == null ? Visibility.Visible : Visibility.Collapsed;
        ModSucheHinweis.Text = anbieter == null ? Ü("Suchen") : Üf($"Suchen für {p.V.Id}") + (b == "mods" ? Üf($" mit {LoaderName(p.Loader)}") : "");
        var gesperrt = anbieter == Source.CurseForge && !core.HasCurseKey && !ohneLoader;
        Mehr.Visibility = Hinzufügen.Visibility = Visibility.Collapsed; ZeigeUpdates(p, false);
        ModHinweis.Text = ohneLoader ? Ü("Dieses Profil hat keinen Mod-Loader, deshalb laufen darin keine Mods.") + (p.V.Loaders.Length > 1 ? Ü(" Oben beim Namen kannst du einen auswählen.") : "") : gesperrt ? OhneSchlüssel : "";
        if (anbieter != null || ohneLoader) Kacheln.ItemsSource = null;
        if (anbieter == null || ohneLoader || gesperrt) ModListe.ItemsSource = null;
        if (gesperrt) { Hinzufügen.Content = Ü("Schlüssel eintragen"); Hinzufügen.Visibility = Visibility.Visible; }
        if (ohneLoader || gesperrt) return;
        if (anbieter is { } a) { await ZeigeTreffer(p, a, art!.Value, lauf, weiter); return; }

        List<(Inhalt X, ImageSource? Bild)> alles;
        try { alles = await Task.Run(() => core.Inhalte(p, b).AsParallel().AsOrdered().Select(x => (x, Klein(x.Bild))).ToList()); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or AggregateException) { if (lauf == suchlauf) ModHinweis.Text = Ü("Der Ordner lässt sich gerade nicht lesen: ") + e.Message; return; }
        if (lauf != suchlauf) return; // inzwischen etwas anderes gewählt
        var liste = alles.Where(x => x.X.Name.Contains(ModSuche.Text.Trim(), StringComparison.OrdinalIgnoreCase)).ToList();
        void Fülle() { var neu = updates.GetValueOrDefault(p.Id + "/" + Updateordner(b)); Kacheln.ItemsSource = liste.Select(x => new Kachel(x.X, x.Bild, neu?.GetValueOrDefault(Core.OhneAus(x.X.Pfad)))).ToList(); ZeigeUpdates(p, true); }
        Fülle();
        if (alles.Count == 0 && art != null && core.Installed(p.Id)) { Hinzufügen.Content = art switch { Art.Mods => Ü("Mods hinzufügen"), Art.Resourcepacks => Ü("Texturen hinzufügen"), _ => Ü("Shader hinzufügen") }; Hinzufügen.Visibility = Visibility.Visible; }
        if (liste.Count == 0) ModHinweis.Text = alles.Count > 0 ? Ü("Dazu gibt es hier nichts.") : !core.Installed(p.Id) ? beschäftigt ? Ü("Das Profil wird gerade eingerichtet …") : Ü("Dieses Profil ist noch nicht installiert.") : b switch
        {
            "mods" => Ü("Noch keine eigenen Mods.") + (p.Flint && !Core.Unberührt(p) ? Ü(" Die Performance-Mods sind schon dabei, du findest sie unter „Flint Client“.") : ""),
            "flint" => Core.Unberührt(p) ? Ü("In fertige Modpacks für so alte Versionen mischt Flint keine eigenen Mods, das Spiel könnte abstürzen.") + (p.Flint ? Ü(" Das Flint-Menü öffnest du im Spiel trotzdem mit der rechten Umschalttaste.") : "") : !p.Flint ? Ü("Flint ist für dieses Profil ausgeschaltet. Einschalten kannst du es oben neben „Spielen“.") : p.Paket ? Ü("Hier sind noch keine Mods von Flint. „Neu einrichten“ holt sie dazu, deine eigenen bleiben, wie sie sind.") : Ü("Für diese Version gibt es keine Performance-Mods."),
            "resourcepacks" => Ü("Noch keine Texturen."),
            "shaderpacks" => Ü("Noch keine Shader. Zum Spielen damit braucht das Profil Iris, Oculus oder OptiFine."),
            "datapacks" => Ü("Noch keine Datenpakete. Sie gehören immer zu einer Welt: Lege sie dort in den Ordner „datapacks“."),
            "saves" => Ü("Noch keine Welten."), "screenshots" => Ü("Noch keine Screenshots. Im Spiel machst du sie mit F2."), _ => Ü("Noch keine Protokolle. Sie entstehen beim Spielen."),
        };
        if (DateTime.UtcNow - gefragt > TimeSpan.FromHours(1)) { updates = []; gefragt = DateTime.UtcNow; }
        if (Updateordner(b) is not { Length: > 0 } ordner || updates.ContainsKey(p.Id + "/" + ordner) || beschäftigt) return;
        var merk = updates; var u = merk[p.Id + "/" + ordner] = await core.Updates(p, ordner); // hat sich inzwischen etwas geändert, ist updates schon ein neues
        if (lauf == suchlauf && u.Count > 0) Fülle();
    }

    async Task ZeigeTreffer(Profil p, Source a, Art art, int lauf, bool weiter)
    {
        var ziel = $"{p.V.Id}/{p.Loader}/{art}/{a}/{ModSuche.Text.Trim()}";
        if (ziel != gesucht || weiter)
        {
            if (!weiter) { treffer.Clear(); ModListe.ItemsSource = null; }
            gesucht = "";
            ModHinweis.Text = Ü("Suche …");
            try
            {
                var neu = await core.Search(a, ModSuche.Text, p.V, p.Loader, treffer.Count, art);
                if (lauf != suchlauf) return;
                treffer.AddRange(neu); mehrDa = neu.Count == Core.PageSize; gesucht = ziel;
                ModHinweis.Text = treffer.Count == 0 ? Üf($"Nichts gefunden, das zu {p.V.Id} passt.") : "";
            }
            catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException)
            {
                if (lauf == suchlauf) ModHinweis.Text = Ü("Suche fehlgeschlagen: ") + e.Message;
                return;
            }
        }
        var da = core.Vorhanden(p, art);
        ModListe.ItemsSource = treffer.Select(h => Treffer(h, da.Contains((h.Source, h.Project)))).ToList();
        Mehr.Visibility = mehrDa ? Visibility.Visible : Visibility.Collapsed;
    }

    static string Zahl(long n) => n >= 1_000_000 ? $"{n / 1e6:0.#} Mio." : n >= 1000 ? $"{n / 1000} Tsd." : "" + n;

    async void ModKnopf(object s, RoutedEventArgs e)
    {
        var z = (Zeile)((Button)s).Tag;
        if (ansicht == Dialog) { if (z.Hit.Blocked) { Öffne(z.Hit.Page); Meldung.Text = Ü("Der Autor erlaubt Downloads nur über die CurseForge-Seite. Lade das Modpack dort und wähle es dann unter „Aus einer Datei“."); } else Hole(() => core.InstallPack(z.Hit, versionen, ram, Fortschritt)); return; }
        var p = P!; var hinweis = ""; var art = Suchbar ?? Art.Mods;
        if (z.Hit.Blocked) { Öffne(z.Hit.Page); Meldung.Text = Ü("Der Autor erlaubt Downloads nur über die CurseForge-Seite. Lade die Datei dort und lege sie über „Ordner“ zu den anderen."); return; }
        if (await Arbeite(async () => { if (art == Art.Mods) hinweis = await core.AddMod(p, z.Hit.Source, z.Hit.Project, ram, Fortschritt); else await core.AddPack(p, art, z.Hit.Source, z.Hit.Project, Fortschritt); }, true))
            Meldung.Text = hinweis != "" ? hinweis : art == Art.Mods ? Üf($"{z.Titel} ist installiert und beim nächsten Spielstart dabei.") : Üf($"{z.Titel} ist installiert. Wähle es im Spiel in den Grafikeinstellungen aus.");
    }

    static Inhalt X(object s) => ((Kachel)((FrameworkElement)s).Tag).X;

    async void Umschalten(object s, RoutedEventArgs e)
    {
        var an = ((CheckBox)s).IsChecked == true;
        if (((CheckBox)s).Tag is not Kachel { X: var x } || x.An == an) return; // die Liste zeigt nur ihren Stand
        var p = P!;
        Kacheln.IsEnabled = false;
        try { Meldung.Text = await Task.Run(() => core.Schalte(p, x, an)); } catch (IOException f) { Meldung.Text = f.Message; }
        Kacheln.IsEnabled = true;
        ZeigeInhalt();
    }

    async void Wegwerfen(object s, RoutedEventArgs e)
    {
        var p = P!; var x = X(s);
        if (await Arbeite(async () => { if (x.Mod is { } m) await core.RemoveMod(p, m, Fortschritt); else Core.Wirf(x); })) Meldung.Text = Üf($"{x.Name} ist entfernt.");
    }

    async void Tausche(Inhalt x, Mod neu)
    {
        var p = P!; var hinweis = "";
        if (await Arbeite(async () => hinweis = await core.ChangeMod(p, x.Mod!, neu, Fortschritt), true)) Meldung.Text = hinweis != "" ? hinweis : Üf($"{x.Name} ist jetzt {neu.File}.");
    }

    async void FassungWählen(object s, RoutedEventArgs e)
    {
        var x = X(s); var menü = Menü(s);
        try
        {
            var alle = await core.Fassungen(P!, x.Mod!); menü.Items.Clear();
            foreach (var m in alle.Take(40)) { var i = new MenuItem { Header = m.File, IsEnabled = m.Id != x.Mod!.Id }; i.Click += (_, _) => Tausche(x, m); menü.Items.Add(i); }
            if (alle.Count == 0) menü.Items.Add(new MenuItem { Header = Ü("Für diese Version gibt es keine."), IsEnabled = false });
        }
        catch (Exception f) when (f is HttpRequestException or TaskCanceledException or IOException) { menü.IsOpen = false; Meldung.Text = Ü("Die Fassungen lassen sich nicht laden: ") + f.Message; }
    }

    void KachelÖffnen(object s, RoutedEventArgs e) { if (bereich == "saves" && Core.Sicherung(X(s).Pfad) != null) WeltZurückholen(P!, X(s).Pfad); else Öffne(X(s).Pfad); }

    void SchlüsselSpeichern(object s, RoutedEventArgs e)
    {
        if (SchlüsselFeld.Password.Trim() == "") return;
        core.SaveCurseKey(SchlüsselFeld.Password); SchlüsselFeld.Clear(); gesucht = ""; SchlüsselMeldung.Text = Ü("Gespeichert. CurseForge kannst du jetzt in jedem Profil benutzen.");
    }

    void SchlüsselSeite(object s, RoutedEventArgs e) => Öffne("https://console.curseforge.com/#/api-keys");
    void SumiLizenz(object s, RoutedEventArgs e) { using var t = new StreamReader(typeof(Hauptfenster).Assembly.GetManifestResourceStream("LICENSE_sumi")!); MessageBox.Show(this, t.ReadToEnd(), "Sumi Client"); }

    void OtterSeite(object s, RoutedEventArgs e) => Öffne("https://mcmodels.net/products/11051/sleepy-the-otter");

    static string OhneSchlüssel => Ü("CurseForge verlangt einen eigenen Schlüssel. Den trägst du einmal in den Optionen ein, danach geht es hier genauso wie bei Modrinth.");

    /// <summary>Der Knopf unter einem leeren Bereich: Mods suchen oder erst den Schlüssel eintragen.</summary>
    void HinzufügenGeklickt(object s, RoutedEventArgs e) { if (Anbieter == Source.CurseForge) ZuOptionen(s, e); else TModrinth.IsChecked = true; }

    // ---- Installieren und Starten ----

    void Aktiv(bool an)
    {
        beschäftigt = !an;
        var da = Installiert;
        Profilwahl.IsEnabled = Anlegen.IsEnabled = Schritte.IsEnabled = Karten.IsEnabled = Kacheln.IsEnabled = ModListe.IsEnabled = Fertig.IsEnabled = Einstellen.IsEnabled = KopfVersion.IsEnabled = KopfLoader.IsEnabled = KopfGruppe.IsEnabled = Weg.IsEnabled = an; Spielen.IsEnabled = Beitreten.IsEnabled = an && P != null; Doppeln.IsEnabled = Neu.IsEnabled = an && da; Teiler.IsEnabled = da; Konten.IsEnabled = KontoKnopf.IsEnabled = KontoMehr.IsEnabled = an; ModOrdner.IsEnabled = ProfilOrdner.IsEnabled = Ordner.IsEnabled = da;
        Balken.Visibility = an ? Visibility.Collapsed : Visibility.Visible;
        ZeigeKnopf();
        ProfilTitel.Text = P?.Name ?? Ü("Kein Profil"); Blockbild.Source = null; if (P is { } p) Male(Blockbild, p);
        ProfilText.Text = P == null ? "" : $"{P.V.Id}, {LoaderName(P.Loader)}" + (da ? "" : Ü(", nicht installiert"));
    }

    bool Abgemeldet => Core.AppId != "" && core.Angemeldet() == null;

    void ZeigeKnopf() => Spielen.Content = Abgemeldet ? Ü("Anmelden") : P == null || Installiert ? Ü("Spielen") : Ü("Installieren");

    CancellationTokenSource? abbruch;

    /// <summary>mitAbbruch: Neben dem Fortschritt steht so lange „Abbrechen“.</summary>
    async Task<bool> Arbeite(Func<Task> tun, bool mitAbbruch = false)
    {
        Aktiv(false); using var weg = new CancellationTokenSource();
        if (mitAbbruch) { abbruch = weg; Core.Ab = weg.Token; StartWeg.IsEnabled = true; StartWeg.Visibility = Visibility.Visible; }
        try { await tun(); return true; }
        catch (Exception) when (weg.IsCancellationRequested) { Meldung.Text = Ü("Abgebrochen."); return false; }
        catch (Exception e) { Meldung.Text = Ü("Das hat nicht geklappt: ") + e.Message; return false; }
        finally { if (mitAbbruch) { abbruch = null; StartWeg.Visibility = Visibility.Collapsed; } updates = []; LiesProfile(); Aktiv(true); if (PListe.IsVisible) ZeigeProfile(); if (PProfil.IsVisible) { ZeigeKopf(); ZeigeInhalt(); } }
    }

    IProgress<string> Fortschritt => new Progress<string>(t => { if (beschäftigt && abbruch is not { IsCancellationRequested: true }) Meldung.Text = t; }); // späte Meldungen nach dem Ende verwerfen

    void StartAbbrechen(object s, RoutedEventArgs e) { Meldung.Text = Ü("Wird abgebrochen …"); StartWeg.IsEnabled = false; abbruch?.Cancel(); }

    async void Aktualisieren(object s, RoutedEventArgs e) { var p = P!; var hinweis = ""; if (await Arbeite(async () => hinweis = await core.MitSicherung(p, [], () => core.Install(p, ram, Fortschritt)), true)) Meldung.Text = hinweis != "" ? hinweis : Üf($"Mod-Loader und Mods in {p.Name} sind neu eingerichtet."); }

    /// <summary>Ein laufender Launcher überschreibt seine Profildatei beim Beenden. Dann bitten wir ihn zu schließen und versuchen es danach noch einmal.</summary>
    bool LauncherZu(Action nochmal)
    {
        if (Process.GetProcessesByName("MinecraftLauncher").Length == 0) return true;
        Frage(Ü("Launcher schließen"), Ü("Der Minecraft Launcher ist noch offen. Schließe ihn, sonst übernimmt er die Änderung nicht."), Ü("Weiter"), nochmal);
        return false;
    }

    async void Start(object s, RoutedEventArgs e)
    {
        if (Abgemeldet) { await Melde(); return; }
        if (P is { } q && Core.AppId != "") { await Starte(q); return; }
        if (P is not { } p || !LauncherZu(() => Start(s, e))) return;
        if (!await Arbeite(() => core.Installed(p.Id) ? core.WriteProfile(p, ram) : core.Install(p, ram, Fortschritt), true)) return;
        Merke(p.Id); LiesProfile(); Aktiv(true);
        Meldung.Text = ÖffneLauncher() ? Üf($"Der Minecraft Launcher öffnet sich. „{Core.ProfileName(p)}“ ist dort schon ausgewählt.") : Ü("Installiert. Zum Spielen fehlt noch der Minecraft Launcher von Mojang, du findest ihn auf der Startseite.");
    }

    /// <summary>Laden und starten ohne den offiziellen Launcher</summary>
    async Task Starte(Profil p, string? server = null)
    {
        var log = Fortschritt; Process? spiel = null; Konto konto = null!; var seit = DateTime.Now; var abgebrochen = false;
        var gut = await Arbeite(async () =>
        {
            if (!core.Installed(p.Id)) await core.Install(p, ram, log);
            konto = await core.Frisch(); seit = DateTime.Now; if (spiele == 0) VergissServer(p); spiel = await Task.Run(() => core.Starte(p, ram, konto, log, server)); spiele++;
            Merke(p.Id); Meldung.Text = Üf($"{p.Name} startet …");
            try { await core.WarteAufFenster(spiel, p, konto); Core.Ab.ThrowIfCancellationRequested(); } // vorher bleibt der Knopf aus, sonst startet ein zweiter Klick es noch einmal
            catch (OperationCanceledException)
            {
                abgebrochen = true; try { spiel.Kill(true); } catch (Exception e) when (e is InvalidOperationException or System.ComponentModel.Win32Exception) { } // gerade schon zu Ende
                await spiel.WaitForExitAsync(CancellationToken.None); await core.WarteAufFenster(spiel, p, konto); throw; // der Schlüssel soll auch jetzt nicht im Protokoll bleiben
            }
        }, true);
        if (abgebrochen) { spiele--; if (!IsVisible && spiele == 0) Close(); return; }
        if (spiel == null) { ZeigeKonto(); Ordne(); return; } // vielleicht ist die Anmeldung abgelaufen
        if (gut) Meldung.Text = "";
        await Begleite(p, spiel, konto, seit);
    }

    CancellationTokenSource? anmeldung;

    /// <summary>Anmelden im Browser. Wer die Seite geschlossen hat, klickt einfach noch einmal, dann beginnt es von vorne.</summary>
    async Task Melde()
    {
        anmeldung?.Cancel(); var diese = anmeldung = new();
        Meldung.Text = Ü("Melde dich in deinem Browser mit deinem Microsoft-Konto an.");
        try { Meldung.Text = Üf($"Angemeldet als {(await core.Anmelden(Öffne, diese.Token)).Name}."); }
        catch (OperationCanceledException) when (diese.IsCancellationRequested) { return; }
        catch (Exception x) when (x is HttpRequestException or TaskCanceledException or IOException) { Meldung.Text = x is IOException ? x.Message : Ü("Die Anmeldung geht gerade nicht: ") + x.Message; Activate(); return; }
        Activate(); Ordne(); await LadeSkin();
    }

    async void KontoGeklickt(object s, RoutedEventArgs e)
    {
        if (core.Angemeldet() == null) { await Melde(); return; }
        core.Abmelden(); Meldung.Text = ""; if (core.Konten().FirstOrDefault() is { } nächstes) { core.Wähle(nächstes); Meldung.Text = Üf($"Abgemeldet. Jetzt ist {nächstes.Name} gewählt."); }
        await LadeSkin();
    }

    async void KontoDazu(object s, RoutedEventArgs e) => await Melde();

    /// <summary>Alle angemeldeten Konten als Knöpfe, aber erst, wenn es etwas zu wählen gibt</summary>
    void ZeigeKonten()
    {
        var alle = Core.AppId == "" ? [] : core.Konten(); var hier = core.Angemeldet()?.Id; Konten.Children.Clear(); KontoMehr.Visibility = hier != null ? Visibility.Visible : Visibility.Collapsed;
        if (alle.Count > (hier == null ? 0 : 1)) foreach (var k in alle) Konten.Children.Add(Wahl("konto", k.Name, k.Id == hier, async () => { if (beschäftigt) { ZeigeKonten(); return; } core.Wähle(k); Ordne(); await LadeSkin(); Meldung.Text = Üf($"Du spielst jetzt als {k.Name}.") + (spiele > 0 ? Ü(" Ein laufendes Spiel behält sein Konto.") : ""); }));
    }

    static bool ÖffneLauncher() { var l = Launcher(); if (l != null) Öffne(l); return l != null; }

    /// <summary>Wo der offizielle Minecraft Launcher liegt, null = nicht installiert.</summary>
    static string? Launcher()
    {
        string[] exe = [Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), @"Minecraft Launcher\MinecraftLauncher.exe"), @"C:\XboxGames\Minecraft Launcher\Content\Minecraft.exe"];
        return Directory.Exists(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Packages", StoreLauncher)) ? $"shell:AppsFolder\\{StoreLauncher}!Minecraft" : exe.FirstOrDefault(File.Exists);
    }

    void LauncherHolen(object s, RoutedEventArgs e) => Öffne("https://www.minecraft.net/de-de/download");

    static void Öffne(string ziel) => Process.Start(new ProcessStartInfo(ziel) { UseShellExecute = true });

    void OrdnerÖffnen(object s, RoutedEventArgs e)
    {
        if (P is not { } p) return;
        var ordner = Path.Combine(core.InstanceDir(p.Id), s == ModOrdner ? bereich switch { "datapacks" => "saves", _ => bereich } : "");
        Directory.CreateDirectory(ordner); // Welten und Screenshots gibt es erst nach dem ersten Spielen
        Öffne(ordner);
    }

    void FlintOrdner(object s, RoutedEventArgs e) { Directory.CreateDirectory(data); Öffne(data); }

    // ---- Szene und Skin ----

    bool bereit;

    async Task LadeSzene()
    {
        try { var ordner = await Task.Run(core.Textures); Bühne.Lade(ordner); }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException or UnauthorizedAccessException) { return; } // ohne Netz bleibt es beim Sternenhimmel
        bereit = true; if (P is { } p) Male(Blockbild, p); if (PListe.IsVisible) ZeigeProfile(); ZeigeSkin(); LiesWahl(); Bühne.Bewege(0);
        await LadeSkin();
    }

    string geladen = "";

    /// <summary>Nimmt den Skin des angemeldeten Microsoft-Kontos, ohne Konto den des eingetragenen Namens. Einmal je Start und nach jedem Kontowechsel.</summary>
    async Task LadeSkin(bool nochmal = false)
    {
        ZeigeKonto();
        var konto = core.Account(); var wer = konto?.Id ?? Eingetragen;
        if (wer == geladen && !nochmal) return;
        geladen = wer;
        kleidung = null;
        if (wer == "") { SkinMeldung.Text = ""; File.Delete(Path.Combine(data, "skin.png")); ZeigeSkin(); LiesWahl(); return; }
        try
        {
            if (Core.AppId != "" && konto != null) try { await HoleKleidung(konto.Value.Id); } catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException or System.Text.Json.JsonException or KeyNotFoundException or NullReferenceException) { } // dann wenigstens den Skin
            if (kleidung == null) await core.LoadSkin(konto?.Id ?? await core.FindPlayer(wer));
            ZeigeSkin(); SkinMeldung.Text = ""; LiesWahl();
        }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException or IOException or System.Text.Json.JsonException) { SkinMeldung.Text = e is System.Text.Json.JsonException ? Ü("Mojang hat zu diesem Konto noch keinen Skin.") : Ü("Der Skin lässt sich gerade nicht laden: ") + e.Message; } // bis dahin gilt der zuletzt geladene
    }

    /// <summary>Name von Hand, nur solange die Anmeldung beim offiziellen Launcher liegt</summary>
    string Eingetragen => Core.AppId == "" ? Lies("spieler.txt") : "";

    void ZeigeKonto()
    {
        _ = HoleFrei(); freundeWann = default; freundeZuletzt = null;
        var konto = core.Account(); var name = konto?.Name ?? Eingetragen; var eigene = Core.AppId != "";
        ZeigeKnopf(); Name.Text = name == "" ? "Steve" : name;
        Konto.Text = konto != null ? Ü("Microsoft-Konto") : Ü("Nicht angemeldet");
        if (eigene) { KontoTitel.Text = Ü("Dein Konto"); KontoKnopf.Visibility = Visibility.Visible; KontoKnopf.Content = konto != null ? Ü("Abmelden") : Ü("Mit Microsoft anmelden"); }
        KontoText.Text = eigene ? konto != null ? Üf($"Du bist als {konto.Value.Name} angemeldet.") : Ü("Melde dich mit dem Microsoft-Konto an, dem dein Minecraft gehört. Das passiert in deinem Browser, Flint bekommt dein Passwort nicht zu sehen.") : konto != null ? Üf($"Kommt automatisch von deinem Microsoft-Konto ({konto.Value.Name}).") : Ü("Sobald du im Minecraft Launcher mit deinem Microsoft-Konto angemeldet bist, erscheint hier automatisch dein Skin. Bis dahin kannst du deinen Namen eintragen.");
        ZeigeKonten();
        NameFeld.Visibility = eigene || konto != null ? Visibility.Collapsed : Visibility.Visible;
    }

    readonly Dictionary<string, ImageSource> blöcke = [];

    /// <summary>Profilbild: ein Block oder das Bild eines Modpacks</summary>
    ImageSource? Bildchen(Profil p)
    {
        if (p.Bild != Core.EigenesBild) return Block(p.Bild);
        if (blöcke.TryGetValue("/" + p.Id, out var b)) return b;
        return Klein(Path.Combine(core.InstanceDir(p.Id), Core.EigenesBild)) is { } i ? blöcke["/" + p.Id] = i : Block(Core.Blöcke[0]);
    }

    void Male(Image wohin, Profil p) { RenderOptions.SetBitmapScalingMode(wohin, Karte.Für(p)); wohin.Source = Bildchen(p); }

    /// <summary>Eine Blocktextur, null solange die Texturen noch fehlen</summary>
    ImageSource? Block(string name)
    {
        var datei = Path.Combine(data, "texturen", Path.GetFileName(name) + ".png");
        return blöcke.TryGetValue(name, out var b) ? b : bereit && File.Exists(datei) ? blöcke[name] = Bild(datei) : null;
    }

    /// <summary>Verkleinertes Bild aus einem Dateiinhalt oder Pfad, null wenn es keines ist</summary>
    static ImageSource? Klein(object? quelle)
    {
        try
        {
            using Stream? s = quelle switch { byte[] b => new MemoryStream(b), string f => File.OpenRead(f), _ => null };
            if (s == null) return null;
            var i = new BitmapImage(); i.BeginInit(); i.StreamSource = s; i.DecodePixelHeight = 92; i.CacheOption = BitmapCacheOption.OnLoad; i.EndInit(); i.Freeze();
            return i;
        }
        catch (Exception e) when (e is IOException or NotSupportedException or FormatException or ArgumentException or System.Runtime.InteropServices.COMException) { return null; }
    }

    static BitmapSource Bild(string datei) { using var f = File.OpenRead(datei); return BitmapFrame.Create(f, BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad); }

    void ZeigeSkin()
    {
        BitmapSource? skin = null; var eigener = Path.Combine(data, "skin.png");
        try { if (File.Exists(eigener)) skin = Bild(eigener); } catch (Exception e) when (e is IOException or NotSupportedException or FormatException) { } // kaputt: Steve
        var schmal = skin != null && File.Exists(Path.Combine(data, "skin-schmal"));
        if (skin is not { PixelWidth: 64, PixelHeight: 32 or 64 }) skin = Bild(Path.Combine(data, "texturen", "steve.png"));
        Bühne.ZeigeSkin(skin, schmal);
        Gesicht.Source = new CroppedBitmap(skin, new(8, 8, 8, 8)); Hut.Source = new CroppedBitmap(skin, new(40, 8, 8, 8));
    }

    void NameGetippt(object s, TextChangedEventArgs e) => NameHinweis.Visibility = SpielerName.Text == "" ? Visibility.Visible : Visibility.Hidden;

    async void SkinHolen(object s, RoutedEventArgs e)
    {
        var name = SpielerName.Text.Trim(); SkinMeldung.Text = "";
        try { if (name != "") await core.FindPlayer(name); }
        catch (Exception x) when (x is HttpRequestException or TaskCanceledException or IOException) { SkinMeldung.Text = x.Message; return; }
        Schreibe("spieler.txt", name); // erst merken, wenn es den Namen gibt
        await LadeSkin(true);
        if (SkinMeldung.Text == "" && name != "") SkinMeldung.Text = Ü("Geladen.");
    }
}
