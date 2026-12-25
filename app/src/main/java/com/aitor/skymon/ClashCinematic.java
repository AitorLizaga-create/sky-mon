package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * Cinematica del prologo (antes del combate contra la Sombra), estilo Dragon Ball:
 *   1. En el espacio: se encienden las auras y se cruzan golpes cuatro veces por la pantalla.
 *   2. Choque de rayos (el cañon de Omegamon contra el rayo morado de la Sombra) que acaba en explosion.
 *   3. La Sombra sale del humo, golpea a Omegamon y lo manda a volar hasta la luna.
 *   4. La Sombra va tras el como una estrella fugaz negra.
 *   5. En la superficie lunar Omegamon la espera, se pone en guardia y la contiene: chocan.
 *   6. Plano de la luna desde lejos con el impacto en su superficie.
 *   7. Primer plano del choque, con las auras: aparece "¡AGUANTA!" y hay que pulsar muchas veces hasta llenar la
 *      barra; entonces un destello y empieza el combate.
 * "Saltar" lleva directamente al paso 7.
 */
final class ClashCinematic extends View {
    interface Done { void finished(); }

    // tiempos (ms)
    private static final long T_EX = 900, EX = 700;                 // intercambios de golpes
    private static final long T_CHARGE = 3700, T_BEAM = 4300, T_BOOM = 5900;
    private static final long T_SMASH = 6650, T_FLY_END = 7700;
    private static final long T_STAR = 7900, T_STAR_END = 9200;
    private static final long T_MOON = 9300, T_BRACE = 10500, T_CONTACT = 11000;
    private static final long T_WIDE = 11600, T_WIDE_HIT = 11750;
    private static final long T_HOLD = 13600, T_BUTTON = 14300;

    private final Done done;
    private final float d;
    private final CombatSheet omega;
    private final Bitmap moon, surface;
    private final Paint px = new Paint(), p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random(3);
    private long start = -1, last = -1, finishAt = -1;
    private float meter;                       // barra de "¡AGUANTA!" (0..1)
    private int taps;
    private long lastTap = -9999;
    private boolean finished;
    private final RectF rSkip = new RectF(), rButton = new RectF();
    // escombros de la superficie lunar
    private final float[] dbX = new float[40], dbY = new float[40], dbVX = new float[40], dbVY = new float[40], dbS = new float[40];
    private final long[] dbT = new long[40];
    private int dbN;

    ClashCinematic(Context c, Done done) {
        super(c);
        this.done = done;
        d = c.getResources().getDisplayMetrics().density;
        omega = CombatSheet.of(c, "Omegamon");
        moon = Data.bitmap(c, "tales/fondos/luna.png");
        surface = Data.bitmap(c, "tales/fondos/superficie_lunar.png");
        px.setFilterBitmap(false); px.setAntiAlias(false); px.setDither(false);
        t.setTypeface(Theme.font()); t.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Music.aura(getContext(), false); }

