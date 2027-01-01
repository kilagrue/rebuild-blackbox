package top.niunaijun.blackbox.storage;

import java.io.*;

final class ImportFiles {
    private int entries;
    private long remaining = 512L * 1024 * 1024;

    void count(int depth) throws IOException {
        if (++entries > 2048 || depth > 32) throw new IOException("Too many entries or levels");
    }

    static File child(File parent, String name) throws IOException {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf(0) >= 0) {
            throw new IOException("Invalid document name");
        }
        File file = new File(parent, name);
        if (!file.getCanonicalFile().equals(file.getAbsoluteFile())) throw new IOException("Unsafe path");
        return file;
    }

    void copy(InputStream input, File file) throws IOException {
        if (input == null) throw new IOException("No stream");
        try (InputStream in = input) {
            if (!file.createNewFile()) throw new IOException("Duplicate document");
            try (OutputStream out = new FileOutputStream(file)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (Thread.currentThread().isInterrupted() || (remaining -= n) < 0)
                        throw new IOException("Import canceled or size limit exceeded");
                    out.write(buf, 0, n);
                }
            }
        }
    }

    static void discard(File file) {
        try {
            if (file.isDirectory() && file.getCanonicalFile().equals(file.getAbsoluteFile())) {
                File[] children = file.listFiles();
                if (children != null) for (File child : children) discard(child);
            }
            file.delete();
        } catch (IOException ignored) {}
    }
}
