package com.aitor.skymon;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;

/**
 * Identidad visual de Sky-Mon: temas (fondo, bordes y letras) y marcos pixel art.
 * Todo el interfaz pasa por aqui: los paneles y botones se dibujan como cajas pixeladas con luz arriba y sombra abajo.
 */
final class Theme {
    // fuente pixel de Sky-Mon (res/font/skymon_pixel.ttf); las letras que no tiene (emojis) salen con la del sistema
    private static android.graphics.Typeface font;
    static void initFont(Context c) {
        if (font != null) return;
        try { font = c.getResources().getFont(R.font.skymon_pixel); } catch (Exception e) { font = android.graphics.Typeface.DEFAULT_BOLD; }
    }
    static android.graphics.Typeface font() { return font != null ? font : android.graphics.Typeface.DEFAULT_BOLD; }

    private Theme() { }

    // nombre, fondo, bordes, letras
    static final String[][] PRESETS = {
            {"Noche", "#101828", "#7FE3B0", "#FFFFFF"},
            {"Fuego", "#1C0D0B", "#FF7A3C", "#FFF1E6"},
            {"Bosque", "#0C1A10", "#7FD36B", "#EEFFE8"},
            {"Océano", "#08172A", "#4FC3F7", "#E8F7FF"},
            {"Lavanda", "#15102A", "#B48CFF", "#F3ECFF"},
            {"Oro", "#191307", "#FFD23F", "#FFF8E1"},
            {"Rosa", "#1D0E19", "#FF7AB6", "#FFEAF4"},
            {"Digivice", "#0E0E12", "#E2483F", "#FFFFFF"},
    };
    static final String[] FRAMES = {"Señal", "Pixel", "Doble", "Remaches", "Digivice", "Suave"};

    static int BG = 0xFF101828, CARD = 0xFF1E2A44, BORDER = 0xFF7FE3B0, TEXT = Color.WHITE, TEXT2 = 0xFF9FB3D9,
            ACCENT = 0xFF7FE3B0, DARK = 0xFF0B1222, BTN = 0xFF3B4A6B;
    static String frame = "Pixel";

    static void load(Context c) {
        SharedPreferences p = Game.prefs(c);
        String name = p.getString("theme", "Noche");
        int bg = 0xFF101828, border = 0xFF7FE3B0, text = Color.WHITE;
        if ("Personalizado".equals(name)) {
            bg = p.getInt("th_bg", bg); border = p.getInt("th_border", border); text = autoText(bg);   // letras segun el fondo
        } else for (String[] t : PRESETS) if (t[0].equals(name)) { bg = Color.parseColor(t[1]); border = Color.parseColor(t[2]); text = Color.parseColor(t[3]); }
        set(bg, border, text);
        // marco "Señal" por defecto (una vez se cambia para todos; luego cada uno elige el suyo)
        if (!p.getBoolean("frame_v2", false)) { p.edit().putString("frame", "Señal").putBoolean("frame_v2", true).apply(); }
        frame = p.getString("frame", "Señal");
    }

    static void set(int bg, int border, int text) {
        BG = bg | 0xFF000000; BORDER = border | 0xFF000000; TEXT = text | 0xFF000000;
        CARD = mix(BG, BORDER, 0.10f);
        CARD = mix(CARD, Color.WHITE, 0.04f);
        DARK = mix(BG, Color.BLACK, 0.35f);
        BTN = mix(BG, BORDER, 0.28f);
        TEXT2 = mix(TEXT, BG, 0.36f);
        ACCENT = Math.abs(lum(BORDER) - lum(BG)) < 0.22f ? TEXT : BORDER;   // borde casi igual que el fondo: los resaltados con el color de letra
    }

    /** Luminosidad percibida 0..1. */
    static float lum(int c) { return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f; }
    static boolean isLight(int c) { return lum(c) > 0.55f; }
    /** Fondo oscuro: letras blancas; fondo claro: letras casi negras. */
    static int autoText(int bg) { return isLight(bg) ? 0xFF16161E : Color.WHITE; }

