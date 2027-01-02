using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace FlintClient;

/// <summary>Ein angemeldetes Microsoft-Konto. Token ist der Schlüssel fürs Spiel und gilt bis Bis, mit Refresh gibt es einen neuen.</summary>
public sealed record Konto(string Id, string Name, string Refresh, string Token, DateTime Bis);

/// <summary>Anmeldung mit Microsoft im Browser des Nutzers. Das Passwort sieht nur Microsoft.</summary>
public sealed partial class Core
{
    /// <summary>Anwendungs-ID von Flint bei Microsoft, sie ist nicht geheim. Mojang hat sie im Dezember 2026 freigegeben. Sollte das je enden: leer lassen, dann übernimmt wieder der offizielle Launcher das Anmelden und Starten.</summary>
    public static string AppId = "13019a8c-95fa-4fa5-adc6-c89b21d9b705";
    /// <summary>Nur für dev/konto.mjs. Eine veröffentlichte Fassung kann ihn nicht setzen, siehe Program.cs.</summary>
    public static string Testserver = "";

    const string Microsoft = "https://login.microsoftonline.com/consumers/oauth2/v2.0/", Dienste = "https://api.minecraftservices.com/";
    static readonly string[] Besitz = ["product_minecraft", "game_minecraft", "product_game_pass_pc", "product_game_pass_ultimate"]; // Bedrock und Dungeons stehen in derselben Liste

    string KontoDatei => Path.Combine(data, "konto.key");

    public Konto? Angemeldet()
    {
        try { return File.Exists(KontoDatei) ? JsonSerializer.Deserialize<Konto>(Entschlüssele(KontoDatei)) : null; }
        catch (Exception e) when (e is CryptographicException or JsonException or IOException) { return null; } // anderes Windows-Konto oder beschädigt: neu anmelden
    }

    public void Abmelden() => File.Delete(KontoDatei);

    // konto.key ist das Konto, mit dem gespielt wird. Die anderen angemeldeten warten in „konten“, je eine verschlüsselte Datei.
    string AnderesKonto(string id) => Path.Combine(data, "konten", id + ".key");

    /// <summary>Alle angemeldeten Konten, das gewählte zuerst</summary>
    public List<Konto> Konten()
    {
        var liste = new List<Konto>(); if (Angemeldet() is { } hier) liste.Add(hier);
        foreach (var f in Directory.Exists(Path.Combine(data, "konten")) ? Directory.GetFiles(Path.Combine(data, "konten"), "*.key") : [])
            try { if (JsonSerializer.Deserialize<Konto>(Entschlüssele(f)) is { } k && !liste.Any(x => x.Id == k.Id)) liste.Add(k); } catch (Exception e) when (e is CryptographicException or JsonException or IOException) { } // von einem anderen Windows-Konto oder beschädigt
        return [.. liste.Take(1), .. liste.Skip(1).OrderBy(k => k.Name, StringComparer.OrdinalIgnoreCase)];
    }

    /// <summary>Macht k zum gewählten Konto. Das bisherige bleibt angemeldet und wartet.</summary>
    public void Wähle(Konto k)
    {
        if (Angemeldet() is { } alt && alt.Id != k.Id) Verschlüssele(AnderesKonto(alt.Id), JsonSerializer.Serialize(alt));
        Verschlüssele(KontoDatei, JsonSerializer.Serialize(k)); if (File.Exists(AnderesKonto(k.Id))) File.Delete(AnderesKonto(k.Id)); // File.Delete verzeiht eine fehlende Datei, aber keinen fehlenden Ordner
    }

