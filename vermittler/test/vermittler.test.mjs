// Startet den Vermittler wie bei Cloudflare, nur mit einem nachgebauten Mojang-Schlüssel.
import { test, before, after } from 'node:test'; import assert from 'node:assert'; import crypto from 'node:crypto';
import { starte, ausweis, mojang } from './hilfe.mjs';
const A = 'a'.repeat(32), B = 'b'.repeat(32), C = 'c'.repeat(32);
let m, url;
before(async () => { m = await starte(0, { meister: { Anna: 'AAAAAAAA-aaaa-aaaa-aaaa-aaaaaaaaaaaa' }, legende: {} }); url = m.url; });
after(() => m.ende());

/** Eine Verbindung, die Antworten sammelt. nichts(): in kurzer Zeit kam keine. */
async function offen() {
  const ws = new WebSocket(url.replace('http', 'ws') + '/v1'), da = [], warten = [];
  ws.onmessage = e => warten.length ? warten.shift()(e.data) : da.push(e.data);
  const v = { ws, zu: new Promise(r => { ws.onclose = e => r(e.code); }), sende: t => ws.send(t), lies: () => da.length ? Promise.resolve(da.shift()) : new Promise((r, x) => { const t = setTimeout(() => x(new Error('keine Antwort')), 5000); warten.push(d => { clearTimeout(t); r(d); }); }), nichts: async () => { await new Promise(r => setTimeout(r, 250)); assert.deepEqual(da, []); } };
  v.frage = (await v.lies()).split(' ')[1];
  return v;
}
async function rein(id) { const v = await offen(); v.sende(ausweis(id, v.frage, new URL(url).host)); assert.equal(await v.lies(), 'ok'); assert.equal(await v.lies(), 'kann mehr viele online ping'); return v; }

test('zeigt jedem nur, was er sehen darf', async () => {
  const a = await rein(A), b = await rein(B);
  a.sende('an galaxie 2 engel 1 fuchs 0'); a.sende(`sehe ${B}`); await b.nichts(); // b sieht a noch nicht
  b.sende(`sehe ${A}*`);
  assert.equal(await b.lies(), `von ${A} galaxie - - - 0`); assert.equal(await a.lies(), `von ${B} - - - - 0`);
  a.sende(`sehe ${B}*`); assert.equal(await b.lies(), `von ${A} galaxie engel - - 0`); await a.nichts();
  a.sende('an - 2 engel 0 fuchs 2'); assert.equal(await b.lies(), `von ${A} - - fuchs - 0`);
  a.sende('emote Winken'); assert.match(await b.lies(), new RegExp(`^von ${A} - - fuchs Winken 0\\.\\d$`));
  const c = await rein(C); c.sende(`sehe ${A} ${B}`); await c.nichts(); await a.nichts(); // c wird von keinem gesehen und erfährt nichts
  a.sende('sehe'); assert.equal(await b.lies(), `weg ${A}`); assert.equal(await a.lies(), `weg ${B}`);
  a.sende(`sehe ${B}`); await a.lies(); await b.lies(); a.ws.close(); assert.equal(await b.lies(), `weg ${A}`);
  b.ws.close(); c.ws.close();
});

