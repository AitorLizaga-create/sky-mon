package com.aitor.skymon;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Tales: modo historia en novela visual (caja de texto abajo, Digimon y humanos en pantalla, combates de emblemas
 * dentro de la historia). El guion es un texto en assets/tales/historia/<capitulo>.txt:
 *
 *   # comentario
 *   @fondo Bosque de Zaragoza        (nombre de una zona del mapa, un archivo de tales/fondos/ o "negro")
 *   @capitulo Prólogo                (titulo del capitulo a pantalla completa)
 *   @fondo espacio                   (fondos animados hechos en codigo: "espacio", "estrella fugaz")
 *   @sale izquierda Agumon           (izquierda, centro o derecha; un Digimon por su nombre o un humano:
 *   @sale derecha Taichi              su retrato es tales/personajes/taichi.png; si no esta, sale su silueta.
 *                                     Si un Digimon tiene retrato ahi (p. ej. omegamon.png) sale con el, como
 *                                     en Doki Doki: grande a un lado, mira hacia quien habla, da un saltito al
 *                                     hablar y brilla mientras habla)
 *   @sale centro Omegamon busto      (en grande, de medio cuerpo, y brilla cuando habla)
 *   @sale izquierda Sombra como ???  (la Sombra aparece difuminada; "como" = el nombre con el que habla)
 *   @pose Omegamon ataque            (cambia de pose: tales/personajes/omegamon_ataque_0.png, _1...; la normal es
 *                                     omegamon_normal_0.png, _1, _2... y se anima sola, p. ej. respirando)
 *   @quita Taichi                    (o "@quita todos")
 *   @efecto golpe                    (golpe: temblor + destello + sonido; tambien "flash" y "temblor")
 *   Narrador: texto                  (igual que narracion)
 *   Yo: texto                        (habla el protagonista: sin nombre en el bocadillo)
 *   @efecto despertar                (ojos que se abren: parpadeo desde negro)
 *   @musica epica                    (empieza en bucle res/raw/tales_epica; "@musica para" la apaga poco a poco)
 *   @cinematica choque               (la cinematica del choque con la Sombra; al acabar sigue la historia)
 *   @fondo habitacion                (la habitacion del protagonista, en pixel art; tambien "blanco")
 *   Taichi: ¿Dónde estamos?          (dialogo: "Nombre: texto"; quien habla se ilumina y los demas se oscurecen)
 *   El viento sopla entre los árboles.   (narracion: sin nombre)
 *   @elige
 *   > Ir al bosque -> bosque         (cada opcion salta a una @etiqueta)
 *   > Quedarse -> quedarse
 *   @etiqueta bosque
 *   @combate Agumon, Gabumon vs Kuwagamon, Kuwagamon   (hasta 3 por bando; si pierdes y has puesto
 *   @si_pierde derrota                                  @si_pierde, la historia va a esa etiqueta)
 *   @salta fin
 *   @fin                             (fin del capitulo)
 *
 * El progreso se guarda solo (capitulo, linea, fondo y quien esta en pantalla). El orden de los capitulos
 * esta en tales/historia/orden.txt (uno por linea); al acabar uno se pasa al siguiente.
 */
public class StoryView extends View {
    interface Host {
        void battle(int[] allies, int[] enemies, Bitmap bg, TalesView.ResultListener onResult);
        void cinematic(String name, Runnable done);
        void close();
    }

    private static final int CPS = 26;                       // letras por segundo

