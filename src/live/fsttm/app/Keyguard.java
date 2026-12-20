package live.fsttm.app;

// Keyguard: whether her app lifts the device's lock screen while she runs (the user, 2026-12-20, the Fire: its swipe
// lock screen turned her display to portrait each time the screen went off, and back to landscape when it woke).
// Only a tablet's (smallest width 600 dp and up: a stand, not a pocket) and only one with no passcode (nothing it
// keeps): a phone's, and any secure one, are left as they are. Plain Java: scripts/keyguard-test.sh.
final class Keyguard {
    private Keyguard() {}

    static boolean mayLift(boolean secure, int smallestWidthDp) {
        return !secure && smallestWidthDp >= 600;
    }
}
