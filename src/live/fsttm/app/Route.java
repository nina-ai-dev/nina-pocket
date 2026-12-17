package live.fsttm.app;

/**
 * Route: where her call's sound goes (her voice, and the mic it listens with) among the devices a call can use now:
 * a wired or USB headset, then a BLE headset, then a Bluetooth headset (SCO), then the phone's own speaker; the
 * earpiece never (she is not held to the ear). nina-controller, 2026-12-17: the Pixel 7 with two Bluetooth headsets
 * connected spoke on its speaker (setSpeakerphoneOn(true) whatever was connected). Plain Java (scripts/route-test.sh):
 * the types are android.media.AudioDeviceInfo's.
 */
final class Route {
    private Route() {}

    static final int BUILTIN_EARPIECE = 1, BUILTIN_SPEAKER = 2, WIRED_HEADSET = 3, WIRED_HEADPHONES = 4,
            BLUETOOTH_SCO = 7, USB_HEADSET = 22, BLE_HEADSET = 26;

    static int rank(int type) {
        switch (type) {
            case WIRED_HEADSET: case USB_HEADSET: case WIRED_HEADPHONES: return 4;
            case BLE_HEADSET: return 3;
            case BLUETOOTH_SCO: return 2;
            case BUILTIN_SPEAKER: return 1;
            default: return 0; // the earpiece, and the rest: not hers
        }
    }

    /** pick: the index of the device her call uses among these types (-1: none of them). */
    static int pick(int[] types) {
        int best = -1;
        for (int i = 0; i < types.length; i++) {
            if (rank(types[i]) > 0 && (best < 0 || rank(types[i]) > rank(types[best]))) best = i;
        }
        return best;
    }

    /** speakerphone: before Android 12 (no communication device to choose): the speaker only with no headset. */
    static boolean speakerphone(boolean headset) { return !headset; }
}
