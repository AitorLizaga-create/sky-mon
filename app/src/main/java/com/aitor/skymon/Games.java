package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Pestana Jugar: minijuegos con tu Digimon que dan monedas. Brochetas, memoria, atrapa la pelota y donde esta la bolita. */
final class Games {
    static final Random rnd = new Random();
    static final String[][] LIST = {
            {"skewer", "🍢 Puesto de brochetas", "Los clientes te piden brochetas: pon los ingredientes en el orden del bocadillo y sirve. ¡Tienes 60 segundos!"},
            {"memory", "🧠 Memoria", "Tu Digimon mira a un lado y a otro: repite la secuencia con las flechas. Cada ronda, una más."},
            {"catch", "⚽ Atrapa la pelota", "Mueve a tu Digimon con el dedo y dale de cabeza a las pelotas. Si se te caen 3, se acaba."},
            {"cups", "🥚 ¿Dónde está la bolita?", "Mira bajo qué cubilete está la bolita, sigue cómo se mezclan y elige. Cada vez más rápido."},
    };

    // =============================================================== pestana
    static LinearLayout page;

    static View buildPage(MainActivity a) {
        ScrollView sv = new ScrollView(a);
        page = a.column();
        sv.addView(page);
        return sv;
    }

    static int best(Context c, String id) { return Social.get(c, "best_" + id); }

    static void refreshPage(MainActivity a) {
        LinearLayout l = page;
        l.removeAllViews();
        float d = a.d;
        l.addView(a.title("Jugar"));
        l.addView(a.note("Juega con tu Digimon y gana monedas para la tienda. 🪙 " + Social.coins(a)));
        for (String[] g : LIST) {
            LinearLayout card = new LinearLayout(a);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding((int) (16 * d), (int) (14 * d), (int) (16 * d), (int) (14 * d));
            GradientDrawable bg = a.round(0xFF16233D, 20);
            bg.setStroke((int) (2 * d), 0xFF26324D);
            card.setBackground(bg);
            TextView t = new TextView(a);
            t.setText(g[1]);
            t.setTextColor(Color.WHITE); t.setTextSize(19); t.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(t);
            TextView n = a.note(g[2] + "\nRécord: " + best(a, g[0]));
            card.addView(n);
            card.addView(a.button("▶ Jugar", 0xFF2E8A5B, v -> play(a, g[0])));
            card.setLayoutParams(a.wrap());
            l.addView(card);
        }
    }

