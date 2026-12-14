package live.fsttm.app;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

// KeepService: her app on a small, older tablet (the Fire 7, 912 MB, Android 7.1; 2026-12-15: its screen went off with
// her in front, Android closed her for want of memory 0.4 s later, before it had kept her screen's state, and so dropped
// the screen: "app died, no saved state". Closed a few seconds later it opens her again by itself). A foreground service,
// with a quiet notification: Android closes others before her; and when it closes her all the same, it starts the
// service again (START_STICKY), which opens her screen if it was the one in front.
// Never over another app (she was not in front: the service ends), never after the person closed her (Back, or swiped
// away from the recent apps), and not for ever: a start that keeps failing is given up (RETURNS in WITHIN_MS).
// Only where it is needed and works: under 2 GB, and before Android 10, which lets no app open its screen from behind.
public class KeepService extends Service {
    static final String TAG = "fsttm", PREFS = "keep", FRONT = "front", BACK = "returns";
    static final int ID = 9, RETURNS = 3;
    static final long WITHIN_MS = 10 * 60000, SMALL = 2L << 30; // SMALL: nina-live mobile/memory.go smallBelow

    static boolean here(Context c) {
        if (Build.VERSION.SDK_INT >= 29) return false;
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
        return m.totalMem < SMALL;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, MODE_PRIVATE); }

    /** inFront: her screen came in front (the service runs from then on), or another app's did. Never throws. */
    static void inFront(Context c, boolean on) {
        Context app = c.getApplicationContext();
        try {
            if (!here(app)) return;
            prefs(app).edit().putBoolean(FRONT, on).apply();
            if (!on) return;
            Intent i = new Intent(app, KeepService.class);
            if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i); else app.startService(i);
        } catch (Exception e) { Log.w(TAG, "keep: " + e); }
    }

    /** closed: the person closed her. */
    static void closed(Context c) {
        Context app = c.getApplicationContext();
        prefs(app).edit().putBoolean(FRONT, false).apply();
        app.stopService(new Intent(app, KeepService.class));
    }

    /** due: whether she comes back at now, the times she did before given ("ms,ms"): fewer than RETURNS within WITHIN_MS.
     *  Returns the times to keep, now's the last, or null: not again. */
    static String due(String before, long now) {
        StringBuilder keep = new StringBuilder();
        int n = 0;
        for (String s : before.split(",")) {
            if (s.isEmpty()) continue;
            long t = Long.parseLong(s);
            if (t > now || now - t >= WITHIN_MS) continue; // long ago, or the clock was set back
            keep.append(s).append(',');
            n++;
        }
        return n >= RETURNS ? null : keep.append(now).toString();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(ID, notification());
        if (intent != null) return START_STICKY; // her screen started it
        // Android started it again: her process had been closed
        SharedPreferences p = prefs(this);
        if (MainActivity.self != null) return START_STICKY; // her screen is back already
        if (!p.getBoolean(FRONT, false)) { Log.i(TAG, "keep: closed while another app was in front: not back"); stopSelf(); return START_NOT_STICKY; }
        String times = due(p.getString(BACK, ""), System.currentTimeMillis());
        if (times == null) { Log.w(TAG, "keep: closed " + RETURNS + " times in ten minutes: not back"); stopSelf(); return START_NOT_STICKY; }
        p.edit().putString(BACK, times).commit();
        Log.w(TAG, "keep: Android had closed her: back");
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return START_STICKY;
    }

    Notification notification() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(
                    new android.app.NotificationChannel(PREFS, "Kept running", android.app.NotificationManager.IMPORTANCE_MIN));
            b = new Notification.Builder(this, PREFS);
        } else {
            b = new Notification.Builder(this).setPriority(Notification.PRIORITY_MIN);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        return b.setContentTitle("Nina is running").setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentIntent(open).setOngoing(true).build();
    }

    @Override public void onTaskRemoved(Intent root) { closed(this); } // swiped away: closed by the person

    @Override public IBinder onBind(Intent i) { return null; }
}
