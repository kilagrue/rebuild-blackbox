import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import top.niunaijun.blackbox.storage.DatabasePaths;
import top.niunaijun.blackbox.storage.VirtualPaths;

public class DatabasePathsTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("bb-db");
        String pkg = "com.pinkdream.galgame";
        String suffix = "/Android/data/" + pkg + "/files/数据库测试/pinkdream.db";
        for (int id = 0; id < 2; id++) {
            String disk = root + "/storage/emulated/" + id;
            VirtualPaths view = new VirtualPaths(0, pkg, disk, root + "/ce", null, null);
            String name = view.external + suffix;
            File target = new File(DatabasePaths.resolve(view, name, false));
            if (!target.getPath().equals(disk + suffix) || target.getParentFile().exists())
                throw new AssertionError("read-only side effect or wrong user");
            if (!target.getPath().equals(DatabasePaths.resolve(view, name, true))
                    || !target.getParentFile().isDirectory()) throw new AssertionError("missing parent");
            if (!target.getPath().equals(DatabasePaths.resolve(view, "/sdcard" + suffix, false))
                    || !target.getPath().equals(DatabasePaths.resolve(view, target.getPath(), true)))
                throw new AssertionError("alias mismatch");
            if (!":memory:".equals(DatabasePaths.resolve(view, ":memory:", true)))
                throw new AssertionError("memory db");
            File other = new File(DatabasePaths.resolve(view, name.replace(pkg, "other"), true));
            if (other.getParentFile().exists()) throw new AssertionError("other package");
            for (File dir = target.getParentFile(); !dir.equals(root.toFile()); dir = dir.getParentFile())
                if (!dir.delete()) throw new AssertionError(dir);
        }
        Files.delete(root);
        System.out.println("DatabasePathsTest passed");
    }
}
