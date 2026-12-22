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
    private final java.util.Map<String, int[][]> fx = new java.util.HashMap<>();   // emisores de particulas por tipo
    private final java.util.List<int[][]> flows = new java.util.ArrayList<>();       // rios (pixeles en orden) para animar la corriente
    private final int mw, mh;
    private final Paint px = new Paint(), p = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG);
    final List<Friend> friends = new ArrayList<>();
    int sel = -1;
    OnNode onNode;
    // camara: zoom (1 = el mapa entero cabe a lo ancho) y centro en coordenadas del mapa
    private float zoom = 2.0f, camX = -1, camY = -1;
    private float offX, offY;                                       // desplazamiento en pantalla del mapa ya escalado
    private final android.view.ScaleGestureDetector pinch;
    private final android.view.GestureDetector gest;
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
            JSONObject f = o.optJSONObject("fx");
            if (f != null) for (java.util.Iterator<String> it = f.keys(); it.hasNext(); ) {
                String k = it.next();
                JSONArray pts = f.getJSONArray(k);
                if (k.equals("flow")) {                                      // lista de rios
                    for (int r = 0; r < pts.length(); r++) {
                        JSONArray line = pts.getJSONArray(r);
                        int[][] l = new int[line.length()][];
                        for (int i = 0; i < line.length(); i++) { JSONArray q = line.getJSONArray(i); l[i] = new int[]{q.getInt(0), q.getInt(1), q.getInt(2)}; }
                        flows.add(l);
                    }
                    continue;
                }
                int[][] v = new int[pts.length()][];
                for (int i = 0; i < pts.length(); i++) {                       // copia todos los numeros (las cascadas llevan 4)
                    JSONArray q = pts.getJSONArray(i);
                    v[i] = new int[q.length()];
                    for (int j = 0; j < q.length(); j++) v[i][j] = q.getInt(j);
                }
                fx.put(k, v);
            }
        } catch (Exception ignored) { }
        nodes = n; mw = w; mh = h;
        t.setTypeface(Theme.font());
        pinch = new android.view.ScaleGestureDetector(a, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(android.view.ScaleGestureDetector d) {
                float fx = (d.getFocusX() - offX) / sc(), fy = (d.getFocusY() - offY) / sc();   // punto del mapa bajo los dedos
                zoom = Math.max(minZoom(), Math.min(6f, zoom * d.getScaleFactor()));
                camX = fx - (d.getFocusX() - getWidth() / 2f) / sc();
                camY = fy - (d.getFocusY() - getHeight() / 2f) / sc();
                invalidate();
                return true;
            }
        });
        gest = new android.view.GestureDetector(a, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                camX += dx / sc(); camY += dy / sc(); invalidate(); return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { tap(e.getX(), e.getY()); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) {             // doble toque: acercar / alejar ahi
                float fx = (e.getX() - offX) / sc(), fy = (e.getY() - offY) / sc();
                zoom = zoom > minZoom() + 0.6f ? minZoom() : 2.6f;
                camX = fx; camY = fy; invalidate(); return true;
            }
        });
    }

    /** Centra el mapa en una zona y lo amplia (al abrir el Mapa: tu zona actual). */
    void focusOn(int i, float z) {
        if (i < 0 || i >= nodes.length) return;
        zoom = z; camX = nodes[i][0]; camY = nodes[i][1] - 6;
        invalidate();
    }

    /** Mantiene el mapa dentro de la vista (si es mas pequeno que la vista, centrado). */
    /** Zoom minimo para que el mapa cubra siempre toda la ventana (sin que se vean sus bordes arriba y abajo). */
    private float minZoom() {
        if (getWidth() == 0) return 1f;
        float base = getWidth() / (float) mw;
        return Math.max(1f, getHeight() / (mh * base));
    }

    private void clampCam() {
        zoom = Math.max(minZoom(), zoom);
        float s = sc(), vw = getWidth() / s, vh = getHeight() / s;
        camX = mw <= vw ? mw / 2f : Math.max(vw / 2f, Math.min(mw - vw / 2f, camX));
        camY = mh <= vh ? mh / 2f : Math.max(vh / 2f, Math.min(mh - vh / 2f, camY));
        offX = getWidth() / 2f - camX * s; offY = getHeight() / 2f - camY * s;
    }

    int nodeCount() { return nodes.length; }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        setMeasuredDimension(w, Math.min(Math.round(w * 1.05f), Math.round(screenH * 0.58f)));   // ventana del mapa (con zoom dentro)
    }

    private float sc() { return getWidth() / (float) mw * zoom; }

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
        if (camX < 0 && a.game != null) focusOn(Math.max(0, a.game.areaCur), 2.0f);
        float s = sc();
        clampCam();
        p.setColor(0xFF2F5058);                                         // mar fuera del mapa (cuando se aleja del todo)
        c.drawRect(0, 0, getWidth(), getHeight(), p);
        c.save();
        c.translate(offX, offY);
        Data.draw(c, world, new RectF(0, 0, mw * s, mh * s), px);
        try { drawParticles(c, s, now); } catch (RuntimeException ignored) { }   // un dato raro de particulas nunca debe cerrar la app
        Game g = a.game;
        int unlocked = g.areaUnlocked, cur = g.areaCur;
        for (int i = 0; i < nodes.length; i++) {
            float x = nodes[i][0] * s, y = nodes[i][1] * s;
            int fill = i < unlocked && i != cur ? 0xFFFFD23F : i <= unlocked ? 0xFFFFFFFF : 0xFF6B7280;
            if (i == cur) fill = Theme.mix(0xFFFFFFFF, Theme.ACCENT, 0.5f + 0.5f * (float) Math.sin(now / 220.0));
            float u = s * (i == sel ? 1.8f : 1.5f);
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
        c.restore();
        if (bubble != null && now < bubUntil) drawBubble(c, s);
        postInvalidateOnAnimation();
    }

    /** Un pixel del mapa (alineado a su rejilla: nada de posiciones a medias). */
    private void pix(Canvas c, float s, int x, int y, int size, int col) {
        p.setColor(col);
        c.drawRect(x * s, y * s, (x + size) * s, (y + size) * s, p);
    }

    private static float cyc(long now, int i, int period) { return ((now + i * 7919L) % period) / (float) period; }

    /** Particulas animadas: nieve, brasas, humo, brillos del rio, luciernagas, arena, estrellas y espuma. */
    private void drawParticles(Canvas c, float s, long now) {
        int[][] e;
        // corriente de los rios: destellos que avanzan cauce abajo (el agua deprisa, la lava despacio y burbujeando)
        for (int r = 0; r < flows.size(); r++) {
            int[][] l = flows.get(r);
            int n = l.length;
            for (int k = 0; k < n; k += 7) {
                int[] q0 = l[k];
                boolean lava = q0[2] == 1;
                float speed = lava ? 0.004f : 0.012f;                         // pixeles por ms
                int idx = (int) ((k + now * speed) % n);
                int[] q = l[idx];
                boolean lv = q[2] == 1;
                pix(c, s, q[0], q[1], 1, lv ? 0xFFFFF2A0 : 0xFFFFFFFF);
                int[] q1 = l[(idx - 1 + n) % n];
                pix(c, s, q1[0], q1[1], 1, lv ? 0xFFFFD23F : 0xFFCFE4E8);
                int[] q2 = l[(idx - 2 + n) % n];
                pix(c, s, q2[0], q2[1], 1, lv ? 0xFFFF9A2A : 0xFF9CC2CA);
                if (lv && k % 21 == 0) {                                      // burbuja de lava que crece y revienta
                    float t = cyc(now, r * 131 + k, 1600);
                    int[] b = l[(k * 13) % n];
                    if (t < 0.5f) pix(c, s, b[0], b[1] - (t > 0.3f ? 1 : 0), 1, 0xFFFFF2A0);
                    else if (t < 0.62f) { pix(c, s, b[0] - 1, b[1] - 1, 1, 0xFFFFD23F); pix(c, s, b[0] + 1, b[1] - 1, 1, 0xFFFFD23F); pix(c, s, b[0], b[1] - 2, 1, 0xFFFFD23F); }
                }
            }
        }
        if ((e = fx.get("fall")) != null) for (int i = 0; i < e.length; i++) {           // cascadas: chorros que bajan por la pared
            if (e[i].length < 4) continue;
            boolean lava = e[i][3] == 1;
            int x = e[i][0], top = e[i][1], len = e[i][2];
            for (int k = 0; k < 3; k++) {
                int y = top + (int) (((now * (lava ? 0.012f : 0.03f)) + k * len / 3f + i * 5) % len);
                pix(c, s, x, y, 1, lava ? 0xFFFFF2A0 : 0xFFFFFFFF);
                pix(c, s, x, y - 1, 1, lava ? 0xFFFFD23F : 0xFFDCEEF2);
            }
        }
        if ((e = fx.get("lavaglow")) != null) for (int i = 0; i < e.length; i++) {      // juntas de lava que laten
            float t = cyc(now, i, 2200);
            if (t < 0.25f) pix(c, s, e[i][0], e[i][1], 1, t < 0.12f ? 0xFFFFF2A0 : 0xFFFFD23F);
        }
        if ((e = fx.get("snow")) != null) for (int i = 0; i < e.length; i++) {           // nieve que cae meciendose
            float t = cyc(now, i, 5200);
            int x = e[i][0] + Math.round((float) Math.sin(t * 9.4f + i) * 1.5f), y = e[i][1] - 14 + Math.round(t * 18);
            pix(c, s, x, y, 1, t > 0.85f ? 0xFFC6D9EA : 0xFFFFFFFF);
        }
        if ((e = fx.get("ember")) != null) for (int i = 0; i < e.length; i++) {          // brasas que suben y se apagan
            float t = cyc(now, i, 1900);
            int x = e[i][0] + Math.round((float) Math.sin(t * 7 + i) * 1.2f), y = e[i][1] - Math.round(t * 13);
            pix(c, s, x, y, 1, t < 0.35f ? 0xFFFFE066 : t < 0.7f ? 0xFFFF8A00 : 0xFFC23A00);
        }
        if ((e = fx.get("smoke")) != null) for (int[] v : e) for (int k = 0; k < 7; k++) {   // humo del volcan
            float t = cyc(now, k * 3 + v[0], 3400);
            int size = t < 0.3f ? 1 : t < 0.65f ? 2 : 3;
            int x = v[0] + Math.round(t * 7 + (float) Math.sin(t * 6 + k) * 1.5f) - size / 2, y = v[1] - Math.round(t * 24);
            pix(c, s, x, y, size, t < 0.3f ? 0xFF9A9AA8 : t < 0.65f ? 0xFF6E6E7C : 0xFF4A4A58);
        }
        if ((e = fx.get("glint")) != null) for (int i = 0; i < e.length; i++) {          // destellos en el agua
            float t = cyc(now, i, 2600);
            if (t < 0.08f) { pix(c, s, e[i][0], e[i][1], 1, 0xFFFFFFFF); }
            else if (t < 0.14f) { pix(c, s, e[i][0] - 1, e[i][1], 1, 0xFFDFF3FF); pix(c, s, e[i][0] + 1, e[i][1], 1, 0xFFDFF3FF); }
        }
        if ((e = fx.get("firefly")) != null) for (int i = 0; i < e.length; i++) {        // luciernagas que revolotean
            if (Math.sin(now / 420.0 + i * 1.7) < 0.2) continue;
            int x = e[i][0] + (int) Math.round(Math.sin(now / 900.0 + i) * 3), y = e[i][1] - 4 + (int) Math.round(Math.cos(now / 1300.0 + i * 2) * 2);
            pix(c, s, x, y, 1, 0xFFEAFF7A);
        }
        if ((e = fx.get("sand")) != null) for (int i = 0; i < e.length; i++) {           // granos de arena con el viento
            float t = cyc(now, i, 2600);
            if (t > 0.8f) continue;
            int x = e[i][0] + Math.round(t * 18), y = e[i][1] + Math.round((float) Math.sin(t * 9) * 1.2f);
            pix(c, s, x, y, 1, 0xFFFBECC0);
            if (t > 0.1f) pix(c, s, x - 1, y, 1, 0xFFE2BB74);
        }
        if ((e = fx.get("star")) != null) for (int i = 0; i < e.length; i++) {           // estrellitas que titilan en las nubes
            float t = cyc(now, i, 1800);
            if (t > 0.5f) continue;
            int x = e[i][0], y = e[i][1];
            pix(c, s, x, y, 1, 0xFFFFE066);
            if (t > 0.12f && t < 0.38f) {
                pix(c, s, x - 1, y, 1, 0xFFFFF1A8); pix(c, s, x + 1, y, 1, 0xFFFFF1A8);
                pix(c, s, x, y - 1, 1, 0xFFFFF1A8); pix(c, s, x, y + 1, 1, 0xFFFFF1A8);
            }
        }
        if ((e = fx.get("splash")) != null) for (int i = 0; i < e.length; i++) {         // gotas saltando al pie de las cascadas
            boolean lava = e[i].length > 2 && e[i][2] == 1;
            for (int k = 0; k < 4; k++) {
                float t = cyc(now, i * 4 + k, 700);
                int dx = (k % 2 == 0 ? -1 : 1) * Math.round(t * (2 + k % 3)), dy = -Math.round((float) Math.sin(t * Math.PI) * (2 + k % 2));
                pix(c, s, e[i][0] + dx, e[i][1] + dy, 1, lava ? (t < 0.5f ? 0xFFFFD23F : 0xFFFF7A00) : (t < 0.5f ? 0xFFFFFFFF : 0xFFCFE4E8));
            }
        }
        if ((e = fx.get("wave")) != null) for (int i = 0; i < e.length; i++) {           // espuma que brilla en la orilla
            float t = cyc(now, i, 3200);
            if (t < 0.1f) pix(c, s, e[i][0], e[i][1], 1, 0xFFCFE6FF);
        }
    }

    private void drawBubble(Canvas c, float s) {
        float d = getResources().getDisplayMetrics().density;
        t.setTextSize(12 * d);
        String[] lines = bubble.split("\n");
        float tw = 0;
        for (String l : lines) tw = Math.max(tw, t.measureText(l));
        float lh = 15 * d, bw = tw + 16 * d, bh = lines.length * lh + 10 * d;
        float sx = bubX + offX, sy = bubY + offY;
        float bx = Math.max(4 * d, Math.min(getWidth() - bw - 4 * d, sx - bw / 2)), by = Math.max(4 * d, sy - bh - 10 * d);
        float u = Math.max(2, Math.round(2 * d));
        p.setColor(0xFF14182B);                                    // caja pixel con esquinas en escalon y piquito
        c.drawRect(bx + u, by, bx + bw - u, by + bh, p); c.drawRect(bx, by + u, bx + bw, by + bh - u, p);
        float tipX = Math.max(bx + 3 * u, Math.min(bx + bw - 4 * u, sx));
        c.drawRect(tipX - 2 * u, by + bh - u, tipX + 2 * u, by + bh + u, p); c.drawRect(tipX - u, by + bh + u, tipX + u, by + bh + 2 * u, p);
        p.setColor(0xFFFFFFFF);
        c.drawRect(bx + 2 * u, by + u, bx + bw - 2 * u, by + bh - u, p); c.drawRect(bx + u, by + 2 * u, bx + bw - u, by + bh - 2 * u, p);
        c.drawRect(tipX - u, by + bh - u, tipX + u, by + bh + u, p);
        t.setColor(0xFF14182B);
        for (int i = 0; i < lines.length; i++) c.drawText(lines[i], bx + 8 * d, by + 5 * d + (i + 1) * lh - 4 * d, t);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        pinch.onTouchEvent(e);
        if (!pinch.isInProgress()) gest.onTouchEvent(e);
        return true;
    }

    private void tap(float sx_, float sy_) {
        float s = sc(), x = sx_ - offX, y = sy_ - offY;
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
            return;
        }
        int bi = -1; bd = (12 * s) * (12 * s);
        for (int i = 0; i < nodes.length; i++) {
            float dx = nodes[i][0] * s - x, dy = nodes[i][1] * s - y, dd = dx * dx + dy * dy;
            if (dd < bd) { bd = dd; bi = i; }
        }
        if (bi >= 0) { sel = bi; bubble = null; if (onNode != null) onNode.picked(bi); }
    }
}
