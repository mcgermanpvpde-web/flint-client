import { createHash } from 'node:crypto';
import { dienst, flint } from '../dev/konto.mjs'; import { spawn, execFileSync } from 'node:child_process'; import { readFileSync, mkdirSync, copyFileSync, existsSync } from 'node:fs';
const exe = 'dist/FlintClient.exe', D = process.env.RUNNER_TEMP + '\\flint', T = 'http://textures.minecraft.net/texture/';
const s = { bilder: { a: readFileSync('probe/a.png'), c: readFileSync('probe/c.png') }, kleider: { skins: [{ id: '1', state: 'ACTIVE', url: T + 'a', variant: 'CLASSIC' }], capes: [{ id: 'k1', state: 'INACTIVE', url: T + 'c', alias: 'Probe' }] } };
import { starte, zertifikat, ausweis } from '../vermittler/test/hilfe.mjs';
const ID = '0123456789abcdef0123456789abcdef', B = 'b'.repeat(32), M = 'c'.repeat(32), TO = 'd'.repeat(32);
const v = await starte(25990, { meister: { Ich: ID } }), ze = zertifikat(ID, { bis: 1893456000123 }), pem = (art, b) => `-----BEGIN RSA ${art} KEY-----\n${b.match(/.{1,76}/g).join('\n')}\n-----END RSA ${art} KEY-----\n`;
s.ausweis = { keyPair: { privateKey: pem('PRIVATE', ze.privat), publicKey: pem('PUBLIC', ze.key) }, publicKeySignature: 'alt', publicKeySignatureV2: ze.sig, expiresAt: '2030-01-01T00:00:00.123987654Z', refreshedAfter: '2029-12-31T00:00:00Z' };
for (const [id, was] of [[B, 'online 1.21.11 germanpvp.de '], [M, 'online 1.20.1 abc.de.e4mc.link '], [TO, 'online 26.4.1 - ']]) { const ws = new WebSocket('ws://127.0.0.1:25990/v1'); ws.onmessage = e => { if (e.data.startsWith('frage ')) ws.send(ausweis(id, e.data.slice(6), '127.0.0.1:25990')); if (e.data == 'ok') ws.send(was + ID); }; ws.onclose = e => console.log('Freund zu', e.code); }
const { merk, url, srv } = await dienst(s);
s.id = 'e'.repeat(32); s.name = 'ZweitKonto'; console.log((await flint(exe, ['--anmeldung', url, '--konto', '--data', D])).map(x => x.slice(0, 3)));
mkdirSync(D + '\\konten', { recursive: true }); (await import('node:fs')).renameSync(D + '\\konto.key', D + '\\konten\\' + s.id + '.key'); delete s.id; delete s.name;
console.log((await flint(exe, ['--anmeldung', url, '--konto', '--data', D])).map(x => x.slice(0, 3)));
const z = n => { const r = []; do { r.push(n & 127 | (n > 127 ? 128 : 0)); n >>>= 7; } while (n); return Buffer.from(r); };
import('node:net').then(n => n.createServer(c => { let eins = true; c.on('error', () => {}); c.on('data', d => { if (!eins) return c.write(d); eins = false; const j = Buffer.from('{"version":{"name":"Probe 1.21"},"players":{"online":12,"max":100}}'), i = Buffer.concat([Buffer.from([0]), z(j.length), j]); c.write(Buffer.concat([z(i.length), i])); }); }).listen(25999, '127.0.0.1'));
mkdirSync(D + '\\skins', { recursive: true }); copyFileSync('probe/b.png', D + '\\skins\\' + createHash('sha256').update(readFileSync('probe/b.png')).digest('hex').slice(0, 16) + '-schmal.png'); mkdirSync('bilder', { recursive: true });
let c; import { writeFileSync, rmSync } from 'node:fs';
const I = D + '\\instances\\alt'; mkdirSync(I + '\\mods', { recursive: true });
writeFileSync(I + '\\flint-mods.json', JSON.stringify([{ Source: 0, Project: 'AANobbMI', Id: 'OihdIimA', File: 'sodium-fabric-0.5.13+mc1.20.1.jar', Url: 'https://cdn.modrinth.com/data/AANobbMI/versions/OihdIimA/sodium-fabric-0.5.13%2Bmc1.20.1.jar', Sha1: 'bcdbf37d9494e405cba210d7a80ed58e756297b5', Preset: false }, { Source: 2, Project: 'nrc-mini', Id: '1', File: 'nrc-mini-1.jar', Url: null, Sha1: '', Preset: true }])); writeFileSync(I + '\\mods\\nrc-mini-1.jar', 'x'); writeFileSync(I + '\\mods\\eigener.jar', 'x');
for (const d of ['saves\\Testwelt', 'backups', 'config']) mkdirSync(I + '\\' + d, { recursive: true }); writeFileSync(I + '\\saves\\Testwelt\\level.dat', 'neu');
writeFileSync(D + '\\_w.txt', 'alt'); execFileSync('pwsh', ['-c', `New-Item -Force -ItemType Directory '${D}\\_z' | Out-Null; New-Item -Force -ItemType Directory '${D}\\_z\\Testwelt' | Out-Null; Set-Content '${D}\\_z\\Testwelt\\level.dat' alt; Compress-Archive '${D}\\_z\\*' '${I}\\backups\\2026-12-30_18-05-00_Testwelt-Flint-1.20.1.zip'`]);
writeFileSync(D + '\\teilen.txt', `freunde=Ben,Mia,Tom\nzeigen=an\nfreundeids=Ben:${B},Mia:${M},Tom:${TO}\n`); writeFileSync(D + '\\kosmetik.txt', 'umhang=meister\n'); writeFileSync(D + '\\gesehen.txt', '2.4.0'); writeFileSync(D + '\\discord.txt', 'an');
writeFileSync(I + '\\flint-profil.json', JSON.stringify({ name: 'Alt', version: '1.20.1', loader: 'Fabric' }));
for (const id of ['de']) {
  writeFileSync(D + '\\sprache.txt', id); if (id == 'en') writeFileSync(D + '\\en', '');
  c = spawn(exe, ['--anmeldung', url, '--data', D, '--vermittler', 'ws://127.0.0.1:25990'], { stdio: 'inherit' });
  await new Promise(r => spawn('pwsh', ['-File', 'probe/klick.ps1', D], { stdio: 'inherit' }).on('exit', r));
  c.kill(); await new Promise(r => setTimeout(r, 2000));
}
console.log(merk.anfragen.slice(-12), JSON.stringify(s.kleider)); for (const f of ['kosmetik.txt', 'teilen.txt', 'freigaben.txt', 'skin-0123456789abcdef0123456789abcdef.png', 'skin-schmal']) console.log(f, existsSync(D + '\\' + f) && (f.endsWith('txt') ? readFileSync(D + '\\' + f, 'utf8') : 'da'));
c.kill(); srv.close(); await v.ende(); setTimeout(() => process.exit(0), 1000);
