package com.aitor.skymon;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Mapa del mundo en pixel art (assets/map/world.png) con un punto por zona: las superadas en dorado, la actual con
 * tu Digimon encima, las abiertas en blanco y las cerradas en gris. Los amigos aparecen con su Digimon en la zona
 * por la que van; al tocarlos dicen un saludo en un bocadillo.
 */
final class WorldMapView extends View {
    interface OnNode { void picked(int i); }

    static final class Friend { String name; int digi, area; float x, y; }

    private final MainActivity a;
    private final Bitmap world;
    private final float[][] nodes;
    private final int mw, mh;
    private final Paint px = new Paint(), p = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    final List<Friend> friends = new ArrayList<>();
    int sel = -1;
    OnNode onNode;
    private String bubble;
    private float bubX, bubY;
    private long bubUntil;

    WorldMapView(MainActivity a) {
        super(a);
        this.a = a;
        world = Data.bitmap(a, "map/world.png");
        float[][] n = new float[0][];
        int w = 256, h = 240;
        try {
            JSONObject o = new JSONObject(Data.text(a, "map/nodes.json"));
            w = o.getInt("w"); h = o.getInt("h");
            JSONArray arr = o.getJSONArray("nodes");
            n = new float[arr.length()][];
            for (int i = 0; i < arr.length(); i++) n[i] = new float[]{(float) arr.getJSONArray(i).getDouble(0), (float) arr.getJSONArray(i).getDouble(1)};
        } catch (Exception ignored) { }
        nodes = n; mw = w; mh = h;
        t.setTypeface(Theme.font());
    }

