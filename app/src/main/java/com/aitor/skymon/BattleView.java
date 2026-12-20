package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.Random;

/**
 * Combate a 4 rondas como en el vpet: barras de vida, ataques que vuelan (icono coloreado segun el elemento),
 * destello al recibir el golpe. Gana quien deje KO al otro o tenga mas vida al final (el resultado ya viene decidido).
 */
public class BattleView extends View {
    interface Listener { void onFinished(); }

    private static final long STEP_MS = 1300;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint px = new Paint();
    private final float d;
    private final int me, enemy, meStage, enStage;
    private final boolean win;
    private final Bitmap bg;
    private final String title;
    private String result1 = "", result2 = "";
    private final int[] hit = new int[8], dmg = new int[8];
    private int steps;
    private int phase = 0;      // 0 intro, 1 rondas, 2 resultado
    private long phaseStart = SystemClock.uptimeMillis();
    private Listener listener;
    private boolean finished;
    private int lastHitSound = -1;

    private boolean guest;      // online: el plan se hace desde el punto de vista del anfitrion

    public BattleView(Context c, int me, int enemy, boolean win, Bitmap bg, String title) {
        this(c, me, enemy, win, bg, title, -1, false);
    }

    /** seed >= 0: los dos moviles generan las mismas rondas. guest: este movil es el que se unio con el codigo. */
    public BattleView(Context c, int me, int enemy, boolean win, Bitmap bg, String title, long seed, boolean guest) {
        super(c);
        this.me = me; this.enemy = enemy; this.win = win; this.bg = bg; this.title = title;
        Data.Digi a = Data.digi(me), b = Data.digi(enemy);
        meStage = a != null ? a.stage : 0; enStage = b != null ? b.stage : 0;
        d = c.getResources().getDisplayMetrics().density;
        px.setFilterBitmap(false);
        t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        t.setTextAlign(Paint.Align.CENTER);
        this.guest = guest;
        plan(seed >= 0 ? new Random(seed) : new Random(), guest ? !win : win, guest ? enStage : meStage, guest ? meStage : enStage);
    }

    void setListener(Listener l) { listener = l; }
    void setResultText(String a, String b) { result1 = a; result2 = b; }
    private int lvMe = 1, lvEn = 1;
    void setLevels(int me, int en) { lvMe = me; lvEn = en; }

    /** Genera 4 rondas que cuadran con el resultado (igual que planBattle del vpet). */
    private void plan(Random r, boolean win, int meStage, int enStage) {
        for (int tries = 0; tries < 400; tries++) {
            int hpMe = 100, hpEn = 100; steps = 0;
            for (int i = 0; i < 8; i++) {
                boolean mine = i % 2 == 0;
                int good = mine == win ? 75 : 45;
                hit[steps] = r.nextInt(100) < good ? 1 : 0;
                dmg[steps] = hit[steps] == 1 ? 14 + r.nextInt(17) + (mine ? meStage : enStage) : 0;
                if (mine) hpEn -= dmg[steps]; else hpMe -= dmg[steps];
                steps++;
                if (hpMe <= 0 || hpEn <= 0) break;
            }
            boolean ok = win ? (hpEn <= 0 || (hpMe > 0 && hpMe > hpEn)) : (hpMe <= 0 || (hpEn > 0 && hpEn > hpMe));
            if (ok) return;
        }
        steps = 8;
        for (int i = 0; i < 8; i++) { boolean w = (i % 2 == 0) == win; hit[i] = w ? 1 : 0; dmg[i] = w ? 20 : 0; }
    }

