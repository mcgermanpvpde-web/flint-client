# Vermittler

Minecraft-Server geben Emotes, Flügel und Haustiere nicht an andere Spieler weiter. Das übernimmt dieser kleine Dienst bei Cloudflare. Er läuft mit dem kostenlosen Plan.

## Einrichten

1. Auf https://dash.cloudflare.com ein Konto anlegen und die E-Mail bestätigen.
2. **Workers & Pages** öffnen, **Create application**, dann das Repository von GitHub auswählen (GitHub vorher verbinden).
3. Name `flint`, Root directory (unter den erweiterten Einstellungen) `vermittler`, der Rest bleibt. **Save and Deploy**.
4. Die Adresse `https://flint.NAME.workers.dev` im Browser öffnen. Dort muss „Flint-Vermittler läuft“ stehen.
5. Dieselbe Adresse mit `wss://` am Anfang kommt in `launcher/Teilen.cs` nach `Vermittler`.

Danach veröffentlicht Cloudflare jede Änderung auf `main` von selbst.

## Was er erfährt

- die Minecraft-ID des Spielers, bestätigt durch ein Zertifikat von Mojang. Passwort und Anmeldeschlüssel bekommt er nie
- die IDs der Spieler, die dieser gerade um sich herum sieht, und welche davon seine Freunde sind
- die gekürzten IDs der Spieler in der Tab-Liste, damit dort vor Flint-Nutzern ein Otter steht
- nur wenn jemand „Freunde online“ einschaltet: die IDs seiner eingetragenen Freunde, seine Minecraft-Version und die Adresse des Servers oder der für Freunde geöffneten Welt. Das erfährt nur, wer auf seiner Liste steht und danach fragt
- beim Druck auf die Ping-Taste die gezeigte Stelle und für welche Freunde sie ist
- Umhang, Flügel, Haustier, Kopfbedeckung und Rückenstück, wer sie sehen darf, und das laufende Emote
- die IP-Adresse, wie bei jeder Verbindung im Internet. Sie begrenzt, wie viele Verbindungen ein Anschluss aufbauen darf

Er schreibt nichts davon auf. Alles hängt an der offenen Verbindung und verschwindet mit ihr. Weitergegeben wird, außer bei „Freunde online“, nur etwas zwischen zwei Spielern, die sich gegenseitig sehen oder gegenseitig in der Tab-Liste haben.

## Umhänge freischalten

In `src/freigaben.json` steht, wer die besonderen Umhänge tragen darf: `meister` (Turniersieger), `legende` und `team` (Flint-Team). Zu jedem Namen gehört die Minecraft-UUID, zum Beispiel von https://namemc.com:

```json
{
  "meister": { "Steve": "069a79f4-44e9-4726-a5be-fca90e38aaf5" },
  "legende": {},
  "team": {}
}
```

Der Name ist nur zum Wiederfinden da. Nach dem Speichern auf `main` gilt die Liste nach etwa zwei Minuten, ein neues Flint braucht es dafür nicht. Alle können sie lesen.

## Testen

`npm install && npm test` startet ihn auf dem eigenen PC mit einem nachgebauten Mojang-Schlüssel.
