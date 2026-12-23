"""Recorta las dos explosiones (humo y fogonazo, 16 fotogramas cada una) en tiras de 16x128 px con fondo transparente."""
import sys
import numpy as np
from PIL import Image

im = np.array(Image.open(sys.argv[1]).convert('RGB')).astype(int)
H, W, _ = im.shape
bg = im[:, 1].astype(float)                                 # el fondo es un degradado que solo cambia por filas (el borde siempre esta vacio)
diff = np.abs(im - bg[:, None, :]).sum(2)
alpha = (diff > 30).astype(np.uint8) * 255
rgba = np.dstack([im.astype(np.uint8), alpha])
fw, fh = W / 8, H / 4
for name, x0 in [('exp_humo', 0), ('exp_fogonazo', 4)]:
    strip = Image.new('RGBA', (16 * 128, 128), (0, 0, 0, 0))
    for i in range(16):
        r, c = divmod(i, 4)
        L, T = int(round((x0 + c) * fw)), int(round(r * fh))
        fr = Image.fromarray(rgba[T:T + 128, L:L + 128], 'RGBA')
        strip.paste(fr, (i * 128, 0))
    strip.save('app/src/main/assets/tales/%s.png' % name)
    print(name)
