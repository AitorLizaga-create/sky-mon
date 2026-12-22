package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * "Tales": combate 3 contra 3 con tablero de emblemas (3 filas x 4 columnas).
 * Trazas una linea con un emblema por columna (solo puedes bajar o subir una fila cada vez) y acabas en el
 * simbolo de ataque. Cada Digimon tiene el emblema de su color: cuantos mas emblemas suyos (o de su pareja)
 * lleve la linea, mas pega, y si van seguidos aun mas.
 * Primero ataca tu equipo uno a uno (los dos se lanzan al centro, frenan y chocan) y luego el enemigo.
 */
public class TalesView extends View {
    interface Listener { void onClose(); }

    // ------------------------------------------------------------------ emblemas
    static final String[] CREST = {"valor", "amistad", "amor", "sinceridad", "conocimiento", "fiabilidad", "esperanza", "luz"};
    static final int[] CREST_COLOR = {0xFFFF9A2E, 0xFF4A78FF, 0xFFFF3A55, 0xFF3AE08A, 0xFFB05CFF, 0xFFE8F0FF, 0xFFF5E84A, 0xFFFF5CB8};
    /** Parejas que se potencian: Valor-Amistad, Amor-Sinceridad, Conocimiento-Fiabilidad, Esperanza-Luz. */
    static int partner(int c) { return c ^ 1; }

    static final class U {
        int id, baseId, crest; String name, attr; boolean ally;
        int hp, max = 60, evoTurns;
        float hx, hy, x, y, lean;
        long hitAt, deadAt;
        final RectF box = new RectF();
        boolean dead() { return hp <= 0; }
    }

    static final class Num { float x, y; String s; long t0; }

    /** Un ataque: el atacante y el defensor se lanzan al centro, frenan, chocan y vuelven. */
    static final class Atk { U a, b; int dmg; long start, fire; boolean hit, ownAnim; }

    private static final long DASH = 360, HOLD = 300, BACK = 320, BURST = 420;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint px = new Paint(), smooth = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float d;
    private final Random rnd = new Random();
    private final U[] al = new U[3], en = new U[3];
    private final Bitmap bg;
    private final Bitmap[] crestBmp = new Bitmap[8];
    private final List<Num> nums = new ArrayList<>();
    private Listener listener;

    private static final int PLAN = 0, ALLY = 1, FOE = 2, END = 3;
    private int phase = PLAN, turn = 1, target = 0, energy = 0;
    private boolean won;
    private String banner = ""; private long bannerAt;

    // tablero
    private final int[][] board = new int[3][4];
    private final int[] chain = new int[4];
    private int chainLen = 0;
    private boolean tracing;
    private float fingerX = -1, fingerY = -1;
    private int[] fired;                     // emblemas de la linea lanzada este turno

    // animacion de ataques
    private final List<Atk> queue = new ArrayList<>();
    private int qi;
    private long shakeAt;

    // geometria
    private float arenaTop, arenaBot, stripTop, cell, boardTop, boardLeft;
    private final RectF rClose = new RectF(), rAttack = new RectF(), rEvo = new RectF(), rAgain = new RectF(), rExit = new RectF();

