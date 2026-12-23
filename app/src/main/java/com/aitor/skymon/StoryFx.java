package com.aitor.skymon;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import java.util.Random;

/**
 * Fondos animados de la historia hechos en codigo (si hay una imagen con ese nombre en tales/fondos/, manda la imagen):
 *   "estrella fugaz"  cielo nocturno con estrellas y una estrella fugaz brillante que lo cruza
 *   "espacio"         espacio profundo con estrellas a varias distancias que se desplazan y nebulosas
 */
final class StoryFx {
    private StoryFx() { }

    private static final int N = 190;
    private static final float[] sx = new float[N], sy = new float[N], ss = new float[N], sph = new float[N], sdep = new float[N];
    private static final int[] scol = new int[N];
    private static final Paint p = new Paint(), soft = new Paint(Paint.ANTI_ALIAS_FLAG);
    static {
        Random r = new Random(20);
        int[] cols = {0xFFFFFFFF, 0xFFDDE8FF, 0xFFBFD4FF, 0xFFFFF1D6, 0xFFE6CCFF};
        for (int i = 0; i < N; i++) {
            sx[i] = r.nextFloat(); sy[i] = r.nextFloat();
            sdep[i] = r.nextFloat();
            ss[i] = sdep[i] > 0.92f ? 3 : sdep[i] > 0.65f ? 2 : 1;
            sph[i] = r.nextFloat() * 6.28f;
            scol[i] = cols[r.nextInt(cols.length)];
        }
    }

    static String kind(String low) {
        low = low.trim();
        if (low.startsWith("estrella")) return "estrella";
        if (low.startsWith("espacio")) return "espacio";
        return null;
    }

    static void draw(Canvas c, String kind, int W, int H, long now, float d) {
        if ("espacio".equals(kind)) space(c, W, H, now, d); else shooting(c, W, H, now, d);
    }

    /** Un fotograma fijo (para usarlo de fondo en el combate). */
    static Bitmap snapshot(String kind, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        draw(new Canvas(b), kind, w, h, 1000, 1);
        return b;
    }

    private static void stars(Canvas c, int W, int H, long now, float d, float drift, float maxY) {
        for (int i = 0; i < N; i++) {
            float x = sx[i] - drift * (0.25f + sdep[i]);
            x = x - (float) Math.floor(x);
            float y = sy[i] * maxY;
            float tw = 0.55f + 0.45f * (float) Math.sin(now / (500.0 + 400 * sdep[i]) + sph[i]);
            int a = (int) (255 * tw * (0.35f + 0.65f * sdep[i]));
            float s = ss[i] * d;
            p.setColor((a << 24) | (scol[i] & 0xFFFFFF));
            c.drawRect(Math.round(x * W), Math.round(y * H), Math.round(x * W) + s, Math.round(y * H) + s, p);
            if (ss[i] >= 3 && tw > 0.85f) {                                // las grandes centellean en cruz
                p.setColor(((int) (a * 0.5f) << 24) | (scol[i] & 0xFFFFFF));
                float cx = Math.round(x * W) + s / 2, cy = Math.round(y * H) + s / 2;
                c.drawRect(cx - s * 1.6f, cy - d / 2, cx + s * 1.6f, cy + d / 2, p);
                c.drawRect(cx - d / 2, cy - s * 1.6f, cx + d / 2, cy + s * 1.6f, p);
            }
        }
    }

    private static void space(Canvas c, int W, int H, long now, float d) {
        c.drawColor(0xFF02020A);
        float br = 0.85f + 0.15f * (float) Math.sin(now / 2400.0);
        nebula(c, W * 0.28f, H * 0.30f, W * 0.55f, (int) (70 * br), 0x5A1E9E);
        nebula(c, W * 0.78f, H * 0.62f, W * 0.60f, (int) (55 * br), 0x1E3C9E);
        nebula(c, W * 0.60f, H * 0.18f, W * 0.35f, (int) (40 * br), 0x9E1E7A);
        stars(c, W, H, now, d, now / 90000f, 1f);
    }

    private static void nebula(Canvas c, float x, float y, float r, int a, int rgb) {
        soft.setShader(new RadialGradient(x, y, r, (a << 24) | rgb, rgb, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, soft);
        soft.setShader(null);
    }

    private static void shooting(Canvas c, int W, int H, long now, float d) {
        soft.setShader(new LinearGradient(0, 0, 0, H, 0xFF040716, 0xFF1C1238, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, soft);
        soft.setShader(null);
        nebula(c, W * 0.5f, H * 0.95f, W * 0.8f, 60, 0x5A2A9E);
        stars(c, W, H, now, d, 0, 0.85f);
        // colinas lejanas en pixeles
        p.setColor(0xFF07050F);
        float step = 3 * d;
        for (float x = 0; x < W; x += step) {
            float hh = H * (0.10f + 0.04f * (float) Math.sin(x / W * 7.0) + 0.025f * (float) Math.sin(x / W * 19.0 + 1));
            c.drawRect(x, H - hh, x + step, H, p);
        }
        // la estrella fugaz: cruza en 1,5 s cada 3,8 s
        long period = 3800, travel = 1500;
        long t = now % period;
        float f = Math.min(1, t / (float) travel);
        float e = 1 - (1 - f) * (1 - f);
        float x0 = W * 0.08f, y0 = H * 0.06f, x1 = W * 0.92f, y1 = H * 0.46f;
        float hx = x0 + (x1 - x0) * e, hy = y0 + (y1 - y0) * e;
        float fade = t < travel ? 1 : Math.max(0, 1 - (t - travel) / 500f);
        if (fade <= 0) return;
        float len = W * 0.34f * Math.min(1, f * 3) , dx = x1 - x0, dy = y1 - y0, dl = (float) Math.hypot(dx, dy);
        float tx = hx - dx / dl * len, ty = hy - dy / dl * len;
        soft.setStyle(Paint.Style.STROKE); soft.setStrokeCap(Paint.Cap.ROUND);
        int[] w = {9, 5, 2};
        int[] cols = {0x3A8FC8FF, 0x90D6ECFF, 0xFFFFFFFF};
        for (int k = 0; k < 3; k++) {
            int ca = (int) (((cols[k] >>> 24) & 255) * fade);
            soft.setShader(new LinearGradient(tx, ty, hx, hy, cols[k] & 0xFFFFFF, (ca << 24) | (cols[k] & 0xFFFFFF), Shader.TileMode.CLAMP));
            soft.setStrokeWidth(w[k] * d);
            c.drawLine(tx, ty, hx, hy, soft);
        }
        soft.setShader(null); soft.setStyle(Paint.Style.FILL);
        // cabeza brillante con destello
        float pulse = 0.8f + 0.2f * (float) Math.sin(now / 60.0);
        soft.setShader(new RadialGradient(hx, hy, 26 * d, ((int) (200 * fade * pulse) << 24) | 0xBFE4FF, 0x00BFE4FF, Shader.TileMode.CLAMP));
        c.drawCircle(hx, hy, 26 * d, soft);
        soft.setShader(null);
        soft.setColor(((int) (255 * fade) << 24) | 0xFFFFFF);
        c.drawCircle(hx, hy, 3.2f * d, soft);
        float r = 16 * d * pulse;
        soft.setColor(((int) (200 * fade) << 24) | 0xFFFFFF);
        c.drawRect(hx - r, hy - 0.8f * d, hx + r, hy + 0.8f * d, soft);
        c.drawRect(hx - 0.8f * d, hy - r * 0.7f, hx + 0.8f * d, hy + r * 0.7f, soft);
    }
}
