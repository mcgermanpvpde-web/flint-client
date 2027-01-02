using System.IO;
using System.Text;
using System.Windows;

namespace FlintClient;

static class Program
{
    static readonly string Mc = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft"),
        Data = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "FlintClient");

    static int Selbsttest()
    {
        (string Version, string Range, bool Fits)[] cases =
        [
            ("0.8.9+mc26.1.1", "0.9.x", false), ("0.9.3", "0.9.x", true), ("1.2.0", "*", true), ("26.1.2", ">=26.1- <26.2-", true), ("26.2", ">=26.1- <26.2-", false), ("26.2-rc.1", "<26.2-", false),
            ("1.20.4", "~1.20", true), ("1.21", "~1.20", false), ("1.9", "^1.2", true), ("2.0", "^1.2", false), ("0.5.11", ">=0.5.11", true), ("0.5.12-beta.2", ">=0.5.12", false), ("1.10", ">1.9", true), ("1.20.0", "1.20", true),
            ("47.2", "[47,)", true), ("46.9", "[47,)", false), ("1.21", "[1.20,1.21)", false), ("1.21", "[1.20,1.21]", true), ("3", "(,4)", true), ("0.8.13+mc1.21.1", "[, 0.8.0)", false), ("0.7", "[, 0.8.0)", true), ("15.1", "[15.0.0, )", true), ("1.0", "[1.1]", false), ("mc1.20-0.4", ">=0.5", true),
        ];
        var wrong = cases.Where(c => Core.Fits(c.Version, [c.Range]) != c.Fits).ToList();
        if (Core.Fits("mc1.20-0.4", [">=0.5"], false)) wrong.Add(("mc1.20-0.4", "unknown", false));
        // Hat man einen Mod schon selbst, bleibt der von Flint weg
        foreach (var (flint, eigene, soll) in new[] { ("sodium", "sodium", true), ("ferrite-core", "ferritecore", true), ("dynamic_fps", "dynamic-fps", true), ("sodium", "Embeddium", true), ("iris", "optifine", true), ("scalablelux", "starlight", true), ("lithium", "canary", true), ("sodium", "sodium-extra", false), ("sodium", "iris", false), ("krypton", "optifine", false) })
            if (Core.SchonDa([flint], [eigene, "fabric-api"]) != soll) wrong.Add((flint, eigene, soll));
        var mc = Directory.CreateTempSubdirectory("flint-test").FullName;
        // Echte PCs melden etwas weniger, als draufsteht
        foreach (var (gb, l, jahr, soll) in new[] { (4, Loader.Fabric, 2025, 1), (8, Loader.Fabric, 2025, 3), (16, Loader.Fabric, 2025, 6), (32, Loader.Fabric, 2019, 6), (32, Loader.LegacyFabric, 2012, 6), (32, Loader.Forge, 2015, 2), (32, Loader.NeoForge, 2025, 4), (8, Loader.Vanilla, 2025, 3) })
            if (Core.Empfohlen(new("x", "release", "", new(jahr, 1, 1), []), l, gb * 1000L * 1000 * 1000) != soll) wrong.Add(($"{gb} GB {l}", "RAM", false));
        foreach (var (inhalt, name) in new[] { ("""{"accounts":{"a":{"minecraftProfile":{"id":"853c80ef3c3749fdaa49938b674adae6","name":"jeb_"}},"b":{}},"activeAccountLocalId":"a"}""", "jeb_"), ("""{"accounts":{"b":{}},"activeAccountLocalId":"b"}""", null), ("""{"accounts":{},"activeAccountLocalId":""}""", null), ("{\"accounts\":", null) })
        {
            File.WriteAllText(Path.Combine(mc, "launcher_accounts.json"), inhalt);
            if (new Core(mc, mc).LauncherKonto()?.Name != name) wrong.Add((inhalt, "Konto", name != null));
        }
        // Profile: gleiche Version mehrfach, unerlaubte Ordnernamen, alte Ordner ohne eigene Datei
        var core = new Core(mc, mc); var v = new McVersion("1.21.1", "release", "", default, [Loader.Fabric, Loader.Forge]);
        Directory.CreateDirectory(core.InstanceDir("1.21.1-forge")); File.WriteAllText(Path.Combine(core.InstanceDir("1.21.1-forge"), "flint-version.txt"), "x");
        foreach (var name in new[] { "Größe & Spaß", "Größe & Spaß", "CON", "../..", new string('a', 90), "1.21.1-forge" }) core.Save(new(core.NeueId(name), name, v, Loader.Fabric, "Test", "stone"));
        var ids = string.Join(' ', core.Profile([v]).Select(p => p.Id).Order(StringComparer.Ordinal));
        if (ids != $"1.21.1-forge 1.21.1-forge-2 {new string('a', 40)} grosse-spass grosse-spass-2 profil profil-con") wrong.Add((ids, "Profil-Ordner", true));
        if (core.Profile([v]).Find(p => p.Id == "1.21.1-forge") is not { Loader: Loader.Forge, Name: "Minecraft 1.21.1 Forge" }) wrong.Add((ids, "altes Profil", true));
        // NRC Mini: geht aus alten Profilen heraus, auch ausgeschaltet; ein selbst hineingelegter und andere Mods bleiben
        var nrcOrdner = Path.Combine(core.InstanceDir("1.21.1-forge"), "mods"); Directory.CreateDirectory(nrcOrdner); foreach (var n in new[] { "nrc-mini-1.jar", "nrc-mini-2.jar.disabled", "nrc-mini-eigen.jar", "a.jar" }) File.WriteAllText(Path.Combine(nrcOrdner, n), n);
        File.WriteAllText(Path.Combine(nrcOrdner, "..", "flint-mods.json"), System.Text.Json.JsonSerializer.Serialize(new[] { new Mod(Source.NoRisk, "nrc-mini", "1", "nrc-mini-1.jar", null, "", true), new Mod(Source.NoRisk, "nrc-mini", "2", "nrc-mini-2.jar", null, "", false, true), new Mod(Source.Modrinth, "a", "1", "a.jar", null, "", false) }));
        using (File.Open(Path.Combine(nrcOrdner, "nrc-mini-1.jar"), FileMode.Open, FileAccess.Read, FileShare.Read)) core.Profile([v]); // wie bei laufendem Spiel: die Liste muss stehen bleiben
        if (core.Mods("1.21.1-forge").Count != 3) wrong.Add(("gesperrt", "NRC Mini", false));
        core.Profile([v]); var übrig = string.Join(' ', Directory.GetFiles(nrcOrdner).Select(f => Path.GetFileName(f)!).Order(StringComparer.Ordinal)) + " | " + string.Join(' ', core.Mods("1.21.1-forge").Select(m => m.File));
        if (übrig != "a.jar nrc-mini-eigen.jar | a.jar") wrong.Add((übrig, "NRC Mini", false));
        // Flint hat Sodium und Lithium mitgebracht, dann legt jemand Embeddium selbst hinein: Sodium geht, der Rest bleibt
        var doppelt = Path.Combine(core.InstanceDir("grosse-spass"), "mods"); Directory.CreateDirectory(doppelt);
        foreach (var id in new[] { "sodium", "lithium", "embeddium" }) { using var zip = System.IO.Compression.ZipFile.Open(Path.Combine(doppelt, id + ".jar"), System.IO.Compression.ZipArchiveMode.Create); using var w = new StreamWriter(zip.CreateEntry("fabric.mod.json").Open()); w.Write($$"""{"id":"{{id}}","version":"1"}"""); }
        File.WriteAllText(Path.Combine(doppelt, "..", "flint-mods.json"), System.Text.Json.JsonSerializer.Serialize(new[] { "sodium", "lithium" }.Select(i => new Mod(Source.Modrinth, i, i, i + ".jar", null, "", true))));
        core.OhneDoppelte(core.Profile([v]).First(p => p.Id == "grosse-spass")); var rest = string.Join(' ', Directory.GetFiles(doppelt).Select(f => Path.GetFileName(f)!).Order(StringComparer.Ordinal)) + " | " + string.Join(' ', core.Mods("grosse-spass").Select(m => m.File));
        if (rest != "embeddium.jar lithium.jar | lithium.jar") wrong.Add((rest, "doppelte Mods", false));
        var flintSeite = string.Join(' ', core.Inhalte(core.Profile([v]).First(p => p.Id == "grosse-spass"), "flint").Select(x => x.Name + (x.Ersetzt ? "!" : ""))); if (flintSeite != "lithium embeddium!") wrong.Add((flintSeite, "Flint-Mods auf der Profilseite", false));
        // e4mc: nur wenn Flint es selbst mitbringt, bleibt „im LAN öffnen“ im LAN, und eine eigene Einstellung bleibt stehen
        string Toml(string id) => Path.Combine(core.InstanceDir(id), "config", "e4mc", "e4mc.toml");
        foreach (var (id, preset) in new[] { ("grosse-spass", true), ("grosse-spass-2", false) }) File.WriteAllText(Path.Combine(core.InstanceDir(id), "flint-mods.json"), System.Text.Json.JsonSerializer.Serialize(new[] { new Mod(Source.Modrinth, "qANg5Jrr", "1", "e4mc.jar", null, "", preset) }));
        core.Profile([v]); var lan = File.Exists(Toml("grosse-spass")) ? File.ReadAllText(Toml("grosse-spass")) : "fehlt";
        if (lan != "hostEnabled = false\n" || File.Exists(Toml("grosse-spass-2"))) wrong.Add((lan, "LAN bleibt LAN", false));
        else { File.WriteAllText(Toml("grosse-spass"), "hostEnabled = true\n"); core.Profile([v]); if (File.ReadAllText(Toml("grosse-spass")) != "hostEnabled = true\n") wrong.Add(("überschrieben", "LAN bleibt LAN", false)); }
        // Abbrechen: hört sofort auf, legt nichts an und gilt nur für diese eine Aufgabe
        async Task Ab() { Core.Ab = new CancellationToken(true); await core.Install(new("abbruch", "Abbruch", v, Loader.Fabric, "", "stone"), 0, new Progress<string>()); }
        try { Ab().Wait(20_000); wrong.Add(("läuft weiter", "Abbrechen", false)); } catch (AggregateException e) when (e.InnerException is OperationCanceledException) { }
        if (core.Installed("abbruch") || Core.Ab.CanBeCanceled) wrong.Add(("bleibt hängen", "Abbrechen", false));
        // Von außen: Profile anderer Launcher erkennen, ein Modpack darf nichts neben seinen Ordner legen
        void Lege(string pfad, string text) { var f = Path.Combine(mc, "fremd", pfad); Directory.CreateDirectory(Path.GetDirectoryName(f)!); File.WriteAllText(f, text); }
        Lege("instances/a/mmc-pack.json", """{"components":[{"uid":"net.minecraft","version":"1.21.1"},{"uid":"net.fabricmc.fabric-loader","version":"0.16.5"}]}"""); Lege("instances/a/instance.cfg", "[General]\nname=Mein Pack\n"); Lege("instances/a/.minecraft/options.txt", "");
        Lege("b/minecraftinstance.json", """{"name":"Zwei","gameVersion":"1.20.1","baseModLoader":{"name":"forge-47.2.0"}}"""); Lege("c/minecraftinstance.json", """{"name":"Quilt","gameVersion":"1.20.1","baseModLoader":{"name":"quilt-0.1"}}"""); Lege("d/mmc-pack.json", "{kaputt");
        var fremde = string.Join("; ", Core.Instanzen([Path.Combine(mc, "fremd")]).OrderBy(f => f.Name).Select(f => $"{f.Name} {f.Version} {f.Loader} {f.LoaderVersion}"));
        if (fremde != "Mein Pack 1.21.1 Fabric 0.16.5; Zwei 1.20.1 Forge 47.2.0") wrong.Add((fremde, "andere Launcher", true));
        foreach (var (datei, inhalt) in new[] { ("modrinth.index.json", """{"name":"Böse","files":[],"dependencies":{"minecraft":"1.21.1"}}"""), ("profile.json", """{"name":"Böse","game_version":"1.21.1","loader":"vanilla"}""") })
        {
            var böse = Path.Combine(mc, "böse-" + datei + ".zip");
            using (var zip = System.IO.Compression.ZipFile.Open(böse, System.IO.Compression.ZipArchiveMode.Create))
                foreach (var (n, t) in new[] { (datei, inhalt), ("overrides/../../../raus.txt", "x") }) { using var w = new StreamWriter(zip.CreateEntry(n).Open()); w.Write(t); }
            try { Task.Run(() => core.InstallFile(böse, null, [v], 0, new Progress<string>())).Wait(); wrong.Add((datei, "Pfad", false)); } catch (AggregateException e) when (e.InnerException is InvalidDataException) { }
        }
        // NoRisk-Pack: Ordner mit Mods anderer Versionen bleiben draußen, alles andere kommt mit
        foreach (var (pfad, ziel) in new (string, string?)[] { ("mods/a.jar", "mods/a.jar"), ("custom_mods/a.jar", "mods/a.jar"), ("mods/nrc-1.21.11-fabric-981e/a.jar", null), ("mods/1.21.8-fabric/a.jar", null), ("mods/mcef-libraries/x/a.pak", null), ("mods/1.12.2/a.jar", "mods/1.12.2/a.jar"), ("mods/voxel/a.txt", "mods/voxel/a.txt"), ("config/1.21.8-fabric/a.json", "config/1.21.8-fabric/a.json") })
            if (Core.NoRiskOrt(pfad, "1.12.2") != ziel) wrong.Add((pfad, "NoRisk-Pack", false));
        if (File.Exists(Path.Combine(mc, "raus.txt")) || Directory.Exists(core.InstanceDir("bose"))) wrong.Add(("Modpack", "Reste", false));
        // Serverliste: einmal eintragen, gelöscht bleibt gelöscht, eine beschädigte Datei bleibt, wie sie ist
        string ServerNach(byte[]? vorher, bool nochmal = false, bool aus = false)
        {
            var p = new Profil("server-" + Guid.NewGuid().ToString("N"), "S", v with { Date = new(2024, 1, 1) }, Loader.Fabric, "", "stone"); var f = Path.Combine(core.InstanceDir(p.Id), "servers.dat"); Directory.CreateDirectory(core.InstanceDir(p.Id));
            if (vorher != null) File.WriteAllBytes(f, vorher);
            var schalter = Path.Combine(mc, "serverliste.txt"); if (aus) File.WriteAllText(schalter, "aus"); core.TrageServerEin(p); File.Delete(schalter); if (nochmal) { File.Delete(f); core.TrageServerEin(p); }
            return File.Exists(f) ? File.ReadAllBytes(f) is var b && vorher != null && b.AsSpan().SequenceEqual(vorher) ? "gleich" : "" + b.Length : "keine";
        }
        foreach (var (ist, soll) in new[] { (ServerNach(null), "57"), (ServerNach([1, 2, 3]), "gleich"), (ServerNach(null, true), "keine"), (ServerNach(null, aus: true), "keine") }) if (ist != soll) wrong.Add((ist, "Serverliste " + soll, false));
        wrong.AddRange(Serverliste.Prüfe().Concat(Server.Prüfe()).Concat(Outfit.Prüfe()).Concat(Freund.Prüfe()).Concat(Sprache.Prüfe()).Concat(AbsturzProben.Prüfe()).Select(f => (f, "", false)));
        foreach (var (jahr, schnell, port, soll) in new[] { (2024, true, 0, " | --quickPlayMultiplayer 127.0.0.1"), (2024, true, 9, " | --quickPlayMultiplayer 127.0.0.1:9"), (2015, false, 0, "-Dflint.server=127.0.0.1 | --server 127.0.0.1 --port 25565"), (2021, false, 9, "-Dflint.server=127.0.0.1:9 -Dflint.beitreten=127.0.0.1:9 127.0.0.1 9 | "), (2012, false, 0, " | ") })
            if (Core.NachServer(("127.0.0.1", port), schnell, new("s", "S", v with { Date = new(jahr, 1, 1) }, Loader.Fabric, "", "stone")) is var n && $"{string.Join(' ', n.Java)} | {string.Join(' ', n.Spiel)}" is var ist && ist != soll) wrong.Add((ist, "Beitreten", false));
        wrong.AddRange(core.PrüfeUpdates(v).Concat(core.PrüfeSicherung(v)).Concat(Hauptfenster.PrüfeNeues()).Concat(core.PrüfeKonten()).Concat(Teilcode.Prüfe()).Concat(Discord.Prüfe()).Select(f => (f, "", false)));
        wrong.AddRange(GarderobeTest(mc));
        Directory.Delete(mc, true);
        using var o = new StreamWriter(System.Console.OpenStandardOutput());
        o.WriteLine(wrong.Count == 0 ? "ALLES OK" : "FALSCH: " + string.Join("; ", wrong));
        return wrong.Count;
    }

    static IEnumerable<(string, string, bool)> GarderobeTest(string data)
    {
        // Jedes Stück lässt sich bauen und bleibt unter dem Budget, sonst ruckelt es im Spiel
        foreach (var s in Stück.Alle)
        {
            var flächen = s.Schwingen is { } b ? b.Palette.Length : s.Teile.Sum(t => t.Vierecke.Count);
            if (flächen > (s.Schwingen != null ? 500 : 700) || s.Art is "kopf" or "ruecken" && flächen == 0 || s.Zeilen.Count + s.Teile.Count + flächen == 0) yield return (s.Id, $"{flächen} Flächen", false);
        }
        foreach (var (art, n) in new[] { ("umhang", 10), ("fluegel", 18), ("haustier", 7), ("kopf", 12), ("ruecken", 7) }) if (Stück.Alle.Count(s => s.Art == art) < n) yield return (art, "fehlt etwas", false);
        // Launcher und Spiel schreiben dieselbe Datei: nur die eigene Angabe ändert sich
        var datei = Path.Combine(data, "kosmetik.txt"); File.WriteAllText(datei, "umhang=eis\nkopf=krone\nname=Mo=ritz\nspaeter=1\nruecken=gibtsnicht\n");
        Stück.Merke(data, "fluegel", "papier"); var text = File.ReadAllText(datei);
        if (text != "umhang=eis\nkopf=krone\nname=Mo=ritz\nspaeter=1\nruecken=gibtsnicht\nfluegel=papier\n") yield return (text, "kosmetik.txt", true);
        if (Stück.Auswahl(data) is var w && (w["umhang"], w["kopf"], w["ruecken"], w["fluegel"], w["name"]) != ("eis", "krone", "", "papier", "Mo=ritz")) yield return (string.Join(' ', w), "Auswahl", true);
        File.WriteAllText(Path.Combine(data, "teilen.txt"), "umhang=ich\nneues=alle\nfreunde=a_1,b_2\nnetz=aus\n"); var t = Teilen.Lies(data); t.Wer["kopf"] = "freunde"; t.Merke(data); t = Teilen.Lies(data);
        if (!File.ReadAllText(Path.Combine(data, "teilen.txt")).Contains("neues=alle\n") || (t.Wer["umhang"], t.Wer["kopf"], t.Wer["ruecken"], t.An, t.Freunde.Count) != ("ich", "freunde", "alle", false, 2)) yield return ("teilen.txt", "Stufen", true);
        foreach (var (ein, soll) in new[] { ("  Mo  ritz ", "Mo ritz"), ("Füchsin\n😀", "Füchsin"), ("12345678901234567890", "1234567890123456"), ("   ", "") }) if (Stück.Tiername(ein) != soll) yield return (ein, "Tiername", false);
        // Eigener Umhang: Vorlage von Minecraft, großes Bild, Kaputtes
        static int Farbe(int x, int y) => 255 << 24 | x * 20 << 16 | y * 12 << 8;
        int[] Bild(int b, int h, Func<int, int, int> f) => [.. Enumerable.Range(0, b * h).Select(i => f(i % b, i / b))];
        var klein = Eigenbild.Zuschnitt(Bild(64, 32, (x, y) => x is >= 1 and < 11 && y is >= 1 and < 17 ? Farbe(x - 1, y - 1) : 255 << 24 | 0xFF00FF), 64, 32); var fein = Eigenbild.Zuschnitt(Bild(256, 128, (x, y) => x < 44 && y < 68 ? x is >= 4 and < 44 && y is >= 4 and < 68 ? Farbe((x - 4) / 4, (y - 4) / 4) : 255 << 24 : 0), 256, 128);
        for (var i = 0; i < 640; i++) if (klein[i] != Farbe(i % 20 / 2, i / 20 / 2) || fein[i] != klein[i]) { yield return ($"Punkt {i}", "Umhang aus der Vorlage", false); break; }
        var foto = Eigenbild.Zuschnitt(Bild(400, 200, (x, _) => x is >= 137 and < 263 ? -1 : 255 << 24), 400, 200); if (foto.Count(f => f == -1) != 640) yield return ("400 × 200", "Zuschnitt auf die Mitte", false);
        if (Eigenbild.Zuschnitt(new int[100 * 160], 100, 160)[0] is not (255 << 24 | 0x1B1E26)) yield return ("durchsichtig", "Grundfarbe", false);
        var q = Path.Combine(data, "bild.png"); void Lege(int b, int h) { var p = new System.Windows.Media.Imaging.PngBitmapEncoder(); p.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(Szene.Male(b, h, (x, y) => 255 << 24 | x))); using var f = File.Create(q); p.Save(f); }
        string Versuch() { try { Eigenbild.Übernimm(data, q); return "ok"; } catch (InvalidDataException e) { return e.Message; } }
        File.WriteAllText(q, "kein Bild"); if (!Versuch().Contains("nicht als Bild") || Eigenbild.Da(data)) yield return ("kein Bild", "Umhang", false);
        Lege(9000, 2); if (!Versuch().Contains("zu groß")) yield return ("9000 × 2", "Umhang", false);
        Lege(300, 300); if (Versuch() != "ok" || Eigenbild.Zeilen(data) is not { Count: 32 } z || z[0].Length != 20) { yield return ("300 × 300", "Umhang", true); yield break; }
        File.WriteAllBytes(q, File.ReadAllBytes(q)[..200]); if (Versuch() == "ok") yield return ("halbe Datei", "Umhang", false);
        Stück.Merke(data, "umhang", "eigen"); if (Stück.Auswahl(data)["umhang"] != "eigen") yield return ("eigen", "Auswahl", true);
        Eigenbild.Entferne(data); if (Stück.Auswahl(data)["umhang"] != "") yield return ("eigen ohne Bild", "Auswahl", false);
    }

    /// <summary>Ohne Argumente das Fenster. Zum Testen: --selbsttest, --list oder --install "1.8.9,1.21.1:neoforge" [--add modrinth:PROJEKT,curseforge:PROJEKT] [--search TEXT] [--curseforge URL] oder --paket DATEI|modrinth:PROJEKT|curseforge:PROJEKT oder --launcher ORDNER oder --neu PROFIL oder --update URL, im eigenen Bau auch --anmeldung URL [--konto] [--start PROFIL], dazu --mc ORDNER --data ORDNER.</summary>
    [STAThread]
    static int Main(string[] args)
    {
        string? Arg(string n) => Array.IndexOf(args, n) is >= 0 and var i && i + 1 < args.Length ? args[i + 1] : null;
        var data = Arg("--data") ?? Data;
        var core = new Core(Arg("--mc") ?? Mc, data);
        if (Arg("--curseforge") is { } url) Core.CurseForge = url;
        if (args.Contains("--selbsttest")) return Selbsttest();
        if (args.Contains("--einrichtung-testen")) // nicht im Selbsttest: den führt jeder Client vor dem Update aus, und ein PC ohne Registry-Rechte bekäme dann nie wieder eines
        {
            var fehler = Einrichtung.Prüfe().ToList(); using var o = new StreamWriter(System.Console.OpenStandardOutput(), new UTF8Encoding(false)); fehler.ForEach(o.WriteLine); o.WriteLine(fehler.Count == 0 ? "ALLES OK" : "FEHLER"); return fehler.Count == 0 ? 0 : 1;
        }
        if (args.Contains("--list") || Arg("--install") != null) return Task.Run(() => Console(core, Arg("--install")?.Split(','), Arg("--add")?.Split(',') ?? [], Arg("--search"))).Result;

        if (Core.Fassung == new Version(0, 0, 0) && Arg("--anmeldung") is { } test) // in einer veröffentlichten Fassung meldet nur Microsoft an
        {
            (Core.Testserver, Core.AppId, Core.Vermittler) = (test, "test", Arg("--vermittler") ?? "");
            if (args.Contains("--konto") || Arg("--start") != null) return Task.Run(() => Spielen(core, Arg("--start"))).Result;
        }
        if (Arg("--update") is { } quelle)
        {
            Core.UpdateAdresse = quelle; using var o = new StreamWriter(System.Console.OpenStandardOutput(), new UTF8Encoding(false));
            try { o.WriteLine($"{Core.Fassung}\t{Task.Run(core.LadeFassung).GetAwaiter().GetResult()}"); core.Tausche(); return 0; } catch (Exception e) { o.WriteLine($"{Core.Fassung}\tFEHLER\t{e.Message}"); return 1; }
        }
        if (args.Contains("--entfernen") || args.Contains("--einrichten") || args.Length == 0 && Einrichtung.Gemeint(Environment.ProcessPath!))
        {
            Sprache.Lade(data); var wohin = Arg("--wohin"); // nur zum Testen: alles in diesen Ordner
            var e = wohin == null ? Einrichtung.Windows : new(Path.Combine(wohin, "Desktop"), Path.Combine(wohin, "Start"), @"Software\FlintClient-Test-Fenster");
            return new Application().Run(new Setup(e, wohin == null ? Einrichtung.Vorschlag : Path.Combine(wohin, "Flint Client"), data, args.Contains("--entfernen")));
        }
        if (Arg("--neu") is { } neu) return Task.Run(async () => { await core.Install(core.Profile(await core.Versions()).First(p => p.Id == neu), 0, new Progress<string>()); return 0; }).Result;
        if ((Arg("--paket") ?? Arg("--launcher")) is { } von) return Task.Run(() => Holen(core, von, Arg("--launcher") != null)).Result;

        void Nochmal() { var start = new System.Diagnostics.ProcessStartInfo(Environment.ProcessPath!); foreach (var a in args) start.ArgumentList.Add(a); System.Diagnostics.Process.Start(start); }
        using var einzeln = new Einzeln(data == Data ? "FlintClient" : "FlintClient-Test-" + Convert.ToHexString(System.Security.Cryptography.SHA1.HashData(Encoding.UTF8.GetBytes(Path.GetFullPath(data).ToLowerInvariant())))[..12]);
        if (!einzeln.Erster) { if (!einzeln.Rufe()) { einzeln.Dispose(); Nochmal(); } return 0; }
        Sprache.Lade(data); Einrichtung.Windows.Merke(Environment.ProcessPath!);
        var app = new Application();
        app.DispatcherUnhandledException += (_, e) => { MessageBox.Show(e.Exception.Message, "Flint Client", MessageBoxButton.OK, MessageBoxImage.Error); e.Handled = true; };
        var fenster = new Hauptfenster(core, data); einzeln.Horche(fenster);
        var ende = app.Run(fenster); var ruf = einzeln.Taub();
        core.Tausche();
        if (ruf) { einzeln.Dispose(); Nochmal(); }
        return ende;
    }

    static async Task<int> Spielen(Core core, string? id)
    {
        using var o = new StreamWriter(System.Console.OpenStandardOutput(), new UTF8Encoding(false)) { AutoFlush = true };
        try
        {
            if (core.Angemeldet() == null) await core.Anmelden(u => o.WriteLine("BROWSER\t" + u), default);
            var k = await core.Frisch(); o.WriteLine($"KONTO\t{k.Id}\t{k.Name}\t{k.Token}"); if (Core.Vermittler != "") o.WriteLine("AUSWEIS\t" + await core.Ausweis(k));
            if (id != null) { var p = core.Profile(await core.Versions()).First(p => p.Id == id); o.WriteLine("PID\t" + (await core.Starte(p, 0, k, new Progress<string>())).Id); }
            return 0;
        }
        catch (Exception e) { o.WriteLine("FEHLER\t" + e.Message); return 1; }
    }

    static async Task<int> Holen(Core core, string von, bool launcher)
    {
        using var o = new StreamWriter(System.Console.OpenStandardOutput(), new UTF8Encoding(false)) { AutoFlush = true };
        var alle = await core.Versions(); var log = new Progress<string>(); var teile = von.Split(':');
        try
        {
            foreach (var f in launcher ? Core.Instanzen([von]) : []) { var p = await core.Übernimm(f, alle, 0, log); o.WriteLine($"{p.Id}\t{p.V.Id}\t{p.Loader}\t{p.LoaderVersion}"); }
            if (launcher) return 0;
            var (neu, hinweis) = Enum.TryParse<Source>(teile[0], true, out var quelle) ? await core.InstallPack(new Hit(quelle, teile[1], teile[1], "", 0, null, "", false), alle, 0, log) : await core.InstallFile(von, null, alle, 0, log);
            o.WriteLine($"{neu.Id}\t{neu.V.Id}\t{neu.Loader}\t{neu.LoaderVersion}\t{neu.Ram} GB\t{core.Mods(neu.Id).Count} Mods\t{hinweis}"); return 0;
        }
        catch (Exception e) { o.WriteLine("FEHLER\t" + e.Message); return 1; }
    }

    static async Task<int> Console(Core core, string[]? ids, string[] add, string? search)
    {
        using var o = TextWriter.Synchronized(new StreamWriter(System.Console.OpenStandardOutput(), new UTF8Encoding(false)) { AutoFlush = true });
        var log = new Progress<string>(t => { if (t.Contains(" ausgelassen: ")) o.WriteLine("\t\t" + t); });
        var all = await core.Versions();
        if (ids == null) { foreach (var v in all) o.WriteLine($"{v.Id}\t{v.Type}\t{string.Join(' ', v.Loaders)}"); return 0; }
        var bad = 0;
        foreach (var id in ids)
            try
            {
                var p = id.Split(':'); var v = all.First(v => v.Id == p[0]); var loader = p.Length > 1 ? Enum.Parse<Loader>(p[1], true) : v.Loaders[0];
                if (search != null) foreach (var s in new[] { Source.Modrinth, Source.CurseForge }) foreach (var h in await core.Search(s, search, v, loader, 0)) o.WriteLine($"{id}\t{h.Source}\t{h.Project}\t{h.Title}\t{h.Downloads}\t{(h.Blocked ? "nur Webseite" : "")}");
                var profil = Core.Standard(v, loader);
                if (add.Length == 0) await core.Install(profil, 0, log);
                foreach (var a in add) if (await core.AddMod(profil, Enum.Parse<Source>(a.Split(':')[0], true), a.Split(':')[1], 0, log) is { Length: > 0 } h) o.WriteLine($"{id}\tHINWEIS\t{h}");
                o.WriteLine($"{id}\t{loader}\t{string.Join(' ', core.Mods(profil.Id).Select(m => (m.Preset ? "" : "+") + m.File))}");
            }
            catch (Exception e) { bad++; o.WriteLine($"{id}\tFEHLER\t{e.Message}"); }
        return bad;
    }
}
