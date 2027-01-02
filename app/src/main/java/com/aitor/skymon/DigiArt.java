package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/**
 * Arte "grande" de cada Digimon para la pantalla de Estado, sacado de la API publica DAPI (digi-api.com, datos de
 * Wikimon). Se busca por nombre, se quita el fondo blanco y se guarda en el movil: solo se descarga una vez.
 * Si no hay internet o no se encuentra, se usa el sprite pixel de siempre.
 */
final class DigiArt {
    private DigiArt() { }

    interface Done { void got(Bitmap b); }

    private static final String API = "https://digi-api.com/api/v1/digimon";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final HashMap<Integer, Bitmap> MEM = new HashMap<>();
    private static final Set<Integer> LOADING = new HashSet<>();
    private static final String CUT = ".v3.png";                   // cambiar la version rehace los recortes
    private static final long RETRY_MS = 3L * 24 * 3600 * 1000;      // si no se encontro, se vuelve a probar a los 3 dias

    private static final String WIKIMON = "https://wikimon.net/images/";
    private static JSONObject collectors;

    /** Ruta del arte de Digimon Collectors (Wikimon) para este Digimon, o null si no hay (entonces digi-api.com). */
    static synchronized String collectorsPath(Context c, int id) {
        if (collectors == null) {
            try (InputStream in = c.getAssets().open("arte_collectors.json")) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                collectors = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
            } catch (Exception e) { collectors = new JSONObject(); }
        }
        String p = collectors.optString(String.valueOf(id), "");
        return p.isEmpty() ? null : p;
    }

    /** De donde sale el arte (para el credito bajo el dibujo). */
    static String source(Context c, int id) { return collectorsPath(c, id) != null ? "arte: Digimon Collectors · Wikimon" : "arte: digi-api.com · Wikimon"; }

    /** Nombre base de los ficheros: los de Collectors llevan "c" para no mezclarse con lo bajado de digi-api. */
    private static String base(Context c, int id) { return collectorsPath(c, id) != null ? id + "c" : String.valueOf(id); }

    private static File dir(Context c) { File f = new File(c.getFilesDir(), "art"); if (!f.exists()) f.mkdirs(); return f; }

    /** Lo que ya hay guardado (o null). */
    static synchronized Bitmap cached(Context c, int id) {
        Bitmap b = MEM.get(id);
        if (b != null) return b;
        String bn = base(c, id);
        File f = new File(dir(c), bn + CUT);
        if (f.exists()) {
            b = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b != null) { MEM.put(id, b); return b; }
        }
        for (String old : new String[]{id + ".png", bn + ".v2.png"}) new File(dir(c), old).delete();   // recortes de versiones anteriores
        File raw = new File(dir(c), bn + ".raw");                  // ya descargado: se vuelve a recortar sin internet
        if (raw.exists()) {
            Bitmap o = BitmapFactory.decodeFile(raw.getAbsolutePath());
            if (o != null) {
                b = clean(o);
                try (FileOutputStream os = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, os); } catch (Exception ignored) { }
                MEM.put(id, b);
                return b;
            }
        }
        return null;
    }

    /** Carga el arte (de la memoria, del movil o de internet) y lo entrega en el hilo principal. null = no hay. */
    static void load(Context ctx, int id, Done done) {
        Context c = ctx.getApplicationContext();
        Bitmap have = cached(c, id);
        if (have != null) { done.got(have); return; }
        String bn = base(c, id);
        String col = collectorsPath(c, id);
        File miss = new File(dir(c), bn + ".none");
        if (miss.exists() && System.currentTimeMillis() - miss.lastModified() < RETRY_MS) { done.got(null); return; }
        synchronized (DigiArt.class) { if (!LOADING.add(id)) return; }
        String name = Data.name(id);
        new Thread(() -> {
            Bitmap out = null;
            try {
                String url = col != null ? WIKIMON + col : findImage(name);
                if (url != null) {
                    byte[] raw = get(url);
                    Bitmap b = raw != null ? BitmapFactory.decodeByteArray(raw, 0, raw.length) : null;
                    if (b != null) {
                        try (FileOutputStream os = new FileOutputStream(new File(dir(c), bn + ".raw"))) { os.write(raw); } catch (Exception ignored) { }
                        out = clean(b);
                        try (FileOutputStream os = new FileOutputStream(new File(dir(c), bn + CUT))) { out.compress(Bitmap.CompressFormat.PNG, 100, os); }
                        synchronized (DigiArt.class) { MEM.put(id, out); }
                    }
                }
                if (out == null) try { new FileOutputStream(miss).close(); } catch (Exception ignored) { }
            } catch (Exception ignored) { }
            final Bitmap res = out;
            synchronized (DigiArt.class) { LOADING.remove(id); }
            MAIN.post(() -> done.got(res));
        }).start();
    }

    /** "Metal Greymon", "MetalGreymon", "Rapidmon (Perfect)" y "Rapidmon Perfect" se comparan igual. */
    private static String norm(String s) { return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    private static String findImage(String name) throws Exception {
        String want = norm(name);
        if (want.isEmpty()) return null;
        // 1) directo por nombre sin espacios (la mayoria: "LadyDevimon", "WarGreymon"...)
        JSONObject one = json(API + "/" + URLEncoder.encode(name.replace(" ", ""), "UTF-8").replace("+", "%20"));
        String u = imageOf(one, want);
        if (u != null) return u;
        // 2) busqueda por la primera palabra y quedarse con el que se llame igual
        String first = name.trim().split("\\s+")[0];
        JSONObject list = json(API + "?name=" + URLEncoder.encode(first, "UTF-8") + "&pageSize=100");
        JSONArray content = list != null ? list.optJSONArray("content") : null;
        if (content != null)
            for (int i = 0; i < content.length(); i++) {
                JSONObject it = content.optJSONObject(i);
                if (it != null && norm(it.optString("name")).equals(want)) {
                    String img = it.optString("image", "");
                    if (img.startsWith("https://")) return img;
                    JSONObject full = json(API + "/" + it.optInt("id"));
                    u = imageOf(full, null);
                    if (u != null) return u;
                }
            }
        return null;
    }

    private static String imageOf(JSONObject o, String want) {
        if (o == null) return null;
        if (want != null && !norm(o.optString("name")).equals(want)) return null;
        JSONArray im = o.optJSONArray("images");
        if (im == null || im.length() == 0) return null;
        String h = im.optJSONObject(0) != null ? im.optJSONObject(0).optString("href", "") : "";
        return h.startsWith("https://") ? h : null;
    }

    private static JSONObject json(String url) {
        try { byte[] b = get(url); return b != null ? new JSONObject(new String(b, "UTF-8")) : null; } catch (Exception e) { return null; }
    }

    private static byte[] get(String url) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(8000); h.setReadTimeout(12000);
            h.setRequestProperty("User-Agent", "Sky-Mon (app fan de vpet)");
            if (h.getResponseCode() != 200) return null;
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n, total = 0;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); total += n; if (total > 8_000_000) return null; }
                return bo.toByteArray();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * Recorte suave: reduce a 360 px como mucho y quita el fondo (el color de los bordes) con transparencia gradual
     * en el contorno, le quita el halo blanco a los pixeles del borde, se come 1 px de contorno y difumina donde el
     * dibujo toca el borde de la imagen. Si la imagen ya es transparente, solo se difuminan los bordes.
     */
    static Bitmap clean(Bitmap src) {
        int max = 640;                                    // nitido en pantallas grandes
        float k = Math.min(1f, max / (float) Math.max(src.getWidth(), src.getHeight()));
        Bitmap b = k < 1 ? Bitmap.createScaledBitmap(src, Math.round(src.getWidth() * k), Math.round(src.getHeight() * k), true) : src;
        b = b.copy(Bitmap.Config.ARGB_8888, true);
        int w = b.getWidth(), h = b.getHeight(), n = w * h;
        int[] px = new int[n];
        b.getPixels(px, 0, w, 0, 0, w, h);
        float[] a = new float[n];
        // borde de la imagen
        int nb = 2 * w + 2 * h, clear = 0;
        int[] br = new int[nb], bgc = new int[nb], bb = new int[nb];
        int q = 0;
        for (int x = 0; x < w; x++) for (int i : new int[]{x, (h - 1) * w + x}) { int c = px[i]; if ((c >>> 24) < 20) clear++; br[q] = (c >> 16) & 255; bgc[q] = (c >> 8) & 255; bb[q++] = c & 255; }
        for (int y = 0; y < h; y++) for (int i : new int[]{y * w, y * w + w - 1}) { int c = px[i]; if ((c >>> 24) < 20) clear++; br[q] = (c >> 16) & 255; bgc[q] = (c >> 8) & 255; bb[q++] = c & 255; }
        boolean transparent = clear >= nb / 2;
        for (int i = 0; i < n; i++) a[i] = (px[i] >>> 24) / 255f;
        int R = 255, G = 255, B = 255;
        int[] sr = br.clone(), sg = bgc.clone(), sb = bb.clone();
        java.util.Arrays.sort(sr); java.util.Arrays.sort(sg); java.util.Arrays.sort(sb);
        R = sr[nb / 2]; G = sg[nb / 2]; B = sb[nb / 2];                             // color del fondo (mediana del borde)
        int same = 0;
        for (int i = 0; i < nb; i++) if (Math.max(Math.abs(br[i] - R), Math.max(Math.abs(bgc[i] - G), Math.abs(bb[i] - B))) <= 24) same++;
        // fondo blanco y liso -> se recorta; transparente -> se deja; fondo con escena (cartas) -> carta con esquinas redondas
        boolean matte = !transparent && Math.min(R, Math.min(G, B)) >= 215 && same >= nb * 0.7f;
        if (!transparent && !matte) { b.setPixels(px, 0, w, 0, 0, w, h); return card(b); }
        if (matte) {
            float[] dist = new float[n];
            for (int i = 0; i < n; i++) { int c = px[i]; dist[i] = Math.max(Math.abs(((c >> 16) & 255) - R), Math.max(Math.abs(((c >> 8) & 255) - G), Math.abs((c & 255) - B))); }
            final float T0 = 14, T1 = 70, TF = 70;
            boolean[] seen = new boolean[n], reg = new boolean[n];
            int[] stack = new int[n];
            int sp = 0;
            for (int x = 0; x < w; x++) for (int i : new int[]{x, (h - 1) * w + x}) if (!seen[i]) { seen[i] = true; stack[sp++] = i; }
            for (int y = 0; y < h; y++) for (int i : new int[]{y * w, y * w + w - 1}) if (!seen[i]) { seen[i] = true; stack[sp++] = i; }
            while (sp > 0) {                                  // fondo unido al borde (cada pixel entra una vez)
                int i = stack[--sp];
                if (dist[i] >= TF) continue;
                reg[i] = true;
                int x = i % w, y = i / w;
                if (x > 0 && !seen[i - 1]) { seen[i - 1] = true; stack[sp++] = i - 1; }
                if (x < w - 1 && !seen[i + 1]) { seen[i + 1] = true; stack[sp++] = i + 1; }
                if (y > 0 && !seen[i - w]) { seen[i - w] = true; stack[sp++] = i - w; }
                if (y < h - 1 && !seen[i + w]) { seen[i + w] = true; stack[sp++] = i + w; }
            }
            for (int i = 0; i < n; i++) if (reg[i]) { float t = Math.max(0, Math.min(1, (dist[i] - T0) / (T1 - T0))); a[i] = t * t * (3 - 2 * t); }
            // contorno suave (media 3x3) y se come 1 px (mitad con la erosion): sin dientes ni halo
            float[] m = new float[n], er = new float[n];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    float sum = 0, mn = 1;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = Math.max(0, Math.min(w - 1, x + dx)), yy = Math.max(0, Math.min(h - 1, y + dy));
                            float v = a[yy * w + xx]; sum += v; if (v < mn) mn = v;
                        }
                    m[y * w + x] = sum / 9; er[y * w + x] = mn;
                }
            for (int i = 0; i < n; i++) {
                boolean edge = m[i] > 0.001f && m[i] < 0.999f;
                float v = edge ? Math.min(a[i], m[i]) : a[i];
                if (reg[i] || edge) v = (v + er[i]) / 2;
                a[i] = v;
            }
        }
        // difumina donde el dibujo toca el borde de la imagen
        float margin = Math.max(4, Math.min(w, h) * 0.06f);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float e = Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y)) / margin;
                if (e < 1) { float t = Math.max(0, e); a[y * w + x] *= t * t * (3 - 2 * t); }
            }
        // color final; al recortar se quita la parte del fondo que llevaba cada pixel del borde
        for (int i = 0; i < n; i++) {
            float v = a[i];
            if (v <= 0.004f) { px[i] = 0; continue; }
            int c = px[i], r = (c >> 16) & 255, g = (c >> 8) & 255, bl = c & 255;
            if (matte && v < 0.999f) {
                r = Math.max(0, Math.min(255, Math.round((r - (1 - v) * R) / v)));
                g = Math.max(0, Math.min(255, Math.round((g - (1 - v) * G) / v)));
                bl = Math.max(0, Math.min(255, Math.round((bl - (1 - v) * B) / v)));
            }
            px[i] = (Math.round(v * 255) << 24) | (r << 16) | (g << 8) | bl;
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
        return b;
    }

    /** Arte con escena de fondo: no se recorta; se deja como una carta con esquinas redondas y un filo claro. */
    static Bitmap card(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        float r = Math.min(w, h) * 0.06f, edge = Math.max(2f, Math.min(w, h) * 0.012f);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                // distancia al borde de un rectangulo redondeado (positiva hacia dentro)
                float qx = Math.abs(x + 0.5f - w / 2f) - (w / 2f - r), qy = Math.abs(y + 0.5f - h / 2f) - (h / 2f - r);
                float out = (float) Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
                float din = -out;
                int i = y * w + x, c = px[i];
                float al = Math.max(0, Math.min(1, din));
                if (al <= 0) { px[i] = 0; continue; }
                int rr = (c >> 16) & 255, gg = (c >> 8) & 255, bl = c & 255;
                if (din < edge) {                                 // filo claro
                    float k = 0.55f * (1 - Math.max(0, din - 1) / edge);
                    rr = Math.round(rr + (255 - rr) * k); gg = Math.round(gg + (255 - gg) * k); bl = Math.round(bl + (255 - bl) * k);
                }
                px[i] = (Math.round(al * 255) << 24) | (rr << 16) | (gg << 8) | bl;
            }
        b.setPixels(px, 0, w, 0, 0, w, h);
        return b;
    }
}
