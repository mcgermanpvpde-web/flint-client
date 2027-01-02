"""Zeichnet Umhänge, Flügel und Haustiere und schreibt sie nach agent/src/main/resources/flint/kosmetik.txt. Launcher und Spiel lesen dieselbe Datei.
Aufruf: python -I dev/kosmetik.py [vorschau.png]"""
import base64, json, math, os, struct, sys, zlib

HIER = os.path.dirname(os.path.abspath(__file__))

def zufall(x, y, s=0):
    h = (x * 374761393 + y * 668265263 + s * 1274126177) & 0xffffffff
    h = (h ^ h >> 13) * 1274126177 & 0xffffffff
    return ((h ^ h >> 16) & 0xffff) / 65535

def misch(a, b, t):
    t = max(0, min(1, t))
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))

def verlauf(stufen, t):
    for (t0, a), (t1, b) in zip(stufen, stufen[1:]):
        if t <= t1: return misch(a, b, (t - t0) / (t1 - t0))
    return stufen[-1][1]

def f(h): return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))

def bild(zeilen, farben, grund):
    """Muster aus Buchstaben, Punkt = Grundfarbe"""
    return lambda x, y: farben.get(zeilen[y][x]) and f(farben[zeilen[y][x]]) or grund(x, y)

# ---- Umhänge: 10 breit, 16 hoch. t läuft in BILDER Schritten von 0 bis 1 und dann wieder von vorn, am Ende muss also alles wie am Anfang aussehen ----

BILDER = 16

def welle(t, versatz=0): return math.sin(2 * math.pi * (t + versatz))

def flamme(x, y, t):
    hoch = [6, 9, 7, 11, 13, 12, 9, 11, 7, 5][x] + 1.3 * welle(t, x * .37) + .9 * welle(2 * t, x * .61); d = y - (16 - hoch)
    if d < 0 and x % 3 == 1 and y == int(12 - 14 * ((t + x * .29) % 1)): return f('ff8a3a') # Funken steigen auf
    if d < 0: return misch(f('1d1715'), f('2b201c'), y / 15 + zufall(x, y) * .2)
    return verlauf([(0, f('a82a12')), (.3, f('f2622e')), (.65, f('ffa24d')), (1, f('ffe08a'))], d / hoch)

def nacht(x, y, t):
    if (x - 6.5) ** 2 + (y - 3.5) ** 2 < 5.5 and (x - 7.7) ** 2 + (y - 2.7) ** 2 > 3.6: return f('fff1c2')
    if y > 11 + 1.6 * math.sin(x * .9): return f('0a0f1f')
    himmel = misch(f('101a3a'), f('34427c'), y / 13)
    return misch(himmel, f('dfe8ff'), .6 + .4 * welle(t, zufall(x, y, 5))) if zufall(x, y, 4) > .93 else himmel

def galaxie(x, y, t):
    a = math.atan2(y - 7.5, (x - 4.5) * 1.3) - math.pi * t; r = math.hypot(y - 7.5, (x - 4.5) * 1.3)
    if r < 1.3: return f('fff3e0')
    arm = (.5 + .5 * math.cos(2 * a - r * .9)) * max(0, 1 - r / 10); farbe = verlauf([(0, f('140a2e')), (.35, f('4a1f8a')), (.65, f('b04ad0')), (1, f('ff9fe0'))], arm + zufall(x, y) * .12)
    return misch(farbe, f('ffffff'), .65 + .35 * welle(t, zufall(x, y, 3))) if zufall(x, y, 9) > .94 else farbe

def ozean(x, y, t):
    w = y + 1.3 * math.sin(x * .75 + y * .25) - 4 * t; z = w % 4
    return f('e9fbff') if z < .8 and y > 1 else misch(verlauf([(0, f('5fd4e8')), (.5, f('1f86c4')), (1, f('0c2f6b'))], y / 15), f('ffffff'), .12 * (z < 1.8))

