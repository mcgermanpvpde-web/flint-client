using System.Windows;
using System.Windows.Automation.Peers;
using System.Windows.Documents;
using System.Windows.Media;

namespace FlintClient;

/// <summary>Text in eigener Pixelschrift, passend zum Menü im Spiel. Jeder Schriftpixel liegt genau auf Bildschirmpixeln und bleibt so scharf.</summary>
public sealed class Pixel : FrameworkElement
{
    // Je Zeichen die Zeilen von oben, eine Ziffer zur Basis 32 je Zeile, linker Pixel = 16.
    const string Letters = "Aehhvhhh Buhhuhhu Cehggghe Duhhhhhu Evgguggv Fvgguggg Gehgnhhe Hhhhvhhh Is88888s J11111he Khikokih Lggggggv Mhrllhhh Nhpljhhh Oehhhhhe Puhhuggg Qehhhlid Ruhhukih Sfgge11u Tv444444 Uhhhhhhe Vhhhhha4 Whhhllrh Xhha4ahh Yhha4444 Zv1248gv "
        + "a00e1fhf bgguhhhu c00eggge d11fhhhf e00ehvge f68s8888 g00fhhhf1u hgguhhhh ig0ggggg j4044444k8 kggikoki lgggggg8 m00qllhh n00uhhhh o00ehhhe p00uhhhugg q00fhhhf11 r00mpggg s00fge1u t88s8884 u00hhhhf v00hhha4 w00hhlla x00ha4ah y00hhhhf1u z00v248v "
        + "äa0e1fhf öa0ehhhe üa0hhhhf Ähehhvhh Öhehhhhe Üh0hhhhe ßciikihm 0ehjlphe 14c4444e 2eh168hv 3eh161he 426aiv22 5vgu11he 668guhhe 7vh12444 8ehhehhe 9ehhf12c .00000gg ,00000ggg :0gg00gg -000v000 –000v000 _000000v !ggggg0g ?eh12404 /122448g (8ggggg8 )g88888g +044v440 &cik8lid [ogggggo ]o88888o ·000gg00 'gg00000 %h1248gh …000000l";
    // Symbole als Bild
    static readonly Dictionary<char, string> Icons = new()
    {
        ['⌂'] = "....#.... ...###... ..#####.. .#######. ######### .#######. .##...##. .##...##. .##...##.", ['▤'] = "######### #.......# #.#####.# #.......# #.###...# #.......# #.####..# #.......# #########",
        ['▦'] = "####.#### ####.#### ####.#### ####.#### ......... ####.#### ####.#### ####.#### ####.####", ['⚙'] = "......... ..##..... ######### ..##..... ......... .....##.. ######### .....##.. .........",
        ['♙'] = "..##.##.. .#######. ######### #.#####.# ..#####.. ..#####.. ..#####.. ..#####.. .........",
        ['◍'] = "..#####.. .#..#..#. #..#.#..# #..#.#..# ######### #..#.#..# #..#.#..# .#..#..#. ..#####..", ['▣'] = "......... ######### #.......# #.##....# #.##.#..# #...###.# #.#####.# ######### .........", ['≋'] = "....#.... ..##.##.. ##.....## ..##.##.. #...#...# ..##.##.. #...#...# ..##.##.. ....#....",
        ['⌸'] = "......... ####..... #...##### #.......# #.......# #.......# #.......# ######### .........", ['❐'] = "######... #....#... #.####### #.#.....# #.#.....# ###.....# ..#.....# ..#.....# ..#######", ['♻'] = "...###... ######### ......... .#######. .#.#.#.#. .#.#.#.#. .#.#.#.#. .#.....#. .#######.",
        ['✎'] = ".......## ......#.# .....#.#. ....#.#.. ...#.#... ..#.#.... .#.#..... ##....... #........", ['☼'] = "....#.... .#.###.#. ..#####.. .###.###. ###...### .###.###. ..#####.. .#.###.#. ....#....", ['↑'] = "....#.... ...###... ..#####.. .#######. ...###... ...###... ...###... ...###... .........",
        ['◷'] = "..#####.. .#.....#. #...#...# #...#...# #...###.# #.......# #.......# .#.....#. ..#####..", ['⧗'] = "######### .#.....#. .##...##. ..##.##.. ...###... ..#.#.#.. .#..#..#. .#.###.#. #########", ['▥'] = "#######.. #.###..#. #.###...# #.......# #.#####.# #.#...#.# #.#...#.# #.#...#.# #########",
        ['⇪'] = "....#.... ...###... ..#####.. ....#.... ....#.... #...#...# #.......# #.......# #########",
        ['←'] = "......... ...#..... ..##..... .######## ######### .######## ..##..... ...#..... .........", ['⚡'] = ".....##.. ....##... ...##.... ..#####.. ....##... ...##.... ..##..... .##...... .........", ['☀'] = "....#.... .#.....#. ...###... ..#####.. #.#####.# ..#####.. ...###... .#.....#. ....#....",
        ['⛁'] = ".#######. #.......# .#######. #.......# #.......# .#######. #.......# #.......# .#######.", ['≡'] = "#######.. #.....##. #.###.### #.......# #.#####.# #.......# #.#####.# #.......# #########",
        ['▶'] = "#.... ##... ###.. ####. ##### ####. ###.. ##... #....", ['›'] = "##... .##.. ..##. ...## ..##. .##.. ##...",
    };
    /// <summary>Zeilen als Bitmuster, 256 = linker Pixel</summary>
    static readonly Dictionary<char, (int Width, int[] Rows)> Glyphs = Letters.Split(' ').ToDictionary(g => g[0], g => { var r = g[1..].Select(c => char.IsDigit(c) ? c - '0' : c - 'a' + 10).ToArray(); var all = r.Aggregate((a, b) => a | b); return (Enumerable.Range(1, 5).Last(w => (all >> 5 - w & 1) != 0), r.Select(z => z << 4).ToArray()); })
        .Concat(Icons.ToDictionary(i => i.Key, i => { var r = i.Value.Split(' '); return (r[0].Length, r.Select(z => z.Select((c, x) => c == '#' ? 256 >> x : 0).Sum()).ToArray()); })).ToDictionary(p => p.Key, p => p.Value);

