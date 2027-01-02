package top.niunaijun.blackbox.fake.delegate;

import top.niunaijun.blackbox.core.LaunchLog;
import top.niunaijun.blackbox.core.TaskBall;
import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.ContextWrapper;
import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.storage.VirtualPaths;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.util.Log;

import java.lang.reflect.Field;

import black.android.app.BRActivity;
import black.android.app.BRActivityThread;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.HookManager;
import top.niunaijun.blackbox.fake.hook.IInjectHook;
import top.niunaijun.blackbox.fake.service.HCallbackProxy;
import top.niunaijun.blackbox.fake.service.IActivityClientProxy;
import top.niunaijun.blackbox.utils.HackAppUtils;
import top.niunaijun.blackbox.utils.compat.ActivityCompat;
import top.niunaijun.blackbox.utils.compat.ActivityManagerCompat;
import top.niunaijun.blackbox.utils.compat.ContextCompat;

public final class AppInstrumentation extends BaseInstrumentationDelegate implements IInjectHook {

    private static final String TAG = AppInstrumentation.class.getSimpleName();

    private static AppInstrumentation sAppInstrumentation;

    public static AppInstrumentation get() {
        if (sAppInstrumentation == null) {
            synchronized (AppInstrumentation.class) {
                if (sAppInstrumentation == null) {
                    sAppInstrumentation = new AppInstrumentation();
                }
            }
        }
        return sAppInstrumentation;
    }

    public AppInstrumentation() {
    }

    @Override
    public void injectHook() {
        try {
            Instrumentation mInstrumentation = getCurrInstrumentation();
            if (mInstrumentation == this || checkInstrumentation(mInstrumentation))
                return;
            mBaseInstrumentation = (Instrumentation) mInstrumentation;
            BRActivityThread.get(BlackBoxCore.mainThread())._set_mInstrumentation(this);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private Instrumentation getCurrInstrumentation() {
        Object currentActivityThread = BlackBoxCore.mainThread();
        return BRActivityThread.get(currentActivityThread).mInstrumentation();
    }

    @Override
    public boolean isBadEnv() {
        return !checkInstrumentation(getCurrInstrumentation());
    }

    private boolean checkInstrumentation(Instrumentation instrumentation) {
        if (instrumentation instanceof AppInstrumentation) {
            return true;
        }
        Class<?> clazz = instrumentation.getClass();
        if (Instrumentation.class.equals(clazz)) {
            return false;
        }
        do {
            assert clazz != null;
            Field[] fields = clazz.getDeclaredFields();
            for (Field field : fields) {
                if (Instrumentation.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    try {
                        Object obj = field.get(instrumentation);
                        if ((obj instanceof AppInstrumentation)) {
                            return true;
                        }
                    } catch (Exception e) {
                        return false;
                    }
                }
            }
            clazz = clazz.getSuperclass();
        } while (!Instrumentation.class.equals(clazz));
        return false;
    }

    private void checkHCallback() {
        HookManager.get().checkEnv(HCallbackProxy.class);
    }

    @Override public void callActivityOnResume(Activity activity) {
        super.callActivityOnResume(activity);
        trace(activity, "resume");
        TaskBall.attach(activity);
    }

    private void trace(Activity a, String event) {
        LaunchLog.record("Activity " + event + " user=" + BActivityThread.getUserId()
                + " pkg=" + BActivityThread.getAppPackageName() + " task=" + a.getTaskId()
                + " page=" + a.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(a))
                + " finishing=" + a.isFinishing() + " config=" + a.isChangingConfigurations());
    }

    @Override public void callActivityOnPause(Activity a) {
        TaskBall.detach(a);
        super.callActivityOnPause(a);
        trace(a, "pause");
    }

    @Override public void callActivityOnStop(Activity a) {
        super.callActivityOnStop(a);
        trace(a, "stop");
    }

    @Override public void callActivityOnDestroy(Activity a) {
        super.callActivityOnDestroy(a);
        trace(a, "destroy");
    }
    private void checkActivity(Activity activity) {
        LaunchLog.record("callActivityOnCreate: " + activity.getClass().getName());
        StartupProbe.start(activity);
        Log.d(TAG, "callActivityOnCreate: " + activity.getClass().getName());
        HackAppUtils.enableQQLogOutput(activity.getPackageName(), activity.getClassLoader());
        checkHCallback();
        HookManager.get().checkEnv(IActivityClientProxy.class);
        ActivityInfo info = BRActivity.get(activity).mActivityInfo();
        ContextCompat.fix(activity);
        VirtualPaths view = IOCore.get().paths();
        if (view != null && view.wrapsFiles()) {
            // Activity delegates files queries to its own base, not Application.
            Context base = activity.getBaseContext();
            if (base != null && !(base instanceof WebDirectoryContext)) {
                try {
                    Field field = ContextWrapper.class.getDeclaredField("mBase");
                    field.setAccessible(true);
                    Context wrapped = WebDirectoryContext.wrap(base);
                    if (wrapped != base && field.get(activity) == base) {
                        field.set(activity, wrapped);
                        LaunchLog.record("Activity: native files context installed");
                    } else {
                        LaunchLog.record("Activity: native files context skipped");
                    }
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    LaunchLog.record("Activity: native files context unavailable", failure);
                }
            }
        }
        ActivityCompat.fix(activity);
        if (info.theme != 0) {
            activity.getTheme().applyStyle(info.theme, true);
        }
        ActivityManagerCompat.setActivityOrientation(activity, info.screenOrientation);
    }

    @Override
    public Application newApplication(ClassLoader cl, String className, Context context) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        ContextCompat.fix(context);
        LaunchLog.record("Bind: prepare Application " + className);
        BActivityThread.currentActivityThread().loadXposed(context);
        LaunchLog.record("Bind: instantiate and attach Application");
        try {
            return super.newApplication(cl, className, WebDirectoryContext.wrap(context));
        } catch (Throwable failure) {
            // Capture the original cause before LoadedApk and reflection wrap it.
            LaunchLog.record("Bind: Application instantiation or attach failed", failure);
            throw failure;
        }
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle, PersistableBundle persistentState) {
        checkActivity(activity);
        super.callActivityOnCreate(activity, icicle, persistentState);
        trace(activity, "create");
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle) {
        checkActivity(activity);
        super.callActivityOnCreate(activity, icicle);
        trace(activity, "create");
    }

    @Override
    public void callApplicationOnCreate(Application app) {
        checkHCallback();
        super.callApplicationOnCreate(app);
    }

    public Activity newActivity(ClassLoader cl, String className, Intent intent) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        try {
            return super.newActivity(cl, className, intent);
        } catch (ClassNotFoundException e) {
            return mBaseInstrumentation.newActivity(cl, className, intent);
        }
    }
}
