package com.isaac.royalchess;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Random;

/** All artwork is drawn in code, so it stays sharp on every screen size. */
final class Art {
    static final String[] THEME_NAMES = {"Walnut", "Emerald", "Sapphire"};
    private static final int[][] LIGHT = {{0xFFEBD3A7, 0xFFDDBB84}, {0xFFEEF0D5, 0xFFDDE2BC}, {0xFFE4EAF2, 0xFFCBD6E6}};
    private static final int[][] DARK = {{0xFF9A653C, 0xFF7A4A29}, {0xFF6F9557, 0xFF557A42}, {0xFF5C7BA6, 0xFF42608C}};
    private static final int[][] FRAME = {{0xFF5A331C, 0xFF2B160B}, {0xFF2F4A33, 0xFF14251A}, {0xFF26354F, 0xFF0F1729}};

    static Paint fill(int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        return p;
    }

    static Paint stroke(int color, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(color);
        return p;
    }

    // ---------------------------------------------------------------- board

    /** Square board bitmap including the frame and coordinates. */
    static Bitmap board(int size, float border, int theme, boolean flipped) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Random rnd = new Random(7);

        Paint p = fill(FRAME[theme][0]);
        p.setShader(new LinearGradient(0, 0, size, size, FRAME[theme][0], FRAME[theme][1], Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(0, 0, size, size), border * 0.8f, border * 0.8f, p);
        grain(c, rnd, new RectF(border * 0.4f, border * 0.2f, size - border * 0.4f, size - border * 0.2f), 70, 0x22000000, 0x16FFE0B0);
        c.drawRoundRect(new RectF(2, 2, size - 2, size - 2), border * 0.8f, border * 0.8f, stroke(0x55FFE2AE, 2));

        float cell = (size - 2 * border) / 8f;
        for (int r = 0; r < 8; r++) {
            for (int f = 0; f < 8; f++) {
                float x = border + f * cell, y = border + r * cell;
                int[] col = ((r + f) & 1) == 0 ? LIGHT[theme] : DARK[theme];
                Paint sq = fill(col[0]);
                sq.setShader(new LinearGradient(x, y, x + cell, y + cell, col[0], col[1], Shader.TileMode.CLAMP));
                c.drawRect(x, y, x + cell, y + cell, sq);
                c.save();
                c.clipRect(x, y, x + cell, y + cell);
                grain(c, rnd, new RectF(x, y, x + cell, y + cell), 11, 0x16000000, 0x18FFFFFF);
                c.restore();
            }
        }
        float end = size - border;
        c.drawRect(border - 2, border - 2, end + 2, end + 2, stroke(0xFFD9B36C, 3));
        c.drawRect(border - 6, border - 6, end + 6, end + 6, stroke(0x66000000, 3));

        Paint text = fill(0xFFE9CC92);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(border * 0.5f);
        text.setFakeBoldText(true);
        for (int i = 0; i < 8; i++) {
            String file = String.valueOf((char) ('a' + (flipped ? 7 - i : i)));
            String rank = String.valueOf(flipped ? i + 1 : 8 - i);
            c.drawText(file, border + (i + 0.5f) * cell, size - border * 0.27f, text);
            c.drawText(rank, border * 0.48f, border + (i + 0.5f) * cell + border * 0.18f, text);
        }
        return bmp;
    }

    private static void grain(Canvas c, Random rnd, RectF area, int lines, int dark, int light) {
        for (int i = 0; i < lines; i++) {
            float y = area.top + rnd.nextFloat() * area.height();
            float wave = area.height() * 0.04f * (rnd.nextFloat() - 0.5f) * (area.height() > 200 ? 0.4f : 3f);
            Path path = new Path();
            path.moveTo(area.left, y);
            path.cubicTo(area.left + area.width() * 0.3f, y + wave, area.left + area.width() * 0.65f, y - wave,
                    area.right, y + wave * 0.5f);
            c.drawPath(path, stroke(rnd.nextInt(3) == 0 ? light : dark, 0.8f + rnd.nextFloat() * 1.8f));
        }
    }

    // ---------------------------------------------------------------- pieces

    static Bitmap piece(int type, boolean white, int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(size / 100f, size / 100f);
        drawPiece(c, type, white);
        return bmp;
    }

