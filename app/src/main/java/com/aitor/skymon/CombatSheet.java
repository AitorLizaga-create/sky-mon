package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;

/**
 * Hoja de combate de un Digimon (assets/tales/combate/<nombre>/: sheet.json + una tira PNG por animacion). Cada tira
 * tiene n fotogramas de w x h, con el centro del cuerpo en ax y los pies abajo. La usa la cinematica de Tales.
 */
final class CombatSheet {
    JSONObject meta; String dir; boolean faceLeft;
    private final HashMap<String, Bitmap> strips = new HashMap<>();
    private static final HashMap<String, CombatSheet> cache = new HashMap<>();

    static CombatSheet of(Context c, String name) {
        String key = name.toLowerCase().replace(" ", "_");
        if (cache.containsKey(key)) return cache.get(key);
        CombatSheet sh = null;
        try (InputStream in = c.getAssets().open("tales/combate/" + key + "/sheet.json")) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            sh = new CombatSheet();
            sh.meta = new JSONObject(bo.toString("UTF-8"));
            sh.dir = "tales/combate/" + key + "/";
            sh.faceLeft = !"right".equals(sh.meta.optString("face"));
        } catch (Exception e) { sh = null; }
        cache.put(key, sh);
        return sh;
    }

    boolean has(String a) { return meta.optJSONObject(a) != null; }

    int count(String a) { JSONObject m = meta.optJSONObject(a); return m == null ? 1 : Math.max(1, m.optInt("n", 1)); }

    int frameAt(String a, long ms, boolean loop) {
        JSONObject m = meta.optJSONObject(a);
        if (m == null) return 0;
        int n = Math.max(1, m.optInt("n", 1)), f = (int) (Math.max(0, ms) / Math.max(20, m.optInt("ms", 80)));
        return loop ? f % n : Math.min(n - 1, f);
    }

    /** Un fotograma con el centro del cuerpo en cx y los pies en footY; idleH = lo que mide en pantalla el reposo. */
    void draw(Context ctx, Canvas c, String anim, int frame, float cx, float footY, float idleH, boolean wantRight, Paint px) {
        JSONObject m = meta.optJSONObject(anim);
        if (m == null) { anim = "idle"; m = meta.optJSONObject(anim); frame = 0; }
        if (m == null) return;
        Bitmap b = strips.get(anim);
        if (b == null && !strips.containsKey(anim)) { b = Data.bitmap(ctx, dir + anim + ".png"); strips.put(anim, b); }
        if (b == null) return;
        JSONObject id = meta.optJSONObject("idle");
        float sc = idleH / Math.max(1, id != null ? id.optInt("h", 60) : 60);
        int n = Math.max(1, m.optInt("n", 1)), w = m.optInt("w"), h = m.optInt("h");
        frame = Math.max(0, Math.min(n - 1, frame));
        float ax = (float) m.optDouble("ax", w / 2.0);
        c.save();
        if (wantRight == faceLeft) c.scale(-1, 1, cx, 0);
        c.drawBitmap(b, new Rect(frame * w, 0, (frame + 1) * w, h), new RectF(cx - ax * sc, footY - h * sc, cx + (w - ax) * sc, footY), px);
        c.restore();
    }
}
