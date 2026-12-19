package live.fsttm.app;

import java.util.Random;

// Wave's tests (scripts/wave-test.sh: plain Java, no Android): frames made here at 16 a second, as the Fire's camera
// gives them: a room with the sensor's noise, a person (a block of a quarter of the picture), a hand (a smaller block).
public class WaveTest {
    static final int W = 176, H = 144;
    static int failed;

    static void check(boolean ok, String what) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) failed++; }

    // a hand close to the camera (80x120: as the user's close waves covered most of the picture); the room, a person at px (width pw: wider is nearer), a hand at hx (-1: none), the whole picture dl brighter
    static byte[] frame(Random r, int px, int pw, int hx, int dl) {
        byte[] y = new byte[W * H];
        for (int j = 0; j < H; j++) for (int i = 0; i < W; i++) {
            int v = 60 + i / 3 + ((i / 11 + j / 9) % 2) * 20 + dl + (int) Math.round(r.nextGaussian() * 3);
            if (px >= 0 && i >= px && i < px + pw && j >= 30) v = 170 + dl + (int) Math.round(r.nextGaussian() * 3);
            if (hx >= 0 && i >= hx && i < hx + 80 && j >= 10 && j < 130) v = 230;
            y[j * W + i] = (byte) Math.max(0, Math.min(255, v));
        }
        return y;
    }

    // a hand waved close: back and forth over 90 pixels at 2.5 a second, moving as a hand does (a sine), 16 frames a second
    static int hand(int i) { return 48 + (int) Math.round(45 * Math.sin(2 * Math.PI * 2.5 * i / 16.0)); }

    static int run(Wave w, int frames, java.util.function.IntFunction<byte[]> f, long from) {
        int n = 0;
        for (int i = 0; i < frames; i++) if (w.frame(f.apply(i), from + i * 62L)) n++;
        return n;
    }

    public static void main(String[] a) {
        Random r = new Random(11);
        // CONTROL: someone sitting at three distances, leaning back and forth slowly (a few pixels a second), 60 s
        int sit = run(new Wave(W, H), 960, i -> {
            int pw = i < 320 ? 120 : i < 640 ? 80 : 50, px = 20 + (int) (6 * Math.sin(i / 40.0));
            return frame(r, px, pw, -1, 0);
        }, 0);
        check(sit == 0, "CONTROL: someone sitting near, middle and far, leaning slowly, a minute: no wave (" + sit + ")");

        // a hand waved close (hand), someone sitting behind
        int wave = run(new Wave(W, H), 32, i -> frame(r, 30, 80, hand(i), 0), 0);
        check(wave == 1, "a hand waved for 2 s is one wave (" + wave + ")");

        // waving on: one beckon in the quiet; again after it
        Wave w = new Wave(W, H);
        int n = run(w, 96, i -> frame(r, 30, 80, hand(i), 0), 0);
        check(n == 1, "waving 6 s on is one beckon (" + n + ")");
        int again = run(w, 32, i -> frame(r, 30, 80, hand(i), 0), 9000);
        check(again == 1, "a wave after the quiet beckons again (" + again + ")");

        // CONTROL: someone walking past close, the whole picture changing, then sitting down with small moves
        int walk = run(new Wave(W, H), 64, i -> i < 8 ? frame(r, 0, 176, -1, (i % 2) * 60) : frame(r, 30, 80 + (i % 2) * 4, -1, 0), 0);
        check(walk == 0, "CONTROL: someone walking close past (the whole picture changes), then sitting: no wave (" + walk + ")");

        // CONTROL: the whole picture bright and dark in turn for 2 s (a light flickering, the tablet shaken), someone there
        int flicker = run(new Wave(W, H), 32, i -> frame(r, 30, 80, -1, (i / 2) % 2 == 0 ? 0 : 50), 0);
        check(flicker == 0, "CONTROL: the whole picture flickering for 2 s (a light, the tablet shaken): no wave (" + flicker + ")");

        // CONTROL: someone nodding or fidgeting: a small part (a head, 30 pixels) back and forth quickly, for 4 s
        int nod = run(new Wave(W, H), 64, i -> {
            byte[] y = frame(r, 30, 80, -1, 0);
            int hx = 60 + (int) Math.round(10 * Math.sin(2 * Math.PI * 2.5 * i / 16.0));
            for (int j = 0; j < 30; j++) for (int x = hx; x < hx + 30; x++) y[j * W + x] = (byte) 240;
            return y;
        }, 0);
        check(nod == 0, "CONTROL: someone nodding, a small part of the picture back and forth: no wave (" + nod + ")");

        // CONTROL: a hand moved once across and left there
        int once = run(new Wave(W, H), 48, i -> frame(r, 30, 80, i < 10 ? -1 : 60, 0), 0);
        check(once == 0, "CONTROL: a hand raised once and held: no wave (" + once + ")");

        if (failed > 0) { System.out.println(failed + " failed"); System.exit(1); }
    }
}
