"""Corazones de Hambre (amarillo), Fuerza (rojo) y vacio (gris) a partir del corazon pixel art rojo.
Uso: python3 tools/heart_icons.py corazon.png  -> assets/items/heart_red.png, heart_yellow.png, heart_empty.png"""
import sys, colorsys, numpy as np
from PIL import Image
im = Image.open(sys.argv[1]).convert('RGBA'); a = np.array(im).astype(int)
s = 21.94                                                    # tamano de pixel medido en la imagen
op = a[..., 3] > 128
ys, xs = np.where(op)
x0, y0 = xs.min(), ys.min()
nw, nh = round((xs.max() + 1 - x0) / s), round((ys.max() + 1 - y0) / s)
out = np.zeros((nh, nw, 4), np.uint8)
for j in range(nh):
    for i in range(nw):
        cx, cy = int(x0 + (i + 0.5) * s), int(y0 + (j + 0.5) * s)
        if op[cy, cx]: out[j, i] = a[cy, cx]
def recolor(img, hue=None, sat=1.0, gray=False, dark=1.0):
    o = img.copy()
    for j in range(o.shape[0]):
        for i in range(o.shape[1]):
            if o[j, i, 3] == 0: continue
            r, g, b = o[j, i, :3] / 255
            h, l, sa = colorsys.rgb_to_hls(r, g, b)
            if gray: sa = 0.12; h = 0.62; l = 0.18 + l * 0.35
            elif hue is not None:
                h = hue + (h - (0 if h < 0.5 else 1)) * 0.6   # mantiene el desplazamiento de tono de las luces y sombras
                l = min(1, l * dark + 0.06); sa = min(1, sa * sat)
            r, g, b = colorsys.hls_to_rgb(h % 1, l, sa)
            o[j, i, :3] = (int(r * 255), int(g * 255), int(b * 255))
    return o
d = 'app/src/main/assets/items/'
Image.fromarray(out).save(d + 'heart_red.png')
Image.fromarray(recolor(out, hue=0.135, sat=1.0, dark=1.15)).save(d + 'heart_yellow.png')
Image.fromarray(recolor(out, gray=True)).save(d + 'heart_empty.png')
print(out.shape)
