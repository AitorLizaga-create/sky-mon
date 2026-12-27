package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

/**
 * Barra de vida de los combates, al estilo que dibujo Aitor: retrato con marco, nombre y HP en dorado,
 * barra naranja por segmentos con marco de bronce y, debajo, una barra fina opcional (especial, carga...).
 * Con right = true va en espejo (retrato a la derecha, se vacia desde la derecha) para el rival.
 * Mide 24 "pixeles" (u) de alto; el ancho lo das tu.
 */
final class HpBar {
    private HpBar() {}

    private static final Paint P = new Paint();
    private static final Paint IMG = new Paint();
    static { IMG.setFilterBitmap(false); }

    static float height(float u) { return 24 * u; }

    /**
     * @param id      Digimon (retratos/<id>.png); si no hay retrato se dibuja la Sombra
     * @param frac    vida que queda (0..1)
     * @param lag     vida "de antes" que se va vaciando en blanco (0..1, >= frac)
     * @param sub     barra fina de abajo (0..1), o < 0 para no dibujarla
     */
    static void draw(Canvas c, Context ctx, Paint t, float x, float y, float w, float u, int id, String name,
                     int hp, int max, float frac, float lag, float sub, boolean right, long now) {
        x = Math.round(x / u) * u; y = Math.round(y / u) * u; w = Math.round(w / u) * u;
        float ph = 24 * u, pw = ph * 36 / 39f;
        // retrato
        float pl = right ? x + w - pw : x;
        Bitmap b = id >= 0 ? Data.bitmap(ctx, "retratos/" + id + ".png") : null;   // la cara, sacada de su sprite
        if (b != null) {
            P.setStyle(Paint.Style.FILL); P.setShader(null);
            P.setColor(0xFF2A1408); c.drawRect(pl, y, pl + pw, y + ph, P);                  // marco de bronce como la barra
            P.setColor(0xFFA8642E); c.drawRect(pl + u, y + u, pl + pw - u, y + ph - u, P);
            P.setColor(0xFFE3BC95); c.drawRect(pl + u, y + u, pl + pw - u, y + 2 * u, P);
            P.setColor(0xFF1C2232); c.drawRect(pl + 2 * u, y + 2 * u, pl + pw - 2 * u, y + ph - 2 * u, P);
            P.setColor(0xFF283046); c.drawRect(pl + 2 * u, y + 2 * u, pl + pw - 2 * u, y + ph * 0.5f, P);
            float side = Math.min(pw, ph) - 4 * u;
            float ix = pl + (pw - side) / 2, iy = y + (ph - side) / 2;
            c.save(); c.clipRect(pl + 2 * u, y + 2 * u, pl + pw - 2 * u, y + ph - 2 * u);
            if (Data.facesRight(id) == right) c.scale(-1, 1, pl + pw / 2, 0);              // cada uno mira hacia el centro
            c.drawBitmap(b, null, new RectF(ix, iy, ix + side, iy + side), IMG);
            c.restore();
        } else portraitShadow(c, pl, y, pw, ph, u, now);
        // zona de la barra
        float bl = right ? x : x + pw + u, br = right ? x + w - pw - u : x + w;
        float bw = br - bl, bt = y + 12 * u, bh = 8 * u;
        // nombre y HP
        t.setStyle(Paint.Style.FILL);
        t.setTextSize(7 * u); t.setColor(0xFFF0B83A);
        t.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
        c.drawText(name.toUpperCase(), right ? br - 2 * u : bl + 2 * u, bt - 3 * u, t);
        t.setTextSize(4.5f * u); t.setColor(0xFFE8B040);
        t.setTextAlign(right ? Paint.Align.LEFT : Paint.Align.RIGHT);
        float hx = right ? bl + 2 * u : br - 2 * u;
        c.drawText("HP", hx, bt - 8 * u, t);
        c.drawText(Math.max(0, hp) + "/" + max, hx, bt - 3 * u, t);
        t.setTextAlign(Paint.Align.CENTER);
        // marco de bronce
        boolean thin = sub >= 0;
        float fh = bh + (thin ? 4 * u : 0);
        P.setStyle(Paint.Style.FILL); P.setShader(null);
        P.setColor(0xFF2A1408); c.drawRect(bl - u, bt - u, br + u, bt + fh + u, P);
        P.setColor(0xFFA8642E); c.drawRect(bl, bt, br, bt + fh, P);
        P.setColor(0xFFE3BC95); c.drawRect(bl + u, bt, br - u, bt + u, P);
        P.setColor(0xFF744325); c.drawRect(bl, bt + fh - u, br, bt + fh, P);
        // remate con su rombo, en la punta de fuera
        float cx0 = right ? bl - u : br - 2 * u;
        P.setColor(0xFFC07A3A); c.drawRect(cx0, bt - u, cx0 + 3 * u, bt + fh + u, P);
        P.setColor(0xFFE3BC95); c.drawRect(cx0 + u, bt + u, cx0 + 2 * u, bt + 2 * u, P); c.drawRect(cx0 + u, bt + fh - 2 * u, cx0 + 2 * u, bt + fh - u, P);
        // barra de vida por segmentos
        float il = right ? bl + 2 * u : bl + u, ir = right ? br - u : br - 2 * u, it = bt + u, ib = bt + bh - u, iw = ir - il;
        P.setColor(0xFF6A2F29); c.drawRect(il, it, ir, ib, P);
        float wf = Math.round(iw * clamp(frac) / u) * u, wl = Math.round(iw * clamp(Math.max(lag, frac)) / u) * u;
        if (wl > wf) { P.setColor(0xFFFFE8C8); rect(c, il, ir, wf, wl, it, ib, right); }
        boolean low = frac < 0.25f && (now / 220) % 2 == 0;
        if (wf > 0) {
            P.setColor(low ? 0xFFFFD060 : 0xFFEF9E28); rect(c, il, ir, 0, wf, it, ib, right);
            P.setColor(0xFFFFC868); rect(c, il, ir, 0, wf, it, it + u, right);
            P.setColor(0xFFF8B048); rect(c, il, ir, 0, wf, it + u, it + 2 * u, right);
            P.setColor(0xFFEA5616); rect(c, il, ir, 0, wf, ib - u, ib, right);
            P.setColor(0xFFC8501A);
            for (int i = 1; i < 11; i++) {
                float off = Math.round(iw * i / 11f / u) * u;
                if (off < wf) { float sx = right ? ir - off - u : il + off; c.drawRect(sx, it, sx + u, ib, P); }
            }
        }
        if (thin) {                                                         // barra fina
            float ft = bt + bh, fb = ft + 2 * u, ws = Math.round(iw * clamp(sub) / u) * u;
            P.setColor(0xFF65302C); c.drawRect(il, ft, ir, fb, P);
            boolean full = sub >= 1;
            P.setColor(full && (now / 160) % 2 == 0 ? 0xFFFFB040 : 0xFFC63B1E); rect(c, il, ir, 0, ws, ft, fb, right);
            P.setColor(full ? 0xFFFFE0A0 : 0xFFF07028); rect(c, il, ir, 0, ws, ft, ft + u, right);
        }
    }

