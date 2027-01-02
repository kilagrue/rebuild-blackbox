package top.niunaijun.blackbox.core;


import android.os.Process;
import android.database.sqlite.SQLiteDatabase;
import top.niunaijun.blackbox.storage.DatabasePaths;

import androidx.annotation.Keep;

import java.io.File;
import java.util.List;

import dalvik.system.DexFile;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.utils.compat.DexFileCompat;

import static top.niunaijun.blackbox.core.env.BEnvironment.EMPTY_JAR;

/**
 * Created by Milk on 4/9/21.
 * * ∧＿∧
 * (`･ω･∥
 * 丶　つ０
 * しーＪ
 * 此处无Bug
 */
public class NativeCore {
    public static final String TAG = "NativeCore";

    static {
        new File("");
        System.loadLibrary("blackbox");
    }

    public static native void init(int apiLevel);

    private static int watchReports;

    private static String watchBinding(int code) {
        switch (code) {
            case 1: return "registered";
            case -1: return "class-unavailable";
            case -2: return "registration-failed";
            default: return "method-unavailable";
        }
    }

    @Keep
    private static synchronized void watchStatus(int kind, int wd, int error) {
        if (kind == 0) {
            LaunchLog.record("FileObserver: batch=" + watchBinding(wd) + " single=" + watchBinding(error));
        } else if (watchReports++ < 24) {
            LaunchLog.record("FileObserver: " + (kind == 1 ? "single" : "batch")
                    + " wd=" + wd + " errno=" + error);
        }
    }

    public static native void enableIO();
    public static native int mapLibcFiles(String[] roots);


    public static native void hideXposed();

    public static void dumpDex(ClassLoader classLoader, String packageName) {
        List<Long> cookies = DexFileCompat.getCookies(classLoader);
        for (Long cookie : cookies) {
            if (cookie == 0)
                continue;
//            File file = new File(BlackBoxCore.get().getDexDumpDir(), packageName);
//            FileUtils.mkdirs(file);
//            dumpDex(cookie, file.getAbsolutePath());
        }
    }

    @Keep
    public static int getCallingUid(int origCallingUid) {
        // 系统uid
        if (origCallingUid > 0 && origCallingUid < Process.FIRST_APPLICATION_UID)
            return origCallingUid;
        // 非用户应用
        if (origCallingUid > Process.LAST_APPLICATION_UID)
            return origCallingUid;

        if (origCallingUid == BlackBoxCore.getHostUid()) {
//            Log.d(TAG, "origCallingUid: " + origCallingUid + " => " + BActivityThread.getCallingBUid());
            return BActivityThread.getCallingBUid();
        }
        return origCallingUid;
    }

    @Keep
    public static String redirectPath(String path) {
        return IOCore.get().redirectPath(path);
    }

    @Keep
    public static String databasePath(String path, int flags) {
        boolean create = (flags & SQLiteDatabase.CREATE_IF_NECESSARY) != 0
                && (flags & SQLiteDatabase.OPEN_READONLY) == 0;
        return DatabasePaths.resolve(IOCore.get().paths(), path, create);
    }

    @Keep
    public static String logicalPath(String path) {
        return IOCore.get().logicalPath(path);
    }

    @Keep
    public static File redirectPath(File path) {
        return IOCore.get().redirectPath(path);
    }

    @Keep
    public static long[] loadEmptyDex() {
        try {
            DexFile dexFile = new DexFile(EMPTY_JAR);
            List<Long> cookies = DexFileCompat.getCookies(dexFile);
            long[] longs = new long[cookies.size()];
            for (int i = 0; i < cookies.size(); i++) {
                longs[i] = cookies.get(i);
            }
            return longs;
        } catch (Exception e) {
            e.printStackTrace();
        }
        return new long[]{};
    }
}
