package top.niunaijun.blackbox.storage;

import java.io.File;
import java.io.IOException;

final class DownloadFiles {
    static File create(File root, String path, String name) throws IOException {
        if (path == null) path = "Download";
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        if (!path.equals("Download") && !path.startsWith("Download/"))
            throw new IOException("Expected a Download subdirectory");
        File dir = MirrorPath.resolve(root, path);
        File file = ImportFiles.child(dir, name);
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory())
            throw new IOException("Cannot create download directory");
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = name.substring(base.length());
        for (int i = 1; !file.createNewFile(); i++) {
            if (i > 999) throw new IOException("Too many duplicate names");
            file = ImportFiles.child(dir, base + " (" + i + ")" + ext);
        }
        return file;
    }
}