test('Kopf und Rücken: nur an Clients, die es kennen, und nur, was sie sehen dürfen', async () => {
  const a = await rein(A), b = await rein(B), alt = await rein(C); // alt: ein Client bis 1.10, er schickt nie „mehr“
  a.sende('an eis 2 - 2 - 2'); a.sende('mehr krone 2 katana 1'); a.sende(`sehe ${B} ${C}`); b.sende('mehr - 2 - 2'); b.sende(`sehe ${A}`); alt.sende('an - 2 papier 2 - 2'); alt.sende(`sehe ${A}`);
  assert.equal(await b.lies(), `von ${A} eis - - - 0`); assert.equal(await b.lies(), `auch ${A} krone -`); await b.nichts();
  assert.equal(await alt.lies(), `von ${A} eis - - - 0`); await alt.nichts();
  assert.deepEqual([await a.lies(), await a.lies()], [`von ${B} - - - - 0`, `von ${C} - papier - - 0`]); await a.nichts(); // b trägt dort nichts, das muss niemand sagen
  a.sende(`sehe ${B}* ${C}`); assert.equal(await b.lies(), `von ${A} eis - - - 0`); assert.equal(await b.lies(), `auch ${A} krone katana`);
  a.sende(`sehe ${B} ${C}`); await b.lies(); assert.equal(await b.lies(), `auch ${A} krone -`); // kein Freund mehr
  a.sende('mehr - 2 - 2'); assert.equal(await b.lies(), `auch ${A} - -`); await alt.nichts();
  a.sende('emote Winken'); assert.match(await b.lies(), /^von /); await b.nichts(); await alt.lies();
  a.sende('mehr - 2 gitarre 0'); assert.equal(await b.lies(), `auch ${A} - -`);
  a.sende('mehr hutmitbart 2 gitarre 2'); assert.equal(await b.lies(), `auch ${A} hutmitbart gitarre`);
  alt.sende('mehr - 2 - 2'); assert.equal(await alt.lies(), `auch ${A} hutmitbart gitarre`); await a.nichts(); // erst jetzt dazugekommen: erfährt den Stand
  b.sende('sehe'); assert.equal(await a.lies(), `weg ${B}`); await b.lies(); b.sende(`sehe ${A}`); assert.match(await b.lies(), /^von /); assert.equal(await b.lies(), `auch ${A} hutmitbart gitarre`);
  a.ws.close(); b.ws.close(); alt.ws.close();
});

test('später dazu: das laufende Emote mit seiner Zeit', async () => {
  const a = await rein(A), b = await rein(B);
  a.sende('emote Tanzen'); a.sende(`sehe ${B}`); await new Promise(r => setTimeout(r, 1100)); b.sende(`sehe ${A}`);
  const t = (await b.lies()).split(' '); assert.equal(t[5], 'Tanzen'); assert(+t[6] >= 1 && +t[6] < 3, t[6]);
  a.ws.close(); b.ws.close();
});

test('falsche Ausweise kommen nicht rein', async () => {
  const fremd = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
  for (const [was, o] of Object.entries({ 'nicht von Mojang': { mojang: fremd.privateKey }, 'andere UUID': { als: B }, 'abgelaufen': { bis: Date.now() - 1000 }, 'fremder Schlüssel': { mit: fremd.privateKey }, 'alte Zufallszahl': { frage: 'AAAA' }, 'für einen anderen Vermittler': { host: 'boese.example' } })) {
    const v = await offen(); v.sende(ausweis(A, o.frage ?? v.frage, o.host ?? new URL(url).host, o)); assert.equal(await v.zu, 4003, was);
  }
  for (const t of ['ich', 'ich a b c d e', `sehe ${A}`, 'ich ' + 'x'.repeat(5000)]) { const v = await offen(); v.sende(t); assert([4003, 4008].includes(await v.zu), t.slice(0, 20)); }
});

test('dasselbe Konto zweimal: das neue gilt', async () => { const a = await rein(A), b = await rein(A); assert.equal(await a.zu, 4001); await b.nichts(); b.ws.close(); });

test('Unsinn und Fluten trennen', async () => {
  for (const t of ['an a b', 'an galaxie 3 - 0 - 0', 'an - 2 - 2 - 2 - 2 - 2', 'mehr krone 2', 'mehr <b> 2 - 2', 'mehr - 3 - 0', 'emote <b>', 'sehe xyz', 'sehe ' + Array(41).fill(A).join(' '), 'hallo']) { const a = await rein(A); a.sende(t); assert.equal(await a.zu, 4000, t.slice(0, 30)); }
  const a = await rein(A); for (let i = 0; i < 60; i++) a.sende('emote -'); assert.equal(await a.zu, 4008);
});

test('40 Spieler passen in den Anhang', async () => { const a = await rein(A); a.sende('sehe ' + Array.from({ length: 40 }, () => crypto.randomBytes(16).toString('hex') + '*').join(' ')); a.sende('an kirschbluete 2 schmetterling 2 pinguin 2'); a.sende('mehr abcdefghijklmnopqrst 2 abcdefghijklmnopqrst 2'); a.sende('emote Hampelmann'); await a.nichts(); assert.equal(a.ws.readyState, 1); a.ws.close(); });