    // paletas del tema personalizado: fondo y borde se combinan como quieras
    static final int[] BG_PALETTE = {0xFF000000, 0xFF101828, 0xFF23252B, 0xFF2A0E14, 0xFF0C1A10, 0xFF08172A, 0xFF1B1030, 0xFF2A1A10,
            0xFF6B7280, 0xFFFFFFFF, 0xFFF4EEDC, 0xFFDDEEFF, 0xFFDDF5E6, 0xFFFFE4EF, 0xFFF3DDB3, 0xFFECE2FF};
    static final int[] BORDER_PALETTE = {0xFF000000, 0xFFFFFFFF, 0xFF7FE3B0, 0xFFE2483F, 0xFFFF7A3C, 0xFFFFD23F, 0xFF9BE15D, 0xFF4FC3F7,
            0xFF3D6BFF, 0xFFB48CFF, 0xFFFF7AB6, 0xFFA0673A, 0xFF8A8F98, 0xFFD4A017};

    static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static int light(int c, float t) { return mix(c, Color.WHITE, t) | (c & 0xFF000000); }
    static int shade(int c, float t) { return mix(c, Color.BLACK, t) | (c & 0xFF000000); }

    /** Color desde tono (0..360) y luz (0..1): el selector "personalizado". */
    static int hsl(float hue, float light) {
        float s = 0.85f;
        float cc = (1 - Math.abs(2 * light - 1)) * s, x = cc * (1 - Math.abs((hue / 60f) % 2 - 1)), m = light - cc / 2;
        float r, g, b;
        if (hue < 60) { r = cc; g = x; b = 0; } else if (hue < 120) { r = x; g = cc; b = 0; } else if (hue < 180) { r = 0; g = cc; b = x; }
        else if (hue < 240) { r = 0; g = x; b = cc; } else if (hue < 300) { r = x; g = 0; b = cc; } else { r = cc; g = 0; b = x; }
        return Color.rgb((int) ((r + m) * 255), (int) ((g + m) * 255), (int) ((b + m) * 255));
    }

    static float[] toHsl(int c) {
        float[] hsv = new float[3];
        Color.colorToHSV(c, hsv);
        float l = (Color.red(c) + Color.green(c) + Color.blue(c)) / (3f * 255f);
        return new float[]{hsv[0], l};
    }

    /**
     * Caja pixel art. Es un GradientDrawable para que todo el codigo que ya usa round()/setStroke() siga valiendo,
     * pero se dibuja a mano: esquinas en escalon, luz arriba, sombra abajo y el marco elegido.
     */
    static final class Box extends GradientDrawable {
        private int fill, stroke = 0, strokeW = -1;
        private final float u;                // tamano de un "pixel" del marco
        private final boolean card;           // paneles grandes: llevan el marco del tema
        private boolean oval;
        private final Paint p = new Paint();

        Box(int fill, float d, boolean card) {
            this.fill = fill; this.u = Math.max(2, Math.round(2.5f * d)); this.card = card;
            super.setColor(fill);
        }

        @Override public void setColor(int c) { fill = c; super.setColor(c); invalidateSelf(); }
        @Override public void setStroke(int w, int c) { strokeW = w; stroke = c; super.setStroke(w, c); invalidateSelf(); }
        @Override public void setShape(int shape) { oval = shape == OVAL; super.setShape(shape); }

        private void rect(Canvas c, float l, float t, float r, float b, int col) { p.setColor(col); c.drawRect(l, t, r, b, p); }

