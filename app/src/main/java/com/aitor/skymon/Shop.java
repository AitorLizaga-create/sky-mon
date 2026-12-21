package com.aitor.skymon;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Tienda: accesorios para tu Digimon (los colocas encima del sprite donde quieras) y muebles/decoracion para su casa.
 * Todo es pixel art propio y se compra con monedas.
 */
final class Shop {
    static final int ACC = 0, DEC = 1;

    static final class Item {
        final String id, name; final int type, price; final String[] art;
        Item(String id, String name, int type, int price, String... art) { this.id = id; this.name = name; this.type = type; this.price = price; this.art = art; }
    }

    // colores del pixel art: R rojo, Y amarillo, W blanco, K negro, B azul, G verde, O marron, P rosa, C celeste, V morado, S gris
    static int color(char ch) {
        switch (ch) {
            case 'R': return 0xFFE53935; case 'Y': return 0xFFFFD23F; case 'W': return 0xFFFFFFFF; case 'K': return 0xFF1A1A22;
            case 'B': return 0xFF2F6FD8; case 'G': return 0xFF3FAE4F; case 'O': return 0xFF9A5B2E; case 'P': return 0xFFFF7AB6;
            case 'C': return 0xFF7FD8FF; case 'V': return 0xFF8E5BD8; case 'S': return 0xFF9AA3B5; case 'D': return 0xFF5E3417;
            case 'L': return 0xFF8BE04F; case 'N': return 0xFF2A2F45;
            case 'r': return 0xFF9E1B2C; case 'y': return 0xFFC9902A; case 'w': return 0xFFB8C7D6;
        }
        return 0;
    }

