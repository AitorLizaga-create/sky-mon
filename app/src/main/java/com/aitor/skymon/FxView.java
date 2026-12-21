package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/** Animaciones a pantalla completa: eclosion del huevo y digievolucion (silueta que parpadea y destello). */
public class FxView extends View {
    interface Listener { void onDone(); }

    static final int HATCH = 0, EVOLVE = 1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint px = new Paint();
    private final int kind, from, to, egg;
    private final String title;
    private final long start = SystemClock.uptimeMillis();
    private final float d;
    private Listener listener;
    private boolean done;

    public FxView(Context c, int kind, int from, int to, int egg, String title) {
        super(c);
        this.kind = kind; this.from = from; this.to = to; this.egg = egg; this.title = title;
        d = c.getResources().getDisplayMetrics().density;
        px.setFilterBitmap(false);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
    }

    void setListener(Listener l) { listener = l; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN && SystemClock.uptimeMillis() - start > 2500) finish();
        return true;
    }

    private void finish() { if (!done) { done = true; if (listener != null) listener.onDone(); } }

    private void drawCentered(Canvas c, Bitmap b, float cx, float cy, float targetH, boolean white) {
        if (b == null) return;
        int[] bb = Data.bbox(b);                               // se centra lo visible: vale para sprites de cualquier lienzo
        float sc = targetH * 0.85f / Math.max(1, bb[3] - bb[1] + 1);
        float bw = b.getWidth() * sc, bh = b.getHeight() * sc;
        cy += (b.getHeight() / 2f - (bb[1] + bb[3] + 1) / 2f) * sc;
        cx += (b.getWidth() / 2f - (bb[0] + bb[2] + 1) / 2f) * sc;
        px.setColorFilter(white ? new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_ATOP) : null);
        Data.draw(c, b, new RectF(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2), px);
        px.setColorFilter(null);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        long el = SystemClock.uptimeMillis() - start;
        c.drawColor(0xFF0B1020);
        // rayos de luz girando
        p.setColor(0x22FFFFFF);
        c.save();
        c.rotate(el / 40f, w / 2f, h / 2f);
        for (int i = 0; i < 12; i++) {
            c.rotate(30, w / 2f, h / 2f);
            c.drawRect(w / 2f - 6 * d, -h, w / 2f + 6 * d, h / 2f, p);
        }
        c.restore();
        float cx = w / 2f, cy = h * 0.48f;
        if (kind == HATCH) {
            Bitmap eggB = Data.item(getContext(), String.format("egg_%02d", egg));
            if (el < 2600) {
                float wob = (float) Math.sin(el / (el > 1600 ? 40.0 : 120.0)) * (el / 2600f) * 14;
                c.save(); c.rotate(wob, cx, cy + h * 0.1f);
                drawCentered(c, eggB, cx, cy, h * 0.28f, false);
                c.restore();
            } else {
                if (el < 2900) { p.setColor(0xFFFFFFFF); c.drawRect(0, 0, w, h, p); }
                drawCentered(c, Data.frame(getContext(), to, "win", el), cx, cy, h * 0.24f, false);
                t.setTextSize(26 * d); t.setColor(0xFFFFE066);
                c.drawText("¡Ha nacido " + Data.name(to) + "!", cx, h * 0.78f, t);
            }
        } else {
            boolean showNew = el > 3600;
            if (!showNew) {
                boolean white = (el / (el > 2200 ? 90 : 220)) % 2 == 1;
                drawCentered(c, Data.sprite(getContext(), (el / 450) % 2 == 0 || el < 1200 ? from : to), cx, cy, h * 0.26f, white);
            } else {
                if (el < 3900) { p.setColor(0xFFFFFFFF); c.drawRect(0, 0, w, h, p); }
                drawCentered(c, Data.frame(getContext(), to, "win", el), cx, cy, h * 0.3f, false);
                t.setTextSize(22 * d); t.setColor(0xFFFFFFFF);
                c.drawText(Data.name(from) + "  →  " + Data.name(to), cx, h * 0.8f, t);
            }
            t.setTextSize(28 * d); t.setColor(0xFFFFE066);
            c.drawText(title, cx, h * 0.16f, t);
        }
        if (el > 7000) finish();
        if (!done) postInvalidateOnAnimation();
    }
}
