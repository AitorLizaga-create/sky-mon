package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * "Tales": prototipo de combate 3 contra 3 al estilo Limbus Company.
 * Cada turno cada Digimon saca una velocidad y 2 tecnicas al azar. Eliges tecnica y objetivo:
 * si tu objetivo te ataca a ti (o eres mas rapido que el) hay CHOQUE de monedas; el que pierde una
 * tirada pierde una moneda, y el ganador golpea con las que le quedan.
 * Los numeros NO dependen del cuidado: todos los Digimon tienen la misma base (se equilibra en tablas).
 */
public class TalesView extends View {
    interface Listener { void onClose(); }

    // ------------------------------------------------------------------ datos
    static final class Sk {
        final String name; final int base, coins, bonus, color;
        Sk(String n, int b, int c, int bo, int col) { name = n; base = b; coins = c; bonus = bo; color = col; }
        int min() { return base; }
        int max() { return base + coins * bonus; }
    }

    static final class U {
        int id, baseId; String name, attr; boolean ally;
        int hp, max = 45, speed, bond, evoTurns;
        final Sk[] skills = new Sk[3];
        final int[] hand = new int[2];
        int pick = -1, target = -1, intent = -1;    // pick: indice en hand; target: indice del enemigo/aliado
        int clash = -1;                              // con quien choca este turno (-1 = nadie)
        float hx, hy;                                // posicion "de casa" (pies)
        float x, y;                                  // posicion actual (para los acercamientos)
        long hitAt, deadAt;
        final RectF box = new RectF();
        boolean dead() { return hp <= 0; }
    }

    static final class Fl { float x, y; String s; int color; long t0; }

    /** Un paso de la animacion de un choque o un ataque. */
    static final class Seg {
        int dur;
        String t1 = "", t2 = "";         // numeros sobre el atacante / defensor
        int[] c1, c2;                    // monedas: 0 cruz, 1 cara, 2 perdida, 3 sin tirar
        boolean close;                   // los dos se acercan al centro
        Runnable onStart;
        boolean started;
    }

