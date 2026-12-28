# Paredes del pozo lunar en pixel art (16 bits): roca partida en facetas con contorno carbon,
# borde interior en dientes de sierra que se vuelve mas irregular y mas rojo cuanto mas hondo.
# Tira vertical: filas 0..TR-1 transicion, TR..TR+PER-1 parte honda que se repite sin costura.
import numpy as np, random, math
from PIL import Image
from scipy.spatial import cKDTree

W0, TR, PER = 150, 2048, 1024
HS = TR + PER
BAND = 48

GREY = dict(out=(0x1E,0x22,0x28), sh=(0x3E,0x44,0x4D), mid=(0x7A,0x82,0x8C), hi=(0xB4,0xBC,0xC4), cr=(0xE2,0xE8,0xF0))
RED  = dict(out=(0x1C,0x0A,0x0B), sh=(0x4A,0x1E,0x1E), mid=(0x8A,0x3A,0x30), hi=(0xC8,0x70,0x5A), cr=(0xFF,0xC9,0xA0))
LAVA = [(0x7A,0x14,0x0A),(0xFF,0x4A,0x1A),(0xFF,0xB7,0x03)]

def smooth(x): x = min(1, max(0, x)); return x*x*(3-2*x)
def red_at(y):  return 1.0 if y >= TR else smooth((y - 350) / 1650)
def jag_at(y):  return 1.0 if y >= TR else smooth((y - 100) / 1700)
def lerpc(a, b, t): return tuple(int(round(int(a[i]) + (int(b[i])-int(a[i]))*t)) for i in range(3))
def phys(R): return R if R < TR else TR + (R - TR) % PER

def edge_points(rng, y0, y1, jag_fn, base, periodic=False):
    """Puntos (y, x) del borde: dientes anchos, repisas y esquirlas largas (como roca partida)."""
    pts = [(y0, base)]; y = y0
    while y < y1:
        j = jag_fn(y)
        k = rng.random()
        w = rng.uniform(10, 26 - 6 * j)
        if k < 0.12 + 0.25 * j:                                   # esquirla larga, apunta un poco hacia abajo
            L = rng.uniform(16, 22 + 22 * j); x0 = base + rng.uniform(-6, 4)
            pts += [(y + w * 0.15, x0 + 2), (y + w * rng.uniform(0.6, 0.9), x0 + L), (y + w, x0 - rng.uniform(0, 5))]
        elif k < 0.40:                                            # repisa: casi horizontal, luego cae
            a = rng.uniform(4, 10 + 14 * j)
            pts += [(y + w * 0.3, base + a), (y + w * 0.38, base + a * 0.9), (y + w * 0.45, base - rng.uniform(2, 8)), (y + w, base + rng.uniform(-4, 4))]
        else:                                                     # diente de sierra ancho
            a = rng.uniform(4, 8 + 18 * j)
            pts += [(y + w * rng.uniform(0.35, 0.65), base + a), (y + w, base - rng.uniform(0, 6 + 6 * j))]
        y += w
    pts.sort()
    return pts

