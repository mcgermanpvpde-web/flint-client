using System.IO;
using System.IO.Compression;
using System.Text;
using System.Text.RegularExpressions;

namespace FlintClient;

/// <summary>Ein eingeschalteter Mod. Ids: seine eigenen Kennungen, Dabei: auch die der Mods, die in ihm stecken.</summary>
public sealed record ModDatei(string Datei, string Name, HashSet<string> Ids, HashSet<string> Dabei);

public enum Ursache { Unklar, Mod, Fehlt, Streit, Fassung, Lader, Speicher, PcSpeicher, Treiber, Programm, Flint }

/// <summary>Was Flint in einem Bericht erkannt hat. Schuld: Mods, die man ausschalten könnte. Fehlt: Kennung eines Mods, den es bräuchte. Seite: wo es den Treiber gibt.</summary>
public sealed record Befund(Ursache Ursache, string Text, List<ModDatei> Schuld, string? Fehlt = null, string? Seite = null);

/// <summary>Ein Absturz: Befund, dazu die Datei zum Öffnen und ihr Inhalt zum Kopieren</summary>
public sealed record Absturz(Befund Befund, string? Datei, string Inhalt);

/// <summary>Liest Absturzberichte von Minecraft, Fabric, Forge, NeoForge und Java. Passt nichts eindeutig, bleibt es bei „Unklar“, geraten wird nicht.</summary>
static class Deuter
{
    const RegexOptions Zeilen = RegexOptions.Multiline;

