package top.niunaijun.blackbox.utils;

import android.content.ActivityNotFoundException;
import android.content.Intent;

public final class FilePicker {
    private FilePicker() {}

    public static boolean matches(Intent intent) {
        if (intent == null) return false;
        if (Intent.ACTION_CHOOSER.equals(intent.getAction())) {
            Object target = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (!(target instanceof Intent)) return false;
            intent = (Intent) target;
        }
        String action = intent.getAction();
        return Intent.ACTION_GET_CONTENT.equals(action)
                || Intent.ACTION_OPEN_DOCUMENT.equals(action)
                || Intent.ACTION_OPEN_DOCUMENT_TREE.equals(action)
                || Intent.ACTION_CREATE_DOCUMENT.equals(action)
                || "android.provider.action.PICK_IMAGES".equals(action);
    }

    public static boolean unavailable(Throwable failure) {
        // Reflection and Binder proxies can wrap the framework exception.
        for (int i = 0; failure != null && i < 8; i++, failure = failure.getCause()) {
            if (failure instanceof ActivityNotFoundException || failure instanceof SecurityException) {
                return true;
            }
        }
        return false;
    }
}
