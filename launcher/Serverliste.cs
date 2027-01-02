using System.Buffers.Binary;
using System.IO;
using System.Text;

namespace FlintClient;

/// <summary>Trägt germanpvp.de in die Serverliste von Minecraft ein (servers.dat, unkomprimiertes NBT). Es wird nur ein Stück eingefügt, alles andere bleibt Byte für Byte, wie es ist.</summary>
static class Serverliste
{
    const string Name = "GermanPvP", Adresse = "germanpvp.de", Direkt = "mc.germanpvp.de:25851";

    /// <summary>Wohin der Eintrag in dieser Version zeigt, null = sie hat noch keine Serverliste (kam mit Beta 1.8). Den Port aus dem SRV-Eintrag holt Minecraft sich erst seit 1.3, nachgesehen in den Spieldateien.</summary>
    public static string? Für(McVersion v) => v.Date < new DateTime(2011, 9, 14) ? null : v.Date < new DateTime(2012, 7, 25) ? Direkt : Adresse;

    /// <summary>Liefert die Datei mit dem Eintrag, null = er steht schon drin. Ohne alte Datei entsteht eine neue. InvalidDataException: Die Datei ist beschädigt.</summary>
    public static byte[]? Ergänze(byte[]? alt, string adresse)
    {
        byte[] eintrag = [.. Text(8, "name", Name), .. Text(8, "ip", adresse), 0];
        if (alt == null) return [10, 0, 0, .. Liste(eintrag), 0];
        try
        {
            var n = new Nbt(alt); if (n.Art() != 10) throw new InvalidDataException(); n.Wort();
            (int Art, int Ende, int Zahl)? liste = null; var da = false; int art;
            while ((art = n.Art()) != 0)
            {
                if (n.Wort() != "servers" || art != 9) { n.Weiter(art); continue; }
                var wo = n.Ort; var typ = n.Art(); var zahl = n.Zahl();
                if (typ != 10 && zahl > 0) throw new InvalidDataException();
                for (var i = 0; i < zahl; i++)
                {
                    var ip = ""; var versteckt = false; int feld;
                    while ((feld = n.Art()) != 0) { var wie = n.Wort(); if (wie == "ip" && feld == 8) ip = n.Wort(); else if (wie == "hidden" && feld == 1) versteckt = n.Art() != 0; else n.Weiter(feld); }
                    da |= !versteckt && Unserer(ip); // versteckt sind Server, die nur über „Direkt verbinden“ benutzt wurden
                }
                liste = (wo, n.Ort, Math.Max(0, zahl));
            }
            if (da) return null;
            if (liste is not { } l) return [.. alt[..(n.Ort - 1)], .. Liste(eintrag), .. alt[(n.Ort - 1)..]];
            return [.. alt[..l.Art], 10, .. Vier(l.Zahl + 1), .. alt[(l.Art + 5)..l.Ende], .. eintrag, .. alt[l.Ende..]];
        }
        catch (Exception e) when (e is IndexOutOfRangeException or ArgumentException) { throw new InvalidDataException(Ü("servers.dat ist beschädigt."), e); } // die Datei hört mittendrin auf
    }

    static bool Unserer(string ip) => ip.Trim().ToLowerInvariant().Split(':')[0].TrimEnd('.') is Adresse or "mc.germanpvp.de";

    static byte[] Vier(int zahl) { var b = new byte[4]; BinaryPrimitives.WriteInt32BigEndian(b, zahl); return b; }
    static byte[] Kopf(byte art, string name) => [art, 0, (byte)name.Length, .. Encoding.ASCII.GetBytes(name)];
    static byte[] Text(byte art, string name, string wert) => [.. Kopf(art, name), 0, (byte)wert.Length, .. Encoding.ASCII.GetBytes(wert)];
    static byte[] Liste(byte[] eintrag) => [.. Kopf(9, "servers"), 10, .. Vier(1), .. eintrag];

    /// <summary>Geht eine NBT-Datei Feld für Feld durch. Lesen hinter dem Ende wirft eine Ausnahme.</summary>
    sealed class Nbt(byte[] b)
    {
        public int Ort;
        int tiefe;
        public int Art() => b[Ort++];
        public int Zahl() { Ort += 4; return BinaryPrimitives.ReadInt32BigEndian(b.AsSpan(Ort - 4, 4)); }
        public string Wort() { var l = BinaryPrimitives.ReadUInt16BigEndian(b.AsSpan(Ort, 2)); Ort += 2 + l; return Encoding.UTF8.GetString(b, Ort - l, l); }
        void Springe(long n) { if (n < 0 || Ort + n > b.Length) throw new IndexOutOfRangeException(); Ort += (int)n; }
        public void Weiter(int art)
        {
            if (++tiefe > 512) throw new InvalidDataException();
            switch (art)
            {
                case 1: Springe(1); break; case 2: Springe(2); break; case 3 or 5: Springe(4); break; case 4 or 6: Springe(8); break;
                case 7: Springe(Zahl()); break; case 8: Wort(); break; case 11: Springe(4L * Zahl()); break; case 12: Springe(8L * Zahl()); break;
                case 9: { var typ = Art(); var n = Zahl(); if (typ == 0 && n > 0) throw new InvalidDataException(); for (var i = 0; i < n; i++) Weiter(typ); break; }
                case 10: for (int typ; (typ = Art()) != 0;) { Wort(); Weiter(typ); } break;
                default: throw new InvalidDataException();
            }
            tiefe--;
        }
    }

