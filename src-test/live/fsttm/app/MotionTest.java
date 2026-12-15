package live.fsttm.app;

import java.util.Random;

// Motion's tests (scripts/motion-test.sh: plain Java, no Android): frames made here, a room with noise, a block that
// comes and stands still, a light switched. Each check says what it found; any failure ends with exit 1.
public class MotionTest {
    static final int W = 176, H = 144, LEARN = 30, STUCK = 6000;
    static int failed;

    static void check(boolean ok, String what) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) failed++; }

    // the room: a gradient and some texture, the same each frame but for the sensor's noise
    static byte[] room(Random r, int light, boolean block, int bx) {
        byte[] y = new byte[W * H * 3 / 2];
        for (int j = 0; j < H; j++) for (int i = 0; i < W; i++) {
            int v = 60 + i / 3 + ((i / 11 + j / 9) % 2) * 20 + light + (int) Math.round(r.nextGaussian() * 3);
            if (block && i >= bx && i < bx + 88 && j >= 36 && j < 108) v = 200 + (int) Math.round(r.nextGaussian() * 3); // a person: a quarter of the picture
            y[j * W + i] = (byte) Math.max(0, Math.min(255, v));
        }
        return y;
    }

    public static void main(String[] a) {
        Random r = new Random(7);
        Motion m = new Motion(W, H, LEARN, STUCK);
        float max = 0;
        for (int f = 0; f < 300; f++) { float s = m.frame(room(r, 0, false, 0)); if (f > LEARN) max = Math.max(max, s); }
        check(max < 0.02f, String.format("an empty room with the sensor's noise reads as the room (at most %.3f moving)", max));

        // someone comes and stands still for five minutes (10 frames a second), held while present
        float min = 1, uni = 0;
        for (int f = 0; f < 3000; f++) {
            m.hold = f > 5;
            float s = m.frame(room(r, 0, true, 40));
            if (f > 5) min = Math.min(min, s);
            uni = Math.max(uni, m.uniform);
        }
        check(min > 0.2f, String.format("someone standing still for five minutes stays seen (never under %.3f)", min));
        check(uni < 0.5f, String.format("a person is never most of the picture one way (same-way at most %.2f)", uni));

        m.hold = false;
        m.frame(room(r, 0, false, 0));
        float after = m.frame(room(r, 0, false, 0));
        check(after < 0.02f, String.format("when they leave the room is the room again at once (%.3f moving)", after));

        // a light switched on: most of the picture brighter, one way
        m.frame(room(r, 0, false, 0));
        m.frame(room(r, 45, false, 0));
        check(m.uniform > 0.8f, String.format("a light switched reads as most of the picture one way (%.2f)", m.uniform));

        // CONTROL: without the hold, a still person sinks into the room in time (so the hold is what keeps them)
        Motion n = new Motion(W, H, LEARN, STUCK);
        for (int f = 0; f < 100; f++) n.frame(room(r, 0, false, 0));
        float last = 1;
        for (int f = 0; f < 12000; f++) last = n.frame(room(r, 0, true, 40));
        check(last < 0.05f, String.format("CONTROL: without the hold a person still for twenty minutes became the room (%.3f)", last));

        // a change that stays (a chair moved) is learned after STUCK frames even while someone is there
        Motion c = new Motion(W, H, LEARN, 300);
        for (int f = 0; f < 100; f++) c.frame(room(r, 0, false, 0));
        c.hold = true;
        for (int f = 0; f < 3000; f++) c.frame(room(r, 0, true, 40));
        c.hold = false;
        float chair = c.frame(room(r, 0, true, 40));
        check(chair < 0.1f, String.format("a change that never moves is learned at last, even while held (%.3f)", chair));

        System.out.println(failed == 0 ? "PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
