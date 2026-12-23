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
            // ---- muebles y decoracion (assets/shop/dRC.png: fila y columna de la hoja de muebles)
            new Item("d00", "Armario", DEC, 300),
            new Item("d01", "Librería", DEC, 190),
            new Item("d02", "Estantería", DEC, 150),
            new Item("d03", "Aparador", DEC, 90),
            new Item("d04", "Mesa con taburetes", DEC, 50),
            new Item("d05", "Arbolitos", DEC, 90),
            new Item("d06", "Banco de madera", DEC, 100),
            new Item("d07", "Cuadro de paisaje", DEC, 190),
            new Item("d08", "Mesita", DEC, 60),
            new Item("d09", "Sofá verde", DEC, 170),
            new Item("d10", "Mesa baja", DEC, 70),
            new Item("d11", "Mesa redonda", DEC, 60),
            new Item("d12", "Sofá rojo", DEC, 200),
            new Item("d13", "Banco rojo", DEC, 80),
            new Item("d14", "Banco verde", DEC, 70),
            new Item("d15", "Cama doble", DEC, 140),
            new Item("d16", "Planta", DEC, 60),
            new Item("d17", "Armario tallado", DEC, 190),
            new Item("d18", "Cómoda", DEC, 90),
            new Item("d19", "Mesilla", DEC, 70),
            new Item("d20", "Mesa y taburete", DEC, 60),
            new Item("d21", "Perchero con abrigo", DEC, 70),
            new Item("d22", "Sillas", DEC, 70),
            new Item("d23", "Perchero", DEC, 50),
            new Item("d24", "Banco acolchado", DEC, 70),
            new Item("d25", "Baúl bajo", DEC, 80),
            new Item("d26", "Palmeras", DEC, 120),
            new Item("d27", "Alfombra", DEC, 300),
            new Item("d28", "Radio", DEC, 50),
            new Item("d29", "Macetas", DEC, 70),
            new Item("d30", "Mueble bajo", DEC, 90),
            new Item("d31", "Cocina", DEC, 150),
            new Item("d32", "Espejo", DEC, 140),
            new Item("d33", "Taburete y mesita", DEC, 70),
            new Item("d34", "Arcón", DEC, 90),
            new Item("d35", "Alacena", DEC, 120),
            new Item("d36", "Tocador", DEC, 210),
            new Item("d37", "Taburete", DEC, 60),
            new Item("d38", "Cactus", DEC, 100),
            new Item("d39", "Retrato", DEC, 170),
            new Item("d40", "Cuadritos", DEC, 90),
            new Item("d41", "Puf", DEC, 100),
            new Item("d42", "Barra de bar", DEC, 180),
            new Item("d43", "Pupitre", DEC, 50),
            new Item("d44", "Lámparas de pie", DEC, 60),
            new Item("d45", "Vitrina", DEC, 100),
            new Item("d46", "Apliques", DEC, 60),
            new Item("d47", "Candelabro de pared", DEC, 60),
            new Item("d48", "Banco de jardín", DEC, 90),
            new Item("d49", "Planta grande", DEC, 140),
            new Item("d50", "Estufa", DEC, 110),
            new Item("d51", "Mesa dorada", DEC, 110),
            new Item("d52", "Silla elegante", DEC, 70),
            new Item("d53", "Mesa de madera", DEC, 80),
            new Item("d54", "Piano", DEC, 230),
            new Item("d55", "Diván", DEC, 130),
            new Item("d56", "Candelabros", DEC, 70),
            new Item("d57", "Espejo dorado", DEC, 140),
            new Item("d58", "Piano de cola", DEC, 180),
            new Item("d59", "Planta tropical", DEC, 140),
            new Item("d60", "Espejo ovalado", DEC, 110),
            new Item("d61", "Lavabo", DEC, 60),
            new Item("d62", "Escritorio", DEC, 100),
            new Item("d63", "Globo terráqueo", DEC, 50),
            new Item("d64", "Reloj de pie", DEC, 130),
            new Item("d65", "Nevera", DEC, 190),
            new Item("d66", "Vitrina dorada", DEC, 130),
            new Item("d67", "Fogón", DEC, 140),
            new Item("d68", "Estufa de leña", DEC, 80),
            new Item("d69", "Tapiz rojo", DEC, 160),
            new Item("d70", "Váter", DEC, 80),
            new Item("d71", "Váter moderno", DEC, 80),
            new Item("d72", "Bañera", DEC, 140),
            new Item("d73", "Camas de hierro", DEC, 110),
            new Item("d74", "Palmera", DEC, 80),
            new Item("d75", "Estantería de pan", DEC, 210),
            new Item("d76", "Mostrador", DEC, 90),
            new Item("d77", "Sillón azul", DEC, 100),
            new Item("d78", "Cajonera", DEC, 140),
            new Item("d79", "Cuadro de flores", DEC, 110),
            new Item("d80", "Pila", DEC, 50),
            new Item("d81", "Puerta", DEC, 60),
            new Item("d82", "Recreativa", DEC, 110),
            new Item("d83", "Sofá amarillo", DEC, 130),
            new Item("d84", "Pantalla", DEC, 110),
            new Item("d85", "Tele antigua", DEC, 70),
            new Item("d86", "Chimenea", DEC, 180),
            new Item("d87", "Lavadora", DEC, 130),
            new Item("d88", "Jukebox", DEC, 110),
            new Item("d89", "Radio despertador", DEC, 50),
            new Item("d90", "Mesa con mantel", DEC, 100),
            new Item("d91", "Trono", DEC, 170),
            new Item("d92", "Cama baja", DEC, 130),
            new Item("d93", "Lámpara de mesa", DEC, 50),
            new Item("d94", "Encimera", DEC, 100),
            new Item("d95", "Pizarra", DEC, 90),
            new Item("d96", "Arcón dorado", DEC, 90),
            new Item("d97", "Banco tallado", DEC, 110),
            new Item("d98", "Taburete de bar", DEC, 60),
            new Item("d99", "Estandarte", DEC, 140),
    };

    static Item item(String id) { for (Item i : ITEMS) if (i.id.equals(id)) return i; return null; }

    /** Dibujo en alta (assets/shop/<id>.png, a la resolucion de los sprites); si no esta, el pixel art viejo. */
    static Bitmap bmp(Item it) { return Data.app != null ? Data.bitmap(Data.app, "shop/" + it.id + ".png") : null; }
    static int artW(Item it) { Bitmap b = bmp(it); return b != null ? b.getWidth() : it.art.length > 0 ? it.art[0].length() : 8; }
    static int artH(Item it) { Bitmap b = bmp(it); return b != null ? b.getHeight() : Math.max(1, it.art.length); }
    private static final Paint crisp = new Paint();

    static void drawArt(Canvas c, Item it, float x, float y, float px, Paint p, boolean mirror) {
        Bitmap b = bmp(it);
        if (b != null) {
            crisp.setFilterBitmap(false);
            crisp.setAlpha(p.getAlpha());
            RectF dst = new RectF(x, y, x + b.getWidth() * px, y + b.getHeight() * px);
            c.save();
            if (mirror) c.scale(-1, 1, dst.centerX(), 0);
            c.drawBitmap(b, null, dst, crisp);
            c.restore();
            return;
        }
        if (it.art.length == 0) return;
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

    // muebles viejos -> los nuevos que mas se parecen (los que no tienen pareja se devuelven en monedas)
    private static final String[][] OLD_DEC = {{"plant", "d16", "40"}, {"lamp", "d44", "60"}, {"bed", "d15", "180"}, {"rug", "d27", "70"},
            {"ball", null, "30"}, {"chest", "d34", "120"}, {"tv", "d85", "160"}, {"cushion", "d41", "40"}, {"shelf", "d02", "140"}, {"trophy", null, "250"}};

    /**
     * Una vez: los muebles viejos pasan a los nuevos (o se devuelven las monedas) y los gorros y demas
     * que estaban por el suelo vuelven a ponerse en el Digimon.
     */
    static void migrate(Context c) {
        JSONObject s = Social.st(c);
        if (s.optBoolean("shop_v3", false)) return;
        try {
            JSONArray owned = s.optJSONArray("owned"), dec = s.optJSONArray("decor");
            JSONArray newOwned = new JSONArray(), newDec = new JSONArray();
            JSONObject worn = s.optJSONObject("worn");
            if (worn == null) worn = new JSONObject();
            int refund = 0;
            for (int i = 0; owned != null && i < owned.length(); i++) {
                String id = owned.optString(i);
                String[] m = oldDec(id);
                if (m == null) { if (!contains(newOwned, id)) newOwned.put(id); }
                else if (m[1] != null) { if (!contains(newOwned, m[1])) newOwned.put(m[1]); }
                else refund += Integer.parseInt(m[2]);
            }
            for (int i = 0; dec != null && i < dec.length(); i++) {
                JSONArray x = dec.optJSONArray(i);
                if (x == null) continue;
                String id = x.optString(0);
                Item it = item(id);
                String[] m = oldDec(id);
                if (it != null && it.type == ACC) { if (!worn.has(id)) worn.put(id, new JSONArray()); continue; }   // al Digimon otra vez
                if (m != null) { if (m[1] == null) continue; x.put(0, m[1]); }
                newDec.put(x);
            }
            s.put("owned", newOwned); s.put("decor", newDec); s.put("worn", worn);
            if (refund > 0) s.put("coins", s.optInt("coins", 0) + refund);
            s.put("shop_v3", true);
        } catch (Exception ignored) { }
        Social.save(c, s);
        cache = null;
    }

    private static String[] oldDec(String id) { for (String[] m : OLD_DEC) if (m[0].equals(id)) return m; return null; }
    private static boolean contains(JSONArray a, String id) { for (int i = 0; i < a.length(); i++) if (id.equals(a.optString(i))) return true; return false; }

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
        l.addView(a.button("← Volver a Más", Theme.BTN, v -> { Sfx.tab(a); a.select(3); }));
        l.addView(a.title("Tienda"));
        TextView coins = new TextView(a);
        coins.setText("🪙 " + Social.coins(a) + " monedas");
        coins.setTextColor(0xFFFFE066); coins.setTextSize(20); coins.setTypeface(Theme.font());
        coins.setPadding((int) (4 * a.d), 0, 0, (int) (6 * a.d));
        l.addView(coins);
        l.addView(a.section("Adornos"));
        l.addView(a.note("Gorros, gafas y demás: se los pones a tu Digimon y le siguen la cabeza (arrastra para moverlo y pellizca para el tamaño)."));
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
            GradientDrawable bg = a.round(Theme.DARK, 14);
            bg.setStroke((int) (2 * d), on ? 0xFF7FE3B0 : has ? 0xFF3D9BFF : 0xFF26324D);
            box.setBackground(bg);
            View art = new View(a) {
                final Paint p = new Paint();
                @Override protected void onDraw(Canvas c) {
                    int w = artW(it), h = artH(it);
                    float px = Math.min(getWidth() / (float) (w + 2), getHeight() / (float) (h + 2));
                    drawArt(c, it, (getWidth() - w * px) / 2, (getHeight() - h * px) / 2, px, p, false);
                }
            };
            box.addView(art, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (56 * d)));
            TextView n = new TextView(a);
            n.setText(it.name);
            n.setTextColor(Theme.TEXT); n.setTextSize(12); n.setTypeface(Theme.font()); n.setGravity(Gravity.CENTER);
            box.addView(n);
            TextView pr = new TextView(a);
            pr.setText(on ? (type == ACC ? "✓ Puesto" : "✓ Colocado") : has ? (type == ACC ? "Ponérselo" : "Colocar") : it.price + " 🪙");
            pr.setTextColor(on ? 0xFF7FE3B0 : has ? 0xFF3D9BFF : 0xFFFFE066); pr.setTextSize(12); pr.setGravity(Gravity.CENTER);
            box.addView(pr);
            Runnable again = () -> { a.refresh(); refreshPage(a); };
            box.setOnClickListener(v -> {
                Sfx.tap(a);
                if (!has) { buy(a, it, again); return; }
                if (it.type == ACC) editAccessory(a, it, again);              // gorros y demas: en el Digimon
                else placeDecor(a, it, placedIndex(decor(a), it.id), again);  // muebles: por la casa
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
        Bitmap spr = Data.frame(a, g.id, "idle", 0);
        final float[] pos = wornPos(a, it, g.id, spr, cur);
        View ed = new View(a) {
            final Paint p = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG);
            { t.setTypeface(Theme.font()); }
            float lastX, lastY;
            final ScaleGestureDetector pinch = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector det) { pos[2] = Math.max(0.3f, Math.min(4f, pos[2] * det.getScaleFactor())); invalidate(); return true; }
            });
            Data.Placed placed() {
                float w = getWidth(), h = getHeight() * 0.8f;
                int[] bb = Data.body(a, g.id);
                float bodyH = Math.min(h * 0.62f, w * 0.6f * (bb[3] - bb[1] + 1) / Math.max(1, bb[2] - bb[0] + 1));
                return Data.place(a, g.id, spr, w / 2, h * 0.5f + bodyH / 2 + h * 0.08f, bodyH);
            }
            RectF box() { return spr == null ? new RectF(0, 0, getWidth(), getHeight() * 0.8f) : placed().body; }
            @Override public boolean onTouchEvent(MotionEvent e) {
                pinch.onTouchEvent(e);
                float sc = spr != null ? placed().sc : 4;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1 && !pinch.isInProgress()) {
                    pos[0] += (e.getX() - lastX) / sc; pos[1] += (e.getY() - lastY) / sc;      // en pixeles del sprite, desde la cabeza
                    pos[0] = Math.max(-120, Math.min(120, pos[0])); pos[1] = Math.max(-120, Math.min(200, pos[1]));
                    lastX = e.getX(); lastY = e.getY();
                    invalidate();
                } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) { lastX = e.getX(0); lastY = e.getY(0); }
                return true;
            }
            @Override protected void onDraw(Canvas c) {
                c.drawColor(Theme.BG);
                RectF r = box();
                p.setColor(Theme.CARD);
                c.drawRoundRect(new RectF(r.left - 10, r.top - 10, r.right + 10, r.bottom + 10), 24, 24, p);
                if (spr != null) {
                    Paint px = new Paint(); px.setFilterBitmap(false);
                    Data.draw(c, spr, placed().dst, px);
                }
                if (spr != null) drawWorn(c, it, pos, g.id, spr, placed(), p);
                t.setColor(0xFF9FB3D9); t.setTextSize(13 * a.d); t.setTextAlign(Paint.Align.CENTER);
                c.drawText("Arrastra para moverlo · pellizca para cambiar el tamaño", getWidth() / 2f, getHeight() * 0.92f, t);
            }
        };
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);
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
                w.put(it.id, new JSONArray().put(pos[0]).put(pos[1]).put(pos[2]).put(2));
            } catch (Exception ignored) { }
            Social.save(a, s);
            Sfx.ok(a);
            a.closeOverlay(); after.run();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(row);
        a.openOverlay(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
    }

    // donde va cada accesorio por defecto respecto a la cabeza
    private static String kind(Item it) {
        switch (it.id) {
            case "shades": case "shades2": case "shades3": return "eyes";
            case "bow": case "scarf": return "neck";
            case "halo": return "above";
            case "flower": return "side";
            default: return "top";            // gorros, corona, cuernos
        }
    }

    /**
     * Posicion guardada [dx, dy, escala] = centro del accesorio respecto a la coronilla, en pixeles del sprite.
     * Si no hay (o es del formato viejo), se calcula: el gorro se apoya en la cabeza y se ajusta a su ancho.
     */
    static float[] wornPos(Context ctx, Item it, int digi, Bitmap frame, JSONArray v) {
        if (v != null && v.optInt(3, 0) == 2) return new float[]{(float) v.optDouble(0), (float) v.optDouble(1), (float) v.optDouble(2)};
        int[] bb = Data.body(ctx, digi);
        float bodyPx = bb[3] - bb[1] + 1, bodyW = bb[2] - bb[0] + 1;
        Bitmap rest = Data.sprite(ctx, digi);                  // siempre con el Digimon quieto: si no, el tamano cambiaria en cada fotograma
        float[] hd = rest != null ? Data.hatAnchor(ctx, digi, rest) : null;
        if (hd == null) hd = new float[]{(bb[0] + bb[2]) / 2f, bb[1], bodyW * 0.5f};
        float face = Data.facesRight(digi) ? 1 : -1;
        int aw = artW(it), ah = artH(it);
        float sc;
        switch (kind(it)) {
            case "eyes":  sc = clampF(hd[2] * 0.95f / aw, 0.45f, 1.6f); return new float[]{face * hd[2] * 0.12f, bodyPx * 0.22f, sc};
            case "neck":  sc = clampF(bodyW * 0.55f / aw, 0.45f, 1.8f); return new float[]{0, bodyPx * 0.40f, sc};
            case "above": sc = clampF(hd[2] * 0.9f / aw, 0.45f, 1.6f); return new float[]{0, -bodyPx * 0.06f - ah * sc / 2, sc};
            case "side":  sc = clampF(hd[2] * 0.45f / aw, 0.4f, 1.4f); return new float[]{-face * hd[2] * 0.3f, ah * sc * 0.1f, sc};
            default:      sc = clampF(hd[2] * 0.85f / aw, 0.45f, 1.6f); return new float[]{0, -ah * sc * 0.35f, sc};
        }
    }

    private static float clampF(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    /** Dibuja un accesorio pegado a la cabeza del fotograma actual (sigue sus movimientos). */
    static void drawWorn(Canvas c, Item it, float[] pos, int digi, Bitmap frame, Data.Placed pl, Paint p) {
        float[] hd = frame != null ? Data.hatAnchor(Data.app, digi, frame) : null;
        if (hd == null) return;
        float px = pl.sc * pos[2];
        float cx = pl.dst.left + (hd[0] + pos[0]) * pl.sc, cy = pl.dst.top + (hd[1] + pos[1]) * pl.sc;
        drawArt(c, it, cx - artW(it) * px / 2, cy - artH(it) * px / 2, px, p, false);
    }

    /** Llamado por la escena de casa, dentro del giro del sprite: asi el accesorio mira y gira con el Digimon. */
    static void drawAccessories(Context ctx, Canvas c, int digi, Bitmap frame, Data.Placed pl, Paint p) {
        JSONObject w = worn(ctx);
        java.util.Iterator<String> keys = w.keys();
        while (keys.hasNext()) {
            String id = keys.next();
            Item it = item(id);
            JSONArray v = w.optJSONArray(id);
            if (it == null || v == null) continue;
            drawWorn(c, it, wornPos(ctx, it, digi, frame, v), digi, frame, pl, p);
        }
    }

    /** Muebles en la casa (detras del Digimon). */
    /**
     * Muebles en la casa (detras del Digimon), pegados al FONDO: x, y son fracciones del fondo y 1 pixel del mueble
     * = 1 pixel del fondo (por la escala). left/top/worldPx: donde cae el fondo en pantalla y cuanto mide su pixel.
     */
    static void drawDecor(Context ctx, Canvas c, float left, float top, float worldPx, int bgW, int bgH, Paint p) {
        JSONArray dec = decor(ctx);
        for (int i = 0; i < dec.length(); i++) {
            JSONArray x = dec.optJSONArray(i);
            Item it = x != null ? item(x.optString(0)) : null;
            if (it == null) continue;
            float px = worldPx * (float) x.optDouble(3, 1);
            float iw = artW(it) * px, ih = artH(it) * px;
            float cx = left + bgW * worldPx * (float) x.optDouble(1), bottom = top + bgH * worldPx * (float) x.optDouble(2);
            drawArt(c, it, cx - iw / 2, bottom - ih, px, p, false);
        }
    }

    // =============================================================== colocar un mueble en la casa
    static void placeDecor(MainActivity a, Item it, int index, Runnable after) {
        JSONArray cur = index >= 0 ? decor(a).optJSONArray(index) : null;
        final float[] pos = cur != null ? new float[]{(float) cur.optDouble(1), (float) cur.optDouble(2), (float) cur.optDouble(3, 1)} : new float[]{0.5f, 0.88f, 1f};
        View ed = new View(a) {
            final Paint p = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG);
            { t.setTypeface(Theme.font()); }
            float lastX, lastY;
            final ScaleGestureDetector pinch = new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector det) { pos[2] = Math.max(0.4f, Math.min(4f, pos[2] * det.getScaleFactor())); invalidate(); return true; }
            });
            // el fondo se ve entero (cubriendo la pantalla) y las posiciones se guardan en fracciones del fondo
            float[] cover() {
                Bitmap bg = Data.homeBg(a, a.game.homeBg);
                int bw0 = bg != null ? bg.getWidth() : 384, bh0 = bg != null ? bg.getHeight() : 216;
                float sc = Math.max((float) getWidth() / bw0, (float) getHeight() / bh0);
                return new float[]{(getWidth() - bw0 * sc) / 2, (getHeight() - bh0 * sc) / 2, sc, bw0, bh0};
            }
            @Override public boolean onTouchEvent(MotionEvent e) {
                pinch.onTouchEvent(e);
                float[] cv = cover();
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lastX = e.getX(); lastY = e.getY(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1 && !pinch.isInProgress()) {
                    pos[0] = Math.max(0.03f, Math.min(0.97f, pos[0] + (e.getX() - lastX) / (cv[3] * cv[2])));
                    pos[1] = Math.max(0.2f, Math.min(1f, pos[1] + (e.getY() - lastY) / (cv[4] * cv[2])));
                    lastX = e.getX(); lastY = e.getY();
                    invalidate();
                } else if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) { lastX = e.getX(0); lastY = e.getY(0); }
                return true;
            }
            @Override protected void onDraw(Canvas c) {
                int w = getWidth();
                Bitmap bg = Data.homeBg(a, a.game.homeBg);
                float[] cv = cover();
                if (bg != null) {
                    Paint px = new Paint(); px.setFilterBitmap(false);
                    c.drawBitmap(bg, null, new RectF(cv[0], cv[1], cv[0] + cv[3] * cv[2], cv[1] + cv[4] * cv[2]), px);
                }
                // los demas muebles, y el que estas moviendo encima (con la misma escala que en casa: 1 pixel = 1 pixel del fondo)
                JSONArray dec = decor(a);
                for (int i = 0; i < dec.length(); i++) {
                    if (i == index) continue;
                    JSONArray x = dec.optJSONArray(i);
                    Item o = x != null ? item(x.optString(0)) : null;
                    if (o == null) continue;
                    float px = cv[2] * (float) x.optDouble(3, 1);
                    drawArt(c, o, cv[0] + cv[3] * cv[2] * (float) x.optDouble(1) - artW(o) * px / 2, cv[1] + cv[4] * cv[2] * (float) x.optDouble(2) - artH(o) * px, px, p, false);
                }
                float px = cv[2] * pos[2];
                drawArt(c, it, cv[0] + cv[3] * cv[2] * pos[0] - artW(it) * px / 2, cv[1] + cv[4] * cv[2] * pos[1] - artH(it) * px, px, p, false);
                t.setColor(Color.WHITE); t.setTextSize(13 * a.d); t.setTextAlign(Paint.Align.CENTER);
                t.setShadowLayer(4, 0, 1, Color.BLACK);
                c.drawText("Arrastra para moverlo · pellizca para el tamaño", w / 2f, 22 * a.d, t);
            }
        };
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BG);
        root.setPadding((int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d), (int) (12 * a.d));
        root.addView(a.title("Colocar: " + it.name));
        FrameLayout frame = new FrameLayout(a);
        frame.setBackground(a.round(Theme.CARD, 22));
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