test('Tab-Liste: wer Flint hat, erfahren nur zwei, die sich gegenseitig darin haben', async () => {
  const k = x => x.slice(0, 10), a = await rein(A), b = await rein(B), c = await rein(C);
  a.sende('liste ' + k(A) + k(B) + k(C)); await a.nichts(); // die anderen haben noch nichts gesagt
  b.sende('liste ' + k(A) + k(B)); assert.equal(await b.lies(), 'mit ' + k(A)); assert.equal(await a.lies(), 'mit ' + k(B)); await c.nichts();
  c.sende('liste ' + k(A) + k(B)); assert.equal(await c.lies(), 'mit ' + k(A)); assert.equal(await a.lies(), 'mit ' + k(C)); await b.nichts();
  b.sende('liste ' + k(B) + k(C)); assert.deepEqual([await b.lies(), await b.lies()], ['mit ' + k(C), 'ohne ' + k(A)]); assert.equal(await a.lies(), 'ohne ' + k(B)); assert.equal(await c.lies(), 'mit ' + k(B));
  c.ws.close(); assert.equal(await a.lies(), 'ohne ' + k(C)); assert.equal(await b.lies(), 'ohne ' + k(C));
  { const v = await rein(C); v.sende('sehe ' + 'a'.repeat(4001)); assert.equal(await v.zu, 4008); const w = await rein(C); w.sende('liste ' + 'a'.repeat(10010)); assert.equal(await w.zu, 4008); }
  for (const t of ['liste abc', 'liste', 'liste ' + 'a'.repeat(9999), 'liste ' + 'X'.repeat(10)]) { const v = await rein(C); v.sende(t); assert.equal(await v.zu, 4000, t.slice(0, 20)); }
  const voll = crypto.randomBytes(5000).toString('hex'); a.sende('an abcdefghijklmnopqrst 2 abcdefghijklmnopqrst 2 abcdefghijklmnopqrst 2'); a.sende('mehr abcdefghijklmnopqrst 2 abcdefghijklmnopqrst 2'); a.sende('liste ' + voll); a.sende('sehe ' + Array.from({ length: 40 }, () => crypto.randomBytes(16).toString('hex') + '*').join(' ')); await a.nichts(); assert.equal(a.ws.readyState, 1);
  a.ws.close(); b.ws.close();
});

test('Startseite', async () => { const t = await (await fetch(url)).text(); assert.match(t, /läuft/); assert.equal((await fetch(url + '/x')).status, 404); });

async function schau(id) { const v = await offen(); v.sende(ausweis(id, v.frage, new URL(url).host, { wort: 'schau' })); assert.equal(await v.lies(), 'ok'); return v; }

test('Freunde online: nur wer den Fragenden eingetragen hat, und das Spiel bleibt verbunden', async () => {
  const a = await rein(A), b = await rein(B), s = await schau(B);
  s.sende(`wo ${A} ${C}`); assert.equal(await s.lies(), 'ende');
  a.sende(`online 1.21.11 germanpvp.de ${C}`); await a.nichts(); s.sende(`wo ${A}`); assert.equal(await s.lies(), 'ende'); // B steht nicht auf der Liste
  a.sende(`online 1.21.11 germanpvp.de ${C} ${B}`); await a.nichts(); s.sende(`wo ${A} ${A} ${B}`); assert.equal(await s.lies(), `da ${A} 1.21.11 germanpvp.de`); assert.equal(await s.lies(), 'ende');
  a.sende(`online 26.4.1 - ${B}`); await a.nichts(); s.sende(`wo ${A}`); assert.equal(await s.lies(), `da ${A} 26.4.1 -`); await s.lies();
  a.sende('online'); await a.nichts(); s.sende(`wo ${A}`); assert.equal(await s.lies(), 'ende');
  await b.nichts(); b.sende('sehe'); await b.nichts(); // das Spiel von B merkt von der Nachfrage nichts
  a.sende(`online 1.21.11 x.de ${B}`); await a.nichts(); a.ws.close(); await new Promise(r => setTimeout(r, 200)); s.sende(`wo ${A}`); assert.equal(await s.lies(), 'ende');
  s.sende(`sehe ${A}`); assert.equal(await s.zu, 4000);
  for (const z of ['online 1.21.11', 'online 1.21 a/b ' + A, 'online 1.21 x.de kaputt', 'wo ' + A, 'online 1.21 x.de ' + Array(51).fill(A).join(' ')]) { const v = await rein(C); v.sende(z); assert.equal(await v.zu, 4000, z); }
  const f = await offen(); f.sende(ausweis(A, f.frage, new URL(url).host, { wort: 'schau', als: B })); assert.equal(await f.zu, 4003);
  b.ws.close();
});

