package live.fsttm.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.provider.AlarmClock;
import org.json.JSONObject;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import live.fsttm.mobile.Mobile;
import live.fsttm.mobile.Device;
import live.fsttm.mobile.Speaker;

/** The voice's page in a WebView; the mic goes to Go while the app is in front, Go's PCM to the speaker. */
public class MainActivity extends Activity implements Speaker, Device {
    static final String TAG = "fsttm";
    static final int RATE = 16000;
    static final int VOICE_RATE = 24000;
    volatile WebView web; // read by the panel wait (openWhenUp)
    volatile boolean listening;
    Thread mic;
    AudioTrack voice; // her speech, streamed
    android.speech.tts.TextToSpeech tts; boolean ttsReady; // the device's own voice: her setup's narration (no Gemini key yet)
    String ttsFirst; // the line that made it (NinaApp.say), said once it is ready
    SharedPreferences prefs; // the person's mic and voice switches (her card's buttons), kept across restarts
    volatile boolean micOn = true, voiceOn = true;
    PlayAuth play; // Google's sign-in through Google Play services (arm64: src-play/; arm32 and --legacy: none, src-noplay/)

    /** Her card's mic and voice buttons, in the page as window.NinaApp. */
    public class NinaApp {
        // say: a line in the device's own voice (Android's text-to-speech): her guided setup's narration, which a
        // first setup cannot give her Gemini voice (no key yet); a new line cuts the last. hush: stops it.
        // The voice is made at the first line, not at the app's start: only her setup speaks with it, and a Nina with
        // her Gemini key never does (about 5 MB saved at every start on a small tablet; the maintainer, 2026-12-16).
        @JavascriptInterface public boolean say(final String text) {
            if (text == null || text.trim().isEmpty()) return false;
            runOnUiThread(new Runnable() { public void run() {
                if (tts == null) { ttsFirst = text; startTTS(); return; } // said once it is ready (startTTS)
                if (ttsReady) tts.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "nina-setup");
            }});
            return true;
        }
        @JavascriptInterface public void hush() { if (tts != null) tts.stop(); }
        // report: Report an answer (her Android card; Google Play's rule for an app that makes content with AI): the text
        // the person has read in full, handed to their own app by Android's share sheet (an email app, a messenger),
        // addressed to the report address this build carries (assets/report-address.txt, build.sh REPORT_ADDRESS) when
        // it has one. Nothing is sent from here: the person chooses the app and presses send there.
        @JavascriptInterface public void report(final String subject, final String text) {
            runOnUiThread(new Runnable() { public void run() {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, subject == null ? "Report an answer" : subject)
                        .putExtra(Intent.EXTRA_TEXT, text == null ? "" : text);
                String to = reportAddress();
                if (!to.isEmpty()) i.putExtra(Intent.EXTRA_EMAIL, new String[]{to});
                try { startActivity(Intent.createChooser(i, "Send the report with")); }
                catch (Exception e) { Log.w(TAG, "report: no app to send it with: " + e); }
            }});
        }
        // reportTo: where a report goes, as the build carries it ("" none: the person picks the recipient)
        @JavascriptInterface public String reportTo() { return reportAddress(); }
        // version: the app's own, for a report ("0.1.135-arm64")
        @JavascriptInterface public String version() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return ""; }
        }
        // open: a web page in the system browser (Google's sign-in: its redirect comes back to her panel on
        // 127.0.0.1); only http and https
        @JavascriptInterface public void open(final String url) {
            if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return;
            runOnUiThread(new Runnable() { public void run() {
                try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
                catch (Exception e) { Log.w("fsttm", "open: " + e); }
            }});
        }
        // rotate: her screen turned by her card's button (the user, 2026-12-03: a tablet whose sensor would not turn
        // it): "landscape" or "portrait" locks the display that way; "auto" follows the device again. The device's own
        // turning overrides the lock: once its sensor settles in the other orientation, the device decides again.
        @JavascriptInterface public void rotate(final String to) {
            runOnUiThread(new Runnable() { public void run() { turn(to); }});
        }
        // near: this phone paired with a place's Nina (Near; arm64 builds). near(): {available, places, state} for her
        // Android card; nearPair(text): the pairing code's text, "" when done; nearScan(): its QR by the camera, the
        // outcome in the page's event "nina-near"; nearUnpair(place): forgotten here
        @JavascriptInterface public String near() { return Near.status(MainActivity.this); }
        @JavascriptInterface public String nearPair(String text) { return Near.pair(MainActivity.this, text); }
        @JavascriptInterface public void nearScan() { runOnUiThread(new Runnable() { public void run() { Near.scan(MainActivity.this); }}); }
        @JavascriptInterface public void nearUnpair(String place) { Near.unpair(MainActivity.this, place); }
        @JavascriptInterface public String sight() { return Sight.status(MainActivity.this); } // who is in front (Sight)
        // who: the name her start screen shows (Waking); keepWho: her panel telling who is here now (a persona's name
        // as said), kept for her next start
        @JavascriptInterface public String who() { return Waking.who(prefs.getString(Waking.KEY, null)); }
        @JavascriptInterface public void keepWho(String said) {
            String n = Waking.name(said);
            if (n != null && !n.equals(prefs.getString(Waking.KEY, null))) prefs.edit().putString(Waking.KEY, n).apply();
        }
        @JavascriptInterface public boolean get(String name) {
            if ("sight".equals(name)) return Sight.on(MainActivity.this);
            if ("sight_show".equals(name)) return Sight.shown(MainActivity.this);
            if ("radio".equals(name)) return radio != null; // playing or buffering: her card shows a stop button
            if ("background".equals(name)) return Near.background(MainActivity.this);
            return "mic".equals(name) ? micOn : "voice".equals(name) && voiceOn;
        }
        @JavascriptInterface public void set(final String name, final boolean on) {
            runOnUiThread(new Runnable() { public void run() {
                if ("sight".equals(name)) { // who is in front, by the camera (Sight): asked for the camera first, and (Android
                    // 13+) for her notifications: it does not switch on without both, so the camera never runs unseen
                    String[] need = sightNeeds();
                    if (on && need.length > 0) { requestPermissions(need, 4); return; }
                    Sight.set(MainActivity.this, on);
                    return;
                }
                if ("sight_show".equals(name)) { // its numbers on her screen, for tuning
                    Sight.prefs(MainActivity.this).edit().putBoolean("show", on).commit();
                    readout();
                    return;
                }
                if ("mic".equals(name)) {
                    micOn = on;
                    startMic();
                } else if ("background".equals(name) || "listen".equals(name)) { // running, and listening, behind other apps (Near: arm
                    if (on) askNotifications(); // its notification seen (Android 13+) before its service starts64 builds)
                    if ("listen".equals(name)) Near.listen(MainActivity.this, on); else Near.background(MainActivity.this, on);
                    startMic();
                    return; // kept by Near
                } else if ("radio".equals(name)) {
                    if (!on) { String u = radioUrl; stopRadio("her card"); radioGone(u, "person"); }
                    return; // not a saved switch
                } else if ("voice".equals(name)) {
                    voiceOn = on;
                    if (!on) cut();
                }
                prefs.edit().putBoolean(name, on).commit(); // at once: a kill right after a tap lost an apply()
            }});
        }
    }

    android.view.OrientationEventListener tilt; // the device's own turning, while her button holds the display
    int tiltWas = -1, tiltSeen = -1, tiltCount;

    /** turn: the display locked landscape or portrait (her button), or the device's again ("auto"). */
    void turn(String to) {
        int o = "landscape".equals(to) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
              : "portrait".equals(to) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
              : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        setRequestedOrientation(o);
        if (tilt != null) { tilt.disable(); tilt = null; }
        if (o == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) return;
        tiltWas = -1; tiltSeen = -1; tiltCount = 0;
        tilt = new android.view.OrientationEventListener(this) {
            @Override public void onOrientationChanged(int deg) {
                if (deg == ORIENTATION_UNKNOWN) return;
                int q = (deg >= 45 && deg < 135) || (deg >= 225 && deg < 315) ? 1 : 0; // 1: on its side, 0: upright (as made)
                if (tiltWas < 0) { tiltWas = q; return; } // how it lay when the button was pressed
                if (q == tiltWas) { tiltCount = 0; return; }
                if (q == tiltSeen) tiltCount++; else { tiltSeen = q; tiltCount = 1; }
                if (tiltCount >= 15) { Log.i(TAG, "the device turned: it decides again"); turn("auto"); } // turned, and held there
            }
        };
        if (tilt.canDetectOrientation()) tilt.enable();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // a test of the shared notification without a linked channel (debuggable builds only: DEBUGGABLE=1; a release
        // ignores it): am start -n live.nina.pocket/live.fsttm.app.MainActivity --es online WhatsApp
        if ((getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && getIntent().hasExtra("online"))
            OnlineService.online(this, true, getIntent().getStringExtra("online"));
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        play = new PlayAuth(this);
        prefs = getSharedPreferences("switches", MODE_PRIVATE);
        micOn = prefs.getBoolean("mic", true);
        voiceOn = prefs.getBoolean("voice", true);
        radioTrial(getIntent());
        web.addJavascriptInterface(new NinaApp(), "NinaApp");
        web.setBackgroundColor(0xff14100e); // her dark, not the WebView's white, while a page loads (160: 3-8 s of white)
        web.setWebViewClient(new WebViewClient() {
            // her panel not taking the page (it went down, or is not up yet): her own "starting" screen, and the page
            // again once it listens, with no touch (nina-controller, 2026-12-17: Chrome's error stayed)
            @Override public void onReceivedError(WebView view, android.webkit.WebResourceRequest req, android.webkit.WebResourceError err) {
                String u = req.getUrl().toString();
                if (!req.isForMainFrame() || panelUrl == null || !u.startsWith(origin(panelUrl))) return;
                Log.w(TAG, "her page did not load (" + err.getErrorCode() + " " + err.getDescription() + "): waiting for her panel");
                openWhenUp(u);
            }
            @SuppressWarnings("deprecation") // the old one: Android 7's WebView calls only it
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return url != null && url.startsWith("nina-app:") && openLink(url);
            }
            @Override public void onPageCommitVisible(WebView view, String url) {
                if (waking != null) { waking.setVisibility(android.view.View.GONE); waking = null; } // her page paints now
            }
            @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                Log.w(TAG, "the WebView's renderer is gone: a new WebView");
                runOnUiThread(new Runnable() { public void run() { recreate(); }});
                return true; // handled: the app lives on
            }
        });
        WebView.setWebContentsDebuggingEnabled(true); // chrome://inspect over adb (proof stage)
        web.setWebChromeClient(new WebChromeClient() { // the page's console in logcat (tag fsttm-web)
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                Log.i("fsttm-web", m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }
        });
        // her page, and over it Sight's numbers when they are asked for (her Android card: for tuning on the device)
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.addView(web);
        // her start screen from the first frame (nina-controller, 2026-12-18: ~6 s of nothing on an AVD): a native
        // line over the WebView, which paints its first page only later; gone once the WebView shows a page
        waking = new android.widget.TextView(this);
        waking.setText(Waking.text(prefs.getString(Waking.KEY, null)));
        waking.setTextSize(18);
        waking.setTextColor(0xffe9ddd3);
        waking.setBackgroundColor(0xff14100e);
        waking.setGravity(android.view.Gravity.CENTER);
        box.addView(waking, new android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(box);
        // Android 15 and later draw an app of target 35+ under the system bars (edge to edge, no opting out at 36: the
        // play builds): her page kept clear of the bars and the camera's cut-out, as before, by padding its box by them;
        // and of the on-screen keyboard, which no longer resizes the window there (the user, 2026-12-21, the Pixel: her
        // chat's input stayed behind the keyboard, what was typed not seen): the bottom is the keyboard's while it shows
        if (android.os.Build.VERSION.SDK_INT >= 35) box.setOnApplyWindowInsetsListener(new android.view.View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(android.view.View v, android.view.WindowInsets in) {
                android.graphics.Insets b = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets k = in.getInsets(android.view.WindowInsets.Type.ime());
                v.setPadding(b.left, b.top, b.right, Math.max(b.bottom, k.bottom));
                return android.view.WindowInsets.CONSUMED;
            }
        });
        if (Sight.on(this) && sightNeeds().length == 0) Sight.set(this, true); // camera and notifications allowed: never unseen
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED // her tablet: over a swipe lock screen
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        // a tablet's swipe lock screen (no passcode, nothing it keeps) is not shown while she runs (the user,
        // 2026-12-20, the Fire: "when Nina on the tablet go into background, she's somehow switching in the portrait
        // mode, but when it's unblocked, it's switching back in the landscape"): as the screen went off the Fire's lock
        // screen came over her and turned the display to portrait whatever she asked (seen: "Config changes ... port"
        // a second after "Going to sleep"), and woken she turned it back. A lock screen with a passcode, and a phone's
        // (a pocket's), are kept: Keyguard.mayLift.
        liftKeyguard(20);
        // the screen is the device's: it goes off as the device's settings say, and stays off when she wakes (the
        // maintainer, 2026-12-12: kept on, it was on all the time; turned on, a phone in a pocket with headphones lit
        // up). No FLAG_KEEP_SCREEN_ON, no FLAG_TURN_SCREEN_ON: with it Android 7 woke the screen at every layout of her
        // window, and the Fire 7's lock screen turns the display to portrait as it goes off: the power button's screen
        // came back a second later. With her screen off she still hears (dark, startMic).
        int vmin = AudioTrack.getMinBufferSize(VOICE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        // her voice as a call's voice (2026-11-29, the Pixel: the mic heard her, garbled, as the person's words): the
        // platform's echo canceller subtracts what plays on the call path; a short buffer, so her end is her end
        voice = new AudioTrack(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                new AudioFormat.Builder().setSampleRate(VOICE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                Math.max(vmin * 2, VOICE_RATE / 5), AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE);
        voice.play();
        page(Waking.html(prefs.getString(Waking.KEY, null)));
        new Thread(new Runnable() { public void run() {
            // her Go side's first use loads its library and starts its runtime (seconds under an emulator's ARM
            // translation): here, not on her main thread, so her start screen is drawn meanwhile
            Mobile.setDevice(MainActivity.this);
            installAssets(); // her files from the APK, on the first start and after an update
            runOnUiThread(new Runnable() { public void run() { startGo(); }});
        }}, "assets").start();
    }

    void startGo() {
        // the wake word's ONNX runtime (arm64 builds only): loaded before her start, so her Go side finds it in the
        // process as at home (fsttm-live oww); not there, her settings do not offer the wake word
        try { System.loadLibrary("onnxruntime"); Log.i(TAG, "onnxruntime loaded"); } catch (Throwable none) { /* a 32-bit build */ }
        try {
            Mobile.start(getFilesDir().getPath(), java.util.TimeZone.getDefault().getID(), this); // no page of its own
        } catch (Exception e) {
            Log.e(TAG, "start", e);
            page("<h3>Go side did not start: " + android.text.Html.escapeHtml(String.valueOf(e)) + "</h3>");
            return;
        }
        // her own pages only (PROTOTYPE s-5621d2ba; the maintainer, 2026-12-05): her setup's guide in her setup mode,
        // else her panel, once she runs; when she cannot run, why (no plain start page any more)
        final android.os.Handler h = new android.os.Handler(getMainLooper());
        h.post(new Runnable() { public void run() {
            if (web == null) return; // this Activity is over
            String s = Mobile.status();
            if ("running".equals(s)) {
                final String p = Mobile.panel();
                panelUrl = p;
                openWhenUp(p); // "running" comes before her panel listens at a first start (her world built first)
                otherTick.removeCallbacks(otherPoll); otherTick.postDelayed(otherPoll, 3000); // another app's sound, told to her
                Near.start(MainActivity.this); // paired with a place: its service (arm64 builds)
                if (p.contains("/setup.html")) askNotifications(); // her setup's "Nina is setting up" (Android 13+)
            } else if (s.startsWith("error") || s.equals("stopped") || s.equals("no persona")) {
                web.loadDataWithBaseURL(null, "<body style='background:#14100e;color:#e9ddd3;font:18px sans-serif;padding:24px'>"
                        + "<h3>Nina did not start</h3><p>" + android.text.Html.escapeHtml(s) + "</p>"
                        + "<p>Close the app and open it again; if it says the same, reinstall it.</p></body>", "text/html", "utf-8", null);
            } else h.postDelayed(this, 300);
        }});
    }

    // page: one of her own pages in the WebView, its HTML as written. Not loadData: it takes its text as a URL, so the
    // '#' of a colour began a fragment and the page ended there, empty (163 on an AVD, 2026-12-18: her start's pages
    // were blank, 'Preparing Nina…' before them too)
    void page(String html) { if (web != null) web.loadDataWithBaseURL(null, html, "text/html", "utf-8", null); }

    String panelUrl; // her panel's page, once she runs
    android.widget.TextView waking; // her start screen's line over the WebView until it paints (Waking)
    volatile int opening; // the wait going on for her panel (a newer one replaces it)

    static String origin(String url) {
        int at = url.indexOf('/', url.indexOf("://") + 3);
        return at < 0 ? url : url.substring(0, at);
    }

    // openWhenUp: her page at url once her panel takes connections (PanelWait), her own "Starting Nina…" meanwhile; her
    // do-not-disturb told to it then. Waits as long as this activity lives.
    void openWhenUp(final String url) {
        final int mine = ++opening;
        new Thread(new Runnable() { public void run() { // a connection is not made on her main thread
            if (!PanelWait.answers(origin(url), 500)) runOnUiThread(new Runnable() { public void run() {
                if (web != null && mine == opening) page(Waking.html(prefs.getString(Waking.KEY, null)));
            }});
            final boolean up = PanelWait.until(origin(url), 300, Integer.MAX_VALUE, new PanelWait.Alive() {
                public boolean now() { return web != null && mine == opening && !isDestroyed(); }
            });
            runOnUiThread(new Runnable() { public void run() {
                if (!up || web == null || mine != opening) return;
                loadWhenReady(url, mine);
            }});
        }}, "panel-wait").start();
    }

    // loadWhenReady: her page once the device can show it (Unready: her setup with no internet, or a WebView too old for
    // her pages: the user, 2026-12-30, a Lenovo Tab M10's black setup page); meanwhile a plain page that says what to
    // do, looked at again every 3 s, so she goes on by herself once Wi-Fi is joined
    String unreadyShown;
    void loadWhenReady(final String url, final int mine) {
        if (web == null || mine != opening || isDestroyed()) return;
        String u = Unready.html(online(), webviewMajor(), url.contains("/setup.html"));
        if (u == null) {
            unreadyShown = null;
            Log.i(TAG, "her panel listens: her page");
            web.loadUrl(url);
            watchDND(url);
            return;
        }
        if (!u.equals(unreadyShown)) {
            Log.i(TAG, "her page waits: " + (online() ? "online" : "offline") + ", WebView " + webviewMajor());
            page(u);
            unreadyShown = u;
        }
        new android.os.Handler(getMainLooper()).postDelayed(new Runnable() { public void run() { loadWhenReady(url, mine); }}, 3000);
    }

    boolean online() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.Network n = cm.getActiveNetwork();
            android.net.NetworkCapabilities c = n == null ? null : cm.getNetworkCapabilities(n);
            return c != null && c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) { return true; } // not known: not held against her
    }

    static int webviewMajor() {
        if (android.os.Build.VERSION.SDK_INT < 26) return 0; // not known on Android 7 (the Fire's own WebView)
        android.content.pm.PackageInfo p = WebView.getCurrentWebViewPackage();
        return p == null ? 0 : Unready.major(p.versionName);
    }

    // the Unready page's buttons: Wi-Fi's settings, the WebView in the Play Store
    boolean openLink(String u) {
        Intent i;
        if (Unready.LINK_WIFI.equals(u)) i = new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS);
        else if (Unready.LINK_WEBVIEW.equals(u)) i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + Unready.WEBVIEW_PACKAGE));
        else return false;
        try { startActivity(i); } catch (Exception e) { Log.w(TAG, "could not open " + u + ": " + e); }
        return true;
    }

    // The phone's own do-not-disturb is one of her sources of quiet (the maintainer, 2026-12-07; nina-live
    // core/dnd.go): its interruption filter, read once she runs and at each change, told to her panel as the action
    // dnd "on phone" / "off phone". Kept for the process, as she is: the phone set quiet with her screen off counts.
    static android.content.BroadcastReceiver dndWatch;
    static String dndPanel, dndTold;
    void watchDND(String panel) {
        int at = panel.indexOf('/', panel.indexOf("://") + 3);
        dndPanel = at < 0 ? panel : panel.substring(0, at);
        Hang.start(this, dndPanel); // her panel answered: from now on, hung, her threads kept and she starts again
        final android.content.Context app = getApplicationContext();
        if (dndWatch == null) {
            dndWatch = new android.content.BroadcastReceiver() {
                @Override public void onReceive(android.content.Context c, Intent i) { tellDND(c); }
            };
            android.content.IntentFilter f = new android.content.IntentFilter(android.app.NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
            if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(dndWatch, f, 4 /* RECEIVER_NOT_EXPORTED: the system's only */);
            else app.registerReceiver(dndWatch, f);
        }
        dndTold = null; // a new start of her page: said again (she may have started anew)
        tellDND(app);
    }

    static void tellDND(android.content.Context c) {
        android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
        if (nm == null || dndPanel == null) return;
        int f = nm.getCurrentInterruptionFilter();
        if (f == android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return;
        final String say = (f == android.app.NotificationManager.INTERRUPTION_FILTER_ALL ? "off" : "on") + " phone";
        if (say.equals(dndTold)) return;
        dndTold = say;
        final String url = dndPanel + "/api/do";
        new Thread(new Runnable() { public void run() {
            try {
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                h.setRequestMethod("POST");
                h.setRequestProperty("Content-Type", "application/json");
                h.setConnectTimeout(3000); h.setReadTimeout(5000);
                h.setDoOutput(true);
                h.getOutputStream().write(new JSONObject().put("action", "dnd").put("arg", say).toString().getBytes("UTF-8"));
                int code = h.getResponseCode();
                Log.i(TAG, "do not disturb: " + say + " (" + code + ")");
                h.disconnect();
                if (code != 200) dndTold = null;
            } catch (Exception e) { Log.w(TAG, "do not disturb: " + say + ": " + e); dndTold = null; } // said at the next change or start
        }}).start();
    }

    /** The APK's assets (catalog, nina, nina-ui: her rules, character, config and face) copied into the
     *  app's files when this build's are not there yet; the keys (.config) are never touched. */
    static final Object ASSETS = new Object(); // one install of her files at a time (two Activities created at once had raced)
    void installAssets() {
        synchronized (ASSETS) { installAssetsLocked(); }
    }
    void installAssetsLocked() {
        try {
            long stamp = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
            SharedPreferences sp = getSharedPreferences("assets", MODE_PRIVATE);
            if (sp.getLong("stamp", 0) == stamp) return;
            for (String top : new String[]{"catalog", "nina", "nina-ui", "plugins", "models"}) { // models: the wake word's (arm64)
                // copied beside it, then swapped in: the folder is never missing while Nina may read it
                java.io.File dst = new java.io.File(getFilesDir(), top), tmp = new java.io.File(getFilesDir(), top + ".new"),
                        old = new java.io.File(getFilesDir(), top + ".old");
                deleteTree(tmp); deleteTree(old);
                copyAsset(top, tmp);
                if (dst.exists() && !dst.renameTo(old)) throw new java.io.IOException("cannot move " + dst + " aside");
                if (!tmp.renameTo(dst)) throw new java.io.IOException("cannot put " + tmp + " in place");
                deleteTree(old);
            }
            sp.edit().putLong("stamp", stamp).commit();
            Log.i(TAG, "assets installed");
        } catch (Exception e) {
            Log.e(TAG, "assets", e);
        }
    }

    void copyAsset(String path, java.io.File dst) throws java.io.IOException {
        String[] kids = getAssets().list(path);
        if (kids != null && kids.length > 0) { // a directory
            dst.mkdirs();
            for (String k : kids) copyAsset(path + "/" + k, new java.io.File(dst, k));
            return;
        }
        java.io.InputStream in;
        try { in = getAssets().open(path); } catch (java.io.IOException empty) { dst.mkdirs(); return; } // an empty directory
        java.io.OutputStream out = new java.io.FileOutputStream(dst);
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        in.close();
        out.close();
    }

    static void deleteTree(java.io.File f) {
        java.io.File[] kids = f.listFiles();
        if (kids != null) for (java.io.File k : kids) deleteTree(k);
        f.delete();
    }

    static volatile boolean front; // her screen is in front (NearService: her words go to its notification when not)
    static volatile boolean dark;  // her screen was in front when the screen went off (onPause): she hears as in front
    @Override protected void onResume() {
        super.onResume();
        liftKeyguard(20); // not lifted yet (the lock screen was up as she started)
        front = true;
        dark = false;
        self = this;
        KeepService.inFront(this, true);
        readout();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        startMic();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (code == 1 && r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) startMic();
        if (code == 3) { Near.start(this); nearDone(""); } // Near.granted's question answered: her card shows how it stands
        if (code == 4) { // Sight's camera and notifications: on only when both are allowed; else her card stays off
            if (sightNeeds().length == 0) Sight.set(this, true);
            else Sight.prefs(this).edit().putBoolean("on", false).putString("why", "needs the camera and notifications allowed").commit();
        }
        if (code == 1) askNotifications(); // the mic answered (her setup's first question): then her notifications, before any service of hers
        if (code == Scan.ASK) Log.i("fsttm", "scan: the local network " + (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED ? "allowed" : "refused")); // its plugin looks again
    }

    // Sight's line in her page's text box (sight_show), twice a second while shown and she is in front: the activity and
    // who is here, one line (the user, 2026-12-19: the two lines over her page "covering the buttons and I cannot press
    // them ... There is a place ... on the input line, and you put these numbers there. I need only the activity and the
    // state"). Her card shows it after its words (nina-kiosk "nina-sight"); "" takes it away.
    final Runnable sightTick = new Runnable() { public void run() { readout(); }};
    boolean sightSent;
    void readout() {
        final WebView w = web;
        if (w == null) return;
        w.removeCallbacks(sightTick);
        if (!Sight.shown(this)) { if (sightSent) { sightLine(w, ""); sightSent = false; } return; }
        sightLine(w, sightLine(Sight.status(this)));
        sightSent = true;
        w.postDelayed(sightTick, 500);
    }

    /** Sight's status (Sight.status) as her text box shows it: "sight 42% PRESENT", "sight off". */
    static String sightLine(String status) {
        try {
            JSONObject s = new JSONObject(status);
            if (!s.optBoolean("on")) return "sight off";
            String phase = s.optString("phase");
            if (phase.startsWith("the camera") || phase.startsWith("no front camera")) return "sight: " + phase; // not watching: why
            String who = s.optBoolean("in_reach") ? "IN REACH" : s.optBoolean("near") ? "NEAR" : s.optBoolean("present") ? "PRESENT" : "nobody";
            if (s.optBoolean("dark")) who += " DARK";
            return String.format(java.util.Locale.ROOT, "sight %.0f%% %s", s.optDouble("moving") * 100, who);
        } catch (Exception e) { return "sight ?"; }
    }

    static void sightLine(WebView w, String line) {
        w.evaluateJavascript("window.dispatchEvent(new CustomEvent('nina-sight',{detail:" + JSONObject.quote(line) + "}))", null);
    }

    /** The outcome of a pairing by the camera, or of the Bluetooth question: her card's event "nina-near" (why: "" done). */
    void nearDone(final String why) {
        runOnUiThread(new Runnable() { public void run() {
            if (web != null) web.evaluateJavascript("window.dispatchEvent(new CustomEvent('nina-near',{detail:" + JSONObject.quote(why) + "}))", null);
        }});
    }

    /** Her services' notifications shown on Android 13+ (the controller, 2026-12-16: on the Pixel none was asked, and
     *  none shown): asked once per start, before the first of her services starts (after the mic's question, with her
     *  setup's guide, before a channel keeps her online, before running behind other apps). Any thread. */
    static boolean notificationsAsked;
    void askNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33 || notificationsAsked) return;
        if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED) return;
        notificationsAsked = true;
        runOnUiThread(new Runnable() { public void run() {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        }});
    }

    /** sightNeeds: what Sight still needs allowed: the camera, and (Android 13+) her notifications. */
    String[] sightNeeds() {
        java.util.List<String> n = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) n.add(Manifest.permission.CAMERA);
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            n.add("android.permission.POST_NOTIFICATIONS");
        return n.toArray(new String[0]);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        if (QRScan.onResult(request, result, data)) return; // the open build's scanner app
        if (!play.onActivityResult(request, result, data)) super.onActivityResult(request, result, data);
    }

    // Memory runs low (Android's word to the app in front and behind; the Fire 7, 2026-12-15: none of it was heard, and
    // she was closed): what Go does not use goes back, and her pages close the video nobody sees or hears (the event
    // "nina-low-memory", its detail "critical" when Android is about to close apps; each same-origin frame is told).
    // UI_HIDDEN is only "out of sight", no shortage.
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level < TRIM_MEMORY_RUNNING_LOW || level == TRIM_MEMORY_UI_HIDDEN) return;
        lowMemory(level);
    }

    @Override public void onLowMemory() { super.onLowMemory(); lowMemory(TRIM_MEMORY_COMPLETE); }

    void lowMemory(final int level) {
        boolean critical = level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE;
        Log.w(TAG, "memory runs low: level " + level + (critical ? " (critical)" : ""));
        if (web != null) web.evaluateJavascript("(function f(w){try{w.dispatchEvent(new w.CustomEvent('nina-low-memory',{detail:'"
                + (critical ? "critical" : "low") + "'}))}catch(e){return}for(var i=0;i<w.frames.length;i++)f(w.frames[i])})(window)", null);
        new Thread(new Runnable() { public void run() { live.fsttm.nina.Nina.lowMemory(level); }}, "low-memory").start();
    }

    @Override protected void onPause() {
        super.onPause();
        // the screen went off with her in front: no other app came in front of her, she still hears as in front
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        dark = front && pm != null && !pm.isInteractive();
        front = false;
        if (!dark) KeepService.inFront(this, false); // another app's turn: she does not come back over it (KeepService)
        startMic(); // off when another app is in front, unless listening in the background is asked for (plain then)
    }

    // The mic has two modes. In front (and awake behind, with no headset): the call's (VOICE_COMMUNICATION, the device in a
    // call's mode with its speaker, so its echo canceller works on her voice). Plain (VOICE_RECOGNITION, nothing changed on
    // the device): waiting for her name behind another app, whose sound must stay as it is (the maintainer, 2026-12-07:
    // talking to her while listening to a book), and with a headset, where there is no echo to cancel.
    static volatile MainActivity self; // for BackgroundService: her being awake, her wake word

    /** keepOn: her screen kept on while Sight sees someone (the user, 2026-12-30, the Tab M10: "the screensaver tries to
     *  dim the screen even if I wave a hand in front of the camera": Sight's ping (a wake lock with ON_AFTER_RELEASE) is
     *  no touch on Android 10, it keeps the screen as it is, so it dimmed at the timeout and lit for a second at each ping).
     *  Her window's flag, only while someone is here; gone, the device's timeout runs from Sight's last ping. */
    static void keepOn(final boolean on) {
        seen = on;
        final MainActivity a = self;
        if (a == null) return;
        a.runOnUiThread(new Runnable() { public void run() {
            a.holdScreen();
            Log.i(TAG, "sight: her screen " + (on ? "kept on: someone is here" : a.herAwake ? "kept on while she is awake (nobody seen)" : "to the device's timeout: nobody seen"));
        }});
    }
    static volatile boolean seen; // Sight sees someone

    /** holdScreen: her window's flag while someone is seen or she is awake in a talk (2027-01-01, the Tab M10: the
     *  screen dimmed in the middle of a talk, the person sitting still no longer seen by the camera). UI thread. */
    void holdScreen() {
        if (seen || herAwake) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    volatile Object micToken;          // the running mic thread's; another, or none: that thread ends
    volatile boolean plainMic, herAwake;
    boolean focused;
    final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() { public void onAudioFocusChange(int f) {
        // another app took the sound for good (a book started while she held it): hers no longer, asked for again at
        // the next hush (the Pixel, 2026-12-07: she believed she still held it, and the book played over her)
        if (f == AudioManager.AUDIOFOCUS_LOSS && focused) { focused = false; Log.i(TAG, "sound: another app took it"); }
    } };

    // ---- Another app's sound (a book, a podcast, music) is one of her sound sources (the user, 2026-12-07: "add book
    // to sound sources, then nina has behavior to go to sleep and not listening to book"): told to her as a screen's
    // video is (stage_audio: program audio: every turn needs her name, she sleeps after each reply), paused by the
    // audio focus while she and the person talk (hush) and given back when she sleeps (continue).
    static final String OTHER = "phone-player";
    boolean otherOn;      // another app plays, or is paused by her hush
    long ownSoundAt;      // when her own narration (say) last played: music to the device, not another app's
    boolean keysMedia;    // the volume buttons set the media's volume (media plays)
    long otherTold;       // when she was last told (again every 30 s while it plays: a screen's report goes stale)
    boolean playAfter;    // the book is to play on once she gives the sound back
    final android.os.Handler otherTick = new android.os.Handler(android.os.Looper.getMainLooper());
    final Runnable otherPoll = new Runnable() { public void run() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            long now = System.currentTimeMillis();
            // her own sound is not another app's: her radio, and the device's voice narrating her setup (say), which
            // plays as music too, and is still heard as music for a moment after it ends (the maintainer, 2026-12-10:
            // her own sound at her start, told as a program, sent her to sleep)
            if (tts != null && ttsReady && tts.isSpeaking()) ownSoundAt = now;
            boolean own = radio != null && radioStarted && hushedUrl == null || now - ownSoundAt < 3000;
            boolean music = am.isMusicActive();
            // the volume buttons: the media's while media plays (her stage's video, her radio, a book), else Android's
            // own choice (her voice's call volume, as her voice's track is always open): the user, 2026-12-21, the
            // Fire: the embedded YouTube's own slider at the top or the middle, the same very low sound, "system
            // volume 100%": the buttons had moved the call volume to its top, the media's stayed at 5 of 15
            if (music != keysMedia) {
                keysMedia = music;
                setVolumeControlStream(music ? AudioManager.STREAM_MUSIC : AudioManager.USE_DEFAULT_STREAM_TYPE);
                Log.i(TAG, "sound: the volume buttons " + (music ? "the media's" : "Android's own"));
            }
            boolean on = focused || (music && !own);
            if (on != otherOn || (on && now - otherTold > 30000)) {
                if (on != otherOn) Log.i(TAG, "sound: another app " + (on ? "plays" : "is quiet"));
                boolean changed = on != otherOn;
                otherOn = on; otherTold = now;
                if (changed) startMic();
                tellPanel("stage_audio", OTHER + (on ? " on" : " off"));
            }
        } catch (Exception e) { Log.w(TAG, "sound: " + e); }
        otherTick.postDelayed(this, 2000);
    }};

    /** tellPanel: an action for her (her panel's /api/do), off the UI thread; a failure is only logged. */
    static void tellPanel(final String action, final String arg) {
        final String panel = dndPanel;
        if (panel == null) return;
        new Thread(new Runnable() { public void run() {
            try {
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(panel + "/api/do").openConnection();
                h.setRequestMethod("POST");
                h.setRequestProperty("Content-Type", "application/json");
                h.setConnectTimeout(3000); h.setReadTimeout(5000);
                h.setDoOutput(true);
                h.getOutputStream().write(new JSONObject().put("action", action).put("arg", arg).toString().getBytes("UTF-8"));
                int code = h.getResponseCode();
                if (code != 200) Log.w(TAG, action + " " + arg + ": " + code);
                h.disconnect();
            } catch (Exception e) { Log.w(TAG, action + " " + arg + ": " + e); }
        }}).start();
    }

    // The audiobook player she can drive (Smart AudioBook Player: its service takes these actions).
    static final String BOOK = "ak.alizandro.smartaudiobookplayer";
    static String bookAction(String what) {
        switch (what) {
            case "play": return "ActionPlay";
            case "pause": return "ActionPause";
            case "back": return "ActionRewindSmall";
            case "forward": return "ActionFwdSmall";
            case "next": return "ActionNextFile";
            case "previous": return "ActionPrevFile";
        }
        return null;
    }

    /** player: the audiobook player does what (play, pause, back, forward, next, previous). Play while she holds the
     *  sound (it is paused for the talk) waits until she gives it back: she sleeps after her reply, and it plays on. */
    String player(final String what) {
        final String act = bookAction(what);
        if (act == null) return err("the player: play, pause, back, forward, next or previous");
        try { getPackageManager().getPackageInfo(BOOK, 0); }
        catch (Exception e) { return err("Smart AudioBook Player is not on this device"); }
        if ("play".equals(what) && focused) { playAfter = true; return ok("it plays on when you are asleep: say only a word"); }
        if ("pause".equals(what)) {
            playAfter = false;
            // paused for the talk by her transient hold of the sound, the book would play on when she gives it back:
            // she takes the sound for good first, so that it stays paused (the Pixel, 2026-12-07)
            if (focused) try {
                ((AudioManager) getSystemService(AUDIO_SERVICE)).requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            } catch (Exception e) { Log.w(TAG, "audio focus", e); }
        }
        return bookDo(act);
    }

    String bookDo(String act) {
        Intent i = new Intent(BOOK + "." + act).setPackage(BOOK);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        } catch (Exception first) {
            try { startService(i); }
            catch (Exception e) { Log.w(TAG, "book " + act + ": " + e); return err("the audiobook player did not take it: " + e.getClass().getSimpleName()); }
        }
        Log.i(TAG, "book: " + act);
        return ok(act);
    }

    boolean headset() {
        if (android.os.Build.VERSION.SDK_INT < 23) return false;
        try {
            for (android.media.AudioDeviceInfo d : ((AudioManager) getSystemService(AUDIO_SERVICE)).getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = d.getType();
                if (t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET || t == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || t == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == android.media.AudioDeviceInfo.TYPE_USB_HEADSET) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    /** startMic: the mic as it should be now: in front, or her screen in front when the screen went off (dark), on, as
     *  in front; behind another app, on only when listening in the background is asked for and her wake word is in use
     *  (Near.listening), plain until she is awake; else off. */
    void startMic() {
        boolean hers = front || dark;
        // her mic on, her screen hers: the service that keeps it heard with the screen off (Near.heard: arm64, Android 9+)
        Near.heard(this, micOn && hers && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED);
        if (!micOn || (!hers && !Near.listening(this))) { stopMic(); return; }
        // in front: asleep, the plain mic, as behind; awake, the call's (its echo canceller for her voice). nina-controller,
        // 2026-12-18, the Pixel: in front with the call's mic bare names scored 0.000, behind and locked with the plain
        // one 8 of 8 at 0.99. prefs.mic_front "call": the call's always. She goes back to plain only once asleep, after
        // her speech (herAwake: her panel's status)
        boolean plain = hers ? plainFront && Near.wakeHeard() && !herAwake : !herAwake || headset(); // in front without her wake word: the call's
        readMicFront();
        // behind, asleep, while another app plays (a book): the echo-cancelling source without the call's mode, so that
        // her name is heard over the phone's own speaker and the book sounds as it did
        boolean cancel = plain && otherOn && !headset();
        if (listening && plainMic == plain && cancelMic == cancel) return;
        stopMic();
        cancelMic = cancel;
        runMic(plain);
    }

    volatile boolean plainFront = true; // the plain mic in front while asleep: prefs.mic_front not "call", as her Go side said it last
    /** readMicFront: prefs.mic_front from her Go side, off the main thread (its first use loads her library); a change
     *  makes the mic again. */
    void readMicFront() {
        GO.execute(new Runnable() { public void run() {
            boolean now;
            try { now = !"call".equals(Mobile.micFront()); } catch (Throwable older) { return; } // a library without it
            if (now == plainFront) return;
            plainFront = now;
            Log.i(TAG, "mic: in front while asleep, " + (now ? "plain" : "the call's (prefs.mic_front call)"));
            runOnUiThread(new Runnable() { public void run() { startMic(); }});
        }});
    }

    void stopMic() {
        Thread t = mic;
        micToken = null;
        if (listening) { listening = false; goListen(false); }
        if (t != null && t != Thread.currentThread()) { try { t.join(400); } catch (InterruptedException ignored) { } }
        mic = null;
    }

    /** awake: she woke or went back to sleep (BackgroundService, from her panel's status). Behind another app, awake: its
     *  sound gives way for the while (a book pauses) and the mic is the call's; asleep: the sound is the other app's again. */
    static void awake(final boolean now) {
        final MainActivity a = self;
        if (a == null) return;
        a.runOnUiThread(new Runnable() { public void run() {
            a.herAwake = now;
            a.holdScreen(); // her screen on through a talk
            if (!now) a.giveWay(false); // asleep: the other app's sound is its own again (hush took it)
            a.startMic();
        }});
    }

    /** stopOther: the person stopped "the radio" while the sound is another app's: the audiobook player pauses. */
    static void stopOther() {
        final MainActivity a = self;
        if (a != null) a.runOnUiThread(new Runnable() { public void run() { if (a.otherOn) Log.i(TAG, "sound: stopped by the person: " + a.player("pause")); }});
    }

    /** backgroundChanged: listening in the background was switched, or her wake word: the mic as it should be now. */
    static void backgroundChanged() {
        final MainActivity a = self;
        if (a != null) a.runOnUiThread(new Runnable() { public void run() { a.startMic(); }});
    }

    void giveWay(boolean on) {
        if (on == focused) return;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (on) am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            else am.abandonAudioFocus(focus);
            focused = on;
            Log.i(TAG, "sound: the other app's " + (on ? "gives way" : "is its own again"));
            if (!on && playAfter) { // the book she was asked to play on: now, unless the focus coming back started it
                playAfter = false;
                otherTick.postDelayed(new Runnable() { public void run() {
                    if (!((AudioManager) getSystemService(AUDIO_SERVICE)).isMusicActive()) bookDo("ActionPlay");
                }}, 700);
            }
        } catch (Exception e) { Log.w(TAG, "audio focus", e); }
    }

    // goListen: her Go side told the mic is on or off, in order, off her main thread (its first use loads her library:
    // onResume's mic came before her start screen's first frame)
    static final java.util.concurrent.ExecutorService GO = java.util.concurrent.Executors.newSingleThreadExecutor();
    static void goListen(final boolean on) { GO.execute(new Runnable() { public void run() { Mobile.listen(on); }}); }

    boolean cancelMic; // the plain mic with the echo canceller (another app's sound)
    void runMic(final boolean plain) {
        final boolean cancel = cancelMic;
        final Object token = new Object();
        micToken = token;
        plainMic = plain;
        listening = true;
        goListen(true);
        mic = new Thread(new Runnable() { public void run() {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            // VOICE_COMMUNICATION: the platform's echo cancelling and noise suppression
            AudioRecord ar = new AudioRecord(plain && !cancel ? MediaRecorder.AudioSource.VOICE_RECOGNITION : MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
            if (!plain) callMode(true);
            // the echo canceller and noise suppressor on this recording, where the device has them (the source asks for
            // them; some devices only apply them when attached)
            android.media.audiofx.AcousticEchoCanceler aec = null;
            android.media.audiofx.NoiseSuppressor ns = null;
            try {
                if ((!plain || cancel) && android.media.audiofx.AcousticEchoCanceler.isAvailable()) {
                    aec = android.media.audiofx.AcousticEchoCanceler.create(ar.getAudioSessionId());
                    if (aec != null) aec.setEnabled(true);
                }
                // no noise suppressor on the plain mic: it is her wake word's, and a suppressor eats a word's first sound
                // after a silence (the Pixel, 2026-12-07: a bare "Nina" missed where "Hey Nina" woke her)
                if (!plain && android.media.audiofx.NoiseSuppressor.isAvailable()) {
                    ns = android.media.audiofx.NoiseSuppressor.create(ar.getAudioSessionId());
                    if (ns != null) ns.setEnabled(true);
                }
            } catch (Exception e) { Log.w(TAG, "echo canceller", e); }
            Log.i(TAG, "mic: " + (plain ? cancel ? "plain, over another app's sound" : "plain" : "the call's") + (herAwake ? ", awake" : ", asleep") + ", echo canceller " + (aec != null && aec.getEnabled() ? "on" : "none") + ", noise suppressor " + (ns != null && ns.getEnabled() ? "on" : "none"));
            byte[] buf = new byte[RATE / 50 * 2]; // 20 ms
            try {
                ar.startRecording();
                boolean rested = false;
                int k = 0;
                while (micToken == token) {
                    int n = ar.read(buf, 0, buf.length);
                    if ((k++ & 63) == 0) { // about every 1.3 s: her wake word rests while Sight sees nobody (Rest)
                        boolean r = Sight.rests(herAwake);
                        if (r != rested) Log.i(TAG, r ? "mic: nobody seen for " + Rest.IDLE / 60000 + " min: her wake word rests" : "mic: someone seen: she listens again");
                        rested = r;
                    }
                    if (n > 0 && !rested) Mobile.mic(n == buf.length ? buf : java.util.Arrays.copyOf(buf, n));
                    else if (n < 0) { Log.w(TAG, "mic: read " + n); break; } // Android took the mic away (behind, no service)
                }
                ar.stop();
            } catch (Exception e) { Log.w(TAG, "mic", e); }
            if (aec != null) aec.release();
            if (ns != null) ns.release();
            ar.release();
            if (!plain) callMode(false);
        }}, "mic");
        mic.start();
    }

    /** callMode: while the mic is on, the device in a call's mode with its speaker, so its echo canceller works on her voice. */
    // callMode: the device in a call's mode while her call's mic listens, its sound (her voice, the mic) on the headset
    // that is there, the speaker only with none (Route; nina-controller, 2026-12-17: the Pixel spoke on its speaker
    // with two Bluetooth headsets connected); followed as devices come and go (watchDevices). Android 12+: its
    // communication device chosen; before: the speakerphone only without a headset (a Bluetooth headset's call
    // sound is not started there).
    volatile boolean callOn;
    void callMode(boolean on) {
        callOn = on;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setMode(on ? AudioManager.MODE_IN_COMMUNICATION : AudioManager.MODE_NORMAL);
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                if (on) route(am); else am.clearCommunicationDevice();
            } else am.setSpeakerphoneOn(on && Route.speakerphone(headset()));
            watchDevices(am);
        } catch (Exception e) { Log.w(TAG, "call mode", e); }
    }

    @android.annotation.TargetApi(31)
    void route(AudioManager am) {
        java.util.List<android.media.AudioDeviceInfo> ds = am.getAvailableCommunicationDevices();
        int[] types = new int[ds.size()];
        for (int i = 0; i < types.length; i++) types[i] = ds.get(i).getType();
        int i = Route.pick(types);
        if (i < 0) { am.clearCommunicationDevice(); Log.i(TAG, "sound: her call, no device of hers to choose"); return; }
        android.media.AudioDeviceInfo d = ds.get(i);
        boolean ok = am.setCommunicationDevice(d);
        Log.i(TAG, "sound: her call on " + d.getProductName() + " (type " + d.getType() + ")" + (ok ? "" : ", refused"));
    }

    android.media.AudioDeviceCallback devices;
    void watchDevices(final AudioManager am) {
        if (devices != null || android.os.Build.VERSION.SDK_INT < 23) return;
        devices = new android.media.AudioDeviceCallback() {
            @Override public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] added) { changed(); }
            @Override public void onAudioDevicesRemoved(android.media.AudioDeviceInfo[] removed) { changed(); }
            void changed() { // a headset put on or taken off, mid-answer too: her call's sound follows, and her mic's mode
                try {
                    if (callOn) {
                        if (android.os.Build.VERSION.SDK_INT >= 31) route(am);
                        else am.setSpeakerphoneOn(Route.speakerphone(headset()));
                    }
                    if (micOn && web != null) startMic();
                } catch (Exception e) { Log.w(TAG, "sound: devices changed", e); }
            }
        };
        am.registerAudioDeviceCallback(devices, new android.os.Handler(getMainLooper()));
    }

    /** Speaker: Go's PCM (s16le mono, 16 kHz) to an AudioTrack. */
    @Override public void play(byte[] pcm) {
        AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(pcm.length, 4096), AudioTrack.MODE_STATIC);
        t.write(pcm, 0, pcm.length);
        t.play();
        try { Thread.sleep(pcm.length * 1000L / (RATE * 2) + 100); } catch (InterruptedException ignored) {}
        t.release();
    }

    /** Speaker: her voice as it streams (s16le mono, 24 kHz); Go paces it in real time. */
    @Override public void voice(byte[] pcm) {
        if (!voiceOn || voice == null) return; // switched off on her card, or this Activity is over
        try { voice.write(pcm, 0, pcm.length); } catch (IllegalStateException released) { /* the Activity ended meanwhile */ }
    }

    /** Speaker: she was interrupted: what the track holds is dropped. */
    @Override public void cut() {
        if (voice == null) return;
        try { voice.pause(); voice.flush(); voice.play(); } catch (IllegalStateException released) { /* the Activity ended meanwhile */ }
    }

    // ---- Device: the actions the persona may ask for (a fixed list: no other intent) ----

    MediaPlayer radio;
    String radioUrl; // what radio plays or loads, null when none
    int radioGen; // each play or stop: a stream that becomes ready after a newer one is dropped
    float radioVolume = 0.6f;

    @Override public String act(String kind, String args) {
        try {
            final JSONObject a = new JSONObject(args == null || args.isEmpty() ? "{}" : args);
            switch (kind) {
                case "radio.play": {
                    final String url = a.getString("url");
                    if (a.has("volume")) radioVolume = (float) a.getDouble("volume");
                    // the station opened, or not, before the answer (the Pixel, 2026-12-05: an Opus stream failed after 34 s,
                    // and her music rules had long said it played): a failure or a slow open is an error, and her music
                    // host tries the next station (playOne), marking this one
                    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) { // never wait on the UI thread
                        playRadio(url);
                        return "{\"status\":\"starting\",\"usage\":" + JSONObject.quote(radioUsage()) + "}";
                    }
                    final RadioWait w = new RadioWait();
                    runOnUiThread(new Runnable() { public void run() { w.gen = playRadio(url, w); }});
                    boolean done = w.latch.await(RADIO_OPEN_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (!done) {
                        runOnUiThread(new Runnable() { public void run() {
                            if (radioWait == w) { radioWait = null; stopRadio("too slow to open (" + RADIO_OPEN_MS + " ms)"); }
                        }});
                        return err("the station did not open within " + (RADIO_OPEN_MS / 1000) + " s");
                    }
                    if (w.error != null) return err(w.error);
                    return "{\"status\":\"playing\",\"usage\":" + JSONObject.quote(radioUsage()) + "}";
                }
                case "radio.stop":
                    runOnUiThread(new Runnable() { public void run() { stopRadio("radio.stop (her tool)"); }});
                    return ok("stopped");
                case "radio.volume":
                    radioVolume = (float) Math.max(0, Math.min(1, a.getDouble("volume")));
                    runOnUiThread(new Runnable() { public void run() { radioLevel(); }});
                    return ok("volume");
                case "intent.build": // the Android plugin's tool (nina/android.go, its table): an allow-listed action only
                    return buildIntent(a);
                case "player": { // the audiobook player beside her (the Android plugin's book_* intents)
                    final String what = a.optString("do");
                    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return player(what);
                    final String[] out = new String[1];
                    final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
                    runOnUiThread(new Runnable() { public void run() { out[0] = player(what); l.countDown(); }});
                    return l.await(3, java.util.concurrent.TimeUnit.SECONDS) ? out[0] : err("the app is busy");
                }
                case "app.open": // an app by its label
                    return openApp(a.optString("name"));
                case "alarm.set": {
                    Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                            .putExtra(AlarmClock.EXTRA_HOUR, a.getInt("hour"))
                            .putExtra(AlarmClock.EXTRA_MINUTES, a.getInt("minute"))
                            .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", Waking.who(prefs.getString(Waking.KEY, null))) /* who set it: the persona here (Waking) */)
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                    return launch(i, "alarm set");
                }
                case "timer.set": {
                    Intent i = new Intent(AlarmClock.ACTION_SET_TIMER)
                            .putExtra(AlarmClock.EXTRA_LENGTH, a.getInt("seconds"))
                            .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", Waking.who(prefs.getString(Waking.KEY, null))) /* who set it: the persona here (Waking) */)
                            .putExtra(AlarmClock.EXTRA_SKIP_UI, true);
                    return launch(i, "timer set");
                }
                case "google.available": // Google's sign-in on the device (PlayAuth): there, an access token, a stale one forgotten
                case "google.authorize":
                case "google.clear":
                    return play.act(kind, a);
                case "alarms.show":
                    return launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS), "shown");
                case "app.busy": // her setup works out of the app's sight: kept running (SetupService), or no longer
                    if (a.optBoolean("on")) askNotifications();
                    SetupService.busy(this, a.optBoolean("on"), a.optString("why"));
                    return ok(a.optBoolean("on") ? "kept running" : "released");
                case "app.online": // one of her messaging channels linked: kept online (OnlineService), or no longer
                    if (a.optBoolean("on")) askNotifications();
                    OnlineService.online(this, a.optBoolean("on"), a.optString("why"));
                    return ok(a.optBoolean("on") ? "online" : "offline");
                case "app.scan": // a plugin's look for the local network's services (nina-live host "scan TYPE"): Scan
                    return Scan.look(this, a.optString("type"), a.optInt("seconds", 6));
                case "camera.state": // a camera plugin's look at the motion watch (nina-live mobile/camera.go)
                    return Sight.plugState();
                case "camera.shot": // a camera plugin's still, into its own data folder (the path Nina gave)
                    return Sight.shot(a.optString("path"));
                case "app.restart": { // her setup wrote what she reads at her start: the app starts again (Restarter, from the front)
                    final Intent i = new Intent(getApplicationContext(), Restarter.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra("pid", android.os.Process.myPid());
                    Log.i("fsttm", "restarting: through the restarter");
                    runOnUiThread(new Runnable() { public void run() { startActivity(i); } });
                    return "{\"status\":\"done\"}";
                }
                default:
                    return err("no such action: " + kind);
            }
        } catch (Exception e) {
            return err(e.toString());
        }
    }

    // buildIntent: one Android intent from the plugin's table (its data, upgradable from the marketplace), checked here
    // against this app's action set (actions level 1): only actions that open something for the person to finish
    // (view, dial, compose, share, search, play from search, the Clock's alarm and timer, settings screens), only the
    // address schemes each may take, extras only strings and numbers. Never a call, never a send.
    static final java.util.Map<String, String[]> SCHEMES = new java.util.HashMap<String, String[]>();
    static {
        SCHEMES.put(Intent.ACTION_VIEW, new String[]{"http", "https", "geo", "google.navigation"});
        SCHEMES.put(Intent.ACTION_DIAL, new String[]{"tel"});
        SCHEMES.put(Intent.ACTION_SENDTO, new String[]{"smsto", "sms", "mailto"});
        for (String a : new String[]{Intent.ACTION_SEND, Intent.ACTION_WEB_SEARCH, android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH,
                AlarmClock.ACTION_SET_ALARM, AlarmClock.ACTION_SET_TIMER, AlarmClock.ACTION_SHOW_ALARMS, Intent.ACTION_POWER_USAGE_SUMMARY})
            SCHEMES.put(a, new String[0]); // no address
    }

    String buildIntent(JSONObject a) throws Exception {
        String action = a.optString("action"), uri = a.optString("uri", ""), what = a.optString("said", action);
        String[] schemes = SCHEMES.get(action);
        if (schemes == null && action.matches("android\\.settings\\.[A-Z_]+")) schemes = new String[0]; // a settings screen
        if (schemes == null) return err("not an action this app opens: " + action);
        Intent i = new Intent(action);
        if (!uri.isEmpty()) {
            android.net.Uri u = android.net.Uri.parse(uri);
            String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
            if (!java.util.Arrays.asList(schemes).contains(sc)) return err("not an address " + action + " takes: " + sc);
            i.setData(u);
        }
        if (a.has("type")) i.setType(a.getString("type"));
        JSONObject ex = a.optJSONObject("extras");
        if (ex != null) {
            java.util.Iterator<String> ks = ex.keys();
            while (ks.hasNext()) {
                String k = ks.next(); Object v = ex.get(k);
                if (k.length() > 100) return err("an extra's name too long");
                if (v instanceof Integer || v instanceof Long) i.putExtra(k, ((Number) v).intValue());
                else if (v instanceof String) i.putExtra(k, (String) v);
                else return err("an extra that is not text or a number: " + k);
            }
        }
        if (a.has("chooser")) i = Intent.createChooser(i, a.getString("chooser"));
        return opened(i, what);
    }

    // openApp: the launcher's app whose label holds the name
    String openApp(String name) {
        String want = name.trim().toLowerCase(java.util.Locale.ROOT);
        if (want.isEmpty()) return err("which app?");
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        android.content.pm.PackageManager pm = getPackageManager();
        for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(main, 0)) {
            String label = String.valueOf(r.loadLabel(pm));
            if (label.toLowerCase(java.util.Locale.ROOT).contains(want)) {
                Intent l = pm.getLaunchIntentForPackage(r.activityInfo.packageName);
                if (l != null) return opened(l, label);
            }
        }
        return err("no app named " + name + " on this device");
    }

    // opened: the intent started (no app handles it: said so); the result names what opened
    String opened(final Intent i, final String what) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final String[] failed = {null};
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        runOnUiThread(new Runnable() { public void run() {
            try { startActivity(i); } catch (Exception e) { failed[0] = e.toString(); } // no app handles it: said, not a crash
            done.countDown();
        }});
        try { done.await(3, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { /* the answer as it stands */ }
        if (failed[0] != null) {
            Log.w(TAG, "intent " + what + ": " + failed[0]);
            return err("no app on this device opens " + what);
        }
        return "{\"status\":\"done\",\"opened\":" + JSONObject.quote(what) + "}";
    }

    String launch(Intent i, String what) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (i.resolveActivity(getPackageManager()) == null) return err("no app on this device does that");
        startActivity(i);
        return ok(what);
    }

    /** RadioWait: radio.play waiting for its station to open (prepared) or fail. */
    static final class RadioWait {
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        volatile String error;
        volatile int gen;
    }
    RadioWait radioWait; // UI thread: the play waiting for this station's outcome; its failures go to it, not radioGone
    static final long RADIO_OPEN_MS = 10000;

    void playRadio(String url) { playRadio(url, null); }

    int playRadio(String url, final RadioWait wait) {
        stopRadio("a new station");
        final int gen = ++radioGen;
        radioWait = wait;
        radio = new MediaPlayer();
        radioUrl = url;
        try {
            radio.setAudioAttributes(new android.media.AudioAttributes.Builder() // music (not the deprecated stream type)
                    .setUsage(usageOf(radioUsage()))
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
            radio.setDataSource(url);
            radio.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    if (gen != radioGen || mp != radio) { try { mp.release(); } catch (Exception ignored) {} return; } // stopped while buffering
                    radioStarted = true; radioLevel();
                    if (radioWait != null) { radioWait.latch.countDown(); radioWait = null; } // opened
                    if (hushPending && hushedGen == gen) { Log.i(TAG, "radio ready, held: hushed"); return; } // she listens: it starts at continue
                    mp.start(); Log.i(TAG, "radio playing (" + radioUsage() + ")"); }});
            radio.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) { Log.w(TAG, "radio error " + what + "/" + extra);
                    if (gen != radioGen || mp != radio) return true; // an older station's: released already
                    RadioWait w = radioWait; radioWait = null;
                    stopRadio("player error " + what + "/" + extra);
                    if (w != null) { w.error = "the station would not open (player error " + what + "/" + extra + ")"; w.latch.countDown(); }
                    else radioGone(url, "failed");
                    return true; }});
            radio.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { // a live stream has no end: the server closed it
                public void onCompletion(MediaPlayer mp) {
                    if (gen != radioGen || mp != radio) return;
                    stopRadio("the stream ended"); radioGone(url, "failed"); }});
            radio.prepareAsync();
        } catch (Exception e) {
            Log.w(TAG, "radio", e);
            RadioWait w = radioWait; radioWait = null;
            stopRadio("could not open " + e);
            if (w != null) { w.error = "could not open: " + e; w.latch.countDown(); }
            else radioGone(url, "failed");
        }
        return gen;
    }

    boolean radioStarted; // prepared and started: stop() is legal only then (a stop while it loads: error -38 on the Pixel)

    void stopRadio(String why) {
        radioGen++;
        if (radioWait != null) { radioWait.error = "stopped before it opened: " + why; radioWait.latch.countDown(); radioWait = null; }
        if (radio != null) {
            Log.i(TAG, "radio stop: " + why + (radioStarted ? "" : " (while loading)"));
            if (radioStarted) try { radio.stop(); } catch (Exception ignored) {}
            try { radio.release(); } catch (Exception ignored) {}
            radio = null;
        }
        radioUrl = null;
        radioStarted = false;
    }

    /** The radio stopped and she did not ask (its stop button, a failure): without this she believes it still plays. */
    void radioGone(String url, String why) {
        if (url != null) Mobile.stopped("radio", url, why);
    }

    // ---- Hush and continue (fsttm-live dialogue.Husher; the maintainer, 2026-12-05, build 61: "when her name is
    // detected, ALL sound output from any source STOPS"; it continues when she sleeps, only if needed) ----

    String hushedUrl;   // the station paused at hush ("" none), resumed at continue only if it is still the one held
    int hushedGen;      // radioGen at hush: a stop or a new station since (the person's "stop the radio") changes it
    long hushedAt;
    boolean hushPending; // hushed while the station loads: it does not start when ready
    static final long RESUME_FRESH_MS = 20000; // paused longer than this, a live stream is opened again, not resumed

    /** Speaker: her name heard, or the person speaking to her: the radio pauses (not stops), remembered. */
    @Override public void hush() {
        runOnUiThread(new Runnable() { public void run() {
            if (otherOn && !focused) giveWay(true); // another app's sound (a book) pauses for the talk
            if (hushedUrl != null || radio == null || radioUrl == null) return; // hushed already, or nothing plays
            hushedUrl = radioUrl; hushedGen = radioGen; hushedAt = System.currentTimeMillis();
            if (!radioStarted) { hushPending = true; Log.i(TAG, "radio hushed while loading"); return; }
            try { radio.pause(); Log.i(TAG, "radio hushed (paused)"); }
            catch (Exception e) { Log.w(TAG, "radio hush: " + e); hushedUrl = null; }
        }});
    }

    /** Speaker: she sleeps again: the radio paused at hush plays on, if nothing stopped or changed it since. */
    @Override public void continue_() {
        runOnUiThread(new Runnable() { public void run() {
            giveWay(false); // the other app's sound plays on
            String url = hushedUrl;
            hushedUrl = null;
            boolean pending = hushPending;
            hushPending = false;
            if (url == null) return;
            if (radio == null || radioGen != hushedGen || !url.equals(radioUrl)) { Log.i(TAG, "radio continue: stopped or changed since, left"); return; }
            if (!radioStarted) { Log.i(TAG, "radio continue: still loading, it starts when ready"); return; }
            long paused = System.currentTimeMillis() - hushedAt;
            if (paused > RESUME_FRESH_MS) { // a live stream paused long may have lost its connection: the same station again
                Log.i(TAG, "radio continue: paused " + paused + " ms, the station opened again");
                playRadio(url);
                return;
            }
            try { radio.start(); Log.i(TAG, "radio continue: resumed after " + paused + " ms" + (pending ? " (held while loading)" : "")); }
            catch (Exception e) { Log.w(TAG, "radio continue: " + e + ", the station opened again"); playRadio(url); }
        }});
    }

    /** radioLevel: the radio at its own volume. UI thread. */
    void radioLevel() {
        final MediaPlayer r = radio;
        if (r == null || !radioStarted) return;
        try { r.setVolume(radioVolume, radioVolume); } catch (Exception ignored) {}
    }

    // The radio's leak into her mic (the maintainer, 2026-12-05): its audio usage is a trial until the numbers decide
    // (Go's mic_level events: the mic's level, the radio on or off, by usage). Set by the launch's extras, e.g.
    //   adb shell am start -n live.nina.pocket/live.fsttm.app.MainActivity --es radio_usage voice_communication
    // radio_usage: media (default), voice_communication or assistant.
    // The next station played takes it.
    String radioUsage() {
        String u = prefs.getString("radio_usage", "media");
        return "voice_communication".equals(u) || "assistant".equals(u) ? u : "media";
    }

    static int usageOf(String u) {
        if ("voice_communication".equals(u)) return android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION;
        if ("assistant".equals(u)) return android.media.AudioAttributes.USAGE_ASSISTANT;
        return android.media.AudioAttributes.USAGE_MEDIA;
    }

    @Override protected void onNewIntent(Intent i) { // singleTask: a launch while she runs (the trial's extras)
        super.onNewIntent(i);
        setIntent(i);
        radioTrial(i);
    }

    void radioTrial(Intent i) {
        if (i == null) return;
        SharedPreferences.Editor ed = prefs.edit();
        boolean any = false;
        for (String k : new String[]{"radio_usage"}) {
            if (i.hasExtra(k)) { ed.putString(k, String.valueOf(i.getStringExtra(k))); any = true; Log.i(TAG, k + ": " + i.getStringExtra(k)); }
        }
        if (any) ed.commit();
    }

    /** reportAddress: the address reports go to, as this build carries it (assets/report-address.txt), else "". */
    String reportAddress() {
        try (java.io.InputStream in = getAssets().open("report-address.txt")) {
            byte[] b = new byte[256]; int n = in.read(b);
            String a = n > 0 ? new String(b, 0, n, "UTF-8").trim() : "";
            return a.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") ? a : "";
        } catch (Exception none) { return ""; }
    }

    static String ok(String status) { return "{\"status\":\"" + status + "\"}"; }
    static String err(String msg) { return JSONObject.quote(msg).isEmpty() ? "{}" : "{\"status\":\"error\",\"error\":" + JSONObject.quote(msg) + "}"; }

    void startTTS() {
        tts = new android.speech.tts.TextToSpeech(getApplicationContext(), new android.speech.tts.TextToSpeech.OnInitListener() {
            public void onInit(int status) {
                if (status != android.speech.tts.TextToSpeech.SUCCESS) { Log.w("fsttm", "tts: not available (" + status + ")"); return; }
                int r = tts.setLanguage(java.util.Locale.US);
                ttsReady = r != android.speech.tts.TextToSpeech.LANG_MISSING_DATA && r != android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED;
                Log.i("fsttm", "tts: " + (ttsReady ? "ready" : "no English voice"));
                final String first = ttsFirst; ttsFirst = null;
                if (ttsReady && first != null) runOnUiThread(new Runnable() { public void run() {
                    if (tts != null) tts.speak(first, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "nina-setup");
                }});
            }
        });
    }

    @SuppressWarnings("deprecation") android.app.KeyguardManager.KeyguardLock keyguard; // a tablet's swipe lock screen lifted (Keyguard)

    /** liftKeyguard: a tablet's swipe lock screen switched off once it is gone, never while it shows. Switched off while it
     *  showed (her start after a reboot), Android 7 keeps the device "locked" behind it (KeyguardServiceDelegate:
     *  showing=false, inputRestricted=true), and a locked device takes the lock screen's orientation (upright, no
     *  sensor) for every app: her rotate button asked for landscape and nothing turned (the user, 2026-12-21, the Fire,
     *  after the reboot). Her window dismisses the swipe lock screen (FLAG_DISMISS_KEYGUARD); tried again each second
     *  until it is gone (tries). */
    @SuppressWarnings("deprecation")
    void liftKeyguard(final int tries) {
        if (keyguard != null || web == null) return;
        android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (km == null || !Keyguard.mayLift(km.isKeyguardSecure(), getResources().getConfiguration().smallestScreenWidthDp)) return;
        if (km.isKeyguardLocked()) {
            if (tries > 0) new android.os.Handler(getMainLooper()).postDelayed(new Runnable() { public void run() { liftKeyguard(tries - 1); }}, 1000);
            else Log.i(TAG, "keyguard: still shown; lifted when she is shown again");
            return;
        }
        keyguard = km.newKeyguardLock("nina");
        keyguard.disableKeyguard();
        Log.i(TAG, "keyguard: a tablet's swipe lock screen not shown while she runs");
    }

    /** The volume buttons while media plays (keysMedia): the media's volume, moved here. Android 7 (the Fire) gave them
     *  to her voice's call stream whatever setVolumeControlStream asked (the user, 2026-12-21, on 210: the radio and an
     *  embedded YouTube "very low", a press down moved the call volume 5 to 4, the media's stayed at 5 of 15); Android 13
     *  (the Pixel) gives them to the media that plays, and this does the same on every device. */
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        if (keysMedia && (k == android.view.KeyEvent.KEYCODE_VOLUME_UP || k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, k == android.view.KeyEvent.KEYCODE_VOLUME_UP
                        ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onDestroy() {
        if (keyguard != null) { keyguard.reenableKeyguard(); keyguard = null; } // her lock screen back as she goes
        if (devices != null) { // her call's routing followed no more by this activity
            try { ((AudioManager) getSystemService(AUDIO_SERVICE)).unregisterAudioDeviceCallback(devices); } catch (Exception ignored) { }
            devices = null;
        }
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; ttsReady = false; }
        // the Activity only: Nina (the Go side) runs as long as the process; a new Activity finds her
        // running and opens her screen (each new one had started her again, the old WebViews kept)
        stopMic();
        giveWay(false);
        if (isFinishing()) KeepService.closed(this); // the person closed her: she stays closed
        if (self == this) self = null;
        String u = radioUrl;
        stopRadio("the Activity ended");
        // she runs on without it: her rules told it stopped as the person's (the app closed), never a station failure,
        // which would mark it dead and start the next station with no Activity to play it (review, 2026-12-05)
        radioGone(u, "person");
        AudioTrack v = voice; voice = null; if (v != null) v.release();
        if (web != null) { ((android.view.ViewGroup) web.getParent()).removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
