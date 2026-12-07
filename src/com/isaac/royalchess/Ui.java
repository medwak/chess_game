package com.isaac.royalchess;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Screens, drawing, animation and touch handling. */
final class Ui {
    interface Host {
        void redraw();
        void think(Engine position, int skill, int ticket);
        void cancelThinking();
        void sound(int kind);       // 0 move, 1 capture, 2 check, 3 game over
        void save(String state);
    }

    private static final int GOLD = 0xFFE7C274, CREAM = 0xFFF7EDD8, MUTED = 0xFF9C95A8;
    private static final long SLIDE_MS = 230;
    private static final String[] LEVELS = {"Easy", "Medium", "Hard"};

    private final Host host;
    private float w, h, u, topInset, bottomInset;

    private Engine game = new Engine();
    private boolean menu = true;
    private boolean hasGame = false;
    private boolean vsComputer = true;
    private int level = 1;
    private int colorChoice = 0;            // 0 white, 1 black, 2 random
    private boolean humanWhite = true;
    private int theme = 0;
    private boolean soundOn = true;
    private boolean flipped = false;

    private int selected = -1;
    private int[] legal = new int[0];
    private final List<Integer> targets = new ArrayList<Integer>();
    private int status = Engine.PLAYING;
    private int[] promotion;                // pending promotion choices
    private boolean showResult;
    private long resultAt, animStart, now;
    private int animMove;
    private int ticket;
    private boolean thinking, hinting;
    private int hint;

    private Bitmap boardBmp;
    private int boardKey = -1;
    private final Bitmap[] pieces = new Bitmap[13];
    private int pieceSize;
    private final Bitmap[] art = new Bitmap[2];

    private float bx, by, bs, border, cell;

    private static final class Button {
        final RectF r;
        final int id;
        Button(RectF r, int id) { this.r = r; this.id = id; }
    }
    private final List<Button> buttons = new ArrayList<Button>();

    private final Typeface serif = Typeface.create("serif", Typeface.BOLD);
    private final Typeface sans = Typeface.create("sans-serif", Typeface.NORMAL);

    Ui(Host host, String saved) {
        this.host = host;
        restore(saved);
    }

    // ---------------------------------------------------------------- persistence

    private void restore(String s) {
        if (s == null || s.length() == 0) return;
        try {
            String[] p = s.split("\\|", -1);
            theme = Integer.parseInt(p[0]);
            soundOn = p[1].equals("1");
            vsComputer = p[2].equals("1");
            level = Integer.parseInt(p[3]);
            colorChoice = Integer.parseInt(p[4]);
            humanWhite = p[5].equals("1");
            flipped = p[6].equals("1");
            hasGame = p[7].equals("1");
            if (p[8].length() > 0) {
                for (String m : p[8].split(",")) {
                    int move = Integer.parseInt(m);
                    boolean ok = false;
                    for (int l : game.legalMoves()) ok |= l == move;
                    if (!ok) break;
                    game.make(move);
                }
            }
        } catch (RuntimeException e) {
            game = new Engine();
            hasGame = false;
        }
        status = game.status();
    }

    private void persist() {
        StringBuilder s = new StringBuilder();
        s.append(theme).append('|').append(soundOn ? 1 : 0).append('|').append(vsComputer ? 1 : 0).append('|')
                .append(level).append('|').append(colorChoice).append('|').append(humanWhite ? 1 : 0).append('|')
                .append(flipped ? 1 : 0).append('|').append(hasGame ? 1 : 0).append('|');
        for (int i = 0; i < game.plies(); i++) {
            if (i > 0) s.append(',');
            s.append(game.moveAt(i));
        }
        host.save(s.toString());
    }

    boolean soundOn() { return soundOn; }

    // ---------------------------------------------------------------- game flow

