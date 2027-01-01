using System.IO;
using System.Text.Json.Nodes;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Media.Media3D;

namespace FlintClient;

/// <summary>Die Startseite: Silvester auf einer Lichtung aus echten Minecraft-Blöcken, mit deiner Figur am Lagerfeuer, einem Otter und Feuerwerk. Texturen und Modelle von Minecraft liest Core.Textures aus der Datei auf diesem PC, Flint liefert keine mit.</summary>
public sealed class Szene : Grid
{
    enum Block { Luft, Schnee, Erde, Stein, Stamm, StammQuer, Nadeln, Obsidian }
    static readonly string[] Muster = ["snow", "grass_block_snow", "dirt", "stone", "spruce_log", "spruce_log_top", "spruce_leaves", "obsidian"];
    const int Oben = 0, Seite = 1, ErdeM = 2, SteinM = 3, Rinde = 4, Ringe = 5, NadelnM = 6, ObsidianM = 7, Ecken = 7, Nebel = 6;
    static readonly Point3D Feuer = new(.4, 1, 2.6), Spieler = new(-2.1, 1, 4.1);
    static readonly Color Dunst = Color.FromRgb(24, 34, 54);

    readonly Dictionary<(int X, int Y, int Z), Block> welt = [];
    readonly PerspectiveCamera kamera = new() { FieldOfView = 46 };
    readonly AxisAngleRotation3D kopfY = new(new(0, 1, 0), 0), kopfX = new(new(1, 0, 0), 0), armR = new(new(1, 0, 0), 0), armL = new(new(1, 0, 0), 0);
    readonly PointLight glut = new(Colors.Orange, Feuer + new Vector3D(.5, 1.5, 2.4)) { Range = 12, ConstantAttenuation = .6, LinearAttenuation = .12, QuadraticAttenuation = .05 };
    readonly ImageBrush flamme = Pinsel(), portal = Pinsel();
    readonly Model3DGroup figur = new(), kleider = new(), hut = new(), tier = new();
    readonly AxisAngleRotation3D dreh = new(new(0, 1, 0), 24), flugR = new(new(0, 1, 0), 0), flugL = new(new(0, 1, 0), 0), gepäck = new(new(1, 0, 0), 0), tierKopf = new(new(0, 1, 0), 0), tierSchwanz = new(new(0, 1, 0), 0), tierR = new(new(0, 0, 1), 0), tierL = new(new(0, 0, 1), 0);
    readonly TranslateTransform3D tierOrt = new();
    Stück? haustier;
    Umhang? umhang;
    Schwinge? schwinge;
    /// <summary>Die Figur zeigt ihren Rücken, dort sitzen Umhang und Flügel.</summary>
    public bool Hinten;
    /// <summary>So viel Platz bleibt links neben der großen Glasfläche.</summary>
    public double Streifen = 262;
    readonly ScaleTransform3D jahr = new(1, 1, 1, -1.1, 5, -7);
    readonly Himmel himmel = new(false), konfetti = new(true);
    BitmapSource[] flammen = [], wirbel = [];
    string ordner = "";
    double zeit, mausX, mausY;
    Point3D ort, blick;
    int seite;

    public Szene() => Children.Add(himmel);

    /// <summary>Baut die Welt auf, sobald die Texturen da sind.</summary>
    public void Lade(string texturen)
    {
        ordner = texturen;
        flammen = Bilder("campfire_fire"); wirbel = Bilder("nether_portal");
        Baue();
        var alles = new Model3DGroup { Children = { new AmbientLight(Color.FromRgb(62, 72, 102)), new DirectionalLight(Color.FromRgb(88, 100, 134), new(.5, -1, -.75)), glut, new PointLight(Color.FromRgb(120, 56, 200), new(4.5, 3.5, -3.6)) { Range = 7, ConstantAttenuation = .5, LinearAttenuation = .2, QuadraticAttenuation = .06 } } };
        alles.Children.Add(new GeometryModel3D(Netz(), new DiffuseMaterial(Pinsel(Atlas()))));
        var glühen = new MaterialGroup { Children = { new DiffuseMaterial(flamme), new EmissiveMaterial(flamme) } };
        Modell(alles, "template_campfire", Feuer, new() { ["#log"] = new DiffuseMaterial(Pinsel(Bilder("campfire_log")[0])), ["#lit_log"] = Leuchtet("campfire_log_lit", .5), ["#fire"] = glühen });
        Modell(alles, "template_lantern", new(1.55, 2, .15), new() { ["#lantern"] = Leuchtet("lantern", .7) });
        Jahr(alles);
        Schatten(alles, Spieler.X, Spieler.Z, 1.3); Schatten(alles, 3.1, 3.7, 1.5);
        figur.Transform = new Transform3DGroup { Children = { new ScaleTransform3D(.9375, .9375, .9375), new RotateTransform3D(dreh), new TranslateTransform3D((Vector3D)Spieler) } };
        alles.Children.Add(figur);
        kleider.Transform = new Transform3DGroup { Children = { new ScaleTransform3D(1 / 16d, -1 / 16d, -1 / 16d), new TranslateTransform3D(0, 1.5, 0), figur.Transform } };
        hut.Transform = new Transform3DGroup { Children = { new ScaleTransform3D(1 / 16d, -1 / 16d, -1 / 16d), new TranslateTransform3D(0, 1.5, 0), new RotateTransform3D(kopfX, new(0, 1.5, 0)), new RotateTransform3D(kopfY, new(0, 1.5, 0)), figur.Transform } };
        tier.Transform = new Transform3DGroup { Children = { new ScaleTransform3D(.68 / 16, .68 / 16, .68 / 16), new RotateTransform3D(new AxisAngleRotation3D(new(0, 1, 0), 32)), tierOrt } };
        alles.Children.Add(kleider); alles.Children.Add(hut); alles.Children.Add(tier);
        var tor = new Flächen(); tor.Fläche(new(4, 5, -4.5), new(2, 0, 0), new(0, -3, 0), [new(0, 0), new(2, 0), new(2, 3), new(0, 3)]);
        portal.TileMode = TileMode.Tile;
        alles.Children.Add(new GeometryModel3D(tor.Fertig(), new MaterialGroup { Children = { new DiffuseMaterial(portal), new EmissiveMaterial(portal) } })); // spät, weil halb durchsichtig
        Otter(alles);
        himmel.Mond = Größer(Bilder("full_moon")[0]);
        Children.Add(new Viewport3D { Camera = kamera, IsHitTestVisible = false, Children = { new ModelVisual3D { Content = alles } } });
        Children.Add(konfetti);
    }

