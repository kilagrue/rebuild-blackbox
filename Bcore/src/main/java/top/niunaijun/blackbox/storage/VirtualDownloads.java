package top.niunaijun.blackbox.storage;

import android.content.ContentValues;
import android.content.res.AssetFileDescriptor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import top.niunaijun.blackbox.core.IOCore;

/** Process-local handles for newly inserted downloads. Never forward these to MediaProvider. */
public final class VirtualDownloads {
    public static final Object UNHANDLED = new Object();
    private static final Map<Uri, File> files = new ConcurrentHashMap<>();

    public static Object dispatch(String method, Object[] args) throws FileNotFoundException {
        VirtualPaths view = IOCore.get().paths();
        if (view == null || args == null) return UNHANDLED;
        int i = 0;
        while (i < args.length && !(args[i] instanceof Uri)) i++;
        if (i == args.length) return UNHANDLED;
        Uri uri = (Uri) args[i];
        if (!"content".equals(uri.getScheme()) || !"media".equals(uri.getAuthority())) return UNHANDLED;
        List<String> parts = uri.getPathSegments();
        if (parts.size() != 2) return UNHANDLED;
        if ("insert".equals(method) && "downloads".equals(parts.get(1))
                && ("external".equals(parts.get(0)) || "external_primary".equals(parts.get(0)))) {
            if (i + 1 >= args.length || !(args[i+1] instanceof ContentValues)) return null;
            ContentValues values = (ContentValues) args[i+1];
            String name = values.getAsString("_display_name");
            if (name == null) name = UUID.randomUUID().toString();
            try {
                File file = DownloadFiles.create(new File(view.external), values.getAsString("relative_path"), name);
                Uri handle = Uri.parse("content://media/blackbox-downloads/" + UUID.randomUUID());
                files.put(handle, file);
                return handle;
            } catch (IOException e) {
                throw new IllegalArgumentException("Cannot create virtual download", e);
            }
        }
        if (!"blackbox-downloads".equals(parts.get(0))) return UNHANDLED;
        File file = files.get(uri);
        if (file == null) {
            if ("delete".equals(method)) return 0;
            throw new FileNotFoundException("Expired virtual download");
        }
        try {
            if (!file.equals(file.getCanonicalFile()) || !file.isFile())
                throw new FileNotFoundException("Invalid virtual download");
        } catch (IOException e) {
            throw new FileNotFoundException("Unavailable virtual download");
        }
        if ("delete".equals(method)) {
            if (i + 1 < args.length && args[i+1] != null) {
                Object filter = args[i+1];
                if (!(filter instanceof Bundle) || !((Bundle) filter).isEmpty())
                    throw new UnsupportedOperationException("Filtered delete");
            }
            if (!file.delete()) return 0;
            files.remove(uri);
            return 1;
        }
        boolean typed = "openTypedAssetFile".equals(method);
        if (!typed && !"openAssetFile".equals(method) && !"openFile".equals(method))
            throw new UnsupportedOperationException("Virtual download: " + method);
        String mode = typed ? "r" : (String) args[i+1];
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(new File(view.backing(file.getPath())),
                ParcelFileDescriptor.parseMode(mode));
        if ("openFile".equals(method)) return fd;
        return new AssetFileDescriptor(fd, 0, AssetFileDescriptor.UNKNOWN_LENGTH);
    }
}
