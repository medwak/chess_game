package com.isaac.royalchess;

import java.util.Random;

/** Rules of chess plus the computer opponent. No Android dependencies. */
public final class Engine {
    public static final int PAWN = 1, KNIGHT = 2, BISHOP = 3, ROOK = 4, QUEEN = 5, KING = 6;
    private static final int EP = 1, CASTLE = 2, DOUBLE = 4;
    private static final int MAX = 1024;

    /** Index = row * 8 + column, row 0 is rank 8. Positive is white, negative is black. */
    public final int[] board = new int[64];
    public boolean white = true;
    private int castling = 15;   // 1 WK, 2 WQ, 4 BK, 8 BQ
    private int epSquare = -1;
    private int halfmove = 0;
    private int ply = 0;
    private long key;
    private final int[] hMove = new int[MAX], hCaptured = new int[MAX], hCastling = new int[MAX],
            hEp = new int[MAX], hHalf = new int[MAX];
    private final long[] hKey = new long[MAX];

    private static final long[][] Z = new long[13][64];
    private static final long[] ZC = new long[16], ZE = new long[64];
    private static final long ZSIDE;
    static {
        Random r = new Random(20261207L);
        for (long[] a : Z) for (int i = 0; i < 64; i++) a[i] = r.nextLong();
        for (int i = 0; i < 16; i++) ZC[i] = r.nextLong();
        for (int i = 0; i < 64; i++) ZE[i] = r.nextLong();
        ZSIDE = r.nextLong();
    }

