"""Mapa del mundo de Sky-Mon en pixel art, con la silueta de la provincia de Zaragoza.

Biomas: hielo al norte (Cinco Villas), bosque a la izquierda, llanura en el centro con el Ebro y la ciudad,
desierto abajo, lava a la derecha, y un mundo de nubes fuera del mapa arriba a la derecha.
Todo son colores de paleta (sin mezclas difuminadas): los cambios entre biomas van con tramado de pixeles.
Los objetos (arboles, pinos, montanas, cactus, rocas, volcanes) se dibujan grandes y sombreados pixel a pixel
con luz de arriba a la izquierda y contorno oscuro.

Saca assets/map/world.png (resolucion nativa, se amplia sin suavizar) y assets/map/nodes.json
(un punto por zona + emisores de particulas animadas que pinta la app).

Uso: python3 tools/worldmap/build.py mapa_zaragoza.png
"""
import sys, json, math
import numpy as np
from PIL import Image
from scipy import ndimage

SRC = sys.argv[1]
W, H = 384, 360
OX, OY, SW = 12, 13, 360                    # donde cae la provincia en el lienzo y su ancho
rng = np.random.default_rng(11)

def hexc(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))

# ------------------------------------------------------------------ silueta
src = np.array(Image.open(SRC).convert('RGB')).astype(int)
sh, sw = src.shape[:2]
m = ~((src[..., 0] > 232) & (src[..., 1] > 232) & (src[..., 2] > 232))
m = ndimage.binary_closing(m, iterations=3); m = ndimage.binary_fill_holes(m)
lab, n = ndimage.label(m); sz = ndimage.sum(m, lab, range(1, n + 1)); m = lab == 1 + int(np.argmax(sz))
SH = round(sh * SW / sw)
small = np.array(Image.fromarray((m * 255).astype(np.uint8)).resize((SW, SH), Image.BILINEAR)) > 127
land = np.zeros((H, W), bool); land[OY:OY + SH, OX:OX + SW] = small[:H - OY, :W - OX]
land = ndimage.binary_opening(land, iterations=1)

def to_px(u, v): return OX + u * SW, OY + v * SH

# ------------------------------------------------------------------ ruido
def noise(scale, octaves=3, seed=0):
    r = np.random.default_rng(seed)
    out = np.zeros((H, W)); amp = 1; tot = 0
    for o in range(octaves):
        gs = max(2, int(scale * 2 ** o))
        g = r.random((gs + 1, gs + 1))
        up = ndimage.zoom(g, ((H + 8) / (gs + 1), (W + 8) / (gs + 1)), order=3)[:H, :W]
        out += up * amp; tot += amp; amp *= 0.5
    out /= tot
    return (out - out.min()) / (out.max() - out.min())

n1, n2, n3, n4 = noise(5, 3, 1), noise(5, 3, 2), noise(12, 3, 3), noise(28, 2, 4)
yy, xx = np.mgrid[0:H, 0:W]
U = (xx - OX) / SW + (n1 - 0.5) * 0.07
V = (yy - OY) / SH + (n2 - 0.5) * 0.07
BAYER = np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]) / 16.0 + 1 / 32
bay = BAYER[yy % 4, xx % 4]

# ------------------------------------------------------------------ biomas (pesos suaves -> eleccion tramada por pixel)
ICE, FOREST, PLAIN, DESERT, LAVA = range(5)
def sstep(x, e, wdt):
    t = np.clip((x - e) / wdt + 0.5, 0, 1)
    return t * t * (3 - 2 * t)
BW = 0.16
w_ice = 1 - sstep(V, 0.41, BW)
w_lava = sstep(U, 0.60, BW) * (1 - w_ice)
w_des = sstep(V, 0.73, BW) * (1 - w_lava) * (1 - w_ice)
rest = (1 - w_ice) * (1 - w_lava) * (1 - sstep(V, 0.73, BW))
w_for = (1 - sstep(U, 0.37, BW)) * rest
w_pla = rest - w_for
WEIGHTS = np.stack([w_ice, w_for, w_pla, w_des, w_lava])
WEIGHTS /= WEIGHTS.sum(0, keepdims=True)
biome = WEIGHTS.argmax(0)                    # bioma "de verdad" (para el decorado)
# bioma pintado: cada pixel elige bioma por pesos con el umbral Bayer -> tramado limpio en las franjas de cambio
cum = np.cumsum(WEIGHTS, 0)
paint = (cum < bay[None]).sum(0).clip(0, 4)

PAL = {
    ICE:    ['#aebfc8', '#c2d2da', '#d5e2e8', '#e6eff2', '#f5f9fa'],
    FOREST: ['#4f5e26', '#5d6d2d', '#6c7c35', '#7b8b3d', '#8c9b47'],
    PLAIN:  ['#77742b', '#868333', '#95923b', '#a4a044', '#b2ae4f'],
    DESERT: ['#9c7f58', '#ab8d64', '#b99b71', '#c7a97e', '#d4b78c'],
    LAVA:   ['#3f231f', '#4b2a25', '#57312b', '#633831', '#704038'],
}
# paletas de paso (franjas entre biomas): hierba seca, nieve sobre hierba, ceniza, arena roja
TRANS = {
    'dry':   ['#837246', '#92804e', '#a18e57', '#b09c61', '#bea96b'],
    'slush': ['#8f9a7e', '#a1ab91', '#b4bea5', '#c8d0bb', '#dce2d2'],
    'ash':   ['#5a4630', '#664f36', '#72583c', '#7e6142', '#8a6a48'],
    'red':   ['#6e4232', '#7c4b39', '#8a5440', '#985d47', '#a6664e'],
}
def band(a, b): return np.clip(4 * WEIGHTS[a] * WEIGHTS[b], 0, 1)

img = np.zeros((H, W, 3), np.uint8)
# ---- mar digital
SEA = np.array([hexc(c) for c in ['#2f5058', '#36585f', '#3d6067', '#44686f', '#4c7077']])
sea_t = noise(10, 3, 9) * 0.7 + noise(48, 2, 10) * 0.3
sea_q = np.clip(np.floor(sea_t * 4.6 + (bay - 0.5) * 1.1), 0, 4).astype(int)
img[:] = SEA[sea_q]
grain = np.random.default_rng(5).random((H, W))

# ---- suelo: tono por ruido (tramado entre tonos) y paleta del bioma pintado
n5 = noise(70, 1, 12)
tone = (n3 * 0.55 + n4 * 0.25 + n5 * 0.2) * 4.0 + (grain - 0.5) * 0.9
shade = np.clip(np.floor(tone + (bay - 0.5) * 0.9 + 0.5), 0, 4).astype(int)
for b, pal in PAL.items():
    cols = np.array([hexc(c) for c in pal])
    sel = land & (paint == b)
    img[sel] = cols[shade[sel]]
