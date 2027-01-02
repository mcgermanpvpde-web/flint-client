using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Media.Imaging;

namespace FlintClient;

/// <summary>Das Fenster von FlintSetup.exe und, mit entfernen, das aus „Apps und Features“.</summary>
public partial class Setup : Window
{
    readonly Einrichtung e; readonly string daten; readonly bool entfernen;
    string ordner, exe = ""; bool fertig;

    public Setup(Einrichtung e, string vorschlag, string daten, bool entfernen)
    {
        (this.e, this.daten, this.entfernen) = (e, daten, entfernen);
        InitializeComponent();
        using (var s = typeof(Setup).Assembly.GetManifestResourceStream("icon.png")!) { var b = new BitmapImage(); b.BeginInit(); b.CacheOption = BitmapCacheOption.OnLoad; b.StreamSource = s; b.EndInit(); Zeichen.Source = b; }
        var da = e.Ort(); ordner = da ?? (entfernen ? Path.GetDirectoryName(Environment.ProcessPath!)! : vorschlag); Pfad.Text = ordner; Pfad.ToolTip = ordner;
        if (entfernen)
        {
            Titel.Text = Ü("Flint entfernen"); Wählen.Visibility = Visibility.Collapsed; Los.Content = Ü("Entfernen"); Los.IsDefault = false;
            Text.Text = Üf($"Das Programm und seine Verknüpfungen verschwinden. Deine Welten, Mods und Profile bleiben in {daten}.");
            return;
        }
        Titel.Text = da == null ? Ü("Flint installieren") : Ü("Flint ist schon installiert"); Los.Content = da == null ? Ü("Installieren") : Ü("Noch mal installieren");
        Text.Text = da == null ? Ü("Flint aktualisiert sich danach von selbst.") : Ü("Deine Welten, Mods und Profile bleiben, wie sie sind.");
        Ändern.Visibility = da == null ? Visibility.Visible : Visibility.Collapsed;
    }

    void Zu(object s, RoutedEventArgs a) => Close();

    void Ordnerwahl(object s, RoutedEventArgs a)
    {
        var d = new Microsoft.Win32.OpenFolderDialog { Title = Ü("Wohin soll Flint?") };
        if (d.ShowDialog(this) == true) { ordner = Einrichtung.Ordner(d.FolderName); Pfad.Text = ordner; Pfad.ToolTip = ordner; }
    }

    async void Weiter(object s, RoutedEventArgs a)
    {
        if (fertig) { if (!entfernen) Process.Start(new ProcessStartInfo(exe) { WorkingDirectory = ordner })?.Dispose(); Close(); return; }
        var (desktop, start) = (AufDesktop.IsChecked == true, ImStartmenü.IsChecked == true);
        Los.IsEnabled = Wählen.IsEnabled = false; Text.Text = Ü("Einen Moment …");
        try
        {
            if (entfernen && Einrichtung.Läuft(ordner)) throw new UnauthorizedAccessException();
            if (entfernen) { e.Entferne(ordner); Closed += (_, _) => Einrichtung.LöscheMich(ordner); } else exe = await Task.Run(() => e.Installiere(Environment.ProcessPath!, ordner, desktop, start));
            fertig = true; Wählen.Visibility = Visibility.Collapsed; Los.IsDefault = true;
            Titel.Text = entfernen ? Ü("Flint ist entfernt") : Ü("Flint ist installiert"); Los.Content = entfernen ? Ü("Fertig") : Ü("Flint starten");
            Text.Text = entfernen ? Üf($"Deine Welten, Mods und Profile liegen noch in {daten}. Brauchst du sie nicht mehr, kannst du den Ordner löschen.") : start ? Ü("Du findest Flint ab jetzt im Startmenü. Die Setup-Datei kannst du löschen.") : Ü("Die Setup-Datei kannst du löschen.");
            if (entfernen && Directory.Exists(daten)) { Zweiter.Content = Ü("Ordner öffnen"); Zweiter.Visibility = Visibility.Visible; }
        }
        catch (UnauthorizedAccessException) { Text.Text = entfernen ? Ü("Flint läuft noch. Schließe es zuerst.") : Ü("In diesen Ordner darf Flint nicht schreiben. Nimm einen anderen."); }
        catch (Exception x) when (x is IOException or System.Security.SecurityException or System.Runtime.InteropServices.COMException) { Text.Text = Ü("Das hat nicht geklappt: ") + x.Message; }
        Los.IsEnabled = Wählen.IsEnabled = true;
    }

    void Nebenher(object s, RoutedEventArgs a) => Process.Start(new ProcessStartInfo(daten) { UseShellExecute = true })?.Dispose();
}
