// Prüft die Anmeldung mit einem nachgebauten Microsoft, Xbox und Mojang. Braucht einen eigenen Bau (Fassung 0.0.0), nur der kennt --anmeldung.
// node dev/konto.mjs <FlintClient.exe> <Wegwerf-Ordner>
import http from 'node:http'; import assert from 'node:assert'; import crypto from 'node:crypto'; import { spawn } from 'node:child_process'; import { rmSync, readFileSync, writeFileSync, existsSync } from 'node:fs'; import { zertifikat } from '../vermittler/test/hilfe.mjs';
export const ID = '0123456789abcdef0123456789abcdef', NAME = 'FlintTest';
/** Der falsche Dienst. s steuert ihn: xerr, stand403, besitz, profil, gilt, aus, abgelaufen, abbruch. kleider: { skins, capes } wie bei Mojang, bilder: Name -> PNG. */
export async function dienst(s) {
  const merk = { anfragen: [], nr: 0 };
  const srv = http.createServer(async (q, a) => {
    const teile = []; for await (const t of q) teile.push(t); const roh = Buffer.concat(teile), b = roh.toString();
    const u = new URL(q.url, 'http://x'), [, host, ...rest] = u.pathname.split('/'), weg = rest.join('/'), json = (o, st = 200) => { a.writeHead(st, { 'content-type': 'application/json' }); a.end(JSON.stringify(o)); };
    merk.anfragen.push(`${host}/${weg}`);
    if (s.aus) return json({}, 503);
    if (host == 'login.microsoftonline.com' && weg == 'consumers/oauth2/v2.0/authorize') {
      merk.frage = Object.fromEntries(u.searchParams); const ziel = merk.frage.redirect_uri;
      if (s.stör) { assert.equal((await fetch(ziel + '/favicon.ico')).status, 404); assert.equal((await fetch(ziel + '/?code=fremd&state=falsch')).status, 404); }
      a.writeHead(302, { location: `${ziel}/?${s.abbruch ? 'error=access_denied' : 'code=C.1*!'}&state=${merk.frage.state}` }); return a.end();
    }
    if (host == 'login.microsoftonline.com' && weg == 'consumers/oauth2/v2.0/token') {
      const f = Object.fromEntries(new URLSearchParams(b)); assert.equal(f.client_id, 'test'); assert.equal(f.scope, 'XboxLive.signin offline_access'); assert(!f.client_secret);
      if (s.abgelaufen) return json({ error: 'invalid_grant' }, 400);
      if (f.grant_type == 'authorization_code') { assert.equal(f.code, 'C.1*!'); assert.equal(f.redirect_uri, merk.frage.redirect_uri); assert.equal(crypto.createHash('sha256').update(f.code_verifier).digest('base64url'), merk.frage.code_challenge); }
      else { assert.equal(f.grant_type, 'refresh_token'); assert.equal(f.refresh_token, 'refresh' + merk.nr, 'immer der neueste'); }
      return json({ access_token: 'ms', refresh_token: 'refresh' + ++merk.nr, expires_in: 3600 });
    }
    if (host == 'textures.minecraft.net') { a.writeHead(s.bilder?.[rest.at(-1)] ? 200 : 404); return a.end(s.bilder?.[rest.at(-1)]); }
    if (b) assert.equal(+q.headers['content-length'], roh.length); // nicht jeder Server nimmt Anfragen ohne Länge
    const j = b && weg != 'minecraft/profile/skins' && JSON.parse(b), xbl = t => ({ Token: t, DisplayClaims: { xui: [{ uhs: 'wer' }] } });
    if (host == 'user.auth.xboxlive.com') { assert.deepEqual(j, { Properties: { AuthMethod: 'RPS', SiteName: 'user.auth.xboxlive.com', RpsTicket: 'd=ms' }, RelyingParty: 'http://auth.xboxlive.com', TokenType: 'JWT' }); return json(xbl('xbox')); }
    if (host == 'xsts.auth.xboxlive.com') { assert.deepEqual(j, { Properties: { SandboxId: 'RETAIL', UserTokens: ['xbox'] }, RelyingParty: 'rp://api.minecraftservices.com/', TokenType: 'JWT' }); return s.xerr ? json({ XErr: s.xerr }, 401) : json(xbl('xsts')); }
    assert.equal(host, 'api.minecraftservices.com');
    if (weg == 'authentication/login_with_xbox') { assert.deepEqual(j, { identityToken: 'XBL3.0 x=wer;xsts' }); return s.stand403 ? json({ errorMessage: 'Invalid app registration' }, 403) : json({ access_token: 'spiel' + merk.nr, expires_in: s.gilt ?? 86400 }); }
    assert.equal(q.headers.authorization, 'Bearer spiel' + merk.nr);
    if (weg == 'player/certificates') { assert.equal(q.method, 'POST'); assert.equal(q.headers['content-length'], '0'); return s.ausweis ? json(s.ausweis) : json({}, 404); }
    if (weg == 'entitlements/mcstore') return json({ items: (s.besitz ?? ['product_minecraft', 'game_minecraft']).map(name => ({ name })) });
    if (weg == 'minecraft/profile') return s.profil === false ? json({ error: 'NOT_FOUND' }, 404) : json({ id: s.id ?? ID, name: s.name ?? NAME, ...s.kleider });
    if (weg == 'minecraft/profile/skins') { // ein Formular mit Armbreite und Bild, so will es Mojang
      const grenze = '--' + q.headers['content-type'].match(/^multipart\/form-data; boundary="?([^"]+)"?$/)[1], felder = Object.fromEntries(roh.toString('latin1').split(grenze).slice(1, -1).map(f => { const i = f.indexOf('\r\n\r\n'); return [f.slice(0, i).match(/ name="(\w+)"/)[1], f.slice(i + 4, -2)]; }));
      assert.equal(q.method, 'POST'); assert(['slim', 'classic'].includes(felder.variant)); const png = Buffer.from(felder.file, 'latin1'); assert.equal(png.readUInt32BE(16), 64, 'Breite im PNG');
      const name = 'neu' + merk.anfragen.length; (s.bilder ??= {})[name] = png; s.kleider.skins = [{ id: name, state: 'ACTIVE', url: 'http://textures.minecraft.net/texture/' + name, variant: felder.variant.toUpperCase() }];
      return json({ id: ID, name: NAME, ...s.kleider });
    }
    if (weg == 'minecraft/profile/capes/active') {
      assert(q.method == 'DELETE' && !b || q.method == 'PUT' && s.kleider.capes.some(c => c.id == j.capeId));
      for (const c of s.kleider.capes) c.state = c.id == j?.capeId ? 'ACTIVE' : 'INACTIVE';
      return json({ id: ID, name: NAME, ...s.kleider });
    }
    json({}, 404);
  }).listen(0, '127.0.0.1'); await new Promise(r => srv.on('listening', r));
  return { srv, merk, url: `http://127.0.0.1:${srv.address().port}` };
}
/** Startet Flint und spielt den Browser. Liefert die Ausgabe ohne die Browserzeile. */
export const flint = (exe, args, env = {}) => new Promise((r, x) => {
  let o = ''; const c = spawn(exe, args, { env: { ...process.env, ...env } }), uhr = setTimeout(() => { c.kill(); x(new Error('hängt: ' + o)); }, args.includes('--start') ? 300000 : 60000); // beim ersten Start lädt Flint alles
  c.stdout.on('data', d => { o += d; const m = String(d).match(/BROWSER\t(\S+)/); if (m) fetch(m[1]).then(a => a.text()).then(t => assert.match(t, /schließen/)).catch(x); });
  c.on('exit', () => setTimeout(() => { clearTimeout(uhr); r(o.trim().split(/\r?\n/).filter(z => !z.startsWith('BROWSER')).map(z => z.split('\t'))); }, 50));
});