    /// <summary>Fährt zum Blickwinkel einer Seite. Neben der großen Glasfläche bleibt dort links ein Streifen frei: für das Portal, das Lagerfeuer oder deine Figur.</summary>
    public void Fahre(int zu) => seite = zu;

    (Point3D Ort, Point3D Blick) Kamera()
    {
        if (seite == 0) return (new(0, 4.3, 15.8), new(.2, 2.75, 0));
        var (ziel, weit) = seite switch { 1 => (new Point3D(5, 3.4, -4.5), 13d), 2 => (new Point3D(.9, 2.1, 3.1), 8), 3 => (new Point3D(-2.1, 2.2, 4.1), 6.5), _ => (new Point3D(-1.95, 1.95, 4.1), 8.8) };
        var x = ziel.X + (1 - (Streifen + 18) / Math.Max(600, ActualWidth)) * Math.Tan(kamera.FieldOfView * Math.PI / 360) * weit;
        return (new(x, ziel.Y + .5, ziel.Z + weit), new(x, ziel.Y - .1, ziel.Z));
    }

    /// <summary>Ein Bild weiter, 0 = Standbild</summary>
    public void Bewege(double dt)
    {
        zeit += dt;
        himmel.Zeit = konfetti.Zeit = zeit;
        if (flammen.Length == 0) return;
        double x = 0, y = 0;
        if (IsLoaded && ActualWidth > 0) { var maus = Mouse.GetPosition(this); x = Math.Clamp(maus.X / ActualWidth * 2 - 1, -1, 1); y = Math.Clamp(maus.Y / ActualHeight * 2 - 1, -1, 1); }
        mausX += (x - mausX) * Math.Min(1, dt * 3); mausY += (y - mausY) * Math.Min(1, dt * 3);
        var (o, b) = Kamera(); var nah = dt == 0 ? 1 : 1 - Math.Exp(-dt * 5);
        ort += (o - ort) * nah; blick += (b - blick) * nah;
        jahr.ScaleX = jahr.ScaleY = jahr.ScaleZ = Math.Clamp((ort.Z - 12.8) / 3, 0, 1); // nur auf der Startseite, sonst steht es hinter dem Schriftzug
        kamera.Position = ort + new Vector3D(mausX * .5, mausY * -.25, 0); kamera.LookDirection = blick - kamera.Position;
        kopfY.Angle = mausX * 40 - 14; kopfX.Angle = mausY * 18; // schaut zum Mauszeiger
        armR.Angle = Math.Sin(zeit * 1.2) * 3; armL.Angle = -armR.Angle;
        dreh.Angle += ((Hinten && seite == 4 ? 200 : 24) - dreh.Angle) * nah; if (Hinten && seite == 4) kopfY.Angle = Math.Clamp(-kopfY.Angle, -30, 30);
        double S(double tempo) => Math.Sin(zeit * tempo * 2 * Math.PI);
        umhang?.Wehe(zeit); gepäck.Angle = umhang?.Neigung ?? 0; schwinge?.Bewege(Math.Min(dt, .1), zeit); flugR.Angle = 34 + 11 * S(.42); flugL.Angle = -flugR.Angle; // wie in Kosmetik.java
        if (haustier is { } t)
        {
            tierKopf.Angle = 12 * S(.13); tierSchwanz.Angle = 14 * S(.45);
            tierR.Angle = -(t.Id == "biene" ? 28 * S(9) : t.Id == "geist" ? 14 * S(.7) : t.Fliegt ? 8 + 32 * S(1.5) : 8 + 3 * S(.5)); tierL.Angle = -tierR.Angle;
            tierOrt.OffsetX = Spieler.X + .78; tierOrt.OffsetY = Spieler.Y + (t.Fliegt ? .75 + .07 * S(.33) : 0); tierOrt.OffsetZ = Spieler.Z + .75;
        }
        flamme.ImageSource = flammen[(int)(zeit * 10) % flammen.Length]; portal.ImageSource = wirbel[(int)(zeit * 20) % wirbel.Length];
        var hell = .92 + .08 * Math.Sin(zeit * 11) * Math.Sin(zeit * 7.3);
        glut.Color = Color.FromRgb((byte)(255 * hell), (byte)(138 * hell), (byte)(56 * hell));
    }

