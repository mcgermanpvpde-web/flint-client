using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Media.Media3D;

namespace FlintClient;

/// <summary>Eine Glasfläche. Sie bestimmt nur Ort und Größe, gemalt wird sie von GlasEffekt zusammen mit der Szene dahinter.</summary>
public sealed class Glas : Border
{
    public static readonly bool Möglich = RenderCapability.IsPixelShaderVersionSupported(3, 0);
    public static readonly List<Glas> Alle = [];
    public static readonly DependencyProperty GlutProperty = DependencyProperty.Register("Glut", typeof(double), typeof(Glas), new FrameworkPropertyMetadata(0d, FrameworkPropertyMetadataOptions.AffectsArrange));

    /// <summary>Nummer im Shader. Mehrere Flächen dürfen sich eine teilen, es gilt die sichtbare. Beim Wechsel fließt das Glas von der einen zur anderen.</summary>
    public int Platz { get; set; }
    /// <summary>0 = klar, 1 = milchig und dunkel, für viel Text</summary>
    public double Milch { get; set; } = .55;
    /// <summary>Platz der Fläche, aus der diese herauswächst</summary>
    public int Quelle { get; set; }
    /// <summary>1 = glühend orange</summary>
    public double Glut { get => (double)GetValue(GlutProperty); set => SetValue(GlutProperty, value); }

    public Glas() { Alle.Add(this); if (!Möglich) Loaded += (_, _) => Background = Glut > 0 ? Brushes.DarkOrange : new SolidColorBrush(Color.FromArgb(220, 22, 26, 38)); }
}

/// <summary>Gleich große Kacheln, so viele nebeneinander, wie bei dieser Mindestbreite passen.</summary>
public sealed class Raster : System.Windows.Controls.Primitives.UniformGrid
{
    public double Breite { get; set; } = 300;

    protected override Size MeasureOverride(Size platz) { Columns = double.IsInfinity(platz.Width) ? 1 : Math.Max(1, (int)(platz.Width / Breite)); return base.MeasureOverride(platz); }
}

/// <summary>Zeichnet alle Glasflächen auf die Szene (glas.hlsl). Jede Kante hängt an einer Feder, dadurch bewegt sich das Glas wie ein Tropfen.</summary>
public sealed class GlasEffekt : ShaderEffect
{
    const int Plätze = 9, Werte = 8; // je Platz: links, oben, rechts, unten, Eckenradius, Milch, Glut, sichtbar
    static readonly DependencyProperty Bild = RegisterPixelShaderSamplerProperty("Bild", typeof(GlasEffekt), 0);
    static readonly DependencyProperty[] Register = [.. Enumerable.Range(0, 1 + 2 * Plätze).Select(i => DependencyProperty.Register("C" + i, typeof(Point4D), typeof(GlasEffekt), new UIPropertyMetadata(new Point4D(), PixelShaderConstantCallback(i))))];
    readonly double[,] ist = new double[Plätze, Werte], ziel = new double[Plätze, Werte], tempo = new double[Plätze, Werte];

    public GlasEffekt()
    {
        PixelShader = new PixelShader();
        PixelShader.SetStreamSource(typeof(GlasEffekt).Assembly.GetManifestResourceStream("glas.ps")!);
        UpdateShaderValue(Bild);
        foreach (var r in Register) UpdateShaderValue(r);
    }

    /// <summary>Liest ab, wo die Flächen gerade liegen.</summary>
    public void Miss(FrameworkElement fenster, Point maus)
    {
        SetValue(Register[0], new Point4D(fenster.ActualWidth, fenster.ActualHeight, maus.X, maus.Y));
        foreach (var platz in Glas.Alle.GroupBy(g => g.Platz))
        {
            var g = platz.FirstOrDefault(g => g.IsVisible && g.ActualWidth > 0); var p = platz.Key;
            if (g == null) { var q = platz.First().Quelle; for (var i = 0; i < 4; i++) ziel[p, i] = (ziel[q, i % 2] + ziel[q, i % 2 + 2]) / 2; ziel[p, 7] = 0; continue; } // zieht sich in die Quelle zurück
            var r = g.TransformToVisual(fenster).TransformBounds(new(g.RenderSize));
            var neu = new[] { r.Left, r.Top, r.Right, r.Bottom, Math.Min(g.CornerRadius.TopLeft, Math.Min(r.Width, r.Height) / 2), g.Milch, g.Glut, 1 };
            for (var i = 0; i < Werte; i++) ziel[p, i] = neu[i];
        }
    }

    /// <summary>Ein Schritt der Bewegung, true = noch nicht zur Ruhe gekommen. Ohne dt sofort ans Ziel.</summary>
    public bool Fließe(double dt = 0)
    {
        var unterwegs = false;
        for (var p = 0; p < Plätze; p++)
        {
            for (var i = 0; i < Werte; i++)
            {
                double weg = ziel[p, i] - ist[p, i];
                if (i == 7)
                {
                    if (weg < 0 && dt > 0 && Math.Abs(ziel[p, 0] - ist[p, 0]) + Math.Abs(ziel[p, 3] - ist[p, 3]) > 3) unterwegs = true; // verschwindet erst, wenn sie in die Quelle zurückgeflossen ist
                    else ist[p, i] = ziel[p, i];
                    continue;
                }
                if (dt == 0 || Math.Abs(weg) < .04 && Math.Abs(tempo[p, i]) < .4) { ist[p, i] = ziel[p, i]; tempo[p, i] = 0; continue; }
                var k = i < 4 && i < 2 == weg < 0 ? 330d : 190; // die vordere Kante eilt voraus, die hintere zieht nach
                for (int s = 0, n = (int)Math.Ceiling(dt * 120); s < n; s++) { tempo[p, i] += ((ziel[p, i] - ist[p, i]) * k - tempo[p, i] * 1.5 * Math.Sqrt(k)) * dt / n; ist[p, i] += tempo[p, i] * dt / n; }
                unterwegs = true;
            }
            double l = ist[p, 0], o = ist[p, 1], b = Math.Max(0, ist[p, 2] - l) / 2, h = Math.Max(0, ist[p, 3] - o) / 2;
            SetValue(Register[1 + p], new Point4D(l + b, o + h, b, h));
            SetValue(Register[1 + Plätze + p], new Point4D(Math.Max(0, Math.Min(ist[p, 4], Math.Min(b, h))), ist[p, 5], ist[p, 6], ist[p, 7]));
        }
        return unterwegs;
    }
}
