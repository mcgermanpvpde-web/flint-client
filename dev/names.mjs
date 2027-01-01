// Leitet die Laufzeitnamen der benutzten Spiel-Member aus den offiziellen Mappings ab und meldet, wo sie sich zwischen Versionen ändern.
// node dev/names.mjs <cacheDir> [srg]   Mit srg: Namen in Forge 1.14.4 bis 1.20.4 statt Fabric intermediary.
import fs from 'node:fs'; import path from 'node:path'; import zlib from 'node:zlib';
const C = process.argv[2], SRG = process.argv[3] == 'srg'; fs.mkdirSync(C, { recursive: true });
const WANT = `Minecraft.getInstance() Minecraft.player Minecraft.level Minecraft.options Minecraft.screen Minecraft.getConnection() Minecraft.getCurrentServer()
Options.fov Options.gamma Options.sensitivity Options.keySprint Options.keyShift Options.hideGui OptionInstance.value KeyMapping.isDown
Entity.getX() Entity.getY() Entity.getZ() Entity.x Entity.y Entity.z Entity.yRot Entity.getUUID() LivingEntity.getItemBySlot() LivingEntity.getActiveEffects()
ItemStack.getMaxDamage() ItemStack.getDamageValue() MobEffectInstance.getDuration() MobEffectInstance.getAmplifier() MobEffectInstance.getDescriptionId()
ClientPacketListener.getPlayerInfo() PlayerInfo.getLatency() ServerData.ip
BlockPos LightLayer LevelReader.getBiome() BlockAndBiomeGetter.getBiome() BiomeManager.NoiseBiomeSource.getBiome() LevelAccessor.getBiomeName() Level.getBiomeName() Biome.getDescriptionId() BlockAndTintGetter.getBrightness() BlockAndBiomeGetter.getBrightness() LevelReader.getBrightness()
LivingEntity.getHealth() Player.getFoodData() FoodData.getSaturationLevel() FoodData.getFoodLevel() Level.getDayTime() Level.getGameTime() LevelAccessor.dayTime() Level.rainLevel Level.oRainLevel
CommonLevelAccessor.getBiomeName() Container.getItem() Container.getContainerSize() Player.getInventory() Player.inventory Inventory.getItem() Inventory.getContainerSize() ItemStack.getItem() ItemStack.getCount() ClientPacketListener.getOnlinePlayers()
HumanoidModel PlayerModel HumanoidModel.setupAnim() PlayerModel.setupAnim() EntityModel.setupAnim() Model.setupAnim() HumanoidModel.head HumanoidModel.hat HumanoidModel.body HumanoidModel.rightArm HumanoidModel.leftArm HumanoidModel.rightLeg HumanoidModel.leftLeg ModelPart.x ModelPart.y ModelPart.z ModelPart.xRot ModelPart.yRot ModelPart.zRot
GameRenderer.overlayTexture OverlayTexture.texture GuiGraphics.pose() PoseStack.pushPose() PoseStack.popPose() PoseStack.translate() PoseStack.scale()
Entity.getId() PlayerRenderState.id AvatarRenderState.id Options.cameraType Options.thirdPersonView`.split(/\s+/);
const cached = async (n, url) => { const f = path.join(C, n); if (!fs.existsSync(f)) { const r = await fetch(url); if (!r.ok) throw new Error(r.status + ' ' + url); fs.writeFileSync(f, Buffer.from(await r.arrayBuffer())); } return fs.readFileSync(f); };
function unzip(b, name) { // liest einen Eintrag über das Zentralverzeichnis
  let e = b.length - 22; while (b.readUInt32LE(e) != 0x06054b50) e--; let p = b.readUInt32LE(e + 16);
  for (let i = b.readUInt16LE(e + 10); i--;) { const n = b.readUInt16LE(p + 28), s = b.toString('utf8', p + 46, p + 46 + n);
    if (s == name) { const o = b.readUInt32LE(p + 42), d = o + 30 + b.readUInt16LE(o + 26) + b.readUInt16LE(o + 28), z = b.subarray(d, d + b.readUInt32LE(p + 20)); return (b.readUInt16LE(p + 10) ? zlib.inflateRawSync(z) : z).toString(); }
    p += 46 + n + b.readUInt16LE(p + 30) + b.readUInt16LE(p + 32); }
  throw new Error('fehlt: ' + name); }
