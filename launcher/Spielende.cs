using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Windows;
using System.Windows.Interop;

namespace FlintClient;

public sealed partial class Core
{
    const string LäuftDatei = "flint-laeuft.txt";

    /// <summary>Merkt sich ein gestartetes Spiel auf der Platte. So weiß Flint auch nach einem Neustart, ob in diesem Profil noch gespielt wird.</summary>
    void MerkeLauf(string id, Process spiel)
    {
        try { File.WriteAllLines(Path.Combine(InstanceDir(id), LäuftDatei), Läufe(id).Append($"{spiel.Id} {spiel.StartTime.ToFileTimeUtc()}")); }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or InvalidOperationException) { } // schon wieder zu Ende
    }

    List<string> Läufe(string id)
    {
        var f = Path.Combine(InstanceDir(id), LäuftDatei);
        try { return !File.Exists(f) ? [] : [.. File.ReadAllLines(f).Where(z => z.Split(' ') is [var nr, var seit] && int.TryParse(nr, out var pid) && Lebt(pid, seit))]; }
        catch (IOException) { return []; }
        static bool Lebt(int pid, string seit) // Nummern vergibt Windows neu, erst die Startzeit macht sie eindeutig
        {
            try { using var p = Process.GetProcessById(pid); return "" + p.StartTime.ToFileTimeUtc() == seit && !p.HasExited; }
            catch (Exception e) when (e is ArgumentException or InvalidOperationException or System.ComponentModel.Win32Exception) { return false; }
        }
    }

    public bool Läuft(string id) => Läufe(id).Count > 0;

    /// <summary>Hat das Spiel ein eigenes Fenster? Die Fehlermeldungen von Java und vom Fabric Loader sind auch welche, zählen aber nicht.</summary>
    public static bool HatFenster(Process spiel)
    {
        try
        {
            spiel.Refresh();
            if (spiel.HasExited || spiel.MainWindowHandle is var w && w == 0) return false;
            var art = new StringBuilder(64); GetClassName(w, art, art.Capacity);
            return art.ToString() != "#32770" && !spiel.MainWindowTitle.StartsWith("Fabric Loader ");
        }
        catch (InvalidOperationException) { return false; }
    }

    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetClassName(nint fenster, StringBuilder name, int länge);
}

/// <summary>Das Fenster geht beim Spielstart weg. Ein unsichtbarer Rest bleibt, bis das Spiel zu Ende ist: Er bemerkt einen Absturz und tauscht danach Flint gegen eine neue Fassung.</summary>
public partial class Hauptfenster
{
    bool Schließt => Lies("schliessen.txt") != "aus";

    void EintragGewählt(object s, RoutedEventArgs e) { if (IsLoaded) Schreibe("serverliste.txt", EintragAn.IsChecked == true ? "an" : "aus"); }

    void SchließtGewählt(object s, RoutedEventArgs e) { if (IsLoaded) Schreibe("schliessen.txt", SchließtAn.IsChecked == true ? "an" : "aus"); }

    /// <summary>Wer das Fenster beim Spielen von Hand schließt, bekommt denselben Rest.</summary>
    protected override void OnClosing(System.ComponentModel.CancelEventArgs e)
    {
        base.OnClosing(e);
        if (spiele > 0 && !e.Cancel) { e.Cancel = true; Dispatcher.BeginInvoke(Verschwinde); }
    }

    /// <summary>Versteckt das Fenster und gibt her, was es nicht mehr braucht. Ein offener Dateidialog darf erst fertig werden.</summary>
    async void Verschwinde()
    {
        while (ComponentDispatcher.IsThreadModal) await Task.Delay(500);
        if (spiele == 0) return; // inzwischen ist das Spiel zu Ende
        Hide(); Bewegung();
        treffer.Clear(); gesucht = ""; ModListe.ItemsSource = Kacheln.ItemsSource = Karten.ItemsSource = Pakete.ItemsSource = null;
        await Task.Delay(1000); // WPF räumt erst auf, wenn nichts mehr gemalt wird
        if (IsVisible) return;
        GC.Collect(2, GCCollectionMode.Aggressive, true, true); GC.WaitForPendingFinalizers();
        SetProcessWorkingSetSize(Process.GetCurrentProcess().Handle, -1, -1);
    }

