package live.fsttm.app;

// ForegroundStart's tests (scripts/fgs-test.sh: plain Java, no Android): never a stop before the service's
// startForeground, and the service stops itself after it when nothing is wanted any more.
public class ForegroundStartTest {
    static int failed;

    static void check(boolean ok, String what) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) failed++; }

    public static void main(String[] a) {
        // the first start (the emulator, 2026-12-17): the mic granted, a start; at once her screen goes, a stop
        ForegroundStart f = new ForegroundStart();
        check(f.want(true) == ForegroundStart.Act.START, "the mic granted: started");
        check(f.want(false) == ForegroundStart.Act.HOLD, "a stop while its start waits: held, not stopService");
        check(!f.foreground(), "in the foreground, nothing wanted now: it stops itself");
        check(f.want(false) == ForegroundStart.Act.STOP, "then a stop: stopService (it stopped itself already)");

        // CONTROL: a stop after the service went into the foreground is a stop
        ForegroundStart c = new ForegroundStart();
        c.want(true);
        check(c.foreground(), "in the foreground, still wanted: it runs");
        check(c.want(false) == ForegroundStart.Act.STOP, "CONTROL: then a stop is a stopService");

        // CONTROL: the mic denied: never started, so never held
        ForegroundStart d = new ForegroundStart();
        check(d.want(false) == ForegroundStart.Act.STOP, "CONTROL: the mic denied: no start; a stop, as before");
        check(!d.pending(), "CONTROL: the mic denied: nothing waits");

        // on, off, on before the first startForeground: two starts, no stop; the second start's intent decides
        ForegroundStart e = new ForegroundStart();
        e.want(true);
        check(e.want(false) == ForegroundStart.Act.HOLD, "off while waiting: held");
        check(e.want(true) == ForegroundStart.Act.START, "on again: started again");
        check(e.foreground(), "the first startForeground: wanted, it runs");
        check(e.want(false) == ForegroundStart.Act.HOLD, "off while the second start waits: held");
        check(!e.foreground(), "the second startForeground: nothing wanted, it stops itself");
        check(e.want(false) == ForegroundStart.Act.STOP, "then nothing waits: a stop is a stop");

        // what it runs for (the user's Pixel, 2026-12-18: background on, listening off, no place: frozen behind)
        check(ForegroundStart.types(false, false, true) == ForegroundStart.SPECIAL, "background on, no mic, no place: it runs (specialUse)");
        check(ForegroundStart.types(true, false, true) == (ForegroundStart.MIC | ForegroundStart.SPECIAL), "background on, listening: mic and specialUse");
        check(ForegroundStart.types(false, true, true) == (ForegroundStart.DEVICE | ForegroundStart.SPECIAL), "background on, a place paired: connectedDevice and specialUse");
        check(ForegroundStart.types(true, false, false) == ForegroundStart.MIC, "her mic heard in front, background off: the mic alone");
        check(ForegroundStart.types(false, true, false) == ForegroundStart.DEVICE, "a place paired: connectedDevice");
        check(ForegroundStart.types(false, false, false) == 0, "CONTROL: nothing asked for: it does not run");

        System.out.println(failed == 0 ? "all passed" : failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
