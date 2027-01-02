package top.rebuild.blackbox_tester;

import java.io.IOException;

final class NativeProbe {
    static { System.loadLibrary("bbprobe"); }
    static native void run(String path, int borrowed, String marker) throws IOException;
    static native void files(String directory) throws IOException;
    static native void move(int source, int destination) throws IOException;
}