const man = JSON.parse(await cached('manifest.json', 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'));
const rel = man.versions.filter(v => v.type == 'release' && /^1\.(1[4-9]|2\d)/.test(v.id)).filter(v => !['1.14', '1.14.1', '1.14.2', '1.14.3'].includes(v.id) && (!SRG || ['1.14.4', '1.15.2', '1.16.1', '1.16.5', '1.17.1', '1.18.2', '1.19.2', '1.19.4', '1.20.1', '1.20.4'].includes(v.id)));
const seen = {};
await Promise.all(rel.map(async v => {
  const j = JSON.parse(await cached(v.id + '.json', v.url));
  const [moj, tinyJar] = await Promise.all([cached(v.id + '.txt', j.downloads.client_mappings.url), SRG ? cached(v.id + '.zip', `https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp_config/${v.id}/mcp_config-${v.id}.zip`) : cached(v.id + '.jar', `https://maven.fabricmc.net/net/fabricmc/intermediary/${v.id}/intermediary-${v.id}-v2.jar`)]);
  const obf = {}, simple = {}; let cls, on;
  for (const l of moj.toString().split(/\r?\n/)) {
    let m; if (m = l.match(/^(\S+) -> (\S+):$/)) { cls = m[1].split('.').pop(); on = m[2]; if (/^net\.minecraft\./.test(m[1])) simple[cls] ??= on; }
    else if (m = l.match(/^\s+(?:\d+:\d+:)?(\S+) ([\w$<>]+)(\((.*?)\))? -> (\S+)$/)) (obf[`${cls}.${m[2]}${m[3] ? '()' : ''}`] ??= []).push([on, m[5], m[4] ?? '', m[1]]);
  }
  const inter = {}; let oc;
  if (SRG) for (const l of unzip(tinyJar, 'config/joined.tsrg').split(/\r?\n/)) { // Klasse ohne Einzug, darunter "obf srg" oder "obf desc srg"
    if (/^\t\t/.test(l) || !l) continue; const t = l.trim().split(' ');
    if (l[0] != '\t') { oc = t[0].replaceAll('/', '.'); inter[oc] = t[1]; } else if (t[1][0] == '(') (inter[`${oc} m ${t[0]}`] ??= []).push([t[1], t[2]]); else (inter[`${oc} f ${t[0]}`] ??= []).push(['', t[1]]);
  } else for (const l of unzip(tinyJar, 'mappings/mappings.tiny').split('\n')) { const t = l.split('\t'); if (t[0] == 'c') { oc = t[1].replaceAll('/', '.'); inter[oc] = t[2]; } else if (t[1] == 'f' || t[1] == 'm') (inter[`${oc} ${t[1]} ${t[3]}`] ??= []).push([t[2], t[4]]); }
  for (const w of ['Minecraft', ...WANT]) {
    let r; if (!w.includes('.')) r = inter[simple[w]];
    else { const meth = w.endsWith('()'); r = [...new Set((obf[w] ?? []).flatMap(([o, n, args, ret]) => (inter[`${o} ${meth ? 'm' : 'f'} ${n}`] ?? []).filter(([d]) => !meth || (d.slice(1, d.indexOf(')')).match(/\[*(?:L[^;]+;|[A-Z])/g) ?? []).length == (args ? args.split(',').length : 0)).map(([d, i]) => `${i}${meth ? '(' + args.split('.').pop() + ')' : ''}:${ret.split('.').pop()}`)))].join('|') || '-'; }
    ((seen[w] ??= {})[r] ??= []).push(v.id);
  }
}));
const cmp = (a, b) => a.localeCompare(b, undefined, { numeric: true });
for (const [w, r] of Object.entries(seen)) console.log(w.padEnd(38), Object.entries(r).map(([n, vs]) => { vs.sort(cmp); return `${n} [${vs.length > 1 ? vs[0] + '..' + vs.at(-1) : vs[0]} ${vs.length}]`; }).join('  '));
