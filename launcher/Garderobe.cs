using System.IO;
using System.Net;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text.Json;
using System.Text.Json.Nodes;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Media.Media3D;

namespace FlintClient;

/// <summary>Ein Umhang, Flügelpaar, Haustier, Hut oder Rückenstück von Flint. Dieselbe Datei liest auch das Spiel, siehe dev/kosmetik.py und Kosmetik.java.</summary>
public sealed class Stück
{
    public static readonly string[] Arten = ["umhang", "fluegel", "haustier", "kopf", "ruecken"];
    public string Art = "", Id = "", Name = "";
    public bool Fliegt;
    /// <summary>Nur für Spieler, die der Vermittler in seiner Liste hat (vermittler/src/freigaben.json)</summary>
    public bool Sonder;
    public bool Gesperrt => Sonder && !Frei.Contains(Id);
    /// <summary>Was das gewählte Konto freigeschaltet hat</summary>
    public static HashSet<string> Frei = [];

    /// <summary>Zeilen „Kennung UUID UUID …“, das Spiel liest dieselbe Datei freigaben.txt</summary>
    public static HashSet<string> LiesFrei(string liste, string? konto) => konto is not { Length: 32 } ? [] : [.. liste.Split('\n').Select(z => z.Trim().Split(' ')).Where(w => w.Skip(1).Contains(konto)).Select(w => w[0])];
    /// <summary>Umhang: Bilder in der Sekunde</summary>
    public double Tempo;
    /// <summary>Umhang und Flügel: Farben zeilenweise, -1 = leer. Beim Umhang folgt nach je 16 Zeilen das nächste Bild.</summary>
    public List<int[]> Zeilen { get { Bereit(); return zeilen; } set => zeilen = value; }
    /// <summary>Licht: so hell leuchtet der Teil von selbst, 0 bis 15. Vierecke: je vier Ecken, außen ist, wo sie gegen den Uhrzeiger laufen.</summary>
    public sealed record Teil(string Name, Point3D Punkt, int Licht, List<(double[] Maß, int Farbe)> Quader, List<(Point3D E, Vector3D U, Vector3D V, int Farbe)> Flächen, List<(Point3D[] Ecken, int Farbe)> Vierecke);
    public List<Teil> Teile { get { Bereit(); return teile; } }
    /// <summary>Bewegliche Flügel aus einzelnen Federn, sonst null</summary>
    public Schwinge.Bau? Schwingen { get { Bereit(); return schwingen; } }
    List<int[]> zeilen = []; readonly List<Teil> teile = []; Schwinge.Bau? schwingen; List<string>? roh;

    static List<Stück>? alle;
    public static List<Stück> Alle => alle ??= Lies();

    static List<Stück> Lies()
    {
        var r = new List<Stück>(); using var s = new StreamReader(typeof(Stück).Assembly.GetManifestResourceStream("kosmetik.txt")!);
        while (s.ReadLine() is { } zeile)
        {
            if (zeile == "" || zeile[0] == '#') continue;
            if (!Arten.Contains(zeile[..Math.Max(0, zeile.IndexOf(' '))])) { r[^1].roh!.Add(zeile); continue; }
            var w = zeile.Split(' ');
            r.Add(new() { Art = w[0], Id = w[1], Name = w[2].Replace('_', ' '), Fliegt = w.Length > 3 && w[3] == "fliegt", Tempo = w[0] == "umhang" ? Z(w[3]) : 0, Sonder = w.Length > 4 && w[4] == "sonder", roh = [] });
        }
        return r;
    }

    static double Z(string t) => double.Parse(t, System.Globalization.CultureInfo.InvariantCulture);
    static int F(string t) => t == "-" ? -1 : Convert.ToInt32(t, 16);