    private final Host host;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), px = new Paint();
    private final List<String> lines = new ArrayList<>();
    private final SharedPreferences prefs;

    // estado
    private int pos;
    private final List<String> order = new ArrayList<>();
    private String chapter, nextChapter;
    private String bgName = "negro", fxBg;
    private Bitmap bg;
    private final String[] slot = new String[3];             // izquierda, centro, derecha
    private final String[] slotAlias = new String[3];        // nombre con el que habla (p. ej. "???")
    private final boolean[] slotBust = new boolean[3];       // de medio cuerpo y en grande
    private final String[] slotPose = {"normal", "normal", "normal"};
    private final long[] poseAt = new long[3];
    private final long[] slotAt = new long[3];
    private String title, effect;                            // titulo de capitulo / efecto en curso
    private boolean waitingCine;
    private long titleAt, effectAt, holdUntil;               // mientras holdUntil > 0 la historia espera sola
    private String speaker = "", text = "";
    private long lineAt;
    private boolean ended, auto, showLog, waitingBattle;
    private final List<String[]> choices = new ArrayList<>(); // {texto, etiqueta}
    private final List<String> log = new ArrayList<>();
    private final RectF rClose = new RectF(), rAuto = new RectF(), rLog = new RectF();
    private final List<RectF> rChoice = new ArrayList<>();

    public StoryView(Context c, Host host) { this(c, host, null); }
    public StoryView(Context c, String startChapter, Host host) { this(c, host, startChapter); }

    /** Con un capitulo elegido empieza siempre desde el principio (no continua donde lo dejaste). */
    public StoryView(Context c, Host host, String startChapter) {
        super(c);
        this.host = host;
        d = c.getResources().getDisplayMetrics().density;
        prefs = c.getSharedPreferences("skymon", 0);
        px.setFilterBitmap(false); px.setDither(false); px.setAntiAlias(false);
        t.setTypeface(Theme.font());
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open("tales/historia/orden.txt"), "UTF-8"))) {
            String l;
            while ((l = r.readLine()) != null) if (!l.trim().isEmpty() && !l.trim().startsWith("#")) order.add(l.trim());
        } catch (Exception e) { /* sin orden: un solo capitulo */ }
        if (order.isEmpty()) order.add("prologo");
        if (startChapter != null && order.contains(startChapter))
            prefs.edit().putString("story_file", startChapter).remove("story_pos").remove("story_bg").remove("story_slots").commit();
        String saved = prefs.getString("story_file", "");
        chapter = order.contains(saved) ? saved : order.get(0);
        load(chapter);
        // continuar donde lo dejaste
        if (chapter.equals(saved) && startChapter == null) {
            pos = Math.max(0, Math.min(lines.size(), prefs.getInt("story_pos", 0)));
            setBg(prefs.getString("story_bg", "negro"));
            String[] sl = prefs.getString("story_slots", "||").split("\\|", -1);
            for (int i = 0; i < 3 && i < sl.length; i++) {
                String[] f = sl[i].split("~", -1);
                slot[i] = f[0].isEmpty() ? null : f[0];
                slotBust[i] = f.length > 1 && "1".equals(f[1]);
                slotAlias[i] = f.length > 2 && !f[2].isEmpty() ? f[2] : null;
                slotPose[i] = f.length > 3 && !f[3].isEmpty() ? f[3] : "normal";
            }
            faceCur[2] = -1;
            if (pos > 0) pos--;                                  // vuelve a mostrar la frase en la que estabas
        }
        next();
    }

    private void load(String name) {
        lines.clear();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(getContext().getAssets().open("tales/historia/" + name + ".txt"), "UTF-8"))) {
            String l;
            while ((l = r.readLine()) != null) {
                l = l.trim();
                if (l.isEmpty() || l.startsWith("#")) continue;
                lines.add(l);
            }
        } catch (Exception e) { lines.add("No encuentro el capítulo " + name + "."); lines.add("@fin"); }
    }

    private void save() {
        StringBuilder sl = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (i > 0) sl.append('|');
            if (slot[i] != null) sl.append(slot[i]).append('~').append(slotBust[i] ? "1" : "0").append('~').append(slotAlias[i] == null ? "" : slotAlias[i]).append('~').append(slotPose[i]);
        }
        prefs.edit().putString("story_file", chapter).putInt("story_pos", pos).putString("story_bg", bgName).putString("story_slots", sl.toString()).apply();
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Music.stopAll(); }

    /** La musica se pausa si sales de la app y sigue al volver. */
    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v == VISIBLE) Music.resumeAll(); else Music.pauseAll();
    }

    /** ¿Este personaje en pantalla es el que habla? (por su nombre o por el nombre con el que habla) */
    private boolean speaks(int i) {
        return !speaker.isEmpty() && slot[i] != null && (speaker.equalsIgnoreCase(slot[i]) || speaker.equalsIgnoreCase(slotAlias[i]));
    }

    // ------------------------------------------------------------------ guion
    /** Ejecuta ordenes hasta la siguiente frase, eleccion, combate o fin. */
    private void next() {
        choices.clear();
        while (pos < lines.size()) {
            String l = lines.get(pos++);
            if (l.startsWith("@")) {
                String[] w = l.substring(1).split("\\s+", 3);
                String cmd = low(w[0]);
                String a1 = w.length > 1 ? w[1] : "", rest = w.length > 2 ? w[2] : "";
                switch (cmd) {
                    case "fondo": setBg(l.substring(l.indexOf(' ') + 1).trim()); break;
                    case "sale": {
                        int s = slotIndex(a1);
                        String who = rest.trim(), alias = null;
                        int k = who.toLowerCase().indexOf(" como ");
                        if (k >= 0) { alias = who.substring(k + 6).trim(); who = who.substring(0, k).trim(); }
                        boolean bust = who.toLowerCase().endsWith(" busto");
                        if (bust) who = who.substring(0, who.length() - 6).trim();
                        for (int i = 0; i < 3; i++) if (who.equalsIgnoreCase(slot[i])) slot[i] = null;   // si ya estaba en otro sitio, se mueve
                        slot[s] = who; slotAlias[s] = alias; slotBust[s] = bust; slotAt[s] = SystemClock.uptimeMillis(); slotPose[s] = "normal";
                        faceCur[s] = s == 2 ? -1 : 1;                      // entra mirando al centro
                        break;
                    }
                    case "quita": {
                        String who = l.substring(l.indexOf(' ') + 1).trim();
                        for (int i = 0; i < 3; i++) if ("todos".equalsIgnoreCase(who) || who.equalsIgnoreCase(slot[i]) || who.equalsIgnoreCase(slotAlias[i])) slot[i] = null;
                        break;
                    }
                    case "pose": {
                        String pose = low(l.substring(l.lastIndexOf(' ') + 1).trim());
                        String who = l.substring(l.indexOf(' ') + 1, l.lastIndexOf(' ')).trim();
                        for (int i = 0; i < 3; i++) if (who.equalsIgnoreCase(slot[i]) || who.equalsIgnoreCase(slotAlias[i])) { slotPose[i] = pose; poseAt[i] = SystemClock.uptimeMillis(); }
                        break;
                    }
                    case "musica": {
                        String m = low(a1);
                        if (m.equals("para") || m.equals("stop") || m.equals("fin")) Music.stopSong();
                        else {
                            int res = getResources().getIdentifier("tales_" + m, "raw", getContext().getPackageName());
                            if (res != 0) Music.song(getContext(), res);
                        }
                        break;
                    }
                    case "cinematica": {
                        save();
                        waitingCine = true;
                        host.cinematic(low(a1), () -> { waitingCine = false; next(); });
                        return;
                    }
                    case "capitulo": {
                        title = l.substring(l.indexOf(' ') + 1).trim();
                        titleAt = SystemClock.uptimeMillis(); holdUntil = titleAt + 2800;
                        speaker = ""; text = "";
                        invalidate();
                        return;
                    }
                    case "efecto": {
                        effect = low(a1); effectAt = SystemClock.uptimeMillis();
                        holdUntil = effectAt + ("golpe".equals(effect) ? 800 : "despertar".equals(effect) ? 2000 : "temblor".equals(effect) ? 700 : 550);
                        if ("golpe".equals(effect) || "flash".equals(effect)) { Sfx.bigboom(getContext()); Sfx.hit(getContext()); }
                        if ("despertar".equals(effect)) { speaker = ""; text = ""; }
                        else Fx.large(getContext());
                        invalidate();
                        return;
                    }
                    case "etiqueta": break;
                    case "salta": jump(a1); break;
                    case "elige":
                        while (pos < lines.size() && lines.get(pos).startsWith(">")) {
                            String o = lines.get(pos++).substring(1);
                            int k = o.lastIndexOf("->");
                            choices.add(new String[]{(k >= 0 ? o.substring(0, k) : o).trim(), k >= 0 ? o.substring(k + 2).trim() : ""});
                        }
                        save();
                        invalidate();
                        return;
                    case "combate": startBattle(l.substring(l.indexOf(' ') + 1)); return;
                    case "si_pierde": break;
                    case "fin": {
                        int ix = order.indexOf(chapter);
                        nextChapter = ix >= 0 && ix + 1 < order.size() ? order.get(ix + 1) : null;
                        ended = true; speaker = ""; text = nextChapter != null ? "— Fin del capítulo —" : "Continuará…"; lineAt = SystemClock.uptimeMillis();
                        if (nextChapter != null) prefs.edit().putString("story_file", nextChapter).putInt("story_pos", 0).putString("story_bg", "negro").putString("story_slots", "||").apply();
                        else prefs.edit().remove("story_file").remove("story_pos").apply();
                        invalidate();
                        return;
                    }
                }
                continue;
            }
            // frase: "Nombre: texto" o narracion
            int c = l.indexOf(':');
            if (c > 0 && c <= 24 && l.substring(0, c).trim().split("\\s+").length <= 3) {
                speaker = l.substring(0, c).trim(); text = l.substring(c + 1).trim();
                if (low(speaker).equals("narrador")) speaker = "";
            } else { speaker = ""; text = l; }
            log.add((speaker.isEmpty() ? "" : speaker + ": ") + text);
            if (log.size() > 60) log.remove(0);
            lineAt = SystemClock.uptimeMillis(); blipN = 0;
            save();
            invalidate();
            return;
        }
        ended = true; text = "— Fin del capítulo —"; speaker = "";
        invalidate();
    }

    private void jump(String label) {
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            if (l.startsWith("@") && l.substring(1).trim().toLowerCase().startsWith("etiqueta") && l.trim().endsWith(" " + label)) { pos = i + 1; return; }
        }
    }

    private int slotIndex(String s) {
        s = low(s);
        return s.startsWith("izq") ? 0 : s.startsWith("der") ? 2 : 1;
    }

    private void startBattle(String spec) {
        int battleLine = pos - 1;
        String lose = null;
        if (pos < lines.size() && lines.get(pos).toLowerCase().startsWith("@si_pierde")) {
            String[] w = lines.get(pos).split("\\s+");
            if (w.length > 1) lose = w[1];
        }
        String[] sides = spec.split("(?i)\\s+vs\\s+");
        int[] al = team(sides[0]), en = team(sides.length > 1 ? sides[1] : sides[0]);
        final String loseLabel = lose;
        waitingBattle = true;
        save();
        Bitmap arena = bg != null ? bg : fxBg != null ? StoryFx.snapshot(fxBg, 480, 270) : null;
        host.battle(al, en, arena, won -> {
            waitingBattle = false;
            if (!won && loseLabel != null) jump(loseLabel);
            else if (pos < lines.size() && lines.get(pos).toLowerCase().startsWith("@si_pierde")) pos++;
            next();
        });
        pos = battleLine + 1;
        invalidate();
    }

    /** "Agumon, Gabumon" -> ids (de 1 a 3; "Sombra" es la Sombra). */
    private int[] team(String s) {
        List<Integer> ids = new ArrayList<>();
        for (String n : s.split(",")) {
            if (ids.size() == 3) break;
            int id = low(n.trim()).equals("sombra") ? TalesView.SHADOW : digiByName(n.trim());
            if (id >= 0 || id == TalesView.SHADOW) ids.add(id);
        }
        if (ids.isEmpty()) ids.add(0);
        int[] r = new int[ids.size()];
        for (int i = 0; i < r.length; i++) r[i] = ids.get(i);
        return r;
    }

    private static String low(String s) {
        return Normalizer.normalize(s.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    static int digiByName(String n) {
        String q = low(n).replace(" ", "");
        for (Data.Digi g : Data.digis) if (low(g.name).replace(" ", "").equals(q)) return g.id;
        return -1;
    }

    private void setBg(String name) {
        bgName = name;
        bg = null; fxBg = null;
        if (low(name).equals("negro")) return;
        bg = Data.bitmap(getContext(), "tales/fondos/" + low(name).replace(" ", "_") + ".png");
        if (bg != null) return;
        fxBg = StoryFx.kind(low(name));
        if (fxBg != null) return;
        for (int i = 0; i < Data.areas.size(); i++) if (low(Data.areas.get(i).name).contains(low(name))) { bg = Data.areaBg(getContext(), i); return; }
        try { int i = Integer.parseInt(name.trim()); bg = Data.areaBg(getContext(), i); } catch (NumberFormatException ignored) { }
    }

    // ------------------------------------------------------------------ dibujo
    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        int W = getWidth(), H = getHeight();
        if (holdUntil > 0 && now >= holdUntil) { holdUntil = 0; title = null; effect = null; next(); }
        c.drawColor(0xFF000000);
        // temblor del efecto
        c.save();
        long ee = now - effectAt;
        long shk = "temblor".equals(effect) ? 650 : 420;
        if (effect != null && !"flash".equals(effect) && !"despertar".equals(effect) && ee < shk && !Fx.reduceShake(getContext())) {
            float k = 1 - ee / (float) shk, a = ("temblor".equals(effect) ? 16 : 12) * d * k;
            c.translate((float) (Math.random() - 0.5) * 2 * a, (float) (Math.random() - 0.5) * 2 * a);
        }
        if (fxBg != null) StoryFx.draw(c, fxBg, W, H, now, d);
        if (bg != null) {
            float sc = Math.max(W / (float) bg.getWidth(), H / (float) bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            c.drawBitmap(bg, null, new RectF((W - bw) / 2, (H - bh) / 2, (W + bw) / 2, (H + bh) / 2), px);
            p.setStyle(Paint.Style.FILL); p.setColor(0x33000000); c.drawRect(0, 0, W, H, p);
        }
        float boxTop = H * (W > H ? 0.64f : 0.70f);                  // en horizontal la caja ocupa algo mas de alto
        for (int i = 0; i < 3; i++) if (slot[i] != null && slotBust[i]) drawBust(c, i, W, H, boxTop, now);     // los bustos detras
        for (int pass = 0; pass < 2; pass++)                          // quien habla, delante
            for (int i = 0; i < 3; i++) if (slot[i] != null && !slotBust[i] && speaks(i) == (pass == 1)) drawChar(c, i, W, H, boxTop, now);
        if (title == null && !"despertar".equals(effect)) drawBox(c, W, H, boxTop, now);
        c.restore();
        if ("despertar".equals(effect)) drawEyes(c, W, H, ee);
        // destello del golpe
        if (effect != null && ("golpe".equals(effect) || "flash".equals(effect)) && ee < 380) {
            float k = 1 - ee / 380f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(((int) ((Fx.reduceFlash(getContext()) ? 90 : 255) * k) << 24) | 0xFFFFFF);
            c.drawRect(0, 0, W, H, p);
        }
        if (title != null) drawTitle(c, W, H, now);
        drawButtons(c, W);
        lastFrame = now;
        if (!choices.isEmpty()) drawChoices(c, W, H);
        if (showLog) drawLog(c, W, H);
        // avance automatico
        if (auto && holdUntil == 0 && choices.isEmpty() && !ended && !waitingBattle && !waitingCine && typedAll(now) && now - lineAt > typeMs() + 1300 + text.length() * 25L) next();
        postInvalidateOnAnimation();
    }

    private long typeMs() { return text.length() * 1000L / CPS; }
    private boolean typedAll(long now) { return now - lineAt >= typeMs(); }

    /** Despertar: parpados que se abren a medias, se cierran y se abren del todo, con algo de neblina blanca. */
    private void drawEyes(Canvas c, int W, int H, long e) {
        float o;
        if (e < 500) o = 0;
        else if (e < 900) o = 0.35f * ease((e - 500) / 400f);
        else if (e < 1150) o = 0.35f - 0.30f * ease((e - 900) / 250f);
        else if (e < 1850) o = 0.05f + 0.95f * ease((e - 1150) / 700f);
        else o = 1;
        float half = H / 2f * (1 - o), soft = 40 * d;
        p.setStyle(Paint.Style.FILL);
        p.setColor(((int) (150 * (1 - o)) << 24) | 0xFFFFFF); c.drawRect(0, 0, W, H, p);   // neblina
        p.setColor(0xFF000000);
        c.drawRect(0, 0, W, half, p); c.drawRect(0, H - half, W, H, p);
        if (o < 1) {
            p.setShader(new android.graphics.LinearGradient(0, half, 0, half + soft, 0xFF000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, half, W, half + soft, p);
            p.setShader(new android.graphics.LinearGradient(0, H - half, 0, H - half - soft, 0xFF000000, 0x00000000, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, H - half - soft, W, H - half, p);
            p.setShader(null);
        }
    }

    private static float ease(float f) { f = Math.max(0, Math.min(1, f)); return f * f * (3 - 2 * f); }

    /** Titulo del capitulo: fundido a negro con el nombre en grande. */
    private void drawTitle(Canvas c, int W, int H, long now) {
        long e = now - titleAt, tot = holdUntil - titleAt;
        float a = e < 500 ? e / 500f : e > tot - 500 ? Math.max(0, (tot - e) / 500f) : 1;
        p.setStyle(Paint.Style.FILL); p.setColor(0xFF000000); c.drawRect(0, 0, W, H, p);
        String s = title.toUpperCase();
        t.setTextAlign(Paint.Align.CENTER); t.setStyle(Paint.Style.FILL); t.setTextSize(34 * d);
        float tw = t.measureText(s);
        if (tw > W * 0.86f) { t.setTextSize(34 * d * W * 0.86f / tw); tw = t.measureText(s); }
        int ac = Theme.ACCENT & 0xFFFFFF;
        for (int g = 3; g >= 1; g--) {                                 // brillo detras de las letras
            t.setStyle(Paint.Style.STROKE); t.setStrokeWidth(g * 4 * d); t.setColor(((int) (40 * a / g) << 24) | ac);
            c.drawText(s, W / 2f, H * 0.47f, t);
        }
        t.setStyle(Paint.Style.FILL); t.setColor(((int) (255 * a) << 24) | 0xFFFFFF);
        c.drawText(s, W / 2f, H * 0.47f, t);
        float lw = tw * 0.5f * Math.min(1, e / 900f);
        p.setColor(((int) (220 * a) << 24) | ac);
        c.drawRect(W / 2f - lw, H * 0.47f + 14 * d, W / 2f + lw, H * 0.47f + 16 * d, p);
    }

    private static final java.util.WeakHashMap<Bitmap, Bitmap> alphas = new java.util.WeakHashMap<>();
    private final Paint glowP = new Paint(Paint.FILTER_BITMAP_FLAG);

    /** Personaje en grande de medio cuerpo (lo de arriba del sprite) que brilla alrededor cuando habla. */
    private void drawBust(Canvas c, int i, int W, int H, float boxTop, long now) {
        int id = digiByName(slot[i]);
        if (id < 0) { drawChar(c, i, W, H, boxTop, now); return; }
        Bitmap b = Data.frame(getContext(), id, "idle", now);
        if (b == null) b = Data.sprite(getContext(), id);
        if (b == null) return;
        int[] bb = Data.bbox(b);
        float visW = bb[2] - bb[0] + 1, visH = bb[3] - bb[1] + 1;
        float areaTop = H * 0.08f, areaH = boxTop + 14 * d - areaTop;
        float sc = Math.min(areaH / (visH * 0.62f), W * 1.05f / visW);
        float k = Math.min(1, (now - slotAt[i]) / 450f), ek = 1 - (1 - k) * (1 - k);
        float cx = W * (i == 0 ? 0.32f : i == 1 ? 0.5f : 0.68f);
        float left = cx - (bb[0] + bb[2] + 1) / 2f * sc, top = areaTop - bb[1] * sc + (1 - ek) * 30 * d;
        boolean talking = speaks(i), dim = !speaker.isEmpty() && !talking;
        c.save();
        c.clipRect(0, 0, W, boxTop + 16 * d);
        // brillo alrededor: la silueta en color claro desplazada en 8 direcciones (mas fuerte y palpitante al hablar)
        Bitmap a = alphas.get(b);
        if (a == null) { a = b.extractAlpha(); alphas.put(b, a); }
        float pulse = talking ? 0.65f + 0.35f * (float) Math.sin(now / 150.0) : 0.22f + 0.08f * (float) Math.sin(now / 700.0);
        if (dim) pulse *= 0.5f;
        for (int g = 2; g >= 1; g--) {
            float r = g * 3.2f * d * (talking ? 1.2f : 0.8f);
            glowP.setColor(((int) (ek * 150 * pulse / g) << 24) | 0xCDEBFF);
            for (int q = 0; q < 8; q++) {
                double ang = q * Math.PI / 4;
                float ox = (float) Math.cos(ang) * r, oy = (float) Math.sin(ang) * r;
                c.drawBitmap(a, null, new RectF(left + ox, top + oy, left + b.getWidth() * sc + ox, top + b.getHeight() * sc + oy), glowP);
            }
        }
        Paint pp = new Paint(px);
        pp.setAlpha((int) (255 * ek));
        if (dim) { ColorMatrix m = new ColorMatrix(); m.setScale(0.55f, 0.55f, 0.6f, 1); pp.setColorFilter(new ColorMatrixColorFilter(m)); }
        Data.draw(c, b, new RectF(left, top, left + b.getWidth() * sc, top + b.getHeight() * sc), pp);
        // chispas al hablar
        if (talking) {
            float bx0 = left + bb[0] * sc, bx1 = left + (bb[2] + 1) * sc, by0 = top + bb[1] * sc;
            p.setStyle(Paint.Style.FILL);
            for (int q = 0; q < 7; q++) {
                float ph = (now / 900f + q * 0.37f) % 1f;
                float sx = bx0 + (bx1 - bx0) * ((q * 0.618f) % 1f), sy = by0 + (boxTop - by0) * (1 - ph);
                float s = (1.5f + 2.5f * (float) Math.sin(ph * Math.PI)) * d;
                p.setColor(((int) (220 * Math.sin(ph * Math.PI)) << 24) | 0xE6F6FF);
                c.drawRect(sx - s, sy - d * 0.6f, sx + s, sy + d * 0.6f, p);
                c.drawRect(sx - d * 0.6f, sy - s, sx + d * 0.6f, sy + s, p);
            }
        }
        c.restore();
    }

    private final float[] faceCur = {1, 1, 1};
    private long lastFrame;

    /** Hacia donde mira el de la posicion i: hacia quien habla si es otro; si no, hacia el centro (1 derecha, -1 izquierda). */
    private int faceTarget(int i) {
        for (int j = 0; j < 3; j++) if (j != i && speaks(j)) return j > i ? 1 : -1;
        return i == 2 ? -1 : 1;
    }

    /**
     * Retrato estilo Doki Doki: grande a un lado, con los pies tras la caja de texto; se gira (con un pequeño
     * aplastamiento) hacia quien habla, da un saltito al empezar a hablar, respira un poco y brilla mientras habla.
     * Los retratos se dibujan mirando a la derecha; si miran a la izquierda se voltean.
     */
    private final java.util.HashMap<String, List<Bitmap>> poseFrames = new java.util.HashMap<>();

    /** Fotogramas de una pose (nombre_pose_0.png, _1...); vacio si no hay. */
    private List<Bitmap> frames(String who, String pose) {
        String key = low(who).replace(" ", "_") + "_" + pose;
        List<Bitmap> l = poseFrames.get(key);
        if (l == null) {
            l = new ArrayList<>();
            for (int k = 0; k < 16; k++) { Bitmap b = Data.bitmap(getContext(), "tales/personajes/" + key + "_" + k + ".png"); if (b == null) break; l.add(b); }
            poseFrames.put(key, l);
        }
        return l;
    }

    /** Retrato base (para medir): el primer fotograma de la pose normal, o nombre.png. */
    private Bitmap portrait(String who) {
        if (who == null) return null;
        List<Bitmap> l = frames(who, "normal");
        if (!l.isEmpty()) return l.get(0);
        return Data.bitmap(getContext(), "tales/personajes/" + low(who).replace(" ", "_") + ".png");
    }

    /** El fotograma que toca: la pose actual animada en vaiven (0,1,2,1,0...), cada 260 ms. */
    private Bitmap portraitFrame(int i, long now) {
        List<Bitmap> l = frames(slot[i], slotPose[i]);
        if (l.isEmpty()) l = frames(slot[i], "normal");
        if (l.isEmpty()) return portrait(slot[i]);
        int n = l.size();
        if (n == 1) return l.get(0);
        int per = 2 * n - 2, t = (int) ((now / 260) % per);
        return l.get(t < n ? t : per - t);
    }

    /** Donde esta la cintura en los retratos (fraccion de su alto desde arriba): se ven de cintura para arriba. */
    private static final float WAIST = 0.55f;

    /** Escala de un retrato: de la cabeza a la cintura ~27% de la pantalla (sin pasarse de ancho); entera si es pixel art. */
    private float portraitScale(Bitmap face, int W, int H) {
        boolean land = W > H;                                          // en horizontal: mas grandes respecto al alto
        float sc = H * (land ? 0.50f : 0.27f) / (face.getHeight() * WAIST);
        float maxW = W * (land ? 0.34f : 0.72f);
        if (face.getWidth() * sc > maxW) sc = maxW / face.getWidth();
        if (sc >= 2 && face.getHeight() < 400) sc = (float) Math.floor(sc);
        return sc;
    }

    /** La cintura de todos (retratos y la Sombra) a la misma altura, justo tras el borde de la caja de texto. */
    private float waistY(float boxTop, int H) { return boxTop + H * 0.03f; }

    private void drawPortrait(Canvas c, int i, Bitmap face, Bitmap base, int W, int H, float boxTop, long now, boolean talking, boolean dim) {
        float sc = portraitScale(base, W, H);                         // todas las poses a la misma escala
        float pw = face.getWidth() * sc, ph = face.getHeight() * sc;
        float cx = W * (i == 0 ? 0.24f : i == 1 ? 0.5f : 0.76f);          // separados hacia los lados
        float k = Math.min(1, (now - slotAt[i]) / 380f), ek = 1 - (1 - k) * (1 - k);
        float slide = (1 - ek) * 46 * d * (i == 2 ? 1 : i == 0 ? -1 : 0);
        float rise = i == 1 ? (1 - ek) * 30 * d : 0;
        // giro suave hacia el objetivo
        float dt = Math.min(50, now - lastFrame) / 140f, tgt = faceTarget(i);
        if (faceCur[i] < tgt) faceCur[i] = Math.min(tgt, faceCur[i] + dt * 2);
        else if (faceCur[i] > tgt) faceCur[i] = Math.max(tgt, faceCur[i] - dt * 2);
        float fx = Math.abs(faceCur[i]) < 0.12f ? Math.signum(faceCur[i] == 0 ? 1 : faceCur[i]) * 0.12f : faceCur[i];
        long el = now - lineAt;
        float hop = talking && el < 300 ? (float) Math.sin(Math.PI * el / 300.0) * 15 * d : 0;   // saltito al hablar
        long pe = now - poseAt[i];
        if (pe < 220) hop += (float) Math.sin(Math.PI * pe / 220.0) * 10 * d;                      // y otro al cambiar de pose
        float breathe = (float) Math.sin(now / 750.0 + i * 1.7) * 1.3f * d;
        float bottom = waistY(boxTop, H) + ph * (1 - WAIST) + breathe - hop + rise;
        c.save();
        c.translate(cx + slide, 0);
        c.scale(fx, 1);
        RectF dst = new RectF(-pw / 2, bottom - ph, pw / 2, bottom);
        if (talking || ek < 1) {                                      // brillo alrededor (al hablar, palpitando)
            Bitmap a = alphas.get(face);
            if (a == null) { a = face.extractAlpha(); alphas.put(face, a); }
            float pulse = talking ? 0.65f + 0.35f * (float) Math.sin(now / 150.0) : 0;
            for (int g = 2; g >= 1 && pulse > 0; g--) {
                float r = g * 3.4f * d;
                glowP.setColor(((int) (ek * 160 * pulse / g) << 24) | 0xD6EEFF);
                for (int q = 0; q < 8; q++) {
                    double ang = q * Math.PI / 4;
                    float ox = (float) Math.cos(ang) * r / Math.abs(fx), oy = (float) Math.sin(ang) * r;
                    c.drawBitmap(a, null, new RectF(dst.left + ox, dst.top + oy, dst.right + ox, dst.bottom + oy), glowP);
                }
            }
        }
        Paint pp = new Paint(px);
        pp.setAlpha((int) (255 * ek));
        if (dim) { ColorMatrix m = new ColorMatrix(); m.setScale(0.6f, 0.6f, 0.65f, 1); pp.setColorFilter(new ColorMatrixColorFilter(m)); }
        pp.setFilterBitmap(face.getHeight() >= 400);
        c.drawBitmap(face, null, dst, pp);
        c.restore();
    }

    private void drawChar(Canvas c, int i, int W, int H, float boxTop, long now) {
        String who = slot[i];
        float cx = W * (i == 0 ? 0.24f : i == 1 ? 0.5f : 0.76f);
        float k = Math.min(1, (now - slotAt[i]) / 280f);               // entra con un fundido y un pequeño deslizamiento
        float slide = (1 - k) * 24 * d * (i == 2 ? 1 : -1);
        boolean talking = speaks(i);
        boolean dim = !speaker.isEmpty() && !talking;
        Bitmap face = portrait(who);
        if (face != null) { drawPortrait(c, i, portraitFrame(i, now), face, W, H, boxTop, now, talking, dim); return; }
        if (low(who).equals("sombra")) {                                // la Sombra: aparece despacio, difuminada
            float ks = Math.min(1, (now - slotAt[i]) / 1800f);
            // a la misma escala que el retrato que haya en pantalla: de la cabeza a la cintura mide lo mismo
            float upper = H * 0.36f;
            for (int j = 0; j < 3; j++) { Bitmap f = j != i ? portrait(slot[j]) : null; if (f != null) { upper = f.getHeight() * WAIST * portraitScale(f, W, H); break; } }
            float g = upper * 0.78f / 28f;                              // algo mas pequeña que el retrato (cintura en la fila 28 de 43)
            float sx = W * (i == 0 ? 0.24f : i == 1 ? 0.5f : 0.76f);
            boolean flip = sx < W * 0.5f;                                // la Sombra mira a la izquierda: a la izquierda, se gira hacia los demas
            if (flip) { c.save(); c.scale(-1, 1, sx, 0); }
            ShadowFx.draw(c, sx, waistY(boxTop, H) + 9 * g, 43 * g, now, (int) (255 * ks * (dim ? 0.7f : 1)), (1 - ks) * 12 * d, false);
            if (flip) c.restore();
            return;
        }
        Paint pp = new Paint(px);
        pp.setAlpha((int) (255 * k));
        if (dim) { ColorMatrix m = new ColorMatrix(); m.setScale(0.55f, 0.55f, 0.6f, 1); pp.setColorFilter(new ColorMatrixColorFilter(m)); }
        int id = digiByName(who);
        if (id >= 0) {
            Bitmap b = Data.frame(getContext(), id, "idle", now + i * 300L);
            if (b == null) b = Data.sprite(getContext(), id);
            if (b == null) return;
            Data.Placed pl = Data.place(getContext(), id, b, cx + slide, boxTop + 8 * d, H * 0.17f);
            c.save();
            boolean faceRight = i == 0 || (i == 1 && Data.facesRight(id));
            if (faceRight != Data.facesRight(id)) c.scale(-1, 1, cx + slide, 0);
            if (talking) c.translate(0, -(float) Math.abs(Math.sin(now / 160.0)) * 2 * d);   // salta un poco al hablar
            Data.draw(c, b, pl.dst, pp);
            c.restore();
            return;
        }
        // humano sin retrato: una silueta
        float h = H * 0.55f;
        {
            float top = boxTop + H * 0.08f - h, w = h * 0.42f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (k * (dim ? 150 : 220)) << 24) | 0x0A0F1A);
            c.drawCircle(cx + slide, top + w * 0.42f, w * 0.34f, p);                       // cabeza
            c.drawRoundRect(new RectF(cx + slide - w / 2, top + w * 0.8f, cx + slide + w / 2, boxTop + H * 0.08f), w * 0.3f, w * 0.3f, p);   // cuerpo
        }
    }

    private int blipN; private long blipAt;

    /** Nombre del jugador: el de su cuenta (o "Tú" si no ha entrado). */
    private String playerName() {
        String n = Cloud.name(getContext());
        return n == null || n.trim().isEmpty() ? "Tú" : n.trim();
    }

    private void drawBox(Canvas c, int W, int H, float top, long now) {
        float m = 10 * d, mx = W > H ? Math.max(10 * d, W * 0.07f) : m;     // en horizontal, caja centrada (no de lado a lado)
        RectF r = new RectF(mx, top, W - mx, H - m);
        p.setStyle(Paint.Style.FILL); p.setColor(0xE60C1220); c.drawRoundRect(r, 14 * d, 14 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor((Theme.ACCENT & 0xFFFFFF) | 0xAA000000); c.drawRoundRect(r, 14 * d, 14 * d, p);
        // nombre
        boolean me = low(speaker).equals("yo");
        if (!speaker.isEmpty()) {                                         // el protagonista lleva el nombre de la cuenta
            String who = me ? playerName() : speaker;
            t.setTextSize(15 * d);
            float nw = t.measureText(who) + 26 * d;
            RectF nr = new RectF(mx + 14 * d, top - 16 * d, mx + 14 * d + nw, top + 14 * d);
            p.setStyle(Paint.Style.FILL); p.setColor(Theme.ACCENT); c.drawRoundRect(nr, 10 * d, 10 * d, p);
            t.setStyle(Paint.Style.FILL); t.setColor(Theme.isLight(Theme.ACCENT) ? 0xFF101010 : 0xFFFFFFFF); t.setTextAlign(Paint.Align.LEFT);
            c.drawText(who, nr.left + 13 * d, nr.centerY() + 5 * d, t);
        }
        // texto que se va escribiendo (con un sonidito por letra)
        int n = ended ? text.length() : (int) Math.min(text.length(), (now - lineAt) * CPS / 1000);
        if (n < blipN) blipN = 0;
        if (n > blipN) {
            char ch = text.charAt(n - 1);
            if (!ended && Character.isLetterOrDigit(ch) && now - blipAt > 28) { Sfx.blip(getContext()); blipAt = now; }
            blipN = n;
        }
        t.setTextSize(16 * d); t.setStyle(Paint.Style.FILL); t.setColor(0xFFF2F4FA); t.setTextAlign(speaker.isEmpty() && ended ? Paint.Align.CENTER : Paint.Align.LEFT);
        float tx = ended ? W / 2f : r.left + 18 * d, ty = top + (speaker.isEmpty() ? 30 : 36) * d, lh = 22 * d, maxW = r.width() - 36 * d;
        if (!speaker.isEmpty() || !ended) t.setTextAlign(Paint.Align.LEFT);
        if (speaker.isEmpty() && !ended) t.setColor(0xFFCFD6E6);                            // la narracion algo mas apagada
        for (int i = 0; i < 3; i++) if (speaks(i) && low(slot[i]).equals("sombra")) t.setColor(0xFFD2A6FF);   // la Sombra habla en morado
        for (String row : wrap(text.substring(0, n), maxW)) { c.drawText(row, tx, ty, t); ty += lh; }
        // indicador de "toca para seguir"
        if ((typedAll(now) || ended) && choices.isEmpty() && !waitingBattle && (now / 400) % 2 == 0) {
            float ix = r.right - 22 * d, iy = r.bottom - 16 * d;
            Path tri = new Path(); tri.moveTo(ix - 6 * d, iy - 6 * d); tri.lineTo(ix + 6 * d, iy - 6 * d); tri.lineTo(ix, iy + 2 * d); tri.close();
            p.setStyle(Paint.Style.FILL); p.setColor(Theme.ACCENT); c.drawPath(tri, p);
        }
        if (waitingBattle) {
            t.setTextAlign(Paint.Align.RIGHT); t.setTextSize(12 * d); t.setColor(Theme.ACCENT);
            c.drawText("Toca para pelear", r.right - 16 * d, r.bottom - 12 * d, t);
        }
    }

    private List<String> wrap(String s, float maxW) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String w : s.split(" ")) {
            String test = cur.length() == 0 ? w : cur + " " + w;
            if (t.measureText(test) > maxW && cur.length() > 0) { out.add(cur.toString()); cur = new StringBuilder(w); }
            else cur = new StringBuilder(test);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private void drawButtons(Canvas c, int W) {
        float s = 30 * d, y = 10 * d;
        rClose.set(W - s - 10 * d, y, W - 10 * d, y + s);
        rAuto.set(rClose.left - 62 * d, y, rClose.left - 8 * d, y + s);
        rLog.set(rAuto.left - 54 * d, y, rAuto.left - 8 * d, y + s);
        smallBtn(c, rLog, "LOG", showLog);
        smallBtn(c, rAuto, "AUTO", auto);
        p.setStyle(Paint.Style.FILL); p.setColor(0x99000000); c.drawRoundRect(rClose, 9 * d, 9 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f * d); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(0xFFFFFFFF);
        c.drawLine(rClose.left + 9 * d, rClose.top + 9 * d, rClose.right - 9 * d, rClose.bottom - 9 * d, p);
        c.drawLine(rClose.right - 9 * d, rClose.top + 9 * d, rClose.left + 9 * d, rClose.bottom - 9 * d, p);
    }

    private void smallBtn(Canvas c, RectF r, String s, boolean on) {
        p.setStyle(Paint.Style.FILL); p.setColor(on ? Theme.ACCENT : 0x99000000); c.drawRoundRect(r, 9 * d, 9 * d, p);
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(11 * d); t.setStyle(Paint.Style.FILL); t.setColor(on && Theme.isLight(Theme.ACCENT) ? 0xFF101010 : 0xFFFFFFFF);
        c.drawText(s, r.centerX(), r.centerY() + 4 * d, t);
    }

    private void drawChoices(Canvas c, int W, int H) {
        p.setStyle(Paint.Style.FILL); p.setColor(0x88000000); c.drawRect(0, 0, W, H * (W > H ? 0.64f : 0.70f), p);
        rChoice.clear();
        float bw = Math.min(W - 40 * d, 340 * d), bh = 46 * d, gap = 12 * d;
        float y = H * (W > H ? 0.32f : 0.36f) - (choices.size() * (bh + gap)) / 2;
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(15 * d);
        for (String[] o : choices) {
            RectF r = new RectF(W / 2f - bw / 2, y, W / 2f + bw / 2, y + bh);
            rChoice.add(r);
            p.setStyle(Paint.Style.FILL); p.setColor(0xEE141C2E); c.drawRoundRect(r, 12 * d, 12 * d, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(Theme.ACCENT); c.drawRoundRect(r, 12 * d, 12 * d, p);
            t.setColor(0xFFFFFFFF); c.drawText(o[0], r.centerX(), r.centerY() + 5 * d, t);
            y += bh + gap;
        }
    }

    private void drawLog(Canvas c, int W, int H) {
        p.setStyle(Paint.Style.FILL); p.setColor(0xF2060A14); c.drawRect(0, 0, W, H, p);
        t.setTextAlign(Paint.Align.LEFT); t.setTextSize(14 * d); t.setStyle(Paint.Style.FILL);
        float y = H - 24 * d, lh = 20 * d, maxW = W - 36 * d;
        for (int i = log.size() - 1; i >= 0 && y > 60 * d; i--) {
            List<String> rows = wrap(log.get(i), maxW);
            for (int k = rows.size() - 1; k >= 0 && y > 60 * d; k--) { t.setColor(i == log.size() - 1 ? 0xFFFFFFFF : 0xFFAAB4C8); c.drawText(rows.get(k), 18 * d, y, t); y -= lh; }
            y -= 8 * d;
        }
        t.setTextAlign(Paint.Align.CENTER); t.setTextSize(13 * d); t.setColor(Theme.ACCENT);
        c.drawText("Toca para volver", W / 2f, 34 * d, t);
    }

    // ------------------------------------------------------------------ toques
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return true;
        float x = e.getX(), y = e.getY();
        if (rClose.contains(x, y)) { save(); host.close(); return true; }
        if (holdUntil > 0) {                         // el titulo se puede saltar; el golpe no
            if (title != null) { holdUntil = 0; title = null; next(); }
            return true;
        }
        if (showLog) { showLog = false; return true; }
        if (rLog.contains(x, y)) { showLog = true; Sfx.tab(getContext()); return true; }
        if (rAuto.contains(x, y)) { auto = !auto; Sfx.tab(getContext()); return true; }
        if (!choices.isEmpty()) {
            for (int i = 0; i < rChoice.size(); i++) if (rChoice.get(i).contains(x, y)) {
                String label = choices.get(i)[1];
                log.add("» " + choices.get(i)[0]);
                Sfx.ok(getContext());
                choices.clear();
                if (!label.isEmpty()) jump(label);
                next();
                return true;
            }
            return true;
        }
        if (ended) {
            if (nextChapter != null) {                // siguiente capitulo
                chapter = nextChapter; nextChapter = null; ended = false;
                load(chapter); pos = 0; setBg("negro");
                for (int i = 0; i < 3; i++) slot[i] = null;
                next();
            } else host.close();
            return true;
        }
        if (waitingBattle) {                         // has salido del combate sin acabarlo: volver a pelear
            pos--; next();
            return true;
        }
        long now = SystemClock.uptimeMillis();
        if (!typedAll(now)) { lineAt = now - typeMs(); blipN = text.length(); }   // primer toque: muestra la frase entera (sin el traqueteo)
        else next();
        return true;
    }
}
