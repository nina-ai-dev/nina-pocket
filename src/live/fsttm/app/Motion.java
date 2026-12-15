package live.fsttm.app;

// Motion: what moved in front of her camera, against the room it learned (the user, 2026-12-16: the Fire has no radar;
// a picture every few frames, a Gaussian mixture a pixel). Plain Java, no Android: its tests feed it frames.
//
// Each frame's brightness (an NV21 frame's Y plane, W x H) is reduced to GW x GH by 4x4 boxes and a small blur; each of
// those pixels keeps a mixture of K Gaussians (Stauffer-Grimson): weight, mean, variance. The background is the
// heaviest, narrowest of them whose weights reach T; a pixel that fits none of those is foreground. While it learns
// (the first LEARN frames after a start or a relearn) it learns fast; then slowly (ASLOW: a still person takes some
// minutes to sink in), and not at all where something is while someone is there (hold): a person sitting still stays
// foreground. A pixel foreground without a break for STUCK frames is learned all the same (a chair that moved).
// uniform: the share of pixels off the room the same way (all brighter, or all darker): a light switched or the tablet
// moved, never a person, who changes a part of the picture.
final class Motion {
    static final int B = 4, K = 3;
    static final float MATCH = 2.5f, VAR0 = 225f, VARMIN = 16f, W0 = 0.05f, T = 0.7f, ASLOW = 0.0002f, STEP = 12f;
    final int w, h, gw, gh, n;
    final float[] wt, mu, var, cur, tmp;
    final int[] run; // frames each pixel has been foreground without a break
    int frames, learn, stuck;
    float luma, uniform, share;
    boolean hold;   // someone is there: what is foreground is not learned

    Motion(int width, int height, int learnFrames, int stuckFrames) {
        w = width; h = height; gw = w / B; gh = h / B; n = gw * gh;
        wt = new float[n * K]; mu = new float[n * K]; var = new float[n * K]; cur = new float[n]; tmp = new float[n]; run = new int[n];
        learn = learnFrames; stuck = stuckFrames;
    }

    /** Learn the room again from the next frame (a start, a light switched, the tablet moved). */
    void relearn() { frames = 0; }

    boolean learning() { return frames < learn; }

    /** A frame's luma (y: at least w*h bytes, row by row): the share of the picture that is not the room. */
    float frame(byte[] y) {
        for (int r = 0; r < gh; r++) for (int c = 0; c < gw; c++) {
            int s = 0;
            for (int j = 0; j < B; j++) { int o = (r * B + j) * w + c * B; for (int i = 0; i < B; i++) s += y[o + i] & 0xff; }
            tmp[r * gw + c] = s / (float) (B * B);
        }
        float sum = 0;
        for (int r = 0; r < gh; r++) for (int c = 0; c < gw; c++) {
            float s = 0, ws = 0;
            for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
                int rr = r + j, cc = c + i;
                if (rr < 0 || rr >= gh || cc < 0 || cc >= gw) continue;
                float k = (i == 0 ? 2 : 1) * (j == 0 ? 2 : 1);
                s += k * tmp[rr * gw + cc]; ws += k;
            }
            cur[r * gw + c] = s / ws; sum += s / ws;
        }
        luma = sum / n;
        if (frames == 0) { // the room, from this frame
            for (int p = 0; p < n; p++) {
                int b = p * K; wt[b] = 1; mu[b] = cur[p]; var[b] = VAR0; run[p] = 0;
                for (int j = 1; j < K; j++) { wt[b + j] = 0; mu[b + j] = 0; var[b + j] = VAR0; }
            }
            frames = 1; uniform = 0; share = 0;
            return 0;
        }
        frames++;
        int up = 0, down = 0;
        for (int p = 0; p < n; p++) { float d = cur[p] - mu[p * K]; if (d > STEP) up++; else if (d < -STEP) down++; }
        uniform = Math.max(up, down) / (float) n;
        float a = learning() ? Math.max(1f / frames, ASLOW) : ASLOW;
        int fg = 0;
        for (int p = 0; p < n; p++) {
            int b = p * K, m = -1;
            float x = cur[p];
            for (int j = 0; j < K; j++) {
                if (wt[b + j] <= 0) continue;
                float d = x - mu[b + j];
                if (d * d <= MATCH * MATCH * var[b + j]) { m = j; break; }
            }
            boolean bg = false;
            if (m >= 0) {
                float cum = 0;
                for (int j = 0; j < K; j++) { if (j == m) { bg = true; break; } cum += wt[b + j]; if (cum >= T) break; }
            }
            if (!bg) { fg++; run[p]++; } else run[p] = 0;
            if (!bg && hold && !learning() && run[p] < stuck) continue; // someone is there: kept as it is
            if (m < 0) {
                int lo = 0; for (int j = 1; j < K; j++) if (wt[b + j] < wt[b + lo]) lo = j;
                for (int j = 0; j < K; j++) if (j != lo) wt[b + j] *= (1 - W0);
                wt[b + lo] = W0; mu[b + lo] = x; var[b + lo] = VAR0; m = lo;
            } else {
                for (int j = 0; j < K; j++) wt[b + j] = (1 - a) * wt[b + j] + (j == m ? a : 0);
                float rho = Math.min(1f, a / Math.max(wt[b + m], 1e-6f)), d = x - mu[b + m];
                mu[b + m] += rho * d;
                var[b + m] = Math.max(VARMIN, var[b + m] + rho * (d * d - var[b + m]));
            }
            for (int u = 1; u < K; u++) for (int v = u; v > 0; v--) { // heaviest, narrowest first
                int c1 = b + v - 1, c2 = b + v;
                if (wt[c2] / (float) Math.sqrt(var[c2]) <= wt[c1] / (float) Math.sqrt(var[c1])) break;
                float s = wt[c1]; wt[c1] = wt[c2]; wt[c2] = s; s = mu[c1]; mu[c1] = mu[c2]; mu[c2] = s; s = var[c1]; var[c1] = var[c2]; var[c2] = s;
            }
        }
        share = learning() ? 0 : fg / (float) n;
        return share;
    }
}
