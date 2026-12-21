package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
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

    static final class Evo { int to, minCM, maxCM, minTr, maxTr, minBattles, minWin; String text; }
    static final class Digi { int id, stage; String name, attr; final List<Evo> evo = new ArrayList<>(); final List<Integer> from = new ArrayList<>(); }
    static final class Area { String name, field; int boss, stage; int[] pool; }

    static final List<Digi> digis = new ArrayList<>();
    static final Map<Integer, Digi> byId = new HashMap<>();
    static final List<Area> areas = new ArrayList<>();
    static final List<int[]> armor = new ArrayList<>();
    static final List<int[]> jogress = new ArrayList<>();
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
                d.id = o.getInt("id"); d.name = o.getString("n"); d.stage = o.getInt("s"); d.attr = o.optString("a");
                JSONArray ev = o.getJSONArray("ev");
                for (int k = 0; k < ev.length(); k++) {
                    JSONObject e = ev.getJSONObject(k);
                    JSONArray cc = e.getJSONArray("c");
                    Evo x = new Evo();
                    x.to = e.getInt("to"); x.minCM = cc.getInt(0); x.maxCM = cc.getInt(1); x.minTr = cc.getInt(2);
                    x.maxTr = cc.getInt(3); x.minBattles = cc.getInt(4); x.minWin = cc.getInt(5); x.text = e.optString("t");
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
    static void draw(android.graphics.Canvas c, Bitmap b, android.graphics.RectF dst, android.graphics.Paint p) {
        if (b == null) return;
        Bitmap h = hd(b);
        if (h == b) { c.drawBitmap(b, null, dst, p); return; }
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
            for (int i = 0; i < r.length; i++) r[i] = Math.max(80, a.getInt(i));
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
