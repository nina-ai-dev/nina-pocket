package live.fsttm.app;

// Wave: a hand waved at her camera, told apart from someone being there (the user, 2026-12-19: "my normal presence
// registered as up to 40-45% movement. But when I wave my hand in front of the camera, the presence is jumping about
// 80%++"). A share of the picture off the room at or over AT, in two frames within WITHIN, is a wave; then nothing for
// QUIET (one beckon a wave, however long it goes on). Not when most of the picture changed one way (a light switched,
// the tablet moved: the uniform share over UNIFORM), which is no hand. Plain Java, no Android: its test feeds it frames.
final class Wave {
    static final float AT = 0.80f, UNIFORM = 0.8f;
    static final long WITHIN = 1000, QUIET = 8000;
    long firstAt = -1, toldAt = -QUIET;

    /** One frame's share off the room and its uniform share, at now (ms): true once, when it is a wave. */
    boolean frame(float share, float uniform, long now) {
        if (share < AT || uniform > UNIFORM) return false;
        if (now - toldAt < QUIET) return false;
        if (firstAt < 0 || now - firstAt > WITHIN) { firstAt = now; return false; }
        firstAt = -1; toldAt = now;
        return true;
    }
}
