package live.fsttm.app;

// Watchdog's tests (scripts/watchdog-test.sh: plain Java, no Android).
public class WatchdogTest {
    static int failed;

    static void check(boolean ok, String what) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) failed++; }

    static int hangs(Watchdog w, boolean... answers) { int n = 0; for (boolean a : answers) if (w.probe(a)) n++; return n; }

    public static void main(String[] a) {
        check(hangs(new Watchdog(), true, false, false, false) == 1, "her panel answered, then three probes unanswered: a hang");
        check(hangs(new Watchdog(), false, false, false, false, false, false, false, false) == 0,
                "CONTROL: her start (her panel not up yet, however long): no hang");
        check(hangs(new Watchdog(), true, false, false, true, false, false, true) == 0,
                "CONTROL: two misses, then an answer (a slow moment): no hang");
        Watchdog w = new Watchdog();
        check(hangs(w, true, false, false, false, false, false, false) == 1, "a hang is told once, not at every probe after it");
        check(hangs(w, true, false, false, false) == 1, "after she answers again, a new hang is told");
        if (failed > 0) { System.out.println(failed + " failed"); System.exit(1); }
    }
}
