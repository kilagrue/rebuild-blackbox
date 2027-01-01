package top.niunaijun.blackbox.fake.service;

import android.os.IInterface;
import java.io.File;
import black.android.os.storage.BRStorageVolume;
import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.storage.VirtualPaths;
import android.os.storage.StorageVolume;

import java.lang.reflect.Method;

import black.android.os.BRServiceManager;
import black.android.os.mount.BRIMountServiceStub;
import black.android.os.storage.BRIStorageManagerStub;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.utils.compat.BuildCompat;

/**
 * Created by Milk on 4/10/21.
 * * ∧＿∧
 * (`･ω･∥
 * 丶　つ０
 * しーＪ
 * 此处无Bug
 */
public class IStorageManagerProxy extends BinderInvocationStub {

    public IStorageManagerProxy() {
        super(BRServiceManager.get().getService("mount"));
    }

    @Override
    protected Object getWho() {
        IInterface mount;
        if (BuildCompat.isOreo()) {
            mount = BRIStorageManagerStub.get().asInterface(BRServiceManager.get().getService("mount"));
        } else {
            mount = BRIMountServiceStub.get().asInterface(BRServiceManager.get().getService("mount"));
        }
        return mount;
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        replaceSystemService("mount");
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    // Change only the guest's parcelled copy, after IO routing is installed.
    private static StorageVolume[] present(StorageVolume[] volumes) {
        VirtualPaths view = IOCore.get().paths();
        if (view != null && volumes != null) {
            File logical = new File(view.external);
            for (StorageVolume volume : volumes) {
                BRStorageVolume.get(volume)._set_mPath(logical);
                if (BuildCompat.isPie()) BRStorageVolume.get(volume)._set_mInternalPath(logical);
            }
        }
        return volumes;
    }

    @ProxyMethod("getVolumeList")
    public static class GetVolumeList extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (args == null) {
                StorageVolume[] volumeList = BlackBoxCore.getBStorageManager().getVolumeList(BActivityThread.getBUid(), null, 0, BActivityThread.getUserId());
                if (volumeList == null) {
                    return present((StorageVolume[]) method.invoke(who, args));
                }
                return present(volumeList);
            }
            try {
                int uid = (int) args[0];
                String packageName = (String) args[1];
                int flags = (int) args[2];
                StorageVolume[] volumeList = BlackBoxCore.getBStorageManager().getVolumeList(uid, packageName, flags, BActivityThread.getUserId());
                if (volumeList == null) {
                    return present((StorageVolume[]) method.invoke(who, args));
                }
                return present(volumeList);
            } catch (Throwable t) {
                return present((StorageVolume[]) method.invoke(who, args));
            }
        }
    }

    @ProxyMethod("mkdirs")
    public static class mkdirs extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            VirtualPaths view = IOCore.get().paths();
            if (view != null && args != null && args.length >= 2 && args[1] instanceof String) {
                String path = (String) args[1];
                String target = view.backing(path);
                if (!path.equals(target)) {
                    File dir = new File(target);
                    if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
                        if (method.getReturnType() == int.class) return -1;
                        throw new IllegalStateException("Cannot create virtual directory");
                    }
                }
            }
            return 0;
        }
    }
}
