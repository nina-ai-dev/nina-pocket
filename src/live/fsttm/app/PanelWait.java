package live.fsttm.app;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;

/**
 * Her panel's address, waited for until it takes a connection: her Go side says "running" before her panel listens
 * when her world is rebuilt at a first start (nina-controller, 2026-12-17: the kids AVD, 159, fresh: the WebView loaded
 * http://127.0.0.1:8770 6 s before it listened, and stayed on Chrome's "Web page not available"). Plain Java, no
 * Android (scripts/panel-test.sh).
 */
final class PanelWait {
    private PanelWait() {}

    /** Alive: whether the one waiting still wants it (her activity not over). */
    interface Alive { boolean now(); }

    /** listens: something takes a connection at the URL's host and port now (within ms). */
    static boolean listens(String url, int ms) {
        try {
            URI u = new URI(url);
            int port = u.getPort() > 0 ? u.getPort() : ("https".equals(u.getScheme()) ? 443 : 80);
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(u.getHost(), port), ms);
                return true;
            }
        } catch (Exception no) {
            return false;
        }
    }

    /**
     * answers: her panel answers a request now (its /api/state, any HTTP status, within ms): a port that takes a
     * connection is not yet a panel that serves her page (nina-controller, 2026-12-17, 160: a white page 3-8 s).
     */
    static boolean answers(String origin, int ms) {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) java.net.URI.create(origin + "/api/state").toURL().openConnection();
            c.setConnectTimeout(ms);
            c.setReadTimeout(ms);
            c.setUseCaches(false);
            return c.getResponseCode() > 0;
        } catch (Exception no) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** until: waits until her panel answers (answers), every stepMs, at most maxMs (or while alive says so); whether it does. */
    static boolean until(String url, int stepMs, int maxMs, Alive alive) {
        long end = System.currentTimeMillis() + maxMs;
        while (alive.now()) {
            if (answers(url, Math.max(stepMs, 1000))) return true;
            if (System.currentTimeMillis() >= end) return false;
            try { Thread.sleep(stepMs); } catch (InterruptedException e) { return false; }
        }
        return false;
    }
}
