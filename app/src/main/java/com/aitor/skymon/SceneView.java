package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** La casa: fondo elegido, el Digimon con sus animaciones, cacas, comida, luz apagada y bocadillos. */
public class SceneView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint px = new Paint();            // pixel art sin suavizar
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random rnd = new Random();
    private final long start = SystemClock.uptimeMillis();
    private long last = start;
    private Game game;
    // cambiar el fondo deslizando el dedo de lado a lado
    interface BgListener { void changed(); }
    BgListener onBgChanged;
    private float downX, downY;
    private int prevBg = -1, slideDir = 0;
    private long slideStart = 0;

    private float walkX = 0.5f;
    private int dir = -1;
    private long pauseUntil;
    // reaccion en curso (comer, ganar...) y objeto que cae
    private String reaction;
    private String reactionItem;
    private long reactionStart, reactionUntil;
    // mimos: corazones que suben y bocadillo con lore
    private final List<float[]> hearts = new ArrayList<>();      // x, y, inicio
    private final RectF petRect = new RectF();
    private Bitmap bubbleBmp;
    private long bubbleUntil;
    private int petCount;
    private static JSONObject lore;

    // ---- camara: encuadra al Digimon segun su tamano; con dos dedos se acerca o aleja (se recuerda)
    private float zoomCur = -1, camX = -1, zoomUser;
    private boolean pinched;
    private final android.view.ScaleGestureDetector pinch;

    /** Tamano en el mundo segun la etapa: bebes 50 %, infantil 100 %, de adulto en adelante 120 %. */
    static float tier(int stage) { float[] t = {0.40f, 0.55f, 0.75f, 1.0f, 1.25f, 1.45f, 1.6f}; return t[Math.max(0, Math.min(6, stage))]; }

    public SceneView(Context c) {
        super(c);
        px.setFilterBitmap(false);
        zoomUser = Game.prefs(c).getFloat("sceneZoom", 1f);
        pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) {
                zoomUser = Math.max(0.45f, Math.min(3f, zoomUser * d.getScaleFactor()));
                pinched = true;
                invalidate();
                return true;
            }
            @Override public void onScaleEnd(android.view.ScaleGestureDetector d) { Game.prefs(getContext()).edit().putFloat("sceneZoom", zoomUser).apply(); }
        });
        t.setTypeface(Theme.font());
        t.setTextAlign(Paint.Align.CENTER);
    }

    void setGame(Game g) { game = g; }

    /** Ensena una animacion un rato (p. ej. "eat" con "meat"). */
    void react(String anim, String item, long ms) {
        reaction = anim; reactionItem = item;
        reactionStart = SystemClock.uptimeMillis();
        reactionUntil = reactionStart + ms;
        if (item != null) walkX = 0.62f;        // a la derecha, para que la comida quepa a su lado sin taparse
        hopStart = reactionStart;                // saltito de alegria al recibir algo
        invalidate();
    }

    private long hopStart = -1, squishStart = -1;

    // caras de estado (items/status_N): 0 feliz, 1 contento, 2 triste, 3 enfurruñado, 4 furioso
    private int faceId = -1; private long faceUntil;
    /** Ensena una cara de estado un rato sobre la cabeza. */
    void face(int f, long ms) { faceId = f; faceUntil = SystemClock.uptimeMillis() + ms; invalidate(); }

    /** {elevacion, escalaX, escalaY}: salto con estirado en el aire y aplastado al caer; o "squish" al acariciarlo. */
    private float[] juice(long now, float h) {
        float lift = 0, sx = 1, sy = 1;
        long e = now - hopStart;
        if (hopStart > 0 && e < 650) {
            if (e < 450) { float k = e / 450f, s = (float) Math.sin(Math.PI * k); lift = s * h * 0.05f; sy = 1 + 0.08f * s; sx = 1 - 0.06f * s; }
            else { float q = Fx.backOut((e - 450) / 200f); sx = 1.12f - 0.12f * q; sy = 0.88f + 0.12f * q; }
        }
        long p2 = now - squishStart;
        if (squishStart > 0 && p2 < 240) { float q = Fx.backOut(p2 / 240f); sx *= 1.1f - 0.1f * q; sy *= 0.9f + 0.1f * q; }
        return new float[]{lift, sx, sy};
    }

    private String loreLine() {
        try {
            if (lore == null) lore = new JSONObject(Data.text(getContext(), "lore.json"));
            if (rnd.nextInt(3) == 0) { JSONArray ex = lore.getJSONArray("extra"); return ex.getString(rnd.nextInt(ex.length())); }
            return lore.getJSONObject("lore").optString(String.valueOf(game.id), "...");
        } catch (Exception e) { return "..."; }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (game == null) return false;
        float dens = getResources().getDisplayMetrics().density;
        pinch.onTouchEvent(e);
        if (e.getPointerCount() > 1 || pinch.isInProgress()) {         // pellizco: solo zoom, ni deslizar ni acariciar
            pinched = true;
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pinched = false;
                downX = e.getX(); downY = e.getY();
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - downX) > 12 * dens && Math.abs(e.getX() - downX) > Math.abs(e.getY() - downY))
                    getParent().requestDisallowInterceptTouchEvent(true);      // que el scroll no se lleve el gesto
                return true;
            case MotionEvent.ACTION_UP:
                if (pinched) { pinched = false; return true; }
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) > 50 * dens && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    int n = Math.max(1, Data.homeBgCount(getContext()));
                    prevBg = game.homeBg;
                    slideDir = dx < 0 ? 1 : -1;
                    game.homeBg = (game.homeBg + slideDir + n) % n;
                    slideStart = SystemClock.uptimeMillis();
                    Sfx.tap(getContext());
                    if (onBgChanged != null) onBgChanged.changed();
                    invalidate();
                    return true;
                }
                if (Math.abs(dx) < 15 * dens && Math.abs(dy) < 15 * dens) pet(e.getX(), e.getY());
                return true;
        }
        return true;
    }

    private void pet(float x, float y) {
        if (!game.hasPet() || game.dead != 0) return;
        RectF hit = new RectF(petRect);
        hit.inset(-20, -20);
        if (!hit.contains(x, y)) return;
        long now = SystemClock.uptimeMillis();
        if (game.isAsleep()) { showBubble("Zzz... (está durmiendo)", now); return; }
        for (int i = 0; i < 3; i++) hearts.add(new float[]{x + (rnd.nextFloat() - 0.5f) * petRect.width() * 0.6f, petRect.top + petRect.height() * 0.3f, now + i * 120});
        pauseUntil = now + 1800;
        squishStart = now;
        face(0, 1400);
        Sfx.tap(getContext());
        Fx.small(getContext());
        petCount++;
        // a veces cuenta algo de si mismo (siempre la primera vez que lo tocas)
        if (now > bubbleUntil && (petCount == 1 || rnd.nextInt(100) < 30)) showBubble(loreLine(), now);
        invalidate();
    }

    /** Bocadillo con texto pixelado: se dibuja a baja resolucion y luego se amplia sin suavizar. */
    private void showBubble(String text, long now) {
        List<String> lines = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : text.split(" ")) {
            if (cur.length() > 0 && cur.length() + 1 + w.length() > 22) { lines.add(cur.toString()); cur.setLength(0); }
            if (cur.length() > 0) cur.append(' ');
            cur.append(w);
        }
        if (cur.length() > 0) lines.add(cur.toString());
        Paint f = new Paint();
        f.setColor(0xFF10182B);
        int maxW = 0;
        for (String l : lines) maxW = Math.max(maxW, PixelFont.width(l));
        int lh = PixelFont.H + 1, bw = maxW + 10, bh = lines.size() * lh + 6;
        Bitmap b = Bitmap.createBitmap(bw, bh + 4, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint q = new Paint();
        q.setColor(0xFF10182B);                                  // borde con esquinas en escalon
        c.drawRect(1, 0, bw - 1, bh, q);
        c.drawRect(0, 1, bw, bh - 1, q);
        q.setColor(0xFFFFFFFF);
        c.drawRect(2, 1, bw - 2, bh - 1, q);
        c.drawRect(1, 2, bw - 1, bh - 2, q);
        q.setColor(0xFF10182B);                                  // piquito
        c.drawRect(bw / 2f - 2, bh - 1, bw / 2f + 2, bh + 1, q);
        c.drawRect(bw / 2f - 1, bh + 1, bw / 2f + 1, bh + 3, q);
        q.setColor(0xFFFFFFFF);
        c.drawRect(bw / 2f - 1, bh - 1, bw / 2f + 1, bh + 1, q);
        for (int i = 0; i < lines.size(); i++) PixelFont.draw(c, lines.get(i), 5, 2 + i * lh, 1, f);
        bubbleBmp = b;
        bubbleUntil = now + 4500;
    }

    private static final String[] MINI_HEART = {".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."};

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        int w = getWidth(), h = getHeight();
        if (w == 0 || game == null) { postInvalidateOnAnimation(); return; }
        Context ctx = getContext();

        // fondo de casa
        // fondo (al deslizar, el viejo sale por un lado y el nuevo entra por el otro)
        float slide = slideStart > 0 ? Math.min(1f, (now - slideStart) / 260f) : 1f;
        float off = (1 - slide) * (1 - slide);
        // ---- camara: el mundo es el fondo (1 unidad = 1 pixel del fondo). El Digimon mide segun su etapa y la camara lo
        //      encuadra (un bebe se ve de cerca, uno grande de mas lejos); el pellizco multiplica ese zoom.
        Bitmap bgB = Data.homeBg(ctx, game.homeBg);
        int bgW = bgB != null ? bgB.getWidth() : 384, bgH = bgB != null ? bgB.getHeight() : 216;
        Data.Digi dg = game.hasPet() ? Data.digi(game.id) : null;
        float tr = tier(dg != null ? dg.stage : 2), bodyW = bgH * 0.20f * tr * (dg != null ? dg.size : 1);
        float cover = Math.max((float) w / bgW, (float) h / bgH) * 1.04f;
        // en pantalla crece con la raiz del tamano: se nota la evolucion pero los grandes siguen cabiendo
        // (la camara mira solo la etapa: el tamano propio de cada Digimon se nota frente al fondo)
        float zTarget = Math.max(cover, Math.min(cover * 6, h * 0.24f * (float) Math.sqrt(tr) / (bgH * 0.20f * tr) * zoomUser));
        zoomCur = zoomCur < 0 ? zTarget : zoomCur + (zTarget - zoomCur) * Math.min(1f, dt * 5f);
        float digiWX = bgW * walkX, groundWY = bgH * 0.88f;
        float camTX = Math.max(0, Math.min(bgW * zoomCur - w, digiWX * zoomCur - w / 2f));
        camX = camX < 0 ? camTX : camX + (camTX - camX) * Math.min(1f, dt * 2.5f);
        camX = Math.max(0, Math.min(bgW * zoomCur - w, camX));
        float camY = Math.max(0, Math.min(bgH * zoomCur - h, groundWY * zoomCur - h * 0.86f));
        float left = -camX, top = -camY;
        if (slide < 1f && prevBg >= 0) drawBg(c, prevBg, left - slideDir * w * (1 - off), top, zoomCur, now);
        drawBg(c, game.homeBg, left + (slide < 1f ? slideDir * w * off : 0), top, zoomCur, now);
        boolean dark = game.lightsOn == 0;
        float ground = top + groundWY * zoomCur;

        // muebles comprados en la tienda: pegados al fondo, se mueven con el
        Shop.drawDecor(ctx, c, left, top, zoomCur, bgW, bgH, px);
        // cacas: ahora estan en un sitio fijo de la casa (se mueven con el fondo); si quedan fuera de la pantalla,
        // un cartel de madera con flecha en ese borde avisa de que hay caca por ese lado
        Bitmap poop = Data.item(ctx, "poop");
        int offL = 0, offR = 0;
        float psz = bgH * 0.075f * zoomCur;                        // alto de una caca en pantalla
        for (int i = 0; i < Math.min(game.poops, 6); i++) {
            if (poop == null) break;
            float x = left + bgW * POOP_X[i] * zoomCur - psz / 2;
            if (x + psz < 0) { offL++; continue; }
            if (x > w) { offR++; continue; }
            float wob = (float) Math.sin(now / 300.0 + i) * 2;
            Data.draw(c, poop, new RectF(x, ground - psz + wob, x + psz, ground + wob), px);
        }
        if (offL > 0) poopSign(c, false, offL, w, ground, now);
        if (offR > 0) poopSign(c, true, offR, w, ground, now);

        // el Digimon
        boolean reacting = reaction != null && now < reactionUntil;
        boolean asleep = game.isAsleep();
        boolean sleepy = game.calling == 3;
        boolean dead = game.dead != 0;
        String anim;
        if (dead) anim = "idle";
        else if (reacting) anim = reaction;
        else if (asleep) anim = "sleep";
        else anim = now > pauseUntil ? "walk" : "idle";
        if (!reacting && !asleep && !dead && now > pauseUntil) {
            walkX += dir * dt * bodyW * 0.45f / bgW;     // anda a su ritmo: medio cuerpo por segundo
            if (walkX < 0.18f) { walkX = 0.18f; dir = 1; }
            if (walkX > 0.82f) { walkX = 0.82f; dir = -1; }
            if (rnd.nextInt(350) == 0) { pauseUntil = now + 1200 + rnd.nextInt(2500); if (rnd.nextBoolean()) dir = -dir; }
        }
        Bitmap b = game.hasPet() ? Data.frame(ctx, game.id, anim, now - start) : null;
        float cx = left + digiWX * zoomCur, bottom = ground;
        if (b != null) {
            Data.Placed pl = Data.place(ctx, game.id, b, cx, bottom, bodyW * zoomCur);
            float sc = pl.sc, bw = pl.body.width() * 1.2f, bh = pl.body.height() * 1.1f;
            p.setColor(0x33000000);
            c.drawOval(new RectF(cx - bw * 0.33f, bottom - bh * 0.05f, cx + bw * 0.33f, bottom + bh * 0.05f), p);
            px.setColorFilter(dead ? new ColorMatrixColorFilter(new float[]{.33f, .33f, .33f, 0, 0, .33f, .33f, .33f, 0, 0, .33f, .33f, .33f, 0, 0, 0, 0, 0, .8f, 0}) : null);
            c.save();
            boolean faceRight = reacting ? false : dir > 0;
            float[] j = dead ? new float[]{0, 1, 1} : juice(now, h);
            c.translate(0, -j[0]);
            c.scale(j[1], j[2], cx, bottom);
            if (faceRight != Data.facesRight(game.id)) c.scale(-1, 1, cx, 0);
            Data.draw(c, b, pl.dst, px);
            if (!dead && !asleep) Shop.drawAccessories(ctx, c, game.id, b, pl, px);   // gorros y demas, pegados a la cabeza (giran y saltan con el; para dormir se los quita)
            c.restore();
            petRect.set(pl.body.left - 10, pl.body.top, pl.body.right + 10, bottom);
            px.setColorFilter(null);
            float head = bottom - bh;
            // objeto que se come (cae y se va mordiendo)
            if (reacting && reactionItem != null) {
                Bitmap it = Data.item(ctx, reactionItem);
                if (it != null) {
                    float f = (now - reactionStart) / (float) (reactionUntil - reactionStart);
                    float isz = Math.max(1, Math.round(h * 0.13f / Math.max(it.getWidth(), it.getHeight())));
                    float iw = it.getWidth() * isz;
                    float ix = Math.max(6, cx - bw * 0.42f - iw);      // justo delante de la boca, sin solaparse
                    float iy = Math.min(bottom - bh * 0.5f, h * 0.1f + f * 3 * h * 0.4f);
                    int bites = (int) (f * 3);
                    if (bites < 3) {
                        c.save();
                        c.clipRect(ix, iy - it.getHeight() * isz, ix + it.getWidth() * isz * (1 - bites / 3f), iy);
                        Data.draw(c, it, new RectF(ix, iy - it.getHeight() * isz, ix + it.getWidth() * isz, iy), px);
                        c.restore();
                    }
                }
            }
            // cara de estado: la de una reaccion reciente manda; si no, llamada (enfurruñado -> furioso si le haces esperar) o enfermo (triste)
            int fc = now < faceUntil ? faceId
                    : game.calling != 0 && game.calling != 3 ? (game.callTimer > Game.CALL_TIMEOUT / 2 ? 4 : 3)
                    : game.sick != 0 ? 2 : -1;
            if (!dead && fc >= 0 && !asleep) statusFace(c, fc, cx + bw * 0.35f, head, now);
            if (sleepy && !asleep && fc < 0) bubble(c, cx + bw * 0.35f, head, "Zz?", 0xFF3949AB, now);
            if (asleep) zz(c, cx + bw * 0.3f, head, now);
            if (dead) bubble(c, cx, head, "RIP", 0xFF555555, 0);
        }
        // corazones de los mimos
        float hc = Math.max(2, Math.round(h / 70f));
        for (int i = hearts.size() - 1; i >= 0; i--) {
            float[] hh = hearts.get(i);
            float f = (now - hh[2]) / 1300f;
            if (f < 0) continue;
            if (f > 1) { hearts.remove(i); continue; }
            float hx = hh[0] + (float) Math.sin(f * 9 + i) * hc * 2, hy = hh[1] - f * h * 0.35f;
            int alpha = (int) (255 * (1 - f));
            for (int yy = 0; yy < 6; yy++) for (int xx = 0; xx < 7; xx++) {
                if (MINI_HEART[yy].charAt(xx) != '#') continue;
                p.setColor((alpha << 24) | (yy == 1 && xx == 1 ? 0xFFFFFF : 0xFF4D7A));
                c.drawRect(hx + xx * hc, hy + yy * hc, hx + (xx + 1) * hc, hy + (yy + 1) * hc, p);
            }
        }
        // bocadillo con lore
        if (bubbleBmp != null && now < bubbleUntil && game.hasPet()) {
            float sc = Math.max(2, (float) Math.floor(Math.min(Math.min(w * 0.92f / bubbleBmp.getWidth(), h * 0.45f / bubbleBmp.getHeight()), 1.75f * getResources().getDisplayMetrics().density)));
            float bw2 = bubbleBmp.getWidth() * sc, bh2 = bubbleBmp.getHeight() * sc;
            float bx = Math.max(4, Math.min(w - bw2 - 4, petRect.centerX() - bw2 / 2)), by = Math.max(4, petRect.top - bh2);
            Data.draw(c, bubbleBmp, new RectF(bx, by, bx + bw2, by + bh2), px);
        }
        if (dark) { p.setColor(0xB005081A); c.drawRect(0, 0, w, h, p); if (asleep) zz(c, cx + h * 0.1f, h * 0.45f, now); }
        postInvalidateOnAnimation();
    }

    // donde cae cada caca en la casa (fraccion del ancho del fondo), repartidas para que no se amontonen
    private static final float[] POOP_X = {0.80f, 0.32f, 0.64f, 0.16f, 0.90f, 0.48f};

    /** Cartel de madera con la caca dibujada y la flecha hacia el lado donde esta; con varias, un numero. */
    private void poopSign(Canvas c, boolean right, int n, int w, float ground, long now) {
        Bitmap sign = Data.item(getContext(), "poop_arrow");
        if (sign == null) return;
        float dens = getResources().getDisplayMetrics().density;
        float sw = 64 * dens, sh = sw * sign.getHeight() / sign.getWidth();
        float bob = (float) Math.sin(now / 220.0) * 4 * dens;            // empuja hacia su lado, como llamando
        float x = right ? w - sw - 6 * dens + bob : 6 * dens - bob, y = ground - sh - 30 * dens;
        Paint q = new Paint();
        q.setFilterBitmap(false);                                        // cartel pixel art nitido
        c.save();
        if (!right) c.scale(-1, 1, x + sw / 2, 0);                       // al otro lado, el cartel mira a la izquierda
        c.drawBitmap(sign, null, new RectF(x, y, x + sw, y + sh), q);
        c.restore();
        if (n > 1) {
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setTextSize(13 * dens); t.setTypeface(Theme.font()); t.setColor(0xFFFFFFFF);
            t.setShadowLayer(3 * dens, 0, 1 * dens, 0xFF000000);
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText("×" + n, x + sw / 2, y - 3 * dens, t);
        }
    }

    /** Fondo n animado con la camara (esquina en left/top, cada pixel del fondo mide sc). */
    private void drawBg(Canvas c, int n, float left, float top, float sc, long now) {
        Bitmap bg = Data.homeBg(getContext(), n);
        if (bg == null) return;
        int k = Math.max(1, Data.homeBgCount(getContext()));
        BgFx.draw(c, ((n % k) + k) % k, bg, left, top, sc, now);
    }

    private void statusFace(Canvas c, int f, float x, float y, long now) {
        Bitmap b = Data.item(getContext(), "status_" + f);
        if (b == null) return;
        float sc = Math.max(2, Math.round(getHeight() * 0.13f / b.getHeight()));
        float w = b.getWidth() * sc, hh = b.getHeight() * sc;
        float bob = (float) Math.round(Math.abs(Math.sin(now / 220.0)) * 2) * sc;      // saltito en pixeles enteros
        float l = Math.min(getWidth() - w - 4, Math.max(4, x - w / 2)), t0 = Math.max(4, y - hh - bob);
        Data.draw(c, b, new RectF(l, t0, l + w, t0 + hh), px);
    }

    private void bubble(Canvas c, float x, float y, String s, int color, long now) {
        float r = getHeight() * 0.06f;
        float yy = y - r - (float) Math.abs(Math.sin(now / 200.0)) * r * 0.3f;
        p.setColor(Color.WHITE);
        c.drawCircle(x, yy, r, p);
        path.reset(); path.moveTo(x - r * 0.3f, yy + r * 0.8f); path.lineTo(x - r * 0.6f, yy + r * 1.5f); path.lineTo(x + r * 0.2f, yy + r * 0.9f); path.close();
        c.drawPath(path, p);
        t.setColor(color);
        t.setTextSize(s.length() > 1 ? r * 0.75f : r * 1.4f);
        c.drawText(s, x, yy + t.getTextSize() * 0.36f, t);
    }

    private void zz(Canvas c, float x, float y, long now) {
        t.setColor(Color.WHITE);
        for (int i = 0; i < 3; i++) {
            float ph = (now / 1600f + i / 3f) % 1f;
            t.setTextSize(getHeight() * (0.05f + 0.02f * i));
            t.setAlpha((int) (255 * (1 - ph)));
            c.drawText("z", x + ph * 40, y - ph * getHeight() * 0.15f, t);
        }
        t.setAlpha(255);
    }
}
