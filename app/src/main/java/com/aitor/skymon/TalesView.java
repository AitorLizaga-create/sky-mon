package com.aitor.skymon;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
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
 * - Trazas una linea con un emblema por columna (solo a la fila de al lado) y acabas en la cara de ataque.
 * - Cada Digimon tiene el emblema de su color: cuantos mas suyos (o de su pareja) y seguidos, mas pega.
 * - Cada equipo comparte la vida (barra gruesa de arriba).
 * - La barra de la izquierda se llena de abajo arriba: ataque especial de uno, o conjunto si hay pareja con sinergia.
 * - Primero ataca tu equipo y luego el enemigo; >> lo acelera al doble.
 * - Cada bando lleva de 1 a 3 (en la historia puede haber un 1 contra 1); con menos, cada uno pega mas.
 * - SHADOW es la Sombra de la historia: no es un Digimon, se dibuja con ShadowFx.
 */
public class TalesView extends View {
    interface Listener { void onClose(); }
    /** Id de la Sombra (rival de la historia, no es un Digimon). */
    static final int SHADOW = -2;
    /** Combate dentro de la historia: al acabar avisa de si has ganado (y la historia sigue por ahi). */
    interface ResultListener { void onResult(boolean won); }
    private ResultListener result;
    void setResultListener(ResultListener r) { result = r; }

    // ------------------------------------------------------------------ emblemas
    static final String[] CREST = {"valor", "amistad", "amor", "sinceridad", "conocimiento", "fiabilidad", "esperanza", "luz"};
    static final int[] CREST_COLOR = {0xFFFF9A2E, 0xFF4A78FF, 0xFFFF3A55, 0xFF3AE08A, 0xFFB05CFF, 0xFFE8F0FF, 0xFFF5E84A, 0xFFFF5CB8};
    /** Parejas que se potencian: Valor-Amistad, Amor-Sinceridad, Conocimiento-Fiabilidad, Esperanza-Luz. */
    static int partner(int c) { return c ^ 1; }

    static final class U {
        int id, crest; String name, attr; boolean ally, ko;
        String anim; int frame = -1;                 // animacion que impone el ataque (hojas de combate)
        float hx, hy, x, y, lean;
        long hitAt, koAt;
        final RectF box = new RectF();
    }

    static final class Num { float x, y; String s; long t0; boolean big; }

    /** Un ataque: atacante(s) y defensor se lanzan al centro, frenan, el atacante lanza su ataque, impacto y vuelven. */
    static final class Atk { U a, a2, b; int dmg, tier; long start, fire; boolean hit, ownAnim, special, whoosh, strong, charged, ranged; String san; }

    private static final long DASH = 340, HOLD = 300, BACK = 320, CHARGE = 420;
    private static final int TEAM_HP = 180, SP_MAX = 12, SPECIAL_DMG = 36;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint px = new Paint(), smooth = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final float d;
    private final Random rnd = new Random();
    private final U[] al, en;
    private final Bitmap bg, face, faceOn, expSmoke, expFlash;
    private final Bitmap[] crestBmp = new Bitmap[8];
    private final List<Num> nums = new ArrayList<>();
    private Listener listener;

    // reloj del combate: con >> corre al doble
    private long vnow, lastReal;
    private int speed;

    private static final int PLAN = 0, ALLY = 1, FOE = 2, END = 3, SPECIAL = 4;
    private int phase = PLAN, turn = 1, target = 0, sp = 0;
    private final int[] maxHp = {TEAM_HP, TEAM_HP};       // la Sombra de la historia aguanta el triple
    private final int[] hp = {TEAM_HP, TEAM_HP};          // 0 tu equipo, 1 enemigos
    private final float[] hpShown = {TEAM_HP, TEAM_HP};   // la parte blanca que baja despues del golpe
    private boolean won;
    private String banner = ""; private long bannerAt;

    // tablero
    private final int[][] board = new int[3][4];
    private final int[] chain = new int[4];
    private int chainLen = 0;
    private boolean tracing;
    private float fingerX = -1, fingerY = -1;
    private int[] fired;

    // eleccion del especial
    private boolean choosing;
    private int[] choice = new int[0];          // indices de aliados que se ofrecen
    private final boolean[] picked = new boolean[3];
    private final RectF[] rFace = {new RectF(), new RectF(), new RectF()};
    private final RectF rGo = new RectF(), rCancel = new RectF();

    // animacion
    private final List<Atk> queue = new ArrayList<>();
    private int qi;
    private long shakeAt, flashAt;
    private float shakeAmp = 7;

    // geometria
    private float topH, arenaBot, stripTop, cell, boardTop, boardLeft;
    // arena (arL..arR) y zona de la rejilla de fondo; en horizontal la arena va a la izquierda y el tablero a la derecha
    private float arL, arR, gL, gT, gR, gB;
    // en horizontal (estilo Limbus): la arena ocupa toda la pantalla, la barra de arriba va encima y el tablero flota
    // abajo en el centro, pequeño y en sombra; al tocarlo se despliega y al atacar se vuelve a recoger
    private boolean land, boardOpen;
    private float barH, openK;
    private long openLast;
    private final RectF rClose = new RectF(), rSpeed = new RectF(), rAttack = new RectF(), rGauge = new RectF(), rAgain = new RectF(), rExit = new RectF();

    // estadisticas y premios para la pantalla de victoria
    private long battleStart, endReal;
    private int hitsDone, dmgDone, xpGain, coinGain, lvlNow = -1, xpNow, xpNext = 100;
    private boolean fanfareBars;

    /** Nivel y exp actuales del compañero (para la barra de puntos de la victoria). */
    void setProgress(int level, int xp, int next) { lvlNow = level; xpNow = xp; xpNext = Math.max(1, next); }
    int xpGain() { return won ? xpGain : 0; }
    int coinGain() { return won ? coinGain : 0; }