    // ---- Welt ----

    internal static double Zufall(int a, int b, int c = 0) { var h = unchecked((uint)(a * 374761393 + b * 668265263 + c * 1274126177)); h = unchecked((h ^ h >> 13) * 1274126177); return (h ^ h >> 16) % 1000 / 1000d; }

    static int Höhe(int x, int z) => x is >= 2 and <= 7 && z is >= -7 and <= -3 ? 0 : (int)Math.Round(Math.Max(0, (Math.Sqrt(x * x + (z - 2) * (z - 2)) - 6) * .2 + .9 * Math.Sin(x * .37 + 1) * Math.Cos(z * .42)) * (z > 3 ? .3 : 1));

    void Baue()
    {
        for (var x = -18; x <= 18; x++) for (var z = -18; z <= 9; z++) { var h = Höhe(x, z); for (var y = h - 3; y <= h; y++) welt[(x, y, z)] = y == h ? Block.Schnee : Block.Erde; }
        for (var x = 3; x <= 6; x++) for (var y = 1; y <= 5; y++) if (x is 3 or 6 || y is 1 or 5) welt[(x, y, -5)] = Block.Obsidian;
        welt[(1, 1, 0)] = welt[(0, 1, 0)] = Block.StammQuer; // zum Sitzen
        foreach (var (x, z) in new[] { (-5, 0), (-6, 0), (7, 1), (-3, -4) }) welt[(x, Höhe(x, z) + 1, z)] = Block.Stein;
        foreach (var (x, z, h) in new[] { (-7, 0, 7), (-10, -3, 8), (-13, -8, 7), (-12, 2, 7), (10, -3, 7), (12, -7, 7), (11, 1, 7), (14, -1, 8) }) Fichte(x, Höhe(x, z) + 1, z, h);
    }

    /// <summary>Baut eine Fichte wie Minecraft selbst: von oben wechseln schmale und immer breitere Lagen.</summary>
    void Fichte(int x, int y, int z, int h)
    {
        for (var i = 0; i < h; i++) welt[(x, y + i, z)] = Block.Stamm;
        for (int lage = y + h, r = 0, grenze = 1, start = 0; lage > y + 1; lage--)
        {
            for (var a = -r; a <= r; a++) for (var b = -r; b <= r; b++) if (r == 0 || Math.Abs(a) != r || Math.Abs(b) != r) welt.TryAdd((x + a, lage, z + b), Block.Nadeln);
            if (r >= grenze) { r = start; start = 1; grenze = Math.Min(grenze + 1, 2); } else r++;
        }
    }

    Block An(double x, double y, double z) => welt.GetValueOrDefault(((int)x, (int)y, (int)z));

    /// <summary>Alle sichtbaren Blockseiten als ein Netz. Je mehr Blöcke an der Ecke einer Seite stehen, desto dunkler wird sie dort, so wie bei Minecrafts weichem Licht. Mit der Entfernung verschwindet alles im Dunst.</summary>
    MeshGeometry3D Netz()
    {
        var f = new Flächen();
        void Teile(Point3D ecke, Vector3D u, Vector3D v, int muster, int nebel, bool quer, Func<int, int, int> dunkel)
        {
            var d = new[] { dunkel(-1, -1), dunkel(1, -1), dunkel(-1, 1), dunkel(1, 1) }; var n = d.All(k => k == d[0]) ? 1 : 4;
            for (var i = 0; i < n * n; i++)
            {
                double a = i % n / (double)n, b = i / n / (double)n, g = 1d / n, rand = .004, x = a + g / 2, y = b + g / 2;
                var schatten = Math.Round(((d[0] * (1 - x) + d[1] * x) * (1 - y) + (d[2] * (1 - x) + d[3] * x) * y) * 2);
                Point P(double s, double t) { if (quer) (s, t) = (t, s); return new((muster + rand + s * (1 - 2 * rand)) / Muster.Length, (nebel * Ecken + schatten + rand + t * (1 - 2 * rand)) / (Ecken * Nebel)); }
                f.Fläche(ecke + u * a + v * b, u * g, v * g, [P(a, b), P(a + g, b), P(a + g, b + g), P(a, b + g)]);
            }
        }
        foreach (var ((x, y, z), b) in welt)
        {
            var nebel = (int)Math.Clamp((Math.Sqrt(x * x + (z - 4) * (z - 4)) - 7) / 2.6, 0, Nebel - 1); var frei = An(x, y + 1, z) == Block.Luft;
            foreach (var (n, o, u, v) in Seiten)
            {
                if (An(x + n.X, y + n.Y, z + n.Z) != Block.Luft) continue;
                var muster = b switch
                {
                    Block.Schnee => n.Y > 0 ? Oben : n.Y < 0 || !frei ? ErdeM : Seite, Block.Erde => ErdeM, Block.Stein => SteinM, Block.Stamm => n.Y == 0 ? Rinde : Ringe, Block.StammQuer => n.X == 0 ? Rinde : Ringe, Block.Nadeln => NadelnM, _ => ObsidianM,
                };
                Teile(new Point3D(x, y, z) + o, u, v, muster, nebel, b == Block.StammQuer && n.X == 0, (i, j) => { int A(int p, int q) => An(x + n.X + u.X * p + v.X * q, y + n.Y + u.Y * p + v.Y * q, z + n.Z + u.Z * p + v.Z * q) == Block.Luft ? 0 : 1; return A(i, 0) + A(0, j) + A(i, j); });
            }
            if (frei && b is (Block.Nadeln or Block.Stein)) // dünne Schneeschicht obendrauf
                foreach (var (n, o, u, v) in Seiten)
                    if (n.Y > 0) Teile(new(x, y + 1.125, z), u, v, Oben, nebel, false, (i, j) => An(x + i, y + 1, z) != Block.Luft || An(x, y + 1, z + j) != Block.Luft ? 1 : 0);
                    else if (n.Y == 0 && !(An(x + n.X, y, z + n.Z) is Block.Nadeln && An(x + n.X, y + 1, z + n.Z) == Block.Luft)) Teile(new(x + o.X, y + 1.125, z + o.Z), u, v * .125, Oben, nebel, false, (_, _) => 0);
        }
        return f.Fertig();
    }