    /// <summary>Öffnet die Anmeldeseite von Microsoft und wartet, bis der Browser mit dem Ergebnis zurückkommt.</summary>
    public async Task<Konto> Anmelden(Action<string> öffne, CancellationToken ab)
    {
        int port; using (var frei = new TcpListener(IPAddress.Loopback, 0)) { frei.Start(); port = ((IPEndPoint)frei.LocalEndpoint).Port; }
        var hier = $"http://localhost:{port}"; using var ohr = new HttpListener { Prefixes = { hier + "/" } };
        ohr.Start(); using var _ = ab.Register(ohr.Stop);
        static string Base64Url(byte[] b) => Convert.ToBase64String(b).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        string state = Base64Url(RandomNumberGenerator.GetBytes(32)), geheim = Base64Url(RandomNumberGenerator.GetBytes(32));
        var frage = new Dictionary<string, string> { ["client_id"] = AppId, ["response_type"] = "code", ["redirect_uri"] = hier, ["scope"] = "XboxLive.signin offline_access", ["state"] = state, ["code_challenge"] = Base64Url(SHA256.HashData(Encoding.ASCII.GetBytes(geheim))), ["code_challenge_method"] = "S256", ["prompt"] = "select_account" };
        öffne(Ort(Microsoft + "authorize?" + string.Join('&', frage.Select(f => f.Key + "=" + Uri.EscapeDataString(f.Value)))));
        while (true)
        {
            HttpListenerContext c;
            try { c = await ohr.GetContextAsync(); } catch (Exception) when (ab.IsCancellationRequested) { throw new OperationCanceledException(ab); }
            var antwort = c.Request.QueryString; var unsere = antwort["state"] == state; // der Browser fragt auch nach einem Symbol, und fremde Seiten kennen state nicht
            try
            {
                c.Response.StatusCode = unsere ? 200 : 404; c.Response.ContentType = "text/html; charset=utf-8";
                if (unsere) await c.Response.OutputStream.WriteAsync(Encoding.UTF8.GetBytes("<!doctype html><title>Flint Client</title><body style=\"font:18px system-ui;background:#14100e;color:#fff;display:grid;place-items:center;height:90vh\">" + Ü("Du kannst dieses Fenster schließen und zu Flint zurückkehren.")));
                c.Response.Close();
            }
            catch (HttpListenerException) { } // Browser schon zu, die Antwort haben wir trotzdem
            if (!unsere) continue;
            if (antwort["code"] is not { } code) throw new IOException(antwort["error"] == "access_denied" ? Ü("Die Anmeldung wurde abgebrochen.") : Üf($"Microsoft hat die Anmeldung abgelehnt ({antwort["error"]})."));
            return await Löse(new() { ["grant_type"] = "authorization_code", ["code"] = code, ["redirect_uri"] = hier, ["code_verifier"] = geheim });
        }
    }

    /// <summary>Das angemeldete Konto mit einem Schlüssel, der noch mindestens zwölf Stunden gilt.</summary>
    public async Task<Konto> Frisch()
    {
        var k = Angemeldet() ?? throw new IOException(Ü("Bitte melde dich zuerst an."));
        if (k.Bis > DateTime.UtcNow.AddHours(12)) return k;
        try { return await Löse(new() { ["grant_type"] = "refresh_token", ["refresh_token"] = k.Refresh }, k); }
        catch (Exception e) when (e is HttpRequestException or TaskCanceledException) { return k; } // ohne Internet geht der Einzelspieler auch mit dem alten
    }

    /// <summary>Vom Nachweis bei Microsoft über Xbox bis zum Schlüssel fürs Spiel. Gespeichert wird erst, wenn dem Konto Minecraft gehört.</summary>
    async Task<Konto> Löse(Dictionary<string, string> nachweis, Konto? bisher = null)
    {
        nachweis["client_id"] = AppId; nachweis["scope"] = "XboxLive.signin offline_access";
        var (_, ms) = await Rede(Microsoft + "token", new FormUrlEncodedContent(nachweis));
        if ((string?)ms?["access_token"] is not { } zugang)
        {
            if ((string?)ms?["error"] is not ("invalid_grant" or "interaction_required")) throw new IOException(Üf($"Microsoft hat die Anmeldung abgelehnt ({(string?)ms?["error"]})."));
            if (bisher != null && Angemeldet()?.Id == bisher.Id) Abmelden(); throw new IOException(Ü("Deine Anmeldung ist abgelaufen. Bitte melde dich neu an."));
        }
        var (xbox, _) = await Xbox("user.auth.xboxlive.com/user/authenticate", "http://auth.xboxlive.com", new { AuthMethod = "RPS", SiteName = "user.auth.xboxlive.com", RpsTicket = "d=" + zugang });
        var (xsts, wer) = await Xbox("xsts.auth.xboxlive.com/xsts/authorize", "rp://api.minecraftservices.com/", new { SandboxId = "RETAIL", UserTokens = new[] { xbox } });
        var (stand, spiel) = await Rede(Dienste + "authentication/login_with_xbox", Text(new { identityToken = $"XBL3.0 x={wer};{xsts}" }));
        if ((string?)spiel?["access_token"] is not { } token) throw new IOException(stand == HttpStatusCode.Forbidden ? Ü("Mojang hat Flint für die Anmeldung noch nicht freigeschaltet.") : Üf($"Minecraft hat die Anmeldung abgelehnt ({(int)stand})."));
        var (_, liste) = await Rede(Dienste + "entitlements/mcstore", null, token);
        if (liste?["items"]?.AsArray().Any(i => Besitz.Contains((string?)i!["name"])) != true) throw new IOException(Ü("Zu diesem Microsoft-Konto gehört kein Minecraft: Java Edition."));
        var (_, profil) = await Rede(Dienste + "minecraft/profile", null, token);
        if ((string?)profil?["id"] is not { Length: 32 } id || (string?)profil["name"] is not { } name) throw new IOException(Ü("Dieses Konto hat noch keinen Minecraft-Namen. Lege ihn auf minecraft.net fest und melde dich dann neu an."));
        var k = new Konto(id, name, (string?)ms["refresh_token"] ?? nachweis["refresh_token"], token, DateTime.UtcNow.AddSeconds((int)spiel["expires_in"]!));
        if (bisher == null || Angemeldet() is not { } jetzt || jetzt.Id == bisher.Id) Wähle(k); else if (File.Exists(AnderesKonto(k.Id))) Verschlüssele(AnderesKonto(k.Id), JsonSerializer.Serialize(k)); // inzwischen gewechselt: Der neue Schlüssel gehört zum wartenden
        return k;
    }