def build(seed, mirror=False):
    rng = random.Random(seed)
    base = 0.60 * W0
    # borde: la parte honda es periodica (PER); la transicion acaba usando el mismo borde que la honda
    deep = edge_points(rng, 0, PER, lambda y: 1.0, base)
    deep = [(y, x) for (y, x) in deep if y < PER - 6]
    deep_full = [(y - PER, x) for (y, x) in deep] + deep + [(y + PER, x) for (y, x) in deep]
    def deep_x(yy):   # borde periodico interpolado
        yy = yy % PER
        ys = [p[0] for p in deep_full]; xs = [p[1] for p in deep_full]
        return float(np.interp(yy, ys, xs))
    trans = edge_points(rng, -20, TR - BAND, jag_at, base)
    trans.append((TR - BAND, deep_x(PER - BAND)))
    ys_all = [p[0] for p in trans] + [TR - BAND + 1 + k for k in range(0)]
    def edge_x(R):
        if R < TR - BAND: return float(np.interp(R, [p[0] for p in trans], [p[1] for p in trans]))
        return deep_x(R - TR)
    # semillas de las facetas
    seeds = []; meta = []
    def add_seed(x, y, sid_rng, j):
        seeds.append((x, y))
        r2 = random.Random(sid_rng)
        meta.append((r2.uniform(0.7, 2.7), r2.uniform(-1, 1), r2.uniform(-1, 1), r2.random()))
    # hondas (periodicas), replicadas en TR-PER (solo la banda), TR, TR+PER
    dseeds = []
    yy = 0.0
    while yy < PER:
        s = 15
        xx = rng.uniform(0, s)
        while xx < W0 + 10:
            dseeds.append((xx + rng.uniform(-3, 3), (yy + rng.uniform(0, s)) % PER, rng.random()))
            xx += s * rng.uniform(0.8, 1.3)
        yy += s * 0.85
    orig = []
    for off in (TR, TR + PER, TR - PER):
        for k, (x, y, sid) in enumerate(dseeds):
            Y = y + off
            if off == TR - PER and Y < TR - BAND - 80: continue
            add_seed(x, Y, int(sid * 1e9), 1.0); orig.append(k)
    yy = -10.0
    while yy < TR - BAND - 75:
        j = jag_at(yy); s = 24 - 9 * j
        xx = rng.uniform(0, s)
        while xx < W0 + 10:
            sc = s * (1.35 if xx < base * 0.45 else 1.0)            # mas grandes lejos del borde
            add_seed(xx + rng.uniform(-3, 3), yy + rng.uniform(0, s), rng.getrandbits(30), j)
            xx += sc * rng.uniform(0.8, 1.3)
        yy += s * 0.85
    seeds = np.array(seeds)
    ca, sa = math.cos(0.45), math.sin(0.45)
    def tf(P): return np.stack([P[:, 0] * ca + P[:, 1] * sa, (-P[:, 0] * sa + P[:, 1] * ca) * 0.5], 1)
    tree = cKDTree(tf(seeds))
    nd = len(dseeds); nrep = len(orig)
    deep_idx = np.arange(nrep)
    dtree = cKDTree(tf(seeds[deep_idx]))
    gy, gx = np.mgrid[0:HS + 1, 0:W0]
    gx = gx.astype(float); gy = gy.astype(float)
    cid = np.zeros((HS + 1, W0), int)
    top = gy < TR - BAND
    P = np.stack([gx[top] + 0.5, gy[top] + 0.5], 1)
    cid[top] = tree.query(tf(P))[1]
    # parte honda (y banda): exactamente periodica
    Yp = TR + np.mod(gy[~top] - TR, PER)
    P = np.stack([gx[~top] + 0.5, Yp + 0.5], 1)
    k = dtree.query(tf(P))[1]
    cid[~top] = deep_idx[k] % nd if False else deep_idx[k]
    # misma faceta para las replicas de la misma semilla (sombreado y contornos coherentes)
    rep = np.arange(len(seeds)); 
    for i in range(min(3 * nd, len(seeds))): rep[i] = i % nd if True else i
    # el indice de faceta = semilla original en la parte honda; las de transicion se desplazan
    origa = np.array(orig)
    cid = np.where(cid < nrep, origa[np.minimum(cid, nrep - 1)], cid)
    gy = gy.astype(int); gx = gx.astype(int)
    ex = np.array([edge_x(R) for R in range(HS + 1)])
    rock = gx < ex[:, None]
    # que el borde tambien sea periodico en la parte honda
    # tono por faceta (gradiente plano, luz desde el centro del pozo = derecha, y algo desde arriba)
    gyp = np.where(gy >= TR - BAND, TR + np.mod(gy - TR, PER), gy)
    cx = seeds[:, 0].copy(); cy = seeds[:, 1].copy()        # centro = la semilla (las hondas: la de la copia TR)
    dyc = gyp - cy[cid]
    deepc = cid < nd
    dyc = np.where(deepc, np.mod(dyc + PER / 2, PER) - PER / 2, dyc)
    M = np.array(meta)
    b0 = M[cid, 0]; lx = 0.10 + 0.07 * M[cid, 1]; ly = -0.06 + 0.07 * M[cid, 2]
    ang = M[cid, 3] * math.pi * 2
    side = (gx - cx[cid]) * np.cos(ang) + dyc * np.sin(ang)
    lit = side > 0
    tone = b0 + np.where(lit, 0.8, -0.7) + (gx - cx[cid]) * lx * 0.5 + dyc * ly * 0.5
    tone += (gx - base) * 0.012                                       # mas luz hacia el borde
    tone = np.clip(np.round(tone), 1, 3).astype(int)                  # 1 sombra 2 medio 3 luz
    # contornos entre facetas (un lado) y bisel claro (el otro)
    NR = HS + 1
    def shift(a, dy, dx, fill):
        b = np.full_like(a, fill)
        ys = slice(max(dy, 0), NR + min(dy, 0)); yd = slice(max(-dy, 0), NR + min(-dy, 0))
        xs = slice(max(dx, 0), W0 + min(dx, 0)); xd = slice(max(-dx, 0), W0 + min(-dx, 0))
        b[yd, xd] = a[ys, xs]
        return b
    below = shift(cid, 1, 0, -1); left = shift(cid, 0, -1, -1); above = shift(cid, -1, 0, -1); right = shift(cid, 0, 1, -1)
    outl = ((below != cid) | (left != cid)) & rock
    bevel = ((above != cid) | (right != cid)) & rock & ~outl
    tone = np.where(bevel, np.minimum(4, tone + 1), tone)
    litb = lit.astype(int)
    ridge = (shift(litb, 0, 1, 0) != litb) & (shift(cid, 0, 1, -1) == cid) & rock
    tone = np.where(ridge & lit, np.minimum(4, tone + 1), tone)
    # borde con el vacio: contorno + luz de borde
    rk_r = shift(rock.astype(int), 0, 1, 0).astype(bool); rk_u = shift(rock.astype(int), -1, 0, 1).astype(bool); rk_d = shift(rock.astype(int), 1, 0, 1).astype(bool)
    rim_out = rock & (~rk_r | ~rk_u | ~rk_d)
    rk_r2 = shift(rim_out.astype(int), 0, 1, 0).astype(bool)
    rim_hi = rock & ~rim_out & (rk_r2 | shift(rim_out.astype(int), -1, 0, 0).astype(bool))
    # grietas largas (escalonadas, con ramas); en la parte honda envuelven
    crack = np.zeros((HS + 1, W0), bool)
    crng = random.Random(seed * 7 + 1)
    def walk(x, y, n, dxp, depth=0):
        for _ in range(n):
            if 0 <= x < W0:
                Y = int(y)
                if Y >= TR: Y = TR + (Y - TR) % PER
                if 0 <= Y < HS:
                    crack[Y, int(x)] = True
                    if Y >= HS - BAND: crack[Y - PER, int(x)] = True
                    if Y == TR: crack[HS, int(x)] = True
            if crng.random() < 0.5: y += 1
            else: x += dxp
            if crng.random() < 0.04: dxp = -dxp
            if depth < 2 and crng.random() < 0.025: walk(x, y, n // 3, -dxp, depth + 1)
    for k in range(120):
        y = crng.uniform(0, HS); j = jag_at(y)
        if crng.random() < 0.35 + 0.6 * j:
            walk(crng.uniform(5, base), y, int(40 + 60 * j), crng.choice([-1, 1]))
    crack &= rock
    # colorear
    img = np.zeros((HS, W0, 4), np.uint8)
    for R in range(HS):
        r = red_at(R)
        pal = {k: lerpc(GREY[k], RED[k], r) for k in GREY}
        ramp = [pal['out'], pal['sh'], pal['mid'], pal['hi'], pal['cr']]
        lav = max(0.0, min(1.0, (r - 0.30) / 0.5))
        far = 1.0 - 0.35 * max(0.0, 1 - 0)                       # (sin uso)
        pr = R if R < TR - BAND else TR + (R - TR) % PER
        for x in range(W0):
            if not rock[R, x]: continue
            if rim_out[R, x] or outl[R, x]: c = ramp[0]
            elif crack[R, x]:
                c = lerpc(ramp[0], LAVA[1], lav)
            elif rim_hi[R, x]: c = ramp[4] if (pr + x) % 3 else ramp[3]
            else:
                t = tone[R, x]
                if x < 14 and t > 1 and (x + R) % 2 == 0: t -= 1       # algo mas oscuro hacia fuera
                c = ramp[t]
            img[R, x, :3] = c; img[R, x, 3] = 255
        # brillo de lava junto a las grietas (solo cuando ya es rojo)
    # halo de lava: pixeles de roca vecinos a grietas, en la parte roja
    glow = (shift(crack.astype(int), 0, 1, 0) | shift(crack.astype(int), 0, -1, 0)).astype(bool) & rock & ~crack & ~outl & ~rim_out
    for R in range(HS):
        lav = max(0.0, min(1.0, (red_at(R) - 0.45) / 0.45))
        if lav <= 0: continue
        xs = np.where(glow[R])[0]
        for x in xs:
            img[R, x, :3] = lerpc(tuple(img[R, x, :3]), LAVA[0], lav * 0.8)
        xs = np.where(crack[R])[0]
        for x in xs:
            if ((R if R < TR - BAND else TR + (R - TR) % PER) * 7 + x * 3) % 5 == 0: img[R, x, :3] = lerpc(tuple(img[R, x, :3]), LAVA[2], lav)
    if mirror: img = img[:, ::-1]
    return img

def far_layer(seed, H=512, Wf=110):
    """Capa lejana (periodica, oscura): siluetas de roca recortadas, parallax."""
    rng = random.Random(seed)
    pts = []
    y = 0; out = True
    while y < H - 8:
        pts.append((y, Wf * (0.55 + (rng.uniform(0.2, 0.42) if out else -rng.uniform(0.05, 0.25)))))
        y += rng.uniform(6, 18); out = not out
    full = [(p[0] - H, p[1]) for p in pts] + pts + [(p[0] + H, p[1]) for p in pts]
    ys = [p[0] for p in full]; xs = [p[1] for p in full]
    img = np.zeros((H, Wf, 4), np.uint8)
    sd = []
    for k in range(int(H * Wf / 260)): sd.append((rng.uniform(0, Wf), rng.uniform(0, H), rng.random()))
    S = np.array([(x, y) for x, y, _ in sd] + [(x, y - H) for x, y, _ in sd] + [(x, y + H) for x, y, _ in sd])
    vals = [v for _, _, v in sd] * 3
    tr = cKDTree(S)
    for Y in range(H):
        e = np.interp(Y, ys, xs)
        for X in range(Wf):
            if X >= e: continue
            _, i = tr.query((X + .5, Y + .5))
            v = vals[i]
            _, i2 = tr.query((X + 1.5, Y + .5)); _, i3 = tr.query((X + .5, Y + 1.5))
            if X >= e - 1 or i2 != i or i3 != i: c = (0x0C, 0x0E, 0x12)
            else: c = (0x1E, 0x22, 0x28) if v < 0.6 else (0x2A, 0x2F, 0x37)
            img[Y, X, :3] = c; img[Y, X, 3] = 255
    return img

def rocks():
    """Pedruscos que caen: 8 tamaños, fila gris y fila roja (con brillo de lava)."""
    cell = 72; sizes = [5, 8, 11, 14, 18, 23, 29, 36, 44, 56, 68]
    sheet = np.zeros((cell * 2, cell * len(sizes), 4), np.uint8)
    for k, sz in enumerate(sizes):
        rng = random.Random(100 + k)
        n = rng.randint(6, 9); ang = sorted(rng.uniform(0, 2 * math.pi) for _ in range(n))
        poly = [(sz / 2 * rng.uniform(0.6, 1.0) * math.cos(a), sz / 2 * rng.uniform(0.6, 1.0) * math.sin(a)) for a in ang]
        nsd = max(1, sz // 10)
        S = np.array([(rng.uniform(-sz / 4, sz / 4), rng.uniform(-sz / 4, sz / 4)) for _ in range(nsd + 1)])
        tb = [rng.uniform(1.2, 2.6) for _ in S]
        from matplotlib.path import Path as MP
        mp = MP(poly)
        for row, pal in ((0, GREY), (1, RED)):
            ramp = [pal['out'], pal['sh'], pal['mid'], pal['hi'], pal['cr']]
            inside = np.zeros((cell, cell), bool); idm = np.zeros((cell, cell), int); tn = np.zeros((cell, cell), int)
            for y in range(cell):
                for x in range(cell):
                    px_, py_ = x - cell / 2 + .5, y - cell / 2 + .5
                    if mp.contains_point((px_, py_)):
                        inside[y, x] = True
                        d = ((S - (px_, py_)) ** 2).sum(1); i = int(d.argmin()); idm[y, x] = i
                        t = tb[i] + (px_ * 0.06 - py_ * 0.07) * 40 / max(sz, 20)
                        tn[y, x] = int(np.clip(round(t), 1, 3))
            for y in range(cell):
                for x in range(cell):
                    if not inside[y, x]: continue
                    nb = [(y + dy, x + dx) for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1))]
                    edge = any(not (0 <= a < cell and 0 <= b < cell and inside[a, b]) for a, b in nb)
                    seam = (y + 1 < cell and inside[y + 1, x] and idm[y + 1, x] != idm[y, x]) or (x > 0 and inside[y, x - 1] and idm[y, x - 1] != idm[y, x])
                    if edge or seam: c = ramp[0]
                    else:
                        t = tn[y, x]
                        up = y > 0 and (not inside[y - 1, x] or idm[y - 1, x] != idm[y, x])
                        rt = x + 1 < cell and (not inside[y, x + 1])
                        if up or rt: t = min(4, t + 1)
                        c = ramp[t]
                        if row == 1 and edge is False and y + 2 < cell and not inside[y + 2, x]: c = lerpc(c, LAVA[1], 0.6)   # brillo de abajo
                    sheet[row * cell + y, k * cell + x, :3] = c; sheet[row * cell + y, k * cell + x, 3] = 255
    return sheet

