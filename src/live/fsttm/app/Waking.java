package live.fsttm.app;

/** Waking: her start screen's words, "<name> is waking up…" (nina-controller, 2026-12-18: no "house", no fixed
 *  "Nina"): the name kept from her last run (her panel tells the app who is here: NinaApp.keepWho), Nina on a first
 *  start. Plain Java: a name is checked before it is kept, and escaped where it goes into a page. */
final class Waking {
    static final String KEY = "who"; // in the app's "switches" preferences
    static final String NINA = "Nina";

    /** name: a persona's name as her panel says it, fit to keep; null when it is not one (empty, too long, a control
     *  character or markup in it). */
    static String name(String said) {
        if (said == null) return null;
        String s = said.trim();
        if (s.isEmpty() || s.length() > 40) return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isISOControl(c) || c == '<' || c == '>' || c == '&' || c == '"') return null;
        }
        return s;
    }

    /** who: the kept name, Nina when none (or one not fit). */
    static String who(String kept) {
        String n = name(kept);
        return n == null ? NINA : n;
    }

    /** text: the start screen's line for the kept name. */
    static String text(String kept) { return who(kept) + " is waking up…"; }

    /** html: the same line as her WebView's page, her colours. */
    static String html(String kept) {
        return "<body style='background:#14100e;color:#e9ddd3;font:18px sans-serif;display:flex;align-items:center;"
                + "justify-content:center;height:90vh'>" + text(kept) + "</body>";
    }
}
