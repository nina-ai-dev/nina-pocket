package live.fsttm.app;

/** Unready: a device without the internet, or with a WebView too old for her pages, is told what to do, never a
 *  black page (the Lenovo Tab M10, 2026-12-30: WebView 81, no Wi-Fi). */
public class UnreadyTest {
    static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        check(Unready.major("81.0.4044.138") == 81, "81.0.4044.138 is 81");
        check(Unready.major("131.0.6778.39") == 131, "131");
        check(Unready.major(null) == 0 && Unready.major("") == 0 && Unready.major("x1") == 0, "CONTROL: unknown is 0");
        String s = Unready.html(false, 81, true);
        check(s != null && s.contains("Connect to the internet") && s.contains(Unready.LINK_WIFI), "the Tab M10: offline first");
        check(s.contains("81") && s.contains("89"), "and its old WebView named");
        s = Unready.html(true, 81, true);
        check(s != null && s.contains("Update Android System WebView") && s.contains(Unready.LINK_WEBVIEW), "online, old: update it");
        check(Unready.html(true, 81, false) != null, "an old WebView blocks her panel too: it shows nothing either");
        check(Unready.html(false, 120, true).contains("Connect to the internet"), "her setup offline: connect");
        check(Unready.html(false, 120, false) == null, "CONTROL: her panel offline, a good WebView: she goes on");
        check(Unready.html(true, 120, true) == null, "CONTROL: online, a good WebView: her page");
        check(Unready.html(true, 0, true) == null, "CONTROL: a WebView of unknown version is not held against her");
        check(Unready.html(true, 89, true) == null, "CONTROL: 89 is enough");
        check(!Unready.html(false, 81, true).contains("<script"), "no script: the old WebView shows it");
        System.out.println("Unready: " + checks + " checks pass");
    }
}