    static final Item[] ITEMS = {
            // ---- accesorios
            new Item("party", "Gorro de fiesta", ACC, 60,
                    "....Y....", "...YRY...", "...RRR...", "..RRYRR..", "..RYRRR..", ".RRRRYRR.", ".RYRRRRR.", "RRRRYRRRR", "WWWWWWWWW"),
            new Item("santa", "Gorro navideño", ACC, 100,
                    "......KKKKK.....", "....KKRRRRRK....", "...KRRRRRRRRK...", "..KrRRRRRRRRRK..", "..KrRRRRRRRRRK..", ".KrRRRRRRRRRRRK.",
                    "KWKrRRRRRRRRRRK.", "KWWKKKKKKKKKKKKK", "KWWKWWWWWWWWWWWK", ".KKKWwWWwWWwWWwK", "....KKKKKKKKKKKK"),
            new Item("crown", "Corona", ACC, 150,
                    ".K.....K.....K.", "KYK...KYK...KYK", "KYYK.KYYYK.KYYK", "KYYYKYYYYYKYYYK", "KYYYYYYYYYYYYYK", "KYyYYRYYYBYYyYK", "KYYYYYYYYYYYYYK", ".KKKKKKKKKKKKK."),
            new Item("shades", "Gafas pixel", ACC, 80,
                    "KKKKKKKKKKKKKKKKKKKKKK..", "KWKKKKKKK..KWKKKKKKK.KK.", ".KWKKKKK....KWKKKKK...KK", "..KKKKK......KKKKK......"),
            new Item("shades2", "Gafas redondas", ACC, 80,
                    "..KKKK....KKKK.......", ".KKKKKK..KKKKKK......", "KWKKKKKKKKWKKKKKKKKKK", "KKWKKKK..KKWKKKK...KK", ".KKKKKK..KKKKKK......", "..KKKK....KKKK......."),
            new Item("shades3", "Gafas de villano", ACC, 100,
                    "KKKKKKKKKKKKKKKKKKKK..", "KKKKKKKKKKKKKKKKKKKKKK", "KWKKKKKKK.KWKKKKKKK..K", ".KWKKKKK...KWKKKKK....", "..KKKKK.....KKKKK....."),
            new Item("bow", "Pajarita", ACC, 50,
                    ".K.........K.", "KRK.......KRK", "KRRK.KKK.KRRK", "KRrRKRRRKRrRK", "KRRRKRrRKRRRK", "KRrRKRRRKRrRK", "KRRK.KKK.KRRK", "KRK.......KRK", ".K.........K."),
            new Item("cap", "Gorra", ACC, 70,
                    "...BBBBB....", "..BBBWBBB...", ".BBBBBBBBB..", ".BBBBBBBBBBBB"),
            new Item("tophat", "Sombrero de copa", ACC, 120,
                    "..KKKKKK..", "..KKKKKK..", "..KKKKKK..", "..RRRRRR..", "KKKKKKKKKK"),
            new Item("flower", "Flor", ACC, 30,
                    ".P.P.", "PPYPP", ".PPP.", "..G..", ".GG.."),
            new Item("scarf", "Bufanda", ACC, 90,
                    "RRRRRRRRRR", "RWRWRWRWRR", ".......RR.", ".......RW.", ".......RR."),
            new Item("halo", "Aureola", ACC, 200,
                    "..YYYYY..", ".Y.....Y.", "..YYYYY.."),
            new Item("horns", "Cuernos", ACC, 140,
                    "R.......R", "RR.....RR", ".RR...RR.", "..R...R.."),
            // ---- muebles y decoracion
            new Item("plant", "Planta", DEC, 40,
                    "...G.G...", "..GLGLG..", ".GGGLGGG.", "..GGGGG..", "...GGG...", "..OOOOO..", "..ODDDO..", "...OOO..."),
            new Item("lamp", "Lámpara", DEC, 60,
                    "..YYYYY..", ".YYWYYYY.", "YYYYYYYYY", "....K....", "....K....", "....K....", "....K....", "..KKKKK.."),
            new Item("bed", "Cama", DEC, 180,
                    "O...........", "OWW.........", "OWWBBBBBBBBB", "OBBBBCBBBBBB", "ODDDDDDDDDDO", "O..........O"),
            new Item("rug", "Alfombra", DEC, 70,
                    ".VVVVVVVVVVVV.", "VVYVVYVVYVVYVV", ".VVVVVVVVVVVV."),
            new Item("ball", "Pelota", DEC, 30,
                    "..RRR..", ".RWWRR.", "RWRRRRR", "RRRRRRR", ".RRRRR.", "..RRR.."),
            new Item("chest", "Cofre", DEC, 120,
                    ".OOOOOOOO.", "OOYOOOOYOO", "DDDDYYDDDD", "OOOOYYOOOO", "OOOOOOOOOO"),
            new Item("tv", "Tele", DEC, 160,
                    ".KKKKKKKKK.", ".KBBBBBBBK.", ".KBCBBBBBK.", ".KBBBBBBBK.", ".KKKKKKKKK.", "...K...K..."),
            new Item("cushion", "Cojín", DEC, 40,
                    ".PPPPPP.", "PPWPPPPP", "PPPPPPPP", ".PPPPPP."),
            new Item("shelf", "Estantería", DEC, 140,
                    "OOOOOOOOOO", "ORBYOGRBOO", "OOOOOOOOOO", "OGYOOBRYGO", "OOOOOOOOOO", "O........O"),
            new Item("trophy", "Trofeo", DEC, 250,
                    "YY.YYY.YY", ".YYYYYYY.", "..YYYYY..", "...YYY...", "....Y....", "..OOOOO.."),
    };

    static Item item(String id) { for (Item i : ITEMS) if (i.id.equals(id)) return i; return null; }

    static void drawArt(Canvas c, Item it, float x, float y, float px, Paint p, boolean mirror) {
        int w = it.art[0].length();
        for (int yy = 0; yy < it.art.length; yy++)
            for (int xx = 0; xx < it.art[yy].length(); xx++) {
                int col = color(it.art[yy].charAt(xx));
                if (col == 0) continue;
                p.setColor(col);
                int dx = mirror ? w - 1 - xx : xx;
                c.drawRect(x + dx * px, y + yy * px, x + (dx + 1) * px + 0.5f, y + (yy + 1) * px + 0.5f, p);
            }
    }

    // =============================================================== inventario (va en los datos sociales, que se guardan en la cuenta)
    /** Copia en memoria de los datos sociales (la escena la lee en cada fotograma); se borra al guardar. */
    static JSONObject cache;
    static JSONObject data(Context c) { if (cache == null) cache = Social.st(c); return cache; }

