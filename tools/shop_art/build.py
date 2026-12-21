"""Cosmeticos de la tienda en pixel art (a la resolucion de los sprites de Digimon Up). Regenera assets/shop/*.png.
Necesita la skill pixel-art-studio (pixelstudio.py) en ~/.claude/skills/pixel-art-studio/scripts."""
import os, sys
sys.path.insert(0, os.path.expanduser("~/.claude/skills/pixel-art-studio/scripts"))
from pixelstudio import Sprite, ramp, mix
from PIL import Image
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "app", "src", "main", "assets", "shop")
os.makedirs(OUT, exist_ok=True)
INK = "#1b1424"
ART = {}

def done(name, s, outline=True):
    if outline: s.outline(INK)
    ART[name] = s

def R(base, n=5, hs=24): return ramp(base, n, hue_shift=hs)

# ------------------------------------------------------------------ accesorios
red, yel, wht, blu, grn, pnk, pur, gry, brn = R("#e2483f"), R("#f2c23a"), R("#e8eef6", 5, 10), R("#3f7fe0"), R("#46b04c"), R("#ff7ab6"), R("#8e5bd8"), R("#8f98aa", 5, 10), R("#9a5b2e")

s = Sprite(22, 28)                               # gorro de fiesta con rayas y pompon
s.polygon([(11, 4), (2, 25), (20, 25)], red[2])
for i, y in enumerate(range(9, 25, 5)): s.line(4, y + 3, 18, y - 2, yel[2], only=red[2]); s.line(4, y + 4, 18, y - 1, yel[3], only=red[2])
s.polygon([(11, 4), (14, 25), (20, 25)], red[1], only="opaque")
s.rect(1, 24, 21, 27, wht[2]); s.rect(1, 24, 21, 24, wht[4]); s.rect(1, 27, 21, 27, wht[1])
s.circle(11, 3, 3, wht[3], fill=True); s.px(10, 2, wht[4])
done("party", s)

s = Sprite(32, 26)                               # gorro navideño caido con borla
s.polygon([(4, 18), (10, 4), (20, 2), (27, 8), (29, 18)], red[2])
s.polygon([(20, 2), (27, 8), (29, 18), (22, 18)], red[1], only="opaque")
s.polygon([(10, 4), (20, 2), (15, 9)], red[3], only="opaque")
s.polygon([(20, 2), (3, 10), (6, 14)], red[2]); s.line(4, 11, 19, 3, red[3])
s.circle(3, 12, 3, wht[3], fill=True); s.px(2, 11, wht[4])
s.rect(2, 18, 30, 23, wht[3]); s.rect(2, 18, 30, 18, wht[4]); s.rect(2, 23, 30, 23, wht[1])
for x in range(4, 30, 4): s.px(x, 20, wht[2]); s.px(x + 2, 21, wht[2])
done("santa", s)

s = Sprite(28, 18)                               # corona con joyas
s.polygon([(1, 16), (1, 4), (7, 10), (14, 2), (21, 10), (27, 4), (27, 16)], yel[2])
s.rect(1, 12, 27, 16, yel[1])
s.line(1, 12, 27, 12, yel[3]); s.line(2, 5, 6, 9, yel[4]); s.line(13, 3, 9, 7, yel[4])
for (cx, col) in [(5, red), (14, blu), (23, grn)]:
    s.rect(cx - 1, 13, cx + 1, 15, col[2]); s.px(cx - 1, 13, col[4])
for x in (1, 14, 27): s.circle(x, 2 if x == 14 else 3, 1, wht[3], fill=True)
done("crown", s)

def glasses(name, lens, shape):
    s = Sprite(32, 11)
    for x0 in (1, 17):
        if shape == "round": s.ellipse(x0, 1, x0 + 12, 10, lens[1])
        elif shape == "villain": s.polygon([(x0, 2), (x0 + 13, 1), (x0 + 11, 9), (x0 + 2, 8)], lens[1])
        else: s.rect(x0, 1, x0 + 12, 8, lens[1])
        s.line(x0 + 2, 3, x0 + 5, 3, wht[4], only=lens[1]); s.line(x0 + 2, 4, x0 + 3, 4, wht[3], only=lens[1])
        s.line(x0 + 4, 6, x0 + 9, 6, lens[2], only=lens[1])
    s.rect(14, 3, 17, 4, gry[1])
    done(name, s)
glasses("shades", R("#262833", 5, 10), "square")
glasses("shades2", R("#3a2a55"), "round")
glasses("shades3", R("#55121a"), "villain")

s = Sprite(24, 14)                               # pajarita
s.polygon([(1, 1), (11, 5), (11, 9), (1, 13)], red[2]); s.polygon([(23, 1), (13, 5), (13, 9), (23, 13)], red[2])
s.polygon([(1, 1), (11, 5), (6, 6)], red[3], only="opaque"); s.polygon([(23, 13), (13, 9), (18, 8)], red[1], only="opaque")
s.rect(10, 4, 14, 10, red[1]); s.rect(11, 5, 13, 6, red[3])
for (x, y) in [(4, 5), (6, 9), (19, 5), (17, 9)]: s.px(x, y, wht[3])
done("bow", s)

