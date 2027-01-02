package top.rebuild.blackbox_tester;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import top.niunaijun.blackbox.storage.VirtualPaths;

public class ProbeTest {
    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args[0]), input = root.resolve("java"), output = root.resolve("回读.txt");
        String marker = UUID.randomUUID().toString();
        Path absent = root.resolve("absent");
        NativeProbe.files(absent.toString());
        if (Files.exists(absent)) throw new AssertionError("cleanup");
        Files.writeString(input, marker);
        try {
            NativeProbe.run(absent.toString(), -1, marker);
            throw new AssertionError("missing directory accepted");
        } catch (IOException expected) {
            if (!expected.getMessage().contains("errno=2")) throw expected;
        }
        try {
            NativeProbe.run(root.toString(), -1, UUID.randomUUID().toString());
            throw new AssertionError("mismatched marker accepted");
        } catch (IOException expected) {
            if (!expected.getMessage().contains("read Java marker")) throw expected;
        }
        if (!marker.equals(Files.readString(input)) || Files.exists(output)) throw new AssertionError();
        for (int fd : new int[]{-1, 9, 9}) {
            Files.writeString(input, marker);
            NativeProbe.run((fd < 0 ? root : absent).toString(), fd, marker);
            if (Files.exists(input) || !marker.equals(Files.readString(output))) throw new AssertionError();
            Files.delete(output);
        }
        for (int user : new int[]{0, 1}) {
            Path disk = root.resolve("disk" + user), ce = root.resolve("private" + user);
            VirtualPaths view = new VirtualPaths(0, "sample", disk.toString(), ce.toString(),
                    null, null, VirtualPaths.Mode.NATIVE_FILES);
            for (String path : new String[]{view.data + "/files", view.external + "/Android/data/sample/files"}) {
                Path base = Paths.get(view.backing(path)).resolve("路径 测试-" + marker);
                Files.createDirectories(base);
                Files.writeString(base.resolve("java"), marker);
                String absolute = Paths.get(view.nativeFiles(path)).resolve(base.getFileName()).toString();
                NativeProbe.run(absolute, -1, marker);
                if (!marker.equals(Files.readString(base.resolve("回读.txt")))) throw new AssertionError();
                Files.delete(base.resolve("回读.txt"));
                for (Path current = base; !current.equals(root); current = current.getParent()) Files.delete(current);
            }
        }

        VirtualPaths fdView = new VirtualPaths(0, "sample", "/disk", "/private", null, null,
                VirtualPaths.Mode.FD_FILES);
        Path alias = Paths.get(fdView.descriptorPath(fdView.data + "/files", 9));
        Path child = Files.createDirectory(root.resolve("原生 目录"));
        Files.writeString(child.resolve("java"), marker);
        NativeProbe.run(alias.resolve(child.getFileName()).toString(), -1, marker);
        if (!marker.equals(Files.readString(child.resolve("回读.txt")))) throw new AssertionError();
        Files.delete(child.resolve("回读.txt"));
        Files.delete(child);
        Files.writeString(root.resolve("source"), marker);
        NativeProbe.move(9, 8);
        Path moved = root.resolveSibling("dest").resolve("moved");
        if (Files.exists(root.resolve("source")) || !marker.equals(Files.readString(moved)))
            throw new AssertionError("renameat");
        Files.delete(moved);
        Files.delete(moved.getParent());
        Files.delete(root);
        System.out.println("Raw path, borrowed directory FD, Java/C and negative checks passed");
    }
}
