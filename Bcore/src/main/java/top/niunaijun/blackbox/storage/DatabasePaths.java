package top.niunaijun.blackbox.storage;

import java.io.File;

/** Keep SQLite's Java-visible path intact. Only the native connection needs the backing file. */
public final class DatabasePaths {
    private DatabasePaths() {}

    public static String resolve(VirtualPaths view, String path, boolean create) {
        if (view == null || path == null || !path.startsWith("/")) return path;
        String target = view.backing(path);
        if (create && !path.endsWith("/")) {
            String files = view.external + "/Android/data/" + view.packageName + "/files";
            String logical = view.logical(target);
            if (logical.startsWith(files + "/")) {
                File parent = new File(target).getParentFile();
                // Preserve the framework's SQLite exception if the directory cannot be made.
                if (parent != null && !parent.isDirectory()) parent.mkdirs();
            }
        }
        return target;
    }
}