    /// <summary>Normale, linke obere Ecke, Richtung nach rechts und nach unten</summary>
    internal static readonly (Vector3D N, Vector3D O, Vector3D U, Vector3D V)[] Seiten =
    [
        (new(0, 0, 1), new(0, 1, 1), new(1, 0, 0), new(0, -1, 0)), (new(0, 0, -1), new(1, 1, 0), new(-1, 0, 0), new(0, -1, 0)), (new(1, 0, 0), new(1, 1, 1), new(0, 0, -1), new(0, -1, 0)),
        (new(-1, 0, 0), new(0, 1, 0), new(0, 0, 1), new(0, -1, 0)), (new(0, 1, 0), new(0, 1, 0), new(1, 0, 0), new(0, 0, 1)), (new(0, -1, 0), new(0, 0, 1), new(1, 0, 0), new(0, 0, -1)),
    ];
    static readonly string[] SeitenNamen = ["south", "north", "east", "west", "up", "down"];

    /// <summary>Sammelt Vierecke zu einem Netz.</summary>
    internal sealed class Flächen
    {
        readonly MeshGeometry3D m = new();

        /// <summary>bild: Texturpunkte links oben, rechts oben, rechts unten, links unten</summary>
        public void Fläche(Point3D ecke, Vector3D u, Vector3D v, Point[] bild)
        {
            var i = m.Positions.Count; var n = Vector3D.CrossProduct(v, u); n.Normalize();
            foreach (var p in new[] { ecke, ecke + u, ecke + u + v, ecke + v }) { m.Positions.Add(p); m.Normals.Add(n); }
            foreach (var p in bild) m.TextureCoordinates.Add(p);
            foreach (var k in new[] { 0, 3, 2, 0, 2, 1 }) m.TriangleIndices.Add(i + k);
        }

        /// <summary>Vier freie Ecken, von außen gesehen gegen den Uhrzeiger, in einer Farbe</summary>
        public void Viereck(Point3D a, Point3D b, Point3D c, Point3D d, Point bild)
        {
            var i = m.Positions.Count; var n = Schneider.Normale(a, b, c, d);
            foreach (var p in new[] { a, b, c, d }) { m.Positions.Add(p); m.Normals.Add(n); m.TextureCoordinates.Add(bild); }
            foreach (var k in new[] { 0, 1, 2, 0, 2, 3 }) m.TriangleIndices.Add(i + k);
        }

        /// <summary>Eine Seite (siehe Seiten) eines Quaders</summary>
        public void Seite(int s, Point3D ecke, Vector3D g, Point[] bild) { Vector3D Mal(Vector3D a) => new(a.X * g.X, a.Y * g.Y, a.Z * g.Z); Fläche(ecke + Mal(Seiten[s].O), Mal(Seiten[s].U), Mal(Seiten[s].V), bild); }

        public MeshGeometry3D Fertig() { m.Freeze(); return m; }
    }

    /// <summary>Zeichnet ein Blockmodell aus Minecrafts eigener Beschreibung.</summary>
    void Modell(Model3DGroup g, string name, Point3D ort, Dictionary<string, Material> stoffe)
    {
        foreach (var e in JsonNode.Parse(File.ReadAllText(Path.Combine(ordner, name + ".json")))!["elements"]!.AsArray())
        {
            Point3D P(string k) { var a = e![k]!.AsArray(); return new((double)a[0]! / 16, (double)a[1]! / 16, (double)a[2]! / 16); }
            var drehen = e!["rotation"] is { } r ? new RotateTransform3D(new AxisAngleRotation3D(new(0, 1, 0), (double)r["angle"]!), new(.5, .5, .5)) : Transform3D.Identity;
            foreach (var (seite, fläche) in e["faces"]!.AsObject())
            {
                var uv = fläche!["uv"]!.AsArray().Select(n => (double)n! / 16).ToArray(); var dreh = (int?)fläche["rotation"] / 90 ?? 0;
                Point[] ecken = [new(uv[0], uv[1]), new(uv[2], uv[1]), new(uv[2], uv[3]), new(uv[0], uv[3])];
                var f = new Flächen(); f.Seite(Array.IndexOf(SeitenNamen, seite), P("from"), P("to") - P("from"), [.. Enumerable.Range(0, 4).Select(i => ecken[(i + 4 - dreh) % 4])]);
                g.Children.Add(new GeometryModel3D(f.Fertig(), stoffe[(string)fläche["texture"]!]) { Transform = new Transform3DGroup { Children = { drehen, new TranslateTransform3D((Vector3D)ort) } } });
            }
        }
    }

