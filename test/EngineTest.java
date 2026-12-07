import com.isaac.royalchess.Engine;

public class EngineTest {
    static void perft(String fen, int d, long want) {
        Engine e = new Engine();
        e.setFen(fen);
        long got = e.perft(d);
        System.out.println((got == want ? "PASS " : "FAIL ") + got + " / " + want + "  " + fen);
    }

    public static void main(String[] a) {
        perft("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", 5, 4865609);
        perft("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", 4, 4085603);
        perft("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", 5, 674624);
        perft("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", 4, 422333);
        perft("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", 4, 2103487);

        Engine m = new Engine();
        m.setFen("6k1/5ppp/8/8/8/8/5PPP/4R1K1 w - - 0 1");
        int mv = m.bestMove(2);
        m.make(mv);
        System.out.println((m.status() == Engine.CHECKMATE ? "PASS" : "FAIL") + " mate in one");

        // Self play: every level must finish moves without errors.
        for (int skill = 0; skill < 3; skill++) {
            Engine g = new Engine();
            int n = skill == 2 ? 20 : 80;
            long t = System.currentTimeMillis();
            int i = 0;
            for (; i < n && g.status() == Engine.PLAYING; i++) g.make(g.copy().bestMove(skill));
            System.out.println("level " + skill + ": " + i + " plies, avg ms " + (System.currentTimeMillis() - t) / Math.max(1, i));
            while (g.plies() > 0) g.undo();
            System.out.println((g.perft(3) == 8902 ? "PASS" : "FAIL") + " undo restores start");
        }
    }
}
