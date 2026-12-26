// Prüft das Selbst-Update mit einem nachgebauten GitHub. Beide exe-Dateien vorher mit dotnet publish -p:Version=1.0.0 und 1.0.1 bauen.
// node dev/update.mjs <alt.exe> <neu.exe> <Wegwerf-Ordner>
import http from 'node:http'; import assert from 'node:assert'; import crypto from 'node:crypto'; import { spawn } from 'node:child_process'; import { rmSync, mkdirSync, copyFileSync, readFileSync, writeFileSync, readdirSync, existsSync } from 'node:fs';
const [alt, neu, ordner] = process.argv.slice(2), sha = b => crypto.createHash('sha256').update(b).digest('hex');
const A = readFileSync(alt), N = readFileSync(neu), exe = ordner + '/Flint Client (1).exe'; let stand, geladen = 0;
const srv = http.createServer((q, a) => {
  if (q.url == '/exe') { geladen++; return stand.abbruch ? (a.writeHead(200, { 'content-length': stand.datei.length }), a.write(stand.datei.subarray(0, 1e6), () => a.destroy())) : a.end(stand.datei); }
  if (!stand) { a.statusCode = 404; return a.end('{}'); }
  a.end(JSON.stringify({ tag_name: stand.tag, assets: [{ name: 'FlintClient.exe', digest: 'sha256:' + stand.sha, browser_download_url: `http://127.0.0.1:${srv.address().port}/exe` }] }));
}).listen(0, '127.0.0.1'); await new Promise(r => srv.on('listening', r));
const run = (url = `http://127.0.0.1:${srv.address().port}/`) => new Promise(r => { let o = ''; const c = spawn(exe, ['--update', url, '--data', ordner + '/daten']); c.stdout.on('data', d => o += d); c.on('close', () => { console.log('  ' + o.trim()); r(o.trim().split('\t')); }); });
const frisch = () => { rmSync(ordner, { recursive: true, force: true }); mkdirSync(ordner, { recursive: true }); copyFileSync(alt, exe); geladen = 0; };
const ist = b => sha(readFileSync(exe)) == sha(b), dateien = () => readdirSync(ordner).filter(f => f != 'daten').sort();
const gut = { tag: 'v1.0.1', datei: N, sha: sha(N) };

console.log('neue Fassung'); frisch(); stand = gut;
assert.deepEqual(await run(), ['1.0.0', '1.0.1']); assert(ist(N)); assert.deepEqual(dateien(), ['Flint Client (1).exe', 'Flint Client (1).exe.alt']);
assert.deepEqual(await run(), ['1.0.1']); assert.deepEqual(dateien(), ['Flint Client (1).exe'], 'die alte ist weg'); assert.equal(geladen, 1);
console.log('gleiche oder ältere Fassung, noch keine, kein Internet'); frisch();
for (const s of [{ ...gut, tag: 'v1.0.0' }, { ...gut, tag: 'v0.9.9' }]) { stand = s; assert.deepEqual(await run(), ['1.0.0']); }
stand = null; assert.equal((await run())[1], 'FEHLER'); assert.equal((await run('http://127.0.0.1:9/'))[1], 'FEHLER'); assert(ist(A)); assert.equal(geladen, 0);
console.log('falsche Prüfsumme, dann abgebrochen, dann gut'); frisch(); stand = { ...gut, sha: '0'.repeat(64) }; assert.equal((await run())[1], 'FEHLER'); assert(ist(A));
frisch(); stand = { ...gut, abbruch: true }; assert.equal((await run())[1], 'FEHLER'); assert(ist(A)); stand = gut; await run(); assert(ist(N));
console.log('Datei startet nicht'); frisch(); const müll = Buffer.from('MZ kaputt'); stand = { tag: 'v1.0.1', datei: müll, sha: sha(müll) }; assert.equal((await run())[1], 'FEHLER'); await run(); assert(ist(A)); assert.equal(geladen, 1, 'nicht jedes Mal neu laden');
console.log('ALLES OK'); srv.close();
