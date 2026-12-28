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
 * La Sombra de la historia: una criatura encorvada de humo negro y gris, con la cola enroscada en vez de piernas,
 * brazos largos y finos con garras, un ojo naranja y humo que le sale de la espalda; mira a la izquierda.
 * Se dibuja en pixel art escalado (sin suavizar); los fotogramas se generan una vez y se reutilizan.
 */
final class ShadowFx {
    private ShadowFx() { }

    private static final int GW = 30, GH = 46, PAD = 4, BW = GW + PAD * 2, BH = GH + 4;
    private static final int R = 3;                                      // resolucion: cada "pixel" de la silueta son RxR mas finos
    private static final int FRAMES = 12;
    /** Posturas de brazos: reposo, brazos arriba (carga), zarpazo con el de delante, zarpazo con el otro, agarrar, recibir, escupir. */
    static final int P_IDLE = 0, P_WIND = 1, P_SLASH_A = 2, P_SLASH_B = 3, P_GRAB = 4, P_RECOIL = 5, P_SPIT = 6, POSES = 7;
    private static final Bitmap[][] frames = new Bitmap[POSES][FRAMES];
    /** Por postura: brazo de delante (codo x,y, mano x,y, angulo garras) y brazo de detras (igual). Hombros fijos. */
    private static final float[][] ARMS = {
            {10.5f, 32f, 8.2f, 38.6f, 1.9f,   9.5f, 30.6f, 4.6f, 33.6f, 2.5f},      // reposo (colgando hacia delante)
            {11.8f, 20f, 7.6f, 12.6f, -2.0f,  16.6f, 20.5f, 15.4f, 12.2f, -1.5f},   // brazos arriba, garras sobre la cabeza
            {7.6f, 27f, 1.4f, 28.4f, 3.14f,   16.2f, 31f, 19.4f, 35.2f, 1.1f},      // zarpazo largo con el de delante, el otro atras
            {14.2f, 32f, 17.6f, 37.2f, 1.0f,  8.2f, 30.4f, 1.6f, 34.4f, 2.8f},      // zarpazo con el otro (cruzado hacia abajo)
            {8f, 25.4f, 1.8f, 23.6f, 3.3f,    8.4f, 29.6f, 2.0f, 31.4f, 3.0f},      // agarrar: los dos delante, abiertos
            {16.2f, 22f, 19.6f, 15.8f, -1.0f, 18.4f, 25f, 23.6f, 21.2f, -0.6f},     // recibir: brazos echados atras y arriba
            {12.2f, 33f, 10.4f, 40.2f, 1.7f,  17.2f, 32f, 21.4f, 37.4f, 1.2f}};     // escupir: brazos abiertos hacia abajo
    private static int curPose;
    private static final Paint px = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    static { px.setFilterBitmap(false); px.setAntiAlias(false); px.setDither(false); }

