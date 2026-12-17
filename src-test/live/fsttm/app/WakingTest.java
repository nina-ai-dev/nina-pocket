package live.fsttm.app;

/** Waking: her start screen names who is waking up, the name from her last run, Nina on a first start. */
public class WakingTest {
    static int checks;
    static void check(boolean ok, String what) { checks++; if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        check(Waking.text("Elio").equals("Elio is waking up…"), "Elio active at her last run: Elio is waking up…");
        check(Waking.text(null).equals("Nina is waking up…"), "a first start: Nina");
        check(Waking.text("  Juliette ").equals("Juliette is waking up…"), "a name kept trimmed");
        check(Waking.text("").equals("Nina is waking up…"), "CONTROL: an empty name: Nina");
        check(Waking.text("<img src=x onerror=1>").equals("Nina is waking up…"), "CONTROL: markup is no name");
        check(Waking.name("a\nb") == null, "CONTROL: a control character is no name");
        check(Waking.name("xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx") == null, "CONTROL: 41 characters is no name");
        check(Waking.who(null).equals("Nina") && Waking.who("Elio").equals("Elio"), "who: the kept name, Nina when none");
        check(Waking.html("Elio").contains(">Elio is waking up…</body>"), "her page says the same");
        check(!Waking.text("Elio").toLowerCase().contains("house"), "no house");
        System.out.println("Waking: " + checks + " checks pass");
    }
}
