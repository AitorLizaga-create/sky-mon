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
    private long phaseStart = 0;
    private Listener listener;
    private boolean finished;

    private float lagMe = 100, lagEn = 100;   // la parte blanca que baja tras el golpe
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
        t.setTypeface(Theme.font());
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

    // ---- sensacion de golpe (game-feel): reloj del combate que se congela en cada impacto, temblor, retroceso, numeros
    private long vNow = 0, lastReal = 0, stopUntil = 0;     // vNow = tiempo del combate (se para durante la pausa de impacto)
    private final Fx.Shake shake = new Fx.Shake();
    private long impactReal = -1, popReal = -1, koReal = -1, flashReal = -1;
    private int impactStep = -1;
    private String popText = "";
    private int popColor;
    private boolean popBig, popMiss;
    private float popX;
    private int koSide = 0;                                   // 1 cae el mio, 2 cae el rival

    private long attackOnceMs = -1;

    /** Duracion total de una animacion: el ataque entero se encaja en su turno (1 s), dure lo que dure. */
    private static long totalMs(int id, String anim) { long t = 0; for (int x : Data.durations(id, anim)) t += x; return Math.max(1, t); }                           // la animacion de ataque empieza al principio de cada turno

    private long tick(long real) {
        if (lastReal == 0) lastReal = real;
        long dt = real - lastReal;
        lastReal = real;
        if (real < stopUntil) dt = 0;                         // pausa de impacto: el combate no avanza
        vNow += Math.min(dt, 100);
        return vNow;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            if (phase < 2) { phase = 2; phaseStart = vNow; Sfx.ok(getContext()); }
            else finish();
        }
        return true;
    }

    private void finish() {
        if (finished) return;
        finished = true;
        if (listener != null) listener.onFinished();
    }

    /** Primer fotograma de cada impacto: elige el nivel (normal, critico, KO) y dispara todo junto. */
    private void onImpact(int step, boolean mineTurn, int w, long real) {
        impactStep = step;
        impactReal = real;
        boolean hits = hit[step] == 1;
        int[] after = hpAfter(step + 1);
        boolean ko = hits && (after[0] == 0 || after[1] == 0);
        boolean crit = hits && !ko && dmg[step] >= 27;
        popX = mineTurn ? w * 0.73f : w * 0.27f;
        popReal = real;
        popMiss = !hits;
        popBig = crit || ko;
        popText = hits ? "-" + dmg[step] : "Fallo";
        popColor = hits ? (popBig ? 0xFFFFE066 : 0xFFFF5252) : 0xFFFFFFFF;
        if (!hits) return;
        Sfx.hit(getContext());
        flashReal = real;
        if (ko) {
            stopUntil = real + 150; shake.add(1f); Fx.large(getContext());
            koReal = real; koSide = mineTurn ? 2 : 1;
        } else if (crit) { stopUntil = real + 110; shake.add(0.7f); Fx.large(getContext()); }
        else { stopUntil = real + 60; shake.add(0.4f); Fx.medium(getContext()); }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        long real = SystemClock.uptimeMillis();
        long now = tick(real), el = now - phaseStart;
        if (phase == 0 && el > 1500) { phase = 1; phaseStart = now; el = 0; }
        if (phase == 1 && el > steps * STEP_MS + 400) {
            phase = 2; phaseStart = now; el = 0;
            if (win) { Sfx.win(getContext()); Fx.medium(getContext()); } else Sfx.lose(getContext());
        }
        if (phase == 2 && el > 5000) finish();

        int step = phase == 1 ? (int) (el / STEP_MS) : (phase == 2 ? steps : 0);
        long sub = el % STEP_MS;
        boolean active = phase == 1 && step < steps;
        boolean mineTurn = (step % 2 == 0) != guest;
        boolean impact = active && sub >= 650 && sub < 1050;
        if (impact && step != impactStep) onImpact(step, mineTurn, w, real);
        int[] hp = hpAfter(step + (active && sub >= 650 ? 1 : 0));

        // ---- mundo (fondo + Digimon): es lo que tiembla; la barra de arriba no
        boolean reduceFlash = Fx.reduceFlash(getContext());
        shake.update(real, 16 * d, Fx.shake(getContext()));
        c.save();
        c.translate(shake.ox, shake.oy);
        if (bg != null) {
            float sc = Math.max((float) (w + 40 * d) / bg.getWidth(), (float) (h + 40 * d) / bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            Data.draw(c, bg, new RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), px);
        } else c.drawColor(Theme.BG);

        float ground = h * 0.86f;
        boolean upMe = Data.facesRight(me) && Data.hasAnim(me, "attack"), upEn = Data.facesRight(enemy) && Data.hasAnim(enemy, "attack");
        String aMe = phase == 2 ? (win ? "win" : "idle") : (active && mineTurn && sub < (upMe ? 1000 : 650) ? "attack" : "idle");
        String aEn = phase == 2 ? (win ? "idle" : "win") : (active && !mineTurn && sub < (upEn ? 1000 : 650) ? "attack" : "idle");
        attackOnceMs = active ? sub : -1;
        // un solo destello por golpe (90 ms): muy por debajo del limite de 3 por segundo
        boolean flashOn = flashReal > 0 && real - flashReal < 90;
        int tint = reduceFlash ? 0x88FF3B3B : 0xFFFFFFFF;
        float[] meT = pose(true, mineTurn, active, sub, real, w);
        float[] enT = pose(false, mineTurn, active, sub, real, w);
        boolean flashEnemy = impactStep >= 0 && ((impactStep % 2 == 0) != guest);
        drawDigi(c, me, aMe, w * 0.27f + meT[0], ground, h, meStage, true, flashOn && !flashEnemy ? tint : 0, now, meT[1], meT[2], koSide == 1 ? koReal : -1, real);
        drawDigi(c, enemy, aEn, w * 0.73f + enT[0], ground, h, enStage, false, flashOn && flashEnemy ? tint : 0, now, enT[1], enT[2], koSide == 2 ? koReal : -1, real);

        // ataque que vuela (solo para los que no traen su propia animacion de ataque)
        if (active && sub < 650 && !(mineTurn ? upMe : upEn)) {
            int who = mineTurn ? me : enemy, st = mineTurn ? meStage : enStage;
            float fromX = mineTurn ? w * 0.36f : w * 0.64f, toX = mineTurn ? w * 0.73f : w * 0.27f;
            if (hit[step] == 0) toX += mineTurn ? w * 0.3f : -w * 0.3f;
            float k = Fx.easeIn(Math.max(0, (sub - 120)) / 530f);       // sale despues de la anticipacion y acelera
            float x = fromX + (toX - fromX) * k;
            float y = ground - h * 0.2f - (hit[step] == 0 ? h * 0.15f * k : 0);
            if (sub >= 120) drawAttack(c, who, x, y, (2.2f + st * 0.5f) * d, !mineTurn);
        }
        // KO: un fogonazo breve en toda la pantalla (o un tinte si se reducen destellos)
        if (koReal > 0 && real - koReal < 120) { p.setColor(reduceFlash ? 0x44FF3B3B : 0xCCFFFFFF); c.drawRect(-40 * d, -40 * d, w + 40 * d, h + 40 * d, p); }
        c.restore();

        // ---- numero de dano: salta, sube y se desvanece
        if (popReal > 0 && real - popReal < 900) {
            float tp = (real - popReal) / 900f;
            float scale = 0.6f + 0.4f * Fx.backOut((real - popReal) / 180f);
            float rise = 46 * d * Fx.easeOut(tp);
            int alpha = (int) (255 * (tp < 0.75f ? 1 : 1 - (tp - 0.75f) / 0.25f));
            t.setTextSize((popBig ? 40 : popMiss ? 22 : 28) * d * scale);
            t.setColor((popColor & 0x00FFFFFF) | (alpha << 24));
            t.setShadowLayer(4 * d, 0, 2 * d, (alpha / 2) << 24);
            c.drawText(popText, popX, h * 0.42f - rise, t);
            if (popBig && !popMiss) {
                t.setTextSize(16 * d * scale);
                c.drawText(koSide != 0 && real - koReal < 900 ? "¡KO!" : "¡Crítico!", popX, h * 0.42f - rise - 40 * d, t);
            }
            t.clearShadowLayer();
        }

        // barra superior
        p.setColor(0xCC101828);
        c.drawRect(0, 0, w, 42 * d + HpBar.height(Math.max(1, Math.round(1.4f * d))) + 8 * d, p);
        t.setTextSize(20 * d); t.setColor(phase == 2 ? (win ? 0xFFFFE066 : 0xFFFF6B6B) : 0xFFFFFFFF);
        String head = phase == 0 ? title : phase == 1 ? "Ronda " + Math.min(4, step / 2 + 1) + "/4" : (win ? "¡Has ganado!" : "Has perdido…");
        c.drawText(head, w / 2f, 32 * d, t);
        // barras de vida con retrato (al estilo de Aitor); la vida va en proporcion al poder de cada uno
        float u = Math.max(1, Math.round(1.4f * d)), bw = w / 2f - 22 * d;
        lagMe += (hp[0] - lagMe) * 0.05f; lagEn += (hp[1] - lagEn) * 0.05f;
        int pm = Math.max(1, Game.power(me, lvMe)), pe = Math.max(1, Game.power(enemy, lvEn));
        HpBar.draw(c, getContext(), t, 14 * d, 42 * d, bw, u, me, Data.name(me), Math.round(pm * Math.max(0, hp[0]) / 100f), pm,
                hp[0] / 100f, lagMe / 100f, -1, false, real);
        HpBar.draw(c, getContext(), t, w - 14 * d - bw, 42 * d, bw, u, enemy, Data.name(enemy), Math.round(pe * Math.max(0, hp[1]) / 100f), pe,
                hp[1] / 100f, lagEn / 100f, -1, true, real);
        t.setTextAlign(Paint.Align.CENTER);

        if (phase == 2) {
            p.setColor(0xCC101828);
            c.drawRect(0, h - 70 * d, w, h, p);
            t.setTextSize(18 * d); t.setColor(0xFFFFE066);
            c.drawText(result1, w / 2f, h - 42 * d, t);
            t.setTextSize(14 * d); t.setColor(0xFFFFFFFF);
            c.drawText(result2, w / 2f, h - 18 * d, t);
        }
        if (!finished) postInvalidateOnAnimation();
    }

    /**
     * Desplazamiento y aplastado de cada Digimon: {dx, escalaX, escalaY}.
     * El que ataca se echa atras (anticipacion) y luego avanza; el que recibe retrocede y se aplasta.
     */
    private float[] pose(boolean isMe, boolean mineTurn, boolean active, long sub, long real, int w) {
        float dir = isMe ? -1 : 1;                 // hacia "atras" para cada lado
        float dx = 0, sx = 1, sy = 1;
        boolean attacker = active && (isMe == mineTurn);
        if (attacker) {
            if (sub < 120) dx = dir * 10 * d * Fx.easeOut(sub / 120f);                     // coge impulso
            else if (sub < 260) dx = dir * 10 * d * (1 - Fx.easeOut((sub - 120) / 140f)) - dir * 8 * d * Fx.easeOut((sub - 120) / 140f);
            else if (sub < 500) dx = -dir * 8 * d * (1 - Fx.easeOut((sub - 260) / 240f));
        }
        if (!attacker && impactReal > 0 && impactStep >= 0 && hit[impactStep] == 1) {
            boolean target = ((impactStep % 2 == 0) != guest) != isMe;
            long e = real - impactReal;
            if (target && e < 320) {
                float k = 1 - Fx.easeOut(e / 320f);
                dx = dir * 18 * d * k;                                                      // retroceso
                float sq = Fx.backOut(e / 220f);                                            // aplastado que vuelve con rebote
                sx = 1.18f - 0.18f * sq; sy = 0.84f + 0.16f * sq;
            }
        }
        return new float[]{dx, sx, sy};
    }

    private void drawDigi(Canvas c, int id, String anim, float cx, float ground, int h, int stage, boolean mirror, int tint, long now,
                          float sx, float sy, long fallStart, long real) {
        // KO: si tiene animacion de caerse (sprites nuevos) se usa esa; si no, se tumba girando
        boolean faint = fallStart > 0 && Data.hasAnim(id, "faint");
        Bitmap b = faint ? Data.frameOnce(getContext(), id, "faint", real - fallStart - 150)
                : "attack".equals(anim) && Data.facesRight(id) && attackOnceMs >= 0 ? Data.frameOnce(getContext(), id, "attack", attackOnceMs * totalMs(id, "attack") / 1000)
                : Data.frame(getContext(), id, anim, now);
        if (b == null) return;
        Data.Placed pl = Data.place(getContext(), id, b, cx, ground, h * 0.29f * Data.stageSize(id));
        if (tint != 0) px.setColorFilter(new android.graphics.PorterDuffColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_ATOP));
        c.save();
        if (fallStart > 0 && !faint) {             // KO: se cae de lado y se hunde un poco
            float k = Fx.easeIn((real - fallStart - 300) / 450f);
            c.rotate((mirror ? -1 : 1) * 80 * k, cx, ground);
            c.translate(0, 10 * d * k);
            px.setAlpha((int) (255 * (1 - 0.35f * k)));
        }
        c.scale(sx, sy, cx, ground);                             // aplastado desde los pies
        if (mirror != Data.facesRight(id)) c.scale(-1, 1, cx, 0);     // mirror = debe mirar a la derecha
        Data.draw(c, b, pl.dst, px);
        c.restore();
        px.setColorFilter(null);
        px.setAlpha(255);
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
