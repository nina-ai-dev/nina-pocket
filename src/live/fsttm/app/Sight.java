package live.fsttm.app;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.SurfaceTexture;
import android.hardware.Camera;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

// Sight: who is in front of her screen, by its camera and by the tablet being moved, for a device with no radar (the
// user, 2026-12-16: the Fire 7). It tells her panel what the radar tells it (fsttm-live cmd/radar -nina: the action
// "presence", {present, near, in_reach, distance, trend}; nina-live core Presence), so she greets and engages as she
// does with the radar; nothing of hers is in here. Someone coming turns the screen on (light: a wake lock, the device's
// timeout turns it off again); her voice wakes only for someone near and within reach, as with the radar.
//
// The camera (the front one, its smallest preview): its exposure and white balance settle, then are locked; the room is
// learned (Motion) and what is not the room is someone. A light switched, or the tablet moved, changes most of the
// picture one way: the exposure settles again and the room is learned again; the tablet moved is someone too (it was
// picked up or touched). Dark (no light to see by: the Fire has no infrared) says nothing, never "nobody".
// Frames stay in memory, a frame at a time, and are never kept, sent or logged: only the numbers are.
//
// Off unless switched on (her Android card; prefs "sight"). A foreground service, its notification saying so.
public class Sight extends Service implements Camera.PreviewCallback, SensorEventListener {
    static final String TAG = "fsttm", PREFS = "sight", STOP = "live.fsttm.app.Sight.STOP";
    static final int ID = 11;
    // the tracker's tuning (the radar's rules: present after CONFIRM, absent after RELEASE without; tuned on the tablet)
    static final float ON = 0.10f, OFF = 0.05f, NEAR = 0.25f, REACH = 0.45f, UNIFORM = 0.8f, DARK = 15f, MOVED = 1.5f;
    static final long CONFIRM = 500, RELEASE = 5000, MOVED_HOLD = 10000, SETTLE = 1000, SETTLE_MAX = 10000, TREND_MS = 2000;
    static final int FPS = 10; // the frames a second looked at (onPreviewFrame)
    static final int BUFFERS = 4;
    static final int LEARN = 30, STUCK = 6000; // frames: about 3 s to learn; about 10 minutes still before a change is the room

    static volatile Sight self;
    static volatile String panel; // her panel (MainActivity.dndPanel), once she runs

    HandlerThread th; Handler h; Camera cam; SurfaceTexture tex; Motion m; SensorManager sm;
    final float[] grav = new float[3]; boolean gravSet;
    volatile float lin; long movedAt = -1, frameAt;
    // the camera's state: settle (exposure free, waiting for the light to be still), run (locked, the room known)
    String phase = "off"; float settleLuma = -1; long settleSince, settleFrom; boolean locked;
    // the tracker
    boolean present, near, reach, dark; String trend = "";
    long aboveSince = -1, belowSince = -1;
    float ema; final float[] hist = new float[64]; final long[] histAt = new long[64]; int hn;
    String told = "", toldAt = ""; int fps, fpsN; long fpsAt;
    static final long REOPEN = 5000; // the camera not opened: tried again this long after
    Wave wave; // a hand waved at the camera, told by how the picture moves: her name, as if said alone (beckon)

    static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    static boolean on(Context c) { return prefs(c).getBoolean("on", false); }
    static boolean shown(Context c) { return prefs(c).getBoolean("show", false); }

    /** available: this build has the service (every build has it today; a build may leave it out of its manifest). */
    static boolean available(Context c) {
        try { c.getPackageManager().getServiceInfo(new android.content.ComponentName(c, Sight.class), 0); return true; }
        catch (Exception none) { return false; }
    }

