package top.rebuild.blackbox_tester;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;

public class ProbeTest {
    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args[0]), input = root.resolve("java"), output = root.resolve("回读.txt");
        String marker = UUID.randomUUID().toString();
        Path absent = root.resolve("absent");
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
        Files.delete(root);
        System.out.println("Raw path, borrowed directory FD, Java/C and negative checks passed");
    }
}
