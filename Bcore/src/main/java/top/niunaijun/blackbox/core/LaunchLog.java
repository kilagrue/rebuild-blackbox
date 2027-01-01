package top.niunaijun.blackbox.core;

import android.os.Process;
import android.util.Log;
import java.io.*;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Small private journal shared by the host and its guest processes. */
public final class LaunchLog {
    private static volatile File file;
    private static final int LIMIT = 128 * 1024;

    public static void init(File dir) {
        if (dir != null) file = new File(dir, "launch.log");
    }

    public static void record(String message) { record(message, null); }

    public static synchronized void record(String message, Throwable error) {
        if (file == null) return;
        try (RandomAccessFile out = new RandomAccessFile(file, "rw");
             FileLock lock = out.getChannel().lock()) {
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(new Date());
            String detail = error == null ? "" : "\n" + Log.getStackTraceString(error);
            if (detail.length() > 16000) detail = detail.substring(0, 16000) + "\n…";
            byte[] data = (stamp + " pid=" + Process.myPid() + " " + message + detail + "\n")
                    .getBytes(StandardCharsets.UTF_8);
            if (out.length() + data.length > LIMIT) {
                byte[] tail = new byte[LIMIT / 2];
                out.seek(out.length() - tail.length);
                out.readFully(tail);
                int start = 0;
                while (start < tail.length && tail[start++] != '\n') {}
                out.setLength(0);
                out.write(tail, start, tail.length - start);
            }
            out.seek(out.length());
            out.write(data);
        } catch (Exception e) {
            Log.w("BlackBoxLaunch", "Cannot append diagnostic log", e);
        }
    }

    public static synchronized long clear() throws IOException {
        if (file == null) throw new IOException("日志目录不可用");
        try (RandomAccessFile out = new RandomAccessFile(file, "rw");
             FileLock lock = out.getChannel().lock()) {
            out.setLength(0);
            return System.currentTimeMillis();
        }
    }

    public static synchronized String read() throws IOException {
        if (file == null) throw new IOException("日志目录不可用");
        if (!file.exists()) return "尚未记录分身启动，请先在黑盒中打开应用。";
        try (RandomAccessFile in = new RandomAccessFile(file, "r");
             FileLock lock = in.getChannel().lock(0, Long.MAX_VALUE, true)) {
            int size = (int) Math.min(in.length(), LIMIT);
            in.seek(in.length() - size);
            byte[] bytes = new byte[size];
            in.readFully(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
