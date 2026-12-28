package com.aitor.skymon;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RectF;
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

    /** Desplazamiento de la camara (lo pone la cinematica para que el fondo se mueva un poco con ella). */
    static float panX, panY;
    private static Bitmap spaceImg;
    private static final Paint img = new Paint();

    /** El espacio de todo el juego: el fondo de estrellas de Aitor, niebla azul que se mueve y estrellas que se desplazan. */
    private static void space(Canvas c, int W, int H, long now, float d) {
        c.drawColor(0xFF03040C);
        if (spaceImg == null && Data.app != null) spaceImg = Data.bitmap(Data.app, "tales/fondos/espacio.png");
        if (spaceImg != null) {
            float iw = spaceImg.getWidth(), ih = spaceImg.getHeight();
            float k = Math.max(W / iw, H / ih) * 1.12f;                    // algo mas grande: margen para moverse
            float mw = iw * k - W, mh = ih * k - H;
            float fx = 0.5f + 0.5f * (float) Math.sin(now / 41000.0) + panX * 0.00004f;
            float fy = 0.5f + 0.5f * (float) Math.sin(now / 57000.0 + 1) + panY * 0.00004f;
            fx = fx - (float) Math.floor(fx); fy = Math.max(0, Math.min(1, fy));
            float x0 = -mw * (fx < 0.5f ? fx * 2 : (1 - fx) * 2), y0 = -mh * fy;
            c.drawBitmap(spaceImg, null, new RectF(Math.round(x0), Math.round(y0), Math.round(x0 + iw * k), Math.round(y0 + ih * k)), img);
        }
        // niebla azul: bancos grandes y suaves que van a la deriva
        float br = 0.85f + 0.15f * (float) Math.sin(now / 2400.0);
        for (int i = 0; i < 4; i++) {
            float cx = W * (0.15f + 0.7f * (((i * 0.37f) + now / (70000f + 9000 * i)) % 1f) * 1.2f - 0.1f);
            float cy = H * (0.2f + 0.6f * (0.5f + 0.5f * (float) Math.sin(now / (23000.0 + 5000 * i) + i * 2)));
            nebula(c, cx, cy, Math.max(W, H) * (0.32f + 0.08f * i), (int) ((34 + 10 * (i % 2)) * br), i % 2 == 0 ? 0x1E5ACF : 0x2A7AE0);
        }
        soft.setShader(new LinearGradient(0, H * 0.45f, 0, H, 0x00143A8A, 0x3A143A8A, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, soft); soft.setShader(null);
        stars(c, W, H, now, d, now / 90000f, 1f);                       // las que se desplazan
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
    // De noche, en azules, con la luz de la luna entrando en diagonal por el ventanal. Dibujada con formas suaves a
    // un tercio de la resolucion, difuminada un poco y ampliada con suavizado (queda algo borrosa, como de fondo).
    private static Bitmap roomBase; private static int roomW, roomH;
    private static final Paint ap = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static float U, V;                                        // tamaño de la habitacion pequeña
    private static void rect(Canvas c, float u0, float v0, float u1, float v1, int col) { ap.setShader(null); ap.setColor(col); c.drawRect(u0 * U, v0 * V, u1 * U, v1 * V, ap); }
    private static void vgrad(Canvas c, float u0, float v0, float u1, float v1, int top, int bot) {
        ap.setShader(new LinearGradient(0, v0 * V, 0, v1 * V, top, bot, Shader.TileMode.CLAMP));
        c.drawRect(u0 * U, v0 * V, u1 * U, v1 * V, ap); ap.setShader(null);
    }
    private static void poly(Canvas c, int col, float... uv) {
        android.graphics.Path pa = new android.graphics.Path();
        pa.moveTo(uv[0] * U, uv[1] * V);
        for (int i = 2; i < uv.length; i += 2) pa.lineTo(uv[i] * U, uv[i + 1] * V);
        pa.close(); ap.setShader(null); ap.setColor(col); c.drawPath(pa, ap);
    }

    private static void buildRoom(int W, int H) {
        int w = Math.max(120, W / 3), h = Math.max(200, H / 3);
        U = w; V = h;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        // pared y techo
        vgrad(c, 0, 0, 1, 0.62f, 0xFF10163A, 0xFF1E2C66);
        rect(c, 0, 0, 1, 0.045f, 0xFF0A0F2A);
        rect(c, 0, 0.045f, 1, 0.05f, 0xFF1A2350);
        // suelo con brillo
        vgrad(c, 0, 0.62f, 1, 1, 0xFF1C2862, 0xFF0C1234);
        rect(c, 0, 0.615f, 1, 0.625f, 0xFF0B1030);                       // rodapie
        // ventanal a la derecha
        float wx0 = 0.50f, wx1 = 0.95f, wy0 = 0.09f, wy1 = 0.57f;
        vgrad(c, wx0, wy0, wx1, wy1, 0xFF081244, 0xFF2D58C0);
        java.util.Random r = new java.util.Random(7);
        ap.setShader(null);
        for (int i = 0; i < 70; i++) {                                    // estrellas
            float x = wx0 + r.nextFloat() * (wx1 - wx0), y = wy0 + r.nextFloat() * (wy1 - wy0) * 0.75f;
            ap.setColor(((60 + r.nextInt(180)) << 24) | 0xE6EEFF);
            c.drawCircle(x * U, y * V, 0.5f + r.nextFloat() * 0.9f, ap);
        }
        ap.setShader(new RadialGradient(0.80f * U, 0.17f * V, 0.16f * U, 0x88B8D4FF, 0x00B8D4FF, Shader.TileMode.CLAMP));
        c.drawCircle(0.80f * U, 0.17f * V, 0.16f * U, ap); ap.setShader(null);
        ap.setColor(0xFFF2F6FF); c.drawCircle(0.80f * U, 0.17f * V, 0.035f * U, ap);       // luna
        for (int i = 0; i < 9; i++) rect(c, wx0 + 0.02f + i * 0.05f, 0.47f, wx0 + 0.035f + i * 0.05f, wy1, 0xFF0E1A4A);  // barandilla
        rect(c, wx0, 0.465f, wx1, 0.475f, 0xFF0E1A4A);
        int fr = 0xFF0A1030;                                              // marcos
        rect(c, wx0 - 0.012f, wy0 - 0.008f, wx1 + 0.012f, wy0, fr); rect(c, wx0 - 0.012f, wy1, wx1 + 0.012f, wy1 + 0.01f, fr);
        rect(c, wx0 - 0.012f, wy0, wx0, wy1, fr); rect(c, wx1, wy0, wx1 + 0.012f, wy1, fr);
        rect(c, 0.722f, wy0, 0.732f, wy1, fr); rect(c, wx0, 0.30f, wx1, 0.307f, fr);
        vgrad(c, 0.955f, 0.06f, 1f, 0.62f, 0x553C64C8, 0x22203C90);       // cortina fina
        // la luz de la luna: los cristales proyectados en diagonal hacia la izquierda y el suelo
        int beam = 0x4C8CB4FF;
        c.save();
        c.clipOutRect((wx0 - 0.012f) * U, (wy0 - 0.008f) * V, (wx1 + 0.012f) * U, (wy1 + 0.01f) * V);   // la luz no tapa el cristal
        poly(c, beam, wx0, wy0 + 0.04f, 0.72f, wy0 + 0.04f, 0.42f, 0.40f, 0.12f, 0.40f);
        poly(c, beam, wx0, 0.32f, 0.72f, 0.32f, 0.40f, 0.66f, 0.10f, 0.66f);
        poly(c, 0x3A8CB4FF, 0.73f, 0.32f, wx1, 0.32f, 0.70f, 0.70f, 0.42f, 0.70f);
        c.restore();
        // estanteria a la izquierda
        rect(c, 0.03f, 0.12f, 0.22f, 0.47f, 0xFF0D1436);
        int[] bk = {0xFF2A3C7A, 0xFF3C2E6E, 0xFF22466E, 0xFF4A3A6A, 0xFF2E5078, 0xFF3A3070};
        for (int sh = 0; sh < 4; sh++) {
            float y = 0.13f + sh * 0.085f;
            for (int k = 0; k < 7; k++) rect(c, 0.045f + k * 0.024f, y + 0.012f + (k % 3) * 0.006f, 0.064f + k * 0.024f, y + 0.075f, bk[(k + sh) % bk.length]);
            rect(c, 0.03f, y + 0.075f, 0.22f, y + 0.083f, 0xFF1A2454);
        }
        // cuadro
        rect(c, 0.28f, 0.15f, 0.42f, 0.29f, 0xFF2A3670); rect(c, 0.29f, 0.16f, 0.41f, 0.28f, 0xFF16204E);
        ap.setColor(0x665A7AD0); c.drawCircle(0.35f * U, 0.22f * V, 0.035f * U, ap);
        // mesa bajo la ventana con flexo, portatil y el vpet
        rect(c, 0.54f, 0.52f, 0.86f, 0.535f, 0xFF16204A);
        rect(c, 0.56f, 0.535f, 0.575f, 0.66f, 0xFF0F1640); rect(c, 0.82f, 0.535f, 0.835f, 0.66f, 0xFF0F1640);
        rect(c, 0.70f, 0.535f, 0.835f, 0.63f, 0xFF131C46);                // cajonera
        ap.setStrokeWidth(Math.max(1, U * 0.008f)); ap.setColor(0xFF0B1236); ap.setStyle(Paint.Style.STROKE);
        c.drawLine(0.60f * U, 0.52f * V, 0.62f * U, 0.43f * V, ap); c.drawLine(0.62f * U, 0.43f * V, 0.69f * U, 0.40f * V, ap);
        ap.setStyle(Paint.Style.FILL);
        poly(c, 0xFF0B1236, 0.67f, 0.395f, 0.72f, 0.405f, 0.71f, 0.425f, 0.68f, 0.42f);
        poly(c, 0xFF0B1236, 0.64f, 0.52f, 0.66f, 0.47f, 0.73f, 0.47f, 0.72f, 0.52f);   // portatil
        rect(c, 0.765f, 0.497f, 0.80f, 0.52f, 0xFFB8C4E0);                // vpet
        rect(c, 0.772f, 0.502f, 0.793f, 0.513f, 0xFF7A9CA0);
        // cama a la izquierda (revuelta)
        rect(c, 0, 0.48f, 0.05f, 0.70f, 0xFF0C1234);                      // cabecero
        rect(c, 0, 0.56f, 0.46f, 0.60f, 0xFF8496C8);                      // sabana
        poly(c, 0xFF2C3C86, 0, 0.59f, 0.10f, 0.565f, 0.22f, 0.58f, 0.30f, 0.555f, 0.46f, 0.585f, 0.47f, 0.70f, 0, 0.70f);   // manta
        poly(c, 0x445A7AE0, 0.10f, 0.565f, 0.22f, 0.58f, 0.30f, 0.555f, 0.33f, 0.60f, 0.12f, 0.62f);                       // la luz sobre la manta
        poly(c, 0xFFB4C2E6, 0.05f, 0.535f, 0.17f, 0.53f, 0.18f, 0.565f, 0.06f, 0.57f);                                      // almohada
        rect(c, 0.46f, 0.585f, 0.48f, 0.72f, 0xFF0C1234);
        // reflejo de la ventana en el suelo
        poly(c, 0x2A9CC0FF, 0.40f, 0.70f, 0.70f, 0.70f, 0.62f, 0.86f, 0.22f, 0.86f);
        // difuminado (dos pasadas de caja 3x3)
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) px = box(px, w, h);
        b.setPixels(px, 0, w, 0, 0, w, h);
        roomBase = b; roomW = W; roomH = H;
    }

    private static int[] box(int[] s, int w, int h) {
        int[] o = new int[s.length];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int a = 0, rr = 0, g = 0, bb = 0, n = 0;
            for (int dy = -1; dy <= 1; dy++) { int yy = y + dy; if (yy < 0 || yy >= h) continue;
                for (int dx = -1; dx <= 1; dx++) { int xx = x + dx; if (xx < 0 || xx >= w) continue;
                    int v = s[yy * w + xx]; a += v >>> 24; rr += (v >> 16) & 255; g += (v >> 8) & 255; bb += v & 255; n++; } }
            o[y * w + x] = ((a / n) << 24) | ((rr / n) << 16) | ((g / n) << 8) | (bb / n);
        }
        return o;
    }

    private static void room(Canvas c, int W, int H, long now) {
        if (roomBase == null || roomW != W || roomH != H) buildRoom(W, H);
        Paint fp = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(roomBase, null, new android.graphics.RectF(0, 0, W, H), fp);
        // polvo flotando en la luz de la luna
        for (int i = 0; i < 22; i++) {
            float ph = (now / (11000f + i * 900) + i * 0.137f) % 1f;
            float v = 0.12f + 0.55f * ph;
            float u = 0.18f + (i * 37 % 40) / 100f + (v - 0.12f) * -0.35f + (float) Math.sin(now / 1500.0 + i) * 0.01f;
            int a = (int) (120 * Math.sin(ph * Math.PI));
            soft.setShader(null); soft.setColor((a << 24) | 0xCFE0FF);
            c.drawCircle(u * W, v * H, 1.6f + (i % 3), soft);
        }
        // la luz respira un poco
        int la = (int) (18 + 12 * Math.sin(now / 2100.0));
        soft.setColor((la << 24) | 0x8CB4FF);
        c.drawRect(0, 0, W, H * 0.70f, soft);
        // el vpet de la mesa: a veces un destello morado
        long t = now % 4600;
        if (t < 160 || (t > 260 && t < 330)) {
            float cx = 0.7825f * W, cy = 0.5075f * H;
            soft.setShader(new RadialGradient(cx, cy, W * 0.04f, 0xCCB04CFF, 0x00B04CFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, W * 0.04f, soft); soft.setShader(null);
        }
    }
}
