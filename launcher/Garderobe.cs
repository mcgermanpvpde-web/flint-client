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

/// <summary>Ein Umhang, Flügelpaar oder Haustier von Flint. Dieselbe Datei liest auch das Spiel, siehe dev/kosmetik.py und Kosmetik.java.</summary>
public sealed class Stück
{
    public static readonly string[] Arten = ["umhang", "fluegel", "haustier"];
    public string Art = "", Id = "", Name = "";
    public bool Fliegt;
    /// <summary>Umhang und Flügel: Farben zeilenweise, -1 = leer</summary>
    public List<int[]> Zeilen = [];
    public List<(string Name, Point3D Punkt, List<(double[] Maß, int Farbe)> Quader)> Teile = [];

    static List<Stück>? alle;
    public static List<Stück> Alle => alle ??= Lies();

    static List<Stück> Lies()
    {
        var r = new List<Stück>(); using var s = new StreamReader(typeof(Stück).Assembly.GetManifestResourceStream("kosmetik.txt")!);
        double Z(string t) => double.Parse(t, System.Globalization.CultureInfo.InvariantCulture); int F(string t) => t == "-" ? -1 : Convert.ToInt32(t, 16);
        while (s.ReadLine() is { } zeile)
        {
            if (zeile == "" || zeile[0] == '#') continue;
            var w = zeile.Split(' ');
            if (Arten.Contains(w[0])) r.Add(new() { Art = w[0], Id = w[1], Name = w[2], Fliegt = w.Length > 3 && w[3] == "fliegt" });
            else if (w[0] == "teil") r[^1].Teile.Add((w[1], new(Z(w[2]), Z(w[3]), Z(w[4])), []));
            else if (w[0] == "quader") r[^1].Teile[^1].Quader.Add(([.. w[1..7].Select(Z)], F(w[7])));
            else r[^1].Zeilen.Add([.. w.Select(F)]);
        }
        return r;
    }

    /// <summary>Was gerade angezogen ist, je Art eine Kennung oder leer. Das Spiel schaut mehrmals in der Sekunde in dieselbe Datei.</summary>
    public static Dictionary<string, string> Auswahl(string data)
    {
        var r = Arten.ToDictionary(a => a, _ => "");
        try { foreach (var z in File.ReadAllLines(Path.Combine(data, "kosmetik.txt"))) if (z.Split('=') is [var a, var id] && r.ContainsKey(a) && Alle.Any(s => s.Art == a && s.Id == id)) r[a] = id; }
        catch (IOException) { } // noch nie etwas ausgesucht
        return r;
    }