    int nodeCount() { return nodes.length; }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        setMeasuredDimension(w, Math.round(w * mh / (float) mw));
    }

    private float sc() { return getWidth() / (float) mw; }

    /** Punto pixelado de 7x7 pixeles del mapa: contorno oscuro, relleno y brillo. */
    private static final String[] DOT = {"..ooo..", ".offfo.", "offhffo", "offfffo", "offfffo", ".offfo.", "..ooo.."};

    private void dot(Canvas c, float cx, float cy, float u, int fill, int outline) {
        for (int y = 0; y < 7; y++) for (int x = 0; x < 7; x++) {
            char ch = DOT[y].charAt(x);
            if (ch == '.') continue;
            p.setColor(ch == 'o' ? outline : ch == 'h' ? Theme.light(fill, 0.55f) : fill);
            c.drawRect(cx + (x - 3.5f) * u, cy + (y - 3.5f) * u, cx + (x - 2.5f) * u, cy + (y - 2.5f) * u, p);
        }
    }

    @Override protected void onDraw(Canvas c) {
        if (world == null) return;
        long now = SystemClock.uptimeMillis();
        float s = sc();
        Data.draw(c, world, new RectF(0, 0, mw * s, mh * s), px);
        Game g = a.game;
        int unlocked = g.areaUnlocked, cur = g.areaCur;
        for (int i = 0; i < nodes.length; i++) {
            float x = nodes[i][0] * s, y = nodes[i][1] * s;
            int fill = i < unlocked && i != cur ? 0xFFFFD23F : i <= unlocked ? 0xFFFFFFFF : 0xFF6B7280;
            if (i == cur) fill = Theme.mix(0xFFFFFFFF, Theme.ACCENT, 0.5f + 0.5f * (float) Math.sin(now / 220.0));
            float u = s * (i == sel ? 1.6f : 1.3f);
            if (i == sel) {                                            // marco de seleccion
                p.setColor(0xCCFFFFFF);
                float r = 5.0f * u;
                c.drawRect(x - r, y - r, x - r + u, y + r, p); c.drawRect(x + r - u, y - r, x + r, y + r, p);
                c.drawRect(x - r, y - r, x + r, y - r + u, p); c.drawRect(x - r, y + r - u, x + r, y + r, p);
            }
            dot(c, x, y, u, fill, 0xFF14182B);
        }
        // amigos en su zona (alrededor del punto, cada uno en un hueco)
        int[] perNode = new int[nodes.length];
        for (Friend f : friends) {
            if (f.area < 0 || f.area >= nodes.length || f.digi < 0) continue;
            Bitmap ic = Data.icon(a, f.digi);
            if (ic == null) continue;
            int k = perNode[f.area]++;
            double ang = Math.PI * (0.15 + 0.7 * ((k * 0.37) % 1.0)) + Math.PI;     // repartidos por encima del punto
            float fx = nodes[f.area][0] * s + (float) Math.cos(ang) * 13 * s, fy = nodes[f.area][1] * s + (float) Math.sin(ang) * 8 * s - 2 * s;
            float hh = 14 * s, ww = hh * ic.getWidth() / ic.getHeight();
            float bob = (float) Math.sin(now / 300.0 + k) * 0.6f * s;
            f.x = fx; f.y = fy - hh / 2;
            p.setColor(0x55000000);
            c.drawOval(new RectF(fx - ww * 0.35f, fy - 1 * s, fx + ww * 0.35f, fy + 1 * s), p);
            Data.draw(c, ic, new RectF(fx - ww / 2, fy - hh + bob, fx + ww / 2, fy + bob), px);
        }
        // tu Digimon sobre la zona actual, dando saltitos
        if (g.hasPet() && g.dead == 0 && cur >= 0 && cur < nodes.length) {
            Bitmap ic = Data.icon(a, g.id);
            if (ic != null) {
                float hh = 21 * s, ww = hh * ic.getWidth() / ic.getHeight();
                float hop = Math.abs((float) Math.sin(now / 260.0)) * 2.5f * s;
                float x = nodes[cur][0] * s, y = nodes[cur][1] * s - 4 * s;
                Data.draw(c, ic, new RectF(x - ww / 2, y - hh - hop, x + ww / 2, y - hop), px);
            }
        }
        if (bubble != null && now < bubUntil) drawBubble(c, s);
        postInvalidateOnAnimation();
    }

    private void drawBubble(Canvas c, float s) {
        float d = getResources().getDisplayMetrics().density;
        t.setTextSize(12 * d);
        String[] lines = bubble.split("\n");
        float tw = 0;
        for (String l : lines) tw = Math.max(tw, t.measureText(l));
        float lh = 15 * d, bw = tw + 16 * d, bh = lines.length * lh + 10 * d;
        float bx = Math.max(4 * d, Math.min(getWidth() - bw - 4 * d, bubX - bw / 2)), by = Math.max(4 * d, bubY - bh - 10 * d);
        float u = Math.max(2, Math.round(2 * d));
        p.setColor(0xFF14182B);                                    // caja pixel con esquinas en escalon y piquito
        c.drawRect(bx + u, by, bx + bw - u, by + bh, p); c.drawRect(bx, by + u, bx + bw, by + bh - u, p);
        float tipX = Math.max(bx + 3 * u, Math.min(bx + bw - 4 * u, bubX));
        c.drawRect(tipX - 2 * u, by + bh - u, tipX + 2 * u, by + bh + u, p); c.drawRect(tipX - u, by + bh + u, tipX + u, by + bh + 2 * u, p);
        p.setColor(0xFFFFFFFF);
        c.drawRect(bx + 2 * u, by + u, bx + bw - 2 * u, by + bh - u, p); c.drawRect(bx + u, by + 2 * u, bx + bw - u, by + bh - 2 * u, p);
        c.drawRect(tipX - u, by + bh - u, tipX + u, by + bh + u, p);
        t.setColor(0xFF14182B);
        for (int i = 0; i < lines.length; i++) c.drawText(lines[i], bx + 8 * d, by + 5 * d + (i + 1) * lh - 4 * d, t);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        float s = sc(), x = e.getX(), y = e.getY();
        // primero los amigos (estan encima de los puntos)
        Friend best = null; float bd = (11 * s) * (11 * s);
        for (Friend f : friends) {
            if (f.area < 0 || f.area >= nodes.length) continue;
            float dd = (f.x - x) * (f.x - x) + (f.y - y) * (f.y - y);
            if (dd < bd) { bd = dd; best = f; }
        }
        if (best != null) {
            bubble = "Hey, soy el compañero de " + best.name + "\ny estamos luchando con dedicación";
            bubX = best.x; bubY = best.y - 6 * s; bubUntil = SystemClock.uptimeMillis() + 4000;
            Sfx.tab(a);
            return true;
        }
        int bi = -1; bd = (12 * s) * (12 * s);
        for (int i = 0; i < nodes.length; i++) {
            float dx = nodes[i][0] * s - x, dy = nodes[i][1] * s - y, dd = dx * dx + dy * dy;
            if (dd < bd) { bd = dd; bi = i; }
        }
        if (bi >= 0) { sel = bi; bubble = null; if (onNode != null) onNode.picked(bi); }
        return true;
    }
}
