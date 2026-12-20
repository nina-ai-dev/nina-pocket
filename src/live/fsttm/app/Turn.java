package live.fsttm.app;

// Turn: her screen's own turning in "auto" (the user, 2026-12-20, the Fire: "when Nina on the tablet go into
// background, she's somehow switching in the portrait mode, but when it's unblocked, it's switching back in the
// landscape"). Left to Android (unspecified), the display followed the motion sensor, and with the screen off the
// sensor is off: Android fell back to the device's own upright, portrait on the Fire, and turned back when the screen
// woke. So in auto she holds the rotation the display stands in (Android's "locked", which holds through the screen
// going off) and follows the device herself while its sensor reads: once it is held otherwise than the display
// stands, for a moment, Android turns the display by its sensor again, and she holds it there. Plain Java, no
// Android: scripts/turn-test.sh.
final class Turn {
    private Turn() {}

    /** naturalLandscape: the device's own upright is landscape, from its display's rotation now (0-3, quarter turns
     *  from its upright) and whether the display stands landscape now. */
    static boolean naturalLandscape(int rotation, boolean displayLandscape) {
        boolean side = rotation == 1 || rotation == 3;
        return side != displayLandscape;
    }

    /** follow: the device is held otherwise than the display stands (onItsSide: turned a quarter from its upright, as
     *  its sensor reads it): Android may turn the display again. */
    static boolean follow(boolean onItsSide, boolean naturalLandscape, boolean displayLandscape) {
        boolean heldLandscape = onItsSide != naturalLandscape;
        return heldLandscape != displayLandscape;
    }
}