    /// <summary>Baut die Formen, sobald sie jemand braucht. Beim Start zählen nur die Namen.</summary>
    void Bereit()
    {
        if (roh is not { } alt) return;
        roh = null; var punkte = new List<Point3D>(); var farben = new List<int[]>();
        foreach (var zeile in alt)
        {
            var w = zeile.Split(' ');
            switch (w[0])
            {
                case "teil": teile.Add(new(w[1], new(Z(w[2]), Z(w[3]), Z(w[4])), w.Length > 5 ? int.Parse(w[5]) : 0, [], [], [])); farben.Clear(); break;
                case "quader": teile[^1].Quader.Add(([.. w[1..7].Select(Z)], F(w[7]))); break;
                case "flaeche":
                    Vector3D V(int i) => new(Z(w[i]), Z(w[i + 1]), Z(w[i + 2])); var (e, u, v, b) = ((Point3D)V(1), V(4), V(7), int.Parse(w[10]));
                    for (var i = 11; i < w.Length; i++) if (F(w[i]) is >= 0 and var f) teile[^1].Flächen.Add((e + u * ((i - 11) % b) + v * ((i - 11) / b), u, v, f));
                    break;
                case "schwinge": schwingen = new(int.Parse(w[1]), Z(w[2]), Z(w[3])); break;
                case "glied": schwingen!.Glied([.. w[1..].Select(Z)]); break;
                case "haut": schwingen!.Haut([.. w[1..].Select(Z)]); break;
                case "punkte": punkte = [.. w[1..].Select(Z).Chunk(3).Select(p => new Point3D(p[0] / 100, p[1] / 100, p[2] / 100))]; schwingen?.Punkt(punkte); break; // in Hundertsteln
                case "farben": farben.Add([.. w[1..].Select(F)]); break;
                case "vierecke":
                    var n = w[1..].Select(int.Parse).Chunk(5).ToArray();
                    if (schwingen != null) { schwingen.Ecken = [.. n.SelectMany(q => q[..4])]; schwingen.Palette = [.. n.Select(q => q[4])]; schwingen.Farben = farben; }
                    else foreach (var q in n) teile[^1].Vierecke.Add(([.. q[..4].Select(i => punkte[i])], farben[0][q[4]]));
                    break;
                default: zeilen.Add([.. w.Select(F)]); break;
            }
        }
    }

    /// <summary>Was im Namen eines Haustiers stehen darf: bis zu 16 Zeichen aus Minecrafts Schrift, wie clean() in Kosmetik.java</summary>
    public static string Tiername(string s)
    {
        var b = new System.Text.StringBuilder();
        foreach (var c in s) if ((c is >= ' ' and < (char)127 || "äöüÄÖÜß".Contains(c)) && (c != ' ' || b.Length > 0 && b[^1] != ' ')) b.Append(c);
        return b.ToString()[..Math.Min(16, b.Length)].Trim();
    }

    public static Dictionary<string, string> Leer() => Arten.Concat(["name", "favoriten", "outfits"]).ToDictionary(a => a, _ => "");

    /// <summary>Was gerade angezogen ist, je Art eine Kennung oder leer, und unter „name“, wie das Haustier heißt. Favoriten und Outfits siehe Outfits.cs. Das Spiel schaut mehrmals in der Sekunde in dieselbe Datei.</summary>
    public static Dictionary<string, string> Auswahl(string data)
    {
        var r = Leer();
        try
        {
            foreach (var z in File.ReadAllLines(Path.Combine(data, "kosmetik.txt")))
                if (z.Split('=', 2) is not [var a, var id]) continue;
                else if (a == "name") r[a] = Tiername(id);
                else if (a is "favoriten" or "outfits") r[a] = id.Trim();
                else if (r.ContainsKey(a) && (Alle.Any(s => s.Art == a && s.Id == id && !s.Gesperrt) || a == "umhang" && id == Eigenbild.Id && Eigenbild.Da(data))) r[a] = id;
        }
        catch (IOException) { } // noch nie etwas ausgesucht
        return r;
    }

    /// <summary>Ändert nur diese eine Angabe, alles andere hat vielleicht gerade das Spiel geschrieben.</summary>
    public static void Merke(string data, string art, string wert) => Merke(data, new() { [art] = wert });

    public static void Merke(string data, Dictionary<string, string> neu) => Zettel.Setze(Path.Combine(data, "kosmetik.txt"), neu);
}

/// <summary>Eine Datei aus Zeilen „name=wert“, die Launcher und Spiel beide schreiben. Geändert wird nur, was man nennt. Alles andere bleibt stehen, auch was diese Fassung nicht kennt. Wie Zettel.java.</summary>
public static class Zettel
{
    public static List<string> Mit(IEnumerable<string> zeilen, Dictionary<string, string> neu) => [.. zeilen.Where(z => z != "" && !(z.IndexOf('=') is > 0 and var i && neu.ContainsKey(z[..i]))), .. neu.Select(n => $"{n.Key}={n.Value}")];

