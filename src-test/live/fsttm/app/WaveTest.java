package live.fsttm.app;

// Wave's tests (scripts/wave-test.sh: plain Java, no Android): the shares the user read on the Fire (2026-12-19:
// someone there 40-45 %, a hand waved 80 % and over), frames at 10 a second.
public class WaveTest {
    static int failed;

    static void check(boolean ok, String what) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) failed++; }

    static int run(Wave w, float[] shares, float uniform, long from) {
        int n = 0;
        for (int i = 0; i < shares.length; i++) if (w.frame(shares[i], uniform, from + i * 100L)) n++;
        return n;
    }

    public static void main(String[] a) {
        float[] there = new float[600]; // a minute of someone in front, 30-45 %
        for (int i = 0; i < there.length; i++) there[i] = 0.30f + 0.15f * (float) Math.abs(Math.sin(i / 7.0));
        check(run(new Wave(), there, 0.1f, 0) == 0, "CONTROL: someone there (30-45 %) for a minute is no wave");

        float[] wave = {0.40f, 0.85f, 0.60f, 0.90f, 0.82f, 0.88f, 0.45f, 0.86f, 0.91f, 0.40f}; // a second of waving
        check(run(new Wave(), wave, 0.2f, 0) == 1, "a hand waved (80 % and over, twice in a second) beckons once");

        Wave w = new Wave();
        int n = run(w, wave, 0.2f, 0) + run(w, wave, 0.2f, 2000);
        check(n == 1, "waving on two seconds later is the same beckon (" + n + ")");
        check(run(w, wave, 0.2f, 12000) == 1, "a wave after the quiet beckons again");

        check(run(new Wave(), new float[]{0.95f, 0.40f, 0.40f, 0.40f, 0.40f, 0.40f, 0.40f, 0.40f, 0.40f, 0.40f, 0.40f, 0.95f}, 0.2f, 0) == 0,
                "CONTROL: two spikes more than a second apart are no wave");
        check(run(new Wave(), wave, 0.9f, 0) == 0, "CONTROL: most of the picture one way (a light switched) is no wave");

        if (failed > 0) { System.out.println(failed + " failed"); System.exit(1); }
    }
}
