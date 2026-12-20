package com.aitor.skymon;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/** Boton estilo videojuego: baldosa con degradado, icono propio, brillo al pulsar y rebote. */
public class GameButton extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String icon, label;
    private final int top, bottom;
    private final float d;
    private long flashAt = -10000;
    private Runnable action;

    public GameButton(Context c, String icon, String label, int top, int bottom) {
        super(c);
        this.icon = icon; this.label = label; this.top = top; this.bottom = bottom;
        d = c.getResources().getDisplayMetrics().density;
        t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
        t.setColor(0xFFFFFFFF);
        setClickable(true);
    }

    void onPress(Runnable r) { action = r; }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                animate().scaleX(0.88f).scaleY(0.88f).setDuration(70).setInterpolator(null).start();
                return true;
            case MotionEvent.ACTION_UP:
                animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(new OvershootInterpolator(3f)).start();
                flashAt = SystemClock.uptimeMillis();
                invalidate();
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                Sfx.tap(getContext());
                if (action != null) action.run();
                return true;
            case MotionEvent.ACTION_CANCEL:
                animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = 18 * d;
        RectF box = new RectF(2 * d, 2 * d, w - 2 * d, h - 4 * d);
        // sombra inferior (efecto boton fisico)
        p.setShader(null); p.setColor(0x66000000);
        c.drawRoundRect(new RectF(box.left, box.top + 4 * d, box.right, box.bottom + 3 * d), r, r, p);
        p.setShader(new LinearGradient(0, box.top, 0, box.bottom, top, bottom, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, r, r, p);
        p.setShader(null);
        // brillo de cristal arriba
        p.setColor(0x26FFFFFF);
        c.drawRoundRect(new RectF(box.left + 4 * d, box.top + 3 * d, box.right - 4 * d, box.top + h * 0.38f), r * 0.8f, r * 0.8f, p);
        // icono y texto
        float is = Math.min(w, h) * 0.52f;
        Icons.draw(c, icon, new RectF(w / 2 - is / 2, box.top + 6 * d, w / 2 + is / 2, box.top + 6 * d + is));
        t.setTextSize(12 * d);
        c.drawText(label, w / 2, box.bottom - 9 * d, t);
        // destello al pulsar
        long since = SystemClock.uptimeMillis() - flashAt;
        if (since < 350) {
            float a = 1 - since / 350f;
            p.setColor((int) (a * 150) << 24 | 0xFFFFFF);
            c.drawRoundRect(box, r, r, p);
            postInvalidateOnAnimation();
        }
    }
}
