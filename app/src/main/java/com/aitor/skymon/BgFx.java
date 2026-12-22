package com.aitor.skymon;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

/**
 * Fondos de casa animados, todo en "pixeles del fondo" para que siga pareciendo pixel art:
 * filas que se mecen (olas, hierba, copas), bandas que derivan (nubes), destellos, luciernagas,
 * hojas que caen, rayos de luz y el brillo del sol.
 * Coordenadas en fracciones del tamano del fondo (0..1).
 */
final class BgFx {
    private BgFx() { }

    // tipos de efecto
    static final int SWAY = 0, DRIFT = 1, SPARKLE = 2, FIREFLY = 3, LEAF = 4, RAYS = 5, GLOW = 6;

    /** Un efecto: tipo, zona (x0,y0,x1,y1), y parametros a, b, c segun el tipo; color para particulas. */
    private static final class E {
        final int type; final float x0, y0, x1, y1, a, b, c; final int color, n;
        E(int type, float x0, float y0, float x1, float y1, float a, float b, float c, int color, int n) {
            this.type = type; this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; this.a = a; this.b = b; this.c = c; this.color = color; this.n = n;
        }
    }

    // SWAY: a = amplitud (px del fondo), b = velocidad, c = desfase por fila
    // DRIFT: a = amplitud, b = segundos por vaiven
    // SPARKLE / FIREFLY / LEAF: n particulas de ese color
    // RAYS: n rayos; GLOW: centro (x0,y0), radio a
    private static final E[][] FX = {
            // 0 claro del bosque: copas que se mecen, destellos en el arroyo, hojas y motas de luz
            {new E(SWAY, 0, 0, 1, 0.30f, 1, 0.9f, 0.15f, 0, 0),
             new E(SPARKLE, 0.50f, 0.36f, 0.95f, 0.46f, 0, 0, 0, 0xFFE8FBFF, 10),
             new E(LEAF, 0, 0, 1, 0.7f, 0, 0, 0, 0xFF8FD14F, 7),
             new E(FIREFLY, 0.05f, 0.35f, 0.95f, 0.9f, 0, 0, 0, 0xFFFFF6B0, 8)},
            // 1 playa: nubes que derivan, olas que se mueven fila a fila, espuma que brilla, hierba al viento
            {new E(DRIFT, 0, 0, 1, 0.31f, 3, 14, 0, 0, 0),
             new E(SWAY, 0, 0.32f, 1, 0.47f, 2, 1.6f, 0.7f, 0, 0),
             new E(SPARKLE, 0, 0.36f, 1, 0.47f, 0, 0, 0, 0xFFFFFFFF, 18),
             new E(SWAY, 0, 0.88f, 1, 1, 1, 0.8f, 0.25f, 0, 0)},
            // 2 bosque: rayos de luz que respiran, motas flotando, hojas, copas
            {new E(SWAY, 0, 0, 1, 0.22f, 1, 0.7f, 0.12f, 0, 0),
             new E(RAYS, 0, 0, 1, 1, 0, 0, 0, 0x22FFF4B0, 4),
             new E(FIREFLY, 0.05f, 0.25f, 0.95f, 0.95f, 0, 0, 0, 0xFFE9FFB8, 12),
             new E(LEAF, 0, 0, 1, 0.8f, 0, 0, 0, 0xFF9BD45A, 6)},
            // 3 atardecer: estrellas que titilan, sol que late, nubes y trigal al viento
            {new E(SPARKLE, 0, 0.02f, 1, 0.30f, 0, 0, 0, 0xFFFFFFFF, 14),
             new E(GLOW, 0.885f, 0.30f, 0, 0, 0.11f, 0, 0, 0xFFFFF3B0, 0),
             new E(DRIFT, 0, 0.30f, 1, 0.47f, 2, 18, 0, 0, 0),
             new E(SWAY, 0, 0.62f, 1, 1, 1, 1.1f, 0.3f, 0, 0)},
            // 4 bosque oscuro: luciernagas, copas y hierba que se mecen
            {new E(SWAY, 0, 0, 1, 0.18f, 1, 0.6f, 0.15f, 0, 0),
             new E(FIREFLY, 0.02f, 0.2f, 0.98f, 0.97f, 0, 0, 0, 0xFFD8FF6A, 22),
             new E(SWAY, 0, 0.82f, 1, 1, 1, 0.9f, 0.25f, 0, 0)},
    };

