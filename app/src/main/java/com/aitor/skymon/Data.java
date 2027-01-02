package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Datos del juego (Digimon, evoluciones, zonas, ataques) y carga de imagenes desde assets. */
final class Data {
    static final String[] STAGES = {"Bebé I", "Bebé II", "Infantil", "Adulto", "Perfecto", "Definitivo", "Super Def."};

    static final class Evo { int to, minCM, maxCM, minTr, maxTr, minBattles, minWin, minEff, minOf, maxOf = -1, minSd, maxSd = -1; String text; }
    static final class Digi { int id, stage, deathEvo = -1; float size = 1; String name, attr; final List<Evo> evo = new ArrayList<>(); final List<Integer> from = new ArrayList<>(); }
    static final class Area { String name, field; int boss, stage; int[] pool; }

    static final List<Digi> digis = new ArrayList<>();
    static final Map<Integer, Digi> byId = new HashMap<>();
    static final List<Area> areas = new ArrayList<>();
    static final List<int[]> armor = new ArrayList<>();
    static final List<int[]> jogress = new ArrayList<>();
    static int[] eggs = new int[0];                // eggs[k] = bebe que nace del huevo k (assets/items/egg_kk.png)
    static int[][] attackIcons = new int[0][];
    static int[][] elemColors = new int[0][];      // ARGB oscuro, medio, claro
    static int[][] digiAttack = new int[0][];      // [icono, elemento] por Digimon
    private static final Map<String, Bitmap> bmp = new HashMap<>();
    private static JSONObject spriteIndex;
    private static boolean loaded;

    static Digi digi(int id) { return byId.get(id); }

    private static JSONObject descs;
    /** Pequena sinopsis de cada Digimon (assets/lore.json, "desc"). */
    static synchronized String desc(Context c, int id) {
        try {
            if (descs == null) descs = new JSONObject(text(c, "lore.json")).getJSONObject("desc");
            return descs.optString(String.valueOf(id), "");
        } catch (Exception e) { return ""; }
    }
    static String name(int id) { Digi d = byId.get(id); return d != null ? d.name : "?"; }

    static synchronized void load(Context c) {
        if (loaded) return;
        loaded = true;
        try {
            JSONObject root = new JSONObject(text(c, "data.json"));
            JSONArray dg = root.getJSONArray("digi");
            for (int i = 0; i < dg.length(); i++) {
                JSONObject o = dg.getJSONObject(i);
                Digi d = new Digi();
                d.id = o.getInt("id"); d.name = o.getString("n"); d.stage = o.getInt("s"); d.attr = o.optString("a"); d.size = (float) o.optDouble("sz", 1); d.deathEvo = o.optInt("de", -1);
                JSONArray ev = o.getJSONArray("ev");
                for (int k = 0; k < ev.length(); k++) {
                    JSONObject e = ev.getJSONObject(k);
                    JSONArray cc = e.getJSONArray("c");
                    Evo x = new Evo();
                    x.to = e.getInt("to"); x.minCM = cc.getInt(0); x.maxCM = cc.getInt(1); x.minTr = cc.getInt(2);
                    x.maxTr = cc.getInt(3); x.minBattles = cc.getInt(4); x.minWin = cc.getInt(5); x.minEff = cc.optInt(6, 0); x.text = e.optString("t");
                    JSONArray of = e.optJSONArray("of"), sd = e.optJSONArray("sd");          // excesos de comida / despertado de noche
                    if (of != null) { x.minOf = of.optInt(0, 0); x.maxOf = of.optInt(1, -1); }
                    if (sd != null) { x.minSd = sd.optInt(0, 0); x.maxSd = sd.optInt(1, -1); }
                    d.evo.add(x);
                }
                digis.add(d); byId.put(d.id, d);
            }
            for (Digi d : digis) for (Evo e : d.evo) { Digi t = byId.get(e.to); if (t != null && !t.from.contains(d.id)) t.from.add(d.id); }
            JSONArray ar = root.getJSONArray("areas");
            for (int i = 0; i < ar.length(); i++) {
                JSONObject o = ar.getJSONObject(i);
                Area a = new Area();
                a.name = o.getString("name"); a.field = o.optString("field"); a.boss = o.getInt("boss"); a.stage = o.optInt("stage");
                JSONArray p = o.getJSONArray("pool");
                a.pool = new int[p.length()];
                for (int k = 0; k < p.length(); k++) a.pool[k] = p.getInt(k);
                areas.add(a);
            }
            JSONArray am = root.getJSONArray("armor");
            for (int i = 0; i < am.length(); i++) { JSONArray x = am.getJSONArray(i); armor.add(new int[]{x.getInt(0), x.getInt(1), x.getInt(2)}); }
            JSONArray eg = root.getJSONArray("eggs");
            eggs = new int[eg.length()];
            for (int i = 0; i < eg.length(); i++) eggs[i] = eg.getInt(i);
            JSONArray jg = root.getJSONArray("jogress");
            for (int i = 0; i < jg.length(); i++) { JSONArray x = jg.getJSONArray(i); jogress.add(new int[]{x.getInt(0), x.getInt(1), x.getInt(2)}); }
            JSONObject at = root.getJSONObject("attack");
            attackIcons = ints(at.getJSONArray("icons"));
            int[][] c565 = ints(at.getJSONArray("colors565"));
            elemColors = new int[c565.length][3];
            for (int i = 0; i < c565.length; i++) for (int k = 0; k < 3; k++) elemColors[i][k] = argb565(c565[i][k]);
            digiAttack = ints(at.getJSONArray("digi"));
            spriteIndex = new JSONObject(text(c, "sprites/index.json"));
        } catch (Exception ignored) { }
    }

