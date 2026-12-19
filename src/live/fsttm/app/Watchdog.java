package live.fsttm.app;

// Watchdog: is her panel hung? One probe of it every EVERY ms (Hang runs them): it counts only once her panel has
// answered since her start (her world is rebuilt first: on the Fire 7 about 30 s, not a hang), and MISSES probes in a
// row unanswered is a hang. The user, 2026-12-19, on the Fire: she said "Night!" and stopped; her panel answered
// nothing and her face went on speaking until she was started again by hand. Plain Java, no Android: its test feeds
// it answers.
final class Watchdog {
    static final long EVERY = 10000, TIMEOUT = 8000; // a probe's wait for her panel's answer
    static final int MISSES = 3;                     // with EVERY and TIMEOUT: about 30 to 55 s from her last answer
    boolean armed;
    int missed;

    /** One probe's outcome (answered or not): true once, when she is hung; then it waits for her next answer. */
    boolean probe(boolean answered) {
        if (answered) { armed = true; missed = 0; return false; }
        if (!armed) return false;
        if (++missed < MISSES) return false;
        armed = false; missed = 0;
        return true;
    }
}
