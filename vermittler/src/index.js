// Sagt Flint Clients, was andere Flint-Nutzer in ihrer Nähe tragen und welches Emote sie machen.
// Gespeichert wird nichts: Alles hängt an der offenen Verbindung und ist weg, sobald sie endet.
//
// Zeilen, durch Leerzeichen getrennt, "-" heißt nichts.
//   hin:    ich UUID BIS SCHLÜSSEL MOJANGS_UNTERSCHRIFT UNTERSCHRIFT
//           an UMHANG WER FLÜGEL WER HAUSTIER WER      WER: 0 nur ich, 1 Freunde, 2 alle
//           mehr KOPF WER RÜCKEN WER                   ab 1.11, erst nach „kann mehr“
//           sehe UUID UUID* ...                        wen dieser Spieler gerade sieht, * = sein Freund
//           emote NAME
//           liste KURZKURZ...                          alle in der Tab-Liste, je die ersten zehn Zeichen der UUID ohne Trennung
//           online VERSION WO UUID UUID ...           ab 2.5, erst nach „kann online“: Diese Freunde dürfen sehen, was und wo er spielt. WO "-": nicht zum Beitreten. Ohne Angaben: niemand mehr
//           ping X Y Z WELT UUID UUID ...             ab 2.5, erst nach „kann ping“: zeigt diesen Freunden eine Stelle, nur wenn sie sich gegenseitig in der Tab-Liste haben
//           schau ...                                 wie ich, aber vom Launcher: verdrängt das Spiel nicht, niemand erfährt davon, und danach geht nur wo
//           wo UUID UUID ...                          nur nach schau: wer von diesen spielt gerade und hat dem Fragenden das erlaubt?
//   zurück: frage ZUFALL | ok | von UUID UMHANG FLÜGEL HAUSTIER EMOTE SEKUNDEN | weg UUID | mit KURZ KURZ ... | ohne KURZ ...   (mit/ohne: wer aus der Tab-Liste Flint hat)
//           kann mehr viele                            „viele“: die Tab-Liste darf bis zu 1000 Namen haben, davor waren es 300
//           kann mehr                                  gleich nach ok: dieser Vermittler versteht „mehr“. Ältere Clients überlesen die Zeile
//           ping UUID X Y Z WELT
//           da UUID VERSION WO ... und am Ende: ende   Antwort auf wo
//           auch UUID KOPF RÜCKEN                      nur an Clients, die selbst schon „mehr“ geschickt haben. Kommt nach „von“, fehlt es, trägt der Spieler dort nichts
// „an“ und „von“ haben je genau sechs Angaben, darauf verlassen sich Clients bis 1.10. Neues braucht deshalb eine eigene Zeile.
// Umhänge zum Freischalten stehen in freigaben.json: Kennung -> Name -> Minecraft-UUID. Wer nicht dabei ist, trägt für andere keinen. Launcher und Spiel holen sich die Liste über /freigaben.
// Weitergegeben wird, außer bei online, nur zwischen zweien, die sich gegenseitig sehen oder gegenseitig in der Tab-Liste haben. So kann niemand nachforschen, ob ein Fremder spielt.
import { DurableObject } from 'cloudflare:workers';
import FREIGABEN from './freigaben.json';