s = Sprite(32, 15)                               # gorra con visera
s.ellipse(3, 1, 23, 16, blu[2]); s.rect(0, 10, 31, 16, None)
s.ellipse(5, 2, 14, 8, blu[3], only=blu[2]); s.rect(13, 1, 14, 9, blu[1], only=blu[2])
s.polygon([(16, 9), (31, 10), (30, 13), (16, 13)], blu[1]); s.line(17, 10, 30, 11, blu[3])
s.rect(2, 10, 24, 12, blu[1]); s.circle(13, 1, 1, wht[3], fill=True)
s.rect(8, 4, 11, 7, wht[3], only=blu[3])
done("cap", s)

s = Sprite(26, 26)                               # sombrero de copa
blk = R("#2c2c3a", 5, 10)
s.rect(5, 1, 20, 20, blk[1]); s.rect(6, 1, 9, 19, blk[2]); s.rect(7, 2, 7, 18, blk[3])
s.rect(5, 14, 20, 17, red[2]); s.line(5, 14, 20, 14, red[3])
s.ellipse(0, 18, 25, 24, blk[1]); s.line(2, 20, 23, 20, blk[2])
done("tophat", s)

s = Sprite(16, 18)                               # flor
for (cx, cy) in [(8, 3), (3, 7), (13, 7), (5, 12), (11, 12)]: s.circle(cx, cy, 3, pnk[2], fill=True); s.px(cx - 1, cy - 1, pnk[3])
s.circle(8, 8, 2, yel[2], fill=True); s.px(7, 7, yel[4])
s.line(8, 12, 8, 17, grn[1]); s.ellipse(9, 13, 14, 16, grn[2])
done("flower", s)

s = Sprite(34, 22)                               # bufanda de rayas
s.ellipse(0, 0, 33, 10, red[2]); s.rect(3, 3, 30, 5, None)
s.rect(22, 6, 29, 21, red[2])
for y in (8, 13, 18): s.rect(22, y, 29, y + 1, wht[3])
for x in range(4, 30, 6): s.rect(x, 7, x + 1, 9, wht[3], only=red[2])
s.line(23, 7, 23, 20, red[3], only=red[2]); s.rect(22, 21, 29, 21, red[1])
for x in range(22, 30, 2): s.px(x, 21, None)
done("scarf", s)

s = Sprite(30, 10)                               # aureola (anillo)
s.ellipse(0, 0, 29, 9, yel[2], fill=False); s.ellipse(1, 1, 28, 8, yel[3], fill=False)
s.line(6, 1, 13, 1, wht[4]); s.line(18, 8, 24, 8, yel[1])
done("halo", s)

s = Sprite(34, 16)                               # cuernos de diablillo
for flip in (False, True):
    pts = [(1, 0), (3, 4), (8, 11), (13, 15), (14, 11), (9, 7), (4, 3)]
    if flip: pts = [(33 - x, y) for x, y in pts]
    s.polygon(pts, red[2])
    a, b = ((4, 3), (11, 12)) if not flip else ((29, 3), (22, 12))
    s.line(a[0], a[1], b[0], b[1], red[3])
done("horns", s)

# ------------------------------------------------------------------ muebles (pixeles del fondo)
s = Sprite(24, 36)                               # planta en maceta
s.ellipse(2, 2, 21, 22, grn[2]); s.ellipse(6, 0, 18, 12, grn[3], only=grn[2]); s.ellipse(9, 2, 14, 6, grn[4], only=grn[3])
s.ellipse(2, 12, 11, 22, grn[1], only=grn[2])
for (x, y) in [(5, 8), (16, 14), (10, 18), (18, 6)]: s.px(x, y, grn[4])
s.polygon([(5, 22), (18, 22), (16, 35), (7, 35)], brn[2]); s.rect(4, 21, 19, 24, brn[3]); s.line(13, 25, 14, 34, brn[1])
done("plant", s)

s = Sprite(18, 42)                               # lampara de pie
s.polygon([(3, 13), (6, 1), (12, 1), (15, 13)], yel[3]); s.polygon([(12, 1), (15, 13), (11, 13)], yel[2], only="opaque")
s.line(5, 4, 4, 11, wht[4])
s.rect(8, 14, 9, 38, gry[1]); s.px(8, 14, gry[3])
s.ellipse(3, 37, 14, 41, gry[2])
done("lamp", s)

s = Sprite(58, 30)                               # cama
s.rect(1, 2, 6, 29, brn[2]); s.rect(1, 2, 6, 3, brn[3]); s.rect(52, 12, 57, 29, brn[2])
s.rect(6, 15, 52, 24, wht[2]); s.rect(6, 15, 52, 15, wht[4])
s.rect(18, 12, 52, 22, blu[2]); s.rect(18, 12, 52, 13, blu[3]); s.rect(18, 21, 52, 22, blu[1])
for x in range(22, 52, 8): s.rect(x, 15, x + 3, 18, blu[3], only=blu[2])
s.ellipse(7, 8, 19, 15, wht[3]); s.line(9, 9, 15, 9, wht[4])
s.rect(6, 24, 52, 27, brn[1])
done("bed", s)

