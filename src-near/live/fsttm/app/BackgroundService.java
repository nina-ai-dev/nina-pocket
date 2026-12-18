package live.fsttm.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.ParcelUuid;
import android.util.Log;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// BackgroundService: Nina kept running while her screen is not in front (the maintainer, 2026-12-07: general, not
// only for a paired phone). A foreground service, on while one of these is wanted (Near.wanted):
//  - listening in the background (type microphone): her wake word reaches her over another app's sound (a book,
//    music); MainActivity keeps the mic for it and takes the sound's focus while she is awake;
//  - a place paired (type connectedDevice): each place's code advertised over Bluetooth LE (nina-live
//    docs/design/near-phone.md): legacy, not connectable, low power, medium TX, service data under the UUID below =
//    the first 8 bytes of HMAC-SHA256(key, "nina-near:1:" + place + ":" + window), window = Unix seconds / 300;
//    started again at each window's turn.
// Its notification says what it does; her spoken words go there while her screen is not in front (her panel's
// events: reply_done). The same events tell it whether she is awake and whether her wake word is in use.
public class BackgroundService extends Service {
    static final String TAG = "fsttm", CHANNEL = "near";
    static final ForegroundStart starts = new ForegroundStart(); // Near.start's starts and stops (never a stop before startForeground)
    static final int ID = Notes.SHARED; // shared with OnlineService: a line each (Notes)
    static final ParcelUuid UUID = ParcelUuid.fromString("2d07c32c-f665-4345-aae8-1494b8abeaf2");
    static final long WINDOW = 300;
    static volatile String said; // for her card: the advertisement "on", or why not
    static volatile boolean running, wakeWord; // the service is on; her wake word is in use at this start (her panel's state)
    static volatile BackgroundService self; // the service in the foreground (Near.start retypes it in place)

    final Handler h = new Handler();
    final List<AdvertiseCallback> ads = new ArrayList<>();
    Thread words;
    volatile boolean over;
    String places = "";

