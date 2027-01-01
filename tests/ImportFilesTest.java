package top.niunaijun.blackbox.storage;

import java.io.*;
import java.nio.file.*;
import java.util.Arrays;

public final class ImportFilesTest {
    interface Operation { void run() throws IOException; }

    private static void reject(Operation op) throws IOException {
        try { op.run(); } catch (IOException expected) { return; }
        throw new AssertionError("Expected rejection");
    }

    public static void main(String[] args) throws Exception {
        File root = Files.createTempDirectory("imports").toFile().getCanonicalFile();
        File outside = Files.createTempFile("external", ".txt").toFile();
        try {
            ImportFiles files = new ImportFiles();
            for (String name : new String[]{"", ".", "..", "/abs", "../escape", "a/b", "a\\b", "a\0b"})
                reject(() -> ImportFiles.child(root, name));
            Files.createSymbolicLink(new File(root, "link").toPath(), outside.toPath());
            reject(() -> ImportFiles.child(root, "link"));
            File folder = ImportFiles.child(root, "中文 子目录");
            Files.createDirectory(folder.toPath());
            File dest = ImportFiles.child(folder, "test.pdf");
            byte[] bytes = new byte[150000];
            Arrays.fill(bytes, (byte) 99);
            files.copy(new ByteArrayInputStream(bytes), dest);
            reject(() -> files.copy(new ByteArrayInputStream(new byte[0]), dest));
            if (!Arrays.equals(bytes, Files.readAllBytes(dest.toPath()))) throw new AssertionError();
            reject(() -> files.copy(null, dest));
            for (int i = 0; i < 2048; i++) files.count(32);
            reject(() -> files.count(0));
            reject(() -> new ImportFiles().count(33));
        } finally {
            ImportFiles.discard(root);
            if (root.exists() || !outside.exists()) throw new AssertionError();
            Files.delete(outside.toPath());
        }
        System.out.println("Import file checks passed");
    }
}