    /// <summary>wer: In welchen Mods liegt diese Datei (Klasse oder Mixin-Liste)?</summary>
    public static Befund Deute(string bericht, string jvm, string log, IReadOnlyList<ModDatei> mods, Func<string, List<ModDatei>> wer)
    {
        static string Ein(string id) => id.ToLowerInvariant().Replace('_', '-');
        ModDatei? Mit(string id) => mods.FirstOrDefault(m => m.Ids.Any(i => Ein(i) == Ein(id))) ?? mods.FirstOrDefault(m => m.Dabei.Any(i => Ein(i) == Ein(id)));
        string Nenne(string id) => Mit(id) is { } m && m.Ids.Any(i => Ein(i) == Ein(id)) ? m.Name : id;
        List<ModDatei> Liste(params string[] ids) => [.. ids.Select(Mit).OfType<ModDatei>().Distinct()];
        Befund Mod(ModDatei t, string mehr = "") => new(Ursache.Mod, Üf($"Wahrscheinlich liegt es am Mod „{t.Name}“.{mehr} Schalte ihn aus und starte noch einmal."), [t]);
        var text = Regex.Replace(bericht + "\n" + log, "§.", "");

        // Java selbst ist abgestürzt
        if (jvm.Contains("insufficient memory for the Java Runtime") || Regex.IsMatch(text, @"java\.lang\.OutOfMemoryError: unable to create (new )?native thread"))
            return new(Ursache.PcSpeicher, Ü("Auf deinem PC war kein Arbeitsspeicher mehr frei. Schließe andere Programme, zum Beispiel den Browser. Hilft das nicht, gib dem Profil weniger Arbeitsspeicher."), []);
        if (Regex.IsMatch(text + jvm, @"java\.lang\.OutOfMemoryError: (Java heap space|GC overhead limit exceeded|Direct buffer memory|Cannot reserve)|OutOfMemory encountered: Java heap space"))
            return new(Ursache.Speicher, Ü("Minecraft hatte zu wenig Arbeitsspeicher."), []);
        if (Regex.Match(jvm, @"^# Problematic frame:\s*\n# C\s+\[([^\]+]+)", Zeilen) is { Success: true } rahmen)
        {
            var dll = rahmen.Groups[1].Value.Trim(); var klein = dll.ToLowerInvariant();
            foreach (var (muster, firma, seite) in new[] { ("^(ati|amd)", "AMD", "https://www.amd.com/de/support"), ("^nv(ogl|wgf|api|gpu|d3d)", "NVIDIA", "https://www.nvidia.com/de-de/drivers/"), (@"^ig.*(icd|d3d|gl|xe|um)\w*\.dll", "Intel", "https://www.intel.de/content/www/de/de/download-center/home.html") })
                if (Regex.IsMatch(klein, muster)) return new(Ursache.Treiber, Üf($"Der Grafiktreiber von {firma} ist abgestürzt ({dll}). Hol dir dort den neuesten Treiber und starte den PC danach neu."), [], null, seite);
            foreach (var (muster, programm) in new[] { ("rtsshooks", Ü("RivaTuner oder MSI Afterburner")), ("gameoverlayrenderer", Ü("das Steam-Overlay")), ("discordhook", Ü("das Discord-Overlay")), ("graphics-hook", "OBS"), ("nvspcap", Ü("die Aufnahme von NVIDIA")) })
                if (klein.Contains(muster)) return new(Ursache.Programm, Üf($"Ein anderes Programm hat sich in Minecraft eingehängt und es abstürzen lassen: {programm} ({dll}). Schalte es aus und starte noch einmal."), []);
        }

        // Fabric: Mods, die nicht zusammenpassen
        foreach (var m in Regex.Matches(text, @"^\s*- Mod (?:'(?<wn>[^'\n]+)' \((?<w>[^)\n]+)\)|(?<w>[\w-]+))(?: \S+)? (?<was>requires|is incompatible with|breaks|conflicts with) (?<v>.+?) of (?:mod )?(?:'(?<dn>[^'\n]+)' \((?<d>[^)\n]+)\)|(?<d>[\w-]+)), (?<rest>.+)$", Zeilen).OrderBy(m => m.Groups["rest"].Value.Contains("missing") ? 0 : 1)) // was fehlt, lässt sich am leichtesten beheben
        {
            string w = m.Groups["w"].Value, d = m.Groups["d"].Value, wn = m.Groups["wn"] is { Success: true } a ? a.Value : Nenne(w), dn = m.Groups["dn"] is { Success: true } b ? b.Value : Nenne(d), rest = m.Groups["rest"].Value;
            if (m.Groups["was"].Value != "requires") return new(Ursache.Streit, Üf($"„{wn}“ und „{dn}“ vertragen sich nicht. Schalte einen von beiden aus."), Liste(w, d));
            if (rest.Contains("missing")) return Fehlend(w, wn, d);
            return Falsch(w, wn, d, dn);
        }
        if (Regex.Match(text, @"ModResolutionException: .*?: (\S+) requires \{(\S+) @ ") is { Success: true } uralt) return Fehlend(uralt.Groups[1].Value, Nenne(uralt.Groups[1].Value), uralt.Groups[2].Value);

        // Forge und NeoForge: etwas fehlt oder ist zu alt
        if (Regex.Match(text, @"Mod ID: '([^']+)', Requested by: '([^']+)', Expected range: '[^']*', Actual version: '([^']*)'") is { Success: true } f) return Braucht(f.Groups[2].Value, f.Groups[1].Value, f.Groups[3].Value.Contains("MISSING"));
        if (Regex.Match(text, @"\bMod (\S+) requires (\S+) .+? or above\s+Currently, \S+ is (not installed)?") is { Success: true } g) return Braucht(g.Groups[1].Value, g.Groups[2].Value, g.Groups[3].Success);
        if (Regex.Match(text, @"MissingModsException: Mod (\S+) \(.*?\) requires \[?([\w-]+)") is { Success: true } h) return Braucht(h.Groups[1].Value, h.Groups[2].Value, Mit(h.Groups[2].Value) == null);

        Befund Braucht(string w, string d, bool fehlt) => fehlt ? Fehlend(w, Nenne(w), d) : Falsch(w, Nenne(w), d, Nenne(d));
        Befund Fehlend(string w, string wn, string d) => d is "minecraft" or "java" ? Falsch(w, wn, d, d) : new(Ursache.Fehlt, Üf($"„{wn}“ braucht den Mod „{d}“, und der ist nicht installiert."), Liste(w), d);
        Befund Falsch(string w, string wn, string d, string dn) => d switch
        {
            "minecraft" => new(Ursache.Fassung, Üf($"„{wn}“ ist für eine andere Minecraft-Version gemacht. Schalte den Mod aus oder nimm eine passende Fassung."), Liste(w)),
            "java" => new(Ursache.Fassung, Üf($"„{wn}“ braucht ein anderes Java, als diese Minecraft-Version benutzt. Meist ist der Mod für eine andere Version gemacht."), Liste(w)),
            "fabricloader" or "fabric-loader" or "forge" or "neoforge" => new(Ursache.Lader, Üf($"„{wn}“ braucht eine andere Fassung des Mod-Loaders."), Liste(w)),
            _ => new(Ursache.Fassung, Üf($"„{wn}“ passt nicht zu dieser Fassung von „{dn}“. Aktualisiere beide auf der Profilseite oder schalte „{wn}“ aus."), Liste(w)),
        };

        // Ein Mod ist schon beim Laden gescheitert
        foreach (var muster in new[] { @"Failure message: .*?\((\S+?)\) has failed to load", @"LoaderExceptionModCrash: Caught exception from .*?\((\S+?)\)", @"Could not execute entrypoint stage '[^']*' due to errors, provided by '([^']+)'" })
            if (Regex.Match(text, muster) is { Success: true } l && Mit(l.Groups[1].Value) is { } schuld) return Mod(schuld);
        foreach (var z in text.Split('\n').Where(z => Regex.IsMatch(z, @"Mixin apply .*failed|MixinApplyError|InvalidInjectionException|InvalidMixinException|InjectionError|MixinPreProcessorException")))
            if ((Regex.Match(z, @"(?:from|for) mod ([\w-]+)") is { Success: true } v && Mit(v.Groups[1].Value) is { } mm ? mm : Regex.Match(z, @"([\w.-]+\.json):") is { Success: true } j ? Einer(wer(j.Groups[1].Value)) : null) is { } schuld)
                return Mod(schuld, Ü(" Er passt nicht zu dieser Version oder zu einem anderen Mod."));
        if (Regex.Match(text, @"UnsupportedClassVersionError: ([\w/$]+) has been compiled") is { Success: true } k && Einer(wer(k.Groups[1].Value + ".class")) is { } neuer) return Falsch(neuer.Ids.FirstOrDefault() ?? "", neuer.Name, "java", "Java") with { Schuld = [neuer] };
        if (Regex.Match(bericht, @"Suspected Mods?:(?<a>[^\n]*(?:\n\t\t[^\n]*)*)") is { Success: true } s && Liste([.. Regex.Matches(s.Groups["a"].Value, @"\(([\w-]+)\)").Select(x => x.Groups[1].Value)]).Where(t => !Gerüst(t)).ToList() is [var einziger]) return Mod(einziger);

        // Wer steht im Fehler ganz oben? Die innerste Ursache zählt zuerst.
        var kopf = Regex.Match(bericht, @"^Description: [^\n]*\n(.*?)(?=^A detailed walkthrough|^-- |\z)", Zeilen | RegexOptions.Singleline).Groups[1].Value;
        foreach (var teil in Regex.Split(kopf, "^Caused by: ", Zeilen).Reverse())
        {
            if (Regex.IsMatch(teil.Split('\n').FirstOrDefault(z => z.Trim() != "") ?? "", @"\bflint[./]([A-Z]|game)")) return Selbst();
            var spiel = false;
            foreach (Match r in Regex.Matches(teil, @"^\s*at (?:\S*/)?([\w.$]+)\.([\w$<>]+)\((.*)$", Zeilen).Take(12))
            {
                string klasse = r.Groups[1].Value, methode = r.Groups[2].Value;
                if (klasse.StartsWith("flint.")) { if (spiel) break; return Selbst(); } // steht Minecraft darüber, hat Flint den Aufruf nur weitergegeben
                spiel |= Regex.IsMatch(klasse, @"^(net\.minecraft|com\.mojang)\.");
                var t = Regex.Match(methode, @"^[\w]+\$[a-z0-9]+\$([\w-]+?)\$") is { Success: true } mixin && mods.FirstOrDefault(x => x.Ids.Contains(mixin.Groups[1].Value)) is { } x ? x
                    : Regex.Match(r.Groups[3].Value, @"\[([^\[\]%]+?\.jar)") is { Success: true } jar && mods.FirstOrDefault(y => y.Datei.Equals(jar.Groups[1].Value, StringComparison.OrdinalIgnoreCase)) is { } y ? y
                    : Regex.IsMatch(klasse, @"^(java|javax|jdk|sun|com\.sun|net\.minecraft|com\.mojang|org\.lwjgl|net\.fabricmc\.loader|cpw\.mods|net\.minecraftforge|net\.neoforged|org\.spongepowered|org\.apache|com\.google|it\.unimi|io\.netty|kotlin|kotlinx|scala|org\.joml|org\.slf4j|oshi)\.") ? null
                    : Einer(wer(klasse.Split('$')[0].Replace('.', '/') + ".class"));
                if (t != null && !Gerüst(t)) return Mod(t);
            }
        }
        var satz = kopf != "" ? Fehlerzeilen(kopf).FirstOrDefault("") : Fehlerzeilen(log).LastOrDefault("");
        return new(Ursache.Unklar, Ü("Flint hat die Ursache nicht erkannt.") + (kopf == "" && jvm != "" ? Ü(" Java selbst ist abgestürzt.") : satz == "" ? "" : kopf != "" ? Üf($" Im Bericht steht: {satz}") : Üf($" Zuletzt steht im Protokoll: {satz}")), []);

        static ModDatei? Einer(List<ModDatei> alle) => alle is [var t] ? t : null;
        static Befund Selbst() => new(Ursache.Flint, Ü("Der Fehler steckt wohl in Flint selbst. Kopiere den Bericht und gib uns Bescheid. Bis dahin hilft es, Flint in diesem Profil auszuschalten."), []);
        static bool Gerüst(ModDatei t) => t.Ids.Any(i => i is "fabric-api" or "fabric" or "legacy-fabric-api" or "forge" or "neoforge" or "mixinbooter" or "unimixins"); // durch sie läuft jeder Aufruf
    }