    static byte[] code(byte[] key, String place, long window) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(key, "HmacSHA256"));
        byte[] full = m.doFinal(("nina-near:1:" + place + ":" + window).getBytes("UTF-8"));
        return java.util.Arrays.copyOf(full, 8);
    }

    final Runnable turn = new Runnable() { public void run() { advertise(); } };

    void stopAds(BluetoothLeAdvertiser adv) {
        if (adv != null) for (AdvertiseCallback cb : ads) { try { adv.stopAdvertising(cb); } catch (Exception ignored) { } }
        ads.clear();
    }

    void advertise() {
        h.removeCallbacks(turn);
        if (over) return;
        long now = System.currentTimeMillis() / 1000;
        h.postDelayed(turn, ((now / WINDOW + 1) * WINDOW - now) * 1000 + 500); // the next window's turn
        BluetoothAdapter a = Near.adapter(this);
        BluetoothLeAdvertiser adv = a == null || !a.isEnabled() ? null : a.getBluetoothLeAdvertiser();
        try { stopAds(adv); } catch (SecurityException ignored) { ads.clear(); }
        if (adv == null || !Near.permitted(this) || !a.isMultipleAdvertisementSupported()) { said = null; return; } // Near.status says which
        AdvertiseSettings set = new AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).setConnectable(false).setTimeout(0).build();
        for (final Map.Entry<String, byte[]> p : Near.places(this).entrySet()) {
            try {
                AdvertiseData d = new AdvertiseData.Builder().setIncludeDeviceName(false).setIncludeTxPowerLevel(false)
                        .addServiceData(UUID, code(p.getValue(), p.getKey(), now / WINDOW)).build();
                AdvertiseCallback cb = new AdvertiseCallback() {
                    @Override public void onStartSuccess(AdvertiseSettings s) { said = "on"; }
                    @Override public void onStartFailure(int err) { said = "the phone refused to advertise (" + err + ")"; Log.w(TAG, "near: " + p.getKey() + ": advertise failed " + err); }
                };
                adv.startAdvertising(set, d, cb);
                ads.add(cb);
            } catch (Exception e) { said = "advertising: " + e.getClass().getSimpleName(); Log.w(TAG, "near: " + p.getKey() + ": " + e); }
        }
    }

    Notification note(String text) {
        // Android 7.1 (API 25, arm64 since 2026-12-16: Play serves every 64-bit phone this build): no channels then
        String what = Near.heard ? "Her mic is on" : Near.listen(this) ? (wakeWord ? "Listening for her name" : "Not listening: her wake word is off") : "";
        if (!places.isEmpty()) what += (what.isEmpty() ? "T" : "; t") + "his phone is the owner's at " + places;
        if (what.isEmpty() && keep) what = "Running in the background: her screens and messages reach her";
        Notes.line("near", what.isEmpty() ? null : what); // the shared notification's line (Notes; OnlineService has its own)
        if (text == null) return Notes.shared(this, CHANNEL, back());
        String others = Notes.text("\n"); // what she said, and below it the roles running
        return Notes.builder(this, CHANNEL).setContentTitle(Waking.who(getSharedPreferences("switches", MODE_PRIVATE).getString(Waking.KEY, null)) + " said") /* who spoke: the persona here (Waking) */.setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(others.isEmpty() ? text : text + "\n\n" + others))
                .setContentIntent(back()).build();
    }

    PendingIntent back() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        boolean bg = Near.background(this); // running in the background asked for; else only her mic (Near.heard)
        places = bg ? android.text.TextUtils.join(", ", Near.places(this).keySet()) : "";
        // mic, ble: as Near.start decided them (never decided again here: asked for in the foreground, it goes there);
        // restarted by Android (no intent): decided as Near.start would
        boolean mic = intent != null ? intent.getBooleanExtra("mic", false)
                : (Near.heard || bg && Near.listen(this)) && checkSelfPermission("android.permission.RECORD_AUDIO") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        boolean ble = intent != null ? intent.getBooleanExtra("ble", false) : !places.isEmpty() && Near.permitted(this);
        boolean keep = intent != null ? intent.getBooleanExtra("keep", false) : bg; // running in the background asked for
        // asked for in the foreground (an intent: Near.start's startForegroundService), it goes there first, always,
        // even when it then stops: a stop before startForeground ends the app (ForegroundStart; the first start,
        // 2026-12-17). Restarted by Android (no intent: a plain start), with nothing to do it only stops.
        if (intent == null && !mic && !ble && !keep) { stopSelf(); return START_NOT_STICKY; }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notes.channel(this, CHANNEL, "Nina in the background, and her words", null);
        this.keep = keep;
        try {
            foreground(mic, ble, keep);
        } catch (Exception e) {
            Log.w(TAG, "background: startForeground: " + e);
            if (intent != null) starts.foreground();
            stopSelf(); return START_NOT_STICKY;
        }
        boolean on = intent == null || starts.foreground(); // a stop asked for while this start waited: it stops now
        if (!on || ForegroundStart.types(mic, ble, keep) == 0) { Log.i(TAG, "background: off, after its start"); stopSelf(); return START_NOT_STICKY; }
        running = true; self = this;
        Log.i(TAG, "background: on" + (keep ? ", kept running" : "") + (mic ? ", listening" : "") + (ble ? ", the owner's phone at " + places : ""));
        if (ble) advertise(); else { h.removeCallbacks(turn); try { BluetoothAdapter a = Near.adapter(this); stopAds(a == null ? null : a.getBluetoothLeAdvertiser()); } catch (Exception ignored) { ads.clear(); } said = null; }
        if (words == null) { words = new Thread(new Runnable() { public void run() { listen(); } }, "background-words"); words.start(); }
        return START_STICKY;
    }

    /** Her panel's events, for as long as the service runs: what she said goes to the notification while her screen is
     *  not in front (in front again, the plain one); her being awake or asleep goes to MainActivity (the mic's mode,
     *  the other app's sound); her wake word in use or not is read from her state at each connection. */
    void listen() {
        boolean plain = true, awake = false;
        while (!over) {
            String panel = MainActivity.dndPanel;
            if (panel == null) { nap(2000); continue; }
            try {
                state(panel);
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(panel + "/api/events").openConnection();
                c.setConnectTimeout(3000); c.setReadTimeout(60000);
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), "UTF-8"));
                String line;
                while (!over && (line = r.readLine()) != null) {
                    if (MainActivity.front && !plain) { show(null); plain = true; }
                    if (!line.startsWith("data: {")) continue;
                    if (line.contains("\"awake\":") && line.contains("\"floor\":")) { // her status
                        boolean now = new JSONObject(line.substring(6)).optBoolean("awake");
                        if (now != awake) { awake = now; MainActivity.awake(now); }
                        continue;
                    }
                    if (line.contains("\"prefs\"")) { state(panel); continue; }
                    // "Nina, stop" over another app's sound: her music rules know only her radio ("Nothing is on."), and the
                    // sound that plays is the other app's: it is paused (a stopgap in the app, until her rules know this source)
                    if (line.contains("\"ev\":\"tool\"") && line.contains("\"home_music\"") && line.contains("\"STOP\"") && line.contains("\"refused\"")) {
                        MainActivity.stopOther();
                        continue;
                    }
                    if (!line.contains("\"reply_done\"")) continue;
                    JSONObject e = new JSONObject(line.substring(6));
                    String text = e.optString("said", "").trim();
                    if (!"reply_done".equals(e.optString("ev")) || text.isEmpty() || MainActivity.front) continue;
                    show(text); plain = false;
                }
                c.disconnect();
            } catch (java.net.SocketTimeoutException quiet) { /* nothing for a minute: again */
            } catch (Exception e) { nap(3000); }
        }
    }

    /** state: is her wake word in use at this start (her panel's choices.wake_word: its first is this start's)? Without
     *  it she would hear everything said near the phone, so the mic is not kept in the background. */
    void state(String panel) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(panel + "/api/state").openConnection();
            c.setConnectTimeout(3000); c.setReadTimeout(5000);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            java.io.InputStream in = c.getInputStream();
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            c.disconnect();
            org.json.JSONArray w = new JSONObject(out.toString("UTF-8")).optJSONObject("choices").optJSONArray("wake_word");
            boolean on = w != null && "on".equals(w.optString(0));
            if (on != wakeWord) { wakeWord = on; show(null); MainActivity.backgroundChanged(); }
        } catch (Exception e) { /* her panel is not there yet: at the next connection */ }
    }

    void show(String text) {
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID, note(text)); } catch (Exception e) { Log.w(TAG, "near: notify: " + e); }
    }

    static void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) { } }

    boolean keep; // running in the background asked for: the notification says so
    int now = -1; // the types it is in the foreground with (ForegroundStart.types)

    /** foreground: into the foreground (again) with the types it runs for now (ForegroundStart.types). */
    void foreground(boolean mic, boolean ble, boolean keep) {
        int t = ForegroundStart.types(mic, ble, keep); now = t;
        int type = ((t & ForegroundStart.MIC) != 0 && Build.VERSION.SDK_INT >= 30 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : 0) // Android 11+
                | ((t & ForegroundStart.DEVICE) != 0 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE : 0)
                | ((t & ForegroundStart.SPECIAL) != 0 && Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0); // Android 14+
        // before Android 14 no type is needed to keep her running: with none of the others, a plain foreground service
        if (Build.VERSION.SDK_INT >= 29 && type != 0) startForeground(ID, note(null), type);
        else startForeground(ID, note(null));
    }

    /** retype: what it runs for changed while it runs (her mic heard or not as her screen comes and goes): the same
     *  service into the foreground with the new types, on its own thread; never a stop and a start. */
    void retype(final boolean mic, final boolean ble, final boolean keep) {
        h.post(new Runnable() { public void run() {
            if (over) return;
            BackgroundService.this.keep = keep;
            if (ForegroundStart.types(mic, ble, keep) != now) try { // the same types: nothing to do (the mic's type
                foreground(mic, ble, keep);                          // entered again from behind may be refused)
                Log.i(TAG, "background: now" + (keep ? " kept running" : "") + (mic ? ", listening" : "") + (ble ? ", the owner's phone" : ""));
            } catch (Exception e) { Log.w(TAG, "background: its types not changed: " + e); }
            if (ble) advertise(); else { h.removeCallbacks(turn); try { BluetoothAdapter a = Near.adapter(BackgroundService.this); stopAds(a == null ? null : a.getBluetoothLeAdvertiser()); } catch (Exception ignored) { ads.clear(); } said = null; }
        }});
    }

    @Override public void onDestroy() {
        over = true; said = null; running = false; if (self == this) self = null;
        h.removeCallbacks(turn);
        try { BluetoothAdapter a = Near.adapter(this); stopAds(a == null ? null : a.getBluetoothLeAdvertiser()); } catch (Exception ignored) { }
        if (words != null) words.interrupt();
        Notes.stop(this, "near", CHANNEL, back()); // her messages' line stays while OnlineService runs
        Log.i(TAG, "background: off");
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
