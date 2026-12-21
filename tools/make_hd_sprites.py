"""Genera assets/sprites_hd/ (4x mas pixeles) a partir de assets/sprites/ con hd_upscale.smart_up.
Uso: python3 tools/make_hd_sprites.py   (necesita Pillow, numpy y opencv)"""
import os, glob, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hd_upscale import smart_up
from PIL import Image
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'assets')
SRC, DST = os.path.join(ROOT, 'sprites'), os.path.join(ROOT, 'sprites_hd')
for f in glob.glob(os.path.join(SRC, '*', '*.png')):
    out = os.path.join(DST, os.path.relpath(f, SRC))
    os.makedirs(os.path.dirname(out), exist_ok=True)
    smart_up(Image.open(f).convert('RGBA'), 4, 0.5, 0.2).save(out, compress_level=9)