    /// <summary>Neues Java schreibt UTF-8, altes die Zeichen von Windows. Falsch gelesen bliebe ein Benutzername mit Umlaut stehen.</summary>
    public static string Text(byte[] b) { try { return new UTF8Encoding(false, true).GetString(b); } catch (DecoderFallbackException) { return Encoding.Latin1.GetString(b); } }

    /// <summary>Die Fehlermeldungen in einem Text, ohne Zeitstempel und höchstens 160 Zeichen</summary>
    static IEnumerable<string> Fehlerzeilen(string text) => Regex.Matches(text, @"^(?:\[[^\n]*?\]:? )?(?:Caused by: |Exception in thread ""[^""]*"" )?((?:[a-z][\w]*\.)+(?=[A-Z])[\w$]*(?:Exception|Error|Throwable)\b[^\n]*)", Zeilen).Select(m => m.Groups[1].Value.Trim()).Select(z => z.Length > 160 ? z[..160] + " …" : z);

    /// <summary>Macht unkenntlich, was andere nichts angeht: Benutzername, Kontoschlüssel, Name und Kennung des Kontos, Mail-Adressen und Server.</summary>
    public static string Säubere(string text, string benutzer, params string[] geheim)
    {
        foreach (var g in geheim.Where(g => g.Length > 2).OrderByDescending(g => g.Length)) text = text.Replace(g, "***", StringComparison.OrdinalIgnoreCase);
        text = Regex.Replace(text, @"(?i)([\\/]+(?:Users|home|Documents and Settings)[\\/]+)[^\\/\r\n""'<>|;]+", "$1***");
        text = Regex.Replace(text, @"(?im)^((?:USERNAME|COMPUTERNAME|USERDOMAIN|USERPROFILE|HOMEPATH|LOGONSERVER)=).*$", "$1***");
        text = Regex.Replace(text, @"eyJ[\w-]+\.[\w-]+(?:\.[\w-]*)?", "***");
        text = Regex.Replace(text, @"(?i)(access_?token|refresh_?token|session[_ ]?id(?: is)?|auth_session|FLINT_NETZ)([""']?\s*[=:,]?\s*[""']?)(?!\*\*\*)[^\s""',;)]{3,}", "$1$2***");
        text = Regex.Replace(text, @"\btoken:[^\s:]+:[0-9a-fA-F-]+", "token:***");
        text = Regex.Replace(text, @"(Connecting to )[^\s,]+, \d+", "$1***");
        text = Regex.Replace(text, @"(?i)[\w.+-]+@[a-z][\w-]*(?:\.[\w-]+)*\.[a-z]{2,}\b", "***");
        return benutzer.Length < 3 ? text : Regex.Replace(text, $@"(?i)(?<![\w]){Regex.Escape(benutzer)}(?![\w])", "***");
    }
}

