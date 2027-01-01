package top.niunaijun.blackbox.fake.frameworks;

import android.content.pm.*;
import java.util.Arrays;

public class LaunchEntryTest {
    static ResolveInfo entry(String name, boolean enabled) {
        ResolveInfo result = new ResolveInfo();
        ActivityInfo info = result.activityInfo = new ActivityInfo();
        info.applicationInfo = new ApplicationInfo();
        info.name = name;
        info.packageName = "bin.mt.plus";
        info.targetActivity = "bin.mt.plus.Main";
        info.enabled = enabled;
        info.exported = true;
        return result;
    }

    public static void main(String[] args) {
        ResolveInfo a = entry("bin.mt.plus.MainNoBgIcon", false);
        ResolveInfo b = entry("bin.mt.plus.MainDarkIcon", false);
        ResolveInfo c = entry("bin.mt.plus.MainLightIcon", true);
        if (LaunchEntry.select("bin.mt.plus", Arrays.asList(a,b,c)) != c.activityInfo)
            throw new AssertionError("launcher alias");
        if (LaunchEntry.select("bin.mt.plus", Arrays.asList(null,new ResolveInfo(),a,b)) != null)
            throw new AssertionError("no enabled candidate");
        a.activityInfo.enabled = true;
        a.activityInfo.targetActivity = null;
        if (LaunchEntry.select("bin.mt.plus", Arrays.asList(a,c)) != a.activityInfo)
            throw new AssertionError("normal activity priority");
        a.activityInfo.exported = false;
        c.activityInfo.applicationInfo.enabled = false;
        if (LaunchEntry.select("bin.mt.plus", Arrays.asList(a,c)) != null)
            throw new AssertionError("private or disabled application");
        System.out.println("LaunchEntryTest passed");
    }
}
