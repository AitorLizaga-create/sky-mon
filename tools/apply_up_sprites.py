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
        small(frames['faint'][-1].crop(box)).save(os.path.join(out, 'sleep_0.png'), optimize=True)
        entry['sleep'] = [1000]
    entry['src'] = 'up'
    index[sid] = entry
json.dump(index, open(os.path.join(SPR, 'index.json'), 'w'), separators=(',', ':'))
print('ok', len(MAP))