if (process.argv[1].endsWith('konto.mjs')) {
  const [exe, ordner] = process.argv.slice(2), s = {}, { srv, merk, url } = await dienst(s), key = ordner + '/konto.key';
  const lauf = async () => { merk.anfragen.length = 0; const [z] = await flint(exe, ['--anmeldung', url, '--konto', '--data', ordner]); console.log('  ' + z.join(' | ')); return z; };
  const setze = o => { for (const k in s) delete s[k]; Object.assign(s, o); }, neu = () => rmSync(ordner, { recursive: true, force: true });
  console.log('anmelden, auch wenn fremde Anfragen dazwischenkommen'); neu(); setze({ stör: true });
  assert.deepEqual(await lauf(), ['KONTO', ID, NAME, 'spiel1']); assert.equal(merk.frage.code_challenge_method, 'S256'); assert.match(merk.frage.redirect_uri, /^http:\/\/localhost:\d+$/);
  for (const w of ['spiel1', 'refresh1', NAME]) assert(!readFileSync(key).includes(w), 'verschlüsselt');
  console.log('gemerkt, ohne eine einzige Anfrage'); assert.equal((await lauf())[3], 'spiel1'); assert.equal(merk.anfragen.length, 0);
  console.log('läuft bald ab: neuer Schlüssel, dann Störung, dann abgelaufen'); neu(); setze({ gilt: 3600 }); merk.nr = 0;
  assert.equal((await lauf())[3], 'spiel2'); assert.equal((await lauf())[3], 'spiel3'); s.aus = true; assert.equal((await lauf())[3], 'spiel3'); assert(existsSync(key));
  s.aus = false; s.abgelaufen = true; assert.match((await lauf())[1], /abgelaufen/); assert(!existsSync(key));
  console.log('Fehler, nichts wird gespeichert');
  for (const [o, wort] of [[{ abbruch: true }, /abgebrochen/], [{ xerr: 2148916233 }, /Xbox-Profil/], [{ xerr: 2148916238 }, /unter 18/], [{ xerr: 5 }, /\(5\)/], [{ stand403: true }, /freigeschaltet/], [{ besitz: [] }, /kein Minecraft: Java/], [{ besitz: ['product_minecraft_bedrock', 'game_minecraft_bedrock', 'product_dungeons'] }, /kein Minecraft: Java/], [{ profil: false }, /Minecraft-Namen/], [{ aus: true }, /503/]]) {
    neu(); setze(o); if (o.aus) { setze({ xerr: 0 }); const alt = merk.anfragen.push; merk.anfragen.push = function (z) { if (z.endsWith('/token')) s.aus = true; return alt.call(this, z); }; }
    const z = await lauf(); assert.equal(z[0], 'FEHLER'); assert.match(z[1], wort); assert(!existsSync(key));
  }
  neu(); setze({ besitz: ['product_game_pass_pc'] }); merk.anfragen.push = Array.prototype.push; assert.equal((await lauf())[0], 'KONTO', 'Game Pass');
  console.log('Ausweis für den Vermittler, so wie Mojang ihn liefert'); neu(); setze({}); const id = '0123456789abcdef0123456789abcdef', z = zertifikat(id, { bis: 1893456000123 }), pem = (art, b) => `-----BEGIN RSA ${art} KEY-----\n${b.match(/.{1,76}/g).join('\n')}\n-----END RSA ${art} KEY-----\n`;
  s.ausweis = { keyPair: { privateKey: pem('PRIVATE', z.privat), publicKey: pem('PUBLIC', z.key) }, publicKeySignature: 'alt', publicKeySignatureV2: z.sig, expiresAt: '2030-01-01T00:00:00.123987654Z', refreshedAfter: '2029-12-31T00:00:00Z' };
  const mit = async () => (await flint(exe, ['--anmeldung', url, '--konto', '--data', ordner, '--vermittler', 'wss://test']))[1];
  assert.deepEqual(await mit(), ['AUSWEIS', ['wss://test', id, z.bis, z.key, z.privat, z.sig].join('|')]);
  writeFileSync(ordner + '/teilen.txt', 'netz=aus\n'); assert.equal((await mit())[1] ?? '', '', 'abgeschaltet'); rmSync(ordner + '/teilen.txt'); delete s.ausweis; assert.equal((await mit())[1] ?? '', '', 'Mojang liefert nichts');
  neu(); console.log('ALLES OK'); srv.close();
}