    /// <summary>Für --selbsttest: wechseln und abmelden</summary>
    internal IEnumerable<string> PrüfeKonten()
    {
        Konto K(string id) => new(id, "N" + id, "r" + id, "t", DateTime.UtcNow); string Stand() => string.Join(' ', Konten().Select(k => k.Id)) + "/" + (Directory.Exists(Path.Combine(data, "konten")) ? Directory.GetFiles(Path.Combine(data, "konten")).Length : 0);
        Wähle(K("a")); var eins = Stand(); Wähle(K("b")); Wähle(K("c")); var drei = Stand(); Wähle(Konten().Find(k => k.Id == "a")!); var zurück = Stand(); Abmelden(); var ab = Stand();
        foreach (var k in Konten()) { Wähle(k); Abmelden(); }
        if ($"{eins}, {drei}, {zurück}, {ab}, {Stand()}" is var ist && ist != "a/0, c a b/2, a b c/2, b c/2, /0") yield return "Konten: " + ist;
    }

    static async Task<(string Token, string Wer)> Xbox(string adresse, string wofür, object angaben)
    {
        var (_, x) = await Rede("https://" + adresse, Text(new { Properties = angaben, RelyingParty = wofür, TokenType = "JWT" }));
        return (string?)x?["Token"] is { } t ? (t, (string)x["DisplayClaims"]!["xui"]![0]!["uhs"]!) : throw new IOException((long?)x?["XErr"] switch
        {
            2148916233 => Ü("Dieses Microsoft-Konto hat noch kein Xbox-Profil. Melde dich einmal auf xbox.com an, danach klappt es hier."),
            2148916238 => Ü("Dieses Konto gehört jemandem unter 18. Ein Erwachsener muss es erst zu einer Microsoft-Familie hinzufügen."),
            2148916236 or 2148916237 => Ü("Xbox verlangt für dieses Konto eine Altersprüfung. Die geht auf xbox.com."),
            2148916235 => Ü("Xbox ist in dem Land dieses Kontos nicht verfügbar."),
            2148916227 => Ü("Dieses Konto ist bei Xbox gesperrt."),
            var nr => Üf($"Xbox hat die Anmeldung abgelehnt ({nr})."),
        });
    }

    static StringContent Text(object o) => new(JsonSerializer.Serialize(o), Encoding.UTF8, "application/json");

    static string Ort(string url) => Testserver == "" ? url : Testserver + url["https:/".Length..];

    /// <summary>Fehler des Nutzers kommen als Antwort zurück. Eine Ausnahme heißt: gerade nicht erreichbar.</summary>
    static async Task<(HttpStatusCode, JsonNode?)> Rede(string url, HttpContent? inhalt, string? token = null, HttpMethod? wie = null)
    {
        using var r = new HttpRequestMessage(wie ?? (inhalt == null ? HttpMethod.Get : HttpMethod.Post), Ort(url)) { Content = inhalt };
        r.Headers.Accept.ParseAdd("application/json");
        if (token != null) r.Headers.Authorization = new("Bearer", token);
        using var a = await Http.SendAsync(r);
        if ((int)a.StatusCode is 429 or >= 500) a.EnsureSuccessStatusCode();
        var text = await a.Content.ReadAsStringAsync();
        return (a.StatusCode, text.StartsWith('{') ? JsonNode.Parse(text) : null);
    }

    // ---- Geheimnisse auf der Platte, nur dieses Windows-Konto kann sie lesen ----

    static void Verschlüssele(string file, string text)
    {
        Directory.CreateDirectory(Path.GetDirectoryName(file)!);
        File.WriteAllBytes(file + ".tmp", ProtectedData.Protect(Encoding.UTF8.GetBytes(text), null, DataProtectionScope.CurrentUser));
        File.Move(file + ".tmp", file, true);
    }

    static string Entschlüssele(string file) => Encoding.UTF8.GetString(ProtectedData.Unprotect(File.ReadAllBytes(file), null, DataProtectionScope.CurrentUser));
}