    private static Path poly(float... v) {
        Path p = new Path();
        p.moveTo(v[0], v[1]);
        for (int i = 2; i < v.length; i += 2) p.lineTo(v[i], v[i + 1]);
        p.close();
        return p;
    }

    private static Path round(float l, float t, float r, float b, float rad) {
        Path p = new Path();
        p.addRoundRect(new RectF(l, t, r, b), rad, rad, Path.Direction.CW);
        return p;
    }

    private static Path circle(float x, float y, float r) {
        Path p = new Path();
        p.addCircle(x, y, r, Path.Direction.CW);
        return p;
    }

    /** A waisted, turned body running from the base (y = 80) up to the neck. */
    private static Path body(float bottomHalf, float topHalf, float top) {
        Path p = new Path();
        float h = 80 - top;
        p.moveTo(50 - bottomHalf, 80);
        p.cubicTo(50 - bottomHalf + 2, 80 - h * 0.35f, 50 - topHalf, top + h * 0.45f, 50 - topHalf, top);
        p.lineTo(50 + topHalf, top);
        p.cubicTo(50 + topHalf, top + h * 0.45f, 50 + bottomHalf - 2, 80 - h * 0.35f, 50 + bottomHalf, 80);
        p.close();
        return p;
    }

    private static final class Style {
        final Paint fill = fill(0xFFFFFFFF), line, shine, detail;

