import top.niunaijun.blackbox.storage.VirtualPaths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class VirtualPathsTest {
    static void check(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) throws Exception {
        String disk = "/storage/emulated/10/Android/data/host/files/blackbox/storage/emulated/3";
        String ce = "/data/user/10/host/blackbox/data/user/3/org.sample";
        String de = ce.replace("/user/3/", "/user_de/3/");
        VirtualPaths v = new VirtualPaths(10, "org.sample", disk, ce, de, "/data/app/sample/lib");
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
