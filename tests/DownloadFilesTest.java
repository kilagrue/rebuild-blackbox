package top.niunaijun.blackbox.storage;

import java.io.*;
import java.nio.file.Files;

public class DownloadFilesTest {
    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("bb-download").toFile().getCanonicalFile();
        File first = DownloadFiles.create(root, "Download/", "样本.txt");
        Files.write(first.toPath(), new byte[]{42});
        File second = DownloadFiles.create(root, null, "样本.txt");
        if (!second.getName().equals("样本 (1).txt") || Files.readAllBytes(first.toPath())[0] != 42)
            throw new AssertionError("duplicate overwrote original");
        File nested = DownloadFiles.create(root, "Download/folder/", "file");
        for (String[] invalid : new String[][]{{"Download/../other","x"},{"Download2","x"},
                {"Download","../x"},{"Download","."},{"Download","/absolute"}}) {
            try {
                DownloadFiles.create(root, invalid[0], invalid[1]);
                throw new AssertionError("invalid download accepted");
            } catch (IOException expected) {}
        }
        for (File f : new File[]{nested, nested.getParentFile(), second, first, first.getParentFile(), root})
            if (!f.delete()) throw new AssertionError("cleanup failed");
        System.out.println("DownloadFilesTest passed");
    }
}
