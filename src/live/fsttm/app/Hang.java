package live.fsttm.app;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

// Hang: her panel probed every Watchdog.EVERY ms (GET /api/state); hung (Watchdog), what each of her threads waited
// on is kept, and she is started again (Restarter, as her setup's restart). Kept in her app's files on the shared
// storage (adb pull, no root): hang-<time>.txt, her Java threads and whether Go answered, and hang-<time>-go.txt, every
// goroutine's stack (nina-live mobile Goroutines); the newest KEEP of them. The user, 2026-12-19, on the Fire: "Go
// with go routine dump and restart Nina."
final class Hang {
    static final String TAG = "fsttm";
    static final long GO_WAIT = 15000; // Go asked for its goroutines: no answer in this long, its runtime is stopped
    static final int KEEP = 6;          // the newest hang files kept (two per hang)
    static Thread thread;

    static synchronized void start(Context c, final String panel) {
        if (thread != null || panel == null) return;
        final Context app = c.getApplicationContext();
        thread = new Thread(new Runnable() { public void run() {
            Watchdog w = new Watchdog();
            while (true) {
                try { Thread.sleep(Watchdog.EVERY); } catch (InterruptedException e) { return; }
                if (!w.probe(answers(panel))) continue;
                Log.w(TAG, "watchdog: her panel answered nothing " + Watchdog.MISSES + " times: her threads kept, she starts again");
                dump(app, panel);
                restart(app);
                return;
            }
        }}, "watchdog");
        thread.setDaemon(true);
        thread.start();
    }

    static boolean answers(String panel) {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(panel + "/api/state").openConnection();
            c.setConnectTimeout((int) Watchdog.TIMEOUT); c.setReadTimeout((int) Watchdog.TIMEOUT);
            int code = c.getResponseCode();
            java.io.InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            if (in != null) { byte[] b = new byte[4096]; while (in.read(b) > 0) { } in.close(); }
            return code == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static void dump(Context app, String panel) {
        java.io.File dir = app.getExternalFilesDir(null);
        if (dir == null) dir = app.getFilesDir();
        String at = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(new java.util.Date());
        java.io.File jf = new java.io.File(dir, "hang-" + at + ".txt"), go = new java.io.File(dir, "hang-" + at + "-go.txt");
        StringBuilder s = new StringBuilder();
        s.append("her panel ").append(panel).append(" answered nothing ").append(Watchdog.MISSES).append(" probes in a row (every ")
                .append(Watchdog.EVERY / 1000).append(" s, ").append(Watchdog.TIMEOUT / 1000).append(" s each), at ").append(at).append("\n\n");
        final String[] why = {null};
        final String goPath = go.getPath();
        Thread t = new Thread(new Runnable() { public void run() { why[0] = live.fsttm.nina.Nina.goroutines(goPath); }}, "watchdog-go");
        t.setDaemon(true);
        t.start();
        try { t.join(GO_WAIT); } catch (InterruptedException e) { }
        if (t.isAlive()) s.append("Go: no answer in ").append(GO_WAIT / 1000).append(" s: its runtime itself is stopped\n\n");
        else if (why[0] != null && !why[0].isEmpty()) s.append("Go: its goroutines not written: ").append(why[0]).append("\n\n");
        else s.append("Go: every goroutine in ").append(go.getName()).append("\n\n");
        for (java.util.Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            Thread th = e.getKey();
            s.append('"').append(th.getName()).append("\" ").append(th.getState()).append('\n');
            for (StackTraceElement el : e.getValue()) s.append("    at ").append(el).append('\n');
            s.append('\n');
        }
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(jf)) {
            o.write(s.toString().getBytes("UTF-8"));
        } catch (Exception e) { Log.w(TAG, "watchdog: " + e); }
        Log.w(TAG, "watchdog: kept " + jf.getPath() + (t.isAlive() ? " (Go did not answer)" : ""));
        java.io.File[] old = dir.listFiles(new java.io.FilenameFilter() {
            public boolean accept(java.io.File d, String n) { return n.startsWith("hang-") && n.endsWith(".txt"); }
        });
        if (old != null && old.length > KEEP) {
            java.util.Arrays.sort(old, new java.util.Comparator<java.io.File>() {
                public int compare(java.io.File a, java.io.File b) { return a.getName().compareTo(b.getName()); }
            });
            for (int i = 0; i < old.length - KEEP; i++) old[i].delete();
        }
    }

    static void restart(Context app) {
        Intent i = new Intent(app, Restarter.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("pid", android.os.Process.myPid());
        try { app.startActivity(i); } catch (Exception e) { Log.w(TAG, "watchdog: no restart: " + e); android.os.Process.killProcess(android.os.Process.myPid()); }
    }
}
