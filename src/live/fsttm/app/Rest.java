package live.fsttm.app;

/** Rest: her wake word rests while nobody is seen (the user, 2026-12-30, the Lenovo Tab M10: "the camera reads the
 *  motion, it's cheaper than wake word processing. When camera detects some motion, the screen is on and Nina starts
 *  listening for the wake word"). Measured there: her wake word about 45% of a core, Sight about 19%. The mic's sound
 *  is not given to her (Mobile.mic) while Sight runs, sees (not dark: dark says nothing, never "nobody"), has seen
 *  nobody for IDLE, and she is asleep; the first motion gives it to her again. Without Sight she listens as before.
 *  Plain Java. */
final class Rest {
    static final long IDLE = 3 * 60 * 1000;

    static boolean rests(boolean sight, String phase, boolean dark, boolean present, long seenAgo, boolean awake) {
        return sight && "run".equals(phase) && !dark && !present && !awake && seenAgo >= IDLE;
    }
}