    public static void Setze(string datei, Dictionary<string, string> neu)
    {
        string[] alt = []; try { alt = File.ReadAllLines(datei); } catch (Exception e) when (e is FileNotFoundException or DirectoryNotFoundException) { } // noch nie etwas geändert
        Core.Tausche(datei, System.Text.Encoding.UTF8.GetBytes(string.Concat(Mit(alt, neu).Select(z => z + "\n"))));
    }
}

/// <summary>Ein Umhang, der dem Minecraft-Konto gehört</summary>
public sealed record Kontoumhang(string Id, string Name, string Bild, bool An);

/// <summary>Was Mojang zum angemeldeten Konto gespeichert hat. Skin ist leer, wenn die Standardfigur gilt.</summary>
public sealed record Kleidung(string Skin, bool Schmal, List<Kontoumhang> Umhänge);

public sealed partial class Core
{
    /// <summary>Schreibt so, dass das Spiel nie eine halbe Datei sieht.</summary>
    public static void Tausche(string datei, byte[] inhalt) { Directory.CreateDirectory(Path.GetDirectoryName(datei)!); File.WriteAllBytes(datei + ".tmp", inhalt); File.Move(datei + ".tmp", datei, true); }

    public async Task<Kleidung> HoleKleidung() => Lies(await Rede(Dienste + "minecraft/profile", null, (await Frisch()).Token));

    /// <summary>Zieht dem Konto einen Skin an. Das gilt sofort überall, auch ohne Flint.</summary>
    public async Task<Kleidung> SetzeSkin(byte[] png, bool schmal)
    {
        var bild = new ByteArrayContent(png); bild.Headers.ContentType = new("image/png");
        return Lies(await Rede(Dienste + "minecraft/profile/skins", new MultipartFormDataContent { { new StringContent(schmal ? "slim" : "classic"), "\"variant\"" }, { bild, "\"file\"", "\"skin.png\"" } }, (await Frisch()).Token));
    }

    /// <summary>null = ohne Umhang</summary>
    public async Task<Kleidung> SetzeUmhang(string? id) => Lies(await Rede(Dienste + "minecraft/profile/capes/active", id == null ? null : Text(new { capeId = id }), (await Frisch()).Token, id == null ? HttpMethod.Delete : HttpMethod.Put));

    static Kleidung Lies((HttpStatusCode Stand, JsonNode? J) antwort)
    {
        if (antwort.Stand == HttpStatusCode.Unauthorized) throw new IOException(Ü("Deine Anmeldung gilt nicht mehr. Melde dich in den Optionen ab und wieder an."));
        if (antwort.Stand != HttpStatusCode.OK || antwort.J is not { } j) throw new IOException(Üf($"Mojang hat das abgelehnt ({(string?)antwort.J?["errorMessage"] ?? ((int)antwort.Stand).ToString()})."));
        static bool An(JsonNode? n) => (string?)n?["state"] == "ACTIVE";
        static string Adresse(JsonNode? n) => ((string?)n?["url"] ?? "").Replace("http://", "https://");
        var skin = j["skins"]?.AsArray().FirstOrDefault(An);
        return new(Adresse(skin), (string?)skin?["variant"] == "SLIM", [.. (j["capes"]?.AsArray() ?? []).Select(c => new Kontoumhang((string)c!["id"]!, (string?)c["alias"] ?? Ü("Umhang"), Adresse(c), An(c)))]);
    }

    /// <summary>Lädt eine Skin- oder Umhang-Textur, nur von Mojang.</summary>
    public async Task<byte[]> HoleTextur(string url)
    {
        if (new Uri(url) is not { Host: "textures.minecraft.net", Scheme: "https" }) throw new IOException(Ü("Unerwartete Skin-Adresse: ") + url);
        return await Http.GetByteArrayAsync(Ort(url));
    }

    /// <summary>Jetzt getragener Skin auf diesem PC: für die Figur im Fenster und, wenn er frisch gewechselt wurde, für das laufende Spiel.</summary>
    public void MerkeSkin(byte[]? png, bool schmal, string? live = null)
    {
        string datei = Path.Combine(data, "skin.png"), slim = Path.Combine(data, "skin-schmal");
        if (png == null) { File.Delete(datei); File.Delete(slim); return; }
        Tausche(datei, png); if (schmal) File.WriteAllText(slim, ""); else File.Delete(slim);
        if (live != null) Tausche(Path.Combine(data, $"skin-{live.Replace("-", "")}.png"), png);
    }

