package live.fsttm.app;

/** Unready: what the device lacks before her page can show (the user, 2026-12-30, a Lenovo Tab M10 out of the box: no
 *  Wi-Fi and its WebView 81 from 2020; her setup page stayed black: "at least we need a page which says connect to
 *  internet"). Her pages need WebView MIN_WEBVIEW (setup.html's top-level await: Chrome 89; nina-stream.js's ||=: 85);
 *  an older one parses none of them and shows nothing. Her setup needs the internet (her keys, her sign-in); her panel
 *  once set up does not (she works on as far as she can offline). Plain Java and plain HTML: this page is for the old
 *  WebView too, so no script, no modern CSS; its buttons are links the app opens (LINK_WIFI, LINK_WEBVIEW). */
final class Unready {
    static final int MIN_WEBVIEW = 89;
    static final String LINK_WIFI = "nina-app:wifi";
    static final String LINK_WEBVIEW = "nina-app:webview";
    static final String WEBVIEW_PACKAGE = "com.google.android.webview";

    /** major: a WebView's major version from its versionName ("81.0.4044.138" → 81); 0 when unknown. */
    static int major(String versionName) {
        if (versionName == null) return 0;
        int i = 0, n = 0;
        while (i < versionName.length() && Character.isDigit(versionName.charAt(i))) {
            n = n * 10 + (versionName.charAt(i) - '0');
            if (n > 100000) return 0;
            i++;
        }
        return i == 0 ? 0 : n;
    }

    /** html: the page for what is missing, null when nothing is (her page may load). WEBVIEW 0 is "unknown": not
     *  held against her. SETUP: her setup's page is the one to open (it needs the internet). */
    static String html(boolean online, int webview, boolean setup) {
        boolean old = webview > 0 && webview < MIN_WEBVIEW;
        if (!old && (online || !setup)) return null;
        StringBuilder b = new StringBuilder("<body style='background:#14100e;color:#e9ddd3;font:18px sans-serif;"
                + "padding:32px;line-height:1.5'>");
        if (!online) {
            b.append("<h2>Connect to the internet</h2>"
                    + "<p>Nina needs the internet to set herself up")
             .append(old ? " and to update this device's web view" : "")
             .append(". Join a Wi-Fi network; she goes on by herself once it is connected.</p>")
             .append(button(LINK_WIFI, "Open Wi-Fi settings"));
        } else {
            b.append("<h2>Update Android System WebView</h2>"
                    + "<p>Nina's pages need Android System WebView " + MIN_WEBVIEW + " or newer; this device has " + webview + ". "
                    + "Update it in the Play Store (sign in to Google first if it asks), then open Nina again.</p>")
             .append(button(LINK_WEBVIEW, "Open it in the Play Store"));
        }
        if (old && !online) b.append("<p style='opacity:.7'>This device's Android System WebView is ").append(webview)
                .append("; Nina needs ").append(MIN_WEBVIEW).append(" or newer, from the Play Store once it is online.</p>");
        return b.append("</body>").toString();
    }

    static String button(String link, String text) {
        return "<p><a href='" + link + "' style='display:inline-block;padding:14px 22px;background:#e9ddd3;color:#14100e;"
                + "text-decoration:none;border-radius:8px;font-weight:bold'>" + text + "</a></p>";
    }
}