/** Mojangs Schlüssel aus authlib, falls die aktuelle Liste gerade nicht zu bekommen ist */
const MOJANG = 'MIICIjANBgkqhkiG9w0BAQEFAAOCAg8AMIICCgKCAgEAylB4B6m5lz7jwrcFz6Fd/fnfUhcvlxsTSn5kIK/2aGG1C3kMy4VjhwlxF6BFUSnfxhNswPjh3ZitkBxEAFY25uzkJFRwHwVA9mdwjashXILtR6OqdLXXFVyUPIURLOSWqGNBtb08EN5fMnG8iFLgEJIBMxs9BvF3s3/FhuHyPKiVTZmXY0WY4ZyYqvoKR+XjaTRPPvBsDa4WI2u1zxXMeHlodT3lnCzVvyOYBLXL6CJgByuOxccJ8hnXfF9yY4F0aeL080Jz/3+EBNG8RO4ByhtBf4Ny8NQ6stWsjfeUIvH7bU/4zCYcYOq4WrInXHqS8qruDmIl7P5XXGcabuzQstPf/h2CRAUpP/PlHXcMlvewjmGU6MfDK+lifScNYwjPxRo4nKTGFZf/0aqHCh/EAsQyLKrOIYRE0lDG3bzBh8ogIMLAugsAfBb6M3mqCqKaTMAf/VAjh5FFJnjS+7bE+bZEV0qwax1CEoPPJL1fIQjOS8zj086gjpGRCtSy9+bTPTfTR/SJ+VUB5G2IeCItkNHpJX2ygojFZ9n5Fnj7R9ZnOM+L8nyIjPu3aePvtcrXlyLhH/hvOfIOjPxOlqW+O5QwSFP4OEcyLAUgDdUgyW36Z5mB285uKW/ighzZsOTevVUG2QwDItObIV6i8RCxFbN2oDHyPaO5j1tTaBNyVt8CAwEAAQ==';
const LISTE = 'https://api.minecraftservices.com/publickeys';
const SEHE = 40, LISTE_MAX = 1000, KURZ = 10, JE_IP = 20, WARTE = 15_000;
const UUID = /^[0-9a-f]{32}$/, WORT = /^(-|[a-zäöüß]{1,20})$/i;
const MAL = /^(-?\d{1,8}(\.\d)?)$/, FREUNDE = 50, VERSION = /^[\w.+-]{1,32}$/, ORT = /^(-|[a-z0-9.:_[\]-]{1,100})$/i, WELT = /^[a-z0-9_.:/-]{1,80}$/;
const glatt = id => String(id).replaceAll('-', '').toLowerCase();
const bytes = b64 => Uint8Array.from(atob(b64), c => c.charCodeAt(0));

export default {
  async fetch(q, env) {
    const weg = new URL(q.url).pathname, treff = env.TREFF.get(env.TREFF.idFromName('alle'), { locationHint: 'weur' });
    if (weg == '/v1' && q.headers.get('upgrade')?.toLowerCase() == 'websocket') return treff.fetch(q);
    if (weg == '/freigaben') return new Response(Object.entries({ ...FREIGABEN, ...JSON.parse(env.FREIGABEN ?? '{}') }).map(([k, w]) => [k, ...Object.values(w).map(glatt)].join(' ') + '\n').join(''), { headers: { 'content-type': 'text/plain; charset=utf-8', 'cache-control': 'public, max-age=60' } });
    if (weg == '/') return new Response(`Flint-Vermittler läuft. ${await treff.stand()}\n`, { headers: { 'content-type': 'text/plain; charset=utf-8', 'cache-control': 'public, max-age=10' } });
    return new Response('Hier gibt es nichts.\n', { status: 404, headers: { 'content-type': 'text/plain; charset=utf-8' } });
  },
};

export class Treff extends DurableObject {
  /** UUID -> Verbindung, und was an jeder hängt. Nach einer Ruhepause baut sich beides aus den Anhängen neu auf. */
  wer = new Map(); kurz = new Map(); kennt = new WeakMap(); stände = new Map(); eimer = new WeakMap();

  constructor(ctx, env) {
    super(ctx, env);
    this.frei = new Map(Object.entries({ ...FREIGABEN, ...JSON.parse(env.FREIGABEN ?? '{}') }).map(([k, w]) => [k, new Set(Object.values(w).map(glatt))]));
    for (const ws of ctx.getWebSockets()) { const s = ws.deserializeAttachment(); if (!s) continue; this.stände.set(ws, s); if (s.id && !s.schau) this.an(s.id, ws); }
  }

  an(id, ws) { this.wer.set(id, ws); this.kurz.set(id.slice(0, KURZ), ws); }

  async stand() { const k = await this.schlüssel(); return `Verbunden: ${this.wer.size}. Mojangs Schlüssel: ${this.frisch ? `aktuell (${k.length})` : `mitgelieferter, ${this.grund}`}.`; }