for key, a, b in [('dry', FOREST, DESERT), ('dry', PLAIN, DESERT), ('slush', ICE, FOREST), ('slush', ICE, PLAIN),
                  ('ash', PLAIN, LAVA), ('ash', FOREST, LAVA), ('red', DESERT, LAVA)]:
    cols = np.array([hexc(c) for c in TRANS[key]])
    sel = land & (band(a, b) * 0.85 > bay) & ((paint == a) | (paint == b))
    img[sel] = cols[shade[sel]]
# hebras de hierba (2 pixeles claros) y vetas de nieve / arena: siempre colores de la paleta
tuft = land & np.isin(paint, [FOREST, PLAIN]) & (noise(50, 1, 41) > 0.68) & ((xx * 7 + yy * 13) % 9 == 0)
for y, x in zip(*np.where(tuft)):
    pal = PAL[int(paint[y, x])]
    img[y, x] = hexc(pal[4])
    if y > 0 and land[y - 1, x]: img[y - 1, x] = hexc(pal[3])
streak = land & (np.sin((xx * 0.42 + yy * 0.8) + n1 * 11) > 0.94)
img[streak & (paint == ICE)] = hexc('#ffffff')
img[streak & (paint == DESERT)] = hexc(PAL[DESERT][4])
img[streak & (paint == DESERT) & np.roll(streak, 1, 0)] = hexc(PAL[DESERT][1])

def put(x, y, c):
    x, y = int(round(x)), int(round(y))
    if 0 <= x < W and 0 <= y < H: img[y, x] = c if isinstance(c, tuple) else hexc(c)

def onland(x, y, pad=0):
    x, y = int(round(x)), int(round(y))
    if not (pad <= x < W - pad and pad <= y < H - pad): return False
    return bool(land[y - pad:y + pad + 1, x - pad:x + pad + 1].all())

