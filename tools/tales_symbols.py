"""Recorta los 8 emblemas neon y el simbolo de ataque para Tales, quitando el fondo pero dejando el brillo."""
import sys
import numpy as np
from PIL import Image
from scipy import ndimage

crests, boom = sys.argv[1], sys.argv[2]
out = 'app/src/main/assets/tales/'
im = np.array(Image.open(crests).convert('RGB')).astype(float)
lum = im.max(2)
sym = ndimage.binary_dilation(lum - np.percentile(lum, 40) > 60, iterations=14)
# fondo: se rellenan los huecos de los simbolos con un desenfoque normalizado del resto
w = (~sym).astype(float)
bg = np.dstack([ndimage.gaussian_filter(im[..., k] * w, 25) / np.maximum(ndimage.gaussian_filter(w, 25), 1e-3) for k in range(3)])
d = np.clip(im - bg - 3, 0, 255)
a = np.clip(d.max(2) / 200.0, 0, 1)
rgb = np.clip(d / np.maximum(a, 1e-3)[..., None], 0, 255)
lab, n = ndimage.label(sym)
boxes = ndimage.find_objects(lab)
# orden de deteccion -> nombre (Valor, Amistad, Sinceridad, Amor, Fiabilidad, Conocimiento, Esperanza, Luz)
names = ['valor', 'amistad', 'sinceridad', 'amor', 'fiabilidad', 'conocimiento', 'esperanza', 'luz']
for li, ((sy, sx), name) in enumerate(zip(boxes, names), 1):
    cy, cx = (sy.start + sy.stop) // 2, (sx.start + sx.stop) // 2
    half = max(sy.stop - sy.start, sx.stop - sx.start) // 2 + 4
    y0, y1, x0, x1 = max(0, cy - half), min(im.shape[0], cy + half), max(0, cx - half), min(im.shape[1], cx + half)
    own = ndimage.binary_dilation(lab == li, iterations=6)[y0:y1, x0:x1]      # solo este emblema (sin el brillo de los vecinos)
    crop = np.dstack([rgb[y0:y1, x0:x1], a[y0:y1, x0:x1] * 255 * own]).astype(np.uint8)
    sq = Image.new('RGBA', (2 * half, 2 * half), (0, 0, 0, 0))
    sq.paste(Image.fromarray(crop, 'RGBA'), (x0 - (cx - half), y0 - (cy - half)))
    sq.resize((160, 160), Image.LANCZOS).save(out + name + '.png')
    print(name, sq.size)
Image.open(boom).convert('RGB').resize((160, 160), Image.LANCZOS).save(out + 'ataque.png')
