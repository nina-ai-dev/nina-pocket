package live.fsttm.app;

// KeyguardTest: a tablet's swipe lock screen lifted while she runs; a passcode's and a phone's kept (Keyguard).
public class KeyguardTest {
    static int fails;
    static void check(String what, boolean got, boolean want) {
        System.out.println((got == want ? "ok   " : "FAIL ") + what);
        if (got != want) fails++;
    }
    public static void main(String[] a) {
        check("the Fire (600 dp), a swipe lock screen: lifted while she runs", Keyguard.mayLift(false, 600), true);
        check("a tablet with a passcode: kept", Keyguard.mayLift(true, 800), false);
        // CONTROL: a phone (411 dp) with a swipe lock screen: kept, it goes in a pocket
        check("CONTROL: a phone's swipe lock screen: kept", Keyguard.mayLift(false, 411), false);
        if (fails > 0) { System.out.println(fails + " failed"); System.exit(1); }
    }
}