s = Sprite(56, 12)                               # alfombra
s.ellipse(0, 0, 55, 11, pur[2]); s.ellipse(5, 2, 50, 9, pur[3]); s.ellipse(12, 4, 43, 7, yel[2])
for x in range(8, 50, 7): s.px(x, 5, pur[4])
done("rug", s)

s = Sprite(15, 15)                               # pelota
s.circle(7, 7, 6, red[2], fill=True); s.polygon([(1, 7), (7, 1), (7, 13)], wht[3], only=red[2])
s.circle(5, 5, 1, wht[4], fill=True); s.line(3, 11, 11, 11, red[1], only=red[2])
done("ball", s)

s = Sprite(32, 24)                               # cofre del tesoro
s.ellipse(1, 1, 30, 16, brn[2]); s.rect(1, 9, 30, 23, brn[2]); s.rect(1, 1, 30, 8, brn[3], only=brn[2])
s.rect(1, 9, 30, 10, brn[1]); s.rect(1, 22, 30, 23, brn[1])
for x in (5, 25): s.rect(x, 2, x + 1, 23, yel[2], only="opaque")
s.rect(13, 8, 18, 14, yel[2]); s.rect(15, 10, 16, 12, INK); s.px(13, 8, yel[4])
done("chest", s)

s = Sprite(34, 32)                               # tele retro
s.rect(1, 1, 32, 25, gry[1]); s.rect(2, 2, 31, 3, gry[3])
s.rect(4, 4, 25, 22, R("#2a7bd6")[1]); s.rect(5, 5, 24, 21, R("#2a7bd6")[2])
s.line(6, 6, 12, 6, wht[4]); s.line(6, 7, 9, 7, wht[3])
s.circle(29, 8, 1, red[2], fill=True); s.circle(29, 13, 1, gry[3], fill=True); s.rect(27, 17, 30, 21, gry[2])

s.rect(6, 26, 8, 31, gry[2]); s.rect(25, 26, 27, 31, gry[2])
done("tv", s)

s = Sprite(26, 14)                               # cojin
s.ellipse(0, 1, 25, 13, pnk[2]); s.ellipse(3, 2, 15, 7, pnk[3], only=pnk[2]); s.ellipse(14, 8, 24, 12, pnk[1], only=pnk[2])
s.px(12, 7, pnk[1]); s.px(13, 7, pnk[1])
done("cushion", s)

s = Sprite(38, 44)                               # estanteria con libros
s.rect(0, 0, 37, 43, brn[1]); s.rect(2, 2, 35, 41, brn[0] if len(brn) > 0 else brn[1])
cols = [red, blu, grn, yel, pur, pnk]
for shelf, y0 in enumerate((3, 16, 29)):
    x = 3
    for k in range(8):
        col = cols[(k + shelf * 2) % len(cols)]; bw = 3 + (k + shelf) % 2; bh = 10 - (k * 3 + shelf) % 3
        if x + bw > 35: break
        s.rect(x, y0 + 12 - bh, x + bw - 1, y0 + 11, col[2]); s.line(x, y0 + 12 - bh, x, y0 + 11, col[3])
        x += bw + (1 if k % 3 == 2 else 0)
    s.rect(1, y0 + 12, 36, y0 + 13, brn[3])
done("shelf", s)

s = Sprite(22, 30)                               # trofeo
s.ellipse(3, 0, 18, 16, yel[2]); s.rect(3, 0, 18, 7, yel[2]); s.ellipse(6, 0, 11, 12, yel[4], only=yel[2])
s.ellipse(0, 2, 6, 10, yel[2]); s.ellipse(2, 4, 4, 8, None); s.ellipse(15, 2, 21, 10, yel[2]); s.ellipse(17, 4, 19, 8, None)
s.rect(9, 16, 12, 21, yel[1]); s.rect(5, 21, 16, 23, yel[2]); s.rect(3, 24, 18, 29, brn[2]); s.rect(6, 25, 15, 27, yel[3])
done("trophy", s)

for name, s in ART.items():
    s.save_png(os.path.join(OUT, name + ".png"), scale=1)
# hoja de vista previa
ims = [Image.open(os.path.join(OUT, n + ".png")) for n in ART]
Z = 5; W = sum(i.width * Z + 12 for i in ims[:11]); H = max(i.height for i in ims) * Z * 2 + 30
sheet = Image.new("RGBA", (max(W, sum(i.width * Z + 12 for i in ims[11:])), H), (30, 42, 68, 255))
x = y = 6
for k, im in enumerate(ims):
    if k == 11: x = 6; y = max(i.height for i in ims[:11]) * Z + 18
    sheet.alpha_composite(im.resize((im.width * Z, im.height * Z), Image.NEAREST), (x, y)); x += im.width * Z + 12
sheet.save("/tmp/shop_preview.png")
print("ok", len(ART))