    private static final int C_S1 = 0xFFE8C547, C_S2 = 0xFFF08A3A, C_S3 = 0xFFE5484D;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), px = new Paint();
    private final float d;
    private final Random rnd = new Random();
    private final U[] al = new U[3], en = new U[3];
    private final List<Fl> floats = new ArrayList<>();
    private final Bitmap bg;
    private Listener listener;

    private static final int PLAN = 0, RESOLVE = 1, END = 2;
    private int phase = PLAN, turn = 1, sel = 0, energy = 0;
    private boolean won;
    private String banner = ""; private long bannerAt;

    // cola de animacion de la resolucion
    private final List<U> order = new ArrayList<>();
    private int orderIdx;
    private final List<Seg> segs = new ArrayList<>();
    private int segIdx; private long segStart;
    private U a1, a2;                       // quien actua en la animacion actual
    private boolean duel;                   // true = choque (los dos al centro); false = ataque sin choque

    // zonas tocables
    private final RectF rClose = new RectF(), rFight = new RectF(), rEvo = new RectF(), rAgain = new RectF(), rExit = new RectF();
    private final RectF[] rCard = {new RectF(), new RectF()};
    private float arenaTop, arenaBot;

    public TalesView(Context c, int[] allies, int[] enemies, Bitmap bg) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        this.bg = bg;
        px.setFilterBitmap(false); px.setDither(false); px.setAntiAlias(false);
        t.setTypeface(Theme.font());
        for (int i = 0; i < 3; i++) { al[i] = make(allies[i], true); en[i] = make(enemies[i], false); }
        startTurn();
    }

    void setListener(Listener l) { listener = l; }

    private U make(int id, boolean ally) {
        U u = new U();
        u.id = u.baseId = id; u.ally = ally;
        Data.Digi g = Data.digi(id);
        u.name = g != null ? g.name : "?";
        u.attr = g != null && g.attr != null ? g.attr : "Free";
        u.hp = u.max;
        // misma base para todos: el poder sale de la tecnica, no del cuidado
        u.skills[0] = new Sk("Placaje", 3, 2, 3, C_S1);
        u.skills[1] = new Sk("Ráfaga", 4, 2, 4, C_S2);
        u.skills[2] = new Sk("Especial", 5, 3, 4, C_S3);
        return u;
    }

    // ------------------------------------------------------------------ turnos
    private void startTurn() {
        phase = PLAN;
        for (U u : all()) {
            if (u.evoTurns > 0 && --u.evoTurns == 0 && u.ally) { u.id = u.baseId; floatText(u, "Vuelve a " + Data.name(u.id), 0xFFFFFFFF); }
            u.speed = 1 + rnd.nextInt(8) + (u.evoTurns > 0 ? 2 : 0);
            u.hand[0] = draw(); u.hand[1] = draw();
            u.pick = -1; u.target = -1; u.intent = -1; u.clash = -1;
        }
        // los enemigos deciden primero (se ve su intencion)
        for (U e : en) {
            if (e.dead()) continue;
            e.pick = e.hand[0] >= e.hand[1] ? 0 : 1;
            e.intent = randomAlive(al);
            e.target = e.intent;
        }
        sel = firstFree();
        recomputeClashes();
        say("Turno " + turn);
    }

    /** Mazo: 3 Placajes, 2 Rafagas, 1 Especial. */
    private int draw() { int r = rnd.nextInt(6); return r < 3 ? 0 : r < 5 ? 1 : 2; }

    private int randomAlive(U[] side) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) if (!side[i].dead()) l.add(i);
        return l.isEmpty() ? -1 : l.get(rnd.nextInt(l.size()));
    }

    private int firstFree() {
        for (int i = 0; i < 3; i++) if (!al[i].dead() && al[i].target < 0) return i;
        for (int i = 0; i < 3; i++) if (!al[i].dead()) return i;
        return 0;
    }

    /** Regla de Limbus: chocas si tu objetivo te ataca a ti, o si eres mas rapido que el (le desvias el ataque). */
    private void recomputeClashes() {
        for (U u : all()) u.clash = -1;
        for (U e : en) if (!e.dead()) e.target = e.intent;
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < 3; i++) if (!al[i].dead() && al[i].target >= 0) idx.add(i);
        idx.sort((x, y) -> al[y].speed - al[x].speed);
        for (int i : idx) {
            U a = al[i], e = en[a.target];
            if (e.dead() || e.clash >= 0) continue;
            if (e.intent == i || a.speed > e.speed) {
                a.clash = a.target; e.clash = i; e.target = i;
            }
        }
    }

    private void fight() {
        // los que no tienen orden: primera tecnica contra quien les ataca (o al azar)
        for (int i = 0; i < 3; i++) {
            U a = al[i];
            if (a.dead() || a.target >= 0) continue;
            a.pick = a.hand[0] >= a.hand[1] ? 0 : 1;
            int who = -1;
            for (int j = 0; j < 3; j++) if (!en[j].dead() && en[j].intent == i) who = j;
            a.target = who >= 0 ? who : randomAlive(en);
        }
        recomputeClashes();
        order.clear();
        for (U u : all()) if (!u.dead() && u.target >= 0) order.add(u);
        order.sort((x, y) -> y.speed != x.speed ? y.speed - x.speed : (x.ally ? -1 : 1));
        orderIdx = 0;
        phase = RESOLVE;
        Sfx.tap(getContext());
        nextAction();
    }

    private void nextAction() {
        segs.clear(); segIdx = 0; a1 = a2 = null;
        while (orderIdx < order.size()) {
            U u = order.get(orderIdx++);
            if (u.dead() || u.target < 0) continue;
            U[] foes = u.ally ? en : al;
            if (u.clash >= 0) {
                U o = foes[u.clash];
                if (o.dead()) { u.clash = -1; }
                else if (o.clash >= 0) { buildClash(u, o); o.clash = -1; o.target = -1; u.clash = -1; break; }
            }
            int tg = foes[u.target].dead() ? randomAlive(foes) : u.target;
            if (tg < 0) continue;
            buildOneSided(u, foes[tg]);
            break;
        }
        if (segs.isEmpty()) { endTurn(); return; }
        segStart = SystemClock.uptimeMillis();
    }

    private void endTurn() {
        for (U u : all()) { u.x = u.hx; u.y = u.hy; }
        if (allDead(en)) { finish(true); return; }
        if (allDead(al)) { finish(false); return; }
        turn++;
        startTurn();
    }

    private void finish(boolean win) {
        phase = END; won = win;
        Sfx.tap(getContext());
    }

    private static boolean allDead(U[] s) { for (U u : s) if (!u.dead()) return false; return true; }

    private U[] all() { return new U[]{al[0], al[1], al[2], en[0], en[1], en[2]}; }

    // ------------------------------------------------------------------ reglas de los choques
    /** Vacuna > Virus > Datos > Vacuna. */
    static int adv(String a, String b) {
        if (a == null || b == null) return 0;
        if (beats(a, b)) return 1;
        if (beats(b, a)) return -1;
        return 0;
    }
    private static boolean beats(String a, String b) {
        return ("Vaccine".equals(a) && "Virus".equals(b)) || ("Virus".equals(a) && "Data".equals(b)) || ("Data".equals(a) && "Vaccine".equals(b));
    }

    private Sk skill(U u) { return u.skills[u.hand[Math.max(0, u.pick)]]; }
    private int baseOf(U u, U foe) { return skill(u).base + (u.evoTurns > 0 ? 3 : 0) + (adv(u.attr, foe.attr) > 0 ? 2 : 0); }
    private boolean heads(U u) { return rnd.nextFloat() < 0.5f + u.bond / 100f; }
    private float mult(U u, U foe) { return adv(u.attr, foe.attr) > 0 ? 1.3f : adv(u.attr, foe.attr) < 0 ? 0.8f : 1f; }

    private void buildClash(U a, U b) {
        a1 = a; a2 = b; duel = true;
        Sk sa = skill(a), sb = skill(b);
        int ca = sa.coins, cb = sb.coins;
        say(a.name + " vs " + b.name);
        Seg intro = new Seg(); intro.dur = 450; intro.close = true;
        intro.t1 = sa.name; intro.t2 = sb.name;
        intro.c1 = coins(sa.coins, ca, null); intro.c2 = coins(sb.coins, cb, null);
        intro.onStart = () -> Sfx.tap(getContext());
        segs.add(intro);
        int rounds = 0;
        while (ca > 0 && cb > 0 && rounds++ < 14) {
            boolean[] ha = flip(a, ca), hb = flip(b, cb);
            int pa = baseOf(a, b) + count(ha) * sa.bonus, pb = baseOf(b, a) + count(hb) * sb.bonus;
            Seg s = new Seg(); s.dur = 650; s.close = true;
            s.t1 = String.valueOf(pa); s.t2 = String.valueOf(pb);
            s.c1 = coins(sa.coins, ca, ha); s.c2 = coins(sb.coins, cb, hb);
            final boolean aWins = pa > pb, tie = pa == pb;
            s.onStart = () -> { Sfx.tap(getContext()); if (!tie) shake(aWins ? b : a); };
            segs.add(s);
            if (tie) continue;
            if (aWins) cb--; else ca--;
        }
        if (ca <= 0 && cb <= 0) ca = 1;
        U w = ca > 0 ? a : b, l = w == a ? b : a;
        int left = w == a ? ca : cb;
        Sk sw = w == a ? sa : sb;
        Seg res = new Seg(); res.dur = 380; res.close = true;
        res.t1 = w == a ? "¡GANA!" : ""; res.t2 = w == b ? "¡GANA!" : "";
        res.onStart = () -> { bond(w, 4); bond(l, -3); energyUp(w, 1); };
        segs.add(res);
        addHits(w, l, sw, left, true);
    }

    private void buildOneSided(U a, U b) {
        a1 = a; a2 = b; duel = false;
        Sk s = skill(a);
        Seg intro = new Seg(); intro.dur = 380; intro.t1 = s.name; intro.c1 = coins(s.coins, s.coins, null);
        segs.add(intro);
        addHits(a, b, s, s.coins, false);
    }

    /** El ganador tira sus monedas una a una: cada cara suma, y cada moneda golpea con el poder que lleva. */
    private void addHits(U w, U l, Sk s, int left, boolean afterClash) {
        int pow = baseOf(w, l);
        boolean[] h = new boolean[s.coins];
        for (int k = 0; k < left; k++) {
            boolean hd = heads(w);
            h[k] = hd;
            if (hd) pow += s.bonus;
            int dmg = Math.max(1, Math.round(pow * mult(w, l)));
            Seg g = new Seg(); g.dur = 340; g.close = true;
            boolean wFirst = w == a1;
            String txt = String.valueOf(pow);
            int[] cs = coinsHit(s.coins, left, h, k);
            if (wFirst) { g.t1 = txt; g.c1 = cs; } else { g.t2 = txt; g.c2 = cs; }
            g.onStart = () -> hit(w, l, dmg);
            segs.add(g);
        }
        Seg back = new Seg(); back.dur = 260; segs.add(back);
    }

    private boolean[] flip(U u, int n) { boolean[] r = new boolean[n]; for (int i = 0; i < n; i++) r[i] = heads(u); return r; }
    private static int count(boolean[] b) { int c = 0; for (boolean x : b) if (x) c++; return c; }

    private static int[] coins(int total, int left, boolean[] h) {
        int[] r = new int[total];
        for (int i = 0; i < total; i++) r[i] = i >= left ? 2 : h == null ? 3 : h[i] ? 1 : 0;
        return r;
    }
    private static int[] coinsHit(int total, int left, boolean[] h, int upto) {
        int[] r = new int[total];
        for (int i = 0; i < total; i++) r[i] = i >= left ? 2 : i <= upto ? (h[i] ? 1 : 0) : 3;
        return r;
    }

    private void hit(U w, U l, int dmg) {
        if (l.dead()) return;
        l.hp = Math.max(0, l.hp - dmg);
        l.hitAt = SystemClock.uptimeMillis();
        Sfx.tap(getContext());
        floatText(l, "-" + dmg, adv(w.attr, l.attr) > 0 ? 0xFFFFD84A : 0xFFFFFFFF);
        if (l.dead()) {
            l.deadAt = SystemClock.uptimeMillis();
            bond(w, 8); energyUp(w, 1);
            for (U u : (l.ally ? al : en)) if (!u.dead()) bond(u, -6);
        }
    }

    private void bond(U u, int v) { u.bond = Math.max(-45, Math.min(45, u.bond + v)); }
    private void energyUp(U u, int v) { if (u.ally) energy = Math.min(10, energy + v); }

    private void shake(U u) { u.hitAt = SystemClock.uptimeMillis(); }

    /** Digievolucion: el compañero (el primero) evoluciona 3 turnos: +3 poder, +2 velocidad y se cura un poco. */
    private void evolve() {
        U u = al[0];
        if (energy < 10 || u.dead() || u.evoTurns > 0) return;
        energy = 0;
        Data.Digi g = Data.digi(u.baseId);
        int to = -1;
        if (g != null) for (Data.Evo e : g.evo) { Data.Digi n = Data.digi(e.to); if (n != null && n.stage > g.stage && Data.sprite(getContext(), e.to) != null) { to = e.to; break; } }
        if (to >= 0) u.id = to;
        u.evoTurns = 3;
        u.speed += 2;
        u.hp = Math.min(u.max, u.hp + 15);
        bond(u, 10);
        recomputeClashes();
        say("¡" + Data.name(u.baseId) + " digievoluciona" + (to >= 0 ? " a " + Data.name(to) : "") + "!");
        floatText(u, "¡DIGIEVOLUCIÓN!", 0xFF7FE3B0);
        Sfx.tap(getContext());
    }

    private void floatText(U u, String s, int col) {
        Fl f = new Fl(); f.x = u.x; f.y = u.box.top > 0 ? u.box.top : u.y - 60 * d; f.s = s; f.color = col; f.t0 = SystemClock.uptimeMillis();
        floats.add(f);
    }

    private void say(String s) { banner = s; bannerAt = SystemClock.uptimeMillis(); }

    // ------------------------------------------------------------------ dibujo
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        arenaTop = 46 * d; arenaBot = h * 0.60f;
        float ah = arenaBot - arenaTop;
        float[] ys = {0.40f, 0.66f, 0.92f}, xs = {0.30f, 0.15f, 0.30f};
        for (int i = 0; i < 3; i++) {
            al[i].hx = al[i].x = w * xs[i];        al[i].hy = al[i].y = arenaTop + ah * ys[i];
            en[i].hx = en[i].x = w * (1 - xs[i]);  en[i].hy = en[i].y = arenaTop + ah * ys[i];
        }
    }

    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        int W = getWidth(), H = getHeight();
        if (phase == RESOLVE) stepAnim(now);
        c.drawColor(Theme.BG);
        // fondo de la arena
        if (bg != null) {
            float sc = Math.max(W / (float) bg.getWidth(), (arenaBot - arenaTop) / bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            c.save(); c.clipRect(0, arenaTop, W, arenaBot);
            c.drawBitmap(bg, null, new RectF((W - bw) / 2, arenaBot - bh, (W + bw) / 2, arenaBot), px);
            p.setStyle(Paint.Style.FILL); p.setColor(0x55000000); c.drawRect(0, arenaTop, W, arenaBot, p);
            c.restore();
        }
        drawTop(c, W);
        // lineas de intencion (solo al planear)
        if (phase == PLAN) drawIntents(c);
        // Digimon (de arriba abajo para que se solapen bien)
        for (int i = 0; i < 3; i++) { drawUnit(c, al[i], i, now); drawUnit(c, en[i], i, now); }
        if (phase == RESOLVE) drawSegTexts(c, now);
        drawFloats(c, now);
        drawBanner(c, W, now);
        drawPanel(c, W, H);
        if (phase == END) drawEnd(c, W, H);
        postInvalidateOnAnimation();
    }

    private void drawTop(Canvas c, int W) {
        p.setStyle(Paint.Style.FILL); p.setColor(Theme.DARK); c.drawRect(0, 0, W, arenaTop, p);
        p.setColor(Theme.ACCENT); c.drawRect(0, arenaTop - 2 * d, W, arenaTop, p);
        t.setTextAlign(Paint.Align.LEFT); t.setTextSize(17 * d); t.setColor(Theme.TEXT);
        c.drawText("TALES", 14 * d, 30 * d, t);
        t.setTextSize(13 * d); t.setColor(Theme.TEXT2);
        c.drawText("Turno " + turn, 84 * d, 30 * d, t);
        // cerrar
        float s = 30 * d;
        rClose.set(W - s - 10 * d, 8 * d, W - 10 * d, 8 * d + s);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(Theme.TEXT);
        c.drawLine(rClose.left + 8 * d, rClose.top + 8 * d, rClose.right - 8 * d, rClose.bottom - 8 * d, p);
        c.drawLine(rClose.right - 8 * d, rClose.top + 8 * d, rClose.left + 8 * d, rClose.bottom - 8 * d, p);
    }

    private void drawIntents(Canvas c) {
        p.setStyle(Paint.Style.STROKE);
        // enemigos que atacan sin choque: flecha roja fina
        for (U e : en) {
            if (e.dead() || e.target < 0 || e.clash >= 0) continue;
            U a = al[e.target];
            p.setStrokeWidth(2 * d); p.setColor(0xAAE5484D);
            arrow(c, e.hx - 20 * d, e.hy - 30 * d, a.hx + 20 * d, a.hy - 30 * d);
        }
        // tus ordenes: color de la tecnica; espadas si hay choque
        for (int i = 0; i < 3; i++) {
            U a = al[i];
            if (a.dead() || a.target < 0) continue;
            U e = en[a.target];
            p.setStrokeWidth(3 * d); p.setColor(skill(a).color);
            float x1 = a.hx + 20 * d, y1 = a.hy - 34 * d, x2 = e.hx - 20 * d, y2 = e.hy - 34 * d;
            arrow(c, x1, y1, x2, y2);
            if (a.clash >= 0) swords(c, (x1 + x2) / 2, (y1 + y2) / 2);
        }
    }

    private void arrow(Canvas c, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, p);
        double ang = Math.atan2(y2 - y1, x2 - x1);
        float L = 9 * d;
        c.drawLine(x2, y2, (float) (x2 - L * Math.cos(ang - 0.5)), (float) (y2 - L * Math.sin(ang - 0.5)), p);
        c.drawLine(x2, y2, (float) (x2 - L * Math.cos(ang + 0.5)), (float) (y2 - L * Math.sin(ang + 0.5)), p);
    }

    private void swords(Canvas c, float x, float y) {
        float r = 11 * d;
        p.setStyle(Paint.Style.FILL); p.setColor(0xEE101828);
        c.drawCircle(x, y, r + 3 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setColor(0xFFFFFFFF);
        c.drawLine(x - r * 0.7f, y - r * 0.7f, x + r * 0.7f, y + r * 0.7f, p);
        c.drawLine(x + r * 0.7f, y - r * 0.7f, x - r * 0.7f, y + r * 0.7f, p);
        p.setStrokeWidth(2 * d);
        c.drawLine(x - r * 0.75f, y + r * 0.25f, x - r * 0.25f, y + r * 0.75f, p);
        c.drawLine(x + r * 0.75f, y + r * 0.25f, x + r * 0.25f, y + r * 0.75f, p);
    }

    private void drawUnit(Canvas c, U u, int i, long now) {
        if (u.dead() && now - u.deadAt > 900) { u.box.setEmpty(); return; }
        Bitmap b = Data.frame(getContext(), u.id, u.dead() ? "faint" : "idle", now + i * 333L);
        if (b == null) b = Data.sprite(getContext(), u.id);
        if (b == null) return;
        float ah = arenaBot - arenaTop;
        float sx = 0;
        if (now - u.hitAt < 260) sx = (float) Math.sin((now - u.hitAt) / 25.0) * 5 * d;
        Data.Placed pl = Data.place(getContext(), u.id, b, u.x + sx, u.y, ah * 0.17f);
        u.box.set(pl.dst);
        c.save();
        if (u.ally != Data.facesRight(u.id)) c.scale(-1, 1, u.x + sx, 0);    // aliados miran a la derecha
        if (now - u.hitAt < 140) px.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_ATOP));
        if (u.dead()) px.setAlpha((int) (255 * Math.max(0, 1 - (now - u.deadAt) / 900f)));
        Data.draw(c, b, pl.dst, px);
        px.setColorFilter(null); px.setAlpha(255);
        c.restore();
        if (u.dead()) return;
        // seleccion
        if (phase == PLAN && u.ally && i == sel) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(Theme.ACCENT);
            c.drawOval(u.x - 26 * d, u.y - 6 * d, u.x + 26 * d, u.y + 6 * d, p);
        }
        // aura de digievolucion
        if (u.evoTurns > 0) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d);
            p.setColor(((int) (140 + 100 * Math.sin(now / 150.0)) << 24) | 0x7FE3B0);
            c.drawOval(u.x - 30 * d, u.y - 8 * d, u.x + 30 * d, u.y + 8 * d, p);
        }
        // barra de vida + velocidad
        float bw = 54 * d, bx = u.x - bw / 2, by = u.y + 8 * d;
        p.setStyle(Paint.Style.FILL); p.setColor(0xCC000000); c.drawRect(bx - d, by - d, bx + bw + d, by + 6 * d, p);
        float f = u.hp / (float) u.max;
        p.setColor(f > 0.5f ? 0xFF6BE36B : f > 0.25f ? 0xFFF0C23A : 0xFFE5484D);
        c.drawRect(bx, by, bx + bw * f, by + 5 * d, p);
        // dado de velocidad
        float dx = u.ally ? bx - 16 * d : bx + bw + 4 * d, dy = by - 4 * d;
        p.setColor(u.ally ? 0xFF2E5B8A : 0xFF8A2E3A); c.drawRect(dx, dy, dx + 13 * d, dy + 13 * d, p);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(11 * d); t.setColor(0xFFFFFFFF);
        c.drawText(String.valueOf(u.speed), dx + 6.5f * d, dy + 10.5f * d, t);
    }

    private void drawSegTexts(Canvas c, long now) {
        if (segIdx >= segs.size() || a1 == null) return;
        Seg s = segs.get(segIdx);
        drawOver(c, a1, s.t1, s.c1);
        if (a2 != null) drawOver(c, a2, s.t2, s.c2);
    }

    private void drawOver(Canvas c, U u, String txt, int[] cs) {
        float top = (u.box.isEmpty() ? u.y - 60 * d : u.box.top) - 8 * d;
        if (cs != null) {
            float r = 5 * d, gap = 3 * d, w = cs.length * (2 * r + gap) - gap, x0 = u.x - w / 2 + r;
            for (int k = 0; k < cs.length; k++) {
                float x = x0 + k * (2 * r + gap);
                p.setStyle(Paint.Style.FILL);
                p.setColor(cs[k] == 1 ? 0xFFFFC42E : cs[k] == 0 ? 0xFF59647A : cs[k] == 3 ? 0xFF9C7A2A : 0x00000000);
                if (cs[k] != 2) c.drawCircle(x, top, r, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(cs[k] == 2 ? 0x66FFFFFF : 0xFF000000);
                c.drawCircle(x, top, r, p);
                if (cs[k] == 1) { p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFF1B0); c.drawRect(x - r * 0.5f, top - r * 0.5f, x - r * 0.1f, top - r * 0.1f, p); }
            }
            top -= 12 * d;
        }
        if (txt != null && !txt.isEmpty()) {
            boolean num = txt.matches("\\d+");
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize((num ? 24 : 14) * d);
            t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(4 * d); t.setColor(0xFF000000);
            c.drawText(txt, u.x, top, t);
            t.setStyle(Paint.Style.FILL); t.setColor(num ? 0xFFFFE27A : 0xFFFFFFFF);
            c.drawText(txt, u.x, top, t);
        }
    }

    private void drawFloats(Canvas c, long now) {
        t.setTextAlign(Paint.Align.CENTER);
        for (int i = floats.size() - 1; i >= 0; i--) {
            Fl f = floats.get(i);
            float k = (now - f.t0) / 900f;
            if (k >= 1) { floats.remove(i); continue; }
            float y = f.y - 30 * d * k;
            int a = (int) (255 * Math.min(1, 2 * (1 - k)));
            t.setTextSize(18 * d);
            t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(4 * d); t.setColor(a << 24);
            c.drawText(f.s, f.x, y, t);
            t.setStyle(Paint.Style.FILL); t.setColor((f.color & 0xFFFFFF) | (a << 24));
            c.drawText(f.s, f.x, y, t);
        }
    }

    private void drawBanner(Canvas c, int W, long now) {
        long e = now - bannerAt;
        if (banner.isEmpty() || e > 1400) return;
        int a = (int) (255 * Math.min(1, (1400 - e) / 300f));
        float y = arenaTop + 26 * d;
        p.setStyle(Paint.Style.FILL); p.setColor((a * 3 / 4) << 24);
        c.drawRect(0, y - 18 * d, W, y + 8 * d, p);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(15 * d); t.setStyle(Paint.Style.FILL);
        t.setColor((a << 24) | 0xFFFFFF);
        c.drawText(banner, W / 2f, y, t);
    }

    // ------------------------------------------------------------------ panel de abajo
    private void drawPanel(Canvas c, int W, int H) {
        float top = arenaBot + 8 * d, pad = 12 * d;
        box(c, 6 * d, top, W - 6 * d, H - 6 * d, Theme.CARD);
        // energia de digievolucion
        float ex = pad + 6 * d, ey = top + 12 * d, ew = W - 2 * ex;
        t.setTextAlign(Paint.Align.LEFT); t.setTextSize(11 * d); t.setColor(Theme.TEXT2);
        c.drawText("ENERGÍA DIGITAL", ex, ey + 8 * d, t);
        float bx0 = ex + 112 * d, seg = (ew - 112 * d) / 10f;
        for (int i = 0; i < 10; i++) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(i < energy ? 0xFF7FE3B0 : 0xFF2A3654);
            c.drawRect(bx0 + i * seg + d, ey, bx0 + (i + 1) * seg - d, ey + 9 * d, p);
        }
        if (phase != PLAN) {
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(14 * d); t.setColor(Theme.TEXT2);
            c.drawText(phase == RESOLVE ? "Combatiendo…" : "", W / 2f, top + 70 * d, t);
            rFight.setEmpty(); rEvo.setEmpty(); rCard[0].setEmpty(); rCard[1].setEmpty();
            return;
        }
        U a = al[sel];
        float y = ey + 32 * d;
        t.setTextAlign(Paint.Align.LEFT); t.setTextSize(15 * d); t.setColor(Theme.TEXT);
        c.drawText(a.name + (a.evoTurns > 0 ? " (" + a.evoTurns + ")" : ""), ex, y, t);
        t.setTextSize(11 * d); t.setColor(Theme.TEXT2);
        c.drawText(attrName(a.attr) + "   VEL " + a.speed + "   VÍNCULO " + (a.bond > 0 ? "+" : "") + a.bond + "   PV " + a.hp + "/" + a.max, ex, y + 16 * d, t);
        // las 2 tecnicas que le han tocado
        float cy = y + 26 * d, cw = (W - 2 * ex - 10 * d) / 2, ch = Math.min(96 * d, H - 6 * d - cy - 62 * d);
        for (int k = 0; k < 2; k++) {
            Sk s = a.skills[a.hand[k]];
            float l = ex + k * (cw + 10 * d);
            rCard[k].set(l, cy, l + cw, cy + ch);
            boolean on = a.pick == k;
            p.setStyle(Paint.Style.FILL); p.setColor(on ? Theme.mix(Theme.CARD, s.color, 0.28f) : Theme.shade(Theme.CARD, 0.25f));
            c.drawRect(rCard[k], p);
            p.setColor(s.color); c.drawRect(l, cy, l + 5 * d, cy + ch, p);
            if (on) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); c.drawRect(rCard[k], p); }
            t.setTextAlign(Paint.Align.LEFT); t.setTextSize(14 * d); t.setColor(Theme.TEXT);
            c.drawText(s.name, l + 12 * d, cy + 20 * d, t);
            t.setTextSize(11 * d); t.setColor(Theme.TEXT2);
            int bonusEvo = a.evoTurns > 0 ? 3 : 0;
            c.drawText("Poder " + (s.base + bonusEvo) + "  +" + s.bonus + " por cara", l + 12 * d, cy + 38 * d, t);
            // monedas
            for (int m = 0; m < s.coins; m++) {
                float x = l + 18 * d + m * 14 * d, yy = cy + 52 * d;
                p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFC42E); c.drawCircle(x, yy, 5 * d, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(0xFF000000); c.drawCircle(x, yy, 5 * d, p);
            }
            if (ch > 70 * d) {
                t.setColor(Theme.TEXT); t.setTextSize(12 * d);
                c.drawText((s.min() + bonusEvo) + " – " + (s.max() + bonusEvo), l + 12 * d, cy + 76 * d, t);
            }
        }
        // ayuda
        float hy = cy + ch + 16 * d;
        t.setTextAlign(Paint.Align.LEFT); t.setTextSize(11 * d); t.setColor(Theme.TEXT2);
        String help = a.pick < 0 ? "Elige una técnica" : a.target < 0 ? "Ahora toca un enemigo" : a.clash >= 0 ? "¡Chocará con " + en[a.target].name + "!" : "Atacará sin choque";
        c.drawText(help, ex, hy, t);
        // botones
        float bh = 36 * d, by = H - 6 * d - pad - bh;
        rFight.set(W / 2f + 5 * d, by, W - ex, by + bh);
        button(c, rFight, "¡LUCHAR!", 0xFFB5751B, true);
        boolean canEvo = energy >= 10 && !al[0].dead() && al[0].evoTurns == 0;
        rEvo.set(ex, by, W / 2f - 5 * d, by + bh);
        button(c, rEvo, "DIGIEVOLUCIÓN", 0xFF2E8A6B, canEvo);
    }

    private static String attrName(String a) {
        switch (a == null ? "" : a) {
            case "Vaccine": return "Vacuna"; case "Virus": return "Virus"; case "Data": return "Datos";
            case "Free": return "Libre"; case "Variable": return "Variable"; default: return "???";
        }
    }

    private void button(Canvas c, RectF r, String s, int col, boolean on) {
        float k = 7 * d;
        Path path = chamfer(r.left, r.top, r.right, r.bottom, k);
        p.setStyle(Paint.Style.FILL); p.setColor(on ? col : 0xFF3A4258); c.drawPath(path, p);
        p.setColor(on ? Theme.light(col, 0.25f) : 0xFF4A5268); c.drawRect(r.left + k, r.top + 2 * d, r.right - 2 * d, r.top + 4 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(on ? Theme.light(col, 0.45f) : 0xFF555D75); c.drawPath(path, p);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(14 * d); t.setStyle(Paint.Style.FILL); t.setColor(on ? 0xFFFFFFFF : 0xFF8890A8);
        c.drawText(s, r.centerX(), r.centerY() + 5 * d, t);
    }

    private void box(Canvas c, float l, float tp, float r, float b, int fill) {
        float k = 10 * d;
        Path path = chamfer(l, tp, r, b, k);
        p.setStyle(Paint.Style.FILL); p.setColor(fill); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(Theme.mix(Theme.BORDER, Theme.BG, 0.5f)); c.drawPath(path, p);
        p.setStrokeWidth(3 * d); p.setColor(Theme.ACCENT);
        c.drawLine(r - 22 * d, tp + 1.5f * d, r - 1.5f * d, tp + 1.5f * d, p); c.drawLine(r - 1.5f * d, tp, r - 1.5f * d, tp + 22 * d, p);
        c.drawLine(l + 1.5f * d, b - 22 * d, l + 1.5f * d, b - 1.5f * d, p); c.drawLine(l, b - 1.5f * d, l + 22 * d, b - 1.5f * d, p);
    }

    private static Path chamfer(float l, float tp, float r, float b, float k) {
        Path path = new Path();
        path.moveTo(l + k, tp); path.lineTo(r, tp); path.lineTo(r, b - k); path.lineTo(r - k, b); path.lineTo(l, b); path.lineTo(l, tp + k); path.close();
        return path;
    }

    private void drawEnd(Canvas c, int W, int H) {
        p.setStyle(Paint.Style.FILL); p.setColor(0xCC000000); c.drawRect(0, 0, W, H, p);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(36 * d);
        t.setColor(won ? 0xFFFFD84A : 0xFFE5484D);
        c.drawText(won ? "¡VICTORIA!" : "DERROTA", W / 2f, H * 0.40f, t);
        t.setTextSize(13 * d); t.setColor(0xFFFFFFFF);
        c.drawText("Turnos: " + turn, W / 2f, H * 0.40f + 30 * d, t);
        float bw = 130 * d, bh = 40 * d, y = H * 0.52f;
        rAgain.set(W / 2f - bw - 6 * d, y, W / 2f - 6 * d, y + bh);
        rExit.set(W / 2f + 6 * d, y, W / 2f + bw + 6 * d, y + bh);
        button(c, rAgain, "Otra vez", 0xFFB5751B, true);
        button(c, rExit, "Salir", 0xFF3B4A6B, true);
    }

    // ------------------------------------------------------------------ animacion
    private void stepAnim(long now) {
        if (segIdx >= segs.size()) { nextAction(); return; }
        Seg s = segs.get(segIdx);
        if (!s.started) { s.started = true; segStart = now; if (s.onStart != null) s.onStart.run(); }
        // posiciones: se acercan al centro en los choques, o el atacante va a por su objetivo
        float k = Math.min(1, (now - segStart) / 160f);
        if (a1 != null) {
            float W = getWidth(), my = a2 != null ? (a1.hy + a2.hy) / 2 : a1.hy;
            float tx1 = a1.hx, ty1 = a1.hy, tx2 = a2 != null ? a2.hx : 0, ty2 = a2 != null ? a2.hy : 0;
            if (s.close && a2 != null) {
                if (duel) {                                   // choque: los dos al centro
                    boolean left = a1.ally;
                    tx1 = W * (left ? 0.38f : 0.62f); ty1 = my;
                    tx2 = W * (left ? 0.62f : 0.38f); ty2 = my;
                } else {                                      // sin choque: el atacante se planta delante de su objetivo
                    tx1 = a2.hx + (a1.ally ? -70 : 70) * d; ty1 = a2.hy;
                }
            }
            a1.x += (tx1 - a1.x) * k; a1.y += (ty1 - a1.y) * k;
            if (a2 != null) { a2.x += (tx2 - a2.x) * k; a2.y += (ty2 - a2.y) * k; }
        }
        if (now - segStart >= s.dur) {
            segIdx++;
            if (segIdx >= segs.size()) {
                for (U u : all()) { u.x = u.hx; u.y = u.hy; }
                if (allDead(en) || allDead(al)) { orderIdx = order.size(); }
                nextAction();
            }
        }
    }

    // ------------------------------------------------------------------ toques
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        if (rClose.contains(x, y)) { if (listener != null) listener.onClose(); return true; }
        if (phase == END) {
            if (rAgain.contains(x, y)) restart();
            else if (rExit.contains(x, y) && listener != null) listener.onClose();
            return true;
        }
        if (phase != PLAN) return true;
        if (rFight.contains(x, y)) { fight(); return true; }
        if (rEvo.contains(x, y)) { evolve(); return true; }
        for (int k = 0; k < 2; k++) if (rCard[k].contains(x, y)) { al[sel].pick = k; Sfx.tap(getContext()); recomputeClashes(); invalidate(); return true; }
        float slop = 12 * d;
        for (int i = 0; i < 3; i++) {
            RectF b = new RectF(al[i].box); b.inset(-slop, -slop);
            if (!al[i].dead() && b.contains(x, y)) { sel = i; Sfx.tap(getContext()); return true; }
        }
        for (int i = 0; i < 3; i++) {
            RectF b = new RectF(en[i].box); b.inset(-slop, -slop);
            if (!en[i].dead() && b.contains(x, y)) {
                U a = al[sel];
                if (a.pick < 0) a.pick = a.hand[0] >= a.hand[1] ? 0 : 1;
                a.target = i;
                recomputeClashes();
                Sfx.tap(getContext());
                int next = -1;
                for (int j = 1; j <= 3; j++) { int q = (sel + j) % 3; if (!al[q].dead() && al[q].target < 0) { next = q; break; } }
                if (next >= 0) sel = next;
                return true;
            }
        }
        return true;
    }

    private int[] allyIds() { return new int[]{al[0].baseId, al[1].baseId, al[2].baseId}; }

    private void restart() {
        int[] a = allyIds();
        for (int i = 0; i < 3; i++) {
            float hx = al[i].hx, hy = al[i].hy, ex = en[i].hx, ey = en[i].hy;
            al[i] = make(a[i], true); en[i] = make(en[i].baseId, false);
            al[i].hx = al[i].x = hx; al[i].hy = al[i].y = hy; en[i].hx = en[i].x = ex; en[i].hy = en[i].y = ey;
        }
        energy = 0; turn = 1; floats.clear();
        startTurn();
    }
}
