"""Mapa del mundo de Sky-Mon en pixel art, con la silueta de la provincia de Zaragoza.

Biomas: hielo al norte (Cinco Villas), bosque a la izquierda, llanura en el centro con el Ebro y la ciudad,
desierto abajo, lava a la derecha, y un mundo de nubes fuera del mapa arriba a la derecha.
Saca assets/map/world.png (resolucion nativa, se amplia sin suavizar) y assets/map/nodes.json (un punto por zona).

Uso: python3 tools/worldmap/build.py mapa_zaragoza.png
"""
import sys, json, math
import numpy as np
from PIL import Image
from scipy import ndimage

SRC = sys.argv[1]
W, H = 320, 300
OX, OY, SW = 10, 11, 300                      # donde cae la provincia en el lienzo y su ancho
rng = np.random.default_rng(7)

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

def to_px(u, v):                            # coordenadas de la imagen original (0..1) -> lienzo
    return OX + u * SW, OY + v * SH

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

n1, n2, n3, n4 = noise(5, 3, 1), noise(5, 3, 2), noise(12, 3, 3), noise(24, 2, 4)
yy, xx = np.mgrid[0:H, 0:W]
U = (xx - OX) / SW + (n1 - 0.5) * 0.07
V = (yy - OY) / SH + (n2 - 0.5) * 0.07

ICE, FOREST, PLAIN, DESERT, LAVA = range(5)
# pesos suaves de cada bioma: la franja de cambio mide ~0.09 del mapa (unos 25 pixeles), nada de cortes de golpe
def sstep(x, e, wdt):
    t = np.clip((x - e) / wdt + 0.5, 0, 1)
    return t * t * (3 - 2 * t)
BW = 0.09
w_ice = 1 - sstep(V, 0.41, BW)
w_lava = sstep(U, 0.60, BW) * (1 - w_ice)
w_des = sstep(V, 0.73, BW) * (1 - w_lava) * (1 - w_ice)
rest = (1 - w_ice) * (1 - w_lava) * (1 - sstep(V, 0.73, BW))
w_for = (1 - sstep(U, 0.37, BW)) * rest
w_pla = rest - w_for
WEIGHTS = np.stack([w_ice, w_for, w_pla, w_des, w_lava])          # en el orden de los biomas
WEIGHTS /= WEIGHTS.sum(0, keepdims=True)
biome = WEIGHTS.argmax(0)

def hexc(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))
PAL = {
    ICE:    [hexc(c) for c in ('#9fbad3', '#bcd3e6', '#d6e6f2', '#eaf3fa', '#ffffff')],
    FOREST: [hexc(c) for c in ('#24552a', '#2e6b30', '#3c8538', '#4d9c44', '#62b153')],
    PLAIN:  [hexc(c) for c in ('#4f8f3c', '#62a347', '#78b753', '#8fc862', '#a8d673')],
    DESERT: [hexc(c) for c in ('#c99a55', '#d9ae66', '#e6c27a', '#f0d38f', '#f8e4ad')],
    LAVA:   [hexc(c) for c in ('#1d1213', '#2b1a19', '#3a221f', '#4a2b25', '#5c352b')],
}
img = np.zeros((H, W, 3), np.uint8)

# ------------------------------------------------------------------ mar digital alrededor
sea = np.array(hexc('#0b1a33'))
img[:] = sea
wave = noise(16, 2, 9)
img[(wave > 0.62)] = hexc('#0f2242')
img[(wave > 0.74)] = hexc('#132a50')
img[(yy % 16 == 0) | (xx % 16 == 0)] = hexc('#0e2140')          # cuadricula del mundo digital
for _ in range(220):                                             # destellos de datos
    x, y = rng.integers(0, W), rng.integers(0, H)
    img[y, x] = hexc('#2b5a9a') if rng.random() < 0.7 else hexc('#5fa0ff')

# ------------------------------------------------------------------ suelo con tonos por bioma
shade = np.clip((n3 * 0.65 + n4 * 0.35) * 5, 0, 4.999).astype(int)
# dither en los saltos de tono para que no se vean escalones duros
dith = ((xx + yy) % 2 == 0) & (((n3 * 0.65 + n4 * 0.35) * 5) % 1 > 0.8)
shade = np.clip(shade + dith, 0, 4)
# color del suelo = mezcla de los biomas por su peso, con un tramado Bayer que deja la transicion en pixel art
BAYER = np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]) / 16.0
bay = BAYER[yy % 4, xx % 4]
wd = np.clip(WEIGHTS + (bay - 0.5) * 0.45 * (WEIGHTS * (1 - WEIGHTS) * 4), 0, 1)
wd /= wd.sum(0, keepdims=True) + 1e-9
ground = np.zeros((H, W, 3))
for b, pal in PAL.items():
    ground += wd[b][..., None] * np.array(pal)[shade]