def back_wall(seed, Wb=256, Hb=256):
    """Pared del fondo de la cueva: roca oscura en facetas, se repite en horizontal y vertical. Fila gris y fila roja."""
    rng = random.Random(seed)
    sd = [(rng.uniform(0, Wb), rng.uniform(0, Hb), rng.uniform(0.6, 2.2), rng.uniform(0, 6.283)) for _ in range(int(Wb * Hb / 330))]
    P = []; meta = []
    for ox in (-Wb, 0, Wb):
        for oy in (-Hb, 0, Hb):
            for k, (x, y, b, a) in enumerate(sd): P.append((x + ox, y + oy)); meta.append(k)
    P = np.array(P); ca, sa = math.cos(-0.5), math.sin(-0.5)
    tf = lambda Q: np.stack([Q[:, 0] * ca + Q[:, 1] * sa, (-Q[:, 0] * sa + Q[:, 1] * ca) * 0.55], 1)
    tr = cKDTree(tf(P))
    gy, gx = np.mgrid[0:Hb, 0:Wb]
    idx = tr.query(tf(np.stack([gx.ravel() + .5, gy.ravel() + .5], 1).astype(float)))[1]
    cid = np.array(meta)[idx].reshape(Hb, Wb)
    sx = np.array([v[0] for v in sd]); sy = np.array([v[1] for v in sd]); sb = np.array([v[2] for v in sd]); sa_ = np.array([v[3] for v in sd])
    dx = np.mod(gx - sx[cid] + Wb / 2, Wb) - Wb / 2; dy = np.mod(gy - sy[cid] + Hb / 2, Hb) - Hb / 2
    lit = dx * np.cos(sa_[cid]) + dy * np.sin(sa_[cid]) > 0
    tone = np.clip(np.round(sb[cid] + np.where(lit, 0.6, -0.6)), 0, 2).astype(int)
    rl = np.roll(cid, -1, 1); dn = np.roll(cid, -1, 0)
    outl = (rl != cid) | (dn != cid)
    ridge = (np.roll(lit, -1, 1) != lit) & (rl == cid) & lit
    out = np.zeros((Hb * 2, Wb, 4), np.uint8)
    pals = [[(0x0E, 0x10, 0x14), (0x1A, 0x1D, 0x23), (0x27, 0x2B, 0x32), (0x36, 0x3B, 0x44)],
            [(0x16, 0x07, 0x07), (0x2A, 0x0E, 0x0C), (0x40, 0x17, 0x12), (0x5A, 0x22, 0x1A)]]
    for row, pal in enumerate(pals):
        img = np.array(pal)[tone]
        img[outl] = (0x06, 0x07, 0x09) if row == 0 else (0x0C, 0x03, 0x03)
        out[row * Hb:(row + 1) * Hb, :, :3] = img; out[row * Hb:(row + 1) * Hb, :, 3] = 255
    return out

if __name__ == '__main__':
    import sys
    out = sys.argv[1]
    Image.fromarray(build(5), 'RGBA').save(out + '/pozo_izq.png', optimize=True)
    Image.fromarray(build(9, mirror=True), 'RGBA').save(out + '/pozo_der.png', optimize=True)
    Image.fromarray(far_layer(3), 'RGBA').save(out + '/pozo_lejos.png', optimize=True)
    Image.fromarray(back_wall(21), 'RGBA').save(out + '/pozo_fondo.png', optimize=True)
    Image.fromarray(rocks(), 'RGBA').save(out + '/pozo_rocas.png', optimize=True)
