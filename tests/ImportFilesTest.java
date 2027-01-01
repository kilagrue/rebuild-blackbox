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
            String path = "Download/项目/子目录/a.pdf";
            if (!path.equals(MirrorPath.document("com.android.externalstorage.documents", "primary:" + path, 0))
                    || !path.equals(MirrorPath.document("com.android.providers.downloads.documents",
                            "raw:/storage/emulated/10/" + path, 10))
                    || !path.equals(MirrorPath.absolute("/storage/1234-ABCD/" + path, 0))
                    || MirrorPath.absolute("/storage/emulated/10/file", 0) != null
                    || MirrorPath.document("cloud", "primary:" + path, 0) != null) throw new AssertionError();
            for (String unsafe : new String[]{"../x", "/abs", "a/../b", "a//b", "link/x"})
                reject(() -> MirrorPath.resolve(root, unsafe));
            ImportFiles retry = new ImportFiles();
            File mirrored = MirrorPath.resolve(root, path);
            if (!mirrored.equals(new File(root, path))) throw new AssertionError();
            if (!path.equals(MirrorPath.relative(root, mirrored))) throw new AssertionError();
            reject(() -> MirrorPath.relative(root, root));
            reject(() -> MirrorPath.relative(root, outside));
            reject(() -> MirrorPath.relative(root, new File(root.getPath() + "-other/foreign")));
            reject(() -> MirrorPath.relative(root, new File(root, "link")));
            reject(() -> MirrorPath.relative(root, new File(root, "sub/../escape")));
            retry.ensureDir(mirrored.getParentFile());
            retry.copy(new ByteArrayInputStream(bytes), mirrored);
            retry.copy(new ByteArrayInputStream(bytes), dest);
            bytes[bytes.length - 1]++;
            reject(() -> retry.copy(new ByteArrayInputStream(bytes), dest));
            retry.rollback();
            if (mirrored.exists() || !dest.exists() || Files.readAllBytes(dest.toPath())[bytes.length - 1] != 99)
                throw new AssertionError();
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
