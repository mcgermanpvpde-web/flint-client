// Startet eine Version unsichtbar mit flint-dev.jar und arbeitet eine Befehlsliste ab (siehe agent/src/dev/.../Dev.java).
// Mit --profile startet es genau das Profil, das der Launcher angelegt hat.
// Mit --exe=FlintClient.exe --data=DIR (statt --profile) startet Flint das Profil selbst, angemeldet am nachgebauten Dienst aus konto.mjs.
// node dev/drive.mjs <versionId> "<befehle durch ; getrennt>" [--mc=DIR] [--profile] [--game=DIR] [--secs=60] [--jvm=...]
import fs from 'node:fs'; import path from 'node:path'; import { spawnSync } from 'node:child_process';
const [id, cmds, ...rest] = process.argv.slice(2), here = path.dirname(new URL(import.meta.url).pathname.slice(1));
const arg = n => rest.find(a => a.startsWith(`--${n}=`))?.slice(n.length + 3);
const mc = path.resolve(arg('mc') ?? process.env.MC_DIR);
const prof = !rest.includes('--profile') ? null : JSON.parse(fs.readFileSync(path.join(mc, 'launcher_profiles.json'), 'utf8')).profiles['flint-' + id];
const game = path.resolve(arg('exe') ? path.join(arg('data'), 'instances', id) : prof?.gameDir ?? arg('game') ?? path.join(mc, 'test', id)), dir = path.join(game, 'flintdev');
fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true }); // nur der eigene Testordner
fs.writeFileSync(path.join(dir, 'cmd.txt'), cmds.split(';').map(s => s.trim()).join('\n'));
const o = path.join(game, 'options.txt');
const quiet = ['pauseOnLostFocus:false', 'soundCategory_master:0.0', 'sound:0.0', 'music:0.0', 'onboardAccessibility:false', 'tutorialStep:none', 'skipMultiplayerWarning:true', 'enableVsync:false', rest.includes('--voll') ? 'maxFps:260' : 'maxFps:30'];
const old = fs.existsSync(o) ? fs.readFileSync(o, 'utf8').split(/\r?\n/).filter(l => l && !quiet.some(q => q.split(':')[0] == l.split(':')[0])) : [];
fs.writeFileSync(o, [...old, ...quiet, ''].join('\n'));
fs.mkdirSync(path.join(game, 'config'), { recursive: true }); fs.writeFileSync(path.join(game, 'config/dynamic_fps.json'), '{"enabled":false}'); // drosselt sonst das unsichtbare Testfenster
const fml = path.join(game, 'config/fml.toml'); if (fs.existsSync(fml)) fs.writeFileSync(fml, fs.readFileSync(fml, 'utf8').replace(/^(\s*earlyWindowControl\s*=).*/m, '$1 false')); // Forge und NeoForge zeigen sonst ein sichtbares Startfenster, das jemand zumachen kann
if (arg('exe')) {
  const { dienst, flint } = await import('./konto.mjs'), { srv, url } = await dienst({}), pd = path.join(game, 'flint-profil.json'), agent = path.join(here, '../agent/build/libs/flint-dev.jar');
  fs.writeFileSync(pd, JSON.stringify({ name: id, version: id.split('-')[0], loader: 'Vanilla', gruppe: '', bild: 'stone', loaderVersion: '', ram: 0, ...(fs.existsSync(pd) ? JSON.parse(fs.readFileSync(pd, 'utf8')) : {}), flint: false })); // die Testfassung kommt über JAVA_TOOL_OPTIONS dazu, zweimal geht nicht
  const z = await flint(arg('exe'), ['--anmeldung', url, '--start', id, '--mc', mc, '--data', arg('data')], { JAVA_TOOL_OPTIONS: `-javaagent:${agent}=${dir} -Dflint.dev=${dir}` }), pid = z.find(x => x[0] == 'PID')?.[1]; srv.close(); console.log(`${id} ${z.map(x => x.join(' ')).join(' | ')}`);
  if (arg('befehl')) fs.writeFileSync(arg('befehl'), spawnSync('powershell', ['-NoProfile', '-c', `[Console]::OutputEncoding=[Text.Encoding]::UTF8;(Get-CimInstance Win32_Process -Filter 'ProcessId=${pid}').CommandLine`]).stdout);
  const lebt = () => { try { process.kill(pid, 0); return true; } catch { return false; } }, ende = Date.now() + (arg('secs') ?? 60) * 1000; let grund = 'von selbst beendet';
  while (pid && lebt()) { await new Promise(r => setTimeout(r, 500)); if (/^quit$/m.test(fs.existsSync(path.join(dir, 'out.txt')) ? fs.readFileSync(path.join(dir, 'out.txt'), 'utf8') : '')) grund = 'fertig'; else if (Date.now() < ende) continue; else grund = 'Zeit um'; if (lebt()) process.kill(pid); }
  console.log(`${id} ${grund}`); const l = path.join(game, 'logs/latest.log'); fs.writeFileSync(path.join(game, 'run.log'), fs.existsSync(l) ? fs.readFileSync(l) : '');
}
const jvm = arg('jvm') ?? prof?.javaArgs?.replace(/-javaagent:\S+ /, '');
if (!arg('exe')) spawnSync(process.execPath, [path.join(here, 'run.mjs'), prof?.lastVersionId ?? id, `--mc=${mc}`, `--game=${game}`, `--agent=${path.join(here, '../agent/build/libs/flint-dev.jar')}=${dir}`, `--props=flint.dev=${dir}${arg('props') ? ',' + arg('props') : ''}`, `--secs=${arg('secs') ?? 60}`, ...(rest.includes('--voll') ? ['--voll'] : []), ...(jvm ? [`--jvm=${jvm}`] : []), ...(arg('args') ? [`--args=${arg('args')}`] : [])], { stdio: 'inherit' });
const out = path.join(dir, 'out.txt'), log = fs.readFileSync(path.join(game, 'run.log'), 'utf8');
console.log(`${id} | ${fs.existsSync(out) ? fs.readFileSync(out, 'utf8').trim().replaceAll('\n', '\n' + id + ' | ') : 'KEINE AUSGABE'}`);
for (const l of log.split('\n').filter(l => /\[Flint\]|Exception|Error:|ERROR|Incompatible/i.test(l)).slice(0, 12)) console.log(`${id} LOG ${l.trim().slice(0, 260)}`);
