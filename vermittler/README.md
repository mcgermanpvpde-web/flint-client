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
- Umhang, Flügel, Haustier, Kopfbedeckung und Rückenstück, wer sie sehen darf, und das laufende Emote
- die IP-Adresse, wie bei jeder Verbindung im Internet. Sie begrenzt, wie viele Verbindungen ein Anschluss aufbauen darf

Er schreibt nichts davon auf. Alles hängt an der offenen Verbindung und verschwindet mit ihr. Weitergegeben wird nur etwas zwischen zwei Spielern, die sich gegenseitig sehen oder gegenseitig in der Tab-Liste haben.

## Testen

`npm install && npm test` startet ihn auf dem eigenen PC mit einem nachgebauten Mojang-Schlüssel.
