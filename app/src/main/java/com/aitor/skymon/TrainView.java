package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * Entrenamiento igual que en el vpet: 1) circulo de puntos que se encienden y apagan (mas puntos = flecha mas lenta),
 * 2) la flecha va de lado a lado sobre columnas cuyo orden depende de la etapa; un toque = potencia 1..4.
 */
public class TrainView extends View {
    interface Listener { void onResult(int power); }

    static final int[][] LAYOUT = {
            {4, 3, 3, 2, 2, 2, 1, 1},   // bebes
            {1, 2, 3, 4, 3, 2, 1, 1},   // infantil
            {1, 1, 2, 2, 2, 3, 3, 4},   // adulto
            {2, 1, 3, 1, 4, 1, 2, 3},   // perfecto
            {1, 3, 1, 2, 1, 4, 1, 2},   // definitivo y super
    };
    private static final int[] COLOR = {0, 0xFF3B7BFF, 0xFF2EC27E, 0xFFFFC93C, 0xFFFF5A3C};
    private static final int[] DOT_COLORS = {0xFFFF5A3C, 0xFFFF8A2B, 0xFFFFC93C, 0xFF8BE04F, 0xFF2EC27E, 0xFF2DB6FF, 0xFF3B7BFF, 0xFFA05BFF};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint px = new Paint();
    private final Path arrow = new Path();
    private final float d;
    private final int stage, digiId;
    private Listener listener;
    private int phase = 0, dots = 0, chosen = -1;
    private long phaseStart = SystemClock.uptimeMillis();

    public TrainView(Context c, int stage, int digiId) {
        super(c);
        this.stage = stage; this.digiId = digiId;
        d = c.getResources().getDisplayMetrics().density;
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextAlign(Paint.Align.CENTER);
        px.setFilterBitmap(false);
    }

    void setListener(Listener l) { listener = l; }

    private int[] layout() { return LAYOUT[stage < 2 ? 0 : (stage > 5 ? 4 : stage - 1)]; }

    /** Numero de X encendidas: salta al azar (3, 4, 2, 1, 7...) en vez de contar seguido. */
    private int currentDots() {
        long slot = (SystemClock.uptimeMillis() - phaseStart) / 170;
        int prev = -1, v = 0;
        for (long s = Math.max(0, slot - 1); s <= slot; s++) {
            long x = (s + 1) * 0x9E3779B97F4A7C15L ^ seed;
            x ^= (x >>> 31); x *= 0xBF58476D1CE4E5B9L; x ^= (x >>> 29);
            v = (int) ((x >>> 33) % 8) + 1;
            if (v == prev) v = v % 8 + 1;                  // nunca repite el mismo numero dos veces seguidas
            prev = v;
        }
        return v;
    }
    private final long seed = new java.util.Random().nextLong();

    private float markerPos() {
        long pass = 450 + dots * 130L;
        long tt = (SystemClock.uptimeMillis() - phaseStart) % (2 * pass);
        float v = tt < pass ? tt / (float) pass : (2 * pass - tt) / (float) pass;
        return Math.min(0.999f, v);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_DOWN) return true;
        if (phase == 0) {
            dots = currentDots();
            phase = 1; phaseStart = SystemClock.uptimeMillis();
            Fx.small(getContext());
            Sfx.tap(getContext());
        } else if (phase == 1) {
            int[] L = layout();
            chosen = Math.min(L.length - 1, (int) (markerPos() * L.length));
            phase = 2; phaseStart = SystemClock.uptimeMillis();
            final int power = L[chosen];
            if (power == 4) { Sfx.fanfare(getContext()); Fx.large(getContext()); }
            else { Sfx.tap(getContext()); if (power == 3) Fx.medium(getContext()); else Fx.small(getContext()); }
            postDelayed(() -> { if (listener != null) listener.onResult(power); }, 1200);
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        p.setColor(0xF0101828);
        c.drawRoundRect(new RectF(0, 0, w, h), 24 * d, 24 * d, p);
        t.setColor(0xFFFFFFFF);
        t.setTextSize(20 * d);
        if (phase == 0) {
            int n = currentDots();
            c.drawText("Velocidad: toca para fijarla", w / 2f, 40 * d, t);
            float cx = w / 2f, cy = h / 2f + 10 * d, r = Math.min(w, h) * 0.28f;
            for (int i = 0; i < 8; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 4;
                float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
                // X en pixel art: 5x5 casillas
                float cell = 6 * d;
                p.setColor(i < n ? DOT_COLORS[i] : 0xFF2A3550);
                for (int k = 0; k < 5; k++) {
                    c.drawRect(x + (k - 2.5f) * cell, y + (k - 2.5f) * cell, x + (k - 1.5f) * cell, y + (k - 1.5f) * cell, p);
                    c.drawRect(x + (1.5f - k) * cell, y + (k - 2.5f) * cell, x + (2.5f - k) * cell, y + (k - 1.5f) * cell, p);
                }
            }
            t.setTextSize(44 * d);
            c.drawText(String.valueOf(n), cx, cy + 16 * d, t);
            t.setTextSize(13 * d); t.setColor(0xFF9FB3D9);
            c.drawText("más X = flecha más lenta", w / 2f, h - 18 * d, t);
            postInvalidateOnAnimation();
            return;
        }
        int[] L = layout();
        c.drawText(phase == 1 ? "¡Toca para golpear!" : resultText(L[chosen]), w / 2f, 40 * d, t);
        // el Digimon arriba a la izquierda
        Bitmap b = Data.frame(getContext(), digiId, phase == 2 ? "attack" : "idle", SystemClock.uptimeMillis());
        if (b != null) {
            Data.Placed pl = Data.place(getContext(), digiId, b, 60 * d, 124 * d, 64 * d);
            c.save();
            if (Data.facesRight(digiId)) c.scale(-1, 1, 60 * d, 0);      // mira hacia las columnas igual que el resto
            Data.draw(c, b, pl.dst, px);
            c.restore();
        }
        float x0 = 20 * d, x1 = w - 20 * d, base = h - 24 * d, maxH = h - 170 * d;
        float cw = (x1 - x0) / L.length;
        int cur = (int) (markerPos() * L.length);
        for (int i = 0; i < L.length; i++) {
            float ch = maxH * L[i] / 4f;
            boolean lit = phase == 2 ? i == chosen : i == cur;
            p.setColor(lit ? 0xFFFFFFFF : COLOR[L[i]]);
            c.drawRoundRect(new RectF(x0 + i * cw + 4 * d, base - ch, x0 + (i + 1) * cw - 4 * d, base), 8 * d, 8 * d, p);
        }
        if (phase == 1) {
            float mx = x0 + (x1 - x0) * markerPos(), ay = base - maxH - 30 * d;
            arrow.reset();
            arrow.moveTo(mx - 14 * d, ay); arrow.lineTo(mx + 14 * d, ay); arrow.lineTo(mx, ay + 20 * d); arrow.close();
            p.setColor(0xFFFFE066);
            c.drawPath(arrow, p);
        }
        if (phase == 1 || SystemClock.uptimeMillis() - phaseStart < 1300) postInvalidateOnAnimation();
    }

    private static String resultText(int pw) {
        switch (pw) { case 4: return "¡PERFECTO! ++fuerza"; case 3: return "¡Bien! +fuerza"; case 2: return "Regular"; default: return "Flojo…"; }
    }
}
