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
    private static final int FRAMES = 12;
    private static final Bitmap[] frames = new Bitmap[FRAMES];
    private static final Paint px = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    static { px.setFilterBitmap(false); px.setAntiAlias(false); px.setDither(false); }

    /** Silueta base: cabeza, hombros anchos, brazos largos con garras, piernas que se deshacen. */
    private static boolean body(int x, int y) {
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

    private static Bitmap frame(int f) {
        if (frames[f] != null) return frames[f];
        Random r = new Random(f * 7919L + 13);
        int[] pix = new int[BW * BH];
        int[] shift = new int[GH];
        for (int k = 0; k < 2 + r.nextInt(2); k++) {                       // bandas desplazadas (el "bug")
            int y0 = 3 + r.nextInt(GH - 8), hh = 1 + r.nextInt(3), off = (r.nextBoolean() ? 1 : -1) * (1 + r.nextInt(3));
            for (int y = y0; y < y0 + hh && y < GH; y++) shift[y] = off;
        }
        int scan = r.nextInt(GH);                                          // una fila mas clara, como una linea de escaneo
        for (int y = 0; y < GH; y++) for (int x = 0; x < GW; x++) {
            if (!body(x, y)) continue;
            if (y > 34 && r.nextFloat() < (y - 34) / 13f) continue;        // las piernas se deshacen
            if (r.nextFloat() < 0.035f) continue;                          // huecos que parpadean
            boolean edge = !body(x - 1, y) || !body(x + 1, y) || !body(x, y - 1) || !body(x, y + 1);
            float q = r.nextFloat();
            int col = q < 0.55f ? 0xFF07060A : q < 0.75f ? 0xFF15131B : q < 0.87f ? 0xFF2A2732 : q < 0.93f ? 0xFF46424F : q < 0.98f ? 0xFFB04CFF : 0xFFE7A8FF;
            if (edge && r.nextFloat() < 0.35f) col = r.nextFloat() < 0.3f ? 0xFF9A45E8 : 0xFF4B2470;   // borde con brillo morado
            if (y == scan) col = mixPurple(col);
            int bx = x + PAD + shift[y], by = y + 2;
            if (bx >= 0 && bx < BW) pix[by * BW + bx] = col;
        }
        if (f % 6 != 0) {                                                  // ojos (a veces parpadean)
            int eyeY = 6 + 2;
            pix[eyeY * BW + 12 + PAD + shift[6]] = 0xFFE2B0FF;
            pix[eyeY * BW + 17 + PAD + shift[6]] = 0xFFE2B0FF;
        }
        for (int k = 0; k < 14; k++) {                                     // particulas que se desprenden
            int x = r.nextInt(BW), y = r.nextInt(BH);
            if (pix[y * BW + x] == 0 && near(pix, x, y)) pix[y * BW + x] = r.nextBoolean() ? 0xAA7A3AC0 : 0x99302A3A;
        }
        Bitmap b = Bitmap.createBitmap(BW, BH, Bitmap.Config.ARGB_8888);
        b.setPixels(pix, 0, BW, 0, 0, BW, BH);
        frames[f] = b;
        return b;
    }

    private static boolean near(int[] pix, int x, int y) {
        for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
            int xx = x + dx, yy = y + dy;
            if (xx >= 0 && yy >= 0 && xx < BW && yy < BH && pix[yy * BW + xx] != 0) return true;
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