    // ---- Skins, die schon einmal getragen wurden ----

    string Skins => Path.Combine(data, "skins");

    public List<string> SkinListe() => Directory.Exists(Skins) ? [.. new DirectoryInfo(Skins).GetFiles("*.png").OrderByDescending(f => f.CreationTimeUtc).Select(f => f.FullName)] : [];

    /// <summary>Legt einen Skin in die Sammlung. Der Name sagt, was drin ist und wie breit die Arme sind, gleiche Skins gibt es deshalb nur einmal.</summary>
    public string Sammle(byte[] png, bool schmal)
    {
        var datei = Path.Combine(Skins, Convert.ToHexString(SHA256.HashData(png))[..16].ToLowerInvariant() + (schmal ? "-schmal.png" : ".png"));
        if (!File.Exists(datei)) Tausche(datei, png);
        return datei;
    }

    public static bool IstSchmal(string datei) => datei.EndsWith("-schmal.png");
}

/// <summary>Baut die Stücke von Flint als 3D-Modelle. Maße wie im Spiel: 16 = ein Block.</summary>
public static class Schneider
{
    /// <summary>Viele einfarbige Flächen als ein Modell, die Farben stehen als Punkte in einem schmalen Bild.</summary>
    sealed class Stoff
    {
        const int Breit = 32; // Farben je Zeile im Bild
        readonly Szene.Flächen netz = new(); readonly Dictionary<int, int> farben = []; readonly List<(Point3D A, Point3D B, Point3D C, Point3D D, int F)> flächen = [];

        int Farbe(int f) { if (!farben.TryGetValue(f, out var i)) farben[f] = i = farben.Count; return i; }

        /// <summary>Außen ist, wo die Ecken gegen den Uhrzeiger laufen.</summary>
        public void Viereck(Point3D[] e, int farbe) => flächen.Add((e[0], e[1], e[2], e[3], Farbe(farbe)));

        public void Fläche(Point3D e, Vector3D u, Vector3D v, Vector3D außen, int farbe)
        {
            if (Vector3D.DotProduct(Vector3D.CrossProduct(v, u), außen) < 0) (u, v) = (v, u);
            flächen.Add((e, e + v, e + u + v, e + u, Farbe(farbe)));
        }

        public void Quader(Point3D e, Vector3D g, int farbe)
        {
            foreach (var (n, o, u, v) in Szene.Seiten) { Vector3D M(Vector3D a) => new(a.X * g.X, a.Y * g.Y, a.Z * g.Z); Fläche(e + M(o), M(u), M(v), n, farbe); }
        }

        public GeometryModel3D Fertig(Transform3D wie, int licht = 0)
        {
            var liste = farben.Keys.ToArray(); var hoch = (liste.Length + Breit - 1) / Breit;
            foreach (var (a, b, c, d, f) in flächen) netz.Viereck(a, b, c, d, new((f % Breit + .5) / Breit, (f / Breit + .5) / hoch));
            var stoff = Stoffe(Szene.Male(Breit, Math.Max(1, hoch), (x, y) => 255 << 24 | (y * Breit + x < liste.Length ? liste[y * Breit + x] : 0)), licht);
            return new(netz.Fertig(), stoff) { Transform = wie, BackMaterial = stoff }; // der gespiegelte Flügel zeigt seine Rückseiten
        }
    }

    /// <summary>Ein Stoff aus einzelnen Farbpunkten. licht: So hell leuchtet er von selbst, 0 bis 15.</summary>
    internal static Material Stoffe(BitmapSource farben, int licht)
    {
        var bild = Szene.Pinsel(Szene.Größer(farben)); if (licht == 0) return new DiffuseMaterial(bild);
        var hell = bild.Clone(); hell.Opacity = licht / 15d * .55; return new MaterialGroup { Children = { new DiffuseMaterial(bild), new EmissiveMaterial(hell) } };
    }

    internal static Vector3D Normale(Point3D a, Point3D b, Point3D c, Point3D d) { var n = Vector3D.CrossProduct(c - a, d - b); if (n.LengthSquared < 1e-12) return new(0, 0, 1); n.Normalize(); return n; }

    public static int Dunkler(int f, double k) => (int)((f >> 16 & 255) * k) << 16 | (int)((f >> 8 & 255) * k) << 8 | (int)((f & 255) * k);

