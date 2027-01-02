// Baut die Download-Seite aus seite/ und dist/FlintClient.exe. Größe, Prüfsumme, Datum und Versionszahlen kommen immer aus der exe selbst.
// node dev/seite.mjs <Zielordner>   (live ist C:/xampp/htdocs/flint, dort ist jede Datei sofort öffentlich)
import fs from 'node:fs'; import path from 'node:path'; import os from 'node:os'; import crypto from 'node:crypto'; import assert from 'node:assert'; import { execFileSync } from 'node:child_process';
const ziel = path.resolve(process.argv[2]), hier = path.join(path.dirname(new URL(import.meta.url).pathname.slice(1)), '..'), von = path.join(hier, 'seite'), exe = path.join(hier, 'dist/FlintClient.exe');
const sha = b => crypto.createHash('sha256').update(b).digest('hex'), b = fs.readFileSync(exe), hash = sha(b), bilder = fs.readdirSync(von).filter(n => !['index.html', 'en.json'].includes(n));

// Überschriften in der Pixelschrift des Launchers, je Wort ein Bild, damit sie umbrechen können
const quelle = fs.readFileSync(path.join(hier, 'launcher/Pixel.cs'), 'utf8').match(/const string Letters = ([\s\S]*?);\r?\n/)[1];
const zeichen = Object.fromEntries([...quelle.matchAll(/"([^"]*)"/g)].map(m => m[1]).join('').split(' ').map(g => [g[0], [...g.slice(1)].map(c => parseInt(c, 32))]));
const wort = w => { let x = 0, d = ''; for (const c of w) { const z = zeichen[c]; assert(z, 'fehlt in der Pixelschrift: ' + c); let breit = 0; z.forEach((r, y) => { for (let i = 0; i < 5; i++) if (r >> 4 - i & 1) { d += `M${x + i} ${y}h1v1h-1z`; breit = Math.max(breit, i + 1); } }); x += breit + 1; } return `<svg viewBox="0 0 ${x - 1} 9" shape-rendering="crispEdges"><path d="${d}"/></svg>`; };
const pixel = t => `<span class="v">${t}</span><span class="px" aria-hidden="true">${t.split(' ').map(wort).join('')}</span>`;

const leer = fs.mkdtempSync(path.join(os.tmpdir(), 'flint-seite-')), liste = execFileSync(exe, ['--list', '--mc', leer, '--data', leer], { encoding: 'utf8' }).trim().split(/\r?\n/).map(z => z.split('\t')[2].split(' ')); fs.rmSync(leer, { recursive: true });
const balken = [['Vanilla', 'Vanilla'], ['Fabric', 'Fabric'], ['Legacy Fabric', 'LegacyFabric'], ['Forge', 'Forge'], ['NeoForge', 'NeoForge']].map(([n, l]) => [n, liste.filter(x => x.includes(l)).length]);
const version = execFileSync('powershell', ['-NoProfile', '-Command', `(Get-Item -LiteralPath '${exe}').VersionInfo.FileVersion`], { encoding: 'utf8' }).trim().replace(/\.0$/, ''); assert(version > '0.0.0', 'eigener Bau, nur Dateien von GitHub anbieten');
const werte = { hash, version, alle: liste.length, datei: `https://germanpvp.de/flint/FlintSetup.exe?v=${hash.slice(0, 8)}`, ohne: `https://germanpvp.de/flint/FlintClient.exe?v=${hash.slice(0, 8)}`, groesse: (b.length / 1e6).toFixed(1).replace('.', ',') + ' MB', datum: fs.statSync(exe).mtime.toLocaleDateString('de-DE', { day: 'numeric', month: 'long', year: 'numeric' }),
  bild: sha(Buffer.concat(bilder.map(n => fs.readFileSync(path.join(von, n))))).slice(0, 8), balken: balken.map(([n, z]) => `<span>${n}</span><span><i style="width:${(z / liste.length * 100).toFixed(1)}%"></i></span><b>${z}</b>`).join('') };
const vorlage = fs.readFileSync(path.join(von, 'index.html'), 'utf8'), fülle = (t, werte) => t.replace(/\[\[(.+?)\]\]/g, (_, t) => pixel(t)).replace(/\{\{(\w+)\}\}/g, (_, k) => { assert(werte[k] !== undefined, 'unbekannt: ' + k); return werte[k]; });
// Die englische Seite entsteht aus der deutschen: en.json sagt, welcher Text wodurch ersetzt wird.
let en = vorlage; for (const [d, e] of Object.entries(JSON.parse(fs.readFileSync(path.join(von, 'en.json'), 'utf8')))) { assert(en.includes(d), 'en.json passt nicht mehr zu index.html: ' + d); en = en.replaceAll(d, () => e); }
const rest = en.slice(en.indexOf('<body>')).replace(/<script>[\s\S]*|<[^>]+>/g, ' ').match(/\S*[äöüßÄÖÜ]\S*|\b(und|oder|der|die|das|nicht|mit|für|dein|deine|ist|wird)\b/g); assert(!rest, 'noch deutsch: ' + rest);
assert(balken.every(([, z]) => z > 0), 'ein Mod-Loader hat keine Versionen');

fs.mkdirSync(ziel, { recursive: true });
for (const n of bilder) fs.copyFileSync(path.join(von, n), path.join(ziel, n));
for (const n of ['FlintClient', 'FlintSetup']) { fs.copyFileSync(exe, path.join(ziel, n + '.neu')); fs.renameSync(path.join(ziel, n + '.neu'), path.join(ziel, n + '.exe')); } // dieselbe Datei, als Setup installiert sie sich. Nie eine halbe anbieten
fs.writeFileSync(path.join(ziel, 'en.html'), fülle(en, { ...werte, groesse: werte.groesse.replace(',', '.'), datum: fs.statSync(exe).mtime.toLocaleDateString('en-US', { day: 'numeric', month: 'long', year: 'numeric' }) }));
fs.writeFileSync(path.join(ziel, 'index.html'), fülle(vorlage, werte)); // zuletzt, dann passt alles zusammen
console.log(ziel, werte.groesse, hash, balken.map(x => x.join(' ')).join(', '), 'von', liste.length);
