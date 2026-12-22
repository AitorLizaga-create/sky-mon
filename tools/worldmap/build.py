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
W = 512
OX, OY, SW = 16, 17, 480                    # donde cae la provincia en el lienzo y su ancho
rng = np.random.default_rng(11)

def hexc(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))

# ------------------------------------------------------------------ silueta
src = np.array(Image.open(SRC).convert('RGB')).astype(int)
sh, sw = src.shape[:2]
m = ~((src[..., 0] > 232) & (src[..., 1] > 232) & (src[..., 2] > 232))
m = ndimage.binary_closing(m, iterations=3); m = ndimage.binary_fill_holes(m)
lab, n = ndimage.label(m); sz = ndimage.sum(m, lab, range(1, n + 1)); m = lab == 1 + int(np.argmax(sz))
TILT = 0.80                                  # vista desde un angulo: el terreno se achata en vertical
CLIFF = 17                                   # alto del acantilado de delante (grosor de la isla)
SH = round(sh * SW / sw * TILT)
KL = SW / 360.0                               # escala lineal respecto al mapa de 384
KA = KL * KL                                  # escala de superficie (cuantos objetos caben)
H = OY + SH + CLIFF + 18                     # alto del lienzo segun lo que ocupa la isla vista de lado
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
    FOREST: ['#2f5a2a', '#386a2e', '#427a34', '#4e8a3a', '#5c9a42'],
    PLAIN:  ['#5a8432', '#669438', '#74a43e', '#82b246', '#92c050'],
    DESERT: ['#c08a5a', '#cc9866', '#d8a874', '#e2b884', '#ecc896'],
    LAVA:   ['#2a1814', '#36201a', '#432a21', '#513329', '#5f3d31'],
}
# paletas de paso (franjas entre biomas): hierba seca, nieve sobre hierba, ceniza, arena roja
TRANS = {
    'dry':   ['#8a8a46', '#9a984e', '#aaa658', '#b8b262', '#c6be6e'],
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

# arboles con el estilo de la hoja de referencia: verdes vivos (6 tonos), copa en grumos con luces, tronco granate
TREE_RAMPS = {'green': ['#123326', '#1a4a30', '#25663a', '#36844a', '#5aa85a', '#94cf78'],
              'lime':  ['#18402a', '#235a32', '#33783c', '#4c9a46', '#78bd58', '#b0de86'],
              'olive': ['#1e3a24', '#2a522c', '#3a6c34', '#548a40', '#78a84e', '#a8c86e'],   # junto al desierto: verde seco, nunca marron
              'snow':  ['#1a4a30', '#25663a', '#36844a', '#cfe0ea', '#eef5f9', '#ffffff']}
BARK = ['#7a3e26', '#5c2c1c', '#3a1a12']

def leafy(w, h, balls, ramp, seed, clumps=7):
    """copa: esferas sombreadas + grumos de hojas mas claros arriba a la izquierda y sombra abajo"""
    r_ = np.random.default_rng(seed)
    spr = shade_spheres(w, h, balls, ramp, '#0c2418', tex=0.35, seed=seed)
    mask = spr[..., 3] > 0
    inner = ndimage.binary_erosion(mask, iterations=1)
    ys, xs = np.where(inner)
    for _ in range(clumps):                                               # grumos claros (hojas al sol)
        if len(ys) == 0: break
        k = int(r_.integers(0, len(ys)))
        cy_, cx_ = ys[k], xs[k]
        if cy_ > h * 0.6: continue
        for dy in range(-1, 2):
            for dx in range(-1, 2):
                if abs(dx) + abs(dy) < 2 and inner[min(h - 1, max(0, cy_ + dy)), min(w - 1, max(0, cx_ + dx))]:
                    spr[cy_ + dy, cx_ + dx, :3] = hexc(ramp[-1] if dy < 0 or dx < 0 else ramp[-2])
    return spr

def make_tree(seed, kind='green', species='oak', size=1.0):
    """especies (como la hoja): oak (redondo), wide (ancho e inclinado), cypress (columna), umbrella (tronco que se abre),
    tall (alto y redondeado)"""
    r_ = np.random.default_rng(seed)
    ramp = TREE_RAMPS[kind]
    S = size
    if species == 'cypress':
        w, h = int(9 * S) | 1, int(26 * S)
        balls = [(w / 2 + r_.uniform(-0.6, 0.6), y_, (2.6 + 0.8 * math.sin(min(1, y_ / (h * 0.75)) * math.pi)) * S) for y_ in np.arange(3 * S, h * 0.8, 1.8 * S)]
        trunk = [(int(w / 2) - 1, int(h * 0.8), h - 1)]
    elif species == 'wide':
        w, h = int(27 * S) | 1, int(21 * S)
        balls = [(w * 0.55, h * 0.36, 7 * S)] + [(w * 0.55 + r_.uniform(-9, 9) * S, h * 0.36 + r_.uniform(-3, 3) * S, r_.uniform(4, 5.5) * S) for _ in range(7)]
        trunk = [(int(w * 0.45), int(h * 0.6), h - 1, 'lean')]
    elif species == 'umbrella':
        w, h = int(25 * S) | 1, int(22 * S)
        balls = [(w * 0.3, h * 0.36, 5.2 * S), (w * 0.7, h * 0.36, 5.2 * S), (w * 0.5, h * 0.25, 5.6 * S), (w * 0.5, h * 0.42, 4.5 * S),
                 (w * 0.18, h * 0.45, 3.6 * S), (w * 0.82, h * 0.45, 3.6 * S)]
        trunk = [(int(w / 2) - 1, int(h * 0.55), h - 1, 'fork')]
    elif species == 'tall':
        w, h = int(17 * S) | 1, int(26 * S)
        balls = [(w / 2, h * 0.33, 6.2 * S), (w / 2, h * 0.5, 5.6 * S)] + [(w / 2 + r_.uniform(-3.5, 3.5) * S, h * 0.4 + r_.uniform(-6, 5) * S, r_.uniform(3.4, 4.4) * S) for _ in range(4)]
        trunk = [(int(w / 2) - 1, int(h * 0.72), h - 1)]
    else:                                                                 # oak
        w, h = int(21 * S) | 1, int(23 * S)
        balls = [(w / 2, h * 0.38, 7.2 * S)] + [(w / 2 + r_.uniform(-5, 5) * S, h * 0.38 + r_.uniform(-4.5, 3) * S, r_.uniform(3.8, 5.0) * S) for _ in range(5)]
        trunk = [(int(w / 2) - 1, int(h * 0.62), h - 1, 'roots')]
    canopy = leafy(w, h, balls, ramp, seed, clumps=int(8 * S))
    spr = np.zeros((h, w, 4), np.uint8)
    def bark(x, y, k):
        if 0 <= x < w and 0 <= y < h: spr[y, x, :3] = hexc(BARK[k]); spr[y, x, 3] = 255
    for t in trunk:
        x0, y0, y1 = t[0], t[1], t[2]; style = t[3] if len(t) > 3 else ''
        for y in range(y0, y1):
            off = int(round((y1 - y) * 0.25)) if style == 'lean' else 0
            for k, dx in enumerate((0, 1, 2)):
                bark(x0 + dx - off, y, min(2, k))
        if style == 'roots':
            for dx, k in ((-1, 1), (3, 2), (-2, 2), (4, 2)): bark(x0 + dx, y1 - 1, k)
        if style == 'fork':                                               # ramas que se abren en V
            for k in range(6):
                bark(x0 - k, y0 - k // 1, 0); bark(x0 + 2 + k, y0 - k, 1)
    spr = outline_of(spr, '#2a120c')
    a = canopy[..., 3] > 0
    spr[a] = canopy[a]
    return spr

def make_pine(seed, snowy=True, size=1.0):
    """pino por pisos con ramas dentadas (como la hoja): luz arriba-izquierda en cada piso, sombra debajo"""
    r_ = np.random.default_rng(seed)
    w, h = 17, 27
    spr = np.zeros((h, w, 4), np.uint8)
    ramp = TREE_RAMPS['green']
    tiers = [(1, 6, 2.0), (4, 10, 3.6), (7, 14, 5.0), (11, 18, 6.4), (15, 22, 7.8)]
    for top, bot, half in tiers:
        for j in range(top, bot):
            t = (j - top) / max(1, bot - top - 1)
            hw = 0.5 + t * half + (1 if (j % 2 == 0 and t > 0.5) else 0)  # puntas de rama
            for i in range(w):
                dx = i + 0.5 - w / 2
                if abs(dx) <= hw:
                    if j == bot - 1: k = 0                                # sombra bajo cada piso
                    elif j == top or (t < 0.35 and dx < 0): k = 5 if dx < 0 else 4
                    elif dx < -hw * 0.3: k = 4
                    elif dx < hw * 0.3: k = 3
                    else: k = 2
                    if j == bot - 2 and k > 1: k -= 1
                    c = ramp[k]
                    if snowy and (j == top or (j == top + 1 and abs(dx) < hw - 1)) and r_.random() < 0.9:
                        c = '#ffffff' if dx < 1 else '#d0e0ea'
                    spr[j, i, :3] = hexc(c); spr[j, i, 3] = 255
    for j in range(22, 27):
        for i, k in ((7, 0), (8, 1), (9, 2)):
            spr[j, i, :3] = hexc(BARK[k]); spr[j, i, 3] = 255
    return outline_of(spr, '#0c2418')

def make_mountain(seed, w=33, h=27, rock=None, snow=0.32):
    """pico de roca con facetas y nieve en grumos arriba y en la base (hoja de hielo)"""
    r_ = np.random.default_rng(seed)
    spr = np.zeros((h, w, 4), np.uint8)
    rock = rock or ['#3e241c', '#5a3628', '#784a36', '#966048', '#b07a5c']
    peaks = [(w / 2 + r_.uniform(-3, 3), 1.0, 1.0)] + [(w / 2 + r_.uniform(-11, 11), r_.uniform(5, 11), r_.uniform(0.55, 0.8)) for _ in range(2)]
    hgt = np.full(w, 1e9)
    for px_, top, sc in peaks:
        for i in range(w):
            y_ = top + abs(i + 0.5 - px_) / (w / 2) * (h - top) / sc * 1.05
            hgt[i] = min(hgt[i], y_)
    for i in range(w):
        for j in range(int(max(0, hgt[i])), h):
            best = min(peaks, key=lambda p_: abs(i + 0.5 - p_[0]) / p_[2] + (p_[1] - 1) * 0.3)
            left = i + 0.5 < best[0]
            d = BAYER[j % 4, i % 4]
            k = (3 if left else 1) + (1 if (left and j < h * 0.5) else 0) - int((j / h) * 1.2 + d * 0.6)
            facet = int((i * 0.7 + j * 1.3 + seed) % 7 == 0)            # aristas de roca
            spr[j, i, :3] = hexc(rock[int(np.clip(k - facet, 0, 4))]); spr[j, i, 3] = 255
    # nieve: casquete en cada cima y grumos sueltos
    for px_, top, sc in peaks:
        for j in range(int(top), int(top + (h - top) * snow)):
            for i in range(w):
                if spr[j, i, 3] and abs(i + 0.5 - px_) < (j - top + 1) * 0.9 * sc + 1 and r_.random() < 0.93:
                    spr[j, i, :3] = hexc('#ffffff' if i + 0.5 < px_ + 1 else '#c8d8ea')
    for _ in range(int(w * 0.5 * (snow > 0.2))):
        i, j = int(r_.integers(1, w - 2)), int(r_.integers(int(h * 0.3), h - 1))
        if spr[j, i, 3]:
            for dx, dy, c in ((0, 0, '#ffffff'), (1, 0, '#dfe9f4'), (0, 1, '#b8cbe0')):
                if spr[min(h - 1, j + dy), min(w - 1, i + dx), 3]: spr[j + dy if j + dy < h else j, i + dx if i + dx < w else i, :3] = hexc(c)
    for i in range(w):                                                    # nieve en la base
        if snow > 0.2 and spr[h - 1, i, 3] and r_.random() < 0.6: spr[h - 1, i, :3] = hexc('#eef4fa')
    return outline_of(spr, '#24140e')

def make_ice_spire(seed):
    """torre de hielo con agujas (como la hoja de hielo)"""
    r_ = np.random.default_rng(seed)
    w, h = 13, 26
    spr = np.zeros((h, w, 4), np.uint8)
    ramp = ['#1f4f9a', '#2f6ec4', '#4d94e0', '#86c0f4', '#d4ecff']
    for cx, top, half in [(6.5, 0, 2.2), (3, 7, 1.4), (10, 8, 1.4), (6.5, 12, 4.5)]:
        for j in range(top, h):
            hw = min(half, (j - top) * 0.32 + 0.3)
            for i in range(int(cx - hw), int(cx + hw) + 1):
                if 0 <= i < w:
                    k = 4 if i < cx - hw * 0.4 else 3 if i < cx else 2 if i < cx + hw * 0.5 else 1
                    if (j + i) % 6 == 0: k = max(0, k - 1)
                    spr[j, i, :3] = hexc(ramp[k]); spr[j, i, 3] = 255
    return outline_of(spr, '#0e2a5a')

def make_igloo():
    rows = ["....wwwww....", "..wwwwwwwgg..", ".wwwgwwwwwgg.", "wwwwwwgwwwwgg", "wwgwwwwwwgwgg", "wwwww...wwwgg", "wwww.....wwgg", "wwww.....wwgg"]
    cols = {'w': '#f2f6fa', 'g': '#b8c6d6', '.': None}
    spr = np.zeros((len(rows), len(rows[0]), 4), np.uint8)
    for j, r in enumerate(rows):
        for i, ch in enumerate(r):
            c = cols[ch] if ch != '.' else ('#2a3a4a' if j >= 5 and 4 <= i <= 8 else None)
            if c: spr[j, i, :3] = hexc(c); spr[j, i, 3] = 255
    return outline_of(spr, '#5a6a7e')

def make_frozen_tree(seed):
    """arbol helado de ramas rizadas azules"""
    r_ = np.random.default_rng(seed)
    w, h = 15, 18
    spr = np.zeros((h, w, 4), np.uint8)
    def put_(x, y, c):
        if 0 <= x < w and 0 <= y < h: spr[y, x, :3] = hexc(c); spr[y, x, 3] = 255
    for j in range(6, h):
        put_(7, j, '#4d94e0'); put_(8, j, '#2f6ec4')
    for side in (-1, 1):
        x, y = 7.5, 9
        for t in range(9):
            x += side * 0.8; y -= 0.9 - t * 0.12
            put_(int(x), int(y), '#86c0f4'); put_(int(x), int(y) + 1, '#2f6ec4')
        put_(int(x) - side, int(y) + 1, '#d4ecff')
    for t in range(5): put_(7 + (t % 2), 6 - t, '#86c0f4')
    return outline_of(spr, '#0e2a5a')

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

def make_volcano2(seed=3, w=35, h=26):
    """volcan pequeno y detallado: laderas con facetas y estratos de ceniza, crater con borde que brilla,
    coladas de lava que se ramifican y base tramada (sin contorno abajo, para que se funda con el suelo)"""
    r_ = np.random.default_rng(seed)
    spr = np.zeros((h, w, 4), np.uint8)
    ramp = ['#1a0f0e', '#2a1816', '#3e2420', '#56342a', '#704636', '#8a5a44']
    crater_y, crater_hw = 4, 4.5
    for i in range(w):
        dx = (i + 0.5 - w / 2) / (w / 2)
        top = crater_y + abs(dx) ** 1.25 * (h - crater_y - 1) - (0 if abs(dx) > crater_hw / (w / 2) else 0)
        for j in range(int(top), h):
            if j == h - 1 and BAYER[j % 4, i % 4] < abs(dx): continue          # base deshilachada
            lit = dx < 0
            k = (4 if lit else 2) - int((j - top) / (h - top + 1) * 1.6 + BAYER[j % 4, i % 4] * 0.9)
            if abs(dx) < 0.35 and lit: k += 1                                   # cara de la luz
            if (j * 3 + int(abs(dx) * 40)) % 7 == 0: k -= 1                      # estratos de ceniza
            if (i * 5 + j) % 11 == 0 and j > top + 2: k -= 1                     # piedras sueltas
            spr[j, i, :3] = hexc(ramp[int(np.clip(k, 0, 5))]); spr[j, i, 3] = 255
    cx = w / 2
    for i in range(int(cx - crater_hw), int(cx + crater_hw) + 1):            # crater: borde claro, lava dentro
        for j in (crater_y - 1, crater_y, crater_y + 1):
            if 0 <= i < w and 0 <= j < h:
                inner = abs(i + 0.5 - cx) < crater_hw - 1.2 and j >= crater_y
                spr[j, i, :3] = hexc(('#fff2a0' if (i + j) % 3 == 0 else '#ffd23f') if inner and j == crater_y else '#ff7a1a' if inner else '#8a5a44' if i < cx else '#56342a')
                spr[j, i, 3] = 255
    def flow(x, y, dirx, life):                                           # coladas que bajan y se ramifican
        for _ in range(life):
            ix, iy = int(round(x)), int(round(y))
            if not (0 <= ix < w and 0 <= iy < h) or not spr[iy, ix, 3]: return
            spr[iy, ix, :3] = hexc('#ffd23f' if r_.random() < 0.35 else '#ff8a2a')
            if 0 <= ix + 1 < w and spr[iy, ix + 1, 3]: spr[iy, ix + 1, :3] = hexc('#c23a10')
            y += 1; x += dirx * r_.uniform(0.2, 0.8) + r_.uniform(-0.4, 0.4)
            if r_.random() < 0.08 and life > 6: flow(x, y, -dirx, int(life * 0.5))
    flow(cx - 2, crater_y + 2, -1, 18); flow(cx + 1.5, crater_y + 2, 1, 14); flow(cx - 0.5, crater_y + 2, 0.2, 20)
    # contorno oscuro solo arriba y a los lados (abajo se funde con el suelo)
    m = spr[..., 3] > 0
    edge = ndimage.binary_dilation(m) & ~m
    edge[h - 3:, :] = False
    spr[edge, :3] = hexc('#0c0607'); spr[edge, 3] = 255
    return spr

# ------------------------------------------------------------------ nucleos urbanos (casas alrededor de una plaza, sin murallas)
ROOFS = {'terracota': ['#4a1c12', '#7a3220', '#a84a30', '#cc6c48', '#e08c62'],
         'marron':    ['#34201a', '#523422', '#704a32', '#8e6446', '#ac7e5a'],
         'pizarra':   ['#262c36', '#3a434f', '#525d6b', '#707c8a', '#909cab'],
         'nieve':     ['#7f93a8', '#a6b8ca', '#cbd8e4', '#e6eef4', '#ffffff']}
ROOFS['paja'] = ['#3e2a18', '#5e4226', '#806036', '#a07c48', '#bc9a62']
WALLS = {'yeso': ['#efe4cc', '#d4c6a8', '#b0a284'], 'madera': ['#a86e44', '#865434', '#643c26'],
         'piedra': ['#bcb6aa', '#9a948a', '#78726a']}

def make_house2(seed, roof, wall, w=11, chimney=True):
    """casa vista de frente y algo desde arriba: tejado a dos aguas con tejas (luz a la izquierda), alero,
    fachada con puerta y ventanas, lado derecho en sombra y chimenea"""
    r_ = np.random.default_rng(seed)
    R, Wl = ROOFS[roof], WALLS[wall]
    rh = w // 2 + 1; wh = 5 if w >= 11 else 4
    h = rh + wh + 1
    spr = np.zeros((h, w, 4), np.uint8)
    def put_(x, y, c):
        if 0 <= x < w and 0 <= y < h: spr[y, x, :3] = hexc(c); spr[y, x, 3] = 255
    cx = (w - 1) / 2
    for j in range(rh):
        half = (j + 1) * (w / 2) / rh
        for i in range(w):
            dx = i - cx
            if abs(dx) <= half:
                k = 3 if dx < -0.5 else (4 if abs(dx) <= 0.5 else 1)      # cumbrera clara en el centro
                if dx < 0 and dx > -half * 0.45: k = 2 if j % 2 else 3
                if j % 2 == 1 and abs(dx) > 0.5: k = max(0, k - 1)        # filas de tejas
                if abs(abs(dx) - half) < 0.6: k = 0                         # borde del tejado
                put_(i, j, R[k])
    for i in range(w): put_(i, rh - 1, R[0] if i in (0, w - 1) else R[1])  # alero
    for j in range(rh, rh + wh):
        for i in range(1, w - 1):
            side = i >= w - 3
            put_(i, j, Wl[2] if side else (Wl[0] if i < w // 2 else Wl[1]))
    door = w // 2 - (1 if w > 9 else 0)
    for j in range(rh + wh - 3, rh + wh): put_(door, j, '#3a2214'); put_(door + 1, j, '#5a3a22')
    for wx in ([2] if w <= 9 else [2, w - 5]):                               # ventanas con marco
        put_(wx, rh + 1, '#7fc4e8'); put_(wx, rh + 2, '#4a8ab8')
        if wx + 1 < w - 3: put_(wx + 1, rh + 1, '#bfe4f6'); put_(wx + 1, rh + 2, '#7fc4e8')
    for i in range(1, w - 1): put_(i, h - 1, '#4a3a2a')                    # zocalo
    if chimney:
        x0 = int(cx + w * 0.22)
        for j in range(max(0, int(rh * 0.25) - 2), int(rh * 0.25) + 1):
            put_(x0, j, '#7a5a4a'); put_(x0 + 1, j, '#5a3e32')
    return outline_of(spr, '#1e120c')

def make_church(seed, dome='teal'):
    """iglesia con torre de campanario, cupula bulbosa y cruz (como la referencia de aldea)"""
    body = make_house2(seed, 'marron', 'piedra', w=13, chimney=False)
    bh, bw = body.shape[:2]
    tw, th = 7, 20
    dcol = {'teal': ['#1e5a56', '#2f8a84', '#5fbfb4', '#a8e6dc'], 'cobre': ['#5a2a16', '#8a4a2a', '#b86c42', '#e09a6a']}[dome]
    H_ = th + 9; W_ = bw + tw - 2
    spr = np.zeros((H_, W_, 4), np.uint8)
    spr[H_ - bh:, tw - 2:tw - 2 + bw] = body
    def put_(x, y, c):
        if 0 <= x < W_ and 0 <= y < H_: spr[y, x, :3] = hexc(c); spr[y, x, 3] = 255
    for j in range(9, H_):                                                 # torre de piedra
        for i in range(tw):
            put_(i, j, '#d6d0c4' if i < 2 else '#b4aea2' if i < 5 else '#8a8478')
        if j in (13, 18): put_(3, j, '#3a2a1e')                             # ventanitas del campanario
    for j, half in enumerate([0.6, 1.4, 2.4, 3.0, 3.2, 2.6, 1.6]):          # cupula bulbosa
        for i in range(tw):
            dx = i - 3
            if abs(dx) <= half: put_(i, 2 + j, dcol[3] if dx < -half * 0.3 else dcol[2] if dx < half * 0.3 else dcol[1])
    put_(3, 0, '#ffd23f'); put_(3, 1, '#ffd23f'); put_(2, 1, '#e0b030'); put_(4, 1, '#e0b030')   # cruz
    return outline_of(spr, '#1e120c')

def make_village(seed, n, big=False):
    """nucleo urbano: manzanas de casas pegadas en filas, calles de tierra entre filas, plaza con iglesia y fuente
    (pueblo grande) o pozo (aldea), y algun arbol en los bordes"""
    r_ = np.random.default_rng(seed)
    nrows = 3 if big else 2
    roww = 38 if big else 26
    W_, H_ = roww + 16, nrows * 10 + (30 if big else 16)
    spr = np.zeros((H_, W_, 4), np.uint8)
    def put_(x, y, c):
        if 0 <= x < W_ and 0 <= y < H_: spr[y, x, :3] = hexc(c); spr[y, x, 3] = 255
    def dirt(x, y): put_(x, y, '#b09a72' if (x * 5 + y * 3) % 7 else '#93805c')
    top = 20 if big else 6
    # suelo de tierra bajo todo el pueblo (bordes irregulares tramados)
    cx, cy = W_ / 2, top + nrows * 5 + 2
    for y in range(H_):
        for x in range(W_):
            e = ((x - cx) / (roww / 2 + 5)) ** 2 + ((y - cy) / (nrows * 5 + 6)) ** 2
            if e < 0.85 or (e < 1.0 and BAYER[y % 4, x % 4] > (e - 0.85) / 0.15): dirt(x, y)
    items = []
    if big:                                                                # iglesia al fondo, en el centro
        ch = make_church(seed, 'cobre')
        items.append((W_ // 2 - ch.shape[1] // 2, top + 6 - ch.shape[0], ch))
    for rr in range(nrows):
        x = 7 + (rr % 2) * 3 + int(r_.integers(0, 3))
        yb = top + rr * 10 + 10                                            # pie de la fila
        gap_lo, gap_hi = (W_ // 2 - 7, W_ // 2 + 7) if (big and rr == 1) else (-1, -1)   # hueco para la plaza
        while x < 7 + roww - 7:
            w = int(r_.choice([9, 9, 11, 11, 13]))
            if gap_lo <= x + w / 2 <= gap_hi: x = gap_hi + 1; continue
            if x + w > 7 + roww + 2: break
            hs = make_house2(int(r_.integers(0, 9999)), str(r_.choice(['paja', 'paja', 'marron'])),
                             str(r_.choice(['yeso', 'yeso', 'madera', 'piedra'])), w, chimney=r_.random() < 0.6)
            items.append((x, yb - hs.shape[0] + int(r_.integers(0, 2)), hs))
            x += w - 1                                                     # pegadas (comparten pared)
            if r_.random() < 0.15: x += 3                                  # algun callejon
    if big:                                                                # fuente en la plaza
        fx_, fy_ = W_ // 2, top + 18
        for dx, dy, c in ((-2, 0, '#9a948a'), (-1, 0, '#4a8ab8'), (0, 0, '#7fc4e8'), (1, 0, '#4a8ab8'), (2, 0, '#9a948a'),
                          (-2, 1, '#78726a'), (-1, 1, '#78726a'), (0, 1, '#78726a'), (1, 1, '#78726a'), (2, 1, '#78726a'), (0, -1, '#bfe4f6'), (0, -2, '#ffffff')):
            put_(fx_ + dx, fy_ + dy, c)
    for x, y, hs in sorted(items, key=lambda t: t[1] + t[2].shape[0]):     # de atras adelante
        hh, hw_ = hs.shape[:2]
        for jj in range(hh):
            for ii in range(hw_):
                if hs[jj, ii, 3] and 0 <= x + ii < W_ and 0 <= y + jj < H_: spr[y + jj, x + ii] = hs[jj, ii]
    if not big:                                                            # pozo delante de la aldea
        wx, wy = W_ // 2 + int(r_.integers(-6, 7)), H_ - 3
        for dx, dy, c in ((-1, 0, '#8a8478'), (0, 0, '#2a4a6a'), (1, 0, '#8a8478'), (-1, 1, '#6a645a'), (0, 1, '#6a645a'), (1, 1, '#6a645a'),
                          (-1, -2, '#6a3e22'), (1, -2, '#6a3e22'), (-1, -3, '#8a3220'), (0, -3, '#a84a30'), (1, -3, '#8a3220')):
            put_(wx + dx, wy + dy, c)
    ys_, xs_ = np.where(spr[..., 3] > 0)
    return spr[ys_.min():ys_.max() + 1, xs_.min():xs_.max() + 1]

# ------------------------------------------------------------------ formas de las laminas de referencia, en pixel art
SANDSTONE = ['#5a2410', '#84381c', '#a8522c', '#c86e40', '#e08c5a', '#f0aa78']
def make_butte(seed, kind='pillar'):
    """arenisca naranja: columna, dos columnas o meseta con falda de arena (como la lamina)"""
    r_ = np.random.default_rng(seed)
    if kind == 'mesa': w, h = 25, 20
    elif kind == 'twin': w, h = 21, 24
    else: w, h = 13, 25
    spr = np.zeros((h, w, 4), np.uint8)
    def col_(x0, x1, top, bot):
        for i in range(x0, x1):
            rel = (i - x0) / max(1, x1 - x0 - 1)
            for j in range(top, bot):
                k = 4 if rel < 0.25 else 3 if rel < 0.55 else 2 if rel < 0.8 else 1
                if (i * 3 + seed) % 4 == 0 and j > top + 1: k -= 1        # estrias verticales
                if j == top: k = 5 if rel < 0.6 else 4                    # techo al sol
                spr[j, i, :3] = hexc(SANDSTONE[max(0, k)]); spr[j, i, 3] = 255
    base = h - 5
    for i in range(w):                                                    # falda de arena con puntitos
        e = abs(i + 0.5 - w / 2) / (w / 2)
        for j in range(int(base + e * 3), h):
            k = 4 if i < w * 0.4 else 3 if i < w * 0.75 else 2
            if (i * 7 + j * 3) % 5 == 0: k -= 1
            spr[j, i, :3] = hexc(SANDSTONE[k]); spr[j, i, 3] = 255
    if kind == 'mesa':
        col_(3, w - 3, 5, base + 1)
    elif kind == 'twin':
        col_(4, 9, 1, base + 1); col_(11, 17, 6, base + 1)
    else:
        col_(4, 9, 1, base + 1)
    return outline_of(spr, '#2a0e06')

STONE = ['#2e2014', '#4a3420', '#6a4c30', '#8a6a46', '#a88a62']
MOSS = ['#2f5a24', '#4a8034', '#6aa444', '#94c860']
def make_menhir(seed, dolmen=False):
    """menhir (o dolmen) de piedra parda con musgo en la base y arriba (como la lamina)"""
    r_ = np.random.default_rng(seed)
    w, h = (19, 14) if dolmen else (7, 15)
    spr = np.zeros((h, w, 4), np.uint8)
    def slab(x0, x1, top, bot, tilt=0.0):
        for j in range(top, bot):
            off = int(round((bot - j) * tilt))
            for i in range(x0 + off, x1 + off):
                if not (0 <= i < w): continue
                rel = (i - x0 - off) / max(1, x1 - x0 - 1)
                k = 3 if rel < 0.35 else 2 if rel < 0.7 else 1
                if j == top: k = 4
                if (j * 5 + i) % 7 == 0: k -= 1                         # textura de la piedra
                c = STONE[max(0, k)]
                if j >= bot - 2 and r_.random() < 0.7: c = MOSS[1 if rel > 0.5 else 2]
                if j <= top + 1 and r_.random() < 0.45: c = MOSS[2 if rel < 0.5 else 1]
                spr[j, i, :3] = hexc(c); spr[j, i, 3] = 255
    if dolmen:
        slab(2, 6, 4, h, 0.0); slab(13, 17, 5, h, 0.0); slab(0, 19, 1, 5, 0.0)
    else:
        slab(1, 6, 0, h, r_.uniform(-0.12, 0.12))
    return outline_of(spr, '#1a120a')

def make_spires(seed):
    """grupo de agujas de roca puntiagudas con musgo al pie"""
    r_ = np.random.default_rng(seed)
    w, h = 19, 17
    spr = np.zeros((h, w, 4), np.uint8)
    for k in sorted(range(5), key=lambda _: r_.random()):
        cx = 3 + int(r_.integers(0, w - 6)); top = int(r_.integers(0, 8)); half = r_.uniform(1.6, 2.8)
        for j in range(top, h):
            hw = (j - top + 1) / (h - top) * half
            for i in range(int(cx - hw), int(cx + hw) + 1):
                if 0 <= i < w:
                    rel = (i - (cx - hw)) / max(0.5, 2 * hw)
                    c = STONE[3 if rel < 0.4 else 2 if rel < 0.7 else 1]
                    if j >= h - 3 and r_.random() < 0.6: c = MOSS[1 if rel > 0.5 else 2]
                    spr[j, i, :3] = hexc(c); spr[j, i, 3] = 255
    return outline_of(spr, '#1a120a')

def make_mound(seed, w=17, h=8):
    """monticulo de hierba con puntitos (como las colinas verdes de la lamina)"""
    r_ = np.random.default_rng(seed)
    ramp = ['#24521e', '#33702a', '#4a9036', '#68ae46', '#90cc62']
    balls = [(w / 2 + r_.uniform(-3, 3), h + 0.5, r_.uniform(w * 0.38, w * 0.48)), (w / 2 + r_.uniform(-5, 5), h + 1.0, w * 0.3)]
    spr = shade_spheres(w, h, balls, ramp, '#16300f', tex=0.25, seed=seed)
    for _ in range(int(w * 0.6)):
        j, i = int(r_.integers(1, h - 1)), int(r_.integers(1, w - 1))
        if spr[j, i, 3] and tuple(spr[j, i, :3]) != hexc('#16300f'): spr[j, i, :3] = hexc(ramp[1])
    return spr

def make_mesa(seed, ramp_top, ramp_rock, w=29, h=32):
    """meseta de roca escalonada (como las montanas de Digimon): pisos con cara de roca a rayas y techo con hierba"""
    r_ = np.random.default_rng(seed)
    spr = np.zeros((h, w, 4), np.uint8)
    tiers = []
    base_w, y_bot = w - 2, h - 1
    n = int(r_.integers(2, 4))
    for k in range(n):
        tw = int(base_w * (1 - k * 0.27)); th = int(r_.integers(6, 10))
        cx = w / 2 + r_.uniform(-2.5, 2.5) * k
        tiers.append((cx, tw, y_bot - th, y_bot)); y_bot -= th - 2
    for cx, tw, yt, yb in tiers:
        x0 = int(cx - tw / 2)
        for i in range(tw):
            rel = i / max(1, tw - 1)
            for j in range(yt + 2, yb + 1):
                k = 3 if rel < 0.22 else 2 if rel < 0.55 else 1 if rel < 0.8 else 0
                if (i + int(seed)) % 4 == 0: k = max(0, k - 1)                      # rayas verticales de la roca
                if (j - yt) % 5 == 0 and rel > 0.1: k = max(0, k - 1)              # estratos
                if 0 <= x0 + i < w and 0 <= j < h: spr[j, x0 + i, :3] = hexc(ramp_rock[k]); spr[j, x0 + i, 3] = 255
            # techo: elipse aplanada con luz a la izquierda
            for j in range(yt - 1, yt + 3):
                e = ((i + 0.5 - tw / 2) / (tw / 2)) ** 2 + ((j - yt - 1) / 2.2) ** 2
                if e <= 1 and 0 <= x0 + i < w and 0 <= j < h:
                    k = 3 if rel < 0.35 else 2 if rel < 0.7 else 1
                    if j == yt + 2: k = 0
                    spr[j, x0 + i, :3] = hexc(ramp_top[k]); spr[j, x0 + i, 3] = 255
    for _ in range(4):                                                       # matojos en las cornisas
        cx, tw, yt, yb = tiers[int(r_.integers(0, len(tiers)))]
        i = int(cx - tw / 2 + r_.integers(1, max(2, tw - 1)))
        for dx, dy, c in ((0, 0, ramp_top[2]), (1, 0, ramp_top[1]), (0, -1, ramp_top[3])):
            if 0 <= i + dx < w and 0 <= yt + dy < h: spr[yt + dy, i + dx, :3] = hexc(c); spr[yt + dy, i + dx, 3] = 255
    return outline_of(spr, '#2a1a10')

def make_round_hill(seed, ramp, w=25, h=12):
    r_ = np.random.default_rng(seed)
    balls = [(w / 2 + r_.uniform(-6, 6), h - 1.0 + r_.uniform(0, 2), r_.uniform(6.5, 9.5)) for _ in range(3)]
    spr = shade_spheres(w, h, balls, ramp, '#2a3a1a', tex=0.2, seed=seed)
    return spr

# ------------------------------------------------------------------ rios (Ebro y Jalon), en el este se vuelven de lava
river = np.zeros((H, W), bool)
river_core = np.zeros((H, W), bool)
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
                            river_core[yi, xi] = True
    return out

def water(x, y, d2, w):
    edge = d2 > (w - 0.7) ** 2
    if biome[y, x] == LAVA:                                               # rio de lava: borde oscuro, naranja y nucleo amarillo
        if edge: return hexc('#6a1a0a') if d2 > (w - 0.3) ** 2 else hexc('#e0501a')
        return hexc('#fff2a0') if (x * 5 + y * 3) % 9 == 0 else hexc('#ffd23f') if d2 < 1.2 else hexc('#ff9a2a')
    if biome[y, x] == ICE:
        return hexc('#8fa9b4') if edge else hexc('#eef6f8') if (x + y) % 5 == 0 else hexc('#c4d9e0')
    if edge: return hexc('#4f7c86')
    return hexc('#cfe4e8') if (x * 3 + y * 7) % 11 == 0 else hexc('#86aeb6') if (x + y) % 2 else hexc('#7ba5ad')

EBRO = [(0.30, 0.41), (0.36, 0.44), (0.41, 0.47), (0.45, 0.54), (0.46, 0.59), (0.53, 0.63), (0.60, 0.68),
        (0.66, 0.72), (0.72, 0.76), (0.77, 0.80), (0.83, 0.83), (0.90, 0.84), (0.99, 0.86)]
JALON = [(0.08, 0.70), (0.16, 0.66), (0.24, 0.63), (0.31, 0.60), (0.38, 0.58), (0.45, 0.57)]
ebro_pts = polyline(EBRO, 3, water)
# rios que bajan del hielo y se ramifican por la llanura y el bosque (como en un mapa de fantasia)
BRANCHES = [
    ([(0.36, 0.40), (0.35, 0.46), (0.31, 0.52)], 3),
    ([(0.31, 0.52), (0.22, 0.55), (0.13, 0.57)], 1),
    ([(0.31, 0.52), (0.27, 0.60), (0.24, 0.70)], 1),
    ([(0.31, 0.52), (0.36, 0.59), (0.39, 0.68)], 1),
    ([(0.31, 0.52), (0.39, 0.55), (0.455, 0.565)], 1),
    ([(0.27, 0.60), (0.20, 0.64), (0.15, 0.72)], 1),
]
jalon_pts = []
branch_lines = []
for pts, wd in BRANCHES:
    _l = polyline(pts, wd, water); branch_lines.append(_l); jalon_pts += _l

# ------------------------------------------------------------------ zonas (22) y camino curvo
NODES_UV = [
    (0.09, 0.69), (0.17, 0.59), (0.14, 0.47), (0.25, 0.52), (0.31, 0.44),        # bosque (izquierda)
    (0.40, 0.37), (0.36, 0.25), (0.43, 0.14), (0.49, 0.045),                     # hielo (norte)
    (0.53, 0.30), (0.53, 0.47), (0.40, 0.56), (0.455, 0.625),                    # llanura y ciudad (centro)
    (0.38, 0.77), (0.27, 0.88), (0.47, 0.89),                                    # desierto (abajo)
    (0.63, 0.75), (0.82, 0.86), (0.67, 0.58),                                    # lava (derecha)
    (0.93, 0.25), (0.89, 0.07), (0.71, 0.06),                                    # mundo de nubes: entra por la derecha y bordea por arriba (el castillo queda en medio)
]
nodes = [to_px(u, v) for u, v in NODES_UV]
_areas = len(json.load(open('app/src/main/assets/data.json'))['areas'])
assert len(nodes) == _areas, f'el mapa tiene {len(nodes)} puntos y hay {_areas} niveles'   # un punto por nivel
PATH = []
for i, ((x0, y0), (x1, y1)) in enumerate(zip(nodes, nodes[1:])):
    L = math.hypot(x1 - x0, y1 - y0)
    nx, ny = -(y1 - y0) / max(L, 1), (x1 - x0) / max(L, 1)
    bend = (0.16 if i % 2 == 0 else -0.16) * L
    cx, cy = (x0 + x1) / 2 + nx * bend, (y0 + y1) / 2 + ny * bend
    steps = int(L * 2.2) + 2
    PATH.append([((1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t * t * x1, (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t * t * y1)
                 for t in (st / steps for st in range(steps + 1))])
road_thin = np.zeros((H, W), bool)                     # solo las rayas y los puntos (para los pueblos)
for seg in PATH:
    for x, y in seg:
        road[max(0, int(y) - 5):int(y) + 6, max(0, int(x) - 5):int(x) + 6] = True
        road_thin[max(0, int(y) - 2):int(y) + 4, max(0, int(x) - 2):int(x) + 4] = True
for x, y in nodes:
    road[max(0, int(y) - 10):int(y) + 11, max(0, int(x) - 10):int(x) + 11] = True
    road_thin[max(0, int(y) - 12):int(y) + 6, max(0, int(x) - 7):int(x) + 8] = True   # el Digimon se pone encima del punto

# ------------------------------------------------------------------ decorado grande (pocos y detallados), ordenado de arriba abajo
deco = []
used = []
def free(x, y, r): return all((x - a) ** 2 + (y - b) ** 2 >= (r + c) ** 2 for a, b, c in used)
def scatter(b, count, make, pad=4, rad=5, need=0.55):
    count = int(round(count * KA))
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
def tree_kind(x, y):
    if WEIGHTS[LAVA, y, x] > 0.2: return None                             # junto a la lava no crecen arboles
    if WEIGHTS[ICE, y, x] > 0.15: return 'snow'
    if WEIGHTS[DESERT, y, x] > 0.15: return 'olive'
    return 'green' if rng.random() < 0.7 else 'lime'
def tree_spr(kind, species, size):
    key = (kind, species, round(size, 2), int(rng.integers(0, 4)))
    if key not in TREE_CACHE: TREE_CACHE[key] = make_tree(hash(key) % 9973, kind, species, size)
    return TREE_CACHE[key]
GREEN_PINES = [make_pine(s + 30, snowy=False) for s in range(4)]
def tree_at(x, y, species=None):
    kind = tree_kind(x, y)
    if kind is None: return lambda: None
    if species is None: species = ['oak', 'oak', 'wide', 'umbrella', 'tall', 'cypress', 'pine'][int(rng.integers(0, 7))]
    if species == 'pine':
        spr = GREEN_PINES[int(rng.integers(0, len(GREEN_PINES)))] if kind != 'snow' else PINES[int(rng.integers(0, len(PINES)))]
    else:
        spr = tree_spr(kind, species, float(rng.choice([0.75, 0.85, 1.0, 1.0])))
    return lambda: (shadow(x + 3, y, max(4, spr.shape[1] // 3), 2), blit(x, y, spr))
def grove(b, count, n_rng, R, mix, need=0.5):
    count = int(round(count * KA))
    """arboledas: grupos apretados de arboles de varias especies (en vez de arboles sueltos por todo)"""
    made = 0; tries = 0
    while made < count and tries < 1500:
        tries += 1
        cx, cy = int(rng.integers(10, W - 10)), int(rng.integers(20, H - 8))
        if not onland(cx, cy, 4) or WEIGHTS[b, cy, cx] < need or road[cy, cx] or river[cy, cx] or not free(cx, cy, R * 0.35): continue
        made += 1
        main = mix[int(rng.integers(0, len(mix)))]
        n = int(rng.integers(*n_rng))
        placed = []
        for _ in range(n * 6):
            if len(placed) >= n: break
            a = rng.uniform(0, 2 * math.pi); r = R * math.sqrt(rng.random())
            x, y = int(cx + math.cos(a) * r), int(cy + math.sin(a) * r * 0.7)
            if not onland(x, y, 3) or road[y, x] or river[y, x]: continue
            if any((x - px_) ** 2 + (y - py_) ** 2 < 25 for px_, py_ in placed): continue
            if not free(x, y - 6, 3): continue                          # ni encima de picos, pueblos ni volcan
            sp = main if rng.random() < 0.6 else mix[int(rng.integers(0, len(mix)))]
            placed.append((x, y)); deco.append((y, x, tree_at(x, y, sp)))
        used.append((cx, cy, R * 0.8))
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
VOLC = make_volcano2()
vol_tops = []
lava_in = ndimage.distance_transform_edt(land & (biome == LAVA) & ~river)
for _ in range(1):                                                        # con un volcan basta, en el extremo derecho
    cand = np.where(lava_in >= min(15 * KL, lava_in.max() * 0.8))         # lejos del borde para que no se salga
    k_ = int(np.argmax(cand[1]))
    y, x = int(cand[0][k_]), int(cand[1][k_])
    if lava_in[y, x] < 6: break
    used.append((x, y - 6, 18))
    deco.append((y + 2, x, (lambda X, Y: (lambda: (shadow(X + 4, Y, 15, 2), blit(X, Y, VOLC))))(x, y + 2)))
    vol_tops.append([int(x), int(y + 2 - 25)])
    VOLC_POS = (int(x), int(y + 2))
    lava_in[max(0, y - 60):y + 60, max(0, x - 60):x + 60] = 0

# pueblos compactos amurallados (la ciudad grande en el centro y aldeas junto a algunas zonas)
ALDEA = np.array(Image.open('tools/worldmap/aldea_pixel.png').convert('RGBA'))
ALDEA[..., 3] = np.where(ALDEA[..., 3] > 127, 255, 0)
# se le quita el bloque de tierra de debajo (el lateral del diorama) para que se asiente en el terreno
_GROUND = {(0x77, 0xaa, 0x5b), (0x2c, 0x60, 0x58), (0xe6, 0xca, 0x97)}
for _x in range(ALDEA.shape[1]):
    _low = -1
    for _y in range(ALDEA.shape[0] // 2, ALDEA.shape[0]):
        if ALDEA[_y, _x, 3] and tuple(int(c) for c in ALDEA[_y, _x, :3]) in _GROUND: _low = _y
    if _low >= 0: ALDEA[_low + 1:, _x, 3] = 0
_ys = np.where(ALDEA[..., 3].any(1))[0]
ALDEA = ALDEA[:_ys.max() + 1]
def place_town(u, v, cols, nrows, big, seed, use_asset=True):
    spr = ALDEA if use_asset else make_village(seed, cols * nrows + (3 if big else 1), big)
    h_, w_ = spr.shape[:2]
    x0, y0 = to_px(u, v)
    for rad in range(0, 100, 2):                                            # busca un hueco sin camino ni rio cerca del sitio pedido
        for ang in np.linspace(0, 2 * math.pi, 12, endpoint=False):
            x, y = int(x0 + math.cos(ang) * rad), int(y0 + math.sin(ang) * rad)
            xa, ya = x - w_ // 2, y - h_ + 1
            if xa < 2 or ya < 2 or xa + w_ >= W - 2 or y >= H - 2: continue
            op = spr[..., 3] > 0                                         # solo cuentan los pixeles pintados
            if not land[ya:y + 1, xa:xa + w_][op].all(): continue
            if road_thin[ya:y + 1, xa:xa + w_][op].any(): continue
            if not big and river[ya:y + 1, xa:xa + w_][op].mean() > 0.04: continue   # la ciudad grande puede estar sobre el Ebro
            if not free(x, y - h_ // 2, max(w_, h_) * 0.42): continue
            used.append((x, y - h_ // 2, max(w_, h_) * 0.48))
            river[max(0, ya - 4):y + 8, max(0, xa - 9):xa + w_ + 9] = True    # nada encima ni pegado (arboles incluidos)
            deco.append((y, x, (lambda X, Y: (lambda: (shadow(X + 3, Y + 1, w_ // 2, 2), blit(X, Y, spr))))(x, y)))
            return (x, y)
    return None
placed_towns = []
for uv, big in [((0.455, 0.595), True), ((0.22, 0.645), False), ((0.58, 0.52), False), ((0.20, 0.50), False), ((0.35, 0.71), False)]:
    r = place_town(uv[0], uv[1], 3, 2, big, 1 + len(placed_towns))
    if r is None: r = place_town(uv[0], uv[1], 2, 2, False, 20 + len(placed_towns), use_asset=False)   # nucleo pequeno si la aldea no cabe
    placed_towns.append(r)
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

def windmill(u, v):
    x, y = map(int, to_px(u, v))
    used.append((x, y, 6))
    rows = ["w.....w", ".w...w.", "..wrw..", "...r...", "..wrw..", ".wkskw.", "w.kssk.", "..kssk.", "..kskk.", "..kdsk.", "..kkkk."]
    deco.append((y, x, lambda: sprite(x, y, rows, {'w': '#f2e6cf', 'r': '#c8463c', 's': '#d9cfb8', 'd': '#6b4a2f', 'k': '#1a120c'})))
for uv in [(0.51, 0.67), (0.40, 0.69)]:
    if onland(*to_px(*uv), pad=4) and not road[int(to_px(*uv)[1]), int(to_px(*uv)[0])]: windmill(*uv)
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

GRASS_TOP = ['#4f6a2a', '#6a8436', '#86a043', '#a3ba57']
MESA_ROCK = ['#5a3a24', '#7a5032', '#9c6a42', '#bf8a58']
SAND_TOP = ['#a68a5c', '#bba06c', '#cfb47e', '#e0c894']
SAND_ROCK = ['#7a5232', '#96683e', '#b4824e', '#cf9e64']
MESAS_G = [make_mesa(s, GRASS_TOP, MESA_ROCK) for s in range(3)]
MESAS_D = [make_mesa(s + 5, SAND_TOP, SAND_ROCK) for s in range(3)]
def mesa_at(lst):
    def f(x, y):
        spr = lst[int(rng.integers(0, len(lst)))]
        return lambda: (shadow(x + 4, y, spr.shape[1] // 2, 2), blit(x, y, spr))
    return f
RHILLS = [make_round_hill(s, ['#3f5a22', '#55722c', '#6e8c38', '#8aa646', '#a6bf5a']) for s in range(4)]
def rhill_at(x, y):
    spr = RHILLS[int(rng.integers(0, len(RHILLS)))]
    return lambda: blit(x, y, spr)

SPIRES = [make_ice_spire(s) for s in range(3)]
IGLOO = make_igloo()
FROZEN = [make_frozen_tree(s) for s in range(3)]
def pick_at(lst, sh_=None):
    def f(x, y):
        spr = lst[int(rng.integers(0, len(lst)))]
        return lambda: ((shadow(x + 2, y, max(2, spr.shape[1] // 3), 1) if sh_ else None), blit(x, y, spr))
    return f
# ---- cordilleras: cadenas de picos solapados a lo largo de una linea (mas altos en el centro)
GREY_ROCK = ['#2e2a2a', '#4a4442', '#665e58', '#847a70', '#a29686']
def mountain_range(pts_uv, n, rock=None, snow=0.32, big=1.0, seed=0):
    xs_, ys_ = [], []
    for k in range(n):
        t = k / max(1, n - 1)
        seg = min(len(pts_uv) - 2, int(t * (len(pts_uv) - 1)))
        tt = t * (len(pts_uv) - 1) - seg
        u = pts_uv[seg][0] + (pts_uv[seg + 1][0] - pts_uv[seg][0]) * tt
        v = pts_uv[seg][1] + (pts_uv[seg + 1][1] - pts_uv[seg][1]) * tt
        x, y = to_px(u, v)
        x += rng.uniform(-3, 3); y += rng.uniform(-2, 2)
        sc = big * (0.65 + 0.5 * math.sin(t * math.pi))                   # picos mayores en medio de la cadena
        w_, h_ = int(31 * sc) | 1, int(26 * sc)
        x, y = int(x), int(y)
        if not onland(x, y, 2) or road_thin[max(0, y - h_ // 2):y + 2, max(0, x - w_ // 3):x + w_ // 3].any() or river_core[y, x]: continue
        spr = make_mountain(seed * 31 + k, w_, h_, rock=rock, snow=snow)
        used.append((x, y - h_ // 3, w_ * 0.35))
        deco.append((y, x, (lambda X, Y, S: (lambda: blit(X, Y, S)))(x, y, spr)))
def grow_range(b, n_peaks, rock=None, snow=0.32, big=1.0, seed=0, need=0.5, tries=300):
    """cordillera: empieza en un sitio libre del bioma y va encadenando picos solapados (cada 9-11 px) en una direccion"""
    n_peaks = int(round(n_peaks * KL))
    block = ndimage.binary_dilation(road_thin, iterations=2) | river_core
    best = []
    for _ in range(tries):
        x0, y0 = int(rng.integers(10, W - 10)), int(rng.integers(20, H - 10))
        if not onland(x0, y0, 3) or WEIGHTS[b, y0, x0] < need or block[y0, x0]: continue
        ang = rng.uniform(-0.45, 0.45)                                 # casi horizontal: asi se lee como sierra
        chain = []
        for sgn in (1, -1):                                            # crece hacia los dos lados
            x, y = float(x0), float(y0)
            for k in range(n_peaks):
                if k or sgn == 1:
                    if not (0 <= int(y) < H and 0 <= int(x) < W): break
                    ok = onland(x, y, 3) and WEIGHTS[b, int(y), int(x)] >= need * 0.8 and not block[max(0, int(y) - int(9 * big)):int(y) + 2, max(0, int(x) - int(6 * big)):int(x) + int(6 * big) + 1].any()
                    ok = ok and free(int(x), int(y), 6)
                    if not ok: break
                    chain.append((int(x), int(y)))
                ang = float(np.clip(ang + rng.uniform(-0.3, 0.3), -0.6, 0.6))
                x += math.cos(ang) * sgn * rng.uniform(9, 12) * big; y += math.sin(ang) * sgn * rng.uniform(5, 8) * big
        if len(chain) > len(best): best = chain
        if len(best) >= n_peaks: break
    if len(best) < 2: return 0
    best.sort(key=lambda p_: p_[0])
    for k, (x, y) in enumerate(best):
        t = k / max(1, len(best) - 1)
        sc = big * (0.6 + 0.5 * math.sin(t * math.pi))                   # mas altos en el centro de la cadena
        w_, h_ = int(31 * sc) | 1, int(26 * sc)
        spr = make_mountain(seed * 31 + k, w_, h_, rock=rock, snow=snow)
        used.append((x, y - h_ // 3, w_ * 0.42))
        deco.append((y, x, (lambda X, Y, S: (lambda: blit(X, Y, S)))(x, y, spr)))
    return len(best)
# Pirineo en el hielo, sierras grises en el bosque y en el sur del desierto
_ranges = (grow_range(ICE, 5, snow=0.45, big=0.7, seed=1, need=0.5), grow_range(ICE, 4, snow=0.45, big=0.65, seed=2, need=0.5), grow_range(ICE, 4, snow=0.45, big=0.6, seed=5, need=0.5),
      grow_range(FOREST, 5, rock=GREY_ROCK, snow=0.25, big=0.9, seed=3, need=0.45), grow_range(DESERT, 5, rock=GREY_ROCK, snow=0.0, big=0.85, seed=4, need=0.5))

BUTTES = [make_butte(s, k) for s in range(2) for k in ('pillar', 'twin', 'mesa')]
MENHIRS = [make_menhir(s) for s in range(4)] + [make_menhir(9, dolmen=True)]
SPIKES = [make_spires(s) for s in range(3)]
MOUNDS = [make_mound(s) for s in range(4)] + [make_mound(7, 23, 10)]
RED_CR = [make_crystal(s + 50, ['#6a0e1a', '#a81e2a', '#e04a4a', '#ffb0a8'], '#2a0408') for s in range(3)]
GREEN_CR = [make_crystal(s + 60, ['#0e4a2a', '#1e7a44', '#3ab06a', '#a8f0c0'], '#04200e') for s in range(2)]

# hielo: bosquecillos de pinos, torres de hielo, iglus y cristales azules
grove(ICE, 2, (3, 6), 9, ['pine'], need=0.55)
scatter(ICE, 2, pick_at(SPIRES, True), pad=4, rad=8, need=0.7)
scatter(ICE, 3, pick_at([IGLOO], True), pad=4, rad=7, need=0.7)
scatter(ICE, 2, pick_at(FROZEN), pad=3, rad=6, need=0.7)
scatter(ICE, 4, crystal_at(ICECR), pad=3, rad=6, need=0.7)
# bosque: arboledas, menhires y dolmenes, agujas de roca, monticulos verdes
grove(FOREST, 18, (4, 9), 10, ['oak', 'wide', 'umbrella', 'tall', 'cypress', 'pine'], need=0.35)
scatter(FOREST, 4, pick_at(MENHIRS, True), pad=3, rad=6, need=0.5)
scatter(FOREST, 2, pick_at(SPIKES, True), pad=4, rad=8, need=0.5)
scatter(FOREST, 4, pick_at(MOUNDS), pad=4, rad=8, need=0.5)
scatter(FOREST, 2, pick_at(GREEN_CR), pad=3, rad=6, need=0.6)
scatter(FOREST, 12, tree_at, pad=4, rad=6, need=0.45)
# llanura: bosquecillos, monticulos y algun menhir
grove(PLAIN, 5, (3, 6), 9, ['oak', 'cypress', 'umbrella', 'tall'], need=0.5)
scatter(PLAIN, 5, pick_at(MOUNDS), pad=4, rad=8, need=0.5)
scatter(PLAIN, 2, pick_at(MENHIRS, True), pad=3, rad=6, need=0.55)
# desierto: columnas y mesetas de arenisca, cactus y palmeras
scatter(DESERT, 9, pick_at(BUTTES, True), pad=4, rad=9, need=0.5)
scatter(DESERT, 6, cactus_at, pad=4, rad=6, need=0.6)
scatter(DESERT, 3, palm_at, pad=4, rad=6, need=0.75)
# lava: cristales rojos y obsidiana
scatter(LAVA, 4, pick_at(RED_CR), pad=3, rad=7, need=0.65)
scatter(LAVA, 4, crystal_at(OBSID), pad=3, rad=7, need=0.65)

# suelo de lava: losas de piedra (celdas de Voronoi) con lava brillando en las juntas, como la referencia
from scipy.spatial import cKDTree
lava_land = land & (biome == LAVA)
lys, lxs = np.where(lava_land)
seeds_ = np.array([(lxs[k], lys[k] * 1.3) for k in rng.choice(len(lys), size=min(70, len(lys)), replace=False)])
tree_ = cKDTree(seeds_)
dd, ii = tree_.query(np.stack([lxs, lys * 1.3], 1), k=2)
gap = dd[:, 1] - dd[:, 0]
cell_shade = rng.integers(-1, 2, size=len(seeds_))
joint = np.zeros((H, W), bool)
for k in range(len(lys)):
    y, x = lys[k], lxs[k]
    if road[y, x] or river_core[y, x]: continue
    if gap[k] < 0.9:                                                      # junta: lava
        img[y, x] = hexc('#ffd23f' if gap[k] < 0.35 and (x + y) % 3 else '#ff8a2a')
        joint[y, x] = True
    elif gap[k] < 1.6:
        img[y, x] = hexc('#a8381a')                                       # resplandor de la junta
    else:                                                                 # losa: tono propio por celda y luz arriba-izquierda
        c = img[y, x].astype(int) + cell_shade[ii[k, 0]] * 8
        if gap[k] < 2.6 and (dd[k, 0] < 3): c = c + 14
        img[y, x] = np.clip(c, 0, 255).astype(np.uint8)
crack = joint
# rio de lava que baja del volcan hasta el borde de la isla (y cae por el acantilado)
if 'VOLC_POS' in globals():
    vx, vy = VOLC_POS
    pts = [(vx, vy)]
    x_, y_ = float(vx), float(vy)
    while land[min(H - 1, int(y_)), int(x_)] and len(pts) < 200:
        y_ += 1.0; x_ += 0.35 + math.sin(y_ * 0.25) * 0.6
        pts.append((x_, y_))
    pts.append((x_, y_ + 1))
    lava_pts = polyline([((px_ - OX) / SW, (py_ - OY) / SH) for px_, py_ in pts[::3]], 3, water)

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
lake(0.86, 0.72, 4.6, ['#6a1a0a', '#ff9a2a', '#fff2a0'])
lake(0.69, 0.55, 3.4, ['#6a1a0a', '#ff9a2a', '#fff2a0'])
lake(0.76, 0.66, 3.0, ['#6a1a0a', '#ff9a2a', '#fff2a0'])

# ------------------------------------------------------------------ terreno elevado: acantilados en el borde de delante
# capas por bioma (de arriba abajo): labio de hierba, tierra, estratos de roca y base mojada
CLIFF_PAL = {
    ICE:    {'lip': ['#f5f9fa', '#dbe6ea'], 'soil': ['#9fb4c2', '#8aa1b0'], 'rock': ['#7c93a6', '#6a8295', '#5a7184'], 'base': ['#465c6e', '#384b5c']},
    FOREST: {'lip': ['#5d6d2d', '#4f5e26'], 'soil': ['#6a4a2c', '#5a3e24'], 'rock': ['#8a6a48', '#7a5c3c', '#684e32'], 'base': ['#4a3824', '#3a2c1c']},
    PLAIN:  {'lip': ['#868333', '#77742b'], 'soil': ['#74512e', '#634426'], 'rock': ['#96744c', '#84653f', '#725634'], 'base': ['#523c26', '#40301e']},
    DESERT: {'lip': ['#c7a97e', '#b99b71'], 'soil': ['#b48a5a', '#a27a4c'], 'rock': ['#c9945e', '#b5824e', '#9c6e40'], 'base': ['#7a5432', '#644428']},
    LAVA:   {'lip': ['#57312b', '#4b2a25'], 'soil': ['#3a221e', '#2e1a17'], 'rock': ['#2a1a18', '#221413', '#1a0f0e'], 'base': ['#140a0a', '#0e0707']},
}
def draw_cliffs(top_mask, thick, pal_of, seed=0):
    """pinta la pared que se ve debajo de cada borde de abajo de top_mask; devuelve la mascara de la pared"""
    r_ = np.random.default_rng(seed)
    wall = np.zeros((H, W), bool)
    strata = noise(18, 2, 60 + seed)
    for x in range(W):
        col = top_mask[:, x]
        for y in range(H - 1):
            if col[y] and not col[y + 1]:                                     # borde de abajo en esta columna
                # orientacion de la pared: si el borde baja hacia la derecha, mira a la izquierda (luz)
                def edge_y(xx_):
                    if not (0 <= xx_ < W): return y
                    c2 = top_mask[max(0, y - 6):y + 7, xx_]
                    ys_ = np.where(c2)[0]
                    return (max(0, y - 6) + ys_.max()) if len(ys_) else y
                slope = edge_y(x + 2) - edge_y(x - 2)
                lit = 1 if slope > 1 else (-1 if slope < -1 else 0)
                b = int(biome[y, x]) if 0 <= y < H else PLAIN
                P = pal_of(b)
                drip = int(r_.integers(0, 3)) if r_.random() < 0.35 else 0
                for k in range(1, thick + 1):
                    yy_ = y + k
                    if yy_ >= H or top_mask[yy_, x]: break                     # tierra de delante tapa la pared
                    if k <= 1 + drip:
                        c = P['lip'][0 if (x + k) % 3 else 1]                  # labio de hierba (con goteos)
                    elif k <= 3:
                        c = P['soil'][0 if lit >= 0 else 1]
                    elif k >= thick - 1:
                        c = P['base'][0 if lit > 0 else 1]
                    else:
                        band = int((k + strata[yy_ % H, x] * 4) // 3) % 3
                        idx = min(2, band + (1 if lit < 0 else 0) - (1 if lit > 0 and band > 0 else 0))
                        c = P['rock'][max(0, idx)]
                        if (x * 7 + int(strata[0, x] * 50)) % 9 == 0 and k > 4: c = P['base'][1]    # grietas verticales
                    img[yy_, x] = hexc(c)
                    wall[yy_, x] = True
    return wall

below = draw_cliffs(land, CLIFF, lambda b: CLIFF_PAL[b])
# luz en el canto de arriba (los bordes de arriba de la isla, que dan al cielo)
top_rim = land & ~np.roll(land, 1, axis=0)
for y, x in zip(*np.where(top_rim)):
    img[y, x] = np.clip(img[y, x].astype(int) + 26, 0, 255).astype(np.uint8)
# contorno oscuro a todo el conjunto (tierra + pared)
foot = land | below
outer = ndimage.binary_dilation(foot) & ~foot
img[outer] = hexc('#1e3238')

# cascadas: donde un rio llega al borde de abajo cae por la pared (de lava en la zona de lava)
falls = []
fall_cols = []
for x in range(W):
    for y in range(H - 1):
        if land[y, x] and not land[y + 1, x] and below[y + 1, x] and river_core[y, x]:
            lava_ = biome[y, x] == LAVA
            for k in range(1, CLIFF + 2):
                if y + k >= H or not (below[y + k, x] or k == CLIFF + 1): break
                if lava_: c = '#ffd23f' if (x + k) % 4 == 0 else '#ff7a00' if x % 2 else '#c23a00'
                else: c = '#ffffff' if (x * 3 + k) % 5 == 0 else '#cfe4e8' if x % 2 else '#9cc2ca'
                img[y + k, x] = hexc(c)
            falls.append([int(x), int(y + CLIFF + 1), int(lava_)])
            fall_cols.append([int(x), int(y + 1), int(CLIFF), int(lava_)])

# halo claro en el agua al pie de los acantilados
dsea = ndimage.distance_transform_edt(~foot)
HALO = ['#b9dcdc', '#93c2c4', '#78a9ad', '#64959a', '#56868c']
for k, col in enumerate(HALO):
    ring = (~foot) & (dsea > k + 1) & (dsea <= k + 2)
    if k >= 2: ring &= (bay > (k - 1) / 5.0)
    img[ring] = hexc(col)
foam2 = (~foot) & (dsea > 2) & (dsea <= 4)
foam1 = (~foot) & (dsea <= 2)

# islotes con su paredcita alrededor de la isla grande
islets = np.zeros((H, W), bool)
for k in range(9):
    for _ in range(60):
        x, y = int(rng.integers(8, W - 8)), int(rng.integers(20, H - 20))
        if dsea[y, x] < 9 or dsea[y, x] > 30: continue
        if 230 < x and y < 150: continue                                       # ahi va el mundo de nubes
        r = rng.uniform(2.2, 4.8)
        blob = ((xx - x) / 1.4) ** 2 + (yy - y) ** 2 < r * r
        blob &= (noise(30, 1, 70 + k) > 0.25) | (((xx - x) / 1.4) ** 2 + (yy - y) ** 2 < (r * 0.6) ** 2)
        if (blob & ndimage.binary_dilation(foot, iterations=6)).any(): continue
        islets |= blob
        break
isl_b = np.where(xx > OX + SW * 0.62, DESERT, FOREST)
for y, x in zip(*np.where(islets)):
    pal = PAL[FOREST] if isl_b[y, x] == FOREST else PAL[DESERT]
    img[y, x] = hexc(pal[int(np.clip(shade[y, x], 1, 4))])
isl_wall = draw_cliffs(islets, 6, lambda b: CLIFF_PAL[FOREST], seed=3)
isl_foot = islets | isl_wall
img[ndimage.binary_dilation(isl_foot) & ~isl_foot] = hexc('#1e3238')
ring = ndimage.binary_dilation(isl_foot, iterations=2) & ~ndimage.binary_dilation(isl_foot)
img[ring & (bay > 0.35)] = hexc('#93c2c4')
for y, x in zip(*np.where(islets & (noise(40, 1, 80) > 0.7))):
    if islets[min(H - 1, y + 2), x]: img[y, x] = hexc('#86a043')               # matojos encima
below = below | isl_wall

for y, x, fn in sorted(deco, key=lambda t: t[0]):
    fn()

# ------------------------------------------------------------------ mundo de nubes (arriba a la derecha, fuera del mapa)
puffs = []
for _ in range(80):
    u, v = rng.uniform(0.66, 0.97), rng.uniform(0.04, 0.34)
    puffs.append((*to_px(u, v), rng.uniform(7.0, 13.0) * KL))
cloud = np.zeros((H, W), bool)
for cx, cy, r in puffs:
    cloud |= (xx - cx) ** 2 + ((yy - cy) * 1.15) ** 2 < r * r
cloud &= ~ndimage.binary_dilation(land | below | islets, iterations=4)
cloud = ndimage.binary_opening(cloud, iterations=1)
lab, n = ndimage.label(cloud); sz = ndimage.sum(cloud, lab, range(1, n + 1))
cloud = ndimage.binary_fill_holes(lab == 1 + int(np.argmax(sz)))
shadow_c = np.zeros_like(cloud); shadow_c[7:, 4:] = cloud[:-7, :-4]
img[shadow_c & ~cloud & ~land & ~below] = SEA[0]
# cada bocanada sombreada como esfera (luz arriba-izquierda), tramado entre 5 tonos
cl_ramp = np.array([hexc(c) for c in ['#a2b4ec', '#bccbf4', '#d6e0fb', '#eef2fe', '#ffffff']])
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
belly = np.zeros_like(cloud)
for k in range(1, 5):
    sh2 = np.zeros_like(cloud); sh2[k:] = cloud[:-k]
    belly |= sh2 & ~cloud
img[belly & ~land & ~below] = hexc('#8a9ad8')
img[belly & ~land & ~below & ~np.roll(belly, -1, 0)] = hexc('#7080c4')
img[cloud & ~ndimage.binary_erosion(cloud)] = hexc('#6a78bc')
# ------------------------------------------------------------------ paraiso en las nubes (sin casas): marmol, oro y jardines
MARBLE = ['#ffffff', '#eef0f8', '#d2d8ec', '#aab2d0']
GOLD = ['#fff2a8', '#ffd23f', '#e0a820', '#a87010']
def canvas(w, h): return np.zeros((h, w, 4), np.uint8)
def pp(spr, x, y, c):
    if 0 <= x < spr.shape[1] and 0 <= y < spr.shape[0]: spr[y, x, :3] = hexc(c); spr[y, x, 3] = 255

def make_column(h=16, broken=False):
    """columna de marmol con capitel y basa (rota si broken)"""
    w = 7
    spr = canvas(w, h)
    top = 3 if broken else 0
    for i in range(w): pp(spr, i, h - 1, MARBLE[2] if i > 4 else MARBLE[1]); pp(spr, i, h - 2, MARBLE[1] if i < 5 else MARBLE[2])
    for j in range(top + 2, h - 2):
        for i in range(1, 6): pp(spr, i, j, MARBLE[0] if i == 2 else MARBLE[1] if i < 4 else MARBLE[2] if i == 4 else MARBLE[3])
        if j % 3 == 0: pp(spr, 3, j, MARBLE[2])                           # estrias
    if broken:
        for i, d_ in ((1, 1), (2, 0), (3, 2), (4, 1), (5, 3)):
            for j in range(top + 2 - d_, top + 2): pp(spr, i, j, MARBLE[2])
    else:
        for i in range(w): pp(spr, i, 0, MARBLE[1]); pp(spr, i, 1, MARBLE[0] if i < 5 else MARBLE[2])
        pp(spr, 0, 1, GOLD[1]); pp(spr, 6, 1, GOLD[2])
    return outline_of(spr, '#7a84b0')

def make_gazebo():
    """templete de columnas con cupula celeste y remate dorado"""
    w, h = 27, 30
    spr = canvas(w, h)
    for j in range(h - 4, h):                                             # escalinata
        for i in range(1 + (h - 1 - j), w - 1 - (h - 1 - j)):
            pp(spr, i, j, MARBLE[1] if (j % 2) else MARBLE[2] if i > w * 0.6 else MARBLE[0])
    col = make_column(14)
    for cx in (3, 9, 15, 21):
        for jj in range(col.shape[0]):
            for ii in range(col.shape[1]):
                if col[jj, ii, 3]: spr[h - 4 - col.shape[0] + jj, cx - 3 + ii] = col[jj, ii]
    for i in range(1, w - 1):                                             # cornisa
        pp(spr, i, h - 18, MARBLE[0]); pp(spr, i, h - 17, MARBLE[2]); pp(spr, i, h - 16, GOLD[2] if i % 3 == 0 else MARBLE[1])
    dome = ['#4a6ac8', '#6a8ee0', '#9ab8f4', '#cfe0ff']
    for k in range(9):                                                    # cupula
        half = math.sqrt(max(0, 1 - ((8 - k) / 9) ** 2)) * 11
        for i in range(w):
            dx = i + 0.5 - w / 2
            if abs(dx) <= half: pp(spr, i, h - 19 - (8 - k), dome[3] if dx < -half * 0.4 else dome[2] if dx < 0 else dome[1] if dx < half * 0.5 else dome[0])
    for k, c in enumerate([GOLD[1], GOLD[0], GOLD[1]]): pp(spr, w // 2, h - 28 - k, c)
    pp(spr, w // 2 - 1, h - 29, GOLD[2]); pp(spr, w // 2 + 1, h - 29, GOLD[2])
    return outline_of(spr, '#6a74a8')

def make_arch():
    """arco de marmol con flores y oro"""
    w, h = 19, 20
    spr = canvas(w, h)
    for side in (0, w - 4):
        for j in range(6, h):
            for i in range(4): pp(spr, side + i, j, MARBLE[0] if i == 1 else MARBLE[1] if i < 3 else MARBLE[2])
    for k in range(w):                                                    # arco semicircular
        dx = (k + 0.5 - w / 2) / (w / 2)
        top = int(7 - math.sqrt(max(0, 1 - dx * dx)) * 6)
        for j in range(top, top + 3): pp(spr, k, j, MARBLE[0] if j == top else MARBLE[1] if j == top + 1 else GOLD[2])
    for x, y in ((2, 5), (5, 2), (9, 1), (13, 2), (16, 5), (1, 9), (17, 9)):   # flores
        pp(spr, x, y, '#ff9ac8'); pp(spr, x + 1, y, '#ffd0e6')
    return outline_of(spr, '#7a84b0')

def make_fountain():
    w, h = 17, 13
    spr = canvas(w, h)
    for j in range(h - 5, h):                                             # pila
        for i in range(1, w - 1):
            pp(spr, i, j, MARBLE[1] if j == h - 5 else MARBLE[2] if i > w * 0.6 else MARBLE[0])
    for i in range(2, w - 2): pp(spr, i, h - 4, '#7fc4f4' if i % 3 else '#cfeaff')
    for j in range(2, h - 4): pp(spr, w // 2, j, MARBLE[1]); pp(spr, w // 2 + 1, j, MARBLE[2])
    for k, (dx, dy) in enumerate(((-2, 1), (-3, 2), (2, 1), (3, 2), (0, 0), (-1, 0), (1, 0))):   # surtidor
        pp(spr, w // 2 + dx, 1 + dy, '#cfeaff' if k % 2 else '#7fc4f4')
    return outline_of(spr, '#6a74a8')

def make_orb():
    w, h = 9, 15
    spr = canvas(w, h)
    for j in range(8, h):
        for i in range(2, 7): pp(spr, i, j, MARBLE[0] if i < 4 else MARBLE[2])
    for i in range(1, 8): pp(spr, i, 8, GOLD[1] if i < 5 else GOLD[2])
    for j in range(0, 8):                                                 # orbe de luz
        for i in range(w):
            dx, dy = i - 4, j - 3.5
            if dx * dx + dy * dy <= 12: pp(spr, i, j, '#ffffff' if dx < -1 and dy < -1 else '#bfe8ff' if dx * dx + dy * dy < 6 else '#6ab8f0')
    return outline_of(spr, '#4a6aa8')

def make_blossom(seed, kind='rosa'):
    ramps = {'rosa': ['#7a2a58', '#b44a84', '#e07aac', '#ffaed0', '#ffd6e8', '#fff0f6'],
             'blanco': ['#6a78a8', '#9aa8d0', '#c8d2ee', '#e6ecfa', '#f6f8ff', '#ffffff'],
             'oro': ['#7a5410', '#a87818', '#d4a028', '#f0c848', '#ffe27a', '#fff4b8']}
    r_ = np.random.default_rng(seed)
    w, h = 19, 21
    balls = [(w / 2, h * 0.36, 6.4)] + [(w / 2 + r_.uniform(-4.5, 4.5), h * 0.38 + r_.uniform(-4, 2.5), r_.uniform(3.6, 4.6)) for _ in range(5)]
    canopy = leafy(w, h, balls, ramps[kind], seed, clumps=9)
    spr = canvas(w, h)
    for j in range(int(h * 0.6), h - 1):
        for k, c in enumerate(('#e8e0f0', '#b8a8c8', '#8a78a0')): pp(spr, int(w / 2) - 1 + k, j, c)
    spr = outline_of(spr, '#4a3a60')
    a = canopy[..., 3] > 0
    spr[a] = canopy[a]
    for c_ in range(spr.shape[1]):                                        # contorno de la copa en tono suave (no verde oscuro)
        for r in range(spr.shape[0]):
            if tuple(spr[r, c_, :3]) == hexc('#0c2418'): spr[r, c_, :3] = hexc(ramps[kind][0])
    return spr

def make_sky_island(seed, kind='rosa'):
    """isla flotante: cesped con flores arriba, roca que se afila abajo y un arbol en flor"""
    r_ = np.random.default_rng(seed)
    w, h = 23, 38
    spr = canvas(w, h)
    top_y = 22
    for j in range(top_y, h):
        half = (w / 2 - 1) * (1 - ((j - top_y) / (h - top_y)) ** 0.8)
        for i in range(w):
            dx = i + 0.5 - w / 2
            if abs(dx) <= half:
                if j < top_y + 3: c = '#a8e07a' if j == top_y else '#78c058' if dx < 0 else '#58a048'
                else:                                                        # roca con estratos, tramado y raices colgando
                    k = 3 if dx < -half * 0.35 else 2 if dx < half * 0.2 else 1 if dx < half * 0.6 else 0
                    if (j - top_y) % 4 == 0: k = max(0, k - 1)
                    if BAYER[j % 4, i % 4] > 0.8: k = min(3, k + 1)
                    c = ['#6a5a90', '#8a7ab0', '#a898cc', '#c8baea'][k]
                    if j < top_y + 7 and (i * 7 + seed) % 9 == 0: c = '#58a048'      # raices/hierba que cuelga
                pp(spr, i, j, c)
    for _ in range(5): pp(spr, int(r_.integers(3, w - 3)), top_y, ['#ff9ac8', '#ffffff', '#ffe27a'][int(r_.integers(0, 3))])
    tree = make_blossom(seed, kind)
    tx = w // 2 - tree.shape[1] // 2 + int(r_.integers(-2, 3))
    for jj in range(tree.shape[0]):
        for ii in range(tree.shape[1]):
            if tree[jj, ii, 3] and 0 <= tx + ii < w and top_y + 1 - tree.shape[0] + jj >= 0: spr[top_y + 1 - tree.shape[0] + jj, tx + ii] = tree[jj, ii]
    return outline_of(spr, '#5a4a80')

def make_stairs(n=7):
    """escalinata de marmol que sube en diagonal"""
    w, h = n * 4 + 6, n * 3 + 6
    spr = canvas(w, h)
    for k in range(n):
        x0, y0 = k * 4, h - 4 - k * 3
        for i in range(x0, x0 + 8):
            pp(spr, i, y0, MARBLE[0]); pp(spr, i, y0 + 1, MARBLE[1])
            for j in range(y0 + 2, min(h, y0 + 4)): pp(spr, i, j, MARBLE[2] if i < x0 + 7 else MARBLE[3])
    return outline_of(spr, '#6a74a8')

def make_sky_palace(seed=1, W_=66, H_=70):
    """castillo celestial complejo: terraza y escalinata, muralla almenada con puerta y estandartes, torres
    redondas de varias alturas con tejados conicos de tejas, torre del homenaje con ventanas en arco,
    torrecillas, cupula con nervios de oro, puentes entre torres y banderolas. Luz desde la izquierda."""
    r_ = np.random.default_rng(seed)
    spr = canvas(W_, H_)
    M = ['#ffffff', '#f0f2fa', '#dce2f2', '#c2cae4', '#a2acd0']           # marmol (de luz a sombra)
    ROOF_G = ['#fff4b0', '#ffd24a', '#e8aa28', '#b47a14', '#7a4e0a']
    ROOF_B = ['#e0ecff', '#a8c4f4', '#7096e0', '#4a6ac0', '#2e4690']
    GLOW = ['#ffffff', '#d8f2ff', '#8ed0f8', '#4a90d8']
    def P(x, y, c):
        x, y = int(x), int(y)
        if 0 <= x < W_ and 0 <= y < H_: spr[y, x, :3] = hexc(c); spr[y, x, 3] = 255
    def window(x, y, h=4):                                               # ventana en arco iluminada con marco
        for j in range(h):
            for i in range(3):
                if j == 0 and i != 1: continue
                P(x + i, y + j, GLOW[0] if (i == 0 and j < 2) else GLOW[1] if j < h - 1 else GLOW[2])
        for j in range(1, h): P(x - 1, y + j, M[3]); P(x + 3, y + j, M[4])
        P(x + 1, y - 1, M[3])
    def cone(cx, base_y, half, height, ramp, flag=None):               # tejado conico con filas de tejas, remate y banderola
        for k in range(height):
            hw = half * (k + 1) / height
            y = base_y - height + k
            for x in range(int(cx - hw), int(cx + hw) + 1):
                rel = (x - (cx - hw)) / max(1, 2 * hw)
                idx = 0 if rel < 0.18 else 1 if rel < 0.45 else 2 if rel < 0.75 else 3
                if k % 3 == 2: idx = min(4, idx + 1)                       # filas de tejas
                P(x, y, ramp[idx])
        for x in range(int(cx - half) - 1, int(cx + half) + 2): P(x, base_y, ramp[3])   # alero
        P(cx, base_y - height - 1, GOLD[1]); P(cx, base_y - height - 2, GOLD[0])
        if flag:
            for k in range(3, 6): P(cx, base_y - height - k, '#8a7aa0')
            for i in range(1, 5):
                for j in range(2): P(cx + i, base_y - height - 5 + j + (i // 3), flag if i < 4 else GOLD[1])
    def tower(cx, half, top, bottom, ramp, flag=None, windows=True):    # torre redonda: sombreado de cilindro
        for x in range(int(cx - half), int(cx + half) + 1):
            rel = (x - (cx - half)) / max(1, 2 * half)
            idx = 0 if rel < 0.2 else 1 if rel < 0.45 else 2 if rel < 0.7 else 3 if rel < 0.88 else 4
            for y in range(top, bottom): P(x, y, M[idx])
            if int(x - cx) % 3 == 0 and rel > 0.25: 
                for y in range(top + 1, bottom, 4): P(x, y, M[min(4, idx + 1)])   # juntas de sillares
        for x in range(int(cx - half) - 1, int(cx + half) + 2):         # anillo de almenas
            P(x, top, M[2]); P(x, top - 1, M[1])
            if (x - int(cx)) % 2 == 0: P(x, top - 2, M[0] if x < cx else M[2])
        for x in range(int(cx - half), int(cx + half) + 1): P(x, top + 1, GOLD[2] if (x % 2) else GOLD[1])   # cenefa dorada
        if windows:
            for y in range(top + 4, bottom - 5, 8): window(cx - 1, y)
        cone(cx, top - 2, half + 2, int((half + 2) * 2.2), ramp, flag)
    def keep(x0, x1, top, bottom):                                       # torre del homenaje: fachada y lateral
        for x in range(x0, x1 + 1):
            rel = (x - x0) / max(1, x1 - x0)
            idx = 1 if rel < 0.7 else 3
            if rel < 0.08: idx = 0
            for y in range(top, bottom): P(x, y, M[idx])
            if (x - x0) % 4 == 0 and rel < 0.7:
                for y in range(top + 3, bottom, 5): P(x, y, M[2])
        for x in range(x0 - 1, x1 + 2):
            P(x, top, M[2]); P(x, top - 1, M[0] if x < (x0 + x1) * 0.6 else M[2])
            if (x - x0) % 2 == 0: P(x, top - 2, M[1])
            P(x, top + 2, GOLD[1] if x % 3 else GOLD[2])
        for row, y in enumerate(range(top + 5, bottom - 6, 7)):
            for x in range(x0 + 3, int(x0 + (x1 - x0) * 0.68), 6): window(x, y, 5 if row == 0 else 4)
        # balcon dorado a media altura
        yb = top + (bottom - top) // 2
        for x in range(x0 + 2, int(x0 + (x1 - x0) * 0.7)):
            P(x, yb, GOLD[1]); P(x, yb + 1, GOLD[3])
            if x % 2 == 0: P(x, yb - 1, GOLD[2])
    def dome(cx, base_y, half):                                          # cupula con nervios y aguja
        for k in range(int(half) + 2):
            hw = math.sqrt(max(0, 1 - ((half + 1 - k) / (half + 1)) ** 2)) * half
            y = base_y - (int(half) + 1) + k
            for x in range(int(cx - hw), int(cx + hw) + 1):
                rel = (x - (cx - hw)) / max(1, 2 * hw)
                idx = 0 if rel < 0.2 else 1 if rel < 0.45 else 2 if rel < 0.72 else 3
                P(x, y, ROOF_B[idx])
            for rib in (-0.55, 0.0, 0.55):                                 # nervios dorados
                P(cx + rib * hw, y, GOLD[1] if rib <= 0 else GOLD[2])
        for x in range(int(cx - half) - 1, int(cx + half) + 2): P(x, base_y, GOLD[2]); P(x, base_y + 1, M[2])
        for k in range(1, 9): P(cx, base_y - half - 1 - k, GOLD[0] if k % 3 else GOLD[1])
        P(cx - 1, base_y - half - 6, GOLD[2]); P(cx + 1, base_y - half - 6, GOLD[2])
        P(cx, base_y - half - 11, '#ffffff')
    def bridge(xa, xb, y):                                                # puente en arco entre torres
        for x in range(xa, xb + 1):
            t = (x - xa) / max(1, xb - xa)
            sag = int(math.sin(t * math.pi) * 2)
            P(x, y, M[1]); P(x, y + 1, M[2]); P(x, y + 2 + sag, M[3])
            if x % 2 == 0: P(x, y - 1, M[1])
            if 0.15 < t < 0.85: P(x, y + 3 + sag, GOLD[2] if x % 3 == 0 else M[4])
    cx = W_ / 2
    base = H_ - 8
    # --- detras: torres altas del fondo y puente entre ellas
    tower(cx - 18, 3, 14, base - 14, ROOF_B, '#ff9ac8')
    tower(cx + 18, 3, 12, base - 14, ROOF_B, '#9ad0ff')
    bridge(int(cx - 14), int(cx - 9), 24); bridge(int(cx + 9), int(cx + 14), 22)
    # --- torre del homenaje con cupula y torrecillas
    keep(int(cx - 9), int(cx + 9), 26, base - 6)
    dome(cx, 24, 7.5)
    tower(cx - 9, 2, 22, 27, ROOF_G, '#ff9ac8', windows=False)
    tower(cx + 9, 2, 22, 27, ROOF_G, '#9ad0ff', windows=False)
    # --- muralla delantera con almenas, puerta y estandartes
    wall_top = base - 14
    for x in range(4, W_ - 4):
        rel = x / W_
        for y in range(wall_top, base):
            P(x, y, M[1] if rel < 0.62 else M[2])
            if (x + (y // 3) * 2) % 6 == 0 and y > wall_top + 2: P(x, y, M[2] if rel < 0.62 else M[3])   # sillares
        P(x, wall_top, M[0]); P(x, wall_top + 1, GOLD[1] if x % 4 else GOLD[2])
        if x % 3 != 0: P(x, wall_top - 1, M[1]); P(x, wall_top - 2, M[0] if rel < 0.62 else M[2])
    gx0 = int(cx - 4)                                                     # puerta: arco grande que brilla
    for j in range(10):
        for i in range(9):
            dx = i - 4
            if j == 0 and abs(dx) > 1: continue
            if j == 1 and abs(dx) > 3: continue
            P(gx0 + i, base - 10 + j, GLOW[0] if abs(dx) < 2 and j < 6 else GLOW[1] if abs(dx) < 3 else GLOW[2])
    for j in range(11): P(gx0 - 1, base - 11 + j, GOLD[2]); P(gx0 + 9, base - 11 + j, GOLD[3])
    for i in range(-1, 10): P(gx0 + i, base - 11, GOLD[1])
    for bx_ in (int(cx - 15), int(cx + 13)):                               # estandartes colgando
        for j in range(7):
            for i in range(3): P(bx_ + i, wall_top + 3 + j, '#4a6ac0' if i < 2 else '#2e4690')
        P(bx_ + 1, wall_top + 5, GOLD[1]); P(bx_, wall_top + 10, '#4a6ac0'); P(bx_ + 2, wall_top + 10, '#2e4690')
    # --- torres delanteras de las esquinas (las mas grandes)
    tower(7, 5, wall_top - 10, base, ROOF_G, '#ff9ac8')
    tower(W_ - 8, 5, wall_top - 12, base, ROOF_G, '#9ad0ff')
    tower(cx - 21, 3, wall_top - 4, base, ROOF_B)
    tower(cx + 21, 3, wall_top - 5, base, ROOF_B)
    # --- terraza de marmol y escalinata delante de la puerta
    for y in range(base, H_):
        for x in range(1, W_ - 1):
            P(x, y, M[0] if y == base else M[2] if x > W_ * 0.62 else M[1])
            if y == H_ - 1: P(x, y, M[3])
    for k in range(4):
        for x in range(int(cx - 6 - k * 2), int(cx + 6 + k * 2)): P(x, base + 1 + k * 2, M[0]); P(x, base + 2 + k * 2, M[3])
    for x in range(1, W_ - 1, 3): P(x, base, GOLD[1])                     # barandilla dorada
    return outline_of(spr, '#5a64a0')

def make_gothic_castle(seed=2, W_=60, H_=76):
    """castillo gotico sobre un penasco (inspirado en la referencia): roca con estrias y cornisas, cuerpo con
    ventanales ojivales encendidos y rosetón, muchas torres con agujas muy altas, pinaculos en todas las
    cornisas y contrafuertes. Tramado para el sombreado, luz desde la izquierda."""
    r_ = np.random.default_rng(seed)
    spr = canvas(W_, H_)
    ST = ['#f6f4fc', '#dcdff0', '#b8bfdc', '#9099c2', '#6a729e', '#4a507c']     # piedra
    RF = ['#d2def6', '#94acdf', '#6880c2', '#46579a', '#2e3a72']              # pizarra
    RK = ['#d8d2ea', '#b4accc', '#8e86ae', '#6a628c', '#4a4468', '#302c48']    # roca del penasco
    LIT = ['#fffbe0', '#ffe68a', '#f0b84a']
    def P(x, y, c):
        x, y = int(x), int(y)
        if 0 <= x < W_ and 0 <= y < H_: spr[y, x, :3] = hexc(c); spr[y, x, 3] = 255
    def dith(x, y, a, b, t):                                              # tramado entre dos colores
        P(x, y, a if BAYER[y % 4, x % 4] > t else b)
    # ---- penasco: meseta arriba y laderas en facetas (caras de luz y de sombra), cornisas con matojos
    plateau = 50
    tops = []
    for x in range(W_):
        dx = abs(x + 0.5 - W_ / 2) / (W_ / 2)
        t = plateau + max(0, dx - 0.7) * 85 + (math.sin(x * 1.3 + seed) > 0.6) * 1
        tops.append(int(t))
    facet_w = 6
    for x in range(W_):
        f = x // facet_w
        frel = (x % facet_w) / facet_w
        side = (x + 0.5 - W_ / 2) / (W_ / 2)
        for y in range(tops[x], H_):
            depth = (y - plateau) / max(1, H_ - plateau)
            # cara iluminada a la izquierda de cada faceta, sombra a la derecha; todo mas oscuro abajo y a la derecha
            k = (0 if frel < 0.35 else 1 if frel < 0.7 else 2) + (1 if side > 0.25 else 0) + int(depth * 2.0)
            ledge = (y - plateau + f * 3) % 8
            if ledge == 0: k = max(0, k - 1)                                  # canto de cornisa con luz
            if ledge == 1: k = min(5, k + 1)                                  # sombra bajo la cornisa
            k = int(np.clip(k, 0, 5))
            if y > H_ - 5 and BAYER[y % 4, x % 4] < (y - (H_ - 5)) / 5: continue   # se pierde en las nubes
            dith(x, y, RK[k], RK[min(5, k + 1)], 0.75)
            if ledge == 0 and r_.random() < 0.25: P(x, y - 1, '#b8e0a0' if r_.random() < 0.5 else '#e8f4ff')   # matojos / nieve
    for x in range(W_): P(x, tops[x], RK[0] if x < W_ * 0.6 else RK[1])
    # ---- partes del castillo
    def spire_tower(cx, half, body_top, height, base=plateau):
        for x in range(int(cx - half), int(cx + half) + 1):                # cuerpo
            rel = (x - (cx - half)) / max(1, 2 * half)
            k = 0 if rel < 0.3 else 1 if rel < 0.6 else 3
            for y in range(body_top, base + 1): dith(x, y, ST[k], ST[min(5, k + 1)], 0.8)
        for y in range(body_top + 3, base - 3, 5):                         # ventanas altas ojivales
            P(cx, y, LIT[1]); P(cx, y + 1, LIT[0]); P(cx, y + 2, LIT[2])
        for x in range(int(cx - half) - 1, int(cx + half) + 2):            # cornisa con pinaculos
            P(x, body_top, ST[2])
        for px_ in (int(cx - half) - 1, int(cx + half) + 1):
            for k in range(1, 4): P(px_, body_top - k, ST[1] if px_ < cx else ST[3])
            P(px_, body_top - 4, GOLD[1])
        for k in range(height):                                            # aguja muy alta
            hw = half * (1 - k / height) + 0.2
            y = body_top - 1 - k
            for x in range(int(round(cx - hw)), int(round(cx + hw)) + 1):
                rel = (x - (cx - hw)) / max(0.5, 2 * hw)
                P(x, y, RF[0] if rel < 0.35 else RF[2] if rel < 0.7 else RF[3])
            if k % 4 == 3 and hw > 1: P(cx - hw, y, RF[4])                 # ganchillos de la aguja
        P(cx, body_top - height - 1, GOLD[1]); P(cx, body_top - height - 2, GOLD[0])
    def nave(x0, x1, top, base=plateau):                                   # cuerpo principal con ventanales
        for x in range(x0, x1 + 1):
            rel = (x - x0) / max(1, x1 - x0)
            k = 0 if rel < 0.1 else 1 if rel < 0.65 else 3
            for y in range(top, base + 1): dith(x, y, ST[k], ST[min(5, k + 1)], 0.85)
        for row, y in enumerate(range(top + 3, base - 6, 7)):              # filas de ventanales ojivales encendidos
            for x in range(x0 + 2, x1 - 2, 4):
                for j in range(5):
                    if j == 0: P(x + 1, y, LIT[1])
                    else: P(x, y + j, LIT[0] if j < 3 else LIT[1]); P(x + 1, y + j, LIT[1] if j < 3 else LIT[2])
                P(x + 2, y + 2, ST[4])                                     # parteluz / sombra
        for x in range(x0 - 1, x1 + 2): P(x, top, ST[2]); P(x, top - 1, ST[0] if x < (x0 + x1) * 0.6 else ST[3])
        for x in range(x0, x1 + 1, 3):                                     # pinaculos en la cornisa
            for k in range(2, 5): P(x, top - k, ST[1])
            P(x, top - 5, GOLD[1])
        for k in range(max(2, (x1 - x0) // 2)):                            # tejado a dos aguas de pizarra
            y = top - 2 - k
            for x in range(x0 + k, x1 - k + 1):
                rel = (x - x0) / max(1, x1 - x0)
                P(x, y, RF[1] if rel < 0.5 else RF[3])
            if x1 - k <= x0 + k: break
    cx = W_ / 2
    # detras: agujas del fondo
    for tcx, half, top_, hh in [(cx - 17, 2, 26, 16), (cx + 16, 2, 24, 18), (cx - 9, 2, 22, 15), (cx + 9, 2, 21, 17)]:
        spire_tower(tcx, half, top_, hh)
    # nave central alta y la gran aguja
    nave(int(cx - 10), int(cx + 10), 26)
    spire_tower(cx, 3, 17, 16)
    # contrafuertes en diagonal
    for sx, d in ((int(cx - 11), -1), (int(cx + 11), 1)):
        for k in range(10):
            P(sx + d * (k // 2), 32 + k, ST[2] if d < 0 else ST[4])
    # delante: alas bajas con torres de las esquinas
    nave(5, int(cx - 8), 36); nave(int(cx + 8), W_ - 6, 37)
    spire_tower(5, 3, 30, 16); spire_tower(W_ - 6, 3, 31, 18)
    spire_tower(cx - 13, 2, 33, 10); spire_tower(cx + 13, 2, 33, 11)
    # portada: arco ojival con puerta encendida y roseton encima
    for j in range(9):
        hw = 3 if j > 2 else j
        for x in range(int(cx - hw), int(cx + hw) + 1): P(x, plateau - 9 + j, LIT[0] if abs(x - cx) < 2 and j > 2 else LIT[2])
    for j in range(10): P(cx - 4, plateau - 10 + j, ST[2]); P(cx + 4, plateau - 10 + j, ST[4])
    for y in range(plateau - 17, plateau - 11):
        for x in range(int(cx - 3), int(cx + 4)):
            d2 = (x - cx) ** 2 + (y - (plateau - 14)) ** 2
            if d2 <= 9: P(x, y, LIT[0] if d2 < 2 else '#8fd0f8' if (x + y) % 2 else LIT[1])
    # escalera tallada en la roca que baja desde la puerta
    for k in range(10):
        x = int(cx + 2 + k * 0.9); y = plateau + 1 + k * 2
        for i in range(4): P(x + i, y, ST[0]); P(x + i, y + 1, RK[3])
    return outline_of(spr, '#262a4c')

def place_on_cloud(spr, min_d=16, tries=500, center=False):
    dist_c = ndimage.distance_transform_edt(cloud)
    cys, cxs = np.where(cloud & (dist_c > 3))
    if center:                                                            # lo mas cerca posible del centro del mundo de nubes
        ccy, ccx = ndimage.center_of_mass(cloud)
        order = np.argsort((cxs - ccx) ** 2 + (cys - (ccy + spr.shape[0] * 0.35)) ** 2)
        tries = len(order)
    for t_ in range(tries):
        k = int(order[t_]) if center else int(rng.integers(0, len(cys)))
        x, y = int(cxs[k]), int(cys[k])
        w_, h_ = spr.shape[1], spr.shape[0]
        xa, ya = x - w_ // 2, y - h_ + 1
        if xa < 0 or ya < 0 or xa + w_ >= W or y >= H: continue
        op_ = spr[..., 3] > 0
        if not cloud[max(0, y - 3):y + 1, xa:xa + w_].all() or road_thin[ya:y + 1, xa:xa + w_][op_].any(): continue
        if any((x - a_) ** 2 + (y - b_) ** 2 < min_d ** 2 for a_, b_ in sky_spots): continue
        if sky_occ[max(0, ya - 2):y + 3, max(0, xa - 2):xa + w_ + 2].any(): continue   # nada pegado a lo ya puesto (el castillo entero)
        sky_occ[ya:y + 1, xa:xa + w_] |= spr[..., 3] > 0
        sky_spots.append((x, y)); return (x, y)
    return None
sky_occ = np.zeros((H, W), bool)
sky_spots = [tuple(map(int, n_)) for n_ in nodes[-3:]]                     # no tapar los puntos de las nubes
sky_items = []
PALACE = make_gothic_castle()
_r = place_on_cloud(PALACE, 44, center=True)                             # el castillo, en medio
if _r: sky_items.append((_r, PALACE))
for spr, md in [ (make_fountain(), 18), (make_arch(), 18), (make_orb(), 12), (make_orb(), 12),
                (make_column(16), 10), (make_column(16, broken=True), 10), (make_column(14), 10), (make_blossom(5, 'rosa'), 14),
                (make_blossom(6, 'blanco'), 14), (make_blossom(7, 'oro'), 14), (make_arch(), 18)]:
    r = place_on_cloud(spr, md)
    if r: sky_items.append((r, spr))
for (x, y), spr in sorted(sky_items, key=lambda t: t[0][1]):
    blit(x, y, spr)
# islas flotantes alrededor del mundo de nubes (sobre el mar, sin tocar nada)
far = ~ndimage.binary_dilation(land | below | cloud | islets, iterations=6)
for k, kind in enumerate(['rosa', 'oro', 'blanco', 'rosa']):
    isl = make_sky_island(40 + k, kind)
    for _ in range(300):
        x, y = int(rng.integers(int(OX + SW * 0.6), W - 14)), int(rng.integers(30, int(OY + SH * 0.48)))
        xa, ya = x - isl.shape[1] // 2, y - isl.shape[0] + 1
        if xa < 0 or ya < 0 or xa + isl.shape[1] >= W: continue
        if not far[ya:y + 1, xa:xa + isl.shape[1]].all() or road_thin[ya:y + 1, xa:xa + isl.shape[1]].any(): continue
        sh_mask = np.zeros_like(land); sh_mask[min(H - 1, y + 8):min(H, y + 11), xa + 4:xa + isl.shape[1] - 4] = True   # sombra en el agua
        img[sh_mask & ~land] = SEA[0]
        blit(x, y, isl)
        far[max(0, ya - 10):y + 12, max(0, xa - 10):xa + isl.shape[1] + 10] = False
        break
# templete grande al final del camino (ultimo punto)
gx, gy = map(int, nodes[-1])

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
def to_line(pts):
    """trazado de un rio como lista de pixeles en orden (x, y, 1 si es lava) para animar la corriente"""
    out, last = [], None
    for x, y in pts:
        xi, yi = int(x), int(y)
        if (xi, yi) == last or not (0 <= xi < W and 0 <= yi < H) or not land[yi, xi]: continue
        out.append([xi, yi, int(biome[yi, xi] == LAVA)]); last = (xi, yi)
    return out
flows = [to_line(ebro_pts)] + [to_line(l) for l in branch_lines] + ([to_line(lava_pts)] if 'lava_pts' in globals() else [])
fx = {
    "snow":    sample(land & (biome == ICE), int(80 * KA)),                                  # nieve que cae
    "ember":   sample((crack | (land & (biome == LAVA) & (bay > 0.95))) & ~road, int(60 * KA)),  # brasas que suben
    "smoke":   vol_tops,                                                          # humo de los volcanes
    "glint":   [[int(x), int(y)] for x, y in (ebro_pts + jalon_pts)[::10]
                if 0 <= int(y) < H and 0 <= int(x) < W and land[int(y), int(x)] and biome[int(y), int(x)] != LAVA],
    "firefly": sample(land & (biome == FOREST) & ~road, int(34 * KA)),                      # luciernagas
    "sand":    sample(land & (biome == DESERT), int(34 * KA)),                              # arena con viento
    "star":    sample(cloud & (ndimage.distance_transform_edt(cloud) > 3), int(24 * KA)),   # estrellitas en las nubes
    "wave":    sample(foam2 & (bay > 0.5), int(50 * KA)),                                   # brillos en la orilla
    "splash":  falls,                                                             # espuma al pie de las cascadas
    "fall":    fall_cols,                                                         # cascadas: chorros que bajan
    "lavaglow": sample(joint & ~road, int(140 * KA)),                             # juntas de lava que laten
    "flow":    [f for f in flows if len(f) > 5],                                  # rios: la corriente avanza
}

Image.fromarray(img).save('app/src/main/assets/map/world.png')
json.dump({"w": W, "h": H, "nodes": [[round(x, 1), round(y, 1)] for x, y in nodes], "fx": fx},
          open('app/src/main/assets/map/nodes.json', 'w'))
Image.fromarray(img).resize((W * 3, H * 3), Image.NEAREST).save('/tmp/map/world_x3.png')
print('ok', W, H, len(nodes), {k: len(v) for k, v in fx.items()})
