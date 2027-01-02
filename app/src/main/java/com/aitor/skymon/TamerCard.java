package com.aitor.skymon;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.OutputStream;

/**
 * Tarjeta de Tamer: una imagen para compartir con tu nombre, titulo, rango, tu Digimon, tus numeros y un lema.
 * Se elige el fondo, se escribe el lema y se guarda en la galeria o se comparte (WhatsApp, redes...).
 */
final class TamerCard {
    private TamerCard() { }

    static final int W = 1200, H = 675;

    static void show(MainActivity a) {
        float d = a.d;
        Dialog dlg = new Dialog(a);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int) (14 * d), (int) (14 * d), (int) (14 * d), (int) (10 * d));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF141D33, 0xFF0B1122});
        bg.setCornerRadius(22 * d);
        bg.setStroke((int) (3 * d), 0xFFB388FF);
        box.setBackground(bg);
        TextView tt = new TextView(a);
        tt.setText("🪪 Tarjeta de Tamer");
        tt.setTextColor(0xFFB388FF); tt.setTextSize(20); tt.setTypeface(Theme.font());
        tt.setPadding((int) (4 * d), 0, 0, (int) (10 * d));
        box.addView(tt);
        ImageView iv = new ImageView(a);
        iv.setAdjustViewBounds(true);
        Bitmap[] cur = {render(a)};
        iv.setImageBitmap(cur[0]);
        box.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Runnable redraw = () -> { cur[0] = render(a); iv.setImageBitmap(cur[0]); };
        LinearLayout row1 = new LinearLayout(a), row2 = new LinearLayout(a);
        row1.addView(a.button("🎨 Fondo", 0xFF2E5B8A, v -> {
            int n = a.prefs.getInt("card_bg", -1) + 1;
            if (n >= Math.max(1, Data.homeBgCount(a))) n = -1;
            a.prefs.edit().putInt("card_bg", n).apply();
            redraw.run();
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row1.addView(a.button("✏ Lema", 0xFF5B3A8A, v -> editMotto(a, redraw)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row2.addView(a.button("💾 Guardar", 0xFF2E8A5B, v -> {
            Uri u = save(a, cur[0]);
            Social.toast(a, u != null ? "Guardada en tu galería (Sky-Mon)" : "No se ha podido guardar", u != null);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row2.addView(a.button("📤 Compartir", 0xFF8A6A1E, v -> {
            Uri u = save(a, cur[0]);
            if (u == null) { Social.toast(a, "No se ha podido preparar la imagen", false); return; }
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, u);
            send.putExtra(Intent.EXTRA_TEXT, "¡Mi tarjeta de Tamer de Sky-Mon!");
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(send, "Compartir tarjeta"));
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        box.addView(row1);
        box.addView(row2);
        TextView close = new TextView(a);
        close.setText("Cerrar"); close.setTextColor(0xFF9FB3D9); close.setTextSize(14); close.setTypeface(Theme.font());
        close.setGravity(Gravity.CENTER);
        close.setPadding(0, (int) (8 * d), 0, (int) (4 * d));
        close.setOnClickListener(v -> dlg.dismiss());
        box.addView(close);
        dlg.setContentView(box);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setLayout((int) Math.min(a.getResources().getDisplayMetrics().widthPixels - 24 * d, 560 * d), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private static void editMotto(MainActivity a, Runnable redraw) {
        EditText in = new EditText(a);
        in.setText(a.prefs.getString("card_motto", ""));
        in.setHint("Tu lema (máx. 60 letras)");
        in.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        in.setSingleLine(true);
        new AlertDialog.Builder(a).setTitle("Tu lema").setView(in)
                .setPositiveButton("Guardar", (x, y) -> { a.prefs.edit().putString("card_motto", in.getText().toString().trim()).apply(); redraw.run(); })
                .setNegativeButton("Cancelar", null).show();
    }

    /** Dibuja la tarjeta (1200x675). */
    static Bitmap render(MainActivity a) {
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), px = new Paint();
        px.setFilterBitmap(false);
        Game g = a.game;
        JSONObject s = Social.st(a);
        int pts = s.optInt("arcPoints", 0), ri = Social.rankIndex(pts);
        int rc = Social.RANK_COLOR[ri];
        // fondo
        int bgi = a.prefs.getInt("card_bg", -1);
        Bitmap bgb = bgi < 0 ? Data.bitmap(a, "tales/fondos/espacio.png") : Data.homeBg(a, bgi);
        c.drawColor(0xFF0B1122);
        if (bgb != null) {
            float k = Math.max(W / (float) bgb.getWidth(), H / (float) bgb.getHeight());
            float bw = bgb.getWidth() * k, bh = bgb.getHeight() * k;
            c.drawBitmap(bgb, null, new RectF((W - bw) / 2, (H - bh) / 2, (W + bw) / 2, (H + bh) / 2), px);
        }
        p.setShader(new LinearGradient(0, 0, W * 0.75f, 0, 0xF00B1122, 0x200B1122, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);
        // marco del color del rango
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(14); p.setColor(rc);
        c.drawRoundRect(new RectF(7, 7, W - 7, H - 7), 36, 36, p);
        p.setStrokeWidth(3); p.setColor(0x99FFFFFF);
        c.drawRoundRect(new RectF(22, 22, W - 22, H - 22), 26, 26, p);
        p.setStyle(Paint.Style.FILL);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTypeface(Theme.font());
        t.setShadowLayer(4, 3, 3, 0xCC000000);
        // cabecera
        t.setColor(0xFFB388FF); t.setTextSize(26); t.setLetterSpacing(0.25f);
        c.drawText("TARJETA DE TAMER", 60, 80, t);
        t.setLetterSpacing(0.02f);
        t.setColor(Color.WHITE); t.setTextSize(64);
        c.drawText(fit(Cloud.name(a), t, 600), 60, 155, t);
        String title = s.optString("title", "");
        t.setColor(0xFFFFD23F); t.setTextSize(30);
        if (!title.isEmpty()) c.drawText(fit("«" + title + "»", t, 620), 60, 200, t);
        // rango
        t.setTextSize(28); t.setColor(rc);
        c.drawText("🏅 " + Social.RANK[ri] + "   ⭐ Nivel " + Social.accountLevel(a, g), 60, title.isEmpty() ? 205 : 250, t);
        // numeros
        int win = g.battlesTotal > 0 ? g.winsTotal * 100 / g.battlesTotal : 0;
        String[][] st = {
                {"⚔", "Combates", g.battlesTotal + " (" + win + "%)"},
                {"🗼", "Torre", "piso " + g.towerBest},
                {"📖", "Digimon criados", String.valueOf(a.gotSet().size())},
                {"🏆", "Logros", Social.unlockedIds(a, g).size() + "/" + Social.ACH.length},
        };
        float y0 = 330;
        for (int i = 0; i < st.length; i++) {
            float x = 60 + (i % 2) * 330, y = y0 + (i / 2) * 110;
            p.setColor(0x99101828);
            c.drawRoundRect(new RectF(x, y - 52, x + 310, y + 40), 18, 18, p);
            t.setTextSize(22); t.setColor(0xFF9FB3D9);
            c.drawText(st[i][0] + " " + st[i][1], x + 18, y - 18, t);
            t.setTextSize(34); t.setColor(Color.WHITE);
            c.drawText(fit(st[i][2], t, 280), x + 18, y + 24, t);
        }
        // lema
        String motto = a.prefs.getString("card_motto", "");
        if (!motto.isEmpty()) {
            t.setTextSize(28); t.setColor(0xFFEAF0FF);
            c.drawText(fit("“" + motto + "”", t, 700), 60, H - 60, t);
        }
        // tu Digimon
        if (g.hasPet() && g.dead == 0) {
            Bitmap sp = Data.sprite(a, g.id);
            if (sp != null) {
                int[] bb = Data.bbox(sp);                        // solo el cuerpo (algunos dibujos traen sitio para el ataque)
                android.graphics.Rect src = bb[2] > bb[0] ? new android.graphics.Rect(bb[0], bb[1], bb[2] + 1, bb[3] + 1) : new android.graphics.Rect(0, 0, sp.getWidth(), sp.getHeight());
                float sw = src.width(), sh = src.height();
                float box = 330, k = Math.min(box / sw, box / sh);
                float cx = W - 250, cy = H / 2f - 10;
                p.setColor(0x55000000);
                c.drawOval(new RectF(cx - 130, cy + sh * k / 2 - 14, cx + 130, cy + sh * k / 2 + 18), p);
                if (Data.facesRight(g.id)) { c.save(); c.scale(-1, 1, cx, cy); }
                c.drawBitmap(sp, src, new RectF(cx - sw * k / 2, cy - sh * k / 2, cx + sw * k / 2, cy + sh * k / 2), px);
                if (Data.facesRight(g.id)) c.restore();
                t.setTextAlign(Paint.Align.CENTER);
                t.setTextSize(34); t.setColor(Color.WHITE);
                c.drawText(fit(Data.name(g.id), t, 360), cx, H - 95, t);
                t.setTextSize(22); t.setColor(0xFF9FB3D9);
                c.drawText(Data.STAGES[Math.min(g.stage(), 6)] + "  ·  Nv " + Math.min(g.level, g.levelCap()), cx, H - 62, t);
                t.setTextAlign(Paint.Align.LEFT);
            }
        }
        t.setTextSize(20); t.setColor(0x99FFFFFF); t.setTextAlign(Paint.Align.RIGHT); t.setLetterSpacing(0.3f);
        c.drawText("SKY-MON", W - 50, 70, t);
        return out;
    }

    private static String fit(String s, Paint t, float max) {
        if (s == null) return "";
        if (t.measureText(s) <= max) return s;
        while (s.length() > 1 && t.measureText(s + "…") > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    /** Guarda la tarjeta en la galeria (Pictures/Sky-Mon) y devuelve su direccion para compartirla. */
    private static Uri save(MainActivity a, Bitmap b) {
        try {
            String name = "SkyMon_tarjeta_" + System.currentTimeMillis() + ".png";
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Sky-Mon");
                Uri u = a.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                if (u == null) return null;
                try (OutputStream os = a.getContentResolver().openOutputStream(u)) { b.compress(Bitmap.CompressFormat.PNG, 100, os); }
                return u;
            }
            String u = MediaStore.Images.Media.insertImage(a.getContentResolver(), b, name, "Tarjeta de Tamer de Sky-Mon");
            return u != null ? Uri.parse(u) : null;
        } catch (Exception e) {
            return null;
        }
    }
}