public sealed partial class Core
{
    /// <summary>Sucht nach einem Spiel, das mit einem Fehlercode geendet hat, den Beleg für einen Absturz. null = es gibt keinen, zum Beispiel wenn jemand das Spiel im Task-Manager beendet hat. früh: schon beim Starten gestorben, dann braucht es keinen.</summary>
    public Absturz? Untersuche(Profil p, int pid, DateTime seit, bool früh)
    {
        var dir = InstanceDir(p.Id); seit = seit.AddSeconds(-2);
        string? Neu(string ordner, string muster) => Directory.Exists(Path.Combine(dir, ordner)) ? Directory.GetFiles(Path.Combine(dir, ordner), muster).Where(f => File.GetLastWriteTime(f) >= seit).OrderByDescending(File.GetLastWriteTime).FirstOrDefault() : null;
        static string Lies(string? f) { if (f == null) return ""; try { using var s = new FileStream(f, FileMode.Open, FileAccess.Read, FileShare.ReadWrite | FileShare.Delete); var b = new byte[s.Length]; s.ReadExactly(b); return Deuter.Text(b).Replace("\r\n", "\n"); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { return ""; } }
        string? bericht = Neu("crash-reports", "*.txt"), jvm = Neu("", $"hs_err_pid{pid}.log"), log = Neu("logs", "latest.log") ?? Neu("", "fabricloader.log") ?? Neu("", "ForgeModLoader-client-0.log");
        var ende = string.Join('\n', Lies(log).Split('\n').TakeLast(400)); var inhalt = bericht != null ? Lies(bericht) : jvm != null ? Lies(jvm) : ende;

        // Erst wenn es darauf ankommt, wird in die Mod-Dateien hineingesehen
        List<(ModDatei T, HashSet<string> Drin)>? offen = null; var mods = new List<ModDatei>(); var ordner = Path.Combine(dir, "mods");
        foreach (var f in Directory.Exists(ordner) ? Directory.GetFiles(ordner, "*.jar") : [])
            try { using var s = File.OpenRead(f); var i = Inspect(s, p.Loader); mods.Add(new(Path.GetFileName(f), i.Name ?? Zerlege(OhneEndung(f)).Name, i.Ids, [.. i.Has.Select(h => h.Id)])); } catch (Exception e) when (e is IOException or UnauthorizedAccessException) { mods.Add(new(Path.GetFileName(f), Path.GetFileName(f), [], [])); }
        List<ModDatei> Wer(string datei)
        {
            offen ??= [.. mods.Select(t => { var drin = new HashSet<string>(); try { using var z = ZipFile.OpenRead(Path.Combine(ordner, t.Datei)); Sammle(z, drin); } catch (Exception e) when (e is IOException or InvalidDataException) { } return (t, drin); })];
            return [.. offen.Where(o => o.Drin.Contains(datei)).Select(o => o.T)];
        }
        static void Sammle(ZipArchive z, HashSet<string> drin)
        {
            foreach (var e in z.Entries)
                if (e.FullName.EndsWith(".jar")) { var m = new MemoryStream(); using (var s = e.Open()) s.CopyTo(m); try { using var innen = new ZipArchive(m); Sammle(innen, drin); } catch (InvalidDataException) { } }
                else drin.Add(e.FullName);
        }
        var befund = Deuter.Deute(Lies(bericht), Lies(jvm), ende, mods, Wer);
        return bericht == null && jvm == null && befund.Ursache == Ursache.Unklar && !früh ? null : new(befund, bericht ?? jvm ?? log, inhalt);
    }

    /// <summary>Den Bericht so, dass man ihn weitergeben kann</summary>
    public string Kopierbar(Profil p, Absturz a, Konto konto)
    {
        var dashed = Guid.TryParse(konto.Id, out var id) ? id.ToString() : konto.Id; var mods = Path.Combine(InstanceDir(p.Id), "mods");
        return Deuter.Säubere($"Flint {Fassung}, Minecraft {p.V.Id}, {p.Loader} {p.LoaderVersion}\nMods: {string.Join(", ", Directory.Exists(mods) ? Directory.GetFiles(mods, "*.jar").Select(Path.GetFileName) : [])}\n\n{a.Inhalt}", Environment.UserName, konto.Token, konto.Id, dashed, konto.Name);
    }

    static string Kurzname(string id) => id is "fabric" ? "fabric-api" : id.Replace('_', '-');

    /// <summary>Gibt es den fehlenden Mod bei Modrinth für dieses Profil?</summary>
    public async Task<bool> GibtEs(Profil p, string id)
    {
        try { return await Latest(Source.Modrinth, Uri.EscapeDataString(Kurzname(id)), p.V, p.Loader, true) != null; }
        catch (Exception e) when (e is System.Net.Http.HttpRequestException or TaskCanceledException) { return false; }
    }

    /// <summary>Installiert den fehlenden Mod. Bringt die Datei die gesuchte Kennung doch nicht mit, kommt sie wieder weg.</summary>
    public async Task<string> HoleFehlenden(Profil p, string id, int ramGb, IProgress<string> log)
    {
        var vorher = Mods(p.Id).Select(m => m.Key).ToHashSet();
        var hinweis = await AddMod(p, Source.Modrinth, Uri.EscapeDataString(Kurzname(id)), ramGb, log);
        bool Hat(Mod m) { using var s = File.OpenRead(Path.Combine(InstanceDir(p.Id), "mods", m.Datei)); return Inspect(s, p.Loader).Has.Any(h => h.Id == id); }
        var neu = Mods(p.Id).Where(m => !vorher.Contains(m.Key)).ToList();
        if (neu.Any(Hat)) return hinweis;
        foreach (var m in neu) await RemoveMod(p, m, log);
        throw new IOException(Üf($"Der Mod von Modrinth ist nicht der gesuchte „{id}“."));
    }
}