    private void newGame() {
        stopThinking();
        game = new Engine();
        status = Engine.PLAYING;
        humanWhite = colorChoice == 0 || (colorChoice == 2 && new Random().nextBoolean());
        flipped = vsComputer && !humanWhite;
        hasGame = true;
        menu = false;
        clearSelection();
        promotion = null;
        showResult = false;
        animMove = 0;
        hint = 0;
        persist();
        maybeThink();
    }

    private void resume() {
        menu = false;
        clearSelection();
        showResult = status != Engine.PLAYING;
        resultAt = now;
        maybeThink();
    }

    private boolean computerTurn() { return vsComputer && game.white != humanWhite; }

    private void maybeThink() {
        if (menu || status != Engine.PLAYING || !computerTurn() || thinking) return;
        thinking = true;
        hinting = false;
        host.think(game.copy(), level, ++ticket);
    }

    private void stopThinking() {
        ticket++;
        thinking = false;
        hinting = false;
        host.cancelThinking();
    }

    /** Called on the UI thread when the search finishes. */
    void onThought(int move, int forTicket) {
        if (forTicket != ticket || !thinking) return;
        thinking = false;
        if (hinting) {
            hinting = false;
            hint = move;
        } else if (move != 0) {
            play(move);
        }
        host.redraw();
    }

    private void play(int move) {
        boolean capture = game.board[Engine.to(move)] != 0 || Engine.isEnPassant(move);
        game.make(move);
        animMove = move;
        animStart = now;
        hint = 0;
        clearSelection();
        status = game.full() ? Engine.FIFTY : game.status();
        if (status != Engine.PLAYING) {
            showResult = true;
            resultAt = now + 650;
            host.sound(3);
        } else {
            host.sound(game.inCheck() ? 2 : capture ? 1 : 0);
        }
        persist();
        maybeThink();
    }

    private void undo() {
        if (game.plies() == 0) return;
        stopThinking();
        game.undo();
        // Against the computer, take back to the player's own turn.
        if (vsComputer && computerTurn() && game.plies() > 0) game.undo();
        status = game.status();
        showResult = false;
        promotion = null;
        animMove = 0;
        hint = 0;
        clearSelection();
        persist();
        maybeThink();
    }

    private void clearSelection() {
        selected = -1;
        targets.clear();
    }

    private void tapSquare(int sq) {
        if (status != Engine.PLAYING || computerTurn()) return;
        if (selected >= 0 && targets.contains(sq)) {
            List<Integer> found = new ArrayList<Integer>();
            for (int m : legal) if (Engine.from(m) == selected && Engine.to(m) == sq) found.add(m);
            if (thinking) stopThinking();
            if (found.size() > 1) {
                promotion = new int[found.size()];
                for (int i = 0; i < promotion.length; i++) promotion[i] = found.get(i);
            } else if (found.size() == 1) {
                play(found.get(0));
            }
            return;
        }
        int p = game.board[sq];
        if (p != 0 && (p > 0) == game.white && sq != selected) {
            selected = sq;
            legal = game.legalMoves();
            targets.clear();
            for (int m : legal) if (Engine.from(m) == sq) targets.add(Engine.to(m));
        } else {
            clearSelection();
        }
    }

