package top.niunaijun.blackbox.fake.delegate;

import android.content.Context;
import android.content.ContextWrapper;
import java.io.File;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.core.LaunchLog;
import top.niunaijun.blackbox.storage.VirtualPaths;

final class WebDirectoryContext extends ContextWrapper {
    private final VirtualPaths paths;
    private final String suffix;

    static Context wrap(Context context) {
        VirtualPaths view = IOCore.get().paths();
        if (view == null || (view.mode != VirtualPaths.Mode.WEB_DIR && !view.wrapsFiles())
                || !view.packageName.equals(context.getPackageName())) return context;
        return new WebDirectoryContext(context, view);
    }

    private WebDirectoryContext(Context base, VirtualPaths view) {
        super(base);
        paths = view;
        suffix = BActivityThread.getUserId() + ":" + view.packageName + ":" + BActivityThread.getAppProcessName();
    }

    private File files(File original) {
        if (original == null || !paths.wrapsFiles()) return original;
        String input = original.getAbsolutePath();
        String mapped = paths.mode == VirtualPaths.Mode.FD_FILES
                ? DirectoryHandles.alias(paths, input) : paths.nativeFiles(input);
        return input.equals(mapped) ? original : new File(mapped);
    }

    @Override public File getFilesDir() {
        return files(super.getFilesDir());
    }

    @Override public File getExternalFilesDir(String type) {
        return files(super.getExternalFilesDir(type));
    }

    @Override public File[] getExternalFilesDirs(String type) {
        File[] original = super.getExternalFilesDirs(type);
        if (original == null || !paths.wrapsFiles()) return original;
        File[] result = original.clone();
        for (int i = 0; i < result.length; i++) result[i] = files(result[i]);
        return result;
    }

    @Override public File getDir(String name, int mode) {
        File original = super.getDir(name, mode);
        if (original == null) return null;
        String path = original.getAbsolutePath();
        String mapped = paths.applicationDir(path, name, suffix);
        if (path.equals(mapped)) return original;
        LaunchLog.record("WebView: Application.getDir mapped, suffix=" + !"webview".equals(name));
        return new File(mapped);
    }
}