        Style(boolean white) {
            int[] colors = white
                    ? new int[]{0xFFFFFEF8, 0xFFF6E7C4, 0xFFD0AE76}
                    : new int[]{0xFF7D7884, 0xFF3A353F, 0xFF121015};
            fill.setShader(new LinearGradient(24, 10, 76, 92, colors, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            line = stroke(white ? 0xFF5E4224 : 0xFF050406, 2.1f);
            shine = stroke(white ? 0xCCFFFFFF : 0x55EDE6FF, 2.4f);
            detail = stroke(white ? 0xFF7A5A32 : 0xFFC9B27A, 2.2f);
        }

        void part(Canvas c, Path p) {
            c.drawPath(p, fill);
            c.drawPath(p, line);
        }
    }

    private static void base(Canvas c, Style s, float half) {
        s.part(c, round(50 - half, 84, 50 + half, 93, 4));
        s.part(c, round(50 - half + 5, 78, 50 + half - 5, 85.5f, 3.5f));
        c.drawLine(50 - half + 5, 87, 50 - half + 18, 87, s.shine);
    }

    private static void collar(Canvas c, Style s, float y, float half) {
        s.part(c, round(50 - half, y, 50 + half, y + 6.5f, 3.2f));
        c.drawLine(50 - half + 4, y + 2.4f, 50 - 3, y + 2.4f, s.shine);
    }

    private static void drawPiece(Canvas c, int type, boolean white) {
        Style s = new Style(white);
        Paint shadow = fill(0xFF000000);
        shadow.setShader(new RadialGradient(50, 91, 38, 0x77000000, 0x00000000, Shader.TileMode.CLAMP));
        c.save();
        c.scale(1f, 0.28f, 50, 91);
        c.drawCircle(50, 91, 38, shadow);
        c.restore();

        switch (type) {
            case Engine.PAWN: {
                s.part(c, body(21, 8, 48));
                base(c, s, 27);
                collar(c, s, 45, 17);
                s.part(c, circle(50, 33, 14));
                c.drawArc(new RectF(40, 23, 60, 43), 170, 80, false, s.shine);
                c.drawLine(39, 74, 44, 58, s.shine);
                break;
            }
            case Engine.ROOK: {
                s.part(c, poly(31, 80, 35, 42, 65, 42, 69, 80));
                base(c, s, 32);
                s.part(c, poly(27, 44, 27, 18, 37, 18, 37, 27, 44.5f, 27, 44.5f, 18, 55.5f, 18, 55.5f, 27,
                        63, 27, 63, 18, 73, 18, 73, 44));
                collar(c, s, 40, 25);
                c.drawLine(31, 22, 31, 36, s.shine);
                c.drawLine(37, 74, 39, 51, s.shine);
                c.drawLine(36, 65, 64, 65, s.detail);
                break;
            }
            case Engine.BISHOP: {
                s.part(c, body(21, 9, 52));
                base(c, s, 30);
                Path mitre = new Path();
                mitre.moveTo(50, 15);
                mitre.cubicTo(66, 24, 71, 38, 63, 52);
                mitre.lineTo(37, 52);
                mitre.cubicTo(29, 38, 34, 24, 50, 15);
                mitre.close();
                s.part(c, mitre);
                collar(c, s, 50, 19);
                s.part(c, circle(50, 12, 5.2f));
                c.drawLine(57, 25, 47, 41, s.detail);
                Path hl = new Path();
                hl.moveTo(41, 44);
                hl.cubicTo(36, 36, 39, 28, 46, 23);
                c.drawPath(hl, s.shine);
                break;
            }
            case Engine.KNIGHT: {
                Path h = new Path();
                h.moveTo(32, 80);
                h.cubicTo(32, 66, 44, 59, 48, 50);          // chest
                h.cubicTo(41, 53, 35, 52, 30, 57);          // jaw
                h.cubicTo(25, 62, 17, 59, 17, 52);          // muzzle
                h.cubicTo(18, 45, 27, 36, 34, 28);          // face
                h.cubicTo(36, 24, 38, 21, 41, 20);
                h.lineTo(41, 9);                            // ears
                h.lineTo(49, 17);
                h.lineTo(55, 10);
                h.lineTo(57, 20);
                h.cubicTo(76, 27, 82, 54, 72, 80);          // neck
                h.close();
                s.part(c, h);
                base(c, s, 31);
                c.drawCircle(39, 32, 3.2f, fill(white ? 0xFF3A2612 : 0xFFF0D99A));
                c.drawCircle(38, 31, 1.1f, fill(0xFFFFFFFF));
                c.drawCircle(23, 52, 1.8f, fill(white ? 0xFF5E4224 : 0xFFC9B27A));
                c.drawLine(20, 56, 29, 53, s.detail);
                Path mane = new Path();
                mane.moveTo(55, 23);
                mane.cubicTo(69, 33, 73, 53, 66, 74);
                c.drawPath(mane, s.detail);
                for (int i = 0; i < 4; i++) {
                    float y = 32 + i * 10;
                    float x = i == 0 ? 64 : i == 1 ? 69 : i == 2 ? 69.5f : 67;
                    c.drawLine(x, y, x + 7, y + 3, s.detail);
                }
                Path hl = new Path();
                hl.moveTo(24, 45);
                hl.quadTo(31, 36, 37, 27);
                c.drawPath(hl, s.shine);
                break;
            }
            case Engine.QUEEN: {
                s.part(c, body(23, 11, 48));
                base(c, s, 33);
                s.part(c, poly(33, 47, 19, 19, 34, 33, 34, 14, 44, 31, 50, 11, 56, 31, 66, 14, 66, 33, 81, 19, 67, 47));
                collar(c, s, 45, 21);
                float[][] tips = {{19, 18}, {34, 13}, {50, 10}, {66, 13}, {81, 18}};
                for (float[] t : tips) s.part(c, circle(t[0], t[1], 4.6f));
                c.drawLine(36, 41, 64, 41, s.detail);
                c.drawLine(36, 74, 43, 58, s.shine);
                break;
            }
            case Engine.KING: {
                s.part(c, body(24, 11, 50));
                base(c, s, 33);
                Path crown = new Path();
                crown.moveTo(36, 50);
                crown.cubicTo(18, 38, 22, 22, 36, 24);
                crown.cubicTo(43, 25, 47, 29, 50, 33);
                crown.cubicTo(53, 29, 57, 25, 64, 24);
                crown.cubicTo(78, 22, 82, 38, 64, 50);
                crown.close();
                s.part(c, poly(46.5f, 33, 46.5f, 17, 39, 17, 39, 10, 46.5f, 10, 46.5f, 4, 53.5f, 4, 53.5f, 10,
                        61, 10, 61, 17, 53.5f, 17, 53.5f, 33));
                s.part(c, crown);
                collar(c, s, 48, 22);
                c.drawArc(new RectF(27, 28, 45, 44), 150, 100, false, s.shine);
                c.drawLine(50, 36, 50, 46, s.detail);
                c.drawLine(36, 74, 42, 60, s.shine);
                break;
            }
            default:
                break;
        }
    }
}
