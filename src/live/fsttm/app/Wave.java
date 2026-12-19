package live.fsttm.app;

// Wave: a hand waved at her camera, told apart from someone being there by how the picture moves, not by how much of it
// is off the room (the user, 2026-12-19: "motion level depends also on the distance. When I am close it's 60-40, but
// when I'm a bit far it's already 70-80 ... the real indication ... is to distinguish between the motion speed").
// A waving hand makes the same part of the picture brighter and darker again and again; someone sitting, leaning or
// walking past changes a part once. So: each 4x4 box's brightness change from the previous frame (over D), and each
// box's reversals of its sign in the last FLIPS ms; a frame is waving when at least REV of the boxes reversed twice or
// more. K such frames within WITHIN ms is a wave; then nothing for QUIET (one beckon a wave). A frame where BIG of the
// boxes changed by more than FLUX at once (someone walking close past it, a light switched, the tablet moved) bars a
// wave for HOLD ms: its reversals are no hand's.
// Calibrated on the Fire 7's front camera (176x144, ~16 frames a second), 2026-12-19, the user's own clips (kept on
// no machine since): sitting at three distances, leaning, walking off and back, 106 s: no wave; two waving bursts of
// many kinds, 28 s: both, the first in 0.4 s. On those clips REV 0.4-0.7 with K 4-8 also hold (none sitting, both
// waves); K 3 or less at REV 0.5 took one moment of sitting for a wave. A box's reversals count for FLIPS after them,
// so made frames cannot tell K 1 from K 4: only the clips can. Plain Java, no Android: its test feeds it frames.
final class Wave {
    static final int B = 4, K = 4;
    static final float D = 12f, FLUX = 15f, REV = 0.5f, BIG = 0.8f;
    static final long FLIPS = 1000, WITHIN = 1000, HOLD = 1500, QUIET = 8000;
    final int w, gw, gh, n;
    final float[] prev, cur;
    final int[] sign;
    final long[] flips; // the last 4 reversals of each box (ms), 0 none
    final int[] fn;
    final long[] hits = new long[K]; int hn;
    long bigAt = Long.MIN_VALUE / 2, toldAt = -QUIET;
    boolean first = true;
    float rev, flux; // the last frame's, for a readout

    Wave(int width, int height) {
        w = width; gw = width / B; gh = height / B; n = gw * gh;
        prev = new float[n]; cur = new float[n]; sign = new int[n]; flips = new long[n * 4]; fn = new int[n];
    }

    /** A frame's luma (row by row, at least w*h bytes) at now (ms): true once, when it is a wave. */
    boolean frame(byte[] y, long now) {
        for (int r = 0; r < gh; r++) for (int c = 0; c < gw; c++) {
            int s = 0;
            for (int j = 0; j < B; j++) { int o = (r * B + j) * w + c * B; for (int i = 0; i < B; i++) s += y[o + i] & 0xff; }
            cur[r * gw + c] = s / (float) (B * B);
        }
        if (first) { System.arraycopy(cur, 0, prev, 0, n); first = false; rev = flux = 0; return false; }
        int big = 0, rv = 0;
        for (int p = 0; p < n; p++) {
            float dd = cur[p] - prev[p], d = Math.abs(dd);
            if (d > FLUX) big++;
            if (d > D) {
                int sg = dd > 0 ? 1 : -1;
                if (sign[p] != 0 && sg != sign[p]) { flips[p * 4 + fn[p] % 4] = now; fn[p]++; }
                sign[p] = sg;
            }
            int k = 0;
            for (int q = 0; q < 4; q++) { long t = flips[p * 4 + q]; if (t != 0 && now - t <= FLIPS) k++; }
            if (k >= 2) rv++;
        }
        System.arraycopy(cur, 0, prev, 0, n);
        flux = big / (float) n; rev = rv / (float) n;
        if (flux >= BIG) bigAt = now;
        if (rev < REV || now - bigAt <= HOLD) return false;
        hits[hn % K] = now; hn++;
        if (hn < K || now - hits[hn % K] > WITHIN) return false; // the oldest of the last K too long ago
        if (now - toldAt < QUIET) return false;
        toldAt = now; hn = 0;
        return true;
    }
}
