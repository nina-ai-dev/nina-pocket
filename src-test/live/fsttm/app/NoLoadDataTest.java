package live.fsttm.app;

import java.nio.file.*;

/** Her own pages go through loadDataWithBaseURL: WebView.loadData takes its text as a URL, so a colour's '#' ended
 *  her start page there, blank (163, 2026-12-18). CONTROL: her start page's HTML has a '#' (a colour). */
public class NoLoadDataTest {
    public static void main(String[] a) throws Exception {
        int checks = 0;
        for (String dir : new String[]{"src", "src-near", "src-nonear", "src-play", "src-noplay"}) {
            Path d = Paths.get(dir);
            if (!Files.isDirectory(d)) continue;
            try (java.util.stream.Stream<Path> files = Files.walk(d)) {
                for (Path f : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                    checks++;
                    if (new String(Files.readAllBytes(f), "UTF-8").contains(".loadData(")) throw new AssertionError(f + ": loadData (use page / loadDataWithBaseURL)");
                }
            }
        }
        if (!Waking.html("Elio").contains("#")) throw new AssertionError("CONTROL: her start page has no '#'");
        System.out.println("NoLoadData: " + checks + " files checked");
    }
}
