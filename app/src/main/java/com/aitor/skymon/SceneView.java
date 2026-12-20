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
import android.view.View;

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

    private float walkX = 0.5f;
    private int dir = -1;
    private long pauseUntil;
    // reaccion en curso (comer, ganar...) y objeto que cae
    private String reaction;
    private String reactionItem;
    private long reactionStart, reactionUntil;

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
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (now - last) / 1000f);
        last = now;
        int w = getWidth(), h = getHeight();
        if (w == 0 || game == null) { postInvalidateOnAnimation(); return; }
        Context ctx = getContext();

        // fondo de casa
        Bitmap bg = Data.homeBg(ctx, game.homeBg);
        if (bg != null) {
            float sc = Math.max((float) w / bg.getWidth(), (float) h / bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            c.drawBitmap(bg, new Rect(0, 0, bg.getWidth(), bg.getHeight()), new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), px);
        }
        boolean dark = game.lightsOn == 0;
        float ground = h * 0.86f;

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
            if (faceRight) c.scale(-1, 1, cx, 0);
            c.drawBitmap(b, new Rect(0, 0, b.getWidth(), b.getHeight()), new RectF(cx - bw / 2, bottom - bh, cx + bw / 2, bottom), px);
            c.restore();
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
        if (dark) { p.setColor(0xB005081A); c.drawRect(0, 0, w, h, p); if (asleep) zz(c, cx + h * 0.1f, h * 0.45f, now); }
        postInvalidateOnAnimation();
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
