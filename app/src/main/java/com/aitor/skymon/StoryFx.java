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
 *   "habitacion"      la habitacion del protagonista al amanecer, en pixel art (luz por la ventana, polvo, el vpet
 *                     de la mesa que parpadea en morado de vez en cuando)
 *   "blanco"          todo blanco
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
        if (low.startsWith("habitacion") || low.startsWith("cuarto")) return "habitacion";
        if (low.equals("blanco")) return "blanco";
        return null;
    }

    static void draw(Canvas c, String kind, int W, int H, long now, float d) {
        if ("espacio".equals(kind)) space(c, W, H, now, d);
        else if ("habitacion".equals(kind)) room(c, W, H, now);
        else if ("blanco".equals(kind)) c.drawColor(0xFFFFFFFF);
        else shooting(c, W, H, now, d);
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

    // ------------------------------------------------------------------ habitacion
    private static Bitmap roomBase; private static int roomW, roomH, gw, gh;
    private static final Paint rp = new Paint();
    static { rp.setAntiAlias(false); rp.setFilterBitmap(false); rp.setDither(false); }

    private static void r(Canvas c, float x0, float y0, float x1, float y1, int col) { rp.setColor(col); c.drawRect(x0, y0, x1, y1, rp); }

    /** Dibuja la habitacion fija en una rejilla pequeña (~110 px de ancho) que luego se amplia sin suavizar. */
    private static void buildRoom(int W, int H) {
        gw = 110; gh = Math.max(160, Math.round(110f * H / W));
        Bitmap b = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int floorY = (int) (gh * 0.64f);
        // pared con rayas suaves
        r(c, 0, 0, gw, floorY, 0xFF2E2840);
        for (int x = 0; x < gw; x += 6) r(c, x, 0, x + 3, floorY, 0xFF322B46);
        r(c, 0, floorY - 3, gw, floorY, 0xFF1C1828);                 // rodapie
        // suelo de tablas
        for (int y = floorY, k = 0; y < gh; y += 5, k++) {
            r(c, 0, y, gw, y + 5, k % 2 == 0 ? 0xFF4A3426 : 0xFF432F22);
            r(c, 0, y + 4, gw, y + 5, 0xFF33241A);
            for (int x = (k * 17) % 23; x < gw; x += 23) r(c, x, y, x + 1, y + 4, 0xFF33241A);
        }
        // ventana con el amanecer
        int wx0 = 14, wy0 = (int) (gh * 0.17f), wx1 = 54, wy1 = (int) (gh * 0.40f);
        int[] sky = {0xFF2F3A78, 0xFF4B4A8E, 0xFF8A5C8E, 0xFFC9727A, 0xFFE89A6E, 0xFFF6C58A};
        int hh = wy1 - wy0;
        for (int i = 0; i < sky.length; i++) r(c, wx0, wy0 + hh * i / sky.length, wx1, wy0 + hh * (i + 1) / sky.length, sky[i]);
        rp.setColor(0xFFFFE2A8); c.drawCircle(wx0 + 27, wy1 - 2, 6, rp);              // el sol saliendo
        for (int x = wx0; x < wx1; x += 4) {                                          // ciudad a lo lejos
            int bh2 = 3 + ((x * 7) % 9);
            r(c, x, wy1 - bh2, x + 4, wy1, 0xFF2A2442);
            if ((x / 4) % 3 == 0) r(c, x + 1, wy1 - bh2 + 2, x + 2, wy1 - bh2 + 3, 0xFFF7D27A);
        }
        r(c, wx0 - 2, wy0 - 2, wx1 + 2, wy0, 0xFF6A5444); r(c, wx0 - 2, wy1, wx1 + 2, wy1 + 3, 0xFF6A5444);
        r(c, wx0 - 2, wy0, wx0, wy1, 0xFF6A5444); r(c, wx1, wy0, wx1 + 2, wy1, 0xFF6A5444);
        r(c, (wx0 + wx1) / 2 - 1, wy0, (wx0 + wx1) / 2 + 1, wy1, 0xFF6A5444); r(c, wx0, (wy0 + wy1) / 2 - 1, wx1, (wy0 + wy1) / 2, 0xFF6A5444);
        // cortinas
        for (int side = 0; side < 2; side++) {
            int cx0 = side == 0 ? wx0 - 8 : wx1 - 1, cx1 = cx0 + 9;
            r(c, cx0, wy0 - 5, cx1, wy1 + 12, 0xFF6B3B5C);
            for (int x = cx0 + 2; x < cx1; x += 3) r(c, x, wy0 - 5, x + 1, wy1 + 12, 0xFF55304A);
        }
        r(c, wx0 - 11, wy0 - 7, wx1 + 11, wy0 - 5, 0xFF3A3030);                         // barra
        // cartel en la pared: un emblema
        int px0 = 66, py0 = (int) (gh * 0.15f);
        r(c, px0, py0, px0 + 22, py0 + 30, 0xFFE8E2D4); r(c, px0 + 2, py0 + 2, px0 + 20, py0 + 28, 0xFF1B2F4A);
        rp.setColor(0xFFF0A040); c.drawCircle(px0 + 11, py0 + 13, 6, rp);
        rp.setColor(0xFF1B2F4A); c.drawCircle(px0 + 11, py0 + 13, 3, rp);
        r(c, px0 + 10, py0 + 4, px0 + 12, py0 + 22, 0xFFF0A040); r(c, px0 + 5, py0 + 23, px0 + 17, py0 + 25, 0xFFF0A040);
        // reloj
        rp.setColor(0xFFDCD6C8); c.drawCircle(98, py0 + 6, 6, rp); rp.setColor(0xFF2E2840); c.drawCircle(98, py0 + 6, 4.5f, rp);
        r(c, 97.5f, py0 + 2, 98.5f, py0 + 6, 0xFFDCD6C8); r(c, 98, py0 + 5.5f, 101, py0 + 6.5f, 0xFFDCD6C8);
        // estanteria con libros
        int sy = (int) (gh * 0.38f);
        r(c, 66, sy, 104, sy + 3, 0xFF5A3E2C);
        int[] bk = {0xFFB8423A, 0xFF3A6EA8, 0xFFE0B040, 0xFF4A8A5A, 0xFF8A4AA8, 0xFFD0D0D0, 0xFF3A6EA8, 0xFFB8423A};
        for (int i = 0, x = 67; i < bk.length && x < 102; i++) { int bh3 = 8 + (i * 5) % 5, bw = 2 + (i % 2); r(c, x, sy - bh3, x + bw, sy, bk[i]); x += bw + (i == 4 ? 4 : 0); }
        // mesa con lampara y el vpet
        int dy = floorY - 16;
        r(c, 2, dy, 50, dy + 3, 0xFF6A4A34); r(c, 2, dy + 3, 50, dy + 4, 0xFF4A3426);
        r(c, 4, dy + 4, 7, floorY + 6, 0xFF4A3426); r(c, 45, dy + 4, 48, floorY + 6, 0xFF4A3426);
        r(c, 8, dy - 2, 16, dy, 0xFF3A3A44); r(c, 11, dy - 12, 13, dy - 2, 0xFF3A3A44); r(c, 7, dy - 16, 17, dy - 11, 0xFFE0C070);  // lampara
        r(c, 31, dy - 7, 38, dy, 0xFFE8E2D0); r(c, 30, dy - 6, 39, dy - 1, 0xFFE8E2D0); r(c, 32, dy - 5, 37, dy - 2, 0xFF7E9C7E);    // vpet
        r(c, 22, dy - 3, 28, dy, 0xFFE8E2D4); r(c, 23, dy - 4, 27, dy - 3, 0xFFCFC8B8);                                            // libreta
        // cama (revuelta: se acaba de despertar)
        int by = floorY - 22;
        r(c, 100, by - 22, 110, floorY + 10, 0xFF4A3426); r(c, 101, by - 21, 109, by - 18, 0xFF5A4030);                            // cabecero
        r(c, 52, by, 101, by + 6, 0xFFD8D0C0);                                                                                       // colchon
        r(c, 52, by + 6, 101, floorY + 12, 0xFF3A5A9A);                                                                              // manta
        for (int x = 56; x < 100; x += 7) r(c, x, by + 6, x + 1, floorY + 12, 0xFF2E4A82);
        r(c, 60, by - 2, 80, by + 4, 0xFF3A5A9A); r(c, 62, by - 3, 76, by - 1, 0xFF4A6AAA);                                         // manta arrugada
        r(c, 85, by - 5, 99, by + 2, 0xFFF0ECE2); r(c, 86, by + 1, 98, by + 2, 0xFFCFC8B8);                                         // almohada
        r(c, 52, floorY + 12, 101, floorY + 15, 0xFF4A3426);
        // alfombra
        r(c, 18, floorY + 18, 70, floorY + 30, 0xFF5A2E4A); r(c, 20, floorY + 20, 68, floorY + 28, 0xFF7A3E5E);
        for (int x = 22; x < 67; x += 6) r(c, x, floorY + 23, x + 3, floorY + 25, 0xFF9A5A6E);
        roomBase = b; roomW = W; roomH = H;
    }

    private static void room(Canvas c, int W, int H, long now) {
        if (roomBase == null || roomW != W || roomH != H) buildRoom(W, H);
        c.drawBitmap(roomBase, null, new android.graphics.RectF(0, 0, W, H), rp);
        float sx = W / (float) gw, sy = H / (float) gh;
        c.save();
        c.scale(sx, sy);
        int floorY = (int) (gh * 0.64f), wy0 = (int) (gh * 0.17f), wy1 = (int) (gh * 0.40f);
        // haz de luz de la ventana hacia el suelo
        android.graphics.Path beam = new android.graphics.Path();
        beam.moveTo(14, wy0); beam.lineTo(54, wy0); beam.lineTo(86, floorY + 26); beam.lineTo(34, floorY + 26); beam.close();
        float fl = 0.85f + 0.15f * (float) Math.sin(now / 1900.0);
        soft.setShader(new LinearGradient(0, wy0, 0, floorY + 26, ((int) (60 * fl) << 24) | 0xFFC88A, 0x10FFC88A, Shader.TileMode.CLAMP));
        c.drawPath(beam, soft);
        soft.setShader(null);
        // polvo flotando en la luz
        for (int i = 0; i < 18; i++) {
            float ph = (now / (9000f + i * 700) + i * 0.137f) % 1f;
            float y = wy0 + (floorY + 20 - wy0) * ph;
            float x = 22 + (i * 37 % 40) + (y - wy0) * 0.55f + (float) Math.sin(now / 1300.0 + i) * 2;
            int a = (int) (150 * Math.sin(ph * Math.PI));
            r(c, x, y, x + 0.8f, y + 0.8f, (a << 24) | 0xFFF2D8);
        }
        // el vpet de la mesa: a veces un pixel morado
        int dy = floorY - 16;
        long t = now % 4600;
        if (t < 160 || (t > 260 && t < 330)) r(c, 34, dy - 4, 35, dy - 3, 0xFFB04CFF);
        c.restore();
    }
}
