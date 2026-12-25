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
 *   1. En el espacio se encienden las auras.
 *   2. Persecucion: se golpean, uno escapa, el otro lo busca... por un espacio mas grande que la pantalla; la camara
 *      los sigue (y se aleja un poco si se separan mucho).
 *   3. Choque de rayos (el cañon de Omegamon contra el rayo morado de la Sombra) que acaba en explosion.
 *   4. La Sombra golpea a Omegamon de izquierda a derecha: sale disparado, la camara lo sigue y se estrella en la luna.
 *   5. Con la luna de lado, la Sombra llega como estrella fugaz negra: "pumb" y brillo en el impacto.
 *   6. "¡AGUANTA!": hay que pulsar muchas veces; cada 4 s la camara se acerca un paso (la luna, el impacto, la
 *      superficie de lejos y por fin los dos chocando) y, con la barra llena, un destello y empieza el combate.
 * "Saltar" lleva directamente al paso 6.
 */
final class ClashCinematic extends View {
    interface Done { void finished(); }

    // tiempos (ms)
    private static final long T_EX = 900, CHASE = 3600;
    private static final long T_CHARGE = T_EX + CHASE, T_BEAM = T_CHARGE + 600, T_BOOM = T_BEAM + 1600;
    private static final long T_SMASH = T_BOOM + 750, T_CRASH = T_SMASH + 1600;
    private static final long T_STAR = T_CRASH + 450, T_STAR_HIT = T_STAR + 1100;
    private static final long T_HOLD = T_STAR_HIT + 400, STAGE = 4000;
    // la luna en el mundo (en anchos de pantalla) y el punto del impacto en su borde
    private static final float MOON_X = 5.4f, MOON_R = 0.75f, CAM_MOON_X = 4.6f;

    private final Done done;
    private final float d;
    private final CombatSheet omega;
    private final Bitmap moon, surface;
    private final Paint px = new Paint(), p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random(3);
    private long start = -1, last = -1, finishAt = -1;
    private float meter;
    private int taps;
    private long lastTap = -9999;
    private boolean finished;
    private final RectF rSkip = new RectF(), rButton = new RectF();
    // camara del mundo
    private float camX = -1, camY, camZ = 1, camVX;
    // estrellas con profundidad (para notar que la camara se mueve)
    private final float[] stX = new float[150], stY = new float[150], stD = new float[150];
    // escombros
    private final float[] dbX = new float[40], dbY = new float[40], dbVX = new float[40], dbVY = new float[40], dbS = new float[40];
    private final long[] dbT = new long[40];
    private int dbN;

    // persecucion: posiciones clave (ms, x en anchos, y en altos) de Omegamon y de la Sombra
    private static final float[][] KO = {
            {0, 0.24f, 0.62f}, {280, 0.44f, 0.58f}, {600, 0.36f, 0.68f}, {900, 1.05f, 0.30f}, {1150, 1.47f, 0.17f},
            {1500, 1.56f, 0.20f}, {1800, 1.12f, 0.80f}, {2100, 0.99f, 0.80f}, {2450, 0.50f, 0.26f}, {2750, 0.56f, 0.40f},
            {2900, 0.60f, 0.36f}, {3050, 0.55f, 0.42f}, {3350, 0.24f, 0.62f}, {3600, 0.24f, 0.62f}};
    private static final float[][] KS = {
            {0, 0.76f, 0.62f}, {280, 0.56f, 0.58f}, {600, 1.25f, 0.20f}, {900, 1.55f, 0.10f}, {1150, 1.58f, 0.15f},
            {1500, 1.18f, 0.95f}, {1800, 0.68f, 0.86f}, {2100, 0.86f, 0.79f}, {2450, 0.74f, 0.44f}, {2750, 0.67f, 0.40f},
            {2900, 0.70f, 0.37f}, {3050, 0.66f, 0.43f}, {3350, 0.76f, 0.62f}, {3600, 0.76f, 0.62f}};
    // golpes: ms, x, y (en el mundo), quien pega (0 Omegamon, 1 la Sombra)
    private static final float[][] HITS = {
            {280, 0.50f, 0.50f, 0}, {1150, 1.53f, 0.11f, 0}, {2100, 0.93f, 0.72f, 1},
            {2750, 0.62f, 0.33f, 0}, {2900, 0.65f, 0.29f, 1}, {3050, 0.61f, 0.35f, 0}};

