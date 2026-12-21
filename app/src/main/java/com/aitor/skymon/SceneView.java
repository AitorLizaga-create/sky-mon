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

    public SceneView(Context c) {
        super(c);
        px.setFilterBitmap(false);
        t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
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
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY();
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (Math.abs(e.getX() - downX) > 12 * dens && Math.abs(e.getX() - downX) > Math.abs(e.getY() - downY))
                    getParent().requestDisallowInterceptTouchEvent(true);      // que el scroll no se lleve el gesto
                return true;
            case MotionEvent.ACTION_UP:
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
        // la "camara" sigue un poco al Digimon: el fondo se desplaza al lado contrario (suavizado)
        float targetPan = Math.max(-1f, Math.min(1f, (walkX - 0.435f) / 0.185f));
        pan += (targetPan - pan) * Math.min(1f, dt * 2.5f);
        if (slide < 1f && prevBg >= 0) drawBg(c, prevBg, w, h, -slideDir * w * (1 - off), now);
        drawBg(c, game.homeBg, w, h, slide < 1f ? slideDir * w * off : 0, now);
        boolean dark = game.lightsOn == 0;
        float ground = h * 0.86f;

        // muebles comprados en la tienda
        Shop.drawDecor(ctx, c, w, h, px);
        // cacas (sprite de caca del juego)
        Bitmap poop = Data.item(ctx, "poop");
        float ps = Math.max(1, Math.round(h * 0.12f / 16));
        for (int i = 0; i < Math.min(game.poops, 6); i++) {
            if (poop == null) break;
            float x = w - (i + 1) * (16 * ps + 6) - 8;
            float wob = (float) Math.sin(now / 300.0 + i) * 2;
            c.drawBitmap(poop, new Rect(0, 0, poop.getWidth(), poop.getHeight()), new RectF(x, ground - 16 * ps + wob, x + 16 * ps, ground + wob), px);
        }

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
            walkX += dir * dt * 0.06f;
            if (walkX < 0.25f) { walkX = 0.25f; dir = 1; }
            if (walkX > 0.62f) { walkX = 0.62f; dir = -1; }
            if (rnd.nextInt(350) == 0) { pauseUntil = now + 1200 + rnd.nextInt(2500); if (rnd.nextBoolean()) dir = -dir; }
        }
        Bitmap b = game.hasPet() ? Data.frame(ctx, game.id, anim, now - start) : null;
        float cx = w * walkX, bottom = ground + h * 0.02f;
        if (b != null) {
            float target = h * (0.24f + 0.03f * Math.min(game.stage(), 6));     // mas fuerte = mas grande
            float sc = Math.max(1, Math.round(target / b.getHeight()));
            float bw = b.getWidth() * sc, bh = b.getHeight() * sc;
            p.setColor(0x33000000);
            c.drawOval(new RectF(cx - bw * 0.33f, bottom - bh * 0.05f, cx + bw * 0.33f, bottom + bh * 0.05f), p);
            px.setColorFilter(dead ? new ColorMatrixColorFilter(new float[]{.33f, .33f, .33f, 0, 0, .33f, .33f, .33f, 0, 0, .33f, .33f, .33f, 0, 0, 0, 0, 0, .8f, 0}) : null);
            c.save();
            boolean faceRight = reacting ? false : dir > 0;
            float[] j = dead ? new float[]{0, 1, 1} : juice(now, h);
            c.translate(0, -j[0]);
            c.scale(j[1], j[2], cx, bottom);
            if (faceRight) c.scale(-1, 1, cx, 0);
            c.drawBitmap(b, new Rect(0, 0, b.getWidth(), b.getHeight()), new RectF(cx - bw / 2, bottom - bh, cx + bw / 2, bottom), px);
            if (!dead) Shop.drawAccessories(ctx, c, new RectF(cx - bw / 2, bottom - bh, cx + bw / 2, bottom), sc, px);
            c.restore();
            petRect.set(cx - bw * 0.4f, bottom - bh * 0.9f, cx + bw * 0.4f, bottom);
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
                        c.drawBitmap(it, new Rect(0, 0, it.getWidth(), it.getHeight()), new RectF(ix, iy - it.getHeight() * isz, ix + it.getWidth() * isz, iy), px);
                        c.restore();
                    }
                }
            }
            if (!dead && game.calling != 0 && game.calling != 3) bubble(c, cx + bw * 0.35f, head, "!", 0xFFE53935, now);
            if (sleepy && !asleep) bubble(c, cx + bw * 0.35f, head, "Zz?", 0xFF3949AB, now);
            if (asleep) zz(c, cx + bw * 0.3f, head, now);
            if (game.sick != 0) bubble(c, cx - bw * 0.45f, head, "+", 0xFF2E7D32, now);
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
            float sc = Math.max(2, (float) Math.floor(Math.min(Math.min(w * 0.92f / bubbleBmp.getWidth(), h * 0.45f / bubbleBmp.getHeight()), 2.6f * getResources().getDisplayMetrics().density)));
            float bw2 = bubbleBmp.getWidth() * sc, bh2 = bubbleBmp.getHeight() * sc;
            float bx = Math.max(4, Math.min(w - bw2 - 4, petRect.centerX() - bw2 / 2)), by = Math.max(4, petRect.top - bh2);
            c.drawBitmap(bubbleBmp, new Rect(0, 0, bubbleBmp.getWidth(), bubbleBmp.getHeight()), new RectF(bx, by, bx + bw2, by + bh2), px);
        }
        if (dark) { p.setColor(0xB005081A); c.drawRect(0, 0, w, h, p); if (asleep) zz(c, cx + h * 0.1f, h * 0.45f, now); }
        postInvalidateOnAnimation();
    }

    private float pan = 0;

    /** Fondo n animado, un 16 % mas ancho que la pantalla para poder desplazarlo con el Digimon. */
    private void drawBg(Canvas c, int n, int w, int h, float dx, long now) {
        Bitmap bg = Data.homeBg(getContext(), n);
        if (bg == null) return;
        int k = Math.max(1, Data.homeBgCount(getContext()));
        float sc = Math.max(w * 1.16f / bg.getWidth(), (float) h / bg.getHeight());
        float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
        float left = (w - bw) / 2 + dx - pan * (bw - w) / 2, top = (h - bh) / 2;
        BgFx.draw(c, ((n % k) + k) % k, bg, left, top, sc, now);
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