    /// <summary>Die Flächen von Umhang oder Flügel in den Koordinaten von Minecrafts Spielermodell: y nach unten, hinten ist +z, siehe grid() in Kosmetik.java. X und Y sagen, welche Farbe gilt, K wie hell.</summary>
    public static IEnumerable<(Point3D E, Vector3D U, Vector3D V, Vector3D N, int X, int Y, double K)> Flächen(List<int[]> zeilen, bool umhang)
    {
        int b = zeilen[0].Length, n = umhang ? b / 10 : 1, h = umhang ? Umhang.Hoch * n : zeilen.Count; double dick = umhang ? .8 : .6, g = 1d / n; Vector3D X = new(g, 0, 0), Y = new(0, g, 0), Z = new(0, 0, dick); // n: Punkte je Pixel, der eigene Umhang ist doppelt so fein
        bool Leer(int x, int y) => x < 0 || y < 0 || x >= b || y >= h || zeilen[y][x] < 0;
        for (var y = 0; y < h; y++) for (var x = 0; x < b; x++)
        {
            if (Leer(x, y)) continue;
            double l = umhang ? 5 - (x + 1) * g : x, o = umhang ? y * g : y - 5; int links = umhang ? x + 1 : x - 1, rechts = umhang ? x - 1 : x + 1;
            yield return (new(l, o, dick), X, Y, Z, x, y, 1); yield return (new(l, o, 0), X, Y, -Z, x, y, umhang ? .55 : 1);
            if (Leer(links, y)) yield return (new(l, o, 0), Y, Z, -X, x, y, .8); if (Leer(rechts, y)) yield return (new(l + g, o, 0), Y, Z, X, x, y, .8);
            if (Leer(x, y - 1)) yield return (new(l, o, 0), X, Z, -Y, x, y, .8); if (Leer(x, y + 1)) yield return (new(l, o + g, 0), X, Z, Y, x, y, .8);
        }
    }

    public static GeometryModel3D Gewebe(List<int[]> zeilen, Transform3D wie)
    {
        var s = new Stoff(); foreach (var (e, u, v, n, x, y, k) in Flächen(zeilen, false)) s.Fläche(e, u, v, n, Dunkler(zeilen[y][x], k));
        return s.Fertig(wie);
    }

    /// <summary>Ein Haustier. bewegt: Drehungen für Kopf, Schwanz und Flügel, sonst steht es still. Vorn ist +z.</summary>
    public static Model3DGroup Tier(Stück t, Func<string, Transform3D?>? bewegt = null)
    {
        var g = new Model3DGroup { Transform = new RotateTransform3D(new AxisAngleRotation3D(new(0, 1, 0), 180)) };
        foreach (var (name, punkt, _, quader, flächen, _) in t.Teile)
        {
            var s = new Stoff(); foreach (var (m, f) in quader) s.Quader((Point3D)(new Point3D(m[0], m[1], m[2]) - punkt), new(m[3], m[4], m[5]), f);
            foreach (var (e, u, v, f) in flächen) s.Fläche(e - (Vector3D)punkt, u, v, Vector3D.CrossProduct(v, u), f);
            g.Children.Add(s.Fertig(new Transform3DGroup { Children = { bewegt?.Invoke(name) ?? Transform3D.Identity, new TranslateTransform3D((Vector3D)punkt) } }));
        }
        return g;
    }

    /// <summary>Ein Hut oder Rückenstück in den Koordinaten von Minecrafts Spielermodell</summary>
    public static Model3DGroup Ding(Stück t, Transform3D? schwingt = null)
    {
        var g = new Model3DGroup(); // ein Gurt liegt fest am Körper an
        foreach (var teil in t.Teile) { var s = new Stoff(); foreach (var (e, f) in teil.Vierecke) s.Viereck(e, f); g.Children.Add(s.Fertig(teil.Name == "gurt" ? Transform3D.Identity : schwingt ?? Transform3D.Identity, teil.Licht)); }
        return g;
    }