# en las franjas de cambio, colores de transicion propios: hierba seca, nieve sucia, ceniza, arena roja
def band(a, b): return np.clip(4 * WEIGHTS[a] * WEIGHTS[b], 0, 1)[..., None]
dry = np.array(hexc('#a7a14d')); slush = np.array(hexc('#a9bfa9')); ash = np.array(hexc('#5d4a40')); redsand = np.array(hexc('#c7744a'))
ground = ground * (1 - 0.35 * band(FOREST, DESERT)) + dry * 0.35 * band(FOREST, DESERT)
ground = ground * (1 - 0.30 * band(PLAIN, DESERT)) + dry * 0.30 * band(PLAIN, DESERT)
ground = ground * (1 - 0.30 * band(ICE, FOREST)) + slush * 0.30 * band(ICE, FOREST)
ground = ground * (1 - 0.30 * band(ICE, PLAIN)) + slush * 0.30 * band(ICE, PLAIN)
ground = ground * (1 - 0.40 * band(PLAIN, LAVA)) + ash * 0.40 * band(PLAIN, LAVA)
ground = ground * (1 - 0.40 * band(DESERT, LAVA)) + redsand * 0.40 * band(DESERT, LAVA)
# cuantiza a 4 bits por canal: tonos de pixel art, no degradado de foto
ground = (np.round(ground / 12) * 12).clip(0, 255)
img[land] = ground[land].astype(np.uint8)
# matojos de hierba (2 pixeles claros) por todo lo verde
tuft = land & ((WEIGHTS[FOREST] + WEIGHTS[PLAIN]) > 0.5) & (noise(40, 1, 41) > 0.72) & ((xx * 7 + yy * 13) % 11 == 0)
for y, x in zip(*np.where(tuft)):
    c = np.clip(img[y, x].astype(int) + 34, 0, 255).astype(np.uint8)
    img[y, x] = c
    if y > 0 and land[y - 1, x]: img[y - 1, x] = c
# ventisqueros: vetas blancas en el hielo; dunas: vetas claras en el desierto
streak = land & (np.sin((xx * 0.55 + yy * 0.9) + n1 * 9) > 0.93)
img[streak & (WEIGHTS[ICE] > 0.6)] = hexc('#ffffff')
img[streak & (WEIGHTS[DESERT] > 0.6)] = hexc('#fbe9bd')

def put(x, y, c):
    x, y = int(round(x)), int(round(y))
    if 0 <= x < W and 0 <= y < H: img[y, x] = c if isinstance(c, tuple) else hexc(c)

def onland(x, y, b=None, pad=0):
    x, y = int(round(x)), int(round(y))
    if not (pad <= x < W - pad and pad <= y < H - pad): return False
    if not land[y - pad:y + pad + 1, x - pad:x + pad + 1].all(): return False
    return b is None or biome[y, x] == b