    /// <summary>Holt das Fenster nach vorne, auch aus dem unsichtbaren Rest. Darum bittet auch ein zweiter Start von Flint.</summary>
    public void HoleHervor()
    {
        var war = IsVisible; springe = true;
        if (!war) { Show(); LiesProfile(); LiesWahl(); Ordne(); if (PListe.IsVisible) ZeigeProfile(); if (PProfil.IsVisible) { ZeigeKopf(); ZeigeInhalt(); } }
        if (WindowState == WindowState.Minimized) WindowState = WindowState.Normal;
        Topmost = true; Activate(); Topmost = false; // ohne Topmost bliebe es nach einem Absturz hinter anderen Fenstern
        Bewegung();
    }

    /// <summary>Wartet auf das Ende des Spiels. Normales Ende: Der unsichtbare Rest geht still mit. Absturz: Das Fenster kommt mit einer Erklärung wieder.</summary>
    async Task Begleite(Profil p, Process spiel, Konto konto, DateTime seit)
    {
        using var aus = new CancellationTokenSource(); if (DiscordAn) _ = Task.Run(() => Discord.Zeige(p.V.Id, () => SpieltAuf(p), aus.Token));
        try
        {
            var da = Core.HatFenster(spiel); if (da && Schließt) Verschwinde();
            await spiel.WaitForExitAsync();
            if (spiel.ExitCode == 0) return;
            await core.WarteAufFenster(spiel, p, konto); // Java schreibt bei einem Absturz den ganzen Startbefehl auf, samt Schlüssel
            Absturz? absturz;
            try { absturz = await Task.Run(() => core.Untersuche(p, spiel.Id, seit, !da || DateTime.Now - seit < TimeSpan.FromSeconds(30))); }
            catch (Exception e) { absturz = new(new(Ursache.Unklar, Ü("Flint konnte den Bericht nicht auswerten: ") + e.Message, []), null, ""); } // lieber eine dürftige Hilfe als gar keine
            if (absturz == null) return;
            HoleHervor(); while (beschäftigt) await Task.Delay(300);
            ZeigeAbsturz(p, absturz, konto);
        }
        finally { aus.Cancel(); spiele--; while (beschäftigt && !IsVisible && spiele == 0) await Task.Delay(300); if (!IsVisible && spiele == 0) Close(); else if (PProfil.IsVisible) ZeigeKopf(); }
    }

    [DllImport("kernel32.dll")] static extern bool SetProcessWorkingSetSize(nint prozess, nint min, nint max);
}

/// <summary>Flint läuft nur einmal. Ein zweiter Start holt das Fenster des ersten hervor.</summary>
sealed class Einzeln : IDisposable
{
    readonly string name; readonly Mutex mutex; EventWaitHandle? zeig; volatile bool gerufen;
    public bool Erster { get; }

    public Einzeln(string name)
    {
        this.name = name; mutex = new Mutex(true, name, out var erster); Erster = erster;
        if (erster) zeig = new(false, EventResetMode.AutoReset, name + "-Zeig");
    }

    public void Horche(Hauptfenster f) => ThreadPool.RegisterWaitForSingleObject(zeig!, (_, _) => { gerufen = true; f.Dispatcher.BeginInvoke(() => { gerufen = false; f.HoleHervor(); }); }, null, -1, false);

    /// <summary>true: Der andere übernimmt. false: Er war gerade dabei aufzuhören, dann fängt man am besten ganz von vorne an, denn er hat vielleicht die exe getauscht.</summary>
    public bool Rufe()
    {
        for (var i = 0; i < 40; i++)
        {
            if (EventWaitHandle.TryOpenExisting(name + "-Zeig", out var z)) { using (z) { AllowSetForegroundWindow(-1); z.Set(); } return true; }
            try { if (mutex.WaitOne(250)) { mutex.ReleaseMutex(); return false; } } catch (AbandonedMutexException) { mutex.ReleaseMutex(); return false; }
        }
        MessageBox.Show(Ü("Flint Client läuft schon."), "Flint Client"); return true; // eine ältere Fassung, die das noch nicht kann
    }

    /// <summary>Ab jetzt nimmt dieser Flint keinen Ruf mehr an. true: Es kam noch einer.</summary>
    public bool Taub() { var ruf = zeig!.WaitOne(0); zeig.Dispose(); zeig = null; return ruf || gerufen; }

    public void Dispose() { zeig?.Dispose(); mutex.Dispose(); } // das gibt auch den Platz frei

    [DllImport("user32.dll")] static extern bool AllowSetForegroundWindow(int wem);
}
