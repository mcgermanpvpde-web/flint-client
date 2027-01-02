import net from 'node:net';
const z = n => { const r = []; n >>>= 0; do { r.push(n & 127 | (n > 127 ? 128 : 0)); n >>>= 7; } while (n); return Buffer.from(r); };
const ping = (wo, port, host, hp, prot) => new Promise(f => { const t = Date.now(), s = net.connect(port, wo); let b = Buffer.alloc(0), l = []; const zu = w => { s.destroy(); console.log(wo, port, 'als', host, hp, prot, '->', w, b.length, 'Bytes', Date.now() - t, 'ms', JSON.stringify(b.subarray(0, 260).toString('latin1'))); f(); };
  s.on('connect', () => { l.push('da'); const h = Buffer.from(host), i = Buffer.concat([Buffer.from([0]), z(prot), z(h.length), h, Buffer.from([hp >> 8, hp & 255, 1])]); s.write(Buffer.concat([z(i.length), i, Buffer.from([1, 0])])); });
  s.on('data', d => { b = Buffer.concat([b, d]); }); s.on('error', e => zu(e.code)); s.on('end', () => zu('Ende')); setTimeout(() => zu('Zeit'), 7000); });
await Promise.all([ping('mc.germanpvp.de', 25851, 'mc.germanpvp.de', 25851, -1), ping('mc.germanpvp.de', 25851, 'germanpvp.de', 25565, 775), ping('mc.germanpvp.de', 25851, 'germanpvp.de', 25565, -1), ping('mc.hypixel.net', 25565, 'mc.hypixel.net', 25565, -1)]);
