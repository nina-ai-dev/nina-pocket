package live.fsttm.app;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

// What a plugin's look found (Scan), as plain Java: the type it may ask, and each service as the JSON nina-live's
// mobile/scan.go reads ({"name", "address", "port", "txt"}). No Android here, so scripts/scan-test.sh tests it.
final class ScanFound {
    private ScanFound() {}

    /** A DNS-SD service type, as nina-live's host("scan TYPE") takes it: _name._tcp or _name._udp. */
    static final Pattern TYPE = Pattern.compile("_[a-z0-9][a-z0-9-]{0,14}\\._(tcp|udp)");

    static boolean type(String t) { return t != null && TYPE.matcher(t).matches(); }

    /** Android's type of a service found ("_prana._tcp." or "_prana._tcp"): of the type asked. */
    static boolean ofType(String found, String asked) {
        if (found == null) return false;
        if (found.endsWith(".")) found = found.substring(0, found.length() - 1);
        return found.equalsIgnoreCase(asked) || found.equalsIgnoreCase(asked + ".local");
    }

    /** One service: its name; its IPv4 address ("" not known); its port (0 not known); its TXT (values trimmed, a key
     *  without a value ""). */
    static String json(String name, String address, int port, Map<String, byte[]> txt) {
        StringBuilder b = new StringBuilder("{\"name\":").append(quote(name));
        if (address != null && !address.isEmpty()) b.append(",\"address\":").append(quote(address));
        if (port > 0) b.append(",\"port\":").append(port);
        if (txt != null && !txt.isEmpty()) {
            b.append(",\"txt\":{");
            boolean first = true;
            for (Map.Entry<String, byte[]> e : new TreeMap<>(txt).entrySet()) {
                String k = e.getKey() == null ? "" : e.getKey().trim();
                if (k.isEmpty()) continue;
                String v = e.getValue() == null ? "" : new String(e.getValue(), StandardCharsets.UTF_8).trim();
                if (!first) b.append(',');
                first = false;
                b.append(quote(k)).append(':').append(quote(v));
            }
            b.append('}');
        }
        return b.append('}').toString();
    }

    static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
