"""Recorta la hoja de huevos nueva (fondo morado liso) en assets/items/egg_NN.png a resolucion nativa
y reparte cada huevo a un bebe (id 0-13) por parecido de color con el huevo antiguo de ese bebe,
3 huevos por bebe (los que sobran, uno mas). Uso: python3 tools/cut_eggs.py hoja.png carpeta_huevos_antiguos"""
import sys, json, numpy as np
from PIL import Image
from scipy import ndimage
from scipy.optimize import linear_sum_assignment

sheet, olddir = sys.argv[1], sys.argv[2]
a = np.array(Image.open(sheet).convert('RGBA'))
bg = a[0, 0, :3].astype(int)
m = np.abs(a[..., :3].astype(int) - bg).sum(-1) > 30
lab, n = ndimage.label(m)
eggs = []
for i, s in enumerate(ndimage.find_objects(lab)):
    mask = ndimage.binary_fill_holes(lab[s] == i + 1)
    if mask.sum() < 40: continue
    cut = a[s].copy(); cut[..., 3] = np.where(mask, 255, 0)
    eggs.append((s[0].start, s[1].start, cut))
eggs.sort(key=lambda e: (round(e[0] / 16), e[1]))          # por filas, de izquierda a derecha

def hist(rgba):
    px = rgba[rgba[..., 3] > 0][:, :3].astype(float)
    px = px[px.sum(1) > 120]                                   # sin el contorno oscuro
    h = np.histogramdd(px // 64, bins=(4, 4, 4), range=((0, 4),) * 3)[0].ravel()
    return h / max(1, h.sum())

old = [hist(np.array(Image.open(f'{olddir}/egg_{b:02d}.png').convert('RGBA'))) for b in range(14)]
new = [hist(e[2]) for e in eggs]
per = -(-len(eggs) // 14)
# el 4o hueco de cada bebe sale mas caro: asi quedan repartidos 3 por bebe y solo los sobrantes repiten
cost = np.array([[np.abs(nh - old[b]).sum() + (5 if k == per - 1 else 0) for b in range(14) for k in range(per)] for nh in new])
r, c = linear_sum_assignment(cost)
baby = [0] * len(eggs)
for i, j in zip(r, c): baby[i] = int(j // per)
out = 'app/src/main/assets/items'
for k, e in enumerate(eggs):
    Image.fromarray(e[2]).save(f'{out}/egg_{k:02d}.png')
d = json.load(open('app/src/main/assets/data.json'))
d['eggs'] = baby                                               # eggs[k] = bebe que sale del huevo k
json.dump(d, open('app/src/main/assets/data.json', 'w'), ensure_ascii=False)
print(len(eggs), 'huevos', baby)
