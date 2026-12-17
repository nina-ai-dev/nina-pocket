package live.fsttm.app;

import java.net.ServerSocket;

/** PanelWait: her panel waited for until it listens; a panel that never comes is not waited for forever. */
public class PanelWaitTest {
    static int checks;
    static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] a) throws Exception {
        int port;
        try (ServerSocket probe = new ServerSocket(0)) { port = probe.getLocalPort(); }
        final int p = port;
        String url = "http://127.0.0.1:" + p + "/setup.html";
        check(!PanelWait.listens(url, 200), "CONTROL: nothing listens yet");
        int delay = a.length > 0 ? Integer.parseInt(a[0]) : 10000; // the controller's case: her panel 10 s late
        final ServerSocket[] late = new ServerSocket[1];
        Thread panel = new Thread(() -> {
            try { Thread.sleep(delay); late[0] = new ServerSocket(p); } catch (Exception e) { throw new RuntimeException(e); }
        });
        long t = System.currentTimeMillis();
        panel.start();
        check(PanelWait.until(url, 250, 60000, () -> true), "her panel, " + delay + " ms late, waited for");
        long took = System.currentTimeMillis() - t;
        check(took >= delay - 50 && took < delay + 2000, "waited as long as it took: " + took + " ms");
        late[0].close();
        check(!PanelWait.until(url, 100, 400, () -> true), "CONTROL: one that never comes is given up on");
        check(!PanelWait.until(url, 100, 60000, () -> false), "CONTROL: the activity gone, no more waiting");
        System.out.println("PanelWait: " + checks + " checks pass (panel " + delay + " ms late, waited " + took + " ms)");
    }
}
