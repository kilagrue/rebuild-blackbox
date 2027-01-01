package top.niunaijun.blackbox.storage;

import java.io.File;
import java.io.IOException;

final class MirrorPath {
    private MirrorPath() {}

    static String document(String authority, String id, int user) {
        if (id == null) return null;
        if ("com.android.externalstorage.documents".equals(authority)) {
            int colon = id.indexOf(':');
            if (colon > 0 && colon + 1 < id.length()) return id.substring(colon + 1);
        }
        if ("com.android.providers.downloads.documents".equals(authority) && id.startsWith("raw:"))
            return absolute(id.substring(4), user);
        return null;
    }

    static String absolute(String path, int user) {
        if (path == null) return null;
        for (String prefix : new String[]{"/storage/emulated/" + user + "/", "/sdcard/",
                "/mnt/sdcard/", "/storage/self/primary/", "/storage/emulated/legacy/"}) {
            if (path.startsWith(prefix)) return path.substring(prefix.length());
        }
        if (path.matches("/storage/[a-fA-F0-9]{4}-[a-fA-F0-9]{4}/.+"))
            return path.substring(path.indexOf('/', 9) + 1);
        return null;
    }

    static String relative(File root, File file) throws IOException {
        String prefix = root.getCanonicalPath() + File.separator;
        String full = file.getAbsolutePath();
        if (!full.startsWith(prefix)) throw new IOException("Outside virtual disk");
        String path = full.substring(prefix.length());
        if (!resolve(root.getCanonicalFile(), path).equals(file)) throw new IOException("Invalid selection");
        return path;
    }

    static File resolve(File root, String relative) throws IOException {
        File target = root;
        for (String component : relative.split("/", -1)) target = ImportFiles.child(target, component);
        return target;
    }
}
