package top.niunaijun.blackbox.storage;

import java.io.*;

final class ImportFiles {
    private final java.util.List<File> created = new java.util.ArrayList<>();

    static final class Conflict extends IOException {}

    void ensureDir(File dir) throws IOException {
        if (dir.isDirectory()) return;
        if (dir.exists()) throw new Conflict();
        ensureDir(dir.getParentFile());
        if (dir.mkdir()) created.add(dir);
        else if (!dir.isDirectory()) throw new IOException("Cannot create directory");
    }

    void rollback() {
        // Only remove entries created by this import, never a pre-existing tree.
        for (int i = created.size() - 1; i >= 0; i--) created.get(i).delete();
        created.clear();
    }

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
            boolean fresh = file.createNewFile();
            if (fresh) created.add(file);
            else if (!file.isFile()) throw new Conflict();
            try (OutputStream out = fresh ? new FileOutputStream(file) : null;
                 DataInputStream existing = fresh ? null : new DataInputStream(new FileInputStream(file))) {
                byte[] buf = new byte[65536];
                byte[] previous = fresh ? null : new byte[buf.length];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (Thread.currentThread().isInterrupted() || (remaining -= n) < 0)
                        throw new IOException("Import canceled or size limit exceeded");
                    if (fresh) out.write(buf, 0, n);
                    else {
                        try { existing.readFully(previous, 0, n); }
                        catch (EOFException e) { throw new Conflict(); }
                        for (int i = 0; i < n; i++) if (buf[i] != previous[i]) throw new Conflict();
                    }
                }
                if (!fresh && existing.read() != -1) throw new Conflict();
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