test('Ping: nur an Genannte, die sich gegenseitig in der Tab-Liste haben', async () => {
  const a = await rein(A), b = await rein(B), c = await rein(C), k = x => x.slice(0, 10);
  a.sende(`ping 1 64 -3 overworld ${B}`); await b.nichts();
  a.sende('liste ' + k(A) + k(B) + k(C)); b.sende('liste ' + k(A) + k(B)); await a.lies(); await b.lies();
  a.sende(`ping 1.5 64 -3.5 overworld ${B} ${C}`); assert.equal(await b.lies(), `ping ${A} 1.5 64 -3.5 overworld`); await c.nichts(); await a.nichts();
  a.sende(`ping 1 NaN 3 overworld ${B}`); assert.equal(await a.zu, 4000); b.ws.close(); c.ws.close();
});

test('Umhänge zum Freischalten trägt nur, wer dabei ist', async () => {
  const a = await rein(A), b = await rein(B); a.sende('an meister 2 - 2 - 2'); b.sende('an meister 2 engel 2 - 2'); a.sende(`sehe ${B}`); b.sende(`sehe ${A}`);
  assert.equal(await b.lies(), `von ${A} meister - - - 0`); assert.equal(await a.lies(), `von ${B} - engel - - 0`);
  a.sende('an legende 2 - 2 - 2'); assert.equal(await b.lies(), `von ${A} - - - - 0`); a.sende('an eis 2 - 2 - 2'); assert.equal(await b.lies(), `von ${A} eis - - - 0`);
  const l = (await (await fetch(url + '/freigaben')).text()).split('\n'); assert(l.includes('meister ' + A), l.join('|')); // die anderen kommen aus der echten Liste
  for (const k of ['legende', 'team']) assert(l.some(z => new RegExp(`^${k}( [0-9a-f]{32})*$`).test(z)), 'Tippfehler in freigaben.json: ' + l.join('|'));
  a.ws.close(); b.ws.close();
});

test('alles auf einmal passt in den Anhang: volle Tab-Liste, 40 Spieler und 50 Freunde', async () => {
  const a = await rein(A), b = await rein(B), s = await schau(C), h = n => n.toString(16).padStart(32, '7');
  a.sende('liste ' + Array.from({ length: 1000 }, (_, i) => (i + 1e9).toString(16).padStart(10, '0')).join('')); a.sende('sehe ' + Array.from({ length: 39 }, (_, i) => h(i) + '*').join(' ') + ' ' + B + '*');
  a.sende('an regenbogen 2 zwanzigbuchstabenxyz 2 zwanzigbuchstabenxyz 2'); a.sende('mehr zwanzigbuchstabenxyz 2 zwanzigbuchstabenxyz 2'); a.sende('emote Ringelreihen');
  a.sende(`online 1.21.11 ${'a'.repeat(97)}.de ` + [...Array.from({ length: 49 }, (_, i) => h(i)), C].join(' ')); await a.nichts();
  s.sende('wo ' + A); assert.equal(await s.lies(), `da ${A} 1.21.11 ${'a'.repeat(97)}.de`); assert.equal(await s.lies(), 'ende'); a.ws.close(); b.ws.close(); s.ws.close();
});
