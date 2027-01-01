package top.niunaijun.blackbox.fake.frameworks;

import android.content.pm.ActivityInfo;
import android.content.pm.ResolveInfo;
import java.util.List;

final class LaunchEntry {
    private LaunchEntry() {}

    // Preserve resolver priority among usable entries, including icon aliases.
    static ActivityInfo select(String packageName, List<ResolveInfo> matches) {
        if (matches == null) return null;
        for (ResolveInfo match : matches) {
            ActivityInfo info = match == null ? null : match.activityInfo;
            if (info == null || !info.enabled || !info.exported || info.name == null
                    || !packageName.equals(info.packageName) || info.applicationInfo == null
                    || !info.applicationInfo.enabled) continue;
            return info;
        }
        return null;
    }
}
