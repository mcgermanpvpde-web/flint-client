import { createHash } from 'node:crypto';
import { dienst, flint } from '../dev/konto.mjs'; import { spawn, execFileSync } from 'node:child_process'; import { readFileSync, mkdirSync, copyFileSync, existsSync } from 'node:fs';
const exe = 'dist/FlintClient.exe', D = process.env.RUNNER_TEMP + '\\flint', T = 'http://textures.minecraft.net/texture/';
const s = { bilder: { a: readFileSync('probe/a.png'), c: readFileSync('probe/c.png') }, kleider: { skins: [{ id: '1', state: 'ACTIVE', url: T + 'a', variant: 'CLASSIC' }], capes: [{ id: 'k1', state: 'INACTIVE', url: T + 'c', alias: 'Probe' }] } };
const { merk, url, srv } = await dienst(s);
console.log(await flint(exe, ['--anmeldung', url, '--konto', '--data', D]));
const z = n => { const r = []; do { r.push(n & 127 | (n > 127 ? 128 : 0)); n >>>= 7; } while (n); return Buffer.from(r); };
import('node:net').then(n => n.createServer(c => { let eins = true; c.on('error', () => {}); c.on('data', d => { if (!eins) return c.write(d); eins = false; const j = Buffer.from('{"version":{"name":"Probe 1.21"},"players":{"online":12,"max":100}}'), i = Buffer.concat([Buffer.from([0]), z(j.length), j]); c.write(Buffer.concat([z(i.length), i])); }); }).listen(25999, '127.0.0.1'));
mkdirSync(D + '\\skins', { recursive: true }); copyFileSync('probe/b.png', D + '\\skins\\' + createHash('sha256').update(readFileSync('probe/b.png')).digest('hex').slice(0, 16) + '-schmal.png'); mkdirSync('bilder', { recursive: true });
let c; import { writeFileSync, rmSync } from 'node:fs';
const I = D + '\\instances\\alt'; mkdirSync(I + '\\mods', { recursive: true });
writeFileSync(I + '\\flint-mods.json', JSON.stringify([{ Source: 2, Project: 'nrc-mini', Id: '1', File: 'nrc-mini-1.jar', Url: null, Sha1: '', Preset: true }])); writeFileSync(I + '\\mods\\nrc-mini-1.jar', 'x'); writeFileSync(I + '\\mods\\eigener.jar', 'x');
writeFileSync(I + '\\flint-profil.json', JSON.stringify({ name: 'Alt', version: '1.20.1', loader: 'Fabric' }));
for (const id of ['de']) {
  writeFileSync(D + '\\sprache.txt', id); if (id == 'en') writeFileSync(D + '\\en', '');
  c = spawn(exe, ['--anmeldung', url, '--data', D, '--vermittler', 'wss://test'], { stdio: 'inherit' });
  await new Promise(r => spawn('pwsh', ['-File', 'probe/klick.ps1', D], { stdio: 'inherit' }).on('exit', r));
  c.kill(); await new Promise(r => setTimeout(r, 2000));
}
console.log(merk.anfragen.slice(-12), JSON.stringify(s.kleider)); for (const f of ['kosmetik.txt', 'teilen.txt', 'skin-0123456789abcdef0123456789abcdef.png', 'skin-schmal']) console.log(f, existsSync(D + '\\' + f) && (f.endsWith('txt') ? readFileSync(D + '\\' + f, 'utf8') : 'da'));
c.kill(); srv.close(); setTimeout(() => process.exit(0), 1000);