def sprite(x, y, rows, cols):
    """rows: cadenas; cada letra es un color de cols, '.' transparente. (x,y) = pie del sprite"""
    h = len(rows); w = len(rows[0])
    for j, r in enumerate(rows):
        for i, ch in enumerate(r):
            if ch != '.': put(x - w // 2 + i, y - h + 1 + j, cols[ch])

def blit(x, y, spr):
    """spr: array HxWx4 (alfa 0/255). (x,y) = centro abajo"""
    h, w = spr.shape[:2]
    x0, y0 = int(x) - w // 2, int(y) - h + 1
    for j in range(h):
        for i in range(w):
            if spr[j, i, 3]:
                X, Y = x0 + i, y0 + j
                if 0 <= X < W and 0 <= Y < H: img[Y, X] = spr[j, i, :3]

def shadow(x, y, rx, ry):
    """sombra tramada en el suelo (oscurece lo que haya debajo)"""
    for j in range(-ry, ry + 1):
        for i in range(-rx, rx + 1):
            if (i / rx) ** 2 + (j / ry) ** 2 <= 1 and (i + j) % 2 == 0:
                X, Y = int(x + i), int(y + j)
                if 0 <= X < W and 0 <= Y < H and land[Y, X]:
                    img[Y, X] = (img[Y, X].astype(int) * 0.72).astype(np.uint8)

def outline_of(spr, col):
    edge = ndimage.binary_dilation(spr[..., 3] > 0) & (spr[..., 3] == 0)
    spr[edge, :3] = hexc(col); spr[edge, 3] = 255
    return spr

# ------------------------------------------------------------------ sprites grandes sombreados (luz arriba-izquierda)
LIGHT = np.array([-0.55, -0.65, 0.53]); LIGHT /= np.linalg.norm(LIGHT)

def shade_spheres(w, h, balls, ramp, outline, tex=0.0, seed=0):
    """union de esferas (cx,cy,r) -> sprite con los tonos de ramp tramados y contorno"""
    r_ = np.random.default_rng(seed)
    spr = np.zeros((h, w, 4), np.uint8)
    lev = np.full((h, w), -1.0)
    for j in range(h):
        for i in range(w):
            best = None
            for cx, cy, r in balls:
                dx, dy = (i + 0.5 - cx) / r, (j + 0.5 - cy) / r
                d2 = dx * dx + dy * dy
                if d2 <= 1:
                    z = math.sqrt(1 - d2)
                    if best is None or z * r + cy * 0.3 > best[0]:
                        best = (z * r + cy * 0.3, dx, dy, z)
            if best:
                _, dx, dy, z = best
                l = max(0, dx * LIGHT[0] + dy * LIGHT[1] + z * LIGHT[2])
                lev[j, i] = l + (r_.random() - 0.5) * tex
    mask = lev >= 0
    by = BAYER[np.arange(h)[:, None] % 4, np.arange(w)[None] % 4]
    q = np.round(np.clip(lev * (len(ramp) - 1) + (by - 0.5) * 0.8, 0, len(ramp) - 1)).astype(int)
    for j, i in zip(*np.where(mask)):
        spr[j, i, :3] = hexc(ramp[q[j, i]]); spr[j, i, 3] = 255
    return outline_of(spr, outline)

def make_tree(seed, kind='green'):
    r_ = np.random.default_rng(seed)
    ramps = {'green': ['#26321a', '#384a22', '#4e622c', '#677c37', '#879a47'],
             'autumn': ['#4a2a18', '#6e3c20', '#94532c', '#b56e3a', '#d0904e'],
             'dry': ['#3e3a1c', '#565024', '#70692e', '#8a8238', '#a59c46'],
             'snow': ['#2e4434', '#405a46', '#b4c4c8', '#dde7ea', '#f5f9fa'],
             'burnt': ['#1a1010', '#2a1a18', '#3e2722', '#56382e', '#6e4a3c']}
    w, h = 19, 23
    balls = [(9.5, 8.5, 6.2)]
    for _ in range(5):
        balls.append((9.5 + r_.uniform(-4.5, 4.5), 9.0 + r_.uniform(-4, 2.5), r_.uniform(3.4, 4.8)))
    canopy = shade_spheres(w, h, balls, ramps[kind], '#10240f' if kind != 'burnt' else '#080505', tex=0.3, seed=seed)
    spr = np.zeros((h, w, 4), np.uint8)
    for j in range(13, 22):                                               # tronco con corteza
        for i, c in ((8, '#3a2414'), (9, '#7a5030'), (10, '#5a3a20'), (11, '#2a1a0e')):
            spr[j, i, :3] = hexc(c); spr[j, i, 3] = 255
    for i, c in ((7, '#2a1a0e'), (12, '#2a1a0e')):                        # raices
        spr[21, i, :3] = hexc(c); spr[21, i, 3] = 255
    spr = outline_of(spr, '#140c06')
    a = canopy[..., 3] > 0
    spr[a] = canopy[a]
    if kind == 'green' and r_.random() < 0.35:                            # fruta en algunos
        for _ in range(5):
            j, i = r_.integers(3, 14), r_.integers(3, 16)
            if canopy[j, i, 3] and tuple(canopy[j, i, :3]) != hexc('#10240f'):
                spr[j, i, :3] = hexc('#e2483f' if r_.random() < 0.6 else '#ffd23f')
    return spr

def make_pine(seed, snowy=True):
    r_ = np.random.default_rng(seed)
    w, h = 15, 25
    spr = np.zeros((h, w, 4), np.uint8)
    body = np.zeros((h, w), bool)
    tiers = [(1, 7, 2.4), (5, 12, 3.8), (9, 17, 5.2), (13, 22, 6.6)]
    tier_top = np.full((h, w), False)
    for top, bot, half in tiers:
        for j in range(top, bot):
            t = (j - top) / max(1, bot - top - 1)
            hw = 0.6 + t * half
            for i in range(w):
                if abs(i + 0.5 - w / 2) <= hw:
                    if not body[j, i] and (j == top or not body[j - 1, i]): tier_top[j, i] = True
                    body[j, i] = True
    ramp = ['#1c2e28', '#263d34', '#324e42', '#405f50']
    for j, i in zip(*np.where(body)):
        side = (i + 0.5 - w / 2) / (w / 2)
        l = 0.62 - side * 0.6 + (BAYER[j % 4, i % 4] - 0.5) * 0.45
        spr[j, i, :3] = hexc(ramp[int(np.clip(round(l * 3), 0, 3))]); spr[j, i, 3] = 255
    if snowy:                                                             # nieve en el borde de cada piso
        for j, i in zip(*np.where(body)):
            near_top = tier_top[j, i] or (j > 0 and tier_top[j - 1, i] and r_.random() < 0.6)
            if near_top: spr[j, i, :3] = hexc('#f5f9fa' if i < w / 2 + 1 else '#c9d6dc')
    for j in range(22, 25):
        for i, c in ((6, '#3a2414'), (7, '#5a3a22'), (8, '#3a2414')):
            spr[j, i, :3] = hexc(c); spr[j, i, 3] = 255
    return outline_of(spr, '#081c1a')

def make_mountain(seed, w=35, h=25):
    spr = np.zeros((h, w, 4), np.uint8)
    r_ = np.random.default_rng(seed)
    peak = w / 2 + r_.uniform(-4, 4)
    ridge = [h * (0.04 + (abs(i + 0.5 - peak) / (w / 2)) * 0.96) + math.sin(i * 1.3 + seed) * 1.3 for i in range(w)]
    rock = ['#34404f', '#4a5a70', '#66788f', '#8a9db2']
    for i in range(w):
        for j in range(h):
            if j >= ridge[i]:
                left = i + 0.5 < peak + (j - ridge[i]) * 0.18
                d = BAYER[j % 4, i % 4]
                snowline = h * 0.42 + math.sin(i * 0.9 + seed) * 2.2
                if j < snowline + (d - 0.5) * 3:
                    col = '#ffffff' if left else '#bcd2e4'
                else:
                    k = (3 if left else 1) - int((j / h) * 1.6 + d * 0.8)
                    col = rock[int(np.clip(k, 0, 3))]
                spr[j, i, :3] = hexc(col); spr[j, i, 3] = 255
    # grietas de la ladera en sombra
    for k in range(3):
        x = peak + 2 + k * 3
        for j in range(int(h * 0.5), h - 2):
            x += 0.35
            i = int(x)
            if 0 <= i < w and spr[j, i, 3]: spr[j, i, :3] = hexc('#2a3442')
    return outline_of(spr, '#141b26')

def make_cactus(seed):
    r_ = np.random.default_rng(seed)
    w, h = 13, 19
    spr = np.zeros((h, w, 4), np.uint8)
    body = np.zeros((h, w), bool)
    body[2:18, 5:8] = True; body[1, 6] = True
    la, ra = int(r_.integers(7, 11)), int(r_.integers(5, 10))
    body[la:la + 2, 2:5] = True; body[la - 4:la + 1, 2:4] = True; body[la - 5, 3] = True
    if r_.random() < 0.8:
        body[ra:ra + 2, 8:11] = True; body[ra - 3:ra + 1, 9:11] = True; body[ra - 4, 10] = True
    ramp = ['#334a28', '#435f30', '#56743a', '#6f8c48']
    for j, i in zip(*np.where(body)):
        lit = not body[j, max(0, i - 1)]                                 # borde izquierdo: luz
        dark = not body[j, min(w - 1, i + 1)]                             # borde derecho: sombra
        l = 3 if lit else 0 if dark else 2
        spr[j, i, :3] = hexc(ramp[l]); spr[j, i, 3] = 255
        if l == 2 and (j + i) % 3 == 0: spr[j, i, :3] = hexc('#8aa25a')   # pinchos
    if r_.random() < 0.5: spr[1, 6, :3] = hexc('#ff8ab3')                 # flor
    return outline_of(spr, '#123018')

def make_rock(seed, ramp, w=13, h=9):
    r_ = np.random.default_rng(seed)
    balls = [(w / 2, h - 3.2, 4.0)] + [(w / 2 + r_.uniform(-3, 3), h - 3.4 + r_.uniform(-1, 0.5), r_.uniform(2.4, 3.4)) for _ in range(2)]
    return shade_spheres(w, h, balls, ramp, '#1a120c', tex=0.25, seed=seed)

def make_bush(seed, ramp):
    r_ = np.random.default_rng(seed)
    balls = [(6.5 + r_.uniform(-2, 2), 5.0 + r_.uniform(-1, 1), r_.uniform(2.8, 3.6)) for _ in range(3)]
    spr = shade_spheres(13, 9, balls, ramp, '#10240f', tex=0.3, seed=seed)
    for _ in range(3):                                                    # florecillas
        j, i = r_.integers(1, 6), r_.integers(2, 11)
        if spr[j, i, 3] and tuple(spr[j, i, :3]) != hexc('#10240f'): spr[j, i, :3] = hexc('#ffe066' if r_.random() < 0.5 else '#ff8ab3')
    return spr

def make_palm(seed):
    w, h = 19, 22
    spr = np.zeros((h, w, 4), np.uint8)
    for j in range(8, 22):
        x = 9 + math.sin(j * 0.25 + seed) * 1.6
        for k, c in ((0, '#a07a44'), (1, '#6b4e2a')):
            i = int(x) + k
            spr[j, i, :3] = hexc(c if j % 3 else '#5a3e20'); spr[j, i, 3] = 255
    for ang in np.linspace(-2.7, -0.45, 6):
        for t in range(1, 10):
            x = 9.5 + math.cos(ang) * t; y = 8 + math.sin(ang) * t * 0.7 + (t * t) * 0.06
            for c, dy in (('#5fb84f', 0), ('#2f7a36', 1)):
                i, j = int(x), int(y + dy)
                if 0 <= i < w and 0 <= j < h: spr[j, i, :3] = hexc(c); spr[j, i, 3] = 255
    for ang in np.linspace(-0.25, 0.45, 2):
        for t in range(1, 9):
            x = 9.5 + math.cos(ang) * t; y = 8 + math.sin(ang) * t + t * t * 0.07
            i, j = int(x), int(y)
            if 0 <= i < w and 0 <= j < h: spr[j, i, :3] = hexc('#3f8a3a'); spr[j, i, 3] = 255
    for i, j in ((9, 8), (10, 9), (8, 9)): spr[j, i, :3] = hexc('#7a5a32'); spr[j, i, 3] = 255
    return outline_of(spr, '#14240f')

def make_crystal(seed, ramp, outline):
    r_ = np.random.default_rng(seed)
    w, h = 13, 15
    spr = np.zeros((h, w, 4), np.uint8)
    for k in sorted(range(3), key=lambda _: r_.random()):
        cx = 6 + int(r_.integers(-3, 4)); top = int(r_.integers(0, 6)); wd = 1 + int(r_.integers(0, 2))
        lean = r_.uniform(-0.25, 0.25)                                   # algo inclinados
        for j in range(top, h - 1):
            half = min(wd + 0.3, (j - top) * 0.38)                       # punta afilada
            c0 = cx + (h - 1 - j) * lean
            for i in range(int(round(c0 - half)), int(round(c0 + half)) + 1):
                if 0 <= i < w:
                    if j - top < 2: l = 3                                # punta brillante
                    elif abs(i - c0) < 0.5: l = 3 if (j % 5) else 2      # arista de luz con vetas
                    else: l = 2 if i < c0 else 0                         # cara iluminada / cara en sombra
                    spr[j, i, :3] = hexc(ramp[l]); spr[j, i, 3] = 255
    return outline_of(spr, outline)

def make_volcano(w=47, h=32):
    spr = np.zeros((h, w, 4), np.uint8)
    for i in range(w):
        dist = abs(i + 0.5 - w / 2) / (w / 2)
        top = int(4 + dist ** 0.8 * (h - 5))
        for j in range(top, h):
            left = i < w / 2
            d = BAYER[j % 4, i % 4]
            k = (3 if left else 1) - int((j / h) * 1.4 + d * 0.7)
            spr[j, i, :3] = hexc(['#1b1112', '#2d1b18', '#462922', '#62382b'][int(np.clip(k, 0, 3))]); spr[j, i, 3] = 255
    for i in range(w // 2 - 6, w // 2 + 7):                              # crater
        for j in range(3, 7):
            if abs(i - w / 2) < 6 - (j - 3):
                spr[j, i, :3] = hexc('#ffd23f' if j == 3 else '#ff8a00' if j < 5 else '#c23a00'); spr[j, i, 3] = 255
    rr = np.random.default_rng(3)
    for k in (-1, 1, 0):                                                 # coladas de lava por las laderas
        x = w / 2 + k * 2
        for j in range(6, h - 1):
            x += k * 0.4 + rr.uniform(-0.5, 0.5)
            for dx in (0, 1):
                i = int(x) + dx
                if 0 <= i < w and spr[j, i, 3]:
                    spr[j, i, :3] = hexc('#ffd23f' if dx == 0 and j % 4 == 0 else '#ff6a00' if dx == 0 else '#c23a00')
    return outline_of(spr, '#0c0607')

def make_house(roof):
    K = '#1a120c'
    rows = [['.', '.', '.', K, K, K, '.', '.', '.'],
            ['.', '.', K, roof[2], roof[2], roof[1], K, '.', '.'],
            ['.', K, roof[2], roof[2], roof[1], roof[1], roof[0], K, '.'],
            [K, roof[2], roof[1], roof[1], roof[1], roof[0], roof[0], roof[0], K],
            [K, K, K, K, K, K, K, K, K],
            ['.', K, '#f6ead2', '#f6ead2', '#e3d2b2', '#e3d2b2', '#c9b593', K, '.'],
            ['.', K, '#f6ead2', '#5fb7e8', '#e3d2b2', '#6b4526', '#c9b593', K, '.'],
            ['.', K, '#f6ead2', '#f6ead2', '#e3d2b2', '#6b4526', '#c9b593', K, '.'],
            ['.', K, K, K, K, K, K, K, '.']]
    return np.array([[hexc(c) + (255,) if c != '.' else (0, 0, 0, 0) for c in row] for row in rows], np.uint8)

# ------------------------------------------------------------------ rios (Ebro y Jalon), en el este se vuelven de lava
river = np.zeros((H, W), bool)
road = np.zeros((H, W), bool)
def polyline(pts, width, col_fn):
    out = []
    for (u0, v0), (u1, v1) in zip(pts, pts[1:]):
        x0, y0 = to_px(u0, v0); x1, y1 = to_px(u1, v1)
        steps = int(max(abs(x1 - x0), abs(y1 - y0)) * 3) + 1
        for s in range(steps + 1):
            t = s / steps
            x = x0 + (x1 - x0) * t + math.sin((y0 + (y1 - y0) * t) * 0.35) * 1.6
            y = y0 + (y1 - y0) * t + math.cos((x0 + (x1 - x0) * t) * 0.3) * 1.3
            out.append((x, y))
            for dx in range(-width, width + 1):
                for dy in range(-width, width + 1):
                    if dx * dx + dy * dy <= width * width:
                        xi, yi = int(x + dx), int(y + dy)
                        if 0 <= xi < W and 0 <= yi < H and land[yi, xi]:
                            img[yi, xi] = col_fn(xi, yi, dx * dx + dy * dy, width)
                            river[max(0, yi - 2):yi + 3, max(0, xi - 2):xi + 3] = True
    return out

def water(x, y, d2, w):
    edge = d2 > (w - 0.7) ** 2
    if biome[y, x] == LAVA:
        return hexc('#5a2418') if edge else hexc('#e0874a') if (x * 5 + y * 3) % 7 == 0 else hexc('#b8502c')
    if biome[y, x] == ICE:
        return hexc('#8fa9b4') if edge else hexc('#eef6f8') if (x + y) % 5 == 0 else hexc('#c4d9e0')
    if edge: return hexc('#4f7c86')
    return hexc('#cfe4e8') if (x * 3 + y * 7) % 11 == 0 else hexc('#86aeb6') if (x + y) % 2 else hexc('#7ba5ad')

EBRO = [(0.30, 0.41), (0.36, 0.44), (0.41, 0.47), (0.45, 0.54), (0.46, 0.59), (0.53, 0.63), (0.60, 0.68),
        (0.66, 0.72), (0.72, 0.76), (0.77, 0.80), (0.83, 0.83), (0.90, 0.84), (0.99, 0.86)]
JALON = [(0.08, 0.70), (0.16, 0.66), (0.24, 0.63), (0.31, 0.60), (0.38, 0.58), (0.45, 0.57)]
ebro_pts = polyline(EBRO, 2, water)
# rios que bajan del hielo y se ramifican por la llanura y el bosque (como en un mapa de fantasia)
BRANCHES = [
    ([(0.36, 0.40), (0.35, 0.46), (0.31, 0.52)], 2),
    ([(0.31, 0.52), (0.22, 0.55), (0.13, 0.57)], 1),
    ([(0.31, 0.52), (0.27, 0.60), (0.24, 0.70)], 1),
    ([(0.31, 0.52), (0.36, 0.59), (0.39, 0.68)], 1),
    ([(0.31, 0.52), (0.39, 0.55), (0.455, 0.565)], 1),
    ([(0.27, 0.60), (0.20, 0.64), (0.15, 0.72)], 1),
]
jalon_pts = []
for pts, wd in BRANCHES: jalon_pts += polyline(pts, wd, water)

# ------------------------------------------------------------------ zonas (22) y camino curvo
NODES_UV = [
    (0.09, 0.69), (0.17, 0.59), (0.14, 0.47), (0.25, 0.52), (0.31, 0.44),        # bosque (izquierda)
    (0.40, 0.37), (0.36, 0.25), (0.43, 0.14), (0.49, 0.045),                     # hielo (norte)
    (0.53, 0.30), (0.53, 0.47), (0.40, 0.56), (0.455, 0.625),                    # llanura y ciudad (centro)
    (0.38, 0.77), (0.27, 0.88), (0.47, 0.89),                                    # desierto (abajo)
    (0.63, 0.75), (0.82, 0.86), (0.67, 0.58),                                    # lava (derecha)
    (0.92, 0.27), (0.82, 0.15), (0.70, 0.105),                                   # mundo de nubes: entra por la derecha, sale arriba a la izquierda
]
nodes = [to_px(u, v) for u, v in NODES_UV]
PATH = []
for i, ((x0, y0), (x1, y1)) in enumerate(zip(nodes, nodes[1:])):
    L = math.hypot(x1 - x0, y1 - y0)
    nx, ny = -(y1 - y0) / max(L, 1), (x1 - x0) / max(L, 1)
    bend = (0.16 if i % 2 == 0 else -0.16) * L
    cx, cy = (x0 + x1) / 2 + nx * bend, (y0 + y1) / 2 + ny * bend
    steps = int(L * 2.2) + 2
    PATH.append([((1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t * t * x1, (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t * t * y1)
                 for t in (st / steps for st in range(steps + 1))])
for seg in PATH:
    for x, y in seg:
        road[max(0, int(y) - 5):int(y) + 6, max(0, int(x) - 5):int(x) + 6] = True
for x, y in nodes:
    road[max(0, int(y) - 10):int(y) + 11, max(0, int(x) - 10):int(x) + 11] = True

# ------------------------------------------------------------------ campos de cultivo en la llanura (surcos y setos)
for _ in range(220):
    u, v = rng.uniform(0.38, 0.64), rng.uniform(0.42, 0.75)
    x, y = to_px(u, v)
    w_, h_ = int(rng.integers(8, 17)), int(rng.integers(6, 11))
    if not all(onland(x + i, y + j) and biome[int(y + j), int(x + i)] == PLAIN for i in (0, w_) for j in (0, h_)): continue
    if road[int(y):int(y) + h_ + 1, int(x):int(x) + w_ + 1].any() or river[int(y):int(y) + h_ + 1, int(x):int(x) + w_ + 1].any(): continue
    cols = [('#bba95a', '#a08f48'), ('#7e6744', '#695638'), ('#8f9c4a', '#7a873e'), ('#b8974e', '#9c7e40')][int(rng.integers(0, 4))]
    for j in range(h_):
        for i in range(w_):
            put(x + i, y + j, cols[1] if (j % 2 == 1) else cols[0])
    for i in range(w_ + 1): put(x + i, y + h_, '#4f5a26')
    for j in range(h_ + 1): put(x + w_, y + j, '#4f5a26')
    river[int(y):int(y) + h_ + 1, int(x):int(x) + w_ + 1] = True               # nada encima de los campos

# ------------------------------------------------------------------ decorado grande (pocos y detallados), ordenado de arriba abajo
deco = []
used = []
def free(x, y, r): return all((x - a) ** 2 + (y - b) ** 2 >= (r + c) ** 2 for a, b, c in used)
def scatter(b, count, make, pad=4, rad=5, need=0.55):
    tries = 0; got = 0
    while got < count and tries < count * 150:
        tries += 1
        x, y = int(rng.integers(6, W - 6)), int(rng.integers(12, H - 4))
        if not onland(x, y, pad): continue
        if WEIGHTS[b, y, x] < need or rng.random() > WEIGHTS[b, y, x] ** 2: continue
        if river[y, x] or road[y, x] or not free(x, y, rad): continue
        used.append((x, y, rad)); got += 1
        deco.append((y, x, make(x, y)))

TREE_CACHE = {}
def tree_at(x, y):
    kind = 'green'
    if WEIGHTS[ICE, y, x] > 0.15: kind = 'snow'
    elif WEIGHTS[LAVA, y, x] > 0.12: kind = 'burnt'
    elif WEIGHTS[DESERT, y, x] > 0.15: kind = 'dry'
    elif rng.random() < 0.12: kind = 'autumn'
    key = (kind, int(rng.integers(0, 8)))
    if key not in TREE_CACHE: TREE_CACHE[key] = make_tree(key[1] * 7 + len(kind), kind)
    spr = TREE_CACHE[key]
    return lambda: (shadow(x + 3, y, 7, 2), blit(x, y, spr))
PINES = [make_pine(s) for s in range(6)]
def pine_at(x, y):
    spr = PINES[int(rng.integers(0, len(PINES)))]
    return lambda: (shadow(x + 3, y, 6, 2), blit(x, y, spr))
MOUNTS = [make_mountain(s) for s in range(5)] + [make_mountain(9, 27, 19), make_mountain(12, 29, 21)]
def mount_at(x, y):
    spr = MOUNTS[int(rng.integers(0, len(MOUNTS)))]
    return lambda: blit(x, y, spr)
CACTI = [make_cactus(s) for s in range(6)]
def cactus_at(x, y):
    spr = CACTI[int(rng.integers(0, len(CACTI)))]
    return lambda: (shadow(x + 3, y, 4, 1), blit(x, y, spr))
DROCKS = [make_rock(s, ['#6b563e', '#8f7656', '#b49a74', '#d3bd94', '#eedcb6']) for s in range(5)]
SROCKS = [make_rock(s + 20, ['#4d5c70', '#6d7f94', '#94a6ba', '#c6d6e6', '#ffffff']) for s in range(4)]
LROCKS = [make_rock(s + 40, ['#140c0c', '#241615', '#3a2420', '#57382d', '#7a5040']) for s in range(4)]
def rock_at(lst):
    def f(x, y):
        spr = lst[int(rng.integers(0, len(lst)))]
        return lambda: (shadow(x + 2, y, 5, 1), blit(x, y, spr))
    return f
BUSHES = [make_bush(s, ['#1f4a24', '#2f6a2e', '#438c3b', '#5eab4d', '#8fd16b']) for s in range(5)]
def bush_at(x, y):
    spr = BUSHES[int(rng.integers(0, len(BUSHES)))]
    return lambda: blit(x, y, spr)
PALMS = [make_palm(s) for s in range(2)]
def palm_at(x, y):
    spr = PALMS[int(rng.integers(0, len(PALMS)))]
    return lambda: (shadow(x + 3, y, 6, 1), blit(x, y, spr))
ICECR = [make_crystal(s, ['#3f86b8', '#6fb8e0', '#b6e6ff', '#ffffff'], '#123a5a') for s in range(4)]
OBSID = [make_crystal(s + 9, ['#24183c', '#3e2a64', '#6a4aa8', '#b48cff'], '#0a0614') for s in range(4)]
def crystal_at(lst):
    def f(x, y):
        spr = lst[int(rng.integers(0, len(lst)))]
        return lambda: blit(x, y, spr)
    return f

def make_hill(seed, w=15, h=10):
    r_ = np.random.default_rng(seed)
    spr = np.zeros((h, w, 4), np.uint8)
    peak = w / 2 + r_.uniform(-1.5, 1.5)
    for i in range(w):
        top = int(round(1 + abs(i + 0.5 - peak) / (w / 2) * (h - 2)))
        for j in range(top, h):
            left = i + 0.5 < peak
            d = BAYER[j % 4, i % 4]
            if left: col = '#d6b48a' if (j - top) < 2 or d > 0.55 else '#c19a6e'
            else: col = '#8c5e3c' if d > 0.3 else '#74492e'
            spr[j, i, :3] = hexc(col); spr[j, i, 3] = 255
    return outline_of(spr, '#4a2e1a')
HILLS = [make_hill(s) for s in range(5)] + [make_hill(9, 11, 8), make_hill(10, 19, 12)]
def hill_at(x, y):
    spr = HILLS[int(rng.integers(0, len(HILLS)))]
    return lambda: (shadow(x + 2, y, 5, 1), blit(x, y, spr))

# primero lo grande (reserva su sitio), luego lo pequeno
VOLC = make_volcano()
vol_tops = []
lava_in = ndimage.distance_transform_edt(land & (biome == LAVA) & ~river)
for _ in range(2):
    y, x = np.unravel_index(np.argmax(lava_in), lava_in.shape)
    if lava_in[y, x] < 6: break
    used.append((x, y - 6, 18))
    deco.append((y + 9, x, (lambda X, Y: (lambda: blit(X, Y, VOLC)))(x, y + 9)))
    vol_tops.append([int(x), int(y + 9 - 31)])
    lava_in[max(0, y - 60):y + 60, max(0, x - 60):x + 60] = 0

# ciudad (palacio con cupulas y casas) y aldeas
ROOF_R = ['#8a2a22', '#c8463c', '#e8705e']; ROOF_B = ['#24427a', '#3d6bb8', '#6b9ae0']
HOUSES = [make_house(ROOF_R), make_house(ROOF_B)]
def town(u, v, spots):
    x0, y0 = to_px(u, v)
    for k, (dx, dy) in enumerate(spots):
        X, Y = int(x0 + dx), int(y0 + dy)
        if not onland(X, Y, 2): continue
        used.append((X, Y, 5))
        deco.append((Y, X, (lambda a, b, s: (lambda: blit(a, b, s)))(X, Y, HOUSES[k % 2])))
def palace(u, v):
    x, y = map(int, to_px(u, v))
    used.append((x, y, 11))
    rows = ["....y.....y.....y....", "...kgk...kgk...kgk...", "..kgGgk.kgGgk.kgGgk..", "..kggggk.kggggk.kgggk",
            ".kkkkkkkkkkkkkkkkkkk.", ".kwwwwwwwwwwwwwwwwwk.", ".kwdwwdwwdwwdwwdwwdk.", ".kwdwwdwwdwwdwwdwwdk.",
            ".kwwwwwwwwkkkwwwwwwk.", ".kwwwwwwwkdddkwwwwwk.", ".kkkkkkkkkkkkkkkkkkk."]
    rows = [r[:21].ljust(21, '.') for r in rows]
    deco.append((y, x, lambda: sprite(x, y, rows, {'y': '#ffd23f', 'g': '#3f9e8a', 'G': '#7fd6c0', 'w': '#efe2c6', 'd': '#7a5a3a', 'k': '#1a120c'})))
palace(0.455, 0.605)
town(0.455, 0.605, [(-17, 4), (-13, -5), (15, 3), (18, -6), (-6, 10), (8, 10), (-22, -4), (23, 7)])
for uv in [(0.22, 0.645), (0.28, 0.475), (0.58, 0.52), (0.36, 0.70)]:
    if onland(*to_px(*uv), pad=8): town(uv[0], uv[1], [(-7, 0), (6, -4), (1, 6)])
def windmill(u, v):
    x, y = map(int, to_px(u, v))
    used.append((x, y, 6))
    rows = ["w.....w", ".w...w.", "..wrw..", "...r...", "..wrw..", ".wkskw.", "w.kssk.", "..kssk.", "..kskk.", "..kdsk.", "..kkkk."]
    deco.append((y, x, lambda: sprite(x, y, rows, {'w': '#f2e6cf', 'r': '#c8463c', 's': '#d9cfb8', 'd': '#6b4a2f', 'k': '#1a120c'})))
for uv in [(0.50, 0.67), (0.57, 0.58), (0.43, 0.71)]:
    windmill(*uv)
def ice_castle(u, v):
    x, y = map(int, to_px(u, v))
    used.append((x, y, 9))
    rows = ["c.....c.....c", "cc...ccc...cc", "bbb.bbbbb.bbb", "bbbbbbbbbbbbb", "bdbbbdbdbbbdb", "bbbbbbdbbbbbb", "bbbbbdddbbbbb", "kkkkkkkkkkkkk"]
    deco.append((y, x, lambda: sprite(x, y, rows, {'c': '#bfe8ff', 'b': '#e6f4ff', 'd': '#5b8db8', 'k': '#3f6f98'})))
ice_castle(0.47, 0.085)
def ruin(u, v):
    x, y = map(int, to_px(u, v))
    used.append((x, y, 8))
    rows = ["a.......a...", "a..a....a..a", "aa.a.a..aa.a", "abaaaaa.abaa", "abbbaaaaabba", "bbbbbbbbbbbb"]
    deco.append((y, x, lambda: sprite(x, y, rows, {'a': '#d9c28e', 'b': '#a88d5c'})))

scatter(ICE, 8, mount_at, pad=6, rad=15, need=0.8)
scatter(ICE, 16, pine_at, pad=4, rad=8, need=0.45)
scatter(ICE, 8, crystal_at(ICECR), pad=3, rad=6, need=0.7)
scatter(ICE, 6, rock_at(SROCKS), pad=3, rad=5, need=0.7)
scatter(DESERT, 18, hill_at, pad=4, rad=8, need=0.45)
scatter(PLAIN, 6, hill_at, pad=4, rad=8, need=0.6)
scatter(FOREST, 30, tree_at, pad=4, rad=8, need=0.45)
scatter(FOREST, 6, hill_at, pad=4, rad=8, need=0.6)
scatter(FOREST, 8, bush_at, pad=3, rad=5, need=0.5)
scatter(PLAIN, 5, tree_at, pad=4, rad=8, need=0.5)
scatter(PLAIN, 6, bush_at, pad=3, rad=5, need=0.5)
scatter(DESERT, 8, cactus_at, pad=4, rad=6, need=0.6)
scatter(DESERT, 3, palm_at, pad=4, rad=6, need=0.75)
scatter(DESERT, 8, rock_at(DROCKS), pad=3, rad=5, need=0.55)
scatter(LAVA, 7, crystal_at(OBSID), pad=3, rad=7, need=0.65)
scatter(LAVA, 12, rock_at(LROCKS), pad=3, rad=5, need=0.55)

# grietas de lava (crestas de ruido), con brillo en el centro
crack_n = noise(10, 3, 21)
crack_n2 = noise(22, 2, 23)
crack = land & (biome == LAVA) & ((np.abs(crack_n - 0.5) < 0.03) | (np.abs(crack_n2 - 0.5) < 0.018)) & ~road
img[ndimage.binary_dilation(crack) & land & (biome == LAVA) & ~road] = hexc('#4a2018')
img[crack] = hexc('#a8452a')
img[crack & (np.abs(crack_n - 0.5) < 0.012)] = hexc('#d87a44')

# lagos: helados al norte, oasis en el desierto, de lava en el este
def lake(u, v, r, cols):
    cx, cy = to_px(u, v)
    for y in range(int(cy - r - 2), int(cy + r + 3)):
        for x in range(int(cx - r * 1.5 - 2), int(cx + r * 1.5 + 3)):
            d = ((x - cx) / 1.5) ** 2 + (y - cy) ** 2 + (n4[y % H, x % W] - 0.5) * 12
            if d < r * r and onland(x, y):
                img[y, x] = hexc(cols[0] if d > (r - 1.3) ** 2 else cols[2] if (bay[y, x] > 0.9 and (x + y) % 3 == 0) else cols[1])
lake(0.47, 0.22, 6, ['#8fa9b4', '#c4d9e0', '#eef6f8'])
lake(0.40, 0.33, 4, ['#8fa9b4', '#c4d9e0', '#eef6f8'])
lake(0.33, 0.83, 3.4, ['#4f7c86', '#7ba5ad', '#cfe4e8'])
lake(0.86, 0.72, 4.2, ['#5a2418', '#b8502c', '#e0874a'])
lake(0.69, 0.55, 3.2, ['#5a2418', '#b8502c', '#e0874a'])

for y, x, fn in sorted(deco, key=lambda t: t[0]):
    fn()

# ------------------------------------------------------------------ costa: linea clara y halo que se apaga hacia el mar
inner_edge = land & ~ndimage.binary_erosion(land)
for y, x in zip(*np.where(inner_edge)):
    img[y, x] = (img[y, x].astype(int) * 0.78).astype(np.uint8)
below = np.zeros_like(land)
dsea = ndimage.distance_transform_edt(~land)
HALO = ['#b9dcdc', '#93c2c4', '#78a9ad', '#64959a', '#56868c']
for k, col in enumerate(HALO):
    ring = (~land) & (dsea > k) & (dsea <= k + 1)
    if k >= 2: ring &= (bay > (k - 1) / 5.0)                     # los anillos de fuera se deshacen en tramado
    img[ring] = hexc(col)
img[(~land) & (dsea > 1) & (dsea <= 1.5) & (bay > 0.55)] = hexc('#d4ecea')   # destellos de la linea de costa
foam2 = (~land) & (dsea > 2) & (dsea <= 4)
foam1 = (~land) & (dsea <= 1)

# ------------------------------------------------------------------ mundo de nubes (arriba a la derecha, fuera del mapa)
puffs = []
for _ in range(60):
    u, v = rng.uniform(0.66, 0.97), rng.uniform(0.04, 0.34)
    puffs.append((*to_px(u, v), rng.uniform(7.0, 13.0)))
cloud = np.zeros((H, W), bool)
for cx, cy, r in puffs:
    cloud |= (xx - cx) ** 2 + ((yy - cy) * 1.15) ** 2 < r * r
cloud &= ~ndimage.binary_dilation(land | below, iterations=4)
cloud = ndimage.binary_opening(cloud, iterations=1)
lab, n = ndimage.label(cloud); sz = ndimage.sum(cloud, lab, range(1, n + 1))
cloud = ndimage.binary_fill_holes(lab == 1 + int(np.argmax(sz)))
shadow_c = np.zeros_like(cloud); shadow_c[7:, 4:] = cloud[:-7, :-4]
img[shadow_c & ~cloud & ~land & ~below] = SEA[0]
# cada bocanada sombreada como esfera (luz arriba-izquierda), tramado entre 5 tonos
cl_ramp = np.array([hexc(c) for c in ['#8a97a3', '#a9b5bf', '#c7d0d7', '#e0e6ea', '#f4f6f7']])
lev = np.full((H, W), -1.0)
for cx, cy, r in puffs:
    y0, y1 = int(max(0, cy - r - 1)), int(min(H, cy + r + 2)); x0, x1 = int(max(0, cx - r - 1)), int(min(W, cx + r + 2))
    dx = (xx[y0:y1, x0:x1] + 0.5 - cx) / r; dy = (yy[y0:y1, x0:x1] + 0.5 - cy) * 1.15 / r
    d2 = dx * dx + dy * dy
    z = np.sqrt(np.clip(1 - d2, 0, 1))
    l = np.clip(dx * LIGHT[0] + dy * LIGHT[1] + z * LIGHT[2], 0, 1)
    l[d2 > 1] = -1
    lev[y0:y1, x0:x1] = np.maximum(lev[y0:y1, x0:x1], l)
q = np.clip(np.round(lev * 4 + (bay - 0.5) * 1.0), 0, 4).astype(int)
img[cloud] = cl_ramp[q[cloud]]
img[cloud & ~ndimage.binary_erosion(cloud)] = hexc('#5f6c78')
rcx, rcy = to_px(0.80, 0.235)
for i, col in enumerate(['#d27a6e', '#d9a06a', '#d9c46e', '#8fb07a', '#7fa3b8', '#9a8ab0']):
    r = 17 - i
    for ang in np.linspace(math.pi * 1.06, math.pi * 1.94, 90):
        x, y = rcx + math.cos(ang) * r, rcy + math.sin(ang) * r * 0.8
        if cloud[int(y), int(x)]: put(x, y, col)
for uv in [(0.88, 0.12), (0.76, 0.30)]:                                     # islitas flotantes con hierba
    x, y = map(int, to_px(*uv))
    sprite(x, y, [".gggggg.", "gGgggGgg", "dddddddd", ".bbbbbb.", "..bbbb..", "...bb..."],
           {'g': '#5fa94f', 'G': '#8fd16b', 'd': '#6b4a2c', 'b': '#4f3720'})
tx, ty = map(int, to_px(0.70, 0.105))                                       # templo del cielo, al final del camino
sprite(tx, ty + 4, ["......yyy......", "....wwwwwww....", "..wwwwwwwwwww..", ".kkkkkkkkkkkkk.", ".w.w.w.w.w.w.w.",
                    ".w.w.w.w.w.w.w.", ".w.w.w.w.w.w.w.", ".w.w.w.w.w.w.w.", "kkkkkkkkkkkkkkk", "ddddddddddddddd"],
       {'y': '#ffd23f', 'w': '#ffffff', 'k': '#c7cbe8', 'd': '#9aa1d4'})

# ------------------------------------------------------------------ camino: rayas gruesas con borde, brillantes sobre el mar
def onsea(x, y):
    xi, yi = int(x), int(y)
    return not (0 <= xi < W and 0 <= yi < H) or (not land[yi, xi] and not cloud[yi, xi])
dash = np.zeros((H, W), bool); dash_sea = np.zeros((H, W), bool)
for seg in PATH:
    acc = 0.0
    for (x0, y0), (x1, y1) in zip(seg, seg[1:]):
        acc += math.hypot(x1 - x0, y1 - y0)
        if acc % 9.0 > 4.6: continue                               # raya de ~5 px y hueco de ~4 px
        if min(math.hypot(x0 - a_, y0 - b_) for a_, b_ in nodes) < 7: continue
        xi, yi = int(x0), int(y0)
        for dx in (0, 1):
            for dy in (0, 1):
                if 0 <= xi + dx < W and 0 <= yi + dy < H:
                    dash[yi + dy, xi + dx] = True
                    if onsea(x0, y0): dash_sea[yi + dy, xi + dx] = True
outline = ndimage.binary_dilation(dash, iterations=1) & ~dash
glow = ndimage.binary_dilation(dash_sea, iterations=2) & ~ndimage.binary_dilation(dash, iterations=1)
img[glow & ((xx + yy) % 2 == 0)] = hexc('#5a8e94')
sea_out = ndimage.binary_dilation(dash_sea, iterations=1)
img[outline & ~sea_out] = hexc('#4a1f0a')
img[outline & sea_out] = hexc('#1e3a40')
land_dash = dash & ~dash_sea
img[land_dash] = hexc('#ffbf2e')
img[land_dash & ~np.roll(land_dash, 1, axis=0)] = hexc('#ffe9a0')
img[dash_sea] = hexc('#e8f4f2')
img[dash_sea & ~np.roll(dash_sea, 1, axis=0)] = hexc('#ffffff')

# ------------------------------------------------------------------ emisores de particulas (las anima la app)
def sample(mask, k):
    ys, xs = np.where(mask)
    if len(ys) == 0: return []
    idx = rng.choice(len(ys), size=min(k, len(ys)), replace=False)
    return [[int(xs[i]), int(ys[i])] for i in idx]
fx = {
    "snow":    sample(land & (biome == ICE), 80),                                  # nieve que cae
    "ember":   sample((crack | (land & (biome == LAVA) & (bay > 0.95))) & ~road, 60),  # brasas que suben
    "smoke":   vol_tops,                                                          # humo de los volcanes
    "glint":   [[int(x), int(y)] for x, y in (ebro_pts + jalon_pts)[::10]
                if 0 <= int(y) < H and 0 <= int(x) < W and land[int(y), int(x)] and biome[int(y), int(x)] != LAVA],
    "firefly": sample(land & (biome == FOREST) & ~road, 34),                      # luciernagas
    "sand":    sample(land & (biome == DESERT), 34),                              # arena con viento
    "star":    sample(cloud & (ndimage.distance_transform_edt(cloud) > 3), 24),   # estrellitas en las nubes
    "wave":    sample(foam2 & (bay > 0.5), 50),                                   # brillos en la orilla
}

Image.fromarray(img).save('app/src/main/assets/map/world.png')
json.dump({"w": W, "h": H, "nodes": [[round(x, 1), round(y, 1)] for x, y in nodes], "fx": fx},
          open('app/src/main/assets/map/nodes.json', 'w'))
Image.fromarray(img).resize((W * 3, H * 3), Image.NEAREST).save('/tmp/map/world_x3.png')
print('ok', W, H, len(nodes), {k: len(v) for k, v in fx.items()})
