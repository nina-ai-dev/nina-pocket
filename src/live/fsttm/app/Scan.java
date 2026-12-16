package live.fsttm.app;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.net.Inet4Address;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

// A plugin's look for the local network's services (the maintainer, 2026-12-16: Prana's units, "a scan button"; a
// generic service any plugin may use). nina-live's host("scan TYPE") (wasmplug/scan.go) is the app's on a phone:
// mobile/scan.go asks here through the act "app.scan", and this answers what Android's NsdManager found of that type
// within its seconds, each resolved to its address, port and TXT. Only services of the type asked go back.
//
// Its permissions: Wi-Fi's multicast lock (CHANGE_WIFI_MULTICAST_STATE, granted at install) is held only while it
// looks. The local network's own permission, where Android has one (ACCESS_LOCAL_NETWORK, declared in the manifest:
// unknown to the Androids before it, so nothing is asked there), is asked when a plugin first looks, never at the app's
// start ("we provision permissions but ask for permission when plugin asks for scan").
final class Scan {
    private Scan() {}

    static final String TAG = "fsttm";
    static final String LOCAL = "android.permission.ACCESS_LOCAL_NETWORK";
    static final int ASK = 6; // MainActivity.onRequestPermissionsResult's code

    /** look: the act "app.scan" ({"type", "seconds"}); blocks for its seconds, so never on the main thread. */
    static String look(final Activity act, String type, int seconds) throws InterruptedException {
        if (!ScanFound.type(type)) return MainActivity.err("not a service type: " + type);
        if (Looper.myLooper() == Looper.getMainLooper()) return MainActivity.err("a look waits: not on the app's main thread");
        if (needs(act)) {
            act.runOnUiThread(new Runnable() { public void run() { act.requestPermissions(new String[]{LOCAL}, ASK); }});
            Log.i(TAG, "scan: " + type + ": the local network's permission asked");
            return MainActivity.err("Nina asked you to allow her on your local network: look again once you have");
        }
        seconds = Math.max(2, Math.min(seconds, 15));
        WifiManager wifi = (WifiManager) act.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = wifi == null ? null : wifi.createMulticastLock("nina-scan");
        if (lock != null) { lock.setReferenceCounted(false); lock.acquire(); }
        try {
            return found(act, type, seconds);
        } finally {
            if (lock != null) lock.release();
        }
    }

    /** needs: Android has the local network's permission and it is not granted. */
    static boolean needs(Context c) {
        try {
            c.getPackageManager().getPermissionInfo(LOCAL, 0);
        } catch (PackageManager.NameNotFoundException none) {
            return false; // an Android without it: the network is the app's with INTERNET
        }
        return c.checkSelfPermission(LOCAL) != PackageManager.PERMISSION_GRANTED;
    }

    static String found(Context c, final String type, int seconds) throws InterruptedException {
        final NsdManager nsd = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        if (nsd == null) return MainActivity.err("this Android has no network service discovery");
        final Map<String, NsdServiceInfo> seen = new LinkedHashMap<>(); // by name: Android reports one per network
        final String[] failed = {null};
        NsdManager.DiscoveryListener l = new NsdManager.DiscoveryListener() {
            public void onStartDiscoveryFailed(String t, int code) { synchronized (seen) { failed[0] = "Android's look did not start (" + code + ")"; } }
            public void onStopDiscoveryFailed(String t, int code) {}
            public void onDiscoveryStarted(String t) {}
            public void onDiscoveryStopped(String t) {}
            public void onServiceFound(NsdServiceInfo s) {
                synchronized (seen) { if (ScanFound.ofType(s.getServiceType(), type) && (seen.size() < 64 || seen.containsKey(s.getServiceName()))) seen.put(s.getServiceName(), s); }
            }
            public void onServiceLost(NsdServiceInfo s) {}
        };
        long end = SystemClock.elapsedRealtime() + seconds * 1000L;
        long listen = end - Math.min(seconds * 1000L / 2, 3000L); // the rest resolves what was found
        nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l);
        try {
            while (SystemClock.elapsedRealtime() < listen) {
                synchronized (seen) { if (failed[0] != null) break; }
                Thread.sleep(100);
            }
        } finally {
            try { nsd.stopServiceDiscovery(l); } catch (IllegalArgumentException notStarted) {}
        }
        List<NsdServiceInfo> all;
        synchronized (seen) {
            if (failed[0] != null) return MainActivity.err(failed[0]);
            all = new ArrayList<>(seen.values());
        }
        StringBuilder b = new StringBuilder("{\"status\":\"done\",\"found\":[");
        for (int i = 0; i < all.size(); i++) {
            NsdServiceInfo s = all.get(i);
            long left = end - SystemClock.elapsedRealtime();
            NsdServiceInfo r = left > 200 ? resolve(nsd, s, Math.min(left, 2500L)) : null;
            String address = "";
            int port = 0;
            Map<String, byte[]> txt = null;
            if (r != null) {
                if (r.getHost() instanceof Inet4Address) address = r.getHost().getHostAddress();
                port = r.getPort();
                txt = r.getAttributes();
            }
            if (i > 0) b.append(',');
            b.append(ScanFound.json(s.getServiceName(), address, port, txt));
        }
        Log.i(TAG, "scan: " + type + ": " + all.size() + " found");
        return b.append("]}").toString();
    }

    /** resolve: its address, port and TXT, or null within ms (one at a time: Android before 14 refuses a second). */
    static NsdServiceInfo resolve(NsdManager nsd, NsdServiceInfo s, long ms) throws InterruptedException {
        final CountDownLatch done = new CountDownLatch(1);
        final NsdServiceInfo[] got = {null};
        nsd.resolveService(s, new NsdManager.ResolveListener() {
            public void onResolveFailed(NsdServiceInfo i, int code) { done.countDown(); }
            public void onServiceResolved(NsdServiceInfo i) { got[0] = i; done.countDown(); }
        });
        done.await(ms, TimeUnit.MILLISECONDS);
        return got[0];
    }
}
