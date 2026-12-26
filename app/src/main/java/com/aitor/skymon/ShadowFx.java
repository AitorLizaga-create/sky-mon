package com.aitor.skymon;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Random;

/**
 * La Sombra de la historia: una figura algo humana hecha de pixeles negros y grises, bugueada (filas que se
 * desplazan, pixeles que parpadean, las piernas deshaciendose en particulas) y con brillos morados.
 * Se dibuja en pixel art escalado (sin suavizar); los fotogramas se generan una vez y se reutilizan.
 */
final class ShadowFx {
    private ShadowFx() { }

    private static final int GW = 30, GH = 46, PAD = 4, BW = GW + PAD * 2, BH = GH + 4;
    private static final int R = 3;                                      // resolucion: cada "pixel" de la silueta son RxR mas finos
    private static final int FRAMES = 12;
    private static final Bitmap[] frames = new Bitmap[FRAMES];
    private static final Paint px = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    static { px.setFilterBitmap(false); px.setAntiAlias(false); px.setDither(false); }

    /** Silueta base (en unidades de la rejilla gruesa, con decimales): cabeza, hombros anchos, brazos con garras, piernas. */
    private static boolean body(float x, float y) {
        float cx = GW / 2f - 0.5f, dx = x - cx;
        if (y <= 11) { float ex = dx / 4.2f, ey = (y - 6) / 5.2f; return ex * ex + ey * ey <= 1; }       // cabeza
        if (y <= 13) return Math.abs(dx) <= 2;                                                       // cuello
        if (y <= 28) {                                                                                // torso
            float hw = y < 16 ? 4 + (y - 13) * 1.8f : 9.2f - (y - 16) * 0.33f;
            if (Math.abs(dx) <= hw) return true;
        }
        if (y >= 14 && y <= 37) {                                                                     // brazos
            float ac = 10.6f + (y - 14) * 0.09f, w = y > 33 ? 1.0f : 1.5f;
            if (Math.abs(Math.abs(dx) - ac) <= w) return true;
            if (y >= 34 && (Math.abs(Math.abs(dx) - ac - 1.4f) <= 0.5f || Math.abs(Math.abs(dx) - ac + 1.4f) <= 0.5f)) return true;  // garras
        }
        if (y > 28 && y <= 44) return Math.abs(Math.abs(dx) - 3.2f) <= 2.0f - (y - 28) * 0.04f;      // piernas
        return false;
    }

    /** ¿Pixel fino (x, y) dentro de la silueta? */
    private static boolean in(int x, int y) { return body((x + 0.5f) / R, (y + 0.5f) / R); }

