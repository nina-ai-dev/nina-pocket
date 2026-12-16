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
