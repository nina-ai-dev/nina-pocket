package live.fsttm.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;

// Notes: her foreground services' notifications, one way for all (the controller, 2026-12-16: on the Pixel, Android
// 17, from Play, none was in the shade: their channels were of minimum importance, folded away). Each is in a channel
// of low importance (shown in the shade and the status bar, silent), shown at once (Android 12+), ongoing, of the
// service category, with her own status icon. A channel's importance cannot be raised once it exists: the old
// channel (of minimum importance) is deleted and a new one made under a new id.
final class Notes {
    private Notes() {}

    // The shared notification (the controller, 2026-12-16: on the Pixel, from Play, OnlineService (remote messaging) and
    // BackgroundService (her mic, the owner's phone) both posted id 8, and the last one's text hid the other's: nothing
    // said WhatsApp was linked). One notification, SHARED, a line for each role running, in ROLES' order; each service
    // sets its line, posts it at its start and when its line changes, and takes its line away when it stops.
    static final int SHARED = 8;
    static final String[] ROLES = {"online", "near"};
    private static final java.util.Map<String, String> lines = new java.util.HashMap<>();

    /** line: role's line (null or empty: the role stopped). */
    static synchronized void line(String role, String text) {
        if (text == null || text.isEmpty()) lines.remove(role); else lines.put(role, text);
    }

    /** text: every running role's line, in ROLES' order, joined by sep. */
    static synchronized String text(String sep) {
        StringBuilder s = new StringBuilder();
        for (String r : ROLES) { String l = lines.get(r); if (l != null) s.append(s.length() == 0 ? "" : sep).append(l); }
        return s.toString();
    }

    /** others: another role than role still has a line (its service runs). */
    static synchronized boolean others(String role) {
        for (String r : lines.keySet()) if (!r.equals(role)) return true;
        return false;
    }

    /** shared: the shared notification, title "Nina", the roles' lines (collapsed: on one line; expanded: one a line). */
    static Notification shared(Context c, String channel, android.app.PendingIntent back) {
        String all = text("\n");
        return builder(c, channel).setContentTitle("Nina").setContentText(text(" · "))
                .setStyle(new Notification.BigTextStyle().bigText(all)).setContentIntent(back).build();
    }

    /** post: the shared notification again (a role changed its line, or stopped while another runs). */
    static void post(Context c, String channel, android.app.PendingIntent back) {
        try { ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(SHARED, shared(c, channel, back)); }
        catch (Exception ignored) { }
    }

    /** stop: role's line taken away and its service out of the foreground; the notification kept, with the other
     *  roles' lines, while another role runs (its service's notification is the same), else removed. */
    @SuppressWarnings("deprecation")
    static void stop(android.app.Service s, String role, String channel, android.app.PendingIntent back) {
        line(role, null);
        boolean keep = others(role);
        if (Build.VERSION.SDK_INT >= 24) s.stopForeground(keep ? android.app.Service.STOP_FOREGROUND_DETACH : android.app.Service.STOP_FOREGROUND_REMOVE);
        else s.stopForeground(!keep);
        if (keep) post(s, channel, back);
    }

    /** channel: the channel id, made (low importance) if new; old: the id it replaces, deleted (null: none). */
    static String channel(Context c, String id, String name, String old) {
        if (Build.VERSION.SDK_INT < 26) return id;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (old != null) nm.deleteNotificationChannel(old);
        NotificationChannel ch = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
        return id;
    }

    /** builder: a service's notification in channel id, as every one of hers is. */
    @SuppressWarnings("deprecation")
    static Notification.Builder builder(Context c, String id) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, id) : new Notification.Builder(c);
        b.setSmallIcon(live.nina.pocket.R.drawable.ic_stat_nina).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).setOnlyAlertOnce(true);
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b;
    }
}