    // ---------- forma (en unidades de la rejilla gruesa, mirando a la izquierda) ----------
    private static float seg(float px, float py, float ax, float ay, float bx, float by) {
        float vx = bx - ax, vy = by - ay, t = ((px - ax) * vx + (py - ay) * vy) / (vx * vx + vy * vy);
        t = Math.max(0, Math.min(1, t));
        float dx = px - ax - vx * t, dy = py - ay - vy * t;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
    /** Trazo que adelgaza de ra a rb: >0 dentro. */
    private static float cap(float px, float py, float ax, float ay, float bx, float by, float ra, float rb) {
        float vx = bx - ax, vy = by - ay, t = ((px - ax) * vx + (py - ay) * vy) / (vx * vx + vy * vy);
        t = Math.max(0, Math.min(1, t));
        return ra + (rb - ra) * t - seg(px, py, ax, ay, bx, by);
    }
    private static float ell(float px, float py, float cx, float cy, float rx, float ry, float rot) {
        float c = (float) Math.cos(rot), s = (float) Math.sin(rot), dx = px - cx, dy = py - cy;
        float u = (dx * c + dy * s) / rx, v = (-dx * s + dy * c) / ry;
        return (1 - (float) Math.sqrt(u * u + v * v)) * Math.min(rx, ry);
    }
    private static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263; h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }
    /** Ruido suave (valor interpolado), 0..1. */
    private static float noise(float x, float y) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = x - ix, fy = y - iy; fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        float a = hash(ix, iy), b = hash(ix + 1, iy), c = hash(ix, iy + 1), d = hash(ix + 1, iy + 1);
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
    }

    static final int NONE = 0, BODY = 1, ARM = 2, TAIL = 3, SMOKE = 4, CLAW = 5;

    /** Que hay en el punto (x, y) en el fotograma f: cuerpo encorvado, humo en la espalda, cola y brazos con garras. */
    private static int body(float x, float y, int f) {
        float t = f / (float) FRAMES * 6.2832f;
        // brazos finos y largos con tres garras (por delante del cuerpo), segun la postura
        float[] A = ARMS[curPose];
        float arm = Math.max(Math.max(cap(x, y, 13.5f, 26.5f, A[0], A[1], 1.05f, 0.85f), cap(x, y, A[0], A[1], A[2], A[3], 0.85f, 0.7f)),
                             Math.max(cap(x, y, 14.5f, 27, A[5], A[6], 1.05f, 0.85f), cap(x, y, A[5], A[6], A[7], A[8], 0.85f, 0.7f)));
        float claw = -1;
        float[][] hands = {{A[2], A[3], A[4]}, {A[7], A[8], A[9]}};
        for (float[] hd : hands) for (int k = -1; k <= 1; k++) {
            double a = hd[2] + k * 0.45;
            claw = Math.max(claw, cap(x, y, hd[0], hd[1], hd[0] + (float) Math.cos(a) * 2.8f, hd[1] + (float) Math.sin(a) * 2.8f, 0.5f, 0.18f));
        }
        if (arm > 0) return ARM;
        if (claw > 0) return CLAW;
        // cola: sale de la parte baja y se enrosca hacia la derecha
        float tail = Math.max(Math.max(cap(x, y, 19.6f, 33.5f, 18.8f, 38.6f, 1.9f, 1.25f), cap(x, y, 18.8f, 38.6f, 22.5f, 41.6f, 1.25f, 0.9f)),
                              Math.max(cap(x, y, 22.5f, 41.6f, 26.6f, 41.2f, 1.05f, 0.62f), cap(x, y, 26.6f, 41.2f, 27.8f, 39.4f, 0.62f, 0.3f)));
        // cuerpo encorvado: joroba, cabeza con hocico ganchudo y parte baja
        float n = (noise(x * 0.55f, y * 0.55f) - 0.5f) * 1.5f;          // borde irregular, como humo
        float bd = Math.max(ell(x, y, 18.2f, 22.2f, 7.0f, 5.9f, -0.45f), ell(x, y, 20.2f, 17.6f, 5.4f, 4.6f, -0.2f));
        bd = Math.max(bd, cap(x, y, 16.5f, 21.5f, 10.5f, 24.2f, 3.3f, 2.8f));          // cuello hacia delante
        bd = Math.max(bd, ell(x, y, 9.4f, 24.6f, 3.9f, 3.0f, 0.25f));                  // cabeza
        bd = Math.max(bd, cap(x, y, 8.2f, 25.6f, 5.4f, 28.2f, 1.5f, 0.45f));           // hocico hacia abajo
        bd = Math.max(bd, cap(x, y, 19.4f, 27, 19.6f, 31, 3.2f, 2.4f));                // vientre
        bd = Math.max(bd, ell(x, y, 20.2f, 31.6f, 3.3f, 2.8f, 0.3f));                  // bulto bajo, de donde sale la cola
        if (y > 17) bd += n * 0.8f;
        // humo que sale de la espalda (se mueve en cada fotograma)
        float wob = (float) Math.sin(y * 0.55f + t) * 0.9f * Math.max(0, (17 - y) / 10f);
        float sm = Math.max(cap(x - wob, y, 19.5f, 15.5f, 20.6f, 6.5f, 2.6f, 0.5f), cap(x - wob * 1.3f, y, 23, 16, 26.2f, 9.6f, 1.9f, 0.35f));
        sm = Math.max(sm, cap(x - wob * 0.7f, y, 16.5f, 17.5f, 15.6f, 11.5f, 1.4f, 0.3f));
        sm += (noise(x * 0.8f, y * 0.8f - t * 0.6f) - 0.5f) * 1.8f;
        if (bd > 0) return BODY;
        if (tail > 0) return TAIL;
        if (sm > 0) return SMOKE;
        return NONE;
    }

    private static int at(int x, int y, int f) { return body((x + 0.5f) / R, (y + 0.5f) / R, f); }

    // grises del cuerpo (oscuro -> claro), brazos verdinegros y cola negra
    private static final int[] GRAY = {0xFF0B0B0E, 0xFF18181C, 0xFF25252B, 0xFF333339, 0xFF434349, 0xFF55555C, 0xFF6B6B73};
    private static final int[] ARMC = {0xFF0E2226, 0xFF1C3E46, 0xFF2C5E6C, 0xFF46828E};
    private static final int[] CLAWC = {0xFF6E5A8E, 0xFFA890CC, 0xFFE2D6F6};

    private static Bitmap frame(int f) { return frame(0, f); }

    private static Bitmap frame(int pose, int f) {
        if (frames[pose][f] != null) return frames[pose][f];
        curPose = pose;
        Random r = new Random(f * 7919L + 13);
        int gw = GW * R, gh = GH * R, bw = BW * R, bh = BH * R, pad = PAD * R;
        int[] mat = new int[gw * gh];
        for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) mat[y * gw + x] = at(x, y, f);
        int[] pix = new int[bw * bh];
        int[] shift = new int[gh];
        for (int k = 0; k < 2 + r.nextInt(2); k++) {                       // alguna banda desplazada (el "bug")
            int y0 = 8 * R + r.nextInt(gh - 14 * R), hh = 1 + r.nextInt(R), off = (r.nextBoolean() ? 1 : -1) * (1 + r.nextInt(2 * R));
            for (int y = y0; y < y0 + hh && y < gh; y++) shift[y] = off;
        }
        for (int y = 0; y < gh; y++) for (int x = 0; x < gw; x++) {
            int m = mat[y * gw + x];
            if (m == NONE) continue;
            float cx = (x + 0.5f) / R, cy = (y + 0.5f) / R;
            boolean up = y == 0 || mat[(y - 1) * gw + x] == NONE, left = x == 0 || mat[y * gw + x - 1] == NONE;
            boolean down = y == gh - 1 || mat[(y + 1) * gw + x] == NONE, right = x == gw - 1 || mat[y * gw + x + 1] == NONE;
            // sombreado por zonas: luz desde arriba, manchas suaves y un poco de grano
            float lit = 0.74f - (cy - 12) / 42f - (cx - 12) / 60f;
            float q = lit + (noise(cx * 0.45f, cy * 0.45f) - 0.5f) * 0.55f + (hash(x * 3 + f, y * 5) - 0.5f) * 0.12f;
            if (up) q += 0.22f; else if (y > 1 && mat[(y - 2) * gw + x] == NONE) q += 0.1f;   // borde de arriba iluminado
            if (down || right) q -= 0.2f;
            int col;
            if (m == ARM) col = ARMC[Math.max(0, Math.min(3, (int) ((q + 0.4f) * 3.2f)))];
            else if (m == CLAW) col = CLAWC[Math.max(0, Math.min(2, (int) ((q + 0.3f) * 2.6f)))];
            else if (m == TAIL) col = (up && q > 0.15f) ? GRAY[2] : hash(x, y * 7) < 0.85f ? 0xFF030304 : GRAY[1];
            else {
                if (m == SMOKE) { q -= 0.12f; if (hash(x + f * 31, y) < (12 - cy) / 14f) continue; }   // el humo se deshace arriba
                col = GRAY[Math.max(0, Math.min(6, (int) (q * 7.2f)))];
            }
            if ((left || up || down || right) && m != ARM && m != CLAW) {               // borde morado tenue (para que se lea sobre fondos oscuros)
                float rim = noise(cx * 0.9f + f * 0.3f, cy * 0.9f);
                if (left || up) col = rim < 0.55f ? 0xFF6A3AA0 : 0xFF4A2A6E; else if (rim < 0.5f) col = 0xFF2E1848;
            }
            int bx = x + pad + shift[y], by = y + 2 * R;
            if (bx >= 0 && bx < bw && by < bh) pix[by * bw + bx] = col;
        }
        if (f % 7 != 3) {                                                  // ojo naranja brillante (a veces parpadea)
            int ex = (int) (7.9f * R) + pad + shift[(int) (23.9f * R)], ey = (int) (23.9f * R) + 2 * R;
            int[][] eye = {{0, 0, 0xFFFF3A12}, {1, 0, 0xFFFF6A1A}, {2, 0, 0xFFFFB03A}, {0, 1, 0xFFFF5A16}, {1, 1, 0xFFFFC94A},
                           {2, 1, 0xFFFFE58A}, {1, 2, 0xFFFF8A26}, {2, 2, 0xFFFFB03A}, {3, 1, 0xFFFF8A26}};
            for (int[] e : eye) { int px0 = ex + e[0], py0 = ey + e[1]; if (px0 >= 0 && px0 < bw && py0 < bh) pix[py0 * bw + px0] = e[2]; }
            int[][] halo = {{-1, 0}, {-1, 1}, {0, 2}, {0, -1}, {1, -1}, {2, -1}, {3, 0}, {3, 2}, {4, 1}, {1, 3}, {2, 3}};
            for (int[] e : halo) { int px0 = ex + e[0], py0 = ey + e[1]; if (px0 >= 0 && px0 < bw && py0 >= 0 && py0 < bh && pix[py0 * bw + px0] != 0) pix[py0 * bw + px0] = 0xFF5A2410; }
        }
        // particulas de humo que suben desde la espalda (bloques pequeños que se mueven en bucle)
        Random pr = new Random(91);
        for (int k = 0; k < 16; k++) {
            float bx0 = 15 + pr.nextFloat() * 12, by0 = 10 + pr.nextFloat() * 6, ph = pr.nextFloat();
            float life = (ph + f / (float) FRAMES) % 1f;
            float x = bx0 + life * (2.5f + pr.nextFloat() * 2) - 1, y = by0 - life * 9;
            int sz = life < 0.5f ? 2 : 1;
            int col = life < 0.35f ? GRAY[3] : life < 0.7f ? GRAY[2] : 0xAA1C1C21;
            int px0 = (int) (x * R) + pad, py0 = (int) (y * R) + 2 * R;
            for (int yy = 0; yy < sz; yy++) for (int xx = 0; xx < sz; xx++) {
                int a = px0 + xx, b = py0 + yy;
                if (a >= 0 && a < bw && b >= 0 && b < bh && pix[b * bw + a] == 0) pix[b * bw + a] = col;
            }
        }
        for (int k = 0; k < 10; k++) {                                     // alguna chispa morada suelta
            int x = r.nextInt(bw), y = r.nextInt(bh);
            if (pix[y * bw + x] == 0 && near(pix, bw, bh, x, y)) pix[y * bw + x] = r.nextBoolean() ? 0xCC7A3AC0 : 0xAA302A3A;
        }
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        b.setPixels(pix, 0, bw, 0, 0, bw, bh);
        frames[pose][f] = b;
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
    /** Igual, pero mirando a la derecha si faceRight (hacia donde le vienen los golpes). */
    static void draw(Canvas c, float cx, float footY, float h, long now, int alpha, float blur, boolean hit, boolean faceRight) {
        draw(c, cx, footY, h, now, alpha, blur, hit, faceRight, P_IDLE);
    }

    /** Con una postura de brazos (P_...). */
    static void draw(Canvas c, float cx, float footY, float h, long now, int alpha, float blur, boolean hit, boolean faceRight, int pose) {
        if (!faceRight) { draw(c, cx, footY, h, now, alpha, blur, hit, pose); return; }
        c.save(); c.scale(-1, 1, cx, 0);
        draw(c, cx, footY, h, now, alpha, blur, hit, pose);
        c.restore();
    }

    static void draw(Canvas c, float cx, float footY, float h, long now, int alpha, float blur, boolean hit) {
        draw(c, cx, footY, h, now, alpha, blur, hit, P_IDLE);
    }

    static void draw(Canvas c, float cx, float footY, float h, long now, int alpha, float blur, boolean hit, int pose) {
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
        Bitmap b = frame(Math.max(0, Math.min(POSES - 1, pose)), (int) ((now / 110) % FRAMES));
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