    public static readonly DependencyProperty TextProperty = Property("Text", ""), GrößeProperty = Property("Größe", 2d), ForegroundProperty = TextElement.ForegroundProperty.AddOwner(typeof(Pixel), new FrameworkPropertyMetadata(Brushes.White, FrameworkPropertyMetadataOptions.Inherits | FrameworkPropertyMetadataOptions.AffectsRender));
    public string Text { get => (string)GetValue(TextProperty); set => SetValue(TextProperty, value); }
    /// <summary>Kantenlänge eines Schriftpixels</summary>
    public double Größe { get => (double)GetValue(GrößeProperty); set => SetValue(GrößeProperty, value); }
    public Brush Foreground { get => (Brush)GetValue(ForegroundProperty); set => SetValue(ForegroundProperty, value); }

    static DependencyProperty Property(string name, object standard) => DependencyProperty.Register(name, standard.GetType(), typeof(Pixel), new FrameworkPropertyMetadata(standard, FrameworkPropertyMetadataOptions.AffectsMeasure | FrameworkPropertyMetadataOptions.AffectsRender));

    /// <summary>false: Für ein Zeichen gibt es hier keine Form, etwa in einem fremdsprachigen Profilnamen.</summary>
    public static bool Kennt(string text) => text.All(c => c == ' ' || Glyphs.ContainsKey(c));

    double Punkt { get { var d = VisualTreeHelper.GetDpi(this).DpiScaleX; return Math.Max(1, Math.Round(Größe * d)) / d; } }

    internal static (int Width, int[] Rows) Glyph(char c) => c == ' ' ? (3, []) : Glyphs.TryGetValue(c, out var g) ? g : Glyphs['?'];

    protected override Size MeasureOverride(Size _) => new(Math.Max(0, (Text ?? "").Sum(c => Glyph(c).Width + 1) - 1) * Punkt, ((Text ?? "").Any(Icons.ContainsKey) ? 9 : 7) * Punkt);

    protected override void OnRender(DrawingContext dc)
    {
        double x = 0, p = Punkt;
        foreach (var c in Text ?? "")
        {
            var (width, rows) = Glyph(c);
            for (var y = 0; y < rows.Length; y++)
                for (int a = 0, b; a < width; a = b + 1)
                {
                    for (b = a; b < width && (rows[y] >> 8 - b & 1) != 0;) b++; // zusammenhängende Pixel als ein Rechteck
                    if (b > a) dc.DrawRectangle(Foreground, null, new Rect(x + a * p, y * p, (b - a) * p, p));
                }
            x += (width + 1) * p;
        }
    }

    protected override AutomationPeer OnCreateAutomationPeer() => new Peer(this);

    /// <summary>Damit Bildschirmleser die gemalte Schrift vorlesen.</summary>
    sealed class Peer(Pixel p) : FrameworkElementAutomationPeer(p)
    {
        protected override string GetNameCore() => p.Text;
        protected override AutomationControlType GetAutomationControlTypeCore() => AutomationControlType.Text;
    }
}
