using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Media3D;

namespace FlintClient;

/// <summary>
/// Flügel aus Oberarm, Unterarm und einzelnen Federn, gerechnet wie in Schwinge.java, dort stehen auch die Zeilen der Datei erklärt.
/// Aufbau und Bewegung stammen aus dem Sumi Client (MIT, siehe LICENSE_sumi).
/// </summary>
public sealed class Schwinge
{
    const double K = 16 / .9375, Ober = .40 * K, Unter = .56 * K;

    /// <summary>Ein Flügel, wie ihn die Datei beschreibt</summary>
    public sealed class Bau(int licht, double takt, double zuck)
    {
        public readonly int Licht = licht; public readonly double Takt = takt, Zuck = zuck;
        internal readonly List<(double[] G, int Von, int Bis)> Glieder = []; internal readonly List<Point3D> Punkte = []; internal readonly List<(double[] H, int N)> Häute = [];
        public int[] Ecken = [], Palette = []; public List<int[]> Farben = [];

        internal void Glied(double[] g) => Glieder.Add((g, Punkte.Count, Punkte.Count));
        internal void Punkt(List<Point3D> p) { Punkte.AddRange(p); Glieder[^1] = (Glieder[^1].G, Glieder[^1].Von, Punkte.Count); }
        internal void Haut(double[] h) { foreach (var t in h.Chunk(10)) { Häute.Add((t, Punkte.Count)); Punkte.Add(default); } }
    }

    readonly Bau bau; readonly Point3D[] ort; readonly MeshGeometry3D netz; readonly PointCollection[] bilder;
    double offen = .6, falten, phase, vorher, zug;
    /// <summary>Beide Seiten nutzen dasselbe Netz, links gespiegelt.</summary>
    public readonly GeometryModel3D[] Modelle;

    /// <summary>breiter und tiefer: so weit rückt der Flügel zur Seite und nach hinten, wenn dort schon etwas sitzt. ruhe: wie weit offen ein Standbild ist</summary>
    public Schwinge(Bau b, double breiter = 0, double tiefer = 0, double ruhe = .72)
    {
        const int Zwischen = 6; // so viele Mischungen je Farbbild, das Spiel blendet fließend
        bau = b; ort = new Point3D[b.Punkte.Count]; offen = ruhe; var n = b.Farben.Count; var stufen = n == 1 ? 1 : n * Zwischen; int breit = b.Farben[0].Length, flächen = b.Palette.Length;
        var stoff = Schneider.Stoffe(Szene.Male(breit, stufen, (x, y) =>
        {
            int von = b.Farben[y / Zwischen % n][x], zu = b.Farben[(y / Zwischen + 1) % n][x]; double k = n == 1 ? 0 : y % Zwischen / (double)Zwischen;
            int M(int s) => (int)((von >> s & 255) * (1 - k) + (zu >> s & 255) * k) << s; return 255 << 24 | M(16) | M(8) | M(0);
        }), b.Licht);
        bilder = [.. Enumerable.Range(0, stufen).Select(s => { var c = new PointCollection(flächen * 4); foreach (var f in b.Palette) for (var e = 0; e < 4; e++) c.Add(new((f + .5) / breit, (s + .5) / stufen)); c.Freeze(); return c; })];
        var ecken = new Int32Collection(flächen * 6); for (var i = 0; i < flächen; i++) foreach (var e in new[] { 0, 1, 2, 0, 2, 3 }) ecken.Add(i * 4 + e);
        netz = new() { TriangleIndices = ecken };
        Modelle = [.. new[] { 1, -1 }.Select(s => new GeometryModel3D(netz, stoff) { BackMaterial = stoff, Transform = new Transform3DGroup { Children = { new RotateTransform3D(heben), new RotateTransform3D(schwenken), new ScaleTransform3D(s, 1, 1), new TranslateTransform3D(s * (.77 + breiter), 4.6, 2.9 + tiefer) } } })];
        Bewege(0, 0);
    }

    readonly AxisAngleRotation3D heben = new(new(0, 0, 1), 0), schwenken = new(new(0, 1, 0), 0);

    /// <summary>Ein Bild weiter. Die Figur im Launcher steht immer, deshalb gibt es hier nur die ruhige Haltung.</summary>
    public void Bewege(double dt, double zeit)
    {
        static double Mix(double a, double b, double k) => a + (b - a) * k;
        if (dt > 0)
        {
            var k = 1 - Math.Exp(-8 * dt); offen += (.72 - offen) * k * .6; falten += (.3 - falten) * k * .7; phase += dt * .42;
            var schlag = Math.Sin(phase * 2 * Math.PI); zug += ((schlag - vorher) / dt * .1 - zug) * k; vorher = schlag;
        }
        double o = Math.Clamp(offen, 0, 1.4), a1 = Mix(1.45, 1.02, o), a2 = Mix(-1.05, .4, o) - .25 * falten * Math.Max(0, -vorher), bogen = .16 / K * (1 + zug);
        double ex = Math.Cos(a1) * Ober, ey = -Math.Sin(a1) * Ober, wx = Math.Cos(a2) * Unter, wy = -Math.Sin(a2) * Unter;
        for (var i = 0; i < bau.Glieder.Count; i++)
        {
            var (g, von, bis) = bau.Glieder[i]; double x = g[2], y = g[3], a = g[4] + g[5] * o, breit = 1;
            switch ((int)g[0])
            {
                case 0: x += ex * g[1]; y += ey * g[1]; break;
                case 1: x += ex + wx * g[1]; y += ey + wy * g[1]; break;
                case 2: a = 0; breit = Mix(.55, 1, Math.Min(1, o)); break;
                case 3: a = a1; break;
                default: a = a2; x += ex; y += ey; break;
            }
            if (bau.Zuck > 0) a += bau.Zuck * Math.Sin(zeit * 5 + i * 2.4);
            var (d, c) = Math.SinCos(a);
            for (var n = von; n < bis; n++) { var p = bau.Punkte[n]; var u = x + p.X * c * breit + p.Y * d; ort[n] = new(u, y - p.X * d + p.Y * c, p.Z + bogen * u * u); }
        }
        foreach (var (h, n) in bau.Häute)
        {
            double x = 0, y = 0; for (var e = 0; e < 8; e += 2) { var p = ort[(int)h[e]]; x += p.X * h[e + 1]; y += p.Y * h[e + 1]; }
            ort[n] = new(x, y, h[8] + bogen * x * x - h[9] * (.05 + .1 * zug));
        }
        var punkte = new Point3DCollection(bau.Ecken.Length); var normalen = new Vector3DCollection(bau.Ecken.Length);
        for (var i = 0; i < bau.Ecken.Length; i += 4)
        {
            Point3D P(int e) => ort[bau.Ecken[i + e]]; var n = Schneider.Normale(P(0), P(1), P(2), P(3));
            for (var e = 0; e < 4; e++) { punkte.Add(P(e)); normalen.Add(n); }
        }
        netz.Positions = punkte; netz.Normals = normalen; netz.TextureCoordinates = bilder[bilder.Length == 1 ? 0 : (int)(zeit * bau.Takt * bilder.Length / bau.Farben.Count) % bilder.Length];
        heben.Angle = -falten * .62 * vorher * 180 / Math.PI; schwenken.Angle = -(Mix(1.25, .52, Math.Min(1, offen)) + .1 * falten * Math.Cos(phase * 2 * Math.PI)) * 180 / Math.PI;
    }
}