    public Engine() { setFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"); }

    public void setFen(String fen) {
        String[] p = fen.split(" ");
        java.util.Arrays.fill(board, 0);
        int i = 0;
        for (char ch : p[0].toCharArray()) {
            if (ch == '/') continue;
            if (Character.isDigit(ch)) { i += ch - '0'; continue; }
            int t = "pnbrqk".indexOf(Character.toLowerCase(ch)) + 1;
            board[i++] = Character.isUpperCase(ch) ? t : -t;
        }
        white = p[1].equals("w");
        castling = 0;
        if (p[2].contains("K")) castling |= 1;
        if (p[2].contains("Q")) castling |= 2;
        if (p[2].contains("k")) castling |= 4;
        if (p[2].contains("q")) castling |= 8;
        epSquare = p[3].equals("-") ? -1 : (8 - (p[3].charAt(1) - '0')) * 8 + p[3].charAt(0) - 'a';
        halfmove = p.length > 4 ? Integer.parseInt(p[4]) : 0;
        ply = 0;
        key = 0;
        for (int s = 0; s < 64; s++) if (board[s] != 0) key ^= Z[board[s] + 6][s];
        key ^= ZC[castling];
        if (epSquare >= 0) key ^= ZE[epSquare];
        if (!white) key ^= ZSIDE;
    }

    public Engine copy() {
        Engine e = new Engine();
        System.arraycopy(board, 0, e.board, 0, 64);
        e.white = white; e.castling = castling; e.epSquare = epSquare;
        e.halfmove = halfmove; e.ply = ply; e.key = key;
        System.arraycopy(hMove, 0, e.hMove, 0, ply);
        System.arraycopy(hCaptured, 0, e.hCaptured, 0, ply);
        System.arraycopy(hCastling, 0, e.hCastling, 0, ply);
        System.arraycopy(hEp, 0, e.hEp, 0, ply);
        System.arraycopy(hHalf, 0, e.hHalf, 0, ply);
        System.arraycopy(hKey, 0, e.hKey, 0, ply);
        return e;
    }

    public static int from(int m) { return m & 63; }
    public static int to(int m) { return (m >> 6) & 63; }
    public static int promo(int m) { return (m >> 12) & 7; }
    public static boolean isEnPassant(int m) { return ((m >> 16) & EP) != 0; }
    public static boolean isCastle(int m) { return ((m >> 16) & CASTLE) != 0; }
    private static int mv(int f, int t, int promo, int flag) { return f | (t << 6) | (promo << 12) | (flag << 16); }

    public int plies() { return ply; }
    public int moveAt(int i) { return hMove[i]; }
    public int capturedAt(int i) { return hCaptured[i]; }
    public boolean full() { return ply >= MAX - 80; }

    // ---------------------------------------------------------------- move generation

    private static final int[][] KN = {{-2,-1},{-2,1},{-1,-2},{-1,2},{1,-2},{1,2},{2,-1},{2,1}};
    private static final int[][] DIAG = {{-1,-1},{-1,1},{1,-1},{1,1}};
    private static final int[][] ORTH = {{-1,0},{1,0},{0,-1},{0,1}};

    private boolean attacked(int sq, boolean byWhite) {
        int r = sq >> 3, c = sq & 7, s = byWhite ? 1 : -1;
        int pr = byWhite ? r + 1 : r - 1;
        if (pr >= 0 && pr < 8) {
            if (c > 0 && board[pr * 8 + c - 1] == s * PAWN) return true;
            if (c < 7 && board[pr * 8 + c + 1] == s * PAWN) return true;
        }
        for (int[] d : KN) {
            int y = r + d[0], x = c + d[1];
            if (y >= 0 && y < 8 && x >= 0 && x < 8 && board[y * 8 + x] == s * KNIGHT) return true;
        }
        return ray(r, c, DIAG, s * BISHOP, s * QUEEN, s * KING) || ray(r, c, ORTH, s * ROOK, s * QUEEN, s * KING);
    }

    private boolean ray(int r, int c, int[][] dirs, int a, int b, int king) {
        for (int[] d : dirs) {
            int y = r + d[0], x = c + d[1];
            boolean first = true;
            while (y >= 0 && y < 8 && x >= 0 && x < 8) {
                int p = board[y * 8 + x];
                if (p != 0) {
                    if (p == a || p == b || (first && p == king)) return true;
                    break;
                }
                first = false;
                y += d[0]; x += d[1];
            }
        }
        return false;
    }

    public int kingSquare(boolean w) {
        int k = w ? KING : -KING;
        for (int i = 0; i < 64; i++) if (board[i] == k) return i;
        return -1;
    }

    public boolean inCheck() { return attacked(kingSquare(white), !white); }

    private int gen(int[] out, boolean capturesOnly) {
        int n = 0, s = white ? 1 : -1;
        for (int sq = 0; sq < 64; sq++) {
            int p = board[sq] * s;
            if (p <= 0) continue;
            int r = sq >> 3, c = sq & 7;
            if (p == PAWN) {
                int dir = white ? -1 : 1, y = r + dir;
                boolean last = y == 0 || y == 7;
                int one = y * 8 + c;
                if (board[one] == 0 && (!capturesOnly || last)) {
                    if (last) { for (int q = QUEEN; q >= KNIGHT; q--) out[n++] = mv(sq, one, q, 0); }
                    else {
                        out[n++] = mv(sq, one, 0, 0);
                        if (r == (white ? 6 : 1) && board[one + dir * 8] == 0) out[n++] = mv(sq, one + dir * 8, 0, DOUBLE);
                    }
                }
                for (int dx = -1; dx <= 1; dx += 2) {
                    int x = c + dx;
                    if (x < 0 || x > 7) continue;
                    int t = y * 8 + x;
                    if (board[t] * s < 0) {
                        if (last) { for (int q = QUEEN; q >= KNIGHT; q--) out[n++] = mv(sq, t, q, 0); }
                        else out[n++] = mv(sq, t, 0, 0);
                    } else if (t == epSquare) out[n++] = mv(sq, t, 0, EP);
                }
            } else if (p == KNIGHT || p == KING) {
                for (int i = 0; i < (p == KNIGHT ? 8 : 4); i++) {
                    n = step(out, n, sq, r, c, p == KNIGHT ? KN[i] : DIAG[i], s, capturesOnly);
                    if (p == KING) n = step(out, n, sq, r, c, ORTH[i], s, capturesOnly);
                }
                if (p == KING && !capturesOnly) n = castles(out, n, sq);
            } else {
                if (p == BISHOP || p == QUEEN) n = slide(out, n, sq, r, c, DIAG, s, capturesOnly);
                if (p == ROOK || p == QUEEN) n = slide(out, n, sq, r, c, ORTH, s, capturesOnly);
            }
        }
        return n;
    }

    private int step(int[] out, int n, int sq, int r, int c, int[] d, int s, boolean caps) {
        int y = r + d[0], x = c + d[1];
        if (y < 0 || y > 7 || x < 0 || x > 7) return n;
        int t = y * 8 + x, q = board[t] * s;
        if (q < 0 || (q == 0 && !caps)) out[n++] = mv(sq, t, 0, 0);
        return n;
    }

    private int slide(int[] out, int n, int sq, int r, int c, int[][] dirs, int s, boolean caps) {
        for (int[] d : dirs) {
            int y = r + d[0], x = c + d[1];
            while (y >= 0 && y < 8 && x >= 0 && x < 8) {
                int t = y * 8 + x, q = board[t] * s;
                if (q > 0) break;
                if (q < 0 || !caps) out[n++] = mv(sq, t, 0, 0);
                if (q < 0) break;
                y += d[0]; x += d[1];
            }
        }
        return n;
    }

    private int castles(int[] out, int n, int sq) {
        int home = white ? 60 : 4;
        if (sq != home || attacked(home, !white)) return n;
        int rook = white ? ROOK : -ROOK;
        if ((castling & (white ? 1 : 4)) != 0 && board[home + 3] == rook && board[home + 1] == 0 && board[home + 2] == 0
                && !attacked(home + 1, !white) && !attacked(home + 2, !white))
            out[n++] = mv(home, home + 2, 0, CASTLE);
        if ((castling & (white ? 2 : 8)) != 0 && board[home - 4] == rook && board[home - 1] == 0 && board[home - 2] == 0
                && board[home - 3] == 0 && !attacked(home - 1, !white) && !attacked(home - 2, !white))
            out[n++] = mv(home, home - 2, 0, CASTLE);
        return n;
    }

    private static int rights(int sq) {
        switch (sq) {
            case 60: return ~3;
            case 63: return ~1;
            case 56: return ~2;
            case 4: return ~12;
            case 7: return ~4;
            case 0: return ~8;
            default: return ~0;
        }
    }

    public void make(int m) {
        int f = from(m), t = to(m), flag = m >> 16, p = board[f];
        int capSq = (flag & EP) != 0 ? (white ? t + 8 : t - 8) : t;
        int cap = board[capSq];
        hMove[ply] = m; hCaptured[ply] = cap; hCastling[ply] = castling; hEp[ply] = epSquare;
        hHalf[ply] = halfmove; hKey[ply] = key;
        ply++;
        if (cap != 0) { key ^= Z[cap + 6][capSq]; board[capSq] = 0; }
        int placed = promo(m) != 0 ? (white ? promo(m) : -promo(m)) : p;
        board[f] = 0; board[t] = placed;
        key ^= Z[p + 6][f] ^ Z[placed + 6][t];
        if ((flag & CASTLE) != 0) {
            int rf = t > f ? f + 3 : f - 4, rt = t > f ? f + 1 : f - 1, rook = board[rf];
            board[rt] = rook; board[rf] = 0;
            key ^= Z[rook + 6][rf] ^ Z[rook + 6][rt];
        }
        key ^= ZC[castling];
        castling &= rights(f) & rights(t);
        key ^= ZC[castling];
        if (epSquare >= 0) key ^= ZE[epSquare];
        epSquare = -1;
        if ((flag & DOUBLE) != 0) {
            // Only record en passant when a capture is actually possible (matters for repetition).
            if (((t & 7) > 0 && board[t - 1] == -p) || ((t & 7) < 7 && board[t + 1] == -p)) {
                epSquare = (f + t) / 2;
                key ^= ZE[epSquare];
            }
        }
        halfmove = (cap != 0 || Math.abs(p) == PAWN) ? 0 : halfmove + 1;
        white = !white;
        key ^= ZSIDE;
    }

    public void undo() {
        ply--;
        int m = hMove[ply], f = from(m), t = to(m), flag = m >> 16;
        white = !white;
        int p = promo(m) != 0 ? (white ? PAWN : -PAWN) : board[t];
        board[f] = p; board[t] = 0;
        int capSq = (flag & EP) != 0 ? (white ? t + 8 : t - 8) : t;
        board[capSq] = hCaptured[ply];
        if ((flag & CASTLE) != 0) {
            int rf = t > f ? f + 3 : f - 4, rt = t > f ? f + 1 : f - 1;
            board[rf] = board[rt]; board[rt] = 0;
        }
        castling = hCastling[ply]; epSquare = hEp[ply]; halfmove = hHalf[ply]; key = hKey[ply];
    }

    public int[] legalMoves() {
        int[] tmp = new int[256];
        int n = gen(tmp, false), k = 0;
        for (int i = 0; i < n; i++) {
            make(tmp[i]);
            if (!attacked(kingSquare(!white), white)) tmp[k++] = tmp[i];
            undo();
        }
        return java.util.Arrays.copyOf(tmp, k);
    }

    public static final int PLAYING = 0, CHECKMATE = 1, STALEMATE = 2, FIFTY = 3, REPETITION = 4, MATERIAL = 5;

    public int status() {
        if (legalMoves().length == 0) return inCheck() ? CHECKMATE : STALEMATE;
        if (halfmove >= 100) return FIFTY;
        if (repetitions() >= 2) return REPETITION;
        if (insufficient()) return MATERIAL;
        return PLAYING;
    }

    private int repetitions() {
        int n = 0;
        for (int i = ply - 2; i >= 0 && i >= ply - halfmove; i -= 2) if (hKey[i] == key) n++;
        return n;
    }

    private boolean insufficient() {
        int minors = 0, bishops = 0, colors = 0;
        for (int i = 0; i < 64; i++) {
            int t = Math.abs(board[i]);
            if (t == PAWN || t == ROOK || t == QUEEN) return false;
            if (t == KNIGHT) minors++;
            if (t == BISHOP) { minors++; bishops++; colors |= 1 << (((i >> 3) + (i & 7)) & 1); }
        }
        return minors <= 1 || (bishops == minors && colors != 3);
    }

    public long perft(int depth) {
        if (depth == 0) return 1;
        long n = 0;
        for (int m : legalMoves()) { make(m); n += perft(depth - 1); undo(); }
        return n;
    }

    // ---------------------------------------------------------------- computer opponent

    private static final int[] VALUE = {0, 100, 320, 330, 500, 900, 0};
    private static final int[][] PST = {
        {},
        { 0,0,0,0,0,0,0,0, 50,50,50,50,50,50,50,50, 10,10,20,30,30,20,10,10, 5,5,10,25,25,10,5,5,
          0,0,0,22,22,0,0,0, 5,-5,-10,0,0,-10,-5,5, 5,10,10,-20,-20,10,10,5, 0,0,0,0,0,0,0,0 },
        { -50,-40,-30,-30,-30,-30,-40,-50, -40,-20,0,0,0,0,-20,-40, -30,0,10,15,15,10,0,-30, -30,5,15,20,20,15,5,-30,
          -30,0,15,20,20,15,0,-30, -30,5,10,15,15,10,5,-30, -40,-20,0,5,5,0,-20,-40, -50,-40,-30,-30,-30,-30,-40,-50 },
        { -20,-10,-10,-10,-10,-10,-10,-20, -10,0,0,0,0,0,0,-10, -10,0,5,10,10,5,0,-10, -10,5,5,10,10,5,5,-10,
          -10,0,10,10,10,10,0,-10, -10,10,10,10,10,10,10,-10, -10,5,0,0,0,0,5,-10, -20,-10,-10,-10,-10,-10,-10,-20 },
        { 0,0,0,0,0,0,0,0, 5,10,10,10,10,10,10,5, -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5,
          -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5, 0,0,0,5,5,0,0,0 },
        { -20,-10,-10,-5,-5,-10,-10,-20, -10,0,0,0,0,0,0,-10, -10,0,5,5,5,5,0,-10, -5,0,5,5,5,5,0,-5,
          0,0,5,5,5,5,0,-5, -10,5,5,5,5,5,0,-10, -10,0,5,0,0,0,0,-10, -20,-10,-10,-5,-5,-10,-10,-20 },
        { -30,-40,-40,-50,-50,-40,-40,-30, -30,-40,-40,-50,-50,-40,-40,-30, -30,-40,-40,-50,-50,-40,-40,-30,
          -30,-40,-40,-50,-50,-40,-40,-30, -20,-30,-30,-40,-40,-30,-30,-20, -10,-20,-20,-20,-20,-20,-20,-10,
          20,20,0,0,0,0,20,20, 20,30,10,0,0,10,30,20 }
    };

    private int evaluate() {
        int score = 0, heavy = 0;
        for (int i = 0; i < 64; i++) {
            int t = Math.abs(board[i]);
            if (t >= KNIGHT && t <= QUEEN) heavy += VALUE[t];
        }
        boolean end = heavy <= 2600;
        for (int i = 0; i < 64; i++) {
            int p = board[i];
            if (p == 0) continue;
            int t = Math.abs(p), sq = p > 0 ? i : i ^ 56;
            int v = VALUE[t];
            if (t == KING && end) {
                v += 40 - 10 * (Math.abs(2 * (sq >> 3) - 7) + Math.abs(2 * (sq & 7) - 7)) / 2;
            } else v += PST[t][sq];
            if (t == PAWN && end) v += (6 - (sq >> 3)) * 8;
            score += p > 0 ? v : -v;
        }
        // In a won endgame, drive the losing king to the edge and bring ours closer.
        if (end && Math.abs(score) > 300) {
            boolean w = score > 0;
            int lk = kingSquare(!w), wk = kingSquare(w);
            int edge = Math.abs(2 * (lk >> 3) - 7) + Math.abs(2 * (lk & 7) - 7);
            int dist = Math.abs((lk >> 3) - (wk >> 3)) + Math.abs((lk & 7) - (wk & 7));
            int bonus = edge * 6 + (14 - dist) * 5;
            score += w ? bonus : -bonus;
        }
        return white ? score : -score;
    }

    private static final int MATE = 100000, INF = 1000000;
    private volatile boolean stop;
    private long deadline;
    private int nodes;
    private final int[][] killers = new int[128][2];

    public void cancel() { stop = true; }

    private boolean outOfTime() {
        if ((++nodes & 1023) == 0 && System.currentTimeMillis() > deadline) stop = true;
        return stop;
    }

    private void order(int[] m, int n, int first, int depth) {
        int[] sc = new int[n];
        for (int i = 0; i < n; i++) {
            int mm = m[i], v = Math.abs(board[to(mm)]);
            if (mm == first) sc[i] = 1000000;
            else if (v != 0) sc[i] = 10000 + VALUE[v] * 10 - VALUE[Math.abs(board[from(mm)])] / 10;
            else if (promo(mm) == QUEEN) sc[i] = 9000;
            else if (depth >= 0 && mm == killers[depth][0]) sc[i] = 8000;
            else if (depth >= 0 && mm == killers[depth][1]) sc[i] = 7000;
        }
        for (int i = 1; i < n; i++) {
            int a = m[i], s = sc[i], j = i - 1;
            while (j >= 0 && sc[j] < s) { m[j + 1] = m[j]; sc[j + 1] = sc[j]; j--; }
            m[j + 1] = a; sc[j + 1] = s;
        }
    }

    private int quiesce(int alpha, int beta, int qd) {
        if (outOfTime()) return 0;
        int stand = evaluate();
        if (stand >= beta || qd >= 8) return stand;
        if (stand > alpha) alpha = stand;
        int[] m = new int[128];
        int n = gen(m, true);
        order(m, n, 0, -1);
        for (int i = 0; i < n; i++) {
            make(m[i]);
            if (attacked(kingSquare(!white), white)) { undo(); continue; }
            int v = -quiesce(-beta, -alpha, qd + 1);
            undo();
            if (v >= beta) return v;
            if (v > alpha) alpha = v;
        }
        return alpha;
    }

    private int search(int depth, int alpha, int beta, int level) {
        if (outOfTime()) return 0;
        if (halfmove >= 100 || repetitions() > 0) return 0;
        boolean check = inCheck();
        if (check && level < 40) depth++;
        if (depth <= 0 || level >= 60) return quiesce(alpha, beta, 0);
        int[] m = new int[256];
        int n = gen(m, false);
        order(m, n, 0, level);
        boolean any = false;
        for (int i = 0; i < n; i++) {
            boolean quiet = board[to(m[i])] == 0;
            make(m[i]);
            if (attacked(kingSquare(!white), white)) { undo(); continue; }
            any = true;
            int v = -search(depth - 1, -beta, -alpha, level + 1);
            undo();
            if (stop) return 0;
            if (v >= beta) {
                if (quiet) { killers[level][1] = killers[level][0]; killers[level][0] = m[i]; }
                return v;
            }
            if (v > alpha) alpha = v;
        }
        if (!any) return check ? -MATE + level : 0;
        return alpha;
    }

    /**
     * Picks a move. skill: 0 easy, 1 medium, 2 hard. Call on a copy() when running off the UI thread.
     * Returns 0 if there is no legal move.
     */
    public int bestMove(int skill) {
        int[] root = legalMoves();
        if (root.length == 0) return 0;
        Random rnd = new Random();
        for (int i = root.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1), t = root[i]; root[i] = root[j]; root[j] = t;
        }
        order(root, root.length, 0, -1);
        int maxDepth = skill == 0 ? 2 : skill == 1 ? 4 : 30;
        int noise = skill == 0 ? 140 : skill == 1 ? 15 : 0;
        deadline = System.currentTimeMillis() + (skill == 2 ? 3000 : 2500);
        nodes = 0;
        stop = false;
        int best = root[0];
        for (int d = 1; d <= maxDepth && !stop; d++) {
            int alpha = -INF, found = 0, foundScore = -INF;
            for (int m : root) {
                make(m);
                // With noise every move needs an exact score, so keep the window open.
                int v = -search(d - 1, -INF, noise > 0 ? INF : -alpha, 1);
                undo();
                if (stop) break;
                int j = v + (noise > 0 && Math.abs(v) < MATE / 2 ? rnd.nextInt(noise) : 0);
                if (j > foundScore) { foundScore = j; found = m; }
                if (v > alpha) alpha = v;
            }
            // A partial iteration is still usable: the previous best is searched first.
            if (found != 0) best = found;
            for (int i = 0; i < root.length; i++) if (root[i] == best) {
                System.arraycopy(root, 0, root, 1, i); root[0] = best; break;
            }
            if (foundScore > MATE / 2) break;
        }
        return best;
    }
}
