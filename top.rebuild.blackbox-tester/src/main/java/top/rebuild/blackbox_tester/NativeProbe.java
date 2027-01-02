package top.rebuild.blackbox_tester;

import java.io.IOException;

final class NativeProbe {
    static { System.loadLibrary("bbprobe"); }
    static native void run(String path, int borrowed, String marker) throws IOException;
}
