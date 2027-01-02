package top.niunaijun.blackbox.core;

import android.annotation.SuppressLint;
import android.content.Context;
import black.android.content.pm.BRApplicationInfoN;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import top.niunaijun.blackbox.storage.VirtualPaths;
import android.os.Process;
import android.text.TextUtils;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.utils.FileUtils;
import top.niunaijun.blackbox.utils.TrieTree;

/**
 * Created by Milk on 4/9/21.
 * * ∧＿∧
 * (`･ω･∥
 * 丶　つ０
 * しーＪ
 * 此处无Bug
 */
@SuppressLint("SdCardPath")
public class IOCore {
    public static final String TAG = "IOCore";

    private static final IOCore sIOCore = new IOCore();
    private static final TrieTree mTrieTree = new TrieTree();
    private static final TrieTree sBlackTree = new TrieTree();
    private final Map<String, String> mRedirectMap = new LinkedHashMap<>();

    private static final Map<String, Map<String, String>> sCachePackageRedirect = new HashMap<>();

    public static IOCore get() {
        return sIOCore;
    }

    // /data/data/com.google/  ----->  /data/data/com.virtual/data/com.google/
    public void addRedirect(String origPath, String redirectPath) {
        if (TextUtils.isEmpty(origPath) || TextUtils.isEmpty(redirectPath) || mRedirectMap.get(origPath) != null)
            return;
        //Add the key to TrieTree
        mTrieTree.add(origPath);
        mRedirectMap.put(origPath, redirectPath);
        File redirectFile = new File(redirectPath);
        if (!redirectFile.exists()) {
            FileUtils.mkdirs(redirectPath);
        }
    }

    public void addBlackRedirect(String path) {
        if (!TextUtils.isEmpty(path)) sBlackTree.add(path);
    }

    private volatile VirtualPaths paths;

    public VirtualPaths paths() { return paths; }

    public String logicalPath(String path) {
        VirtualPaths view = paths;
        return view == null ? path : view.present(path);
    }

    public void presentDataDirs(ApplicationInfo info) {
        VirtualPaths view = paths;
        if (view == null || info == null || !view.packageName.equals(info.packageName)) return;
        info.dataDir = view.present(info.dataDir, VirtualPaths.Mode.INFO);
        if (Build.VERSION.SDK_INT >= 24) {
            info.deviceProtectedDataDir = view.present(info.deviceProtectedDataDir, VirtualPaths.Mode.INFO);
            if (BRApplicationInfoN.get(info)._check_credentialProtectedDataDir() != null)
                BRApplicationInfoN.get(info)._set_credentialProtectedDataDir(info.dataDir);
            if (BRApplicationInfoN.get(info)._check_credentialEncryptedDataDir() != null)
                BRApplicationInfoN.get(info)._set_credentialEncryptedDataDir(info.dataDir);
            if (BRApplicationInfoN.get(info)._check_deviceEncryptedDataDir() != null)
                BRApplicationInfoN.get(info)._set_deviceEncryptedDataDir(info.deviceProtectedDataDir);
        }
    }

    public String redirectPath(String path) {
        VirtualPaths view = paths;
        if (view == null || TextUtils.isEmpty(path)) return redirectPath(path, mRedirectMap);
        String target = view.backing(path);
        return target.equals(path) ? redirectPath(path, mRedirectMap) : target;
    }

    public File redirectPath(File path) {
        if (path == null)
            return null;
        String pathStr = path.getAbsolutePath();
        return new File(redirectPath(pathStr));
    }

    public String redirectPath(String path, Map<String, String> rule) {
        if (TextUtils.isEmpty(path))
            return path;

        return mTrieTree.redirect(path, rule, sBlackTree);
    }

    public File redirectPath(File path, Map<String, String> rule) {
        if (path == null)
            return null;
        String pathStr = path.getAbsolutePath();
        return new File(redirectPath(pathStr, rule));
    }

    // 由于正常情况Application已完成重定向，以下重定向是怕代码写死。
    public void enableRedirect(Context context) {
        Map<String, String> rule = new LinkedHashMap<>();
        Set<String> blackRule = new HashSet<>();
        String packageName = context.getPackageName();

        VirtualPaths view;
        try {
            ApplicationInfo info = context.getApplicationInfo();
            String external = BEnvironment.getExternalUserDir(BActivityThread.getUserId()).getAbsolutePath();
            VirtualPaths.Mode compat = VirtualPaths.Mode.parse(BlackBoxCore.get().privatePathMode(packageName));
            LaunchLog.record("Bind: native private paths=" + compat);
            view = new VirtualPaths(BlackBoxCore.getHostUserId(), packageName, external, info.dataDir,
                    Build.VERSION.SDK_INT >= 24 ? info.deviceProtectedDataDir : null, info.nativeLibraryDir, compat);
            view.addRules(rule);
            File downloads = new File(external, "Download");
            if (!downloads.isDirectory() && !downloads.mkdirs() && !downloads.isDirectory()) {
                android.util.Log.w(TAG, "Cannot create virtual Download directory");
            }
            blackRule.add(BEnvironment.getVirtualRoot().getAbsolutePath());
            blackRule.add(BEnvironment.getExternalVirtualRoot().getAbsolutePath());
            if (BlackBoxCore.get().isHideRoot()) {
                hideRoot(rule);
            }
            proc(rule);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot prepare virtual storage", e);
        }
        for (String key : rule.keySet()) {
            get().addRedirect(key, rule.get(key));
        }
        for (String s : blackRule) {
            get().addBlackRedirect(s);
        }
        // Native callbacks can start as soon as the first method is registered.
        // Publish a complete mapping before any of them resolve directory handles.
        paths = view;
        NativeCore.enableIO();
        if (view.mode == VirtualPaths.Mode.LIBC_FILES) {
            String ext = view.external + "/Android/data/" + packageName + "/files";
            String ce = view.data + "/files";
            int count = NativeCore.mapLibcFiles(new String[]{ce, view.backing(ce),
                    "/data/data/" + packageName + "/files", view.backing(ce), ext, view.backing(ext)});
            LaunchLog.record("libc files: registered=" + count);
        }
    }

    private void hideRoot(Map<String, String> rule) {
        rule.put("/system/app/Superuser.apk", "/system/app/Superuser.apk-fake");
        rule.put("/sbin/su", "/sbin/su-fake");
        rule.put("/system/bin/su", "/system/bin/su-fake");
        rule.put("/system/xbin/su", "/system/xbin/su-fake");
        rule.put("/data/local/xbin/su", "/data/local/xbin/su-fake");
        rule.put("/data/local/bin/su", "/data/local/bin/su-fake");
        rule.put("/system/sd/xbin/su", "/system/sd/xbin/su-fake");
        rule.put("/system/bin/failsafe/su", "/system/bin/failsafe/su-fake");
        rule.put("/data/local/su", "/data/local/su-fake");
        rule.put("/su/bin/su", "/su/bin/su-fake");
    }

    private void proc(Map<String, String> rule) {
        int appPid = BActivityThread.getAppPid();
        int pid = Process.myPid();
        String selfProc = "/proc/self/";
        String proc = "/proc/" + pid + "/";

        String cmdline = new File(BEnvironment.getProcDir(appPid), "cmdline").getAbsolutePath();
        rule.put(proc + "cmdline", cmdline);
        rule.put(selfProc + "cmdline", cmdline);
    }
}
