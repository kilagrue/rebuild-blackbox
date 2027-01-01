import java.util.HashMap;
import java.util.Map;
import top.niunaijun.blackbox.utils.TrieTree;

public final class PathMappingTest {
    private final Map<String, String> rules = new HashMap<>();
    private final TrieTree paths = new TrieTree();
    private final TrieTree excluded = new TrieTree();
    private int passed;

    private void add(String from, String to) {
        rules.put(from, to);
        paths.add(from);
    }

    private void check(String from, String expected) {
        String actual = paths.redirect(from, rules, excluded);
        if (!expected.equals(actual)) throw new AssertionError(from + " -> " + actual);
        passed++;
    }

    private void run() {
        for (String root : new String[]{"/data/data/pkg", "/data/user/0/pkg"}) {
            add(root + "/lib", "/libs");
            add(root, "/dataRoot");
            check(root, "/dataRoot");
            check(root + "/lib/libx.so", "/libs/libx.so");
            check(root + "/library", "/dataRoot/library");
            check(root + ".other/files", root + ".other/files");
        }
        add("/data/user_de/0/pkg", "/de");
        check("/data/user_de/0/pkg/files/a", "/de/files/a");
        String ext = "/storage/emulated/0/Android/data/host/files/blackbox";
        excluded.add(ext);
        for (String root : new String[]{"/sdcard", "/storage/emulated/0", "/mnt/sdcard", "/storage/self/primary", "/storage/emulated/legacy"}) {
            add(root, ext);
            excluded.add(root + "/Pictures");
            check(root + "/Pictures/a.jpg", root + "/Pictures/a.jpg");
            check(root + "/Pictures2/a.jpg", ext + "/Pictures2/a.jpg");
            check(root + "/Download" + root + "/x", ext + "/Download" + root + "/x");
            check(root + "/blackbox/a", ext + "/blackbox/a");
        }
        check(ext, ext);
        check(ext + "/files/a", ext + "/files/a");
        check("/storage/emulated/01/b", "/storage/emulated/01/b");
        System.out.println(passed + " path checks passed");
    }

    public static void main(String[] args) {
        new PathMappingTest().run();
    }
}
