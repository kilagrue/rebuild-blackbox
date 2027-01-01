package top.niunaijun.blackboxa.view.setting;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Read selected fields from AOSP debuggerd/proto/tombstone.proto (API 31+).
 * Never export registers, memory dumps, open descriptors or embedded logs. */
public final class NativeTrace {
    private static final int LIMIT = 8 * 1024 * 1024;

    private static long number(ByteBuffer b) throws IOException {
        long n = 0;
        for (int shift = 0; shift < 64 && b.hasRemaining(); shift += 7) {
            int v = b.get() & 255;
            n |= (long)(v & 127) << shift;
            if (v < 128) return n;
        }
        throw new IOException("Invalid varint");
    }

    private static ByteBuffer take(ByteBuffer b, long size) throws IOException {
        if (size < 0 || size > b.remaining()) throw new IOException("Invalid field size");
        ByteBuffer part = b.slice();
        part.limit((int)size);
        b.position(b.position() + (int)size);
        return part;
    }

    private static class Fields {
        final ByteBuffer data;
        int tag;
        long value;
        ByteBuffer bytes;

        Fields(ByteBuffer data) { this.data = data; }

        boolean next() throws IOException {
            if (!data.hasRemaining()) return false;
            tag = (int)number(data);
            if (tag < 8) throw new IOException("Invalid tag");
            switch (tag & 7) {
                case 0: value = number(data); break;
                case 1: take(data, 8); break;
                case 2: bytes = take(data, number(data)); break;
                case 5: take(data, 4); break;
                default: throw new IOException("Invalid wire type");
            }
            return true;
        }

        String text(int max) {
            return new String(bytes.array(), bytes.arrayOffset(), Math.min(max, bytes.remaining()),
                    StandardCharsets.UTF_8).replace('\u0000', ' ');
        }
    }

    public static String read(InputStream input, int expectedPid) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] block = new byte[8192];
        int n;
        while ((n = input.read(block)) != -1) {
            if (buf.size() + n > LIMIT) throw new IOException("Trace exceeds 8 MiB");
            buf.write(block, 0, n);
        }
        ByteBuffer raw = ByteBuffer.wrap(buf.toByteArray());
        Fields top = new Fields(raw.duplicate());
        long pid = 0, tid = 0;
        String signal = "", abort = "", cause = "";
        while (top.next()) {
            switch (top.tag) {
                case 40: pid = top.value; break;
                case 48: tid = top.value; break;
                case 82:
                    Fields sig = new Fields(top.bytes);
                    while (sig.next()) if (sig.tag == 18) signal = sig.text(64);
                    break;
                case 114: abort = top.text(4096); break;
                case 122:
                    Fields why = new Fields(top.bytes);
                    while (why.next()) if (why.tag == 10) cause = why.text(1024);
                    break;
            }
        }
        if (pid != expectedPid || tid <= 0) throw new IOException("Missing or mismatched pid/tid");
        StringBuilder out = new StringBuilder("Native crash pid=" + pid + " tid=" + tid + " " + signal + "\n");
        if (!abort.isEmpty()) out.append("Abort message: ").append(abort).append('\n');
        if (!cause.isEmpty()) out.append("Cause: ").append(cause).append('\n');
        Fields entries = new Fields(raw);
        while (entries.next()) {
            if (entries.tag != 130) continue;
            Fields entry = new Fields(entries.bytes);
            long key = 0;
            ByteBuffer thread = null;
            while (entry.next()) {
                if (entry.tag == 8) key = entry.value;
                if (entry.tag == 18) thread = entry.bytes;
            }
            if (key != tid || thread == null) continue;
            Fields fields = new Fields(thread);
            int index = 0;
            while (index < 32 && fields.next()) {
                if (fields.tag != 34) continue;
                Fields frame = new Fields(fields.bytes);
                String lib = "?", fn = "";
                long pc = 0, offset = 0;
                while (frame.next()) {
                    if (frame.tag == 8) pc = frame.value;
                    if (frame.tag == 34) fn = frame.text(320);
                    if (frame.tag == 40) offset = frame.value;
                    if (frame.tag == 50) lib = frame.text(1024);
                }
                out.append('#').append(index++).append(" pc ").append(Long.toHexString(pc))
                        .append(' ').append(lib.substring(lib.lastIndexOf('/') + 1));
                if (!fn.isEmpty()) out.append(' ').append(fn).append('+').append(offset);
                out.append('\n');
            }
            break;
        }
        return out.toString();
    }
}
