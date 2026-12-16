package live.fsttm.app;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

// ScanFound's tests (scripts/scan-test.sh: plain Java, no Android): the types a plugin may ask, Android's type of a
// service found, and each service's JSON as nina-live's mobile/scan.go reads it.
public class ScanFoundTest {
    static int failed;

    static void check(boolean ok, String what) { System.out.println((ok ? "ok    " : "FAIL  ") + what); if (!ok) failed++; }

    public static void main(String[] a) {
        check(ScanFound.type("_prana._tcp") && ScanFound.type("_ipp._udp"), "a service type is taken");
        for (String bad : new String[]{null, "", "prana", "_prana", "_prana._tcp.local", "_Prana._tcp", "_a_b._tcp", "_x._tcp; rm", "_abcdefghijklmnop._tcp"})
            check(!ScanFound.type(bad), "not a type: " + bad);
        check(ScanFound.ofType("_prana._tcp.", "_prana._tcp") && ScanFound.ofType("_prana._tcp", "_prana._tcp"), "Android's type, with its dot or not");
        check(!ScanFound.ofType("_ipp._tcp.", "_prana._tcp") && !ScanFound.ofType(null, "_prana._tcp"), "another type is not ours");

        Map<String, byte[]> txt = new LinkedHashMap<>();
        txt.put("maxSpeed", "60".getBytes(StandardCharsets.UTF_8));
        txt.put("label", "lab              ".getBytes(StandardCharsets.UTF_8));
        txt.put("flag", null);
        txt.put(" ", "x".getBytes(StandardCharsets.UTF_8));
        String j = ScanFound.json("E465B8868CE0", "192.0.2.7", 12345, txt);
        check(j.equals("{\"name\":\"E465B8868CE0\",\"address\":\"192.0.2.7\",\"port\":12345,\"txt\":{\"flag\":\"\",\"label\":\"lab\",\"maxSpeed\":\"60\"}}"),
                "a unit resolved: " + j);
        check(ScanFound.json("Living \"Room\"", "", 0, null).equals("{\"name\":\"Living \\\"Room\\\"\"}"), "a unit not resolved: its name alone, quoted");
        System.out.println(failed == 0 ? "all passed" : failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
