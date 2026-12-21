"""Genera los recursos de Sky-Mon (sprites, fondos, objetos y datos) a partir del proyecto del vpet ESP32.
Uso: python3 make_assets.py <carpeta DigimonVPet_C6> <carpeta sd dvp> <salida assets>"""
import os, shutil, glob, re, sys, json, struct
from PIL import Image
FW, SD, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
G = os.path.join(FW, 'src', 'Game')

def rgb565(c): return ((c >> 11) * 255 // 31, ((c >> 5) & 63) * 255 // 63, (c & 31) * 255 // 31)

def dspr(path):
    d = open(path, 'rb').read()
    w, h, fr = d[5], d[6], d[7]; nc = struct.unpack_from('<H', d, 8)[0]; o = 10
    pal = struct.unpack_from('<%dH' % nc, d, o); o += 2 * nc
    durs = struct.unpack_from('<%dH' % fr, d, o); o += 2 * fr
    out = []
    for f in range(fr):
        idx = d[o:o + w * h]; o += w * h
        im = Image.new('RGBA', (w, h))
        im.putdata([(0, 0, 0, 0) if i == 0 else rgb565(pal[i]) + (255,) for i in idx])
        out.append((im, durs[f]))
    return out

# ---- sprites de cada Digimon (todas las animaciones)
ANIMS = ['idle', 'walk', 'eat', 'sleep', 'attack', 'win']
index = {}
for name in sorted(os.listdir(SD)):
    if not name.isdigit(): continue
    i = int(name); entry = {}
    for a in ANIMS:
        p = os.path.join(SD, name, a + '.bin')
        if not os.path.exists(p): continue
        fr = dspr(p)[:6]
        os.makedirs(os.path.join(OUT, 'sprites', str(i)), exist_ok=True)
        for k, (im, du) in enumerate(fr): im.save(os.path.join(OUT, 'sprites', str(i), '%s_%d.png' % (a, k)))
        entry[a] = [du for _, du in fr]
    index[i] = entry
json.dump(index, open(os.path.join(OUT, 'sprites', 'index.json'), 'w'))

# ---- fondos
os.makedirs(os.path.join(OUT, 'bg'), exist_ok=True)
for f in sorted(os.listdir(os.path.join(SD, 'bg'))):
    if f.endswith('.bin'): dspr(os.path.join(SD, 'bg', f))[0][0].convert('RGB').save(os.path.join(OUT, 'bg', f[:-4] + '.png'))
# fondos de casa nuevos (pixel art limpio, a su resolucion nativa): sustituyen a los home_ del vpet
for f in glob.glob(os.path.join(OUT, 'bg', 'home_*.png')): os.remove(f)
for f in sorted(glob.glob(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'bg_home', 'home_*.png'))):
    shutil.copy(f, os.path.join(OUT, 'bg', os.path.basename(f)))

# ---- objetos (comida, medicina, caca, huevos, digimentales)
src = open(os.path.join(G, 'ItemSprites.h')).read()
os.makedirs(os.path.join(OUT, 'items'), exist_ok=True)
pals = {m.group(1): [int(x, 16) for x in re.findall(r'0x([0-9A-Fa-f]+)', m.group(2))] for m in re.finditer(r'(\w+)_PAL\[\d*\]\s*=\s*\{([^}]*)\}', src)}
pxs = {m.group(1): [int(x) for x in re.findall(r'\d+', m.group(2))] for m in re.finditer(r'(\w+)_PX\[\d*\]\s*=\s*\{([^}]*)\}', src)}
for m in re.finditer(r'static const ItemSprite (\w+) = \{(\d+), (\d+),', src):
    n, w, h = m.group(1), int(m.group(2)), int(m.group(3))
    if n not in pals or n not in pxs: continue
    im = Image.new('RGBA', (w, h))
    im.putdata([(0, 0, 0, 0) if i == 0 else rgb565(pals[n][i]) + (255,) for i in pxs[n][:w * h]])
    im.save(os.path.join(OUT, 'items', n.lower().replace('item_', '') + '.png'))

# ---- datos del juego
evo = json.load(open(os.path.join(FW, 'herramientas', 'evolutions.json')))
digi = [{'id': e['id'], 'n': e['name'], 's': e['stage'], 'a': e.get('attr', ''),
         'ev': [{'to': x['to'], 'c': x['cond'], 't': x.get('text', '')} for x in e['evolutions']]} for e in evo]
a = open(os.path.join(G, 'AreaData.h')).read()
pool = [int(x) for x in re.search(r'AREA_POOL\[\]\s*=\s*\{([^}]*)\}', a).group(1).split(',')]
areas = []
for m in re.finditer(r'\{"([^"]+)", "([^"]*)", (\d+), (\d+), (\d+), (\d+)\}', a):
    f, c = int(m.group(4)), int(m.group(5))
    areas.append({'name': m.group(1), 'field': m.group(2), 'boss': int(m.group(3)), 'pool': pool[f:f + c], 'stage': int(m.group(6))})
att = open(os.path.join(G, 'AttackData.h')).read()
colors = [[int(x, 16) for x in row] for row in re.findall(r'\{0x([0-9A-F]{4}), 0x([0-9A-F]{4}), 0x([0-9A-F]{4})\}', att)]
icons = [[int(x, 16) for x in re.findall(r'0x([0-9A-F]{4})', row)] for row in re.findall(r'\{((?:0x[0-9A-F]{4},?){16})\}', att)]
dattack = [[int(m.group(1)), m.group(2)] for m in re.finditer(r'\{(\d+), ELEM_(\w+)\}', att)]
elems = re.search(r'enum AttackElem : uint8_t \{([^}]*)\}', att).group(1)
elems = [e.strip().replace('ELEM_', '') for e in elems.split(',')]
data = {'digi': digi, 'eggs': list(range(14)), 'areas': areas, 'armor': [[42, 2, 77]],
        'jogress': [[120, 111, 123], [118, 113, 129], [63, 59, 84]],
        'attack': {'icons': icons, 'colors565': colors, 'elems': elems, 'digi': [[ic, elems.index(el)] for ic, el in dattack]}}
json.dump(data, open(os.path.join(OUT, 'data.json'), 'w'), ensure_ascii=False)
print('digimon', len(index), 'zonas', len(areas), 'iconos', len(icons), 'objetos', len(os.listdir(os.path.join(OUT, 'items'))))