    static boolean owned(Context c, String id) {
        JSONArray a = data(c).optJSONArray("owned");
        for (int i = 0; a != null && i < a.length(); i++) if (id.equals(a.optString(i))) return true;
        return false;
    }

    /** Accesorios puestos: id -> [x, y, escala] (x,y = centro en fraccion del sprite; escala 1 = mismo tamano de pixel que el Digimon). */
    static JSONObject worn(Context c) { JSONObject o = data(c).optJSONObject("worn"); return o != null ? o : new JSONObject(); }

    /** Muebles colocados: lista de [id, x, y, escala] (x = fraccion del ancho, y = fraccion del alto donde apoya). */
    static JSONArray decor(Context c) { JSONArray a = data(c).optJSONArray("decor"); return a != null ? a : new JSONArray(); }

    static void buy(MainActivity a, Item it, Runnable after) {
        int coins = Social.coins(a);
        if (coins < it.price) { Social.toast(a, "Te faltan " + (it.price - coins) + " monedas", false); return; }
        new AlertDialog.Builder(a).setTitle("¿Comprar " + it.name + "?").setMessage(it.price + " 🪙  (tienes " + coins + ")")
                .setPositiveButton("Comprar", (d, w) -> {
                    JSONObject s = Social.st(a);
                    try {
                        JSONArray o = s.optJSONArray("owned");
                        if (o == null) { o = new JSONArray(); s.put("owned", o); }
                        o.put(it.id);
                        s.put("coins", s.optInt("coins", 0) - it.price);
                    } catch (Exception ignored) { }
                    Social.save(a, s);
                    Social.sendProfile(a);
                    Sfx.coin(a);
                    Social.toast(a, "¡" + it.name + " comprado!", true);
                    if (it.type == ACC) editAccessory(a, it, after); else placeDecor(a, it, -1, after);
                }).setNegativeButton("Cancelar", null).show();
    }

    // =============================================================== pestana Tienda
    static LinearLayout page;

    static View buildPage(MainActivity a) {
        ScrollView sv = new ScrollView(a);
        page = a.column();
        sv.addView(page);
        return sv;
    }

    static void refreshPage(MainActivity a) {
        LinearLayout l = page;
        l.removeAllViews();
        l.addView(a.button("← Volver a Más", 0xFF3B4A6B, v -> { Sfx.tab(a); a.select(3); }));
        l.addView(a.title("Tienda"));
        TextView coins = new TextView(a);
        coins.setText("🪙 " + Social.coins(a) + " monedas");
        coins.setTextColor(0xFFFFE066); coins.setTextSize(20); coins.setTypeface(Typeface.DEFAULT_BOLD);
        coins.setPadding((int) (4 * a.d), 0, 0, (int) (6 * a.d));
        l.addView(coins);
        l.addView(a.section("Accesorios para tu Digimon"));
        l.addView(a.note("Cómpralos y colócalos donde quieras encima de tu Digimon (arrastra y pellizca)."));
        l.addView(grid(a, ACC));
        l.addView(a.section("Muebles y decoración"));
        l.addView(a.note("Se ponen en la casa de tu Digimon. Puedes moverlos cuando quieras."));
        l.addView(grid(a, DEC));
    }

