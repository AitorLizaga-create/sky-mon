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
 *   @sale izquierda Agumon           (izquierda, centro o derecha; un Digimon por su nombre o un humano:
 *   @sale derecha Taichi              su retrato es tales/personajes/taichi.png; si no esta, sale su silueta)
 *   @quita Taichi                    (o "@quita todos")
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
 * El progreso se guarda solo (linea, fondo y quien esta en pantalla).
 */
public class StoryView extends View {
    interface Host {
        void battle(int[] allies, int[] enemies, Bitmap bg, TalesView.ResultListener onResult);
        void close();
    }

    private static final String CHAPTER = "cap1";
    private static final int CPS = 42;                       // letras por segundo

    private final Host host;
    private final float d;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), px = new Paint();
    private final List<String> lines = new ArrayList<>();
    private final SharedPreferences prefs;

    // estado
    private int pos;
    private String bgName = "negro";
    private Bitmap bg;
    private final String[] slot = new String[3];             // izquierda, centro, derecha
    private final long[] slotAt = new long[3];
    private String speaker = "", text = "";
    private long lineAt;
    private boolean ended, auto, showLog, waitingBattle;
    private final List<String[]> choices = new ArrayList<>(); // {texto, etiqueta}
    private final List<String> log = new ArrayList<>();
    private final RectF rClose = new RectF(), rAuto = new RectF(), rLog = new RectF();
    private final List<RectF> rChoice = new ArrayList<>();

    public StoryView(Context c, Host host) {
        super(c);
        this.host = host;
        d = c.getResources().getDisplayMetrics().density;
        prefs = c.getSharedPreferences("skymon", 0);
        px.setFilterBitmap(false); px.setDither(false); px.setAntiAlias(false);
        t.setTypeface(Theme.font());
        load(CHAPTER);
        // continuar donde lo dejaste
        if (CHAPTER.equals(prefs.getString("story_file", ""))) {
            pos = Math.max(0, Math.min(lines.size(), prefs.getInt("story_pos", 0)));
            setBg(prefs.getString("story_bg", "negro"));
            String[] sl = prefs.getString("story_slots", "||").split("\\|", -1);
            for (int i = 0; i < 3 && i < sl.length; i++) slot[i] = sl[i].isEmpty() ? null : sl[i];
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
        prefs.edit().putString("story_file", CHAPTER).putInt("story_pos", pos).putString("story_bg", bgName)
                .putString("story_slots", (slot[0] == null ? "" : slot[0]) + "|" + (slot[1] == null ? "" : slot[1]) + "|" + (slot[2] == null ? "" : slot[2])).apply();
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
                        String who = rest.trim();
                        for (int i = 0; i < 3; i++) if (who.equalsIgnoreCase(slot[i])) slot[i] = null;   // si ya estaba en otro sitio, se mueve
                        slot[s] = who; slotAt[s] = SystemClock.uptimeMillis();
                        break;
                    }
                    case "quita": {
                        String who = l.substring(l.indexOf(' ') + 1).trim();
                        for (int i = 0; i < 3; i++) if ("todos".equalsIgnoreCase(who) || who.equalsIgnoreCase(slot[i])) slot[i] = null;
                        break;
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
                    case "fin": ended = true; speaker = ""; text = "— Fin del capítulo —"; lineAt = SystemClock.uptimeMillis();
                        prefs.edit().remove("story_file").remove("story_pos").apply();
                        invalidate();
                        return;
                }
                continue;
            }
            // frase: "Nombre: texto" o narracion
            int c = l.indexOf(':');
            if (c > 0 && c <= 24 && l.substring(0, c).trim().split("\\s+").length <= 3) {
                speaker = l.substring(0, c).trim(); text = l.substring(c + 1).trim();
            } else { speaker = ""; text = l; }
            log.add((speaker.isEmpty() ? "" : speaker + ": ") + text);
            if (log.size() > 60) log.remove(0);
            lineAt = SystemClock.uptimeMillis();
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
        host.battle(al, en, bg, won -> {
            waitingBattle = false;
            if (!won && loseLabel != null) jump(loseLabel);
            else if (pos < lines.size() && lines.get(pos).toLowerCase().startsWith("@si_pierde")) pos++;
            next();
        });
        pos = battleLine + 1;
        invalidate();
    }

    /** "Agumon, Gabumon" -> ids (siempre 3: repite si hay menos). */
    private int[] team(String s) {
        List<Integer> ids = new ArrayList<>();
        for (String n : s.split(",")) { int id = digiByName(n.trim()); if (id >= 0) ids.add(id); }
        if (ids.isEmpty()) ids.add(0);
        int[] r = new int[3];
        for (int i = 0; i < 3; i++) r[i] = ids.get(i % ids.size());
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
        bg = null;
        if (low(name).equals("negro")) return;
        bg = Data.bitmap(getContext(), "tales/fondos/" + low(name).replace(" ", "_") + ".png");
        if (bg != null) return;
        for (int i = 0; i < Data.areas.size(); i++) if (low(Data.areas.get(i).name).contains(low(name))) { bg = Data.areaBg(getContext(), i); return; }
        try { int i = Integer.parseInt(name.trim()); bg = Data.areaBg(getContext(), i); } catch (NumberFormatException ignored) { }
    }

    // ------------------------------------------------------------------ dibujo
    @Override protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        int W = getWidth(), H = getHeight();
        c.drawColor(0xFF000000);
        if (bg != null) {
            float sc = Math.max(W / (float) bg.getWidth(), H / (float) bg.getHeight());
            float bw = bg.getWidth() * sc, bh = bg.getHeight() * sc;
            c.drawBitmap(bg, null, new RectF((W - bw) / 2, (H - bh) / 2, (W + bw) / 2, (H + bh) / 2), px);
            p.setStyle(Paint.Style.FILL); p.setColor(0x33000000); c.drawRect(0, 0, W, H, p);
        }
        float boxTop = H * 0.70f;
        for (int i = 0; i < 3; i++) if (slot[i] != null) drawChar(c, i, W, H, boxTop, now);
        drawBox(c, W, H, boxTop, now);
        drawButtons(c, W);
        if (!choices.isEmpty()) drawChoices(c, W, H);
        if (showLog) drawLog(c, W, H);
        // avance automatico
        if (auto && choices.isEmpty() && !ended && !waitingBattle && typedAll(now) && now - lineAt > typeMs() + 1300 + text.length() * 25L) next();
        postInvalidateOnAnimation();
    }

    private long typeMs() { return text.length() * 1000L / CPS; }
    private boolean typedAll(long now) { return now - lineAt >= typeMs(); }

    private void drawChar(Canvas c, int i, int W, int H, float boxTop, long now) {
        String who = slot[i];
        float cx = W * (i == 0 ? 0.24f : i == 1 ? 0.5f : 0.76f);
        float k = Math.min(1, (now - slotAt[i]) / 280f);               // entra con un fundido y un pequeño deslizamiento
        float slide = (1 - k) * 24 * d * (i == 2 ? 1 : -1);
        boolean talking = !speaker.isEmpty() && speaker.equalsIgnoreCase(who);
        boolean dim = !speaker.isEmpty() && !talking;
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
        // humano: retrato de tales/personajes/<nombre>.png (si no esta, una silueta)
        Bitmap face = Data.bitmap(getContext(), "tales/personajes/" + low(who).replace(" ", "_") + ".png");
        float h = H * 0.55f;
        if (face != null) {
            float w = face.getWidth() * h / face.getHeight();
            Paint sp = new Paint(pp); sp.setFilterBitmap(face.getHeight() > 300);
            c.drawBitmap(face, null, new RectF(cx + slide - w / 2, boxTop + H * 0.08f - h, cx + slide + w / 2, boxTop + H * 0.08f), sp);
        } else {
            float top = boxTop + H * 0.08f - h, w = h * 0.42f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(((int) (k * (dim ? 150 : 220)) << 24) | 0x0A0F1A);
            c.drawCircle(cx + slide, top + w * 0.42f, w * 0.34f, p);                       // cabeza
            c.drawRoundRect(new RectF(cx + slide - w / 2, top + w * 0.8f, cx + slide + w / 2, boxTop + H * 0.08f), w * 0.3f, w * 0.3f, p);   // cuerpo
        }
    }

    private void drawBox(Canvas c, int W, int H, float top, long now) {
        float m = 10 * d;
        RectF r = new RectF(m, top, W - m, H - m);
        p.setStyle(Paint.Style.FILL); p.setColor(0xE60C1220); c.drawRoundRect(r, 14 * d, 14 * d, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor((Theme.ACCENT & 0xFFFFFF) | 0xAA000000); c.drawRoundRect(r, 14 * d, 14 * d, p);
        // nombre
        if (!speaker.isEmpty()) {
            t.setTextSize(15 * d);
            float nw = t.measureText(speaker) + 26 * d;
            RectF nr = new RectF(m + 14 * d, top - 16 * d, m + 14 * d + nw, top + 14 * d);
            p.setStyle(Paint.Style.FILL); p.setColor(Theme.ACCENT); c.drawRoundRect(nr, 10 * d, 10 * d, p);
            t.setStyle(Paint.Style.FILL); t.setColor(Theme.isLight(Theme.ACCENT) ? 0xFF101010 : 0xFFFFFFFF); t.setTextAlign(Paint.Align.LEFT);
            c.drawText(speaker, nr.left + 13 * d, nr.centerY() + 5 * d, t);
        }
        // texto que se va escribiendo
        int n = ended ? text.length() : (int) Math.min(text.length(), (now - lineAt) * CPS / 1000);
        t.setTextSize(16 * d); t.setStyle(Paint.Style.FILL); t.setColor(0xFFF2F4FA); t.setTextAlign(speaker.isEmpty() && ended ? Paint.Align.CENTER : Paint.Align.LEFT);
        float tx = ended ? W / 2f : r.left + 18 * d, ty = top + (speaker.isEmpty() ? 30 : 36) * d, lh = 22 * d, maxW = r.width() - 36 * d;
        if (!speaker.isEmpty() || !ended) t.setTextAlign(Paint.Align.LEFT);
        if (speaker.isEmpty() && !ended) t.setColor(0xFFCFD6E6);                            // la narracion algo mas apagada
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
        p.setStyle(Paint.Style.FILL); p.setColor(0x88000000); c.drawRect(0, 0, W, H * 0.70f, p);
        rChoice.clear();
        float bw = Math.min(W - 40 * d, 340 * d), bh = 46 * d, gap = 12 * d;
        float y = H * 0.36f - (choices.size() * (bh + gap)) / 2;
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
        if (ended) { host.close(); return true; }
        if (waitingBattle) {                         // has salido del combate sin acabarlo: volver a pelear
            pos--; next();
            return true;
        }
        long now = SystemClock.uptimeMillis();
        if (!typedAll(now)) lineAt = now - typeMs();   // primer toque: muestra la frase entera
        else { Sfx.tap(getContext()); next(); }
        return true;
    }
}
