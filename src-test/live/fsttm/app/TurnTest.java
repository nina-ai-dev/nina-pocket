package live.fsttm.app;

// TurnTest: in auto she follows the device's own turning, and holds the display otherwise (Turn). Plain Java:
// scripts/turn-test.sh.
public class TurnTest {
    static int fails;
    static void check(String what, boolean got, boolean want) {
        System.out.println((got == want ? "ok   " : "FAIL ") + what);
        if (got != want) fails++;
    }
    public static void main(String[] a) {
        // the Fire: made portrait (its upright), standing landscape (rotation 1)
        check("the Fire's upright is portrait (landscape at rotation 1)", Turn.naturalLandscape(1, true), false);
        check("the Fire's upright is portrait (portrait at rotation 0)", Turn.naturalLandscape(0, false), false);
        check("a tablet made landscape (landscape at rotation 0)", Turn.naturalLandscape(0, true), true);
        check("the Fire on its side, the display landscape: held as it stands, nothing to turn",
                Turn.follow(true, false, true), false);
        check("the Fire stood upright, the display still landscape: turn", Turn.follow(false, false, true), true);
        check("the Fire turned on its side, the display portrait: turn", Turn.follow(true, false, false), true);
        check("a landscape-made tablet upright, the display landscape: nothing to turn", Turn.follow(false, true, true), false);
        // CONTROL: upright and portrait, as a phone is held: nothing to turn
        check("CONTROL: a phone upright, the display portrait: nothing to turn", Turn.follow(false, false, false), false);
        if (fails > 0) { System.out.println(fails + " failed"); System.exit(1); }
    }
}