    public static void Merke(string data, Dictionary<string, string> wahl) => Core.Tausche(Path.Combine(data, "kosmetik.txt"), System.Text.Encoding.UTF8.GetBytes(string.Concat(Arten.Select(a => $"{a}={wahl[a]}\n"))));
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
        if (antwort.Stand == HttpStatusCode.Unauthorized) throw new IOException("Deine Anmeldung gilt nicht mehr. Melde dich in den Optionen ab und wieder an.");
        if (antwort.Stand != HttpStatusCode.OK || antwort.J is not { } j) throw new IOException($"Mojang hat das abgelehnt ({(string?)antwort.J?["errorMessage"] ?? ((int)antwort.Stand).ToString()}).");
        static bool An(JsonNode? n) => (string?)n?["state"] == "ACTIVE";
        static string Adresse(JsonNode? n) => ((string?)n?["url"] ?? "").Replace("http://", "https://");
        var skin = j["skins"]?.AsArray().FirstOrDefault(An);
        return new(Adresse(skin), (string?)skin?["variant"] == "SLIM", [.. (j["capes"]?.AsArray() ?? []).Select(c => new Kontoumhang((string)c!["id"]!, (string?)c["alias"] ?? "Umhang", Adresse(c), An(c)))]);
    }

    /// <summary>Lädt eine Skin- oder Umhang-Textur, nur von Mojang.</summary>
    public async Task<byte[]> HoleTextur(string url)
    {
        if (new Uri(url) is not { Host: "textures.minecraft.net", Scheme: "https" }) throw new IOException("Unerwartete Skin-Adresse: " + url);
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
        readonly Szene.Flächen netz = new(); readonly List<int> farben = []; readonly List<(Point3D E, Vector3D U, Vector3D V, int F)> flächen = [];

        public void Fläche(Point3D e, Vector3D u, Vector3D v, Vector3D außen, int farbe)
        {
            if (Vector3D.DotProduct(Vector3D.CrossProduct(v, u), außen) < 0) (u, v) = (v, u);
            var i = farben.IndexOf(farbe); if (i < 0) { i = farben.Count; farben.Add(farbe); }
            flächen.Add((e, u, v, i));
        }

        public void Quader(Point3D e, Vector3D g, int farbe)
        {
            foreach (var (n, o, u, v) in Szene.Seiten) { Vector3D M(Vector3D a) => new(a.X * g.X, a.Y * g.Y, a.Z * g.Z); Fläche(e + M(o), M(u), M(v), n, farbe); }
        }

        public GeometryModel3D Fertig(Transform3D wie)
        {
            foreach (var (e, u, v, f) in flächen) { var p = new System.Windows.Point((f + .5) / farben.Count, .5); netz.Fläche(e, u, v, [p, p, p, p]); }
            var stoff = new DiffuseMaterial(Szene.Pinsel(Szene.Größer(Szene.Male(farben.Count, 1, (x, _) => 255 << 24 | farben[x]))));
            return new(netz.Fertig(), stoff) { Transform = wie, BackMaterial = stoff }; // der gespiegelte Flügel zeigt seine Rückseiten
        }
    }

    static int Dunkler(int f, double k) => (int)((f >> 16 & 255) * k) << 16 | (int)((f >> 8 & 255) * k) << 8 | (int)((f & 255) * k);

    /// <summary>Umhang oder ein Flügel in den Koordinaten von Minecrafts Spielermodell: y nach unten, hinten ist +z, siehe grid() in Kosmetik.java.</summary>
    public static GeometryModel3D Gewebe(List<int[]> zeilen, bool umhang, Transform3D wie)
    {
        var s = new Stoff(); double dick = umhang ? .8 : .6; int b = zeilen[0].Length, h = zeilen.Count;
        bool Leer(int x, int y) => x < 0 || y < 0 || x >= b || y >= h || zeilen[y][x] < 0;
        for (var y = 0; y < h; y++) for (var x = 0; x < b; x++)
        {
            if (Leer(x, y)) continue;
            int f = zeilen[y][x], rand = Dunkler(f, .8); double l = umhang ? 4 - x : x, o = umhang ? y : y - 5; Vector3D X = new(1, 0, 0), Y = new(0, 1, 0), Z = new(0, 0, dick); int links = umhang ? x + 1 : x - 1, rechts = umhang ? x - 1 : x + 1;
            s.Fläche(new(l, o, dick), X, Y, Z, f); s.Fläche(new(l, o, 0), X, Y, -Z, umhang ? Dunkler(f, .55) : f);
            if (Leer(links, y)) s.Fläche(new(l, o, 0), Y, Z, -X, rand); if (Leer(rechts, y)) s.Fläche(new(l + 1, o, 0), Y, Z, X, rand);
            if (Leer(x, y - 1)) s.Fläche(new(l, o, 0), X, Z, -Y, rand); if (Leer(x, y + 1)) s.Fläche(new(l, o + 1, 0), X, Z, Y, rand);
        }
        return s.Fertig(wie);
    }

    /// <summary>Ein Haustier. bewegt: Drehungen für Kopf, Schwanz und Flügel, sonst steht es still. Vorn ist +z.</summary>
    public static Model3DGroup Tier(Stück t, Func<string, Transform3D?>? bewegt = null)
    {
        var g = new Model3DGroup { Transform = new RotateTransform3D(new AxisAngleRotation3D(new(0, 1, 0), 180)) };
        foreach (var (name, punkt, quader) in t.Teile)
        {
            var s = new Stoff(); foreach (var (m, f) in quader) s.Quader((Point3D)(new Point3D(m[0], m[1], m[2]) - punkt), new(m[3], m[4], m[5]), f);
            g.Children.Add(s.Fertig(new Transform3DGroup { Children = { bewegt?.Invoke(name) ?? Transform3D.Identity, new TranslateTransform3D((Vector3D)punkt) } }));
        }
        return g;
    }

    /// <summary>Kleines Bild eines Stücks für die Auswahl</summary>
    public static ImageSource Bildchen(Stück s)
    {
        if (s.Art == "haustier") return Foto(Tier(s), s.Fliegt && s.Teile.Any(t => t.Name == "fluegelR") ? 20 : 17, new(0, s.Teile.Max(t => t.Quader.Max(q => q.Maß[1] + q.Maß[4])) / 2, 0), 28);
        if (s.Art == "umhang") return Szene.Größer(Szene.Male(10, 16, (x, y) => 255 << 24 | s.Zeilen[y][x]));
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

    static ImageSource Foto(Model3D modell, double breit, Point3D mitte, double drehen)
    {
        var richtung = new Vector3D(-Math.Sin(drehen * Math.PI / 180), -.35, -Math.Cos(drehen * Math.PI / 180));
        var v = new System.Windows.Controls.Viewport3D { Width = 150, Height = 150, Camera = new OrthographicCamera(mitte - richtung * 40, richtung, new(0, 1, 0), breit), Children = { new ModelVisual3D { Content = new Model3DGroup { Children = { new AmbientLight(Color.FromRgb(150, 150, 150)), new DirectionalLight(Color.FromRgb(120, 120, 120), new(-.4, -1, -.7)), modell } } } } };
        v.Measure(new(150, 150)); v.Arrange(new(0, 0, 150, 150));
        var b = new RenderTargetBitmap(150, 150, 96, 96, PixelFormats.Pbgra32); b.Render(v); b.Freeze();
        return b;
    }
}