def lava(x, y, t):
    riss = abs(math.sin(x * .62 + math.sin(y * .5) * 1.5 + .35 * welle(t)) + .5 * math.sin(y * .75 + x * .3 - 2 * math.pi * t)); glut = .05 * welle(t, y * .04)
    if riss < .2 + glut: return f('ffe27a')
    if riss < .48 + glut: return f('ff8a1f')
    return f('8c2410') if riss < .68 + glut else misch(f('1c1416'), f('3a2a2c'), zufall(x, y))

KIRSCHE = ['..........', '.r......b.', 'rpr....bb.', '.r.b..bb..', '...bbbb...', '....bb.r..', '.r..b.rpr.', 'rpr.bb.r..', '.r.bb.....', '..bb......', '..b..r....', '..b.rpr...', '..b..r....', '..........', '..........', '..........']
def kirsche(x, y, t):
    for n, (sx, sy) in enumerate(((1, 3), (4, 12), (6, 7), (8, 0), (9, 10))): # Blütenblätter fallen
        if y == int(sy + 16 * t) % 16 and x == round(sx + .9 * welle(t, n * .3)) % 10: return f('fff4f9')
    return bild(KIRSCHE, dict(r='ffffff', p='ff6fa5', b='6b4030'), lambda x, y: misch(f('ffb3cf'), f('f38ab4'), y / 15))(x, y)

