package live.fsttm.app;

// Lit: whether Sight may keep the screen on, or wake it, for someone it sees. Only for her page: in front, or in front
// when the screen went off (MainActivity.front, MainActivity.dark). Behind another app, or behind the home screen and
// its screensaver, the screen is the device's own: it dims and goes off as it would without her (the user, 2026-12-20:
// "when Nina is in background, not active. The camera detector is still running and don't let display to switch off
// into screensaver"). Who is there is still told to her panel either way (Sight.tell).
final class Lit {
    private Lit() {}

    static boolean may(boolean front, boolean dark) { return front || dark; }
}