    /// <summary>Kleines Bild eines Stücks für die Auswahl</summary>
    public static ImageSource Bildchen(Stück s)
    {
        if (s.Art is "kopf" or "ruecken" || s.Schwingen != null)
        {
            var m = s.Schwingen != null ? new Model3DGroup() : Ding(s);
            if (s.Schwingen is { } f) foreach (var (flügel, k) in new Schwinge(f, 0, 0, .95).Modelle.Zip([-1, 1])) m.Children.Add(new Model3DGroup { Children = { flügel }, Transform = new RotateTransform3D(new AxisAngleRotation3D(new(0, 0, 1), f.Glieder.Exists(g => g.G[0] == 2) ? 0 : k * 26), new Point3D(0, 4.6, 0)) }); // angehoben füllen sie die Kachel besser
            var g = new Model3DGroup { Children = { m }, Transform = new ScaleTransform3D(1, -1, -1) }; var r = g.Bounds;
            return Foto(g, s.Schwingen is { } w ? r.SizeX * (w.Glieder.Exists(g => g.G[0] == 2) ? .97 : .58) : Math.Max(Math.Sqrt(r.SizeX * r.SizeX + r.SizeZ * r.SizeZ) * .95, r.SizeY + 1.5) + 1, r.Location + new Vector3D(r.SizeX, r.SizeY, r.SizeZ) / 2, s.Art == "kopf" ? 28 : s.Art == "ruecken" ? 205 : 180, s.Schwingen != null ? (byte)205 : (byte)150);
        }
        if (s.Art == "haustier") return Foto(Tier(s), s.Fliegt && s.Teile.Any(t => t.Name == "fluegelR") ? 20 : 17, new(0, s.Teile.SelectMany(t => t.Quader.Select(q => q.Maß[1] + q.Maß[4]).Concat(t.Flächen.Select(f => f.E.Y))).Max() / 2, 0), 28);
        if (s.Art == "umhang") { var n = s.Zeilen[0].Length / 10; return Szene.Größer(Szene.Male(10 * n, 16 * n, (x, y) => 255 << 24 | s.Zeilen[y][x])); }
        int b = s.Zeilen[0].Length; return Szene.Größer(Szene.Male(2 * b + 2, s.Zeilen.Count, (x, y) => { var i = x < b ? b - 1 - x : x - b - 2; return i < 0 || s.Zeilen[y][i] < 0 ? 0 : 255 << 24 | s.Zeilen[y][i]; }));
    }

    /// <summary>Ein Skin von vorn, flach zusammengesetzt</summary>
    public static ImageSource Vorderseite(BitmapSource skin, bool schmal)
    {
        var px = Szene.Punkte(skin); var arm = schmal ? 3 : 4; var alt = skin.PixelHeight == 32;
        var bild = new int[16 * 32];
        void Lege(int x, int y, int b, int h, int u, int v, bool spiegeln = false) { for (var j = 0; j < h; j++) for (var i = 0; i < b; i++) { var f = px[(v + j) * 64 + u + (spiegeln ? b - 1 - i : i)]; if (f >>> 24 > 127) bild[(y + j) * 16 + x + i] = f; } }
        Lege(4, 0, 8, 8, 8, 8); Lege(4, 8, 8, 12, 20, 20); Lege(4 - arm, 8, arm, 12, 44, 20); Lege(4, 20, 4, 12, 4, 20);
        if (alt) { Lege(12, 8, 4, 12, 44, 20, true); Lege(8, 20, 4, 12, 4, 20, true); } else { Lege(12, 8, arm, 12, 36, 52); Lege(8, 20, 4, 12, 20, 52); Lege(4, 8, 8, 12, 20, 36); Lege(4 - arm, 8, arm, 12, 44, 36); Lege(12, 8, arm, 12, 52, 52); Lege(4, 20, 4, 12, 4, 36); Lege(8, 20, 4, 12, 4, 52); }
        Lege(4, 0, 8, 8, 40, 8);
        return Szene.Größer(Szene.Male(16, 32, (x, y) => bild[y * 16 + x]));
    }

    static ImageSource Foto(Model3D modell, double breit, Point3D mitte, double drehen, byte grund = 150)
    {
        var richtung = new Vector3D(-Math.Sin(drehen * Math.PI / 180), -.35, -Math.Cos(drehen * Math.PI / 180));
        var v = new System.Windows.Controls.Viewport3D { Width = 150, Height = 150, Camera = new OrthographicCamera(mitte - richtung * 40, richtung, new(0, 1, 0), breit), Children = { new ModelVisual3D { Content = new Model3DGroup { Children = { new AmbientLight(Color.FromRgb(grund, grund, grund)), new DirectionalLight(Color.FromRgb(120, 120, 120), new RotateTransform3D(new AxisAngleRotation3D(new(0, 1, 0), drehen - 28)).Transform(new Vector3D(-.4, -1, -.7))), modell } } } } };
        v.Measure(new(150, 150)); v.Arrange(new(0, 0, 150, 150));
        var b = new RenderTargetBitmap(150, 150, 96, 96, PixelFormats.Pbgra32); b.Render(v); b.Freeze();
        return b;
    }
}

