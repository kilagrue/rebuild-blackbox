package top.niunaijun.blackbox.utils.compat;

import android.content.Context;
import java.io.File;
import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.storage.VirtualPaths;
import android.content.ContextWrapper;

import black.android.app.BRContextImpl;
import black.android.app.BRContextImplKitkat;
import black.android.content.BRAttributionSource;
import black.android.content.BRContentResolver;
import top.niunaijun.blackbox.BlackBoxCore;

/**
 * Created by Milk on 3/31/21.
 * * ∧＿∧
 * (`･ω･∥
 * 丶　つ０
 * しーＪ
 * 此处无Bug
 */
public class ContextCompat {
    public static final String TAG = "ContextCompat";

    // ContentResolver may reuse its Context's source across requests. Never edit it
    // in place or rewrite downstream attribution. Use the actual host Context for
    // direct provider calls made by this process.
    public static Object providerSource(Object source) {
        if (source == null || !BuildCompat.isS()
                || !"android.content.AttributionSource".equals(source.getClass().getName()))
            return source;
        if (BRAttributionSource.get(source).getNext() != null) return source;
        Context host = BlackBoxCore.getContext();
        for (int depth = 0; host instanceof ContextWrapper && depth < 10; depth++)
            host = ((ContextWrapper) host).getBaseContext();
        if (host == null || host instanceof ContextWrapper) return source;
        Object actual = BRContextImpl.get(host).getAttributionSource();
        return actual != null ? actual : source;
    }

    public static void fix(Context context) {
        try {
            int deep = 0;
            while (context instanceof ContextWrapper) {
                context = ((ContextWrapper) context).getBaseContext();
                deep++;
                if (deep >= 10) {
                    return;
                }
            }
            // Framework SQLite and ART can open paths directly in native code.
            VirtualPaths view = IOCore.get().paths();
            if (view != null && view.packageName.equals(context.getPackageName())) {
                String dir = android.os.Build.VERSION.SDK_INT >= 24 && context.isDeviceProtectedStorage()
                        ? view.device : view.data;
                File backing = new File(view.backing(dir));
                if (view.mode == VirtualPaths.Mode.FILES) {
                    File files = new File(backing, "files");
                    if (files.isDirectory() || files.mkdirs())
                        BRContextImpl.get(context)._set_mFilesDir(files);
                }
                if (view.mode == VirtualPaths.Mode.CACHE)
                    BRContextImpl.get(context)._set_mCacheDir(new File(backing, "cache"));
                BRContextImpl.get(context)._set_mDatabasesDir(new File(backing, "databases"));
                BRContextImpl.get(context)._set_mCodeCacheDir(new File(backing, "code_cache"));
            }
            BRContextImpl.get(context)._set_mPackageManager(null);
            try {
                context.getPackageManager();
            } catch (Throwable e) {
                e.printStackTrace();
            }

            // Android 12+ derives getOpPackageName() from the Context attribution
            // source. Swap only the guest Context's direct source before WebView
            // requests ClipboardManager. Never mutate a shared source or its chain.
            if (BuildCompat.isS() && view != null && view.packageName.equals(context.getPackageName())) {
                Object original = BRContextImpl.get(context).getAttributionSource();
                Object host = providerSource(original);
                if (host != null && host != original) {
                    BRContextImpl.get(context)._set_mAttributionSource(host);
                }
            }
            BRContextImpl.get(context)._set_mBasePackageName(BlackBoxCore.getHostPkg());
            BRContextImplKitkat.get(context)._set_mOpPackageName(BlackBoxCore.getHostPkg());
            BRContentResolver.get(context.getContentResolver())._set_mPackageName(BlackBoxCore.getHostPkg());

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
