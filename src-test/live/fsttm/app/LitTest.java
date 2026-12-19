package live.fsttm.app;

// LitTest: Sight keeps the screen on, or wakes it, only for her page (Lit). Plain Java: scripts/lit-test.sh.
public class LitTest {
    static int fails;
    static void check(String what, boolean got, boolean want) {
        System.out.println((got == want ? "ok   " : "FAIL ") + what);
        if (got != want) fails++;
    }
    public static void main(String[] a) {
        check("her page in front: the screen kept on for someone here", Lit.may(true, false), true);
        check("the screen went off with her page in front: someone coming wakes it", Lit.may(false, true), true);
        // CONTROL: another app, the home screen or its screensaver in front: the device's own timeout, never held
        check("CONTROL: her page behind another app or the screensaver: the screen is left to go off", Lit.may(false, false), false);
        if (fails > 0) { System.out.println(fails + " failed"); System.exit(1); }
    }
}
