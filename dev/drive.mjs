// Startet eine Version unsichtbar mit flint-dev.jar und arbeitet eine Befehlsliste ab (siehe agent/src/dev/.../Dev.java).
// Mit --profile startet es genau das Profil, das der Launcher angelegt hat.
// node dev/drive.mjs <versionId> "<befehle durch ; getrennt>" [--mc=DIR] [--profile] [--game=DIR] [--secs=60] [--jvm=...]
import fs from 'node:fs'; import path from 'node:path'; import { spawnSync } from 'node:child_process';
const [id, cmds, ...rest] = process.argv.slice(2), here = path.dirname(new URL(import.meta.url).pathname.slice(1));
const arg = n => rest.find(a => a.startsWith(`--${n}=`))?.slice(n.length + 3);
const mc = path.resolve(arg('mc') ?? process.env.MC_DIR);
const prof = rest.includes('--profile') && JSON.parse(fs.readFileSync(path.join(mc, 'launcher_profiles.json'), 'utf8')).profiles['flint-' + id];
const game = path.resolve(prof?.gameDir ?? arg('game') ?? path.join(mc, 'test', id)), dir = path.join(game, 'flintdev');
fs.rmSync(dir, { recursive: true, force: true }); fs.mkdirSync(dir, { recursive: true }); // nur der eigene Testordner
fs.writeFileSync(path.join(dir, 'cmd.txt'), cmds.split(';').map(s => s.trim()).join('\n'));
const o = path.join(game, 'options.txt');
const quiet = ['pauseOnLostFocus:false', 'soundCategory_master:0.0', 'sound:0.0', 'music:0.0', 'onboardAccessibility:false', 'tutorialStep:none', 'skipMultiplayerWarning:true', 'enableVsync:false', 'maxFps:260'];
const old = fs.existsSync(o) ? fs.readFileSync(o, 'utf8').split(/\r?\n/).filter(l => l && !quiet.some(q => q.split(':')[0] == l.split(':')[0])) : [];
fs.writeFileSync(o, [...old, ...quiet, ''].join('\n'));
fs.mkdirSync(path.join(game, 'config'), { recursive: true }); fs.writeFileSync(path.join(game, 'config/dynamic_fps.json'), '{"enabled":false}'); // drosselt sonst das unsichtbare Testfenster
const jvm = arg('jvm') ?? prof?.javaArgs.replace(/-javaagent:\S+ /, '');
spawnSync(process.execPath, [path.join(here, 'run.mjs'), prof?.lastVersionId ?? id, `--mc=${mc}`, `--game=${game}`, `--agent=${path.join(here, '../agent/build/libs/flint-dev.jar')}=${dir}`, `--props=flint.dev=${dir}${arg('props') ? ',' + arg('props') : ''}`, `--secs=${arg('secs') ?? 60}`, ...(jvm ? [`--jvm=${jvm}`] : []), ...(arg('args') ? [`--args=${arg('args')}`] : [])], { stdio: 'inherit' });
const out = path.join(dir, 'out.txt'), log = fs.readFileSync(path.join(game, 'run.log'), 'utf8');
console.log(`${id} | ${fs.existsSync(out) ? fs.readFileSync(out, 'utf8').trim().replaceAll('\n', '\n' + id + ' | ') : 'KEINE AUSGABE'}`);
for (const l of log.split('\n').filter(l => /\[Flint\]|Exception|Error:|ERROR|Incompatible/i.test(l)).slice(0, 12)) console.log(`${id} LOG ${l.trim().slice(0, 260)}`);
