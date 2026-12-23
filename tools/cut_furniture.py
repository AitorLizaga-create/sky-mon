"""Recorta los 100 muebles de la hoja (10x10, pixel art ampliado x2) a app/src/main/assets/shop/dNN.png a su tamano real."""
import sys
import numpy as np
from PIL import Image
from scipy import ndimage

im = np.array(Image.open(sys.argv[1]).convert('RGB')).astype(int)
out = sys.argv[2]
CW = (im.shape[1] - 8) / 10
for r in range(10):
    y0, y1 = 4 + 104 * r, 4 + 104 * r + 102
    for c in range(10):
        x0, x1 = int(round(4 + c * CW)) + 1, int(round(4 + (c + 1) * CW)) - 1
        cell = im[y0:y1, x0:x1]
        # fondo: lo parecido al color de la esquina y conectado con el borde de la celda
        bg = np.median(np.concatenate([cell[0], cell[-1], cell[:, 0], cell[:, -1]]), axis=0)
        near = np.abs(cell - bg).sum(2) < 24
        lab, _ = ndimage.label(near)
        edge = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))) - {0}
        back = np.isin(lab, list(edge))
        obj = ~back
        obj = ndimage.binary_opening(obj, iterations=1) | (obj & ndimage.binary_dilation(ndimage.binary_opening(obj, iterations=1), iterations=2))
        ys, xs = np.where(obj)
        if len(xs) == 0: print('vacia', r, c); continue
        a, b, cc, d = ys.min(), ys.max() + 1, xs.min(), xs.max() + 1
        crop = cell[a:b, cc:d]; m = obj[a:b, cc:d]
        # pixel x2: elige el desfase (0/1) que mejor encaja con bloques de 2x2
        best = None
        for oy in (0, 1):
            for ox in (0, 1):
                s = crop[oy:, ox:]
                hh, ww = s.shape[0] // 2 * 2, s.shape[1] // 2 * 2
                s = s[:hh, :ww]
                err = np.abs(s[0::2, 0::2] - s[1::2, 1::2]).sum()
                if best is None or err < best[0]: best = (err, oy, ox)
        _, oy, ox = best
        small = crop[oy::2, ox::2]; ms = m[oy::2, ox::2]
        rgba = np.dstack([small, ms * 255]).astype(np.uint8)
        Image.fromarray(rgba, 'RGBA').save('%s/d%d%d.png' % (out, r, c))
print('ok')
