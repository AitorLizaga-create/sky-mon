package com.aitor.skymon;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.HashMap;
import java.util.Map;

/** Boton estilo pantalla de digivice: fondo oscuro, icono pixelado blanco; al pulsarlo se vuelve azul. */
public class PixelButton extends View {
    static final Map<String, int[]> P = new HashMap<>();
    static {
        P.put("status", new int[]{0x0, 0x7ffe, 0x7ffe, 0x3c0, 0x3ffc, 0x4002, 0x47e2, 0x4852, 0x4892, 0x4912, 0x47e2, 0x4002, 0x4002, 0x3ffc, 0x0, 0x0});
        P.put("food", new int[]{0x0, 0x30, 0x48, 0x3e8, 0xff0, 0x1ff8, 0x3dfc, 0x3bfc, 0x3ffc, 0x3ff8, 0x1ff0, 0xfc0, 0x1800, 0x2400, 0x2400, 0x1800});
        P.put("train", new int[]{0x0, 0x0, 0x0, 0x300c, 0x300c, 0x700e, 0x700e, 0x7ffe, 0x7ffe, 0x700e, 0x700e, 0x300c, 0x300c, 0x0, 0x0, 0x0});
        P.put("battle", new int[]{0x0, 0x6006, 0x700e, 0x381c, 0x1c38, 0xe70, 0x7e0, 0x3c0, 0x3c0, 0x7e0, 0xe70, 0x3c3c, 0x381c, 0x6006, 0x6006, 0x0});
        P.put("clean", new int[]{0x0, 0x0, 0x80, 0x180, 0x3c0, 0x7e0, 0x3c0, 0xff0, 0x1ff8, 0xff0, 0x3ffc, 0x7ffe, 0x7ffe, 0x3ffc, 0x0, 0x0});
        P.put("light", new int[]{0x0, 0x0, 0x2184, 0x1428, 0x810, 0x990, 0xa50, 0x990, 0x420, 0x240, 0x3c0, 0x240, 0x3c0, 0x180, 0x0, 0x0});
        P.put("heal", new int[]{0x0, 0x0, 0x3ffc, 0x4002, 0x43c2, 0x43c2, 0x4ff2, 0x4ff2, 0x43c2, 0x43c2, 0x4002, 0x3ffc, 0x0, 0x0, 0x0, 0x0});
        P.put("album", new int[]{0x0, 0x0, 0x0, 0x7e7e, 0x4182, 0x5dba, 0x4182, 0x5dba, 0x4182, 0x5dba, 0x4182, 0x7e7e, 0xc0, 0x0, 0x0, 0x0});
        P.put("online", new int[]{0x0, 0x0, 0x300c, 0x781e, 0x781e, 0x324c, 0x342c, 0x7a5e, 0xfc3f, 0xfc3f, 0xb42d, 0x300c, 0x300c, 0x4812, 0x4812, 0x0});
        P.put("alert", new int[]{0x0, 0x180, 0x3c0, 0x7e0, 0x660, 0xe70, 0xe70, 0x1e78, 0x1e78, 0x3e7c, 0x3ffc, 0x7e7e, 0x7e7e, 0xffff, 0x0, 0x0});
    }

    private static final int BG = 0xFF0B1222, EDGE = 0xFF26324D, BLUE = 0xFF3D9BFF, BLUE_BG = 0xFF0F2A55;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), px = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] icon;
    private final String label;
    private final float d;
    private boolean pressed;
    private long releasedAt = -10000;
    private Runnable action;
    private boolean alert;            // parpadea en rojo (llamadas)

    public PixelButton(Context c, String icon, String label) {
        super(c);
        this.icon = P.get(icon);
        this.label = label;
        d = c.getResources().getDisplayMetrics().density;
        t.setTextAlign(Paint.Align.CENTER);
        t.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        t.setTextSize(10.5f * d);
        t.setLetterSpacing(0.05f);
        glow.setMaskFilter(new BlurMaskFilter(10 * d, BlurMaskFilter.Blur.NORMAL));
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    void onPress(Runnable r) { action = r; }
    void setAlert(boolean on) { if (alert != on) { alert = on; invalidate(); } }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN: pressed = true; invalidate(); return true;
            case MotionEvent.ACTION_CANCEL: pressed = false; invalidate(); return true;
            case MotionEvent.ACTION_UP:
                pressed = false; releasedAt = SystemClock.uptimeMillis(); invalidate();
                if (e.getX() >= 0 && e.getY() >= 0 && e.getX() <= getWidth() && e.getY() <= getHeight()) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    if (action != null) action.run();
                }
                return true;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis();
        float fade = Math.max(0, 1 - (now - releasedAt) / 350f);     // el azul se apaga poco a poco al soltar
        float blue = pressed ? 1 : fade;
        boolean blink = alert && (now / 450) % 2 == 0;
        int fg = blink ? 0xFFFF5A5A : mix(0xFFFFFFFF, BLUE, blue);
        RectF r = new RectF(2 * d, 2 * d, w - 2 * d, h - 2 * d);
        if (blue > 0 || blink) {
            glow.setColor(blink ? 0x88FF3B3B : (((int) (0x99 * blue)) << 24) | (BLUE & 0xFFFFFF));
            c.drawRoundRect(r, 14 * d, 14 * d, glow);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(mix(BG, BLUE_BG, blue));
        c.drawRoundRect(r, 14 * d, 14 * d, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f * d);
        p.setColor(blink ? 0xFFFF5A5A : mix(EDGE, BLUE, blue));
        c.drawRoundRect(r, 14 * d, 14 * d, p);
        // icono 16x16 pixel a pixel
        float cell = Math.min((w - 20 * d) / 16f, (h - 26 * d) / 16f);
        cell = Math.max(1, (float) Math.floor(cell));
        float ox = (w - cell * 16) / 2f, oy = 7 * d + (pressed ? 1.5f * d : 0);
        px.setColor(fg);
        if (icon != null)
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++)
                if (((icon[y] >> (15 - x)) & 1) == 1)
                    c.drawRect(ox + x * cell, oy + y * cell, ox + (x + 1) * cell + 0.5f, oy + (y + 1) * cell + 0.5f, px);
        t.setColor(blink ? 0xFFFF8A8A : mix(0xFFB8C4E0, BLUE, blue));
        c.drawText(label.toUpperCase(), w / 2f, h - 7 * d, t);
        if (blue > 0 && !pressed || alert) postInvalidateOnAnimation();
    }

    private static int mix(int a, int b, float k) {
        k = Math.max(0, Math.min(1, k));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * k) << 16) | ((int) (ag + (bg - ag) * k) << 8) | (int) (ab + (bb - ab) * k);
    }
}