    static View grid(MainActivity a, int type) {
        float d = a.d;
        GridLayout g = new GridLayout(a);
        g.setColumnCount(3);
        int cell = (int) ((a.getResources().getDisplayMetrics().widthPixels - 40 * d) / 3);
        JSONObject worn = worn(a);
        JSONArray dec = decor(a);
        for (Item it : ITEMS) {
            if (it.type != type) continue;
            boolean has = owned(a, it.id);
            boolean on = type == ACC ? worn.has(it.id) : placedIndex(dec, it.id) >= 0;
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setPadding((int) (6 * d), (int) (8 * d), (int) (6 * d), (int) (8 * d));
            GradientDrawable bg = a.round(0xFF0B1222, 14);
            bg.setStroke((int) (2 * d), on ? 0xFF7FE3B0 : has ? 0xFF3D9BFF : 0xFF26324D);
            box.setBackground(bg);
            View art = new View(a) {
                final Paint p = new Paint();
                @Override protected void onDraw(Canvas c) {
                    int w = it.art[0].length(), h = it.art.length;
                    float px = Math.min(getWidth() / (float) (w + 2), getHeight() / (float) (h + 2));
                    drawArt(c, it, (getWidth() - w * px) / 2, (getHeight() - h * px) / 2, px, p, false);
                }
            };
            box.addView(art, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (56 * d)));
            TextView n = new TextView(a);
            n.setText(it.name);
            n.setTextColor(Color.WHITE); n.setTextSize(12); n.setTypeface(Typeface.DEFAULT_BOLD); n.setGravity(Gravity.CENTER);
            box.addView(n);
            TextView pr = new TextView(a);
            pr.setText(on ? (type == ACC ? "✓ Puesto" : "✓ Colocado") : has ? (type == ACC ? "Ponértelo" : "Colocar") : it.price + " 🪙");
            pr.setTextColor(on ? 0xFF7FE3B0 : has ? 0xFF3D9BFF : 0xFFFFE066); pr.setTextSize(12); pr.setGravity(Gravity.CENTER);
            box.addView(pr);
            Runnable again = () -> { a.refresh(); refreshPage(a); };
            box.setOnClickListener(v -> {
                Sfx.tap(a);
                if (!has) { buy(a, it, again); return; }
                if (type == ACC) editAccessory(a, it, again); else placeDecor(a, it, placedIndex(decor(a), it.id), again);
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell - (int) (8 * d);
            lp.setMargins((int) (4 * d), (int) (4 * d), (int) (4 * d), (int) (4 * d));
            g.addView(box, lp);
        }
        return g;
    }

    static int placedIndex(JSONArray dec, String id) {
        for (int i = 0; i < dec.length(); i++) { JSONArray x = dec.optJSONArray(i); if (x != null && id.equals(x.optString(0))) return i; }
        return -1;
    }

    // =============================================================== colocar un accesorio sobre el Digimon
    static void editAccessory(MainActivity a, Item it, Runnable after) {
        Game g = a.game;
        if (!g.hasPet()) { Social.toast(a, "Primero ten un Digimon", false); return; }
        JSONArray cur = worn(a).optJSONArray(it.id);
        final float[] pos = cur != null ? new float[]{(float) cur.optDouble(0), (float) cur.optDouble(1), (float) cur.optDouble(2)} : new float[]{0.5f, 0.18f, 1f};
        Bitmap spr = Data.frame(a, g.id, "idle", 0);
        View ed = new View(a) {
            final Paint p = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG);
            float lastX, lastY;
            final ScaleGestureDetector pinch = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector det) { pos[2] = Math.max(0.3f, Math.min(4f, pos[2] * det.getScaleFactor())); invalidate(); return true; }
            });
            RectF box() {
                float w = getWidth(), h = getHeight() * 0.8f;
                if (spr == null) return new RectF(0, 0, w, h);
                float sc = Math.max(1, (float) Math.floor(Math.min(w * 0.7f / spr.getWidth(), h * 0.85f / spr.getHeight())));
                float bw = spr.getWidth() * sc, bh = spr.getHeight() * sc;
                return new RectF((w - bw) / 2, (h - bh) / 2 + h * 0.08f, (w + bw) / 2, (h + bh) / 2 + h * 0.08f);
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                pinch.onTouchEvent(e);
                RectF r = box();
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1 && !pinch.isInProgress()) {
                    pos[0] += (e.getX() - lastX) / r.width(); pos[1] += (e.getY() - lastY) / r.height();
                    pos[0] = Math.max(-0.3f, Math.min(1.3f, pos[0])); pos[1] = Math.max(-0.4f, Math.min(1.3f, pos[1]));
                    lastX = e.getX(); lastY = e.getY();
                    invalidate();
                } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) { lastX = e.getX(0); lastY = e.getY(0); }
                return true;
            }
            @Override protected void onDraw(Canvas c) {
                c.drawColor(0xFF101828);
                RectF r = box();
                p.setColor(0xFF1E2A44);
                c.drawRoundRect(new RectF(r.left - 10, r.top - 10, r.right + 10, r.bottom + 10), 24, 24, p);
                if (spr != null) {
                    Paint px = new Paint(); px.setFilterBitmap(false);
                    c.drawBitmap(spr, new Rect(0, 0, spr.getWidth(), spr.getHeight()), r, px);
                }
                float sp = spr != null ? r.width() / spr.getWidth() : 4;
                drawWorn(c, it, pos, r, sp, p, false);
                t.setColor(0xFF9FB3D9); t.setTextSize(13 * a.d); t.setTextAlign(Paint.Align.CENTER);
                c.drawText("Arrastra para moverlo · pellizca para cambiar el tamaño", getWidth() / 2f, getHeight() * 0.92f, t);
            }
        };
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101828);
        root.setPadding((int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d));
        TextView title = a.title(it.name + " para " + Data.name(g.id));
        root.addView(title);
        root.addView(ed, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout row = new LinearLayout(a);
        row.addView(a.button("Quitar", 0xFF8A2B2B, v -> {
            JSONObject s = Social.st(a);
            JSONObject w = s.optJSONObject("worn");
            if (w != null) w.remove(it.id);
            Social.save(a, s);
            a.closeOverlay(); after.run();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(a.button("✓ Guardar", 0xFF2E8A5B, v -> {
            JSONObject s = Social.st(a);
            try {
                JSONObject w = s.optJSONObject("worn");
                if (w == null) { w = new JSONObject(); s.put("worn", w); }
                w.put(it.id, new JSONArray().put(pos[0]).put(pos[1]).put(pos[2]));
            } catch (Exception ignored) { }
            Social.save(a, s);
            Sfx.ok(a);
            a.closeOverlay(); after.run();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);
        a.openOverlay(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
    }

    /** Dibuja un accesorio: pos = [x, y, escala] relativos al rectangulo del sprite; sp = tamano de pixel del sprite. */
    static void drawWorn(Canvas c, Item it, float[] pos, RectF r, float sp, Paint p, boolean mirror) {
        float px = sp * pos[2];
        int w = it.art[0].length(), h = it.art.length;
        float cx = r.left + r.width() * pos[0], cy = r.top + r.height() * pos[1];
        drawArt(c, it, cx - w * px / 2, cy - h * px / 2, px, p, mirror);
    }

    /** Llamado por la escena de casa, dentro del giro del sprite: asi el accesorio mira hacia donde mira el Digimon. */
    static void drawAccessories(Context ctx, Canvas c, RectF spriteRect, float spritePx, Paint p) {
        JSONObject w = worn(ctx);
        java.util.Iterator<String> keys = w.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            Item it = item(id);
            JSONArray v = w.optJSONArray(id);
            if (it == null || v == null) continue;
            drawWorn(c, it, new float[]{(float) v.optDouble(0), (float) v.optDouble(1), (float) v.optDouble(2)}, spriteRect, spritePx, p, false);
        }
    }

    /** Muebles en la casa (detras del Digimon). */
    static void drawDecor(Context ctx, Canvas c, int w, int h, Paint p) {
        JSONArray dec = decor(ctx);
        float base = Math.max(2, h / 60f);
        for (int i = 0; i < dec.length(); i++) {
            JSONArray x = dec.optJSONArray(i);
            Item it = x != null ? item(x.optString(0)) : null;
            if (it == null) continue;
            float px = base * (float) x.optDouble(3, 1);
            float iw = it.art[0].length() * px, ih = it.art.length * px;
            float cx = w * (float) x.optDouble(1), bottom = h * (float) x.optDouble(2);
            drawArt(c, it, cx - iw / 2, bottom - ih, px, p, false);
        }
    }

    // =============================================================== colocar un mueble en la casa
    static void placeDecor(MainActivity a, Item it, int index, Runnable after) {
        JSONArray cur = index >= 0 ? decor(a).optJSONArray(index) : null;
        final float[] pos = cur != null ? new float[]{(float) cur.optDouble(1), (float) cur.optDouble(2), (float) cur.optDouble(3, 1)} : new float[]{0.5f, 0.88f, 1f};
        View ed = new View(a) {
            final Paint p = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG);
            float lastX, lastY;
            final ScaleGestureDetector pinch = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector det) { pos[2] = Math.max(0.4f, Math.min(4f, pos[2] * det.getScaleFactor())); invalidate(); return true; }
            });
            @Override public boolean onTouchEvent(MotionEvent e) {
                pinch.onTouchEvent(e);
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1 && !pinch.isInProgress()) {
                    pos[0] = Math.max(0.05f, Math.min(0.95f, pos[0] + (e.getX() - lastX) / getWidth()));
                    pos[1] = Math.max(0.2f, Math.min(1f, pos[1] + (e.getY() - lastY) / getHeight()));
                    lastX = e.getX(); lastY = e.getY();
                    invalidate();
                } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) { lastX = e.getX(0); lastY = e.getY(0); }
                return true;
            }
            @Override protected void onDraw(Canvas c) {
                int w = getWidth(), h = getHeight();
                Bitmap bg = Data.homeBg(a, a.game.homeBg);
                if (bg != null) {
                    Paint px = new Paint(); px.setFilterBitmap(false);
                    float sc = Math.max((float) w / bg.getWidth(), (float) h / bg.getHeight());
                    float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
                    c.drawBitmap(bg, new Rect(0, 0, bg.getWidth(), bg.getHeight()), new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), px);
                }
                // los demas muebles, y el que estas moviendo encima
                JSONArray dec = decor(a);
                float base = Math.max(2, h / 60f);
                for (int i = 0; i < dec.length(); i++) {
                    if (i == index) continue;
                    JSONArray x = dec.optJSONArray(i);
                    Item o = x != null ? item(x.optString(0)) : null;
                    if (o == null) continue;
                    float px = base * (float) x.optDouble(3, 1);
                    drawArt(c, o, w * (float) x.optDouble(1) - o.art[0].length() * px / 2, h * (float) x.optDouble(2) - o.art.length * px, px, p, false);
                }
                float px = base * pos[2];
                drawArt(c, it, w * pos[0] - it.art[0].length() * px / 2, h * pos[1] - it.art.length * px, px, p, false);
                t.setColor(Color.WHITE); t.setTextSize(13 * a.d); t.setTextAlign(Paint.Align.CENTER);
                t.setShadowLayer(4, 0, 1, Color.BLACK);
                c.drawText("Arrastra para moverlo · pellizca para el tamaño", w / 2f, 22 * a.d, t);
            }
        };
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101828);
        root.setPadding((int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d));
        root.addView(a.title("Colocar: " + it.name));
        FrameLayout frame = new FrameLayout(a);
        frame.setBackground(a.round(0xFF1E2A44, 22));
        frame.setClipToOutline(true);
        frame.addView(ed);
        root.addView(frame, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (300 * a.d)));
        root.addView(a.note("Es la casa de tu Digimon: lo que coloques aquí sale detrás de él."));
        LinearLayout row = new LinearLayout(a);
        row.addView(a.button("Guardar en el inventario", 0xFF8A2B2B, v -> {
            if (index >= 0) {
                JSONObject s = Social.st(a);
                JSONArray dec = s.optJSONArray("decor");
                if (dec != null) dec.remove(index);
                Social.save(a, s);
            }
            a.closeOverlay(); after.run();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(a.button("✓ Colocar", 0xFF2E8A5B, v -> {
            JSONObject s = Social.st(a);
            try {
                JSONArray dec = s.optJSONArray("decor");
                if (dec == null) { dec = new JSONArray(); s.put("decor", dec); }
                JSONArray entry = new JSONArray().put(it.id).put(pos[0]).put(pos[1]).put(pos[2]);
                if (index >= 0 && index < dec.length()) dec.put(index, entry); else dec.put(entry);
            } catch (Exception ignored) { }
            Social.save(a, s);
            Sfx.ok(a);
            a.closeOverlay(); after.run();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);
        a.openOverlay(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
    }
}