def sprite(x, y, rows, cols):
    """rows: lista de cadenas; cada letra es un color de cols, '.' transparente. (x,y) = pie del sprite"""
    h = len(rows); w = len(rows[0])
    for j, r in enumerate(rows):
        for i, ch in enumerate(r):
            if ch != '.': put(x - w // 2 + i, y - h + 1 + j, cols[ch])

# ------------------------------------------------------------------ rio Ebro (y el Jalon), cambia a lava en el este
def polyline(pts, width, col_fn):
    for (u0, v0), (u1, v1) in zip(pts, pts[1:]):
        x0, y0 = to_px(u0, v0); x1, y1 = to_px(u1, v1)
        steps = int(max(abs(x1 - x0), abs(y1 - y0)) * 3) + 1
        for s in range(steps + 1):
            t = s / steps
            x = x0 + (x1 - x0) * t + math.sin((y0 + (y1 - y0) * t) * 0.45) * 1.2
            y = y0 + (y1 - y0) * t + math.cos((x0 + (x1 - x0) * t) * 0.4) * 1.0
            for dx in range(-width, width + 1):
                for dy in range(-width, width + 1):
                    if dx * dx + dy * dy <= width * width:
                        xi, yi = int(x + dx), int(y + dy)
                        if 0 <= xi < W and 0 <= yi < H and land[yi, xi]:
                            img[yi, xi] = col_fn(xi, yi, dx * dx + dy * dy < (width - 0.5) ** 2)
                            river[max(0, yi - 1):yi + 2, max(0, xi - 1):xi + 2] = True

def water(x, y, core):
    if biome[y, x] == LAVA:
        return hexc('#ffd23f') if core and (x + y) % 3 == 0 else hexc('#ff8a00') if core else hexc('#c23a00')
    if biome[y, x] == ICE:
        return hexc('#bfe8ff') if core else hexc('#7fb8de')
    if core: return hexc('#7cc4ff') if (x * 3 + y) % 7 == 0 else hexc('#3f8fd8')
    return hexc('#2b6cb0')

river = np.zeros((H, W), bool)
road = np.zeros((H, W), bool)
EBRO = [(0.30, 0.41), (0.36, 0.44), (0.41, 0.47), (0.45, 0.54), (0.46, 0.59), (0.53, 0.63), (0.60, 0.68),
        (0.66, 0.72), (0.72, 0.76), (0.77, 0.80), (0.83, 0.83), (0.90, 0.84), (0.99, 0.86)]
JALON = [(0.08, 0.70), (0.16, 0.66), (0.24, 0.63), (0.31, 0.60), (0.38, 0.58), (0.45, 0.57)]
polyline(EBRO, 2, water)
polyline(JALON, 1, water)

# ------------------------------------------------------------------ camino: 22 zonas
NODES_UV = [
    (0.09, 0.69), (0.17, 0.59), (0.14, 0.47), (0.25, 0.52), (0.31, 0.44),        # bosque (izquierda)
    (0.40, 0.37), (0.36, 0.25), (0.43, 0.14), (0.49, 0.045),                     # hielo (norte)
    (0.53, 0.30), (0.53, 0.47), (0.40, 0.56), (0.455, 0.625),                    # llanura y ciudad (centro)
    (0.38, 0.77), (0.27, 0.88), (0.47, 0.89),                                    # desierto (abajo)
    (0.63, 0.75), (0.82, 0.86), (0.67, 0.58),                                    # lava (derecha)
    (0.92, 0.27), (0.82, 0.15), (0.70, 0.105),                                   # mundo de nubes: entra por la derecha, sale arriba a la izquierda
]
nodes = [to_px(u, v) for u, v in NODES_UV]
# camino curvo entre zonas: puntos de una curva suave (se arquea hacia un lado distinto en cada tramo)
def path_points():
    pts = []
    for i, ((x0, y0), (x1, y1)) in enumerate(zip(nodes, nodes[1:])):
        L = math.hypot(x1 - x0, y1 - y0)
        nx, ny = -(y1 - y0) / max(L, 1), (x1 - x0) / max(L, 1)
        bend = (0.16 if i % 2 == 0 else -0.16) * L
        cx, cy = (x0 + x1) / 2 + nx * bend, (y0 + y1) / 2 + ny * bend
        steps = int(L * 2.2) + 2
        seg = []
        for st in range(steps + 1):
            t = st / steps
            x = (1 - t) ** 2 * x0 + 2 * (1 - t) * t * cx + t * t * x1
            y = (1 - t) ** 2 * y0 + 2 * (1 - t) * t * cy + t * t * y1
            seg.append((x, y))
        pts.append(seg)
    return pts
PATH = path_points()
for seg in PATH:
    for x, y in seg:
        xi, yi = int(x), int(y)
        road[max(0, yi - 3):yi + 4, max(0, xi - 3):xi + 4] = True


# ------------------------------------------------------------------ playas: franja de 2 pixeles en la costa segun el bioma
coast = land & ~ndimage.binary_erosion(land, iterations=3)
beach_col = {ICE: ('#f4f9ff', '#dbe9f5'), FOREST: ('#e8d49a', '#d6bd7c'), PLAIN: ('#ecd8a0', '#d9c084'),
             DESERT: ('#f8e7b5', '#ecd398'), LAVA: ('#2a2328', '#3b3138')}
for y, x in zip(*np.where(coast)):
    if river[y, x]: continue
    a_, b_ = beach_col[int(biome[y, x])]
    img[y, x] = hexc(a_ if (x + y) % 3 else b_)

# ------------------------------------------------------------------ campos de cultivo junto al Ebro (llanura)
for _ in range(260):
    u, v = rng.uniform(0.38, 0.62), rng.uniform(0.42, 0.74)
    x, y = to_px(u, v)
    w_, h_ = rng.integers(4, 9), rng.integers(3, 6)
    cols = [hexc('#c9b458'), hexc('#a98f45'), hexc('#d8c36a'), hexc('#7aa64a')][rng.integers(0, 4)]
    ok = all(onland(x + i, y + j, PLAIN) for i in (0, w_) for j in (0, h_))
    if not ok or road[int(y):int(y) + h_ + 1, int(x):int(x) + w_ + 1].any(): continue
    for j in range(h_):
        for i in range(w_):
            if img[int(y + j), int(x + i)].tolist() in ([63, 143, 216], [43, 108, 176], [124, 196, 255]): continue
            put(x + i, y + j, cols if j % 2 == 0 else tuple(max(0, c - 22) for c in cols))

# ------------------------------------------------------------------ decorado por bioma (ordenado de arriba abajo)
deco = []
def scatter(b, count, spacing, fn, pad=2):
    pts = []
    tries = 0
    while len(pts) < count and tries < count * 60:
        tries += 1
        x, y = rng.integers(2, W - 2), rng.integers(4, H - 2)
        if not onland(x, y, None, pad): continue
        if rng.random() > WEIGHTS[b, y, x] ** 1.5: continue        # cuanto mas dentro del bioma, mas probable
        if river[y, x] or road[y, x]: continue
        if any((x - px) ** 2 + (y - py) ** 2 < spacing ** 2 for px, py in pts): continue
        pts.append((x, y)); deco.append((y, x, fn))

TREE = ["..aab..", ".aabbc.", "aabbbcc", "abbbccd", ".bccdd.", "..cdd..", "...t...", "...t..."]
TREE_COLS = {'green': {'a': '#8fd16b', 'b': '#5fae48', 'c': '#3f8a35', 'd': '#2a6427', 't': '#5a3a22'},
             'snow':  {'a': '#ffffff', 'b': '#dfeef5', 'c': '#3f8a35', 'd': '#2a6427', 't': '#5a3a22'},   # con nieve encima
             'dry':   {'a': '#d6c46a', 'b': '#b5a24a', 'c': '#8c7a36', 'd': '#665826', 't': '#5a3a22'},   # seco, cerca del desierto
             'burnt': {'a': '#7a5a48', 'b': '#4e3a30', 'c': '#33241f', 'd': '#21171a', 't': '#2b1a19'},   # quemado, cerca de la lava
             'autumn':{'a': '#ffb65c', 'b': '#e88a3a', 'c': '#b8622c', 'd': '#8a4522', 't': '#5a3a22'}}
def tree(x, y):
    sprite(x + 1, y + 1, ["...ss.."], {'s': '#1f3d1f'})
    kind = 'green'
    if WEIGHTS[ICE, y, x] > 0.18: kind = 'snow'
    elif WEIGHTS[LAVA, y, x] > 0.15: kind = 'burnt'
    elif WEIGHTS[DESERT, y, x] > 0.18: kind = 'dry'
    elif rng.random() < 0.08: kind = 'autumn'
    sprite(x, y, TREE, TREE_COLS[kind])
BIG_TREE = ["...aab...", "..aabbc..", ".aabbbcc.", "aabbbbccd", "abbbbcccd", ".bbcccdd.", "..ccddd..", "....t....", "...ttt..."]
def big_tree(x, y):
    sprite(x + 1, y + 1, ["..sssss.."], {'s': '#1f3d1f'})
    sprite(x, y, BIG_TREE, TREE_COLS['green'])
PALM = ["aa..aa", ".aaaa.", "aabbaa", "a.t..a", "..t...", "..t...", "..t..."]
def palm(x, y): sprite(x, y, PALM, {'a': '#4fa34a', 'b': '#7a5a32', 't': '#8a6a3a'})
BUSH = [".ab.", "abbc", "bccd"]
def bush(x, y): sprite(x, y, BUSH, {'a': '#9ad86f', 'b': '#64b04c', 'c': '#438d36', 'd': '#2c6628'})
def flower(x, y): put(x, y, ['#ffe066', '#ffffff', '#ff8ab3', '#b48cff'][rng.integers(0, 4)])
PINE = ["...w...", "..wbw..", "..bbb..", ".wbbbw.", ".bbcbb.", "wbbccbw", "bbccccb", "...t..."]
def pine(x, y):
    put(x + 2, y, '#9fbad3'); put(x + 3, y, '#9fbad3')
    sprite(x, y, PINE, {'w': '#ffffff', 'b': '#2f6f6a', 'c': '#1f4d4c', 't': '#5a3a22'})
MOUNT = ["....w....", "...wwb...", "..wwwbb..", "..wwbbc..", ".wbbbbcc.", ".bbbbccc.", "bbbbcccdd", "bbbccccdd"]
def mount(x, y): sprite(x, y, MOUNT, {'w': '#ffffff', 'b': '#9db3c8', 'c': '#7d93ab', 'd': '#61768f'})
def crystal(x, y): sprite(x, y, [".a.", "abc", "abc", ".c."], {'a': '#ffffff', 'b': '#9fe6ff', 'c': '#5cc3e8'})
CACTUS = ["..g..", "..g.g", "g.ggg", "ggg..", "..g..", "..g.."]
def cactus(x, y):
    put(x + 1, y + 1, '#b88a48'); put(x + 2, y + 1, '#b88a48')
    sprite(x, y, CACTUS, {'g': '#3f8a3a'})
    put(x, y - 5, '#6cc25a')
def rock(x, y): sprite(x, y, [".ab.", "abbc", "bccd"], {'a': '#e6d3b0', 'b': '#b49a74', 'c': '#8f7656', 'd': '#6b563e'})
def dune(x, y):
    for i in range(-4, 5): put(x + i, y + (abs(i) > 2), '#c99a55')
    for i in range(-3, 4): put(x + i, y - 1, '#fbecc0')
def lava_rock(x, y): sprite(x, y, [".ab.", "abbc", "bccc"], {'a': '#6e4434', 'b': '#4a2b25', 'c': '#2b1a19'})
def ember(x, y): put(x, y, '#ffd23f' if rng.random() < 0.5 else '#ff8a00')
def mushroom(x, y): sprite(x, y, [".rr.", "rwrr", ".ww."], {'r': '#e2483f', 'w': '#f2e6cf'})
def hay(x, y): sprite(x, y, [".yyy.", "yybyy", "ybbby"], {'y': '#e8cc6a', 'b': '#b8963c'})
def snowman_rock(x, y): sprite(x, y, [".ww.", "wwbb", "wbbc"], {'w': '#ffffff', 'b': '#8fa6bd', 'c': '#61768f'})
def skull(x, y): sprite(x, y, ["www", "wdw", ".w."], {'w': '#f4ecd8', 'd': '#6b563e'})
def obsidian(x, y): sprite(x, y, ["..a..", ".abc.", ".bbc.", "abbcc"], {'a': '#7a5ab8', 'b': '#3a2a5a', 'c': '#1d1430'})

scatter(FOREST, 40, 10, big_tree, pad=4)
scatter(FOREST, 300, 5, tree, pad=3)
scatter(FOREST, 110, 3, bush)
scatter(FOREST, 200, 2, flower, pad=0)
scatter(FOREST, 50, 4, mushroom, pad=1)
scatter(PLAIN, 26, 10, tree, pad=3)
scatter(PLAIN, 90, 4, bush)
scatter(PLAIN, 260, 2, flower, pad=0)
scatter(PLAIN, 10, 22, hay, pad=3)
scatter(ICE, 120, 5, pine, pad=3)
scatter(ICE, 40, 9, mount, pad=4)
scatter(ICE, 50, 4, crystal, pad=2)
scatter(ICE, 30, 6, snowman_rock, pad=2)
scatter(DESERT, 55, 6, cactus, pad=3)
scatter(DESERT, 60, 5, rock, pad=2)
scatter(DESERT, 80, 6, dune, pad=4)
scatter(DESERT, 16, 9, skull, pad=2)
scatter(DESERT, 12, 9, palm, pad=3)
scatter(LAVA, 80, 4, lava_rock, pad=2)
scatter(LAVA, 120, 2, ember, pad=0)
scatter(LAVA, 18, 8, obsidian, pad=3)

# grietas de lava (crestas del ruido) en la zona de lava
crack = land & (biome == LAVA) & (np.abs(noise(10, 3, 21) - 0.5) < 0.035)
img[crack] = hexc('#ff6a00')
img[crack & (noise(30, 1, 22) > 0.6)] = hexc('#ffd23f')
# lagos: helado en el norte, oasis en el desierto, de lava en el este
def lake(u, v, r, cols):
    cx, cy = to_px(u, v)
    for y in range(int(cy - r - 2), int(cy + r + 3)):
        for x in range(int(cx - r * 1.5 - 2), int(cx + r * 1.5 + 3)):
            d = ((x - cx) / 1.5) ** 2 + (y - cy) ** 2 + (n4[y % H, x % W] - 0.5) * 10
            if d < r * r and onland(x, y): img[y, x] = cols[0] if d > (r - 1.2) ** 2 else cols[1] if (x + 2 * y) % 5 else cols[2]
lake(0.47, 0.22, 4.5, [hexc('#7fb8de'), hexc('#bfe8ff'), hexc('#ffffff')])
lake(0.40, 0.33, 3.2, [hexc('#7fb8de'), hexc('#bfe8ff'), hexc('#ffffff')])
lake(0.33, 0.83, 2.6, [hexc('#2b6cb0'), hexc('#3f8fd8'), hexc('#7cc4ff')])
lake(0.86, 0.72, 3.4, [hexc('#c23a00'), hexc('#ff8a00'), hexc('#ffd23f')])
lake(0.69, 0.55, 2.5, [hexc('#c23a00'), hexc('#ff8a00'), hexc('#ffd23f')])

# volcan en la zona de lava
VOLC = ["......yyy......", ".....oyoyo.....", "....dorrrod....", "....drrrrrd....", "...ddbrrrbdd...", "...dbbbbbbbd...",
        "..ddbbbbbbbcd..", "..dbbbbbbbccd..", ".ddbbbbbbbcccd.", ".dbbbbbbbccccd.", "ddbbbbbbbbccccd", "dbbbbbbbbcccccd"]
def volcano(u, v):
    x, y = to_px(u, v)
    sprite(x, y, VOLC, {'y': '#ffd23f', 'o': '#ff8a00', 'r': '#ff4d00', 'd': '#1d1213', 'b': '#5c352b', 'c': '#3a221f'})
    for k in range(5): put(x - 1 + (k % 2), y - 13 - k * 2, '#6b6b78' if k < 3 else '#8d8d99')   # humo
# volcanes donde la zona de lava es mas ancha (lejos de la costa) y separados entre si
lava_in = ndimage.distance_transform_edt(land & (biome == LAVA))
for _ in range(2):
    y, x = np.unravel_index(np.argmax(lava_in), lava_in.shape)
    u, v = (x - OX) / SW, (y + 6 - OY) / SH
    deco.append((y + 6, 0, (lambda uu, vv: (lambda x_, y_: volcano(uu, vv)))(u, v)))
    lava_in[max(0, y - 22):y + 22, max(0, x - 22):x + 22] = 0

# pequena ciudad en el centro (Zaragoza): casas y un palacio con cupulas
def city(u, v):
    x, y = to_px(u, v)
    for dx, dy in [(-9, 2), (-6, -2), (7, 1), (10, -3), (-3, 5), (4, 5), (-11, -3)]:
        sprite(x + dx, y + dy, [".rr.", "rrrr", "wwww", "wdww"], {'r': '#c8463c', 'w': '#f2e6cf', 'd': '#6b4a2f'})
    sprite(x, y, ["..y...y...y..", ".ggg.ggg.ggg.", ".ggg.ggg.ggg.", "wwwwwwwwwwwww", "wwdwwwwwwwdww", "wwwwwdddwwwww", "wwdwwdddwwdww"],
           {'y': '#ffd23f', 'g': '#3f9e8a', 'w': '#efe2c6', 'd': '#7a5a3a'})
deco.append((to_px(0.455, 0.60)[1] + 1, 0, lambda x, y: city(0.455, 0.60)))
def village(u, v):
    x, y = to_px(u, v)
    for dx, dy in [(-4, 0), (3, -2), (1, 3)]:
        sprite(x + dx, y + dy, [".rr.", "rrrr", "wwww", "wdww"], {'r': '#c8463c' if dx < 0 else '#3d6bb8', 'w': '#f2e6cf', 'd': '#6b4a2f'})
for uv in [(0.22, 0.64), (0.27, 0.47), (0.58, 0.52), (0.36, 0.69)]:
    if onland(*to_px(*uv), pad=4): deco.append((to_px(*uv)[1] + 3, 0, (lambda q: (lambda x_, y_: village(*q)))(uv)))
# ruinas en el desierto y molinos en la llanura
def ruin(u, v):
    x, y = to_px(u, v)
    sprite(x, y, ["a...a..a", "a.a.a..a", "aaaaa.aa", "abbbaaab"], {'a': '#d9c28e', 'b': '#a88d5c'})
deco.append((to_px(0.20, 0.80)[1], 0, lambda x, y: ruin(0.20, 0.80)))
def windmill(u, v):
    x, y = to_px(u, v)
    sprite(x, y, ["w...w", ".w.w.", "..r..", ".w.w.", "w.s.w", "..s..", ".sss.", ".sds."], {'w': '#f2e6cf', 'r': '#c8463c', 's': '#d9cfb8', 'd': '#6b4a2f'})
for uv in [(0.50, 0.66), (0.56, 0.58)]:
    deco.append((to_px(*uv)[1], 0, (lambda q: (lambda x_, y_: windmill(*q)))(uv)))

# castillo de hielo arriba del todo
def ice_castle(u, v):
    x, y = to_px(u, v)
    sprite(x, y, ["c...c...c", "c.c.c.c.c", "bbbbbbbbb", "bbdbbbdbb", "bbbbdbbbb", "bbbbdbbbb"], {'c': '#bfe8ff', 'b': '#e6f4ff', 'd': '#5b8db8'})
deco.append((to_px(0.50, 0.075)[1], 0, lambda x, y: ice_castle(0.50, 0.075)))

for y, x, fn in sorted(deco, key=lambda t: t[0]):
    fn(x, y)

# ------------------------------------------------------------------ costa: borde oscuro, espuma y acantilado (isla flotante)
inner_edge = land & ~ndimage.binary_erosion(land)
for y, x in zip(*np.where(inner_edge)):
    c = img[y, x].astype(int)
    img[y, x] = np.clip(c * 0.62, 0, 255).astype(np.uint8)
cliff_col = {ICE: '#5d7690', FOREST: '#5a3f26', PLAIN: '#6b4a2c', DESERT: '#8a6136', LAVA: '#120a0a'}
below = np.zeros_like(land)
for k in range(1, 4):
    sh_ = np.zeros_like(land); sh_[k:] = land[:-k]
    edge_k = sh_ & ~land & ~below
    for y, x in zip(*np.where(edge_k)):
        b = biome[y - k, x]
        c = np.array(hexc(cliff_col[b]))
        img[y, x] = np.clip(c * (1.0 - 0.18 * (k - 1)), 0, 255).astype(np.uint8)
    below |= edge_k
foam = ndimage.binary_dilation(land | below, iterations=2) & ~(land | below)
img[foam & ((xx + yy) % 3 != 0)] = hexc('#24477a')
foam1 = ndimage.binary_dilation(land | below, iterations=1) & ~(land | below)
img[foam1] = hexc('#3d6aa6')

# ------------------------------------------------------------------ mundo de nubes (arriba a la derecha, fuera del mapa)
cloud = np.zeros((H, W), bool)
puffs = []
for _ in range(46):
    u, v = rng.uniform(0.66, 0.96), rng.uniform(0.04, 0.34)
    r = rng.uniform(6.0, 11.0)
    puffs.append((*to_px(u, v), r))
for cx, cy, r in puffs:
    cloud |= (xx - cx) ** 2 + ((yy - cy) * 1.15) ** 2 < r * r
cloud &= ~ndimage.binary_dilation(land, iterations=3)
cloud = ndimage.binary_opening(cloud, iterations=1)
lab, n = ndimage.label(cloud); sz = ndimage.sum(cloud, lab, range(1, n + 1)); cloud = ndimage.binary_fill_holes(lab == 1 + int(np.argmax(sz)))
# sombra de la isla de nubes sobre el mar
shadow = np.zeros_like(cloud); shadow[5:, 3:] = cloud[:-5, :-3]
img[shadow & ~cloud & ~land] = hexc('#081428')
cl = noise(8, 2, 31)
dist = ndimage.distance_transform_edt(cloud)
top_light = np.zeros_like(cloud); top_light[:-2] = cloud[:-2] & ~cloud[2:]   # parte de abajo de cada nube: mas oscura
img[cloud] = hexc('#e9ecff')
img[cloud & (cl > 0.55)] = hexc('#f6f7ff')
img[cloud & (dist > 4) & (cl < 0.35)] = hexc('#dfe3fb')
bottom = cloud & ~np.roll(cloud, -2, axis=0)
img[bottom] = hexc('#b9bfe6')
bottom1 = cloud & ~np.roll(cloud, -1, axis=0)
img[bottom1] = hexc('#9aa1d4')
for cx, cy, r in puffs:                                           # curvas de cada bocanada
    for ang in np.linspace(math.pi * 1.05, math.pi * 1.75, 10):
        x, y = cx + math.cos(ang) * (r - 1.5), cy + math.sin(ang) * (r - 1.5) / 1.15
        if cloud[int(y) % H, int(x) % W]: put(x, y, '#ffffff')
c_edge = cloud & ~ndimage.binary_erosion(cloud)
img[c_edge] = hexc('#7f86c4')
# arcoiris y estrellas en las nubes
rcx, rcy = to_px(0.80, 0.24)
for i, col in enumerate(['#ff6b6b', '#ffb347', '#ffe066', '#7be37b', '#6bb8ff', '#b48cff']):
    r = 13 - i
    for ang in np.linspace(math.pi * 1.08, math.pi * 1.92, 60):
        x, y = rcx + math.cos(ang) * r, rcy + math.sin(ang) * r * 0.8
        if cloud[int(y), int(x)]: put(x, y, col)
for _ in range(14):
    x, y = rng.integers(0, W), rng.integers(0, H)
    if cloud[y, x] and dist[y, x] > 2:
        put(x, y, '#ffd23f'); put(x - 1, y, '#fff1a8'); put(x + 1, y, '#fff1a8'); put(x, y - 1, '#fff1a8'); put(x, y + 1, '#fff1a8')
# templo del cielo al final del camino (arriba a la izquierda del mundo de nubes)
tx, ty = to_px(0.70, 0.105)
sprite(tx, ty + 3, ["...yyy...", "..wwwww..", ".wwwwwww.", "ddddddddd", ".w.w.w.w.", ".w.w.w.w.", ".w.w.w.w.", "ddddddddd"],
       {'y': '#ffd23f', 'w': '#ffffff', 'd': '#c7cbe8'})


# ------------------------------------------------------------------ camino: rayas gruesas con borde, brillantes sobre el mar
def onsea(x, y):
    xi, yi = int(x), int(y)
    return not (0 <= xi < W and 0 <= yi < H) or (not land[yi, xi] and not cloud[yi, xi])
dash = np.zeros((H, W), bool); dash_sea = np.zeros((H, W), bool)
for seg in PATH:
    acc = 0.0
    for (x0, y0), (x1, y1) in zip(seg, seg[1:]):
        acc += math.hypot(x1 - x0, y1 - y0)
        if acc % 8.0 > 3.6: continue                              # raya de ~4 px y hueco de ~4 px
        if min(math.hypot(x0 - a_, y0 - b_) for a_, b_ in nodes) < 5.5: continue
        xi, yi = int(x0), int(y0)
        for dx in (0, 1):
            for dy in (0, 1):
                if 0 <= xi + dx < W and 0 <= yi + dy < H:
                    dash[yi + dy, xi + dx] = True
                    if onsea(x0, y0): dash_sea[yi + dy, xi + dx] = True
outline = ndimage.binary_dilation(dash, iterations=1) & ~dash
glow = ndimage.binary_dilation(dash_sea, iterations=2) & ~ndimage.binary_dilation(dash, iterations=1)
img[glow & ((xx + yy) % 2 == 0)] = hexc('#1d4f8a')
sea_out = ndimage.binary_dilation(dash_sea, iterations=1)
img[outline & ~sea_out] = hexc('#4a1f0a')
img[outline & sea_out] = hexc('#0a2a4a')
land_dash = dash & ~dash_sea
img[land_dash] = hexc('#ffbf2e')
top = land_dash & ~np.roll(land_dash, 1, axis=0)                  # luz arriba en cada raya
img[top] = hexc('#ffe9a0')
img[dash_sea] = hexc('#57c8ff')
img[dash_sea & ~np.roll(dash_sea, 1, axis=0)] = hexc('#c8f4ff')

Image.fromarray(img).save('app/src/main/assets/map/world.png')
json.dump({"w": W, "h": H, "nodes": [[round(x, 1), round(y, 1)] for x, y in nodes]},
          open('app/src/main/assets/map/nodes.json', 'w'))
Image.fromarray(img).resize((W * 4, H * 4), Image.NEAREST).save('/tmp/map/world_x4.png')
print('ok', W, H, len(nodes))
