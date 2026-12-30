package live.fsttm.app;

/** Rest: her wake word rests only when Sight sees nobody for 3 minutes and she is asleep. */
public class RestTest {
    static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        long m = 60 * 1000;
        check(Rest.rests(true, "run", false, false, 3 * m, false), "nobody seen for 3 minutes, asleep: she rests");
        check(!Rest.rests(true, "run", false, false, 2 * m, false), "CONTROL: 2 minutes: she listens");
        check(!Rest.rests(true, "run", false, true, 10 * m, false), "CONTROL: someone here: she listens");
        check(!Rest.rests(true, "run", true, false, 10 * m, false), "CONTROL: dark says nothing: she listens");
        check(!Rest.rests(false, "run", false, false, 10 * m, false), "CONTROL: Sight off: she listens");
        check(!Rest.rests(true, "learn", false, false, 10 * m, false), "CONTROL: the room not learned yet: she listens");
        check(!Rest.rests(true, "the camera: setParameters failed", false, false, 10 * m, false), "CONTROL: the camera failing: she listens");
        check(!Rest.rests(true, "run", false, false, 10 * m, true), "CONTROL: awake (a conversation): she listens");
        System.out.println("Rest: " + checks + " checks pass");
    }
}