    private static int[][] ints(JSONArray a) throws Exception {
        int[][] r = new int[a.length()][];
        for (int i = 0; i < a.length(); i++) {
            JSONArray x = a.getJSONArray(i);
            r[i] = new int[x.length()];
            for (int k = 0; k < x.length(); k++) r[i][k] = x.getInt(k);
        }
        return r;
    }

    static int argb565(int c) {
        return 0xFF000000 | (((c >> 11) * 255 / 31) << 16) | ((((c >> 5) & 63) * 255 / 63) << 8) | ((c & 31) * 255 / 31);
    }

    static String text(Context c, String path) throws Exception {
        InputStream in = c.getAssets().open(path);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }

    static synchronized Bitmap bitmap(Context c, String path) {
        if (bmp.containsKey(path)) return bmp.get(path);
        Bitmap b = null;
        try { InputStream in = c.getAssets().open(path); b = BitmapFactory.decodeStream(in); in.close(); } catch (Exception ignored) { }
        bmp.put(path, b);
        if (b != null && path.startsWith("sprites/")) hdPath.put(b, "sprites_hd/" + path.substring(8));
        return b;
    }

    // ---- sprites en alta: los mismos dibujos con 4x mas pixeles (contornos redibujados), cargados bajo demanda
    private static final java.util.WeakHashMap<Bitmap, String> hdPath = new java.util.WeakHashMap<>();
    private static final android.util.LruCache<String, Bitmap> hdCache = new android.util.LruCache<String, Bitmap>(28 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap v) { return v.getByteCount(); }
    };
    private static final java.util.Set<String> hdMissing = new java.util.HashSet<>();
    private static final android.graphics.Paint hdPaint = new android.graphics.Paint();
    static Context app;

    /** Version en alta de un sprite (o el mismo si no hay). */
    static synchronized Bitmap hd(Bitmap b) {
        String p = b != null ? hdPath.get(b) : null;
        if (p == null || app == null || hdMissing.contains(p)) return b;
        Bitmap h = hdCache.get(p);
        if (h != null) return h;
        try { InputStream in = app.getAssets().open(p); h = BitmapFactory.decodeStream(in); in.close(); } catch (Exception e) { h = null; }
        if (h == null) { hdMissing.add(p); return b; }
        hdCache.put(p, h);
        return h;
    }

    /** Dibuja un sprite ocupando dst; si hay version en alta usa esa (suavizado ligero, porque ya no cae en pixeles enteros). */
    private static final android.graphics.Paint crisp = new android.graphics.Paint();
    static void draw(android.graphics.Canvas c, Bitmap b, android.graphics.RectF dst, android.graphics.Paint p) {
        if (b == null) return;
        Bitmap h = hd(b);
        if (h == b) {                                  // pixel art: siempre sin suavizar (desde Android 9 Paint() suaviza por defecto y emborrona)
            crisp.set(p);
            crisp.setFilterBitmap(false); crisp.setAntiAlias(false); crisp.setDither(false);
            c.drawBitmap(b, null, dst, crisp);
            return;
        }
        hdPaint.set(p);
        hdPaint.setFilterBitmap(true);
        c.drawBitmap(h, null, dst, hdPaint);
    }

    /** Duraciones (ms) de una animacion; vacio si ese Digimon no la tiene. */
    static int[] durations(int id, String anim) {
        try {
            JSONObject e = spriteIndex.optJSONObject(String.valueOf(id));
            JSONArray a = e != null ? e.optJSONArray(anim) : null;
            if (a == null) return new int[0];
            int[] r = new int[a.length()];
            for (int i = 0; i < r.length; i++) r[i] = Math.max(50, a.getInt(i));
            return r;
        } catch (Exception ex) { return new int[0]; }
    }

    /** Fotograma de la animacion que toca en este momento (si no existe, usa "idle"). */
    static Bitmap frame(Context c, int id, String anim, long ms) {
        int[] du = durations(id, anim);
        if (du.length == 0 && !"idle".equals(anim)) { anim = "idle"; du = durations(id, anim); }
        if (du.length == 0) return null;
        int total = 0; for (int d : du) total += d;
        long t = ms % Math.max(1, total);
        int k = 0;
        while (k < du.length - 1 && t >= du[k]) { t -= du[k]; k++; }
        return bitmap(c, "sprites/" + id + "/" + anim + "_" + k + ".png");
    }

    private static final java.util.WeakHashMap<Bitmap, int[]> boxes = new java.util.WeakHashMap<>();

    /** Filas [primera, ultima] con pixeles visibles: para medir lo que mide el Digimon de verdad, sin el hueco transparente. */
    static synchronized int[] visibleRows(Bitmap b) {
        int[] r = boxes.get(b);
        if (r != null) return r;
        int w = b.getWidth(), h = b.getHeight(), top = h, bot = -1;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) if ((row[x] >>> 24) > 16) { if (y < top) top = y; bot = y; break; }
        }
        r = bot < 0 ? new int[]{0, h - 1} : new int[]{top, bot};
        boxes.put(b, r);
        return r;
    }

    static Bitmap sprite(Context c, int id) { return bitmap(c, "sprites/" + id + "/idle_0.png"); }

    private static final java.util.WeakHashMap<Bitmap, int[]> bboxes = new java.util.WeakHashMap<>();

    /** Caja {x0, y0, x1, y1} de lo bien visible de un fotograma cualquiera. */
    static synchronized int[] bbox(Bitmap b) {
        int[] r = bboxes.get(b);
        if (r != null) return r;
        int w = b.getWidth(), h = b.getHeight(), x0 = w, y0 = h, x1 = -1, y1 = -1;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) if ((row[x] >>> 24) >= 160) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; y1 = y; }
        }
        r = x1 < 0 ? new int[]{0, 0, w - 1, h - 1} : new int[]{x0, y0, x1, y1};
        bboxes.put(b, r);
        return r;
    }

    // ---- sprites de dos origenes (vpet: miran a la izquierda, caben en un lienzo fijo; "Digimon Up": miran a la derecha
    //      y su lienzo incluye el ataque). Para tratarlos igual se colocan por su CUERPO (lo visible del primer fotograma quieto).
    static boolean facesRight(int id) {
        JSONObject e = spriteIndex != null ? spriteIndex.optJSONObject(String.valueOf(id)) : null;
        return e != null && ("up".equals(e.optString("src")) || "r".equals(e.optString("face")));
    }

    private static final java.util.HashMap<Integer, Bitmap> icons = new java.util.HashMap<>();

    /** Retrato para listas y avatares: solo el cuerpo (sin el hueco del ataque) y mirando a la izquierda como los del vpet. */
    static synchronized Bitmap icon(Context c, int id) {
        Bitmap r = icons.get(id);
        if (r != null) return r;
        Bitmap b = sprite(c, id);
        if (b == null) return null;
        if (!facesRight(id)) { icons.put(id, b); return b; }
        int[] bb = body(c, id);
        int pad = 2, x0 = Math.max(0, bb[0] - pad), y0 = Math.max(0, bb[1] - pad);
        int w = Math.min(b.getWidth(), bb[2] + pad + 1) - x0, h = Math.min(b.getHeight(), bb[3] + pad + 1) - y0;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(-1, 1);
        r = Bitmap.createBitmap(b, x0, y0, w, h, m, false);
        icons.put(id, r);
        return r;
    }

    static boolean hasAnim(int id, String anim) { return durations(id, anim).length > 0; }

    private static final java.util.HashMap<Integer, int[]> bodies = new java.util.HashMap<>();

    /** Caja del cuerpo {x0, y0, x1, y1} en pixeles del sprite (sin sombra semitransparente ni efectos). */
    static synchronized int[] body(Context c, int id) {
        int[] r = bodies.get(id);
        if (r != null) return r;
        Bitmap b = sprite(c, id);
        if (b == null) return new int[]{0, 0, 1, 1};
        int w = b.getWidth(), h = b.getHeight(), x0 = w, y0 = h, x1 = -1, y1 = -1;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) if ((row[x] >>> 24) >= 160) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; y1 = y; }
        }
        r = x1 < 0 ? new int[]{0, 0, w - 1, h - 1} : new int[]{x0, y0, x1, y1};
        bodies.put(id, r);
        return r;
    }

    /** Tamano relativo segun la etapa (los bebes pequenos, los super definitivos grandes). */
    static float stageSize(int id) {
        Digi g = digi(id);
        float[] t = {0.40f, 0.52f, 0.66f, 0.80f, 0.90f, 1.0f, 1.08f};
        return t[g != null ? Math.max(0, Math.min(6, g.stage)) : 2] * sizeOf(id);
    }

    /** Tamano propio dentro de su etapa (inspirado en el anime: Angemon mas alto que Kyubimon, Tailmon pequena...). */
    static float sizeOf(int id) { Digi g = digi(id); return g != null ? g.size : 1; }

    private static final java.util.WeakHashMap<Bitmap, float[]> heads = new java.util.WeakHashMap<>();

    /**
     * Cabeza en ESTE fotograma: {x de la coronilla, y de la coronilla, ancho de la cabeza} en pixeles del sprite.
     * Se busca la parte mas alta del cuerpo (una franja de arriba) y su centro; asi los gorros siguen al Digimon cuando se mueve.
     */
    static synchronized float[] head(Context c, int id, Bitmap f) {
        float[] r = heads.get(f);
        if (r != null) return r;
        int[] bb = body(c, id);
        int bodyPx = Math.max(1, bb[3] - bb[1] + 1);
        int w = f.getWidth(), h = f.getHeight(), top = -1;
        int[] row = new int[w];
        float sx = 0; int n = 0, minX = w, maxX = -1;
        int band = Math.max(3, Math.round(bodyPx * 0.12f)), wide = Math.max(5, Math.round(bodyPx * 0.25f));
        for (int y = 0; y < h; y++) {
            f.getPixels(row, 0, w, 0, y, w, 1);
            boolean any = false;
            for (int x = 0; x < w; x++) {
                if ((row[x] >>> 24) < 160) continue;
                any = true;
                if (top >= 0 && y - top <= band) { sx += x; n++; }
                if (top >= 0 && y - top <= wide) { if (x < minX) minX = x; if (x > maxX) maxX = x; }
            }
            if (any && top < 0) { top = y; y--; }                      // primera fila con cuerpo: se vuelve a leer contandola
            if (top >= 0 && y - top > wide) break;
        }
        r = top < 0 ? new float[]{(bb[0] + bb[2]) / 2f, bb[1], bb[2] - bb[0]} : new float[]{n > 0 ? sx / n + 0.5f : (bb[0] + bb[2]) / 2f, top, Math.max(4, maxX - minX + 1)};
        heads.put(f, r);
        return r;
    }

    /**
     * Donde va un gorro en este fotograma: {x, y de la coronilla, ancho de la cabeza} en pixeles del lienzo.
     * Como head(), pero solo mira dentro del cuerpo (no sobre efectos ni proyectiles), ignora pelos sueltos y,
     * si sale muy lejos de la cabeza en reposo, se queda con esa: asi el gorro no salta.
     */
    static synchronized float[] hatAnchor(Context c, int id, Bitmap f) {
        float[] r = hats.get(f);
        if (r != null) return r;
        int[] bb = body(c, id);
        int bodyW = Math.max(1, bb[2] - bb[0] + 1), bodyH = Math.max(1, bb[3] - bb[1] + 1);
        float[] rest = restHead(c, id);
        int w = f.getWidth(), h = f.getHeight();
        int xa = Math.max(0, bb[0] - bodyW / 6), xb = Math.min(w - 1, bb[2] + bodyW / 6);
        int ya = Math.max(0, bb[1] - bodyH / 3), yb = Math.min(h - 1, bb[3]);
        int need = Math.max(2, bodyW / 14);                   // una fila cuenta si tiene algo mas que un pelo suelto
        int band = Math.max(3, Math.round(bodyH * 0.12f)), wide = Math.max(5, Math.round(bodyH * 0.25f));
        int[] row = new int[w];
        int top = -1, n = 0, minX = w, maxX = -1; float sx = 0;
        for (int y = ya; y <= yb; y++) {
            f.getPixels(row, 0, w, 0, y, w, 1);
            int cnt = 0;
            for (int x = xa; x <= xb; x++) if ((row[x] >>> 24) >= 160) cnt++;
            if (top < 0) { if (cnt < need) continue; top = y; }
            if (y - top > wide) break;
            for (int x = xa; x <= xb; x++) {
                if ((row[x] >>> 24) < 160) continue;
                if (y - top <= band) { sx += x; n++; }
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
            }
        }
        r = top < 0 || n == 0 ? rest : new float[]{sx / n + 0.5f, top, Math.max(4, maxX - minX + 1)};
        // hacia abajo puede irse (se tumba al dormir); hacia arriba o muy a un lado es un efecto, no la cabeza
        if (rest != null && r != rest && (Math.abs(r[0] - rest[0]) > bodyW * 0.45f || rest[1] - r[1] > bodyH * 0.3f)) r = rest;
        hats.put(f, r);
        return r;
    }

    private static final java.util.WeakHashMap<Bitmap, float[]> hats = new java.util.WeakHashMap<>();
    private static final java.util.HashMap<Integer, float[]> restHeads = new java.util.HashMap<>();

    /** La cabeza en el primer fotograma quieto (la referencia para que el gorro no se vaya lejos). */
    private static float[] restHead(Context c, int id) {
        float[] r = restHeads.get(id);
        if (r != null) return r;
        Bitmap b = sprite(c, id);
        r = b != null ? head(c, id, b) : null;
        if (r != null) restHeads.put(id, r);
        return r;
    }

    static final class Placed { final RectF dst = new RectF(), body = new RectF(); float sc; }

    /** Donde dibujar el fotograma b para que el cuerpo mida bodyH, este centrado en cx y con los pies en ground. */
    static Placed place(Context c, int id, Bitmap b, float cx, float ground, float bodyH) {
        Placed p = new Placed();
        int[] bb = body(c, id);
        p.sc = bodyH / Math.max(1, bb[3] - bb[1] + 1);
        float left = cx - (bb[0] + bb[2] + 1) / 2f * p.sc, top = ground - (bb[3] + 1) * p.sc;
        p.dst.set(left, top, left + (b != null ? b.getWidth() : bb[2] + 1) * p.sc, top + (b != null ? b.getHeight() : bb[3] + 1) * p.sc);
        p.body.set(left + bb[0] * p.sc, top + bb[1] * p.sc, left + (bb[2] + 1) * p.sc, top + (bb[3] + 1) * p.sc);
        return p;
    }

    /** Fotograma de una animacion que se juega una sola vez y se queda en el ultimo (p. ej. "faint"). */
    static Bitmap frameOnce(Context c, int id, String anim, long ms) {
        int[] du = durations(id, anim);
        if (du.length == 0) return frame(c, id, "idle", ms);
        int k = 0;
        long t = Math.max(0, ms);
        while (k < du.length - 1 && t >= du[k]) { t -= du[k]; k++; }
        return bitmap(c, "sprites/" + id + "/" + anim + "_" + k + ".png");
    }
    static Bitmap item(Context c, String name) { return bitmap(c, "items/" + name + ".png"); }
    static Bitmap homeBg(Context c, int n) { int k = Math.max(1, homeBgCount(c)); return bitmap(c, String.format("bg/home_%02d.png", ((n % k) + k) % k)); }
    private static int homeCount = -1;
    static Bitmap battleBg(Context c, int n) { return bitmap(c, String.format("bg/battle_%02d.png", n)); }
    static Bitmap areaBg(Context c, int n) { return bitmap(c, String.format("bg/area_%02d.png", n)); }
    static int homeBgCount(Context c) { if (homeCount < 0) homeCount = count(c, "home_"); return homeCount; }
    static int battleBgCount(Context c) { return count(c, "battle_"); }

    private static int count(Context c, String prefix) {
        try { int n = 0; for (String f : c.getAssets().list("bg")) if (f.startsWith(prefix)) n++; return n; } catch (Exception e) { return 1; }
    }

    static Drawable crisp(Context c, Bitmap b) {
        BitmapDrawable d = new BitmapDrawable(c.getResources(), b);
        d.setFilterBitmap(false);
        d.setAntiAlias(false);
        return d;
    }
}