def eis(x, y):
    k = (x + y) % 7, (x - y) % 5
    return f('ffffff') if k[0] == 0 else f('d8f4ff') if k[1] == 0 else misch(f('a9def5'), f('4d9ed6'), y / 15 + .25 * (zufall((x + y) // 7, (x - y) // 5) - .5))

def regenbogen(x, y): return [f(c) for c in ('e8384f', 'ff8b2c', 'ffd23f', '4cc35a', '2f9be8', '5a5fe0', 'a04fd6', 'e85fb4')][min(7, int(y + .8 * math.sin(x * .7) + .5) // 2)]

KRONE = ['gggggggggg', 'g........g', 'g........g', 'g........g', 'g.y.yy.y.g', 'g.y.yy.y.g', 'g.yyyyyy.g', 'g.yryyry.g', 'g.yyyyyy.g', 'g........g', 'g........g', 'g........g', 'g........g', 'gwwwwwwwwg', 'wwkwwwwkww', 'wwwwkwwwww']
krone = bild(KRONE, dict(g='d9a520', y='ffd75e', r='3fa7ff', w='f4f0e8', k='2a2522'), lambda x, y: misch(f('b3152f'), f('7a0d22'), y / 15 + .15 * (x % 3 == 0)))

OTTER = ['..........', '.h......h.', '.hhhhhhhh.', 'hhhhhhhhhh', 'hkhhhhhhkh', 'hkhhwwhhkh', 'hhwwnnwwhh', 'hwwwnnwwwh', '.wwwwwwww.', '..hwwwwh..', '..........', 'b..b...b..', 'bbbbb.bbbb', 'bcbbbbbcbb', 'bbbcbbbbbb', 'bbbbbbcbbb']
otter = bild(OTTER, dict(h='8a5a38', k='1c120c', w='ecd2ae', n='2b1a12', b='3fa0cf', c='8fd6f0'), lambda x, y: misch(f('f7c978'), f('f08f5a'), y / 11))

# Die drei hier gibt es nur für Spieler aus vermittler/src/freigaben.json.
def glanz(x, y, t, breit=1.6): d = abs((x + y * .6) - (-4 + 24 * t)); return max(0, 1 - d / breit) # ein Lichtstreif läuft einmal quer darüber

POKAL = ['gggggggggg', 'g........g', 'g..yyyy..g', 'gyyyyyyyyg', 'gy.yhyy.yg', 'gy.yhyy.yg', 'g.yyhyyy.g', 'g..yyyy..g', 'g...yy...g', 'g...yy...g', 'g..dddd..g', 'g.dddddd.g', 'g........g', 'g.w.ww.w.g', 'g..w..w..g', 'gggggggggg']
def meister(x, y, t): return misch(bild(POKAL, dict(g='c8921c', y='ffcf4a', h='fff3c0', d='8a5a12', w='ffe08a'), lambda x, y: misch(f('123a5c'), f('0a1a30'), y / 15))(x, y), f('ffffff'), .75 * glanz(x, y, t))

STERN = ['..........', '....ss....', '....ss....', '...ssss...', 'ssssssssss', '.ssshhsss.', '..shhhhs..', '..ssssss..', '.sss..sss.', '.ss....ss.', '..........', '.k..kk..k.', '..k.kk.k..', '...kkkk...', '..........', '..........']
def legende(x, y, t):
    grund = misch(verlauf([(0, f('2a0f4a')), (.5, f('5b1a7a')), (1, f('1a0a2e'))], y / 15), f('c86bff'), .22 * (1 + welle(t, x * .05 + y * .08)) / 2 + .1 * zufall(x, y, 2))
    return misch(bild(STERN, dict(s='ffd75e', h='fff6d0', k='d99a2b'), lambda x, y: grund)(x, y), f('ffffff'), .35 * (1 + welle(t)) / 2 if STERN[y][x] in 'sh' else 0)

FLINT = ['oooooooooo', 'o........o', 'o.ffffff.o', 'o.ffffff.o', 'o.ff.....o', 'o.ff.....o', 'o.fffff..o', 'o.fffff..o', 'o.ff.....o', 'o.ff.....o', 'o.ff.....o', 'o.ff.....o', 'o........o', 'o........o', 'o........o', 'oooooooooo']
def team(x, y, t): return misch(bild(FLINT, dict(o='f2762e', f='ffa24d'), lambda x, y: misch(f('2b201c'), f('14100e'), y / 15 + .1 * zufall(x, y)))(x, y), f('fff1d6'), .8 * glanz(x, y, t) * (FLINT[y][x] != '.'))

# Zahl am Ende: Bilder in der Sekunde. Ohne Zahl bleibt das Muster ruhig, der Stoff weht trotzdem.
UMHÄNGE = [('flamme', 'Flamme', flamme, 9), ('nacht', 'Mondnacht', nacht, 6), ('galaxie', 'Galaxie', galaxie, 5), ('ozean', 'Ozean', ozean, 7), ('lava', 'Lava', lava, 5), ('kirsche', 'Kirschblüte', kirsche, 5), ('eis', 'Eis', eis), ('regenbogen', 'Regenbogen', regenbogen), ('krone', 'König', krone), ('otter', 'Otter', otter)]
SONDER = [('meister', 'Turniersieger', meister, 7), ('legende', 'Legende', legende, 7), ('team', 'Flint-Team', team, 7)]

# ---- Flügel: 16 breit, 18 hoch, x = 0 am Rücken, zeigt nach außen ----

def federn(stufen, rand):
    def male(x, y):
        oben = 6 - 5.6 * math.sin(min(1, x / 11) * math.pi / 2) + max(0, x - 12) * .9
        unten = 9.5 + 7.5 * math.sin(min(1, (x + 1) / 10) * math.pi / 2) - max(0, x - 9) * 1.35 + (.9 if x % 2 else -.5)
        if y < oben or y > unten: return None
        if y - oben < 1.1: return f(rand)
        t = (y - oben) / max(1, unten - oben)
        return misch(verlauf(stufen, t), f(rand), .28 * (x % 2 == 0 and t > .45) + .2 * (abs(t - .45) < .06))
    return male

def drache(x, y):
    spitzen = [(15, 2), (14, 11), (9, 15), (4, 15)]; bein = 99
    for a, b in spitzen: # Knochen von der Schulter aus
        sx, sy = (3, 2) if b != 2 else (0, 5); l = math.hypot(a - sx, b - sy); t = max(0, min(1, ((x - sx) * (a - sx) + (y - sy) * (b - sy)) / l / l)); bein = min(bein, math.hypot(x - sx - t * (a - sx), y - sy - t * (b - sy)))
    if bein < .62: return f('2b1013')
    if y < 5 - x * .28 or y < 2: return None
    rand = 15 - 2.6 * abs(math.sin((x + 1) / 5 * math.pi)) - max(0, x - 9) * .75
    return misch(f('c2283a'), f('6b1020'), y / 15 + zufall(x, y) * .15) if y < rand and x < 15 else None

def falter(x, y):
    o = ((x - 7.5) / 7.8) ** 2 + ((y - 5.2) / 5.4) ** 2; u = ((x - 5) / 5.4) ** 2 + ((y - 12.6) / 4.8) ** 2; r = min(o, u)
    if r > 1: return None
    if r > .74: return f('1a1420')
    if (x - 10) ** 2 + (y - 4) ** 2 < 3 or (x - 5) ** 2 + (y - 13) ** 2 < 2: return f('fff6d8')
    return misch(f('36c9e8'), f('5a48d8'), r + (y > 9) * .25)

def fee(x, y):
    o = ((x - 7) * .8 + (y - 5) * .6, (y - 5) * .8 - (x - 7) * -.6); a = (x - 7.5, y - 5.5); p = a[0] * .86 - a[1] * .5; q = a[0] * .5 + a[1] * .86
    r = (p / 8.3) ** 2 + (q / 3.6) ** 2; c = (x - 5.5, y - 12); p2 = c[0] * .8 + c[1] * .6; q2 = -c[0] * .6 + c[1] * .8; r = min(r, (p2 / 6.4) ** 2 + (q2 / 2.7) ** 2)
    if r > 1: return None
    return f('ffffff') if r > .7 else misch(f('b8ffe6'), f('f2b8ff'), x / 13) if (x + y) % 4 else f('e4fff6')

FLÜGEL = [('engel', 'Engel', federn([(0, f('ffffff')), (.5, f('f2f5fb')), (1, f('c9d4ea'))], 'aebbd6')), ('drache', 'Drache', drache), ('phoenix', 'Phönix', federn([(0, f('ffe98a')), (.4, f('ffa23a')), (.75, f('f2502a')), (1, f('a01a24'))], 'ffd24a')),
    ('falter', 'Schmetterling', falter), ('fee', 'Fee', fee), ('rabe', 'Rabe', federn([(0, f('2c2b3a')), (.5, f('1b1a26')), (1, f('4a2f7a'))], '0e0d15'))]

# ---- Haustiere: Teile mit Drehpunkt, Quader (x y z breit hoch tief Farbe). Boden ist y = 0, vorn ist -z ----

def beine(x, v, h, hoch, farbe, pfote, dick=2):
    return [(n, (sx * x, hoch, z), [(sx * x - dick / 2, 1, z - dick / 2, dick, hoch - 1, dick, farbe), (sx * x - dick / 2, 0, z - dick / 2, dick, 1, dick, pfote)]) for n, sx, z in (('beinVR', -1, v), ('beinVL', 1, v), ('beinHR', -1, h), ('beinHL', 1, h))]

def augen(x, y, z, farbe='17120f', w=1, h=1): return [(-x - w, y, z - .15, w, h, .2, farbe), (x, y, z - .15, w, h, .2, farbe)]

TIERE = [
    ('fuchs', 'Fuchs', 'laeuft', [
        ('rumpf', (0, 5, 0), [(-2.5, 3, -3.5, 5, 4.5, 8, 'e8762c'), (-1.5, 2.8, -3.3, 3, .4, 7.4, 'fff3e2')]),
        ('kopf', (0, 7, -3.5), [(-3, 5.5, -8, 6, 5, 5, 'f08236'), (-3.05, 5.4, -8.1, 2, 2.4, 3, 'fff3e2'), (1.05, 5.4, -8.1, 2, 2.4, 3, 'fff3e2'), (-1, 5.5, -10.5, 2, 2, 2.6, 'fff3e2'), (-.5, 6.8, -10.8, 1, .9, .5, '201512'), (-3, 10.5, -6.5, 2, 2, 1, 'f08236'), (1, 10.5, -6.5, 2, 2, 1, 'f08236'), (-2.7, 12, -6.5, 1.3, 1, .9, '2a1a14'), (1.4, 12, -6.5, 1.3, 1, .9, '2a1a14')] + augen(1.1, 7.9, -8)),
        ('schwanz', (0, 6, 4.5), [(-1, 5, 4, 2, 2, 2, 'e8762c'), (-1.75, 4.5, 5.5, 3.5, 3.5, 5, 'f08236'), (-1.5, 4.8, 10.5, 3, 3, 2, 'fff3e2')]), *beine(1.5, -2.3, 3.2, 3.5, 'c95f22', '2a1a14')]),
    ('katze', 'Katze', 'laeuft', [
        ('rumpf', (0, 5, 0), [(-2, 3.5, -3.5, 4, 4, 8, '5c5f6e'), (-1.5, 3.3, -3.6, 3, 3.6, 1, 'f4f4f6'), (-2.05, 6, -1.5, 4.1, 1.55, 1, '3e404c'), (-2.05, 6, 1, 4.1, 1.55, 1, '3e404c')]),
        ('kopf', (0, 7.5, -3.5), [(-2.5, 6.5, -7.5, 5, 4.5, 4.5, '646878'), (-1.5, 6.5, -8.2, 3, 1.8, 1, 'f4f4f6'), (-.5, 7.8, -8.4, 1, .6, .4, 'f08aa0'), (-2.5, 11, -6, 1.6, 1.5, 1, '5c5f6e'), (.9, 11, -6, 1.6, 1.5, 1, '5c5f6e'), (-2, 11, -6.1, .8, .9, .3, 'f0a8b8'), (1.3, 11, -6.1, .8, .9, .3, 'f0a8b8')] + augen(.9, 8.6, -7.5, '7fe08a', 1.1, 1.2) + augen(1.25, 8.6, -7.6, '10130f', .4, 1.2)),
        ('schwanz', (0, 7, 4.3), [(-.6, 6.3, 4.2, 1.2, 1.2, 5, '5c5f6e'), (-.6, 6.3, 9, 1.2, 4, 1.2, '5c5f6e'), (-.65, 10, 8.95, 1.3, 1.4, 1.3, 'f4f4f6')]), *beine(1.2, -2.6, 3.4, 4, '5c5f6e', 'f4f4f6', 1.6)]),
    ('pinguin', 'Pinguin', 'laeuft', [
        ('rumpf', (0, 2, 0), [(-3, 1, -2.5, 6, 7, 5, '20283a'), (-2.3, 1.2, -2.8, 4.6, 6.3, .6, 'fbfcff')]),
        ('kopf', (0, 8, 0), [(-2.5, 8, -2.6, 5, 4, 5, '262f44'), (-2.1, 8.1, -2.9, 1.9, 2.5, .6, 'fbfcff'), (.2, 8.1, -2.9, 1.9, 2.5, .6, 'fbfcff'), (-1, 8.6, -4.4, 2, 1, 2, 'ffa730'), (-2.7, 7.4, -2.9, 5.4, 1.1, 5.6, 'e0402c'), (1.2, 4.4, -3.3, 1.4, 3.2, .7, 'e0402c')] + augen(.9, 9.3, -2.95)),
        ('fluegelR', (-3, 7.5, 0), [(-3.9, 2.5, -1.5, 1, 5, 3, '1a2130')]), ('fluegelL', (3, 7.5, 0), [(2.9, 2.5, -1.5, 1, 5, 3, '1a2130')]),
        ('beinVR', (-1.5, 1.2, 0), [(-2.6, 0, -3.3, 2.2, 1, 4, 'ff9a24')]), ('beinVL', (1.5, 1.2, 0), [(.4, 0, -3.3, 2.2, 1, 4, 'ff9a24')])]),
    ('drache', 'Minidrache', 'fliegt', [
        ('rumpf', (0, 5, 0), [(-2.5, 3, -3, 5, 5, 7, '3fae6a'), (-1.8, 2.8, -3.2, 3.6, 4.4, 6.6, 'f2e2a0'), (-.5, 8, -2, 1, 1.2, 1.2, 'f4a63a'), (-.5, 8, .5, 1, 1.2, 1.2, 'f4a63a')]),
        ('kopf', (0, 8, -3), [(-2.5, 7, -7, 5, 4.6, 5, '48c078'), (-1.8, 7, -9.2, 3.6, 2.4, 2.4, '5ad08a'), (-1.2, 8.8, -9.4, .7, .5, .4, '1d5c38'), (.5, 8.8, -9.4, .7, .5, .4, '1d5c38'), (-2.2, 11.4, -4.2, 1, 2.2, 1, 'fff0c8'), (1.2, 11.4, -4.2, 1, 2.2, 1, 'fff0c8')] + augen(1, 9.3, -7, 'ffffff', 1.3, 1.5) + augen(1, 9.3, -7.1, '241018', .8, 1.2)),
        ('schwanz', (0, 4.5, 4), [(-1.2, 3.5, 3.8, 2.4, 2.4, 3.5, '3fae6a'), (-.8, 3.8, 7.2, 1.6, 1.6, 3.2, '3fae6a'), (-1.5, 3.9, 10.2, 3, 1.4, 1.6, 'f4a63a')]),
        ('fluegelR', (-2.3, 7.5, 0), [(-9, 7.3, -2, 7, .6, 1, '2c8450'), (-8.6, 7.4, -1, 6.6, .3, 4, 'f4a63a')]), ('fluegelL', (2.3, 7.5, 0), [(2, 7.3, -2, 7, .6, 1, '2c8450'), (2, 7.4, -1, 6.6, .3, 4, 'f4a63a')]), *beine(1.6, -1.8, 2.8, 3.2, '379c5e', 'fff0c8', 1.8)]),
    ('geist', 'Geist', 'fliegt', [
        ('rumpf', (0, 5, 0), [(-3.5, 3, -3.5, 7, 7.5, 7, 'eef4ff'), (-2.8, 10.5, -2.8, 5.6, 1, 5.6, 'f8fbff'), (-3.5, 1.6, -3.5, 2, 1.5, 2, 'dbe6fb'), (1.5, 1.2, -3.5, 2, 1.9, 2, 'dbe6fb'), (-1, 1.2, 1.5, 2, 1.9, 2, 'dbe6fb'), (-3.5, 1.9, .5, 2, 1.2, 2, 'dbe6fb'), (1.5, 1.7, .8, 2, 1.4, 2, 'dbe6fb'), (-2.9, 5.6, -3.65, 1.2, .8, .2, 'ffb3c8'), (1.7, 5.6, -3.65, 1.2, .8, .2, 'ffb3c8'), (-.5, 5.2, -3.65, 1, 1.2, .2, '2a3350')] + augen(.8, 6.8, -3.5, '2a3350', 1.2, 1.9)),
        ('fluegelR', (-3.5, 6.5, 0), [(-5.3, 5.5, -1, 2, 1.6, 2, 'eef4ff')]), ('fluegelL', (3.5, 6.5, 0), [(3.3, 5.5, -1, 2, 1.6, 2, 'eef4ff')])]),
    ('biene', 'Biene', 'fliegt', [
        ('rumpf', (0, 5, 0), [(-3, 2.5, -4, 6, 5.5, 2.4, 'ffc93c'), (-3.05, 2.45, -1.6, 6.1, 5.6, 1.7, '33241c'), (-3, 2.5, .1, 6, 5.5, 1.7, 'ffc93c'), (-3.05, 2.45, 1.8, 6.1, 5.6, 1.6, '33241c'), (-2.5, 3, 3.4, 5, 4.5, 1.2, 'ffc93c'), (-.3, 4.8, 4.6, .6, .6, 1.4, '33241c'), (-1.9, 8, -4.3, .6, 1.6, .6, '33241c'), (1.3, 8, -4.3, .6, 1.6, .6, '33241c'), (-2.1, 9.4, -4.8, 1, 1, 1, '33241c'), (1.1, 9.4, -4.8, 1, 1, 1, '33241c'), (-.7, 3.6, -4.15, 1.4, .5, .2, '33241c'), (-2.7, 3.7, -4.15, 1, .7, .2, 'ff9a7a'), (1.7, 3.7, -4.15, 1, .7, .2, 'ff9a7a')] + augen(1, 4.9, -4, '241a16', 1.3, 1.6) + augen(1.5, 5.7, -4.1, 'ffffff', .6, .6)),
        ('fluegelR', (-1, 8, -1), [(-7, 8, -2.5, 6, .3, 3.6, 'e6f6ff')]), ('fluegelL', (1, 8, -1), [(1, 8, -2.5, 6, .3, 3.6, 'e6f6ff')])]),
]

# ---- Der Otter: das Blockbench-Modell von Nocsy und Joshua aus launcher/otter.json, Punkt für Punkt ----

def png(daten):
    """Liest ein PNG mit 8 Bit RGBA ohne Zeilensprung: (x, y) -> Farbe oder None"""
    i, roh = 8, b''
    while i < len(daten):
        n, art = struct.unpack('>I4s', daten[i:i + 8]); stück = daten[i + 8:i + 8 + n]; i += 12 + n
        if art == b'IHDR': b, h, *rest = struct.unpack('>IIBBBBB', stück); assert rest == [8, 6, 0, 0, 0]
        elif art == b'IDAT': roh += stück
    roh, zeilen, davor = zlib.decompress(roh), [], bytes(4 * b)
    for y in range(h):
        wie, z = roh[y * (4 * b + 1)], bytearray(roh[y * (4 * b + 1) + 1:(y + 1) * (4 * b + 1)])
        for k in range(4 * b):
            l, o, lo = z[k - 4] if k > 3 else 0, davor[k], davor[k - 4] if k > 3 else 0
            z[k] = z[k] + [0, l, o, (l + o) // 2, min((l, o, lo), key=lambda c: abs(l + o - lo - c))][wie] & 255
        zeilen.append(z); davor = z
    return lambda x, y: tuple(zeilen[y][4 * x:4 * x + 3]) if zeilen[y][4 * x + 3] > 127 else None

# Ecke links oben, nach rechts, nach unten, je als Anteil des Quaders. Wie Szene.Seiten im Launcher.
SEITEN = dict(south=((0, 1, 1), (1, 0, 0), (0, -1, 0)), north=((1, 1, 0), (-1, 0, 0), (0, -1, 0)), east=((1, 1, 1), (0, 0, -1), (0, -1, 0)), west=((0, 1, 0), (0, 0, 1), (0, -1, 0)), up=((0, 1, 0), (1, 0, 0), (0, 0, 1)), down=((0, 0, 1), (1, 0, 0), (0, 0, -1)))

def blockbench(datei, namen):
    """Teile wie bei TIERE, aber statt Quadern Flächen: (Ecke, ein Punkt nach rechts, ein Punkt nach unten, Zeilen mit Farben)"""
    with open(datei, encoding='utf-8') as d: j = json.load(d)
    farbe = png(base64.b64decode(j['textures'][0]['source'].split(',')[1])); quader = {e['uuid']: e for e in j['elements']}; teile = {}
    def dreh(p, um, w, ort):
        p = [a - b * ort for a, b in zip(p, um)]
        for i in range(3):
            a, b, s, c = (i + 1) % 3, (i + 2) % 3, math.sin(math.radians(w[i])), math.cos(math.radians(w[i])); p[a], p[b] = p[a] * c - p[b] * s, p[a] * s + p[b] * c
        return [a + b * ort for a, b in zip(p, um)]
    def gehe(n, teil, eltern):
        e = quader[n] if isinstance(n, str) else n; kette = ([(e['origin'], e['rotation'])] if 'rotation' in e else []) + eltern
        if e is n:
            if n['name'] == 'hitbox': return
            if n['name'] in namen: teil = namen[n['name']]; teile[teil] = (teil, tuple(n['origin']), [])
            for kind in n['children']: gehe(kind, teil, kette)
            return
        dick = e.get('inflate', 0); von = [v - dick for v in e['from']]; g = [b + dick - v for b, v in zip(e['to'], von)]
        for seite, (o, u, v) in SEITEN.items():
            flach = [max(a, .02) for a in g] # Blätter ohne Dicke: Vorder- und Rückseite dürfen nicht aufeinander liegen
            if (fläche := e['faces'][seite]).get('texture') is None or any(g[i] == 0 for i in range(3) if u[i] or v[i]): continue
            x0, y0, x1, y1 = map(round, fläche['uv']); b, h = abs(x1 - x0), abs(y1 - y0); assert b and h and 'rotation' not in fläche
            p, rechts, runter = ([a * m / t for a, m in zip(k, flach)] for k, t in ((o, 1), (u, b), (v, h))); p = [a + w for a, w in zip(p, von)]
            for um, w in kette: p, rechts, runter = dreh(p, um, w, 1), dreh(rechts, um, w, 0), dreh(runter, um, w, 0)
            zeilen = [[farbe(x0 + x if x1 > x0 else x0 - 1 - x, y0 + y if y1 > y0 else y0 - 1 - y) for x in range(b)] for y in range(h)]
            if any(map(any, zeilen)): teile[teil][2].append((p, rechts, runter, zeilen))
    for n in j['outliner']: gehe(n, None, [])
    return list(teile.values())

OTTERTEILE = dict(body='rumpf', h_head='kopf', tail='schwanz', front_leg_left='beinVR', front_leg_right='beinVL', back_leg_left='beinHR', back_leg_right='beinHL') # im Modell ist links bei -x, bei Flint rechts

def main():
    hex_ = lambda c: '-' if c is None else '%02x%02x%02x' % c; z = ['# Erzeugt von dev/kosmetik.py, dort ändern']
    for id_, name, male, *tempo in UMHÄNGE + SONDER: z += ['', f'umhang {id_} {name} {(tempo or [1])[0]}' + ' sonder' * (id_ in [s[0] for s in SONDER])] + [' '.join(hex_(male(x, y, *wann)) for x in range(10)) for wann in ([(n / BILDER,) for n in range(BILDER)] if tempo else [()]) for y in range(16)]
    for id_, name, male in FLÜGEL: z += ['', f'fluegel {id_} {name}'] + [' '.join(hex_(male(x, y)) for x in range(16)) for y in range(18)]
    n = lambda v: ('%.3f' % (round(v, 3) + 0.)).rstrip('0').rstrip('.')
    for id_, name, gang, teile in [('otter', 'Otter', 'laeuft', blockbench(os.path.join(HIER, '..', 'launcher', 'otter.json'), OTTERTEILE))] + TIERE:
        z += ['', f'haustier {id_} {name} {gang}']
        for teil, punkt, formen in teile: z += [f'teil {teil} ' + ' '.join(map(n, punkt))] + [
            'quader ' + ' '.join(map(n, q[:6])) + ' ' + q[6] if len(q) == 7 else 'flaeche ' + ' '.join(n(v) for w in q[:3] for v in w) + f' {len(q[3][0])} ' + ' '.join(hex_(c) for r in q[3] for c in r) for q in formen]
    with open(os.path.join(HIER, 'sumi.txt'), encoding='utf-8') as d: z += d.read().rstrip('\n').split('\n') # Hüte, Rückenstücke und bewegliche Flügel aus dem Sumi Client, siehe LICENSE_sumi
    ziel = os.path.join(HIER, '..', 'agent', 'src', 'main', 'resources', 'flint', 'kosmetik.txt')
    with open(ziel, 'w', encoding='utf-8', newline='\n') as d: d.write('\n'.join(z) + '\n')
    if len(sys.argv) > 1:
        from PIL import Image
        g = 12; b = Image.new('RGB', (11 * 13 * g, (17 + 19) * g + 10), (48, 52, 56))
        for i, (_, _, m, *t) in enumerate(UMHÄNGE + SONDER): [b.paste(m(x, y, *[.5] * len(t)), ((i * 11 + x) * g, y * g, (i * 11 + x + 1) * g, (y + 1) * g)) for x in range(10) for y in range(16)]
        for i, (_, _, m) in enumerate(FLÜGEL): [b.paste(m(x, y), ((i * 18 + x) * g, (17 + y) * g, (i * 18 + x + 1) * g, (18 + y) * g)) for x in range(16) for y in range(18) if m(x, y)]
        b.save(sys.argv[1])

main()