        // ---- marco "Señal": esquinas cortadas en diagonal, borde fino, escuadras y puntos de acento (inspirado en
        //      interfaces de terminal pixel art; dibujado aqui, sin imagenes)
        private final Runnable tick = this::invalidateSelf;
        private final android.graphics.Path path = new android.graphics.Path();
        private void chamfer(float L, float T, float R, float B, float k) {
            path.reset();
            path.moveTo(L + k, T); path.lineTo(R, T); path.lineTo(R, B - k); path.lineTo(R - k, B); path.lineTo(L, B); path.lineTo(L, T + k); path.close();
        }
        private void drawSignal(Canvas c, Rect bd) {
            float L = bd.left, T = bd.top, R = bd.right, B = bd.bottom, w = R - L, h = B - T;
            boolean small = w < 14 * u || h < 10 * u;
            float k = small ? 2 * u : 3 * u;                                   // tamano del corte de las esquinas
            boolean framed = card && strokeW < 0;                              // panel del tema
            int accent = strokeW > 0 ? stroke : framed ? ACCENT : light(fill, 0.35f);
            int edge = framed ? mix(BORDER, BG, 0.55f) : strokeW > 0 ? stroke : light(fill, 0.25f);
            p.setAntiAlias(false);
            // sombra dura abajo a la derecha
            p.setColor(shade(BG, 0.45f) & 0x00FFFFFF | 0x99000000);
            chamfer(L + u, T + u, R, B, k); c.drawPath(path, p);
            // relleno
            p.setStyle(Paint.Style.FILL); p.setColor(fill);
            chamfer(L, T, R - u, B - u, k); c.drawPath(path, p);
            if (Color.alpha(fill) > 40) {                                     // luz fina arriba (linea interior)
                p.setColor(light(fill, 0.14f));
                c.drawRect(L + k + u, T + 2 * u, R - 3 * u, T + 2.5f * u, p);
            }
            // reflejo que cruza los paneles y botones medianos/grandes
            if (w >= 18 * u && h >= 9 * u && Color.alpha(fill) > 40) {
                chamfer(L, T, R - u, B - u, k);
                long next = shine(c, path, L, T, R - u, B - u, u, (int) (L * 7 + T * 13 + w), p);
                unscheduleSelf(tick);
                scheduleSelf(tick, android.os.SystemClock.uptimeMillis() + next);
            }
            // borde fino siguiendo el corte
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u); p.setColor(edge);
            chamfer(L + u / 2, T + u / 2, R - u * 1.5f, B - u * 1.5f, k); c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            if (small) { rect(c, R - 3 * u, T + u * 1.5f, R - 2 * u, T + 2.5f * u, accent); return; }
            // escuadras de acento en las esquinas sin cortar (arriba-derecha y abajo-izquierda)
            float a = Math.min(4 * u, Math.min(w, h) * 0.18f), i = 2 * u;
            rect(c, R - u - i - a, T + i, R - u - i, T + i + u, accent);
            rect(c, R - u - i - u, T + i, R - u - i, T + i + a, accent);
            rect(c, L + i, B - u - i - u, L + i + a, B - u - i, accent);
            rect(c, L + i, B - u - i - a, L + i + u, B - u - i, accent);
            // puntos de acento junto a los cortes
            rect(c, L + k + u, T + u * 0.5f, L + k + 2.5f * u, T + 1.5f * u, accent);
            rect(c, R - k - 3.5f * u, B - 2f * u, R - k - 2f * u, B - u, accent);
        }

