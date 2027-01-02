package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/**
 * Disquete pixel art de un hueco de backup. Vacio: apagado. Con Digimon: flota, brilla con un destello que lo cruza
 * y lleva el Digimon en la etiqueta. Si puede hacer Jogress con el tuyo, brilla en dorado.
 */
final class Floppy extends View {
    // 16x16: K borde, B cuerpo, H brillo del cuerpo, S metal, D ranura, L etiqueta, T sombra de la etiqueta
    private static final String[] ART = {
            "KKKKKKKKKKKKKK..",
            "KHBBKSSSSSSSKBK.",
            "KHBBKSSSDDSSKBBK",
            "KHBBKSSSDDSSKBBK",
            "KHBBKSSSDDSSKBBK",
            "KHBBKKKKKKKKKBBK",
            "KHBBBBBBBBBBBBBK",
            "KHKKKKKKKKKKKKBK",
            "KHKLLLLLLLLLLKBK",
            "KHKLLLLLLLLLLKBK",
            "KHKLLLLLLLLLLKBK",
            "KHKLLLLLLLLLLKBK",
            "KHKLLLLLLLLLLKBK",
            "KHKTTTTTTTTTTKBK",
            "KDBBBBBBBBBBBBDK",
            "KKKKKKKKKKKKKKKK"};

    private final float d;
    private final int slot;
    private int digi = -1;
    private boolean jogress;
    private final Paint p = new Paint(), g = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean pressed;

    Floppy(Context c, int slot) {
        super(c);
        this.slot = slot;
        d = c.getResources().getDisplayMetrics().density;
    }

    void set(int digiId, boolean canJogress) { digi = digiId; jogress = canJogress; invalidate(); }
    void setPressedLook(boolean on) { pressed = on; invalidate(); }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis();
        boolean full = digi >= 0;
        float ph = slot * 0.9f;
        float bob = full ? (float) Math.sin(now / 520.0 + ph) * 3 * d : 0;
        float cell = (float) Math.floor(Math.min(w, h) * 0.78f / 16f);
        if (cell < 1) cell = Math.min(w, h) * 0.78f / 16f;
        float size = cell * 16, ox = (w - size) / 2f, oy = (h - size) / 2f + bob + (pressed ? 2 * d : 0);
        // aura
        if (full) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(now / 380.0 + ph);
            int col = jogress ? 0xFFFFC83A : 0xFF3DD6FF;
            int a = (int) ((jogress ? 150 : 110) * pulse);
            float cx = w / 2f, cy = oy + size / 2f, rad = size * 0.78f;
            g.setShader(new RadialGradient(cx, cy, rad, (a << 24) | (col & 0xFFFFFF), col & 0xFFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rad, g);
            g.setShader(null);
        }
        // disquete
        int body = full ? 0xFF3E4452 : 0xFF2A2F3A, hi = full ? 0xFF5A6273 : 0xFF363C49, metal = full ? 0xFFC9CED8 : 0xFF6F7582,
                label = full ? 0xFFEDEDE4 : 0xFF4A505C, lsh = full ? 0xFFC8C8BE : 0xFF3F4550;
        if (pressed) { body = Theme.mix(body, 0xFF0F2A55, 0.6f); hi = Theme.mix(hi, 0xFF3D9BFF, 0.5f); }
        for (int y = 0; y < 16; y++)
            for (int x = 0; x < 16; x++) {
                char ch = ART[y].charAt(x);
                int col;
                switch (ch) {
                    case 'K': col = pressed ? 0xFF3D9BFF : 0xFF0A0D13; break;
                    case 'B': col = body; break;
                    case 'H': col = hi; break;
                    case 'S': col = metal; break;
                    case 'D': col = 0xFF14171E; break;
                    case 'L': col = label; break;
                    case 'T': col = lsh; break;
                    default: continue;
                }
                p.setColor(col);
                c.drawRect(ox + x * cell, oy + y * cell, ox + (x + 1) * cell + 0.5f, oy + (y + 1) * cell + 0.5f, p);
            }
        // etiqueta: el Digimon, o un "+" si esta vacio
        RectF lab = new RectF(ox + 3 * cell, oy + 8 * cell, ox + 13 * cell, oy + 14 * cell);
        if (full) {
            Bitmap sp = Data.sprite(getContext(), digi);
            if (sp != null) {
                int[] bb = Data.bbox(sp);
                Rect src = bb[2] > bb[0] ? new Rect(bb[0], bb[1], bb[2] + 1, bb[3] + 1) : new Rect(0, 0, sp.getWidth(), sp.getHeight());
                float k = Math.min(lab.width() * 0.9f / src.width(), lab.height() * 1.35f / src.height());
                float sw = src.width() * k, sh = src.height() * k;
                float cx = lab.centerX(), bottom = lab.bottom - cell * 0.3f;
                p.setFilterBitmap(false);
                c.save();
                c.clipRect(lab.left, oy + 5.5f * cell, lab.right, lab.bottom);
                if (Data.facesRight(digi)) { c.scale(-1, 1, cx, 0); }
                c.drawBitmap(sp, src, new RectF(cx - sw / 2, bottom - sh, cx + sw / 2, bottom), p);
                c.restore();
            }
            // destello que cruza el disquete cada pocos segundos
            float cyc = ((now + slot * 370L) % 2600) / 2600f;
            if (cyc < 0.35f) {
                float t = cyc / 0.35f, x0 = ox - size * 0.5f + t * size * 2f;
                c.save();
                c.clipRect(ox, oy, ox + size, oy + size);
                g.setShader(new LinearGradient(x0 - cell * 3, 0, x0 + cell * 3, 0, new int[]{0x00FFFFFF, 0x99FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
                c.rotate(20, ox + size / 2, oy + size / 2);
                c.drawRect(x0 - cell * 3, oy - size, x0 + cell * 3, oy + size * 2, g);
                g.setShader(null);
                c.restore();
            }
            // chispas pixel alrededor
            p.setColor(jogress ? 0xFFFFE27A : 0xFFBFF4FF);
            for (int i = 0; i < 3; i++) {
                float tt = ((now / 900f) + i * 0.33f + slot * 0.17f) % 1f;
                float a = (float) (i * 2.1 + slot), r = size * (0.55f + 0.1f * i);
                float sx = w / 2f + (float) Math.cos(a + tt * 2) * r, sy = oy + size / 2f + (float) Math.sin(a + tt * 2) * r * 0.8f - tt * 6 * d;
                float s2 = cell * (tt < 0.5f ? 1 : 0.6f);
                if ((int) (tt * 10) % 3 != 2) c.drawRect(sx, sy, sx + s2, sy + s2, p);
            }
            postInvalidateOnAnimation();
        } else {
            p.setColor(0xFF6F7582);
            float cx = lab.centerX(), cy = lab.centerY(), u = cell;
            c.drawRect(cx - u * 0.5f, cy - u * 2, cx + u * 0.5f, cy + u * 2, p);
            c.drawRect(cx - u * 2, cy - u * 0.5f, cx + u * 2, cy + u * 0.5f, p);
        }
    }
}