    /** Switched on or off (her card): kept, and the service started or stopped. */
    static void set(Context c, boolean on) {
        if (on && !available(c)) return; // not in this build: never started
        prefs(c).edit().putBoolean("on", on).putString("why", "").commit();
        Context app = c.getApplicationContext();
        Intent i = new Intent(app, Sight.class);
        if (!on) { app.stopService(i); return; }
        if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i); else app.startService(i);
    }

    /** For her card and the screen's readout: what it sees now (numbers only). */
    static String status(Context c) {
        Sight s = self;
        try {
            if (!available(c)) return new JSONObject().put("available", false).put("on", false).toString();
            JSONObject o = new JSONObject().put("available", true).put("why", prefs(c).getString("why", "")).put("on", on(c)).put("show", shown(c)).put("camera", c.getPackageManager().hasSystemFeature("android.hardware.camera.front"))
                    .put("accelerometer", ((SensorManager) c.getSystemService(SENSOR_SERVICE)).getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null);
            if (s == null) return o.put("phase", "off").toString();
            Motion m = s.m;
            return o.put("phase", s.phase).put("locked", s.locked).put("fps", s.fps)
                    .put("moving", m == null ? 0 : Math.round(m.share * 1000) / 1000.0).put("light", m == null ? 0 : Math.round(m.luma))
                    .put("uniform", m == null ? 0 : Math.round(m.uniform * 100) / 100.0).put("shake", Math.round(s.lin * 100) / 100.0)
                    .put("present", s.present).put("near", s.near).put("in_reach", s.reach).put("trend", s.trend).put("dark", s.dark)
                    .put("told", s.told).put("told_at", s.toldAt).toString();
        } catch (Exception e) { return "{}"; }
    }

    // ---- a camera plugin's (nina-live wasmplug/camera.go: host "camera", MainActivity's act camera.state, camera.shot)

    static volatile long changedAt; // the wall clock when who is there last changed (present on or off)

    /** The motion watch for a plugin: {"on", "present", "seen_at", "changed_at"} (unix ms; 0: never). */
    static String plugState() {
        Sight s = self;
        long now = System.currentTimeMillis(), up = SystemClock.elapsedRealtime();
        try {
            return new JSONObject().put("on", s != null && s.cam != null).put("present", s != null && s.present)
                    .put("seen_at", s == null ? 0 : now - (up - seenAt)).put("changed_at", changedAt).toString();
        } catch (Exception e) { return "{}"; }
    }

    /** A still (JPEG) taken now with the front camera into path: {"width", "height", "bytes"}, or {"error"}. The watch
     *  stops for it (Camera's takePicture ends the preview) and opens again after: a few seconds of settling. */
    static String shot(final String path) {
        final Sight s = self;
        if (s == null || s.cam == null) return "{\"error\":\"her camera is off (Sight): switch it on in her settings\"}";
        final String[] res = {"{\"error\":\"the camera did not answer in 10 s\"}"};
        final CountDownLatch done = new CountDownLatch(1);
        s.h.post(new Runnable() { public void run() { s.takeShot(path, res, done); }});
        try { done.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { /* its answer as it is */ }
        return res[0];
    }

    void takeShot(final String path, final String[] res, final CountDownLatch done) {
        if (cam == null) { res[0] = "{\"error\":\"her camera is off (Sight)\"}"; done.countDown(); return; }
        try {
            Camera.Parameters p = cam.getParameters();
            Camera.Size best = null; // the largest at most 1280 wide: enough to tell a room, small to send
            for (Camera.Size z : p.getSupportedPictureSizes())
                if (z.width <= 1280 && (best == null || z.width * z.height > best.width * best.height)) best = z;
            if (best != null) p.setPictureSize(best.width, best.height);
            p.setPictureFormat(android.graphics.ImageFormat.JPEG);
            p.setJpegQuality(85);
            cam.setParameters(p);
            cam.takePicture(null, null, new Camera.PictureCallback() { public void onPictureTaken(byte[] jpg, Camera c) {
                try {
                    File f = new File(path);
                    File tmp = new File(path + ".new");
                    try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(jpg); }
                    if (!tmp.renameTo(f)) throw new java.io.IOException("not renamed");
                    Camera.Size z = c.getParameters().getPictureSize();
                    res[0] = new JSONObject().put("width", z.width).put("height", z.height).put("bytes", jpg.length).toString();
                    Log.i(TAG, "sight: a still taken for a plugin (" + z.width + "x" + z.height + ", " + jpg.length / 1024 + " KB)");
                } catch (Exception e) {
                    res[0] = "{\"error\":" + JSONObject.quote("not kept: " + e.getMessage()) + "}";
                } finally {
                    // the watch again from the start: a clean camera, its buffers, its light settled
                    close(); open();
                    done.countDown();
                }
            }});
        } catch (RuntimeException e) {
            res[0] = "{\"error\":" + JSONObject.quote("the camera: " + e.getMessage()) + "}";
            Log.w(TAG, "sight: a still not taken: " + e);
            done.countDown();
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        th = new HandlerThread("sight"); th.start(); h = new Handler(th.getLooper());
        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor a = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (a != null) sm.registerListener(this, a, SensorManager.SENSOR_DELAY_GAME, h);
        h.post(new Runnable() { public void run() { open(); }});
        // the screen going off or on is light in the room, not someone (the Tab M10, 2026-12-31: her own screen's glow
        // gone at the timeout, the picture changed, she lit it again within half a second, every two minutes all evening):
        // the light settles and the room is learned again before anyone is counted
        screen = new android.content.BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
            if (cam != null && !phase.equals("settle")) { Log.i(TAG, "sight: the screen " + (Intent.ACTION_SCREEN_OFF.equals(i.getAction()) ? "off" : "on") + ": the light settles, the room is learned again"); settle(); }
        }};
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screen, f, null, h);
        h.postDelayed(watch, WATCH);
    }

    android.content.BroadcastReceiver screen;

    // the camera taken from her (another app opened it, 2026-12-31 19:53 on the Tab M10: evicted, and the watch blind all
    // evening) or its frames stopped for any reason: closed and opened again; while the other app holds it, open() fails
    // and tries again every REOPEN
    static final long WATCH = 5000, STILL_FOR = 15000;
    final Runnable watch = new Runnable() { public void run() {
        if (self != Sight.this) return;
        if (cam != null && SystemClock.elapsedRealtime() - frameAt > STILL_FOR) {
            Log.w(TAG, "sight: no frame for " + STILL_FOR / 1000 + " s: the camera opened again");
            close(); open();
        }
        h.postDelayed(this, WATCH);
    }};

    // onStartCommand: in the foreground as a camera service (its type said, Android 10+), or off. Not restarted by
    // Android after it closed her (START_NOT_STICKY): from behind, Android 14+ lets no service open the camera
    // (while-in-use); she starts it again when her screen opens (MainActivity). Its notification's Stop: off.
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) { off(this, ""); return START_NOT_STICKY; }
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            else startForeground(ID, notification());
        } catch (Exception e) { // Android refused it (from behind, or the camera not allowed): off, and her card says why
            Log.w(TAG, "sight: not in the foreground: " + e);
            off(this, "Android did not let it start: open her and switch it on again");
            return START_NOT_STICKY;
        }
        if (!on(this)) { stopSelf(); return START_NOT_STICKY; }
        return START_NOT_STICKY;
    }

    /** off: switched off (her notification's Stop, or a refused start), why kept for her card ("" none). */
    static void off(Context c, String why) {
        prefs(c).edit().putBoolean("on", false).putString("why", why).commit();
        c.getApplicationContext().stopService(new Intent(c.getApplicationContext(), Sight.class));
    }

    @Override public void onDestroy() {
        self = null;
        if (sm != null) sm.unregisterListener(this);
        if (screen != null) try { unregisterReceiver(screen); } catch (Exception e) { /* not held */ }
        h.post(new Runnable() { public void run() { close(); }});
        th.quitSafely();
        if (present) { present = near = reach = false; trend = ""; tell(); MainActivity.keepOn(false); } // nobody seen any more: said once
        super.onDestroy();
    }

    // notification: in the shade while the camera watches (Notes: a channel of low importance, sight2, replacing the
    // old one of minimum importance, "sight", which folded it away), with Stop: the camera never runs unseen
    @SuppressWarnings("deprecation")
    Notification notification() {
        Notification.Builder b = Notes.builder(this, Notes.channel(this, "sight2", "Who is in front", PREFS));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, Sight.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return b.setContentTitle(Waking.who(getSharedPreferences("switches", MODE_PRIVATE).getString(Waking.KEY, null)) + " watches for movement") // who is here (Waking)
                       .setContentText("front camera, numbers only: no picture is kept or sent")
                .setContentIntent(open).addAction(new Notification.Action.Builder(0, "Stop", stop).build()).build();
    }

    void open() {
        try {
            int front = -1;
            Camera.CameraInfo ci = new Camera.CameraInfo();
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) { Camera.getCameraInfo(i, ci); if (ci.facing == Camera.CameraInfo.CAMERA_FACING_FRONT) { front = i; break; } }
            if (front < 0) { phase = "no front camera"; return; }
            cam = Camera.open(front);
            frameAt = SystemClock.elapsedRealtime(); // the watch's clock starts at the opening
            cam.setErrorCallback(new Camera.ErrorCallback() { public void onError(int err, Camera c) {
                Log.w(TAG, "sight: the camera lost (" + (err == 2 ? "another app took it" : "error " + err) + "): again in " + REOPEN / 1000 + " s");
                h.post(new Runnable() { public void run() { close();
                    h.postDelayed(new Runnable() { public void run() { if (self == Sight.this && cam == null) open(); }}, REOPEN); }});
            }});
            Camera.Parameters p = cam.getParameters();
            Camera.Size best = null;
            for (Camera.Size s : p.getSupportedPreviewSizes()) if (s.width >= 160 && s.height >= 120 && (best == null || s.width * s.height < best.width * best.height)) best = s;
            p.setPreviewSize(best.width, best.height);
            p.setPreviewFormat(android.graphics.ImageFormat.NV21);
            // one of the camera's own ranges as it lists it: the slowest (the lowest top, then the lowest bottom); a
            // range of our own is refused by some (the Lenovo Tab M10, 2026-12-30: [7,30] and [30,30] listed, 7-15 asked:
            // "setParameters failed", every 5 s)
            int[] lo = null;
            for (int[] r : p.getSupportedPreviewFpsRange())
                if (lo == null || r[1] < lo[1] || (r[1] == lo[1] && r[0] < lo[0])) lo = r;
            if (lo != null) p.setPreviewFpsRange(lo[0], lo[1]);
            cam.setParameters(p);
            tex = new SurfaceTexture(10);
            cam.setPreviewTexture(tex);
            m = new Motion(best.width, best.height, LEARN, STUCK);
            wave = new Wave(best.width, best.height);
            // BUFFERS, not one: with one the camera had nowhere to put a frame while we held it and dropped it, and the
            // Tab M10's camera service kept something of every frame dropped (700 a minute: 7 MB a minute, 1.3 GB by
            // the morning; the device then ran out of memory and ended her, 2026-12-31)
            for (int i = 0; i < BUFFERS; i++) cam.addCallbackBuffer(new byte[best.width * best.height * 3 / 2]);
            cam.setPreviewCallbackWithBuffer(this);
            settle();
            cam.startPreview();
            Log.i(TAG, "sight: the front camera at " + best.width + "x" + best.height);
        } catch (Exception e) {
            phase = "the camera: " + e.getMessage();
            Log.w(TAG, "sight: " + e + ": again in " + REOPEN / 1000 + " s");
            close();
            // again, while it is on: the camera can still be held a moment by her process that ended (the Fire, 2026-12-19:
            // started again after a hang, the camera never opened, and Sight said nothing)
            h.postDelayed(new Runnable() { public void run() { if (self == Sight.this && cam == null) open(); }}, REOPEN);
        }
    }

    void close() {
        if (cam != null) { try { cam.setPreviewCallbackWithBuffer(null); cam.stopPreview(); cam.release(); } catch (Exception e) { /* gone */ } cam = null; }
        if (tex != null) { tex.release(); tex = null; }
    }

    void lock(boolean on) {
        try {
            Camera.Parameters p = cam.getParameters();
            if (p.isAutoExposureLockSupported()) p.setAutoExposureLock(on);
            if (p.isAutoWhiteBalanceLockSupported()) p.setAutoWhiteBalanceLock(on);
            cam.setParameters(p);
            locked = on;
        } catch (RuntimeException e) { Log.w(TAG, "sight: lock " + e); }
    }

    /** The exposure free again, until the light is still: then locked, and the room learned anew. */
    void settle() { if (cam != null) lock(false); phase = "settle"; settleLuma = -1; settleSince = settleFrom = SystemClock.elapsedRealtime(); }

    @Override public void onPreviewFrame(byte[] d, Camera c) {
        long now = SystemClock.elapsedRealtime();
        // at most FPS frames a second looked at, whatever the camera gives: its tuning (LEARN, STUCK, Wave) is in frames
        // at about 10 a second, and a camera at 25 (the Lenovo Tab M10's slowest range is 7-30) cost her twice the wake word
        if (now - frameAt < 1000 / FPS - 15) { if (cam != null) c.addCallbackBuffer(d); return; }
        frameAt = now; fpsN++;
        if (now - fpsAt >= 1000) { fps = fpsN; fpsN = 0; fpsAt = now; }
        try {
            if (phase.equals("settle")) {
                float l = 0; int k = 0;
                for (int i = 0; i < m.w * m.h; i += 37) { l += d[i] & 0xff; k++; }
                l /= k;
                if (settleLuma < 0 || Math.abs(l - settleLuma) > 3) { settleLuma = l; settleSince = now; }
                else if (now - settleSince >= SETTLE) { lock(true); m.relearn(); phase = "learn"; }
                // a light that never stills (a lamp's flicker, an exposure that hunts) kept her here for hours, the
                // person seen when it began never let go and her screen never off (Tab M10, 2026-12-30): locked as it is
                if (phase.equals("settle") && now - settleFrom >= SETTLE_MAX) {
                    Log.i(TAG, String.format("sight: the light never still for %d s (luma %.0f): locked as it is", SETTLE_MAX / 1000, l));
                    lock(true); m.relearn(); phase = "learn";
                }
            } else {
                m.hold = present;
                float share = m.frame(d);
                if (phase.equals("learn") && !m.learning()) phase = "run";
                if (phase.equals("run")) {
                    if (!dark && wave != null && wave.frame(d, now)) beckon(now);
                    if (m.uniform > UNIFORM) { Log.i(TAG, "sight: most of the picture changed one way: the light settles, the room is learned again"); settle(); }
                    else track(share, now);
                }
            }
        } finally {
            if (cam != null) c.addCallbackBuffer(d);
        }
    }

    @Override public void onSensorChanged(SensorEvent e) {
        float x = 0;
        // the first reading is gravity, not a move (2026-12-31: every start said "the tablet moved (7.6 m/s2)": someone)
        if (!gravSet) { for (int i = 0; i < 3; i++) grav[i] = e.values[i]; gravSet = true; return; }
        for (int i = 0; i < 3; i++) { grav[i] = 0.8f * grav[i] + 0.2f * e.values[i]; float l = e.values[i] - grav[i]; x += l * l; }
        lin = (float) Math.sqrt(x);
        if (lin > MOVED) {
            long now = SystemClock.elapsedRealtime();
            boolean fresh = movedAt < 0 || now - movedAt > MOVED_HOLD;
            movedAt = now;
            if (fresh) {
                Log.i(TAG, String.format("sight: the tablet moved (%.1f m/s2): someone is at it", lin));
                h.post(new Runnable() { public void run() { if (cam != null && !phase.equals("settle")) settle(); track(0, SystemClock.elapsedRealtime()); }});
            }
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    /** The radar's rules over the share of the picture that is not the room (and the tablet moved). */
    void track(float share, long now) {
        boolean moved = movedAt >= 0 && now - movedAt < MOVED_HOLD;
        boolean wasDark = dark;
        dark = m != null && m.luma < DARK && !moved;
        // dark: nothing seen, nothing said (not "nobody"); but her screen is not held for someone seen before the light
        // went (2026-12-31, the Tab M10: the room dark, the one seen last kept, her screen on all evening): the device's
        // timeout, and no ping; the light back, held again while they are here
        if (dark != wasDark && present) MainActivity.keepOn(!dark);
        if (dark) return;
        if (share >= ON) { if (aboveSince < 0) aboveSince = now; belowSince = -1; }
        else if (share < OFF) { if (belowSince < 0) belowSince = now; aboveSince = -1; }
        boolean was = present;
        if (moved || (aboveSince >= 0 && now - aboveSince >= CONFIRM)) present = true;
        else if (present && belowSince >= 0 && now - belowSince >= RELEASE) present = false;
        ema += 0.3f * (share - ema);
        hist[hn % 64] = ema; histAt[hn % 64] = now; hn++;
        String tr = "";
        if (present) {
            tr = "still";
            for (int i = Math.max(0, hn - 64); i < hn; i++) if (now - histAt[i % 64] <= TREND_MS) {
                float dlt = ema - hist[i % 64];
                tr = dlt > 0.08f ? "approaching" : dlt < -0.08f ? "departing" : "still";
                break;
            }
        }
        near = present && (moved || ema >= NEAR);
        reach = present && (moved || ema >= REACH);
        trend = tr;
        if (present) seenAt = now;
        if (present != was) { MainActivity.keepOn(present); changedAt = System.currentTimeMillis(); }
        if (present != was || !told.startsWith(key())) tell();
        if (present && now - litAt >= LIT_EVERY) light(now);
    }

    static volatile long seenAt = SystemClock.elapsedRealtime(); // someone seen last (Rest: her wake word rests after IDLE)

    /** rests: her wake word given no sound now (Rest), as Sight sees it. */
    static boolean rests(boolean awake) {
        Sight s = self;
        return s != null && Rest.rests(true, s.phase, s.dark, s.present, SystemClock.elapsedRealtime() - seenAt, awake);
    }

    long litAt = -LIT_EVERY; // the last light(): asked at most every LIT_EVERY while someone is here
    static final long LIT_EVERY = 5000;

    /** light: someone came (motion): the screen on and her page in front (the maintainer, 2026-12-16: "motion turns the
     *  screen on and makes her face look up, and voice-awake stays on near and within reach. Then her usual timeout puts
     *  her back to sleep"). Someone here with the screen off (they came, or moved again after it went off; Fire,
     *  2026-12-16: present all along, the screen off, nothing lit): a short wake lock that wakes the screen and leaves it on as a touch would: the device's own
     *  timeout dims it and turns it off again (no window flag: those relit the Fire at every layout, 2026-12-12). Her
     *  page is brought to the front only when the screen was off, never over an app someone is using. */
    void light(long now) {
        litAt = now;
        if (!Lit.may(MainActivity.front, MainActivity.dark)) return; // behind another app or the screensaver: the device's (Lit)
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null) return;
        boolean off = !pm.isInteractive();
        // on already: kept on while someone is here, as a touch would (the user, 2026-12-19: "the screen dimming is still
        // overrides the presence ... dimming and closing the screen, and then motion detection again ... So just blinking
        // every 5 minutes. But if we ping screen based on the presence, that should give us better result"): a short
        // lock released with ON_AFTER_RELEASE starts the device's timeout again, every LIT_EVERY; gone, it runs out
        @SuppressWarnings("deprecation")
        android.os.PowerManager.WakeLock w = pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                | (off ? android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP : 0) | android.os.PowerManager.ON_AFTER_RELEASE, "nina:sight");
        w.acquire(1000); // released by itself; ON_AFTER_RELEASE: the screen stays on for the device's timeout
        if (!off) return;
        if (off) {
            try {
                startActivity(new android.content.Intent(this, MainActivity.class)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
            } catch (Exception e) { Log.w(TAG, "sight: her page: " + e); }
        }
        Log.i(TAG, "sight: someone came: the screen " + (off ? "on, her page in front" : "kept on"));
    }

    /** beckon: a hand waved at the camera (Wave): the screen on, her page in front, and her panel told, as her name
     *  said alone (fsttm-live Engine.Beckon: the radio stops, she answers and listens for the words). */
    void beckon(long now) {
        Log.i(TAG, "sight: a wave: she is beckoned");
        light(now);
        post("{\"action\":\"beckon\",\"arg\":\"\"}", "beckon");
    }

    String key() { return present + "," + near + "," + reach; }

    /** Her panel told, as the radar tells it: on each change of present, near, in reach. */
    void tell() {
        final String k = key(), p = panel != null ? panel : MainActivity.dndPanel;
        told = k + "," + trend;
        toldAt = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date());
        if (p == null) return;
        final String body;
        try {
            double dist = reach ? 0.6 : near ? 1.2 : present ? 2.5 : 0; // a camera has no metres: a coarse guess by the share
            body = new JSONObject().put("action", "presence").put("arg", new JSONObject().put("present", present).put("near", near)
                    .put("in_reach", reach).put("distance", dist).put("trend", trend).toString()).toString();
        } catch (Exception e) { return; }
        post(body, k);
    }

    /** An action to her panel (/api/do), off this thread; what says it in the log. */
    static void post(final String body, final String what) {
        final String p = panel != null ? panel : MainActivity.dndPanel;
        if (p == null) return;
        new Thread(new Runnable() { public void run() {
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(p + "/api/do").openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setConnectTimeout(3000); c.setReadTimeout(5000);
                c.setDoOutput(true);
                c.getOutputStream().write(body.getBytes("UTF-8"));
                int code = c.getResponseCode();
                Log.i(TAG, "sight: " + what + " told (" + code + ")");
                c.disconnect();
            } catch (Exception e) { Log.w(TAG, "sight: her panel: " + e); }
        }}, "sight-tell").start();
    }
}
