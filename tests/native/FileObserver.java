package android.os;

// Framework signature fixture for the desktop JVM. No implementation in Java.
public class FileObserver {
    public static class ObserverThread {
        public native void startWatching(int fd, String[] paths, int mask, int[] descriptors);
    }
}