    private int[] hpAfter(int n) {
        int a = 100, b = 100;
        for (int i = 0; i < n && i < steps; i++) { if ((i % 2 == 0) != guest) b -= dmg[i]; else a -= dmg[i]; }
        return new int[]{Math.max(0, a), Math.max(0, b)};
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            if (phase < 2) { phase = 2; phaseStart = SystemClock.uptimeMillis(); Sfx.ok(getContext()); }
            else finish();
        }
        return true;
    }

    private void finish() {
        if (finished) return;
        finished = true;
        if (listener != null) listener.onFinished();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis(), el = now - phaseStart;
        if (phase == 0 && el > 1500) { phase = 1; phaseStart = now; el = 0; }
        if (phase == 1 && el > steps * STEP_MS + 400) { phase = 2; phaseStart = now; el = 0; if (win) Sfx.fanfare(getContext()); else Sfx.error(getContext()); }
        if (phase == 2 && el > 5000) finish();

        if (bg != null) {
            float sc = Math.max((float) w / bg.getWidth(), (float) h / bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            c.drawBitmap(bg, new Rect(0, 0, bg.getWidth(), bg.getHeight()), new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), px);
        } else c.drawColor(0xFF101828);

        int step = phase == 1 ? (int) (el / STEP_MS) : (phase == 2 ? steps : 0);
        long sub = el % STEP_MS;
        boolean active = phase == 1 && step < steps;
        boolean mineTurn = (step % 2 == 0) != guest;
        boolean impact = active && sub >= 650 && sub < 1050;
        int[] hp = hpAfter(step + (active && sub >= 650 ? 1 : 0));
        boolean flashMe = impact && hit[step] == 1 && !mineTurn && (sub / 80) % 2 == 1;
        boolean flashEn = impact && hit[step] == 1 && mineTurn && (sub / 80) % 2 == 1;

        float ground = h * 0.86f;
        String aMe = phase == 2 ? (win ? "win" : "idle") : (active && mineTurn && sub < 650 ? "attack" : "idle");
        String aEn = phase == 2 ? (win ? "idle" : "win") : (active && !mineTurn && sub < 650 ? "attack" : "idle");
        drawDigi(c, me, aMe, w * 0.27f, ground, h, meStage, true, flashMe, now);
        drawDigi(c, enemy, aEn, w * 0.73f, ground, h, enStage, false, flashEn, now);

        // barra superior
        p.setColor(0xCC101828);
        c.drawRect(0, 0, w, 86 * d, p);
        t.setTextSize(20 * d); t.setColor(phase == 2 ? (win ? 0xFFFFE066 : 0xFFFF6B6B) : 0xFFFFFFFF);
        String head = phase == 0 ? title : phase == 1 ? "Ronda " + Math.min(4, step / 2 + 1) + "/4" : (win ? "¡Has ganado!" : "Has perdido…");
        c.drawText(head, w / 2f, 32 * d, t);
        hpBar(c, 16 * d, 50 * d, w / 2f - 24 * d, hp[0], false);
        hpBar(c, w / 2f + 8 * d, 50 * d, w / 2f - 24 * d, hp[1], true);
        t.setTextSize(12 * d); t.setColor(0xFFFFFFFF);
        t.setTextAlign(Paint.Align.LEFT); c.drawText(Data.name(me) + "  ⚡" + Game.power(me, lvMe), 16 * d, 80 * d, t);
        t.setTextAlign(Paint.Align.RIGHT); c.drawText("⚡" + Game.power(enemy, lvEn) + "  " + Data.name(enemy), w - 16 * d, 80 * d, t);
        t.setTextAlign(Paint.Align.CENTER);

        // ataque que vuela
        if (active && sub < 650) {
            int who = mineTurn ? me : enemy, st = mineTurn ? meStage : enStage;
            float fromX = mineTurn ? w * 0.36f : w * 0.64f, toX = mineTurn ? w * 0.73f : w * 0.27f;
            if (hit[step] == 0) toX += mineTurn ? w * 0.3f : -w * 0.3f;
            float x = fromX + (toX - fromX) * sub / 650f;
            float y = ground - h * 0.2f - (hit[step] == 0 ? h * 0.15f * sub / 650f : 0);
            drawAttack(c, who, x, y, (2.2f + st * 0.5f) * d, !mineTurn);
        }
        if (impact && hit[step] == 1 && step != lastHitSound) { lastHitSound = step; Sfx.hit(getContext()); }
        if (impact) {
            float tx = mineTurn ? w * 0.73f : w * 0.27f;
            t.setTextSize(26 * d);
            t.setColor(hit[step] == 1 ? 0xFFFF5252 : 0xFFFFFFFF);
            c.drawText(hit[step] == 1 ? "-" + dmg[step] : "Fallo", tx, h * 0.4f, t);
        }
        if (phase == 2) {
            if (hp[0] == 0 || hp[1] == 0) { t.setTextSize(34 * d); t.setColor(0xFFFFE066); c.drawText("KO", hp[1] == 0 ? w * 0.73f : w * 0.27f, h * 0.4f, t); }
            p.setColor(0xCC101828);
            c.drawRect(0, h - 70 * d, w, h, p);
            t.setTextSize(18 * d); t.setColor(0xFFFFE066);
            c.drawText(result1, w / 2f, h - 42 * d, t);
            t.setTextSize(14 * d); t.setColor(0xFFFFFFFF);
            c.drawText(result2, w / 2f, h - 18 * d, t);
        }
        if (!finished) postInvalidateOnAnimation();
    }

    private void drawDigi(Canvas c, int id, String anim, float cx, float ground, int h, int stage, boolean mirror, boolean flash, long now) {
        Bitmap b = Data.frame(getContext(), id, anim, now);
        if (b == null) return;
        float target = h * (0.2f + 0.035f * stage);
        float sc = Math.max(1, Math.round(target / b.getHeight()));
        float bw = b.getWidth() * sc, bh = b.getHeight() * sc;
        if (flash) px.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_ATOP));
        c.save();
        if (mirror) c.scale(-1, 1, cx, 0);
        c.drawBitmap(b, new Rect(0, 0, b.getWidth(), b.getHeight()), new RectF(cx - bw / 2, ground - bh, cx + bw / 2, ground), px);
        c.restore();
        px.setColorFilter(null);
    }

    /** Icono de ataque 16x16 (de la hoja de ataques) coloreado con 3 tonos segun el elemento. */
    private void drawAttack(Canvas c, int id, float cx, float cy, float sc, boolean mirror) {
        if (id < 0 || id >= Data.digiAttack.length || Data.attackIcons.length == 0) return;
        int[] icon = Data.attackIcons[Data.digiAttack[id][0]];
        int[] col = Data.elemColors[Data.digiAttack[id][1]];
        float x0 = cx - 8 * sc, y0 = cy - 8 * sc;
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            if (!on(icon, x, y)) continue;
            int color;
            if (!on(icon, x - 1, y) || !on(icon, x + 1, y) || !on(icon, x, y - 1) || !on(icon, x, y + 1)) color = col[0];
            else if (!on(icon, x - 1, y - 1) || !on(icon, x - 2, y) || !on(icon, x, y - 2)) color = col[2];
            else color = col[1];
            p.setColor(color);
            int dx = mirror ? 15 - x : x;
            c.drawRect(x0 + dx * sc, y0 + y * sc, x0 + (dx + 1) * sc, y0 + (y + 1) * sc, p);
        }
    }

    private static boolean on(int[] icon, int x, int y) {
        return x >= 0 && y >= 0 && x < 16 && y < 16 && ((icon[y] >> (15 - x)) & 1) == 1;
    }

    private void hpBar(Canvas c, float x, float y, float w, int hp, boolean right) {
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(new RectF(x - 2, y - 2, x + w + 2, y + 14 * d + 2), 8 * d, 8 * d, p);
        p.setColor(0xFF2A3550);
        c.drawRoundRect(new RectF(x, y, x + w, y + 14 * d), 7 * d, 7 * d, p);
        p.setColor(hp > 50 ? 0xFF2EC27E : hp > 25 ? 0xFFFFC93C : 0xFFFF5A3C);
        float fw = w * hp / 100f;
        if (fw > 0) c.drawRoundRect(new RectF(right ? x + w - fw : x, y, right ? x + w : x + fw, y + 14 * d), 7 * d, 7 * d, p);
    }
}
