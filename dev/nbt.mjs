// Testwelt vorbereiten: Nacht, Regen, wenig Leben, Rüstung, Tränke.  node dev/nbt.mjs <weltordner> [show]   TAG=1: mittags ohne Regen, NACKT=1: ohne Rüstung. HELM=item und BRUST=item ersetzen das Stück oder ziehen es als einziges an (z. B. elytra)
import fs from 'node:fs'; import path from 'node:path'; import zlib from 'node:zlib';
export function read(file) {
  const raw = fs.readFileSync(file), b = raw[0] == 0x1f ? zlib.gunzipSync(raw) : raw; let i = 0;
  const str = () => { const n = b.readUInt16BE(i); i += 2 + n; return b.toString('utf8', i - n, i); }, int = () => (i += 4, b.readInt32BE(i - 4));
  const val = t => { switch (t) {
    case 1: return b.readInt8(i++); case 2: return i += 2, b.readInt16BE(i - 2); case 3: return int(); case 4: return i += 8, b.readBigInt64BE(i - 8); case 5: return i += 4, b.readFloatBE(i - 4); case 6: return i += 8, b.readDoubleBE(i - 8);
    case 7: { const n = int(); i += n; return b.subarray(i - n, i); } case 8: return str(); case 9: { const e = b[i++], n = int(); return { e, l: Array.from({ length: n }, () => val(e)) }; }
    case 10: { const m = new Map(); for (let k; (k = b[i++]);) { const s = str(); m.set(s, [k, val(k)]); } return m; } case 11: return Array.from({ length: int() }, int); case 12: return Array.from({ length: int() }, () => (i += 8, b.readBigInt64BE(i - 8))); } };
  i = 1; const name = str(); return { name, root: val(10) };
}
export function write(file, { name, root }) {
  const o = [], n = (s, f, v) => { const x = Buffer.alloc(s); x[f](v); o.push(x); }, str = s => { const x = Buffer.from(s); n(2, 'writeUInt16BE', x.length); o.push(x); };
  const val = (t, v) => { switch (t) {
    case 1: n(1, 'writeInt8', v); break; case 2: n(2, 'writeInt16BE', v); break; case 3: n(4, 'writeInt32BE', v); break; case 4: n(8, 'writeBigInt64BE', BigInt(v)); break; case 5: n(4, 'writeFloatBE', v); break; case 6: n(8, 'writeDoubleBE', v); break;
    case 7: n(4, 'writeInt32BE', v.length); o.push(Buffer.from(v)); break; case 8: str(v); break; case 9: o.push(Buffer.from([v.e])); n(4, 'writeInt32BE', v.l.length); v.l.forEach(x => val(v.e, x)); break;
    case 10: for (const [k, [kt, kv]] of v) { o.push(Buffer.from([kt])); str(k); val(kt, kv); } o.push(Buffer.from([0])); break; case 11: n(4, 'writeInt32BE', v.length); v.forEach(x => n(4, 'writeInt32BE', x)); break; case 12: n(4, 'writeInt32BE', v.length); v.forEach(x => n(8, 'writeBigInt64BE', x)); } };
  o.push(Buffer.from([10])); str(name); val(10, root); fs.writeFileSync(file, zlib.gzipSync(Buffer.concat(o)));
}
const w = process.argv[2], dats = fs.readdirSync(w, { recursive: true }).map(String).filter(f => f.endsWith('.dat')).map(f => path.join(w, f));
const show = (v, d = 0) => { for (const [k, [t, x]] of v) { console.log(' '.repeat(d) + k + ':' + t + (t == 10 ? '' : ' = ' + (t == 9 ? `[${x.l.length}x${x.e}]` : String(x).slice(0, 60)))); if (t == 10 && d < 6) show(x, d + 1); } };
const M = o => new Map(Object.entries(o)), ding = { chestplate: process.env.BRUST, helmet: process.env.HELM }, alle = ['helmet', 'chestplate', 'leggings', 'boots'], armor = alle.filter(a => !process.env.NACKT || ding[a]), TAG = process.env.TAG, slots = ['head', 'chest', 'legs', 'feet'];
for (const f of dats) {
  let d; try { d = read(f); } catch { continue; }
  if (process.argv[3] == 'show') { if (/level|clock|weather|player/i.test(f)) { console.log('==', f); show(d.root); } continue; }
  let hit = process.argv[3] == 'tag'; // 'tag': nur als zuletzt gespielt markieren
  const walk = m => { for (const [k, e] of m) {
    if ((k == 'DayTime' || k == 'total_ticks') && e[0] == 4) { e[1] = TAG ? 6000n : 18000n; hit = true; }
    if (k == 'raining') { e[1] = TAG ? 0 : 1; hit = true; } if ((k == 'rainTime' || k == 'rain_time') && e[0] == 3) e[1] = 100000; if ((k == 'clearWeatherTime' || k == 'clear_weather_time') && e[0] == 3) e[1] = TAG ? 100000 : 0;
    if (k == 'LastPlayed') e[1] = BigInt(Date.now());
    if (e[0] == 10) walk(e[1]);
  }
    if (m.has('Inventory') && m.has('Health')) { hit = true;
      const v = Number(m.get('DataVersion')?.[1] ?? 0), neu = v >= 3837; // ab 1.20.5: components statt tag
      m.set('Health', [m.get('Health')[0], 5]); m.delete('HealF'); if (!m.has('HealF') && !v) m.set('HealF', [5, 5]);
      const item = (id, n, dmg, slot) => neu ? M({ ...(slot != null ? { Slot: [1, slot] } : {}), id: [8, 'minecraft:' + id], count: [3, n], ...(dmg ? { components: [10, M({ 'minecraft:damage': [3, dmg] })] } : {}) }) : M({ Slot: [1, slot], id: [8, 'minecraft:' + id], Count: [1, n], Damage: [2, v ? 0 : dmg], ...(v && dmg ? { tag: [10, M({ Damage: [3, dmg] })] } : {}) });
      const inv = [item('dirt', 40, 0, 0), item('dirt', 24, 0, 9)];
      if (m.has('equipment') || v >= 4325) m.set('equipment', [10, M(Object.fromEntries(armor.map(a => [slots[alle.indexOf(a)], [10, item(ding[a] || 'iron_' + a, 1, 20 * (alle.indexOf(a) + 1))]])))]); else armor.forEach(a => inv.push(item(ding[a] || 'iron_' + a, 1, 20 * (alle.indexOf(a) + 1), 103 - alle.indexOf(a))));
      m.set('Inventory', [9, { e: 10, l: inv }]); m.set('SelectedItemSlot', [3, 0]); m.set('foodLevel', [3, 10]);
      m.set(v >= 3578 ? 'active_effects' : 'ActiveEffects', [9, { e: 10, l: [v >= 3578 ? M({ id: [8, 'minecraft:speed'], amplifier: [1, 1], duration: [3, 6000], show_icon: [1, 1] }) : M({ Id: [1, 1], Amplifier: [1, 1], Duration: [3, 6000] })] }]);
    } };
  if (hit) d.root.get('Data')?.[1].set('LastPlayed', [4, BigInt(Date.now())]); else walk(d.root);
  if (hit) { write(f, d); console.log('angepasst:', path.relative(w, f)); }
}