    /// <summary>Für --selbsttest</summary>
    public static IEnumerable<string> Prüfe()
    {
        static byte[] Datei(params byte[][] server) => [10, 0, 0, .. Kopf(3, "davor"), 0, 0, 0, 7, .. Kopf(9, "servers"), (byte)(server.Length > 0 ? 10 : 0), .. Vier(server.Length), .. server.SelectMany(s => s), .. Kopf(10, "danach"), .. Text(8, "x", "y"), 0, 0];
        static byte[] Server(string ip, byte[]? mehr = null) => [.. mehr ?? [], .. Text(8, "ip", ip), .. Text(8, "name", "A"), 0];
        static string Ips(byte[]? b) { if (b == null) return "nichts"; var s = new List<string>(); var t = Encoding.Latin1.GetString(b); for (var i = 0; (i = t.IndexOf("\0\u0002ip\0", i, StringComparison.Ordinal)) >= 0; i += 6) s.Add(t.Substring(i + 6, t[i + 5])); return string.Join(' ', s); }
        byte[] fremd = [.. Text(8, "icon", "äöü"), .. Kopf(1, "acceptTextures"), 1, .. Kopf(7, "roh"), 0, 0, 0, 2, 9, 9, .. Kopf(12, "lang"), 0, 0, 0, 1, 1, 2, 3, 4, 5, 6, 7, 8, .. Kopf(9, "tief"), 9, 0, 0, 0, 1, 8, 0, 0, 0, 1, 0, 1, 65], versteckt = [.. Kopf(1, "hidden"), 1];
        var eins = Datei(Server("play.example.org", fremd)); var zwei = Ergänze(eins, Adresse)!;
        foreach (var (was, ist, soll) in new[]
        {
            ("neu", Ips(Ergänze(null, Adresse)), Adresse), ("leer", Ips(Ergänze(Datei(), Adresse)), Adresse), ("ohne Liste", Ips(Ergänze([10, 0, 0, 0], Direkt)), Direkt), ("vorhanden", Ips(zwei), "play.example.org " + Adresse),
            ("noch einmal", Ips(Ergänze(zwei, Adresse)), "nichts"), ("neue Datei noch einmal", Ips(Ergänze(Ergänze(null, Direkt), Adresse)), "nichts"), ("andere Schreibweise", Ips(Ergänze(Datei(Server("GermanPvP.de:25565")), Adresse)), "nichts"), ("nur versteckt", Ips(Ergänze(Datei(Server(Adresse, versteckt)), Adresse)), Adresse + " " + Adresse),
            ("Länge", "" + zwei.Length, "" + (eins.Length + Text(8, "name", Name).Length + Text(8, "ip", Adresse).Length + 1)), ("Rest bleibt", "" + (zwei.AsSpan().StartsWith(eins.AsSpan(0, 18)) && zwei.AsSpan().EndsWith(eins.AsSpan(eins.Length - 18)) && zwei.AsSpan().IndexOf(Server("play.example.org", fremd)) > 0), "True"),
            ("Versionen", string.Join(' ', new[] { (2011, 7, 7), (2011, 9, 14), (2012, 3, 29), (2012, 7, 31), (2026, 1, 1) }.Select(d => Für(new("x", "release", "", new(d.Item1, d.Item2, d.Item3), [])) ?? "-")), $"- {Direkt} {Direkt} {Adresse} {Adresse}"),
        }) if (ist != soll) yield return $"Serverliste {was}: {ist}";
        foreach (var kaputt in new byte[][] { [], [31, 139, 8, 0], [10, 0], eins[..^9], eins[..40], [10, 0, 0, .. Kopf(9, "servers"), 8, 0, 0, 0, 1, 0, 0, 0], [10, 0, 0, .. Kopf(7, "a"), 127, 255, 255, 255, 0] })
        {
            var ging = true; try { Ergänze(kaputt, Adresse); } catch (InvalidDataException) { ging = false; }
            if (ging) yield return $"Serverliste defekt ({kaputt.Length} Bytes)";
        }
    }
}

public sealed partial class Core
{
    /// <summary>Der Schalter in den Optionen. Aus: Die Serverliste bleibt, wie sie ist.</summary>
    internal bool ServerEintragen { get { try { return File.ReadAllText(Path.Combine(data, "serverliste.txt")).Trim() != "aus"; } catch (IOException) { return true; } } }

    /// <summary>Einmal je Profil. Wer den Eintrag löscht, bekommt ihn nicht wieder: flint-server.txt merkt sich, dass er schon da war.</summary>
    internal void TrageServerEin(Profil p)
    {
        string dir = InstanceDir(p.Id), datei = Path.Combine(dir, "servers.dat"), merker = Path.Combine(dir, "flint-server.txt");
        if (File.Exists(merker) || Serverliste.Für(p.V) is not { } adresse || Läuft(p.Id) || !ServerEintragen) return; // ein laufendes Spiel überschreibt die Liste
        try
        {
            if (Serverliste.Ergänze(File.Exists(datei) ? File.ReadAllBytes(datei) : null, adresse) is { } neu) Tausche(datei, neu);
            File.WriteAllText(merker, adresse + "\n");
        }
        catch (Exception e) when (e is IOException or UnauthorizedAccessException or InvalidDataException) { } // beschädigt: nicht anfassen, das Spiel startet trotzdem
    }
}