    ClashCinematic(Context c, Done done) {
        super(c);
        this.done = done;
        d = c.getResources().getDisplayMetrics().density;
        omega = CombatSheet.of(c, "Omegamon");
        moon = Data.bitmap(c, "tales/fondos/luna.png");
        surface = Data.bitmap(c, "tales/fondos/superficie_lunar.png");
        px.setFilterBitmap(false); px.setAntiAlias(false); px.setDither(false);
        t.setTypeface(Theme.font()); t.setTextAlign(Paint.Align.CENTER);
        Random r = new Random(11);
        for (int i = 0; i < stX.length; i++) { stX[i] = r.nextFloat(); stY[i] = r.nextFloat(); stD[i] = 0.15f + r.nextFloat() * 0.85f; }
        setClickable(true);
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Music.aura(getContext(), false); }

    // ------------------------------------------------------------------ sonidos en su momento
    private void events(long a, long b) {
        Context c = getContext();
        if (cross(a, b, 300)) { Sfx.auraOn(c); Music.aura(c, true); }
        for (float[] h : HITS) {
            long at = T_EX + (long) h[0];
            if (cross(a, b, at - 220)) Sfx.whoosh(c);
            if (cross(a, b, at)) { if (h[3] == 0) Sfx.hit(c); else Sfx.crunch(c); Fx.large(c); }
        }
        if (cross(a, b, T_CHARGE)) Sfx.auraOn(c);
        if (cross(a, b, T_BEAM)) { Sfx.beam(c); Sfx.clash(c); }
        if (cross(a, b, T_BEAM + 700)) Sfx.beam(c);
        if (cross(a, b, T_BOOM)) { Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_SMASH)) { Sfx.hit(c); Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_SMASH + 80)) Sfx.whoosh(c);
        if (cross(a, b, T_CRASH)) { Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_STAR)) Sfx.whoosh(c);
        if (cross(a, b, T_STAR_HIT)) { Sfx.bigboom(c); Sfx.clash(c); Fx.large(c); }
        for (int k = 0; k < 4; k++) if (cross(a, b, T_HOLD + k * STAGE)) { Sfx.auraOn(c); if (k > 0) Sfx.clash(c); }
        if (cross(a, b, T_HOLD)) Music.aura(c, true);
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

        float shake = shakeAt(T, now);
        c.save();
        if (shake > 0 && !Fx.reduceShake(getContext())) c.translate((rnd.nextFloat() - 0.5f) * 2 * shake * d, (rnd.nextFloat() - 0.5f) * 2 * shake * d);
        if (T < T_CHARGE) drawChase(c, W, H, T, dt);
        else if (T < T_SMASH - 350) drawBeams(c, W, H, T);
        else if (T < T_HOLD) drawToMoon(c, W, H, T, dt);
        else drawHold(c, W, H, T, dt, now);
        c.restore();

        float fl = flashAt(T, now);
        if (fl > 0) {
            if (Fx.reduceFlash(getContext())) fl *= 0.35f;
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (255 * Math.min(1, fl)) << 24) | 0xFFFFFF);
            c.drawRect(0, 0, W, H, p);
        }
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);       // barras de cine
        float bar = H * 0.06f;
        c.drawRect(0, 0, W, bar, p); c.drawRect(0, H - bar, W, H, p);
        if (T < T_HOLD) {
            t.setTextSize(13 * d); t.setColor(0xAAFFFFFF); t.setTextAlign(Paint.Align.RIGHT);
            c.drawText("Saltar ▶▶", W - 14 * d, bar + 14 * d, t);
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

    private float shakeAt(long T, long now) {
        float s = 0;
        for (float[] h : HITS) s = Math.max(s, decay(T, T_EX + (long) h[0], 260, 9));
        if (T >= T_BEAM && T < T_BOOM) s = Math.max(s, 3.5f);
        s = Math.max(s, decay(T, T_BOOM, 600, 16));
        s = Math.max(s, decay(T, T_SMASH, 350, 14));
        s = Math.max(s, decay(T, T_CRASH, 600, 16));
        s = Math.max(s, decay(T, T_STAR_HIT, 700, 18));
        if (T >= T_HOLD) s = Math.max(s, 2 + 4 * meter + decay(now, lastTap, 140, 5));
        return s;
    }

    private float flashAt(long T, long now) {
        float f = 0;
        for (float[] h : HITS) f = Math.max(f, decay(T, T_EX + (long) h[0], 90, 0.5f));
        f = Math.max(f, decay(T, T_BOOM, 500, 1));
        f = Math.max(f, decay(T, T_SMASH, 140, 0.7f));
        f = Math.max(f, decay(T, T_CRASH, 300, 0.8f));
        f = Math.max(f, decay(T, T_STAR_HIT, 260, 0.6f));
        f = Math.max(f, decay(T, T_HOLD + 2 * STAGE, 260, 1));        // corte a la superficie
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

    /** Posicion en la persecucion (x, y en el mundo, en pixeles). */
    private static float[] key(float[][] k, float ms, int W, int H) {
        if (ms <= k[0][0]) return new float[]{k[0][1] * W, k[0][2] * H};
        for (int i = 1; i < k.length; i++) if (ms <= k[i][0]) {
            float f = ease((ms - k[i - 1][0]) / (k[i][0] - k[i - 1][0]));
            return new float[]{lerp(k[i - 1][1], k[i][1], f) * W, lerp(k[i - 1][2], k[i][2], f) * H};
        }
        float[] e = k[k.length - 1];
        return new float[]{e[1] * W, e[2] * H};
    }

    /** Mueve la camara (suave) hacia un punto y un zoom. */
    private void follow(float tx, float ty, float tz, float dt, float speed, int W, int H) {
        if (camX < 0) { camX = tx; camY = ty; camZ = tz; return; }
        float k = 1 - (float) Math.exp(-dt * speed);
        float ox = camX;
        camX += (tx - camX) * k; camY += (ty - camY) * k; camZ += (tz - camZ) * k;
        camVX = dt > 0 ? (camX - ox) / dt : 0;
    }

    private void applyCam(Canvas c, int W, int H) {
        c.translate(W / 2f, H / 2f); c.scale(camZ, camZ); c.translate(-camX, -camY);
    }

    /** Espacio con estrellas a distintas distancias que se desplazan con la camara (y se estiran si va rapido). */
    private void spaceBg(Canvas c, int W, int H, long T) {
        StoryFx.draw(c, "espacio", W, H, T + 10000, d);
        float TW = 2f * W, TH = 2f * H, ox = camX - W / 2f, oy = camY - H / 2f;
        float streak = Math.min(W * 0.25f, Math.abs(camVX) * 0.05f);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < stX.length; i++) {
            float x = ((stX[i] * TW - ox * stD[i]) % TW + TW) % TW - W / 2f;
            float y = ((stY[i] * TH - oy * stD[i]) % TH + TH) % TH - H / 2f;
            if (x < -20 || x > W + 20 || y < -20 || y > H + 20) continue;
            int a = (int) (120 + 135 * stD[i]);
            float s = (1 + stD[i] * 1.8f) * d;
            p.setColor((a << 24) | 0xE6EEFF);
            if (streak > 4) {
                p.setStrokeWidth(s); p.setStyle(Paint.Style.STROKE);
                c.drawLine(x, y, x + Math.signum(camVX) * streak * stD[i], y, p);
                p.setStyle(Paint.Style.FILL);
            } else c.drawRect(x, y, x + s, y + s, p);
        }
    }

    // ------------------------------------------------------------------ 1-2: auras y persecucion
    private void drawChase(Canvas c, int W, int H, long T, float dt) {
        float ms = T - T_EX;
        float[] o = key(KO, ms, W, H), s = key(KS, ms, W, H);
        float[] o2 = key(KO, ms - 40, W, H), s2 = key(KS, ms - 40, W, H);
        float dist = (float) Math.hypot(o[0] - s[0], o[1] - s[1]);
        float tz = Math.max(0.62f, Math.min(1f, W * 0.72f / Math.max(1, dist)));
        float tx = (o[0] + s[0]) / 2, ty = (o[1] + s[1]) / 2 - H * 0.05f;
        if (T < T_EX) { tx = W / 2f; ty = H / 2f; tz = 1; }
        if (ms > CHASE - 500) { float k = ease((ms - (CHASE - 500)) / 400f); tx = lerp(tx, W / 2f, k); ty = lerp(ty, H / 2f, k); tz = lerp(tz, 1, k); }
        follow(tx, ty, tz, dt, 5.5f, W, H);
        spaceBg(c, W, H, T);
        c.save();
        applyCam(c, W, H);
        float h = H * 0.17f;
        float auraK = T < T_EX ? ease((T - 250) / 500f) : 0.95f;
        // estela si van rapido
        float ov = (float) Math.hypot(o[0] - o2[0], o[1] - o2[1]), sv = (float) Math.hypot(s[0] - s2[0], s[1] - s2[1]);
        if (ov > W * 0.02f) trail(c, o2[0] - (o[0] - o2[0]) * 3, o2[1] - h * 0.5f - (o[1] - o2[1]) * 3, o[0], o[1] - h * 0.5f, h * 0.18f, 0xFFFFF2B0);
        if (sv > W * 0.02f) trail(c, s2[0] - (s[0] - s2[0]) * 3, s2[1] - h * 0.5f - (s[1] - s2[1]) * 3, s[0], s[1] - h * 0.5f, h * 0.18f, 0xFF9B3BFF);
        aura(c, o[0], o[1], h, 0xFFFFF2B0, 0xFFFFFFFF, T, auraK);
        aura(c, s[0], s[1], h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, auraK);
        // animacion de Omegamon: corre si va rapido, espada cerca de su golpe, daño si le pegan
        String oa = "idle"; int of = omega != null ? omega.frameAt("idle", T, true) : 0;
        boolean sHit = false;
        for (float[] hit : HITS) {
            float e = ms - hit[0];
            if (e > -140 && e < 260) {
                if (hit[3] == 0) { oa = hit[0] % 2 == 0 ? "sword_air" : "sword"; of = omega != null ? omega.frameAt(oa, (long) (e + 140) + 150, false) : 0; if (e >= 0 && e < 90) sHit = true; }
                else if (e >= 0) { oa = "hurt"; of = omega != null ? omega.frameAt("hurt", (long) e, false) : 0; }
            }
        }
        if (oa.equals("idle") && ov > W * 0.012f) { oa = "run"; of = omega != null ? omega.frameAt("run", T, true) : 0; }
        boolean oRight = s[0] >= o[0];
        omegaAt(c, oa, of, o[0], o[1], h, oRight);
        ShadowFx.draw(c, s[0], s[1], h, T, 255, 0, sHit);
        for (float[] hit : HITS) {
            float e = ms - hit[0];
            if (e > -10 && e < 400) impact(c, hit[1] * W, hit[2] * H, (long) e, W * 0.16f, hit[3] == 0 ? 0xFFFFF0A0 : 0xFFD9A6FF);
        }
        c.restore();
        float sp = 0;                                              // lineas de velocidad cuando corren
        for (float[] hit : HITS) { float e = ms - hit[0]; if (e > -220 && e < 0) sp = Math.max(sp, 1 + e / 220f); }
        if (sp > 0) speedLines(c, W, H, W / 2f, H / 2f, T, 0.55f * sp);
    }

    // ------------------------------------------------------------------ 3: choque de rayos
    private void drawBeams(Canvas c, int W, int H, long T) {
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        spaceBg(c, W, H, T);
        float h = H * 0.17f, gy = H * 0.62f;
        float charge = ease((T - T_CHARGE) / 600f), spread = ease((T - T_CHARGE) / 400f);
        float ox = lerp(W * 0.24f, W * 0.13f, spread), sx = lerp(W * 0.76f, W * 0.88f, spread), oy = gy, sy = gy - H * 0.03f;
        aura(c, ox, oy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, 1 + charge * 0.6f);
        aura(c, sx, sy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1 + charge * 0.6f);
        int fire = 14;
        int of = T < T_BEAM ? Math.min(fire - 1, (int) ((T - T_CHARGE) / (600f / fire))) : fire + (int) ((T / 60) % 2);
        if (T < T_BOOM || T - T_BOOM < 200) omegaAt(c, "cannon", of, ox, oy, h, true);
        ShadowFx.draw(c, sx, sy, h, T, 255, 0, false);
        float mzX = ox + h * 0.62f, mzY = oy - h * 0.66f, shX = sx - h * 0.40f, shY = sy - h * 0.60f;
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
        } else smoke(c, W * 0.5f, H * 0.48f, T - T_BOOM, W);
    }

    // ------------------------------------------------------------------ 4-5: a la luna
    private void drawToMoon(Canvas c, int W, int H, long T, float dt) {
        float ox0 = W * 0.5f, oy0 = H * 0.58f, h = H * 0.17f;
        float limb = (MOON_X - MOON_R) * W;
        // Omegamon: quieto hasta el golpe, luego sale disparado a la derecha
        float fe = Math.max(0, T - T_SMASH) / 1000f;
        float oxw = ox0 + W * (2.6f * fe + 0.9f * fe * fe), oyw = oy0 - H * 0.06f * (float) Math.sin(Math.min(1, fe / 1.6f) * Math.PI);
        boolean crashed = T >= T_CRASH;
        if (crashed) { oxw = limb; oyw = H * 0.52f; }
        // camara
        float tx, ty = H / 2f;
        if (T < T_SMASH) tx = W / 2f;
        else tx = Math.min(CAM_MOON_X * W, oxw - W * 0.12f);
        if (T >= T_SMASH && !crashed && T > T_SMASH + 120) {          // la camara va pegada a el mientras vuela
            float ox = camX; camX = tx; camY = ty; camZ = 1; camVX = dt > 0 ? (camX - ox) / dt : 0;
        } else if (T >= T_SMASH) follow(tx, ty, 1, dt, 6f, W, H);
        else { camX = tx; camY = ty; camZ = 1; camVX = 0; }
        spaceBg(c, W, H, T);
        if (T < T_SMASH + 300) smoke(c, W * 0.5f - (camX - W / 2f), H * 0.48f, T - T_BOOM, W);
        c.save();
        applyCam(c, W, H);
        drawMoon(c, MOON_X * W, H * 0.5f, MOON_R * 2 * W);
        // la Sombra aparece a la izquierda y golpea de izquierda a derecha
        float sx = lerp(W * 0.20f, ox0 - h * 0.45f, ease((T - (T_SMASH - 180)) / 180f)), sy = oy0;
        if (T < T_SMASH + 700) {
            float k = ease((T - (T_SMASH - 350)) / 250f);
            aura(c, sx, sy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.2f * k);
            ShadowFx.draw(c, sx, sy, h, T, (int) (255 * k), (1 - k) * 10 * d, false);
        }
        if (!crashed) {
            if (T >= T_SMASH) trail(c, Math.max(ox0, oxw - W * 0.9f), oyw - h * 0.5f, oxw, oyw - h * 0.5f, h * 0.22f, 0xFFBFE4FF);
            c.save();
            if (T >= T_SMASH) c.rotate((T - T_SMASH) * 0.8f, oxw, oyw - h * 0.5f);
            aura(c, oxw, oyw, h, 0xFFFFF2B0, 0xFFFFFFFF, T, T < T_SMASH ? 0.9f : 0.5f);
            omegaAt(c, T < T_SMASH ? "idle" : "hurt", T < T_SMASH ? (omega != null ? omega.frameAt("idle", T, true) : 0) : 3, oxw, oyw, h, false);
            c.restore();
        }
        if (T >= T_SMASH - 20 && T < T_SMASH + 400) impact(c, ox0 - h * 0.2f, oy0 - h * 0.5f, T - T_SMASH, W * 0.22f, 0xFFE2B6FF);
        // el impacto de Omegamon en la luna
        float ix = limb + W * 0.01f, iy = H * 0.52f;
        if (crashed) moonImpact(c, ix, iy, T - T_CRASH, W, 0xFFFFF0B0, 1f);
        // la Sombra va tras el como estrella fugaz negra (con la luna de lado)
        if (T >= T_STAR) {
            float k = Math.min(1, (T - T_STAR) / (float) (T_STAR_HIT - T_STAR));
            float e = k * k;
            float x0 = camX - W * 0.65f, y0 = H * 0.22f;
            float hx = lerp(x0, ix - W * 0.02f, e), hy = lerp(y0, iy, e);
            if (T < T_STAR_HIT) blackStar(c, x0 - W * 0.3f, y0 - H * 0.05f, hx, hy, lerp(0.6f, 1.2f, e), T);
            else moonImpact(c, ix, iy, T - T_STAR_HIT, W, 0xFFD9A6FF, 1.3f);
        }
        c.restore();
        if (T >= T_SMASH && T < T_CRASH) speedLines(c, W, H, W * 0.9f, H * 0.5f, T, 0.45f);
    }

    /** Brillo de impacto en el borde de la luna: destello, onda y polvo. */
    private void moonImpact(Canvas c, float ix, float iy, long e, int W, int col, float size) {
        if (e < 0) return;
        float k = Math.min(1, e / 900f);
        float R = W * 0.35f * size;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(ix, iy, R * (0.35f + k), ((int) (255 * (1 - k)) << 24) | 0xFFFFFF, col & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(ix, iy, R * (0.35f + k), p); p.setShader(null);
        twinkle(c, ix, iy, R * 0.9f * Math.max(0, 1 - e / 600f), 0xFFFFFFFF);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5 * d * (1 - k) + 1);
        p.setColor(((int) (220 * (1 - k)) << 24) | (col & 0xFFFFFF));
        c.drawCircle(ix, iy, R * 1.6f * k, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 18; i++) {                                // polvo hacia fuera de la luna (a la izquierda)
            double a = Math.PI * 0.5 + (i / 17.0) * Math.PI;
            float r = R * (0.15f + 0.7f * ease(e / 1300f)) * (0.5f + (i * 37 % 10) / 10f);
            p.setColor(((int) (170 * Math.max(0, 1 - e / 1700f)) << 24) | 0xC8C8D8);
            c.drawCircle(ix + (float) Math.cos(a) * r, iy + (float) Math.sin(a) * r * 0.8f, R * 0.03f + (i % 3) * d, p);
        }
    }

    // ------------------------------------------------------------------ 6: "¡AGUANTA!" con la camara acercandose cada 4 s
    private void drawHold(Canvas c, int W, int H, long T, float dt, long now) {
        long e = T - T_HOLD;
        int stage = (int) Math.min(3, e / STAGE);
        long se = e - stage * STAGE;
        if (finishAt < 0) meter = Math.max(0, meter - dt * 0.035f);
        float ix = (MOON_X - MOON_R) * W + W * 0.01f, iy = H * 0.52f;
        if (stage < 2) {
            // la luna de lado con el choque en su borde; en el paso 1 la camara se acerca al impacto
            float z = stage == 0 ? 1 : lerp(1, 1.8f, ease(se / 500f));
            camX = lerp(CAM_MOON_X * W, ix, stage == 0 ? 0 : ease(se / 500f)); camY = lerp(H / 2f, iy, stage == 0 ? 0 : ease(se / 500f)); camZ = z; camVX = 0;
            spaceBg(c, W, H, T);
            c.save();
            applyCam(c, W, H);
            drawMoon(c, MOON_X * W, H * 0.5f, MOON_R * 2 * W);
            float pul = 0.75f + 0.25f * (float) Math.sin(T / 90.0);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(ix, iy, W * 0.12f * pul, 0xEEFFFFFF, 0x00FFE8A0, Shader.TileMode.CLAMP));
            c.drawCircle(ix - W * 0.012f, iy, W * 0.12f * pul, p);
            p.setShader(new RadialGradient(ix, iy, W * 0.10f * pul, 0xAAB04CFF, 0x00B04CFF, Shader.TileMode.CLAMP));
            c.drawCircle(ix + W * 0.012f, iy, W * 0.10f * pul, p);
            p.setShader(null);
            for (int k = 0; k < 2; k++) lightning(c, ix, iy, ix + (rnd.nextFloat() - 0.6f) * W * 0.2f, iy + (rnd.nextFloat() - 0.5f) * W * 0.2f, k == 0 ? 0xFFFFF4C0 : 0xFFD7A8FF);
            if (now - lastTap < 160) impact(c, ix, iy, now - lastTap, W * 0.06f, 0xFFFFFFFF);
            c.restore();
        } else {
            // en la superficie: de lejos (paso 2) y algo mas cerca (paso 3)
            float z = stage == 2 ? 1 : lerp(1, 1.7f, ease(se / 600f));
            float gy = H * 0.70f, cx = W * 0.5f;
            c.save();
            c.scale(z, z, cx, gy - H * 0.06f);
            drawSurface(c, W, H, T);
            float h = H * 0.11f, push = (meter - 0.35f) * W * 0.06f;
            float cxm = cx + push, ox = cxm - h * 0.40f, sx = cxm + h * 0.36f;
            float pump = 1.4f + 0.5f * meter + decay(now, lastTap, 160, 0.4f);
            aura(c, ox, gy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, pump);
            aura(c, sx, gy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.6f + 0.2f * (float) Math.sin(T / 300.0));
            cracks(c, cxm, gy, W / 3, T);
            omegaAt(c, "sword", 2 + (int) ((T / 90) % 2), ox, gy, h, true);
            ShadowFx.draw(c, sx, gy, h, T, 255, 0, now - lastTap < 60);
            float bx = cxm - h * 0.02f, by = gy - h * 0.55f;
            ball(c, bx, by, W * (0.035f + 0.01f * meter), T);
            for (int k = 0; k < 3; k++) lightning(c, bx, by, bx + (rnd.nextFloat() - 0.5f) * W * 0.3f, by + (rnd.nextFloat() - 0.7f) * H * 0.15f, k % 2 == 0 ? 0xFFFFF4C0 : 0xFFD7A8FF);
            if (rnd.nextFloat() < 0.25f) addDebris(bx + (rnd.nextFloat() - 0.5f) * W * 0.25f, gy, T, W / 2, false);
            debris(c, T, dt, gy);
            if (now - lastTap < 200) impact(c, bx, by, now - lastTap, W * 0.06f, 0xFFFFFFFF);
            c.restore();
            speedLines(c, W, H, cx, gy - H * 0.06f, T, 0.4f);
        }
        drawButton(c, W, H, T, now);
    }

    private void drawButton(Canvas c, int W, int H, long T, long now) {
        if (finishAt >= 0) { rButton.setEmpty(); return; }
        float k = ease((T - T_HOLD) / 300f);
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
        float mw = W * 0.70f, mh = 12 * d, mtop = rButton.top - 26 * d;
        p.setStyle(Paint.Style.FILL); p.setColor(0x99000000);
        c.drawRoundRect(new RectF(bcx - mw / 2, mtop, bcx + mw / 2, mtop + mh), mh / 2, mh / 2, p);
        p.setShader(new LinearGradient(bcx - mw / 2, 0, bcx + mw / 2, 0, 0xFFFFE070, 0xFFFFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(bcx - mw / 2, mtop, bcx - mw / 2 + mw * meter, mtop + mh), mh / 2, mh / 2, p);
        p.setShader(null);
        t.setTextSize(12 * d); t.setColor(0xCCFFFFFF);
        c.drawText("¡Pulsa muchas veces!", bcx, mtop - 8 * d, t);
    }

    // ------------------------------------------------------------------ toques
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN && e.getActionMasked() != MotionEvent.ACTION_POINTER_DOWN) return true;
        long now = SystemClock.uptimeMillis();
        long T = start < 0 ? 0 : now - start;
        float x = e.getX(e.getActionIndex()), y = e.getY(e.getActionIndex());
        if (rSkip.contains(x, y) && T < T_HOLD) {
            start = now - T_HOLD + 1; last = T_HOLD - 1;
            Music.aura(getContext(), true);
            return true;
        }
        if (T >= T_HOLD && finishAt < 0) {                      // vale tocar en cualquier sitio, el boton es la guia
            meter = Math.min(1, meter + 0.03f);
            lastTap = now;
            Sfx.mash(getContext(), taps++);
            // se acaba con la barra llena y la camara ya cerca (ultimo paso)
            if (meter >= 1 && T >= T_HOLD + 3 * STAGE + 800) { finishAt = now; Sfx.limitMax(getContext()); Sfx.crystal(getContext()); Fx.large(getContext()); }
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
