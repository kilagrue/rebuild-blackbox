import top.niunaijun.blackbox.storage.VirtualPaths;
import java.util.Arrays;

public class NativePaths {
    static final String root = "/data/user/0/host/blackbox/data/user/3/sample";
    static final VirtualPaths paths = new VirtualPaths(0, "sample", "/disk", root, null, null);
    static String map(String path) { return paths.backing(path); }
    static native String[] watch(String[] paths);
    static native long zip(String path);
    static native int calls();
    static native void kernelWatch();
    static native int install();
    static native void close(int fd);

    public static void main(String[] args) {
        System.load(args[0]);
        int fd = install();
        try {
            int[] watches = {0, 0};
            new android.os.FileObserver.ObserverThread().startWatching(fd,
                    new String[]{"/tmp/missing-bb-" + java.util.UUID.randomUUID(), System.getProperty("java.io.tmpdir")},
                    0x300, watches);
            if (watches[0] != -1 || watches[1] < 1) throw new AssertionError(Arrays.toString(watches));
        } finally { close(fd); }
        String[] input = new String[1024];
        Arrays.fill(input, "/data/data/sample/目录");
        input[0] = "/sdcard/Download";
        input[1] = root;
        String[] copy = input.clone();
        String[] result = watch(input);
        if (!Arrays.equals(copy, input) || result == input || calls() != 1) throw new AssertionError();
        for (int i = 0; i < input.length; i++)
            if (!map(input[i]).equals(result[i])) throw new AssertionError(i);
        input[1023] = root.replace("/user/3/", "/user/4/");
        try { watch(input); throw new AssertionError(); } catch (SecurityException expected) {}
        try { zip(input[1023]); throw new AssertionError(); } catch (SecurityException expected) {}
        if (calls() != 1 || zip("/sdcard/test.zip") != 42 || calls() != 2) throw new AssertionError();
        kernelWatch();
        System.out.println("Native paths passed");
    }
}