  async fetch(q) {
    const ip = q.headers.get('cf-connecting-ip') ?? '-';
    if (this.ctx.getWebSockets(ip).length >= JE_IP) return new Response('Zu viele Verbindungen', { status: 429 });
    const [dort, hier] = Object.values(new WebSocketPair());
    this.ctx.acceptWebSocket(hier, [ip]);
    const s = { frage: btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(24)))), host: new URL(q.url).host };
    this.merke(hier, s); hier.send('frage ' + s.frage);
    setTimeout(() => { if (!this.stände.get(hier)?.id) this.zu(hier, 4003, 'nicht ausgewiesen'); }, WARTE);
    return new Response(null, { status: 101, webSocket: dort });
  }

  merke(ws, s) { this.stände.set(ws, s); ws.serializeAttachment(s); }

  async webSocketMessage(ws, text) {
    const s = this.stände.get(ws);
    if (!s || typeof text != 'string' || text.length > (s.id && text.startsWith('liste ') ? LISTE_MAX * KURZ + 6 : 4000) || !this.darf(ws)) return this.zu(ws, 4008, 'zu viel');
    const [was, ...a] = text.split(' ');
    if (!s.id) return (was == 'ich' || was == 'schau') && s.frage ? this.ausweis(ws, s, a, was == 'schau') : this.zu(ws, 4003, 'nicht ausgewiesen');
    const freunde = l => l.length <= FREUNDE && l.every(x => UUID.test(x));
    if (s.schau) return was == 'wo' && freunde(a) ? this.wo(ws, s, a) : this.zu(ws, 4000, 'unverständlich');
    if (was == 'online' && (!a.length || VERSION.test(a[0]) && ORT.test(a[1] ?? '') && freunde(a.slice(2)))) { s.online = a.length > 2 ? a : undefined; return this.merke(ws, s); }
    if (was == 'ping' && a.length > 4 && a.slice(0, 3).every(x => MAL.test(x)) && WELT.test(a[3]) && freunde(a.slice(4))) return this.ping(ws, s, a.slice(0, 4), a.slice(4));
    if (was == 'an' && a.length == 6 && [0, 2, 4].every(i => WORT.test(a[i]) && /^[012]$/.test(a[i + 1]))) s.an = this.frei.get(a[0])?.has(s.id) === false ? ['-', ...a.slice(1)] : a;
    else if (was == 'mehr' && a.length == 4 && [0, 2].every(i => WORT.test(a[i]) && /^[012]$/.test(a[i + 1]))) return this.mehr(ws, s, a);
    else if (was == 'emote' && a.length == 1 && WORT.test(a[0])) { s.emote = a[0]; s.seit = Date.now(); }
    else if (was == 'sehe' && a.length <= SEHE && a.every(x => UUID.test(x.replace(/\*$/, '')))) return this.sehe(ws, s, a);
    else if (was == 'liste' && a.length == 1 && a[0].length % KURZ == 0 && a[0].length <= LISTE_MAX * KURZ && /^[0-9a-f]*$/.test(a[0])) return this.liste(ws, s, a[0]);
    else return this.zu(ws, 4000, 'unverständlich');
    this.merke(ws, s);
    for (const [id, freund] of this.blick(s)) if (this.beide(s, id)) this.sage(this.wer.get(id), s, freund);
  }

  /** Höchstens 30 Nachrichten auf einmal und im Schnitt zwei pro Sekunde */
  darf(ws) { const n = Date.now(), e = this.eimer.get(ws) ?? { voll: 30, um: n }; e.voll = Math.min(30, e.voll + (n - e.um) / 500) - 1; e.um = n; this.eimer.set(ws, e); return e.voll >= 0; }

  /** Wen s sieht: UUID -> ist sein Freund */
  blick(s) { return new Map((s.sehe ?? []).map(x => [x.slice(0, 32), x.length > 32])); }

  /** Sehen sich s und der Spieler mit dieser UUID gegenseitig? */
  beide(s, id) { const ws = this.wer.get(id); return !!ws && this.blick(s).has(id) && this.blick(this.stände.get(ws)).has(s.id); }

  /** Sagt an, was s trägt, und lässt weg, was der Empfänger nicht sehen darf. */
  sage(an, s, freund) {
    const k = [0, 2, 4].map(i => s.an && +s.an[i + 1] >= (freund ? 1 : 2) ? s.an[i] : '-');
    this.schicke(an, `von ${s.id} ${k.join(' ')} ${s.emote ?? '-'} ${s.seit ? ((Date.now() - s.seit) / 1000).toFixed(1) : 0}`);
  }

  /** Dasselbe für Kopf und Rücken, aber nur an Clients, die das kennen. immer: auch sagen, dass dort nichts ist */
  sageMehr(an, s, freund, immer) {
    if (!this.stände.get(an)?.mehr) return;
    const k = [0, 2].map(i => s.mehr && +s.mehr[i + 1] >= (freund ? 1 : 2) ? s.mehr[i] : '-');
    if (immer || k.some(x => x != '-')) this.schicke(an, `auch ${s.id} ${k.join(' ')}`);
  }

  mehr(ws, s, neu) {
    const erst = !s.mehr; s.mehr = neu; this.merke(ws, s);
    for (const [id, freund] of this.blick(s)) {
      if (!this.beide(s, id)) continue;
      const dort = this.wer.get(id), d = this.stände.get(dort);
      this.sageMehr(dort, s, freund, !erst); if (erst) this.sageMehr(ws, d, this.blick(d).get(s.id));
    }
  }

  sehe(ws, s, neu) {
    const vorher = this.blick(s), sah = new Set([...vorher.keys()].filter(id => this.beide(s, id)));
    s.sehe = neu; this.merke(ws, s);
    for (const [id, freund] of this.blick(s)) {
      if (id == s.id || !this.beide(s, id)) continue;
      const dort = this.wer.get(id), d = this.stände.get(dort), war = sah.delete(id);
      if (!war) { this.sage(ws, d, this.blick(d).get(s.id)); this.sageMehr(ws, d, this.blick(d).get(s.id)); }
      if (!war || vorher.get(id) != freund) { this.sage(dort, s, freund); this.sageMehr(dort, s, freund, war); }
    }
    for (const id of sah) { this.schicke(ws, 'weg ' + id); this.schicke(this.wer.get(id), 'weg ' + s.id); }
  }

  /** Wer von diesen spielt und hat den Fragenden auf seiner Liste? Über alle anderen erfährt er nichts, auch nicht, dass es sie gibt. */
  wo(ws, s, wen) {
    for (const id of new Set(wen)) { const d = this.stände.get(this.wer.get(id))?.online; if (d?.indexOf(s.id, 2) >= 2) this.schicke(ws, `da ${id} ${d[0]} ${d[1]}`); }
    this.schicke(ws, 'ende');
  }

  /** Eine Stelle für Freunde, die auf demselben Server sind */
  ping(ws, s, stelle, wen) { const da = this.otter(ws, s); for (const id of new Set(wen)) if (da.has(id.slice(0, KURZ)) && this.wer.has(id)) this.schicke(this.wer.get(id), `ping ${s.id} ${stelle.join(' ')}`); }

  /** Wen diese Verbindung in der Tab-Liste hat */
  tab(ws) { let m = this.kennt.get(ws); if (!m) this.kennt.set(ws, m = new Set((this.stände.get(ws)?.liste ?? '').match(/.{10}/g))); return m; }

  /** Flint-Nutzer, die sich mit diesem hier gegenseitig in der Tab-Liste haben */
  otter(ws, s) { const ich = s.id.slice(0, KURZ); return new Set([...this.tab(ws)].filter(k => { const d = this.kurz.get(k); return d && d != ws && this.tab(d).has(ich); })); }

  liste(ws, s, neu) {
    const vorher = this.otter(ws, s), ich = s.id.slice(0, KURZ);
    s.liste = neu; this.kennt.delete(ws); this.merke(ws, s);
    const jetzt = this.otter(ws, s), dazu = [...jetzt].filter(k => !vorher.has(k)), fort = [...vorher].filter(k => !jetzt.has(k));
    if (dazu.length) this.schicke(ws, 'mit ' + dazu.join(' '));
    if (fort.length) this.schicke(ws, 'ohne ' + fort.join(' '));
    for (const k of dazu) this.schicke(this.kurz.get(k), 'mit ' + ich);
    for (const k of fort) this.schicke(this.kurz.get(k), 'ohne ' + ich);
  }

  /** Mojang bestätigt jedem Konto einen Schlüssel. Wer damit unsere Zufallszahl unterschreibt, ist dieser Spieler. */
  async ausweis(ws, s, [id, bis, key, mojang, unter], schau) {
    const frage = s.frage; s.frage = null; // zählt nur einmal
    let gut = false;
    try {
      if (UUID.test(id) && /^\d{13}$/.test(bis) && +bis > Date.now()) {
        const spki = bytes(key), b = new Uint8Array(24 + spki.length), v = new DataView(b.buffer);
        for (let i = 0; i < 16; i++) b[i] = parseInt(id.slice(2 * i, 2 * i + 2), 16);
        v.setBigInt64(16, BigInt(bis)); b.set(spki, 24);
        const sig = bytes(mojang);
        for (const k of await this.schlüssel()) if (await crypto.subtle.verify('RSASSA-PKCS1-v1_5', k, sig, b)) { gut = true; break; }
        const eigen = gut && await crypto.subtle.importKey('spki', spki, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
        gut = gut && await crypto.subtle.verify('RSASSA-PKCS1-v1_5', eigen, bytes(unter), new TextEncoder().encode(`flint-vermittler ${s.host} ${frage}`));
      }
    } catch { gut = false; } // kein gültiges Base64 oder kein Schlüssel
    if (!this.stände.has(ws)) return; // inzwischen getrennt
    if (!gut) return this.zu(ws, 4003, 'Ausweis gilt nicht');
    if (schau) { this.merke(ws, { id, schau }); return this.schicke(ws, 'ok'); }
    const alt = this.wer.get(id);
    if (alt) this.zu(alt, 4001, 'woanders angemeldet');
    this.an(id, ws); this.merke(ws, { id }); this.schicke(ws, 'ok'); this.schicke(ws, 'kann mehr viele online ping');
  }

  /** Mojangs Schlüssel, höchstens alle sechs Stunden neu geholt, nach einem Fehler alle zehn Minuten */
  async schlüssel() {
    if (this.keys && Date.now() < this.neu) return this.keys;
    const liste = [MOJANG, ...(this.env.WEITERE_SCHLUESSEL ?? '').split(',').filter(Boolean)]; this.frisch = false;
    try {
      const a = await fetch(LISTE, { headers: { 'user-agent': 'Flint-Vermittler', accept: 'application/json' }, signal: AbortSignal.timeout(4000) });
      this.grund = `Mojang antwortet mit ${a.status}`;
      if (a.ok) { const k = (await a.json()).playerCertificateKeys.map(x => x.publicKey); this.frisch = k.length > 0; liste.push(...k); }
    } catch (e) { this.grund = `Mojang nicht erreichbar, ${e.name}`; } // der mitgelieferte reicht dann
    this.neu = Date.now() + (this.frisch ? 6 * 3600e3 : 600e3);
    return this.keys = await Promise.all([...new Set(liste)].map(k => crypto.subtle.importKey('spki', bytes(k), { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-1' }, false, ['verify'])));
  }

  schicke(ws, text) { try { ws.send(text); } catch { } } // schließt gerade

  zu(ws, code, grund) { this.weg(ws); try { ws.close(code, grund); } catch { } }

  weg(ws) {
    const s = this.stände.get(ws);
    if (!s) return;
    if (s.id && this.wer.get(s.id) == ws) { for (const id of this.blick(s).keys()) if (this.beide(s, id)) this.schicke(this.wer.get(id), 'weg ' + s.id); for (const k of this.otter(ws, s)) this.schicke(this.kurz.get(k), 'ohne ' + s.id.slice(0, KURZ)); this.wer.delete(s.id); this.kurz.delete(s.id.slice(0, KURZ)); }
    this.stände.delete(ws); ws.serializeAttachment(null);
  }

  webSocketClose(ws) { this.zu(ws, 1000, ''); }

  webSocketError(ws) { this.weg(ws); }
}
