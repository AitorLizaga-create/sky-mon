package com.aitor.skymon;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Iconos propios estilo videojuego: contorno grueso oscuro, relleno con degradado y brillo.
 * Se dibujan con formas, asi se ven nitidos a cualquier tamano.
 */
final class Icons {
    /** El icono del guild brilla si hay mensajes o retos nuevos. */
    static boolean guildAlert;
    static int socialCount;              // +N en el icono de Social

    static int blend(int a, int b, float k) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * k) << 16) | ((int) (ag + (bg - ag) * k) << 8) | (int) (ab + (bb - ab) * k);
    }

    private static final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path p = new Path();
    private static final int OUT = 0xFF14182B;

    static { line.setStyle(Paint.Style.STROKE); line.setStrokeJoin(Paint.Join.ROUND); line.setStrokeCap(Paint.Cap.ROUND); line.setColor(OUT); }

    private static void grad(float y0, float y1, int top, int bot) {
        fill.setShader(new LinearGradient(0, y0, 0, y1, top, bot, Shader.TileMode.CLAMP));
    }

    private static void shape(Canvas c, Path path, float s, float y0, float y1, int top, int bot) {
        grad(y0, y1, top, bot);
        c.drawPath(path, fill);
        fill.setShader(null);
        line.setStrokeWidth(s * 0.07f);
        c.drawPath(path, line);
    }

    private static void shine(Canvas c, float x, float y, float r) {
        fill.setShader(null);
        fill.setColor(0x99FFFFFF);
        c.drawCircle(x, y, r, fill);
    }

    /** Dibuja el icono "kind" dentro del cuadro b. */
    static void draw(Canvas c, String kind, RectF b) {
        float s = Math.min(b.width(), b.height());
        float x = b.centerX(), y = b.centerY();
        p.reset();
        switch (kind) {
            case "meat": {   // muslo de carne con hueso
                p.addCircle(x - s * 0.08f, y - s * 0.08f, s * 0.27f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.35f, y + s * 0.2f, 0xFFE8774A, 0xFFA8402A);
                p.reset();
                p.addRoundRect(new RectF(x + s * 0.08f, y + s * 0.06f, x + s * 0.36f, y + s * 0.16f), s * 0.05f, s * 0.05f, Path.Direction.CW);
                p.addCircle(x + s * 0.37f, y + s * 0.07f, s * 0.07f, Path.Direction.CW);
                p.addCircle(x + s * 0.37f, y + s * 0.19f, s * 0.07f, Path.Direction.CW);
                shape(c, p, s, y, y + s * 0.3f, 0xFFFFFBEF, 0xFFD9CFB8);
                shine(c, x - s * 0.18f, y - s * 0.18f, s * 0.06f);
                break;
            }
            case "pill": {   // capsula de dos colores
                c.save(); c.rotate(-35, x, y);
                p.addRoundRect(new RectF(x - s * 0.38f, y - s * 0.15f, x, y + s * 0.15f), s * 0.15f, s * 0.15f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.15f, y + s * 0.15f, 0xFFFF6B8A, 0xFFC2244A);
                p.reset();
                p.addRoundRect(new RectF(x, y - s * 0.15f, x + s * 0.38f, y + s * 0.15f), s * 0.15f, s * 0.15f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.15f, y + s * 0.15f, 0xFFF4F7FF, 0xFFB8C4DD);
                shine(c, x - s * 0.22f, y - s * 0.06f, s * 0.05f);
                c.restore();
                break;
            }
            case "dumbbell": {
                p.addRoundRect(new RectF(x - s * 0.3f, y - s * 0.05f, x + s * 0.3f, y + s * 0.05f), s * 0.04f, s * 0.04f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.05f, y + s * 0.05f, 0xFFDDE3F0, 0xFF8C96AD);
                p.reset();
                p.addRoundRect(new RectF(x - s * 0.42f, y - s * 0.24f, x - s * 0.24f, y + s * 0.24f), s * 0.06f, s * 0.06f, Path.Direction.CW);
                p.addRoundRect(new RectF(x + s * 0.24f, y - s * 0.24f, x + s * 0.42f, y + s * 0.24f), s * 0.06f, s * 0.06f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.24f, y + s * 0.24f, 0xFF5B8CFF, 0xFF2A3F9E);
                shine(c, x - s * 0.36f, y - s * 0.15f, s * 0.04f);
                break;
            }
            case "heal": {   // cruz de curacion dentro de un corazon
                p.moveTo(x, y + s * 0.36f);
                p.cubicTo(x - s * 0.55f, y + s * 0.02f, x - s * 0.32f, y - s * 0.42f, x, y - s * 0.16f);
                p.cubicTo(x + s * 0.32f, y - s * 0.42f, x + s * 0.55f, y + s * 0.02f, x, y + s * 0.36f);
                p.close();
                shape(c, p, s, y - s * 0.35f, y + s * 0.36f, 0xFF7BF2A8, 0xFF1E9E5A);
                fill.setShader(null); fill.setColor(0xFFFFFFFF);
                c.drawRect(x - s * 0.04f, y - s * 0.12f, x + s * 0.04f, y + s * 0.16f, fill);
                c.drawRect(x - s * 0.14f, y - s * 0.02f, x + s * 0.14f, y + s * 0.06f, fill);
                break;
            }
            case "bulb": {
                p.addCircle(x, y - s * 0.08f, s * 0.24f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.32f, y + s * 0.16f, 0xFFFFF3A0, 0xFFFFB627);
                p.reset();
                p.addRoundRect(new RectF(x - s * 0.12f, y + s * 0.14f, x + s * 0.12f, y + s * 0.32f), s * 0.04f, s * 0.04f, Path.Direction.CW);
                shape(c, p, s, y + s * 0.14f, y + s * 0.32f, 0xFFB9C2D6, 0xFF6C7590);
                shine(c, x - s * 0.09f, y - s * 0.16f, s * 0.06f);
                break;
            }
            case "broom": {
                c.save(); c.rotate(30, x, y);
                p.addRoundRect(new RectF(x - s * 0.035f, y - s * 0.42f, x + s * 0.035f, y + s * 0.05f), s * 0.03f, s * 0.03f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.42f, y, 0xFFC98A4B, 0xFF7A4A22);
                p.reset();
                p.moveTo(x - s * 0.1f, y + s * 0.02f); p.lineTo(x + s * 0.1f, y + s * 0.02f);
                p.lineTo(x + s * 0.2f, y + s * 0.38f); p.lineTo(x - s * 0.2f, y + s * 0.38f); p.close();
                shape(c, p, s, y, y + s * 0.38f, 0xFFFFE08A, 0xFFE0A83A);
                c.restore();
                break;
            }
            case "swords": {  // dos espadas cruzadas
                for (int k = 0; k < 2; k++) {
                    c.save(); c.rotate(k == 0 ? 45 : -45, x, y);
                    p.reset();
                    p.moveTo(x - s * 0.04f, y + s * 0.12f); p.lineTo(x - s * 0.04f, y - s * 0.34f); p.lineTo(x, y - s * 0.43f);
                    p.lineTo(x + s * 0.04f, y - s * 0.34f); p.lineTo(x + s * 0.04f, y + s * 0.12f); p.close();
                    shape(c, p, s, y - s * 0.43f, y + s * 0.12f, 0xFFF4F7FF, 0xFF9AA6C2);
                    p.reset();
                    p.addRoundRect(new RectF(x - s * 0.14f, y + s * 0.12f, x + s * 0.14f, y + s * 0.18f), s * 0.03f, s * 0.03f, Path.Direction.CW);
                    p.addRoundRect(new RectF(x - s * 0.035f, y + s * 0.18f, x + s * 0.035f, y + s * 0.38f), s * 0.03f, s * 0.03f, Path.Direction.CW);
                    shape(c, p, s, y + s * 0.12f, y + s * 0.38f, 0xFFFFC44D, 0xFFB5751B);
                    c.restore();
                }
                break;
            }
            case "home": {
                p.moveTo(x, y - s * 0.38f); p.lineTo(x + s * 0.4f, y - s * 0.02f); p.lineTo(x + s * 0.3f, y - s * 0.02f);
                p.lineTo(x + s * 0.3f, y + s * 0.36f); p.lineTo(x - s * 0.3f, y + s * 0.36f); p.lineTo(x - s * 0.3f, y - s * 0.02f);
                p.lineTo(x - s * 0.4f, y - s * 0.02f); p.close();
                shape(c, p, s, y - s * 0.38f, y + s * 0.36f, 0xFF8EF0C4, 0xFF2DA57A);
                fill.setShader(null); fill.setColor(OUT);
                c.drawRoundRect(new RectF(x - s * 0.08f, y + s * 0.1f, x + s * 0.08f, y + s * 0.36f), s * 0.03f, s * 0.03f, fill);
                break;
            }
            case "map": {
                p.moveTo(x - s * 0.4f, y - s * 0.26f); p.lineTo(x - s * 0.13f, y - s * 0.34f); p.lineTo(x + s * 0.13f, y - s * 0.26f);
                p.lineTo(x + s * 0.4f, y - s * 0.34f); p.lineTo(x + s * 0.4f, y + s * 0.26f); p.lineTo(x + s * 0.13f, y + s * 0.34f);
                p.lineTo(x - s * 0.13f, y + s * 0.26f); p.lineTo(x - s * 0.4f, y + s * 0.34f); p.close();
                shape(c, p, s, y - s * 0.34f, y + s * 0.34f, 0xFFFFE7A6, 0xFFD9A94E);
                fill.setShader(null); fill.setColor(0xFFE53950);
                c.drawCircle(x + s * 0.12f, y - s * 0.05f, s * 0.08f, fill);
                line.setStrokeWidth(s * 0.04f);
                c.drawLine(x - s * 0.13f, y - s * 0.26f, x - s * 0.13f, y + s * 0.26f, line);
                c.drawLine(x + s * 0.13f, y - s * 0.26f, x + s * 0.13f, y + s * 0.34f, line);
                break;
            }
            case "book": {
                p.addRoundRect(new RectF(x - s * 0.32f, y - s * 0.36f, x + s * 0.32f, y + s * 0.36f), s * 0.06f, s * 0.06f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.36f, y + s * 0.36f, 0xFFB98CFF, 0xFF6236C9);
                fill.setShader(null); fill.setColor(0xFFF4F1E8);
                c.drawRect(x + s * 0.2f, y - s * 0.3f, x + s * 0.27f, y + s * 0.3f, fill);
                fill.setColor(0xFFFFE066);
                c.drawCircle(x - s * 0.04f, y - s * 0.06f, s * 0.11f, fill);
                break;
            }
            case "status": {
                // corazon con linea de pulso
                p.moveTo(x, y + s * 0.34f);
                p.cubicTo(x - s * 0.5f, y, x - s * 0.36f, y - s * 0.4f, x, y - s * 0.16f);
                p.cubicTo(x + s * 0.36f, y - s * 0.4f, x + s * 0.5f, y, x, y + s * 0.34f);
                p.close();
                shape(c, p, s, y - s * 0.34f, y + s * 0.34f, 0xFF6FF0C0, 0xFF1C8A63);
                Paint ln = new Paint(Paint.ANTI_ALIAS_FLAG);
                ln.setStyle(Paint.Style.STROKE); ln.setStrokeWidth(s * 0.06f); ln.setColor(0xFFFFFFFF);
                ln.setStrokeCap(Paint.Cap.ROUND); ln.setStrokeJoin(Paint.Join.ROUND);
                Path pl = new Path();
                pl.moveTo(x - s * 0.3f, y); pl.lineTo(x - s * 0.1f, y); pl.lineTo(x - s * 0.03f, y - s * 0.14f);
                pl.lineTo(x + s * 0.05f, y + s * 0.12f); pl.lineTo(x + s * 0.11f, y); pl.lineTo(x + s * 0.3f, y);
                c.drawPath(pl, ln);
                break;
            }
            case "shop": {
                // bolsa de la compra
                p.moveTo(x - s * 0.34f, y - s * 0.16f);
                p.lineTo(x + s * 0.34f, y - s * 0.16f);
                p.lineTo(x + s * 0.28f, y + s * 0.4f);
                p.lineTo(x - s * 0.28f, y + s * 0.4f);
                p.close();
                shape(c, p, s, y - s * 0.16f, y + s * 0.4f, 0xFFFF8FB8, 0xFFD03A78);
                line.setStrokeWidth(s * 0.07f);
                c.drawArc(new RectF(x - s * 0.17f, y - s * 0.42f, x + s * 0.17f, y - s * 0.02f), 180, 180, false, line);
                shine(c, x - s * 0.14f, y + s * 0.02f, s * 0.05f);
                break;
            }
            case "play": {
                // corazon en pixel art
                String[] art = {"..KKK...KKK..", ".KRRRK.KRRRK.", "KRWWRRKRRRRrK", "KRWRRRRRRRRrK", "KRRRRRRRRRRrK", ".KRRRRRRRRrK.",
                        "..KRRRRRRrK..", "...KRRRRrK...", "....KRRrK....", ".....KrK.....", "......K......"};
                float cell = s / 13f, x0 = x - s / 2, y0 = y - cell * 5.5f;
                Paint q = new Paint();
                for (int yy = 0; yy < art.length; yy++)
                    for (int xx = 0; xx < 13; xx++) {
                        char ch = art[yy].charAt(xx);
                        int col = ch == 'K' ? 0xFF0C0F16 : ch == 'R' ? 0xFFFF4D6D : ch == 'r' ? 0xFFC2184B : ch == 'W' ? 0xFFFFFFFF : 0;
                        if (col == 0) continue;
                        q.setColor(col);
                        c.drawRect(x0 + xx * cell, y0 + yy * cell, x0 + (xx + 1) * cell + 0.5f, y0 + (yy + 1) * cell + 0.5f, q);
                    }
                break;
            }
            case "tower": {
                // torre pixel art: almenas, ventanas y bandera
                String[] art = {".....Y.....", ".....YR....", ".....Y.....", ".K.KKKKK.K.", ".KKKGGGKKK.", ".KGGGGGGGK.", "..KGGGGGK..", "..KGWGWGK..", "..KGGGGGK..", "..KGWGWGK..", "..KGGGGGK..", "..KGGKGGK..", ".KKGGKGGKK.", ".KKKKKKKKK."};
                int cols = 11, rows = art.length;
                float cell = s / rows, x0 = x - cell * cols / 2, y0 = y - s / 2;
                Paint q = new Paint();
                for (int yy = 0; yy < rows; yy++)
                    for (int xx = 0; xx < cols; xx++) {
                        char ch = art[yy].charAt(xx);
                        int col = ch == 'K' ? 0xFF0C0F16 : ch == 'G' ? 0xFF9AA6C0 : ch == 'W' ? 0xFFFFE066 : ch == 'Y' ? 0xFF6E4A2A : ch == 'R' ? 0xFFFF4A5A : 0;
                        if (col == 0) continue;
                        q.setColor(col);
                        c.drawRect(x0 + xx * cell, y0 + yy * cell, x0 + (xx + 1) * cell + 0.5f, y0 + (yy + 1) * cell + 0.5f, q);
                    }
                break;
            }
            case "tales": {
                // espada en pixel art (Tales: el modo historia)
                String[] art = {"..........KKW", ".........KBWK", "........KBWK.", ".......KBWK..", "......KBWK...", "..K..KBWK....", ".KGKKBWK.....", "..KGBWK......", "...KGK.......", "..KHKGK......", ".KHK.KGK.....", "KYK...K......", ".K..........."};
                float cell = s / 13f, x0 = x - s / 2, y0 = y - s / 2;
                Paint q = new Paint();
                for (int yy = 0; yy < art.length; yy++)
                    for (int xx = 0; xx < 13; xx++) {
                        char ch = art[yy].charAt(xx);
                        int col = ch == 'K' ? 0xFF0C0F16 : ch == 'W' ? 0xFFFFFFFF : ch == 'B' ? 0xFF8FB8E8 : ch == 'G' ? 0xFFF0B83A : ch == 'H' ? 0xFF8A4A2A : ch == 'Y' ? 0xFFFFE066 : 0;
                        if (col == 0) continue;
                        q.setColor(col);
                        c.drawRect(x0 + xx * cell, y0 + yy * cell, x0 + (xx + 1) * cell + 0.5f, y0 + (yy + 1) * cell + 0.5f, q);
                    }
                break;
            }
            case "guild": {
                // aparato redondo en pixel art: el aro (R) se ilumina si hay algo nuevo y el centro es negro
                String[] art = {
                        ".....KKKKKK.....", "...KKWWWWWWKK...", "..KWWWWWWWWWCK..", ".KWWWCRRRRCWWCK.", ".KWWRRKKKKRRWCK.",
                        "KWWRRKKKKKKRRCCK", "KWCRKgKKKKKKRCCK", "KWCRKKKKKKKKRCCK", "KWCRKKKKKKKKRCCK", "KWCRKKKKKKKKRCSK",
                        "KWCRRKKKKKKRRCSK", ".KWCRRKKKKRRCSK.", ".KCCCCRRRRCCSSK.", "..KCCCCCCCCSSK..", "...KKSSSSSSKK...", ".....KKKKKK....."};
                float pulse = guildAlert ? 0.5f + 0.5f * (float) Math.abs(Math.sin(android.os.SystemClock.uptimeMillis() / 240.0)) : 0;
                int ring = guildAlert ? blend(0xFF2FC8FF, 0xFFE8FBFF, pulse) : 0xFF2E5560;
                float cell = s / 16f, x0 = x - s / 2, y0 = y - s / 2;
                Paint q = new Paint();
                if (guildAlert) {                       // halo alrededor del aro
                    Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                    g.setColor(0xFF7FE3FF); g.setAlpha((int) (90 * pulse));
                    c.drawCircle(x, y, s * 0.56f, g);
                }
                for (int yy = 0; yy < 16; yy++)
                    for (int xx = 0; xx < 16; xx++) {
                        char ch = art[yy].charAt(xx);
                        int col;
                        switch (ch) {
                            case 'K': col = 0xFF0C0F16; break;
                            case 'W': col = 0xFFDDF5FA; break;
                            case 'C': col = 0xFF9CCFDB; break;
                            case 'S': col = 0xFF5E8F9C; break;
                            case 'R': col = ring; break;
                            case 'g': col = 0xFF4A5060; break;
                            default: continue;
                        }
                        q.setColor(col);
                        c.drawRect(x0 + xx * cell, y0 + yy * cell, x0 + (xx + 1) * cell + 0.5f, y0 + (yy + 1) * cell + 0.5f, q);
                    }
                break;
            }
            case "social": {
                // dos personas
                for (int k = 0; k < 2; k++) {
                    float ox = x + (k == 0 ? -s * 0.17f : s * 0.17f), oy = y + (k == 0 ? 0 : -s * 0.04f);
                    p.reset();
                    p.addCircle(ox, oy - s * 0.18f, s * 0.13f, Path.Direction.CW);
                    shape(c, p, s, oy - s * 0.31f, oy - s * 0.05f, k == 0 ? 0xFF8FD3FF : 0xFFFFB38F, k == 0 ? 0xFF2D7FD0 : 0xFFD0602D);
                    p.reset();
                    p.addRoundRect(new RectF(ox - s * 0.2f, oy, ox + s * 0.2f, oy + s * 0.32f), s * 0.16f, s * 0.16f, Path.Direction.CW);
                    shape(c, p, s, oy, oy + s * 0.32f, k == 0 ? 0xFF8FD3FF : 0xFFFFB38F, k == 0 ? 0xFF2D7FD0 : 0xFFD0602D);
                }
                break;
            }
            case "bell": {
                p.moveTo(x - s * 0.3f, y + s * 0.2f);
                p.cubicTo(x - s * 0.24f, y + s * 0.05f, x - s * 0.3f, y - s * 0.34f, x, y - s * 0.34f);
                p.cubicTo(x + s * 0.3f, y - s * 0.34f, x + s * 0.24f, y + s * 0.05f, x + s * 0.3f, y + s * 0.2f);
                p.close();
                shape(c, p, s, y - s * 0.34f, y + s * 0.2f, 0xFFFFE38A, 0xFFE6A11D);
                fill.setShader(null); fill.setColor(OUT);
                c.drawCircle(x, y + s * 0.29f, s * 0.07f, fill);
                shine(c, x - s * 0.12f, y - s * 0.15f, s * 0.05f);
                break;
            }
            case "gear": {
                for (int k = 0; k < 8; k++) {
                    double a = Math.PI * 2 * k / 8;
                    float tx = x + (float) Math.cos(a) * s * 0.3f, ty = y + (float) Math.sin(a) * s * 0.3f;
                    p.addCircle(tx, ty, s * 0.09f, Path.Direction.CW);
                }
                p.addCircle(x, y, s * 0.3f, Path.Direction.CW);
                shape(c, p, s, y - s * 0.4f, y + s * 0.4f, 0xFFC9D3EA, 0xFF6F7A96);
                fill.setShader(null); fill.setColor(Theme.CARD);
                c.drawCircle(x, y, s * 0.11f, fill);
                break;
            }
            default:
                fill.setShader(null); fill.setColor(0xFFFFFFFF);
                c.drawCircle(x, y, s * 0.3f, fill);
        }
    }
}