    static void Schatten(Model3DGroup g, double x, double z, double größe)
    {
        var f = new Flächen(); f.Fläche(new(x - größe / 2, 1.01, z - größe / 2), new(größe, 0, 0), new(0, 0, größe), [new(0, 0), new(1, 0), new(1, 1), new(0, 1)]);
        g.Children.Add(new GeometryModel3D(f.Fertig(), new DiffuseMaterial(new RadialGradientBrush(Color.FromArgb(110, 8, 12, 24), Color.FromArgb(0, 8, 12, 24)))));
    }

    // ---- Figuren ----

    /// <summary>Ein Körperteil, aufgebaut wie in Minecraft: Quader in Pixeln, dazu die Ecke seiner Abwicklung in der Textur.</summary>
    static void Teil(Model3DGroup g, Material stoff, double bildB, double bildH, Point3D ecke, Vector3D größe, double u, double v, double dicker = 0, Transform3D? drehen = null)
    {
        double b = größe.X, h = größe.Y, t = größe.Z; var f = new Flächen();
        for (var i = 0; i < 6; i++)
        {
            var (x, y, w, k) = i switch { 0 => (t, t, b, h), 1 => (2 * t + b, t, b, h), 2 => (t + b, t, t, h), 3 => (0, t, t, h), 4 => (t, 0, b, t), _ => (t + b, 0, b, t) };
            double l = (u + x + .02) / bildB, o = (v + y + .02) / bildH, r = (u + x + w - .02) / bildB, un = (v + y + k - .02) / bildH;
            f.Seite(i, new((ecke.X - dicker) / 16, (ecke.Y - dicker) / 16, (ecke.Z - dicker) / 16), new((b + 2 * dicker) / 16, (h + 2 * dicker) / 16, (t + 2 * dicker) / 16), [new(l, o), new(r, o), new(r, un), new(l, un)]);
        }
        g.Children.Add(new GeometryModel3D(f.Fertig(), stoff) { Transform = drehen ?? Transform3D.Identity });
    }

    /// <summary>Zeigt den Skin des Spielers.</summary>
    public void ZeigeSkin(BitmapSource skin, bool schmal)
    {
        var stoff = new DiffuseMaterial(Pinsel(Größer(skin))); var alt = skin.PixelHeight < skin.PixelWidth; double arm = schmal ? 3 : 4, hoch = alt ? 32 : 64; // Skins von früher: keine zweite Schicht, linke Seite wie rechte
        figur.Children.Clear();
        var kopf = new Transform3DGroup { Children = { new RotateTransform3D(kopfX, new(0, 1.5, 0)), new RotateTransform3D(kopfY, new(0, 1.5, 0)) } };
        Transform3D rechts = new RotateTransform3D(armR, new(0, 1.4, 0)), links = new RotateTransform3D(armL, new(0, 1.4, 0));
        void T(double x, double y, double z, double b, double h, double t, int u, int v, Transform3D? d = null, double dicker = 0) => Teil(figur, stoff, 64, hoch, new(x, y, z), new(b, h, t), u, v, dicker, d);
        T(-4, 0, -2, 4, 12, 4, 0, 16); T(0, 0, -2, 4, 12, 4, alt ? 0 : 16, alt ? 16 : 48); T(-4, 12, -2, 8, 12, 4, 16, 16);
        T(-4 - arm, 12, -2, arm, 12, 4, 40, 16, rechts); T(4, 12, -2, arm, 12, 4, alt ? 40 : 32, alt ? 16 : 48, links); T(-4, 24, -4, 8, 8, 8, 0, 0, kopf);
        T(-4, 24, -4, 8, 8, 8, 32, 0, kopf, .5);
        if (alt) return;
        T(-4, 0, -2, 4, 12, 4, 0, 32, null, .25); T(0, 0, -2, 4, 12, 4, 0, 48, null, .25); T(-4, 12, -2, 8, 12, 4, 16, 32, null, .25);
        T(-4 - arm, 12, -2, arm, 12, 4, 40, 32, rechts, .25); T(4, 12, -2, arm, 12, 4, 48, 48, links, .25);
    }