    public TalesView(Context c, int[] allies, int[] enemies, Bitmap bg) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        this.bg = bg;
        vnow = lastReal = SystemClock.uptimeMillis();
        battleStart = vnow;
        speed = Game.prefs(c).getInt("talesSpeed", 1);
        px.setFilterBitmap(false); px.setDither(false); px.setAntiAlias(false);
        t.setTypeface(Theme.font());
        num.setTypeface(Typeface.create("sans-serif-black", Typeface.ITALIC));     // numeros: letra gruesa e inclinada (no pixel)
        num.setTextAlign(Paint.Align.CENTER);
        num.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < 8; i++) crestBmp[i] = load(c, "tales/" + CREST[i] + ".png");
        face = load(c, "tales/cara.png");
        faceOn = load(c, "tales/cara_on.png");
        expSmoke = load(c, "tales/exp_humo.png");
        expFlash = load(c, "tales/exp_fogonazo.png");
        al = new U[Math.max(1, Math.min(3, allies.length))]; en = new U[Math.max(1, Math.min(3, enemies.length))];
        for (int i = 0; i < al.length; i++) al[i] = make(allies[i], true);
        for (int i = 0; i < en.length; i++) en[i] = make(enemies[i], false);
        for (U u : en) if (u.id == SHADOW) { maxHp[1] = TEAM_HP * 3; hp[1] = maxHp[1]; hpShown[1] = maxHp[1]; }
        startTurn();
    }

    void setListener(Listener l) { listener = l; }

    private static Bitmap load(Context c, String path) {
        try (java.io.InputStream in = c.getAssets().open(path)) { return BitmapFactory.decodeStream(in); }
        catch (Exception e) { return null; }
    }

    /**
     * Hoja de combate propia (tales/combate/<nombre>/: sheet.json + una tira PNG por animacion: idle, run, walk, hurt,
     * sword, cannon, shot...). Cada tira tiene n fotogramas de w x h con el centro del cuerpo en ax y los pies abajo.
     */
    static final class Sheet {
        org.json.JSONObject meta; String dir; boolean faceLeft;
        final java.util.HashMap<String, Bitmap> strips = new java.util.HashMap<>();
        org.json.JSONObject a(String n) { return meta.optJSONObject(n); }
        boolean has(String n) { return meta.optJSONObject(n) != null; }
    }
    private static final java.util.HashMap<String, Sheet> sheets = new java.util.HashMap<>();

    private Sheet sheetOf(U u) {
        if (u.id == SHADOW || u.name == null) return null;
        String key = u.name.toLowerCase().replace(" ", "_");
        if (sheets.containsKey(key)) return sheets.get(key);
        Sheet sh = null;
        try (java.io.InputStream in = getContext().getAssets().open("tales/combate/" + key + "/sheet.json")) {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096]; int r;
            while ((r = in.read(buf)) > 0) bo.write(buf, 0, r);
            sh = new Sheet();
            sh.meta = new org.json.JSONObject(bo.toString("UTF-8"));
            sh.dir = "tales/combate/" + key + "/";
            sh.faceLeft = !"right".equals(sh.meta.optString("face"));
        } catch (Exception e) { sh = null; }
        sheets.put(key, sh);
        return sh;
    }

    private Bitmap strip(Sheet sh, String anim) {
        Bitmap b = sh.strips.get(anim);
        if (b == null && !sh.strips.containsKey(anim)) { b = load(getContext(), sh.dir + anim + ".png"); sh.strips.put(anim, b); }
        return b;
    }

    /** Escala de la hoja: el reposo mide lo mismo que los demas Digimon (un poco mas: es un Mega). */
    private float sheetScale(Sheet sh) {
        org.json.JSONObject id = sh.a("idle");
        return (arenaBot - topH) * (land ? 0.24f : 0.25f) / Math.max(1, id != null ? id.optInt("h", 60) : 60);
    }

    /** Un fotograma de la hoja con el centro del cuerpo en (x) y los pies en (y), mirando hacia el rival. */
    private void drawSheet(Canvas c, U u, Sheet sh, String anim, int frame, RectF box) {
        org.json.JSONObject m = sh.a(anim);
        if (m == null) { anim = "idle"; m = sh.a(anim); frame = 0; }
        Bitmap b = m != null ? strip(sh, anim) : null;
        if (b == null) return;
        int n = Math.max(1, m.optInt("n", 1)), w = m.optInt("w"), h = m.optInt("h");
        frame = Math.max(0, Math.min(n - 1, frame));
        float sc = sheetScale(sh), ax = (float) m.optDouble("ax", w / 2.0);
        RectF dst = new RectF(u.x - ax * sc, u.y - h * sc, u.x + (w - ax) * sc, u.y);
        if (box != null) { org.json.JSONObject id = sh.a("idle"); float bw = (id != null ? id.optInt("w", w) : w) * sc * 0.6f; box.set(u.x - bw / 2, u.y - h * sc, u.x + bw / 2, u.y); }
        boolean flip = sh.faceLeft == u.ally;                        // mira hacia el rival
        c.save();
        if (flip) c.scale(-1, 1, u.x, 0);
        c.drawBitmap(b, new android.graphics.Rect(frame * w, 0, (frame + 1) * w, h), dst, px);
        c.restore();
    }

    private int frameAt(Sheet sh, String anim, long ms, boolean loop) {
        org.json.JSONObject m = sh.a(anim);
        if (m == null) return 0;
        int n = Math.max(1, m.optInt("n", 1)), f = (int) (Math.max(0, ms) / Math.max(20, m.optInt("ms", 80)));
        return loop ? f % n : Math.min(n - 1, f);
    }

    private U make(int id, boolean ally) {
        U u = new U();
        u.id = id; u.ally = ally;
        if (id == SHADOW) { u.name = "???"; u.attr = "Virus"; u.crest = 4; return u; }
        Data.Digi g = Data.digi(id);
        u.name = g != null ? g.name : "?";
        u.attr = g != null && g.attr != null ? g.attr : "Free";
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
            if (hsv[2] < 0.25f) continue;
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
        fillBoard();
        chainLen = 0; fired = null;
        say(turn == 1 ? "Une un emblema por columna" : "Tu turno");
    }

    private void fillBoard() {
        float[] w = new float[8];
        for (int k = 0; k < 8; k++) w[k] = 0.5f;
        for (U u : al) { w[u.crest] += 3; w[partner(u.crest)] += 1.2f; }
        float sum = 0; for (float x : w) sum += x;
        for (int r = 0; r < 3; r++) for (int c = 0; c < 4; c++) {
            float x = rnd.nextFloat() * sum; int k = 0;
            while (k < 7 && (x -= w[k]) > 0) k++;
            board[r][c] = k;
        }
    }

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
        int own = 0, syn = 0, run = 0, best = 0;
        for (int i = 0; i < len; i++) {
            int c = crests[i];
            if (c == u.crest) { own++; run++; best = Math.max(best, run); }
            else { run = 0; if (c == partner(u.crest)) syn++; }
        }
        float dm = 5 + 5 * own + 2 * syn;
        if (best >= 4) dm *= 1.8f; else if (best >= 3) dm *= 1.4f;
        if (foe != null) dm *= advMult(u, foe);
        dm *= 3f / al.length;                                    // con menos Digimon en el equipo, cada uno pega mas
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
        int run = 1, best = 1;
        for (int i = 1; i < 4; i++) { run = fired[i] == fired[i - 1] ? run + 1 : 1; best = Math.max(best, run); }
        sp = Math.min(SP_MAX, sp + best);
        tracing = false;
        boardOpen = false;
        phase = ALLY;
        queue.clear(); qi = 0;
        for (U a : al) { Atk k = new Atk(); k.a = a; queue.add(k); }
        Sfx.special(getContext()); Fx.medium(getContext());
        say("¡Al ataque!");
        startAtk(vnow + 250);
    }

    private void prepare(Atk k, long now) {
        U a = k.a;
        Sheet sh = sheetOf(a);
        if (sh != null) {                                    // hoja propia: espada de cerca o cañon (los fuertes) de lejos
            k.ownAnim = true;
            boolean sp = k.special && sh.has("special");             // ataque especial propio (p. ej. Darkness Claw)
            k.ranged = !sp && (k.strong || !sh.has("sword")) && sh.has("cannon");
            k.san = sp ? "special" : k.ranged ? "cannon" : "sword";
            org.json.JSONObject m = sh.a(k.san);
            int ms = m != null ? m.optInt("ms", 60) : 60;
            k.fire = m == null ? 400 : k.ranged ? m.optInt("fire", m.optInt("n", 8) - 4) * ms + 280L : m.optInt("hit", m.optInt("n", 8) / 2) * (long) ms;
            k.charged = false; k.hit = false; k.whoosh = false; k.start = now;
            return;
        }
        k.ranged = false;
        k.ownAnim = Data.facesRight(a.id) && Data.hasAnim(a.id, "attack");
        int tot = 0; for (int v : Data.durations(a.id, "attack")) tot += v;
        // fuerte sin ataque propio del sprite: carga + disparo segun la etapa
        k.fire = k.ownAnim ? Math.max(450, Math.min(1100, tot)) : k.strong ? CHARGE + (k.tier == 2 ? 300 : k.tier == 1 ? 380 : 260) : 300;
        k.charged = false;
        k.hit = false; k.whoosh = false;
        k.start = now;
    }

    private void startAtk(long now) {
        if (qi < queue.size()) {
            Atk k = queue.get(qi);
            if (k.a.ally) {
                k.b = en[target];
                if (!k.special) k.dmg = Math.max(1, Math.round(damage(k.a, fired, 4, k.b) * (0.9f + rnd.nextFloat() * 0.2f)));
            } else {
                k.b = al[rnd.nextInt(al.length)];
                k.dmg = Math.round((6 + rnd.nextInt(10)) * advMult(k.a, k.b) * 3f / en.length);
            }
            k.strong = k.special || (k.a.ally ? k.dmg >= 22 * 3f / al.length : k.dmg >= 13 * 3f / en.length) || k.a.id == SHADOW;
            k.tier = tierOf(k.a);
            if (k.special) k.tier = Math.max(1, k.tier);
            prepare(k, now);
            return;
        }
        if (phase == SPECIAL) {                               // tras el especial se sigue planeando
            if (hp[1] <= 0) { finish(true); return; }
            phase = PLAN;
            return;
        }
        if (phase == ALLY) {
            if (hp[1] <= 0) { finish(true); return; }
            phase = FOE;
            queue.clear(); qi = 0;
            for (U e : en) { Atk k = new Atk(); k.a = e; queue.add(k); }
            say("Turno enemigo");
            startAtk(now + 600);
        } else if (phase == FOE) {
            if (hp[0] <= 0) { finish(false); return; }
            turn++;
            startTurn();
        }
    }

    /** Golpe fuerte segun la etapa: 0 disparo cargado (primeras etapas), 1 onda de energia (Perfecto), 2 rayo (las ultimas). */
    private static int tierOf(U u) {
        if (u.id == SHADOW) return 1;
        Data.Digi g = Data.digi(u.id);
        int st = g != null ? g.stage : 3;
        return st <= 3 ? 0 : st == 4 ? 1 : 2;
    }

    private void finish(boolean win) {
        phase = END; won = win;
        endReal = SystemClock.uptimeMillis(); fanfareBars = false;
        boolean shadow = false; for (U u : en) if (u.id == SHADOW) shadow = true;
        xpGain = Math.min(400, 30 + dmgDone / 6 + en.length * 10 + (shadow ? 120 : 0));
        coinGain = 12 + en.length * 6 + (shadow ? 40 : 0) + Math.max(0, 6 - turn) * 2;
        for (U u : win ? en : al) { u.ko = true; u.koAt = vnow; }
        Sfx.fanfare(getContext()); Fx.large(getContext());
    }

    // ------------------------------------------------------------------ especial
    private void openSpecial() {
        if (sp < SP_MAX || phase != PLAN) return;
        // si hay una pareja con sinergia se ofrecen esos dos en grande; si no, los tres
        int a = -1, b = -1;
        for (int i = 0; i < al.length && a < 0; i++) for (int j = i + 1; j < al.length; j++) if (al[j].crest == partner(al[i].crest)) { a = i; b = j; break; }
        if (a >= 0) choice = new int[]{a, b};
        else { choice = new int[al.length]; for (int i = 0; i < al.length; i++) choice[i] = i; }
        if (al.length == 1) picked[0] = true;
        for (int i = 1; i < 3; i++) picked[i] = false;
        if (al.length > 1) picked[0] = false;
        choosing = true;
        tracing = false;
        Sfx.ok(getContext());
    }

    /** Uno solo hace su especial, o los dos de la pareja a la vez: el daño es el mismo. */
    private void doSpecial() {
        List<Integer> who = new ArrayList<>();
        for (int i : choice) if (picked[i]) who.add(i);
        if (who.isEmpty()) return;
        choosing = false;
        sp = 0;
        phase = SPECIAL;
        queue.clear(); qi = 0;
        Atk k = new Atk(); k.special = true;
        k.a = al[who.get(0)]; k.a2 = who.size() > 1 ? al[who.get(1)] : null;
        k.dmg = Math.round(SPECIAL_DMG * advMult(k.a, en[target]));
        queue.add(k);
        Sfx.special(getContext()); Fx.large(getContext());
        say(k.a2 != null ? "¡Ataque conjunto!" : "¡Ataque especial de " + k.a.name + "!");
        startAtk(vnow + 350);
    }

    private void say(String s) { banner = s; bannerAt = vnow; }

    // ------------------------------------------------------------------ geometria
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        topH = 84 * d;
        float gaugeW = 34 * d;
        land = w > h;
        barH = topH;
        if (land) {                                        // arena a pantalla completa; tablero flotando abajo en el centro
            topH = 0; barH = 50 * d;
            arL = 0; arR = w; arenaBot = h;
            cell = Math.min(h * 0.105f, w * 0.34f / 5.45f);
            float boardW = cell * 4 + cell * 1.2f, total = cell * 1.25f + boardW;   // boton de especial redondo a la izquierda
            boardLeft = (w - total) / 2 + cell * 1.25f;
            boardTop = h - 4 * d - cell * 3.24f;
            rGauge.set(boardLeft - gaugeW - 4 * d, boardTop - cell * 0.05f, boardLeft - gaugeW + 12 * d, boardTop + cell * 3.2f);
            stripTop = boardTop - 20 * d;
            gL = gT = gR = gB = 0;
        } else {
            arL = 0; arR = w; arenaBot = h * 0.47f;
            stripTop = arenaBot + 6 * d;
            float stripBot = stripTop + 46 * d;
            float bh = h - stripBot - 14 * d;
            cell = Math.min((w - gaugeW - 28 * d) / 5.45f, bh / 3.25f);
            float boardW = cell * 4 * 1.08f + cell * 1.35f;
            boardLeft = gaugeW + 6 * d + (w - gaugeW - 6 * d - boardW) / 2;
            boardTop = stripBot + 6 * d + (bh - cell * 3 * 1.08f) / 2;
            rGauge.set(12 * d, boardTop - cell * 0.05f, 12 * d + 16 * d, boardTop + cell * 3.2f);
            gL = 0; gT = arenaBot; gR = w; gB = h;
        }
        float ax = boardLeft + cell * 4 * 1.08f + cell * 0.32f, s = cell * 1.02f, ay = boardTop + cell * 1.62f;
        rAttack.set(ax, ay - s / 2, ax + s, ay + s / 2);
        float ah = arenaBot - topH, aw = arR - arL;
        for (int side = 0; side < 2; side++) {
            U[] us = side == 0 ? al : en;
            float[] ys = us.length == 3 ? new float[]{0.42f, 0.67f, 0.92f} : us.length == 2 ? new float[]{0.56f, 0.90f} : new float[]{0.80f};
            float[] xs = us.length == 3 ? new float[]{0.27f, 0.13f, 0.27f} : us.length == 2 ? new float[]{0.25f, 0.15f} : new float[]{0.22f};
            if (land) {                                    // mas abajo (la barra va encima) y a los lados (el tablero va en medio)
                ys = us.length == 3 ? new float[]{0.56f, 0.69f, 0.82f} : us.length == 2 ? new float[]{0.64f, 0.80f} : new float[]{0.75f};
                xs = us.length == 3 ? new float[]{0.24f, 0.11f, 0.24f} : us.length == 2 ? new float[]{0.22f, 0.12f} : new float[]{0.20f};
            }
            for (int i = 0; i < us.length; i++) {
                us[i].hx = us[i].x = side == 0 ? arL + aw * xs[i] : arR - aw * xs[i];
                us[i].hy = us[i].y = topH + ah * ys[i];
            }
        }
    }

    private float colX(int c) { return boardLeft + c * cell * (land ? 1.0f : 1.08f) + cell / 2; }
    private float rowY(int r) {
        float o = boardTop + r * cell * (land ? 1.0f : 1.08f) + cell / 2 + (land ? cell * 0.12f : 0);
        if (!land) return o;
        float cl = boardTop + cell * 3.24f - cell * 0.55f - (2 - r) * cell * 0.24f;     // recogido: las 3 filas casi en una linea
        return cl + (o - cl) * openK;
    }

    // ------------------------------------------------------------------ dibujo
    @Override protected void onDraw(Canvas c) {
        long real = SystemClock.uptimeMillis();
        vnow += Math.min(100, real - lastReal) * speed;
        lastReal = real;
        long now = vnow;
        int W = getWidth(), H = getHeight();
        if (phase == ALLY || phase == FOE || phase == SPECIAL) stepAtk(now);
        for (int s = 0; s < 2; s++) if (hpShown[s] > hp[s]) hpShown[s] = Math.max(hp[s], hpShown[s] - maxHp[s] * 0.012f * speed);
        c.drawColor(0xFF020814);
        if (!land) drawGrid(c, W, H, now);
        // arena con temblor al impactar
        c.save();
        long se = now - shakeAt;
        if (se < 260 && !Fx.reduceShake(getContext())) {
            float k = (1 - se / 260f), a = shakeAmp * d * k * k;
            c.translate((rnd.nextFloat() - 0.5f) * 2 * a, (rnd.nextFloat() - 0.5f) * 2 * a);
        }
        c.clipRect(arL, topH, arR, arenaBot);
        Atk cur = (phase == ALLY || phase == FOE || phase == SPECIAL) && qi < queue.size() ? queue.get(qi) : null;
        if (cur != null && cur.b == null) cur = null;
        // camara: se acerca al choque mientras pelean y se aleja al acabar (suave)
        updateCamera(cur, now, W);
        c.save();
        float cz = camShow;
        float vw = (arR - arL) / cz, vh = (arenaBot - topH) / cz;
        float vl = Math.max(arL, Math.min(arR - vw, camX - vw / 2)), vt = Math.max(topH, Math.min(arenaBot - vh, camY - vh / 2));
        c.translate(arL, topH);                            // el punto (vl, vt) del mundo va a (arL, topH) de la pantalla
        c.scale(cz, cz);
        c.translate(-vl, -vt);
        if (bg != null) {
            float sc = Math.max((arR - arL) / (float) bg.getWidth(), (arenaBot - topH) / bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc, mx = (arL + arR) / 2;
            c.drawBitmap(bg, null, new RectF(mx - bw / 2, arenaBot - bh, mx + bw / 2, arenaBot), px);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(0x66000000); c.drawRect(arL, topH, arR, arenaBot, p);
        for (U[] us : new U[][]{al, en}) for (int i = 0; i < us.length; i++) { U u = us[i]; if (cur == null || (u != cur.a && u != cur.a2 && u != cur.b)) drawUnit(c, u, i, now, null); }
        if (cur != null) {
            drawUnit(c, cur.b, 0, now, null);
            drawActor(c, cur, cur.a, now);
            if (cur.a2 != null) drawActor(c, cur, cur.a2, now);
            drawShot(c, cur, cur.a, now);
            if (cur.a2 != null) drawShot(c, cur, cur.a2, now);
            drawImpact(c, cur, now);
        }
        if (now - flashAt < 90 && now >= flashAt) {
            p.setStyle(Paint.Style.FILL); p.setColor(Fx.reduceFlash(getContext()) ? 0x33FF8A3A : 0x66FFFFFF);
            c.drawRect(arL, topH, arR, arenaBot, p);
        }
        drawNums(c, now);
        c.restore();                                       // fin de la camara: el letrero no se amplia
        drawBanner(c, W, now);
        c.restore();
        drawTop(c, W, now);
        if (!land) {
            drawStrip(c, 0, arR, stripTop, 255);
            drawGauge(c, now);
            drawBoard(c, now);
        } else drawFloatingBoard(c, real, now);
        if (choosing) drawChoice(c, W, H, now);
        if (phase == END) drawEnd(c, W, H);
        postInvalidateOnAnimation();
    }

    // camara de la arena
    private float camZ = 1, camX = -1, camY = -1, camShow = 1;
    private long camLast;

    /** Objetivo: durante un ataque, acercarse (x1,45; x1,6 en especiales) al punto medio entre los que chocan; si no, plano general. */
    private void updateCamera(Atk cur, long now, int W) {
        float ah = arenaBot - topH;
        float tz = 1, tx = (arL + arR) / 2f, ty = topH + ah / 2;
        float punch = 0;
        if (cur != null && now >= cur.start) {
            long end = cur.start + DASH + cur.fire + HOLD;           // hasta que empiezan a volver
            if (now < end) {
                tz = cur.special ? 2.0f : cur.strong ? 1.85f : 1.7f;
                if (land) tz = 1 + (tz - 1) * 0.6f;                 // en horizontal la camara se queda mas lejos
                tx = (cur.a.x + cur.b.x) / 2;
                ty = Math.min(cur.a.y, cur.b.y) - ah * 0.13f;
                long he = now - cur.b.hitAt;                         // empujon de zoom en el impacto
                if (cur.hit && he >= 0 && he < 260) punch = 0.22f * (1 - he / 260f);
            }
        }
        if (camX < 0) { camX = tx; camY = ty; camLast = now; }
        float dt = Math.min(0.1f, Math.max(0, (now - camLast) / 1000f));
        camLast = now;
        float k = 1 - (float) Math.exp(-dt * (tz > camZ ? 10f : 7f));   // se acerca a cada choque y se aleja al volver
        camZ += (tz - camZ) * k; camX += (tx - camX) * k; camY += (ty - camY) * k;
        camShow = camZ + punch;
    }

    /** Rejilla de neon rosa en perspectiva que avanza despacio hacia el fondo (oscurecida para que se vea lo de delante). */
    private void drawGrid(Canvas c, int W, int H, long now) {
        float hz = gT - 30 * d, bottom = gB + 20 * d, vx = (gL + gR) / 2f;
        c.save();
        c.clipRect(gL, gT, gR, gB);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT);
        float[] wd = {6f, 2.6f, 1.1f};
        int[] ga = {0x14, 0x26, 0x50};
        for (int layer = 0; layer < 3; layer++) {
            p.setStrokeWidth(wd[layer] * d);
            // lineas hacia el punto de fuga
            for (int i = -7; i <= 7; i++) {
                float xb = vx + i * (gR - gL) * 0.22f, xt = vx + i * (gR - gL) * 0.22f * 0.08f;
                p.setColor((ga[layer] << 24) | 0xFF6AE8);
                c.drawLine(xb, bottom, xt, hz, p);
            }
            // lineas horizontales que se alejan
            float phase = (now % 5200) / 5200f;
            for (int i = 0; i < 14; i++) {
                float z = i + phase;                             // al pasar el tiempo z crece -> se alejan hacia el fondo
                if (z <= 0.05f) continue;
                float y = hz + (bottom - hz) * (1.2f / (z + 0.2f));
                if (y > bottom || y < hz) continue;
                float fade = Math.min(1, (y - hz) / (bottom - hz) * 3.5f);
                p.setColor(((int) (ga[layer] * fade) << 24) | 0xFF6AE8);
                c.drawLine(gL, y, gR, y, p);
            }
        }
        c.restore();
    }

    private void drawTop(Canvas c, int W, long now) {
        if (land) {                                                  // encima de la arena: degradado oscuro, sin caja
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, barH + 18 * d, 0xE0050A16, 0x00050A16, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, W, barH + 18 * d, p);
            p.setShader(null);
        } else {
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF070D1C); c.drawRect(0, 0, W, topH, p);
            p.setColor(0xFFFF8A1E); c.drawRect(0, topH - 2 * d, W, topH, p);
        }
        t.setTextAlign(Paint.Align.LEFT); t.setTextSize(16 * d); t.setStyle(Paint.Style.FILL); t.setColor(Theme.TEXT);
        c.drawText("TALES", 14 * d, 27 * d, t);
        t.setTextSize(12 * d); t.setColor(Theme.TEXT2);
        c.drawText("Turno " + turn, 80 * d, 27 * d, t);
        // cerrar y >> (velocidad)
        float s = 28 * d;
        rClose.set(W - s - 10 * d, 6 * d, W - 10 * d, 6 * d + s);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(Theme.TEXT);
        c.drawLine(rClose.left + 8 * d, rClose.top + 8 * d, rClose.right - 8 * d, rClose.bottom - 8 * d, p);
        c.drawLine(rClose.right - 8 * d, rClose.top + 8 * d, rClose.left + 8 * d, rClose.bottom - 8 * d, p);
        rSpeed.set(rClose.left - 56 * d, 7 * d, rClose.left - 10 * d, 7 * d + 26 * d);
        boolean fast = speed > 1;
        p.setStyle(Paint.Style.FILL); p.setColor(fast ? 0xFFFF8A1E : 0xFF1C2638);
        c.drawRoundRect(rSpeed, 13 * d, 13 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(fast ? 0xFFFFD2A0 : 0xFF3A4A68);
        c.drawRoundRect(rSpeed, 13 * d, 13 * d, p);
        // dos triangulos ">>"
        p.setStyle(Paint.Style.FILL); p.setColor(fast ? 0xFF1A0E02 : 0xFFB8C4DC);
        float cy = rSpeed.centerY(), cx = rSpeed.centerX(), th = 6 * d;
        for (int k = 0; k < 2; k++) {
            float x0 = cx - 8 * d + k * 8 * d;
            Path tri = new Path(); tri.moveTo(x0, cy - th); tri.lineTo(x0 + 8 * d, cy); tri.lineTo(x0, cy + th); tri.close();
            c.drawPath(tri, p);
        }
        // barras de vida de cada equipo (compartida por los 3), gruesas y brillantes
        // barras de vida con retrato (el Digimon que va delante de cada equipo)
        float u = Math.max(1, Math.round(1.5f * d)), by = land ? 34 * d : 38 * d;
        float bw = land ? W * 0.34f : (W - 28 * d - 10 * d) / 2;
        teamHp(c, 14 * d, by, bw, u, 0, false, now);
        teamHp(c, W - 14 * d - bw, by, bw, u, 1, true, now);
    }

    private void teamHp(Canvas c, float x, float y, float w, float u, int side, boolean right, long now) {
        U[] us = side == 0 ? al : en;
        U lead = us.length > 0 ? us[0] : null;
        String name = lead == null ? "" : lead.name + (us.length > 1 ? " +" + (us.length - 1) : "");
        float mx = Math.max(1, maxHp[side]);
        HpBar.draw(c, getContext(), t, x, y, w, u, lead == null ? -1 : lead.id, name, Math.max(0, hp[side]), (int) mx,
                Math.max(0, hp[side]) / mx, hpShown[side] / mx, side == 0 ? sp / (float) SP_MAX : -1, right, now);
    }

    /** Barra de vida pixel art: borde negro con esquinas en escalon, relleno en saltos de un pixel y la parte blanca del golpe. */
    private void pixelHp(Canvas c, float x, float y, float w, float h, int side, int col, String label, boolean right, long now) {
        float u = Math.max(1, Math.round(1.5f * d));
        x = Math.round(x / u) * u; y = Math.round(y / u) * u; w = Math.round(w / u) * u; h = Math.round(h / u) * u;
        float f = Math.max(0, hp[side]) / (float) maxHp[side], fs = hpShown[side] / maxHp[side];
        boolean low = f < 0.3f && (now / 250) % 2 == 0;
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        p.setColor(0x99000000); c.drawRect(x + u, y + u, x + w + u, y + h + u, p);          // sombra
        p.setColor(0xFF000000);                                                            // borde con esquinas recortadas
        c.drawRect(x + u, y, x + w - u, y + h, p); c.drawRect(x, y + u, x + w, y + h - u, p);
        p.setColor(0xFF1A2030); c.drawRect(x + u, y + u, x + w - u, y + h - u, p);
        float iw = w - 2 * u, ih = h - 2 * u, il = x + u, it = y + u;
        float ws = Math.round(iw * Math.min(1, fs) / u) * u, wf = Math.round(iw * f / u) * u;
        p.setColor(0xFFF2F2F2);
        if (right) c.drawRect(il + iw - ws, it, il + iw, it + ih, p); else c.drawRect(il, it, il + ws, it + ih, p);
        int fc = low ? Theme.light(col, 0.35f) : col;
        float l0 = right ? il + iw - wf : il, r0 = right ? il + iw : il + wf;
        if (wf > 0) {
            p.setColor(fc); c.drawRect(l0, it, r0, it + ih, p);
            p.setColor(Theme.light(fc, 0.5f)); c.drawRect(l0, it, r0, it + u, p);                // brillo arriba
            p.setColor(Theme.shade(fc, 0.35f)); c.drawRect(l0, it + ih - u, r0, it + ih, p);     // sombra abajo
            p.setColor(0x33000000);                                                            // muescas cada 10 %
            for (int i = 1; i < 10; i++) { float sx = Math.round((il + iw * i / 10f) / u) * u; if (sx > l0 && sx < r0) c.drawRect(sx, it + u, sx + u, it + ih - u, p); }
        }
        t.setTextSize(8.5f * d); t.setStyle(Paint.Style.FILL); t.setColor(0xFFB8C4DC);
        t.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
        c.drawText(label, right ? x + w : x, y - 3 * d, t);
        t.setTextAlign(right ? Paint.Align.LEFT : Paint.Align.RIGHT); t.setColor(0xFFFFFFFF);
        c.drawText(Math.max(0, hp[side]) + "/" + maxHp[side], right ? x : x + w, y - 3 * d, t);
    }

    private void teamBar(Canvas c, float x, float y, float w, float h, int side, int col, String label, boolean right, long now) {
        RectF r = new RectF(x, y, x + w, y + h);
        float f = Math.max(0, hp[side]) / (float) maxHp[side], fs = hpShown[side] / maxHp[side];
        boolean low = f < 0.3f;
        float pulse = low ? 0.5f + 0.5f * (float) Math.sin(now / 160.0) : 0.6f;
        // brillo alrededor
        for (int g = 3; g >= 1; g--) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(g * 3.5f * d);
            p.setColor(((int) ((18 + 30 * pulse) / g) << 24) | (col & 0xFFFFFF));
            c.drawRoundRect(r, h / 2, h / 2, p);
        }
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF05080F); c.drawRoundRect(r, h / 2, h / 2, p);
        c.save();
        c.clipRect(r);
        Path clip = new Path(); clip.addRoundRect(r, h / 2, h / 2, Path.Direction.CW); c.clipPath(clip);
        // parte blanca que baja tras el golpe
        float ws = w * fs, wf = w * f;
        p.setColor(0xCCFFFFFF);
        if (right) c.drawRect(x + w - ws, y, x + w, y + h, p); else c.drawRect(x, y, x + ws, y + h, p);
        p.setColor(col);
        if (right) c.drawRect(x + w - wf, y, x + w, y + h, p); else c.drawRect(x, y, x + wf, y + h, p);
        // reflejo arriba
        p.setColor(0x55FFFFFF);
        if (right) c.drawRect(x + w - wf, y + h * 0.15f, x + w, y + h * 0.38f, p); else c.drawRect(x, y + h * 0.15f, x + wf, y + h * 0.38f, p);
        c.restore();
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(Theme.light(col, 0.5f));
        c.drawRoundRect(r, h / 2, h / 2, p);
        t.setTextSize(10 * d); t.setStyle(Paint.Style.FILL); t.setColor(0xFFB8C4DC);
        t.setTextAlign(right ? Paint.Align.RIGHT : Paint.Align.LEFT);
        c.drawText(label, right ? x + w : x, y + h + 13 * d, t);
        num.setTextSize(11 * d); num.setStyle(Paint.Style.FILL); num.setColor(0xFFFFFFFF);
        num.setTextAlign(right ? Paint.Align.LEFT : Paint.Align.RIGHT);
        c.drawText(Math.max(0, hp[side]) + "/" + maxHp[side], right ? x : x + w, y + h + 13 * d, num);
        num.setTextAlign(Paint.Align.CENTER);
    }

    /** El atacante: idle mientras corre y su animacion de ataque (una vez) al lanzar. */
    private void drawActor(Canvas c, Atk k, U a, long now) {
        Sheet sh = sheetOf(a);
        if (sh != null) {
            long e = now - k.start;
            String atk = k.san != null ? k.san : k.ranged ? "cannon" : "sword";
            if (e < DASH) { a.anim = sh.has("run") ? "run" : "walk"; a.frame = frameAt(sh, a.anim, e, true); }
            else if (e < DASH + k.fire + HOLD) {
                a.anim = atk;
                long t = e - DASH;
                org.json.JSONObject m = sh.a(atk);
                if (k.ranged && m != null) {                   // el cañon se para en el disparo mientras vuela la bola
                    int fire = m.optInt("fire", 0), ms = m.optInt("ms", 60);
                    long tf = fire * (long) ms;
                    a.frame = t < tf ? (int) (t / ms) : t < k.fire ? fire + (int) ((t - tf) / ms) % 2 : fire + 2 + (int) ((t - k.fire) / ms);
                } else a.frame = frameAt(sh, atk, t, false);
            } else { a.anim = sh.has("walk") ? "walk" : "idle"; a.frame = frameAt(sh, a.anim, e, true); }
            drawUnit(c, a, 0, now, null);
            a.anim = null; a.frame = -1;
            return;
        }
        long e = now - k.start - DASH;
        Bitmap b = null;
        if (e >= 0 && Data.hasAnim(a.id, "attack")) {
            boolean own = Data.facesRight(a.id);
            if (own) { int tot = 0; for (int v : Data.durations(a.id, "attack")) tot += v; b = Data.frameOnce(getContext(), a.id, "attack", Math.min(e, k.fire) * Math.max(1, tot) / k.fire); }
            else if (e < k.fire + 150) b = Data.frame(getContext(), a.id, "attack", e);
        }
        drawUnit(c, a, 0, now, b);
    }

    /** Su icono de ataque de siempre (el de los combates normales) cruzando hasta el rival. */
    private void drawShot(Canvas c, Atk k, U a, long now) {
        Sheet sh = sheetOf(a);
        if (sh != null) {                                  // la bola del cañon vuela de la boca al rival
            if (!k.ranged) return;
            org.json.JSONObject m = sh.a("cannon"), so = sh.a("shot");
            Bitmap sb = so != null ? strip(sh, "shot") : null;
            if (m == null || sb == null) return;
            long t0 = DASH + m.optInt("fire", 0) * (long) m.optInt("ms", 60), e = now - k.start;
            if (e < t0 || e >= DASH + k.fire) return;
            float f = (e - t0) / (float) (DASH + k.fire - t0);
            float sc = sheetScale(sh), side = a.ally ? 1 : -1;
            org.json.JSONArray mz = m.optJSONArray("muzzle");
            float mx = mz != null ? (float) -mz.optDouble(0, -30) : 30, my = mz != null ? (float) mz.optDouble(1, 40) : 40;
            float x0 = a.x + side * mx * sc, y0 = a.y - my * sc, x1 = k.b.x, y1 = k.b.y - (arenaBot - topH) * 0.10f;
            float x = x0 + (x1 - x0) * f, y = y0 + (y1 - y0) * f;
            int n = so.optInt("n", 1), w = so.optInt("w"), h = so.optInt("h"), fr = (int) (e / Math.max(20, so.optInt("ms", 60))) % n;
            float s2 = sc * (k.special ? 1.7f : 1.3f);
            c.drawBitmap(sb, new android.graphics.Rect(fr * w, 0, (fr + 1) * w, h), new RectF(x - w * s2 / 2, y - h * s2 / 2, x + w * s2 / 2, y + h * s2 / 2), px);
            return;
        }
        if (Data.facesRight(a.id) && Data.hasAnim(a.id, "attack")) return;      // su sprite ya trae el ataque (p. ej. Fuerza de Gea)
        if (k.strong) { drawStrong(c, k, a, now); return; }
        long e = now - k.start - DASH - 60;
        if (e < 0 || e >= k.fire - 60) return;
        float f = e / (float) (k.fire - 60), ease = f * f;
        float fromX = a.x + (a.ally ? 16 : -16) * d, toX = k.b.x;
        float y = a.y - (arenaBot - topH) * 0.09f;
        drawAttackIcon(c, a.id, fromX + (toX - fromX) * ease, y, (k.special ? 4.2f : 3.2f) * d, !a.ally);
    }

    // ------------------------------------------------------------------ golpes fuertes (con los colores del Digimon)
    private void drawStrong(Canvas c, Atk k, U a, long now) {
        long e = now - k.start - DASH;
        if (e < 0) return;
        if (a.id == SHADOW) { drawShadowAtk(c, k, a, now, e); return; }
        float side = a.ally ? 1 : -1, ah = arenaBot - topH;
        float ox = a.x + side * 18 * d, oy = a.y - ah * 0.09f, tx = k.b.x, ty = oy;
        int col = CREST_COLOR[a.crest];
        long flight = k.fire - CHARGE;
        if (e < CHARGE) { drawCharge(c, ox, oy, col, e / (float) CHARGE, k.tier, now); return; }
        float f = Math.min(1, (e - CHARGE) / (float) flight);
        float fade = e < k.fire ? 1 : Math.max(0, 1 - (e - k.fire) / 240f);            // la onda y el rayo se desvanecen tras el impacto
        if (fade <= 0) return;
        if (k.tier == 0) { if (e < k.fire) drawBuster(c, ox + (tx - ox) * f, oy, side, col, now); }
        else if (k.tier == 1) drawWave(c, ox, oy, ox + (tx - ox) * f, side, col, fade, now);
        else drawBeam(c, ox, oy, tx, side, f, fade, col, now);
    }

    // ------------------------------------------------------------------ ataques de la Sombra (sprites de warmintheworks)
    private final Paint fxP = new Paint();
    private Bitmap fx(String n) { return load(getContext(), "tales/efectos/" + n + ".png"); }

    private void fxDraw(Canvas c, Bitmap b, float cx, float cy, float size, int tint, int alpha) {
        if (b == null) return;
        fxP.setFilterBitmap(false); fxP.setAlpha(alpha);
        fxP.setColorFilter(tint != 0 ? new android.graphics.PorterDuffColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_ATOP) : null);
        float w = size, h = size * b.getHeight() / b.getWidth();
        c.drawBitmap(b, null, new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), fxP);
        fxP.setColorFilter(null); fxP.setAlpha(255);
    }

    /**
     * La Sombra: carga una bola oscura entre chispas moradas y la lanza; en el impacto se abren anillos morados.
     * En sus golpes mas fuertes (y en el especial) aparecen antes unos ojos y una boca amarillos enormes sobre la
     * arena y cae un rayo morado sobre el objetivo.
     */
    private void drawShadowAtk(Canvas c, Atk k, U a, long now, long e) {
        float ah = arenaBot - topH, side = a.ally ? 1 : -1;
        float ox = a.x + side * ah * 0.06f, oy = a.y - ah * 0.15f, tx = k.b.x, ty = k.b.y - ah * 0.10f;
        boolean big = k.special || k.dmg % 3 == 0;
        long flight = k.fire - CHARGE;
        if (big && e < k.fire + 200) {                              // "mal de ojo": ojos y boca sobre la arena
            float fa = Math.min(1, e / 200f) * (e > k.fire ? Math.max(0, 1 - (e - k.fire) / 200f) : 1);
            float flick = (now / 70) % 5 == 0 ? 0.6f : 1;
            float cx = (arL + arR) / 2f, cy = topH + ah * 0.38f, eye = ah * 0.20f;
            int al = (int) (230 * fa * flick);
            p.setStyle(Paint.Style.FILL); p.setColor(((int) (120 * fa) << 24)); c.drawRect(arL, topH, arR, arenaBot, p);
            fxDraw(c, fx("sombra_ojo_i"), cx - eye * 0.62f, cy, eye, 0, al);
            fxDraw(c, fx("sombra_ojo_d"), cx + eye * 0.62f, cy, eye, 0, al);
            fxDraw(c, fx("sombra_boca"), cx, cy + eye * 0.75f, eye * 2.4f, 0, al);
        }
        if (e < CHARGE) {                                             // carga: bola oscura que crece con chispas moradas
            float t = e / (float) CHARGE;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(ox, oy, ah * 0.09f * t + 1, 0xAA9B3BFF, 0x009B3BFF, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(ox, oy, ah * 0.09f * t + 1, p); p.setShader(null);
            fxDraw(c, fx("sombra_bola"), ox, oy, ah * (0.03f + 0.07f * t), 0xFF240838, 255);
            Random rr = new Random(now / 50);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(0xFFD9A0FF);
            for (int i = 0; i < 4; i++) { double an = rr.nextDouble() * Math.PI * 2; float r1 = ah * 0.12f * (1 - t) + ah * 0.04f;
                c.drawLine(ox + (float) Math.cos(an) * r1, oy + (float) Math.sin(an) * r1, ox, oy, p); }
            p.setStyle(Paint.Style.FILL);
            return;
        }
        if (e < k.fire) {                                             // la bola vuela (con estela de bolas fantasma)
            float f = (e - CHARGE) / (float) Math.max(1, flight);
            float bx = ox + (tx - ox) * f, by = oy + (ty - oy) * f - (float) Math.sin(f * Math.PI) * ah * 0.06f;
            for (int g = 3; g >= 1; g--) {
                float fg = Math.max(0, f - g * 0.07f);
                float gx = ox + (tx - ox) * fg, gy = oy + (ty - oy) * fg - (float) Math.sin(fg * Math.PI) * ah * 0.06f;
                fxDraw(c, fx("sombra_bola"), gx, gy, ah * 0.10f, 0xFF7A2BC0, 90 / g);
            }
            p.setShader(new android.graphics.RadialGradient(bx, by, ah * 0.11f, 0xCC9B3BFF, 0x009B3BFF, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(bx, by, ah * 0.11f, p); p.setShader(null);
            c.save(); c.rotate(now * 0.6f, bx, by);
            fxDraw(c, fx("sombra_bola"), bx, by, ah * 0.11f, 0xFF1A0428, 255);
            c.restore();
            return;
        }
        long ie = e - k.fire;                                         // impacto: anillos morados y, si es fuerte, el rayo
        if (ie > 420) return;
        int ring = (int) Math.min(2, ie / 110);
        float rs = ah * (0.12f + 0.25f * ie / 420f);
        fxDraw(c, fx("sombra_anillo_" + ring), tx, ty, rs, 0xFFC27BFF, (int) (255 * Math.max(0, 1 - ie / 420f)));
        fxDraw(c, fx("sombra_anillo_" + Math.min(2, ring + 1)), tx, ty, rs * 1.5f, 0xFF7A2BC0, (int) (160 * Math.max(0, 1 - ie / 420f)));
        if (big && ie < 260) {
            Bitmap bolt = fx("sombra_rayo");
            if (bolt != null) {
                float bh = ah * 0.55f, bw = bh * bolt.getWidth() / bolt.getHeight();
                fxP.setAlpha((int) (255 * Math.max(0, 1 - ie / 260f)));
                c.drawBitmap(bolt, null, new RectF(tx - bw / 2, ty - bh * 0.8f, tx + bw / 2, ty + bh * 0.2f), fxP);
                fxP.setAlpha(255);
            }
        }
    }

    /** Bola de luz que crece con rayos (y arcos en las etapas altas) mientras carga. */
    private void drawCharge(Canvas c, float x, float y, int col, float t, int tier, long now) {
        float r = (4 + (8 + tier * 6) * t) * d;
        // particulas que se juntan
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4 + now / 300.0;
            float dist = r + (1 - t) * 34 * d;
            p.setColor(((int) (200 * t) << 24) | (Theme.light(col, 0.5f) & 0xFFFFFF));
            c.drawCircle(x + (float) Math.cos(ang) * dist, y + (float) Math.sin(ang) * dist, 2 * d, p);
        }
        // rayos que salen de la bola
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        Random rr = new Random(now / 60);
        int n = 5 + tier * 4;
        for (int i = 0; i < n; i++) {
            double ang = rr.nextDouble() * Math.PI * 2;
            float L = r * (1.6f + rr.nextFloat() * (1.5f + tier));
            p.setStrokeWidth((1 + rr.nextFloat() * 1.5f) * d);
            p.setColor(((int) (120 + 135 * t) << 24) | (Theme.light(col, 0.4f) & 0xFFFFFF));
            c.drawLine(x + (float) Math.cos(ang) * r, y + (float) Math.sin(ang) * r, x + (float) Math.cos(ang) * L, y + (float) Math.sin(ang) * L, p);
        }
        if (tier >= 1) arcs(c, x, y, r * 1.7f, col, now, t);
        orb(c, x, y, r, col, 1);
    }

    /** Arcos que giran alrededor (como los de la onda de energia), en un tono complementario. */
    private void arcs(Canvas c, float x, float y, float r, int col, long now, float alpha) {
        int comp = Theme.mix(Theme.light(col, 0.3f), 0xFFFFF04A, 0.6f);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(3.5f * d);
        p.setColor(((int) (230 * alpha) << 24) | (comp & 0xFFFFFF));
        RectF o = new RectF(x - r, y - r * 0.7f, x + r, y + r * 0.7f);
        float rot = (now / 3f) % 360;
        c.drawArc(o, rot, 110, false, p);
        c.drawArc(o, rot + 180, 110, false, p);
    }

    /** Bola brillante: halo de color, cuerpo y nucleo blanco. */
    private void orb(Canvas c, float x, float y, float r, int col, float alpha) {
        int A = (int) (255 * alpha);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new android.graphics.RadialGradient(x, y, r * 2.2f, new int[]{(col & 0xFFFFFF) | ((A * 150 / 255) << 24), col & 0xFFFFFF},
                null, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r * 2.2f, p);
        p.setShader(new android.graphics.RadialGradient(x, y, r, new int[]{(A << 24) | 0xFFFFFF, (A << 24) | (Theme.light(col, 0.55f) & 0xFFFFFF), (A << 24) | (col & 0xFFFFFF)},
                new float[]{0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    /** Disparo cargado (primeras etapas): cuerpo alargado brillante, medias lunas delante y estela detras. */
    private void drawBuster(Canvas c, float x, float y, float side, int col, long now) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 3; i++) {                                         // estela
            float yy = y + (i - 1) * 6 * d, len = (34 - i * 6) * d;
            p.setStrokeWidth((3 - i * 0.6f) * d);
            p.setColor(((150 - i * 40) << 24) | (Theme.light(col, 0.3f) & 0xFFFFFF));
            c.drawLine(x - side * 12 * d, yy, x - side * (12 * d + len), yy, p);
        }
        p.setStyle(Paint.Style.FILL);
        RectF body = new RectF(x - 22 * d, y - 12 * d, x + 22 * d, y + 12 * d);
        p.setShader(new android.graphics.RadialGradient(x + side * 4 * d, y, 24 * d, new int[]{0xFFFFFFFF, Theme.light(col, 0.45f), (col & 0xFFFFFF) | 0x66000000},
                new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawOval(body, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3 * d);                // medias lunas delante
        for (int i = 0; i < 2; i++) {
            float cx = x + side * (14 + i * 9) * d, rr = (14 - i * 3) * d;
            p.setColor(i == 0 ? 0xFFFFFFFF : col);
            RectF o = new RectF(cx - rr, y - rr * 1.2f, cx + rr, y + rr * 1.2f);
            c.drawArc(o, side > 0 ? -60 : 120, 120, false, p);
        }
    }

    /** Onda de energia (Perfecto): estela gruesa desde las manos hasta una bola grande con rayos y arcos. */
    private void drawWave(Canvas c, float ox, float y, float x, float side, int col, float alpha, long now) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        float[] w = {26, 16, 8};
        int[] cs = {(col & 0xFFFFFF) | ((int) (110 * alpha) << 24), (Theme.light(col, 0.45f) & 0xFFFFFF) | ((int) (210 * alpha) << 24), ((int) (255 * alpha) << 24) | 0xFFFFFF};
        for (int i = 0; i < 3; i++) { p.setStrokeWidth(w[i] * d); p.setColor(cs[i]); c.drawLine(ox, y, x, y, p); }
        Random rr = new Random(now / 50);
        p.setStrokeWidth(1.6f * d);
        for (int i = 0; i < 10; i++) {                                          // rayos alrededor de la bola
            double ang = rr.nextDouble() * Math.PI * 2;
            float L = (26 + rr.nextFloat() * 40) * d;
            p.setColor(((int) (200 * alpha) << 24) | (Theme.light(col, 0.5f) & 0xFFFFFF));
            c.drawLine(x, y, x + (float) Math.cos(ang) * L, y + (float) Math.sin(ang) * L, p);
        }
        arcs(c, x, y, 30 * d, col, now, alpha);
        orb(c, x, y, 20 * d, col, alpha);
    }

    /** Rayo (ultimas etapas): forma de bala que se ensancha hacia el rival, centro blanco, bordes de color y fogonazo en el origen. */
    private void drawBeam(Canvas c, float ox, float y, float tx, float side, float f, float alpha, int col, long now) {
        float reach = Math.min(1, f * 1.5f);
        float front = ox + (tx + side * 26 * d - ox) * reach, L = Math.abs(front - ox);
        float hw = (14 + 12 * Math.min(1, f * 2)) * d * (0.85f + 0.15f * (float) Math.sin(now / 40.0));
        Path b = new Path();
        b.moveTo(ox, y);
        b.quadTo(ox + side * L * 0.25f, y - hw, ox + side * L * 0.55f, y - hw);
        b.lineTo(front, y - hw);
        b.quadTo(front + side * hw * 0.7f, y, front, y + hw);
        b.lineTo(ox + side * L * 0.55f, y + hw);
        b.quadTo(ox + side * L * 0.25f, y + hw, ox, y);
        b.close();
        int A = (int) (255 * alpha);
        p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(10 * d); p.setColor(((A * 70 / 255) << 24) | (col & 0xFFFFFF)); c.drawPath(b, p);
        p.setStrokeWidth(4 * d); p.setColor(((A * 150 / 255) << 24) | (Theme.shade(col, 0.4f) & 0xFFFFFF)); c.drawPath(b, p);
        p.setStyle(Paint.Style.FILL);
        int edge = Theme.shade(col, 0.45f);
        p.setShader(new android.graphics.LinearGradient(0, y - hw, 0, y + hw,
                new int[]{(A << 24) | (edge & 0xFFFFFF), (A << 24) | (col & 0xFFFFFF), (A << 24) | 0xFFFFFF, (A << 24) | (col & 0xFFFFFF), (A << 24) | (edge & 0xFFFFFF)},
                new float[]{0f, 0.28f, 0.5f, 0.72f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawPath(b, p);
        p.setShader(null);
        // fogonazo con puntas en el origen
        Path star = new Path();
        Random rr = new Random(now / 70);
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI / 5;
            float R = (i % 2 == 0 ? 20 + rr.nextFloat() * 10 : 8) * d;
            float sx = ox + (float) Math.cos(ang) * R, sy = y + (float) Math.sin(ang) * R;
            if (i == 0) star.moveTo(sx, sy); else star.lineTo(sx, sy);
        }
        star.close();
        p.setColor((A << 24) | (Theme.light(col, 0.6f) & 0xFFFFFF)); c.drawPath(star, p);
        orb(c, ox, y, 9 * d, col, alpha);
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

    private int hitColor(U u) {
        if (u.ally) return CREST_COLOR[u.crest];
        if (u.id >= 0 && u.id < Data.digiAttack.length && Data.elemColors.length > 0) return Data.elemColors[Data.digiAttack[u.id][1]][1] | 0xFF000000;
        return 0xFFFF8A1E;
    }

    private void drawUnit(Canvas c, U u, int i, long now, Bitmap force) {
        if (u.ko && now - u.koAt > 900) { u.box.setEmpty(); return; }
        if (u.id == SHADOW) {
            float ah = arenaBot - topH, hh = ah * (land ? 0.29f : 0.30f);
            int a = u.ko && now > u.koAt ? (int) (255 * Math.max(0, 1 - (now - u.koAt) / 900f)) : 255;
            c.save();
            if (u.lean != 0) c.rotate(u.lean, u.x, u.y);
            ShadowFx.draw(c, u.x, u.y, hh, now, a, 0, now - u.hitAt < 120 && now >= u.hitAt);
            c.restore();
            u.box.set(u.x - hh * 0.32f, u.y - hh, u.x + hh * 0.32f, u.y);
        } else if (sheetOf(u) != null) {
            Sheet sh = sheetOf(u);
            String anim = u.anim; int fr = u.frame;
            if (anim == null) {
                if (u.ko) { anim = sh.has("down") ? "down" : "hurt"; fr = 99; }
                else if (now - u.hitAt < 420 && now >= u.hitAt) { anim = "hurt"; fr = frameAt(sh, "hurt", now - u.hitAt, false); }
                else { anim = "idle"; fr = frameAt(sh, "idle", now + i * 333L, true); }
            }
            c.save();
            if (u.lean != 0) c.rotate(u.lean, u.x, u.y);
            if (now - u.hitAt < 120 && now >= u.hitAt) px.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_ATOP));
            if (u.ko && now > u.koAt) px.setAlpha((int) (255 * Math.max(0, 1 - (now - u.koAt) / 900f)));
            drawSheet(c, u, sh, anim, fr, u.box);
            px.setColorFilter(null); px.setAlpha(255);
            c.restore();
        } else {
        Bitmap b = force != null ? force : Data.frame(getContext(), u.id, "idle", now + i * 333L);
        if (b == null) b = Data.sprite(getContext(), u.id);
        if (b == null) return;
        float ah = arenaBot - topH;
        Data.Placed pl = Data.place(getContext(), u.id, b, u.x, u.y, ah * 0.19f);
        u.box.set(pl.dst);
        c.save();
        if (u.lean != 0) c.rotate(u.lean, u.x, u.y);
        if (u.ally != Data.facesRight(u.id)) c.scale(-1, 1, u.x, 0);
        if (now - u.hitAt < 120 && now >= u.hitAt) px.setColorFilter(new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_ATOP));
        if (u.ko && now > u.koAt) px.setAlpha((int) (255 * Math.max(0, 1 - (now - u.koAt) / 900f)));
        Data.draw(c, b, pl.dst, px);
        px.setColorFilter(null); px.setAlpha(255);
        c.restore();
        }
        if (u.ko || phase != PLAN) return;
        // emblema a sus pies
        Bitmap cb = crestBmp[u.crest];
        if (cb != null) { float s = 22 * d; c.drawBitmap(cb, null, new RectF(u.hx - s / 2, u.hy + 2 * d, u.hx + s / 2, u.hy + 2 * d + s), smooth); }
        // objetivo marcado
        if (!u.ally && en[target] == u) {
            float ty = (u.box.isEmpty() ? u.hy - 50 * d : u.box.top) - 6 * d - (float) Math.abs(Math.sin(now / 220.0)) * 4 * d;
            Path tri = new Path();
            tri.moveTo(u.hx - 8 * d, ty - 10 * d); tri.lineTo(u.hx + 8 * d, ty - 10 * d); tri.lineTo(u.hx, ty); tri.close();
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFF8A1E); c.drawPath(tri, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(0xFF000000); c.drawPath(tri, p);
        }
    }

    /** Impacto: los sprites de explosion (fogonazo; en los fuertes ademas humo y fuego grandes) y chispas. */
    private void drawImpact(Canvas c, Atk k, long now) {
        long eb = now - k.start - DASH - k.fire;
        if (eb < 0) return;
        float ah = arenaBot - topH, side = k.a.ally ? 1 : -1;
        float cx = k.b.x - side * 6 * d, cy = k.b.y - ah * 0.10f;
        if (k.strong) explosion(c, expSmoke, cx, cy - ah * 0.04f, ah * 0.62f, eb / 900f);
        explosion(c, expFlash, cx, cy, ah * (k.strong ? 0.66f : 0.42f), eb / (k.strong ? 560f : 460f));
        if (eb > 220) return;
        float f = eb / 220f;
        float sx = k.b.x - side * 16 * d;
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 10; i++) {
            double ang = i * Math.PI / 5 + k.start % 7;
            float r0 = (8 + 30 * f) * d, r1 = (18 + 46 * f) * d * (k.strong ? 1.5f : 1);
            p.setStrokeWidth((4 - 3 * f) * d);
            p.setColor(((int) (255 * (1 - f)) << 24) | (i % 2 == 0 ? 0xFFFFFF : 0xFFB13A));
            c.drawLine(sx + (float) Math.cos(ang) * r0, cy + (float) Math.sin(ang) * r0, sx + (float) Math.cos(ang) * r1, cy + (float) Math.sin(ang) * r1, p);
        }
    }

    /** Un fotograma de una tira de 16 (128x128 cada uno) segun el avance t (0..1). */
    private void explosion(Canvas c, Bitmap strip, float cx, float cy, float size, float t) {
        if (strip == null || t < 0 || t >= 1) return;
        int fr = Math.min(15, (int) (t * 16)), fs = strip.getHeight();
        android.graphics.Rect src = new android.graphics.Rect(fr * fs, 0, (fr + 1) * fs, fs);
        c.drawBitmap(strip, src, new RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2), px);
    }

    private void drawNums(Canvas c, long now) {
        num.setTextAlign(Paint.Align.CENTER);
        for (int i = nums.size() - 1; i >= 0; i--) {
            Num n = nums.get(i);
            float k = (now - n.t0) / 1000f;
            if (k >= 1) { nums.remove(i); continue; }
            float pop = k < 0.12f ? 1.5f - 0.5f * (k / 0.12f) : 1f;
            int a = (int) (255 * Math.min(1, (1 - k) / 0.3f));
            float y = n.y - 26 * d * (float) Math.sqrt(k);
            num.setTextSize((n.big ? 46 : 34) * d * pop);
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
        float y = barH + 24 * d, bx = (arL + arR) / 2f;
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(15 * d);
        t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(4 * d); t.setColor(a << 24);
        c.drawText(banner, bx, y, t);
        t.setStyle(Paint.Style.FILL); t.setColor((a << 24) | 0xFFFFFF);
        c.drawText(banner, bx, y, t);
    }

    /** Tu equipo con su emblema y lo que pegaria cada uno con la linea que llevas trazada. */
    private void drawStrip(Canvas c, float x0, float W, float top, int alpha) {
        int n = al.length;
        float m = land ? 0 : 10 * d, cw = (W - 2 * m - 6 * d * (n - 1)) / n, ch = 44 * d;
        float aa = alpha / 255f;
        int[] cr = chainCrests();
        if (land) { drawStripLine(c, x0, W, top, aa, cr); return; }
        for (int i = 0; i < n; i++) {
            U u = al[i];
            float l = x0 + m + i * (cw + 6 * d);
            RectF r = new RectF(l, top, l + cw, top + ch);
            int col = CREST_COLOR[u.crest];
            p.setStyle(Paint.Style.FILL); p.setColor((Theme.mix(0xEE0B1220, col, 0.12f) & 0xFFFFFF) | ((int) ((land ? 0xB0 : 0xEE) * aa) << 24));
            c.drawRoundRect(r, 10 * d, 10 * d, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor((col & 0xFFFFFF) | ((int) (0x90 * aa) << 24));
            c.drawRoundRect(r, 10 * d, 10 * d, p);
            Bitmap cb = crestBmp[u.crest];
            float s = 34 * d;
            if (cb != null) c.drawBitmap(cb, null, new RectF(l + 2 * d, top + (ch - s) / 2, l + 2 * d + s, top + (ch + s) / 2), smooth);
            t.setTextAlign(Paint.Align.LEFT); t.setTextSize(11 * d); t.setStyle(Paint.Style.FILL); t.setColor(Theme.TEXT);
            String nm = u.name;
            while (nm.length() > 3 && t.measureText(nm) > cw - s - 10 * d) nm = nm.substring(0, nm.length() - 1);
            c.drawText(nm, l + s + 4 * d, top + 17 * d, t);
            if (phase == PLAN) {
                int dm = chainLen > 0 ? damage(u, cr, chainLen, en[target]) : 0;
                num.setTextAlign(Paint.Align.LEFT); num.setTextSize(17 * d); num.setStyle(Paint.Style.FILL);
                num.setColor(dm >= 25 ? 0xFFFF8A1E : dm > 0 ? 0xFFFFFFFF : 0xFF5A6478);
                c.drawText(chainLen > 0 ? String.valueOf(dm) : "–", l + s + 4 * d, top + 37 * d, num);
                num.setTextAlign(Paint.Align.CENTER);
            }
        }
    }

    /** Horizontal: tu equipo en una sola linea fina (emblema, nombre y daño de cada uno). */
    private void drawStripLine(Canvas c, float x0, float W, float top, float aa, int[] cr) {
        int n = al.length;
        float ch = 18 * d, gap = 6 * d, cw = (W - gap * (n - 1)) / n, s = 14 * d;
        for (int i = 0; i < n; i++) {
            U u = al[i];
            float l = x0 + i * (cw + gap), cy = top + ch / 2;
            int col = CREST_COLOR[u.crest];
            RectF r = new RectF(l, top, l + cw, top + ch);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(l, 0, l + cw, 0, ((int) (0xC0 * aa) << 24) | 0x05080F, 0x0005080F, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(r, p);
            p.setShader(null);
            p.setColor((col & 0xFFFFFF) | ((int) (0xE0 * aa) << 24)); c.drawRect(l, top, l + 2 * d, top + ch, p);     // marca de su color
            Bitmap cb = crestBmp[u.crest];
            smooth.setAlpha((int) (255 * aa));
            if (cb != null) c.drawBitmap(cb, null, new RectF(l + 5 * d, cy - s / 2, l + 5 * d + s, cy + s / 2), smooth);
            smooth.setAlpha(255);
            String dmS = "";
            int dm = 0;
            if (phase == PLAN) { dm = chainLen > 0 ? damage(u, cr, chainLen, en[target]) : 0; dmS = chainLen > 0 ? String.valueOf(dm) : "–"; }
            num.setTextSize(13 * d); num.setStyle(Paint.Style.FILL); num.setTextAlign(Paint.Align.LEFT);
            float dw = num.measureText(dmS);
            t.setTextAlign(Paint.Align.LEFT); t.setTextSize(10 * d); t.setStyle(Paint.Style.FILL);
            t.setColor((Theme.TEXT & 0xFFFFFF) | ((int) (255 * aa) << 24));
            String nm = u.name;
            float room = cw - s - 14 * d - dw;
            while (nm.length() > 3 && t.measureText(nm) > room) nm = nm.substring(0, nm.length() - 1);
            c.drawText(nm, l + s + 9 * d, cy + 3.5f * d, t);
            int nc = dm >= 25 ? 0xFFFF8A1E : dm > 0 ? 0xFFFFFFFF : 0xFF5A6478;
            num.setColor((nc & 0xFFFFFF) | ((int) (255 * aa) << 24));
            num.setTextAlign(Paint.Align.RIGHT);
            c.drawText(dmS, l + cw - 6 * d, cy + 4.5f * d, num);                 // el daño al final de la linea, a la derecha
            num.setTextAlign(Paint.Align.CENTER);
        }
    }

    /** Horizontal: boton redondo de especial; un aro que se llena de naranja y, lleno, brilla, palpita y se puede tocar. */
    private void drawSpecialButton(Canvas c, long now, float sh) {
        RectF r = rGauge;
        float cx = r.centerX(), cy = r.centerY(), R = r.width() / 2, f = sp / (float) SP_MAX;
        boolean full = sp >= SP_MAX;
        float pulse = full ? 0.5f + 0.5f * (float) Math.sin(now / 150.0) : 0;
        int a = (int) (255 * (1 - 0.45f * sh));
        p.setStyle(Paint.Style.FILL);
        if (full) {                                                   // halo naranja que palpita
            float gr = R * (1.7f + 0.15f * pulse);
            p.setShader(new android.graphics.RadialGradient(cx, cy, gr, ((int) ((110 + 80 * pulse) * a / 255) << 24) | 0xFF9A2A, 0x00FF9A2A, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, gr, p);
            p.setShader(null);
        }
        p.setShader(new android.graphics.RadialGradient(cx, cy - R * 0.3f, R * 1.2f, (a * 0xE8 / 255 << 24) | 0x1C2436, (a * 0xE8 / 255 << 24) | 0x05080F, android.graphics.Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, R, p);
        p.setShader(null);
        float rr = R * 0.84f, sw = R * 0.2f;
        RectF ring = new RectF(cx - rr, cy - rr, cx + rr, cy + rr);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.BUTT); p.setStrokeWidth(sw);
        p.setColor((a * 0xCC / 255 << 24) | 0x2A2418);
        c.drawCircle(cx, cy, rr, p);
        if (f > 0) {
            int col = full ? Theme.mix(0xFFFF8A1E, 0xFFFFD27A, pulse) : 0xFFC27A2C;
            p.setColor((col & 0xFFFFFF) | (a << 24));
            c.drawArc(ring, -90, 360 * f, false, p);
            p.setStrokeWidth(sw * 0.3f); p.setColor((a << 24) | 0xFFE6B0);            // brillo en el borde del aro
            c.drawArc(ring, -90, 360 * f, false, p);
        }
        for (int i = 0; i < SP_MAX; i++) {                            // muescas: una por punto
            double an = Math.toRadians(-90 + 360.0 * i / SP_MAX);
            p.setStrokeWidth(1.2f * d); p.setColor((a * 0x99 / 255) << 24);
            c.drawLine(cx + (float) Math.cos(an) * (rr - sw / 2), cy + (float) Math.sin(an) * (rr - sw / 2), cx + (float) Math.cos(an) * (rr + sw / 2), cy + (float) Math.sin(an) * (rr + sw / 2), p);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(((full ? 0xFF : 0x88) * a / 255 << 24) | (full ? 0xFFB050 : 0x4A4030));
        c.drawCircle(cx, cy, R, p);
        // estrella de cuatro puntas en el centro: gris apagado, dorada y latiendo cuando esta lleno
        float st = R * (full ? 0.46f + 0.05f * pulse : 0.38f), in = st * 0.32f;
        Path star = new Path();
        for (int i = 0; i < 8; i++) {
            double an = Math.toRadians(-90 + 45 * i);
            float rad = i % 2 == 0 ? st : in;
            float x = cx + (float) Math.cos(an) * rad, y = cy + (float) Math.sin(an) * rad;
            if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
        }
        star.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(((a << 24)) | (full ? 0xFFF0B0 : f > 0 ? 0x9A7A50 : 0x4A5060));
        c.drawPath(star, p);
        if (full && sh < 0.3f) {
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(9 * d);
            t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(3 * d); t.setColor(0xCC000000);
            c.drawText("¡ESPECIAL!", cx, r.top - 5 * d, t);
            t.setStyle(Paint.Style.FILL); t.setColor(0xFFFFE0B0);
            c.drawText("¡ESPECIAL!", cx, r.top - 5 * d, t);
        }
    }

    /** Barra de especial: recta y oscura; se llena de abajo arriba y, llena, palpita y se puede tocar. */
    private void drawGauge(Canvas c, long now) {
        RectF r = rGauge;
        float f = sp / (float) SP_MAX;
        boolean full = sp >= SP_MAX;
        float pulse = full ? 0.5f + 0.5f * (float) Math.sin(now / 150.0) : 0;
        if (full) {                                                   // llena: brilla con un halo naranja que palpita
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(r.centerX(), r.centerY(), r.height() * 0.75f,
                    ((int) (90 + 70 * pulse) << 24) | 0xFF9A2A, 0x00FF9A2A, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(r.centerX(), r.centerY(), r.height() * 0.75f, p);
            p.setShader(null);
            for (int g = 3; g >= 1; g--) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(g * 4 * d);
                p.setColor(((int) ((70 + 90 * pulse) / g) << 24) | 0xFFA83A);
                c.drawRect(r, p);
            }
        }
        p.setStyle(Paint.Style.FILL); p.setColor(0xF2030509); c.drawRect(r, p);
        float top = r.bottom - r.height() * f;
        p.setShader(new android.graphics.LinearGradient(0, r.bottom, 0, r.top, 0xFF3A1A06, full ? Theme.mix(0xFF8A4A12, 0xFFB86A20, pulse) : 0xFF7A4210, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(r.left + 2 * d, top, r.right - 2 * d, r.bottom - 2 * d, p);
        p.setShader(null);
        if (f > 0) { p.setColor(full ? 0xFFE09040 : 0xFFB0702A); c.drawRect(r.left + 2 * d, top, r.right - 2 * d, top + 1.5f * d, p); }   // borde de arriba
        p.setColor(0xAA000000);
        for (int i = 1; i < 6; i++) { float y = r.bottom - r.height() * i / 6f; c.drawRect(r.left, y - 0.75f * d, r.right, y + 0.75f * d, p); }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(full ? 0xFF9A6A30 : 0xFF2A2418);
        c.drawRect(r, p);
        if (full) {
            float sy = r.bottom - r.height() * ((now % 900) / 900f);    // destello que sube por la barra
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.LinearGradient(0, sy - 18 * d, 0, sy + 18 * d, 0x00FFF0C0, 0x00FFF0C0, android.graphics.Shader.TileMode.CLAMP));
            p.setShader(new android.graphics.RadialGradient(r.centerX(), sy, r.width(), 0xCCFFF0C0, 0x00FFF0C0, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(r.left + 2 * d, Math.max(r.top, sy - r.width()), r.right - 2 * d, Math.min(r.bottom, sy + r.width()), p);
            p.setShader(null);
            Random rr = new Random(now / 120);                          // chispas que suben
            for (int i = 0; i < 6; i++) {
                float ph = ((now / 1000f) + i * 0.17f) % 1f;
                float x = r.left + rr.nextFloat() * r.width(), y = r.bottom - r.height() * ph;
                p.setColor(((int) (255 * (1 - ph)) << 24) | 0xFFD27A);
                c.drawCircle(x, y, (1 + rr.nextFloat() * 1.5f) * d, p);
            }
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(9 * d); t.setStyle(Paint.Style.FILL); t.setColor(0xFFFFF0D0);
            c.save(); c.rotate(-90, r.centerX(), r.centerY());
            c.drawText("¡ESPECIAL!", r.centerX(), r.centerY() + 3 * d, t);
            c.restore();
        }
    }

    /** Horizontal: el tablero sin fondo encima de la arena; recogido, las 3 filas casi superpuestas en una linea abajo. */
    private void drawFloatingBoard(Canvas c, long real, long now) {
        if (phase != PLAN || choosing) boardOpen = false;
        float dt = openLast == 0 ? 16 : Math.min(60, real - openLast);
        openLast = real;
        float tgt = boardOpen ? 1 : 0;
        openK += (tgt - openK) * Math.min(1, dt * 0.016f);
        if (Math.abs(tgt - openK) < 0.004f) openK = tgt;
        // la cara de ataque y la barra de especial siguen a las filas
        float ax = boardLeft + cell * 4 * 1.0f + cell * 0.2f, sz = cell * 1.02f * (0.7f + 0.3f * openK), ay = rowY(1);
        rAttack.set(ax, ay - sz / 2, ax + sz, ay + sz / 2);
        float gs = cell * 0.98f * (0.7f + 0.3f * openK), gx = boardLeft - cell * 0.72f;
        rGauge.set(gx - gs / 2, ay - gs / 2, gx + gs / 2, ay + gs / 2);
        float sl = boardLeft - cell * 1.25f;
        if (openK > 0.3f) {
            float k = (openK - 0.3f) / 0.7f;
            drawStrip(c, sl, rAttack.right - sl, stripTop + (1 - k) * 14 * d, (int) (255 * k));
        }
        drawSpecialButton(c, now, 1 - openK);
        drawBoard(c, now);
        if (openK < 0.05f && phase == PLAN && !choosing) {                // aviso: toca para luchar
            float pulse = 0.5f + 0.5f * (float) Math.sin(now / 260.0);
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(10 * d);
            float tx = (sl + rAttack.right) / 2, ty = rowY(0) - cell * 0.6f;
            t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(3 * d); t.setColor(0xCC000000);
            c.drawText("Toca para luchar", tx, ty, t);
            t.setStyle(Paint.Style.FILL); t.setColor(((int) (150 + 105 * pulse) << 24) | 0xFFD8A0);
            c.drawText("Toca para luchar", tx, ty, t);
        }
    }

    /** Zona que ocupa el tablero recogido o desplegado en horizontal, para los toques. */
    private RectF boardArea(boolean open) {
        float bot = boardTop + cell * 3.24f + 4 * d;
        float top = open ? stripTop - 14 * d : bot - 10 * d - cell * 0.55f - cell * 0.48f - cell * 0.75f;
        return new RectF(boardLeft - cell * 1.25f - 10 * d, top, rAttack.right + cell * 0.4f, bot);
    }

    private float shade;                                                  // 0 normal, 1 en sombra (tablero recogido)

    private void drawBoard(Canvas c, long now) {
        boolean plan = phase == PLAN && !choosing;
        float rad = cell * (land ? 0.38f : 0.46f);                         // en horizontal mas pequeños: no se tocan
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
            boolean on = col < chainLen && chain[col] == r;
            boolean reachable = plan && (chainLen == 0 ? col == 0 : col == chainLen && Math.abs(r - chain[chainLen - 1]) <= 1);
            boolean dim = plan && chainLen > 0 && !on && !reachable;
            if (land) shade = (1 - openK) * (r == 2 ? 0.2f : r == 1 ? 0.55f : 0.8f);   // recogido: las filas de atras en sombra
            drawCrestTile(c, colX(col), rowY(r), rad * (land ? 0.8f + 0.2f * openK : 1), k, on, dim, now);
        }
        shade = land ? (1 - openK) * 0.5f : 0;
        // cara de ataque: blanca mientras trazas, negra y brillando con la mezcla de colores cuando esta lista
        boolean ready = chainLen == 4;
        float pulse = 0.5f + 0.5f * (float) Math.sin(now / 170.0);
        float cx = rAttack.centerX(), cy = rAttack.centerY(), R = rAttack.width() * 0.5f;
        if (chainLen > 0) {
            int[] mix = chainMix();
            float a = ready ? 0.55f + 0.35f * pulse : 0.15f * chainLen;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(cx, cy, R * 1.6f, new int[]{(mix[0] & 0xFFFFFF) | ((int) (a * 255) << 24), mix[0] & 0xFFFFFF},
                    new float[]{0.35f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, R * 1.6f, p);
            p.setShader(null);
        }
        Bitmap fb = ready ? faceOn : face;
        if (fb != null) {
            float s = R * (ready ? 1.0f + 0.05f * pulse : 0.92f);
            smooth.setAlpha((int) ((ready ? 255 : 110 + 30 * chainLen) * (1 - 0.5f * shade)));
            c.drawBitmap(fb, null, new RectF(cx - s, cy - s, cx + s, cy + s), smooth);
            smooth.setAlpha(255);
        }
        shade = 0;
        if (plan && chainLen == 0 && (!land || openK > 0.9f)) {
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(10 * d); t.setStyle(Paint.Style.FILL); t.setColor(Theme.TEXT2);
            c.drawText("Empieza por la izquierda", colX(1) + cell * 0.54f, boardTop - 2 * d, t);
        }
    }

    private void drawCrestTile(Canvas c, float x, float y, float rad, int k, boolean on, boolean dim, long now) {
        int col = CREST_COLOR[k];
        float r = rad * (on ? (land ? 1.04f : 1.1f) : 1f);
        if (on) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(now / 200.0 + x);
            for (int g = 3; g >= 1; g--) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(g * 4 * d); p.setColor(((int) ((50 + 50 * pulse) / g) << 24) | (col & 0xFFFFFF));
                c.drawCircle(x, y, r + g * (land ? 1.2f : 2) * d, p);
            }
        }
        if (!land) {
            p.setStyle(Paint.Style.FILL); p.setColor(on ? Theme.mix(0xFF0C1322, col, 0.22f) : 0xF00C1322);
            c.drawCircle(x, y, r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((on ? 2.5f : 1.5f) * d);
            p.setColor((col & 0xFFFFFF) | (on ? 0xFF000000 : dim ? 0x30000000 : 0x80000000));
            c.drawCircle(x, y, r, p);
        } else {                                                     // sin fondo: solo una sombra suave para que se lea
            p.setStyle(Paint.Style.FILL);
            p.setShader(new android.graphics.RadialGradient(x, y, r * 1.1f, new int[]{0xC0000000, 0xA0000000, 0x00000000}, new float[]{0, 0.6f, 1}, android.graphics.Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * 1.1f, p);
            p.setShader(null);
            if (on) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f * d); p.setColor(col); c.drawCircle(x, y, r, p); }
        }
        Bitmap b = crestBmp[k];
        if (b != null) {
            float h = r * 1.62f;
            RectF dst = new RectF(x - h / 2, y - h / 2, x + h / 2, y + h / 2);
            smooth.setAlpha((int) ((dim ? (land ? 140 : 90) : 255) * (1 - 0.35f * shade)));
            if (shade > 0.01f) { ColorMatrix m = new ColorMatrix(); float v = 1 - 0.62f * shade; m.setScale(v, v, v * 1.08f, 1); smooth.setColorFilter(new ColorMatrixColorFilter(m)); }
            c.drawBitmap(b, null, dst, smooth);
            if (land && !dim) c.drawBitmap(b, null, dst, smooth);        // dos veces: el neon se ve mas solido sobre la arena
            smooth.setColorFilter(null);
            if (on) {
                smooth.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD));
                smooth.setAlpha(110);
                c.drawBitmap(b, null, dst, smooth);
                smooth.setXfermode(null);
            }
            smooth.setAlpha(255);
        }
    }

    private int[] chainMix() {
        if (chainLen == 0) return new int[]{0xFFFF8A1E, 0xFFFFD08A};
        int r = 0, g = 0, b = 0; int[] cnt = new int[8]; int top = board[chain[0]][0];
        for (int i = 0; i < chainLen; i++) {
            int k = board[chain[i]][i], col = CREST_COLOR[k];
            r += Color.red(col); g += Color.green(col); b += Color.blue(col);
            if (++cnt[k] > cnt[top]) top = k;
        }
        float[] hsv = new float[3];
        Color.colorToHSV(Color.rgb(r / chainLen, g / chainLen, b / chainLen), hsv);
        hsv[1] = Math.max(hsv[1], 0.7f); hsv[2] = Math.max(hsv[2], 0.95f);
        return new int[]{Color.HSVToColor(hsv), Theme.light(CREST_COLOR[top], 0.4f)};
    }

    private void glowLine(Canvas c, Path path) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        int[] a = {0x22, 0x44, 0x88, 0xFF};
        float[] w = {18, 11, 6.5f, 3.5f};
        for (int i = 0; i < 4; i++) { p.setStrokeWidth(w[i] * d); p.setColor((a[i] << 24) | 0xFF8A1E); c.drawPath(path, p); }
        p.setStrokeWidth(1.4f * d); p.setColor(0xFFFFE2B8); c.drawPath(path, p);
    }

    /** Eleccion del especial: rostros en grande (la pareja con sinergia si la hay); uno solo o los dos. */
    private void drawChoice(Canvas c, int W, int H, long now) {
        p.setStyle(Paint.Style.FILL); p.setColor(0xD8000000); c.drawRect(0, 0, W, H, p);
        t.setTextAlign(Paint.Align.CENTER); t.setStyle(Paint.Style.FILL);
        t.setTextSize(20 * d); t.setColor(0xFFFFC23A);
        boolean pair = choice.length == 2;
        c.drawText(pair ? "¡SINERGIA!" : "ATAQUE ESPECIAL", W / 2f, H * 0.16f, t);
        t.setTextSize(12 * d); t.setColor(0xFFDDE4F2);
        c.drawText(pair ? "Elige a uno, o a los dos para un ataque conjunto" : "Elige quién lo hace", W / 2f, H * 0.16f + 22 * d, t);
        int n = choice.length;
        float fw = pair ? Math.min(W * 0.40f, 170 * d) : choice.length == 1 ? Math.min(W * 0.46f, 190 * d) : Math.min(W * 0.29f, 120 * d), fh = fw * 1.15f, gap = 12 * d;
        float y0 = H * 0.16f + 44 * d;
        if (land) {                                                       // en horizontal: que quepan la tarjeta y los botones
            float maxH = H - y0 - 66 * d;
            if (fh > maxH) { fh = maxH; fw = fh / 1.15f; }
        }
        float total = n * fw + (n - 1) * gap, x0 = (W - total) / 2;
        for (int j = 0; j < 3; j++) rFace[j].setEmpty();
        for (int j = 0; j < n; j++) {
            int i = choice[j];
            U u = al[i];
            RectF r = new RectF(x0 + j * (fw + gap), y0, x0 + j * (fw + gap) + fw, y0 + fh);
            rFace[i].set(r);
            int col = CREST_COLOR[u.crest];
            boolean on = picked[i];
            float pulse = 0.5f + 0.5f * (float) Math.sin(now / 180.0 + j);
            if (on) for (int g = 3; g >= 1; g--) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(g * 5 * d); p.setColor(((int) ((50 + 60 * pulse) / g) << 24) | (col & 0xFFFFFF));
                c.drawRoundRect(r, 16 * d, 16 * d, p);
            }
            p.setStyle(Paint.Style.FILL); p.setColor(Theme.mix(0xFF0B1220, col, on ? 0.35f : 0.12f));
            c.drawRoundRect(r, 16 * d, 16 * d, p);
            // rostro: el sprite grande recortado por arriba (la cabeza)
            Sheet osh = sheetOf(u);
            Bitmap own = null;
            if (osh != null && osh.a("idle") != null && strip(osh, "idle") != null) {
                org.json.JSONObject im = osh.a("idle");
                own = Bitmap.createBitmap(strip(osh, "idle"), 0, 0, im.optInt("w"), im.optInt("h"));
            }
            Bitmap b = own != null ? own : Data.sprite(getContext(), u.id);
            if (b != null) {
                int[] rows = Data.visibleRows(b);
                float vis = rows[1] - rows[0] + 1;
                float sc = fw * 1.25f / b.getWidth();
                sc = Math.min(sc, fh * 1.4f / vis);
                if (land) sc = Math.min(fw * 0.86f / b.getWidth(), (fh - 34 * d) / vis);   // entero dentro de la tarjeta
                float bw = b.getWidth() * sc, bh2 = b.getHeight() * sc;
                float left = r.centerX() - bw / 2, top = r.top + 10 * d - rows[0] * sc;
                c.save();
                Path clip = new Path(); clip.addRoundRect(r, 16 * d, 16 * d, Path.Direction.CW); c.clipPath(clip);
                c.save();
                if (!Data.facesRight(u.id)) c.scale(-1, 1, r.centerX(), 0);
                Data.draw(c, b, new RectF(left, top, left + bw, top + bh2), px);
                c.restore();
                // degradado abajo para el nombre
                p.setStyle(Paint.Style.FILL);
                p.setShader(new android.graphics.LinearGradient(0, r.bottom - 40 * d, 0, r.bottom, 0x00000000, 0xE0000000, android.graphics.Shader.TileMode.CLAMP));
                c.drawRect(r.left, r.bottom - 40 * d, r.right, r.bottom, p);
                p.setShader(null);
                c.restore();
            }
            Bitmap cb = crestBmp[u.crest];
            if (cb != null) { float s = 30 * d; c.drawBitmap(cb, null, new RectF(r.right - s - 4 * d, r.top + 4 * d, r.right - 4 * d, r.top + 4 * d + s), smooth); }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((on ? 3 : 1.5f) * d); p.setColor(on ? col : (col & 0xFFFFFF) | 0x80000000);
            c.drawRoundRect(r, 16 * d, 16 * d, p);
            t.setTextSize(13 * d); t.setColor(0xFFFFFFFF);
            c.drawText(u.name, r.centerX(), r.bottom - 10 * d, t);
        }
        // union entre la pareja
        if (pair) {
            RectF a = rFace[choice[0]], b = rFace[choice[1]];
            float cy = a.centerY(), x1 = a.right, x2 = b.left;
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * d); p.setColor(picked[choice[0]] && picked[choice[1]] ? 0xFFFFC23A : 0x66FFC23A);
            c.drawLine(x1 - 4 * d, cy, x2 + 4 * d, cy, p);
        }
        int sel = 0; for (int i : choice) if (picked[i]) sel++;
        float bw = 170 * d, bh = 44 * d, by = y0 + fh + 24 * d;
        if (land) {                                                       // botones uno al lado del otro, debajo
            bh = 38 * d; by = y0 + fh + 14 * d;
            rGo.set(W / 2f - bw - 6 * d, by, W / 2f - 6 * d, by + bh);
            rCancel.set(W / 2f + 6 * d, by, W / 2f + 6 * d + 120 * d, by + bh);
        } else {
            rGo.set(W / 2f - bw / 2, by, W / 2f + bw / 2, by + bh);
            rCancel.set(W / 2f - 60 * d, by + bh + 12 * d, W / 2f + 60 * d, by + bh + 12 * d + 34 * d);
        }
        pill(c, rGo, sel == 2 ? "¡ATAQUE CONJUNTO!" : sel == 1 ? "¡ATACAR!" : "Elige", sel > 0 ? 0xFFE0701A : 0xFF34405C);
        pill(c, rCancel, "Ahora no", 0xFF22293A);
    }

    private void drawEnd(Canvas c, int W, int H) {
        if (won) { drawVictory(c, W, H); return; }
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
        if (result != null) {                               // en la historia: continuar (o reintentar si has perdido)
            if (won) { rAgain.setEmpty(); rExit.set(W / 2f - bw / 2, y, W / 2f + bw / 2, y + bh); pill(c, rExit, "Continuar", 0xFFE0701A); }
            else { pill(c, rAgain, "Reintentar", 0xFFE0701A); pill(c, rExit, "Continuar", 0xFF34405C); }
            return;
        }
        pill(c, rAgain, "Otra vez", 0xFFE0701A);
        pill(c, rExit, "Salir", 0xFF34405C);
    }

    /**
     * Victoria: caja en pixel art con los colores y la letra del tema; barra de puntos (exp del compañero), barra de
     * dinero, estadisticas (tiempo, golpes, daño) y una flecha de "Siguiente".
     */
    private void drawVictory(Canvas c, int W, int H) {
        long e = SystemClock.uptimeMillis() - endReal;
        float in = Math.min(1, e / 350f);
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(((int) (200 * in) << 24)); c.drawRect(0, 0, W, H, p);
        float u = Math.max(2, Math.round((land ? 2.5f : 3) * d));       // un "pixel" de la caja (algo menor en horizontal)
        float bw = Math.min(W - 24 * d, 360 * d), bh = (lvlNow >= 0 ? 73 : 67) * u, bx = (W - bw) / 2, by = H * (land ? 0.19f : 0.26f) + (1 - ease01(in)) * 40 * d;
        // titulo
        num.setTextAlign(Paint.Align.CENTER); num.setTextSize(40 * d);
        num.setStyle(Paint.Style.STROKE); num.setStrokeWidth(6 * d); num.setColor(0xFF000000);
        float ty = by - 18 * d, pop = 1 + 0.25f * Math.max(0, 1 - e / 250f);
        c.save(); c.scale(pop, pop, W / 2f, ty);
        c.drawText("¡VICTORIA!", W / 2f, ty, num);
        num.setStyle(Paint.Style.FILL); num.setColor(0xFFFFB13A);
        c.drawText("¡VICTORIA!", W / 2f, ty, num);
        c.restore();
        RectF box = new RectF(bx, by, bx + bw, by + bh);
        pixelBox(c, box, u, Theme.CARD, Theme.BORDER);
        float x0 = bx + 6 * u, x1 = bx + bw - 6 * u, y = by + 9 * u;
        t.setStyle(Paint.Style.FILL); t.setTextAlign(Paint.Align.LEFT);
        // barras: se llenan una detras de otra
        float kx = ease01((e - 450) / 900f), kc = ease01((e - 1150) / 800f);
        if (kx >= 1 && kc >= 1 && !fanfareBars) { fanfareBars = true; Sfx.coin(getContext()); }
        // 1. puntos (exp)
        t.setTextSize(14 * d); t.setColor(Theme.TEXT);
        c.drawText("PUNTOS", x0, y, t);
        t.setTextAlign(Paint.Align.RIGHT); t.setColor(Theme.ACCENT);
        c.drawText("+" + Math.round(xpGain * kx) + " exp", x1, y, t);
        t.setTextAlign(Paint.Align.LEFT);
        y += 6 * u;
        float fromF = lvlNow >= 0 ? xpNow / (float) xpNext : 0, toRaw = lvlNow >= 0 ? (xpNow + xpGain) / (float) xpNext : Math.min(1, xpGain / 200f);
        boolean lvUp = lvlNow >= 0 && toRaw >= 1;
        float cur = fromF + (toRaw - fromF) * kx;
        pixelBar(c, x0, y, x1, y + 4 * u, u, cur >= 1 ? cur % 1f : cur, 0xFF7FE3B0, cur >= 1 ? 0 : fromF);
        y += 4 * u + 5 * u;
        if (lvlNow >= 0) {
            t.setTextSize(11 * d); t.setColor(Theme.TEXT2);
            c.drawText("Nv " + lvlNow + (lvUp && kx >= 1 ? "  →  ¡SUBE DE NIVEL!" : ""), x0, y, t);
            y += 6 * u;
        }
        // 2. dinero
        t.setTextSize(14 * d); t.setColor(Theme.TEXT);
        c.drawText("DINERO", x0, y, t);
        t.setTextAlign(Paint.Align.RIGHT); t.setColor(0xFFFFD040);
        c.drawText("+" + Math.round(coinGain * kc) + " 🪙", x1, y, t);
        t.setTextAlign(Paint.Align.LEFT);
        y += 6 * u;
        pixelBar(c, x0, y, x1, y + 4 * u, u, kc * Math.min(1, coinGain / 80f), 0xFFFFC23A, 0);
        y += 4 * u + 8 * u;
        // 3. estadisticas
        long secs = Math.max(1, (endReal - battleStart) / 1000);
        String[][] st = {{"TIEMPO", (secs / 60) + ":" + String.format("%02d", secs % 60)}, {"GOLPES", String.valueOf(hitsDone)}, {"DAÑO", String.valueOf(dmgDone)}, {"TURNOS", String.valueOf(turn)}};
        float colW = (x1 - x0) / 2f;
        for (int i = 0; i < st.length; i++) {
            float cx = x0 + (i % 2) * colW, cy = y + (i / 2) * 14 * u;
            float a = ease01((e - 1700 - i * 120) / 250f);
            t.setTextSize(11 * d); t.setColor((int) (255 * a) << 24 | (Theme.TEXT2 & 0xFFFFFF));
            c.drawText(st[i][0], cx, cy, t);
            t.setTextSize(16 * d); t.setColor((int) (255 * a) << 24 | (Theme.TEXT & 0xFFFFFF));
            c.drawText(st[i][1], cx, cy + 6 * u, t);
        }
        // flecha "Siguiente"
        float aw = 150 * d, ah = 40 * d, ax = W / 2f - aw / 2, ay = by + bh + 14 * d;
        if (ay + ah > H - 10 * d) { ax = bx + bw + 14 * d; ay = by + bh - ah; }   // si no cabe debajo, al lado de la caja
        rAgain.setEmpty();
        if (e > 1900) {
            float bob = (float) Math.sin(e / 160.0) * 3 * d;
            rExit.set(ax, ay, ax + aw, ay + ah);
            Path ar = new Path();
            float tip = ah * 0.55f;
            ar.moveTo(ax + bob, ay); ar.lineTo(ax + aw - tip + bob, ay); ar.lineTo(ax + aw + bob, ay + ah / 2);
            ar.lineTo(ax + aw - tip + bob, ay + ah); ar.lineTo(ax + bob, ay + ah); ar.close();
            p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000);
            c.save(); c.translate(u, u); c.drawPath(ar, p); c.restore();
            p.setColor(0xFFE0701A); c.drawPath(ar, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u); p.setColor(Theme.light(0xFFE0701A, 0.45f)); c.drawPath(ar, p);
            p.setStyle(Paint.Style.FILL);
            t.setTextAlign(Paint.Align.CENTER); t.setTextSize(15 * d); t.setColor(0xFFFFFFFF);
            c.drawText("Siguiente ➜", ax + (aw - tip * 0.5f) / 2 + bob, ay + ah / 2 + 5 * d, t);
        } else rExit.setEmpty();
    }

    private static float ease01(float f) { f = Math.max(0, Math.min(1, f)); return f * f * (3 - 2 * f); }

    /** Caja con esquinas en escalera (pixel art), sombra y borde del color del tema. */
    private void pixelBox(Canvas c, RectF r, float u, int fill, int border) {
        p.setShader(null); p.setStyle(Paint.Style.FILL);
        p.setColor(0x99000000);
        c.drawRect(r.left + 2 * u, r.top + 2 * u, r.right + u, r.bottom + u, p);
        p.setColor(border);
        c.drawRect(r.left + u, r.top, r.right - u, r.bottom, p);
        c.drawRect(r.left, r.top + u, r.right, r.bottom - u, p);
        p.setColor(0xFF000000 | (Theme.DARK & 0xFFFFFF));
        c.drawRect(r.left + 2 * u, r.top + u, r.right - 2 * u, r.bottom - u, p);
        c.drawRect(r.left + u, r.top + 2 * u, r.right - u, r.bottom - 2 * u, p);
        p.setColor(fill);
        c.drawRect(r.left + 2 * u, r.top + 2 * u, r.right - 2 * u, r.bottom - 2 * u, p);
        p.setColor(Theme.light(fill, 0.12f));                                 // brillo arriba
        c.drawRect(r.left + 2 * u, r.top + 2 * u, r.right - 2 * u, r.top + 3 * u, p);
    }

    /** Barra pixel: hueco oscuro, relleno (que avanza en saltos de un pixel) y lo que ya tenia en mas apagado. */
    private void pixelBar(Canvas c, float l, float tp, float r, float b, float u, float f, int col, float before) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF000000); c.drawRect(l, tp, r, b, p);
        p.setColor(0xFF20283C); c.drawRect(l + u, tp + u, r - u, b - u, p);
        float w = r - l - 2 * u;
        float fw = Math.round(w * Math.max(0, Math.min(1, f)) / u) * u, bw0 = Math.round(w * Math.max(0, Math.min(1, before)) / u) * u;
        if (fw > 0) {
            p.setColor(col); c.drawRect(l + u, tp + u, l + u + fw, b - u, p);
            p.setColor(Theme.light(col, 0.45f)); c.drawRect(l + u, tp + u, l + u + fw, tp + 2 * u, p);
        }
        if (bw0 > 0) { p.setColor(0x66000000); c.drawRect(l + u, tp + u, l + u + Math.min(bw0, fw), b - u, p); }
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
        float W = arR - arL, side = k.a.ally ? 1 : -1, mid = (arL + arR) / 2;
        float gap = (k.strong && !k.ownAnim) || k.ranged ? W * 0.2f : 22 * d;              // pegados; en los disparos fuertes con sitio para el rayo
        float my = k.b.hy, ax = mid - side * gap, bx = mid + side * gap;
        float off2 = k.a2 != null ? 20 * d : 0;                                  // en el conjunto van uno encima del otro
        if (e < DASH) {
            if (!k.whoosh) { k.whoosh = true; Sfx.talesSalto(getContext()); }     // sonido al lanzarse
            float f = e / (float) DASH, ea = 1 - (float) Math.pow(1 - f, 2.4);
            float fb = Math.max(0, (e - 40) / (float) (DASH - 40)), eb = 1 - (float) Math.pow(1 - fb, 2.4);
            move(k.a, ax, my - off2, ea);
            if (k.a2 != null) move(k.a2, ax - side * 10 * d, my + off2, ea);
            move(k.b, bx, my, eb);
            k.a.lean = side * 12 * (1 - ea) * Math.min(1, f / 0.05f);
            if (k.a2 != null) k.a2.lean = k.a.lean;
            k.b.lean = -side * 10 * (1 - eb) * Math.min(1, fb / 0.05f);
        } else if (e < DASH + k.fire) {
            if (k.strong && !k.charged) {                                  // "chiuuum": onda de Omegamon / de la Sombra
                k.charged = true;
                if (k.a.id == SHADOW) Sfx.rayoSombra(getContext()); else if (k.ranged) Sfx.rayoOmega(getContext()); else Sfx.talesTajo(getContext());
                Fx.medium(getContext());
            }
            float f = (e - DASH) / (float) k.fire;
            float rec = side * 4 * d * (float) Math.sin(Math.min(1, f * 3) * Math.PI);
            k.a.x = ax - rec; k.a.y = my - off2;
            if (k.a2 != null) { k.a2.x = ax - side * 10 * d - rec; k.a2.y = my + off2; }
            k.b.x = bx; k.b.y = my;
            k.a.lean = 0; k.b.lean = 0; if (k.a2 != null) k.a2.lean = 0;
        } else if (e < DASH + k.fire + HOLD) {
            if (!k.hit) {
                k.hit = true;
                int s = k.a.ally ? 1 : 0;
                hp[s] = Math.max(0, hp[s] - k.dmg);
                if (k.a.ally) { hitsDone++; dmgDone += k.dmg; }
                if (!k.a.ally) sp = Math.min(SP_MAX, sp + 1);          // recibir golpes tambien carga el especial
                k.b.hitAt = now; shakeAt = now; shakeAmp = k.strong ? 13 : 7;
                if (k.strong) flashAt = now;
                Num n = new Num();
                n.x = bx + side * 10 * d;
                n.y = (k.b.box.isEmpty() ? my - 60 * d : k.b.box.top) + 6 * d;
                n.s = String.valueOf(k.dmg); n.t0 = now; n.big = k.special;
                nums.add(n);
                if (k.strong) Sfx.talesGolpeFuerte(getContext()); else Sfx.talesGolpe(getContext());
                if (k.special) Fx.large(getContext()); else Fx.medium(getContext());
            }
            float h = (e - DASH - k.fire) / (float) HOLD, kb = (1 - h) * (1 - h);
            k.a.x = ax - side * 6 * d * kb; k.a.y = my - off2;
            if (k.a2 != null) { k.a2.x = ax - side * 10 * d - side * 6 * d * kb; k.a2.y = my + off2; }
            k.b.x = bx + side * 14 * d * (1 - kb) + side * 8 * d * kb; k.b.y = my;
            k.a.lean = -side * 4 * kb; k.b.lean = side * 14 * kb;
        } else if (e < DASH + k.fire + HOLD + BACK) {
            float f = (e - DASH - k.fire - HOLD) / (float) BACK, ee = f * f * (3 - 2 * f);
            float sb = bx + side * 14 * d;
            k.a.x = ax + (k.a.hx - ax) * ee; k.a.y = (my - off2) + (k.a.hy - my + off2) * ee;
            if (k.a2 != null) { float sx = ax - side * 10 * d; k.a2.x = sx + (k.a2.hx - sx) * ee; k.a2.y = (my + off2) + (k.a2.hy - my - off2) * ee; }
            k.b.x = sb + (k.b.hx - sb) * ee; k.b.y = my + (k.b.hy - my) * ee;
            k.a.lean = 0; k.b.lean = 0;
        } else {
            for (U u : new U[]{k.a, k.a2, k.b}) if (u != null) { u.x = u.hx; u.y = u.hy; u.lean = 0; }
            qi++;
            if (hp[0] <= 0 || hp[1] <= 0) qi = queue.size();
            startAtk(now + 120);
        }
    }

    private void move(U u, float tx, float ty, float e) {
        u.x = u.hx + (tx - u.hx) * e; u.y = u.hy + (ty - u.hy) * e;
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

    private void touchCell(int[] rc, boolean down) {
        if (rc == null) return;
        int r = rc[0], col = rc[1];
        if (col == 0 && (down || chainLen <= 1)) {
            if (chainLen != 1 || chain[0] != r) { chain[0] = r; chainLen = 1; Sfx.link(getContext(), 0); Fx.small(getContext()); }
            return;
        }
        if (col == chainLen && chainLen > 0 && chainLen < 4 && Math.abs(r - chain[chainLen - 1]) <= 1) {
            chain[chainLen++] = r; Sfx.link(getContext(), chainLen - 1); Fx.small(getContext());
        } else if (chainLen >= 2 && col == chainLen - 2 && chain[col] == r) {
            chainLen--;
            Sfx.link(getContext(), 0);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            if (rClose.contains(x, y)) { if (listener != null) listener.onClose(); return true; }
            if (rSpeed.contains(x, y)) {                                    // >>: doble de rapido (se guarda)
                speed = speed > 1 ? 1 : 2;
                Game.prefs(getContext()).edit().putInt("talesSpeed", speed).commit();
                Sfx.tab(getContext());
                return true;
            }
        }
        if (phase == END) {
            if (act == MotionEvent.ACTION_UP) {
                if (rAgain.contains(x, y)) restart();
                else if (rExit.contains(x, y)) { if (result != null) result.onResult(won); else if (listener != null) listener.onClose(); }
            }
            return true;
        }
        if (choosing) {
            if (act != MotionEvent.ACTION_DOWN) return true;
            for (int i : choice) if (rFace[i].contains(x, y)) {
                picked[i] = !picked[i];
                // sin pareja solo se puede elegir uno
                if (choice.length != 2 && picked[i]) for (int j : choice) if (j != i) picked[j] = false;
                Sfx.tap(getContext());
                return true;
            }
            if (rGo.contains(x, y)) doSpecial();
            else if (rCancel.contains(x, y)) { choosing = false; Sfx.tab(getContext()); }
            return true;
        }
        if (phase != PLAN) return true;
        if (land && act == MotionEvent.ACTION_DOWN) {                      // tablero flotante: tocar para desplegar / fuera para recoger
            for (int i = 0; i < en.length; i++) {
                RectF b = new RectF(en[i].box); b.inset(-14 * d, -14 * d);
                if (b.contains(x, y)) { target = i; Sfx.tap(getContext()); return true; }
            }
            if (!boardOpen) {
                if (boardArea(false).contains(x, y) || y > getHeight() * 0.55f && Math.abs(x - getWidth() / 2f) < getWidth() * 0.2f) {
                    boardOpen = true; Sfx.tab(getContext()); Fx.small(getContext());
                }
                return true;
            }
            if (openK < 0.9f) return true;                                 // aun desplegandose
            if (!boardArea(true).contains(x, y)) { boardOpen = false; chainLen = 0; Sfx.tab(getContext()); return true; }
        }
        switch (act) {
            case MotionEvent.ACTION_DOWN:
                RectF g = new RectF(rGauge); g.inset(-12 * d, -8 * d);
                if (sp >= SP_MAX && g.contains(x, y)) { openSpecial(); return true; }
                if (chainLen == 4 && inAttack(x, y)) { fire(); return true; }
                for (int i = 0; i < en.length; i++) {
                    RectF b = new RectF(en[i].box); b.inset(-14 * d, -14 * d);
                    if (b.contains(x, y)) { target = i; Sfx.tap(getContext()); return true; }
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
        for (U[] us : new U[][]{al, en}) for (int i = 0; i < us.length; i++) {
            float hx = us[i].hx, hy = us[i].hy;
            us[i] = make(us[i].id, us == al);
            us[i].hx = us[i].x = hx; us[i].hy = us[i].y = hy;
        }
        hp[0] = maxHp[0]; hp[1] = maxHp[1]; hpShown[0] = maxHp[0]; hpShown[1] = maxHp[1];
        sp = 0; turn = 1; target = 0; nums.clear(); choosing = false;
        hitsDone = 0; dmgDone = 0; battleStart = SystemClock.uptimeMillis();
        startTurn();
    }
}
