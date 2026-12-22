"""Convierte la hoja de la fuente pixel (celdas de 30x48 px, cada pixel de la fuente = 3x3, blanco sobre fondo a cuadros)
en: una fuente TTF (app/src/main/res/font/skymon_pixel.ttf y web/skymon_pixel.ttf) y la tabla de PixelFont.java
para los bocadillos. Uso: python3 tools/font/build_font.py hoja.png"""
import sys, numpy as np
from PIL import Image
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

ROWS = [
    "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
    "abcdefghijklmnopqrstuvwxyz",
    "0123456789*+=-\u2013\u2014<>_#&@%^~$",
    ".,!\u00a1?\u00bf:;`'\"\u2018\u2019\u201c\u201d\u00ab\u00bb|/\\()[]{}",
    "\u00c0\u00c1\u00c2\u00c3\u00c4\u00c5\u00c6\u00c7\u00c8\u00c9\u00ca\u00cb\u00cc\u00cd\u00ce\u00cf\u00d1\u00d2\u00d3\u00d4\u00d5\u00d6\u00d9\u00da\u00db\u00dc",
    "\u00e0\u00e1\u00e2\u00e3\u00e4\u00e5\u00e6\u00e7\u00e8\u00e9\u00ea\u00eb\u00ec\u00ed\u00ee\u00ef\u00f1\u00f2\u00f3\u00f4\u00f5\u00f6\u00f9\u00fa\u00fb\u00fc",
    "\u0178\u00ff\u1e9e\u00df\u0152\u0153\u201a\u201e\u00b0\u00a9\u00ae\u2122\u00a2\u20ac\u00a3\u00a5\u2022\u2026\u2039\u203a",  # + caja = .notdef
]
CW, CH, BASE = 10, 16, 14          # celda en pixels de fuente; la linea base esta bajo la fila 13
U = 64                             # unidades por pixel
a = np.array(Image.open(sys.argv[1]).convert('RGB')).astype(int)
on = (a == 255).all(-1)[1::3, 1::3]

glyphs = {}                        # char -> (filas 16xW bool recortadas en horizontal)
def cell(r, c): return on[r * CH:(r + 1) * CH, c * CW:(c + 1) * CW]
for r, chars in enumerate(ROWS):
    for c, ch in enumerate(chars):
        g = cell(r, c); cols = np.where(g.any(0))[0]
        glyphs[ch] = g[:, cols.min():cols.max() + 1]
g = cell(6, len(ROWS[6])); cols = np.where(g.any(0))[0]
notdef = g[:, cols.min():cols.max() + 1]
SPACE = 4
EM = float(sys.argv[2]) if len(sys.argv) > 2 else 11     # pixels de fuente por em: menos = letra mas grande
BOLD = (sys.argv[3] if len(sys.argv) > 3 else '1') == '1'
OUT = sys.argv[4] if len(sys.argv) > 4 else None

# signos que la hoja no trae y la app usa: dibujados a mano con el mismo grosor (fila_superior, filas)
EXTRA = {
    '\u00d7': (7, ["#...#", ".#.#.", "..#..", ".#.#.", "#...#"]),                                   # x de "x3"
    '\u2192': (7, ["....#..", ".....#.", "#######", ".....#.", "....#.."]),                           # flecha derecha
    '\u2190': (7, ["..#....", ".#.....", "#######", ".#.....", "..#...."]),                           # flecha izquierda
    '\u2764': (7, [".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."]),                 # corazon
    '\u266a': (4, ["..###", "..#.#", "..#..", "..#..", "..#..", ".##..", "###..", ".#..."]),             # nota
}
for ch, (top, rows) in EXTRA.items():
    g = np.zeros((CH, len(rows[0])), bool)
    for i, row in enumerate(rows): g[top + i] = [c == '#' for c in row]
    glyphs[ch] = g
dot = glyphs['.']; ys = np.where(dot.any(1))[0]
mid = np.zeros_like(dot); mid[ys - 4] = dot[ys]; glyphs['\u00b7'] = mid                         # punto medio

# ---------- negrita pixel: cada pixel se ensancha uno a la derecha, salvo si cerraria un hueco de 1 pixel
def embolden(g):
    g = np.pad(g, ((0, 0), (0, 1)))
    out = g.copy()
    for y in range(g.shape[0]):
        for x in range(g.shape[1] - 1):
            if g[y, x] and not g[y, x + 1] and (x + 2 >= g.shape[1] or not g[y, x + 2]):
                out[y, x + 1] = True
    return out
if BOLD:
    for ch in list(glyphs): glyphs[ch] = embolden(glyphs[ch])
    notdef = embolden(notdef); SPACE += 1