    private static Bitmap frame(int f) {
        if (frames[f] != null) return frames[f];
        Random r = new Random(f * 7919L + 13);
        int gw = GW * R, gh = GH * R, bw = BW * R, bh = BH * R, pad = PAD * R;
        int[] pix = new int[bw * bh];
        int[] shift = new int[gh];
        for (int k = 0; k < 3 + r.nextInt(3); k++) {                       // bandas desplazadas (el "bug"), mas finas
            int y0 = 3 * R + r.nextInt(gh - 8 * R), hh = 1 + r.nextInt(2 * R), off = (r.nextBoolean() ? 1 : -1) * (1 + r.nextInt(3 * R));
            for (int y = y0; y < y0 + hh && y < gh; y++) shift[y] = off;
        }
        int scan = r.nextInt(gh);                                          // una fila mas clara, como una linea de escaneo
        // venas moradas que recorren el cuerpo (caminos al azar, fijos para todos los fotogramas salvo un brillo)
        Random vr = new Random(77);
        boolean[] vein = new boolean[gw * gh];
        for (int v = 0; v < 9; v++) {
            float x = gw / 2f + (vr.nextFloat() - 0.5f) * gw * 0.35f, y = 14 * R + vr.nextFloat() * 14 * R;
            double ang = vr.nextDouble() * Math.PI * 2;
            for (int st = 0; st < 26 * R; st++) {
                ang += (vr.nextFloat() - 0.5f) * 0.7f;
                x += (float) Math.cos(ang); y += (float) Math.sin(ang) * 0.8f;
                int ix = (int) x, iy = (int) y;
                if (ix < 0 || iy < 0 || ix >= gw || iy >= gh || !in(ix, iy)) break;
                vein[iy * gw + ix] = true;
            }
        }
        float cxf = gw / 2f;
        for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) {
            if (!in(x, y)) continue;
            if (y > 34 * R && r.nextFloat() < (y - 34f * R) / (13f * R)) continue;   // las piernas se deshacen
            if (r.nextFloat() < 0.03f) continue;                            // huecos que parpadean
            boolean edge = !in(x - 1, y) || !in(x + 1, y) || !in(x, y - 1) || !in(x, y + 1);
            // sombreado: luz morada desde arriba a la izquierda, mas oscuro abajo a la derecha
            float lit = 0.5f - (x - cxf) / gw * 0.9f - (y / (float) gh - 0.4f) * 0.6f;
            float q = r.nextFloat() * 0.75f + lit * 0.35f;
            int col = q < 0.38f ? 0xFF050408 : q < 0.55f ? 0xFF0E0C14 : q < 0.68f ? 0xFF1C1925 : q < 0.78f ? 0xFF2C2836 : q < 0.84f ? 0xFF3E3A4A : 0xFF524C60;
            if (r.nextFloat() < 0.025f) col = r.nextFloat() < 0.7f ? 0xFFB04CFF : 0xFFE7A8FF;          // chispas moradas
            if (vein[y * gw + x]) col = ((y / R + f) % 5 == 0) ? 0xFFC77DFF : 0xFF6A2FA8;              // venas (con pulso)
            if (edge) {
                boolean litEdge = !in(x - 1, y) || !in(x, y - 1);
                col = litEdge ? (r.nextFloat() < 0.6f ? 0xFF9A45E8 : 0xFFC88BFF) : (r.nextFloat() < 0.5f ? 0xFF3A1C5C : 0xFF4B2470);
            }
            if (y / R == scan / R) col = mixPurple(col);
            int bx = x + pad + shift[y], by = y + 2 * R;
            if (bx >= 0 && bx < bw) pix[by * bw + bx] = col;
        }
        if (f % 6 != 0) {                                                  // ojos: rendijas brillantes con halo (a veces parpadean)
            int eyeY = 6 * R + 2 * R, sh = shift[6 * R];
            for (int e = 0; e < 2; e++) {
                int ex = (e == 0 ? 12 : 17) * R + pad + sh;
                for (int yy = -1; yy <= 1; yy++) for (int xx = -2; xx <= 3; xx++) {
                    int px0 = ex + xx, py0 = eyeY + yy;
                    if (px0 < 0 || px0 >= bw || py0 < 0 || py0 >= bh) continue;
                    boolean core = yy == 0 && xx >= -1 && xx <= 2;
                    pix[py0 * bw + px0] = core ? 0xFFFFE6FF : (Math.abs(yy) == 1 && xx >= -1 && xx <= 2 ? 0xFFC77DFF : 0xFF6A2FA8);
                }
            }
            int my = 10 * R + 1, mx0 = 13 * R + pad + shift[10 * R];      // boca: una grieta morada
            for (int xx = 0; xx < 4 * R; xx++) { int yy = my + ((xx / 2) % 2); if (mx0 + xx < bw) pix[yy * bw + mx0 + xx] = 0xFF8A3BD8; }
        }
        for (int k = 0; k < 60; k++) {                                     // particulas que se desprenden
            int x = r.nextInt(bw), y = r.nextInt(bh);
            if (pix[y * bw + x] == 0 && near(pix, bw, bh, x, y)) pix[y * bw + x] = r.nextBoolean() ? 0xCC7A3AC0 : 0xAA302A3A;
        }
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        b.setPixels(pix, 0, bw, 0, 0, bw, bh);
        frames[f] = b;
        return b;
    }

    private static boolean near(int[] pix, int bw, int bh, int x, int y) {
        int rr = 2 * R;
        for (int dy = -rr; dy <= rr; dy += 2) for (int dx = -rr; dx <= rr; dx += 2) {
            int xx = x + dx, yy = y + dy;
            if (xx >= 0 && yy >= 0 && xx < bw && yy < bh && pix[yy * bw + xx] != 0) return true;
        }
        return false;
    }

    private static int mixPurple(int c) {
        int r = ((c >> 16) & 255) / 2 + 0x50, g = ((c >> 8) & 255) / 2 + 0x20, b = (c & 255) / 2 + 0x80;
        return 0xFF000000 | (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    /**
     * La Sombra con los pies en (cx, footY) y altura h. alpha 0..255; blur (px) la dibuja difuminada (copias
     * desplazadas, para cuando va apareciendo); hit la pinta de blanco un instante (golpe).
     */
    static void draw(Canvas c, float cx, float footY, float h, long now, int alpha, float blur, boolean hit) {
        if (alpha <= 0) return;
        float sc = h / 43f;
        float bob = (float) Math.sin(now / 520.0) * sc * 0.8f;
        float left = cx - BW / 2f * sc, top = footY - 45 * sc + bob;
        // aura morada detras
        float pulse = 0.75f + 0.25f * (float) Math.sin(now / 300.0);
        float gr = h * 0.62f, gy = top + 22 * sc;
        glow.setShader(new RadialGradient(cx, gy, gr, ((int) (alpha * 0.32f * pulse) << 24) | 0x7A2BD0, 0x007A2BD0, Shader.TileMode.CLAMP));
        c.drawCircle(cx, gy, gr, glow);
        glow.setShader(null);
        Bitmap b = frame((int) ((now / 110) % FRAMES));
        RectF dst = new RectF(left, top, left + BW * sc, top + BH * sc);
        if (hit) px.setColorFilter(new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_ATOP));
        if (blur > 0.5f) {                                               // difuminada: varias copias suaves alrededor
            px.setAlpha((int) (alpha * 0.28f));
            for (int k = 0; k < 4; k++) {
                float ox = (k % 2 == 0 ? -1 : 1) * blur, oy = (k < 2 ? -0.5f : 0.5f) * blur;
                c.drawBitmap(b, null, new RectF(dst.left + ox, dst.top + oy, dst.right + ox, dst.bottom + oy), px);
            }
        }
        // de vez en cuando un "salto" con separacion de color (morado / cian)
        long g = now % 1700;
        if (g < 130 && blur <= 0.5f) {
            float o = sc * (g < 65 ? 2.5f : -2f);
            px.setColorFilter(new PorterDuffColorFilter(0xFFB04CFF, PorterDuff.Mode.SRC_ATOP));
            px.setAlpha((int) (alpha * 0.55f));
            c.drawBitmap(b, null, new RectF(dst.left + o, dst.top, dst.right + o, dst.bottom), px);
            px.setColorFilter(new PorterDuffColorFilter(0xFF40E0FF, PorterDuff.Mode.SRC_ATOP));
            px.setAlpha((int) (alpha * 0.35f));
            c.drawBitmap(b, null, new RectF(dst.left - o, dst.top, dst.right - o, dst.bottom), px);
            px.setColorFilter(hit ? new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_ATOP) : null);
        }
        px.setAlpha(blur > 0.5f ? (int) (alpha * 0.6f) : alpha);
        c.drawBitmap(b, null, dst, px);
        px.setColorFilter(null); px.setAlpha(255);
    }
}
