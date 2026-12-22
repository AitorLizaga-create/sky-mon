"""Recorta las 5 caras de estado (feliz, normal, triste, mareado, enfadado) y quita el fondo."""
import sys
import numpy as np
from PIL import Image
from scipy import ndimage

src = np.array(Image.open(sys.argv[1]).convert('RGB')).astype(int)
bg = src[0, 0]
out = 'app/src/main/assets/items/status_%d.png'
for i, (x0, x1) in enumerate([(5, 36), (42, 73), (79, 110), (116, 147), (153, 184)]):
    crop = src[5:35, x0:x1 + 1]
    isbg = np.abs(crop - bg).sum(2) < 12
    lab, _ = ndimage.label(isbg)
    edge = set(lab[0]) | set(lab[-1]) | set(lab[:, 0]) | set(lab[:, -1])
    outside = np.isin(lab, [e for e in edge if e])
    rgba = np.dstack([crop, np.where(outside, 0, 255)]).astype(np.uint8)
    im = Image.fromarray(rgba, 'RGBA')
    im = im.crop(im.getbbox())
    im.save(out % i)
    print(i, im.size)
