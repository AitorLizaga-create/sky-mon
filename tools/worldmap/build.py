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
W, H = 256, 240
OX, OY, SW = 8, 9, 240                      # donde cae la provincia en el lienzo y su ancho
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
biome = np.full((H, W), PLAIN)
biome[U < 0.37] = FOREST
biome[V > 0.73] = DESERT
biome[U > 0.60] = LAVA
biome[V < 0.41] = ICE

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
for _ in range(140):                                             # destellos de datos
    x, y = rng.integers(0, W), rng.integers(0, H)
    img[y, x] = hexc('#2b5a9a') if rng.random() < 0.7 else hexc('#5fa0ff')

# ------------------------------------------------------------------ suelo con tonos por bioma
shade = np.clip((n3 * 0.65 + n4 * 0.35) * 5, 0, 4.999).astype(int)
# dither en los saltos de tono para que no se vean escalones duros
dith = ((xx + yy) % 2 == 0) & (((n3 * 0.65 + n4 * 0.35) * 5) % 1 > 0.8)
shade = np.clip(shade + dith, 0, 4)
for b, pal in PAL.items():
    sel = land & (biome == b)
    for k in range(5): img[sel & (shade == k)] = pal[k]

# borde entre biomas: mezcla salpicada
edge = land & (ndimage.maximum_filter(biome, 3) != ndimage.minimum_filter(biome, 3))
for y, x in zip(*np.where(edge)):
    if rng.random() < 0.5:
        nb = biome[max(0, y - 2):y + 3, max(0, x - 2):x + 3]
        b2 = nb[rng.integers(0, nb.shape[0]), rng.integers(0, nb.shape[1])]
        img[y, x] = PAL[b2][int(shade[y, x])]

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

def water(x, y, core):
    if biome[y, x] == LAVA:
        return hexc('#ffd23f') if core and (x + y) % 3 == 0 else hexc('#ff8a00') if core else hexc('#c23a00')
    if biome[y, x] == ICE:
        return hexc('#bfe8ff') if core else hexc('#7fb8de')
    if core: return hexc('#7cc4ff') if (x * 3 + y) % 7 == 0 else hexc('#3f8fd8')
    return hexc('#2b6cb0')

EBRO = [(0.30, 0.41), (0.36, 0.44), (0.41, 0.47), (0.45, 0.54), (0.46, 0.59), (0.53, 0.63), (0.60, 0.68),
        (0.66, 0.72), (0.72, 0.76), (0.77, 0.80), (0.83, 0.83), (0.90, 0.84), (0.99, 0.86)]
JALON = [(0.08, 0.70), (0.16, 0.66), (0.24, 0.63), (0.31, 0.60), (0.38, 0.58), (0.45, 0.57)]
polyline(EBRO, 2, water)
polyline(JALON, 1, water)

# ------------------------------------------------------------------ campos de cultivo junto al Ebro (llanura)
for _ in range(160):
    u, v = rng.uniform(0.38, 0.62), rng.uniform(0.42, 0.74)
    x, y = to_px(u, v)
    w_, h_ = rng.integers(4, 9), rng.integers(3, 6)
    cols = [hexc('#c9b458'), hexc('#a98f45'), hexc('#d8c36a'), hexc('#7aa64a')][rng.integers(0, 4)]
    ok = all(onland(x + i, y + j, PLAIN) for i in (0, w_) for j in (0, h_))
    if not ok: continue
    for j in range(h_):
        for i in range(w_):
            if img[int(y + j), int(x + i)].tolist() in ([63, 143, 216], [43, 108, 176], [124, 196, 255]): continue
            put(x + i, y + j, cols if j % 2 == 0 else tuple(max(0, c - 22) for c in cols))

# ------------------------------------------------------------------ decorado por bioma (ordenado de arriba abajo)
deco = []
def scatter(b, count, spacing, fn, pad=2):
    pts = []
    tries = 0
    while len(pts) < count and tries < count * 40:
        tries += 1
        x, y = rng.integers(2, W - 2), rng.integers(4, H - 2)
        if not onland(x, y, b, pad): continue
        if any((x - px) ** 2 + (y - py) ** 2 < spacing ** 2 for px, py in pts): continue
        pts.append((x, y)); deco.append((y, x, fn))

TREE = ["..aab..", ".aabbc.", "aabbbcc", "abbbccd", ".bccdd.", "..cdd..", "...t...", "...t..."]
def tree(x, y):
    sprite(x + 1, y + 1, ["...ss..."[:7]], {'s': '#1f3d1f'})
    sprite(x, y, TREE, {'a': '#8fd16b', 'b': '#5fae48', 'c': '#3f8a35', 'd': '#2a6427', 't': '#5a3a22'})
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

scatter(FOREST, 170, 5, tree, pad=3)
scatter(FOREST, 60, 3, bush)
scatter(FOREST, 90, 2, flower, pad=0)
scatter(PLAIN, 14, 9, tree, pad=3)
scatter(PLAIN, 50, 4, bush)
scatter(PLAIN, 130, 2, flower, pad=0)
scatter(ICE, 70, 5, pine, pad=3)
scatter(ICE, 26, 8, mount, pad=4)
scatter(ICE, 30, 4, crystal, pad=2)
scatter(DESERT, 34, 6, cactus, pad=3)
scatter(DESERT, 40, 5, rock, pad=2)
scatter(DESERT, 50, 6, dune, pad=4)
scatter(LAVA, 50, 4, lava_rock, pad=2)
scatter(LAVA, 60, 2, ember, pad=0)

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
# camino de puntitos entre zonas (en las nubes y el mar tambien, como un puente de luz)
for (x0, y0), (x1, y1) in zip(nodes, nodes[1:]):
    dist_ = math.hypot(x1 - x0, y1 - y0); steps = int(dist_)
    for s in range(3, steps - 2):
        if s % 3: continue
        t = s / steps
        x, y = x0 + (x1 - x0) * t, y0 + (y1 - y0) * t - math.sin(t * math.pi) * dist_ * 0.06
        over_sea = not land[int(y), int(x)] and not cloud[int(y), int(x)]
        put(x + 1, y + 1, '#000000' if not over_sea else '#081428')
        put(x, y, '#fff6d6' if not over_sea else '#7fd1ff')

Image.fromarray(img).save('app/src/main/assets/map/world.png')
json.dump({"w": W, "h": H, "nodes": [[round(x, 1), round(y, 1)] for x, y in nodes]},
          open('app/src/main/assets/map/nodes.json', 'w'))
Image.fromarray(img).resize((W * 4, H * 4), Image.NEAREST).save('/tmp/map/world_x4.png')
print('ok', W, H, len(nodes))