    public TalesView(Context c, int[] allies, int[] enemies, Bitmap bg) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        this.bg = bg;
        px.setFilterBitmap(false); px.setDither(false); px.setAntiAlias(false);
        t.setTypeface(Theme.font());
        num.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        num.setTextAlign(Paint.Align.CENTER);
        num.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < 8; i++) crestBmp[i] = load(c, "tales/" + CREST[i] + ".png");
        for (int i = 0; i < 3; i++) { al[i] = make(allies[i], true); en[i] = make(enemies[i], false); }
        startTurn();
    }

    void setListener(Listener l) { listener = l; }

    private static Bitmap load(Context c, String path) {
        try (java.io.InputStream in = c.getAssets().open(path)) { return BitmapFactory.decodeStream(in); }
        catch (Exception e) { return null; }
    }

    private U make(int id, boolean ally) {
        U u = new U();
        u.id = u.baseId = id; u.ally = ally;
        Data.Digi g = Data.digi(id);
        u.name = g != null ? g.name : "?";
        u.attr = g != null && g.attr != null ? g.attr : "Free";
        u.hp = u.max;
        u.crest = crestOf(Data.sprite(getContext(), id));
        return u;
    }

    /** El emblema que va con los colores del Digimon (el tono que mas abunda en su sprite). */
    static int crestOf(Bitmap b) {
        if (b == null) return 0;
        float[] hsv = new float[3], hist = new float[8];
        float grey = 0;
        int w = b.getWidth(), h = b.getHeight();
        int[] pix = new int[w * h];
        b.getPixels(pix, 0, w, 0, 0, w, h);
        for (int c : pix) {
            if ((c >>> 24) < 128) continue;
            Color.colorToHSV(c, hsv);
            if (hsv[2] < 0.25f) continue;                       // contornos negros no cuentan
            if (hsv[1] < 0.22f) { if (hsv[2] > 0.7f) grey += 0.6f; continue; }
            float hue = hsv[0];
            int k = hue < 15 || hue >= 345 ? 2 : hue < 45 ? 0 : hue < 70 ? 6 : hue < 170 ? 3 : hue < 255 ? 1 : hue < 300 ? 4 : 7;
            hist[k] += hsv[1];
        }
        int best = 0;
        for (int k = 1; k < 8; k++) if (hist[k] > hist[best]) best = k;
        return grey > hist[best] ? 5 : best;
    }

    // ------------------------------------------------------------------ turnos
    private void startTurn() {
        phase = PLAN;
        for (U u : al) if (u.evoTurns > 0 && --u.evoTurns == 0) u.id = u.baseId;
        if (en[target].dead()) target = firstAlive(en);
        fillBoard();
        chainLen = 0; fired = null;
        say(turn == 1 ? "Une un emblema por columna" : "Tu turno");
    }

    /** Tablero con los emblemas de tu equipo mas a menudo (y sus parejas), y alguno suelto. */
    private void fillBoard() {
        float[] w = new float[8];
        for (int k = 0; k < 8; k++) w[k] = 0.5f;
        for (U u : al) if (!u.dead()) { w[u.crest] += 3; w[partner(u.crest)] += 1.2f; }
        float sum = 0; for (float x : w) sum += x;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 4; c++) {
            float x = rnd.nextFloat() * sum; int k = 0;
            while (k < 7 && (x -= w[k]) > 0) k++;
            board[r][c] = k;
        }
    }

    private int firstAlive(U[] s) { for (int i = 0; i < 3; i++) if (!s[i].dead()) return i; return 0; }

    private int randomAlive(U[] s) {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < 3; i++) if (!s[i].dead()) l.add(i);
        return l.isEmpty() ? -1 : l.get(rnd.nextInt(l.size()));
    }

    private static boolean allDead(U[] s) { for (U u : s) if (!u.dead()) return false; return true; }

    /** Vacuna > Virus > Datos > Vacuna. */
    static int adv(String a, String b) {
        if (beats(a, b)) return 1;
        if (beats(b, a)) return -1;
        return 0;
    }
    private static boolean beats(String a, String b) {
        return ("Vaccine".equals(a) && "Virus".equals(b)) || ("Virus".equals(a) && "Data".equals(b)) || ("Data".equals(a) && "Vaccine".equals(b));
    }
    private static float advMult(U a, U b) { int v = adv(a.attr, b.attr); return v > 0 ? 1.3f : v < 0 ? 0.8f : 1f; }

    /** Lo que pega un aliado con esta linea: base + 5 por emblema suyo + 2 por emblema de su pareja; seguidos multiplican. */
    private int damage(U u, int[] crests, int len, U foe) {
        if (u.dead()) return 0;
        int own = 0, syn = 0, run = 0, best = 0;
        for (int i = 0; i < len; i++) {
            int c = crests[i];
            if (c == u.crest) { own++; run++; best = Math.max(best, run); }
            else { run = 0; if (c == partner(u.crest)) syn++; }
        }
        float dm = 5 + 5 * own + 2 * syn;
        if (best >= 4) dm *= 1.8f; else if (best >= 3) dm *= 1.4f;
        if (u.evoTurns > 0) dm *= 1.5f;
        if (foe != null) dm *= advMult(u, foe);
        return Math.round(dm);
    }

    private int[] chainCrests() {
        int[] r = new int[chainLen];
        for (int i = 0; i < chainLen; i++) r[i] = board[chain[i]][i];
        return r;
    }

    private void fire() {
        if (chainLen < 4 || phase != PLAN) return;
        fired = chainCrests();
        // energia: la racha mas larga de un mismo emblema
        int run = 1, best = 1;
        for (int i = 1; i < 4; i++) { run = fired[i] == fired[i - 1] ? run + 1 : 1; best = Math.max(best, run); }
        energy = Math.min(10, energy + best);
        tracing = false;
        phase = ALLY;
        queue.clear(); qi = 0;
        for (U a : al) if (!a.dead()) { Atk k = new Atk(); k.a = a; queue.add(k); }
        Sfx.tap(getContext()); Fx.medium(getContext());
        say("¡Al ataque!");
        startAtk(SystemClock.uptimeMillis() + 250);
    }

    /** Elige objetivo y daño justo al empezar cada ataque (por si el anterior ya lo ha tumbado). */
    private void startAtk(long now) {
        while (qi < queue.size()) {
            Atk k = queue.get(qi);
            if (k.a.dead()) { qi++; continue; }
            U[] foes = k.a.ally ? en : al;
            int ti = k.a.ally && !foes[target].dead() ? target : randomAlive(foes);
            if (ti < 0) { qi = queue.size(); break; }
            k.b = foes[ti];
            if (k.a.ally) k.dmg = Math.max(1, Math.round(damage(k.a, fired, 4, k.b) * (0.9f + rnd.nextFloat() * 0.2f)));
            else k.dmg = Math.round((6 + rnd.nextInt(10)) * advMult(k.a, k.b));
            // su ataque de siempre: si el sprite trae animacion de ataque se usa entera; si no, sale su icono volando
            k.ownAnim = Data.facesRight(k.a.id) && Data.hasAnim(k.a.id, "attack");
            int tot = 0; for (int v : Data.durations(k.a.id, "attack")) tot += v;
            k.fire = k.ownAnim ? Math.max(450, Math.min(1100, tot)) : 360;
            k.hit = false;
            k.start = now;
            return;
        }
        // se acabo esta tanda
        if (phase == ALLY) {
            if (allDead(en)) { finish(true); return; }
            phase = FOE;
            queue.clear(); qi = 0;
            for (U e : en) if (!e.dead()) { Atk k = new Atk(); k.a = e; queue.add(k); }
            say("Turno enemigo");
            startAtk(now + 600);
        } else if (phase == FOE) {
            if (allDead(al)) { finish(false); return; }
            turn++;
            startTurn();
        }
    }

    private void finish(boolean win) { phase = END; won = win; Sfx.tap(getContext()); Fx.large(getContext()); }

    private void evolve() {
        U u = al[0];
        if (energy < 10 || u.dead() || u.evoTurns > 0 || phase != PLAN) return;
        energy = 0;
        Data.Digi g = Data.digi(u.baseId);
        int to = -1;
        if (g != null) for (Data.Evo e : g.evo) {
            Data.Digi n = Data.digi(e.to);
            if (n != null && n.stage > g.stage && Data.sprite(getContext(), e.to) != null) { to = e.to; break; }
        }
        if (to >= 0) u.id = to;
        u.evoTurns = 3;
        u.hp = Math.min(u.max, u.hp + 15);
        u.hitAt = SystemClock.uptimeMillis();
        say("¡" + Data.name(u.baseId) + " digievoluciona" + (to >= 0 ? " a " + Data.name(to) : "") + "!");
        Sfx.tap(getContext()); Fx.large(getContext());
    }

    private void say(String s) { banner = s; bannerAt = SystemClock.uptimeMillis(); }

    // ------------------------------------------------------------------ geometria
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        arenaTop = 46 * d; arenaBot = h * 0.47f;
        stripTop = arenaBot + 6 * d;
        float stripBot = stripTop + 70 * d;
        float bh = h - stripBot - 16 * d;
        cell = Math.min((w - 24 * d) / 5.5f, bh / 3.25f);
        float boardW = cell * 4 * 1.08f + cell * 1.3f;
        boardLeft = (w - boardW) / 2;
        boardTop = stripBot + 8 * d + (bh - cell * 3 * 1.08f) / 2;
        float ax = boardLeft + cell * 4 * 1.08f + cell * 0.3f, s = cell * 0.98f, ay = boardTop + cell * 1.62f;
        rAttack.set(ax, ay - s / 2, ax + s, ay + s / 2);
        float ah = arenaBot - arenaTop;
        float[] ys = {0.42f, 0.67f, 0.92f}, xs = {0.27f, 0.13f, 0.27f};
        for (int i = 0; i < 3; i++) {
            al[i].hx = al[i].x = w * xs[i];       al[i].hy = al[i].y = arenaTop + ah * ys[i];
            en[i].hx = en[i].x = w * (1 - xs[i]); en[i].hy = en[i].y = arenaTop + ah * ys[i];
        }
    }

    private float colX(int c) { return boardLeft + c * cell * 1.08f + cell / 2; }
    private float rowY(int r) { return boardTop + r * cell * 1.08f + cell / 2; }

    // ------------------------------------------------------------------ dibujo
    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        int W = getWidth(), H = getHeight();
        if (phase == ALLY || phase == FOE) stepAtk(now);
        c.drawColor(0xFF0A0F1C);
        // arena con temblor al impactar
        c.save();
        long se = now - shakeAt;
        if (se < 260 && !Fx.reduceShake(getContext())) {
            float k = (1 - se / 260f), a = 7 * d * k * k;
            c.translate((rnd.nextFloat() - 0.5f) * 2 * a, (rnd.nextFloat() - 0.5f) * 2 * a);
        }
        c.clipRect(0, arenaTop, W, arenaBot);
        if (bg != null) {
            float sc = Math.max(W / (float) bg.getWidth(), (arenaBot - arenaTop) / bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            c.drawBitmap(bg, null, new RectF((W - bw) / 2, arenaBot - bh, (W + bw) / 2, arenaBot), px);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(0x66000000); c.drawRect(0, arenaTop, W, arenaBot, p);
        // primero los que no actuan, encima los que chocan
        Atk cur = (phase == ALLY || phase == FOE) && qi < queue.size() ? queue.get(qi) : null;
        if (cur != null && cur.b == null) cur = null;
        for (int i = 0; i < 3; i++) for (U u : new U[]{al[i], en[i]}) if (cur == null || (u != cur.a && u != cur.b)) drawUnit(c, u, i, now, false);
        if (cur != null) { drawUnit(c, cur.b, 0, now, false); drawActor(c, cur, now); drawShot(c, cur, now); drawImpact(c, cur, now); }
        drawNums(c, now);
        drawBanner(c, W, now);
        c.restore();
        drawTop(c, W);
        drawStrip(c, W);
        drawBoard(c, now);
        if (phase == END) drawEnd(c, W, H);
        postInvalidateOnAnimation();
    }

    private void drawTop(Canvas c, int W) {
        p.setStyle(Paint.Style.FILL); p.setColor(Theme.DARK); c.drawRect(0, 0, W, arenaTop, p);
        p.setColor(0xFFFF8A1E); c.drawRect(0, arenaTop - 2 * d, W, arenaTop, p);
        t.setTextAlign(Paint.Align.LEFT); t.setTextSize(17 * d); t.setStyle(Paint.Style.FILL); t.setColor(Theme.TEXT);
        c.drawText("TALES", 14 * d, 30 * d, t);
        t.setTextSize(13 * d); t.setColor(Theme.TEXT2);
        c.drawText("Turno " + turn, 84 * d, 30 * d, t);
        float s = 30 * d;
        rClose.set(W - s - 10 * d, 8 * d, W - 10 * d, 8 * d + s);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(Theme.TEXT);
        c.drawLine(rClose.left + 8 * d, rClose.top + 8 * d, rClose.right - 8 * d, rClose.bottom - 8 * d, p);
        c.drawLine(rClose.right - 8 * d, rClose.top + 8 * d, rClose.left + 8 * d, rClose.bottom - 8 * d, p);
    }

    /** El atacante: idle mientras corre y su animacion de ataque (una vez) al lanzar. */
    private void drawActor(Canvas c, Atk k, long now) {
        long e = now - k.start - DASH;
        Bitmap b = null;
        if (e >= 0 && Data.hasAnim(k.a.id, "attack")) {
            if (k.ownAnim) { int tot = 0; for (int v : Data.durations(k.a.id, "attack")) tot += v; b = Data.frameOnce(getContext(), k.a.id, "attack", Math.min(e, k.fire) * Math.max(1, tot) / k.fire); }
            else if (e < k.fire + 150) b = Data.frame(getContext(), k.a.id, "attack", e);
        }
        drawUnit(c, k.a, 0, now, b);
    }

    /** Su icono de ataque de siempre (el de los combates normales) cruzando hasta el rival. */
    private void drawShot(Canvas c, Atk k, long now) {
        if (k.ownAnim) return;
        long e = now - k.start - DASH - 70;
        if (e < 0 || e >= k.fire - 70) return;
        float f = e / (float) (k.fire - 70), ease = f * f;
        float fromX = k.a.x + (k.a.ally ? 22 : -22) * d, toX = k.b.x;
        float y = k.a.y - (arenaBot - arenaTop) * 0.09f;
        drawAttackIcon(c, k.a.id, fromX + (toX - fromX) * ease, y, 3.2f * d, !k.a.ally);
    }

    private void drawAttackIcon(Canvas c, int id, float cx, float cy, float sc, boolean mirror) {
        if (id < 0 || id >= Data.digiAttack.length || Data.attackIcons.length == 0) return;
        int[] icon = Data.attackIcons[Data.digiAttack[id][0]];
        int[] col = Data.elemColors[Data.digiAttack[id][1]];
        float x0 = cx - 8 * sc, y0 = cy - 8 * sc;
        p.setStyle(Paint.Style.FILL);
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

    /** Color del golpe: el emblema para los tuyos, el elemento de su ataque para los enemigos. */
    private int hitColor(U u) {
        if (u.ally) return CREST_COLOR[u.crest];
        if (u.id >= 0 && u.id < Data.digiAttack.length && Data.elemColors.length > 0) return Data.elemColors[Data.digiAttack[u.id][1]][1] | 0xFF000000;
        return 0xFFFF8A1E;
    }

    private void drawUnit(Canvas c, U u, int i, long now, boolean acting) { drawUnit(c, u, i, now, null); }

    private void drawUnit(Canvas c, U u, int i, long now, Bitmap force) {
        if (u.dead() && now - u.deadAt > 700) { u.box.setEmpty(); return; }
        Bitmap b = force != null ? force : Data.frame(getContext(), u.id, "idle", now + i * 333L);
        if (b == null) b = Data.sprite(getContext(), u.id);
        if (b == null) return;
        float ah = arenaBot - arenaTop;
        Data.Placed pl = Data.place(getContext(), u.id, b, u.x, u.y, ah * 0.19f);
        u.box.set(pl.dst);
        c.save();
        if (u.lean != 0) c.rotate(u.lean, u.x, u.y);
        if (u.ally != Data.facesRight(u.id)) c.scale(-1, 1, u.x, 0);
        if (now - u.hitAt < 120 && now >= u.hitAt) px.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_ATOP));
        if (u.dead() && now > u.deadAt) px.setAlpha((int) (255 * Math.max(0, 1 - (now - u.deadAt) / 700f)));
        Data.draw(c, b, pl.dst, px);
        px.setColorFilter(null); px.setAlpha(255);
        c.restore();
        if (u.dead() || phase == ALLY || phase == FOE) return;
        // vida (fina y redondeada) + emblema
        float bw = 52 * d, bx = u.hx - bw / 2, by = u.hy + 8 * d;
        p.setStyle(Paint.Style.FILL); p.setColor(0xCC000000);
        c.drawRoundRect(new RectF(bx - 1.5f * d, by - 1.5f * d, bx + bw + 1.5f * d, by + 6.5f * d), 4 * d, 4 * d, p);
        float f = u.hp / (float) u.max;
        p.setColor(f > 0.5f ? 0xFF5BE37A : f > 0.25f ? 0xFFF0C23A : 0xFFFF4A4A);
        c.drawRoundRect(new RectF(bx, by, bx + bw * f, by + 5 * d), 3 * d, 3 * d, p);
        Bitmap cb = crestBmp[u.crest];
        if (cb != null) { float s = 22 * d, cx = u.ally ? bx - s * 0.6f : bx + bw + s * 0.6f; c.drawBitmap(cb, null, new RectF(cx - s / 2, by + 2.5f * d - s / 2, cx + s / 2, by + 2.5f * d + s / 2), smooth); }
        // objetivo marcado
        if (!u.ally && en[target] == u && phase == PLAN) {
            float ty = (u.box.isEmpty() ? u.hy - 50 * d : u.box.top) - 6 * d - (float) Math.abs(Math.sin(now / 220.0)) * 4 * d;
            Path tri = new Path();
            tri.moveTo(u.hx - 8 * d, ty - 10 * d); tri.lineTo(u.hx + 8 * d, ty - 10 * d); tri.lineTo(u.hx, ty); tri.close();
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFF8A1E); c.drawPath(tri, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(0xFF000000); c.drawPath(tri, p);
        }
    }

    /** Impacto: explosion (nube, nucleo blanco, rayos, anillo y chispas) del color del golpe, y chispazo. */
    private void drawImpact(Canvas c, Atk k, long now) {
        long eb = now - k.start - DASH - k.fire;
        if (eb >= 0 && eb < BURST) {
            float f = eb / (float) BURST;
            float grow = 0.55f + 0.6f * (1 - (1 - f) * (1 - f) * (1 - f));
            float alpha = f < 0.6f ? 1 : 1 - (f - 0.6f) / 0.4f;
            int ca = hitColor(k.a);
            drawBurst(c, k.b.x - (k.a.ally ? 8 : -8) * d, k.b.y - (arenaBot - arenaTop) * 0.10f, (arenaBot - arenaTop) * 0.12f,
                    ca, Theme.light(ca, 0.45f), grow, alpha, f * 0.6f, (int) (k.start % 1000));
        }
        long e = eb;
        if (e < 0 || e > 220) return;
        float f = e / 220f, cx = k.b.x - (k.a.ally ? 20 : -20) * d, cy = k.b.y - (arenaBot - arenaTop) * 0.10f;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI / 5 + k.start % 7;
            float r0 = (8 + 30 * f) * d, r1 = (18 + 46 * f) * d;
            p.setStrokeWidth((4 - 3 * f) * d);
            p.setColor(((int) (255 * (1 - f)) << 24) | (i % 2 == 0 ? 0xFFFFFF : 0xFFB13A));
            c.drawLine(cx + (float) Math.cos(ang) * r0, cy + (float) Math.sin(ang) * r0, cx + (float) Math.cos(ang) * r1, cy + (float) Math.sin(ang) * r1, p);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(((int) (200 * (1 - f)) << 24) | 0xFFFFFF);
        c.drawCircle(cx, cy, (14 + 10 * f) * d * (1 - f * 0.5f), p);
    }

    /** Numeros de daño: rojos con borde negro, letra normal (no pixel). */
    private void drawNums(Canvas c, long now) {
        num.setTextAlign(Paint.Align.CENTER);
        for (int i = nums.size() - 1; i >= 0; i--) {
            Num n = nums.get(i);
            float k = (now - n.t0) / 1000f;
            if (k >= 1) { nums.remove(i); continue; }
            float pop = k < 0.12f ? 1.5f - 0.5f * (k / 0.12f) : 1f;
            int a = (int) (255 * Math.min(1, (1 - k) / 0.3f));
            float y = n.y - 26 * d * (float) Math.sqrt(k);
            num.setTextSize(34 * d * pop);
            num.setStyle(Paint.Style.STROKE); num.setStrokeWidth(6 * d); num.setColor(a << 24);
            c.drawText(n.s, n.x, y, num);
            num.setStyle(Paint.Style.FILL); num.setColor((a << 24) | 0xFF3B3B);
            c.drawText(n.s, n.x, y, num);
        }
    }

    private void drawBanner(Canvas c, int W, long now) {
        long e = now - bannerAt;
        if (banner.isEmpty() || e > 1500) return;
        int a = (int) (255 * Math.min(1, (1500 - e) / 300f));
        float y = arenaTop + 28 * d;
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(15 * d);
        t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(4 * d); t.setColor(a << 24);
        c.drawText(banner, W / 2f, y, t);
        t.setStyle(Paint.Style.FILL); t.setColor((a << 24) | 0xFFFFFF);
        c.drawText(banner, W / 2f, y, t);
    }

    /** Tu equipo con su emblema y lo que pegaria cada uno con la linea que llevas trazada. */
    private void drawStrip(Canvas c, int W) {
        float m = 10 * d, cw = (W - 2 * m - 12 * d) / 3, top = stripTop, ch = 44 * d;
        int[] cr = chainCrests();
        for (int i = 0; i < 3; i++) {
            U u = al[i];
            float l = m + i * (cw + 6 * d);
            RectF r = new RectF(l, top, l + cw, top + ch);
            int col = CREST_COLOR[u.crest];
            p.setStyle(Paint.Style.FILL); p.setColor(u.dead() ? 0xFF161B26 : Theme.mix(0xFF111827, col, 0.12f));
            c.drawRoundRect(r, 10 * d, 10 * d, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor((col & 0xFFFFFF) | (u.dead() ? 0x30000000 : 0x90000000));
            c.drawRoundRect(r, 10 * d, 10 * d, p);
            Bitmap cb = crestBmp[u.crest];
            float s = 34 * d;
            if (cb != null) { smooth.setAlpha(u.dead() ? 70 : 255); c.drawBitmap(cb, null, new RectF(l + 2 * d, top + (ch - s) / 2, l + 2 * d + s, top + (ch + s) / 2), smooth); smooth.setAlpha(255); }
            t.setTextAlign(Paint.Align.LEFT); t.setTextSize(11 * d); t.setStyle(Paint.Style.FILL); t.setColor(u.dead() ? 0xFF555D70 : Theme.TEXT);
            String nm = u.name;
            while (nm.length() > 3 && t.measureText(nm) > cw - s - 10 * d) nm = nm.substring(0, nm.length() - 1);
            c.drawText(nm, l + s + 4 * d, top + 17 * d, t);
            if (!u.dead() && phase == PLAN) {
                int dm = chainLen > 0 ? damage(u, cr, chainLen, en[target]) : 0;
                num.setTextAlign(Paint.Align.LEFT); num.setTextSize(17 * d); num.setStyle(Paint.Style.FILL);
                num.setColor(dm >= 25 ? 0xFFFF8A1E : dm > 0 ? 0xFFFFFFFF : 0xFF5A6478);
                c.drawText(chainLen > 0 ? String.valueOf(dm) : "–", l + s + 4 * d, top + 37 * d, num);
                num.setTextAlign(Paint.Align.CENTER);
            }
        }
        // energia digital / digievolucion
        float ey = top + ch + 9 * d, ew = W - 2 * m;
        if (energy >= 10 && !al[0].dead() && al[0].evoTurns == 0 && phase == PLAN) {
            rEvo.set(m, ey - 2 * d, W - m, ey + 16 * d);
            float pulse = 0.5f + 0.5f * (float) Math.sin(SystemClock.uptimeMillis() / 180.0);
            p.setStyle(Paint.Style.FILL); p.setColor(Theme.mix(0xFF1B6B52, 0xFF2EE8A0, pulse)); c.drawRoundRect(rEvo, 9 * d, 9 * d, p);
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(12 * d); t.setColor(0xFFFFFFFF);
            c.drawText("¡DIGIEVOLUCIÓN! (toca)", W / 2f, ey + 11 * d, t);
        } else {
            rEvo.setEmpty();
            float seg = ew / 10f;
            for (int i = 0; i < 10; i++) {
                p.setStyle(Paint.Style.FILL); p.setColor(i < energy ? 0xFF2EE8A0 : 0xFF1C2436);
                c.drawRoundRect(new RectF(m + i * seg + 1.5f * d, ey + 3 * d, m + (i + 1) * seg - 1.5f * d, ey + 9 * d), 3 * d, 3 * d, p);
            }
        }
    }

    private void drawBoard(Canvas c, long now) {
        boolean plan = phase == PLAN;
        float rad = cell * 0.46f;
        // linea naranja brillante por los emblemas elegidos (y hasta el dedo o el simbolo de ataque)
        if (chainLen > 0) {
            Path path = new Path();
            path.moveTo(colX(0), rowY(chain[0]));
            for (int i = 1; i < chainLen; i++) path.lineTo(colX(i), rowY(chain[i]));
            if (chainLen == 4 && (fired != null || inAttack(fingerX, fingerY))) path.lineTo(rAttack.centerX(), rAttack.centerY());
            else if (tracing && fingerX >= 0) path.lineTo(fingerX, fingerY);
            glowLine(c, path);
        }
        for (int r = 0; r < 3; r++) for (int col = 0; col < 4; col++) {
            int k = board[r][col];
            boolean picked = col < chainLen && chain[col] == r;
            boolean reachable = plan && (chainLen == 0 ? col == 0 : col == chainLen && Math.abs(r - chain[chainLen - 1]) <= 1);
            boolean dim = plan && chainLen > 0 && !picked && !reachable;
            drawCrestTile(c, colX(col), rowY(r), rad, k, picked, dim, now);
        }
        // simbolo de ataque: una explosion con la mezcla de los colores elegidos, que brilla mas cuanto mas llevas
        boolean ready = chainLen == 4;
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 170.0);
        int[] mix = chainMix();
        float grow = ready ? 1f + 0.06f * pulse : 0.82f + 0.04f * chainLen;
        float alpha = ready ? 1f : 0.35f + 0.15f * chainLen;
        drawBurst(c, rAttack.centerX(), rAttack.centerY(), rAttack.width() * 0.42f, mix[0], mix[1], grow, alpha, now / 4000f, 7);
        if (plan && chainLen == 0) {
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(10 * d); t.setStyle(Paint.Style.FILL); t.setColor(Theme.TEXT2);
            c.drawText("Empieza por la izquierda", colX(1) + cell * 0.54f, boardTop - 2 * d, t);
        }
    }

    private void drawCrestTile(Canvas c, float x, float y, float rad, int k, boolean picked, boolean dim, long now) {
        int col = CREST_COLOR[k];
        float r = rad * (picked ? 1.1f : 1f);
        if (picked) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(now / 200.0 + x);
            for (int g = 3; g >= 1; g--) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(g * 4 * d); p.setColor(((int) ((50 + 50 * pulse) / g) << 24) | (col & 0xFFFFFF));
                c.drawCircle(x, y, r + g * 2 * d, p);
            }
        }
        p.setStyle(Paint.Style.FILL); p.setColor(picked ? Theme.mix(0xFF0C1322, col, 0.22f) : 0xFF0C1322);
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((picked ? 2.5f : 1.5f) * d);
        p.setColor((col & 0xFFFFFF) | (picked ? 0xFF000000 : dim ? 0x30000000 : 0x80000000));
        c.drawCircle(x, y, r, p);
        Bitmap b = crestBmp[k];
        if (b != null) {
            float h = r * 1.62f;
            RectF dst = new RectF(x - h / 2, y - h / 2, x + h / 2, y + h / 2);
            smooth.setAlpha(dim ? 90 : 255);
            c.drawBitmap(b, null, dst, smooth);
            if (picked) {                                  // resalta: el emblema brilla mas
                smooth.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD));
                smooth.setAlpha(110);
                c.drawBitmap(b, null, dst, smooth);
                smooth.setXfermode(null);
            }
            smooth.setAlpha(255);
        }
    }

    /** {color principal, color del nucleo}: media de los emblemas elegidos (bien saturada) y el que mas se repite. */
    private int[] chainMix() {
        if (chainLen == 0) return new int[]{0xFFFF8A1E, 0xFFFFD08A};
        int r = 0, g = 0, b = 0; int[] cnt = new int[8]; int top = 0;
        for (int i = 0; i < chainLen; i++) {
            int k = board[chain[i]][i], col = CREST_COLOR[k];
            r += Color.red(col); g += Color.green(col); b += Color.blue(col);
            if (++cnt[k] > cnt[top] || (cnt[k] == cnt[top] && k == board[chain[i]][i])) top = k;
        }
        float[] hsv = new float[3];
        Color.colorToHSV(Color.rgb(r / chainLen, g / chainLen, b / chainLen), hsv);
        hsv[1] = Math.max(hsv[1], 0.7f); hsv[2] = Math.max(hsv[2], 0.95f);
        return new int[]{Color.HSVToColor(hsv), Theme.light(CREST_COLOR[top], 0.4f)};
    }

    // forma fija de la nube (angulo, distancia y radio de cada bola), como las explosiones de la hoja de efectos
    private static final float[][] PUFF = {
            {0.0f, 0.50f, 0.40f}, {0.75f, 0.55f, 0.36f}, {1.5f, 0.42f, 0.42f}, {2.3f, 0.56f, 0.34f}, {3.1f, 0.50f, 0.40f},
            {3.9f, 0.48f, 0.36f}, {4.6f, 0.40f, 0.44f}, {5.4f, 0.54f, 0.35f}, {0.4f, 0.20f, 0.46f}, {3.5f, 0.22f, 0.44f}};

    /**
     * Explosion brillante: halo, nube de bolas con borde oscuro, brillos claros, nucleo blanco, rayos, anillo y chispas.
     * grow: tamaño (1 = normal); alpha 0..1; spin: giro de los rayos; seed: colocacion de las chispas.
     */
    private void drawBurst(Canvas c, float cx, float cy, float R, int ca, int cb, float grow, float alpha, float spin, int seed) {
        float g = R * grow;
        int A = (int) (255 * Math.max(0, Math.min(1, alpha)));
        if (A <= 0) return;
        // halo
        p.setStyle(Paint.Style.FILL);
        p.setShader(new android.graphics.RadialGradient(cx, cy, g * 1.7f, new int[]{(ca & 0xFFFFFF) | ((A * 140 / 255) << 24), (ca & 0xFFFFFF) | ((A * 50 / 255) << 24), ca & 0xFFFFFF},
                new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, g * 1.7f, p);
        p.setShader(null);
        float pg = g * 1.22f;                               // la nube un poco mas grande que el nucleo
        // borde oscuro de la nube
        int rim = Theme.shade(ca, 0.6f);
        for (float[] q : PUFF) {
            p.setColor((rim & 0xFFFFFF) | ((A * 200 / 255) << 24));
            c.drawCircle(cx + (float) Math.cos(q[0]) * q[1] * pg, cy + (float) Math.sin(q[0]) * q[1] * pg * 0.78f + g * 0.04f, q[2] * pg * 1.14f, p);
        }
        // nube
        for (int i = 0; i < PUFF.length; i++) {
            float[] q = PUFF[i];
            int col = Theme.mix(ca, cb, i / (float) PUFF.length * 0.6f);
            p.setColor((col & 0xFFFFFF) | (A << 24));
            c.drawCircle(cx + (float) Math.cos(q[0]) * q[1] * pg, cy + (float) Math.sin(q[0]) * q[1] * pg * 0.78f, q[2] * pg, p);
        }
        // brillos claros arriba a la izquierda de algunas bolas
        for (int i = 0; i < PUFF.length; i += 2) {
            float[] q = PUFF[i];
            p.setColor((Theme.light(cb, 0.5f) & 0xFFFFFF) | ((A * 150 / 255) << 24));
            c.drawCircle(cx + (float) Math.cos(q[0]) * q[1] * pg - q[2] * pg * 0.3f, cy + (float) Math.sin(q[0]) * q[1] * pg * 0.78f - q[2] * pg * 0.3f, q[2] * pg * 0.35f, p);
        }
        // nucleo blanco
        p.setShader(new android.graphics.RadialGradient(cx, cy, g * 0.62f, new int[]{(A << 24) | 0xFFFFFF, (A << 24) | (Theme.light(cb, 0.6f) & 0xFFFFFF), cb & 0xFFFFFF},
                new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, g * 0.62f, p);
        p.setShader(null);
        // rayos (4 largos y 4 cortos) que giran despacio
        for (int i = 0; i < 8; i++) {
            double ang = spin * Math.PI * 2 + i * Math.PI / 4;
            float L = g * (i % 2 == 0 ? 1.35f : 0.9f), wdt = g * (i % 2 == 0 ? 0.09f : 0.06f);
            float ex = cx + (float) Math.cos(ang) * L, ey = cy + (float) Math.sin(ang) * L;
            float nx = (float) -Math.sin(ang) * wdt, ny = (float) Math.cos(ang) * wdt;
            Path ray = new Path();
            ray.moveTo(cx + nx, cy + ny); ray.lineTo(ex, ey); ray.lineTo(cx - nx, cy - ny); ray.close();
            p.setColor(((A * (i % 2 == 0 ? 210 : 140) / 255) << 24) | 0xFFFFFF);
            c.drawPath(ray, p);
        }
        // anillo
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1.5f * d, g * 0.05f));
        p.setColor(((A * 110 / 255) << 24) | (Theme.light(ca, 0.5f) & 0xFFFFFF));
        c.drawCircle(cx, cy, g * 1.18f, p);
        // chispas
        p.setStyle(Paint.Style.FILL);
        Random sr = new Random(seed);
        for (int i = 0; i < 12; i++) {
            double ang = sr.nextDouble() * Math.PI * 2;
            float dist = g * (1.0f + sr.nextFloat() * 0.6f), sz = d * (1.2f + sr.nextFloat() * 1.6f);
            p.setColor(((A * (150 + sr.nextInt(105)) / 255) << 24) | (i % 3 == 0 ? (cb & 0xFFFFFF) : 0xFFFFFF));
            c.drawCircle(cx + (float) Math.cos(ang + spin) * dist, cy + (float) Math.sin(ang + spin) * dist * 0.85f, sz, p);
        }
    }

    private void glowLine(Canvas c, Path path) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        int[] a = {0x22, 0x44, 0x88, 0xFF};
        float[] w = {18, 11, 6.5f, 3.5f};
        for (int i = 0; i < 4; i++) { p.setStrokeWidth(w[i] * d); p.setColor((a[i] << 24) | 0xFF8A1E); c.drawPath(path, p); }
        p.setStrokeWidth(1.4f * d); p.setColor(0xFFFFE2B8); c.drawPath(path, p);
    }

    private void drawEnd(Canvas c, int W, int H) {
        p.setStyle(Paint.Style.FILL); p.setColor(0xCC000000); c.drawRect(0, 0, W, H, p);
        num.setTextAlign(Paint.Align.CENTER); num.setTextSize(40 * d);
        num.setStyle(Paint.Style.STROKE); num.setStrokeWidth(6 * d); num.setColor(0xFF000000);
        c.drawText(won ? "¡VICTORIA!" : "DERROTA", W / 2f, H * 0.40f, num);
        num.setStyle(Paint.Style.FILL); num.setColor(won ? 0xFFFFB13A : 0xFFFF4A4A);
        c.drawText(won ? "¡VICTORIA!" : "DERROTA", W / 2f, H * 0.40f, num);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(13 * d); t.setStyle(Paint.Style.FILL); t.setColor(0xFFFFFFFF);
        c.drawText("Turnos: " + turn, W / 2f, H * 0.40f + 30 * d, t);
        float bw = 130 * d, bh = 42 * d, y = H * 0.52f;
        rAgain.set(W / 2f - bw - 6 * d, y, W / 2f - 6 * d, y + bh);
        rExit.set(W / 2f + 6 * d, y, W / 2f + bw + 6 * d, y + bh);
        pill(c, rAgain, "Otra vez", 0xFFE0701A);
        pill(c, rExit, "Salir", 0xFF34405C);
    }

    private void pill(Canvas c, RectF r, String s, int col) {
        p.setStyle(Paint.Style.FILL); p.setColor(col); c.drawRoundRect(r, r.height() / 2, r.height() / 2, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(Theme.light(col, 0.4f)); c.drawRoundRect(r, r.height() / 2, r.height() / 2, p);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(14 * d); t.setStyle(Paint.Style.FILL); t.setColor(0xFFFFFFFF);
        c.drawText(s, r.centerX(), r.centerY() + 5 * d, t);
    }

    // ------------------------------------------------------------------ movimiento de los ataques
    private void stepAtk(long now) {
        if (qi >= queue.size()) return;
        Atk k = queue.get(qi);
        if (k.b == null || now < k.start) return;
        long e = now - k.start;
        float W = getWidth(), side = k.a.ally ? 1 : -1, gap = 52 * d;
        float my = (k.a.hy + k.b.hy) / 2, ax = W / 2 - side * gap, bx = W / 2 + side * gap;
        if (e < DASH) {
            // salen disparados y frenan un poco antes de chocar (el defensor arranca un pelin despues)
            float f = e / (float) DASH, ea = 1 - (float) Math.pow(1 - f, 2.4);
            float fb = Math.max(0, (e - 40) / (float) (DASH - 40)), eb = 1 - (float) Math.pow(1 - fb, 2.4);
            k.a.x = k.a.hx + (ax - k.a.hx) * ea; k.a.y = k.a.hy + (my - k.a.hy) * ea;
            k.b.x = k.b.hx + (bx - k.b.hx) * eb; k.b.y = k.b.hy + (my - k.b.hy) * eb;
            k.a.lean = side * 12 * (1 - ea) * Math.min(1, f / 0.05f);         // se inclinan hacia delante al correr
            k.b.lean = -side * 10 * (1 - eb) * Math.min(1, fb / 0.05f);
        } else if (e < DASH + k.fire) {
            // se plantan uno frente al otro y el atacante lanza su ataque
            float f = (e - DASH) / (float) k.fire;
            k.a.x = ax - side * 5 * d * (float) Math.sin(Math.min(1, f * 3) * Math.PI); k.a.y = my;   // pequeño retroceso al disparar
            k.b.x = bx; k.b.y = my;
            k.a.lean = 0; k.b.lean = 0;
        } else if (e < DASH + k.fire + HOLD) {
            if (!k.hit) {
                k.hit = true;
                k.b.hp = Math.max(0, k.b.hp - k.dmg);
                k.b.hitAt = now; shakeAt = now;
                if (k.b.dead()) k.b.deadAt = now + 200;
                Num n = new Num();
                n.x = bx + side * 10 * d;
                n.y = (k.b.box.isEmpty() ? my - 60 * d : k.b.box.top) + 6 * d;
                n.s = String.valueOf(k.dmg); n.t0 = now;
                nums.add(n);
                Sfx.tap(getContext()); Fx.medium(getContext());
            }
            float h = (e - DASH - k.fire) / (float) HOLD, kb = (1 - h) * (1 - h);
            k.a.x = ax - side * 6 * d * kb; k.a.y = my;                         // el que pega rebota un poco
            k.b.x = bx + side * 12 * d * (1 - kb) + side * 6 * d * kb; k.b.y = my;   // el que recibe sale despedido
            k.a.lean = -side * 4 * kb; k.b.lean = side * 14 * kb;
        } else if (e < DASH + k.fire + HOLD + BACK) {
            float f = (e - DASH - k.fire - HOLD) / (float) BACK, ee = f * f * (3 - 2 * f);
            float sb = bx + side * 12 * d;
            k.a.x = ax + (k.a.hx - ax) * ee; k.a.y = my + (k.a.hy - my) * ee;
            k.b.x = sb + (k.b.hx - sb) * ee; k.b.y = my + (k.b.hy - my) * ee;
            k.a.lean = 0; k.b.lean = 0;
        } else {
            k.a.x = k.a.hx; k.a.y = k.a.hy; k.b.x = k.b.hx; k.b.y = k.b.hy; k.a.lean = k.b.lean = 0;
            qi++;
            startAtk(now + 120);
        }
    }

    // ------------------------------------------------------------------ toques
    private int[] cellAt(float x, float y, float tol) {
        for (int r = 0; r < 3; r++) for (int col = 0; col < 4; col++) {
            float dx = x - colX(col), dy = y - rowY(r);
            if (dx * dx + dy * dy <= (cell * tol) * (cell * tol)) return new int[]{r, col};
        }
        return null;
    }

    private boolean inAttack(float x, float y) {
        if (x < 0) return false;
        RectF r = new RectF(rAttack); r.inset(-8 * d, -8 * d);
        return r.contains(x, y);
    }

    /** Añade el emblema si toca (siguiente columna y como mucho una fila arriba o abajo), o deshace si vuelves atras. */
    private void touchCell(int[] rc, boolean down) {
        if (rc == null) return;
        int r = rc[0], col = rc[1];
        if (col == 0 && (down || chainLen <= 1)) {
            if (chainLen != 1 || chain[0] != r) { chain[0] = r; chainLen = 1; Sfx.tap(getContext()); Fx.small(getContext()); }
            return;
        }
        if (col == chainLen && chainLen > 0 && chainLen < 4 && Math.abs(r - chain[chainLen - 1]) <= 1) {
            chain[chainLen++] = r; Sfx.tap(getContext()); Fx.small(getContext());
        } else if (chainLen >= 2 && col == chainLen - 2 && chain[col] == r) {
            chainLen--;                                     // vuelve hacia atras: quita el ultimo
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN && rClose.contains(x, y)) { if (listener != null) listener.onClose(); return true; }
        if (phase == END) {
            if (act == MotionEvent.ACTION_UP) {
                if (rAgain.contains(x, y)) restart();
                else if (rExit.contains(x, y) && listener != null) listener.onClose();
            }
            return true;
        }
        if (phase != PLAN) return true;
        switch (act) {
            case MotionEvent.ACTION_DOWN:
                if (!rEvo.isEmpty() && rEvo.contains(x, y)) { evolve(); return true; }
                if (chainLen == 4 && inAttack(x, y)) { fire(); return true; }
                for (int i = 0; i < 3; i++) {
                    RectF b = new RectF(en[i].box); b.inset(-14 * d, -14 * d);
                    if (!en[i].dead() && b.contains(x, y)) { target = i; Sfx.tap(getContext()); return true; }
                }
                int[] rc = cellAt(x, y, 0.55f);
                if (rc != null) { tracing = true; fingerX = x; fingerY = y; touchCell(rc, true); }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!tracing) return true;
                fingerX = x; fingerY = y;
                touchCell(cellAt(x, y, 0.42f), false);
                if (chainLen == 4 && inAttack(x, y)) fire();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                tracing = false;
                fingerX = fingerY = -1;
                return true;
        }
        return true;
    }

    private void restart() {
        for (int i = 0; i < 3; i++) {
            float hx = al[i].hx, hy = al[i].hy, ex = en[i].hx, ey = en[i].hy;
            al[i] = make(al[i].baseId, true); en[i] = make(en[i].baseId, false);
            al[i].hx = al[i].x = hx; al[i].hy = al[i].y = hy; en[i].hx = en[i].x = ex; en[i].hy = en[i].y = ey;
        }
        energy = 0; turn = 1; target = 0; nums.clear();
        startTurn();
    }
}
