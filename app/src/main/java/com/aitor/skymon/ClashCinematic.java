package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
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
 *   5. En la superficie, Omegamon carga el cañon y suelta una bola de fuego enorme tipo kamehameha; desde lejos se ve
 *      el rayo salir de la luna. La estrella negra choca contra el, lo resiste y avanza por dentro (la camara la
 *      sigue, con rugido de nave) hasta llegar a Omegamon y romperlo.
 *   6. "¡RESISTE!": hay que pulsar muchas veces; cada 5 toques la camara se acerca un paso (la luna, el impacto, la
 *      superficie de lejos y por fin los dos chocando) y, en cuanto se llena la barra, un destello y al combate.
 * "Saltar" lleva directamente al paso 6.
 *
 * Modo "final" (despues del combate): saltan desde la luna, tiroteo jugable visto desde arriba y un duelo coreografiado
 * (embestida, espada contra garras, teletransportes, rafaga de bolas y cañonazo, y persecucion por el espacio); desde la Tierra se ven chocar en el cielo una estrella blanca y otra morada y
 * negra (un trueno en cada choque); Omegamon alza el brazo naranja y su espada crece tres veces mientras la camara se
 * aleja; la Sombra se lanza, recibe el espadazo y cae a la Tierra desde la estratosfera envuelta en fuego, como un
 * meteoro cada vez mas grande. Modo "caida": solo la caida (si pierdes el combate).
 */
final class ClashCinematic extends View {
    interface Done { void finished(); }

    // tiempos (ms)
    private static final long T_EX = 900, CHASE = 7400;
    private static final long T_CHARGE = T_EX + CHASE, T_BEAM = T_CHARGE + 600, T_BOOM = T_BEAM + 1600;
    private static final long T_SMASH = T_BOOM + 750, T_CRASH = T_SMASH + 2050, T_LAND = T_SMASH + 1150;
    /** Al estrellarse sale arrastrado por el suelo (SLIDE), se levanta y luego carga el cañon. */
    private static final long SLIDE = 950, T_KCH = T_CRASH + SLIDE + 750, T_KFIRE = T_KCH + 1200, T_KWIDE = T_KFIRE + 900;
    private static final long T_PUSH = T_KWIDE + 1200, T_BREAK = T_PUSH + 2800;
    private static final long T_HOLD = T_BREAK + 500, PUSH_CLOSE = 1100;
    // modo final
    /** Modo final: tras hablar en la luna, primero salta la Sombra (J_S) y luego Omegamon (J_O); dura JUMP. */
    private static final long JUMP = 3000, J_S = 700, J_O = 1650;
    /** Despues del salto: tiroteo visto desde arriba (la Sombra arriba con disparos de neon, Omegamon abajo con bolas de fuego). */
    /** Tiroteo jugable: 1 minuto moviendo a Omegamon (joystick) y con espadazo (boton, 5 s de enfriamiento). */
    private static final long PLAY = 60000, SHOOT = 700 + PLAY + 150 + 800 + 400 + 550;
    private static final float SHO = 0.16f;                          // tamaño de Omegamon en el tiroteo
    /** Tras la caida: Omegamon de espaldas mira la Tierra, respirando fuerte. */
    private static final long WATCH = 7200, F_DONE = 22100 + WATCH;   // 22100 = F_END
    /** Primero Omegamon de espaldas lo ve caer (F_FALL..F_FALL2) y despues la bola cayendo que habla (hasta F_DONE). */
    private static final long F_FALL2 = 15300 + WATCH;
    private static final long F_SWORD = 5800, F_STEP = 6800, F_STEP_LEN = 1300, F_RISE = 10700, F_DASH = 13200, F_SLASH = 14800, F_FALL = 15300, F_END = 22100;
    private static final long[] F_CLASH = {900, 1800, 2700, 3500, 4300, 5100};
    private static final long QTE_WIN = 280;                  // margen (ms) para acertar el "¡GOLPE!"
    // la luna en el mundo (en anchos de pantalla) y el punto del impacto en su borde
    private static final float MOON_X = 5.4f, MOON_R = 0.75f, CAM_MOON_X = 4.6f;