    /// <summary>Zieht der Figur alles an und stellt das Haustier daneben. umhang: je Bild 16 Zeilen mit 10 Farben, von Flint oder vom Konto. Wer wohin rückt, steht in onBack() in Kosmetik.java.</summary>
    public void ZeigeKleider(List<int[]>? stoff, double tempo, Stück? flügel, Stück? t, Stück? kopf = null, Stück? rücken = null)
    {
        kleider.Children.Clear(); tier.Children.Clear(); hut.Children.Clear(); haustier = t; schwinge = null;
        if (kopf != null) hut.Children.Add(Schneider.Ding(kopf));
        if (rücken != null) kleider.Children.Add(Schneider.Ding(rücken, stoff == null ? null : new Transform3DGroup { Children = { new RotateTransform3D(gepäck, new(0, 0, 2)), new TranslateTransform3D(0, 0, 1) } }));
        var breiter = rücken == null ? 0 : 2.6; var tiefer = stoff == null ? 0 : 1.1;
        if (flügel?.Schwingen is { } bau) { schwinge = new(bau, breiter, tiefer); foreach (var m in schwinge.Modelle) kleider.Children.Add(m); flügel = null; }
        umhang = stoff == null ? null : new(stoff, tempo); if (umhang != null) kleider.Children.Add(umhang.Modell);
        if (flügel != null) foreach (var s in new[] { 1, -1 })
            kleider.Children.Add(Schneider.Gewebe(flügel.Zeilen, new Transform3DGroup { Children = { new ScaleTransform3D(.95 * s, .95, .95), new RotateTransform3D(new AxisAngleRotation3D(new(0, 0, 1), -7 * s)), new RotateTransform3D(s > 0 ? flugL : flugR), new TranslateTransform3D(s * (.6 + breiter), 2.5, 2.5 + tiefer) } }));
        if (t != null) tier.Children.Add(Schneider.Tier(t, n => n switch { "kopf" => new RotateTransform3D(tierKopf), "schwanz" => new RotateTransform3D(tierSchwanz), "fluegelR" => new RotateTransform3D(tierR), "fluegelL" => new RotateTransform3D(tierL), _ => null }));
    }

    /// <summary>Der Otter, ein Blockbench-Modell. Nocsy erlaubt es mit Namensnennung, sie steht in den Optionen, auf der Webseite und im README.</summary>
    static void Otter(Model3DGroup g)
    {
        var j = JsonNode.Parse(typeof(Szene).Assembly.GetManifestResourceStream("otter.json")!)!; double breit = (double)j["resolution"]!["width"]!, hoch = (double)j["resolution"]!["height"]!;
        var stoffe = j["textures"]!.AsArray().Select(t => new DiffuseMaterial(Pinsel(Größer(BitmapFrame.Create(new MemoryStream(Convert.FromBase64String(((string)t!["source"]!).Split(',')[1]))))))).ToArray();
        var teile = j["elements"]!.AsArray().ToDictionary(e => (string)e!["uuid"]!, e => e!); var dünn = new List<Model3D>();
        var modell = new Model3DGroup { Transform = new Transform3DGroup { Children = { new ScaleTransform3D(1.5, 1.5, 1.5), new RotateTransform3D(new AxisAngleRotation3D(new(0, 1, 0), 140)), new TranslateTransform3D(3.1, 1, 3.7) } } };
        static Vector3D V(JsonNode? n) => n is JsonArray a ? new((double)a[0]! / 16, (double)a[1]! / 16, (double)a[2]! / 16) : default;
        void Gehe(JsonNode n, Matrix3D eltern)
        {
            var teil = n is JsonValue ? teile[(string)n!] : n; var lage = Matrix3D.Identity;
            if (teil["rotation"] is JsonArray w) for (var i = 0; i < 3; i++) lage.RotateAt(new Quaternion(new(i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0), (double)w[i]!), (Point3D)V(teil["origin"]));
            lage.Append(eltern);
            if (n is not JsonValue) { foreach (var kind in n["children"]!.AsArray()) Gehe(kind!, lage); return; }
            var mehr = ((double?)teil["inflate"] ?? 0) / 16 * new Vector3D(1, 1, 1); Vector3D von = V(teil["from"]) - mehr, g2 = V(teil["to"]) + mehr - von;
            foreach (var (seite, fläche) in teil["faces"]!.AsObject())
            {
                if (fläche!["texture"] is not { } bild) continue;
                var uv = fläche["uv"]!.AsArray().Select((k, i) => ((double)k! * .99 + (double)fläche["uv"]![(i + 2) % 4]! * .01) / (i % 2 == 0 ? breit : hoch)).ToArray(); var dreh = (int?)fläche["rotation"] / 90 ?? 0;
                Point[] ecken = [new(uv[0], uv[1]), new(uv[2], uv[1]), new(uv[2], uv[3]), new(uv[0], uv[3])];
                var f = new Flächen(); f.Seite(Array.IndexOf(SeitenNamen, seite), (Point3D)von, g2, [.. Enumerable.Range(0, 4).Select(i => ecken[(i + 4 - dreh) % 4])]);
                var m = new GeometryModel3D(f.Fertig(), stoffe[(int)bild]) { Transform = new MatrixTransform3D(lage) };
                if (g2.X * g2.Y * g2.Z == 0) dünn.Add(m); else modell.Children.Add(m);
            }
        }
        foreach (var n in j["outliner"]!.AsArray()) Gehe(n!, Matrix3D.Identity);
        foreach (var m in dünn) modell.Children.Add(m); // durchsichtige Stellen verdecken sonst, was danach kommt
        g.Children.Add(modell);
    }

