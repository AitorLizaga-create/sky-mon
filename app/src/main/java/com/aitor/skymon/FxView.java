package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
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

    // ---- digievolucion con el escenario de colores: los fondos van cambiando de color cada vez mas rapido mientras el
    //      Digimon parpadea, y al revelarse se quedan en el color de su atributo; su nombre entra en un cartel.
    static final String[] EVO_BG = {"azul", "verde", "rojo", "amarillo", "morado", "cian", "naranja", "rosa", "turquesa", "lila", "gris"};

    private static String attrColor(int id) {
        Data.Digi g = Data.digi(id);
        String a = g != null ? g.attr : "";
        switch (a == null ? "" : a) {
            case "Vaccine": return "azul";
            case "Data": return "verde";
            case "Virus": return "rojo";
            case "Free": return "amarillo";
            default: return "morado";
        }
    }

    // los escenarios se cargan solo mientras dura la animacion (en 565 para gastar la mitad de memoria)
    private final java.util.HashMap<String, Bitmap> evoCache = new java.util.HashMap<>();

    private Bitmap evoBg(String name) {
        Bitmap b = evoCache.get(name);
        if (b != null || evoCache.containsKey(name)) return b;
        try (java.io.InputStream in = getContext().getAssets().open("evo/" + name + ".jpg")) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            b = android.graphics.BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) { b = null; }
        evoCache.put(name, b);
        return b;
    }

    /** Dibuja el escenario cubriendo la pantalla; devuelve {escala, izquierda, arriba} para colocar cosas sobre la plataforma. */
    private float[] drawStage(Canvas c, Bitmap b, int w, int h, int alpha, float zoom) {
        if (b == null) return new float[]{1, 0, 0};
        float sc = Math.max((float) w / b.getWidth(), (float) h / b.getHeight()) * zoom;
        float bw = b.getWidth() * sc, bh = b.getHeight() * sc, left = (w - bw) / 2, top = h - bh;     // la plataforma siempre abajo
        Paint q = new Paint(Paint.FILTER_BITMAP_FLAG);
        q.setAlpha(alpha);
        c.drawBitmap(b, null, new RectF(left, top, left + bw, top + bh), q);
        return new float[]{sc, left, top};
    }

    // ---- escenario 3D de digievolucion: 64 fotogramas renderizados del modelo (anillos de codigo y "EVOLUTION" girando,
    //      helice de ADN, lineas de luz en la pared). Se decodifica solo el fotograma que toca, reutilizando la memoria.
    private Bitmap frame3d;
    private int frame3dIdx = -1;

    private Bitmap evo3d(long el) {
        int k = (int) ((el / 62) % 64);
        if (k == frame3dIdx && frame3d != null) return frame3d;
        try (java.io.InputStream in = getContext().getAssets().open(String.format("evo3d/f%02d.jpg", k))) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            o.inMutable = true;
            if (frame3d != null) o.inBitmap = frame3d;
            frame3d = android.graphics.BitmapFactory.decodeStream(in, null, o);
            frame3dIdx = k;
        } catch (Exception e) { /* se queda el anterior */ }
        return frame3d;
    }

    private void drawEvolve(Canvas c, int w, int h, long el) {
        boolean showNew = el > 3600;
        boolean calm = Fx.reduceFlash(getContext());
        Bitmap bg = evo3d(el);
        float sc = bg != null ? Math.max((float) w / bg.getWidth(), (float) h / bg.getHeight()) : 1;
        float bh = bg != null ? bg.getHeight() * sc : h, top = (h - bh) / 2;
        if (bg != null) {
            float bw = bg.getWidth() * sc;
            Paint q = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(bg, null, new RectF((w - bw) / 2, top, (w + bw) / 2, top + bh), q);
        }
        float cx = w / 2f, ground = top + bh * 0.685f, bodyH = bh * 0.25f;
        // destello en el suelo, a sus pies
        float pulse = 0.6f + 0.4f * (float) Math.sin(el / 160.0);
        android.graphics.RadialGradient rg = new android.graphics.RadialGradient(cx, ground, bodyH * 0.9f,
                new int[]{Color.argb((int) (200 * pulse), 120, 255, 255), Color.argb(0, 40, 160, 255)}, null, android.graphics.Shader.TileMode.CLAMP);
        Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        gp.setShader(rg);
        c.save(); c.scale(1f, 0.28f, cx, ground);
        c.drawCircle(cx, ground, bodyH * 0.9f, gp);
        c.restore();
        // columna de luz mientras se transforma
        if (!showNew) {
            float k = Math.min(1f, el / 3000f);
            Paint lp = new Paint();
            lp.setShader(new android.graphics.LinearGradient(cx - bodyH * 0.45f, 0, cx + bodyH * 0.45f, 0,
                    new int[]{0x0060E0FF, Color.argb((int) (110 * k), 200, 250, 255), 0x0060E0FF}, null, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(cx - bodyH * 0.45f, 0, cx + bodyH * 0.45f, ground, lp);
            boolean white = !calm && (el / (el > 2200 ? 90 : 220)) % 2 == 1;
            int who = (el / 450) % 2 == 0 || el < 1200 ? from : to;
            drawOnStage(c, who, Data.sprite(getContext(), who), cx, ground, bodyH, white);
        } else {
            if (el < 3900) { p.setColor(calm ? 0x66FFFFFF : 0xFFFFFFFF); c.drawRect(0, 0, w, h, p); }
            float pop = Fx.backOut((el - 3600) / 450f);
            c.save();
            c.scale(0.6f + 0.4f * pop, 0.6f + 0.4f * pop, cx, ground);
            drawOnStage(c, to, Data.frame(getContext(), to, "win", el), cx, ground, bodyH * 1.05f, false);
            c.restore();
            nameBanner(c, w, h, el);
        }
        t.setTextSize(24 * d); t.setColor(0xFFFFE066);
        t.setShadowLayer(6 * d, 0, 2 * d, 0xAA000000);
        c.drawText(showNew ? Data.name(from) + "  →  " + Data.name(to) : title, cx, h * (showNew ? 0.93f : 0.12f), t);
        t.clearShadowLayer();
    }

    /** Cartel con el nombre: baja desde arriba con rebote. */
    private void nameBanner(Canvas c, int w, int h, long el) {
        if (el <= 3900) return;
        float cx = w / 2f, k = Fx.backOut((el - 3900) / 500f);
        String name = Data.name(to);
        t.setTextSize(34 * d);
        float tw = t.measureText(name) + 48 * d, bh = 66 * d;
        float y0 = -bh + (h * 0.14f + bh) * k;
        Theme.Box bx = new Theme.Box(0xEE0B1020, d, false);
        bx.setStroke(1, 0xFFFFE066);
        bx.setBounds((int) (cx - tw / 2), (int) y0, (int) (cx + tw / 2), (int) (y0 + bh));
        bx.draw(c);
        t.setColor(0xFFFFFFFF);
        t.setShadowLayer(6 * d, 0, 2 * d, 0xAA000000);
        c.drawText(name, cx, y0 + bh * 0.66f, t);
        Data.Digi g = Data.digi(to);
        t.setTextSize(14 * d); t.setColor(0xFFFFE066);
        if (g != null) c.drawText("Nivel de " + Data.STAGES[Math.max(0, Math.min(6, g.stage))] + "  ·  " + g.attr, cx, y0 + bh + 20 * d, t);
        t.clearShadowLayer();
    }

    /** Escenario multicolor (para la eclosion): colores que se suceden y al final el del atributo del bebe. */
    private void drawMultiStage(Canvas c, int w, int h, long el, long settleAt, String fin) {
        float zoom = 1.04f;
        if (el < settleAt) {
            long period = Math.max(110, 450 - el / 8);
            int k = (int) (el / period), n = EVO_BG.length;
            float f = (el % period) / (float) period;
            drawStage(c, evoBg(EVO_BG[k % n]), w, h, 255, zoom);
            drawStage(c, evoBg(EVO_BG[(k + 1) % n]), w, h, (int) (255 * Fx.easeIn(f)), zoom);
        } else drawStage(c, evoBg(fin), w, h, 255, zoom);
    }

    private void drawEvolveOld(Canvas c, int w, int h, long el) {
        boolean showNew = el > 3600;
        boolean calm = Fx.reduceFlash(getContext());
        String fin = attrColor(to);
        float[] st;
        float zoom = showNew ? 1f + 0.04f * Fx.easeOut(Math.min(1, (el - 3600) / 900f)) : 1.06f - 0.06f * Math.min(1, el / 3600f);
        if (!showNew) {
            // los colores se suceden cada vez mas deprisa (de 450 ms a 110 ms), fundiendose entre si
            long period = Math.max(110, 450 - el / 10);
            int k = (int) (el / period), n = EVO_BG.length;
            float f = (el % period) / (float) period;
            st = drawStage(c, evoBg(EVO_BG[k % n]), w, h, 255, zoom);
            drawStage(c, evoBg(EVO_BG[(k + 1) % n]), w, h, (int) (255 * Fx.easeIn(f)), zoom);
        } else {
            st = drawStage(c, evoBg(fin), w, h, 255, zoom);
        }
        // rayos de luz girando por encima
        p.setColor(showNew ? 0x26FFFFFF : 0x18FFFFFF);
        c.save();
        c.rotate(el / 40f, w / 2f, h * 0.55f);
        for (int i = 0; i < 12; i++) { c.rotate(30, w / 2f, h * 0.55f); c.drawRect(w / 2f - 6 * d, -h, w / 2f + 6 * d, h * 0.55f, p); }
        c.restore();
        // el Digimon, de pie en el centro de la plataforma (el 80 % del alto del escenario)
        float cx = w / 2f, ground = h * 0.82f;
        Bitmap stage = evoBg(fin);
        if (stage != null) ground = st[2] + stage.getHeight() * st[0] * 0.80f;
        float bodyH = h * 0.30f;
        if (!showNew) {
            boolean white = !calm && (el / (el > 2200 ? 90 : 220)) % 2 == 1;
            int who = (el / 450) % 2 == 0 || el < 1200 ? from : to;
            drawOnStage(c, who, Data.sprite(getContext(), who), cx, ground, bodyH, white);
        } else {
            if (el < 3900) { p.setColor(calm ? 0x66FFFFFF : 0xFFFFFFFF); c.drawRect(0, 0, w, h, p); }
            float pop = Fx.backOut((el - 3600) / 450f);
            c.save();
            c.scale(0.6f + 0.4f * pop, 0.6f + 0.4f * pop, cx, ground);
            drawOnStage(c, to, Data.frame(getContext(), to, "win", el), cx, ground, bodyH * 1.05f, false);
            c.restore();
            // cartel con el nombre: entra desde arriba con rebote
            float k = Fx.backOut((el - 3900) / 500f);
            if (el > 3900) {
                String name = Data.name(to);
                t.setTextSize(34 * d);
                float tw = t.measureText(name) + 48 * d, bh = 66 * d;
                float y0 = -bh + (h * 0.14f + bh) * k;
                Theme.Box bx = new Theme.Box(0xEE0B1020, d, false);
                bx.setStroke(1, 0xFFFFE066);
                bx.setBounds((int) (cx - tw / 2), (int) y0, (int) (cx + tw / 2), (int) (y0 + bh));
                bx.draw(c);
                t.setColor(0xFFFFFFFF);
                t.setShadowLayer(6 * d, 0, 2 * d, 0xAA000000);
                c.drawText(name, cx, y0 + bh * 0.66f, t);
                t.setTextSize(14 * d); t.setColor(0xFFFFE066);
                c.drawText("Nivel de " + Data.STAGES[Math.max(0, Math.min(6, Data.digi(to) != null ? Data.digi(to).stage : 0))] + "  ·  " + (Data.digi(to) != null ? Data.digi(to).attr : ""), cx, y0 + bh + 20 * d, t);
                t.clearShadowLayer();
            }
        }
        t.setTextSize(24 * d); t.setColor(0xFFFFE066);
        t.setShadowLayer(6 * d, 0, 2 * d, 0xAA000000);
        c.drawText(showNew ? Data.name(from) + "  →  " + Data.name(to) : title, cx, h * (showNew ? 0.93f : 0.12f), t);
        t.clearShadowLayer();
    }

    /** Pone un Digimon con los pies en la plataforma, mirando al frente (a la izquierda, como los del vpet). */
    private void drawOnStage(Canvas c, int id, Bitmap b, float cx, float ground, float bodyH, boolean white) {
        if (b == null) return;
        Data.Placed pl = Data.place(getContext(), id, b, cx, ground, bodyH * Data.sizeOf(id));
        px.setColorFilter(white ? new PorterDuffColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_ATOP) : null);
        c.save();
        if (Data.facesRight(id)) c.scale(-1, 1, cx, 0);
        Data.draw(c, b, pl.dst, px);
        c.restore();
        px.setColorFilter(null);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        long el = SystemClock.uptimeMillis() - start;
        c.drawColor(0xFF0B1020);
        // rayos de luz girando (la evolucion lleva los suyos sobre el escenario)
        p.setColor(kind == HATCH ? 0x22FFFFFF : 0);
        c.save();
        c.rotate(el / 40f, w / 2f, h / 2f);
        for (int i = 0; i < 12; i++) {
            c.rotate(30, w / 2f, h / 2f);
            c.drawRect(w / 2f - 6 * d, -h, w / 2f + 6 * d, h / 2f, p);
        }
        c.restore();
        float cx = w / 2f, cy = h * 0.48f;
        if (kind == HATCH) {
            // el huevo se tambalea sobre el escenario multicolor y al nacer se queda el color del atributo del bebe
            drawMultiStage(c, w, h, el, 2600, attrColor(to));
            Bitmap ref = evoBg("azul");
            float gy = ref != null ? h - ref.getHeight() * Math.max((float) w / ref.getWidth(), (float) h / ref.getHeight()) * 1.04f * 0.20f : h * 0.8f;
            Bitmap eggB = Data.item(getContext(), String.format("egg_%02d", egg));
            if (el < 2600) {
                float wob = (float) Math.sin(el / (el > 1600 ? 40.0 : 120.0)) * (el / 2600f) * 14;
                c.save(); c.rotate(wob, cx, gy);
                drawCentered(c, eggB, cx, gy - h * 0.12f, h * 0.24f, false);
                c.restore();
            } else {
                if (el < 2900) { p.setColor(Fx.reduceFlash(getContext()) ? 0x66FFFFFF : 0xFFFFFFFF); c.drawRect(0, 0, w, h, p); }
                drawOnStage(c, to, Data.frame(getContext(), to, "win", el), cx, gy, h * 0.2f, false);
                t.setTextSize(26 * d); t.setColor(0xFFFFE066);
                t.setShadowLayer(6 * d, 0, 2 * d, 0xAA000000);
                c.drawText("¡Ha nacido " + Data.name(to) + "!", cx, h * 0.16f, t);
                t.clearShadowLayer();
            }
        } else {
            drawEvolve(c, w, h, el);
        }
        if (el > 7000) finish();
        if (!done) postInvalidateOnAnimation();
    }
}
