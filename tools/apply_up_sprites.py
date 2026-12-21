"""Pone los sprites del pack "Digimon Up" (carpeta baked/) en assets/sprites/<id>/ para los Digimon que tienen equivalente.
Uso: python3 tools/apply_up_sprites.py <carpeta digimon-up-sprites-main>   (despues de make_assets.py)
Animaciones: idle, walk (walking), attack, faint; sleep = ultimo fotograma de faint (tumbado). eat y win usan idle.
Todos los fotogramas de un Digimon se recortan a la misma caja para que no se muevan entre si."""
import os, sys, json, glob, shutil
from PIL import Image
import numpy as np
HERE = os.path.dirname(os.path.abspath(__file__))
SPR = os.path.join(HERE, '..', 'app', 'src', 'main', 'assets', 'sprites')
UP = os.path.join(sys.argv[1], 'baked')
MAP = json.load(open(os.path.join(HERE, 'up_sprites_map.json')))
ANIMS = [('idle', 'idle'), ('walking', 'walk'), ('attack', 'attack'), ('faint', 'faint')]
FRAME_MS = 62
STEP = 1          # 2 = un fotograma de cada dos (mitad de peso, 8 fps)

def small(im):
    # paleta de 256 colores con transparencia: mismo aspecto, mucho menos peso
    return im.quantize(colors=256, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE)

def sleep_frames(faint, box):
    """Dormir como en los sprites del vpet: tumbado y respirando (4 fotogramas de 600 ms).
    Se toma la pose tumbada de la caida (el ultimo fotograma en que aun se le ve entero, antes de desvanecerse)
    y se "respira" subiendo 1-2 pixeles la parte de arriba del cuerpo."""
    crops = [im.crop(box) for im in faint]
    def info(im):
        m = im.getchannel('A').point(lambda v: 255 if v >= 160 else 0)
        b = m.getbbox()
        return (m.histogram()[255], b)
    inf = [info(im) for im in crops]
    top = max(n for n, _ in inf)
    # la pose mas "tumbada" (mas ancha que alta) entre las que aun se ven casi enteras
    ok = [i for i, (n, b) in enumerate(inf) if b and n >= top * 0.6]
    base = crops[min(ok, key=lambda i: ((inf[i][1][3] - inf[i][1][1]) / max(1, inf[i][1][2] - inf[i][1][0]), -i))]
    bb = base.getchannel('A').point(lambda v: 255 if v >= 160 else 0).getbbox() or (0, 0, base.width, base.height)
    body_h = bb[3] - bb[1]
    cut = bb[1] + int(body_h * 0.45)                  # de aqui hacia arriba es lo que se hincha al respirar
    offs = [0, 1, 2, 1] if body_h >= 40 else [0, 1, 1, 0]
    res = []
    for o in offs:
        im = base.copy()
        if o:
            upper = base.crop((0, 0, base.width, cut))
            im.paste((0, 0, 0, 0), (0, 0, base.width, cut))
            im.alpha_composite(upper, (0, -o))
            # rellena el hueco que deja al subir repitiendo la fila del corte
            row = base.crop((0, cut - 1, base.width, cut))
            for k in range(o): im.alpha_composite(row, (0, cut - 1 - k))
        res.append(im)
    return res

index = json.load(open(os.path.join(SPR, 'index.json')))
for sid, folder in MAP.items():
    frames = {}
    for src, dst in ANIMS:
        fs = sorted(glob.glob(os.path.join(UP, folder, src, 'f_*.png')))
        if fs: frames[dst] = [Image.open(f).convert('RGBA') for f in fs[::STEP]]
    if 'idle' not in frames: continue
    # caja comun de todos los fotogramas (+1 px)
    box = None
    for ims in frames.values():
        for im in ims:
            b = im.getbbox()
            if b: box = b if box is None else (min(box[0], b[0]), min(box[1], b[1]), max(box[2], b[2]), max(box[3], b[3]))
    W, H = frames['idle'][0].size
    box = (max(0, box[0] - 1), max(0, box[1] - 1), min(W, box[2] + 1), min(H, box[3] + 1))
    out = os.path.join(SPR, sid)
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    entry = {}
    for anim, ims in frames.items():
        for k, im in enumerate(ims):
            small(im.crop(box)).save(os.path.join(out, f'{anim}_{k}.png'), optimize=True)
        entry[anim] = [FRAME_MS * STEP] * len(ims)
    if 'faint' in frames:
        for k, im in enumerate(sleep_frames(frames['faint'], box)):
            small(im).save(os.path.join(out, f'sleep_{k}.png'), optimize=True)
        entry['sleep'] = [600, 600, 600, 600]
    entry['src'] = 'up'
    index[sid] = entry
json.dump(index, open(os.path.join(SPR, 'index.json'), 'w'), separators=(',', ':'))
print('ok', len(MAP))