    private final Done done;
    private final float d;
    private final boolean fin, onlyFall;
    private int naveId;
    private final CombatSheet omega;
    private final Bitmap moon, surface, espBody, espBlade;
    // sprites de efectos: auras, estrella de impacto, cargas y ondas (tales/efectos)
    private final Bitmap auraO, auraS, star, cargaO, cargaS, rayO, rayOH, rayOI, rayS, raySH, raySI;
    private final Bitmap chBola, chBolaM, chOnda, chispaA, chispaM, auraF, bolaS, earth;
    private final Bitmap kameO, cargaBolaO, cargaChispaO;              // onda naranja de Omegamon (Saiyagami)
    private long beamAge = -1;
    private float kl = 1, sF = 1;                                      // en horizontal: personajes y efectos a escala del alto
    private boolean landBurst;
    private boolean raggedStart, raggedEnd, whiteOnly;                  // whiteOnly: solo la franja blanca del rayo naranja                             // el rayo naranja acaba en dientes de pixel                                          // edad del rayo que se dibuja (para el arranque)      // efectos de choque (bola electrica, onda, chispas)
    private final Paint sp = new Paint();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    // QTE del espadazo (estilo osu): tiempo desplazado al fallar/acertar
    private long lastJ = -1;
    private long fShift, lastTT = -1, qteMissAt = -99999, qteOkAt = -99999;
    private boolean qteOk;
    private float pxu = 1;                                  // tamaño de un pixel del sprite de la espada
    private int stage;                                     // paso de camara del "¡RESISTE!" (cambia cada 5 toques)
    private final long[] stageT = {0, -1, -1, -1};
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
            {0, 0.24f, 0.62f}, {378, 0.44f, 0.58f}, {810, 0.36f, 0.68f}, {1215, 1.05f, 0.30f}, {1553, 1.47f, 0.17f},
            {2025, 1.56f, 0.20f}, {2430, 1.12f, 0.80f}, {2835, 0.99f, 0.80f}, {3308, 0.50f, 0.26f}, {3713, 0.56f, 0.40f},
            {3915, 0.60f, 0.36f}, {4118, 0.55f, 0.42f}, {4500, 0.70f, 0.48f}, {4900, 1.10f, 0.40f}, {5000, 1.12f, 0.40f},
            {5200, 1.07f, 0.50f}, {5400, 1.10f, 0.48f}, {5600, 1.05f, 0.52f}, {5800, 1.09f, 0.49f}, {6000, 1.04f, 0.51f},
            {6200, 1.08f, 0.50f}, {6450, 1.07f, 0.50f}, {6800, 0.42f, 0.66f}, {7100, 0.24f, 0.62f}, {7400, 0.24f, 0.62f}};
    private static final float[][] KS = {
            {0, 0.76f, 0.62f}, {378, 0.56f, 0.58f}, {810, 1.25f, 0.20f}, {1215, 1.55f, 0.10f}, {1553, 1.58f, 0.15f},
            {2025, 1.18f, 0.95f}, {2430, 0.68f, 0.86f}, {2835, 0.86f, 0.79f}, {3308, 0.74f, 0.44f}, {3713, 0.67f, 0.40f},
            {3915, 0.70f, 0.37f}, {4118, 0.66f, 0.43f}, {4500, 1.30f, 0.30f}, {4880, 1.32f, 0.28f}, {4940, 0.90f, 0.46f},
            {5200, 0.87f, 0.50f}, {5400, 0.90f, 0.48f}, {5600, 0.86f, 0.52f}, {5800, 0.89f, 0.49f}, {6000, 0.85f, 0.51f},
            {6200, 0.89f, 0.50f}, {6450, 0.88f, 0.50f}, {6800, 0.70f, 0.56f}, {7100, 0.76f, 0.62f}, {7400, 0.76f, 0.62f}};
    // golpes: ms, x, y (en el mundo), quien pega (0 Omegamon, 1 la Sombra). Del 4980 en adelante: la Sombra se
    // teletransporta detras de el, intercambian una rafaga de golpes y la Sombra lo despide de una patada.
    private static final float[][] HITS = {
            {378, 0.50f, 0.50f, 0}, {1553, 1.53f, 0.11f, 0}, {2835, 0.93f, 0.72f, 1},
            {3713, 0.62f, 0.33f, 0}, {3915, 0.65f, 0.29f, 1}, {4118, 0.61f, 0.35f, 0},
            {4980, 1.01f, 0.36f, 1}, {5200, 0.97f, 0.43f, 0}, {5400, 1.00f, 0.41f, 1}, {5600, 0.96f, 0.45f, 0},
            {5800, 0.99f, 0.42f, 1}, {6000, 0.95f, 0.44f, 0}, {6200, 0.98f, 0.43f, 1}, {6450, 0.98f, 0.43f, 1}};

    ClashCinematic(Context c, String mode, Done done) {
        super(c);
        this.done = done;
        fin = "final".equals(mode) || "caida".equals(mode);
        onlyFall = "caida".equals(mode);
        if (fin && !onlyFall) fShift = JUMP + SHOOT + DUEL;             // antes: saltan desde la luna y se disparan vistos desde arriba
        d = c.getResources().getDisplayMetrics().density;
        omega = CombatSheet.of(c, "Omegamon");
        moon = Data.bitmap(c, "tales/fondos/luna.png");
        omegaBack = fin ? Data.bitmap(c, "tales/efectos/omegamon_espaldas.png") : null;
        earthFar = fin ? Data.bitmap(c, "tales/fondos/tierra_lejos.png") : null;
        if (fin && !onlyFall) {
            shadowTop = Data.bitmap(c, "tales/efectos/sombra_arriba.png");
            moonTop = Data.bitmap(c, "tales/fondos/luna_arriba.png");
            omegaTop = Data.bitmap(c, "tales/efectos/omegamon_arriba.png");
        }
        surface = Data.bitmap(c, "tales/fondos/superficie_lunar.png");
        espBody = Data.bitmap(c, "tales/combate/omegamon/espada_arriba.png");
        espBlade = null;
        auraO = Data.bitmap(c, "tales/efectos/aura_omega.png");
        auraS = Data.bitmap(c, "tales/efectos/aura_sombra.png");
        star = Data.bitmap(c, "tales/efectos/estrella_impacto.png");
        cargaO = Data.bitmap(c, "tales/efectos/carga_omega.png");
        cargaS = Data.bitmap(c, "tales/efectos/carga_sombra.png");
        rayO = Data.bitmap(c, "tales/efectos/rayo_omega_cuerpo.png");
        rayOH = Data.bitmap(c, "tales/efectos/rayo_omega_cabeza.png");
        rayOI = Data.bitmap(c, "tales/efectos/rayo_omega_inicio.png");
        rayS = Data.bitmap(c, "tales/efectos/rayo_sombra_cuerpo.png");
        raySI = Data.bitmap(c, "tales/efectos/rayo_sombra_inicio.png");
        raySH = Data.bitmap(c, "tales/efectos/rayo_sombra_cabeza.png");
        auraF = Data.bitmap(c, "tales/efectos/aura_fuego.png");
        earth = Data.bitmap(c, "tales/fondos/tierra.png");
        kameO = Data.bitmap(c, "tales/efectos/kame_naranja.png");
        cargaBolaO = Data.bitmap(c, "tales/efectos/carga_bola_naranja.png");
        cargaChispaO = Data.bitmap(c, "tales/efectos/carga_chispa_naranja.png");
        bolaS = Data.bitmap(c, "tales/efectos/bola_sombra.png");
        chBola = Data.bitmap(c, "tales/efectos/choque_bola.png");
        chBolaM = Data.bitmap(c, "tales/efectos/choque_bola_morada.png");
        chOnda = Data.bitmap(c, "tales/efectos/choque_onda.png");
        chispaA = Data.bitmap(c, "tales/efectos/chispa_amarilla.png");
        chispaM = Data.bitmap(c, "tales/efectos/chispa_morada.png");
        sp.setFilterBitmap(false); sp.setAntiAlias(false); sp.setDither(false);
        stageT[0] = T_HOLD;
        px.setFilterBitmap(false); px.setAntiAlias(false); px.setDither(false);
        pozoP.setFilterBitmap(false); pozoP.setAntiAlias(false);
        t.setTypeface(Theme.font()); t.setTextAlign(Paint.Align.CENTER);
        Random r = new Random(11);
        for (int i = 0; i < stX.length; i++) { stX[i] = r.nextFloat(); stY[i] = r.nextFloat(); stD[i] = 0.15f + r.nextFloat() * 0.85f; }
        setClickable(true);
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Music.aura(getContext(), false); Sfx.stopLoop(naveId); naveId = 0; }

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
        if (cross(a, b, T_BEAM)) { Sfx.ondaOmega(c); Sfx.clash(c); }
        if (cross(a, b, T_BEAM + 250)) Sfx.ondaSombra(c);
        if (cross(a, b, T_BOOM)) { Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_SMASH)) { Sfx.hit(c); Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_SMASH + 80)) Sfx.whoosh(c);
        if (cross(a, b, T_LAND)) Sfx.whoosh(c);                    // cae hacia la superficie
        if (cross(a, b, T_CRASH)) { Sfx.bigboom(c); Sfx.talesImpacto(c); Fx.large(c); }
        for (int k = 1; k <= 3; k++) if (cross(a, b, T_CRASH + k * 230)) { Sfx.crunch(c); Fx.medium(c); }   // arrastrandose por el suelo
        if (cross(a, b, T_KCH)) Sfx.auraOn(c);
        if (cross(a, b, T_KFIRE)) { Sfx.ondaOmega(c); Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, T_KWIDE + 300)) Sfx.whoosh(c);
        if (cross(a, b, T_PUSH)) { Sfx.clash(c); Sfx.hit(c); Sfx.ondaSombra(c); Fx.large(c); naveId = Sfx.nave(c); }
        if (cross(a, b, T_PUSH + PUSH_CLOSE + (long) (0.68f * (T_BREAK - T_PUSH - PUSH_CLOSE)))) { Sfx.clash(c); Sfx.hit(c); Fx.medium(c); }   // revienta el kamehameha
        if (cross(a, b, T_BREAK)) { Sfx.stopLoop(naveId); naveId = 0; Sfx.bigboom(c); Sfx.clash(c); Fx.large(c); }
        if (cross(a, b, T_HOLD)) { Sfx.auraOn(c); Music.aura(c, true); }
    }

    private static boolean cross(long a, long b, long at) { return a < at && b >= at; }

    // ------------------------------------------------------------------ dibujo
    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (start < 0) { start = now; last = -1; }
        long T = now - start;
        trailNow = T;
        long TF = 0;                                           // tiempo del modo final (con el QTE en medio)
        if (fin) { q2Check(now); m2Check(now); }
        if (fin) {
            TF = onlyFall ? T + F_FALL : T - fShift;
            if (!onlyFall && !qteOk && TF > F_SLASH + QTE_WIN) { qteMiss(now); TF = T - fShift; }
            long evTo = !onlyFall && !qteOk ? Math.min(TF, F_SLASH - 1) : TF;   // sin acertar no hay espadazo
            eventsFinal(lastTT < 0 && onlyFall ? F_FALL - 1 : lastTT, evTo);
            lastTT = evTo;
            if (!onlyFall && TF < 0) {                          // sonidos del super salto
                if (cross(lastJ, T, J_S)) { Sfx.whoosh(getContext()); Sfx.hit(getContext()); Fx.large(getContext()); }
                if (cross(lastJ, T, J_O)) { Sfx.whoosh(getContext()); Sfx.auraOn(getContext()); Fx.large(getContext()); }
                lastJ = T;
                long dd = TF + DUEL;                                // sonidos del duelo
                if (dd >= 0) { eventsDuel(lastDuel, dd); lastDuel = dd; }
            }
        } else events(last, T);
        float dt = last < 0 ? 0 : Math.min(0.05f, (T - last) / 1000f);
        last = T;
        int W = getWidth(), H = getHeight();
        kl = W > H ? 1.6f : 1f; sF = W > H ? 1.6f * (H / (float) W) * (H / (float) W) : 1f;
        c.drawColor(0xFF000000);
        long TD = fin && !onlyFall && !qteOk ? Math.min(TF, F_SLASH - 1) : TF;   // la Sombra espera al golpe

        float shake = fin ? shakeFinal(TD) : shakeAt(T, now);
        c.save();
        if (shake > 0 && !Fx.reduceShake(getContext())) c.translate((rnd.nextFloat() - 0.5f) * 2 * shake * d, (rnd.nextFloat() - 0.5f) * 2 * shake * d);
        if (fin && TD < 0 && TD + JUMP + SHOOT + DUEL < JUMP) drawJump(c, W, H, TD + JUMP + SHOOT + DUEL, dt);
        else if (fin && TD < -DUEL) drawShooter(c, W, H, TD + SHOOT + DUEL, dt);
        else if (fin && TD < 0) drawDuel(c, W, H, TD + DUEL, dt);
        else if (fin) drawFinal(c, W, H, TD, dt, now);
        else if (T < T_CHARGE) drawChase(c, W, H, T, dt);
        else if (T < T_SMASH - 350) drawBeams(c, W, H, T);
        else if (T < T_KCH) drawToMoon(c, W, H, T, dt);
        else if (T < T_KWIDE) drawKame(c, W, H, T);
        else if (T < T_PUSH) drawKameWide(c, W, H, T);
        else if (T < T_HOLD) drawPush(c, W, H, T, dt);
        else drawHold(c, W, H, T, dt, now);
        c.restore();
        if (fin && !onlyFall) impactFrame(c, W, H, TD);

        float fl = fin ? flashFinal(TD) : flashAt(T, now);
        if (fl > 0) {
            if (Fx.reduceFlash(getContext())) fl *= 0.35f;
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (255 * Math.min(1, fl)) << 24) | 0xFFFFFF);
            c.drawRect(0, 0, W, H, p);
        }
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);       // barras de cine
        float bar = H * 0.06f;
        c.drawRect(0, 0, W, bar, p); c.drawRect(0, H - bar, W, H, p);
        if (fin && !onlyFall) drawQte(c, W, H, TF, now);
        if (fin && !onlyFall) { drawQte2(c, W, H, now); drawMash2(c, W, H, now); }
        if (fin ? TF < F_DONE - 600 : T < T_HOLD) {
            t.setTextSize(13 * d); t.setColor(0xAAFFFFFF); t.setTextAlign(Paint.Align.RIGHT);
            c.drawText("Saltar ▶▶", W - 14 * d, bar + 14 * d, t);
            rSkip.set(W - 110 * d, bar, W, bar + 44 * d);
            t.setTextAlign(Paint.Align.CENTER);
        } else rSkip.setEmpty();

        if (fin && TF >= F_DONE && !finished) {
            finished = true; Sfx.stopLoop(naveId); naveId = 0;
            done.finished();
            return;
        }
        if (finishAt > 0 && now - finishAt > 700 && !finished) {
            finished = true;
            Music.aura(getContext(), false);
            done.finished();
            return;
        }
        if (!finished) postInvalidateOnAnimation();
    }

    // ------------------------------------------------------------------ QTE del espadazo (estilo osu)
    /** Falla: "¡FALLO!" y la Sombra vuelve a lanzarse desde lejos. */
    private void qteMiss(long now) {
        qteMissAt = now;
        long TF = now - start - fShift;
        fShift += TF - (F_DASH - 600);
        lastTT = F_DASH - 601;
        Sfx.error(getContext());
    }

    private void qteTap(long now) {
        long TF = now - start - fShift;
        if (TF < F_DASH || qteOk) return;
        if (Math.abs(TF - F_SLASH) <= QTE_WIN) {
            qteOk = true; qteOkAt = now;
            fShift += TF - F_SLASH;                             // el espadazo sale justo ahora
            Fx.large(getContext());                             // (el sonido es el del espadazo)
        } else qteMiss(now);
    }

    /** Abajo, un boton vacio (pixel art); desde arriba baja el de "¡GOLPE!" y encaja cuando la Sombra llega arriba. */
    private void drawQte(Canvas c, int W, int H, long TF, long now) {
        boolean showOk = now - qteOkAt < 700, showMiss = now - qteMissAt < 900;
        if (!showOk && !showMiss && (qteOk || TF < F_DASH - 300)) return;
        float u = Math.max(2, Math.round(3 * d));
        boolean land = W > H;                                          // en horizontal, mas estrecho
        float bw = Math.round((land ? Math.min(W * 0.26f, 240 * d) : W * 0.46f) / u) * u, bh = Math.round(52 * d / u) * u;
        float tx = W * 0.5f, ty = H - H * 0.06f - (land ? 40 : 54) * d;
        if (!qteOk && TF >= F_DASH - 300) {
            float in = ease((TF - (F_DASH - 300)) / 300f);
            RectF tr = new RectF(tx - bw / 2, ty - bh / 2, tx + bw / 2, ty + bh / 2);
            pixelFrame(c, tr, u, ((int) (150 * in) << 24) | 0x0A0614, ((int) (230 * in) << 24) | 0xFFFFFF);    // hueco
            float k = Math.max(0, Math.min(1, (TF - F_DASH) / (float) (F_SLASH - F_DASH)));
            if (TF >= F_DASH) {
                float g = Math.round((1 - k) * 10) * u;                    // marco que se cierra (en saltos de pixel)
                if (g > 0) pixelFrame(c, new RectF(tr.left - g, tr.top - g, tr.right + g, tr.bottom + g), u, 0, ((int) (230 * Math.min(1, k * 3)) << 24) | 0xFFC060);
                float by = Math.round(lerp(H * 0.06f - bh, ty, k * k * (3 - 2 * k) * 0.25f + k * 0.75f) / u) * u;   // baja desde arriba
                RectF br = new RectF(tx - bw / 2, by - bh / 2, tx + bw / 2, by + bh / 2);
                pixelFrame(c, new RectF(br.left + u, br.top + u, br.right + u, br.bottom + u), u, 0xAA000000, 0);   // sombra
                pixelFrame(c, br, u, 0xFFE0701A, 0xFFFFE0A0);
                p.setColor(0xFFFFA040); c.drawRect(br.left + 2 * u, br.top + 2 * u, br.right - 2 * u, br.top + 3 * u, p);   // brillo
                t.setTextSize(24 * d); t.setColor(0xFFFFFFFF); t.setTextAlign(Paint.Align.CENTER);
                c.drawText("¡GOLPE!", tx, by + 8 * d, t);
            }
            t.setTextSize(12 * d); t.setColor(((int) (210 * in) << 24) | 0xFFFFFF); t.setTextAlign(Paint.Align.CENTER);
            c.drawText("Pulsa cuando el botón encaje", tx, ty + bh / 2 + 18 * d, t);
        }
        if (showOk && now - qteOkAt < 240) return;              // durante el frame de impacto, sin texto
        if (showOk || showMiss) {
            long e = now - (showOk ? qteOkAt : qteMissAt);
            float pop = 1 + 0.4f * decay(now, showOk ? qteOkAt : qteMissAt, 220, 1);
            c.save(); c.scale(pop, pop, tx, H * 0.30f);
            t.setTextSize(32 * d); t.setTextAlign(Paint.Align.CENTER);
            int a = (int) (255 * Math.min(1, (900 - e) / 300f));
            t.setColor((Math.max(0, a) << 24) | (showOk ? 0xFFD040 : 0xFF6A6A));
            c.drawText(showOk ? "¡PERFECTO!" : "¡FALLO! Otra vez", tx, H * 0.30f, t);
            c.restore();
        }
    }

    /** Rectangulo con esquinas en escalera: relleno (si alpha > 0) y borde de 1 pixel u (si alpha > 0). */
    private void pixelFrame(Canvas c, RectF r, float u, int fill, int border) {
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        if ((border >>> 24) > 0) {
            p.setColor(border);
            c.drawRect(r.left + 2 * u, r.top, r.right - 2 * u, r.top + u, p);
            c.drawRect(r.left + 2 * u, r.bottom - u, r.right - 2 * u, r.bottom, p);
            c.drawRect(r.left, r.top + 2 * u, r.left + u, r.bottom - 2 * u, p);
            c.drawRect(r.right - u, r.top + 2 * u, r.right, r.bottom - 2 * u, p);
            c.drawRect(r.left + u, r.top + u, r.left + 2 * u, r.top + 2 * u, p);
            c.drawRect(r.right - 2 * u, r.top + u, r.right - u, r.top + 2 * u, p);
            c.drawRect(r.left + u, r.bottom - 2 * u, r.left + 2 * u, r.bottom - u, p);
            c.drawRect(r.right - 2 * u, r.bottom - 2 * u, r.right - u, r.bottom - u, p);
        }
        if ((fill >>> 24) > 0) {
            p.setColor(fill);
            c.drawRect(r.left + 2 * u, r.top + u, r.right - 2 * u, r.bottom - u, p);
            c.drawRect(r.left + u, r.top + 2 * u, r.right - u, r.bottom - 2 * u, p);
        }
    }

    /** Frame de impacto del espadazo: un instante en blanco y negro con la estrella, luego la estrella a color. */
    private void impactFrame(Canvas c, int W, int H, long TF) {
        long e = TF - (F_SLASH + 60);
        if (e < 0 || e > 520 || star == null) return;
        float cx = W * 0.5f, cy = H * 0.42f;
        if (e < 110) {                                          // fotograma de impacto (negativo)
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(e < 55 ? 0xFF000000 : 0xFFFFFFFF); c.drawRect(0, 0, W, H, p);
            sp.setColorFilter(new android.graphics.PorterDuffColorFilter(e < 55 ? 0xFFFFFFFF : 0xFF000000, android.graphics.PorterDuff.Mode.SRC_IN));
            frame(c, star, 5, 4, cx, cy, Math.min(W, H) * 1.3f, false, 255);
            sp.setColorFilter(null);
            return;
        }
        int fi = (int) Math.min(4, (e - 110) / 70);
        frame(c, star, 5, fi, cx, cy, Math.min(W, H) * (0.55f + 0.5f * fi / 4f), false, (int) (255 * Math.min(1, (520 - e) / 160f)));
    }

    /** Dibuja el fotograma i de una tira de n; bottom=true: (cx, y) es el centro de abajo; si no, el centro. */
    private void frame(Canvas c, Bitmap b, int n, int i, float cx, float y, float w, boolean bottom, int alpha) {
        if (b == null || alpha <= 0) return;
        int fw = b.getWidth() / n, fh = b.getHeight();
        src.set(i * fw, 0, i * fw + fw, fh);
        float h = w * fh / fw;
        float top = bottom ? y - h : y - h / 2;
        dst.set(cx - w / 2, top, cx + w / 2, top + h);
        sp.setAlpha(Math.min(255, alpha));
        c.drawBitmap(b, src, dst, sp);
        sp.setAlpha(255);
    }

    private float shakeAt(long T, long now) {
        float s = 0;
        for (float[] h : HITS) s = Math.max(s, decay(T, T_EX + (long) h[0], 260, 9));
        if (T >= T_BEAM && T < T_BOOM) s = Math.max(s, 3.5f);
        s = Math.max(s, decay(T, T_BOOM, 600, 16));
        s = Math.max(s, decay(T, T_SMASH, 350, 14));
        s = Math.max(s, decay(T, T_CRASH, 600, 16));
        if (T >= T_CRASH && T < T_CRASH + SLIDE) s = Math.max(s, 7 * (1 - (T - T_CRASH) / (float) SLIDE));
        if (T >= T_KFIRE && T < T_KWIDE) s = Math.max(s, 6);
        if (T >= T_PUSH && T < T_BREAK) s = Math.max(s, 4);
        s = Math.max(s, decay(T, T_BREAK, 700, 18));
        if (T >= T_HOLD) s = Math.max(s, 2 + 4 * meter + decay(now, lastTap, 140, 5));
        return s;
    }

    private float flashAt(long T, long now) {
        float f = 0;
        for (float[] h : HITS) f = Math.max(f, decay(T, T_EX + (long) h[0], 90, 0.5f));
        f = Math.max(f, decay(T, T_BOOM, 500, 1));
        f = Math.max(f, decay(T, T_SMASH, 140, 0.7f));
        f = Math.max(f, decay(T, T_CRASH, 300, 0.8f));
        f = Math.max(f, decay(T, T_KFIRE, 220, 0.7f));
        f = Math.max(f, decay(T, T_PUSH, 200, 0.6f));
        f = Math.max(f, decay(T, T_BREAK, 380, 1));
        if (stageT[2] > 0) f = Math.max(f, decay(T, stageT[2], 260, 1));   // corte a la superficie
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
        StoryFx.panX = camX; StoryFx.panY = camY;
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
        float tz = Math.max(0.5f, Math.min(1f, Math.min(W * 0.72f / Math.max(1, Math.abs(o[0] - s[0])), H * 0.55f / Math.max(1, Math.abs(o[1] - s[1])))));
        float tx = (o[0] + s[0]) / 2, ty = (o[1] + s[1]) / 2 - H * 0.05f;
        if (T < T_EX) { tx = W / 2f; ty = H / 2f; tz = 1; }
        if (ms > CHASE - 500) { float k = ease((ms - (CHASE - 500)) / 400f); tx = lerp(tx, W / 2f, k); ty = lerp(ty, H / 2f, k); tz = lerp(tz, 1, k); }
        follow(tx, ty, tz, dt, 5.5f, W, H);
        spaceBg(c, W, H, T);
        c.save();
        applyCam(c, W, H);
        float h = H * 0.17f * kl;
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
        ShadowFx.draw(c, s[0], s[1], h, T, 255, 0, sHit, o[0] > s[0]);          // mira hacia Omegamon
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
        float h = H * 0.17f * kl, gy = H * 0.62f;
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
            
            spark(c, meetX, meetY, W * 0.12f, W * 0.16f, T);
        } else smoke(c, W * 0.5f, H * 0.48f, T - T_BOOM, (int) (W * sF));
    }

    // ------------------------------------------------------------------ 4-5: a la luna
    private void drawToMoon(Canvas c, int W, int H, long T, float dt) {
        if (T >= T_LAND) { drawLanding(c, W, H, T, dt); return; }      // al llegar a la luna: plano de la superficie
        float ox0 = W * 0.5f, oy0 = H * 0.58f, h = H * 0.17f * kl;
        float limb = (MOON_X - MOON_R) * W;
        // Omegamon: quieto hasta el golpe, luego sale disparado a la derecha
        float fe = Math.max(0, T - T_SMASH) / 1000f;
        float oxw = ox0 + W * (2.6f * fe + 0.9f * fe * fe), oyw = oy0 - H * 0.06f * (float) Math.sin(Math.min(1, fe / 1.6f) * Math.PI);
        boolean crashed = T >= T_CRASH;
        if (crashed) { oxw = limb; oyw = H * 0.52f; }
        // camara
        float tx, ty = H / 2f;
        if (T < T_SMASH) tx = W / 2f;
        else tx = Math.min(CAM_MOON_X * W, oxw + W * 0.25f);              // por delante de el: se ve venir la luna
        if (T >= T_SMASH && !crashed && T > T_SMASH + 120) {          // la camara va pegada a el mientras vuela
            float ox = camX; camX = tx; camY = ty; camZ = 1; camVX = dt > 0 ? (camX - ox) / dt : 0;
        } else if (T >= T_SMASH) follow(tx, ty, 1, dt, 6f, W, H);
        else { camX = tx; camY = ty; camZ = 1; camVX = 0; }
        spaceBg(c, W, H, T);
        if (T < T_SMASH + 300) smoke(c, W * 0.5f - (camX - W / 2f), H * 0.48f, T - T_BOOM, (int) (W * sF));
        c.save();
        applyCam(c, W, H);
        drawMoon(c, MOON_X * W, H * 0.5f, MOON_R * 2 * W);
        // la Sombra aparece a la izquierda y golpea de izquierda a derecha
        float sx = lerp(W * 0.20f, ox0 - h * 0.45f, ease((T - (T_SMASH - 180)) / 180f)), sy = oy0;
        if (T < T_SMASH + 700) {
            float k = ease((T - (T_SMASH - 350)) / 250f);
            aura(c, sx, sy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.2f * k);
            ShadowFx.draw(c, sx, sy, h, T, (int) (255 * k), (1 - k) * 10 * d, false, ox0 > sx);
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


    // ------------------------------------------------------------------ 5: kamehameha, desde lejos y la Sombra dentro del rayo
    /** En la superficie: Omegamon (mirando arriba a la izquierda) carga el cañon y suelta una bola de fuego enorme. */
    private void drawKame(Canvas c, int W, int H, long T) {
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        drawSurface(c, W, H, T);
        float gy = H * 0.80f, h = H * 0.24f * kl, ox = W * 0.68f;
        boolean fired = T >= T_KFIRE;
        float charge = ease((T - T_KCH) / (float) (T_KFIRE - T_KCH));
        aura(c, ox, gy, h, 0xFFFFC860, 0xFFFFFFFF, T, 0.8f + charge * 0.9f + (fired ? 0.4f : 0));
        for (int i = 0; i < 10; i++) {                                // polvo del crater
            float px0 = ox + (i - 5) * W * 0.05f, py0 = gy - (float) Math.abs(Math.sin(T / 300.0 + i)) * H * 0.02f * (1 + charge);
            p.setStyle(Paint.Style.FILL); p.setColor(0x669A9AA8); c.drawCircle(px0, py0, (6 + i % 3 * 4) * d, p);
        }
        int fire = 14;
        int of = !fired ? Math.min(fire - 1, (int) (charge * fire)) : fire + (int) ((T / 60) % 2);
        omegaAt(c, "cannon", of, ox, gy, h, false);
        float mx = ox - h * 0.62f, my = gy - h * 0.66f;
        float dx = -1f, dy = -0.42f, dl = (float) Math.hypot(dx, dy); dx /= dl; dy /= dl;
        if (!fired) {
            // bolitas de energia que vienen hacia la boca del cañon y la bola que crece (sprites naranjas)
            for (int i = 0; i < 6; i++) {
                float ph = ((T + i * 173) % 650) / 650f;
                double an = i * 1.047 + (T / 2600.0);
                float r1 = W * sF * 0.32f * (1 - ph);
                frame(c, cargaChispaO, 4, (i + (int) (T / 80)) % 4, mx + (float) Math.cos(an) * r1, my + (float) Math.sin(an) * r1,
                        W * sF * 0.05f * (1 - ph * 0.5f), false, (int) (255 * Math.min(1, ph * 4)));
            }
            frame(c, cargaBolaO, 4, (int) ((T / 70) % 4), mx, my, W * sF * (0.05f + 0.17f * charge), false, 255);
        } else {
            float grow = ease((T - T_KFIRE) / 220f);
            float L = W * 2.2f * grow;
            beamAge = T - T_KFIRE;
            beam(c, mx, my, mx + dx * L, my + dy * L, h * 0.55f, 0xFFFF8A1E, T);
            beamAge = -1;
            frame(c, cargaBolaO, 4, (int) ((T / 60) % 4), mx, my, h * 0.42f, false, 255);   // la boca del cañon ardiendo
        }
    }

    /**
     * Omegamon llega a la luna: desde la superficie se le ve caer del cielo cada vez mas rapido, dando vueltas, y
     * estrellarse justo donde luego carga el kamehameha (polvo, crater, piedras y el destello del golpe).
     */
    private void drawLanding(Canvas c, int W, int H, long T, float dt) {
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        float gx = W * 0.68f, gy = H * 0.80f, hEnd = H * 0.24f * kl;
        float xi = gx - W * 0.34f;                                          // donde cae; luego se arrastra hasta gx
        // la camara gira: el borde de la luna (que venia a la derecha, en vertical) acaba siendo el suelo de abajo
        float rk = ease(Math.min(1, (T - T_LAND) / 650f)), rot = -90 * (1 - rk);
        spaceBg(c, W, H, T);
        c.save();
        c.rotate(rot, gx, gy);                                              // gira alrededor del sitio del choque
        if (rot < -1) {                                                     // mientras gira, el suelo sigue mas alla del encuadre
            c.save(); c.translate(0, H * 0.6f); drawSurface(c, W, H, T); c.restore();
            c.save(); c.translate(W * 0.9f, 0); drawSurface(c, W, H, T); c.restore();
        }
        drawSurface(c, W, H, T);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        if (T < T_CRASH) {
            float k = (T - T_LAND) / (float) (T_CRASH - T_LAND);
            p.setColor(((int) (130 * k * rk) << 24));                            // su sombra en el suelo, que crece
            c.drawOval(new RectF(xi - W * 0.14f * k, gy - H * 0.012f * k, xi + W * 0.14f * k, gy + H * 0.014f * k), p);
            c.restore();
            // el, en pantalla: llega por la izquierda (como venia volando) y baja en diagonal hasta el suelo
            float kk = (float) Math.pow(k, 1.4);
            float x0 = W * 0.16f, y0 = H * 0.36f;
            float x = lerp(x0, xi, kk), y = lerp(y0, gy, kk), hh = lerp(H * 0.12f * kl, hEnd, kk);
            float dx = xi - x0, dy = gy - y0, dl = (float) Math.hypot(dx, dy); dx /= dl; dy /= dl;
            trail(c, x - dx * W * 0.7f, y - hh * 0.5f - dy * W * 0.7f, x, y - hh * 0.5f, hh * 0.35f, 0xFFFFE6A0);
            aura(c, x, y, hh, 0xFFFFF2B0, 0xFFFFFFFF, T, 0.6f);
            c.save();
            c.rotate((1 - kk) * (T - T_LAND) * 0.7f, x, y - hh * 0.5f);         // da vueltas y se endereza al llegar
            omegaAt(c, "hurt", 3, x, y, hh, false);
            c.restore();
            return;
        }
        long e = T - T_CRASH;
        float sk = Math.min(1, e / (float) SLIDE);
        float slide = 1 - (float) Math.pow(1 - sk, 2.2);                    // sale disparado y va frenando
        float x = lerp(xi, gx, slide);
        float u = Math.max(2, Math.round(1.6f * d));
        if (!landBurst) { landBurst = true; burstDebris(xi, gy, T, W); }
        if (sk < 1 && rnd.nextFloat() < 0.55f) addDebris(x - W * 0.02f, gy, T, W, false);   // piedras que levanta al arrastrarse
        p.setColor(0x99181C26);                                                  // crater donde cae
        c.drawOval(new RectF(xi - W * 0.16f, gy - H * 0.02f, xi + W * 0.16f, gy + H * 0.024f), p);
        furrow(c, xi, x, gy, H * 0.045f, H * 0.02f, u);                           // el surco que deja
        for (int i = 0; i < 6; i++) {                                            // grietas que salen del surco
            float fx = lerp(xi, gx, th(i + 70) * 0.95f);
            if (fx > x) continue;
            groundCrack(c, fx, gy + (th(i + 71) - 0.5f) * H * 0.012f, th(i + 72) < 0.5f ? -1 : 1, W * (0.05f + 0.08f * th(i + 73)), u, 900 + i,
                    Math.min(1, (e - (fx - xi) / (gx - xi) * SLIDE * 0.6f) / 300f));
        }
        groundCrack(c, xi, gy, -1, W * 0.14f, u, 950, Math.min(1, e / 250f));
        groundCrack(c, xi, gy, 1, W * 0.10f, u, 951, Math.min(1, e / 250f));
        smoke(c, xi, gy - H * 0.04f, e, (int) (W * sF));
        for (int j = 0; j < 7; j++) {                                            // nubes de polvo que va dejando
            long tj = j * 130L, age = e - tj;
            if (age < 0 || tj > SLIDE) continue;
            float pk = Math.min(1, tj / (float) SLIDE), px0 = lerp(xi, gx, 1 - (float) Math.pow(1 - pk, 2.2));
            float rr = H * (0.03f + 0.07f * Math.min(1, age / 700f)), al = Math.max(0, 1 - age / 1100f);
            p.setShader(new RadialGradient(px0, gy - rr * 0.5f, rr, ((int) (150 * al) << 24) | 0xA8ACB8, 0x00A8ACB8, Shader.TileMode.CLAMP));
            c.drawCircle(px0, gy - rr * 0.5f, rr, p); p.setShader(null);
        }
        if (sk < 1) sparks(c, x + hEnd * 0.2f, gy - hEnd * 0.05f, (e % 240), hEnd * 0.5f, (int) (e / 240), 7);   // chispas del roce
        long up = e - SLIDE;                                                     // se levanta
        float lie = sk < 1 ? -78 : -78 * (1 - ease(Math.min(1, up / 380f)));
        if (up > 380) aura(c, gx, gy, hEnd, 0xFFFFC860, 0xFFFFFFFF, T, Math.min(0.8f, (up - 380) / 400f * 0.8f));
        c.save();
        c.rotate(lie, x, gy - hEnd * 0.12f);                                     // tumbado mientras se arrastra
        boolean standing = up > 380;
        omegaAt(c, standing ? "idle" : "hurt", standing ? (omega != null ? omega.frameAt("idle", T, true) : 0) : 3, x, gy + (standing ? 0 : hEnd * 0.06f), hEnd, false);
        c.restore();
        debris(c, T, dt, gy);
        impact(c, xi, gy - H * 0.06f, e, W * 0.8f, 0xFFFFF0B0);
        c.restore();
    }

    /** La luna de lado y de lejos: el rayo sale de ella hacia el espacio; llega la estrella negra y choca contra el. */
    private void drawKameWide(Canvas c, int W, int H, long T) {
        float limb = (MOON_X - MOON_R) * W, ix = limb + W * 0.01f, iy = H * 0.52f;
        camX = limb - W * 0.55f; camY = H * 0.46f; camZ = 0.55f; camVX = 0;
        spaceBg(c, W, H, T);
        c.save();
        applyCam(c, W, H);
        drawMoon(c, MOON_X * W, H * 0.5f, MOON_R * 2 * W);
        float dx = -1f, dy = -0.12f, dl = (float) Math.hypot(dx, dy); dx /= dl; dy /= dl;
        beam(c, ix, iy, ix + dx * W * 4f, iy + dy * W * 4f, W * 0.07f, 0xFFFF8A1E, T);
        // estrella negra que llega desde arriba a la izquierda hasta la punta visible del rayo
        float px0 = ix + dx * W * 1.55f, py0 = iy + dy * W * 1.55f;
        float k = Math.min(1, (T - (T_KWIDE + 250)) / (float) (T_PUSH - T_KWIDE - 250));
        if (k > 0) {
            float e = k * k;
            float sx = lerp(px0 - W * 0.9f, px0, e), sy = lerp(py0 - H * 0.55f, py0, e);
            blackStar(c, px0 - W * 1.3f, py0 - H * 0.8f, sx, sy, 1.4f, T);
        }
        c.restore();
    }

    /**
     * La Sombra choca con el rayo y lo parte en dos (plano cercano); luego, de lejos, se la ve pequeña avanzando por
     * dentro del rayo hacia la luna (la camara la sigue); al llegar a Omegamon, lo rompe.
     */
    private void drawPush(Canvas c, int W, int H, long T, float dt) {
        float limb = (MOON_X - MOON_R) * W, ix = limb + W * 0.01f, iy = H * 0.52f;
        if (T >= T_BREAK) {                                           // el rayo estalla: vista lateral de la luna
            camX = CAM_MOON_X * W; camY = H / 2f; camZ = 1; camVX = 0;
            spaceBg(c, W, H, T);
            c.save(); applyCam(c, W, H);
            drawMoon(c, MOON_X * W, H * 0.5f, MOON_R * 2 * W);
            moonImpact(c, ix, iy, T - T_BREAK, W, 0xFFD9A6FF, 1.4f);
            c.restore();
            return;
        }
        Random rr = new Random(T / 35);
        if (T < T_PUSH + PUSH_CLOSE) {                                 // plano cercano: el rayo se parte en dos
            camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
            spaceBg(c, W, H, T);
            // camara alejada: la Sombra pequeña dentro de un rayo enorme
            float z = 0.62f;
            c.save(); c.scale(z, z, W * 0.5f, H * 0.5f);
            float h = H * 0.22f * kl, hs = H * 0.13f * kl, sx = W * 0.40f, sy = H * 0.58f, fx = sx + hs * 0.30f, fy = sy - hs * 0.48f;
            float open = ease((T - T_PUSH) / 300f);
            // el rayo que llega es gordo; justo donde choca con la Sombra se parte en dos mitades (cada una la mitad de
            // gruesa) que salen de su borde de arriba y de abajo y se van abriendo
            float TH = h * 2.8f;
            beam(c, W * 2.0f, fy, fx, fy, TH, 0xFFFF8A1E, T, false);
            // cada mitad es literalmente la mitad (de arriba o de abajo) del rayo que llega, doblada hacia fuera: en la
            // union coinciden las rayas, el blanco y los bordes, sin nada encima
            halfBeam(c, fx, fy, 180, 70 + 22 * open, W * 2.2f, TH, T, true);       // empiezan rectas (empalme exacto) y se doblan
            halfBeam(c, fx, fy, 180, -(66 + 20 * open), W * 2.2f, TH, T, false);
            aura(c, sx, sy, hs, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.8f);
            c.save(); c.rotate(12, sx, sy - hs * 0.5f);
            ShadowFx.draw(c, sx, sy, hs, T, 255, 0, (T / 90) % 4 == 0, true);    // el rayo le llega por la derecha
            c.restore();
            ball(c, fx, fy, W * 0.06f, T);
            spark(c, fx, fy, W * 0.10f, W * 0.13f, T);
            if (T - T_PUSH < 400) impact(c, fx, fy, T - T_PUSH, W * 0.3f, 0xFFFFFFFF);
            c.restore();
            return;
        }
        // de lejos: la Sombra, pequeña, avanza por el rayo hacia la luna
        float k = (T - T_PUSH - PUSH_CLOSE) / (float) (T_BREAK - T_PUSH - PUSH_CLOSE);
        final float KB = 0.68f;                                        // aqui revienta el kamehameha
        float kk = Math.min(1, k / KB), e = kk < 0.5f ? 2 * kk * kk : 1 - (float) Math.pow(-2 * kk + 2, 2) / 2;   // le cuesta y luego acelera
        float dx = -1f, dy = -0.12f * Math.min(1f, H / (float) W * 2.17f), dl = (float) Math.hypot(dx, dy); dx /= dl; dy /= dl;
        float dStop = W * 0.62f;                                       // donde esta cuando lo rompe (aun lejos de la luna)
        float dist = k < KB ? lerp(W * 1.55f, dStop, e) : dStop * (1 - (float) Math.pow((k - KB) / (1 - KB), 1.6));
        boolean broken = k >= KB;
        long tb = (long) ((k - KB) * (T_BREAK - T_PUSH - PUSH_CLOSE));
        float sx = ix + dx * dist, sy = iy + dy * dist;
        if (T - T_PUSH - PUSH_CLOSE < 50) { camX = (sx + ix) / 2f - W * 0.1f; camY = (sy + iy) / 2f; camZ = 0.55f; camVX = 0; }   // cambio de plano: sin arrastre
        follow((sx + ix) / 2f - W * 0.1f, (sy + iy) / 2f, 0.55f, dt, 4f, W, H);
        spaceBg(c, W, H, T);
        c.save();
        applyCam(c, W, H);
        drawMoon(c, MOON_X * W, H * 0.5f, MOON_R * 2 * W);
        float bt = W * 0.045f, bq = bt * 0.31f;                         // a escala con la luna
        if (!broken) {
            beam(c, ix, iy, sx, sy, bt, 0xFFFF8A1E, T);                               // de la luna hasta la Sombra
            float bx = sx + dx * W * 2.6f, by = sy + dy * W * 2.6f;                     // detras de ella, partido en dos desde ahi
            beam(c, sx - dx * bt * 0.08f, sy - bq, bx, by - bq - W * 0.22f, bt * 0.5f, 0xFFFF8A1E, T + 11, false);
            beam(c, sx - dx * bt * 0.08f, sy + bq, bx, by + bq + W * 0.18f, bt * 0.5f, 0xFFFF8A1E, T + 23, false);
        } else {
            // el rayo revienta en pedazos de pixel que salen despedidos y se apagan; la Sombra sigue sola hacia la luna
            float bx0 = ix + dx * dStop, by0 = iy + dy * dStop;
            float f = Math.min(1, tb / 650f), u = Math.max(2, Math.round(3 * d));
            Random pr = new Random(77);
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 140; i++) {
                float along = pr.nextFloat() * 1.4f - 0.15f;                   // a lo largo de donde estaba el rayo
                float px0 = lerp(ix, bx0 + dx * W * 1.4f, along), py0 = lerp(iy, by0 + dy * W * 1.4f, along) + (pr.nextFloat() - 0.5f) * bt;
                float vx = (pr.nextFloat() - 0.5f) * W * 0.5f, vy = (pr.nextFloat() - 0.5f) * W * 0.6f;
                float qx = Math.round((px0 + vx * f) / u) * u, qy = Math.round((py0 + vy * f) / u) * u;
                int a = (int) (255 * (1 - f));
                if (a <= 0) break;
                int col = i % 3 == 0 ? 0xFFFFF4D0 : i % 3 == 1 ? 0xFFFFA020 : 0xFFFF6A00;
                p.setColor((a << 24) | (col & 0xFFFFFF));
                float sz = (1 + pr.nextInt(3)) * u;
                c.drawRect(qx, qy, qx + sz, qy + sz, p);
            }
            if (tb < 260) impact(c, bx0, by0, tb, W * 0.35f, 0xFFFFD040);
            p.setColor(0x88B04CFF);                                            // estela morada hacia la luna
            p.setStrokeWidth(Math.max(2, 2 * d)); p.setStyle(Paint.Style.STROKE);
            c.drawLine(sx - dx * W * 0.18f, sy - dy * W * 0.18f, sx, sy, p); p.setStyle(Paint.Style.FILL);
        }
        float h = H * 0.022f * kl;                                                         // diminuta al lado de la luna
        aura(c, sx + h * 0.2f, sy + h * 0.5f, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.6f);
        ShadowFx.draw(c, sx + h * 0.2f, sy + h * 0.5f, h, T, 255, 0, false, dx < 0);   // mira al rayo que la empuja
        if (!broken) ball(c, sx + bt * 0.1f, sy, W * 0.018f, T);
        c.restore();
    }

    // ------------------------------------------------------------------ modo final (despues del combate)
    private void eventsFinal(long a, long b) {
        Context c = getContext();
        for (long at : F_CLASH) if (cross(a, b, at)) { Sfx.trueno(c); Fx.large(c); }
        if (cross(a, b, F_SWORD + 200)) Sfx.auraOn(c);
        for (int k = 0; k < 3; k++) if (cross(a, b, F_STEP + k * F_STEP_LEN)) { Sfx.shing(c, 1.15f - k * 0.25f); if (k == 2) Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, F_DASH)) { Sfx.whoosh(c); Sfx.auraOn(c); }
        if (cross(a, b, F_SLASH + 60)) { Sfx.shing(c, 0.5f); Fx.large(c); }   // el espadazo: un solo "piaum" grave
        if (cross(a, b, F_FALL2)) { Sfx.stopLoop(naveId); naveId = Sfx.nave(c); }
        if (cross(a, b, F_DONE - 500)) { Sfx.stopLoop(naveId); naveId = 0; }
    }

    private float shakeFinal(long T) {
        float s = 0;
        for (long at : F_CLASH) s = Math.max(s, decay(T, at, 500, 8));
        for (int k = 0; k < 3; k++) s = Math.max(s, decay(T, F_STEP + k * F_STEP_LEN, 400, 6 + k * 5));
        s = Math.max(s, decay(T, F_SLASH + 60, 600, 18));
        if (T >= F_FALL2) s = Math.max(s, 2 + 6 * ease((T - F_FALL2) / 6000f));
        return s;
    }

    private float flashFinal(long T) {
        float f = 0;
        for (long at : F_CLASH) f = Math.max(f, decay(T, at, 160, 0.45f));
        f = Math.max(f, decay(T, F_CLASH[F_CLASH.length - 1], 400, 1));
        for (int k = 0; k < 3; k++) f = Math.max(f, decay(T, F_STEP + k * F_STEP_LEN, 180, 0.5f));
        f = Math.max(f, decay(T, F_SLASH + 170, 300, 0.5f));      // el golpe ya lo marca el frame de impacto
        return f;
    }

    private static final float[][] FW = {{0, -0.10f, 0.15f}, {900, 0.45f, 0.35f}, {1300, 0.20f, 0.20f}, {1800, 0.60f, 0.25f}, {2200, 0.85f, 0.45f},
            {2700, 0.55f, 0.40f}, {3100, 0.30f, 0.55f}, {3500, 0.48f, 0.32f}, {3900, 0.75f, 0.20f}, {4300, 0.52f, 0.36f},
            {4700, 0.25f, 0.18f}, {5100, 0.50f, 0.30f}, {5800, 0.50f, 0.30f}};
    private static final float[][] FD = {{0, 1.10f, 0.05f}, {900, 0.55f, 0.35f}, {1300, 0.80f, 0.50f}, {1800, 0.62f, 0.25f}, {2200, 0.35f, 0.10f},
            {2700, 0.57f, 0.40f}, {3100, 0.80f, 0.15f}, {3500, 0.50f, 0.32f}, {3900, 0.28f, 0.50f}, {4300, 0.54f, 0.36f},
            {4700, 0.78f, 0.22f}, {5100, 0.52f, 0.30f}, {5800, 0.52f, 0.30f}};

    private void drawFinal(Canvas c, int W, int H, long T, float dt, long now) {
        if (lastBurst >= 0) { dbN = 0; lastBurst = -2; }           // fuera los escombros del salto
        if (T < F_SWORD) { drawEarthSky(c, W, H, T); return; }
        if (T < F_RISE || T >= F_DASH) { if (T < F_FALL) { drawSword(c, W, H, T); return; } }
        else { drawRise(c, W, H, T); return; }
        if (T < F_FALL2) { drawWatch(c, W, H, T - F_FALL); return; }
        drawFall(c, W, H, T - WATCH);                                   // la caida usa su propio reloj (F_FALL..F_END)
    }

    /** En la superficie de la luna, al acabar de hablar: la Sombra pega un super salto hacia arriba y luego Omegamon. */
    private void drawJump(Canvas c, int W, int H, long j, float dt) {
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        spaceBg(c, W, H, j);
        float tilt = ease((j - (J_O + 300)) / 800f) * H * 0.95f;      // al irse los dos, la camara mira hacia arriba
        float sk = Math.max(decay(j, J_S, 350, 7), decay(j, J_O, 350, 9));
        c.save();
        if (sk > 0 && !Fx.reduceShake(getContext())) c.translate((rnd.nextFloat() - 0.5f) * 2 * sk * d, (rnd.nextFloat() - 0.5f) * 2 * sk * d);
        c.translate(0, tilt);
        drawSurface(c, W, H, j);
        float gy = H * 0.72f, h = H * 0.15f * kl, ox = W * 0.36f, sx = W * 0.64f;
        if (j >= J_S) jumpCracks(c, sx, gy, W, j - J_S, 30);
        if (j >= J_O) jumpCracks(c, ox, gy, W, j - J_O, 40);
        if (j >= J_S && lastBurst < J_S) { burstDebris(sx, gy, j, W / 2); lastBurst = J_S; }
        if (j >= J_O && lastBurst < J_O) { burstDebris(ox, gy, j, W / 2); lastBurst = J_O; }
        debris(c, j, dt, gy);
        // la Sombra: se agacha, salta y sale disparada hacia arriba dejando una estela morada
        if (j < J_S) {
            float cr = ease((j - (J_S - 260)) / 260f);
            aura(c, sx, gy, h, 0xFF8A2BE2, 0xFFE0B0FF, j + 500, 1.1f + 0.6f * cr);
            c.save(); c.scale(1 + 0.15f * cr, 1 - 0.2f * cr, sx, gy);
            ShadowFx.draw(c, sx, gy, h, j, 255, 0, false);
            c.restore();
        } else {
            float e = (j - J_S) / 640f, y = gy - H * 2.4f * e * e - H * 0.2f * e;
            if (y > -h * 2) {
                trail(c, sx, gy - h * 0.4f, sx, y - h * 0.5f, h * 0.38f, 0xFFB04CFF);
                aura(c, sx, y, h, 0xFF8A2BE2, 0xFFE0B0FF, j + 500, 1.6f);
                c.save(); c.scale(0.85f, 1.2f, sx, y);
                ShadowFx.draw(c, sx, y, h, j, 255, 0, false);
                c.restore();
            }
        }
        // Omegamon: la mira irse, se agacha y salta detras con su estela dorada
        if (j < J_O) {
            float cr = ease((j - (J_O - 300)) / 300f);
            aura(c, ox, gy, h, 0xFFFFF2B0, 0xFFFFFFFF, j, 1.1f + 0.7f * cr);
            if (j < J_O - 300) omegaAt(c, "idle", omega != null ? omega.frameAt("idle", j, true) : 0, ox, gy, h, true);
            else omegaAt(c, "jump", Math.min(4, omega != null ? omega.frameAt("jump", j - (J_O - 300), false) : 0), ox, gy, h, true);
        } else {
            float e = (j - J_O) / 520f, y = gy - H * 2.6f * e * e - H * 0.25f * e;
            if (y > -h * 2) {
                trail(c, ox, gy - h * 0.4f, ox, y - h * 0.5f, h * 0.38f, 0xFFFFD040);
                aura(c, ox, y, h, 0xFFFFF2B0, 0xFFFFFFFF, j, 1.8f);
                omegaAt(c, "jump", Math.min(8, 5 + (omega != null ? omega.frameAt("jump", j - J_O, false) : 0)), ox, y, h, true);
            }
        }
        c.restore();
        if (j > JUMP - 380) {                                          // a negro para pasar al cielo de la Tierra
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (255 * ease((j - (JUMP - 380)) / 380f))) << 24);
            c.drawRect(0, 0, W, H, p);
        }
    }
    private long lastBurst = -1;

    // ---------------------------------------------------------------- duelo coreografiado (tras el tiroteo, antes del cielo de la Tierra)
    /** Duelo de unos 16 s entre el tiroteo y las estrellas fugaces vistas desde la Tierra. Todo flota en el espacio. */
    private static final long DUEL = 22000 + 1400 + 450 + 350 + 1500 + 1900 + 700 + 1300;   // ... impacto, luna desde la Tierra, hundirla pulsando y golpe final   // ... + QTE de los dos botones, la luna y la vista desde la Tierra
    private static final long D_DASH = 1100, D_LOCK = 1450, D_BREAK = 2500, D_TP0 = 12900, D_TPBIG = 15600,
            D_BAR0 = 16500, D_CAN = 18300, D_CANFIRE = 18900, D_CANHIT = 19150, D_SPACE = 19400;
    /** Combate por el espacio estilo Asura contra Augus (coordenadas de mundo, la camara los sigue):
     *  intercambio de golpes (cada uno manda al otro lejos), espada que se alarga, agarre y lanzamiento, choque doble. */
    private static final long D_PP0 = 2500, D_PP_LEN = 1100, D_EXT0 = 6900, D_EXT_HIT = 7300, D_EXT_BREAK = 8600, D_EXT_BACK = 8900,
            D_GRAB = 9500, D_THROW = 10300, D_TELE = 10650, D_SLAM = 11050, D_SPIN = 11550, D_CLASH2 = 12150;
    private static final int D_PP_N = 4;
    private static final float[] D_PP_TURN = {1.15f, -1.35f, 1.25f, -1.1f};   // giros fuertes: salen hacia arriba o hacia abajo
    /** Espada contra garras: ms (desde D_SW0), quien ataca (0 Omegamon, 1 la Sombra). */
    /** Teletransportes: ms, x, y (pantalla) de cada choque; quien pega (0 Omegamon, 1 la Sombra). */
    private static final float[][] D_TP = {{13400, 0.30f, 0.40f, 0}, {13750, 0.72f, 0.33f, 1}, {14050, 0.44f, 0.72f, 0}, {14320, 0.78f, 0.64f, 1},
            {14560, 0.22f, 0.60f, 1}, {14780, 0.60f, 0.45f, 0}, {15000, 0.36f, 0.28f, 1}, {15200, 0.66f, 0.76f, 0}};
    private static final int D_NBALL = 7;
    private static final long D_BALL_GAP = 230, D_BALL_FLY = 380;
    /** Persecucion final por el espacio: choques (ms, x, y en pantalla). */
    private static final float[][] D_EC = {{19900, 0.62f, 0.36f}, {20350, 0.30f, 0.62f}, {20750, 0.70f, 0.70f}, {21150, 0.40f, 0.30f}, {21500, 0.5f, 0.5f}};
    private long lastDuel = -1;

    private void eventsDuel(long a, long b) {
        Context c = getContext();
        if (cross(a, b, 60)) { Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, 750)) { Sfx.auraOn(c); Music.aura(c, true); }
        if (cross(a, b, D_DASH)) Sfx.whoosh(c);
        if (cross(a, b, D_LOCK)) { Sfx.talesBum(c); Sfx.talesImpacto(c); Fx.large(c); }
        if (cross(a, b, D_LOCK + 450)) { Sfx.crunch(c); Fx.medium(c); }
        if (cross(a, b, D_BREAK)) { Sfx.talesImpacto(c); Sfx.whoosh(c); Fx.large(c); }
        for (int k = 0; k < D_PP_N; k++) {                            // intercambio de golpes
            long t0 = D_PP0 + k * D_PP_LEN;
            if (cross(a, b, t0 + 20)) Sfx.whoosh(c);
            if (cross(a, b, t0 + 300)) { Sfx.talesImpacto(c); Sfx.talesBum(c); Fx.large(c); }
            if (cross(a, b, t0 + 820)) Sfx.auraOn(c);
        }
        if (cross(a, b, D_EXT0)) Sfx.whoosh(c);
        if (cross(a, b, D_EXT_HIT - 120)) { Sfx.shing(c, 0.7f); Sfx.ondaOmega(c); }
        if (cross(a, b, D_EXT_HIT)) { Sfx.talesImpacto(c); Fx.large(c); }
        if (cross(a, b, D_EXT_HIT + 500)) Sfx.crunch(c);
        if (cross(a, b, D_EXT_HIT + 900)) Sfx.crunch(c);
        if (cross(a, b, D_EXT_BREAK)) { Sfx.talesBum(c); Sfx.crystal(c); Fx.large(c); }
        if (cross(a, b, D_EXT_BACK)) Sfx.whoosh(c);
        if (cross(a, b, D_GRAB)) { Sfx.talesBum(c); Fx.large(c); }
        if (cross(a, b, D_GRAB + 300)) Sfx.whoosh(c);
        if (cross(a, b, D_GRAB + 650)) Sfx.whoosh(c);
        if (cross(a, b, D_THROW)) { Sfx.talesGolpeFuerte(c); Sfx.whoosh(c); Fx.large(c); }
        if (cross(a, b, D_TELE)) Sfx.whoosh(c);
        if (cross(a, b, D_SLAM)) { Sfx.talesImpacto(c); Sfx.talesBum(c); Fx.large(c); }
        if (cross(a, b, D_SPIN)) Sfx.auraOn(c);
        if (cross(a, b, D_SPIN + 300)) Sfx.whoosh(c);
        if (cross(a, b, D_CLASH2)) { Sfx.talesImpacto(c); Sfx.talesBum(c); Fx.large(c); }
        for (float[] e : D_TP) {
            long at = (long) e[0];
            if (cross(a, b, at - 120)) Sfx.whoosh(c);
            if (cross(a, b, at)) { Sfx.talesBum(c); Fx.medium(c); }
        }
        if (cross(a, b, D_TPBIG - 120)) Sfx.whoosh(c);
        if (cross(a, b, D_TPBIG)) { Sfx.talesBum(c); Sfx.talesImpacto(c); Fx.large(c); }
        for (int i = 0; i < D_NBALL; i++) {
            long at = D_BAR0 + i * D_BALL_GAP;
            if (cross(a, b, at)) Sfx.rayoSombra(c);
            if (cross(a, b, at + D_BALL_FLY)) { Sfx.talesGolpe(c); Fx.small(c); }
        }
        if (cross(a, b, D_CAN)) Sfx.auraOn(c);
        if (cross(a, b, D_CANFIRE)) { Sfx.ondaOmega(c); Sfx.rayoOmega(c); }
        if (cross(a, b, D_CANHIT)) { Sfx.talesImpacto(c); Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, D_SPACE + 100)) Sfx.whoosh(c);
        for (int i = 0; i < D_EC.length; i++) {
            long at = (long) D_EC[i][0];
            if (cross(a, b, at - 150)) Sfx.whoosh(c);
            if (cross(a, b, at)) { if (i == D_EC.length - 1) { Sfx.talesBum(c); Sfx.talesImpacto(c); Fx.large(c); } else { Sfx.talesBum(c); Fx.medium(c); } }
        }
        eventsQte(a, b);
    }

    private float duelShake(long t) {
        float s = decay(t, 0, 600, 12);
        s = Math.max(s, decay(t, D_LOCK, 450, 16));
        if (t > D_LOCK && t < D_BREAK) s = Math.max(s, 3 + 3 * ease((t - D_LOCK) / 1000f));
        s = Math.max(s, decay(t, D_BREAK, 400, 12));
        for (int k = 0; k < D_PP_N; k++) s = Math.max(s, decay(t, D_PP0 + k * D_PP_LEN + 300, 500, 18));
        s = Math.max(s, decay(t, D_EXT_HIT, 600, 18));
        if (t > D_EXT_HIT && t < D_EXT_BREAK) s = Math.max(s, 4);
        s = Math.max(s, decay(t, D_EXT_BREAK, 400, 12));
        s = Math.max(s, decay(t, D_GRAB, 300, 10));
        s = Math.max(s, decay(t, D_THROW, 300, 10));
        s = Math.max(s, decay(t, D_SLAM, 600, 20));
        s = Math.max(s, decay(t, D_CLASH2, 700, 22));
        for (float[] e : D_TP) s = Math.max(s, decay(t, (long) e[0], 200, 8));
        s = Math.max(s, decay(t, D_TPBIG, 600, 16));
        for (int i = 0; i < D_NBALL; i++) s = Math.max(s, decay(t, D_BAR0 + i * D_BALL_GAP + D_BALL_FLY, 150, 4));
        if (t > D_CAN && t < D_CANFIRE) s = Math.max(s, 2 + 3 * ease((t - D_CAN) / 600f));
        s = Math.max(s, decay(t, D_CANHIT, 600, 16));
        for (int i = 0; i < D_EC.length; i++) s = Math.max(s, decay(t, (long) D_EC[i][0], 350, i == D_EC.length - 1 ? 16 : 8));
        s = Math.max(s, qShake(t));
        return s;
    }

    /** Golpe de zoom de la camara en cada impacto. */
    private float duelPunch(long t) {
        float z = decay(t, D_LOCK, 300, 0.10f);
        for (int k = 0; k < D_PP_N; k++) z = Math.max(z, decay(t, D_PP0 + k * D_PP_LEN + 300, 280, 0.12f));
        z = Math.max(z, decay(t, D_EXT_HIT, 300, 0.12f));
        z = Math.max(z, decay(t, D_SLAM, 300, 0.14f));
        z = Math.max(z, decay(t, D_CLASH2, 350, 0.16f));
        for (float[] e : D_TP) z = Math.max(z, decay(t, (long) e[0], 180, 0.05f));
        z = Math.max(z, decay(t, D_TPBIG, 320, 0.12f));
        z = Math.max(z, decay(t, D_CANHIT, 320, 0.10f));
        for (float[] e : D_EC) z = Math.max(z, decay(t, (long) e[0], 220, 0.07f));
        return z;
    }

    private float duelFlash(long t) {
        float f = 1 - ease(t / 650f);                                 // viene del blanco del choque del tiroteo
        f = Math.max(f, decay(t, D_LOCK, 200, 0.8f));
        f = Math.max(f, decay(t, D_BREAK, 150, 0.45f));
        f = Math.max(f, decay(t, D_EXT_BREAK, 150, 0.5f));
        f = Math.max(f, decay(t, D_GRAB, 100, 0.35f));
        f = Math.max(f, decay(t, D_THROW, 100, 0.35f));
        for (float[] e : D_TP) f = Math.max(f, decay(t, (long) e[0], 80, 0.3f));
        f = Math.max(f, decay(t, D_TPBIG, 260, 0.85f));
        f = Math.max(f, decay(t, D_CANHIT, 300, 0.9f));
        for (int i = 0; i < D_EC.length; i++) f = Math.max(f, decay(t, (long) D_EC[i][0], 160, i == D_EC.length - 1 ? 1f : 0.45f));
        f = Math.max(f, qFlash(t));
        return f;
    }

    /** Vaiven de flotar en el espacio. */
    private float hover(long t, float ph, float h) { return (float) Math.sin(t / 360.0 + ph) * h * 0.06f; }

    /** Omegamon con su aura (y opcionalmente transparente, para las imagenes residuales). */
    private void duelO(Canvas c, String anim, long animT, boolean loop, float x, float foot, float h, boolean right, int alpha, float pow, long T) {
        if (alpha <= 0) return;
        if (pow > 0) aura(c, x, foot, h, 0xFFFFF2B0, 0xFFFFFFFF, T, pow * alpha / 255f);
        int f = omega != null ? omega.frameAt(anim, animT, loop) : 0;
        px.setAlpha(alpha);
        omegaAt(c, anim, f, x, foot, h, right);
        px.setAlpha(255);
    }

    private void duelS(Canvas c, float x, float foot, float h, long T, boolean faceRight, boolean hit, int alpha, float pow) {
        duelS(c, x, foot, h, T, faceRight, hit, alpha, pow, 0, 1, 1);
    }

    /** La Sombra con postura: lean = grados hacia donde ataca, sx/sy = estirarse al lanzarse o encogerse al chocar. */
    private void duelS(Canvas c, float x, float foot, float h, long T, boolean faceRight, boolean hit, int alpha, float pow, float lean, float sx, float sy) {
        duelS(c, x, foot, h, T, faceRight, hit, alpha, pow, lean, sx, sy, ShadowFx.P_IDLE);
    }

    private void duelS(Canvas c, float x, float foot, float h, long T, boolean faceRight, boolean hit, int alpha, float pow, float lean, float sx, float sy, int pose) {
        if (alpha <= 0) return;
        if (pow > 0) aura(c, x, foot, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, pow * alpha / 255f);
        float cy = foot - h * 0.5f;
        c.save();
        c.rotate(faceRight ? lean : -lean, x, cy);
        c.scale(sx, sy, x, cy);
        ShadowFx.draw(c, x, foot, h, T, alpha, 0, hit, faceRight, pose);
        c.restore();
    }

    /** Zarpazo de la Sombra: tres arañazos morados curvos que se dibujan y se apagan. */
    private void claw(Canvas c, float x, float y, float size, long e, boolean toRight) {
        if (e < 0 || e > 300) return;
        float k = Math.min(1, e / 110f), fade = 1 - Math.max(0, (e - 110) / 190f);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 3; i++) {
            float off = (i - 1) * size * 0.22f;
            RectF r = new RectF(x - size * 0.6f, y - size * 0.6f + off, x + size * 0.6f, y + size * 0.6f + off);
            p.setStrokeWidth(size * (0.11f - 0.02f * Math.abs(i - 1)));
            p.setColor(((int) (235 * fade) << 24) | 0xC070FF);
            c.drawArc(r, toRight ? 200 : -20, (toRight ? 1 : -1) * 120 * k, false, p);
            p.setStrokeWidth(size * 0.04f);
            p.setColor(((int) (255 * fade) << 24) | 0xF4E0FF);
            c.drawArc(r, toRight ? 200 : -20, (toRight ? 1 : -1) * 120 * k, false, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);

    /** La Tierra (de la imagen de Aitor): si se dibuja mas pequeña que el sprite se suaviza para que no salgan dientes. */
    private void drawEarthFar(Canvas c, float ex, float ey, float es) {
        if (earthFar == null) return;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(ex, ey, es * 0.62f, 0x664FD0FF, 0x004FA8FF, Shader.TileMode.CLAMP));
        c.drawCircle(ex, ey, es * 0.62f, p); p.setShader(null);
        c.drawBitmap(earthFar, null, new RectF(ex - es / 2, ey - es / 2, ex + es / 2, ey + es / 2), es < earthFar.getWidth() ? smooth : px);
    }

    /** Fondo del duelo: espacio, la luna abajo a la izquierda y la Tierra pequeña y quieta al fondo. */
    private void duelBg(Canvas c, int W, int H, long t, float pan, float panY) {
        camX = W / 2f + pan; camY = H / 2f + panY; camZ = 1;
        spaceBg(c, W, H, t);
        float mz = Math.max(W, H);
        // la luna y la Tierra estan muy lejos: casi no se mueven aunque la camara corra mucho
        drawMoon(c, W * 0.17f - Math.max(-W * 0.12f, Math.min(W * 0.12f, pan * 0.04f)), H * 1.0f - Math.max(-H * 0.06f, Math.min(H * 0.06f, panY * 0.04f)), mz * 0.40f);
        drawEarthFar(c, W * 0.84f - Math.max(-W * 0.05f, Math.min(W * 0.05f, pan * 0.015f)), H * 0.20f - Math.max(-H * 0.03f, Math.min(H * 0.03f, panY * 0.015f)), Math.min(W, H) * 0.16f);
    }

    private void drawDuel(Canvas c, int W, int H, long t, float dt) {
        if (lastBurst >= 0) { dbN = 0; lastBurst = -2; }
        float h = H * 0.17f * kl;
        float pan = 0, panY = 0;
        boolean world = t >= D_BREAK && t < D_TP0;
        if (world) { worldCam(W, H, t, h); pan = wcX - W / 2f; panY = wcY - H / 2f; }
        else camInit = false;
        if (t >= D_SPACE) { pan = W * 0.35f * (float) Math.sin((t - D_SPACE) / 900.0); panY = H * 0.12f * (float) Math.sin((t - D_SPACE) / 650.0); }
        float sk = duelShake(t);
        c.save();
        if (sk > 0 && !Fx.reduceShake(getContext())) c.translate((rnd.nextFloat() - 0.5f) * 2 * sk * d, (rnd.nextFloat() - 0.5f) * 2 * sk * d);
        if (t < Q0) duelBg(c, W, H, t, t >= D_TP0 && t < D_SPACE ? 0 : pan, t >= D_TP0 && t < D_SPACE ? 0 : panY);
        float gy = H * 0.66f;
        // camara viva: se acerca en los cuerpo a cuerpo, se inclina un poco y da un golpe de zoom en cada impacto
        float zin = world ? wcZ - 1 : 0.32f * ease((t - 900) / 500f);
        if (t >= D_LOCK && t < D_BREAK) zin += 0.12f * ease((t - D_LOCK) / 900f);
        zin += duelPunch(t);
        float rot = t >= Q0 ? 0 : (float) Math.sin(t / 1300.0) * 3.5f;
        if (t >= Q0) zin = 0;
        if (t >= D_LOCK && t < D_BREAK) rot += (float) Math.sin(t / 90.0) * 0.8f;
        c.save();
        c.rotate(rot, W * 0.5f, H * 0.5f);
        if (world) c.scale(1 + zin, 1 + zin, W * 0.5f, H * 0.5f);
        else c.scale(1 + zin, 1 + zin, W * 0.5f, gy - h * 0.5f);
        if (t < D_BREAK) duelRush(c, W, H, t, h, gy);
        else if (t < D_TP0) duelWorld(c, W, H, t, h);
        else if (t < D_BAR0 - 100) duelTeleport(c, W, H, t, h);
        else if (t < D_SPACE) duelBarrage(c, W, H, t, h);
        else if (t < Q0) duelChase(c, W, H, t, h, pan, panY);
        else duelQte(c, W, H, t, h);
        c.restore();
        c.restore();
        long ib = duelBigHit(t);
        if (ib >= 0 && ib < 120 && !Fx.reduceFlash(getContext())) {          // fotograma de impacto: blanco y luego negro
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(ib < 45 ? 0xF0FFFFFF : 0xC8000000);
            c.drawRect(0, 0, W, H, p);
        }
        float fl = duelFlash(t);
        if (fl > 0) {
            if (Fx.reduceFlash(getContext()) && t > 650) fl *= 0.35f;
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (255 * Math.min(1, fl)) << 24) | 0xFFFFFF);
            c.drawRect(0, 0, W, H, p);
        }
        if (t > DUEL - 450) {                                          // al azul oscuro del cielo de la Tierra
            p.setShader(null); p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (255 * ease((t - (DUEL - 450)) / 400f))) << 24 | 0x050A1E);
            c.drawRect(0, 0, W, H, p);
        }
    }

    /** 1-2: salen despedidos de la explosion, encienden el aura y se embisten en diagonal; se quedan empujando hasta saltar. */
    private void duelRush(Canvas c, int W, int H, long t, float h, float gy) {
        float cx = W * 0.5f, cyF = gy;                                // punto del choque (pies)
        float oX0 = W * 0.24f, oY0 = H * 0.80f, sX0 = W * 0.76f, sY0 = H * 0.50f;   // de donde salen: en diagonal
        if (t < 900) {                                                // restos de la explosion
            float k = ease(t / 900f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx, gy - h * 0.5f, H * (0.25f + 0.3f * k), ((int) (200 * (1 - k)) << 24) | 0xFFB060, 0x00FF8030, Shader.TileMode.CLAMP));
            c.drawCircle(cx, gy - h * 0.5f, H * (0.25f + 0.3f * k), p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((8 - 6 * k) * d);
            p.setColor(((int) (200 * (1 - k)) << 24) | 0xD08CFF); c.drawCircle(cx, gy - h * 0.5f, H * (0.1f + 0.6f * k), p);
            p.setStyle(Paint.Style.FILL);
        }
        if (t < 700) {                                                // despedidos dando vueltas
            float k = 1 - (1 - t / 700f) * (1 - t / 700f);
            float ox = lerp(cx - W * 0.05f, oX0, k), oy = lerp(gy, oY0, k), sx = lerp(cx + W * 0.05f, sX0, k), sy = lerp(gy, sY0, k);
            float rot = 300 * (1 - k);
            c.save(); c.rotate(-rot, ox, oy - h * 0.5f); duelO(c, "hurt", t, false, ox, oy, h, true, 255, 0, t); c.restore();
            duelS(c, sx, sy, h, t, false, true, 255, 0, -rot, 1, 1, ShadowFx.P_RECOIL);
            return;
        }
        if (t < D_DASH) {                                             // se recuperan flotando y encienden el aura; la Sombra se encorva
            float k = ease((t - 700) / 400f);
            float ox = oX0, oy = oY0 + hover(t, 0, h), sx = sX0, sy = sY0 + hover(t, 2, h);
            c.save(); c.scale(1 + 0.08f * k, 1 - 0.1f * k, ox, oy); duelO(c, "idle", t, true, ox, oy, h, true, 255, 0.8f + 1.0f * k, t); c.restore();
            duelS(c, sx, sy, h, t, false, false, 255, 0.8f + 1.0f * k, 18 * k, 1 + 0.12f * k, 1 - 0.15f * k, k > 0.3f ? ShadowFx.P_WIND : ShadowFx.P_IDLE);
            return;
        }
        float ox, oy, sx, sy, jx = 0, jy = 0, sLean, sSx = 1, sSy = 1;
        String oa; long oat; boolean oLoop = true;
        if (t < D_LOCK) {                                             // embestida en diagonal (acelerando)
            float k = (t - D_DASH) / (float) (D_LOCK - D_DASH); k = k * k;
            ox = lerp(oX0, cx - h * 0.42f, k); oy = lerp(oY0, cyF, k);
            sx = lerp(sX0, cx + h * 0.42f, k); sy = lerp(sY0, cyF, k);
            oa = "run"; oat = t;
            sLean = 28; sSx = 1.3f; sSy = 0.82f;                       // se estira hacia delante
            trail(c, oX0 - h * 0.3f, oY0 - h * 0.5f, ox, oy - h * 0.5f, h * 0.35f, 0xFFFFD040);
            trail(c, sX0 + h * 0.3f, sY0 - h * 0.5f, sx, sy - h * 0.5f, h * 0.35f, 0xFFB04CFF);
        } else {                                                      // empujandose: giran juntos, rayos entre los dos
            float k = ease((t - D_LOCK) / (float) (D_BREAK - D_LOCK));
            jx = (rnd.nextFloat() - 0.5f) * 3 * d; jy = (rnd.nextFloat() - 0.5f) * 3 * d;
            float push = (float) Math.sin((t - D_LOCK) / 160.0) * h * 0.08f;
            float spin = (float) Math.toRadians(25 * k);               // el bloque gira poco a poco
            float rx = h * 0.42f * (float) Math.cos(spin), ry = h * 0.42f * (float) Math.sin(spin);
            ox = cx - rx + push; oy = cyF + ry; sx = cx + rx + push; sy = cyF - ry;
            oa = "stop"; oat = 1000; oLoop = false;
            sLean = 22 + 8 * (float) Math.sin((t - D_LOCK) / 110.0); sSx = 1.12f; sSy = 0.92f;
            speedLines(c, W, H, cx, gy - h * 0.5f, t, 0.5f);
        }
        float mx = (ox + sx) / 2, my = (oy + sy) / 2 - h * 0.55f;
        if (t >= D_LOCK) {
            long e = t - D_LOCK;
            if (star != null && e < 420) frame(c, star, 5, (int) Math.min(4, e / 80), mx, my, Math.min(W, H) * 0.75f, false, (int) (255 * Math.min(1, (420 - e) / 150f)));
            for (int r = 0; r < 3; r++) {
                float rk = ((e + r * 260) % 780) / 780f;
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((5 - 4 * rk) * d);
                p.setColor(((int) (170 * (1 - rk)) << 24) | (r % 2 == 0 ? 0xFFE7A0 : 0xD9A6FF));
                c.drawCircle(mx, my, h * (0.3f + 1.6f * rk), p);
            }
            p.setStyle(Paint.Style.FILL);
        }
        duelO(c, oa, oat, oLoop, ox + jx, oy + jy, h, true, 255, t >= D_LOCK ? 2.1f : 1.8f, t);
        duelS(c, sx - jx, sy - jy, h, t, false, false, 255, t >= D_LOCK ? 2.1f : 1.8f, sLean, sSx, sSy, t >= D_LOCK ? (((t - D_LOCK) / 260) % 2 == 0 ? ShadowFx.P_GRAB : ShadowFx.P_SLASH_B) : ShadowFx.P_WIND);
        if (t >= D_LOCK) {
            if (rnd.nextFloat() < 0.6f) lightning(c, mx, my - h * 0.3f, mx + (rnd.nextFloat() - 0.5f) * h * 1.6f, my + (rnd.nextFloat() - 0.5f) * h * 1.2f, rnd.nextBoolean() ? 0xFFFFF2B0 : 0xFFE0B0FF);
            impact(c, mx, my, (t - D_LOCK) % 380, h * 0.9f, ((t - D_LOCK) / 380) % 2 == 0 ? 0xFFFFF0A0 : 0xFFD9A6FF);
            claw(c, mx + h * 0.1f, my, h * 0.6f, (t - D_LOCK) % 520, false);   // la Sombra araña mientras empuja
        }
    }

    // ---------- combate por el espacio (estilo Asura contra Augus): coordenadas de mundo y camara que los sigue
    private float wcX, wcY, wcZ = 1; private long wcLast = -1; private boolean camInit;
    private float[][] pp;            // por cada golpe del intercambio: atacanteX/Y al golpear, victimaX/Y al golpear, victimaX/Y al acabar de volar
    private int ppW = -1;

    /** Momento del golpe gordo mas cercano (para el fotograma de impacto), o -1. */
    private long duelBigHit(long t) {
        long[] hits = {D_LOCK, D_PP0 + 300, D_PP0 + D_PP_LEN + 300, D_PP0 + 2 * D_PP_LEN + 300, D_PP0 + 3 * D_PP_LEN + 300,
                D_EXT_HIT, D_SLAM, D_CLASH2, D_TPBIG, D_CANHIT, (long) D_EC[D_EC.length - 1][0]};
        long best = -1;
        for (long hh : hits) { long e = t - hh; if (e >= 0 && e < 120) best = e; }
        return best;
    }

    /** Prepara la cadena de golpes: cada golpe manda a la victima lejos y la victima vuelve atacando. */
    private void ppInit(int W, int H, float h) {
        if (ppW == W && pp != null) return;
        ppW = W; pp = new float[D_PP_N][6];
        float ax = W * 0.30f, ay = H * 0.60f, vx = W * 0.72f, vy = H * 0.46f;     // O empieza atacando
        float dist = W * 1.9f;                                        // salen despedidos muy lejos
        for (int k = 0; k < D_PP_N; k++) {
            float dx = vx - ax, dy = vy - ay, dl = (float) Math.max(1, Math.hypot(dx, dy)); dx /= dl; dy /= dl;
            float hx = vx - dx * h * 0.75f, hy = vy - dy * h * 0.75f;              // donde se para el atacante para pegar
            double tn = D_PP_TURN[k];
            float fx = (float) (dx * Math.cos(tn) - dy * Math.sin(tn)), fy = (float) (dx * Math.sin(tn) + dy * Math.cos(tn));
            float ex = vx + fx * dist, ey = vy + fy * dist;
            pp[k] = new float[]{hx, hy, vx, vy, ex, ey};
            // el golpeado vuelve atacando al que le pego (que se ha quedado donde pego)
            ax = ex; ay = ey; vx = hx; vy = hy;
        }
    }

    /** Estado de los dos en el mundo: {oX, oY, oRot, sX, sY, sRot} y extras en wsInfo. */
    private final float[] ws = new float[6];
    private String wsOA = "idle"; private long wsOT; private boolean wsOLoop, wsSHit, wsORight, wsSRight; private int wsSPose;
    private float wsSLean, wsSSx = 1, wsSSy = 1, wsCamX, wsCamY, wsCamZ = 1;

    /** Zoom para que quepan los dos en pantalla (con margen); nunca mas cerca que z. */
    private float fitZoom(float x1, float y1, float x2, float y2, float z, float h) {
        int W = getWidth(), H = getHeight();
        float zx = W * 0.8f / (Math.abs(x2 - x1) + h * 1.6f), zy = H * 0.8f / (Math.abs(y2 - y1) + h * 1.8f);
        return Math.max(0.3f, Math.min(z, Math.min(zx, zy)));
    }

    private static float easeOut4(float k) { k = Math.max(0, Math.min(1, k)); float u = 1 - k; return 1 - u * u * u * u; }

    private void worldState(int W, int H, long t, float h) {
        ppInit(W, H, h);
        wsOA = "idle"; wsOT = t; wsOLoop = true; wsSHit = false; wsSPose = ShadowFx.P_IDLE; wsSLean = 6; wsSSx = 1; wsSSy = 1;
        ws[2] = 0; ws[5] = 0; wsCamZ = 1.05f;
        if (t < D_EXT0) {
            // ---- intercambio de golpes
            int k = (int) Math.min(D_PP_N - 1, (t - D_PP0) / D_PP_LEN);
            long u = t - D_PP0 - k * D_PP_LEN;
            float[] e = pp[k];
            boolean oAtk = k % 2 == 0;
            // de donde sale el atacante: del final del vuelo anterior (o del sitio del choque)
            float sx0, sy0;
            if (k == 0) { sx0 = W * 0.30f; sy0 = H * 0.60f; } else { sx0 = pp[k - 1][4]; sy0 = pp[k - 1][5]; }
            float ax, ay, vx, vy, aRot = 0, vRot = 0;
            if (u < 300) {                                            // el atacante se lanza
                float kk = (float) Math.pow(u / 300f, 1.6);
                ax = lerp(sx0, e[0], kk); ay = lerp(sy0, e[1], kk); vx = e[2]; vy = e[3];
                wsCamX = lerp(ax, e[2], 0.25f + 0.75f * kk * kk); wsCamY = lerp(ay, e[3], 0.25f + 0.75f * kk * kk); wsCamZ = 1.1f;
            } else {                                                  // golpe: la victima sale volando lejisimos
                float kk = easeOut4((u - 300) / 480f);
                ax = e[0]; ay = e[1];
                vx = lerp(e[2], e[4], kk); vy = lerp(e[3], e[5], kk);
                vRot = (1 - kk) * 540 * (k % 2 == 0 ? 1 : -1);
                wsCamX = vx; wsCamY = vy - h * 0.5f; wsCamZ = 1.0f + 0.1f * (float) Math.max(0, 1 - (u - 300) / 200.0);
            }
            boolean hitting = u > 180 && u < 520;
            if (oAtk) {
                ws[0] = ax; ws[1] = ay; ws[3] = vx; ws[4] = vy; ws[2] = aRot; ws[5] = vRot;
                wsORight = e[2] > e[0]; wsSRight = e[0] > e[2];
                if (u < 180) { wsOA = "run"; wsOT = t; } else if (hitting) { wsOA = "sword_air"; wsOT = u - 120; wsOLoop = false; } else { wsOA = "idle"; }
                wsSHit = u >= 300 && u < 420;
                wsSPose = u < 300 ? ShadowFx.P_WIND : (u < 760 ? ShadowFx.P_RECOIL : ShadowFx.P_WIND);
                wsSLean = u < 300 ? 10 : -25;
            } else {
                ws[3] = ax; ws[4] = ay; ws[0] = vx; ws[1] = vy; ws[5] = aRot; ws[2] = vRot;
                wsSRight = e[2] > e[0]; wsORight = e[0] > e[2];
                if (u < 180) { wsSPose = ShadowFx.P_WIND; wsSLean = 30; wsSSx = 1.3f; wsSSy = 0.82f; }
                else if (hitting) { wsSPose = u < 300 ? ShadowFx.P_SLASH_A : ShadowFx.P_SLASH_B; wsSLean = 32; wsSSx = 1.15f; wsSSy = 0.9f; }
                else wsSPose = ShadowFx.P_IDLE;
                if (u >= 300 && u < 760) { wsOA = "hurt"; wsOT = u - 300; wsOLoop = false; } else if (u < 300) { wsOA = "stop"; wsOT = 1000; wsOLoop = false; }
                else { wsOA = "idle"; }
            }
            return;
        }
        float[] last = pp[D_PP_N - 1];
        // al acabar el intercambio: O se queda donde pego el ultimo (la Sombra le pego a el) ... posiciones de partida
        float oX0 = last[4], oY0 = last[5], sX0 = last[0], sY0 = last[1];
        float dirX = 1, dirY = -0.25f; float dl = (float) Math.hypot(dirX, dirY); dirX /= dl; dirY /= dl;
        if (t < D_GRAB) {
            // ---- espada que se alarga: O ensarta a la Sombra y la empuja muy lejos; ella agarra la hoja, la rompe y vuelve
            float ox = oX0, oy = oY0;
            float sx, sy;
            float push = W * 2.2f;
            float hitX = ox + dirX * W * 0.45f, hitY = oy + dirY * W * 0.45f;
            if (t < D_EXT_HIT) {                                      // la Sombra se lanza contra el
                float kk = (float) Math.pow((t - D_EXT0) / (float) (D_EXT_HIT - D_EXT0), 1.4);
                sx = lerp(sX0, hitX, kk); sy = lerp(sY0, hitY, kk);
                wsSPose = ShadowFx.P_WIND; wsSLean = 30; wsSSx = 1.25f; wsSSy = 0.85f;
                wsOA = "sword"; wsOT = (long) (lerp(0, 440, (t - D_EXT0) / (float) (D_EXT_HIT - D_EXT0))); wsOLoop = false;
                wsCamX = (ox + sx) / 2; wsCamY = (oy + sy) / 2 - h * 0.5f; wsCamZ = fitZoom(ox, oy, sx, sy, 1.0f, h);
            } else if (t < D_EXT_BREAK) {                             // ensartada: la hoja crece y la empuja
                float kk = easeOut4((t - D_EXT_HIT) / (float) (D_EXT_BREAK - D_EXT_HIT));
                sx = hitX + dirX * push * kk; sy = hitY + dirY * push * kk;
                wsSPose = ShadowFx.P_GRAB; wsSLean = -15; wsSHit = t - D_EXT_HIT < 120;
                wsOA = "sword"; wsOT = 600; wsOLoop = false;
                wsCamX = sx - dirX * W * 0.18f; wsCamY = sy - dirY * W * 0.18f; wsCamZ = 1.05f;
            } else if (t < D_EXT_BACK) {                              // rompe la hoja
                sx = hitX + dirX * push; sy = hitY + dirY * push;
                wsSPose = t - D_EXT_BREAK < 150 ? ShadowFx.P_RECOIL : ShadowFx.P_WIND; wsSLean = -10;
                wsOA = "idle";
                wsCamX = sx; wsCamY = sy; wsCamZ = 1.15f;
            } else {                                                  // vuelve como una bala hacia Omegamon
                float kk = (float) Math.pow((t - D_EXT_BACK) / (float) (D_GRAB - D_EXT_BACK), 1.5);
                sx = lerp(hitX + dirX * push, ox + h * 0.7f, kk); sy = lerp(hitY + dirY * push, oy, kk);
                wsSPose = ShadowFx.P_GRAB; wsSLean = 35; wsSSx = 1.35f; wsSSy = 0.8f;
                wsOA = "stop"; wsOT = 1000; wsOLoop = false;
                wsCamX = (sx + ox) / 2; wsCamY = (sy + oy) / 2 - h * 0.5f; wsCamZ = fitZoom(ox, oy, sx, sy, 1.0f, h);
            }
            ws[0] = ox; ws[1] = oy; ws[3] = sx; ws[4] = sy; wsORight = true; wsSRight = false;
            return;
        }
        // ---- agarre, giro y lanzamiento; la Sombra se teletransporta y lo estampa; Omegamon gira la espada y choque doble
        float gx = oX0 + h * 0.35f, gy = oY0;                          // centro del agarre
        if (t < D_THROW) {
            float kk = (t - D_GRAB) / (float) (D_THROW - D_GRAB);
            double an = Math.PI + kk * kk * Math.PI * 4;               // dos vueltas, cada vez mas rapido
            float r = h * 0.42f;
            ws[0] = gx + (float) Math.cos(an) * r; ws[1] = gy + (float) Math.sin(an) * r * 0.6f;
            ws[3] = gx - (float) Math.cos(an) * r; ws[4] = gy - (float) Math.sin(an) * r * 0.6f;
            wsORight = ws[3] > ws[0]; wsSRight = ws[0] > ws[3];
            wsOA = "hurt"; wsOT = 100; wsOLoop = false; ws[2] = (float) Math.toDegrees(an) * 0.5f;
            wsSPose = ShadowFx.P_GRAB; wsSLean = 20;
            wsCamX = gx; wsCamY = gy; wsCamZ = 1.3f;
            return;
        }
        float relX = gx - (float) Math.cos(Math.PI * 5) * h * 0.42f;   // donde queda la Sombra al soltarlo
        float th1X = gx - W * 1.7f, th1Y = gy - H * 1.4f;              // a donde sale volando Omegamon (lejos y hacia arriba)
        float slamX = th1X - W * 0.05f, slamY = th1Y;
        float th2X = slamX - W * 0.5f, th2Y = slamY + H * 2.2f;        // el zarpazo lo manda muy abajo
        if (t < D_SLAM) {
            float kk = easeOut4((t - D_THROW) / 560f);
            ws[0] = lerp(gx - h * 0.42f, th1X, kk); ws[1] = lerp(gy, th1Y, kk); ws[2] = (1 - kk) * 720;
            wsOA = "hurt"; wsOT = 200; wsOLoop = false; wsORight = true;
            wsCamX = ws[0]; wsCamY = ws[1] - h * 0.5f; wsCamZ = 1.0f;
            if (t < D_TELE) { ws[3] = relX; ws[4] = gy; wsSPose = ShadowFx.P_SLASH_A; wsSLean = 10; wsSRight = false; }
            else {                                                    // aparece encima de el, brazos arriba
                ws[3] = slamX + h * 0.5f; ws[4] = slamY - h * 0.9f; wsSRight = false;
                wsSPose = ShadowFx.P_WIND; wsSLean = -10;
            }
            return;
        }
        if (t < D_SPIN) {                                             // estampado hacia abajo
            float kk = easeOut4((t - D_SLAM) / 480f);
            ws[0] = lerp(slamX, th2X, kk); ws[1] = lerp(slamY, th2Y, kk); ws[2] = -(1 - kk) * 540;
            wsOA = "hurt"; wsOT = 300; wsOLoop = false; wsORight = true;
            ws[3] = slamX + h * 0.5f - W * 0.1f * kk; ws[4] = slamY - h * 0.9f + H * 0.2f * kk; wsSRight = false;
            wsSPose = t - D_SLAM < 160 ? ShadowFx.P_SLASH_B : ShadowFx.P_IDLE; wsSLean = 40 * (1 - kk);
            wsCamX = ws[0]; wsCamY = ws[1] - h * 0.5f; wsCamZ = 1.0f;
            return;
        }
        // giro de espada y los dos se lanzan al choque doble
        float sStartX0 = slamX + h * 0.5f - W * 0.1f, sStartY0 = slamY - h * 0.9f + H * 0.2f;
        float cX = (th2X + sStartX0) / 2, cY = (th2Y + sStartY0) / 2;     // se encuentran a medio camino
        if (t < D_CLASH2) {
            float kk = Math.max(0, (t - (D_SPIN + 300)) / (float) (D_CLASH2 - D_SPIN - 300)); kk = kk * kk;
            ws[0] = lerp(th2X, cX - h * 0.45f, kk); ws[1] = lerp(th2Y, cY, kk);
            ws[3] = lerp(sStartX0, cX + h * 0.45f, kk); ws[4] = lerp(sStartY0, cY, kk);
            wsORight = true; wsSRight = false;
            wsOA = t < D_SPIN + 300 ? "sword_air" : "run"; wsOT = t - D_SPIN; wsOLoop = t >= D_SPIN + 300;
            wsSPose = ShadowFx.P_WIND; wsSLean = 30 * kk; wsSSx = 1 + 0.3f * kk; wsSSy = 1 - 0.18f * kk;
            // la camara va con Omegamon y abre el plano solo cuando ya estan cerca
            float near = Math.max(0, Math.min(1, (kk - 0.15f) / 0.45f));
            wsCamX = lerp(ws[0], (ws[0] + ws[3]) / 2, near); wsCamY = lerp(ws[1], (ws[1] + ws[4]) / 2, near) - h * 0.5f;
            wsCamZ = Math.max(0.6f, lerp(1.0f, fitZoom(ws[0], ws[1], ws[3], ws[4], 1.0f, h), near));
            return;
        }
        float kk = easeOut4((t - D_CLASH2) / 600f);                     // choque doble: salen despedidos
        ws[0] = cX - h * 0.45f - W * 1.3f * kk; ws[1] = cY + H * 1.1f * kk; ws[2] = -(1 - kk) * 360 * Math.min(1, (t - D_CLASH2) / 150f);
        ws[3] = cX + h * 0.45f + W * 1.3f * kk; ws[4] = cY - H * 1.1f * kk; ws[5] = (1 - kk) * 360 * Math.min(1, (t - D_CLASH2) / 150f);
        wsORight = true; wsSRight = false;
        boolean held = t - D_CLASH2 < 140;
        wsOA = held ? "sword_air" : "hurt"; wsOT = held ? 300 : t - D_CLASH2; wsOLoop = false;
        wsSPose = held ? ShadowFx.P_SLASH_A : ShadowFx.P_RECOIL; wsSHit = t - D_CLASH2 > 60 && t - D_CLASH2 < 180;
        float fol = Math.min(1, (t - D_CLASH2) / 250f);                // la camara se queda con Omegamon; la Sombra sale de plano
        wsCamX = lerp(cX, ws[0], fol); wsCamY = lerp(cY, ws[1], fol) - h * 0.5f; wsCamZ = 1.1f - 0.2f * kk;
    }

    private float ws3x(float th2X, float slamX, int W) { return slamX - W * 0.05f; }

    /** Camara que sigue al objetivo con un poco de retraso (latigazos al cambiar de objetivo). */
    private void worldCam(int W, int H, long t, float h) {
        worldState(W, H, t, h);
        float dtm = wcLast < 0 ? 0 : Math.max(0, Math.min(80, t - wcLast));
        wcLast = t;
        if (!camInit) { wcX = wsCamX; wcY = wsCamY; wcZ = wsCamZ; camInit = true; return; }
        float k = 1 - (float) Math.exp(-dtm / 55f);
        wcX += (wsCamX - wcX) * k; wcY += (wsCamY - wcY) * k; wcZ += (wsCamZ - wcZ) * (1 - (float) Math.exp(-dtm / 120f));
    }

    /** Dibuja el combate por el espacio en coordenadas de mundo (la camara ya esta puesta en wcX/wcY/wcZ). */
    private void duelWorld(Canvas c, int W, int H, long t, float h) {
        c.save();
        c.translate(W / 2f - wcX, H / 2f - wcY);
        // estelas de los vuelos
        float ox = ws[0], oy = ws[1], sx = ws[3], sy = ws[4];
        if (t < D_EXT0) {
            int k = (int) Math.min(D_PP_N - 1, (t - D_PP0) / D_PP_LEN);
            long u = t - D_PP0 - k * D_PP_LEN;
            float[] e = pp[k];
            boolean oAtk = k % 2 == 0;
            float sx0 = k == 0 ? W * 0.30f : pp[k - 1][4], sy0 = k == 0 ? H * 0.60f : pp[k - 1][5];
            int aCol = oAtk ? 0xFFFFD040 : 0xFFB04CFF, vCol = oAtk ? 0xFFB04CFF : 0xFFFFD040;
            if (u < 320) { float ax = oAtk ? ox : sx, ay = oAtk ? oy : sy; trail(c, sx0, sy0 - h * 0.5f, ax, ay - h * 0.5f, h * 0.38f, aCol); }
            if (u > 300 && u < 900) {
                float vx = oAtk ? sx : ox, vy = oAtk ? sy : oy;
                float back = Math.max(0, (u - 650) / 250f);
                trail(c, lerp(e[2], vx, back), lerp(e[3], vy, back) - h * 0.5f, vx, vy - h * 0.5f, h * 0.42f, vCol);
                // ondas en el sitio del golpe
                long de = u - 300;
                for (int r = 0; r < 2; r++) {
                    float rk = Math.min(1, (de + r * 120) / 520f);
                    if (rk >= 1) continue;
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((7 - 6 * rk) * d);
                    p.setColor(((int) (200 * (1 - rk)) << 24) | (oAtk ? 0xFFE7A0 : 0xD9A6FF));
                    c.drawCircle(e[2], e[3] - h * 0.5f, h * (0.3f + 2.2f * rk), p);
                }
                p.setStyle(Paint.Style.FILL);
                impact(c, e[2], e[3] - h * 0.5f, Math.min(380, de), h * 1.3f, oAtk ? 0xFFFFF0A0 : 0xFFD9A6FF);
                if (star != null && de < 400) frame(c, star, 5, (int) Math.min(4, de / 80), e[2], e[3] - h * 0.5f, Math.min(W, H) * 0.6f, false, (int) (255 * Math.min(1, (400 - de) / 150f)));
                if (!oAtk) claw(c, e[2], e[3] - h * 0.5f, h * 0.7f, de, e[2] > e[0]);
            }
        } else if (t < D_GRAB) {
            // la hoja de energia que sale de la espada de Omegamon
            if (t >= D_EXT_HIT - 120 && t < D_EXT_BREAK + 220) {
                float hx = ox + h * 0.5f, hy = oy - h * 0.55f;
                float tipX = t < D_EXT_HIT ? lerp(hx, sx, (t - (D_EXT_HIT - 120)) / 120f) : sx, tipY = t < D_EXT_HIT ? lerp(hy, sy - h * 0.5f, (t - (D_EXT_HIT - 120)) / 120f) : sy - h * 0.5f;
                if (t >= D_EXT_BREAK) { tipX = lerp(tipX, hx, Math.min(1, (t - D_EXT_BREAK) / 220f)); tipY = lerp(tipY, hy, Math.min(1, (t - D_EXT_BREAK) / 220f)); }
                p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
                float wob = 1 + 0.15f * (float) Math.sin(t / 30.0);
                p.setStrokeWidth(h * 0.22f * wob); p.setColor(0x66FF8A1E); c.drawLine(hx, hy, tipX, tipY, p);
                p.setStrokeWidth(h * 0.11f * wob); p.setColor(0xDDFFB050); c.drawLine(hx, hy, tipX, tipY, p);
                p.setStrokeWidth(h * 0.04f); p.setColor(0xFFFFFFFF); c.drawLine(hx, hy, tipX, tipY, p);
                p.setStyle(Paint.Style.FILL);
                if (t >= D_EXT_HIT && t < D_EXT_BREAK) {              // chispas donde la Sombra agarra la hoja
                    impact(c, tipX, tipY, (t - D_EXT_HIT) % 300, h * 0.8f, ((t - D_EXT_HIT) / 300) % 2 == 0 ? 0xFFFFF0A0 : 0xFFD9A6FF);
                    if (rnd.nextFloat() < 0.5f) lightning(c, tipX, tipY, tipX + (rnd.nextFloat() - 0.5f) * h * 1.4f, tipY + (rnd.nextFloat() - 0.5f) * h, 0xFFFFE0A0);
                    trail(c, tipX - h * 1.5f, tipY + h * 0.3f, tipX - h * 0.2f, tipY + h * 0.3f, h * 0.2f, 0xFFB04CFF);
                }
            }
            if (t >= D_EXT_HIT && t < D_EXT_HIT + 450) {
                long de = t - D_EXT_HIT;
                if (star != null) frame(c, star, 5, (int) Math.min(4, de / 80), sx, sy - h * 0.5f, Math.min(W, H) * 0.7f, false, (int) (255 * Math.min(1, (450 - de) / 150f)));
            }
            if (t >= D_EXT_BREAK && t < D_EXT_BREAK + 500) {          // la hoja se rompe en trozos
                long de = t - D_EXT_BREAK;
                Random rr = new Random(42);
                for (int i = 0; i < 14; i++) {
                    double an = rr.nextDouble() * Math.PI * 2; float sp = h * (0.8f + rr.nextFloat() * 1.6f) * de / 500f;
                    float x = sx + (float) Math.cos(an) * sp, y = sy - h * 0.5f + (float) Math.sin(an) * sp;
                    p.setColor(((int) (255 * (1 - de / 500f)) << 24) | (i % 2 == 0 ? 0xFFB050 : 0xFFF0C0));
                    c.save(); c.rotate((float) Math.toDegrees(an) + de * 0.8f, x, y);
                    c.drawRect(x - h * 0.06f, y - h * 0.02f, x + h * 0.06f, y + h * 0.02f, p); c.restore();
                }
            }
            if (t >= D_EXT_BACK) trail(c, sx + h * 2.5f, sy - h * 0.5f, sx, sy - h * 0.5f, h * 0.4f, 0xFFB04CFF);
        } else {
            if (t < D_THROW) {                                        // giro: lineas de velocidad y aura de los dos
                speedLines(c, W, H, (ox + sx) / 2, (oy + sy) / 2 - h * 0.5f, t, 0.55f);
                if (t - D_GRAB < 300) impact(c, (ox + sx) / 2, (oy + sy) / 2 - h * 0.5f, t - D_GRAB, h * 0.9f, 0xFFD9A6FF);
            } else if (t < D_SLAM) {
                trail(c, ox + h * 1.6f, oy - h * 0.5f, ox, oy - h * 0.5f, h * 0.4f, 0xFFFFD040);
                if (t >= D_TELE && t < D_TELE + 200) {                // aparece: anillos que se cierran
                    float k = (t - D_TELE) / 200f;
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(((int) (220 * (1 - k)) << 24) | 0xD9A6FF);
                    c.drawCircle(sx, sy - h * 0.5f, h * (1.2f - k), p); p.setStyle(Paint.Style.FILL);
                }
            } else if (t < D_SPIN) {
                long de = t - D_SLAM;
                trail(c, ox + h * 0.6f, oy - h * 1.6f, ox, oy - h * 0.5f, h * 0.45f, 0xFFFFD040);
                if (de < 450) {
                    float hx = ws[0] + (ws[3] - ws[0]) * 0, hy = 0;
                    impact(c, sx - h * 0.3f, sy + h * 0.1f, Math.min(380, de), h * 1.5f, 0xFFD9A6FF);
                    claw(c, sx - h * 0.3f, sy + h * 0.1f, h * 0.9f, de, false);
                }
            } else {
                if (t < D_SPIN + 300) {                               // giro de espada: arcos naranjas alrededor
                    float k = (t - D_SPIN) / 300f;
                    p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
                    for (int i = 0; i < 2; i++) {
                        p.setStrokeWidth(h * 0.08f); p.setColor(((int) (230 * (1 - k * 0.5f)) << 24) | (i == 0 ? 0xFF8A1E : 0xFFD070));
                        c.drawArc(new RectF(ox - h * 0.8f, oy - h * 1.3f, ox + h * 0.8f, oy + h * 0.3f), k * 720 + i * 180, 140, false, p);
                    }
                    p.setStyle(Paint.Style.FILL);
                } else if (t < D_CLASH2) {
                    trail(c, ox - h * 1.2f, oy - h * 0.2f, ox, oy - h * 0.5f, h * 0.38f, 0xFFFFD040);
                    trail(c, sx + h * 1.2f, sy - h * 0.8f, sx, sy - h * 0.5f, h * 0.38f, 0xFFB04CFF);
                } else {
                    long de = t - D_CLASH2;
                    float x = (ox + sx) / 2, y = (oy + sy) / 2 - h * 0.5f;
                    float cx0 = ws3cx(), cy0 = ws3cy();
                    if (star != null && de < 500) frame(c, star, 5, (int) Math.min(4, de / 90), cx0, cy0 - h * 0.5f, Math.min(W, H) * 1.0f, false, (int) (255 * Math.min(1, (500 - de) / 150f)));
                    for (int r = 0; r < 4; r++) {
                        float rk = Math.min(1, (de + r * 110) / 650f);
                        if (rk >= 1) continue;
                        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((9 - 8 * rk) * d);
                        p.setColor(((int) (220 * (1 - rk)) << 24) | (r % 2 == 0 ? 0xFFE7A0 : 0xD9A6FF));
                        c.drawCircle(cx0, cy0 - h * 0.5f, h * (0.3f + 3.2f * rk), p);
                    }
                    p.setStyle(Paint.Style.FILL);
                    if (de < 500) speedLines(c, W, H, W / 2f, H / 2f, t, 0.6f);
                }
            }
        }
        // los dos
        float pow = 1.6f;
        c.save(); c.rotate(ws[2], ox, oy - h * 0.5f);
        duelO(c, wsOA, wsOT, wsOLoop, ox, oy, h, wsORight, 255, pow, t);
        c.restore();
        c.save(); c.rotate(ws[5], sx, sy - h * 0.5f);
        duelS(c, sx, sy, h, t, wsSRight, wsSHit, 255, pow, wsSLean, wsSSx, wsSSy, wsSPose);
        c.restore();
        c.restore();
    }

    private float ws3cx() { return (ws[0] + ws[3]) / 2 + 0; }
    private float ws3cy() { return (ws[1] + ws[4]) / 2; }

    // ---------- QTE de los dos botones: Omegamon baja, se lleva a la Sombra por delante y la revienta contra la luna
    private static final long Q0 = 22000, Q_BTN = Q0 + 400, Q_HIT = Q0 + 1400, Q_WIN = 300, Q_PAIR = 260,
            Q_CRASH = Q_HIT + 450, Q_IMP = Q_CRASH + 350, Q_EARTH0 = Q_IMP + 1500,
            M0 = Q_EARTH0 + 1900, M_HOLD = M0 + 700;                            // el QTE de pulsar: el tiempo espera en M_HOLD
    /** Explosiones en la luna vistas desde la Tierra (ms desde Q_EARTH0). */
    private static final long[] Q_BOOM = {800};                     // vista desde la Tierra: un resplandor y un solo BUM
    static boolean autoQte;                         // solo para el simulador de video
    private boolean q2Ok;
    private long q2L = -99999, q2R = -99999, q2MissAt = -99999, q2OkAt = -99999;

    private long duelNow(long now) { return now - start - fShift + DUEL; }

    /** Falla: "¡FALLO!" y Omegamon vuelve a bajar desde arriba a la derecha. */
    private void q2Miss(long now) {
        q2MissAt = now; q2L = q2R = -99999;
        long dt = duelNow(now);
        fShift += dt - Q0;
        lastDuel = Q0 - 1;
        Sfx.error(getContext());
    }

    /** Toque durante el QTE: mitad izquierda = boton izquierdo, mitad derecha = boton derecho. Hay que pulsar los dos a la vez. */
    private boolean q2Tap(float x, long now) {
        if (!fin || onlyFall || q2Ok || autoQte) return false;
        long dt = duelNow(now);
        if (dt < Q_BTN || dt > Q_HIT + Q_WIN) return false;
        if (dt < Q_HIT - Q_WIN) { q2Miss(now); return true; }                 // demasiado pronto
        if (x < getWidth() / 2f) q2L = dt; else q2R = dt;
        if (Math.abs(q2L - q2R) <= Q_PAIR) {
            q2Ok = true; q2OkAt = now;
            fShift += dt - Q_HIT;                                             // el placaje sale justo ahora
            lastDuel = Q_HIT - 1;
            Fx.large(getContext());
        }
        return true;
    }

    /** En cada fotograma: si se pasa el momento sin acertar, falla (o lo acierta solo en el simulador). */
    private void q2Check(long now) {
        if (!fin || onlyFall || q2Ok) return;
        long dt = duelNow(now);
        if (autoQte && dt >= Q_HIT) { q2Ok = true; q2OkAt = now; fShift += dt - Q_HIT; lastDuel = Q_HIT - 1; return; }
        if (dt > Q_HIT + Q_WIN) q2Miss(now);
    }

    private void eventsQte(long a, long b) {
        Context c = getContext();
        if (cross(a, b, Q0 + 100)) { Sfx.auraOn(c); Sfx.whoosh(c); }
        if (cross(a, b, Q_BTN)) Sfx.blip(c);
        if (!q2Ok) return;
        if (cross(a, b, Q_HIT)) { Sfx.talesImpacto(c); Sfx.talesBum(c); Fx.large(c); }
        if (cross(a, b, Q_HIT + 150)) Sfx.whoosh(c);
        if (cross(a, b, Q_CRASH)) Sfx.whoosh(c);
        if (cross(a, b, Q_IMP)) { Sfx.talesImpacto(c); Sfx.bigboom(c); Fx.large(c); }
        if (cross(a, b, Q_IMP + 380)) { Sfx.crunch(c); Fx.medium(c); }
        if (cross(a, b, M0)) Sfx.auraOn(c);
        if (cross(a, b, M_HOLD)) { Sfx.talesImpacto(c); Sfx.bigboom(c); Sfx.talesBum(c); Fx.large(c); }
        for (int i = 0; i < Q_BOOM.length; i++) {
            long at = Q_EARTH0 + Q_BOOM[i];
            if (cross(a, b, at)) { Sfx.bigboom(c); Sfx.talesImpacto(c); Fx.large(c); }
        }
    }

    private float qShake(long t) {
        float s = 0;
        if (t < Q_HIT && t > Q0 + 200) s = 1.5f + 2.5f * ease((t - Q0 - 200) / 1200f);     // tension mientras baja
        if (!q2Ok) return s;
        s = Math.max(s, decay(t, Q_HIT, 500, 22));
        if (t > Q_HIT && t < Q_CRASH) s = Math.max(s, 6);
        s = Math.max(s, decay(t, Q_IMP, 800, 26));
        s = Math.max(s, decay(t, Q_IMP + 380, 400, 10));
        if (t > M0 && t < M_HOLD + 1) s = Math.max(s, 3 + 7 * m2Meter);
        s = Math.max(s, decay(t, M_HOLD, 900, 28));
        for (long b : Q_BOOM) s = Math.max(s, decay(t, Q_EARTH0 + b, 600, 14));
        return s;
    }

    private float qFlash(long t) {
        if (!q2Ok) return 0;
        float f = decay(t, Q_HIT, 220, 0.9f);
        f = Math.max(f, t >= Q_CRASH - 120 && t < Q_CRASH ? (t - (Q_CRASH - 120)) / 120f : 0);
        f = Math.max(f, decay(t, Q_CRASH, 200, 1f));
        f = Math.max(f, decay(t, Q_IMP, 260, 1f));
        f = Math.max(f, decay(t, M0, 250, 0.8f));
        f = Math.max(f, decay(t, M_HOLD, 400, 1f));
        for (long b : Q_BOOM) f = Math.max(f, decay(t, Q_EARTH0 + b, 160, 0.35f));
        f = Math.max(f, decay(t, Q_EARTH0, 300, 1f));
        return f;
    }

    /** Donde va Omegamon mientras baja (de arriba a la derecha, cada vez mas grande). */
    private float[] qOmega(int W, int H, long t, float h) {
        float k = Math.max(0, Math.min(1.08f, (t - Q0) / (float) (Q_HIT - Q0)));
        float e = k * k * (3 - 2 * Math.min(1, k));
        return new float[]{lerp(W * 0.94f, W * 0.52f, e), lerp(H * 0.02f, H * 0.50f, e), h * lerp(0.28f, 1.05f, e)};
    }

    private void duelQte(Canvas c, int W, int H, long t, float h) {
        if (!q2Ok || t < Q_HIT) { qDescent(c, W, H, t, h); return; }
        if (t < Q_CRASH) { qTackle(c, W, H, t, h); return; }
        if (t < Q_EARTH0) { qImpact(c, W, H, t, h); return; }
        if (t < M0) { qFromEarth(c, W, H, t); return; }
        qDeeper(c, W, H, t, h);
    }

    /** Omegamon aparece arriba a la derecha y baja hacia la Sombra, que flota cerca de la luna. */
    private void qDescent(Canvas c, int W, int H, long t, float h) {
        camX = W / 2f; camY = H / 2f; camZ = 1;
        spaceBg(c, W, H, t);
        drawMoon(c, W * 0.30f, H * 1.02f, Math.max(W, H) * 0.55f);
        drawEarthFar(c, W * 0.12f, H * 0.16f, Math.min(W, H) * 0.12f);
        float sx = W * 0.36f, sy = H * 0.66f + hover(t, 1, h);
        float[] o = qOmega(W, H, t, h);
        float k = Math.max(0, Math.min(1, (t - Q0) / (float) (Q_HIT - Q0)));
        trail(c, o[0] + W * 0.25f * (0.3f + k), o[1] - H * 0.28f * (0.3f + k), o[0], o[1] - o[2] * 0.5f, o[2] * 0.5f, 0xFFFFD040);
        duelS(c, sx, sy, h, t, true, false, 255, 1.2f, -12 + 8 * (float) Math.sin(t / 200.0), 1, 1, k > 0.6f ? ShadowFx.P_GRAB : ShadowFx.P_IDLE);
        duelO(c, k > 0.5f ? "run" : "idle", t, true, o[0], o[1], o[2], false, 255, 1.2f + 1.2f * k, t);
        if (k > 0.35f) speedLines(c, W, H, o[0], o[1] - o[2] * 0.5f, t, 0.3f + 0.3f * k);
    }

    /** Placaje: se lleva a la Sombra por delante hacia la luna, que crece hasta llenar la pantalla. */
    private void qTackle(Canvas c, int W, int H, long t, float h) {
        float k = (t - Q_HIT) / (float) (Q_CRASH - Q_HIT), kk = k * k;
        camX = W / 2f + k * W; camY = H / 2f + k * H; camZ = 1; camVX = W * 3;
        spaceBg(c, W, H, t);
        float ms = Math.max(W, H) * lerp(0.55f, 4.0f, kk);
        drawMoon(c, lerp(W * 0.30f, W * 0.35f, k), lerp(H * 1.02f, H * 1.0f + ms * 0.32f, k), ms);
        float px = lerp(W * 0.46f, W * 0.40f, kk), py = lerp(H * 0.58f, H * 0.80f, kk);
        float hh = h * lerp(1.05f, 1.5f, k);
        speedLines(c, W, H, px, py, t, 0.65f);
        trail(c, px + W * 0.5f, py - H * 0.5f, px, py - hh * 0.4f, hh * 0.75f, 0xFFFFD040);
        trail(c, px + W * 0.42f, py - H * 0.38f, px - hh * 0.2f, py - hh * 0.1f, hh * 0.5f, 0xFFB04CFF);
        c.save(); c.rotate(-35, px, py - hh * 0.4f);
        duelS(c, px - hh * 0.35f, py + hh * 0.15f, hh, t, true, t - Q_HIT < 140, 255, 1.4f, -40, 1.05f, 0.9f, ShadowFx.P_RECOIL);
        duelO(c, "run", t, true, px + hh * 0.25f, py - hh * 0.05f, hh, false, 255, 2.2f, t);
        c.restore();
        long e = t - Q_HIT;
        if (e < 420) {
            impact(c, px - hh * 0.05f, py - hh * 0.5f, e, hh * 1.5f, 0xFFFFF0A0);
            if (star != null) frame(c, star, 5, (int) Math.min(4, e / 80), px, py - hh * 0.5f, Math.min(W, H) * 0.8f, false, (int) (255 * Math.min(1, (420 - e) / 150f)));
        }
    }

    /** Escombros: rocas de forma irregular que salen volando con gravedad. */
    private void debris(Canvas c, float x, float y, long e, float size, int seed, int n) {
        if (e < 0 || e > 900) return;
        Random r = new Random(seed);
        float k = e / 900f;
        Path rock = new Path();
        for (int i = 0; i < n; i++) {
            double an = -Math.PI * (0.08 + 0.84 * r.nextDouble());
            float sp = size * (1.2f + 2.6f * r.nextFloat());
            float dx = (float) Math.cos(an) * sp * k, dy = (float) Math.sin(an) * sp * k + size * 3.2f * k * k;
            float s = size * (0.05f + 0.13f * r.nextFloat()) * (1 - k * 0.4f);
            int g = 0x68 + r.nextInt(0x50);
            float rx = x + dx, ry = y + dy, rot = (float) (e * (r.nextFloat() - 0.5f) * 0.02);
            rock.reset();
            int sides = 5 + r.nextInt(3);
            for (int j = 0; j < sides; j++) {
                double a2 = j * Math.PI * 2 / sides + rot;
                float rr = s * (0.65f + 0.5f * r.nextFloat());
                float px1 = rx + (float) Math.cos(a2) * rr, py1 = ry + (float) Math.sin(a2) * rr * 0.85f;
                if (j == 0) rock.moveTo(px1, py1); else rock.lineTo(px1, py1);
            }
            rock.close();
            int a = (int) (255 * (1 - k));
            p.setColor((a << 24) | (g << 16) | (g << 8) | (g + 10)); c.drawPath(rock, p);
            p.setColor((a << 24) | ((g + 40) << 16) | ((g + 40) << 8) | (g + 50));
            c.drawRect(rx - s * 0.4f, ry - s * 0.45f, rx - s * 0.05f, ry - s * 0.3f, p);          // brillo arriba
        }
    }

    /** Chispas de eyeccion: lineas finas que salen disparadas del impacto (naranjas y amarillas). */
    private void ejecta(Canvas c, float x, float y, long e, float size, int seed, int n) {
        if (e < 0 || e > 700) return;
        Random r = new Random(seed);
        float k = e / 700f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < n; i++) {
            double an = -Math.PI * (0.02 + 0.96 * r.nextDouble());
            float sp = size * (1.5f + 3f * r.nextFloat());
            float d0 = sp * Math.max(0, k - 0.12f), d1 = sp * k;
            p.setStrokeWidth(Math.max(1.2f * d, size * 0.018f));
            p.setColor(((int) (255 * (1 - k)) << 24) | (r.nextBoolean() ? 0xFFD070 : 0xFFA040));
            c.drawLine(x + (float) Math.cos(an) * d0, y + (float) Math.sin(an) * d0 + size * k * k * 0.6f,
                       x + (float) Math.cos(an) * d1, y + (float) Math.sin(an) * d1 + size * k * k * 0.6f, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /**
     * Grieta en pixel art: avanza a saltos de un pixel (u) en escalera, se tuerce y se ramifica.
     * grow 0..1 = cuanto se ha abierto. Brillo (glow) debajo y el negro encima.
     */
    private void pixelCrack(Canvas c, float x0, float y0, double ang, float len, float u, int seed, float grow, int glow, int core) {
        if (grow <= 0) return;
        Random r = new Random(seed);
        float[] stack = new float[64 * 5]; int sp = 0;
        stack[sp++] = x0; stack[sp++] = y0; stack[sp++] = (float) ang; stack[sp++] = len; stack[sp++] = 2;   // x, y, angulo, largo, grosor
        int guard = 0;
        while (sp > 0 && guard++ < 40) {
            float w = stack[--sp], L = stack[--sp], a = stack[--sp], y = stack[--sp], x = stack[--sp];
            int steps = (int) (L / u * grow);
            float fx = x, fy = y;
            for (int i = 0; i < steps; i++) {
                a += (r.nextFloat() - 0.5f) * 0.7f;
                fx += (float) Math.cos(a) * u; fy += (float) Math.sin(a) * u;
                float gx = Math.round(fx / u) * u, gy = Math.round(fy / u) * u;
                int ww = i > (L / u) * 0.45f ? 1 : (int) w;                   // el tronco de 2 pixeles, la punta de 1
                if (glow != 0) { p.setColor(glow); c.drawRect(gx - u, gy - u, gx + u * (ww + 1), gy + u * (ww + 1), p); }
                p.setColor(core); c.drawRect(gx, gy, gx + u * ww, gy + u * ww, p);
                if (sp < stack.length - 5 && r.nextFloat() < 0.10f && L > u * 6) {      // rama
                    stack[sp++] = fx; stack[sp++] = fy; stack[sp++] = a + (r.nextBoolean() ? 1 : -1) * (0.6f + 0.6f * r.nextFloat());
                    stack[sp++] = (L - i * u) * (0.35f + 0.3f * r.nextFloat()); stack[sp++] = Math.max(1, w - 1);
                }
            }
        }
    }

    /** Pedruscos sobre la superficie (como en la foto de referencia). */
    private void boulders(Canvas c, float surfY, int W, float h, int seed, int n) {
        Random r = new Random(seed);
        Path rock = new Path();
        for (int i = 0; i < n; i++) {
            float x = W * r.nextFloat(), s = h * (0.06f + 0.16f * r.nextFloat());
            if (Math.abs(x - W * 0.5f) < W * 0.16f) continue;                 // donde va el agujero, no
            float y = surfY + s * 0.3f + r.nextFloat() * h * 0.15f;
            rock.reset();
            for (int j = 0; j < 7; j++) {
                double a2 = Math.PI + j * Math.PI / 6;
                float rr = s * (0.7f + 0.4f * r.nextFloat());
                float px1 = x + (float) Math.cos(a2) * rr, py1 = y + (float) Math.sin(a2) * rr * 0.8f;
                if (j == 0) rock.moveTo(px1, py1); else rock.lineTo(px1, py1);
            }
            rock.close();
            p.setColor(0xFF4C4F58); c.drawPath(rock, p);
            p.setColor(0xFF8E929C); c.drawRect(x - s * 0.5f, y - s * 0.7f, x + s * 0.1f, y - s * 0.55f, p);
            p.setColor(0x66000000); c.drawRect(x - s, y, x + s * 1.3f, y + s * 0.15f, p);          // sombra
        }
    }

    /** Superficie lunar del impacto (pixel art de Aitor repixelado): 0 en calma y 1..4 el choque y el agujero. */
    private final Bitmap[] impF = new Bitmap[5];

    private void drawImpactFrame(Canvas c, int W, int H, int i, int alpha) {
        if (impF[i] == null) impF[i] = Data.bitmap(getContext(), "tales/fondos/impacto_" + i + ".png");
        Bitmap b = impF[i];
        if (b == null) return;
        float sc = Math.max(W / (float) b.getWidth(), H / (float) b.getHeight()), dw = b.getWidth() * sc, dh = b.getHeight() * sc;
        px.setAlpha(alpha);
        c.drawBitmap(b, null, new RectF((W - dw) / 2, H - dh, (W + dw) / 2, H), px);
        px.setAlpha(255);
    }

    /** Punto del impacto en pantalla (centro del agujero de las imagenes). */
    private float[] impactPoint(int W, int H) {
        float iw = 448, ih = 252, sc = Math.max(W / iw, H / ih), dw = iw * sc, dh = ih * sc;
        return new float[]{(W - dw) / 2 + dw * 0.50f, H - dh + dh * 0.735f, sc};
    }

    /** Chispas de energia: lineas de 1-2 px que salen en abanico (naranjas, amarillas y cian). */
    private void sparks(Canvas c, float x, float y, long e, float size, int seed, int n) {
        if (e < 0 || e > 650) return;
        Random r = new Random(seed);
        float k = e / 650f;
        p.setStyle(Paint.Style.FILL);
        float pxs = Math.max(2, Math.round(2 * d));
        for (int i = 0; i < n; i++) {
            double an = -Math.PI * (0.06 + 0.88 * r.nextDouble());
            float sp = size * (0.8f + 2.4f * r.nextFloat());
            int col = r.nextFloat() < 0.3f ? 0x38BDF8 : (r.nextBoolean() ? 0xFFB703 : 0xFFD670);
            int len = 3 + r.nextInt(4);
            for (int j = 0; j < len; j++) {                                   // cada chispa: varios pixeles en linea
                float dd = sp * k - j * pxs * 1.2f;
                if (dd < 0) break;
                float gx = Math.round((x + (float) Math.cos(an) * dd) / pxs) * pxs, gy = Math.round((y + (float) Math.sin(an) * dd + size * 0.8f * k * k) / pxs) * pxs;
                p.setColor(((int) (255 * (1 - k) * (1 - j / (float) len)) << 24) | (j == 0 ? 0xFFFFFF : col));
                c.drawRect(gx, gy, gx + pxs, gy + pxs, p);
            }
        }
    }

    /** Cae como un meteoro sobre la superficie en calma, la revienta (fotogramas 1..4) y se queda el agujero humeando. */
    private void qImpact(Canvas c, int W, int H, long t, float h) {
        p.setStyle(Paint.Style.FILL); p.setShader(null);
        p.setColor(0xFF05070A); c.drawRect(0, 0, W, H, p);
        Random sr = new Random(8);                                        // estrellas
        for (int i = 0; i < 90; i++) {
            float x = sr.nextFloat() * W, y = sr.nextFloat() * H * 0.45f, s = sr.nextFloat() < 0.2f ? 2 * d : d;
            p.setColor(((int) (120 + 120 * Math.abs(Math.sin(t / 700.0 + i))) << 24) | 0xE2E8F0); c.drawRect(x, y, x + s, y + s, p);
        }
        float[] ip = impactPoint(W, H);
        float ix = ip[0], iy = ip[1];
        long e = t - Q_IMP;
        if (e < 0) {                                                      // el meteoro baja (los dos juntos, envueltos en luz)
            drawImpactFrame(c, W, H, 0, 255);
            float k = (t - Q_CRASH) / (float) (Q_IMP - Q_CRASH), kk = k * k;
            float mx = lerp(W * 0.86f, ix, kk), my = lerp(-H * 0.05f, iy, kk);
            p.setShader(new RadialGradient(ix, iy, W * 0.3f * k, ((int) (120 * k) << 24) | 0xFFE7B0, 0x00FFE7B0, Shader.TileMode.CLAMP));
            c.drawCircle(ix, iy, W * 0.3f * k, p); p.setShader(null);       // el suelo se ilumina al acercarse
            trail(c, mx + W * 0.22f, my - H * 0.35f, mx, my, h * 0.7f, 0xFFFFB703);
            trail(c, mx + W * 0.2f, my - H * 0.3f, mx - h * 0.1f, my + h * 0.05f, h * 0.4f, 0xFFB04CFF);
            p.setShader(new RadialGradient(mx, my, h * 0.8f, 0xFFFFFFFF, 0x00FFD670, Shader.TileMode.CLAMP));
            c.drawCircle(mx, my, h * 0.8f, p); p.setShader(null);
            return;
        }
        // fotogramas del choque (un poco mas de animacion: cada uno con su temblor y transicion)
        int f; int a2 = 0; int f2 = -1;
        if (e < 160) f = 1; else if (e < 380) { f = 2; } else if (e < 720) { f = 3; } else f = 4;
        if (e >= 140 && e < 160) { f2 = 2; a2 = (int) (255 * (e - 140) / 20f); }
        if (e >= 360 && e < 380) { f2 = 3; a2 = (int) (255 * (e - 360) / 20f); }
        if (e >= 680 && e < 720) { f2 = 4; a2 = (int) (255 * (e - 680) / 40f); }
        drawImpactFrame(c, W, H, f, 255);
        if (f2 > 0) drawImpactFrame(c, W, H, f2, a2);
        // destello en el centro y onda en el suelo
        if (e < 420) {
            float k = e / 420f;
            p.setShader(new RadialGradient(ix, iy, W * (0.12f + 0.3f * k), ((int) (255 * (1 - k)) << 24) | 0xFFFFFF, 0x00FFB703, Shader.TileMode.CLAMP));
            c.drawCircle(ix, iy, W * (0.12f + 0.3f * k), p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(((int) (200 * (1 - k)) << 24) | 0xFFD670);
            c.drawOval(new RectF(ix - W * 0.5f * k, iy - H * 0.06f * k, ix + W * 0.5f * k, iy + H * 0.06f * k), p);
            p.setStyle(Paint.Style.FILL);
        }
        sparks(c, ix, iy, e, H * 0.35f, 31, 36);
        sparks(c, ix, iy, e - 200, H * 0.28f, 32, 20);
        debris(c, ix, iy - H * 0.01f, e, H * 0.3f, 33, 22);
        debris(c, ix, iy - H * 0.01f, e - 250, H * 0.22f, 34, 12);
        // polvo que sube por los lados del agujero y se queda
        for (int i = 0; i < 8; i++) {
            float side = i % 2 == 0 ? -1 : 1, life = Math.min(1, Math.max(0, (e - 300 - i * 40) / 1100f));
            if (life <= 0) continue;
            float x = ix + side * W * (0.06f + 0.05f * th(i + 70)), y = iy - H * 0.02f - H * 0.22f * life * (0.6f + 0.4f * th(i + 71));
            float r = H * (0.04f + 0.08f * life);
            p.setShader(new RadialGradient(x, y, r, ((int) (150 * (1 - life)) << 24) | 0xB4AC9C, 0x00B4AC9C, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, p); p.setShader(null);
        }
        // piedrecitas que caen dentro del agujero
        if (e > 700) {
            Random fr = new Random(5);
            for (int i = 0; i < 6; i++) {
                float life = ((e + fr.nextInt(900)) % 900) / 900f;
                float x = ix + (fr.nextFloat() - 0.5f) * W * 0.12f, y = iy - H * 0.06f + H * 0.07f * life * life;
                float s = Math.max(2, Math.round(2 * d));
                p.setColor(((int) (255 * (1 - life)) << 24) | 0x7A828C); c.drawRect(x, y, x + s, y + s, p);
            }
        }
    }

    // ---------- QTE de pulsar el boton de en medio: Omegamon hunde mas y mas a la Sombra
    private boolean m2Done;
    private float m2Meter;
    private long m2LastTap = -99999, m2DoneAt = -99999, m2StartReal = -1, m2LastReal = -1;
    private int m2Taps;

    private boolean m2Tap(long now) {
        if (!fin || onlyFall || m2Done || autoQte) return false;
        long dt = duelNow(now);
        if (dt < M0 + 200 || dt > M_HOLD + 50) return false;
        m2Meter = Math.min(1, m2Meter + 0.075f);
        m2LastTap = now; m2Taps++;
        if (m2Taps % 4 == 0) Sfx.talesImpacto(getContext()); else Sfx.talesGolpe(getContext());
        Fx.small(getContext());
        if (m2Meter >= 1) m2Finish(now);
        return true;
    }

    private void m2Finish(long now) {
        m2Done = true; m2DoneAt = now;
        long dt = duelNow(now);
        fShift += dt - M_HOLD;
        lastDuel = M_HOLD - 1;
    }

    /** Cada fotograma: el medidor baja solo; el tiempo espera en M_HOLD hasta llenarlo (o se completa solo tras un rato). */
    private void m2Check(long now) {
        if (!fin || onlyFall || m2Done) return;
        long dt = duelNow(now);
        if (dt < M0) { m2StartReal = -1; return; }
        if (m2StartReal < 0) m2StartReal = now;
        float dts = m2LastReal < 0 ? 0 : Math.min(0.05f, (now - m2LastReal) / 1000f);
        m2LastReal = now;
        if (autoQte) m2Meter += dts * 0.5f; else m2Meter = Math.max(0, m2Meter - dts * 0.10f);
        if (m2Meter >= 1 || now - m2StartReal > 9000) { m2Meter = 1; if (dt >= M_HOLD - 1) m2Finish(now); return; }
        if (dt > M_HOLD - 1) fShift += dt - (M_HOLD - 1);               // espera justo antes del golpe final
    }

    /** El tunel: paredes de roca que suben, Omegamon empujando a la Sombra hacia abajo; mas rapido cuanto mas pulsas. */
    private void qDeeper(Canvas c, int W, int H, long t, float h) {
        long now = trailNow;
        boolean fin2 = m2Done && t >= M_HOLD;
        float speed = 0.6f + 2.4f * m2Meter + (fin2 ? 3 : 0);
        float s = pozoScale(W, H);
        float spx = H / s;                                                  // filas de la tira por pantalla
        if (pozoLast < 0 || t < M0 + 40 || now < pozoLast) pozoD = 0;
        float dts = pozoLast < 0 ? 0 : Math.min(0.05f, Math.max(0, (now - pozoLast) / 1000f));
        pozoLast = now;
        pozoD += dts * (spx * (0.8f + 2.0f * m2Meter + (fin2 ? 5 : 0)) + Math.max(0, 2050 * m2Meter - pozoD) * 2.5f);   // cuanto mas lleno, mas hondo (y mas rojo)
        float rr = pozoRed(pozoD + spx * 0.5f);
        pozoBack(c, W, H, s, now, rr);
        // las dos paredes (roca partida; cada vez mas irregular y mas roja hacia abajo)
        if (pozoL == null) { pozoL = Data.bitmap(getContext(), "tales/fondos/pozo_izq.png"); pozoR = Data.bitmap(getContext(), "tales/fondos/pozo_der.png"); }
        float sh = (float) Math.sin(now / 47.0) * s * Math.min(1, m2Meter * 1.5f);
        if (pozoL != null) pozoStrip(c, pozoL, -s * 6 + sh, s, pozoD, H);
        if (pozoR != null) pozoStrip(c, pozoR, W - pozoR.getWidth() * s + s * 6 - sh, s, pozoD + 37, H);
        pozoDust(c, W, H, s, now, rr);
        float pxs = s;
        // lineas de velocidad hacia arriba
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 18; i++) {
            float x = W * (0.25f + 0.5f * th(i + 300)), len = H * (0.06f + 0.14f * th(i + 301)) * (0.5f + m2Meter);
            float y = H - ((pozoD * s * (1.2f + th(i + 302)) + th(i + 303) * H * 3) % (H * 1.4f));
            p.setColor(((int) (40 + 50 * th(i + 304)) << 24) | 0xE2E8F0); c.drawRect(x, y, x + pxs, y + len, p);
        }
        // los dos: Omegamon arriba bajando de cabeza, empujando a la Sombra
        float cx = W / 2f, sy = H * 0.70f;
        float jolt = (now - m2LastTap) < 120 ? (1 - (now - m2LastTap) / 120f) * h * 0.12f : 0;
        float wob = (float) Math.sin(now / 60.0) * 2 * d;
        c.save(); c.rotate(180, cx, sy - h * 0.1f);
        duelS(c, cx + wob, sy + jolt - h * 0.1f + h * 0.5f, h * 1.1f, now, true, (now - m2LastTap) < 90, 255, 1.0f, 15, 1.05f, 0.95f, ShadowFx.P_RECOIL);
        c.restore();
        c.save(); c.rotate(90, cx, sy - h * 1.35f);
        duelO(c, (now - m2LastTap) < 150 ? "sword_air" : "run", (now - m2LastTap) < 150 ? now - m2LastTap + 120 : now, (now - m2LastTap) >= 150,
                cx, sy - h * 1.35f + h * 0.5f, h * 1.0f, true, 255, 0.9f + 0.9f * m2Meter, now);
        c.restore();
        // chispas y piedras en el punto de contacto
        long de = now - m2LastTap;
        if (de < 300) { impact(c, cx, sy - h * 0.75f, de, h * 0.8f, 0xFFFFB703); sparks(c, cx, sy - h * 0.75f, de, h * 0.6f, (int) (m2LastTap % 1000), 10); }
        if (rnd.nextFloat() < 0.3f + 0.5f * m2Meter) lightning(c, cx, sy - h * 0.75f, cx + (rnd.nextFloat() - 0.5f) * h * 1.5f, sy - h * 0.75f + (rnd.nextFloat() - 0.5f) * h, 0xFFFFD670);
        pozoFront(c, W, H, s, now, rr);
        if (fin2) {                                                       // el golpe final: luz que estalla desde abajo
            long fe = t - M_HOLD;
            float k = Math.min(1, fe / 900f);
            p.setShader(new RadialGradient(cx, sy, W * (0.2f + 0.9f * k), ((int) (255 * Math.min(1, fe / 200f) * (1 - k * 0.3f)) << 24) | 0xFFF2D0, 0x00FFB703, Shader.TileMode.CLAMP));
            c.drawCircle(cx, sy, W * (0.2f + 0.9f * k), p); p.setShader(null);
            sparks(c, cx, sy - h * 0.4f, fe, H * 0.5f, 77, 40);
        }
    }

    // ---- el pozo dentro de la luna (pixel art propio: tools en /tmp/pozo/gen.py) ----
    private Bitmap pozoL, pozoR, pozoFar, pozoRocks, pozoFondo;
    private float pozoD; private long pozoLast = -1;
    private final Paint pozoP = new Paint();
    private static final int POZO_TR = 2048, POZO_PER = 1024;

    /** Tamaño de pixel: entero para que no se deforme el pixel art. */
    private float pozoScale(int W, int H) { return Math.max(1, Math.round(Math.max(W * 0.33f, H * 0.42f) / 150f)); }

    /** Lo rojo que esta la roca a esa fila (igual que en la tira). */
    private static float pozoRed(float R) { if (R >= POZO_TR) return 1; float x = Math.max(0, Math.min(1, (R - 350) / 1650f)); return x * x * (3 - 2 * x); }

    /** Dibuja una tira desde la fila virtual D (las ultimas 1024 filas se repiten sin costura). */
    private void pozoStrip(Canvas c, Bitmap b, float x0, float s, float D, int H) {
        int R = (int) Math.floor(D);
        float y = -(D - R) * s;
        int bw = b.getWidth();
        while (y < H) {
            int pr, end;
            if (R < POZO_TR) { pr = R; end = POZO_TR; } else { pr = POZO_TR + (R - POZO_TR) % POZO_PER; end = POZO_TR + POZO_PER; }
            int rows = Math.min(end - pr, (int) Math.ceil((H - y) / s) + 1);
            if (rows <= 0) break;
            c.drawBitmap(b, new Rect(0, pr, bw, pr + rows), new RectF(x0, y, x0 + bw * s, y + rows * s), px);
            y += rows * s; R += rows;
        }
    }

    /** Fondo: abismo negro, paredes lejanas oscuras (parallax lento) y el resplandor rojo de abajo. */
    private void pozoBack(Canvas c, int W, int H, float s, long now, float rr) {
        p.setStyle(Paint.Style.FILL); p.setShader(null);
        p.setColor(0xFF05070A); c.drawRect(0, 0, W, H, p);
        // pared del fondo de la cueva (roca oscura, la que mas despacio se mueve); se enrojece con la profundidad
        if (pozoFondo == null) pozoFondo = Data.bitmap(getContext(), "tales/fondos/pozo_fondo.png");
        if (pozoFondo != null) {
            int bw = pozoFondo.getWidth(), bh = pozoFondo.getHeight() / 2;
            float Db = pozoD * 0.22f, off = Db % bh;
            float x0 = W / 2f - bw * s / 2;
            while (x0 > 0) x0 -= bw * s;
            for (float y = -off * s; y < H; y += bh * s)
                for (float x = x0; x < W; x += bw * s) {
                    RectF dst = new RectF(x, y, x + bw * s, y + bh * s);
                    c.drawBitmap(pozoFondo, new Rect(0, 0, bw, bh), dst, px);
                    if (rr > 0.02f) { pozoP.setColor(((int) (255 * rr) << 24) | 0xFFFFFF); c.drawBitmap(pozoFondo, new Rect(0, bh, bw, 2 * bh), dst, pozoP); }
                }
            // el centro, mas hondo: se oscurece hacia el medio
            p.setShader(new RadialGradient(W / 2f, H * 0.5f, Math.max(W, H) * 0.42f, 0xCC05070A, 0x2005070A, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, H, p); p.setShader(null);
        }
        if (pozoFar == null) pozoFar = Data.bitmap(getContext(), "tales/fondos/pozo_lejos.png");
        if (pozoFar != null) {
            int fh = pozoFar.getHeight(), fw = pozoFar.getWidth();
            float Df = pozoD * 0.45f;
            for (int side = 0; side < 2; side++) {
                c.save();
                if (side == 1) c.scale(-1, 1, W / 2f, 0);
                float x0 = W * 0.43f - fw * 0.78f * s;
                float off = (Df + side * 211) % fh;
                for (float y = -off * s; y < H; y += fh * s) c.drawBitmap(pozoFar, null, new RectF(x0, y, x0 + fw * s, y + fh * s), px);
                c.restore();
            }
        }
        // abajo brilla rojo (mas cuanto mas hondo)
        int a = (int) (40 + 150 * rr);
        p.setShader(new LinearGradient(0, H * 0.25f, 0, H, 0x00B01A08, (a << 24) | 0xB01A08, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p); p.setShader(null);
        pozoRocksDraw(c, W, H, s, now, rr, false);
    }

    /** Pedruscos cayendo por el hueco: unos suben (caen mas despacio que nosotros) y otros bajan. */
    private void pozoRocksDraw(Canvas c, int W, int H, float s, long now, float rr, boolean front) {
        if (pozoRocks == null) pozoRocks = Data.bitmap(getContext(), "tales/fondos/pozo_rocas.png");
        if (pozoRocks == null) return;
        int n = front ? 5 : 16;
        float cs = 72 * s;
        for (int i = 0; i < n; i++) {
            int q = i * 11 + (front ? 900 : 0);
            int k = front ? 6 + (int) (th(q + 2) * 4.99f) : (int) (th(q + 2) * th(q + 9) * 9.99f);      // muchas pequeñas, alguna grande
            float fv = th(q + 3) < 0.28f ? -0.25f - 0.3f * th(q + 5) : (front ? 0.9f + 0.5f * th(q + 5) : 0.3f + 0.6f * th(q + 5));
            float span = H + cs * 2;
            float y = ((pozoD * s * fv + th(q + 4) * span * 7) % span + span) % span;
            y = H + cs - y;
            float x = W * (front ? 0.15f + 0.7f * th(q + 1) : 0.22f + 0.56f * th(q + 1)) + (float) Math.sin(now / (700.0 + 300 * th(q + 6)) + i) * W * 0.015f;
            if (front && Math.abs(x - W / 2f) < W * 0.12f) x += (x < W / 2f ? -1 : 1) * W * 0.14f;   // que no tape la pelea
            int rot = (int) ((now / (140 + 120 * th(q + 7)) + i) % 4);
            c.save();
            c.translate(Math.round(x / s) * s, Math.round(y / s) * s);
            c.rotate(rot * 90);
            if (th(q + 8) < 0.5f) c.scale(-1, 1);
            RectF dst = new RectF(-cs / 2, -cs / 2, cs / 2, cs / 2);
            c.drawBitmap(pozoRocks, new Rect(k * 72, 0, k * 72 + 72, 72), dst, px);
            if (rr > 0.02f) { pozoP.setColor(((int) (255 * rr) << 24) | 0xFFFFFF); c.drawBitmap(pozoRocks, new Rect(k * 72, 72, k * 72 + 72, 144), dst, pozoP); }
            c.restore();
        }
    }

    /** Polvo mineral junto a las paredes, chispas del roce (cian; naranja cuando ya hay lava) y piedrecitas. */
    private void pozoDust(Canvas c, int W, int H, float s, long now, float rr) {
        p.setStyle(Paint.Style.FILL);
        float edgeL = 0.60f * 150 * s - s * 6, edgeR = W - edgeL;
        for (int i = 0; i < 16; i++) {                                     // nubes de polvo (cuadraditos)
            boolean L = i % 2 == 0;
            float cyc = H * 1.3f;
            float y = H + H * 0.15f - ((pozoD * s * (0.75f + 0.2f * th(i + 500)) + th(i + 501) * cyc * 5) % cyc);
            float life = 1 - Math.max(0, Math.min(1, (y - H * 0.1f) / H));   // crece y se apaga al subir
            float ex = (L ? edgeL : edgeR) + (L ? 1 : -1) * (s * 4 + life * W * 0.05f * th(i + 502));
            int col = rr > 0.5f ? 0x9A6A60 : 0x7A828C;
            for (int k = 0; k < 7; k++) {
                float bx = ex + (th(i * 7 + k + 510) - 0.5f) * s * (6 + 14 * life), by = y + (th(i * 7 + k + 520) - 0.5f) * s * (6 + 12 * life);
                float bs = s * (2 + Math.round(3 * th(i * 7 + k + 530) * (0.5f + life)));
                p.setColor(((int) (35 + 70 * (1 - life) * th(i * 7 + k + 540)) << 24) | (k % 3 == 0 ? 0xB4BCC4 : col));
                c.drawRect(Math.round(bx / s) * s, Math.round(by / s) * s, Math.round(bx / s) * s + bs, Math.round(by / s) * s + bs, p);
            }
        }
        long sinceTap = now - m2LastTap;
        int sparkCol = rr > 0.45f ? 0xFFB703 : 0x38BDF8;
        for (int i = 0; i < 14; i++) {                                     // chispas del roce en el borde
            boolean on = ((now / 55 + i * 3) % (sinceTap < 250 ? 3 : 7)) == 0;
            if (!on) continue;
            boolean L = th(i + 600) < 0.5f;
            float y = H * th(i * 13 + (int) (now / 220) + 601);
            float x = (L ? edgeL : edgeR) + (L ? 1 : -1) * s * (2 + 10 * th(i + 602));
            float len = s * (3 + 4 * th(i + 603));
            p.setColor(0xFF000000 | (th(i + 604) < 0.4f ? 0xE2E8F0 : sparkCol));
            c.drawRect(Math.round(x / s) * s, Math.round(y / s) * s, Math.round(x / s) * s + s, Math.round(y / s) * s + len, p);
            p.setColor(0x80000000 | sparkCol);
            c.drawRect(Math.round(x / s) * s + (L ? s : -s), Math.round(y / s) * s + len * 0.3f, Math.round(x / s) * s + (L ? 2 * s : 0), Math.round(y / s) * s + len * 0.7f, p);
        }
        int[] pg = {0x3E444D, 0x7A828C, 0xB4BCC4}, pr = {0x4A1E1E, 0x8A3A30, 0xC8705A};
        for (int i = 0; i < 30; i++) {                                     // piedrecitas
            float fv = 0.4f + 1.1f * th(i + 700);
            float y = H + 4 * s - ((pozoD * s * fv + th(i + 701) * H * 9) % (H + 8 * s));
            float x = W * (0.18f + 0.64f * th(i + 702));
            float bs = s * (1 + (int) (th(i + 703) * 2.5f));
            int ci = (int) (th(i + 704) * 2.99f);
            p.setColor(0xFF000000 | (rr > 0.5f ? pr[ci] : pg[ci]));
            c.drawRect(Math.round(x / s) * s, Math.round(y / s) * s, Math.round(x / s) * s + bs, Math.round(y / s) * s + bs, p);
        }
    }

    private void pozoFront(Canvas c, int W, int H, float s, long now, float rr) { pozoRocksDraw(c, W, H, s, now, rr, true); }

    /** El boton de en medio (pequeño y translucido) y la barra: hay que pulsarlo muchas veces. */
    private void drawMash2(Canvas c, int W, int H, long now) {
        if (!fin || onlyFall) return;
        long dt = duelNow(now);
        if (m2Done || dt < M0 + 100 || dt > M_HOLD + 100) return;
        float u = Math.max(2, Math.round(3 * d));
        float in = 0.65f * ease((dt - (M0 + 100)) / 250f);
        float bs = Math.round(Math.min(W, H) * 0.11f / u) * u;
        float bx = W / 2f, by = H * 0.86f;
        boolean hot = now - m2LastTap < 110;
        float pop = hot ? 1.12f : 1f;
        RectF r = new RectF(bx - bs * pop / 2, by - bs * pop / 2, bx + bs * pop / 2, by + bs * pop / 2);
        pixelFrame(c, new RectF(r.left + u, r.top + u, r.right + u, r.bottom + u), u, ((int) (170 * in) << 24), 0);
        pixelFrame(c, r, u, ((int) (255 * in * (hot ? 1.4f : 1f)) << 24) | (hot ? 0xFFF0A0 : 0xE0701A), ((int) Math.min(255, 330 * in) << 24) | 0xFFE0A0);
        t.setTextSize(bs * 0.26f); t.setTextAlign(Paint.Align.CENTER); t.setColor(((int) Math.min(255, 380 * in) << 24) | (hot ? 0x5A2A00 : 0xFFFFFF));
        c.drawText("¡PULSA!", bx, by + bs * 0.09f, t);
        float hy = by - bs * 0.75f;                                         // sin barra: solo el aviso
        t.setTextSize(11 * d); t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(3 * d); t.setColor(((int) (200 * in) << 24));
        c.drawText("¡Pulsa muchas veces para hundirla!", bx, hy, t);
        t.setStyle(Paint.Style.FILL); t.setColor(((int) Math.min(255, 360 * in) << 24) | 0xFFFFFF);
        c.drawText("¡Pulsa muchas veces para hundirla!", bx, hy, t);
    }

    /** Ciudad de noche: rascacielos con ventanas encendidas, alguna antena y una torre. */
    private void citySkyline(Canvas c, int W, int H, long T) {
        Random r = new Random(17);
        float base = H;
        float x = -W * 0.02f;
        while (x < W) {
            float bw = W * (0.04f + 0.07f * r.nextFloat()), bh = H * (0.10f + 0.26f * r.nextFloat());
            if (r.nextFloat() < 0.12f) bh *= 1.5f;
            float top = base - bh;
            p.setColor(0xFF07060F); c.drawRect(x, top, x + bw, base, p);
            if (r.nextFloat() < 0.35f) { p.setColor(0xFF07060F); c.drawRect(x + bw * 0.45f, top - H * 0.05f, x + bw * 0.55f, top, p);   // antena
                p.setColor((((T / 500) % 2 == 0) ? 0xFFFF4040 : 0x66FF4040)); c.drawRect(x + bw * 0.43f, top - H * 0.055f, x + bw * 0.57f, top - H * 0.045f, p); }
            float ws = Math.max(2 * d, W * 0.006f);
            for (float wy = top + ws * 2; wy < base - ws; wy += ws * 2.2f)
                for (float wx = x + ws; wx < x + bw - ws; wx += ws * 2f)
                    if (r.nextFloat() < 0.45f) { p.setColor(r.nextFloat() < 0.8f ? 0xDDFFE2A0 : 0xCCA0C8FF); c.drawRect(wx, wy, wx + ws, wy + ws * 1.2f, p); }
            x += bw + W * 0.004f;
        }
        // una torre con aguja a la izquierda
        float tx = W * 0.06f, tw = W * 0.05f, tt = H * 0.42f;
        p.setColor(0xFF05040C);
        Path tower = new Path(); tower.moveTo(tx, H); tower.lineTo(tx, H - tt); tower.lineTo(tx + tw / 2, H - tt - H * 0.12f); tower.lineTo(tx + tw, H - tt); tower.lineTo(tx + tw, H); tower.close();
        c.drawPath(tower, p);
    }

    /** Desde la Tierra: sobre la ciudad, la luna revienta: grietas pixel art, fuego y trozos que se desprenden. */
    private void qFromEarth(Canvas c, int W, int H, long t) {
        long u = t - Q_EARTH0;
        long dur = M0 - Q_EARTH0;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, 0, H, 0xFF04030C, 0xFF3A1E7A, Shader.TileMode.CLAMP));     // noche morada
        c.drawRect(0, 0, W, H, p); p.setShader(null);
        Random sr = new Random(4);
        for (int i = 0; i < 140; i++) {
            float x = sr.nextFloat() * W, y = sr.nextFloat() * H * 0.8f;
            p.setColor(((int) (80 + 150 * Math.abs(Math.sin(t / 600.0 + i))) << 24) | 0xE6EEFF);
            c.drawRect(x, y, x + 2 * d, y + 2 * d, p);
        }
        float ms = Math.min(W, H) * 0.30f;
        float mx = W * 0.42f, my = H * 0.28f;
        long bt = Q_BOOM[0];
        long be = u - bt;                                                   // tiempo desde el BUM
        if (be > 0 && be < 500) { float k = 1 - be / 500f; mx += (rnd.nextFloat() - 0.5f) * ms * 0.08f * k; my += (rnd.nextFloat() - 0.5f) * ms * 0.08f * k; }
        p.setShader(new RadialGradient(mx, my, ms * 0.9f, 0x50D8E0FF, 0x00D8E0FF, Shader.TileMode.CLAMP));
        c.drawCircle(mx, my, ms * 0.9f, p); p.setShader(null);
        drawMoon(c, mx, my, ms);
        float fx = mx + ms * 0.12f, fy = my - ms * 0.04f;                    // donde caen
        // resplandor: una luz que crece en la luna justo antes del golpe
        float gl = u < bt ? ease((u - (bt - 450)) / 450f) : Math.max(0, 1 - be / 900f);
        if (gl > 0) {
            p.setShader(new RadialGradient(fx, fy, ms * (0.10f + 0.25f * gl), ((int) (230 * gl) << 24) | 0xFFF2C0, 0x00FFB060, Shader.TileMode.CLAMP));
            c.drawCircle(fx, fy, ms * (0.10f + 0.25f * gl), p); p.setShader(null);
        }
        // el BUM: destello blanco y una onda que se abre
        if (be >= 0 && be < 900) {
            float k = be / 900f;
            p.setShader(new RadialGradient(fx, fy, ms * (0.3f + 1.4f * k), ((int) (255 * (1 - k)) << 24) | 0xFFFFFF, 0x00FFD080, Shader.TileMode.CLAMP));
            c.drawCircle(fx, fy, ms * (0.3f + 1.4f * k), p); p.setShader(null);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(2, 3 * d * (1 - k)));
            p.setColor(((int) (200 * (1 - k)) << 24) | 0xFFF4E0);
            c.drawCircle(fx, fy, ms * (0.2f + 1.1f * ease(k)), p);
            p.setStyle(Paint.Style.FILL);
        }
        citySkyline(c, W, H, t);
        long fe = t - (M0 - 300);                                           // al final, fundido a negro
        if (fe > 0) { p.setColor(((int) (255 * Math.min(1, fe / 300f)) << 24)); c.drawRect(0, 0, W, H, p); }
    }

    /** Los dos botones (uno a cada lado) con su marco que se cierra; se pulsan a la vez cuando encajan. */
    private void drawQte2(Canvas c, int W, int H, long now) {
        if (!fin || onlyFall) return;
        long dt = duelNow(now);
        boolean showOk = now - q2OkAt < 700, showMiss = now - q2MissAt < 900;
        float u = Math.max(2, Math.round(3 * d));
        if (!q2Ok && dt >= Q_BTN - 200 && dt < Q_HIT + Q_WIN + 50) {
            float in = ease((dt - (Q_BTN - 200)) / 250f);
            float k = Math.max(0, Math.min(1, (dt - Q_BTN) / (float) (Q_HIT - Q_BTN)));
            float bs = Math.round(Math.min(W, H) * 0.105f / u) * u;
            in *= 0.62f;                                                          // translucidos
            for (int side = 0; side < 2; side++) {
                float bx = side == 0 ? W * 0.09f : W * 0.91f, by = H * 0.62f;
                boolean pressed = side == 0 ? (dt - q2L) < 400 && q2L > 0 : (dt - q2R) < 400 && q2R > 0;
                RectF r = new RectF(bx - bs / 2, by - bs / 2, bx + bs / 2, by + bs / 2);
                float g = Math.round((1 - k) * 14) * u;                                   // el marco que se cierra
                if (dt >= Q_BTN && g > 0) pixelFrame(c, new RectF(r.left - g, r.top - g, r.right + g, r.bottom + g), u, 0, ((int) (230 * in) << 24) | 0xFFC060);
                pixelFrame(c, new RectF(r.left + u, r.top + u, r.right + u, r.bottom + u), u, ((int) (170 * in) << 24), 0);
                pixelFrame(c, r, u, ((int) (255 * in * (pressed ? 1.4f : 1f)) << 24) | (pressed ? 0xFFF0A0 : 0xE0701A), ((int) (Math.min(255, 330 * in)) << 24) | 0xFFE0A0);
                p.setColor(((int) (255 * in) << 24) | 0xFFA040); c.drawRect(r.left + 2 * u, r.top + 2 * u, r.right - 2 * u, r.top + 3 * u, p);
                t.setTextSize(bs * 0.32f); t.setTextAlign(Paint.Align.CENTER); t.setColor(((int) (Math.min(255, 380 * in)) << 24) | (pressed ? 0x5A2A00 : 0xFFFFFF));
                c.drawText("¡YA!", bx, by + bs * 0.11f, t);
            }
            t.setTextSize(13 * d); t.setTextAlign(Paint.Align.CENTER);
            t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(3 * d); t.setColor(((int) (200 * in) << 24));
            c.drawText("Pulsa los dos a la vez cuando encajen", W / 2f, H * 0.93f, t);
            t.setStyle(Paint.Style.FILL); t.setColor(((int) (230 * in) << 24) | 0xFFFFFF);
            c.drawText("Pulsa los dos a la vez cuando encajen", W / 2f, H * 0.93f, t);
        }
        if (showOk && now - q2OkAt < 240) return;
        if (showOk || showMiss) {
            long e = now - (showOk ? q2OkAt : q2MissAt);
            float pop = 1 + 0.4f * decay(now, showOk ? q2OkAt : q2MissAt, 220, 1);
            c.save(); c.scale(pop, pop, W / 2f, H * 0.30f);
            t.setTextSize(32 * d); t.setTextAlign(Paint.Align.CENTER);
            int a = (int) (255 * Math.min(1, (900 - e) / 300f));
            t.setColor((Math.max(0, a) << 24) | (showOk ? 0xFFD040 : 0xFF6A6A));
            c.drawText(showOk ? "¡PERFECTO!" : "¡FALLO! Otra vez", W / 2f, H * 0.30f, t);
            c.restore();
        }
    }

    /** 4: desaparecen y chocan por toda la pantalla, cada vez mas rapido; acaban en un choque enorme en el centro. */
    private void duelTeleport(Canvas c, int W, int H, long t, float h) {
        float hs = h * 0.85f;
        if (t < D_TP0 + 350) {                                        // se desvanecen dejando su silueta
            float k = (t - D_TP0) / 350f;
            int a = (int) (255 * (1 - k));
            duelO(c, "idle", t, true, W * 0.40f, H * 0.60f, h, true, a, 1.2f, t);
            duelS(c, W * 0.86f, H * 0.48f, h, t, false, false, a, 1.2f, -60 * (1 - k), 1, 1, ShadowFx.P_RECOIL);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d);
            for (int i = 0; i < 4; i++) {
                p.setColor(((int) (180 * (1 - k)) << 24) | (i % 2 == 0 ? 0xFFE7A0 : 0xD9A6FF));
                float y = H * (0.45f + 0.06f * i);
                c.drawLine(W * (0.36f + 0.1f * k), y, W * (0.50f + 0.2f * k), y - H * 0.05f, p);
            }
            p.setStyle(Paint.Style.FILL);
            return;
        }
        for (int i = 0; i + 1 < D_TP.length; i++) {                   // estelas entre un choque y el siguiente
            float[] a = D_TP[i], b = D_TP[i + 1];
            if (t > a[0] && t < b[0] + 100) {
                float k = ease((t - a[0]) / (b[0] - a[0]));
                float al = 1 - Math.abs(k - 0.5f) * 2;
                float midx = (a[1] + b[1]) / 2 * W, midy = (a[2] + b[2]) / 2 * H;
                float qx = lerp(a[1] * W, midx + (b[2] - a[2]) * H * 0.3f, k), qy = lerp(a[2] * H, midy - (b[1] - a[1]) * W * 0.3f, k);
                trail(c, a[1] * W, a[2] * H, qx, qy, hs * 0.12f * al + 1, 0xFFFFD040);
                trail(c, a[1] * W, a[2] * H, lerp(a[1], b[1], k) * W, lerp(a[2], b[2], k) * H + hs * 0.1f, hs * 0.12f * al + 1, 0xFFB04CFF);
            }
        }
        for (float[] e : D_TP) {
            long de = t - (long) e[0];
            if (de < -110 || de > 260) continue;
            int a = de < 0 ? (int) (255 * (1 + de / 110f)) : (int) (255 * Math.min(1, (260 - de) / 160f));
            boolean oLeft = e[3] == 0 ? ((int) (e[0] / 100)) % 2 == 0 : ((int) (e[0] / 100)) % 2 == 1;
            boolean sAtk = e[3] == 1;
            float x = e[1] * W, y = e[2] * H, off = hs * 0.48f;
            float ox = oLeft ? x - off : x + off, sx = oLeft ? x + off : x - off;
            float kk = de < 0 ? 1 + de / 110f : Math.max(0, 1 - de / 200f);
            duelO(c, sAtk ? "hurt" : "sword_air", de + 180, false, ox, y + hs * 0.5f, hs, oLeft, a, 1.0f, t);
            duelS(c, sx, y + hs * 0.5f, hs, t, !oLeft, !sAtk && de >= 0 && de < 120, a, 1.0f,
                    sAtk ? 32 * kk : -25 * kk, sAtk ? 1 + 0.25f * kk : 0.9f, sAtk ? 1 - 0.15f * kk : 1.1f,
                    sAtk ? (de < 0 ? ShadowFx.P_WIND : (((int) (e[0] / 100)) % 2 == 0 ? ShadowFx.P_SLASH_A : ShadowFx.P_SLASH_B)) : ShadowFx.P_RECOIL);
            if (de >= 0) impact(c, x, y, de, hs * 0.8f, sAtk ? 0xFFD9A6FF : 0xFFFFF0A0);
            if (sAtk) claw(c, x, y, hs * 0.6f, de + 30, !oLeft);
        }
        long de = t - D_TPBIG;
        if (de > -140) {
            float x = W * 0.5f, y = H * 0.5f;
            int a = de < 0 ? (int) (255 * (1 + de / 140f)) : 255;
            float jx = de > 0 ? (rnd.nextFloat() - 0.5f) * 3 * d : 0;
            duelO(c, de < 0 ? "run" : "stop", de < 0 ? t : 1000, de < 0, x - h * 0.44f + jx, y + h * 0.5f, h, true, a, 2.0f, t);
            duelS(c, x + h * 0.44f - jx, y + h * 0.5f, h, t, false, false, a, 2.0f, 26 + 6 * (float) Math.sin(t / 90.0), 1.15f, 0.9f, ((t / 220) % 2 == 0) ? ShadowFx.P_GRAB : ShadowFx.P_SLASH_A);
            if (de >= 0) {
                if (star != null && de < 450) frame(c, star, 5, (int) Math.min(4, de / 85), x, y, Math.min(W, H) * 0.85f, false, (int) (255 * Math.min(1, (450 - de) / 150f)));
                for (int r = 0; r < 3; r++) {
                    float rk = ((de + r * 230) % 690) / 690f;
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((6 - 5 * rk) * d);
                    p.setColor(((int) (170 * (1 - rk)) << 24) | (r % 2 == 0 ? 0xFFE7A0 : 0xD9A6FF));
                    c.drawCircle(x, y, h * (0.3f + 1.8f * rk), p);
                }
                p.setStyle(Paint.Style.FILL);
                if (rnd.nextFloat() < 0.6f) lightning(c, x, y - h * 0.3f, x + (rnd.nextFloat() - 0.5f) * h * 1.8f, y + (rnd.nextFloat() - 0.5f) * h * 1.4f, rnd.nextBoolean() ? 0xFFFFF2B0 : 0xFFE0B0FF);
                speedLines(c, W, H, x, y, t, 0.45f);
                claw(c, x, y - h * 0.1f, h * 0.7f, de % 450, false);
            }
        }
    }

    private float duelOX(int W, long t) { return lerp(W * 0.22f, W * 0.40f, ease((t - D_BAR0) / (float) (D_CAN - D_BAR0))); }
    private float duelSX(int W, long t) { return lerp(W * 0.62f, W * 0.78f, ease((t - (D_BAR0 - 300)) / 700f)); }

    /** 5: la Sombra se aleja flotando y escupe bolas (retrocede con cada una); Omegamon las desvia a espadazos y le responde con el cañon. */
    private void duelBarrage(Canvas c, int W, int H, long t, float h) {
        float gy = H * 0.64f, ox = duelOX(W, t), sx = duelSX(W, t);
        float oy = gy + hover(t, 0, h), sy = H * 0.50f + (float) Math.sin(t / 420.0) * H * 0.08f;
        float my = oy - h * 0.55f;
        if (t < D_BAR0) { float k = ease((t - (D_BAR0 - 100)) / 100f); ox = lerp(W * 0.5f - h * 0.44f, ox, k); sx = lerp(W * 0.5f + h * 0.44f, sx, k); }
        String oa = "idle"; long oat = t; boolean oLoop = true;
        for (int i = 0; i < D_NBALL; i++) {
            long arr = D_BAR0 + i * D_BALL_GAP + D_BALL_FLY, de = t - arr;
            if (de > -180 && de < 200) { oa = "sword_air"; oat = de + 180; oLoop = false; }
        }
        if (t >= D_CAN) { oa = "cannon_air"; oat = t - D_CAN; oLoop = false; }
        // la Sombra: retrocede y se encoge al escupir cada bola
        float sLean = 8, sSx = 1, sSy = 1, recoil = 0;
        for (int i = 0; i < D_NBALL; i++) {
            long de = t - (D_BAR0 + i * D_BALL_GAP);
            if (de >= -80 && de < 180) { float kk = de < 0 ? 1 + de / 80f : 1 - de / 180f; sLean = 8 + 22 * kk; sSx = 1 + 0.18f * kk; sSy = 1 - 0.12f * kk; recoil = h * 0.12f * (de < 0 ? 0 : kk); }
        }
        boolean sHit = t >= D_CANHIT && t < D_CANHIT + 400;
        float hk = t >= D_CANHIT ? 1 - (float) Math.pow(1 - Math.min(1, (t - D_CANHIT) / 250f), 2) : 0;
        duelO(c, oa, oat, oLoop, ox, oy, h, true, 255, t >= D_CAN ? 2.0f : 1.3f, t);
        float sxx = sx + recoil + W * 0.25f * hk, syy = sy - H * 0.2f * hk;
        if (t >= D_CANHIT) duelS(c, sxx, syy, h, t, false, sHit, 255, 1.3f, -140 * hk, 0.9f, 1.1f, ShadowFx.P_RECOIL);
        else duelS(c, sxx, syy, h, t, false, false, 255, 1.3f, sLean, sSx, sSy, sSx > 1.02f ? ShadowFx.P_SPIT : (t >= D_CAN ? ShadowFx.P_WIND : ShadowFx.P_IDLE));
        // bolas: salen de la boca de la Sombra
        for (int i = 0; i < D_NBALL; i++) {
            long st = D_BAR0 + i * D_BALL_GAP, de = t - st;
            float bx0 = sx - h * 0.35f, by0 = sy - h * 0.62f;
            if (de >= -60 && de < 120) {                              // brillo en la boca al escupir
                float g = 1 - Math.abs(de - 30) / 90f;
                p.setStyle(Paint.Style.FILL);
                p.setShader(new RadialGradient(bx0, by0, h * 0.3f, ((int) (200 * Math.max(0, g)) << 24) | 0xB04CFF, 0x00B04CFF, Shader.TileMode.CLAMP));
                c.drawCircle(bx0, by0, h * 0.3f, p); p.setShader(null);
            }
            if (de < 0 || de > D_BALL_FLY + 600) continue;
            float hx = ox + h * 0.45f, hy = my + ((i % 3) - 1) * h * 0.18f;
            float r = h * 0.13f;
            if (de <= D_BALL_FLY) {
                float k = de / (float) D_BALL_FLY;
                float bx = lerp(bx0, hx, k), by = lerp(by0, hy, k) - (float) Math.sin(k * Math.PI) * h * 0.25f * ((i % 2) * 2 - 1);
                trail(c, lerp(bx0, hx, Math.max(0, k - 0.25f)), lerp(by0, hy, Math.max(0, k - 0.25f)), bx, by, r * 0.9f, 0xFFB04CFF);
                frame(c, bolaS, 2, (int) ((t / 90) % 2), bx, by, r * 4.4f, false, 255);
            } else {
                long e = de - D_BALL_FLY;
                float dir = i % 2 == 0 ? -1 : 1, k = e / 600f;
                float bx = hx + W * 0.25f * k, by = hy + dir * H * 0.45f * k;
                if (e < 360) frame(c, bolaS, 2, (int) ((t / 90) % 2), bx, by, r * 4.4f * (1 - 0.5f * k), false, 255);
                else boomSmall(c, bx, by, e - 360, h * 0.6f);
                impact(c, hx, hy, e, h * 0.55f, 0xFFFFF0A0);
            }
        }
        float mxO = ox + h * 0.62f, myO = oy - h * 0.62f;
        if (t >= D_CAN && t < D_CANFIRE) {
            float ch = ease((t - D_CAN) / (float) (D_CANFIRE - D_CAN));
            p.setShader(new RadialGradient(mxO, myO, h * 0.5f * ch + 1, 0xAAFF8A1E, 0x00FF8A1E, Shader.TileMode.CLAMP));
            p.setStyle(Paint.Style.FILL); c.drawCircle(mxO, myO, h * 0.5f * ch + 1, p); p.setShader(null);
            frame(c, cargaBolaO, 4, (int) ((t / 60) % 4), mxO, myO, h * (0.15f + 0.45f * ch), false, 255);
            for (int i = 0; i < 6; i++) {
                double an = i * Math.PI / 3 + t / 300.0; float r1 = h * (0.9f - ((t / 6 + i * 20) % 100) / 140f);
                frame(c, cargaChispaO, 4, (i + (int) (t / 80)) % 4, mxO + (float) Math.cos(an) * r1, myO + (float) Math.sin(an) * r1, h * 0.18f, false, 220);
            }
        }
        if (t >= D_CANFIRE && t < D_CANHIT) {
            float k = (t - D_CANFIRE) / (float) (D_CANHIT - D_CANFIRE);
            float bx = lerp(mxO, sx, k), by = lerp(myO, sy - h * 0.55f, k);
            trail(c, mxO, myO, bx, by, h * 0.35f, 0xFFFF8A1E);
            frame(c, cargaBolaO, 4, (int) ((t / 50) % 4), bx, by, h * 0.75f, false, 255);
        }
        if (t >= D_CANHIT) {
            long e = t - D_CANHIT;
            float x = sx + W * 0.07f, y = sy - h * 0.55f;
            boomSmall(c, x, y, e, h * 2.6f);
            if (star != null && e < 420) frame(c, star, 5, (int) Math.min(4, e / 80), x, y, Math.min(W, H) * 0.7f, false, (int) (255 * Math.min(1, (420 - e) / 150f)));
        }
    }

    /** Explosion pequeña dibujada (bola de fuego que se expande y se apaga). */
    private void boomSmall(Canvas c, float x, float y, long e, float size) {
        if (e < 0 || e > 500) return;
        float k = e / 500f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, size * (0.3f + 0.5f * k), ((int) (240 * (1 - k)) << 24) | 0xFFE7A0, 0x00FF5020, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, size * (0.3f + 0.5f * k), p); p.setShader(null);
        frame(c, chOnda, 4, (int) Math.min(3, e / 120), x, y, size * 0.9f, false, (int) (255 * (1 - k)));
        frame(c, chispaA, 6, (int) Math.min(5, e / 80), x, y, size * 0.55f, false, (int) (255 * (1 - k * 0.5f)));
    }

    /** Punto de cada uno en la persecucion final: entre choque y choque cada uno traza su propio arco (dorado por un lado, morado por otro). */
    private float[] chasePos(int W, int H, long t, int who) {
        float[] prev = {D_SPACE, 0.30f, 0.55f}, next = D_EC[0];
        if (who == 1) prev = new float[]{D_SPACE, 0.78f, 0.32f};
        for (int i = 0; i < D_EC.length; i++) {
            if (t < D_EC[i][0]) { next = D_EC[i]; if (i > 0) prev = D_EC[i - 1]; break; }
            next = D_EC[i]; prev = D_EC[i];
        }
        float span = Math.max(1, next[0] - prev[0]);
        float k = Math.max(0, Math.min(1, (t - prev[0]) / span));
        float ax = prev[1] * W, ay = prev[2] * H, bx = next[1] * W, by = next[2] * H;
        float nx = -(by - ay), ny = bx - ax, nl = (float) Math.max(1, Math.hypot(nx, ny));
        float bulge = (who == 0 ? 1 : -1) * Math.min(W, H) * 0.35f;
        float qx = (ax + bx) / 2 + nx / nl * bulge, qy = (ay + by) / 2 + ny / nl * bulge;
        float u = 1 - k;
        return new float[]{u * u * ax + 2 * u * k * qx + k * k * bx, u * u * ay + 2 * u * k * qy + k * k * by};
    }

    /** 6: persecucion por el espacio: vuelan en arcos y chocan una y otra vez por toda la pantalla; el ultimo choque lo funde todo. */
    private void duelChase(Canvas c, int W, int H, long t, float h, float pan, float panY) {
        float hh = h * 0.8f;
        long last = (long) D_EC[D_EC.length - 1][0];
        for (int who = 0; who < 2; who++) {
            float[] q = chasePos(W, H, t, who), q2 = chasePos(W, H, t - 70, who), q3 = chasePos(W, H, t - 160, who);
            if (t > last) {                                           // tras el ultimo choque salen despedidos
                float k = 1 - (float) Math.pow(1 - Math.min(1, (t - last) / 400f), 2);
                q = new float[]{W * 0.5f + (who == 0 ? -1 : 1) * W * 0.6f * k, H * 0.5f + (who == 0 ? 1 : -1) * H * 0.3f * k};
                q2 = new float[]{W * 0.5f, H * 0.5f}; q3 = q2;
            }
            int col = who == 0 ? 0xFFFFD040 : 0xFFB04CFF;
            trail(c, q3[0], q3[1], q[0], q[1], hh * 0.30f, col);
            trail(c, q2[0], q2[1], q[0], q[1], hh * 0.42f, col);
            boolean right = q[0] >= q2[0];
            float ang = (float) Math.toDegrees(Math.atan2(q[1] - q2[1], Math.abs(q[0] - q2[0]) + 0.001f));
            if (who == 0) {
                c.save(); c.rotate(right ? ang * 0.5f : -ang * 0.5f, q[0], q[1]);
                duelO(c, "run", t, true, q[0], q[1] + hh * 0.5f, hh, right, 255, 1.6f, t);
                c.restore();
            } else duelS(c, q[0], q[1] + hh * 0.5f, hh, t, right, false, 255, 1.6f, 25 + ang * 0.4f, 1.3f, 0.82f, ((t / 240) % 3 == 0) ? ShadowFx.P_SLASH_A : ((t / 240) % 3 == 1 ? ShadowFx.P_WIND : ShadowFx.P_GRAB));
        }
        for (int i = 0; i < D_EC.length; i++) {
            long e = t - (long) D_EC[i][0];
            if (e < 0 || e > 450) continue;
            float x = D_EC[i][1] * W, y = D_EC[i][2] * H;
            boolean big = i == D_EC.length - 1;
            impact(c, x, y, Math.min(380, e), hh * (big ? 1.8f : 1.0f), i % 2 == 0 ? 0xFFFFF0A0 : 0xFFD9A6FF);
            if (i % 2 == 1) claw(c, x, y, hh * 0.6f, e, i % 4 == 1);
            if (star != null && e < 400) frame(c, star, 5, (int) Math.min(4, e / 80), x, y, Math.min(W, H) * (big ? 0.9f : 0.45f), false, (int) (255 * Math.min(1, (400 - e) / 150f)));
        }
        float sp = 0;
        for (float[] ec : D_EC) { float e = t - ec[0]; if (e > -260 && e < 0) sp = Math.max(sp, 1 + e / 260f); }
        if (sp > 0) speedLines(c, W, H, W / 2f, H / 2f, t, 0.5f * sp);
    }

    // ---------------------------------------------------------------- tiroteo visto desde arriba
    private Bitmap shadowTop, moonTop, omegaTop, omegaBack, earthFar, portrait;
    // explosiones pequeñas de los choques (sprites de chispas)
    private static final int MAXX = 60;
    private final float[] exX = new float[MAXX], exY = new float[MAXX], exS = new float[MAXX];
    private final long[] exT = new long[MAXX];
    private final boolean[] exP = new boolean[MAXX];
    private int nEx;
    private static final int MAXB = 260, MAXF = 90, MAXP = 220;
    private final float[] nbx = new float[MAXB], nby = new float[MAXB], nbvx = new float[MAXB], nbvy = new float[MAXB];
    private final float[] fbx = new float[MAXF], fby = new float[MAXF], fbvx = new float[MAXF], fbvy = new float[MAXF];
    private final float[] spx = new float[MAXP], spy = new float[MAXP], spvx = new float[MAXP], spvy = new float[MAXP], spl = new float[MAXP];
    private final int[] spc = new int[MAXP];
    private int nNb, nFb, nSp, wave;
    private long simT = -1, lastFire, lastPop, shieldAt = -9999, shotAt = -9999;
    private static final long S_FIRE0 = 700, S_FIRE1 = S_FIRE0 + PLAY, S_CHARGE = S_FIRE1 + 150, S_LAUNCH = S_CHARGE + 800, S_CLASH = S_LAUNCH + 400;
    private static final long SLASH_CD = 5000, SLASH_LEN = 320, INVUL = 1200;
    private static final int MAX_HP = 10;
    // estado del jugador
    private float plX = -1, plY, plVX, joyX, joyY;                     // posicion, velocidad x, joystick (-1..1)
    private int joyId = -1, plHp = MAX_HP;
    private long lastSlash = -99999, hitAt = -99999;
    private final RectF rJoy = new RectF(), rSlash = new RectF();
    private long lastWaveT = -99999;
    private boolean endShooterEarly;
    /** Espadazo si ya se ha enfriado (5 s). */
    private boolean slashNow(long s) {
        if (s < S_FIRE0 || s >= S_CHARGE || s - lastSlash < SLASH_CD) return false;
        lastSlash = s; return true;
    }
    /** Tiempo del tiroteo ahora mismo (-1 si no estamos en el tiroteo). */
    private long shooterNow() {
        if (!fin || onlyFall || start < 0) return -1;
        long TD = SystemClock.uptimeMillis() - start - fShift;
        long g = TD + JUMP + SHOOT + DUEL;
        return TD < -DUEL && g >= JUMP ? g - JUMP : -1;
    }
    private static final boolean SHMUP_AUTO = Boolean.getBoolean("shmupauto");   // solo para el simulador (videos)

    private float shSX(int W, long s) { float k = difficulty(s); return W * 0.5f + (float) Math.sin(s / (820.0 - 220 * k)) * W * (W > H() ? 0.10f + 0.12f * k : 0.16f + 0.12f * k); }
    private float shOX(int W, long s) { return W * 0.5f + (float) Math.sin(s / 610.0 + 1.3) * W * (W > H() ? 0.13f : 0.22f); }
    private int H() { return getHeight() > 0 ? getHeight() : 1; }
    /** Boca del cañon de Omegamon: en el fotograma esta en (21, 75) de 96x104; girado 180 grados queda arriba a la derecha. */
    private float otPx(float ho) { return ho * 1.25f / 104f; }        // tamaño de un pixel del sprite
    private float muzzleX(float ox, float ho) { return ox + (80 - 66) * otPx(ho); }
    private float muzzleY(float oy, float ho) { return oy + (31 - 60.5f) * otPx(ho); }
    private void boom(float x, float y, float size, boolean purple, long t) {
        if (nEx >= MAXX) { System.arraycopy(exX, 1, exX, 0, MAXX - 1); System.arraycopy(exY, 1, exY, 0, MAXX - 1); System.arraycopy(exS, 1, exS, 0, MAXX - 1); System.arraycopy(exT, 1, exT, 0, MAXX - 1); System.arraycopy(exP, 1, exP, 0, MAXX - 1); nEx--; }
        exX[nEx] = x; exY[nEx] = y; exS[nEx] = size; exT[nEx] = t; exP[nEx] = purple; nEx++;
    }
    // hoja de 12 fotogramas de 132x121: 0,10,11 reposo; 1-3 tajo; 4 carga; 5 destello; 6 rayo; 7 fin; 8-9 humo
    private static final int OT_W = 132, OT_H = 121;
    private static final long CAN0 = 800, CAN_P = 1000, FIRE_GAP = 150;   // el cañon dispara solo, cada 150 ms
    private int shots;
    /** Momento dentro de la rafaga del cañon (-1 si no hay rafaga ahora). */
    private long cannonRel(long s) {
        if (s < CAN0 || s > S_FIRE1) return -1;
        return (s - CAN0) % CAN_P;
    }
    private long slashRel(long s) { long e = s - lastSlash; return e >= 0 && e < SLASH_LEN ? e : -1; }
    private float difficulty(long s) { return Math.max(0, Math.min(1, (s - S_FIRE0) / (float) PLAY)); }
    private int omegaTopFrame(long s) {
        if (s >= S_CHARGE && s < S_LAUNCH) return 4;                       // cargando el cañonazo grande
        if (s >= S_LAUNCH && s < S_LAUNCH + 90) return 5;
        if (s >= S_LAUNCH + 90 && s < S_LAUNCH + 330) return 6;
        if (s >= S_LAUNCH + 330 && s < S_LAUNCH + 700) return s < S_LAUNCH + 450 ? 7 : s < S_LAUNCH + 580 ? 8 : 9;
        long sr = slashRel(s);
        if (sr >= 0) return sr < 80 ? 1 : sr < 170 ? 2 : 3;
        if (s >= S_FIRE0 + 100 && s <= S_FIRE1) return s - lastFire < 70 ? 5 : 4;   // disparando: destello y bola cargada
        int[] loop = {0, 10, 0, 11};
        return loop[(int) ((s / 150) % loop.length)];
    }
    // ondas naranjas del espadazo
    private static final int MAXW = 8;
    private final float[] waX = new float[MAXW], waY = new float[MAXW];
    private final long[] waT = new long[MAXW];
    private int nWa;
    private float waveR(int H, long e) { return H * (0.09f + 0.00055f * e); }
    private float waveY(float y0, int H, long e) { return y0 - H * 0.00085f * e; }

    private float shSY(int H, long s) { return lerp(-H * 0.25f, H * 0.24f, ease(s / 700f)); }

    private void spark(float x, float y, int col, int n, float sp) {
        for (int i = 0; i < n && nSp < MAXP; i++) {
            double a = rnd.nextDouble() * Math.PI * 2; float v = sp * (0.4f + rnd.nextFloat());
            spx[nSp] = x; spy[nSp] = y; spvx[nSp] = (float) Math.cos(a) * v; spvy[nSp] = (float) Math.sin(a) * v;
            spl[nSp] = 1; spc[nSp] = col; nSp++;
        }
    }

    /** Avanza la simulacion en pasos fijos de 16 ms (igual en cualquier movil). */
    private void shooterStep(int W, int H, long s) {
        float unit = H / 1000f;                                       // velocidades relativas a la altura
        if (plX < 0) { plX = W * 0.5f; plY = H * 0.78f; }
        float sx = shSX(W, s), sy = shSY(H, s);
        // Omegamon: lo mueves tu con el joystick (en el simulador lo mueve una IA sencilla)
        float jx = joyX, jy = joyY;
        if (SHMUP_AUTO) {
            float tx = plX, ty = H * 0.76f, best = 1e9f;
            for (int ci = 0; ci < 11; ci++) {                             // elige la posicion con menos peligro en los proximos 0,6 s
                float cx = plX + (ci - 5) * W * 0.035f;
                if (cx < W * 0.18f || cx > W * 0.82f) continue;
                float dz = Math.abs(cx - plX) * 0.002f + Math.abs(cx - W * 0.5f) * 0.0006f;
                for (int j = 0; j < nNb; j++) for (int st = 1; st <= 6; st++) {
                    float fx = nbx[j] + nbvx[j] * st * 100, fy = nby[j] + nbvy[j] * st * 100;
                    float dx = fx - cx, dy = fy - ty, dd = dx * dx + dy * dy, rr = H * 0.07f;
                    if (dd < rr * rr) dz += (1 - dd / (rr * rr)) * (7 - st);
                }
                if (dz < best) { best = dz; tx = cx; }
            }
            jx = Math.max(-1, Math.min(1, (tx - plX) / (W * 0.08f))); jy = Math.max(-1, Math.min(1, (ty - plY) / (H * 0.08f)));
            if (s >= S_FIRE0 && s - lastSlash > SLASH_CD + 400) slashNow(s);
        }
        float spd = 0.62f * unit, ox0 = plX;
        if (s >= S_FIRE0 && s < S_CHARGE) {
            plX = Math.max(W * 0.06f, Math.min(W * 0.94f, plX + jx * spd * 16));
            plY = Math.max(H * 0.42f, Math.min(H * 0.86f, plY + jy * spd * 16));
        }
        plVX = (plX - ox0) / 16;
        float ox = plX, oy = s < 850 ? lerp(H * 1.25f, plY, ease((s - 150) / 700f)) : plY;
        // la Sombra: rafagas cada vez mas seguidas, rapidas y llenas (sin pasarse)
        float dk = difficulty(s);
        long gap = (long) (950 - 380 * dk);
        if (s >= S_FIRE0 && s <= S_FIRE1 && s - lastWaveT >= gap) {
            lastWaveT = s;
            int kind = dk > 0.45f ? wave % 4 : wave % 3; wave++;
            float base = (float) Math.atan2(oy - sy, ox - sx), sp0 = (0.26f + 0.12f * dk) * unit;
            int n = kind == 0 ? 5 + Math.round(4 * dk) : kind == 1 ? 10 + Math.round(8 * dk) : kind == 2 ? 4 + Math.round(3 * dk) : 3;
            for (int i = 0; i < n && nNb < MAXB; i++) {
                float a = kind == 1 ? (float) (i * Math.PI * 2 / n + wave * 0.2) : kind == 3 ? base + (float) Math.sin(s / 140.0 + i) * 0.5f
                        : base + (i - (n - 1) / 2f) * (kind == 0 ? 0.15f : 0.22f);
                float v = sp0 * (kind == 1 ? 0.8f : kind == 2 ? 1.5f : kind == 3 ? 1.25f : 1f);
                for (int rep = 0; rep < (kind == 2 ? 2 : 1); rep++) {
                    if (nNb >= MAXB) break;
                    float vv = v * (rep == 0 ? 1 : 0.72f);
                    nbx[nNb] = sx; nby[nNb] = sy + H * 0.05f; nbvx[nNb] = (float) Math.cos(a) * vv; nbvy[nNb] = (float) Math.sin(a) * vv; nNb++;
                }
            }
            shotAt = s;
            Sfx.blip(getContext());
        }
        // Omegamon: bola de fuego cada 160 ms hacia arriba, un poco abiertas
        boolean shot = s >= S_FIRE0 + 100 && s <= S_FIRE1 && s - lastFire >= FIRE_GAP;   // dispara sin parar
        if (shot && nFb < MAXF - 1) {
            lastFire = s;                                              // un cañonazo: sale de la boca del cañon
            float ho = H * SHO, mx = muzzleX(ox, ho), my = muzzleY(oy, ho);
            // ayuda de punteria: sale apuntando mas o menos a la Sombra (sin pasarse de 40 grados de la vertical)
            float aim = (float) Math.atan2(sy - my, sx - mx), up = (float) (-Math.PI / 2);
            aim = up + Math.max(-0.7f, Math.min(0.7f, aim - up));
            float a = aim + (rnd.nextFloat() - 0.5f) * 0.12f, v = 1.05f * unit;
            fbx[nFb] = mx; fby[nFb] = my; fbvx[nFb] = (float) Math.cos(a) * v; fbvy[nFb] = (float) Math.sin(a) * v; nFb++;
            if (++shots % 3 == 0) Sfx.talesSalto(getContext());
        }
        long sr = slashRel(s);
        if (sr >= 100 && sr - 16 < 100 && nWa < MAXW) {          // la onda sale en el segundo fotograma del tajo
            float ho = H * SHO;
            waX[nWa] = ox; waY[nWa] = oy - ho * 0.35f; waT[nWa] = s; nWa++;
            Sfx.talesTajo(getContext()); Sfx.shing(getContext(), 1.3f);
        }
        // la onda deshace los disparos morados que toca (solo por delante, hacia arriba)
        for (int w = 0; w < nWa; w++) {
            long e = s - waT[w]; float r = waveR(H, e), cy = waveY(waY[w], H, e), th = H * 0.045f;
            for (int j = 0; j < nNb; j++) {
                float dx = nbx[j] - waX[w], dy = nby[j] - cy, dd = (float) Math.hypot(dx, dy);
                if (dy < r * 0.2f && Math.abs(dd - r) < th && Math.abs(dx) < r * 0.95f) {
                    boom(nbx[j], nby[j], H * 0.06f, true, s); nby[j] = -99999;
                }
            }
        }
        int kw = 0;
        for (int w = 0; w < nWa; w++) if (s - waT[w] < 1100) { waX[kw] = waX[w]; waY[kw] = waY[w]; waT[kw] = waT[w]; kw++; }
        nWa = kw;
        float rb = H * 0.011f, rf = H * 0.017f;
        for (int i = 0; i < nNb; i++) { nbx[i] += nbvx[i] * 16; nby[i] += nbvy[i] * 16; }
        for (int i = 0; i < nFb; i++) {                               // y en el aire corrige un poco el rumbo hacia ella
            if (fby[i] > sy) {
                float va = (float) Math.atan2(fbvy[i], fbvx[i]), ta = (float) Math.atan2(sy - fby[i], sx - fbx[i]);
                float da = (float) Math.atan2(Math.sin(ta - va), Math.cos(ta - va));
                va += Math.max(-0.035f, Math.min(0.035f, da * 0.12f));
                float vl = (float) Math.hypot(fbvx[i], fbvy[i]);
                fbvx[i] = (float) Math.cos(va) * vl; fbvy[i] = (float) Math.sin(va) * vl;
            }
            fbx[i] += fbvx[i] * 16; fby[i] += fbvy[i] * 16;
        }
        // choques fuego contra neon
        for (int i = 0; i < nFb; i++) for (int j = 0; j < nNb; j++) {
            float dx = fbx[i] - nbx[j], dy = fby[i] - nby[j];
            if (dx * dx + dy * dy < (rb + rf) * (rb + rf)) {
                boom((fbx[i] + nbx[j]) / 2, (fby[i] + nby[j]) / 2, H * 0.07f, rnd.nextBoolean(), s);
                nby[j] = -9999; fby[i] = -9999;
                if (s - lastPop > 110) { lastPop = s; Sfx.talesGolpe(getContext()); }
                break;
            }
        }
        // disparos que alcanzan a Omegamon
        if (s >= S_FIRE0 && s < S_CHARGE && s - hitAt > INVUL) {
            float pr = H * 0.024f;                                      // zona de golpe pequeña, como en los matamarcianos
            for (int j = 0; j < nNb; j++) {
                float dx = nbx[j] - ox, dy = nby[j] - oy;
                if (dx * dx + dy * dy < (pr + rb) * (pr + rb)) {
                    hitAt = s; plHp--; nby[j] = -99999;
                    boom(ox, oy, H * 0.09f, true, s); Sfx.talesGolpe(getContext()); Fx.small(getContext());
                    if (plHp <= 0) endShooterEarly = true;
                    break;
                }
            }
        }
        // las bolas que llegan a la Sombra chocan contra su escudo morado
        for (int i = 0; i < nFb; i++) if (fby[i] > -999 && Math.hypot(fbx[i] - sx, fby[i] - sy) < H * 0.08f) {
            boom(fbx[i], fby[i], H * 0.08f, false, s); fby[i] = -9999; shieldAt = s;
        }
        // limpiar lo que sale de la pantalla
        int k = 0;
        for (int i = 0; i < nNb; i++) if (nby[i] > -H * 0.5f && nby[i] < H * 1.2f && nby[i] > -9000 && nbx[i] > -W * 0.2f && nbx[i] < W * 1.2f) { nbx[k] = nbx[i]; nby[k] = nby[i]; nbvx[k] = nbvx[i]; nbvy[k] = nbvy[i]; k++; }
        nNb = k; k = 0;
        for (int i = 0; i < nFb; i++) if (fby[i] > -H * 0.2f) { fbx[k] = fbx[i]; fby[k] = fby[i]; fbvx[k] = fbvx[i]; fbvy[k] = fbvy[i]; k++; }
        nFb = k; k = 0;
        for (int i = 0; i < nSp; i++) {
            spx[i] += spvx[i] * 16; spy[i] += spvy[i] * 16; spvx[i] *= 0.93f; spvy[i] *= 0.93f; spl[i] -= 16 / 420f;
            if (spl[i] > 0) { spx[k] = spx[i]; spy[k] = spy[i]; spvx[k] = spvx[i]; spvy[k] = spvy[i]; spl[k] = spl[i]; spc[k] = spc[i]; k++; }
        }
        nSp = k;
        if (s >= S_LAUNCH && s - 16 < S_LAUNCH) { Sfx.rayoSombra(getContext()); Sfx.rayoOmega(getContext()); }
        if (s >= S_CLASH && s - 16 < S_CLASH) { Sfx.talesGolpeFuerte(getContext()); Sfx.bigboom(getContext()); Fx.large(getContext()); boom(W / 2f, H * 0.48f, H * 0.5f, true, s); boom(W / 2f, H * 0.48f, H * 0.42f, false, s + 60); }
    }

    /** Controles semitransparentes (joystick a la izquierda, espadazo a la derecha), vida y tiempo. */
    private void drawShooterHud(Canvas c, int W, int H, long s) {
        boolean land = W > H;
        float vis = Math.min(1, Math.max(0, (s - 300) / 400f)) * (s < S_CHARGE ? 1 : Math.max(0, 1 - (s - S_CHARGE) / 300f));
        if (vis <= 0) { rJoy.setEmpty(); rSlash.setEmpty(); return; }
        float R = Math.min(W, H) * 0.14f;
        float jcx = W * (land ? 0.11f : 0.2f), jcy = H - H * 0.06f - R * 1.25f;
        float bcx = W - W * (land ? 0.11f : 0.2f), bcy = jcy, BR = R * 0.72f;
        rJoy.set(0, H * 0.3f, W * 0.45f, H); rSlash.set(bcx - BR * 1.6f, bcy - BR * 1.6f, bcx + BR * 1.6f, bcy + BR * 1.6f);
        int A = (int) (255 * vis);
        // joystick
        p.setStyle(Paint.Style.FILL); p.setColor((A * 45 / 255) << 24); c.drawCircle(jcx, jcy, R, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f * d); p.setColor((A * 110 / 255) << 24 | 0xFFFFFF); c.drawCircle(jcx, jcy, R, p);
        float kx = jcx + joyX * R * 0.62f, ky = jcy + joyY * R * 0.62f;
        p.setStyle(Paint.Style.FILL); p.setColor((A * (joyId >= 0 ? 150 : 95) / 255) << 24 | 0xFFFFFF); c.drawCircle(kx, ky, R * 0.42f, p);
        // boton de espadazo con enfriamiento
        float cd = Math.max(0, Math.min(1, (s - lastSlash) / (float) SLASH_CD));
        boolean ready = cd >= 1 && s >= S_FIRE0;
        float pulse = ready ? 0.5f + 0.5f * (float) Math.sin(s / 160.0) : 0;
        p.setColor((A * (ready ? 120 + (int) (50 * pulse) : 60) / 255) << 24 | (ready ? 0xFF7A1A : 0x6A4A30)); c.drawCircle(bcx, bcy, BR, p);
        if (!ready) {                                                   // la parte que falta por enfriar, oscura
            p.setColor((A * 110 / 255) << 24);
            c.drawArc(new RectF(bcx - BR, bcy - BR, bcx + BR, bcy + BR), -90 + 360 * cd, 360 * (1 - cd), true, p);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f * d); p.setColor((A * (ready ? 220 : 110) / 255) << 24 | (ready ? 0xFFD08A : 0xFFFFFF)); c.drawCircle(bcx, bcy, BR, p);
        // espada dibujada: hoja, guarda y puño
        p.setStrokeCap(Paint.Cap.SQUARE); p.setStrokeWidth(BR * 0.16f); p.setColor((A * 230 / 255) << 24 | 0xFFFFFF);
        c.drawLine(bcx - BR * 0.38f, bcy + BR * 0.38f, bcx + BR * 0.42f, bcy - BR * 0.42f, p);
        p.setStrokeWidth(BR * 0.13f); c.drawLine(bcx - BR * 0.42f, bcy + BR * 0.05f, bcx - BR * 0.05f, bcy + BR * 0.42f, p);
        p.setStyle(Paint.Style.FILL);
        if (!ready && s >= S_FIRE0) {
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(15 * d); t.setStyle(Paint.Style.FILL); t.setColor((A << 24) | 0xFFFFFF);
            c.drawText(String.valueOf((int) Math.ceil((SLASH_CD - (s - lastSlash)) / 1000.0)), bcx, bcy + 5 * d, t);
        }
        drawHpBar(c, W, H, s, A, cd);
    }

    private float hpLag = MAX_HP;
    /** Barra de vida al estilo que dibujo Aitor: retrato con marco de bronce, nombre y HP en dorado, barra naranja
     *  por segmentos y, debajo, una barra fina con la carga del espadazo. */
    private void drawHpBar(Canvas c, int W, int H, long s, int A, float slashK) {
        if (A < 250) return;                                                // aparece con la escena, sin transparencias raras
        float u = Math.max(2, Math.round(Math.min(W, H) / 230f));
        hpLag += (plHp - hpLag) * 0.06f;
        int hpv = Math.max(0, Math.round(9999f * plHp / MAX_HP));
        HpBar.draw(c, getContext(), t, W * 0.03f, H * 0.06f + 6 * d, Math.min(W * 0.42f, 110 * u), u, 123, "Omegamon", hpv, 9999,
                plHp / (float) MAX_HP, hpLag / MAX_HP, slashK, false, s);
    }

    private Paint alphaPaint;
    private Paint alphaPx(int a) { if (alphaPaint == null) { alphaPaint = new Paint(); alphaPaint.setFilterBitmap(false); } alphaPaint.setAlpha(a); return alphaPaint; }

    private void drawShooter(Canvas c, int W, int H, long s, float dt) {
        if (simT < 0) simT = 0;
        if (s - simT > 800) simT = s - 16;                             // tras un salto de tiempo no simula todo
        while (simT + 16 <= s) { simT += 16; shooterStep(W, H, simT); }
        if (endShooterEarly && s < S_CHARGE) {                         // sin vida: pasa ya al choque final
            endShooterEarly = false; fShift -= (S_CHARGE - s); nNb = 0; simT = S_CHARGE;
        }
        boolean bigOn = s >= S_CHARGE;
        float clashK = ease((s - S_CLASH) / 500f);
        float sk = Math.max(decay(s, S_CLASH, 600, 14), decay(s, shotAt, 160, 2.5f));
        c.save();
        if (sk > 0 && !Fx.reduceShake(getContext())) c.translate((rnd.nextFloat() - 0.5f) * 2 * sk * d, (rnd.nextFloat() - 0.5f) * 2 * sk * d);
        // suelo lunar visto desde arriba, pasando hacia abajo (vuelan hacia delante)
        if (moonTop != null) {
            float ts = Math.max(H * 0.62f, W * 0.34f), off = (s * H * 0.00042f) % ts;
            for (float y = -ts + off; y < H; y += ts) for (float x = (W % ts - ts) / 2 - ts; x < W; x += ts)
                c.drawBitmap(moonTop, null, new RectF(x, y, x + ts + 1, y + ts + 1), px);
        } else c.drawColor(0xFF555963);
        p.setShader(new RadialGradient(W / 2f, H / 2f, Math.max(W, H) * 0.7f, 0x00000000, 0xB0000000, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.FILL); c.drawRect(0, 0, W, H, p); p.setShader(null);
        p.setColor(0x44101830); c.drawRect(0, 0, W, H, p);           // algo de azul de noche
        if (plX < 0) { plX = W * 0.5f; plY = H * 0.78f; }
        float sx = shSX(W, s), sy = shSY(H, s), ox = plX, oy = s < 850 ? lerp(H * 1.25f, plY, ease((s - 150) / 700f)) : plY;
        if (bigOn) {                                                   // para el disparo grande se ponen en el centro
            float k = ease((s - S_CHARGE) / 500f);
            sx = lerp(sx, W * 0.5f, k); ox = lerp(ox, W * 0.5f - (80 - 66) * otPx(H * SHO), k);   // el cañon queda en el centro
        }
        float hs = H * 0.19f, ho = H * SHO;
        // sombras en el suelo (desplazadas, porque vuelan alto)
        p.setColor(0x55000000);
        c.drawOval(new RectF(sx - hs * 0.3f + W * 0.03f, sy - hs * 0.12f + H * 0.07f, sx + hs * 0.3f + W * 0.03f, sy + hs * 0.12f + H * 0.07f), p);
        c.drawOval(new RectF(ox - ho * 0.22f + W * 0.03f, oy - ho * 0.1f + H * 0.07f, ox + ho * 0.22f + W * 0.03f, oy + ho * 0.1f + H * 0.07f), p);
        // Omegamon: girado para mirar hacia arriba, en su aura dorada con estela de fuego detras
        trail(c, ox, oy, ox, oy + ho * 1.3f, ho * 0.3f, 0xFFFFB030);
        p.setShader(new RadialGradient(ox, oy, ho * 0.75f, 0x88FFE08A, 0x00FFB030, Shader.TileMode.CLAMP));
        c.drawCircle(ox, oy, ho * 0.75f, p); p.setShader(null);
        if (omegaTop != null) {                                        // sprite visto desde arriba (dibujo de Aitor)
            int fr = omegaTopFrame(s);
            float tilt = bigOn ? 0 : Math.max(-14, Math.min(14, plVX / Math.max(0.01f, H * 0.00062f) * 12));   // se inclina hacia donde se mueve
            boolean blink = s - hitAt < INVUL && (s / 70) % 2 == 0;           // parpadea tras un golpe
            float bob = (float) Math.sin(s / 260.0) * H * 0.008f, breathe = 1 + 0.025f * (float) Math.sin(s / 380.0);
            long sinceShot = s - lastFire; float kick = sinceShot >= 0 && sinceShot < 90 && s <= S_FIRE1 ? (1 - sinceShot / 90f) * H * 0.010f : 0;   // retroceso del cañon
            long srr = slashRel(s); float lunge = srr >= 0 ? (float) Math.sin(srr / 320.0 * Math.PI) * H * 0.02f : 0;     // embestida del tajo
            float px1 = otPx(ho), dw = OT_W * px1 * breathe, dh = OT_H * px1 * breathe;
            float cy0 = oy + bob + kick - lunge;
            c.save();
            c.rotate(180 + tilt, ox, cy0);                                   // mirando hacia la Sombra
            if (!blink) c.drawBitmap(omegaTop, new Rect(fr * OT_W, 0, fr * OT_W + OT_W, OT_H), new RectF(ox - dw / 2, cy0 - dh / 2, ox + dw / 2, cy0 + dh / 2), px);
            c.restore();
        } else {
            c.save(); c.rotate(-90, ox, oy);
            omegaAt(c, "cannon_air", omega != null ? omega.frameAt("cannon_air", s, true) : 0, ox, oy + ho * 0.5f, ho, true);
            c.restore();
        }
        // ondas naranjas de neon de los espadazos
        for (int w = 0; w < nWa; w++) {
            long e = s - waT[w]; float r = waveR(H, e), cy = waveY(waY[w], H, e), fa = Math.min(1, (1100 - e) / 300f);
            RectF ov = new RectF(waX[w] - r, cy - r, waX[w] + r, cy + r);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(H * 0.09f); p.setColor(((int) (55 * fa)) << 24 | 0xFF5A00); c.drawArc(ov, -162, 144, false, p);
            p.setStrokeWidth(H * 0.05f); p.setColor(((int) (110 * fa)) << 24 | 0xFF6A00); c.drawArc(ov, -158, 136, false, p);
            p.setStrokeWidth(H * 0.026f); p.setColor(((int) (240 * fa)) << 24 | 0xFF8A1E); c.drawArc(ov, -150, 120, false, p);
            p.setStrokeWidth(H * 0.01f); p.setColor(((int) (255 * fa)) << 24 | 0xFFF0D0); c.drawArc(ov, -140, 100, false, p);
            p.setStyle(Paint.Style.FILL);
        }
        // la Sombra, vista desde arriba
        float sh = decay(s, shieldAt, 260, 1);
        if (sh > 0) {                                                  // escudo morado al recibir una bola
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(((int) (200 * sh) << 24) | 0xC070FF);
            c.drawCircle(sx, sy, H * 0.08f, p); p.setStyle(Paint.Style.FILL);
        }
        p.setShader(new RadialGradient(sx, sy, hs * 0.7f, 0x668A2BE2, 0x008A2BE2, Shader.TileMode.CLAMP));
        c.drawCircle(sx, sy, hs * 0.7f, p); p.setShader(null);
        if (shadowTop != null) {
            int fw = shadowTop.getWidth() / 4, fr = (int) ((s / 120) % 4);
            c.drawBitmap(shadowTop, new Rect(fr * fw, 0, fr * fw + fw, shadowTop.getHeight()), new RectF(sx - hs / 2, sy - hs / 2, sx + hs / 2, sy + hs / 2), px);
        }
        // disparos de la Sombra: bolas electricas moradas
        float rb = H * 0.011f, rf = H * 0.017f;
        for (int i = 0; i < nNb; i++) {
            p.setShader(new RadialGradient(nbx[i], nby[i], rb * 2.6f, 0x888A2BE2, 0x008A2BE2, Shader.TileMode.CLAMP));
            c.drawCircle(nbx[i], nby[i], rb * 2.6f, p); p.setShader(null);
            frame(c, chBolaM, 2, (int) ((s / 80 + i) % 2), nbx[i], nby[i], rb * 4.2f, false, 255);
        }
        // cañonazos de Omegamon: bolas naranjas
        for (int i = 0; i < nFb; i++) {
            p.setShader(new RadialGradient(fbx[i], fby[i], rf * 2.2f, 0x88FF8A1E, 0x00FF8A1E, Shader.TileMode.CLAMP));
            c.drawCircle(fbx[i], fby[i], rf * 2.2f, p); p.setShader(null);
            frame(c, cargaBolaO, 4, (int) ((s / 60 + i) % 4), fbx[i], fby[i], rf * 3.0f, false, 255);
        }
        // explosiones de los choques
        int ke = 0;
        for (int i = 0; i < nEx; i++) {
            long e = s - exT[i];
            if (e < 0) { exX[ke] = exX[i]; exY[ke] = exY[i]; exS[ke] = exS[i]; exT[ke] = exT[i]; exP[ke] = exP[i]; ke++; continue; }
            if (e > 420) continue;
            frame(c, chOnda, 4, (int) Math.min(3, e / 100), exX[i], exY[i], exS[i] * 1.3f, false, (int) (220 * (1 - e / 420f)));
            frame(c, exP[i] ? chispaM : chispaA, 6, (int) Math.min(5, e / 70), exX[i], exY[i], exS[i], false, 255);
            exX[ke] = exX[i]; exY[ke] = exY[i]; exS[ke] = exS[i]; exT[ke] = exT[i]; exP[ke] = exP[i]; ke++;
        }
        nEx = ke;
        // chispas
        for (int i = 0; i < nSp; i++) {
            float z = Math.max(1.5f * d, 3.5f * d * spl[i]);
            p.setColor((spc[i] & 0xFFFFFF) | ((int) (255 * Math.min(1, spl[i] * 1.5f)) << 24));
            c.drawRect(spx[i] - z / 2, spy[i] - z / 2, spx[i] + z / 2, spy[i] + z / 2, p);
        }
        // final: cargan un disparo enorme cada uno y chocan en el centro
        if (bigOn && s < S_CLASH + 100) {
            float ch = ease((s - S_CHARGE) / 800f), mv = ease((s - S_LAUNCH) / (float) (S_CLASH - S_LAUNCH));
            float midY = H * 0.48f;
            float rS = H * (0.02f + 0.07f * ch), rO = H * (0.02f + 0.07f * ch);
            float mxO = muzzleX(ox, ho), myO = muzzleY(oy, ho);
            float pxO = lerp(mxO, W / 2f, mv);
            float pyS = lerp(sy + hs * 0.38f + rS * 0.5f, midY - H * 0.03f, mv), pyO = lerp(myO - rO * 0.6f, midY + H * 0.03f, mv);
            p.setShader(new RadialGradient(W / 2f, pyS, rS * 2.2f, 0xAA8A2BE2, 0x008A2BE2, Shader.TileMode.CLAMP));
            c.drawCircle(W / 2f, pyS, rS * 2.2f, p); p.setShader(null);
            frame(c, bolaS, 2, (int) ((s / 90) % 2), W / 2f, pyS, rS * 4.4f, false, 255);
            p.setShader(new RadialGradient(pxO, pyO, rO * 2.2f, 0xAAFF8A1E, 0x00FF8A1E, Shader.TileMode.CLAMP));
            c.drawCircle(pxO, pyO, rO * 2.2f, p); p.setShader(null);
            frame(c, cargaBolaO, 4, (int) ((s / 60) % 4), pxO, pyO, rO * 3.2f, false, 255);
            if (s < S_LAUNCH) for (int i = 0; i < 6; i++) {             // chispas de carga que entran en el cañon
                double an = i * Math.PI / 3 + s / 300.0; float r1 = rO * (2.6f - ((s / 6 + i * 20) % 100) / 60f);
                frame(c, cargaChispaO, 4, (i + (int) (s / 80)) % 4, pxO + (float) Math.cos(an) * r1, pyO + (float) Math.sin(an) * r1, rO * 0.7f, false, 220);
            }
            if (s < S_LAUNCH && (s / 60) % 2 == 0) spark(W / 2f, pyS, 0xFFD08CFF, 1, 0.12f * H / 1000f);
        }
        if (s >= S_CLASH) {                                            // choque: onda, destello y a blanco
            float k = clashK;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((10 - 8 * k) * d);
            p.setColor(((int) (230 * (1 - k)) << 24) | 0xFFFFFF);
            c.drawCircle(W / 2f, H * 0.48f, H * (0.05f + 0.9f * k), p);
            p.setColor(((int) (200 * (1 - k)) << 24) | 0xD08CFF);
            c.drawCircle(W / 2f, H * 0.48f, H * (0.03f + 0.6f * k), p);
            p.setStyle(Paint.Style.FILL);
        }
        c.restore();
        drawShooterHud(c, W, H, s);
        float in = 1 - ease(s / 350f), out = ease((s - (SHOOT - 520)) / 420f);
        if (in > 0) { p.setColor(((int) (255 * in)) << 24); c.drawRect(0, 0, W, H, p); }
        if (s >= S_CLASH) { p.setColor(((int) (255 * Math.max(decay(s, S_CLASH, 300, 1), out))) << 24 | 0xFFFFFF); c.drawRect(0, 0, W, H, p); }
    }


    /** Cielo nocturno visto desde la Tierra: una estrella blanca y otra morada y negra chocan una y otra vez. */
    private void drawEarthSky(Canvas c, int W, int H, long T) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, 0, 0, H, 0xFF050A1E, 0xFF1A2A4A, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p); p.setShader(null);
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        Random r = new Random(4);
        for (int i = 0; i < 120; i++) {
            float x = r.nextFloat() * W, y = r.nextFloat() * H * 0.75f;
            p.setColor(((int) (80 + 150 * Math.abs(Math.sin(T / 600.0 + i))) << 24) | 0xE6EEFF);
            c.drawRect(x, y, x + 2 * d, y + 2 * d, p);
        }
        // colinas y luces de la ciudad
        p.setColor(0xFF060812);
        Path hills = new Path(); hills.moveTo(0, H);
        for (int i = 0; i <= 20; i++) hills.lineTo(W * i / 20f, H * (0.80f + 0.03f * (float) Math.sin(i * 1.3) + 0.015f * (float) Math.sin(i * 3.7)));
        hills.lineTo(W, H); hills.close(); c.drawPath(hills, p);
        for (int i = 0; i < 40; i++) {
            float x = r.nextFloat() * W, y = H * (0.86f + r.nextFloat() * 0.06f);
            p.setColor((i % 3 == 0 ? 0xCCFFD27A : 0x99FFF0C0)); c.drawRect(x, y, x + 2 * d, y + 2 * d, p);
        }
        float[] w = key(FW, T, W, H), dk = key(FD, T, W, H), w2 = key(FW, T - 70, W, H), d2 = key(FD, T - 70, W, H);
        comet(c, w2[0] - (w[0] - w2[0]) * 4, w2[1] - (w[1] - w2[1]) * 4, w[0], w[1], 0xFFFFFFFF, 0xFFBFE4FF, T);
        blackStar(c, d2[0] - (dk[0] - d2[0]) * 4, d2[1] - (dk[1] - d2[1]) * 4, dk[0], dk[1], 0.6f, T);
        for (int i = 0; i < F_CLASH.length; i++) {
            long e = T - F_CLASH[i];
            if (e >= 0 && e < 500) {
                float[] at = key(FW, F_CLASH[i], W, H);
                impact(c, at[0], at[1], e, W * (i == F_CLASH.length - 1 ? 0.5f : 0.25f), i % 2 == 0 ? 0xFFFFFFFF : 0xFFD9A6FF);
                if (star != null && e < 350) frame(c, star, 5, (int) Math.min(4, e / 70), at[0], at[1], W * (i == F_CLASH.length - 1 ? 0.6f : 0.32f), false, (int) (255 * (1 - e / 350f)));
                if (e < 200) for (int k = 0; k < 3; k++) lightning(c, at[0], at[1], at[0] + (rnd.nextFloat() - 0.5f) * W * 0.5f, at[1] + (rnd.nextFloat() - 0.5f) * H * 0.3f, 0xFFE8D0FF);
            }
        }
    }

    private void comet(Canvas c, float x0, float y0, float hx, float hy, int core, int glow, long T) {
        float dx = hx - x0, dy = hy - y0, l = (float) Math.hypot(dx, dy);
        if (l < 1) { x0 = hx - 1; y0 = hy; l = 1; dx = 1; dy = 0; }
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(x0, y0, hx, hy, glow & 0x00FFFFFF, (0xCC << 24) | (glow & 0xFFFFFF), Shader.TileMode.CLAMP));
        p.setStrokeWidth(9 * d); c.drawLine(x0, y0, hx, hy, p);
        p.setShader(new LinearGradient(x0, y0, hx, hy, 0x00FFFFFF, core, Shader.TileMode.CLAMP));
        p.setStrokeWidth(3.5f * d); c.drawLine(x0, y0, hx, hy, p);
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        twinkle(c, hx, hy, 12 * d * (0.85f + 0.15f * (float) Math.sin(T / 50.0)), core);
    }

    /** Omegamon alza el brazo naranja; su espada crece tres veces ("chiiin") mientras la camara se aleja; espadazo. */
    private void drawSword(Canvas c, int W, int H, long T) {
        float ax = W * 0.28f, ay = H * 0.76f;                                  // Omegamon a la izquierda
        int step = T < F_STEP ? -1 : (int) Math.min(2, (T - F_STEP) / F_STEP_LEN);
        float[] zs = {1f, 0.58f, 0.30f}, ls = {0.6f, 1.5f, W > H ? 2.4f : 3.3f};          // la camara se aleja mas; espada no tan alta
        float z = 1, L = 0;
        if (step >= 0) {
            long se = T - (F_STEP + step * F_STEP_LEN);
            float k = ease(se / 320f);
            z = step == 0 ? 1 : lerp(zs[step - 1], zs[step], k);
            L = lerp(step == 0 ? 0 : ls[step - 1], ls[step], ease(se / 160f));
        }
        if (T >= F_STEP + 3 * F_STEP_LEN) z = zs[2];
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        spaceBg(c, W, H, T + 20000);
        c.save();
        c.scale(z, z, ax, ay);
        float h = H * 0.30f * kl;
        aura(c, ax, ay, h, 0xFFFFF2B0, 0xFFFFFFFF, T, 1.2f + (step + 1) * 0.25f);
        // Omegamon con el brazo naranja alzado (sprite) y la hoja naranja que crece desde su mano
        float hx, hy;
        if (espBody != null && T >= F_SWORD + 500) {
            int idleH = omega != null && omega.meta.optJSONObject("idle") != null ? omega.meta.optJSONObject("idle").optInt("h", 60) : 60;
            float sc = h / idleH, bw = espBody.getWidth() * sc, bh = espBody.getHeight() * sc;
            float left = ax - bw * 0.5f, top = ay - bh;
            c.drawBitmap(espBody, null, new RectF(left, top, left + bw, ay), px);
            hx = left + 44 * sc; hy = top + sc; pxu = sc;
        } else {
            pxu = h / 60f;
            omegaAt(c, "idle", 0, ax, ay, h, true);
            hx = ax - h * 0.20f; hy = ay - h * 0.60f;
        }
        float angle = 0;                                                     // grados (0 = hacia arriba)
        if (T >= F_SLASH) angle = 125 * ease((T - F_SLASH) / 180f);
        float flare = 0;                                                    // en cada paso la hoja se ensancha y vuelve
        if (step >= 0 && T < F_SLASH) {
            long se = T - (F_STEP + step * F_STEP_LEN);
            flare = se < 140 ? ease(se / 140f) : Math.max(0, 1 - (se - 140) / 620f);
            flare = flare * flare * (2.2f + step * 0.8f);
        }
        if (T >= F_SLASH) flare = Math.max(0, 1.6f - (T - F_SLASH) / 250f);
        if (L > 0) bladeSprite(c, hx, hy, h * L, angle, T, flare);
        else if (T >= F_SWORD + 500) twinkle(c, hx, hy, h * 0.15f * (0.6f + 0.4f * (float) Math.sin(T / 60.0)), 0xFFFFC060);
        if (T >= F_SLASH && T < F_SLASH + 350) {                              // estela blanca del espadazo
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
            float k = 1 - (T - F_SLASH) / 350f;
            p.setStrokeWidth(h * 0.5f * k + 1); p.setColor(((int) (200 * k) << 24) | 0xFFFFFF);
            c.drawArc(new RectF(hx - h * L, hy - h * L, hx + h * L, hy + h * L), -90, angle, false, p);
            p.setStyle(Paint.Style.FILL);
        }
        // la Sombra se lanza desde la derecha y recibe el golpe
        if (T >= F_DASH) {
            float k = Math.min(1, (T - F_DASH) / (float) (F_SLASH + 60 - F_DASH));
            float tx = hx + h * 0.55f, ty = hy - h * L * 0.40f;             // llega a la hoja (a la vista)
            float sx = lerp(ax + W * 2.4f, tx, k * k), sy = lerp(ay + H * 1.0f, ty, k * k);   // viene de abajo a la derecha
            float sh = h * 0.9f;
            if (T < F_SLASH + 60) {
                blackStar(c, sx + W * 0.6f, sy + H * 0.4f, sx, sy - sh * 0.5f, 2.2f, T);   // la cola queda abajo a la derecha
                aura(c, sx, sy, sh, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.5f);
                ShadowFx.draw(c, sx, sy, sh, T, 255, 0, false);
            } else {                                                          // sale despedida hacia abajo (a la Tierra)
                float f = (T - F_SLASH - 60) / 500f;
                float fx = tx + W * 0.4f * f, fy = ty + H * 2.5f * f * f;
                trail(c, tx, ty - sh * 0.5f, fx, fy - sh * 0.5f, sh * 0.4f, 0xFFB04CFF);
                ShadowFx.draw(c, fx, fy, sh, T, 255, 0, f < 0.1f);
                impact(c, tx, ty - sh * 0.5f, T - F_SLASH - 60, W * 0.6f, 0xFFFFFFFF);
            }
        }
        c.restore();
    }

    /**
     * Antes del espadazo (2,5 s): arriba, quieta, la estrella blanca (Omegamon); desde abajo sube despacio la estrella
     * negra y morada con su cola y particulas negras detras. Luego se vuelve al plano de Omegamon esperandola.
     */
    private void drawRise(Canvas c, int W, int H, long T) {
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        spaceBg(c, W, H, T + 30000);
        float k = Math.min(1, (T - F_RISE) / (float) (F_DASH - F_RISE));
        float wx = W * 0.5f, wy = H * 0.26f;
        float pul = 0.85f + 0.15f * (float) Math.sin(T / 120.0);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(wx, wy, W * 0.15f * pul, 0x99FFF2C0, 0x00FFC060, Shader.TileMode.CLAMP));
        c.drawCircle(wx, wy, W * 0.15f * pul, p); p.setShader(null);
        twinkle(c, wx, wy, 26 * d * pul, 0xFFFFFFFF);
        twinkle(c, wx, wy, 11 * d, 0xFFFFC060);
        // la negra sube despacio (y frena un poco al final)
        float e = 1 - (float) Math.pow(1 - k, 1.4);
        float sx = W * 0.5f + (float) Math.sin(T / 700.0) * W * 0.02f, sy = lerp(H * 1.05f, H * 0.55f, e);
        Random pr = new Random(21);                                         // particulas negras que quedan detras
        float u = Math.max(2, Math.round(2 * d));
        for (int i = 0; i < 30; i++) {
            float life = 1400 + pr.nextFloat() * 1200, ph = ((T + pr.nextFloat() * life) % life) / life;
            float qx = Math.round((sx + (pr.nextFloat() - 0.5f) * W * 0.04f + (pr.nextFloat() - 0.5f) * W * 0.05f * ph) / u) * u;
            float qy = Math.round((sy + ph * H * (0.10f + pr.nextFloat() * 0.14f)) / u) * u;
            float sz = (1 + pr.nextInt(2)) * u;
            p.setColor(((int) (170 * (1 - ph)) << 24) | 0x9B3BFF); c.drawRect(qx - u, qy - u, qx + sz + u, qy + sz + u, p);
            p.setColor(((int) (255 * (1 - ph * 0.5f)) << 24) | 0x05010A); c.drawRect(qx, qy, qx + sz, qy + sz, p);
        }
        blackStar(c, sx, sy + H * 0.22f, sx, sy, 1.1f, T);
    }

    /** Estrella de cuatro puntas en pixel art (escalonada): centro y puntas del color fill, borde del color edge. */
    private void pixelStar(Canvas c, float x, float y, float r, float u, int fill, int edge) {
        int n = Math.max(3, Math.round(r / u));
        x = Math.round(x / u) * u; y = Math.round(y / u) * u;
        p.setStyle(Paint.Style.FILL);
        for (int pass = 0; pass < 2; pass++) {
            p.setColor(pass == 0 ? edge : fill);
            float g = pass == 0 ? u : 0;
            for (int i = 0; i < n; i++) {                                   // cada fila: mas estrecha hacia la punta
                float half = Math.max(u * 0.5f, (n - i) * u / 3f), len = i * u;
                c.drawRect(x - half - g, y - len - u - g, x + half + g, y - len + g, p);     // arriba
                c.drawRect(x - half - g, y + len - g, x + half + g, y + len + u + g, p);     // abajo
                c.drawRect(x - len - u - g, y - half - g, x - len + g, y + half + g, p);     // izquierda
                c.drawRect(x + len - g, y - half - g, x + len + u + g, y + half + g, p);     // derecha
            }
            float core = n * u / 2.4f;
            c.drawRect(x - core - g, y - core - g, x + core + g, y + core + g, p);
        }
    }

    /**
     * La hoja en pixel art: pixeles blancos, siempre igual de estrecha (no sobresale del puño), con borde y halo naranja
     * de neon que palpita; al crecer solo se alarga. angle en grados desde la vertical.
     */
    private void bladeSprite(Canvas c, float x, float y, float len, float angle, long T, float flare) {
        float u = pxu;                                                     // un pixel del sprite
        float half = 1.5f * u;                                             // 3 pixeles de ancho (el puño mide unos 8)
        if (flare > 0.05f) {                                               // llama: se ensancha (en pixeles enteros) y se encoge
            float fw = Math.round(flare * 3) * u, fl = len + Math.round(flare * 6) * u;
            c.save(); c.rotate(angle, x, y);
            Random fr = new Random(T / 60);
            p.setStyle(Paint.Style.FILL);
            for (int k = 0; k < 3; k++) {
                float ww = half + fw * (1 - k * 0.3f) + u, top = y - fl * (1 - k * 0.04f);
                p.setColor(k == 0 ? 0x66FF6A10 : k == 1 ? 0x99FF9A2A : 0xCCFFD27A);
                Path fp = new Path();
                fp.moveTo(x - ww, y);
                int seg = 8;
                for (int i = 1; i <= seg; i++) {                            // borde izquierdo con lenguas
                    float f = i / (float) seg, wob = (fr.nextFloat() - 0.3f) * fw * 0.5f;
                    fp.lineTo(x - ww * (1 - f * 0.85f) - wob, y - (y - top) * f);
                }
                fp.lineTo(x, top - fw * 0.8f);
                for (int i = seg; i >= 1; i--) {
                    float f = i / (float) seg, wob = (fr.nextFloat() - 0.3f) * fw * 0.5f;
                    fp.lineTo(x + ww * (1 - f * 0.85f) + wob, y - (y - top) * f);
                }
                fp.lineTo(x + ww, y); fp.close();
                c.drawPath(fp, p);
            }
            c.restore();
            half += Math.round(flare) * u;
        }
        len = Math.round(len / u) * u;
        c.save();
        c.rotate(angle, x, y);
        float pulse = 0.75f + 0.25f * (float) Math.sin(T / 80.0);
        p.setStyle(Paint.Style.FILL);
        for (int k = 5; k >= 1; k--) {                                     // halo de neon
            float g = k * u * 1.1f;
            p.setColor(((int) ((22 + 10 * (6 - k)) * pulse) << 24) | 0xFF8A1E);
            c.drawRoundRect(new RectF(x - half - g, y - len - g, x + half + g, y + g * 0.4f), g + half, g + half, p);
        }
        // borde naranja (1 pixel a cada lado y en la punta escalonada)
        p.setColor(0xFFFF9A2A);
        c.drawRect(x - half - u, y - len + 2 * u, x + half + u, y, p);
        c.drawRect(x - half, y - len + u, x + half, y - len + 2 * u, p);
        c.drawRect(x - u * 0.5f, y - len, x + u * 0.5f, y - len + u, p);
        // hoja blanca (con la punta en escalera)
        p.setColor(0xFFFFFFFF);
        c.drawRect(x - half, y - len + 2 * u, x + half, y, p);
        c.drawRect(x - u * 0.5f, y - len + u, x + u * 0.5f, y - len + 2 * u, p);
        p.setColor(0xFFFFF1D6);                                            // un pixel mas calido en el centro
        c.drawRect(x - u * 0.5f, y - len + 2 * u, x + u * 0.5f, y, p);
        float sh = (T % 700) / 700f;                                       // destello que recorre la hoja
        float sy = y - (len - 3 * u) * sh;
        p.setColor(0xCCFFC060);
        c.drawRect(x - half - u, sy - 2 * u, x + half + u, sy, p);
        c.restore();
    }

    /** Espada de luz que sale del brazo: hoja larga con brillo; angle en grados desde la vertical (hacia la derecha). */
    private void sword(Canvas c, float x, float y, float len, float w, float angle, long T) {
        c.save();
        c.rotate(angle, x, y);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(x - w * 2, 0, x + w * 2, 0, 0x0088CCFF, 0x0088CCFF, Shader.TileMode.CLAMP));
        p.setShader(new RadialGradient(x, y - len * 0.5f, len * 0.6f, 0x5588CCFF, 0x0088CCFF, Shader.TileMode.CLAMP));
        c.drawOval(new RectF(x - w * 2.2f, y - len * 1.05f, x + w * 2.2f, y + w), p);
        p.setShader(null);
        Path blade = new Path();
        blade.moveTo(x - w / 2, y); blade.lineTo(x - w / 2, y - len * 0.9f); blade.lineTo(x, y - len); blade.lineTo(x + w / 2, y - len * 0.9f); blade.lineTo(x + w / 2, y); blade.close();
        p.setColor(0xFFCFE4F2); c.drawPath(blade, p);
        Path core = new Path();
        core.moveTo(x - w * 0.12f, y); core.lineTo(x - w * 0.12f, y - len * 0.92f); core.lineTo(x, y - len * 0.97f); core.lineTo(x + w * 0.12f, y - len * 0.92f); core.lineTo(x + w * 0.12f, y); core.close();
        p.setColor(0xFFFFFFFF); c.drawPath(core, p);
        p.setColor(0xFFF0A030); c.drawRect(x - w * 1.1f, y - w * 0.25f, x + w * 1.1f, y + w * 0.25f, p);     // guarda dorada
        float sh = (T % 900) / 900f;                                          // brillo que recorre la hoja
        p.setColor(0xAAFFFFFF); c.drawRect(x - w / 2, y - len * sh - w, x + w / 2, y - len * sh, p);
        c.restore();
    }

    /** Cae a la Tierra desde la estratosfera: cada vez mas envuelta en fuego, como un meteoro; habla mientras cae. */
    /** Omegamon de espaldas, flotando en el espacio, ve caer a la Sombra hacia la Tierra. Respira cansado:
     *  al subir los hombros se le hincha el pecho y al bajarlos se desinfla. "Tengo un muy mal presentimiento...". */
    private void drawWatch(Canvas c, int W, int H, long w) {
        camX = W / 2f; camY = H / 2f; camZ = 1; camVX = 0;
        boolean land = W > H;
        spaceBg(c, W, H, w + 40000);
        float z = 1 + 0.08f * ease(w / (float) WATCH);                    // la camara se acerca despacio
        float ex = W * (land ? 0.66f : 0.6f), ey = H * 0.36f, ew = Math.min(W, H) * (land ? 0.34f : 0.46f);
        c.save(); c.scale(z, z, ex, ey);
        drawEarthFar(c, ex, ey, ew);
        // la Sombra cayendo hacia la Tierra: una bola de fuego con estela que se hace pequeña
        float gx = ex - ew * 0.12f, gy = ey + ew * 0.08f;
        float fk = Math.min(1, w / 2600f);
        if (fk < 1) {
            float kk = ease(fk);
            float sx0 = W * (land ? 0.42f : 0.3f), sy0 = H * 0.12f;
            float fx = lerp(sx0, gx, kk), fy = lerp(sy0, gy, kk), fr = lerp(H * 0.03f, H * 0.006f, kk);
            trail(c, lerp(sx0, gx, Math.max(0, kk - 0.25f)), lerp(sy0, gy, Math.max(0, kk - 0.25f)), fx, fy, fr * 1.6f, 0xFFFF7A1E);
            p.setShader(new RadialGradient(fx, fy, fr * 3, 0xCCFF9A2A, 0x00FF5A00, Shader.TileMode.CLAMP));
            c.drawCircle(fx, fy, fr * 3, p); p.setShader(null);
            p.setColor(0xFF1A0E22); c.drawCircle(fx, fy, fr, p);
        } else {                                                           // ha llegado: brillo naranja que palpita
            float gl = 0.5f + 0.5f * (float) Math.sin(w / 180.0), ap = Math.min(1, (w - 2600) / 300f);
            p.setShader(new RadialGradient(gx, gy, ew * 0.1f, ((int) ((120 + 100 * gl) * ap) << 24) | 0xFF6A1A, 0x00FF6A1A, Shader.TileMode.CLAMP));
            c.drawCircle(gx, gy, ew * 0.1f, p); p.setShader(null);
            if (w < 2900) { p.setColor(((int) (200 * (1 - (w - 2600) / 300f))) << 24 | 0xFFFFFF); c.drawCircle(gx, gy, ew * 0.06f, p); }
        }
        c.restore();
        // Omegamon de espaldas flotando (sin suelo), respirando cansado
        float oh = H * (land ? 0.74f : 0.5f), ox = W * (land ? 0.28f : 0.34f);
        float drift = (float) Math.sin(w / 1300.0) * H * 0.012f;
        float oy = H * 1.02f + drift;                                      // los pies se salen por abajo: esta flotando
        if (omegaBack != null) {
            int fw = omegaBack.getWidth() / 8, fh = omegaBack.getHeight();
            double ph = w / 1150.0 * Math.PI * 2;                          // una respiracion cada 1,15 s (cansado)
            float br = (float) Math.sin(ph);                               // >0 inhala (hombros arriba), <0 exhala
            float up = Math.max(0, br), dn = Math.max(0, -br);
            int fr = br > 0.15f ? 5 : 6;
            float ow = oh * fw / fh;
            float chest = 1 + 0.045f * up - 0.02f * dn;                    // el pecho se hincha y se desinfla
            float lift = (0.035f * up - 0.02f * dn) * oh;                  // los hombros suben y bajan
            float pivot = oy - oh * 0.55f;                                 // cintura
            c.save();
            c.translate(0, -lift * 0.35f);
            c.scale(chest, 1 + 0.012f * up, ox, pivot);
            // parte de arriba un poco mas: los hombros suben mas que la cintura
            c.drawBitmap(omegaBack, new Rect(fr * fw, 0, fr * fw + fw, fh), new RectF(ox - ow / 2, oy - oh - lift * 0.65f, ox + ow / 2, oy), px);
            c.restore();
            // vaho al soltar el aire
            for (int k = 0; k < 3; k++) {
                double pk = ((ph / (Math.PI * 2)) % 1 + 1) % 1;            // momento dentro de la respiracion
                float q = (float) ((pk - 0.55 - k * 0.08) / 0.4);
                if (q < 0 || q > 1) continue;
                float bx = ox + ow * (0.1f + 0.3f * q) * (k % 2 == 0 ? 1 : -0.5f), by = oy - oh * (0.96f + 0.14f * q) - lift;
                int a = (int) (170 * (1 - q)); float u = Math.max(2, oh / 70);
                p.setColor((a << 24) | 0xE8F0FF);
                c.drawRect(bx - u, by - u, bx + u, by + u, p);
                c.drawRect(bx + u * 0.5f, by - u * 2.2f, bx + u * 2.5f, by - u * 0.4f, p);
                c.drawRect(bx - u * 2.6f, by - u * 1.6f, bx - u * 0.8f, by + u * 0.2f, p);
            }
        }
        // lo que dice, en una caja pixel que se va escribiendo (cuando la Sombra ya ha caido)
        String line = "Tengo un muy mal presentimiento...";
        long t0 = 2900;
        int nch = (int) Math.max(0, Math.min(line.length(), (w - t0 - 200) / 50));
        if (w > t0) {
            float u = Math.max(2, Math.round(2 * d)), bl = land ? W * 0.48f : W * 0.06f, brr = land ? W * 0.95f : W * 0.94f;
            float bt = H * (land ? 0.70f : 0.74f), bb = bt + 52 * d;
            float a = Math.min(1, (w - t0) / 250f);
            pixelFrame(c, new RectF(bl, bt, brr, bb), u, ((int) (225 * a) << 24) | 0x0B1220, ((int) (255 * a) << 24) | 0x000000);
            t.setTextAlign(Paint.Align.LEFT); t.setTextSize(11 * d); t.setStyle(Paint.Style.FILL);
            t.setColor(((int) (255 * a) << 24) | 0xFFD27A);
            c.drawText("Omegamon", bl + 10 * d, bt + 16 * d, t);
            t.setTextSize(14 * d); t.setColor(((int) (255 * a) << 24) | 0xFFFFFF);
            c.drawText(line.substring(0, nch), bl + 10 * d, bt + 38 * d, t);
            t.setTextAlign(Paint.Align.CENTER);
        }
        float in = 1 - ease(w / 500f), out = ease((w - (WATCH - 600)) / 550f);
        float fa = Math.max(in, out);
        if (fa > 0) { p.setColor(((int) (255 * fa)) << 24); c.drawRect(0, 0, W, H, p); }
    }

    private void drawFall(Canvas c, int W, int H, long T) {
        float k = Math.min(1, (T - F_FALL) / (float) (F_END - 700 - F_FALL));
        p.setStyle(Paint.Style.FILL);
        c.drawColor(0xFF000000);
        // la Tierra abajo (pixel art), cada vez mas cerca: se amplia desde abajo
        if (earth != null) {
            float z = lerp(1f, 1.9f, ease(k));
            float asp = earth.getWidth() / (float) earth.getHeight();
            float eh = Math.max(H * 0.56f, W * 1.02f / asp) * z, ew = eh * asp;      // siempre de lado a lado
            c.drawBitmap(earth, null, new RectF(W / 2f - ew / 2, H - eh, W / 2f + ew / 2, H), px);
        } else {
            p.setStyle(Paint.Style.FILL);
            float R = W * lerp(1.6f, 3.4f, ease(k)), ecx = W * 0.5f, ecy = H + R * lerp(0.78f, 0.62f, ease(k));
            p.setShader(new RadialGradient(ecx, ecy - R * 0.3f, R, 0xFF2E7FD0, 0xFF0B2A60, Shader.TileMode.CLAMP));
            c.drawCircle(ecx, ecy, R, p); p.setShader(null);
        }
        // aire que pasa hacia arriba
        Random rr = new Random(T / 40);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 30; i++) {
            float x = rr.nextFloat() * W, y = rr.nextFloat() * H, len = H * (0.05f + 0.15f * k);
            p.setStrokeWidth((1 + rr.nextFloat() * 2) * d); p.setColor(((int) (60 + 120 * k) << 24) | 0xFFFFFF);
            c.drawLine(x, y, x, y - len, p);
        }
        p.setStyle(Paint.Style.FILL);
        // la Sombra como meteoro
        float sx = W * 0.5f + (float) Math.sin(T / 400.0) * W * 0.02f, sy = H * 0.42f, sh = H * 0.15f * kl;
        float heat = (float) Math.pow(Math.min(1, k * 1.15f), 1.7);     // al principio sin fuego; prende al coger velocidad
        if (heat > 0.06f) {                                               // cola de fuego hacia arriba
            float tw = sh * (0.2f + 0.9f * heat);
            Path tail = new Path();
            tail.moveTo(sx - tw / 2, sy - sh * 0.5f); tail.lineTo(sx, sy - sh * 0.5f - H * (0.25f + 0.6f * heat)); tail.lineTo(sx + tw / 2, sy - sh * 0.5f); tail.close();
            p.setShader(new LinearGradient(sx, sy - sh * 0.5f, sx, sy - sh * 0.5f - H * (0.25f + 0.6f * heat), (int) (230 * heat) << 24 | 0xFF7A1E, 0x00FF3A00, Shader.TileMode.CLAMP));
            c.drawPath(tail, p); p.setShader(null);
        }
        // ya no tiene forma: es una bola negra con descargas moradas, envuelta en llamas rojas que suben
        float bcy = sy - sh * 0.45f, br = sh * 0.22f;
        if (heat > 0.04f) aura(c, sx, bcy + br * 1.1f, br * (1.6f + 2.2f * heat), 0xFFFF4A10, 0xFFFFE070, T, 2.0f * heat);
        if (bolaS != null) frame(c, bolaS, 2, (int) ((T / 90) % 2), sx, bcy, br * 4.4f, false, 255);
        else { p.setStyle(Paint.Style.FILL); p.setColor(0xFF0A0410); c.drawCircle(sx, bcy, br, p); }
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(sx, bcy, br * (1.6f + 2.4f * heat), (int) (90 * heat) << 24 | 0xFF8030, 0x00FF4000, Shader.TileMode.CLAMP));
        c.drawCircle(sx, bcy, br * (1.6f + 2.4f * heat), p); p.setShader(null);
        for (int i = 0; i < (int) (20 * heat); i++) {                     // chispas
            float ex = sx + (rr.nextFloat() - 0.5f) * sh * 1.6f, ey = sy - rr.nextFloat() * H * 0.4f * heat;
            p.setColor(0xFFFFB040); c.drawCircle(ex, ey, (1 + rr.nextFloat() * 2) * d, p);
        }
        // lo que dice mientras cae (morado, escribiendose)
        String line = "Al... guien... me... mi... ra...";
        long te = T - (F_FALL + 1500);
        if (te > 0) {
            int n = (int) Math.min(line.length(), te * 9 / 1000);
            t.setTextSize(22 * d); t.setColor(0xFFD2A6FF); t.setTextAlign(Paint.Align.CENTER);
            p.setColor(0x99000000); c.drawRoundRect(new RectF(W * 0.06f, H * 0.76f, W * 0.94f, H * 0.84f), 14 * d, 14 * d, p);
            c.drawText(line.substring(0, n), W / 2f, H * 0.81f, t);
        }
        if (T > F_END - 700) {                                            // fundido a negro
            p.setColor(((int) (255 * Math.min(1, (T - (F_END - 700)) / 600f)) << 24)); c.drawRect(0, 0, W, H, p);
        }
    }

    private static int lerpCol(int a, int b, float f) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * f) << 16) | ((int) (ag + (bg - ag) * f) << 8) | (int) (ab + (bb - ab) * f);
    }

    // ------------------------------------------------------------------ 6: "¡AGUANTA!" con la camara acercandose cada 4 s
    private void drawHold(Canvas c, int W, int H, long T, float dt, long now) {
        long se = T - stageT[stage];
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
            spark(c, ix, iy, W * 0.06f, W * 0.09f, T);
            if (now - lastTap < 160) impact(c, ix, iy, now - lastTap, W * 0.06f, 0xFFFFFFFF);
            c.restore();
        } else {
            // en la superficie: de lejos (paso 2) y algo mas cerca (paso 3)
            float z = stage == 2 ? 1 : lerp(1, 1.7f, ease(se / 600f));
            float gy = H * 0.70f, cx = W * 0.5f;
            c.save();
            c.scale(z, z, cx, gy - H * 0.06f);
            drawSurface(c, W, H, T);
            float h = H * 0.11f * kl, push = (meter - 0.35f) * W * 0.06f;
            float cxm = cx + push, ox = cxm - h * 0.40f, sx = cxm + h * 0.36f;
            float pump = 1.4f + 0.5f * meter + decay(now, lastTap, 160, 0.4f);
            aura(c, ox, gy, h, 0xFFFFF2B0, 0xFFFFFFFF, T, pump);
            aura(c, sx, gy, h, 0xFF8A2BE2, 0xFFE0B0FF, T + 500, 1.6f + 0.2f * (float) Math.sin(T / 300.0));
            surfaceCracks(c, cxm, gy, W, T);
            omegaAt(c, "sword", 2 + (int) ((T / 90) % 2), ox, gy, h, true);
            ShadowFx.draw(c, sx, gy, h, T, 255, 0, now - lastTap < 60);
            float bx = cxm - h * 0.02f, by = gy - h * 0.55f;
            ball(c, bx, by, W * (0.035f + 0.01f * meter), T);
            spark(c, bx, by, W * 0.08f, W * 0.11f, T);
            if (rnd.nextFloat() < 0.4f) addDebris(bx + (rnd.nextFloat() - 0.5f) * W * 0.45f, gy, T, W, false);
            debris(c, T, dt, gy);
            if (now - lastTap < 200) impact(c, bx, by, now - lastTap, W * 0.06f, 0xFFFFFFFF);
            c.restore();
        }
        drawButton(c, W, H, T, now);
    }

    /** "¡RESISTE!": boton pixel art pequeño, abajo en el centro, con letras bien remarcadas (sin barra). */
    private void drawButton(Canvas c, int W, int H, long T, long now) {
        if (finishAt >= 0) { rButton.setEmpty(); return; }
        float k = ease((T - T_HOLD) / 300f);
        boolean land = W > H;
        float u = Math.max(2, Math.round(2.5f * d));                          // un "pixel" del boton
        float bw = Math.round(Math.min(W * (land ? 0.2f : 0.44f), 176 * d) / u) * u, bh = Math.round(38 * d / u) * u;
        float bcx = W * 0.5f, bcy = H - H * 0.06f - (land ? 12 : 30) * d - bh / 2;          // encima de la barra de cine
        float press = decay(now, lastTap, 120, 1);                            // al pulsar se hunde un pixel
        float pulse = 1 + 0.04f * (float) Math.sin(T / 110.0);
        rButton.set(bcx - bw / 2, bcy - bh / 2, bcx + bw / 2, bcy + bh / 2);
        c.save();
        c.scale(pulse * k, pulse * k, bcx, bcy);
        RectF r = new RectF(rButton);
        float off = press > 0.3f ? u : 0;
        pixelFrame(c, new RectF(r.left + u, r.top + 2 * u, r.right + u, r.bottom + 2 * u), u, 0xCC000000, 0xCC000000);   // sombra
        r.offset(off, off);
        pixelFrame(c, r, u, 0xFFE0701A, 0xFF2A1004);                        // cuerpo naranja con borde oscuro
        p.setColor(0xFFFFB060);                                               // brillo arriba
        c.drawRect(r.left + 2 * u, r.top + u, r.right - 2 * u, r.top + 2 * u, p);
        p.setColor(0xFFA84A0C);                                               // sombra abajo
        c.drawRect(r.left + 2 * u, r.bottom - 2 * u, r.right - 2 * u, r.bottom - u, p);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(17 * d);
        float ty = r.centerY() + 6 * d;
        t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(4 * d); t.setStrokeJoin(Paint.Join.ROUND); t.setColor(0xFF2A1004);
        c.drawText("¡RESISTE!", r.centerX(), ty, t);
        t.setStyle(Paint.Style.FILL); t.setColor(0xFFFFF4D6);
        c.drawText("¡RESISTE!", r.centerX(), ty, t);
        c.restore();
        float mtop = rButton.top - 4 * d;
        if (now - lastTap < 1500) return;                                    // el aviso solo si llevas un rato sin pulsar
        t.setTextSize(10 * d);
        t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(3 * d); t.setColor(0xDD000000);
        c.drawText("¡Pulsa muchas veces!", bcx, mtop - 5 * d, t);
        t.setStyle(Paint.Style.FILL); t.setColor(0xFFFFFFFF);
        c.drawText("¡Pulsa muchas veces!", bcx, mtop - 5 * d, t);
    }

    // ------------------------------------------------------------------ toques
    @Override public boolean onTouchEvent(MotionEvent e) {
        long ss = shooterNow();
        if (ss >= 0 && ss < S_CHARGE) { shooterTouch(e, ss); return true; }
        if (joyId >= 0) { joyId = -1; joyX = joyY = 0; }
        if (e.getActionMasked() != MotionEvent.ACTION_DOWN && e.getActionMasked() != MotionEvent.ACTION_POINTER_DOWN) return true;
        long now = SystemClock.uptimeMillis();
        long T = start < 0 ? 0 : now - start;
        float x = e.getX(e.getActionIndex()), y = e.getY(e.getActionIndex());
        if (fin) {                                              // en el final, "Saltar" lo termina
            if (rSkip.contains(x, y) && !finished) { finished = true; Sfx.stopLoop(naveId); naveId = 0; done.finished(); }
            else if (!onlyFall && !q2Tap(x, now) && !m2Tap(now)) qteTap(now);  // los dos botones a la vez, pulsar muchas veces, o el "¡GOLPE!"
            return true;
        }
        if (rSkip.contains(x, y) && T < T_HOLD) {
            Sfx.stopLoop(naveId); naveId = 0;
            start = now - T_HOLD + 1; last = T_HOLD - 1;
            Music.aura(getContext(), true);
            return true;
        }
        if (T >= T_HOLD && finishAt < 0) {                      // vale tocar en cualquier sitio, el boton es la guia
            meter = Math.min(1, meter + 0.04f);
            lastTap = now;
            Sfx.mash(getContext(), taps++);
            int ns = Math.min(3, taps / 5);                     // cada 5 toques la camara se acerca un paso
            if (ns > stage) { stage = ns; stageT[ns] = T; Sfx.auraOn(getContext()); Sfx.clash(getContext()); }
            if (meter >= 1) { finishAt = now; Sfx.limitMax(getContext()); Sfx.crystal(getContext()); Fx.large(getContext()); }
        }
        return true;
    }

    /** Tiroteo: dedo en la izquierda = joystick; boton de la derecha = espadazo; "Saltar" sigue funcionando. */
    private void shooterTouch(MotionEvent e, long s) {
        int act = e.getActionMasked(), idx = e.getActionIndex();
        float R = Math.min(getWidth(), getHeight()) * 0.14f;
        float jcx = getWidth() * (getWidth() > getHeight() ? 0.11f : 0.2f), jcy = getHeight() - getHeight() * 0.06f - R * 1.25f;
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) {
            float x = e.getX(idx), y = e.getY(idx);
            if (rSkip.contains(x, y) && !finished) { finished = true; Sfx.stopLoop(naveId); naveId = 0; done.finished(); return; }
            if (rSlash.contains(x, y)) { if (slashNow(s)) Fx.small(getContext()); return; }
            if (joyId < 0 && x < getWidth() * 0.5f) { joyId = e.getPointerId(idx); }
        }
        if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL
                || act == MotionEvent.ACTION_POINTER_UP && e.getPointerId(idx) == joyId) { joyId = -1; joyX = joyY = 0; return; }
        if (joyId >= 0) {
            for (int i = 0; i < e.getPointerCount(); i++) if (e.getPointerId(i) == joyId) {
                float dx = (e.getX(i) - jcx) / R, dy = (e.getY(i) - jcy) / R, l = (float) Math.hypot(dx, dy);
                if (l > 1) { dx /= l; dy /= l; }
                joyX = dx; joyY = dy;
            }
        }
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
        boolean purple = (col & 0xFF) > ((col >> 16) & 0xFF), gold = !purple && ((col >> 8) & 0xFF) > 0xB0;
        boolean fire = !purple && !gold && ((col >> 16) & 0xFF) > 0xD0;
        Bitmap sheet = purple ? auraS : gold ? auraO : fire ? auraF : null;
        if (sheet != null) { auraSprite(c, sheet, purple ? 4 : 3, cx, footY, h, col, T, power); return; }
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

    /** Aura con los fotogramas de la hoja (dorada para Omegamon, morada para la Sombra) sobre un brillo suave. */
    private void auraSprite(Canvas c, Bitmap sheet, int n, float cx, float footY, float h, int col, long T, float power) {
        float pw = Math.min(1, power), big = 0.9f + 0.18f * Math.min(2.2f, power);
        float cy = footY - h * 0.48f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(cx, cy, h * 0.75f * big, ((int) (110 * pw) << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, h * 0.75f * big, p); p.setShader(null);
        int fi = (int) ((T / 85) % n);
        float w = h * (n == 4 ? 1.5f : 1.25f) * big;
        frame(c, sheet, n, (fi + 1) % n, cx, footY + h * 0.10f, w * 1.12f, true, (int) (110 * pw));   // capa de atras, desfasada
        frame(c, sheet, n, fi, cx, footY + h * 0.06f, w, true, (int) (235 * pw));
        if (power > 1.1f && rnd.nextFloat() < 0.35f)
            lightning(c, cx + (rnd.nextFloat() - 0.5f) * h * 0.8f, cy - h * 0.5f, cx + (rnd.nextFloat() - 0.5f) * h * 0.8f, cy + h * 0.3f, n == 4 ? 0xFFE0B0FF : 0xFFFFFFFF);
    }

    /** Impacto de un golpe: destello, la onda de choque y un chispazo (sprites), del color de quien pega. */
    private void impact(Canvas c, float x, float y, long e, float size, int col) {
        if (e < 0 || e > 380) return;
        size *= sF;
        float k = e / 380f;
        p.setStyle(Paint.Style.FILL); p.setShader(null);
        p.setShader(new RadialGradient(x, y, size * 0.45f, ((int) (230 * (1 - k)) << 24) | 0xFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, size * 0.45f, p); p.setShader(null);
        boolean purple = (col & 0xFF) > ((col >> 16) & 0xFF) + 10;
        frame(c, chOnda, 4, (int) Math.min(3, e / 95), x, y, size * 2.0f, false, (int) (255 * Math.min(1, (1 - k) * 2)));
        frame(c, purple ? chispaM : chispaA, 6, (int) Math.min(5, e / 64), x, y, size * 1.25f, false, 255);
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
            ShadowFx.draw(c, lerp(sx, sx0, k), lerp(sy, sy0, k), h, T, 70 / g, 0, false, ox > sx);
        }
    }

    private void orb(Canvas c, float x, float y, float r, int col, long T) {
        r *= sF;
        if (r <= 0.5f) return;
        float pr = r * (1 + 0.15f * (float) Math.sin(T / 40.0));
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, pr * 2.2f, (0xC0 << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, pr * 2.2f, p); p.setShader(null);
        p.setColor(0xFFFFFFFF); c.drawCircle(x, y, pr * 0.6f, p);
        if (r > 3 * d && pr * 3.4f < getWidth() * 0.3f) {             // remolino de energia (sprites de carga)
            boolean purple = (col & 0xFF) > ((col >> 16) & 0xFF);
            frame(c, purple ? cargaS : cargaO, 5, 1 + (int) ((T / 70) % 4), x, y, pr * 3.4f, false, 230);
        }
    }

    private void beam(Canvas c, float x0, float y0, float x1, float y1, float thick, int col, long T) { beam(c, x0, y0, x1, y1, thick, col, T, true); }

    /** taper=false: el rayo empieza ya con todo su grosor (para las mitades que salen de otro rayo, sin hueco). */
    private void beam(Canvas c, float x0, float y0, float x1, float y1, float thick, int col, long T, boolean taper) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 1) return;
        float ang = (float) Math.toDegrees(Math.atan2(y1 - y0, x1 - x0));
        c.save();
        c.rotate(ang, x0, y0);
        for (int layer = 0; layer < 3; layer++) {
            float th = thick * (layer == 0 ? 1.6f : layer == 1 ? 1f : 0.45f);
            if (layer == 0 && kameO != null && (col & 0xFF) <= ((col >> 16) & 0xFF)) continue;   // la onda naranja ya trae su brillo
            if (whiteOnly) { beamSprite(c, x0, y0, len, thick, col, T, taper); break; }
            int cc = layer == 0 ? (((rayO != null ? 0x30 : 0x50) << 24) | (lighten(col) & 0xFFFFFF)) : layer == 1 ? col : 0xFFFFFFFF;
            Path pa = new Path();
            float tp = taper ? 4 : 1e6f;
            pa.moveTo(x0, y0 - (taper ? th * 0.3f : th * 0.46f));
            int n = 14;
            for (int i = 1; i <= n; i++) {
                float f = i / (float) n, w = th / 2 * (0.93f + 0.07f * (float) Math.sin(T / 30.0 + i * 0.7 + layer));
                pa.lineTo(x0 + len * f, y0 - w * Math.min(1, f * tp));
            }
            for (int i = n; i >= 1; i--) {
                float f = i / (float) n, w = th / 2 * (0.93f + 0.07f * (float) Math.sin(T / 33.0 + i * 0.9 + layer));
                pa.lineTo(x0 + len * f, y0 + w * Math.min(1, f * tp));
            }
            pa.lineTo(x0, y0 + (taper ? th * 0.3f : th * 0.46f));
            pa.close();
            p.setStyle(Paint.Style.FILL); p.setColor(cc);
            c.drawPath(pa, p);
            if (layer == 1 && (rayO != null)) { beamSprite(c, x0, y0, len, th, col, T, taper); break; }
        }
        c.restore();
    }

    /**
     * Onda con los sprites (amarilla para Omegamon, morada para la Sombra), en tres piezas como en la hoja: la salida,
     * el tramo central estirado hasta la punta y la cabeza; dos fotogramas que se alternan.
     */
    private void beamSprite(Canvas c, float x0, float y0, float len, float th, int col, long T, boolean taper) {
        boolean purple = (col & 0xFF) > ((col >> 16) & 0xFF);
        if (!purple && kameO != null) { orangeBeam(c, x0, y0, len, th, T, taper); return; }
        Bitmap body = purple ? rayS : rayO, head = purple ? raySH : rayOH, muzzle = purple ? raySI : rayOI;
        if (body == null) return;
        int fi = (int) ((T / 70) % 2);
        float bh = th * 1.45f;
        float hw = head != null ? bh * (head.getWidth() / 2f) / head.getHeight() : 0;
        float mw = muzzle != null ? bh * (muzzle.getWidth() / 2f) / muzzle.getHeight() : 0;
        float bodyFrom = taper ? Math.min(mw * 0.85f, len * 0.4f) : 0, bodyTo = taper ? Math.max(bodyFrom, len - hw * 0.6f) : len;
        if (bodyTo > bodyFrom) {
            int fw = body.getWidth() / 2;
            src.set(fi * fw + 1, 0, fi * fw + fw - 1, body.getHeight());
            dst.set(x0 + bodyFrom - 1, y0 - bh / 2, x0 + bodyTo + 1, y0 + bh / 2);
            c.drawBitmap(body, src, dst, sp);
        }
        if (taper && muzzle != null) frame(c, muzzle, 2, fi, x0 + Math.min(mw, len) * 0.5f, y0, Math.min(mw, len), false, 255);
        if (taper && head != null && len > hw) frame(c, head, 2, 1 - fi, x0 + len - hw * 0.4f, y0, hw, false, 255);
    }

    /**
     * Onda naranja (Saiyagami): 7 fotogramas, los 3 primeros son el arranque con anillos grandes; luego anillos que
     * palpitan y el rayo continuo. Se dibuja la salida (con el anillo) y el tramo final del sprite estirado hasta la punta.
     */
    private void orangeBeam(Canvas c, float x0, float y0, float len, float th, long T, boolean taper) {
        int fw = kameO.getWidth() / 7, fh = kameO.getHeight();
        int fi = beamAge >= 0 && beamAge < 240 ? (int) (beamAge / 80) : 3 + (int) ((T / 80) % 4);
        float sc = th * 1.25f / 69f;                                         // el cuerpo del sprite mide 69 px de alto
        float top = y0 - 98 * sc, bot = top + fh * sc;                        // centro del cuerpo: fila 98
        float bTop = y0 - 32f * sc, bBot = y0 + 33f * sc;                     // bordes del cuerpo (filas 66..131, en todos los fotogramas)
        int bodyFrom = fw - 7, bodyTo = fw - 2;
        float back = 22 * sc;                                                 // el anillo queda un poco detras de la boca
        float headEnd = x0 - back + bodyFrom * sc;
        float u = Math.max(2, Math.round(Math.min(4.5f * d, Math.max(2.5f * d, sc * 0.9f))));   // un "pixel" de los bordes
        c.save();
        c.clipRect(x0 - back - 2, top - 4 * u, x0 + len, bot + 4 * u);
        if (taper) {
            src.set(fi * fw, 0, fi * fw + bodyFrom, fh);
            dst.set(x0 - back, top, headEnd, bot);
            c.drawBitmap(kameO, src, dst, sp);
        } else headEnd = x0;
        float a0 = headEnd - 1, a1 = x0 + len;
        if (whiteOnly) {                                                      // solo el blanco (filas 84..111 del sprite)
            src.set(fi * fw + bodyFrom, 84, fi * fw + bodyTo, 112);
            dst.set(a0, top + 84 * sc, a1, top + 112 * sc);
            c.drawBitmap(kameO, src, dst, sp);
            c.restore();
            return;
        }
        float R = Math.min(len * 0.3f, th * 0.35f);                          // zona de dientes en los extremos
        float m0 = raggedStart ? a0 + R : a0, m1 = raggedEnd ? a1 - R : a1;
        if (m1 > m0) {
            src.set(fi * fw + bodyFrom, 0, fi * fw + bodyTo, fh);
            dst.set(m0, top, m1, bot);
            c.drawBitmap(kameO, src, dst, sp);
        }
        if (raggedStart || raggedEnd) {                                       // filas de un pixel que acaban a distinta altura
            int rows = (int) Math.ceil((bBot - bTop) / u);
            for (int r = 0; r < rows; r++) {
                float ry = bTop + r * u;
                int sy0 = (int) ((ry - top) / sc), sy1 = Math.max(sy0 + 1, (int) ((ry + u - top) / sc));
                src.set(fi * fw + bodyFrom, sy0, fi * fw + bodyTo, Math.min(fh, sy1));
                Random rr = new Random(r * 7919L + (T / 90) * 31);
                if (raggedEnd) {
                    float e = m1 + Math.round(rr.nextFloat() * R / u) * u;
                    dst.set(m1 - 1, ry, e, ry + u); c.drawBitmap(kameO, src, dst, sp);
                }
                if (raggedStart) {
                    float st = m0 - Math.round(rr.nextFloat() * R / u) * u;
                    dst.set(st, ry, m0 + 1, ry + u); c.drawBitmap(kameO, src, dst, sp);
                }
            }
        }
        // bordes de arriba y de abajo: pixelitos que salen y parpadean (nada difuminado)
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        float from = taper ? headEnd : a0;
        int cols = (int) ((a1 - from) / u);
        long tk = T / 70;
        for (int i = 0; i < cols && i < 900; i++) {
            Random rr = new Random(i * 1013L + tk * 7);
            float x = from + i * u;
            for (int side = 0; side < 2; side++) {
                int hgt = rr.nextInt(4);                                     // 0..3 pixeles hacia fuera
                if (hgt == 0) continue;
                float e0 = side == 0 ? bTop : bBot;
                for (int k = 0; k < hgt; k++) {
                    p.setColor(k == 0 ? 0xFFFF9A1A : k == 1 ? 0xFFFF7A00 : 0xFFE0500A);
                    float yy = side == 0 ? e0 - (k + 1) * u : e0 + k * u;
                    c.drawRect(x, yy, x + u, yy + u, p);
                }
                if (rr.nextInt(7) == 0) {                                    // una chispa suelta
                    p.setColor(0xFFFFD060);
                    float yy = side == 0 ? e0 - (hgt + 2) * u : e0 + (hgt + 1) * u;
                    c.drawRect(x, yy, x + u, yy + u, p);
                }
            }
        }
        c.restore();
    }

    /**
     * Media onda naranja que se curva: mismas filas del sprite que el rayo entero (de la fila 98, el centro, hacia el
     * borde de arriba o el de abajo), asi que empalma justo con el. En el lado del corte lleva una raya fina amarilla.
     */
    private void halfBeam(Canvas c, float x, float y, float dirDeg, float bendDeg, float len, float TH, long T, boolean upper) {
        if (kameO == null) return;
        int fw = kameO.getWidth() / 7, fh = kameO.getHeight();
        int fi = 3 + (int) ((T / 80) % 4);
        float sc = TH * 1.25f / 69f;
        int c0 = fi * fw + fw - 7, c1 = fi * fw + fw - 2;
        int r0 = upper ? 98 : 62, r1 = upper ? 136 : 98;                       // filas del sprite (98 = centro)
        float u = Math.max(2, Math.round(Math.min(4.5f * d, Math.max(2.5f * d, sc * 0.9f))));
        int n = 12;
        float seg = len / n, a = dirDeg;
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < n; i++) {
            c.save();
            c.translate(x, y); c.rotate(a);
            src.set(c0, r0, c1, r1);
            dst.set(-1, (r0 - 98) * sc, seg + 2, (r1 - 98) * sc);
            c.drawBitmap(kameO, src, dst, sp);
            // raya fina del lado del corte (para que el blanco no quede pegado al espacio)
            if (upper) { src.set(c0, 113, c1, 121); dst.set(-1, 0, seg + 2, 5 * sc); }
            else { src.set(c0, 75, c1, 83); dst.set(-1, -5 * sc, seg + 2, 0); }
            c.drawBitmap(kameO, src, dst, sp);
            // pixelitos del borde de fuera
            float edge = (upper ? 131 - 98 : 66 - 98) * sc, out = upper ? 1 : -1;   // justo en el borde del cuerpo (vale para los 4 fotogramas)
            long tk = T / 70;
            for (float px0 = 0; px0 < seg; px0 += u) {
                Random rr = new Random((long) (i * 997 + px0 / u) * 1013L + tk * 7 + (upper ? 1 : 2));
                int hgt = rr.nextInt(4);
                for (int k = 0; k < hgt; k++) {
                    p.setColor(k == 0 ? 0xFFFF9A1A : k == 1 ? 0xFFFF7A00 : 0xFFE0500A);
                    float yy = out > 0 ? edge + k * u : edge - (k + 1) * u;
                    c.drawRect(px0, yy, px0 + u, yy + u, p);
                }
            }
            c.restore();
            double r = Math.toRadians(a);
            x += (float) Math.cos(r) * seg; y += (float) Math.sin(r) * seg;
            a += bendDeg / n;
        }
    }

    /** Rayo que se va curvando: tramos seguidos (sin dientes entre ellos) que giran poco a poco. */
    private void curvedBeam(Canvas c, float x, float y, float dirDeg, float bendDeg, float len, float th, long T, boolean ragged) {
        int n = 8;
        float seg = len / n, a = dirDeg;
        for (int i = 0; i < n; i++) {
            double r = Math.toRadians(a);
            float nx = x + (float) Math.cos(r) * seg, ny = y + (float) Math.sin(r) * seg;
            raggedStart = ragged && i == 0;
            beam(c, x, y, nx + (float) Math.cos(r) * th * 0.25f, ny + (float) Math.sin(r) * th * 0.25f, th, 0xFFFF8A1E, T, false);
            raggedStart = false;
            x = nx; y = ny; a += bendDeg / n;
        }
    }

    /** Bola de energia donde chocan dos fuerzas: la bola electrica y, de vez en cuando, la onda de choque. */
    private void ball(Canvas c, float x, float y, float r, long T) {
        r *= sF;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(x, y, r * 2.2f, 0x77E8C8FF, 0x00B080FF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r * 2.2f, p); p.setShader(null);
        long ph = T % 900;                                               // una onda cada 0,9 s, no sin parar
        if (ph < 320) frame(c, chOnda, 4, (int) (ph / 80), x, y, r * 4.6f, false, 170);
        frame(c, ((T / 110) % 2 == 0) ? chBola : chBolaM, 2, (int) ((T / 90) % 2), x, y, r * 3.8f, false, 255);
    }

    /** Un solo chispazo que salta de vez en cuando cerca del choque (amarillo o morado, por turnos). */
    private void spark(Canvas c, float x, float y, float spread, float size, long T) {
        spread *= sF; size *= sF;
        long slot = T / 240;
        Random r = new Random(slot * 31 + 7);
        if (r.nextFloat() < 0.4f) return;
        float ox = (r.nextFloat() - 0.5f) * spread * 2, oy = (r.nextFloat() - 0.5f) * spread * 1.6f;
        frame(c, slot % 2 == 0 ? chispaA : chispaM, 6, (int) Math.min(5, (T % 240) / 40), x + ox, y + oy, size, false, 255);
    }

    private static int lighten(int col) {
        int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255;
        return 0xFF000000 | ((r + 255) / 2 << 16) | ((g + 255) / 2 << 8) | ((b + 255) / 2);
    }

    /** Descarga electrica: un chispazo de sprite (amarillo o morado) colocado y girado a lo largo del tramo. */
    private void lightning(Canvas c, float x0, float y0, float x1, float y1, int col) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 2) return;
        boolean purple = (col & 0xFF) > ((col >> 16) & 0xFF) - 8 && ((col >> 8) & 0xFF) < 0xE0;
        Bitmap b = purple ? chispaM : chispaA;
        if (b == null) return;
        c.save();
        c.rotate((float) Math.toDegrees(Math.atan2(y1 - y0, x1 - x0)), (x0 + x1) / 2, (y0 + y1) / 2);
        frame(c, b, 6, 1 + rnd.nextInt(4), (x0 + x1) / 2, (y0 + y1) / 2, len * 0.9f, false, 255);
        c.restore();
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

    private long trailNow;
    private final Path trailPath = new Path();

    private static float th(int k) { int h = k * 374761393 + 668265263; h = (h ^ (h >>> 13)) * 1274126177; return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f; }
    private static int lighten(int col, float k) {
        int r = (col >> 16) & 255, g = (col >> 8) & 255, b = col & 255;
        return (Math.round(r + (255 - r) * k) << 16) | (Math.round(g + (255 - g) * k) << 8) | Math.round(b + (255 - b) * k);
    }

    /** Cuña de (x0,y0) ancho w0 a (x1,y1) ancho w1. */
    private void wedge(Canvas c, float x0, float y0, float x1, float y1, float w0, float w1, float nx, float ny) {
        trailPath.reset();
        trailPath.moveTo(x0 + nx * w0 / 2, y0 + ny * w0 / 2);
        trailPath.lineTo(x1 + nx * w1 / 2, y1 + ny * w1 / 2);
        trailPath.lineTo(x1 - nx * w1 / 2, y1 - ny * w1 / 2);
        trailPath.lineTo(x0 - nx * w0 / 2, y0 - ny * w0 / 2);
        trailPath.close();
        c.drawPath(trailPath, p);
        c.drawCircle(x1, y1, w1 / 2, p);
    }

    /**
     * Estela de (x0,y0) (cola) a (x1,y1) (cabeza): brillo exterior, cuerpo que se afila hacia la cola, nucleo blanco,
     * lineas de velocidad a los lados que parpadean y destellos que se quedan atras y se abren.
     */
    private void trail(Canvas c, float x0, float y0, float x1, float y1, float w, int col) {
        float dx = x1 - x0, dy = y1 - y0, L = (float) Math.hypot(dx, dy);
        if (L < 1 || w <= 0) return;
        float ux = dx / L, uy = dy / L, nx = -uy, ny = ux;
        int rgb = col & 0xFFFFFF, light = lighten(rgb, 0.55f), white = lighten(rgb, 0.85f);
        long tn = trailNow;
        p.setStyle(Paint.Style.FILL);
        // brillo exterior
        p.setShader(new LinearGradient(x0, y0, x1, y1, rgb, (0x55 << 24) | rgb, Shader.TileMode.CLAMP));
        wedge(c, x0, y0, x1, y1, w * 0.15f, w * 1.45f, nx, ny);
        // cuerpo
        p.setShader(new LinearGradient(x0, y0, x1, y1, rgb, (0xE0 << 24) | rgb, Shader.TileMode.CLAMP));
        wedge(c, x0, y0, x1, y1, w * 0.06f, w * 0.85f, nx, ny);
        // nucleo claro
        float mx = x0 + dx * 0.35f, my = y0 + dy * 0.35f;
        p.setShader(new LinearGradient(mx, my, x1, y1, light, (0xF0 << 24) | white, Shader.TileMode.CLAMP));
        wedge(c, mx, my, x1, y1, w * 0.04f, w * 0.36f, nx, ny);
        p.setShader(null);
        // lineas de velocidad a los lados (trozos que corren hacia atras)
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        int seed = rgb * 31;
        for (int j = 0; j < 4; j++) {
            float side = (j % 2 == 0 ? 1 : -1) * w * (0.52f + 0.22f * (j / 2));
            float ph = ((tn / 9f) / L + th(seed + j)) % 1f;                   // se desplaza hacia la cola
            float a0 = ph * 0.7f, a1 = Math.min(1, a0 + 0.18f + 0.15f * th(seed + j + 7));
            float sx0 = x1 - dx * a0 + nx * side, sy0 = y1 - dy * a0 + ny * side;
            float sx1 = x1 - dx * a1 + nx * side * (1 - a1 * 0.4f), sy1 = y1 - dy * a1 + ny * side * (1 - a1 * 0.4f);
            p.setStrokeWidth(Math.max(1.2f * d, w * 0.05f));
            p.setColor(((int) (200 * (1 - a0)) << 24) | light);
            c.drawLine(sx0, sy0, sx1, sy1, p);
        }
        p.setStyle(Paint.Style.FILL);
        // vetas brillantes por dentro que corren hacia la cola
        p.setStyle(Paint.Style.STROKE);
        for (int j = 0; j < 3; j++) {
            float lat = (th(seed + 40 + j) - 0.5f) * w * 0.5f;
            float ph = ((tn / 6f) / L + th(seed + 50 + j)) % 1f;
            float a0 = ph * 0.8f, a1 = Math.min(1, a0 + 0.12f + 0.1f * th(seed + 60 + j));
            float wl0 = 1 - a0, wl1 = 1 - a1;                                // se estrechan con el cuerpo
            p.setStrokeWidth(Math.max(1f * d, w * 0.045f));
            p.setColor(((int) (230 * (1 - a0)) << 24) | white);
            c.drawLine(x1 - dx * a0 + nx * lat * wl0, y1 - dy * a0 + ny * lat * wl0, x1 - dx * a1 + nx * lat * wl1, y1 - dy * a1 + ny * lat * wl1, p);
        }
        p.setStyle(Paint.Style.FILL);
        // bordes que chisporrotean: bloquecitos que salen del borde y parpadean
        int ne = (int) Math.min(44, Math.max(6, L / (w * 0.28f)));
        for (int k = 0; k < ne; k++) {
            float sPos = (k + 0.5f) / ne;
            float half = w * (0.06f + 0.79f * (1 - sPos)) / 2;                  // medio ancho del cuerpo ahi
            float side = (k % 2 == 0) ? 1 : -1;
            float flick = th(seed + 90 + k + (int) (tn / 60) * 7);
            if (flick < 0.35f) continue;
            float out = half + w * (0.03f + 0.12f * flick) * (1 - sPos * 0.5f);
            float bx = x1 - dx * sPos + nx * side * out, by = y1 - dy * sPos + ny * side * out;
            float bs = Math.max(1.2f * d, w * 0.07f * (1 - sPos * 0.6f));
            p.setColor(((int) (220 * (1 - sPos) * flick) << 24) | (flick > 0.8f ? white : light));
            c.drawRect(bx - bs / 2, by - bs / 2, bx + bs / 2, by + bs / 2, p);
        }
        // destellos: puntos y cruces que se quedan atras y se abren hacia la cola
        int n = (int) Math.min(40, Math.max(6, L / (w * 0.32f)));
        for (int k = 0; k < n; k++) {
            float sp = 0.6f + th(seed + k * 3) * 0.8f;
            float sPos = (th(seed + k * 3 + 1) + tn / 650f * sp) % 1f;          // 0 = cabeza, 1 = cola
            float off = (th(seed + k * 3 + 2) - 0.5f) * 2 * w * (0.35f + 0.9f * sPos);
            float px0 = x1 - dx * sPos + nx * off, py0 = y1 - dy * sPos + ny * off;
            float fade = 1 - sPos;
            float sz = Math.max(1.2f * d, w * (0.05f + 0.07f * th(seed + k * 5)) * (1 - sPos * 0.5f));
            boolean blink = ((tn / 70 + k) % 5) == 0;                             // de vez en cuando brilla mas
            int a = (int) (255 * fade * (blink ? 1f : 0.75f));
            if (a <= 6) continue;
            p.setColor((a << 24) | (k % 3 == 0 ? 0xFFFFFF : white));
            if (k % 4 == 0 || blink) {                                           // cruz de destello
                float r = sz * (blink ? 2.6f : 1.8f);
                c.drawRect(px0 - r, py0 - sz * 0.3f, px0 + r, py0 + sz * 0.3f, p);
                c.drawRect(px0 - sz * 0.3f, py0 - r, px0 + sz * 0.3f, py0 + r, p);
            } else c.drawRect(px0 - sz / 2, py0 - sz / 2, px0 + sz / 2, py0 + sz / 2, p);
        }
        // fogonazo en la cabeza
        float fr = w * 0.9f;
        p.setShader(new RadialGradient(x1, y1, fr, (0xAA << 24) | white, white, Shader.TileMode.CLAMP));
        c.drawCircle(x1, y1, fr, p); p.setShader(null);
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

    /** Grietas al pegar el salto desde la luna: se abren a los dos lados de los pies. */
    private void jumpCracks(Canvas c, float x, float gy, int W, long e, int seed) {
        float u = Math.max(2, Math.round(1.6f * d)), g = Math.min(1, e / 250f);
        for (int i = 0; i < 4; i++)
            groundCrack(c, x, gy + (th(seed + i) - 0.5f) * W * 0.01f, i % 2 == 0 ? -1 : 1, W * (0.05f + 0.06f * th(seed + i + 5)), u, seed * 10 + i, g);
    }

    /** Pixeles de la superficie (para que las grietas solo se pinten sobre el suelo, nunca en el cielo). */
    private int[] surfPix;
    private boolean onGround(float x, float y) {
        if (surface == null) return true;
        int bw = surface.getWidth(), bh = surface.getHeight();
        if (surfPix == null) { surfPix = new int[bw * bh]; surface.getPixels(surfPix, 0, bw, 0, 0, bw, bh); }
        int W = getWidth(), H = getHeight();
        float sc = Math.max(W / (float) bw, H / (float) bh), sw = bw * sc, sh = bh * sc;
        float left = (W - sw) / 2 - (sw - W) * 0.15f;                       // igual que drawSurface
        int ix = (int) ((x - left) / sc), iy = (int) ((y - (H - sh)) / sc);
        if (ix < 0 || iy < 0 || ix >= bw || iy >= bh) return false;
        int c0 = surfPix[iy * bw + ix];
        int lum = (((c0 >> 16) & 255) * 3 + ((c0 >> 8) & 255) * 6 + (c0 & 255)) / 10;
        return lum > 55;                                                     // el cielo es casi negro
    }

    /** Grietas del suelo lunar donde chocan (RESISTE): pixel art que se abre mas cuanto mas lleno esta el aguante. */
    private void surfaceCracks(Canvas c, float cx, float gy, int W, long T) {
        float u = Math.max(2, Math.round(1.6f * d));
        float g = 0.35f + 0.65f * Math.max(0, Math.min(1, meter));
        for (int i = 0; i < 8; i++) {
            int dir = i % 2 == 0 ? -1 : 1;
            float len = W * (0.10f + 0.16f * th(i + 210)) * g;
            groundCrack(c, cx + dir * W * 0.01f * i, gy + (th(i + 211) - 0.5f) * W * 0.02f, dir, len, u, 700 + i, 1);
        }
    }

    /**
     * Grieta en el suelo (pixel art, casi horizontal porque el suelo se ve de lado): hendidura carbon, borde de arriba
     * iluminado y sombra debajo; se estrecha hacia la punta y suelta ramas.
     */
    private void groundCrack(Canvas c, float x0, float y0, int dir, float len, float u, int seed, float grow) {
        if (grow <= 0) return;
        Random r = new Random(seed);
        float[] st = new float[40 * 4]; int sp = 0;
        st[sp++] = x0; st[sp++] = y0; st[sp++] = len; st[sp++] = 3;
        int guard = 0;
        while (sp > 0 && guard++ < 24) {
            float w = st[--sp], L = st[--sp], y = st[--sp], x = st[--sp];
            int steps = (int) (L / u * grow);
            float drift = 0.05f + r.nextFloat() * 0.3f;                      // hacia abajo: el suelo, no el cielo
            for (int i = 0; i < steps; i++) {
                x += dir * u;
                if (r.nextFloat() < 0.35f + Math.abs(drift)) y += (drift + (r.nextFloat() - 0.5f) * 0.6f > 0 ? 1 : -1) * u;
                float gx = Math.round(x / u) * u, gy2 = Math.round(y / u) * u;
                if (!onGround(gx, gy2 - u) || !onGround(gx, gy2 + u)) break;       // se acaba al salirse del suelo
                int ww = Math.max(1, Math.round(w * (1 - i / (float) Math.max(1, steps)) + 0.4f));
                p.setColor(0x55000000); c.drawRect(gx, gy2 + ww * u, gx + u, gy2 + (ww + 1) * u, p);   // sombra
                p.setColor(0xFFB4BCC4); c.drawRect(gx, gy2 - u, gx + u, gy2, p);                    // borde con luz
                p.setColor(0xFF16181E); c.drawRect(gx, gy2, gx + u, gy2 + ww * u, p);                // la hendidura
                if (sp < st.length - 4 && r.nextFloat() < 0.07f && L > u * 8) {
                    st[sp++] = x; st[sp++] = y + (r.nextBoolean() ? 1 : -1) * u; st[sp++] = (L - i * u) * (0.3f + 0.3f * r.nextFloat()); st[sp++] = Math.max(1, ww - 1);
                }
            }
        }
    }

    /** Surco que deja al arrastrarse: hendidura oscura con el borde levantado y piedras a los lados. */
    private void furrow(Canvas c, float xa, float xb, float gy, float wa, float wb, float u) {
        if (xb - xa < u) return;
        for (float x = Math.round(xa / u) * u; x < xb; x += u) {
            float k = (x - xa) / Math.max(1, xb - xa);
            float w = Math.round(lerp(wa, wb, k) / u) * u;
            float cx0 = x / (u * 7); int ci = (int) Math.floor(cx0); float cf = cx0 - ci;
            float jit = (lerp(th(ci), th(ci + 1), cf * cf * (3 - 2 * cf)) - 0.5f) * u * 3;   // borde que ondula suave, sin peine
            float top = Math.round((gy - w * 0.5f + jit) / u) * u;
            if (!onGround(x, top - 2 * u) || !onGround(x, top + w)) continue;
            p.setColor(0xFF2A2E36); c.drawRect(x, top - u, x + u, top, p);                // borde levantado (sombra)
            p.setColor(0xFFB4BCC4); c.drawRect(x, top - 2 * u, x + u, top - u, p);        // cresta con luz
            p.setColor(0xFF3E444D); c.drawRect(x, top, x + u, top + w, p);                 // el fondo del surco
            p.setColor(0xFF1E2228); c.drawRect(x, top, x + u, top + Math.max(u, Math.round(w * 0.45f / u) * u), p);   // sombra dentro
            p.setColor(0xFF3E444D); c.drawRect(x, top + w, x + u, top + w + u, p);
            if (th((int) (x / u) + 31) < 0.12f) {                                         // piedrecitas sueltas en el borde
                p.setColor(0xFF7A828C); c.drawRect(x, top - 3 * u, x + 2 * u, top - 2 * u, p);
            }
        }
    }

    /** Una roca en pixel art (de pozo_rocas.png) que gira a saltos de 90 grados; tamaño = diametro en pantalla. */
    private static final int[] ROCK_SZ = {5, 8, 11, 14, 18, 23, 29, 36, 44, 56, 68};
    private void rockSprite(Canvas c, float x, float y, float size, int seed, long T, int alpha) {
        if (pozoRocks == null) pozoRocks = Data.bitmap(getContext(), "tales/fondos/pozo_rocas.png");
        if (pozoRocks == null || alpha <= 0) return;
        float ps = Math.max(2, Math.round(getWidth() / 380f));           // tamaño de un pixel de la roca
        int k = 0;
        while (k < ROCK_SZ.length - 1 && ROCK_SZ[k + 1] * ps <= size) k++;
        float cs = 72 * ps;
        c.save();
        c.translate(Math.round(x / ps) * ps, Math.round(y / ps) * ps);
        c.rotate(((T / 120 + seed) % 4) * 90);
        if ((seed & 1) == 1) c.scale(-1, 1);
        pozoP.setAlpha(alpha); pozoP.setColor((alpha << 24) | 0xFFFFFF);
        c.drawBitmap(pozoRocks, new Rect(k * 72, 0, k * 72 + 72, 72), new RectF(-cs / 2, -cs / 2, cs / 2, cs / 2), pozoP);
        c.restore();
    }

    private void burstDebris(float x, float gy, long T, int W) { for (int i = 0; i < 26; i++) addDebris(x, gy, T, W, true); }

    private void addDebris(float x, float gy, long T, int W, boolean burst) {
        int i = dbN < dbX.length ? dbN++ : rnd.nextInt(dbX.length);
        dbX[i] = x + (rnd.nextFloat() - 0.5f) * W * 0.1f; dbY[i] = gy - 4 * d;
        dbVX[i] = (rnd.nextFloat() - 0.5f) * W * (burst ? 1.4f : 0.3f);
        dbVY[i] = -(burst ? 0.6f + rnd.nextFloat() : T >= T_HOLD ? 0.04f + rnd.nextFloat() * 0.10f : 0.15f + rnd.nextFloat() * 0.3f) * W;
        if (!burst && T >= T_HOLD) dbVX[i] *= 0.3f;
        float q = rnd.nextFloat();                                       // muchas pequeñas, algunas medianas y pocas grandes
        dbS[i] = W * (q < 0.6f ? 0.004f + rnd.nextFloat() * 0.006f : q < 0.92f ? 0.010f + rnd.nextFloat() * 0.010f : 0.020f + rnd.nextFloat() * 0.016f); dbT[i] = T;
    }

    private void debris(Canvas c, long T, float dt, float gy) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < dbN; i++) {
            if (T - dbT[i] > 1800) continue;
            dbVY[i] += getWidth() * 1.2f * dt * (T >= T_HOLD ? -0.10f : 1);   // en el choque final suben despacio (como en Dragon Ball)
            dbX[i] += dbVX[i] * dt; dbY[i] += dbVY[i] * dt;
            int a = (int) (255 * Math.max(0, 1 - (T - dbT[i]) / 1800f));
            rockSprite(c, dbX[i], dbY[i], dbS[i] * 2.2f, i, T, a);
        }
    }
}