    /// <summary>Das Jahr, das gerade beginnt, in der Pixelschrift aus kleinen Leuchtsteinen. Ab Juli zählt schon das nächste.</summary>
    void Jahr(Model3DGroup g)
    {
        var f = new Flächen(); const double n = .24; double x = -3.9;
        foreach (var c in DateTime.Now.AddMonths(6).Year.ToString())
        {
            var (breit, zeilen) = Pixel.Glyph(c);
            for (var y = 0; y < zeilen.Length; y++) for (var i = 0; i < breit; i++) if ((zeilen[y] >> 8 - i & 1) == 1) for (var s = 0; s < 6; s++) f.Seite(s, new(x + i * n, 5.95 - y * n, -7), new(n, n, n), [new(0, 0), new(1, 0), new(1, 1), new(0, 1)]);
            x += (breit + 1) * n;
        }
        g.Children.Add(new GeometryModel3D(f.Fertig(), Leuchtet("glowstone", .8)) { Transform = jahr });
    }

    // ---- Texturen ----

    internal static int[] Punkte(BitmapSource b) { b = new FormatConvertedBitmap(b, PixelFormats.Bgra32, null, 0); var px = new int[b.PixelWidth * b.PixelHeight]; b.CopyPixels(px, b.PixelWidth * 4, 0); return px; }

    internal static BitmapSource Male(int w, int h, Func<int, int, int> farbe)
    {
        var px = new int[w * h];
        for (var y = 0; y < h; y++) for (var x = 0; x < w; x++) px[y * w + x] = farbe(x, y);
        var b = BitmapSource.Create(w, h, 96, 96, PixelFormats.Bgra32, null, px, w * 4); b.Freeze();
        return b;
    }

    /// <summary>Hart vergrößert, sonst verwischt die Grafikkarte die Pixel.</summary>
    internal static BitmapSource Größer(BitmapSource b) { const int n = 8; var px = Punkte(b); int w = b.PixelWidth; return Male(w * n, b.PixelHeight * n, (x, y) => px[y / n * w + x / n]); }

    /// <summary>Lädt eine Textur. Animierte bestehen aus quadratischen Bildern untereinander.</summary>
    BitmapSource[] Bilder(string name, bool animiert = true)
    {
        using var s = File.OpenRead(Path.Combine(ordner, name + ".png"));
        BitmapSource b = BitmapFrame.Create(s, BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad);
        int w = b.PixelWidth, n = animiert ? Math.Max(1, b.PixelHeight / w) : 1;
        return [.. Enumerable.Range(0, n).Select(i => n == 1 ? b : Größer(new CroppedBitmap(b, new(0, i * w, w, w))))];
    }

    /// <summary>Absolute = die Texturpunkte des Netzes gelten so, wie sie sind.</summary>
    internal static ImageBrush Pinsel(BitmapSource? b = null) { var i = new ImageBrush(b) { ViewportUnits = BrushMappingMode.Absolute }; RenderOptions.SetBitmapScalingMode(i, BitmapScalingMode.NearestNeighbor); return i; }

    MaterialGroup Leuchtet(string name, double stärke) { var p = Pinsel(Bilder(name)[0]); var hell = p.Clone(); hell.Opacity = stärke; return new() { Children = { new DiffuseMaterial(p), new EmissiveMaterial(hell) } }; }

    /// <summary>Alle Blockmuster nebeneinander, nach unten in dunkleren Ecken und immer dichterem Dunst</summary>
    BitmapSource Atlas()
    {
        const int groß = 6, n = 16 * groß; var bilder = Muster.Select(m => Punkte(Bilder(m, false)[0])).ToArray();
        return Male(n * Muster.Length, n * Ecken * Nebel, (px, py) =>
        {
            int m = px / n, c = bilder[m][py % n / groß * 16 + px % n / groß], stufe = py / n; double hell = 1 - stufe % Ecken * .08, weit = stufe / Ecken * .16;
            double r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            if (m == NadelnM) { if (c >>> 24 < 128) (r, g, b) = (36, 36, 36); (r, g, b) = (r * 97 / 255, g * 153 / 255, b * 97 / 255); } // graue Vorlage, Minecraft färbt Fichten so ein
            int K(double v, byte dunst) => (int)(v * hell * (1 - weit) + dunst * weit);
            return 255 << 24 | K(r, Dunst.R) << 16 | K(g, Dunst.G) << 8 | K(b, Dunst.B);
        });
    }
}