/// <summary>Ein Umhang, der im Wind weht und dessen Muster sich bewegt, gerechnet wie cloth() in Kosmetik.java.</summary>
public sealed class Umhang
{
    public const int Hoch = 16;
    public readonly GeometryModel3D Modell;
    /// <summary>So schräg hängt der Stoff oben, in Grad. Ein Rückenstück darüber kippt mit.</summary>
    public double Neigung { get; private set; }
    readonly MeshGeometry3D netz; readonly Point3D[] ruhe; readonly Vector3D[] richtung; readonly PointCollection[] bilder; readonly double tempo;

    /// <summary>zeilen: je Bild 16 mit 10 Farben, beim eigenen Umhang 32 mit 20</summary>
    public Umhang(List<int[]> zeilen, double tempo)
    {
        this.tempo = tempo; int b = zeilen[0].Length, h = Hoch * b / 10, n = zeilen.Count / h; var hell = new[] { 1, .55, .8 }; var f = new Szene.Flächen();
        foreach (var (e, u, v, außen, x, y, k) in Schneider.Flächen(zeilen, true))
        {
            var p = new System.Windows.Point((Array.IndexOf(hell, k) * b + x + .5) / (3 * b), (y + .5) / h / n); var (rechts, runter) = Vector3D.DotProduct(Vector3D.CrossProduct(v, u), außen) < 0 ? (v, u) : (u, v);
            f.Fläche(e, rechts, runter, [p, p, p, p]);
        }
        netz = f.Fertig().Clone(); ruhe = [.. netz.Positions]; richtung = [.. netz.Normals];
        bilder = [.. Enumerable.Range(0, n).Select(i => { var c = new PointCollection(netz.TextureCoordinates.Select(p => new System.Windows.Point(p.X, p.Y + (double)i / n))); c.Freeze(); return c; })];
        var stoff = new DiffuseMaterial(Szene.Pinsel(Szene.Größer(Szene.Male(3 * b, zeilen.Count, (x, y) => 255 << 24 | Schneider.Dunkler(zeilen[y][x % b], hell[x / b])))));
        Modell = new(netz, stoff) { Transform = new TranslateTransform3D(0, 0, 2.1) }; Wehe(0);
    }

    public void Wehe(double zeit)
    {
        static double S(double t) => Math.Sin(t * 2 * Math.PI);
        var w = Enumerable.Range(0, Hoch).Select(i => Math.Max(0, 7 + 2 * S(zeit * .32) + 4d * i / Hoch * S(zeit * .45 - i * .055)) * Math.PI / 180).ToArray();
        Neigung = (w[0] + w[7]) / 2 * 180 / Math.PI;
        double[] y = new double[Hoch + 1], z = new double[Hoch + 1], sin = new double[Hoch + 1], cos = new double[Hoch + 1];
        for (var i = 0; i <= Hoch; i++)
        {
            if (i > 0) { y[i] = y[i - 1] + Math.Cos(w[i - 1]); z[i] = z[i - 1] + Math.Sin(w[i - 1]); }
            (sin[i], cos[i]) = Math.SinCos((w[Math.Max(0, i - 1)] + w[Math.Min(Hoch - 1, i)]) / 2);
        }
        double Bei(double[] a, double hier) { var i = Math.Min((int)hier, Hoch - 1); return a[i] + (a[i + 1] - a[i]) * (hier - i); }
        netz.Positions = new(ruhe.Select(p => new Point3D(p.X, Bei(y, p.Y) - p.Z * Bei(sin, p.Y), Bei(z, p.Y) + p.Z * Bei(cos, p.Y))));
        netz.Normals = new(richtung.Select((n, k) => { double s = Bei(sin, ruhe[k].Y), c = Bei(cos, ruhe[k].Y); return new Vector3D(n.X, n.Y * c - n.Z * s, n.Y * s + n.Z * c); }));
        netz.TextureCoordinates = bilder[(int)(zeit * tempo) % bilder.Length];
    }
}
