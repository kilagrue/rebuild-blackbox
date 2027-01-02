package top.niunaijun.blackbox.fake.delegate;

import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.core.LaunchLog;
import top.niunaijun.blackbox.storage.VirtualPaths;

/** Keep aliases valid for the lifetime of this single-guest process. */
final class DirectoryHandles {
    private static final Map<String, ParcelFileDescriptor> handles = new HashMap<>();

    static synchronized String alias(VirtualPaths view, String input) {
        String visible = view.logical(input);
        String root = view.filesRoot(visible);
        if (root == null || view != IOCore.get().paths()) return visible;
        String target = view.backing(root);
        ParcelFileDescriptor handle = handles.get(target);
        try {
            StructStat expected = Os.lstat(target);
            if (!OsConstants.S_ISDIR(expected.st_mode)) return visible;
            if (handle == null) {
                // CE, DE and primary external only. Never recycle a published FD.
                if (handles.size() >= 3) return visible;
                handle = ParcelFileDescriptor.open(new File(target), ParcelFileDescriptor.MODE_READ_ONLY);
            }
            StructStat actual = Os.fstat(handle.getFileDescriptor());
            if (expected.st_dev != actual.st_dev || expected.st_ino != actual.st_ino)
                return visible;
            String alias = view.descriptorPath(root, handle.getFd());
            StructStat viaAlias = Os.stat(alias);
            if (viaAlias.st_dev != actual.st_dev || viaAlias.st_ino != actual.st_ino)
                return visible;
            if (!handles.containsKey(target)) {
                handles.put(target, handle);
                LaunchLog.record("Files: directory handle ready, external=" + root.startsWith(view.external + "/"));
            }
            return view.descriptorPath(visible, handle.getFd());
        } catch (IOException | ErrnoException | SecurityException failure) {
            LaunchLog.record("Files: directory handle unavailable " + failure.getClass().getSimpleName());
            return visible;
        } finally {
            if (handle != null && handles.get(target) != handle) {
                try { handle.close(); } catch (IOException ignored) {}
            }
        }
    }
}