    private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }

    /** Rectangulo de la barra entre a y b (medido desde el lado que se llena). */
    private static void rect(Canvas c, float il, float ir, float a, float b, float t0, float b0, boolean right) {
        if (right) c.drawRect(ir - b, t0, ir - a, b0, P); else c.drawRect(il + a, t0, il + b, b0, P);
    }

    /** La Sombra no tiene retrato dibujado: marco igual y la Sombra encuadrada de cintura para arriba. */
    private static void portraitShadow(Canvas c, float l, float t, float w, float h, float u, long now) {
        P.setStyle(Paint.Style.FILL); P.setShader(null);
        P.setColor(0xFF5A5048); c.drawRect(l, t, l + w, t + h, P);
        P.setColor(0xFF2A2632); c.drawRect(l + u, t + u, l + w - u, t + h - u, P);
        P.setColor(0xFF3A2A52); c.drawRect(l + 2 * u, t + 2 * u, l + w - 2 * u, t + h - 2 * u, P);   // fondo morado
        P.setColor(0xFF4C3868); c.drawRect(l + 2 * u, t + 2 * u, l + w - 2 * u, t + h * 0.45f, P);
        c.save();
        c.clipRect(l + 2 * u, t + 2 * u, l + w - 2 * u, t + h - 2 * u);
        ShadowFx.draw(c, l + w * 0.42f, t + h * 1.55f, h * 2.3f, now, 255, 0, false, false);   // cabeza en el centro, mirando al jugador
        c.restore();
    }
}
