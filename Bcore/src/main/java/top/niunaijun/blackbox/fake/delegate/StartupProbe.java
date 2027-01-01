package top.niunaijun.blackbox.fake.delegate;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;

import java.lang.ref.WeakReference;
import java.util.Timer;
import java.util.TimerTask;

import top.niunaijun.blackbox.core.LaunchLog;

/** Bounded startup observations. No page contents, addresses or client replacement. */
final class StartupProbe {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Timer WATCH = new Timer("StartupProbe", true);
    private static int remaining = 3;

    static void start(Activity activity) {
        if (remaining <= 0) return;
        remaining--;
        WeakReference<Activity> ref = new WeakReference<>(activity);
        String name = activity.getClass().getName();
        for (int seconds : new int[]{2, 10}) {
            TimerTask timeout = new TimerTask() {
                @Override public void run() {
                    StringBuilder log = new StringBuilder(name).append(" main thread delayed at ")
                            .append(seconds).append("s");
                    StackTraceElement[] trace = Looper.getMainLooper().getThread().getStackTrace();
                    for (int i = 0; i < Math.min(trace.length, 24); i++)
                        log.append("\n  at ").append(trace[i]);
                    LaunchLog.record(log.toString());
                }
            };
            WATCH.schedule(timeout, seconds * 1000L + 1500);
            MAIN.postDelayed(() -> {
                Activity current = ref.get();
                try {
                    if (current == null || current.isDestroyed()) return;
                    View root = current.getWindow().peekDecorView();
                    StringBuilder log = new StringBuilder(name).append(" +").append(seconds)
                            .append("s focus=").append(current.hasWindowFocus());
                    if (root == null) log.append(" no decor");
                    else {
                        log.append(" drawnAt=").append(root.getDrawingTime())
                                .append(" hw=").append(root.isHardwareAccelerated());
                        new StartupProbe().inspect(root, log, 0);
                    }
                    LaunchLog.record(log.toString());
                } catch (RuntimeException | LinkageError error) {
                    LaunchLog.record("Window probe failed: " + error.getClass().getName());
                } finally {
                    timeout.cancel();
                }
            }, seconds * 1000L);
        }
    }

    private int budget = 256;

    private void inspect(View view, StringBuilder log, int depth) {
        if (--budget < 0 || depth > 32) return;
        if (view instanceof WebView) {
            WebView web = (WebView) view;
            String url = web.getUrl();
            String kind = url == null ? "empty" : url.startsWith("file:///android_asset/") ? "asset"
                    : url.startsWith("file:") ? "file" : url.startsWith("https:") ? "https"
                    : url.startsWith("http:") ? "http" : url.startsWith("about:blank") ? "blank" : "other";
            log.append(" WebView source=").append(kind).append(" progress=").append(web.getProgress())
                    .append(" contentHeight=").append(web.getContentHeight())
                    .append(" shown=").append(web.isShown()).append(" alpha=").append(web.getAlpha())
                    .append(" size=").append(web.getWidth()).append('x').append(web.getHeight());
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount() && budget > 0; i++)
                inspect(group.getChildAt(i), log, depth + 1);
        }
    }
}
