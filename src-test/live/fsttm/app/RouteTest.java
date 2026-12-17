package live.fsttm.app;

/** Route: her call's sound to the headset that is there, the speaker only with none, never the earpiece. */
public class RouteTest {
    static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        int E = Route.BUILTIN_EARPIECE, S = Route.BUILTIN_SPEAKER, SCO = Route.BLUETOOTH_SCO, BLE = Route.BLE_HEADSET, W = Route.WIRED_HEADSET, U = Route.USB_HEADSET;
        check(Route.pick(new int[]{E, S, SCO, SCO}) == 2, "two Bluetooth headsets connected (the Pixel): a headset, not the speaker");
        check(Route.pick(new int[]{E, S, SCO, BLE}) == 3, "a BLE headset before a Bluetooth one");
        check(Route.pick(new int[]{SCO, BLE, S, W}) == 3, "a wired headset first");
        check(Route.pick(new int[]{S, U}) == 1, "a USB headset first");
        check(Route.pick(new int[]{E, S}) == 1, "CONTROL: nothing connected: the speaker, not the earpiece");
        check(Route.pick(new int[]{E}) == -1, "CONTROL: only the earpiece: none chosen");
        check(Route.pick(new int[]{}) == -1, "CONTROL: none");
        check(!Route.speakerphone(true) && Route.speakerphone(false), "before Android 12: the speaker only without a headset");
        System.out.println("Route: " + checks + " checks pass");
    }
}