        @Override public void draw(Canvas c) {
            if (!oval && "Señal".equals(frame)) {
                Rect bd = getBounds();
                if (bd.width() >= 4 * u && bd.height() >= 4 * u) { drawSignal(c, bd); return; }
            }
            if (oval || "Suave".equals(frame)) { if (!oval && card && strokeW < 0) super.setStroke(Math.round(u * 0.8f), BORDER); super.draw(c); return; }
            Rect bd = getBounds();
            float L = bd.left, T = bd.top, R = bd.right, B = bd.bottom, w = R - L, h = B - T;
            if (w < 4 * u || h < 4 * u) { super.draw(c); return; }
            int a = Color.alpha(fill);
            int line = strokeW > 0 ? stroke : card ? BORDER : shade(fill, 0.45f);
            boolean thick = card && "Digivice".equals(frame);
            float k = thick ? 2 * u : u;                       // grosor del borde
            // relleno con esquinas recortadas
            rect(c, L + 2 * u, T + u, R - 2 * u, B - u, fill);
            rect(c, L + u, T + 2 * u, R - u, B - 2 * u, fill);
            if (a > 40) {
                rect(c, L + 2 * u, T + k, R - 2 * u, T + k + u, light(fill, 0.18f));                     // luz arriba
                rect(c, L + k, T + 2 * u, L + k + u * 0.5f, B - 2 * u, light(fill, 0.08f));
                rect(c, L + 2 * u, B - k - u, R - 2 * u, B - k, shade(fill, 0.22f));                        // sombra abajo
            }
            // borde en escalon
            rect(c, L + 2 * u, T, R - 2 * u, T + k, line);
            rect(c, L + 2 * u, B - k, R - 2 * u, B, line);
            rect(c, L, T + 2 * u, L + k, B - 2 * u, line);
            rect(c, R - k, T + 2 * u, R, B - 2 * u, line);
            rect(c, L + u, T + u, L + 2 * u, T + 2 * u, line);
            rect(c, R - 2 * u, T + u, R - u, T + 2 * u, line);
            rect(c, L + u, B - 2 * u, L + 2 * u, B - u, line);
            rect(c, R - 2 * u, B - 2 * u, R - u, B - u, line);
            if (!card || strokeW > 0) return;
            switch (frame) {
                case "Doble":                                   // segunda linea fina por dentro
                    p.setColor(Color.argb(150, Color.red(line), Color.green(line), Color.blue(line)));
                    float g = 2 * u;
                    c.drawRect(L + g + u, T + g, R - g - u, T + g + u * 0.5f, p);
                    c.drawRect(L + g + u, B - g - u * 0.5f, R - g - u, B - g, p);
                    c.drawRect(L + g, T + g + u, L + g + u * 0.5f, B - g - u, p);
                    c.drawRect(R - g - u * 0.5f, T + g + u, R - g, B - g - u, p);
                    break;
                case "Remaches":                                // remaches en las esquinas
                    for (float[] q : new float[][]{{L + 3 * u, T + 3 * u}, {R - 4 * u, T + 3 * u}, {L + 3 * u, B - 4 * u}, {R - 4 * u, B - 4 * u}}) {
                        rect(c, q[0], q[1], q[0] + u, q[1] + u, light(line, 0.35f));
                        rect(c, q[0] + u * 0.5f, q[1] + u * 0.5f, q[0] + u, q[1] + u, shade(line, 0.3f));
                    }
                    break;
                case "Digivice":                                // muescas en los lados y brillo interior
                    float my = T + h / 2;
                    rect(c, L - 0.01f, my - 3 * u, L + 3 * u, my + 3 * u, line);
                    rect(c, R - 3 * u, my - 3 * u, R + 0.01f, my + 3 * u, line);
                    rect(c, L + 3 * u, T + 3 * u, L + 8 * u, T + 3.5f * u, light(line, 0.5f));
                    break;
                default: break;
            }
        }
    }

    static GradientDrawable box(int fill, float d) {
        int rgb = fill & 0xFFFFFF, cardRgb = CARD & 0xFFFFFF, bgRgb = BG & 0xFFFFFF;
        return new Box(fill, d, rgb == cardRgb || rgb == bgRgb);
    }

    /** Boton: caja pixelada con borde del tema y, al pulsar, se ilumina. */
    static android.graphics.drawable.Drawable button(int fill, float d) {
        if ("Señal".equals(frame)) {
            android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
            s.addState(new int[]{android.R.attr.state_pressed}, new SignalButton(fill, d, true));
            s.addState(new int[]{}, new SignalButton(fill, d, false));
            return s;
        }
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        Box on = new Box(light(fill, 0.22f), d, false);
        on.setStroke(1, light(BORDER, 0.3f));
        Box off = new Box(fill, d, false);
        off.setStroke(1, BORDER);
        s.addState(new int[]{android.R.attr.state_pressed}, on);
        s.addState(new int[]{}, off);
        return s;
    }

    /**
     * Reflejo: una franja diagonal pixelada (una ancha y otra fina) que cruza la forma cada pocos segundos.
     * Devuelve dentro de cuantos ms hay que volver a dibujar (rapido mientras pasa, luego espera al siguiente).
     */
    static long shine(Canvas c, android.graphics.Path clip, float L, float T, float R, float B, float u, int seed, Paint p) {
        long now = android.os.SystemClock.uptimeMillis();
        int period = 10000 + Math.abs(seed % 1500), dur = 650;            // un destello cada ~10 s
        long t = (now + Math.abs(seed) * 37L) % period;
        if (t >= dur) return period - t;
        float h = B - T, x = L - h + (R - L + 2 * h) * t / (float) dur;
        c.save();
        c.clipPath(clip);
        android.graphics.Path band = new android.graphics.Path();
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x55FFFFFF);
        band.moveTo(x, T); band.lineTo(x + 2.5f * u, T); band.lineTo(x + 2.5f * u - h, B); band.lineTo(x - h, B); band.close();
        c.drawPath(band, p);
        p.setColor(0x30FFFFFF);
        band.reset();
        float x2 = x + 4 * u;
        band.moveTo(x2, T); band.lineTo(x2 + u, T); band.lineTo(x2 + u - h, B); band.lineTo(x2 - h, B); band.close();
        c.drawPath(band, p);
        c.restore();
        return 16;
    }

    /** Barra "Señal": marco fino con la esquina de abajo-derecha cortada y 6+ segmentos separados. */
    static void signalBar(Canvas c, RectF r, float frac, int color, float d) {
        Paint p = new Paint(); p.setAntiAlias(false);
        float u = Math.max(2, Math.round(2 * d)), k = 2 * u;
        android.graphics.Path path = new android.graphics.Path();
        path.moveTo(r.left, r.top); path.lineTo(r.right, r.top); path.lineTo(r.right, r.bottom - k); path.lineTo(r.right - k, r.bottom); path.lineTo(r.left, r.bottom); path.close();
        p.setColor(shade(BG, 0.35f)); c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.75f); p.setColor(mix(BORDER, BG, 0.5f)); c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        int n = Math.max(6, (int) ((r.width() - 4 * u) / (9 * d)));
        float seg = (r.width() - 4 * u) / n, on = Math.max(0, Math.min(1, frac)) * n;
        for (int i = 0; i < n; i++) {
            float x0 = r.left + 2 * u + i * seg + u * 0.5f, x1 = r.left + 2 * u + (i + 1) * seg - u * 0.5f;
            float y0 = r.top + 2 * u, y1 = r.bottom - 2 * u;
            if (i + 1 <= on) {
                p.setColor(color); c.drawRect(x0, y0, x1, y1, p);
                p.setColor(light(color, 0.45f)); c.drawRect(x0, y0, x1, y0 + u * 0.6f, p);
            } else if (i < on) {
                p.setColor(mix(shade(BG, 0.2f), color, 0.25f)); c.drawRect(x0, y0, x1, y1, p);
                p.setColor(color); c.drawRect(x0, y0, x0 + (x1 - x0) * (on - i), y1, p);
            } else { p.setColor(mix(shade(BG, 0.2f), color, 0.12f)); c.drawRect(x0, y0, x1, y1, p); }
        }
        // destello que recorre los segmentos encendidos
        long t = android.os.SystemClock.uptimeMillis() % 10000;           // cada 10 s
        if (t < 900 && on > 0) {
            float pos = t / 900f * (on + 2) - 1;
            for (int i = 0; i < (int) Math.ceil(on); i++) {
                float a = 1 - Math.abs(i - pos);
                if (a <= 0) continue;
                float x0 = r.left + 2 * u + i * seg + u * 0.5f, x1 = r.left + 2 * u + (i + 1) * seg - u * 0.5f;
                p.setColor(((int) (a * 150) << 24) | 0xFFFFFF);
                c.drawRect(x0, r.top + 2 * u, x1, r.bottom - 2 * u, p);
            }
        }
    }

    /** ms hasta el proximo destello de las barras (para redibujar solo cuando hace falta). */
    static long barShineDelay() {
        long t = android.os.SystemClock.uptimeMillis() % 10000;
        return t < 900 ? 32 : 10000 - t;
    }

    /** Boton "Señal": esquinas cortadas, borde de acento de 2 px, raya de luz arriba, muesca a la izquierda,
     *  punto a la derecha; al pulsar se ilumina y aparece la raya de abajo. */
    static final class SignalButton extends android.graphics.drawable.Drawable {
        private final int fill; private final float u; private final boolean pressed;
        private final Paint p = new Paint(); private final android.graphics.Path path = new android.graphics.Path();
        private final Runnable tick = this::invalidateSelf;
        SignalButton(int fill, float d, boolean pressed) { this.fill = fill; this.u = Math.max(2, Math.round(2.5f * d)); this.pressed = pressed; }
        private void shape(float L, float T, float R, float B, float k) {
            path.reset(); path.moveTo(L + k, T); path.lineTo(R, T); path.lineTo(R, B - k); path.lineTo(R - k, B); path.lineTo(L, B); path.lineTo(L, T + k); path.close();
        }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float L = b.left + u, T = b.top + u, R = b.right - u, B = b.bottom - u, k = 2.5f * u;
            int accent = lum(fill) < 0.3f ? ACCENT : light(fill, 0.38f);
            int body = pressed ? light(fill, 0.18f) : fill;
            p.setAntiAlias(false); p.setStyle(Paint.Style.FILL);
            p.setColor(0x88000000); shape(L + u, T + u, R + u, B + u, k); c.drawPath(path, p);      // sombra dura
            p.setColor(body); shape(L, T, R, B, k); c.drawPath(path, p);
            p.setColor(light(body, 0.12f)); c.drawRect(L + k, T + u, R - u, T + 2 * u, p);         // brillo arriba
            shape(L, T, R, B, k);
            long next = shine(c, path, L, T, R, B, u, (int) (b.left * 3 + b.top * 11 + b.width()), p);   // reflejo que cruza el boton
            unscheduleSelf(tick);
            scheduleSelf(tick, android.os.SystemClock.uptimeMillis() + next);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u); p.setColor(pressed ? light(accent, 0.4f) : accent);
            shape(L + u / 2, T + u / 2, R - u / 2, B - u / 2, k); c.drawPath(path, p);              // borde de acento
            p.setStyle(Paint.Style.FILL);
            p.setColor(mix(accent, body, 0.45f)); c.drawRect(L + 2.5f * u, T + 2.2f * u, R - 3 * u, T + 2.6f * u, p);   // raya interior
            p.setColor(accent); c.drawRect(L + 2 * u, T + (B - T) * 0.32f, L + 2.6f * u, B - (B - T) * 0.32f, p);       // muesca
            if (pressed) { c.drawRect(L + 3 * u, B - 2.4f * u, R - k - u, B - 2f * u, p); c.drawRect(R - 3.2f * u, T + 2.2f * u, R - 2.2f * u, T + 3.2f * u, p); }
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
        @Override public boolean getPadding(Rect r) { return false; }
    }

    /** Barra pixel art por bloques, con brillo arriba (para perfiles y estados). */
    static void pixelBar(Canvas c, RectF r, float frac, int color, float d) {
        if ("Señal".equals(frame)) { signalBar(c, r, frac, color, d); return; }
        Paint p = new Paint();
        float u = Math.max(2, Math.round(2 * d));
        p.setColor(shade(BG, 0.3f)); c.drawRect(r.left + u, r.top, r.right - u, r.bottom, p); c.drawRect(r.left, r.top + u, r.right, r.bottom - u, p);
        int n = Math.max(6, (int) ((r.width() - 2 * u) / (7 * d)));
        float seg = (r.width() - 2 * u) / n, on = Math.max(0, Math.min(1, frac)) * n;
        for (int i = 0; i < n; i++) {
            float x0 = r.left + u + i * seg + u * 0.5f, x1 = r.left + u + (i + 1) * seg - u * 0.5f;
            float fill = Math.max(0, Math.min(1, on - i));
            if (fill <= 0) { p.setColor(mix(BG, color, 0.12f)); c.drawRect(x0, r.top + u, x1, r.bottom - u, p); continue; }
            p.setColor(color); c.drawRect(x0, r.top + u, x0 + (x1 - x0) * fill, r.bottom - u, p);
            p.setColor(light(color, 0.45f)); c.drawRect(x0, r.top + u, x0 + (x1 - x0) * fill, r.top + u + u * 0.8f, p);
            p.setColor(shade(color, 0.3f)); c.drawRect(x0, r.bottom - u - u * 0.7f, x0 + (x1 - x0) * fill, r.bottom - u, p);
        }
    }
}
