import crypto from 'node:crypto'; import path from 'node:path';
export const mojang = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
const spieler = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 }), der = k => k.export({ type: 'spki', format: 'der' });
/** Was Mojang einem Konto ausstellt */
export function zertifikat(id, { bis = Date.now() + 864e5, mojang: m = mojang.privateKey } = {}) {
  const zeit = Buffer.alloc(8); zeit.writeBigInt64BE(BigInt(bis)); const key = der(spieler.publicKey);
  return { bis, key: key.toString('base64'), privat: spieler.privateKey.export({ type: 'pkcs8', format: 'der' }).toString('base64'), sig: crypto.sign('sha1', Buffer.concat([Buffer.from(id, 'hex'), zeit, key]), m).toString('base64') };
}
export function ausweis(id, frage, host, o = {}) {
  const z = zertifikat(id, o);
  return `${o.wort ?? 'ich'} ${o.als ?? id} ${z.bis} ${z.key} ${z.sig} ${crypto.sign('sha256', Buffer.from(`flint-vermittler ${host} ${frage}`), o.mit ?? spieler.privateKey).toString('base64')}`;
}
export async function starte(port = 0, freigaben = {}) {
  const { unstable_dev } = await import('wrangler'), ort = path.join(import.meta.dirname, '..');
  const w = await unstable_dev(path.join(ort, 'src/index.js'), { config: path.join(ort, 'wrangler.jsonc'), port, ip: '127.0.0.1', local: true, persist: false, logLevel: 'error', vars: { WEITERE_SCHLUESSEL: der(mojang.publicKey).toString('base64'), FREIGABEN: JSON.stringify(freigaben) }, experimental: { disableExperimentalWarning: true, disableDevRegistry: true, testMode: true } });
  return { url: `http://127.0.0.1:${w.port}`, ende: () => w.stop() };
}
