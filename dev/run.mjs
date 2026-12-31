// Testgerüst: startet eine Version so, wie es der offizielle Launcher täte (nur Einzelspieler, Dummy-Token, wie Fabric Loom "runClient").
// node dev/run.mjs <versionId> [--mc=DIR] [--game=DIR] [--agent=JAR] [--secs=60] [--prepare] [--jvm="..."] [--props=a=b,c=d]
import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path'; import crypto from 'node:crypto'; import { spawn, execFileSync } from 'node:child_process';
const id = process.argv[2], opt = Object.fromEntries(process.argv.slice(3).map(a => { const m = a.match(/^--([^=]+)(?:=(.*))?$/s); return [m[1], m[2] ?? true]; }));
const MC = path.resolve(opt.mc ?? process.env.MC_DIR), GAME = path.resolve(opt.game ?? path.join(MC, 'test', id));
const read = f => JSON.parse(fs.readFileSync(f, 'utf8'));
const sha1 = b => crypto.createHash('sha1').update(b).digest('hex');
async function get(url, file, sha) {
  if (fs.existsSync(file)) return;
  for (let i = 0; ; i++) try {
    const r = await fetch(url); if (!r.ok) throw new Error(`${r.status} ${url}`);
    const b = Buffer.from(await r.arrayBuffer()); if (sha && sha1(b) !== sha) throw new Error('sha1 ' + url);
    fs.mkdirSync(path.dirname(file), { recursive: true }); const t = `${file}.${process.pid}.tmp`; fs.writeFileSync(t, b); try { fs.renameSync(t, file); } catch (e) { if (!fs.existsSync(file)) throw e; fs.unlinkSync(t); } return; // parallele Läufe laden evtl. dieselbe Datei
  } catch (e) { if (i == 3) throw e; await new Promise(r => setTimeout(r, 500 * (i + 1))); }
}
async function pool(items, n, fn) { const it = items[Symbol.iterator](); await Promise.all(Array.from({ length: n }, async () => { for (const x of it) await fn(x); })); }
async function version(v) {
  const f = path.join(MC, 'versions', v, `${v}.json`);
  if (!fs.existsSync(f)) {
    const m = path.join(MC, 'manifest.json'); await get('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json', m);
    const e = read(m).versions.find(x => x.id == v); if (!e) throw new Error('unbekannte Version ' + v); await get(e.url, f, e.sha1);
  }
  const j = read(f); if (!j.inheritsFrom) return { ...j, jar: v };
  const p = await version(j.inheritsFrom), key = l => l.name.split(':').filter((_, i) => i != 2).join(':');
  const mine = new Set((j.libraries ?? []).map(key));
  return { ...p, ...j, jar: p.jar, downloads: p.downloads, assetIndex: j.assetIndex ?? p.assetIndex, javaVersion: j.javaVersion ?? p.javaVersion,
    libraries: [...(j.libraries ?? []), ...p.libraries.filter(l => !mine.has(key(l)))],
    minecraftArguments: j.minecraftArguments ?? p.minecraftArguments,
    arguments: p.arguments && { ...p.arguments, game: [...p.arguments.game, ...(j.arguments?.game ?? [])], jvm: [...p.arguments.jvm, ...(j.arguments?.jvm ?? [])] } };
}
const allowed = rules => !rules || rules.reduce((a, r) => (r.features || (r.os && ((r.os.name && r.os.name != 'windows') || (r.os.arch && r.os.arch != 'x64') || r.os.versionRange?.max))) ? a : r.action == 'allow', false);
const mvn = n => { const [g, a, v, c] = n.split('@')[0].split(':'); return `${g.replaceAll('.', '/')}/${a}/${v}/${a}-${v}${c ? '-' + c : ''}.jar`; };