    boolean back() {
        if (promotion != null) { promotion = null; clearSelection(); host.redraw(); return true; }
        if (!menu) {
            stopThinking();
            menu = true;
            persist();
            host.redraw();
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- touch

    void tap(float x, float y, long time) {
        now = time;
        for (int i = buttons.size() - 1; i >= 0; i--) {
            Button b = buttons.get(i);
            if (b.r.contains(x, y)) {
                press(b.id);
                host.redraw();
                return;
            }
        }
        if (!menu && promotion == null && !showResult && x >= bx + border && y >= by + border
                && x < bx + bs - border && y < by + bs - border) {
            int col = (int) ((x - bx - border) / cell), row = (int) ((y - by - border) / cell);
            int sq = row * 8 + col;
            tapSquare(flipped ? 63 - sq : sq);
            host.redraw();
        }
    }

    private void press(int id) {
        if (id >= 100 && id < 110) { vsComputer = id == 101; persist(); }
        else if (id >= 110 && id < 120) { level = id - 110; persist(); }
        else if (id >= 120 && id < 130) { colorChoice = id - 120; persist(); }
        else if (id >= 130 && id < 140) { theme = id - 130; persist(); }
        else if (id == 140) { soundOn = !soundOn; persist(); }
        else if (id == 1) newGame();
        else if (id == 2) resume();
        else if (id == 3) back();
        else if (id == 4) undo();
        else if (id == 5) {
            if (!thinking && status == Engine.PLAYING && !computerTurn()) {
                thinking = true;
                hinting = true;
                host.think(game.copy(), 2, ++ticket);
            }
        }
        else if (id == 6) { flipped = !flipped; persist(); }
        else if (id == 7) newGame();
        else if (id == 8) showResult = false;
        else if (id >= 200 && id < 210 && promotion != null) {
            for (int m : promotion) if (Engine.promo(m) == id - 200) { promotion = null; play(m); break; }
        }
    }

    // ---------------------------------------------------------------- drawing

    void layout(float width, float height, float top, float bottom) {
        w = width;
        h = height;
        topInset = top;
        bottomInset = bottom;
        // One unit is 1% of the width, limited on short or wide screens.
        u = Math.min(w, (h - top - bottom) * 0.54f) / 100f;
        bs = Math.min(w - 2 * u, (h - top - bottom) - 62 * u);
        border = bs * 0.042f;
        cell = (bs - 2 * border) / 8f;
        bx = (w - bs) / 2;
        float free = h - top - bottom;
        by = top + (free - bs) / 2 - u;
        boardKey = -1;
        art[0] = art[1] = null;
    }

    /** Draws one frame and returns true while something is still animating. */
    boolean draw(Canvas c, long time) {
        now = time;
        buttons.clear();
        background(c);
        if (menu) {
            drawMenu(c);
            return false;
        }
        return drawGame(c);
    }

    private void background(Canvas c) {
        Paint p = Art.fill(0xFF14111C);
        p.setShader(new LinearGradient(0, 0, 0, h, 0xFF241C33, 0xFF0B0A10, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        Paint glow = Art.fill(0xFF000000);
        glow.setShader(new RadialGradient(w / 2, h * 0.28f, w * 0.85f, 0x44A8742F, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, glow);
    }

    private Paint text(float size, int color, Typeface face, Paint.Align align) {
        Paint p = Art.fill(color);
        p.setTextSize(size);
        p.setTypeface(face);
        p.setTextAlign(align);
        return p;
    }

    private void label(Canvas c, String s, float x, float cy, Paint p) {
        c.drawText(s, x, cy - (p.ascent() + p.descent()) / 2, p);
    }

    private void button(Canvas c, RectF r, int id, String title, boolean strong, float size) {
        float rad = r.height() * 0.28f;
        RectF shadow = new RectF(r.left, r.top + u * 0.8f, r.right, r.bottom + u * 0.8f);
        c.drawRoundRect(shadow, rad, rad, Art.fill(0x55000000));
        Paint p = Art.fill(0xFF2B2438);
        if (strong) p.setShader(new LinearGradient(0, r.top, 0, r.bottom, 0xFFF6D890, 0xFFC08E3C, Shader.TileMode.CLAMP));
        else p.setShader(new LinearGradient(0, r.top, 0, r.bottom, 0xFF3A3149, 0xFF241E31, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, p);
        c.drawRoundRect(r, rad, rad, Art.stroke(strong ? 0xFFFFEDC0 : 0x33FFFFFF, u * 0.25f));
        label(c, title, r.centerX(), r.centerY(), text(size, strong ? 0xFF2A1A05 : CREAM, serif, Paint.Align.CENTER));
        buttons.add(new Button(r, id));
    }

    private void segments(Canvas c, float y, String title, String[] options, int chosen, int baseId, boolean enabled) {
        float left = 8 * u + (w - 100 * u) / 2, width = 84 * u;
        label(c, title, left + u, y, text(3.2f * u, MUTED, sans, Paint.Align.LEFT));
        float top = y + 3 * u, height = 9.5f * u, each = width / options.length;
        RectF track = new RectF(left, top, left + width, top + height);
        c.drawRoundRect(track, height / 2, height / 2, Art.fill(0xFF1B1725));
        c.drawRoundRect(track, height / 2, height / 2, Art.stroke(0x33FFFFFF, u * 0.25f));
        for (int i = 0; i < options.length; i++) {
            RectF r = new RectF(left + i * each, top, left + (i + 1) * each, top + height);
            boolean on = i == chosen && enabled;
            if (on) {
                RectF in = new RectF(r.left + u * 0.8f, r.top + u * 0.8f, r.right - u * 0.8f, r.bottom - u * 0.8f);
                Paint p = Art.fill(GOLD);
                p.setShader(new LinearGradient(0, in.top, 0, in.bottom, 0xFFF3D48C, 0xFFC4923F, Shader.TileMode.CLAMP));
                c.drawRoundRect(in, in.height() / 2, in.height() / 2, p);
            }
            int col = on ? 0xFF2A1A05 : enabled ? CREAM : 0xFF5A5468;
            label(c, options[i], r.centerX(), r.centerY(), text(3.7f * u, col, serif, Paint.Align.CENTER));
            if (enabled) buttons.add(new Button(r, baseId + i));
        }
    }

    private void drawMenu(Canvas c) {
        float total = 150 * u;
        float y = topInset + Math.max(0, (h - topInset - bottomInset - total) / 2);
        if (art[0] == null) {
            art[0] = Art.piece(Engine.KING, true, (int) (34 * u));
            art[1] = Art.piece(Engine.KNIGHT, false, (int) (29 * u));
        }
        float cx = w / 2;
        Paint halo = Art.fill(0xFF000000);
        halo.setShader(new RadialGradient(cx, y + 22 * u, 30 * u, 0x66E7C274, 0x00000000, Shader.TileMode.CLAMP));
        c.drawCircle(cx, y + 22 * u, 30 * u, halo);
        c.drawBitmap(art[1], cx - 1 * u, y + 9 * u, null);
        c.drawBitmap(art[0], cx - 26 * u, y + 4 * u, null);

        Paint title = text(11.5f * u, GOLD, serif, Paint.Align.CENTER);
        title.setShader(new LinearGradient(0, y + 39 * u, 0, y + 50 * u, 0xFFFFE9B0, 0xFFC0883A, Shader.TileMode.CLAMP));
        label(c, "ROYAL CHESS", cx, y + 46 * u, title);
        c.drawLine(cx - 24 * u, y + 54 * u, cx - 4 * u, y + 54 * u, Art.stroke(0x88E7C274, u * 0.3f));
        c.drawLine(cx + 4 * u, y + 54 * u, cx + 24 * u, y + 54 * u, Art.stroke(0x88E7C274, u * 0.3f));
        diamond(c, cx, y + 54 * u, 1.6f * u, GOLD);

        float row = y + 62 * u;
        segments(c, row, "OPPONENT", new String[]{"2 Players", "Computer"}, vsComputer ? 1 : 0, 100, true);
        segments(c, row + 16 * u, "DIFFICULTY", LEVELS, level, 110, vsComputer);
        segments(c, row + 32 * u, "PLAY AS", new String[]{"White", "Black", "Random"}, colorChoice, 120, vsComputer);
        segments(c, row + 48 * u, "BOARD", Art.THEME_NAMES, theme, 130, true);

        float left = 8 * u + (w - 100 * u) / 2;
        float by0 = row + 65 * u;
        boolean canResume = hasGame && game.plies() > 0 && status == Engine.PLAYING;
        if (canResume) {
            button(c, new RectF(left, by0, left + 40 * u, by0 + 12 * u), 2, "Continue", false, 4.6f * u);
            button(c, new RectF(left + 44 * u, by0, left + 84 * u, by0 + 12 * u), 1, "New Game", true, 4.6f * u);
        } else {
            button(c, new RectF(left, by0, left + 84 * u, by0 + 12 * u), 1, "Play", true, 5.4f * u);
        }
        RectF snd = new RectF(cx - 18 * u, by0 + 15 * u, cx + 18 * u, by0 + 22 * u);
        label(c, soundOn ? "Sound: on" : "Sound: off", cx, snd.centerY(), text(3.4f * u, MUTED, sans, Paint.Align.CENTER));
        buttons.add(new Button(snd, 140));
    }

    private void diamond(Canvas c, float x, float y, float r, int color) {
        Path p = new Path();
        p.moveTo(x, y - r);
        p.lineTo(x + r, y);
        p.lineTo(x, y + r);
        p.lineTo(x - r, y);
        p.close();
        c.drawPath(p, Art.fill(color));
    }

    private void ensureBitmaps() {
        int key = theme * 2 + (flipped ? 1 : 0);
        if (boardBmp == null || key != boardKey || boardBmp.getWidth() != (int) bs) {
            boardBmp = Art.board((int) bs, border, theme, flipped);
            boardKey = key;
        }
        if (pieceSize != (int) cell) {
            pieceSize = (int) cell;
            for (int t = 1; t <= 6; t++) {
                pieces[6 + t] = Art.piece(t, true, pieceSize);
                pieces[6 - t] = Art.piece(t, false, pieceSize);
            }
        }
    }

    private float squareX(int sq) { return bx + border + ((flipped ? 63 - sq : sq) & 7) * cell; }
    private float squareY(int sq) { return by + border + ((flipped ? 63 - sq : sq) >> 3) * cell; }

    private void tint(Canvas c, int sq, int color) {
        float x = squareX(sq), y = squareY(sq);
        c.drawRect(x, y, x + cell, y + cell, Art.fill(color));
    }

    private boolean drawGame(Canvas c) {
        ensureBitmaps();
        float t = animMove == 0 ? 1f : Math.min(1f, (now - animStart) / (float) SLIDE_MS);
        boolean moving = t < 1f;

        float headerY = Math.max(topInset + 7 * u, (topInset + by - 15.5f * u) / 2);
        button(c, new RectF(bx + u, headerY - 4.5f * u, bx + 20 * u, headerY + 4.5f * u), 3, "Menu", false, 3.6f * u);
        label(c, "ROYAL CHESS", w / 2, headerY, text(4.6f * u, GOLD, serif, Paint.Align.CENTER));
        String mode = vsComputer ? LEVELS[level] : "2 Players";
        label(c, mode, bx + bs - 2 * u, headerY, text(3.3f * u, MUTED, sans, Paint.Align.RIGHT));

        boolean bottomIsWhite = !flipped;
        card(c, by - 15.5f * u, !bottomIsWhite);
        card(c, by + bs + 2.5f * u, bottomIsWhite);

        c.drawRoundRect(new RectF(bx + u, by + 2 * u, bx + bs + u, by + bs + 2.4f * u), border, border, Art.fill(0x66000000));
        c.drawBitmap(boardBmp, bx, by, null);

        if (game.plies() > 0) {
            int last = game.moveAt(game.plies() - 1);
            tint(c, Engine.from(last), 0x55F7D154);
            tint(c, Engine.to(last), 0x77F7D154);
        }
        if (selected >= 0) {
            tint(c, selected, 0x8848C9A9);
            float x = squareX(selected), y = squareY(selected);
            c.drawRect(x + u * 0.3f, y + u * 0.3f, x + cell - u * 0.3f, y + cell - u * 0.3f, Art.stroke(0xFFB9FFEA, u * 0.6f));
        }
        if (game.inCheck() && !moving) {
            int k = game.kingSquare(game.white);
            float cx = squareX(k) + cell / 2, cy = squareY(k) + cell / 2;
            Paint red = Art.fill(0xFF000000);
            red.setShader(new RadialGradient(cx, cy, cell * 0.68f,
                    new int[]{0xFFFF2D2D, 0xCCFF2D2D, 0x00FF2D2D}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, cell * 0.68f, red);
        }

        // Squares involved in the running animation.
        int mFrom = -1, mTo = -1, rookFrom = -1, rookTo = -1;
        if (moving) {
            mFrom = Engine.from(animMove);
            mTo = Engine.to(animMove);
            if (Engine.isCastle(animMove)) {
                rookFrom = mTo > mFrom ? mFrom + 3 : mFrom - 4;
                rookTo = mTo > mFrom ? mFrom + 1 : mFrom - 1;
            }
            int captured = game.capturedAt(game.plies() - 1);
            if (captured != 0) {
                int capSq = Engine.isEnPassant(animMove) ? (game.white ? mTo - 8 : mTo + 8) : mTo;
                c.drawBitmap(pieces[captured + 6], squareX(capSq), squareY(capSq), null);
            }
        }
        for (int sq = 0; sq < 64; sq++) {
            int p = game.board[sq];
            if (p == 0 || (moving && (sq == mTo || sq == rookTo))) continue;
            float lift = sq == selected ? cell * 0.07f : 0;
            c.drawBitmap(pieces[p + 6], squareX(sq), squareY(sq) - lift, null);
        }
        if (moving) {
            float e = t * t * (3 - 2 * t);
            slide(c, mFrom, mTo, e, (float) Math.sin(Math.PI * t) * cell * 0.22f);
            if (rookFrom >= 0) slide(c, rookFrom, rookTo, e, 0);
        }

        for (int sq : targets) {
            float cx = squareX(sq) + cell / 2, cy = squareY(sq) + cell / 2;
            if (game.board[sq] != 0) {
                c.drawCircle(cx, cy, cell * 0.45f, Art.stroke(0xCC1FBF94, cell * 0.09f));
            } else {
                c.drawCircle(cx, cy, cell * 0.17f, Art.fill(0xAA0F6F56));
                c.drawCircle(cx, cy, cell * 0.12f, Art.fill(0xEE4FE3BC));
            }
        }
        if (hint != 0) arrow(c, Engine.from(hint), Engine.to(hint));

        float barY = by + bs + 18 * u;
        float maxBar = h - bottomInset - 12 * u;
        if (barY > maxBar) barY = maxBar;
        String[] names = {"Undo", "Hint", "Flip", "New"};
        int[] ids = {4, 5, 6, 7};
        float each = (bs - 2 * u) / 4;
        for (int i = 0; i < 4; i++) {
            RectF r = new RectF(bx + u + i * each + u, barY, bx + u + (i + 1) * each - u, barY + 10.5f * u);
            button(c, r, ids[i], names[i], false, 3.9f * u);
        }

        boolean more = moving || (thinking && !menu);
        if (promotion != null) drawPromotion(c);
        if (showResult) {
            if (now >= resultAt) drawResult(c);
            more |= now < resultAt + 4200;
        }
        return more;
    }

    private void slide(Canvas c, int from, int to, float e, float hop) {
        float x = squareX(from) + (squareX(to) - squareX(from)) * e;
        float y = squareY(from) + (squareY(to) - squareY(from)) * e - hop;
        c.drawBitmap(pieces[game.board[to] + 6], x, y, null);
    }

    private void arrow(Canvas c, int from, int to) {
        float x1 = squareX(from) + cell / 2, y1 = squareY(from) + cell / 2;
        float x2 = squareX(to) + cell / 2, y2 = squareY(to) + cell / 2;
        float len = (float) Math.hypot(x2 - x1, y2 - y1), dx = (x2 - x1) / len, dy = (y2 - y1) / len;
        float head = cell * 0.42f, bx2 = x2 - dx * head, by2 = y2 - dy * head;
        c.drawLine(x1, y1, bx2, by2, Art.stroke(0xDD38B6FF, cell * 0.16f));
        Path p = new Path();
        p.moveTo(x2, y2);
        p.lineTo(bx2 - dy * head * 0.6f, by2 + dx * head * 0.6f);
        p.lineTo(bx2 + dy * head * 0.6f, by2 - dx * head * 0.6f);
        p.close();
        c.drawPath(p, Art.fill(0xDD38B6FF));
    }

    /** Player panel: who it is, whose turn, and the pieces they have taken. */
    private void card(Canvas c, float top, boolean isWhite) {
        RectF r = new RectF(bx + u, top, bx + bs - u, top + 13 * u);
        boolean active = status == Engine.PLAYING && game.white == isWhite;
        Paint bg = Art.fill(0xFF221C2F);
        bg.setShader(new LinearGradient(r.left, 0, r.right, 0, active ? 0xFF463555 : 0xFF241E31, 0xFF1A1624, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 3 * u, 3 * u, bg);
        c.drawRoundRect(r, 3 * u, 3 * u, Art.stroke(active ? GOLD : 0x22FFFFFF, u * (active ? 0.45f : 0.25f)));

        float cx = r.left + 7.5f * u, cy = r.centerY();
        c.drawCircle(cx, cy, 4.8f * u, Art.fill(isWhite ? 0xFF5B5068 : 0xFFCDBB95));
        c.drawBitmap(pieces[isWhite ? 6 + Engine.KING : 6 - Engine.KING], null,
                new RectF(cx - 4.4f * u, cy - 4.6f * u, cx + 4.4f * u, cy + 4.2f * u), null);

        String name;
        if (!vsComputer) name = isWhite ? "White" : "Black";
        else name = isWhite == humanWhite ? "You" : "Computer";
        float tx = r.left + 15 * u;
        label(c, name, tx, r.top + 4.2f * u, text(4 * u, CREAM, serif, Paint.Align.LEFT));

        int[] taken = new int[7];
        int material = 0;
        for (int i = 0; i < game.plies(); i++) {
            int cap = game.capturedAt(i);
            if (cap != 0 && (cap < 0) == isWhite) taken[Math.abs(cap)]++;
        }
        int[] value = {0, 1, 3, 3, 5, 9, 0};
        for (int sq = 0; sq < 64; sq++) {
            int p = game.board[sq];
            if (p != 0) material += (p > 0) == isWhite ? value[Math.abs(p)] : -value[Math.abs(p)];
        }
        float x = tx - u, s = 5.6f * u;
        for (int type = 1; type <= 5; type++) {
            for (int i = 0; i < taken[type]; i++) {
                Bitmap b = pieces[isWhite ? 6 - type : 6 + type];
                c.drawBitmap(b, null, new RectF(x, r.top + 6.6f * u, x + s, r.top + 6.6f * u + s), null);
                x += i == taken[type] - 1 ? s * 0.8f : s * 0.45f;
            }
        }
        if (material > 0) label(c, "+" + material, x + 2 * u, r.top + 9.6f * u, text(3.2f * u, GOLD, sans, Paint.Align.LEFT));

        if (active) {
            boolean computer = vsComputer && isWhite != humanWhite;
            String s2 = computer ? "Thinking" : hinting ? "Finding a hint" : game.inCheck() ? "Check!" : "Your turn";
            if (!vsComputer && !hinting && !game.inCheck()) s2 = "To move";
            Paint p = text(3.4f * u, game.inCheck() && !computer ? 0xFFFF8A80 : GOLD, sans, Paint.Align.RIGHT);
            float right = r.right - 4 * u;
            if (computer || hinting) {
                for (int i = 0; i < 3; i++) {
                    float a = (float) Math.sin(now / 160.0 - i * 0.9);
                    c.drawCircle(r.right - 8 * u + i * 2.2f * u, cy - Math.max(0, a) * u, 0.7f * u, Art.fill(GOLD));
                }
                right = r.right - 11 * u;
            }
            label(c, s2, right, cy, p);
        }
    }

    private RectF dialog(Canvas c, float height) {
        c.drawRect(0, 0, w, h, Art.fill(0xAA050308));
        buttons.clear();
        float cy = by + bs / 2;
        RectF r = new RectF(w / 2 - 40 * u, cy - height / 2, w / 2 + 40 * u, cy + height / 2);
        Paint p = Art.fill(0xFF2A2338);
        p.setShader(new LinearGradient(0, r.top, 0, r.bottom, 0xFF352B47, 0xFF18141F, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 5 * u, 5 * u, p);
        c.drawRoundRect(r, 5 * u, 5 * u, Art.stroke(GOLD, u * 0.5f));
        return r;
    }

    private void drawPromotion(Canvas c) {
        RectF r = dialog(c, 34 * u);
        label(c, "Promote your pawn", w / 2, r.top + 7 * u, text(4.6f * u, GOLD, serif, Paint.Align.CENTER));
        int[] types = {Engine.QUEEN, Engine.ROOK, Engine.BISHOP, Engine.KNIGHT};
        float s = 17 * u, x = w / 2 - 2 * s - 1.5f * u;
        for (int type : types) {
            RectF box = new RectF(x, r.top + 13 * u, x + s, r.top + 13 * u + s);
            c.drawRoundRect(box, 3 * u, 3 * u, Art.fill(game.white ? 0xFF5B4C6E : 0xFFCDBB95));
            c.drawBitmap(pieces[game.white ? 6 + type : 6 - type], null, box, null);
            buttons.add(new Button(box, 200 + type));
            x += s + u;
        }
    }

    private void drawResult(Canvas c) {
        String title, sub;
        boolean celebrate = false;
        if (status == Engine.CHECKMATE) {
            boolean whiteWon = !game.white;
            if (vsComputer) {
                celebrate = whiteWon == humanWhite;
                title = celebrate ? "Victory!" : "Defeat";
                sub = "Checkmate";
            } else {
                celebrate = true;
                title = (whiteWon ? "White" : "Black") + " wins";
                sub = "Checkmate";
            }
        } else {
            title = "Draw";
            sub = status == Engine.STALEMATE ? "Stalemate" : status == Engine.REPETITION ? "Threefold repetition"
                    : status == Engine.MATERIAL ? "Not enough material to mate" : "Fifty-move rule";
        }
        RectF r = dialog(c, 52 * u);
        Paint tp = text(10 * u, GOLD, serif, Paint.Align.CENTER);
        label(c, title, w / 2, r.top + 13 * u, tp);
        label(c, sub, w / 2, r.top + 24 * u, text(4 * u, CREAM, sans, Paint.Align.CENTER));
        button(c, new RectF(w / 2 - 34 * u, r.top + 31 * u, w / 2 - 2 * u, r.top + 42 * u), 8, "View board", false, 3.8f * u);
        button(c, new RectF(w / 2 + 2 * u, r.top + 31 * u, w / 2 + 34 * u, r.top + 42 * u), 7, "Play again", true, 3.8f * u);

        float secs = (now - resultAt) / 1000f;
        if (celebrate && secs < 4.2f) {
            Random rnd = new Random(11);
            int[] colors = {0xFFFFD36B, 0xFF4FE3BC, 0xFFFF7A90, 0xFF6BB8FF, 0xFFF7EDD8};
            for (int i = 0; i < 90; i++) {
                float x = rnd.nextFloat() * w;
                float y = -rnd.nextFloat() * h * 0.6f + secs * h * (0.25f + rnd.nextFloat() * 0.3f);
                c.save();
                c.translate(x + (float) Math.sin(secs * 3 + i) * 2 * u, y);
                c.rotate(secs * 200 + i * 37);
                c.drawRect(-u, -u * 0.5f, u, u * 0.5f, Art.fill(colors[i % colors.length]));
                c.restore();
            }
        }
    }
}