/// <summary>Nachthimmel mit Feuerwerk hinter der Lichtung oder Konfetti davor</summary>
public sealed class Himmel(bool konfetti) : FrameworkElement
{
    static readonly Random Würfel = new(7);
    readonly (double X, double Y, double S, double P)[] punkte = [.. Enumerable.Range(0, konfetti ? 60 : 130).Select(_ => (Würfel.NextDouble(), Würfel.NextDouble(), Würfel.NextDouble(), Würfel.NextDouble() * 6.28))];
    static readonly Brush Nacht = new LinearGradientBrush(Color.FromRgb(9, 13, 24), Color.FromRgb(30, 42, 66), 90);
    /// <summary>Eine Farbe in 32 Deckkräften. PushOpacity legt für jeden Punkt eine Ebene in Fenstergröße an, das lastet eine Büro-Grafikkarte ganz aus.</summary>
    static Brush[] Töne(byte r, byte g, byte b) => [.. Enumerable.Range(0, 32).Select(i => { var p = new SolidColorBrush(Color.FromArgb((byte)(i * 255 / 31), r, g, b)); p.Freeze(); return p; })];
    static readonly Brush[] Weiß = Töne(255, 255, 255);
    static readonly Brush[][] Bunt = [Töne(255, 205, 92), Töne(255, 98, 88), Töne(112, 226, 132), Töne(96, 178, 255), Töne(214, 128, 255), Töne(255, 146, 206)];
    ImageBrush? mond;
    double zeit;
    public double Zeit { set { zeit = value; InvalidateVisual(); } }

    /// <summary>Minecrafts Mond liegt auf Schwarz und wird im Spiel zum Himmel addiert, hier wird Schwarz durchsichtig.</summary>
    public BitmapSource Mond
    {
        set
        {
            var b = new FormatConvertedBitmap(value, PixelFormats.Bgra32, null, 0); var px = new byte[b.PixelWidth * b.PixelHeight * 4]; b.CopyPixels(px, b.PixelWidth * 4, 0);
            for (var i = 0; i < px.Length; i += 4) { var a = Math.Max(px[i], Math.Max(px[i + 1], px[i + 2])); for (var k = 0; k < 3; k++) px[i + k] = (byte)(a == 0 ? 0 : px[i + k] * 255 / a); px[i + 3] = a; }
            mond = new(BitmapSource.Create(b.PixelWidth, b.PixelHeight, 96, 96, PixelFormats.Bgra32, null, px, b.PixelWidth * 4)); RenderOptions.SetBitmapScalingMode(mond, BitmapScalingMode.NearestNeighbor);
        }
    }

    protected override void OnRender(DrawingContext dc)
    {
        double w = ActualWidth, h = ActualHeight;
        if (!konfetti) dc.DrawRectangle(Nacht, null, new(0, 0, w, h));
        foreach (var (x, y, s, p) in punkte)
        {
            var deckt = konfetti ? .45 + s * .45 : .3 + .3 * s + .25 * Math.Sin(zeit * (.4 + s) + p);
            dc.DrawRectangle((konfetti ? Bunt[(int)(p * 99) % Bunt.Length] : Weiß)[(int)(deckt * 31)], null, konfetti ? new(((x + Math.Sin(zeit * .5 + p) * .01) % 1 + 1) % 1 * w, (y + zeit * (.02 + s * .03)) % 1 * h, 2 + Math.Floor(s * 3), 2 + Math.Floor((.5 + .5 * Math.Sin(zeit * 3 + p)) * 4)) : new(Math.Round(x * w), Math.Round(y * h * .7), 2, 2));
        }
        if (!konfetti) Feuerwerk(dc, w, h);
        if (mond != null) dc.DrawRectangle(mond, null, new(Math.Round(w * .806) - 128, Math.Round(h / 2 - w * .246) - 128, 256, 256));
    }

    /// <summary>Fünf Raketen im Wechsel. Ort, Farbe und Größe hängen nur an ihrer Nummer und Runde, deshalb zeigt auch das Standbild ein Feuerwerk.</summary>
    void Feuerwerk(DrawingContext dc, double w, double h)
    {
        var n = Math.Max(3, Math.Round(h / 220));
        for (var i = 0; i < 5; i++)
        {
            double t = zeit / (3.4 + i * .45) + .3 + i * .17; var runde = (int)t; double s = t - runde, x = (.08 + .84 * Szene.Zufall(i, runde)) * w, y = (.09 + .2 * Szene.Zufall(i, runde, 1)) * h;
            var farbe = Bunt[(i + runde) % Bunt.Length];
            void Punkt(double px, double py, double deckt, Brush[] f) => dc.DrawRectangle(f[(int)(Math.Clamp(deckt, 0, 1) * 31)], null, new(Math.Round(px / n) * n, Math.Round(py / n) * n, n, n));
            if (s < .22) { var hoch = 1 - Math.Pow(1 - s / .22, 2); for (var k = 0; k < 6; k++) Punkt(x, y + (h * .5 - y) * (1 - hoch) + k * n * 2, (1 - k / 6d) * (1 - hoch * .5), Bunt[0]); continue; }
            double e = (s - .22) / .78, weit = (1 - Math.Pow(1 - e, 4)) * h * (.12 + .08 * Szene.Zufall(i, runde, 2));
            for (var k = 0; k < 60; k++)
            {
                double winkel = k * 2.39996, r = weit * (k % 3 == 0 ? .5 : k % 3 == 1 ? .8 : 1), funkelt = e > .5 ? .5 + .5 * Math.Sin(zeit * 20 + k * 1.7) : 1;
                for (var schweif = 0; schweif < 2; schweif++) Punkt(x + Math.Cos(winkel) * r * (1 - schweif * .12), y + Math.Sin(winkel) * r * (1 - schweif * .12) + e * e * h * .05, (1 - e * e) * funkelt * (1 - schweif * .5), k % 3 == 0 ? Weiß : farbe);
            }
        }
    }
}