const v = await version(id), cp = [], natives = path.join(MC, 'natives', id), dl = [];
for (const l of v.libraries) {
  if (!allowed(l.rules)) continue;
  const nat = l.natives?.windows?.replace('${arch}', '64');
  if (nat) { const c = l.downloads ? l.downloads.classifiers[nat] : { path: mvn(`${l.name}:${nat}`), url: 'https://libraries.minecraft.net/' + mvn(`${l.name}:${nat}`) }; if (c) dl.push({ url: c.url, file: path.join(MC, 'libraries', c.path), sha: c.sha1, unpack: true }); }
  const a = l.downloads?.artifact; if (l.downloads && !a) continue;
  if (nat && !a || l.clientreq === false) continue;
  const p = a?.path ?? mvn(l.name), file = path.join(MC, 'libraries', p);
  if (!cp.includes(file)) { cp.push(file); if (!(a && a.url === '')) dl.push({ url: a?.url ?? (l.url ?? 'https://libraries.minecraft.net/') + p, file, sha: a?.sha1 }); }
}
const jar = path.join(MC, 'versions', v.jar, `${v.jar}.jar`), own = path.join(MC, 'versions', id, `${id}.jar`); cp.push(own); dl.push({ url: v.downloads.client.url, file: jar, sha: v.downloads.client.sha1 });
await pool(dl, 16, d => get(d.url, d.file, d.sha));
if (!fs.existsSync(own)) fs.linkSync(jar, own); // wie der offizielle Launcher; Forge erkennt die Datei am Namen
fs.mkdirSync(natives, { recursive: true });
for (const d of dl) if (d.unpack) execFileSync('C:/Windows/System32/tar.exe', ['-xf', d.file, '-C', natives]);
// Assets
const ai = path.join(MC, 'assets/indexes', `${v.assetIndex.id}.json`); await get(v.assetIndex.url, ai, v.assetIndex.sha1);
const idx = read(ai), objs = Object.entries(idx.objects), obj = h => path.join(MC, 'assets/objects', h.slice(0, 2), h);
await pool(new Map(objs.map(([, o]) => [o.hash, o])).values(), 48, o => get(`https://resources.download.minecraft.net/${o.hash.slice(0, 2)}/${o.hash}`, obj(o.hash), o.hash));
let assets = path.join(MC, 'assets');
if (idx.virtual || idx.map_to_resources) { const t = idx.map_to_resources ? path.join(GAME, 'resources') : (assets = path.join(MC, 'assets/virtual', v.assetIndex.id)); for (const [n, o] of objs) { const f = path.join(t, n); if (!fs.existsSync(f)) { fs.mkdirSync(path.dirname(f), { recursive: true }); fs.copyFileSync(obj(o.hash), f); } } }
// Java-Laufzeit von Mojang
const comp = v.javaVersion?.component ?? 'jre-legacy', jre = path.join(MC, 'runtime', comp), all = path.join(MC, 'runtime/all.json');
if (!fs.existsSync(path.join(jre, 'ok'))) {
  await get('https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json', all);
  const man = await (await fetch(read(all)['windows-x64'][comp][0].manifest.url)).json();
  await pool(Object.entries(man.files).filter(([, f]) => f.type == 'file'), 24, ([n, f]) => get(f.downloads.raw.url, path.join(jre, n), f.downloads.raw.sha1)); fs.writeFileSync(path.join(jre, 'ok'), '');
}
fs.mkdirSync(GAME, { recursive: true });
if (opt.prepare) { console.log(`${id}: bereit`); process.exit(0); }
const vars = { natives_directory: natives, launcher_name: 'flint-dev', launcher_version: '1', classpath: cp.join(';'), classpath_separator: ';', library_directory: path.join(MC, 'libraries'), auth_player_name: 'FlintTest', version_name: id, game_directory: GAME, assets_root: assets, game_assets: assets, assets_index_name: v.assetIndex.id, auth_uuid: '0'.repeat(32), auth_access_token: '0', auth_session: '0', clientid: '', auth_xuid: '', user_type: 'legacy', version_type: v.type, user_properties: '{}' };
const sub = s => s.replace(/\$\{(\w+)\}/g, (m, k) => vars[k] ?? m), flat = a => a.flatMap(x => typeof x == 'string' ? [x] : allowed(x.rules) ? [].concat(x.value) : []).map(sub);
const jvm = v.arguments ? flat(v.arguments.jvm) : [`-Djava.library.path=${natives}`, '-cp', cp.join(';')], game = v.minecraftArguments ? v.minecraftArguments.split(' ').map(sub) : flat(v.arguments.game);
const extra = opt.jvm ? opt.jvm.split(' ') : ['-Xmx2G'], props = (opt.props ? opt.props.split(',') : []).map(p => '-D' + p);
// Auf dem PC läuft ein Server mit Spielern: halbe Auflösung (nur 1.21.11, dafür sind die Mods) und niedrigste Priorität. --voll: volle Auflösung, zum Messen der FPS
if (/1\.21\.11/.test(id) && !opt.voll) {
  const mods = path.join(import.meta.dirname, 'test-mods'); props.push('-Dfabric.addMods=' + mods);
  fs.mkdirSync(path.join(GAME, 'config'), { recursive: true }); fs.copyFileSync(path.join(mods, 'renderscale.json'), path.join(GAME, 'config/renderscale.json'));
}
const log = fs.openSync(path.join(GAME, 'run.log'), 'w');
const p = spawn(path.join(jre, 'bin/java.exe'), [...extra, ...(opt.agent ? [`-javaagent:${path.resolve(opt.agent)}`] : []), ...props, ...jvm, v.mainClass, ...game, ...(opt.args ? opt.args.split(' ') : [])], { cwd: GAME, stdio: ['ignore', log, log] });
os.setPriority(p.pid, os.constants.priority.PRIORITY_LOW);
const t = setTimeout(() => { console.log(`${id}: Zeit um, beende PID ${p.pid}`); p.kill(); }, (opt.secs ?? 60) * 1000);
const done = path.join(GAME, 'flintdev/out.txt'); setInterval(() => { try { if (/^quit$/m.test(fs.readFileSync(done, 'utf8'))) p.kill(); } catch {} }, 500); // Forge verhindert Runtime.halt
p.on('exit', c => { clearTimeout(t); console.log(`${id}: Ende code=${c}`); process.exit(0); });
