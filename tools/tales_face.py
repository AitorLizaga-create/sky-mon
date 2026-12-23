"""Recorta la cara del simbolo de ataque de Tales (version blanca y negra) sin los trozos de alrededor."""
import sys
import numpy as np
from PIL import Image
from scipy import ndimage

im = np.array(Image.open(sys.argv[1]).convert('L')).astype(float)
for name, (y0, y1) in [('cara', (0, 300))]:
    part = im[y0:y1]
    ink = part < 110
    lab, n = ndimage.label(ink)
    h, w = part.shape
    # la cara es la mancha (o el agujero) mas grande cerca del centro
    best, bestsz = 0, 0
    for k in range(1, n + 1):
        ys, xs = np.where(lab == k)
        if xs.min() < 12 or xs.max() > w - 12: continue          # trozos cortados en los bordes
        if len(xs) > bestsz: best, bestsz = k, len(xs)
    face = ndimage.binary_fill_holes(lab == best)
    face = ndimage.binary_dilation(face, iterations=1)
    ys, xs = np.where(face)
    sl = (slice(ys.min(), ys.max() + 1), slice(xs.min(), xs.max() + 1))
    g = part[sl]; a = face[sl]
    rgba = np.dstack([g, g, g, a * 255]).astype(np.uint8)
    out = Image.fromarray(rgba, 'RGBA')
    s = max(out.size)
    sq = Image.new('RGBA', (s, s), (0, 0, 0, 0)); sq.paste(out, ((s - out.width) // 2, (s - out.height) // 2))
    sq.resize((160, 160), Image.LANCZOS).save('app/src/main/assets/tales/%s.png' % name)
    print(name, out.size)

# version "lista": la misma cara invertida (negra con rasgos y borde blancos), como la segunda de la imagen
c = np.array(Image.open('app/src/main/assets/tales/cara.png')).astype(int)
c[..., :3] = 255 - c[..., :3]
Image.fromarray(c.astype(np.uint8), 'RGBA').save('app/src/main/assets/tales/cara_on.png')