    private static final Paint px = new Paint(), fill = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    static { px.setFilterBitmap(false); px.setDither(false); }          // fondos pixel art nitidos (Paint suaviza por defecto)
    static { px.setFilterBitmap(false); }

    /** Pequeno hash determinista para que cada particula tenga su sitio y su ritmo sin guardar estado. */
    private static float rnd(int i, int k) {
        int x = i * 374761393 + k * 668265263;
        x = (x ^ (x >>> 13)) * 1274126177;
        return ((x ^ (x >>> 16)) & 0xFFFF) / 65535f;
    }

    /**
     * Dibuja el fondo n con sus animaciones. left/top/sc: donde cae el pixel (0,0) y cuanto mide un pixel del fondo en pantalla.
     */
    static void draw(Canvas c, int n, Bitmap bg, float left, float top, float sc, long ms) {
        int W = bg.getWidth(), H = bg.getHeight();
        c.drawBitmap(bg, new Rect(0, 0, W, H), new RectF(left, top, left + W * sc, top + H * sc), px);
        if (n < 0 || n >= FX.length) return;
        float t = ms / 1000f;
        Rect src = new Rect();
        RectF dst = new RectF();
        for (E e : FX[n]) {
            int r0 = (int) (e.y0 * H), r1 = Math.min(H, (int) (e.y1 * H));
            switch (e.type) {
                case SWAY:
                    for (int r = r0; r < r1; r++) {
                        int s = Math.round(e.a * (float) Math.sin(t * e.b * 2 + r * e.c));     // desplazamiento entero: sigue pixelado
                        if (s == 0) continue;
                        src.set(0, r, W, r + 1);
                        dst.set(left + s * sc, top + r * sc, left + (W + s) * sc, top + (r + 1) * sc);
                        c.drawBitmap(bg, src, dst, px);
                    }
                    break;
                case DRIFT: {
                    int s = Math.round(e.a * (float) Math.sin(t * 2 * Math.PI / e.b));
                    if (s == 0) break;
                    src.set(0, r0, W, r1);
                    dst.set(left + s * sc, top + r0 * sc, left + (W + s) * sc, top + r1 * sc);
                    c.drawBitmap(bg, src, dst, px);
                    break;
                }
                case SPARKLE:
                    for (int i = 0; i < e.n; i++) {
                        float period = 1.6f + rnd(i, 1) * 2.4f, ph = ((t + rnd(i, 2) * period) % period) / period;
                        int cyc = (int) ((t + rnd(i, 2) * period) / period);             // en cada ciclo sale en otro sitio
                        if (ph > 0.35f) continue;
                        int x = (int) ((e.x0 + (e.x1 - e.x0) * rnd(i * 31 + cyc, 3)) * W), y = (int) ((e.y0 + (e.y1 - e.y0) * rnd(i * 17 + cyc, 4)) * H);
                        float k = ph < 0.17f ? ph / 0.17f : (0.35f - ph) / 0.18f;
                        fill.setColor(e.color);
                        fill.setAlpha((int) (255 * Math.max(0, k)));
                        c.drawRect(left + x * sc, top + y * sc, left + (x + 1) * sc, top + (y + 1) * sc, fill);
                        if (k > 0.6f) {                                                  // cruz pequena en el maximo
                            fill.setAlpha((int) (140 * k));
                            c.drawRect(left + (x - 1) * sc, top + y * sc, left + x * sc, top + (y + 1) * sc, fill);
                            c.drawRect(left + (x + 1) * sc, top + y * sc, left + (x + 2) * sc, top + (y + 1) * sc, fill);
                            c.drawRect(left + x * sc, top + (y - 1) * sc, left + (x + 1) * sc, top + y * sc, fill);
                            c.drawRect(left + x * sc, top + (y + 1) * sc, left + (x + 1) * sc, top + (y + 2) * sc, fill);
                        }
                    }
                    break;
                case FIREFLY:
                    for (int i = 0; i < e.n; i++) {
                        float sp = 0.05f + rnd(i, 5) * 0.08f;
                        float fx = e.x0 + (e.x1 - e.x0) * (0.5f + 0.5f * (float) Math.sin(t * sp + rnd(i, 6) * 6.28f) * (0.6f + 0.4f * rnd(i, 7)));
                        float fy = e.y0 + (e.y1 - e.y0) * (0.5f + 0.5f * (float) Math.sin(t * sp * 1.3f + rnd(i, 8) * 6.28f));
                        float blink = 0.5f + 0.5f * (float) Math.sin(t * (1.2f + rnd(i, 9) * 1.6f) + rnd(i, 10) * 6.28f);
                        if (blink < 0.15f) continue;
                        int x = (int) (fx * W), y = (int) (fy * H);
                        glow.setColor(e.color);
                        glow.setAlpha((int) (60 * blink));
                        c.drawCircle(left + (x + 0.5f) * sc, top + (y + 0.5f) * sc, 2.2f * sc, glow);
                        fill.setColor(e.color);
                        fill.setAlpha((int) (255 * blink));
                        c.drawRect(left + x * sc, top + y * sc, left + (x + 1) * sc, top + (y + 1) * sc, fill);
                    }
                    break;
                case LEAF:
                    for (int i = 0; i < e.n; i++) {
                        float dur = 7f + rnd(i, 11) * 6f, ph = ((t + rnd(i, 12) * dur) % dur) / dur;
                        int cyc = (int) ((t + rnd(i, 12) * dur) / dur);
                        float lx = e.x0 + (e.x1 - e.x0) * rnd(i * 13 + cyc, 13);
                        int x = (int) ((lx + 0.04f * (float) Math.sin(ph * 12 + i)) * W), y = (int) ((e.y0 + (e.y1 - e.y0) * ph) * H);
                        boolean flat = ((int) (ph * 40) % 2) == 0;                       // gira: plana / de canto
                        fill.setColor(e.color);
                        fill.setAlpha((int) (255 * Math.min(1, Math.min(ph * 8, (1 - ph) * 6))));
                        c.drawRect(left + x * sc, top + y * sc, left + (x + (flat ? 2 : 1)) * sc, top + (y + (flat ? 1 : 2)) * sc, fill);
                    }
                    break;
                case RAYS:
                    for (int i = 0; i < e.n; i++) {
                        float breathe = 0.55f + 0.45f * (float) Math.sin(t * (0.4f + 0.15f * i) + i * 1.7f);
                        float bx = (0.12f + 0.22f * i + 0.05f * rnd(i, 14)) * W, bw = (6 + 6 * rnd(i, 15)) ;
                        fill.setColor(e.color);
                        fill.setAlpha((int) (((e.color >>> 24) & 0xFF) * breathe));
                        android.graphics.Path p = new android.graphics.Path();
                        p.moveTo(left + bx * sc, top);
                        p.lineTo(left + (bx + bw) * sc, top);
                        p.lineTo(left + (bx + bw + H * 0.45f) * sc, top + H * 0.85f * sc);
                        p.lineTo(left + (bx + H * 0.45f) * sc, top + H * 0.85f * sc);
                        p.close();
                        c.drawPath(p, fill);
                    }
                    break;
                case GLOW: {
                    float pulse = 0.5f + 0.5f * (float) Math.sin(t * 1.4f);
                    glow.setColor(e.color);
                    glow.setAlpha((int) (40 + 50 * pulse));
                    float cx = left + e.x0 * W * sc, cy = top + e.y0 * H * sc, r = e.a * W * sc * (1 + 0.08f * pulse);
                    c.drawCircle(cx, cy, r, glow);
                    glow.setAlpha((int) (25 + 30 * pulse));
                    c.drawCircle(cx, cy, r * 1.5f, glow);
                    break;
                }
            }
        }
    }
}
