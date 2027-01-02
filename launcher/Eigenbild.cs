using System.IO;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace FlintClient;

/// <summary>Der Umhang aus einem eigenen Bild. Er bleibt auf diesem PC, andere Spieler sehen ihn nicht. Das Spiel liest umhang.png, siehe lookCape() in Kosmetik.java.</summary>
public static class Eigenbild
{
    public const string Id = "eigen";
    public const int Breit = 20, Hoch = 32;
    /// <summary>Durchsichtige Stellen bekommen diese Farbe, ein Umhang hat keine Löcher.</summary>
    const int Grund = 0x1B1E26;

    static string Datei(string data) => Path.Combine(data, "umhang.png");
    public static bool Da(string data) => File.Exists(Datei(data));
    public static void Entferne(string data) => File.Delete(Datei(data));

    /// <summary>Die 32 Zeilen des gespeicherten Umhangs oder null</summary>
    public static List<int[]>? Zeilen(string data)
    {
        try
        {
            using var s = new MemoryStream(File.ReadAllBytes(Datei(data))); var b = BitmapFrame.Create(s, BitmapCreateOptions.PreservePixelFormat, BitmapCacheOption.OnLoad);
            return b is { PixelWidth: Breit, PixelHeight: Hoch } ? [.. Szene.Punkte(b).Select(f => f & 0xFFFFFF).Chunk(Breit)] : null;
        }
        catch (Exception e) when (Kaputt(e)) { return null; }
    }

    /// <summary>Was beim Öffnen eines beschädigten Bildes fliegen kann</summary>
    static bool Kaputt(Exception e) => e is IOException or UnauthorizedAccessException or NotSupportedException or FormatException or ArgumentException or OverflowException or InvalidOperationException or System.Runtime.InteropServices.COMException or OutOfMemoryException;

    /// <summary>Macht aus einer Bilddatei einen Umhang. Was nicht geht, wird mit einem Satz für den Spieler abgelehnt.</summary>
    public static void Übernimm(string data, string quelle)
    {
        int[] px;
        try
        {
            if (new FileInfo(quelle).Length > 30_000_000) throw new InvalidDataException(Ü("Das Bild ist zu groß. Nimm eines unter 30 MB."));
            var roh = File.ReadAllBytes(quelle); if (roh.Length > 4 && roh[0] == 0x89 && roh.AsSpan().IndexOf("IEND"u8) < 0) throw new FormatException(); // Windows füllt ein abgebrochenes PNG sonst still mit Schwarz
            using var s = new MemoryStream(roh);
            var kopf = BitmapDecoder.Create(s, BitmapCreateOptions.DelayCreation | BitmapCreateOptions.PreservePixelFormat | BitmapCreateOptions.IgnoreColorProfile, BitmapCacheOption.None).Frames[0]; // erst nur die Maße, ohne die Punkte zu entpacken
            int b = kopf.PixelWidth, h = kopf.PixelHeight;
            if (b > 8192 || h > 8192) throw new InvalidDataException(Üf($"Das Bild ist zu groß ({b} × {h}). Erlaubt sind bis zu 8192 Pixel je Seite."));
            if (b < 10 || h < 16) throw new InvalidDataException(Üf($"Das Bild ist zu klein ({b} × {h}). Ein Umhang braucht mindestens 10 × 16 Pixel."));
            px = Zuschnitt(Szene.Punkte(kopf), b, h);
        }
        catch (Exception e) when (e is not InvalidDataException && Kaputt(e)) { throw new InvalidDataException(Ü("Diese Datei lässt sich nicht als Bild öffnen. Vielleicht ist sie beschädigt.")); }
        var p = new PngBitmapEncoder(); p.Frames.Add(BitmapFrame.Create(Szene.Male(Breit, Hoch, (x, y) => px[y * Breit + x]))); using var m = new MemoryStream(); p.Save(m);
        Core.Tausche(Datei(data), m.ToArray());
    }

    /// <summary>Ist das Bild aufgeteilt wie ein Umhang von Minecraft (64 × 32 oder ein Vielfaches)? Dann steht die Rückseite ab (1, 1). Ein Foto im selben Format erkennt man daran, dass auch der Rest gefüllt ist.</summary>
    public static bool IstVorlage(int[] px, int b, int h)
    {
        if (b != 2 * h || b % 64 != 0) return false;
        if (b == 64) return true;
        var n = b / 64;
        for (var y = 0; y < h; y++) for (var x = 0; x < b; x++) if ((x >= 46 * n || y >= 22 * n) && px[y * b + x] >>> 24 > 8) return false;
        return true;
    }

    /// <summary>20 × 32 Punkte: aus der Vorlage die Rückseite, sonst die Mitte des Bildes im Verhältnis 10 zu 16.</summary>
    public static int[] Zuschnitt(int[] px, int b, int h)
    {
        double links, oben, breit, hoch;
        if (IstVorlage(px, b, h)) { var n = b / 64; (links, oben, breit, hoch) = (n, n, 10 * n, 16 * n); }
        else { breit = Math.Min(b, h * 10 / 16d); hoch = breit * 16 / 10; (links, oben) = ((b - breit) / 2, (h - hoch) / 2); }
        var r = new int[Breit * Hoch]; double sx = breit / Breit, sy = hoch / Hoch;
        for (var y = 0; y < Hoch; y++) for (var x = 0; x < Breit; x++)
        {
            double x0 = links + x * sx, y0 = oben + y * sy, x1 = x0 + sx, y1 = y0 + sy, rot = 0, grün = 0, blau = 0, summe = 0;
            for (var j = (int)y0; j < Math.Min(h, Math.Ceiling(y1 - 1e-9)); j++) for (var i = (int)x0; i < Math.Min(b, Math.Ceiling(x1 - 1e-9)); i++)
            {
                var anteil = (Math.Min(x1, i + 1) - Math.Max(x0, i)) * (Math.Min(y1, j + 1) - Math.Max(y0, j)); if (anteil <= 0) continue;
                var f = px[j * b + i]; var a = (f >>> 24) / 255d; double M(int s) => ((f >> s & 255) * a + (Grund >> s & 255) * (1 - a)) * anteil;
                rot += M(16); grün += M(8); blau += M(0); summe += anteil;
            }
            r[y * Breit + x] = 255 << 24 | (int)Math.Round(rot / summe) << 16 | (int)Math.Round(grün / summe) << 8 | (int)Math.Round(blau / summe);
        }
        return r;
    }
}
