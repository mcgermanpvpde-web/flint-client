// Prüft den CurseForge-Teil ohne echten Schlüssel: ein nachgebauter Server im Format der offiziellen API, dahinter echte Dateien von Modrinth.
// node dev/curseforge.mjs <FlintClient.exe> <mcDir> <dataDir>   (dataDir: Wegwerf-Ordner)
import http from 'node:http'; import assert from 'node:assert'; import { spawn, execFileSync } from 'node:child_process'; import { rmSync, readdirSync, writeFileSync, readFileSync, mkdirSync, existsSync } from 'node:fs';
const [exe, mc, data] = process.argv.slice(2), seen = [];
const latest = async slug => { const v = (await (await fetch(`https://api.modrinth.com/v2/project/${slug}/version?include_changelog=false&loaders=["fabric"]&game_versions=["1.20.1"]`)).json())[0]; return v.files.find(f => f.primary) ?? v.files[0]; };
const file = (id, f, type, deps = [], date = '2025-01-01T00:00:00Z', url = f.url) => ({ id, fileName: f.filename, displayName: f.filename, releaseType: type, fileDate: date, downloadUrl: url, hashes: [{ value: 'falsch', algo: 2 }, { value: f.hashes.sha1, algo: 1 }], dependencies: deps });
const [map, api, zoom] = await Promise.all(['xaeros-minimap', 'fabric-api', 'zoomify'].map(latest));
const files = {
  100: [file(1, map, 1, [{ modId: 200, relationType: 3 }, { modId: 999, relationType: 2 }]), file(2, { ...map, filename: 'alpha.jar' }, 3, [], '2026-01-01T00:00:00Z')], // neuere Alpha darf nicht gewinnen
  200: [file(3, api, 1)], // gibt es im Profil schon von Modrinth
  300: [file(4, zoom, 1, [], undefined, null)], // Autor erlaubt nur die Webseite
  400: [file(5, { ...zoom, hashes: { sha1: '0'.repeat(40) } }, 1)], // beschädigt
  500: [file(6, { ...zoom, filename: '../../böse.jar' }, 1)],
  600: [file(7, { ...zoom, url: 'https://example.com/x.jar' }, 1)],
};
files[700] = [file(11, { ...zoom, url: '/datei/abgelehnt' }, 1)];
const mod = (id, name, ok = true) => ({ id, name, summary: 'Test', downloadCount: 1.5e6, logo: null, links: { websiteUrl: 'https://www.curseforge.com/minecraft/mc-mods/x' }, allowModDistribution: ok });
// Modpacks: eines aus dem Browser (dahinter ein echtes .mrpack), eines als Datei mit gesperrtem Mod und Texturen
const pack = (await (await fetch('https://api.modrinth.com/v2/project/1KVo5zza/version?include_changelog=false')).json())[0].files.find(f => f.primary);
files[800] = [{ ...file(9, { ...pack, filename: 'server.zip' }, 1, [], '2026-06-01T00:00:00Z'), isServerPack: true }, file(8, pack, 1)];
const einzeln = [{ ...files[100][0], modId: 100 }, { ...files[300][0], modId: 300 }, { ...file(10, { ...zoom, filename: 'Texturen.zip' }, 1), modId: 900 }];
const srv = http.createServer(async (q, a) => {
  if (q.method == 'POST') {
    let t = ''; for await (const c of q) t += c; const b = JSON.parse(t); assert.equal(q.headers['x-api-key'], 'test');
    return a.end(JSON.stringify({ data: q.url == '/v1/mods/files' ? einzeln.filter(f => b.fileIds.includes(f.id)) : [{ id: 100, classId: 6, name: 'Karte' }, { id: 300, classId: 6, name: 'Gesperrt' }, { id: 900, classId: 12, name: 'Bunt' }].filter(m => b.modIds.includes(m.id)) }));
  }
  if (q.url == '/datei/abgelehnt') { a.statusCode = 401; return a.end(); } // so antwortet CurseForge auf einen falschen Schlüssel
  if (q.url == '/datei/karte') { mitSchlüssel += q.headers['x-api-key'] == 'test'; return a.end(karte); }
  if (q.url.startsWith('/v1/mods/800/')) return a.end(JSON.stringify({ data: files[800] }));
  const u = new URL(q.url, 'http://x'), p = Object.fromEntries(u.searchParams); seen.push(u.pathname);
  try {
    assert.equal(q.headers['x-api-key'], 'test'); assert.equal(p.gameVersion, '1.20.1'); assert.equal(p.modLoaderType, '4');
    if (u.pathname == '/v1/mods/search') { assert.equal(p.gameId, '432'); assert.equal(p.classId, '6'); a.end(JSON.stringify({ data: [mod(100, 'Karte'), mod(300, 'Gesperrt', false)] })); }
    else a.end(JSON.stringify({ data: files[u.pathname.split('/')[3]] ?? [] }));
  } catch (e) { console.log('FALSCHE ANFRAGE', q.url, e.message); a.statusCode = 400; a.end(); }
}).listen(0, '127.0.0.1');
await new Promise(r => srv.on('listening', r));
const karte = Buffer.from(await (await fetch(map.url)).arrayBuffer()); let mitSchlüssel = 0; // diese Datei liegt wie bei CurseForge hinter dem Schlüssel
files[100][0].downloadUrl = einzeln[0].downloadUrl = `http://127.0.0.1:${srv.address().port}/datei/karte`; files[700][0].downloadUrl = `http://127.0.0.1:${srv.address().port}/datei/abgelehnt`;
const run = (...x) => new Promise(r => { let o = ''; const c = spawn(exe, [...x, '--mc', mc, '--data', data, '--curseforge', 'http://127.0.0.1:' + srv.address().port]); c.stdout.on('data', d => o += d); c.on('close', () => { console.log(o.trim()); r(o); }); });
const mods = () => readdirSync(data + '/instances/1.20.1/mods').sort();
rmSync(data + '/instances/1.20.1', { recursive: true, force: true });
let o = await run('--install', '1.20.1', '--search', 'karte', '--add', 'curseforge:100');
const all = mods();
assert.match(o, /CurseForge\t300\tGesperrt\t1500000\tnur Webseite/); assert(all.includes(map.filename)); assert(!all.includes('alpha.jar'));
assert.equal(all.filter(f => f.startsWith('fabric-api')).length, 1, 'Fabric API nur einmal'); assert(all.some(f => f.startsWith('sodium')), 'Performance-Mods sind dabei');
for (const [id, text] of [[300, /CurseForge-Seite/], [400, /Prüfsumme/], [500, /Ungültiger Dateiname/], [600, /Unerwartete Download-Adresse/], [700, /Schlüssel abgelehnt/], [750, /keine Datei/]]) { o = await run('--install', '1.20.1', '--add', 'curseforge:' + id); assert.match(o, text); assert.deepEqual(mods(), all, 'nach einem Fehler ist nichts verändert'); }
writeFileSync(data + '/instances/1.20.1/mods/eigene.jar', Buffer.from(await (await fetch(zoom.url)).arrayBuffer())); // von Hand hineingelegt
o = await run('--install', '1.20.1', '--add', 'modrinth:zoomify'); assert.match(o, /schon als eigene Datei/); assert(mods().includes('eigene.jar')); assert(!mods().includes(zoom.filename), 'kein Doppel neben der eigenen Datei');
o = await run('--install', '1.20.1'); assert(mods().includes(map.filename), 'eigene Mods überleben das Aktualisieren'); assert(mods().includes('eigene.jar'));
const inst = data + '/instances/', neu = o => o.trim().split('\t');
for (const d of ['800', 'mein-pack']) rmSync(inst + d, { recursive: true, force: true });
o = neu(await run('--paket', 'curseforge:800')); assert.equal(o[0], '800'); assert(readdirSync(inst + '800/mods').length > 20, 'Modpack ist vollständig');
mkdirSync(data + '/zip/overrides/config', { recursive: true }); writeFileSync(data + '/zip/overrides/config/x.txt', 'x'); writeFileSync(data + '/zip/overrides/options.txt', 'fov:1');
writeFileSync(data + '/zip/manifest.json', JSON.stringify({ name: 'Mein Pack', overrides: 'overrides', minecraft: { version: '1.20.1', modLoaders: [{ id: 'fabric-0.16.10', primary: true }] }, files: [[100, 1], [300, 4], [900, 10]].map(([projectID, fileID]) => ({ projectID, fileID, required: true })) }));
rmSync(data + '/pack.zip', { force: true }); execFileSync('C:/Windows/System32/tar.exe', ['-a', '-cf', data + '/pack.zip', '-C', data + '/zip', 'manifest.json', 'overrides']);
o = neu(await run('--paket', data + '/pack.zip')); assert.deepEqual(o.slice(0, 4), ['mein-pack', '1.20.1', 'Fabric', '0.16.10']); assert.match(o[6], /Von Hand laden.*Gesperrt/);
assert.deepEqual(readdirSync(inst + 'mein-pack/mods'), [map.filename]); assert.deepEqual(readdirSync(inst + 'mein-pack/resourcepacks'), ['Texturen.zip']); assert.equal(readFileSync(inst + 'mein-pack/options.txt', 'utf8'), 'fov:1'); assert(existsSync(inst + 'mein-pack/config/x.txt'));
assert.equal(mitSchlüssel, 2, 'der Schlüssel geht auch beim Download mit'); console.log('ALLES OK', seen.length, 'CurseForge-Anfragen'); srv.close();
