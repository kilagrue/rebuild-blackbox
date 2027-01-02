import top.niunaijun.blackbox.storage.VirtualPaths;
import java.nio.file.Files;
import top.niunaijun.blackbox.storage.VirtualPaths.Mode;
import java.nio.file.Path;
import java.nio.file.Paths;

public class VirtualPathsTest {
    static void check(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    static void rejected(VirtualPaths view, String path) {
        try {
            view.backing(path);
            throw new AssertionError("accepted " + path);
        } catch (SecurityException expected) {}
        try {
            view.logical(path);
            throw new AssertionError("exposed " + path);
        } catch (SecurityException expected) {}
    }

    public static void main(String[] args) throws Exception {
        String disk = "/storage/emulated/10/Android/data/host/files/blackbox/storage/emulated/3";
        String ce = "/data/user/10/host/blackbox/data/user/3/org.sample";
        String de = ce.replace("/user/3/", "/user_de/3/");
        VirtualPaths v = new VirtualPaths(10, "org.sample", disk, ce, de, "/data/app/sample/lib");
        VirtualPaths compat = new VirtualPaths(10, "org.sample", disk, ce, de, "/data/app/sample/lib", true);
        check(v.data, v.present(ce));
        check(ce + "/app_webview", compat.present(ce + "/app_webview"));
        check(de, compat.present(de));
        check(v.data, compat.logical(ce));
        check(ce, compat.backing(v.data));
        check(v.external + "/Download", compat.present(disk + "/Download"));
        if (compat.present(null) != null) throw new AssertionError();
        try {
            compat.present(ce.replace("/user/3/", "/user/4/"));
            throw new AssertionError("cross-user path");
        } catch (SecurityException expected) {}
        if (Mode.parse("unknown") != Mode.OFF || Mode.parse(null) != Mode.OFF) throw new AssertionError();
        for (Mode mode : Mode.values()) {
            VirtualPaths probe = new VirtualPaths(10, "org.sample", disk, ce, de, null, mode);
            String processSuffix = "3:org.sample:main";
            for (String name : new String[]{"webview", "webview_" + processSuffix}) {
                String child = "/app_" + name;
                check((mode == Mode.WEB_DIR ? ce : v.data) + child,
                        probe.applicationDir(v.data + child, name, processSuffix));
                check((mode == Mode.WEB_DIR ? de : v.device) + child,
                        probe.applicationDir(v.device + child, name, processSuffix));
            }
            for (String name : new String[]{"webviewX", "webview_4:org.sample:main", "other", "webview/../files"}) {
                String path = v.data + "/app_" + name;
                check(path, probe.applicationDir(path, name, processSuffix));
            }
            check(v.data, probe.applicationDir(v.data, "webview", processSuffix));
            check(v.external, probe.applicationDir(v.external, "webview", processSuffix));
            boolean files = mode == Mode.NATIVE_FILES;
            String tailFiles = "/Android/data/org.sample/files";
            boolean fd = mode == Mode.FD_FILES;
            check(fd ? "/proc/self/fd/8" : v.data + "/files", probe.descriptorPath(v.data + "/files", 8));
            check(fd ? "/proc/self/fd/9/Music" : v.external + tailFiles + "/Music",
                    probe.descriptorPath(v.external + tailFiles + "/Music", 9));
            check(v.data + "/files2", probe.descriptorPath(v.data + "/files2", 8));
            check(v.external + "/Download", probe.descriptorPath(v.external + "/Download", 9));
            check(v.data + "/files", probe.descriptorPath(v.data + "/files", -1));
            check((files ? ce : v.data) + "/files", probe.nativeFiles(v.data + "/files"));
            check((files ? disk : v.external) + tailFiles + "/Music", probe.nativeFiles(v.external + tailFiles + "/Music"));
            for (String other : new String[]{v.data, v.data + "/cache", v.data + "/files2",
                    v.external + "/Android/data/org.sample.other/files", v.external + "/Download",
                    v.external + tailFiles + "/../cache"}) check(other, probe.nativeFiles(other));
            boolean all = mode == Mode.ALL;
            boolean canonical = all || mode == Mode.CANONICAL;
            check(all || mode == Mode.INFO ? ce : v.data, probe.present(ce, Mode.INFO));
            check(all || mode == Mode.CONTEXT ? de : v.device, probe.present(de, Mode.CONTEXT));
            check(canonical ? ce : v.data, probe.present(ce));
            for (String suffix : new String[]{"/app_webview", "/app_webview_3:org.sample:main/Default"}) {
                check((canonical || mode == Mode.WEB_CANONICAL ? ce : v.data) + suffix, probe.present(ce + suffix));
            }
            check((canonical ? ce : v.data) + "/app_webviewX", probe.present(ce + "/app_webviewX"));
            check(v.external + "/Download", probe.present(disk + "/Download"));
            rejected(probe, ce.replace("/user/3/", "/user/4/"));
        }
        for (String alias : new String[]{"/sdcard", "/mnt/sdcard", "/storage/self/primary",
                "/storage/emulated/legacy", "/storage/emulated/10"}) {
            String target = v.backing(alias + "/Download/./a/../测试.txt");
            check(disk + "/Download/测试.txt", target);
            check(target, v.backing(target));
            check("/storage/emulated/10/Download/测试.txt", v.logical(target));
            try {
                v.backing(alias + "/../other");
                throw new AssertionError("escaped root");
            } catch (SecurityException expected) {}
        }
        String tail = disk.substring(v.external.length());
        for (String root : new String[]{v.external, "/sdcard", "/mnt/sdcard", "/data/media/10",
                "/mnt/runtime/write/emulated/10", "/mnt/user/10/primary",
                "/mnt/pass_through/10/emulated/10", "/storage//emulated/./10"}) {
            String raw = root + tail + "/Download/a/../测试.txt";
            String file = disk + "/Download/测试.txt";
            check(file, v.backing(raw));
            check(file, v.backing(v.logical(raw)));
            check(file, v.backing(v.backing(raw)));
            check(v.external + "/Download/测试.txt", v.logical(raw));
            check(file, v.backing(root + "/Download/测试.txt"));
            rejected(v, root + tail + "/../4/private");
            rejected(v, root + tail + "0/private");
        }
        rejected(v, ce + "/../another/files");
        rejected(v, de.replace("user_de/3", "user_de/4"));
        rejected(v, ce + ".other/files");
        check("/data/media/100/x", v.backing("/data/media/100/x"));
        check(ce + "/files/", v.backing(v.data + "/files/."));
        check(ce + "/files/", v.backing(v.data + "/files//"));
        check("child/.", v.backing("child/."));
        try { v.backing(v.data + "/file" + (char) 0 + "suffix"); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
        check("relative/../name", v.logical("relative/../name"));
        VirtualPaths zero = new VirtualPaths(0, "guest", "/data/user/0/host/blackbox/external/storage/emulated/2",
                "/data/user/0/host/blackbox/data/user/2/guest",
                "/data/user/0/host/blackbox/data/user_de/2/guest", null);
        for (String path : new String[]{zero.external, zero.data, zero.device}) {
            String target = zero.backing(path + "/files");
            String alias = target.replace("/data/user/0/", "/data/data/");
            check(path + "/files", zero.logical(alias));
            check(target, zero.backing(alias));
            rejected(zero, alias.replace("/2/", "/7/"));
        }
        check(ce, v.backing("/data/data/org.sample"));
        check("/data/user/10/org.sample/files", v.logical(ce + "/files"));
        check(de, v.backing("/data/user_de/10/org.sample"));
        check(v.device, v.logical(de));
        check("/data/app/sample/lib/x.so", v.backing(v.data + "/lib/x.so"));
        for (String other : new String[]{"/sdcard2", "/storage/emulated/100", v.data + "2", "/system"})
            check(other, v.backing(other));
        Path tmp = Files.createTempDirectory("virtual-storage");
        VirtualPaths local = new VirtualPaths(0, "org.sample", tmp.toString(),
                "/data/user/0/host/ce", null, null);
        check(local.data, local.logical("/data/data/host/ce"));
        Path dir = Files.createDirectory(Paths.get(local.backing("/sdcard/Download")));
        Path file = Files.write(dir.resolve("a"), new byte[]{42});
        String visible = local.logical(file.toRealPath().toString());
        check("/storage/emulated/0/Download/a", visible);
        Path renamed = Files.move(Paths.get(local.backing(visible)), Paths.get(local.backing("/mnt/sdcard/Download/b")));
        if (Files.readAllBytes(renamed)[0] != 42) throw new AssertionError();
        Files.delete(renamed);
        Files.delete(dir);
        // Tester 14–18: ensure each logical path resolves to the directory used for IO.
        VirtualPaths guest = new VirtualPaths(0, "org.sample", tmp.resolve("disk").toString(),
                tmp.resolve("ce").toString(), tmp.resolve("de").toString(), null);
        String app = guest.external + "/Android/data/org.sample";
        for (String root : new String[]{guest.data + "/files", guest.data + "/cache",
                app + "/files", app + "/cache", guest.device + "/files"}) {
            Path folder = Files.createDirectories(Paths.get(guest.backing(root)));
            check(root, guest.logical(folder.toString()));
            if (!folder.toFile().isDirectory() || folder.toFile().isFile()) throw new AssertionError(root);
            Path marker = Files.createTempFile(folder, "BBTest", ".txt");
            Files.write(marker, new byte[]{42});
            Path mapped = Paths.get(guest.backing(root + "/" + marker.getFileName()));
            if (!mapped.toFile().isFile() || Files.readAllBytes(mapped)[0] != 42)
                throw new AssertionError(mapped);
            Files.delete(marker);
            for (Path parent = folder; !parent.equals(tmp); parent = parent.getParent())
                Files.delete(parent);
        }
        Files.delete(tmp);
        System.out.println("VirtualPathsTest passed");
    }
}