    // ------------------------------------------------------------------ eventos con sonido (al cruzar su momento)
    private void events(long a, long b) {
        Context c = getContext();
        if (cross(a, b, 300)) { Sfx.auraOn(c); Music.aura(c, true); }
        for (int i = 0; i < 4; i++) {
            long im = T_EX + i * EX + 230;
            if (cross(a, b, T_EX + i * EX)) Sfx.whoosh(c);
            if (cross(a, b, im)) { if (i % 2 == 0) Sfx.hit(c); else Sfx.crunch(c); Fx.large(c); }
        }
        if (cross(a, b, T_CHARGE)) Sfx.auraOn(c);
        if (cross(a, b, T_BEAM)) { Sfx.beam(c); Sfx.clash(c); }
        if (cross(a, b, T_BEAM + 700)) Sfx.beam(c);
        if (cross(a, b, T_BOOM)) { Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_SMASH)) { Sfx.hit(c); Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_SMASH + 60)) Sfx.whoosh(c);
        if (cross(a, b, T_STAR)) Sfx.whoosh(c);
        if (cross(a, b, T_BRACE)) Sfx.auraOn(c);
        if (cross(a, b, T_CONTACT)) { Sfx.bigboom(c); Sfx.clash(c); Fx.large(c); }
        if (cross(a, b, T_WIDE_HIT + 250)) Sfx.bigboom(c);
        if (cross(a, b, T_HOLD)) { Sfx.clash(c); Sfx.auraOn(c); Music.aura(c, true); }
    }

    private static boolean cross(long a, long b, long at) { return a < at && b >= at; }

    // ------------------------------------------------------------------ dibujo
    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (start < 0) { start = now; last = -1; }
        long T = now - start;
        events(last, T);
        float dt = last < 0 ? 0 : Math.min(0.05f, (T - last) / 1000f);
        last = T;
        int W = getWidth(), H = getHeight();
        c.drawColor(0xFF000000);

        float shake = shakeAt(T);
        c.save();
        if (shake > 0 && !Fx.reduceShake(getContext())) c.translate((rnd.nextFloat() - 0.5f) * 2 * shake * d, (rnd.nextFloat() - 0.5f) * 2 * shake * d);
        if (T < T_MOON) drawSpace(c, W, H, T);
        else if (T < T_WIDE) drawSurfaceArrival(c, W, H, T, dt);
        else if (T < T_HOLD) drawWide(c, W, H, T);
        else drawHold(c, W, H, T, dt, now);
        c.restore();

        // destellos a pantalla completa
        float fl = flashAt(T, now);
        if (fl > 0) {
            if (Fx.reduceFlash(getContext())) fl *= 0.35f;
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (255 * Math.min(1, fl)) << 24) | 0xFFFFFF);
            c.drawRect(0, 0, W, H, p);
        }
        // barras de cine
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);
        float bar = H * 0.06f;
        c.drawRect(0, 0, W, bar, p); c.drawRect(0, H - bar, W, H, p);
        // saltar
        if (T < T_HOLD) {
            t.setTextSize(13 * d); t.setColor(0xAAFFFFFF); t.setTextAlign(Paint.Align.RIGHT);
            c.drawText("Saltar ▶▶", W - 14 * d, bar - 12 * d + 26 * d, t);
            rSkip.set(W - 110 * d, bar, W, bar + 44 * d);
            t.setTextAlign(Paint.Align.CENTER);
        } else rSkip.setEmpty();

        if (finishAt > 0 && now - finishAt > 700 && !finished) {
            finished = true;
            Music.aura(getContext(), false);
            done.finished();
            return;
        }
        if (!finished) postInvalidateOnAnimation();
    }

    private float shakeAt(long T) {
        float s = 0;
        for (int i = 0; i < 4; i++) s = Math.max(s, decay(T, T_EX + i * EX + 230, 260, 9));
        if (T >= T_BEAM && T < T_BOOM) s = Math.max(s, 3.5f);
        s = Math.max(s, decay(T, T_BOOM, 600, 16));
        s = Math.max(s, decay(T, T_SMASH, 350, 14));
        s = Math.max(s, decay(T, T_CONTACT, 600, 18));
        s = Math.max(s, decay(T, T_WIDE_HIT + 250, 400, 6));
        if (T >= T_HOLD) s = Math.max(s, 3 + 5 * meter + decay(SystemClock.uptimeMillis(), lastTap, 140, 6));
        return s;
    }

    private float flashAt(long T, long now) {
        float f = 0;
        for (int i = 0; i < 4; i++) f = Math.max(f, decay(T, T_EX + i * EX + 230, 90, 0.55f));
        f = Math.max(f, decay(T, T_BOOM, 500, 1));
        f = Math.max(f, decay(T, T_SMASH, 140, 0.7f));
        f = Math.max(f, decay(T, T_CONTACT, 420, 1));
        if (finishAt > 0) f = Math.max(f, Math.min(1, (now - finishAt) / 250f));
        return f;
    }

    private static float decay(long T, long at, long len, float amp) {
        if (T < at || T > at + len) return 0;
        float k = 1 - (T - at) / (float) len;
        return amp * k * k;
    }

    private static float ease(float f) { f = Math.max(0, Math.min(1, f)); return f * f * (3 - 2 * f); }
    private static float lerp(float a, float b, float f) { return a + (b - a) * f; }

    // ------------------------------------------------------------------ 1-4: espacio
    private void drawSpace(Canvas c, int W, int H, long T) {
        StoryFx.draw(c, "espacio", W, H, T + 10000, d);
        float mx = W * 0.80f, my = H * 0.17f, ms = W * 0.13f;        // la luna, pequeña al fondo
        drawMoon(c, mx, my, ms);
        float h = H * 0.17f;                                          // altura de los dos
        float oxH = W * 0.24f, sxH = W * 0.76f, gy = H * 0.62f;

        if (T < T_EX) {                                               // se encienden las auras
            float k = ease((T - 250) / 500f);
            aura(c, oxH, gy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, k);
            aura(c, sxH, gy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, k);
            omegaAt(c, "idle", omega.frameAt("idle", T, true), oxH, gy, h, true);
            ShadowFx.draw(c, sxH, gy, h, T, 255, 0, false);
            return;
        }
        if (T < T_CHARGE) {                                           // cuatro cruces de golpes
            int i = (int) ((T - T_EX) / EX);
            long e = (T - T_EX) % EX;
            float[][] meet = {{0.5f, 0.50f}, {0.36f, 0.36f}, {0.64f, 0.58f}, {0.5f, 0.42f}};
            float[][] homeO = {{0.24f, 0.62f}, {0.16f, 0.52f}, {0.22f, 0.32f}, {0.30f, 0.70f}, {0.24f, 0.62f}};
            float[][] homeS = {{0.76f, 0.62f}, {0.80f, 0.30f}, {0.84f, 0.70f}, {0.72f, 0.40f}, {0.76f, 0.62f}};
            float mX = meet[i][0] * W, mY = meet[i][1] * H;
            float ox, oy, sx, sy; String oa; int of;
            if (e < 230) {                                            // se lanzan
                float k = ease(e / 230f);
                ox = lerp(homeO[i][0] * W, mX - W * 0.075f, k); oy = lerp(homeO[i][1] * H, mY + h * 0.5f, k);
                sx = lerp(homeS[i][0] * W, mX + W * 0.075f, k); sy = lerp(homeS[i][1] * H, mY + h * 0.5f, k);
                oa = "run"; of = omega.frameAt("run", e, true);
                speedLines(c, W, H, mX, mY, T, 0.6f * k);
                ghost(c, ox, oy, sx, sy, homeO[i][0] * W, homeO[i][1] * H, homeS[i][0] * W, homeS[i][1] * H, h, T);
            } else {                                                  // golpe y rebote
                float k = ease((e - 230) / 470f);
                ox = lerp(mX - W * 0.075f, homeO[i + 1][0] * W, k); oy = lerp(mY + h * 0.5f, homeO[i + 1][1] * H, k);
                sx = lerp(mX + W * 0.075f, homeS[i + 1][0] * W, k); sy = lerp(mY + h * 0.5f, homeS[i + 1][1] * H, k);
                oa = i % 2 == 0 ? "sword_air" : "sword";
                of = omega.frameAt(oa, (e - 230) + (i % 2 == 0 ? 120 : 420), false);
            }
            aura(c, ox, oy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, 0.9f);
            aura(c, sx, sy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 0.9f);
            omegaAt(c, oa, of, ox, oy, h, true);
            ShadowFx.draw(c, sx, sy, h, T, 255, 0, e >= 230 && e < 320);
            if (e >= 200) impact(c, mX, mY, e - 230, W * 0.16f, i % 2 == 0 ? 0xFFFFF0A0 : 0xFFD9A6FF);
            return;
        }
        if (T < T_SMASH) {                                            // rayos que chocan y explosion
            float charge = ease((T - T_CHARGE) / 600f);
            float spread = ease((T - T_CHARGE) / 400f);                  // se separan para el choque de rayos
            float ox = lerp(oxH, W * 0.13f, spread), sx = lerp(sxH, W * 0.88f, spread), oy = gy, sy = gy - H * 0.03f;
            aura(c, ox, oy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, 1 + charge * 0.6f);
            aura(c, sx, sy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1 + charge * 0.6f);
            int fire = 14;
            int of = T < T_BEAM ? Math.min(fire - 1, (int) ((T - T_CHARGE) / (600f / fire))) : fire + (int) ((T / 60) % 2);
            omegaAt(c, "cannon", of, ox, oy, h, true);
            ShadowFx.draw(c, sx, sy, h, T, 255, 0, false);
            float mzX = ox + h * 0.62f, mzY = oy - h * 0.66f;           // boca del cañon
            float shX = sx - h * 0.40f, shY = sy - h * 0.60f;           // manos de la Sombra
            if (T < T_BEAM) {
                orb(c, mzX, mzY, W * 0.03f * charge, 0xFFFFE9A0, T);
                orb(c, shX, shY, W * 0.035f * charge, 0xFF9B3BFF, T + 77);
            } else if (T < T_BOOM) {
                float e = T - T_BEAM;
                float meetX = W * 0.5f + (float) Math.sin(e / 230.0) * W * 0.07f + (float) Math.sin(e / 61.0) * W * 0.01f;
                float meetY = lerp(mzY, shY, (meetX - mzX) / Math.max(1, shX - mzX));
                beam(c, mzX, mzY, meetX, meetY, h * 0.34f, 0xFFFFD25A, T);
                beam(c, shX, shY, meetX, meetY, h * 0.36f, 0xFF8A2BE2, T + 33);
                ball(c, meetX, meetY, W * (0.07f + 0.015f * (float) Math.sin(e / 45.0)), T);
                for (int k = 0; k < 3; k++) lightning(c, meetX, meetY, meetX + (rnd.nextFloat() - 0.5f) * W * 0.4f, meetY + (rnd.nextFloat() - 0.5f) * H * 0.25f, k % 2 == 0 ? 0xFFFFF4C0 : 0xFFD7A8FF);
                speedLines(c, W, H, meetX, meetY, T, 0.5f);
            } else {
                smoke(c, W * 0.5f, H * 0.48f, T - T_BOOM, W);
            }
            return;
        }
        // la Sombra golpea a Omegamon y lo manda a la luna; luego va tras el como una estrella negra
        if (T < T_STAR) {
            float e = T - T_SMASH;
            smoke(c, W * 0.5f, H * 0.48f, T - T_BOOM, W);
            float sx = W * 0.40f, sy = H * 0.46f;
            float fly = ease((T - T_SMASH) / (float) (T_FLY_END - T_SMASH));
            if (T < T_FLY_END) {
                float sc = lerp(1, 0.05f, fly);
                float ox = lerp(W * 0.52f, mx, fly), oy = lerp(H * 0.60f, my + ms * 0.1f, fly);
                trail(c, W * 0.52f, H * 0.56f, ox, oy - h * sc * 0.5f, h * 0.25f * sc + 2 * d, 0xFFBFE4FF);
                c.save();
                c.rotate(e * 0.9f, ox, oy - h * sc * 0.5f);
                omegaAt(c, "hurt", 3, ox, oy, h * sc, true);
                c.restore();
            } else twinkle(c, mx - ms * 0.15f, my, 14 * d * (1 - (T - T_FLY_END) / 200f), 0xFFFFFFFF);
            if (T < T_SMASH) {
                float k = ease((T - (T_SMASH - 350)) / 350f);
                ShadowFx.draw(c, sx, sy, h, T, (int) (255 * k), (1 - k) * 10 * d, false);
            } else ShadowFx.draw(c, sx + W * 0.05f, sy, h, T, 255, 0, false);
            if (T >= T_SMASH - 30) impact(c, W * 0.50f, H * 0.52f, T - T_SMASH, W * 0.22f, 0xFFE2B6FF);
            return;
        }
        // estrella fugaz negra hacia la luna
        float k = ease((T - T_STAR) / (float) (T_STAR_END - T_STAR));
        float hx = lerp(W * 0.45f, mx, k), hy = lerp(H * 0.46f, my, k);
        if (T < T_STAR_END) {
            ShadowFx.draw(c, lerp(W * 0.45f, hx, Math.min(1, k * 4)), lerp(H * 0.50f, hy, Math.min(1, k * 4)), h * lerp(1, 0.05f, Math.min(1, k * 1.4f)), T, (int) (255 * Math.max(0, 1 - k * 3)), 0, false);
            blackStar(c, W * 0.45f, H * 0.46f, hx, hy, lerp(1, 0.25f, k), T);
        } else twinkle(c, mx - ms * 0.1f, my + ms * 0.05f, 16 * d * (1 - (T - T_STAR_END) / 100f), 0xFFD9A0FF);
    }

    // ------------------------------------------------------------------ 5: llegada a la superficie lunar
    private void drawSurfaceArrival(Canvas c, int W, int H, long T, float dt) {
        drawSurface(c, W, H, T);
        float gy = H * 0.84f, h = H * 0.24f, ox = W * 0.36f;
        boolean braced = T >= T_BRACE;
        float aK = braced ? 1.2f + 0.3f * ease((T - T_BRACE) / 300f) : 0.45f;
        aura(c, ox, gy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, aK);
        String a = braced ? "stop" : "idle";
        int f = braced ? omega.frameAt("stop", T - T_BRACE, false) : omega.frameAt("idle", T, true);
        if (T >= T_CONTACT) { a = "sword"; f = 2; }
        omegaAt(c, a, f, ox, gy, h, true);
        // la estrella negra baja desde arriba a la derecha
        long s0 = T_MOON + 700;
        if (T >= s0) {
            float k = Math.min(1, (T - s0) / (float) (T_CONTACT - s0));
            float e = k * k;
            float hx = lerp(W * 0.95f, ox + h * 0.55f, e), hy = lerp(H * 0.10f, gy - h * 0.55f, e);
            if (T < T_CONTACT) blackStar(c, W * 1.1f, H * -0.05f, hx, hy, lerp(0.25f, 1.3f, e), T);
            else {
                float sx = ox + h * 0.75f, sy = gy - h * 0.02f;
                aura(c, sx, sy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.4f);
                ShadowFx.draw(c, sx, sy, h, T, 255, 0, false);
                ball(c, ox + h * 0.42f, gy - h * 0.55f, W * 0.07f, T);
                impact(c, ox + h * 0.42f, gy - h * 0.55f, T - T_CONTACT, W * 0.35f, 0xFFFFFFFF);
                if (T - T_CONTACT < 40 && dbN == 0) burstDebris(ox + h * 0.42f, gy, T, W);
            }
        }
        debris(c, T, dt, gy);
    }

    // ------------------------------------------------------------------ 6: la luna desde lejos
    private void drawWide(Canvas c, int W, int H, long T) {
        StoryFx.draw(c, "espacio", W, H, T + 10000, d);
        float zoom = 1 + 0.06f * ease((T - T_WIDE) / 2000f);
        float cx = W * 0.5f, cy = H * 0.45f, ms = W * 0.72f * zoom;
        drawMoon(c, cx, cy, ms);
        float ix = cx - ms * 0.12f, iy = cy + ms * 0.08f;
        long e = T - T_WIDE_HIT;
        if (e >= 0) {
            float k = Math.min(1, e / 900f);
            // destello y onda que sale de la luna
            p.setStyle(Paint.Style.FILL);
            float fk = Math.min(1, e / 1400f);
            p.setShader(new RadialGradient(ix, iy, ms * 0.55f * (0.35f + fk), ((int) (255 * (1 - fk)) << 24) | 0xFFFFFF, 0x00C890FF, Shader.TileMode.CLAMP));
            c.drawCircle(ix, iy, ms * 0.55f * (0.35f + fk), p); p.setShader(null);
            p.setColor(((int) (255 * Math.max(0, 1 - e / 500f)) << 24) | 0xFFFFFF);
            c.drawCircle(ix, iy, ms * 0.06f * (1 + e / 300f), p);
            twinkle(c, ix, iy, ms * 0.45f * Math.max(0, 1 - e / 700f), 0xFFFFFFFF);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(6 * d * (1 - k) + 1);
            p.setColor(((int) (220 * (1 - k)) << 24) | 0xD9A0FF);
            c.drawCircle(ix, iy, ms * 0.9f * k, p);
            p.setColor(((int) (160 * (1 - k)) << 24) | 0xFFFFFF);
            c.drawCircle(ix, iy, ms * 0.6f * k, p);
            p.setStyle(Paint.Style.FILL);
            // polvo que se levanta
            for (int i = 0; i < 26; i++) {
                double a = i * 0.8 + 0.3;
                float r = ms * 0.05f + ms * 0.22f * ease(e / 1400f) * (0.5f + (i * 37 % 10) / 10f);
                p.setColor(((int) (150 * Math.max(0, 1 - e / 1800f)) << 24) | 0xC8C8D8);
                c.drawCircle(ix + (float) Math.cos(a) * r, iy + (float) Math.sin(a) * r * 0.6f, ms * 0.012f + i % 3 * d, p);
            }
        }
    }

    // ------------------------------------------------------------------ 7: el choque y "¡AGUANTA!"
    private void drawHold(Canvas c, int W, int H, long T, float dt, long now) {
        if (finishAt < 0) meter = Math.max(0, meter - dt * 0.10f);
        drawSurface(c, W, H, T);
        float gy = H * 0.80f, h = Math.min(H * 0.27f, W * 0.62f);
        float push = (meter - 0.35f) * W * 0.12f;
        float cxm = W * 0.56f + push, ox = cxm - h * 0.40f, sx = cxm + h * 0.36f;
        float pump = 1.4f + 0.5f * meter + decay(now, lastTap, 160, 0.4f);
        aura(c, ox, gy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, pump);
        aura(c, sx, gy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.6f + 0.2f * (float) Math.sin(T / 300.0));
        speedLines(c, W, H, cxm, gy - h * 0.5f, T, 0.55f);
        cracks(c, cxm, gy, W, T);
        omegaAt(c, "sword", 2 + (int) ((T / 90) % 2), ox, gy, h, true);
        ShadowFx.draw(c, sx, gy, h, T, 255, 0, now - lastTap < 60);
        float bx = cxm - h * 0.02f, by = gy - h * 0.55f;
        ball(c, bx, by, W * (0.08f + 0.02f * meter), T);
        for (int k = 0; k < 4; k++) lightning(c, bx, by, bx + (rnd.nextFloat() - 0.5f) * W * 0.6f, by + (rnd.nextFloat() - 0.7f) * H * 0.3f, k % 2 == 0 ? 0xFFFFF4C0 : 0xFFD7A8FF);
        if (rnd.nextFloat() < 0.25f) addDebris(bx + (rnd.nextFloat() - 0.5f) * W * 0.5f, gy, T, W, false);
        debris(c, T, dt, gy);
        if (now - lastTap < 200) impact(c, bx, by, now - lastTap, W * 0.12f, 0xFFFFFFFF);

        if (T >= T_BUTTON && finishAt < 0) {
            float k = ease((T - T_BUTTON) / 300f);
            float bw = W * 0.62f, bh = 62 * d, bcx = W * 0.5f, bcy = H - H * 0.06f - 54 * d;
            float pulse = 1 + 0.05f * (float) Math.sin(T / 110.0) + decay(now, lastTap, 120, 0.08f);
            rButton.set(bcx - bw / 2, bcy - bh / 2, bcx + bw / 2, bcy + bh / 2);
            c.save();
            c.scale(pulse * k, pulse * k, bcx, bcy);
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(0xCC1A0E30); c.drawRoundRect(rButton, 18 * d, 18 * d, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(0xFFFFE070);
            c.drawRoundRect(rButton, 18 * d, 18 * d, p);
            t.setTextSize(28 * d); t.setColor(0xFFFFFFFF);
            c.drawText("¡AGUANTA!", bcx, bcy + 10 * d, t);
            c.restore();
            // barra
            float mw = W * 0.70f, mh = 12 * d, mtop = rButton.top - 26 * d;
            p.setStyle(Paint.Style.FILL); p.setColor(0x99000000);
            c.drawRoundRect(new RectF(bcx - mw / 2, mtop, bcx + mw / 2, mtop + mh), mh / 2, mh / 2, p);
            p.setShader(new LinearGradient(bcx - mw / 2, 0, bcx + mw / 2, 0, 0xFFFFE070, 0xFFFFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(bcx - mw / 2, mtop, bcx - mw / 2 + mw * meter, mtop + mh), mh / 2, mh / 2, p);
            p.setShader(null);
            t.setTextSize(12 * d); t.setColor(0xCCFFFFFF);
            c.drawText("¡Pulsa muchas veces!", bcx, mtop - 8 * d, t);
        } else rButton.setEmpty();
    }

    // ------------------------------------------------------------------ toques
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN && e.getActionMasked() != MotionEvent.ACTION_POINTER_DOWN) return true;
        long now = SystemClock.uptimeMillis();
        long T = start < 0 ? 0 : now - start;
        float x = e.getX(e.getActionIndex()), y = e.getY(e.getActionIndex());
        if (rSkip.contains(x, y) && T < T_HOLD) {              // saltar hasta el choque final
            start = now - T_HOLD + 1; last = T_HOLD - 1;
            Music.aura(getContext(), true);
            return true;
        }
        if (T >= T_BUTTON && finishAt < 0) {                    // vale tocar en cualquier sitio, el boton es la guia
            meter = Math.min(1, meter + 0.075f);
            lastTap = now;
            Sfx.mash(getContext(), taps++);
            if (meter >= 1) { finishAt = now; Sfx.limitMax(getContext()); Sfx.crystal(getContext()); Fx.large(getContext()); }
        }
        return true;
    }

    // ------------------------------------------------------------------ piezas
    private void omegaAt(Canvas c, String anim, int f, float x, float footY, float h, boolean right) {
        if (omega == null) return;
        omega.draw(getContext(), c, anim, f, x, footY, h, right, px);
    }

    private void drawMoon(Canvas c, float cx, float cy, float size) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, size * 0.95f, 0x557A9CFF, 0x007A9CFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, size * 0.95f, p); p.setShader(null);
        if (moon != null) c.drawBitmap(moon, null, new RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2), px);
    }

    private void drawSurface(Canvas c, int W, int H, long T) {
        if (surface == null) { c.drawColor(0xFF0B0E18); return; }
        float sc = Math.max(W / (float) surface.getWidth(), H / (float) surface.getHeight());
        float sw = surface.getWidth() * sc, sh = surface.getHeight() * sc;
        float left = (W - sw) / 2 - (sw - W) * 0.15f;
        c.drawBitmap(surface, null, new RectF(left, H - sh, left + sw, H), px);
    }

    /** Aura estilo Dragon Ball: lenguas de fuego que suben alrededor del cuerpo, brillo dentro y un borde claro. */
    private void aura(Canvas c, float cx, float footY, float h, int col, int core, long T, float power) {
        if (power <= 0.01f) return;
        float cy = footY - h * 0.48f, rx = h * 0.40f * (0.9f + 0.15f * power), ry = h * 0.56f * (0.9f + 0.1f * power);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, ry * 1.3f, ((int) (90 * Math.min(1, power)) << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, ry * 1.3f, p);
        p.setShader(null);
        for (int layer = 0; layer < 2; layer++) {
            int lc = layer == 0 ? col : core;
            float s = layer == 0 ? 1f : 0.72f;
            int alpha = (int) ((layer == 0 ? 120 : 150) * Math.min(1, power));
            p.setColor((alpha << 24) | (lc & 0xFFFFFF));
            for (int i = 0; i < 16; i++) {
                double a = Math.PI * 2 * i / 16;
                float bx = cx + (float) Math.cos(a) * rx * s, by = cy + (float) Math.sin(a) * ry * s * 0.9f;
                float fl = 0.55f + 0.45f * (float) Math.sin(T / 70.0 + i * 1.9 + layer);
                float len = h * (0.18f + 0.22f * fl) * (0.7f + 0.3f * power) * s;
                float lean = (float) Math.cos(a) * h * 0.06f;
                float w2 = h * 0.07f * s;
                Path f = new Path();
                f.moveTo(bx - w2, by);
                f.quadTo(bx - w2 * 0.6f + lean * 0.5f, by - len * 0.6f, bx + lean, by - len);
                f.quadTo(bx + w2 * 0.6f + lean * 0.5f, by - len * 0.6f, bx + w2, by);
                f.close();
                c.drawPath(f, p);
            }
            c.drawOval(new RectF(cx - rx * s * 0.95f, cy - ry * s * 0.95f, cx + rx * s * 0.95f, cy + ry * s * 0.95f), p);
        }
        if (power > 1.1f && rnd.nextFloat() < 0.35f)                  // chispas electricas cuando va a tope
            lightning(c, cx + (rnd.nextFloat() - 0.5f) * rx * 2, cy - ry, cx + (rnd.nextFloat() - 0.5f) * rx * 2, cy + ry * 0.6f, core);
    }

    private void impact(Canvas c, float x, float y, long e, float size, int col) {
        if (e < 0 || e > 380) return;
        float k = e / 380f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(((int) (255 * (1 - k)) << 24) | 0xFFFFFF);
        c.drawCircle(x, y, size * 0.25f * (1 - k * 0.5f), p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, 6 * d * (1 - k)));
        p.setColor(((int) (230 * (1 - k)) << 24) | (col & 0xFFFFFF));
        c.drawCircle(x, y, size * (0.2f + 0.9f * k), p);
        p.setStrokeWidth(Math.max(1, 3 * d * (1 - k)));
        for (int i = 0; i < 12; i++) {                                // rayos de luz
            double a = i * Math.PI / 6 + e * 0.002;
            float r0 = size * 0.15f, r1 = size * (0.5f + 0.6f * k) * (i % 2 == 0 ? 1.2f : 0.8f);
            c.drawLine(x + (float) Math.cos(a) * r0, y + (float) Math.sin(a) * r0, x + (float) Math.cos(a) * r1, y + (float) Math.sin(a) * r1, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void speedLines(Canvas c, int W, int H, float cx, float cy, long T, float alpha) {
        if (alpha <= 0) return;
        Random r = new Random(T / 50);
        p.setStyle(Paint.Style.STROKE);
        float R = (float) Math.hypot(W, H);
        for (int i = 0; i < 46; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            float r1 = R * (0.35f + 0.25f * r.nextFloat());
            p.setStrokeWidth((1 + r.nextFloat() * 2.5f) * d);
            p.setColor(((int) (120 * alpha) << 24) | 0xFFFFFF);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, cx + (float) Math.cos(a) * R, cy + (float) Math.sin(a) * R, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Estelas de los dos al lanzarse (imagenes fantasma). */
    private void ghost(Canvas c, float ox, float oy, float sx, float sy, float ox0, float oy0, float sx0, float sy0, float h, long T) {
        for (int g = 1; g <= 2; g++) {
            float k = g * 0.18f;
            px.setAlpha(70 / g);
            omegaAt(c, "run", omega != null ? omega.frameAt("run", T, true) : 0, lerp(ox, ox0, k), lerp(oy, oy0, k), h, true);
            px.setAlpha(255);
            ShadowFx.draw(c, lerp(sx, sx0, k), lerp(sy, sy0, k), h, T, 70 / g, 0, false);
        }
    }

    private void orb(Canvas c, float x, float y, float r, int col, long T) {
        if (r <= 0.5f) return;
        float pr = r * (1 + 0.15f * (float) Math.sin(T / 40.0));
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, pr * 2.2f, (0xC0 << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, pr * 2.2f, p); p.setShader(null);
        p.setColor(0xFFFFFFFF); c.drawCircle(x, y, pr * 0.6f, p);
    }

    private void beam(Canvas c, float x0, float y0, float x1, float y1, float thick, int col, long T) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 1) return;
        float ang = (float) Math.toDegrees(Math.atan2(y1 - y0, x1 - x0));
        c.save();
        c.rotate(ang, x0, y0);
        for (int layer = 0; layer < 3; layer++) {
            float th = thick * (layer == 0 ? 1.6f : layer == 1 ? 1f : 0.45f);
            int cc = layer == 0 ? ((0x55 << 24) | (col & 0xFFFFFF)) : layer == 1 ? col : 0xFFFFFFFF;
            Path pa = new Path();
            pa.moveTo(x0, y0 - th * 0.3f);
            int n = 14;
            for (int i = 1; i <= n; i++) {
                float f = i / (float) n, w = th / 2 * (0.85f + 0.15f * (float) Math.sin(T / 30.0 + i * 1.3 + layer));
                pa.lineTo(x0 + len * f, y0 - w * Math.min(1, f * 4));
            }
            for (int i = n; i >= 1; i--) {
                float f = i / (float) n, w = th / 2 * (0.85f + 0.15f * (float) Math.sin(T / 33.0 + i * 1.7 + layer));
                pa.lineTo(x0 + len * f, y0 + w * Math.min(1, f * 4));
            }
            pa.lineTo(x0, y0 + th * 0.3f);
            pa.close();
            p.setStyle(Paint.Style.FILL); p.setColor(cc);
            c.drawPath(pa, p);
        }
        c.restore();
    }

    /** Bola de energia donde chocan dos fuerzas: palpita y suelta chispas. */
    private void ball(Canvas c, float x, float y, float r, long T) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, r * 2.4f, 0xAAE8C8FF, 0x00B080FF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r * 2.4f, p);
        p.setShader(new RadialGradient(x, y, r, 0xFFFFFFFF, 0x00FFF0C0, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
        Random rr = new Random(T / 40);
        for (int i = 0; i < 14; i++) {
            double a = rr.nextDouble() * Math.PI * 2;
            float r0 = r * 0.6f, r1 = r * (1.2f + rr.nextFloat() * 1.6f);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((1 + rr.nextFloat() * 2) * d);
            p.setColor(i % 2 == 0 ? 0xFFFFF6D0 : 0xFFE0B8FF);
            c.drawLine(x + (float) Math.cos(a) * r0, y + (float) Math.sin(a) * r0, x + (float) Math.cos(a) * r1, y + (float) Math.sin(a) * r1, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void lightning(Canvas c, float x0, float y0, float x1, float y1, int col) {
        Path pa = new Path();
        pa.moveTo(x0, y0);
        int n = 7;
        float nx = -(y1 - y0), ny = x1 - x0, nl = (float) Math.hypot(nx, ny);
        if (nl < 1) return;
        nx /= nl; ny /= nl;
        float amp = nl * 0.08f;
        for (int i = 1; i < n; i++) {
            float f = i / (float) n, o = (rnd.nextFloat() - 0.5f) * 2 * amp;
            pa.lineTo(x0 + (x1 - x0) * f + nx * o, y0 + (y1 - y0) * f + ny * o);
        }
        pa.lineTo(x1, y1);
        p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(5 * d); p.setColor((0x55 << 24) | (col & 0xFFFFFF)); c.drawPath(pa, p);
        p.setStrokeWidth(1.6f * d); p.setColor(0xFFFFFFFF); c.drawPath(pa, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void smoke(Canvas c, float x, float y, long e, int W) {
        if (e < 0) return;
        float k = Math.min(1, e / 700f), fade = Math.max(0, 1 - Math.max(0, e - 700) / 900f);
        Random r = new Random(9);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 22; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            float dist = W * (0.05f + 0.35f * r.nextFloat()) * ease(k);
            float rad = W * (0.08f + 0.08f * r.nextFloat()) * (0.5f + k);
            int g = 110 + r.nextInt(60);
            int col = i % 4 == 0 ? 0x7A5A9A : (g << 16) | (g << 8) | Math.min(255, g + 25);
            float px0 = x + (float) Math.cos(a) * dist, py0 = y + (float) Math.sin(a) * dist * 0.7f;
            p.setShader(new RadialGradient(px0, py0, rad, ((int) (190 * fade) << 24) | col, col, Shader.TileMode.CLAMP));
            c.drawCircle(px0, py0, rad, p);
            p.setShader(null);
        }
    }

    private void trail(Canvas c, float x0, float y0, float x1, float y1, float w, int col) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(x0, y0, x1, y1, col & 0xFFFFFF, (0xDD << 24) | (col & 0xFFFFFF), Shader.TileMode.CLAMP));
        p.setStrokeWidth(w); c.drawLine(x0, y0, x1, y1, p);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
    }

    private void twinkle(Canvas c, float x, float y, float r, int col) {
        if (r <= 0) return;
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        c.drawRect(x - r, y - d, x + r, y + d, p);
        c.drawRect(x - d, y - r, x + d, y + r, p);
        p.setShader(new RadialGradient(x, y, r, (0xAA << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p); p.setShader(null);
    }

    /** Estrella fugaz negra: nucleo oscuro con brillo morado y cola. */
    private void blackStar(Canvas c, float x0, float y0, float hx, float hy, float sc, long T) {
        float dx = hx - x0, dy = hy - y0, l = (float) Math.hypot(dx, dy);
        if (l < 1) return;
        float tl = Math.min(l, getWidth() * 0.45f * sc + 20 * d);
        float tx = hx - dx / l * tl, ty = hy - dy / l * tl;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(tx, ty, hx, hy, 0x009B3BFF, 0xCC9B3BFF, Shader.TileMode.CLAMP));
        p.setStrokeWidth(18 * d * sc); c.drawLine(tx, ty, hx, hy, p);
        p.setShader(new LinearGradient(tx, ty, hx, hy, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP));
        p.setStrokeWidth(8 * d * sc); c.drawLine(tx, ty, hx, hy, p);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        float pr = 22 * d * sc * (0.85f + 0.15f * (float) Math.sin(T / 50.0));
        p.setShader(new RadialGradient(hx, hy, pr * 1.8f, 0xCCB04CFF, 0x00B04CFF, Shader.TileMode.CLAMP));
        c.drawCircle(hx, hy, pr * 1.8f, p); p.setShader(null);
        p.setColor(0xFF050008); c.drawCircle(hx, hy, pr * 0.55f, p);
        if (rnd.nextFloat() < 0.5f) lightning(c, hx, hy, hx + (rnd.nextFloat() - 0.5f) * pr * 4, hy + (rnd.nextFloat() - 0.5f) * pr * 4, 0xFFD9A0FF);
    }

    private void cracks(Canvas c, float cx, float gy, int W, long T) {
        Random r = new Random(5);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * d); p.setColor(0xCC20242E);
        for (int i = 0; i < 9; i++) {
            float x = cx, y = gy - 4 * d, a = (float) (Math.PI + r.nextFloat() * Math.PI);
            Path pa = new Path(); pa.moveTo(x, y);
            for (int s = 0; s < 5; s++) {
                a += (r.nextFloat() - 0.5f) * 0.8f;
                float len = W * 0.05f * (1 + meter);
                x += (float) Math.cos(a) * len; y -= (float) Math.sin(a) * len * 0.25f;
                pa.lineTo(x, y);
            }
            c.drawPath(pa, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private void burstDebris(float x, float gy, long T, int W) { for (int i = 0; i < 26; i++) addDebris(x, gy, T, W, true); }

    private void addDebris(float x, float gy, long T, int W, boolean burst) {
        int i = dbN < dbX.length ? dbN++ : rnd.nextInt(dbX.length);
        dbX[i] = x + (rnd.nextFloat() - 0.5f) * W * 0.1f; dbY[i] = gy - 4 * d;
        dbVX[i] = (rnd.nextFloat() - 0.5f) * W * (burst ? 1.4f : 0.3f);
        dbVY[i] = -(burst ? 0.6f + rnd.nextFloat() : 0.25f + rnd.nextFloat() * 0.4f) * W;
        dbS[i] = (2 + rnd.nextFloat() * 5) * d; dbT[i] = T;
    }

    private void debris(Canvas c, long T, float dt, float gy) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < dbN; i++) {
            if (T - dbT[i] > 1800) continue;
            dbVY[i] += getWidth() * 1.2f * dt * (T >= T_HOLD ? -0.35f : 1);   // en el choque final suben (como en Dragon Ball)
            dbX[i] += dbVX[i] * dt; dbY[i] += dbVY[i] * dt;
            int a = (int) (255 * Math.max(0, 1 - (T - dbT[i]) / 1800f));
            p.setColor((a << 24) | 0x9A9AA8);
            c.drawRect(dbX[i] - dbS[i], dbY[i] - dbS[i], dbX[i] + dbS[i], dbY[i] + dbS[i], p);
        }
    }
}