    static void play(MainActivity a, String id) {
        Game g = a.game;
        if (!g.hasPet() || g.dead != 0) { a.say("Primero elige un huevo", false); return; }
        if (g.isAsleep()) { Social.toast(a, "Está durmiendo: enciende la luz para despertarlo", false); return; }
        GameView v;
        switch (id) {
            case "skewer": v = new Skewer(a); break;
            case "memory": v = new Memory(a); break;
            case "catch": v = new Catch(a); break;
            default: v = new Cups(a); break;
        }
        v.id = id;
        a.openOverlay(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT), false);
    }

    // =============================================================== base comun
    abstract static class GameView extends View {
        final MainActivity a;
        final float d;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), px = new Paint(), t = new Paint(Paint.ANTI_ALIAS_FLAG);
        final long start = SystemClock.uptimeMillis();
        String id;
        int score;
        boolean over;
        int reward;
        long overAt;
        int shownCoins, lastTick;
        RectF againBtn = new RectF(), exitBtn = new RectF();

        GameView(MainActivity a) {
            super(a);
            this.a = a;
            d = a.d;
            px.setFilterBitmap(false);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setTextAlign(Paint.Align.CENTER);
        }

        long now() { return SystemClock.uptimeMillis(); }

        void finish() {
            if (over) return;
            over = true;
            overAt = now();
            reward = Math.min(60, coinsFor(score));
            if (reward > 0) Social.add(a, "coins", reward); else Sfx.error(a);
            JSONObject s = Social.st(a);
            if (score > s.optInt("best_" + id, 0)) { try { s.put("best_" + id, score); } catch (Exception ignored) { } Social.save(a, s); }
            Social.add(a, "games", 1);
            Social.sendProfile(a);
            invalidate();
        }

        abstract int coinsFor(int score);
        abstract void drawGame(Canvas c, int w, int h, long now);
        abstract void touch(float x, float y, int action);

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (over) {
                if (e.getAction() == MotionEvent.ACTION_UP) {
                    if (againBtn.contains(e.getX(), e.getY())) { a.closeOverlay(); play(a, id); }
                    else if (exitBtn.contains(e.getX(), e.getY())) { a.closeOverlay(); refreshPage(a); }
                }
                return true;
            }
            touch(e.getX(), e.getY(), e.getActionMasked());
            return true;
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            long now = now();
            c.drawColor(0xFF101828);
            drawGame(c, w, h, now);
            // marcador
            t.setColor(Color.WHITE); t.setTextSize(20 * d); t.setTextAlign(Paint.Align.LEFT);
            c.drawText("⭐ " + score, 16 * d, 34 * d, t);
            t.setTextAlign(Paint.Align.CENTER);
            // boton cerrar
            t.setTextSize(22 * d); t.setTextAlign(Paint.Align.RIGHT);
            c.drawText("✕", w - 16 * d, 34 * d, t);
            t.setTextAlign(Paint.Align.CENTER);
            if (over) {
                p.setColor(0xDD0B1020); c.drawRect(0, 0, w, h, p);
                t.setTextSize(30 * d); t.setColor(0xFFFFE066);
                c.drawText("¡Fin!", w / 2f, h * 0.32f, t);
                t.setTextSize(20 * d); t.setColor(Color.WHITE);
                c.drawText("Puntuación: " + score, w / 2f, h * 0.40f, t);
                c.drawText("Récord: " + Math.max(score, best(a, id)), w / 2f, h * 0.45f, t);
                t.setColor(0xFFFFE066);
                // el contador sube de una en una mientras las monedas vuelan hacia el
                long oe = now - overAt;
                int target = reward > 0 ? Math.min(reward, (int) (reward * Fx.easeOut(Math.max(0, oe - 250) / 900f))) : 0;
                if (target > shownCoins) {
                    shownCoins = target;
                    if (shownCoins / 5 != lastTick) { lastTick = shownCoins / 5; Sfx.coin(a); Fx.small(a); }
                }
                float pulse = reward > 0 && oe < 1300 ? 1 + 0.12f * (float) Math.abs(Math.sin(oe / 60.0)) * (1 - oe / 1300f) : 1;
                t.setTextSize(20 * d * pulse);
                c.drawText(reward > 0 ? "+" + shownCoins + " 🪙" : "Sin monedas esta vez", w / 2f, h * 0.52f, t);
                t.setTextSize(20 * d);
                if (reward > 0 && oe < 1500) {
                    int n = Math.min(12, reward);
                    for (int i = 0; i < n; i++) {
                        float k = (oe - i * 70) / 700f;
                        if (k <= 0 || k >= 1) continue;
                        float e2 = Fx.easeIn(k);
                        float sx0 = w * (0.3f + 0.4f * ((i * 37) % 10) / 10f), sy0 = h * 0.75f;
                        float cxk = sx0 + (w / 2f - sx0) * e2, cyk = sy0 + (h * 0.51f - sy0) * e2 - (float) Math.sin(Math.PI * k) * h * 0.12f;
                        coin(c, cxk, cyk, 9 * d);
                    }
                }
                againBtn.set(w * 0.15f, h * 0.6f, w * 0.85f, h * 0.6f + 56 * d);
                exitBtn.set(w * 0.15f, h * 0.6f + 68 * d, w * 0.85f, h * 0.6f + 124 * d);
                p.setColor(0xFF2E8A5B); c.drawRoundRect(againBtn, 16 * d, 16 * d, p);
                p.setColor(0xFF3B4A6B); c.drawRoundRect(exitBtn, 16 * d, 16 * d, p);
                t.setColor(Color.WHITE); t.setTextSize(18 * d);
                c.drawText("▶ Otra vez", w / 2f, againBtn.centerY() + 6 * d, t);
                c.drawText("Salir", w / 2f, exitBtn.centerY() + 6 * d, t);
                if (oe < 1600) postInvalidateOnAnimation();
                return;
            }
            postInvalidateOnAnimation();
        }

        /** Moneda pixelada (circulo con borde oscuro y brillo). */
        void coin(Canvas c, float x, float y, float r) {
            p.setColor(0xFF9A6A12); c.drawCircle(x, y, r, p);
            p.setColor(0xFFFFD23F); c.drawCircle(x, y, r * 0.78f, p);
            p.setColor(0xFFFFF3B0); c.drawRect(x - r * 0.45f, y - r * 0.45f, x - r * 0.15f, y - r * 0.15f, p);
        }

        // chispitas cortas para aciertos
        final List<float[]> sparks = new ArrayList<>();
        void burst(float x, float y, int n, int color) {
            long t0 = now();
            for (int i = 0; i < n; i++) {
                double ang = Math.PI * 2 * i / n + rnd.nextFloat() * 0.5;
                float sp = (120 + rnd.nextInt(120)) * d;
                sparks.add(new float[]{x, y, (float) Math.cos(ang) * sp, (float) Math.sin(ang) * sp - 60 * d, t0, color});
            }
        }
        void drawSparks(Canvas c, long now) {
            for (int i = sparks.size() - 1; i >= 0; i--) {
                float[] s = sparks.get(i);
                float e = (now - (long) s[4]) / 1000f;
                if (e > 0.45f) { sparks.remove(i); continue; }
                float x = s[0] + s[2] * e, y = s[1] + s[3] * e + 300 * d * e * e;
                p.setColor(((int) (255 * (1 - e / 0.45f)) << 24) | ((int) s[5] & 0xFFFFFF));
                float sz = 4 * d * (1 - e / 0.45f) + 1.5f * d;
                c.drawRect(x - sz, y - sz, x + sz, y + sz, p);
            }
        }

        boolean closeHit(float x, float y) { return x > getWidth() - 60 * d && y < 60 * d; }

        void drawDigi(Canvas c, int id, String anim, float cx, float bottom, float height, boolean flip, long now) {
            Bitmap b = Data.frame(getContext(), id, anim, now - start);
            if (b == null) return;
            int[] vis = Data.visibleRows(b);
            float sc = height / Math.max(1, vis[1] - vis[0] + 1);
            float bw = b.getWidth() * sc, bh = b.getHeight() * sc, db = bottom + (b.getHeight() - 1 - vis[1]) * sc;
            c.save();
            if (flip) c.scale(-1, 1, cx, 0);
            c.drawBitmap(b, new Rect(0, 0, b.getWidth(), b.getHeight()), new RectF(cx - bw / 2, db - bh, cx + bw / 2, db), px);
            c.restore();
        }

        void pixArt(Canvas c, String[] art, float x, float y, float cell, int[] pal, String keys) {
            for (int yy = 0; yy < art.length; yy++)
                for (int xx = 0; xx < art[yy].length(); xx++) {
                    int k = keys.indexOf(art[yy].charAt(xx));
                    if (k < 0) continue;
                    px.setColor(pal[k]);
                    c.drawRect(x + xx * cell, y + yy * cell, x + (xx + 1) * cell + 0.5f, y + (yy + 1) * cell + 0.5f, px);
                }
        }
    }

    // =============================================================== 1. puesto de brochetas
    static final String KEYS = "KRrPYyOoWwGgBbVS";
    static final int[] PAL = {0xFF1A1A22, 0xFFE53935, 0xFF9E1B2C, 0xFFFF8FA3, 0xFFFFD23F, 0xFFC9902A, 0xFFFF8A2B, 0xFF9A5B2E,
            0xFFFFFFFF, 0xFFEFE4C8, 0xFF3FAE4F, 0xFF237A33, 0xFFB98A5E, 0xFF7A5232, 0xFF8E5BD8, 0xFFB8C7D6};
    // ingredientes en pixel art propio (10x10)
    static final String[][] INGR = {
            {"..KKKKKK..", ".KPRRPRPK.", "KPRRPRRRPK", "KRRPWPRRRK", "KRRRPRRPRK", "KRPRRRPRRK", "KRRRPRRRRK", ".KRRRRRPK.", "..KKKKKK.."},          // carne
            {"..KKKKKK..", ".KbbbbbbK.", "KbBbbbBbbK", "KbbbBbbbbK", ".KKKKKKKK.", "...KwwK...", "...KwwK...", "...KwwK...", "...KKKK..."},          // seta
            {"...KKKK...", "..KOOOOK..", ".KOoOOOOK.", "KOOKKKOOK.", "KOK...KOK.", "KOOK..KOK.", ".KOOK.KK..", "..KOOOK...", "...KKK...."},         // gamba
            {"...KKKK...", "..KwwwwK..", ".KwWWwwwK.", "KwWWwwwwwK", "KwwwwwwwwK", "KwwwwwwwwK", ".KwwwwwwK.", "..KKKKKK.."},                      // huevo
            {"....KK....", "...KgK....", "..KKKKKK..", ".KGGGGGGK.", "KGgGGGGGGK", "KGGGGGgGGK", "KGGGGGGGGK", ".KGGgGGGK.", "..KKKKKK.."},         // pimiento
            {"...KgK....", "..KKKKKK..", ".KRRRRRRK.", "KRWRRRRRRK", "KRRRRRRRrK", "KRRRRRRrrK", ".KRRRRrrK.", "..KKKKKK.."},                      // tomate
            {"....KK....", "...KVVK...", "..KVWVVK..", ".KVWVVVVK.", "KVVVWVVVVK", "KVVVVWVVVK", ".KVVVVVVK.", "..KKKKKK.."},                      // cebolla
            {"KKKKKKKKK.", "KYYYYYYYK.", "KYyYYYyYYK", "KYYYYYYyYK", "KYYyYYYYYK", "KYYYYYyYYK", "KKKKKKKKKK"},                                    // queso
    };
    static final String[] INGR_NAME = {"Carne", "Seta", "Gamba", "Huevo", "Pimiento", "Tomate", "Cebolla", "Queso"};

    static class Skewer extends GameView {
        final List<Integer> order = new ArrayList<>(), plate = new ArrayList<>();
        int customer;
        long endAt, flashUntil;
        boolean flashGood;
        final RectF[] cells = new RectF[8];
        final RectF serve = new RectF(), clear = new RectF();
        final List<Integer> pool = new ArrayList<>();

        Skewer(MainActivity a) {
            super(a);
            for (int id : a.gotSet()) pool.add(id);
            for (int id : a.seenSet()) pool.add(id);
            if (pool.isEmpty()) pool.add(a.game.id);
            for (int i = 0; i < 8; i++) cells[i] = new RectF();
            endAt = now() + 60000;
            next();
        }

        void next() {
            order.clear(); plate.clear();
            int n = Math.min(5, 2 + score / 30);
            for (int i = 0; i < n; i++) order.add(rnd.nextInt(8));
            customer = pool.get(rnd.nextInt(pool.size()));
        }

        @Override int coinsFor(int s) { return s / 5; }

        @Override void touch(float x, float y, int action) {
            if (action != MotionEvent.ACTION_DOWN) return;
            if (closeHit(x, y)) { finish(); return; }
            for (int i = 0; i < 8; i++)
                if (cells[i].contains(x, y) && plate.size() < 6) { plate.add(i); Sfx.tap(a); return; }
            if (clear.contains(x, y)) { plate.clear(); Sfx.tab(a); return; }
            if (serve.contains(x, y)) {
                boolean ok = plate.equals(order);
                flashGood = ok; flashUntil = now() + 600;
                if (ok) { score += 10 + order.size() * 2; Sfx.ok(a); Fx.medium(a); burst(serve.centerX(), serve.centerY(), 10, 0xFFFFE066); next(); }
                else { endAt -= 4000; plate.clear(); Sfx.error(a); }
            }
        }

        void drawSkewer(Canvas c, List<Integer> items, float x, float y, float cell) {
            float len = (items.size() * 11 + 6) * cell;
            px.setColor(0xFFC9A26B);
            c.drawRect(x, y + 4 * cell, x + len + 8 * cell, y + 6 * cell, px);
            for (int i = 0; i < items.size(); i++) pixArt(c, INGR[items.get(i)], x + 4 * cell + i * 11 * cell, y, cell, PAL, KEYS);
        }

        @Override void drawGame(Canvas c, int w, int h, long now) {
            long left = Math.max(0, endAt - now);
            if (left == 0) { finish(); return; }
            // puesto
            p.setColor(0xFF3A2A4A); c.drawRect(0, 0, w, h * 0.5f, p);
            p.setColor(0xFF8A5A33); c.drawRect(0, h * 0.42f, w, h * 0.5f, p);
            p.setColor(0xFFB98A5E); c.drawRect(0, h * 0.42f, w, h * 0.43f, p);
            // cliente y su pedido
            drawDigi(c, customer, "idle", w * 0.3f, h * 0.43f, h * 0.2f, false, now);
            float bx = w * 0.45f, by = h * 0.1f, bw = w * 0.5f, bh = h * 0.1f;
            p.setColor(Color.WHITE); c.drawRoundRect(new RectF(bx, by, bx + bw, by + bh), 14 * d, 14 * d, p);
            float cell = Math.min(bw / ((order.size() * 11 + 14)), bh / 12);
            drawSkewer(c, order, bx + 6 * d, by + (bh - 10 * cell) / 2, cell);
            // tiempo
            p.setColor(0xFF2A3550); c.drawRoundRect(new RectF(w * 0.2f, 46 * d, w * 0.8f, 56 * d), 5 * d, 5 * d, p);
            p.setColor(left < 10000 ? 0xFFFF5A3C : 0xFF2EC27E);
            c.drawRoundRect(new RectF(w * 0.2f, 46 * d, w * 0.2f + w * 0.6f * left / 60000f, 56 * d), 5 * d, 5 * d, p);
            // plato
            p.setColor(0xFFEFF3FA); c.drawOval(new RectF(w * 0.06f, h * 0.51f, w * 0.7f, h * 0.62f), p);
            p.setColor(0xFF2F6FD8); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d);
            c.drawOval(new RectF(w * 0.08f, h * 0.515f, w * 0.68f, h * 0.615f), p);
            p.setStyle(Paint.Style.FILL);
            float pc = Math.min(w * 0.55f / (6 * 11 + 14), h * 0.05f / 10);
            drawSkewer(c, plate, w * 0.1f, h * 0.565f - 5 * pc, pc);
            // botones
            serve.set(w * 0.73f, h * 0.51f, w * 0.96f, h * 0.57f);
            clear.set(w * 0.73f, h * 0.58f, w * 0.96f, h * 0.62f);
            p.setColor(0xFF2E8A5B); c.drawRoundRect(serve, 14 * d, 14 * d, p);
            p.setColor(0xFF8A2B2B); c.drawRoundRect(clear, 12 * d, 12 * d, p);
            t.setColor(Color.WHITE); t.setTextSize(15 * d);
            c.drawText("✓ Servir", serve.centerX(), serve.centerY() + 5 * d, t);
            t.setTextSize(12 * d);
            c.drawText("↺ Quitar", clear.centerX(), clear.centerY() + 4 * d, t);
            // ingredientes (2 filas de 4)
            float gx = w * 0.04f, gy = h * 0.66f, cw = (w * 0.92f) / 4, ch = (h * 0.3f) / 2;
            for (int i = 0; i < 8; i++) {
                RectF r = cells[i];
                r.set(gx + (i % 4) * cw + 4 * d, gy + (i / 4) * ch + 4 * d, gx + (i % 4 + 1) * cw - 4 * d, gy + (i / 4 + 1) * ch - 4 * d);
                p.setColor(0xFF2A2F45); c.drawRoundRect(r, 12 * d, 12 * d, p);
                float ic = Math.min(r.width(), r.height() - 18 * d) / 12;
                pixArt(c, INGR[i], r.centerX() - 5 * ic, r.top + 6 * d, ic, PAL, KEYS);
                t.setTextSize(11 * d); t.setColor(0xFFB8C4E0);
                c.drawText(INGR_NAME[i], r.centerX(), r.bottom - 6 * d, t);
            }
            if (now < flashUntil) { p.setColor(flashGood ? 0x442EC27E : 0x44FF3B3B); c.drawRect(0, 0, w, h, p); }
            drawSparks(c, now);
        }
    }

    // =============================================================== 2. memoria
    static class Memory extends GameView {
        final List<Integer> seq = new ArrayList<>();
        int pos, showing = -1;
        long showAt, lookUntil;
        int look = -1;
        final RectF[] btn = {new RectF(), new RectF(), new RectF()};
        boolean failed;

        Memory(MainActivity a) { super(a); addStep(); }

        void addStep() { seq.add(rnd.nextInt(3)); pos = 0; showing = 0; showAt = now() + 900; }

        @Override int coinsFor(int s) { return s * 3; }

        @Override void touch(float x, float y, int action) {
            if (action != MotionEvent.ACTION_DOWN) return;
            if (closeHit(x, y)) { finish(); return; }
            if (showing >= 0) return;
            for (int i = 0; i < 3; i++) if (btn[i].contains(x, y)) {
                look = i; lookUntil = now() + 350;
                if (seq.get(pos) == i) {
                    Sfx.tap(a); Fx.small(a);
                    if (++pos == seq.size()) { score++; Sfx.ok(a); burst(btn[i].centerX(), btn[i].centerY(), 8, 0xFF7FE3FF); addStep(); }
                } else { Sfx.error(a); finish(); }
                return;
            }
        }

        @Override void drawGame(Canvas c, int w, int h, long now) {
            if (showing >= 0 && now >= showAt) {
                if (showing < seq.size()) { look = seq.get(showing); lookUntil = now + 500; Sfx.tab(a); showing++; showAt = now + Math.max(350, 750 - seq.size() * 30); }
                else if (now > lookUntil) showing = -1;
            }
            int dir = now < lookUntil ? look : -1;
            t.setColor(0xFFB8C4E0); t.setTextSize(16 * d);
            c.drawText(showing >= 0 ? "Mira bien…" : "¡Tu turno! (" + pos + "/" + seq.size() + ")", w / 2f, h * 0.15f, t);
            // flecha grande donde mira
            if (dir >= 0) {
                t.setColor(0xFFFFE066); t.setTextSize(64 * d);
                c.drawText(new String[]{"◀", "▲", "▶"}[dir], dir == 0 ? w * 0.18f : dir == 2 ? w * 0.82f : w / 2f, dir == 1 ? h * 0.27f : h * 0.45f, t);
            }
            drawDigi(c, a.game.id, dir == 1 ? "win" : "idle", w / 2f, h * 0.6f, h * 0.22f, dir == 2, now);
            for (int i = 0; i < 3; i++) {
                RectF r = btn[i];
                r.set(w * (0.06f + i * 0.31f), h * 0.72f, w * (0.06f + i * 0.31f) + w * 0.26f, h * 0.72f + w * 0.26f);
                p.setColor(dir == i && showing < 0 ? 0xFF3D9BFF : 0xFF0B1222);
                c.drawRoundRect(r, 18 * d, 18 * d, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(0xFF26324D);
                c.drawRoundRect(r, 18 * d, 18 * d, p); p.setStyle(Paint.Style.FILL);
                t.setColor(Color.WHITE); t.setTextSize(40 * d);
                c.drawText(new String[]{"◀", "▲", "▶"}[i], r.centerX(), r.centerY() + 14 * d, t);
            }
            drawSparks(c, now);
        }
    }

    // =============================================================== 3. atrapa la pelota
    static class Catch extends GameView {
        float px0 = 0.5f;
        final List<float[]> balls = new ArrayList<>();       // x, y, vy, vx, hit
        long nextBall;
        int lives = 3;
        long lastFrame, squishAt = -1000;

        Catch(MainActivity a) { super(a); nextBall = now() + 800; }

        @Override int coinsFor(int s) { return s * 2; }

        @Override void touch(float x, float y, int action) {
            if (action == MotionEvent.ACTION_DOWN && closeHit(x, y)) { finish(); return; }
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) px0 = Math.max(0.1f, Math.min(0.9f, x / getWidth()));
        }

        @Override void drawGame(Canvas c, int w, int h, long now) {
            float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
            lastFrame = now;
            // cielo y suelo
            p.setColor(0xFF1B3A5C); c.drawRect(0, 0, w, h * 0.85f, p);
            p.setColor(0xFF2F7A3A); c.drawRect(0, h * 0.85f, w, h, p);
            float speed = 1f + score * 0.06f;
            if (now > nextBall) { balls.add(new float[]{0.1f + rnd.nextFloat() * 0.8f, -0.05f, 0.18f * speed, 0, 0}); nextBall = now + (long) Math.max(450, 1500 - score * 40); }
            float headY = h * 0.85f - h * 0.2f, cx = w * px0;
            for (int i = balls.size() - 1; i >= 0; i--) {
                float[] b = balls.get(i);
                b[1] += b[2] * dt; b[0] += b[3] * dt;
                if (b[4] == 0) b[2] += 0.2f * dt * speed;
                float bx = w * b[0], by = h * b[1];
                if (b[4] == 0 && b[2] > 0 && Math.abs(by - headY) < h * 0.03f && Math.abs(bx - cx) < w * 0.11f) {
                    b[4] = 1; b[2] = -0.7f; b[3] = (b[0] - px0) * 2; score++; Sfx.hit(a); Fx.small(a);
                    squishAt = now; burst(bx, by, 8, 0xFFFFFFFF);
                }
                if (b[1] > 0.9f && b[4] == 0) { balls.remove(i); lives--; Sfx.error(a); if (lives <= 0) { finish(); return; } continue; }
                if (b[1] < -0.1f || b[0] < -0.1f || b[0] > 1.1f) { balls.remove(i); continue; }
                float r = w * 0.035f;
                p.setColor(Color.WHITE); c.drawCircle(bx, by, r, p);
                p.setColor(0xFF1A1A22);
                c.drawCircle(bx - r * 0.3f, by - r * 0.2f, r * 0.28f, p);
                c.drawCircle(bx + r * 0.35f, by + r * 0.3f, r * 0.22f, p);
            }
            float q = now - squishAt < 240 ? Fx.backOut((now - squishAt) / 240f) : 1;
            c.save();
            c.scale(1.2f - 0.2f * q, 0.8f + 0.2f * q, cx, h * 0.85f);   // se aplasta al dar de cabeza y rebota
            drawDigi(c, a.game.id, "walk", cx, h * 0.85f, h * 0.18f, false, now);
            c.restore();
            drawSparks(c, now);
            t.setColor(0xFFFF5A5F); t.setTextSize(20 * d);
            StringBuilder hs = new StringBuilder();
            for (int i = 0; i < lives; i++) hs.append("❤");
            c.drawText(hs.toString(), w / 2f, 34 * d, t);
        }
    }

    // =============================================================== 4. donde esta la bolita
    static class Cups extends GameView {
        int ball;                        // cubilete (posicion logica) con la bolita
        final int[] slot = {0, 1, 2};    // slot[cubilete] = hueco donde esta ahora
        int phase;                       // 0 enseña, 1 tapa, 2 mezcla, 3 elegir, 4 resultado
        long phaseAt;
        int swaps, swapA, swapB, pick = -1;
        long swapStart, swapDur;
        final float[] cupX = new float[3];

        Cups(MainActivity a) { super(a); round(); }

        void round() { ball = rnd.nextInt(3); phase = 0; phaseAt = now(); swaps = 4 + score * 2; pick = -1; }

        @Override int coinsFor(int s) { return s * 4; }

        @Override void touch(float x, float y, int action) {
            if (action != MotionEvent.ACTION_DOWN) return;
            if (closeHit(x, y)) { finish(); return; }
            if (phase != 3) return;
            for (int cup = 0; cup < 3; cup++)
                if (Math.abs(x - cupX[cup]) < getWidth() * 0.13f && y > getHeight() * 0.35f && y < getHeight() * 0.7f) {
                    pick = cup; phase = 4; phaseAt = now();
                    if (cup == ball) { score++; Sfx.ok(a); Fx.medium(a); burst(cupX[cup], getHeight() * 0.58f, 12, 0xFFFFD23F); } else Sfx.error(a);
                    return;
                }
        }

        @Override void drawGame(Canvas c, int w, int h, long now) {
            long el = now - phaseAt;
            if (phase == 0 && el > 1400) { phase = 1; phaseAt = now; }
            else if (phase == 1 && el > 500) { phase = 2; phaseAt = now; startSwap(now); }
            else if (phase == 2 && now - swapStart > swapDur) {
                int t0 = slot[swapA]; slot[swapA] = slot[swapB]; slot[swapB] = t0;
                if (--swaps <= 0) { phase = 3; phaseAt = now; } else startSwap(now);
            } else if (phase == 4 && el > 1500) { if (pick == ball) round(); else finish(); }
            // mesa
            p.setColor(0xFF6B3E22); c.drawRect(0, h * 0.62f, w, h * 0.7f, p);
            t.setColor(0xFFB8C4E0); t.setTextSize(16 * d);
            c.drawText(phase == 0 ? "La bolita está aquí…" : phase == 2 ? "¡Atento!" : phase == 3 ? "¿Dónde está?" : phase == 4 ? (pick == ball ? "¡Bien!" : "¡Era este!") : "", w / 2f, h * 0.2f, t);
            drawDigi(c, a.game.id, phase == 4 && pick == ball ? "win" : "idle", w * 0.5f, h * 0.92f, h * 0.15f, false, now);
            for (int cup = 0; cup < 3; cup++) {
                float x = slotX(w, slot[cup]), y = h * 0.62f;
                if (phase == 2 && (cup == swapA || cup == swapB)) {
                    float f = Math.min(1, (now - swapStart) / (float) swapDur);
                    int other = cup == swapA ? swapB : swapA;
                    float tx = slotX(w, slot[other]);
                    x = x + (tx - x) * f;
                    y -= (float) Math.sin(f * Math.PI) * h * 0.05f * (cup == swapA ? 1 : -1);
                }
                cupX[cup] = x;
                boolean lifted = phase == 0 || (phase == 4 && (cup == pick || cup == ball));
                float lift = lifted ? h * 0.1f : phase == 1 ? h * 0.1f * (1 - Math.min(1, el / 500f)) : 0;
                if (cup == ball && (phase == 0 || phase == 1 || phase == 4)) { p.setColor(0xFFFFD23F); c.drawCircle(x, h * 0.6f, w * 0.03f, p); }
                drawCup(c, x, y - lift, w * 0.11f, h * 0.17f);
            }
            drawSparks(c, now);
        }

        float slotX(int w, int s) { return w * (0.2f + 0.3f * s); }

        void startSwap(long now) {
            swapA = rnd.nextInt(3);
            swapB = (swapA + 1 + rnd.nextInt(2)) % 3;
            swapStart = now;
            swapDur = Math.max(170, 520 - score * 45);
            if (swapA == ball || swapB == ball) { /* la bolita va con su cubilete */ }
        }

        void drawCup(Canvas c, float x, float bottom, float half, float height) {
            // cubilete pixelado: rojo con franja y borde
            float cell = half * 2 / 12;
            String[] art = {"..KKKKKKKK..", ".KRRRRRRRRK.", ".KRWRRRRRRK.", ".KRWRRRRRRK.", "KRRRRRRRRRRK", "KRYYYYYYYYRK", "KRRRRRRRRRRK", "KrRRRRRRRRrK", "KrrRRRRRRrrK", "KKKKKKKKKKKK"};
            float ch = height / art.length;
            for (int yy = 0; yy < art.length; yy++)
                for (int xx = 0; xx < 12; xx++) {
                    int k = KEYS.indexOf(art[yy].charAt(xx));
                    if (k < 0) continue;
                    px.setColor(PAL[k]);
                    c.drawRect(x - half + xx * cell, bottom - height + yy * ch, x - half + (xx + 1) * cell + 0.5f, bottom - height + (yy + 1) * ch + 0.5f, px);
                }
        }
    }
}
