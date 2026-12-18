package live.fsttm.app;

/** ForegroundStart: when BackgroundService may be started and stopped (plain Java, no Android: scripts/fgs-test.sh).
 *
 *  Android's rule: a service started by startForegroundService must call startForeground within seconds, and a
 *  stopService before it has done so ends the app (ForegroundServiceDidNotStartInTimeException). Her first start did
 *  that (2026-12-17, the emulator, a fresh install): the mic's question answered, Near.start asked for the service with
 *  the mic, and a moment later, as her screen came and went, asked for it off; the stop came first, the app ended.
 *
 *  So a stop asked for while a start waits is held: the service goes into the foreground as it must, then reads what
 *  is wanted now and stops itself if nothing is. */
final class ForegroundStart {
    enum Act { START, STOP, HOLD }

    private int pending;     // starts asked for in the foreground whose startForeground is not yet called (Android
                             // waits on each: a second start made before the first was answered waits again)
    private boolean wanted;  // the last decision: something for it to do

    /** want: Near.start decided; what to do with the service (a stop with no start waiting is a stopService, nothing
     *  when it does not run). */
    synchronized Act want(boolean on) {
        wanted = on;
        if (on) { pending++; return Act.START; }        // each start is a startForegroundService: it waits again
        return pending > 0 ? Act.HOLD : Act.STOP;       // never stopped before its startForeground
    }

    /** foreground: the service answered one start (startForeground called, or found it could not); true when it is
     *  to run: still wanted, or another start waits on it (that start's own answer decides then). */
    synchronized boolean foreground() {
        if (pending > 0) pending--;
        return wanted || pending > 0;
    }

    synchronized boolean pending() { return pending > 0; }

    /** What the service runs for, as Android's foreground types (MIC: microphone; DEVICE: connectedDevice; SPECIAL:
     *  specialUse): her mic heard or listening in the background; a place's advertisement over Bluetooth (ble); and
     *  running in the background asked for (keep): "keeps the companion reachable from the person's other screens and
     *  messages while it runs in the background" (the user's words, the manifest's and Play's declaration, 2026-12-18),
     *  her process never cached and frozen behind another app (the user's Pixel, 2026-12-18: background on, listening
     *  off, no place paired, so nothing ran: frozen within the hour, her panel silent until she was opened). 0:
     *  nothing, the service off. */
    static final int MIC = 1, DEVICE = 2, SPECIAL = 4;
    static int types(boolean mic, boolean ble, boolean keep) { return (mic ? MIC : 0) | (ble ? DEVICE : 0) | (keep ? SPECIAL : 0); }
}