# ---------- TTF
def rects(g):
    """rectangulos sin solapar (tramos horizontales unidos hacia abajo)"""
    out, used = [], np.zeros_like(g)
    for y in range(g.shape[0]):
        x = 0
        while x < g.shape[1]:
            if g[y, x] and not used[y, x]:
                x1 = x
                while x1 < g.shape[1] and g[y, x1] and not used[y, x1]: x1 += 1
                y1 = y + 1
                while y1 < g.shape[0] and g[y1, x:x1].all() and not used[y1, x:x1].any(): y1 += 1
                used[y:y1, x:x1] = True; out.append((x, y, x1, y1)); x = x1
            else: x += 1
    return out

def ttglyph(g):
    pen = TTGlyphPen(None)
    for x0, y0, x1, y1 in rects(g):
        X0, X1, Yt, Yb = x0 * U, x1 * U, (BASE - y0) * U, (BASE - y1) * U
        pen.moveTo((X0, Yb)); pen.lineTo((X0, Yt)); pen.lineTo((X1, Yt)); pen.lineTo((X1, Yb)); pen.closePath()
    return pen.glyph()

order = ['.notdef', 'space'] + ['uni%04X' % ord(ch) for ch in glyphs]
fb = FontBuilder(int(EM * U), isTTF=True)
fb.setupGlyphOrder(order)
cmap = {32: 'space', 0xA0: 'space'}; cmap.update({ord(ch): 'uni%04X' % ord(ch) for ch in glyphs})
fb.setupCharacterMap(cmap)
gl = {'.notdef': ttglyph(notdef), 'space': TTGlyphPen(None).glyph()}
mt = {'.notdef': ((notdef.shape[1] + 1) * U, 0), 'space': (SPACE * U, 0)}
for ch, g in glyphs.items():
    n = 'uni%04X' % ord(ch); gl[n] = ttglyph(g); mt[n] = ((g.shape[1] + 1) * U, 0)
fb.setupGlyf(gl)
fb.setupHorizontalMetrics(mt)
fb.setupHorizontalHeader(ascent=13 * U, descent=-3 * U, lineGap=0)
fb.setupNameTable({'familyName': 'SkyMon Pixel', 'styleName': 'Regular'})
fb.setupOS2(sTypoAscender=13 * U, sTypoDescender=-3 * U, sTypoLineGap=0, usWinAscent=13 * U, usWinDescent=3 * U,
            sxHeight=6 * U, sCapHeight=9 * U, fsType=0)
fb.setupPost()
for p in ([OUT] if OUT else ('app/src/main/res/font/skymon_pixel.ttf', 'web/skymon_pixel.ttf')): fb.save(p)
if OUT: sys.exit(0)

# ---------- PixelFont.java (bocadillos): filas 1..15 de la celda
def rowstr(g): return '{' + ','.join('"' + ''.join('#' if v else '.' for v in row) + '"' for row in g[1:16]) + '}'
def jchar(ch):
    return {"'": "\\'", '\\': '\\\\'}.get(ch, ch) if ord(ch) < 128 else '\\u%04X' % ord(ch)
lines = ['        MAP.put(\'%s\', new String[]%s);' % (jchar(ch), rowstr(g)) for ch, g in glyphs.items()]
java = '''package com.aitor.skymon;

import android.graphics.Canvas;
import android.graphics.Paint;

/** Fuente pixel de Sky-Mon para los bocadillos (generada por tools/font/build_font.py): nitida a cualquier escala. */
final class PixelFont {
    static final int H = 15;            // 1 fila de acento + mayusculas de 9 + descendente
    private static final java.util.HashMap<Character, String[]> MAP = new java.util.HashMap<>();
    private static final String[] MISSING = %s;
    static {
%s
    }

    static int width(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) w += adv(s.charAt(i));
        return Math.max(0, w - 1);
    }

    private static String[] glyph(char ch) {
        String[] g = MAP.get(ch);
        return g != null ? g : MISSING;
    }

    private static int adv(char ch) {
        if (ch == ' ') return %d;
        return glyph(ch)[0].length() + 1;
    }

    /** Dibuja el texto con la esquina superior izquierda en (x,y); cada pixel de la fuente mide cell. */
    static void draw(Canvas c, String s, float x, float y, float cell, Paint p) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch != ' ') {
                String[] g = glyph(ch);
                for (int r = 0; r < g.length; r++)
                    for (int k = 0; k < g[r].length(); k++)
                        if (g[r].charAt(k) == '#') c.drawRect(x + k * cell, y + r * cell, x + (k + 1) * cell, y + (r + 1) * cell, p);
            }
            x += adv(ch) * cell;
        }
    }
}
''' % (rowstr(notdef).replace('{', '{', 1), '\n'.join(lines), SPACE)
java = java.replace('MISSING = {', 'MISSING = new String[]{', 1)
open('app/src/main/java/com/aitor/skymon/PixelFont.java', 'w').write(java)
print(len(glyphs), 'glifos')
