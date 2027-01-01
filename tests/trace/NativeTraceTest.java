import java.io.*;
import java.nio.charset.StandardCharsets;
import top.niunaijun.blackboxa.view.setting.NativeTrace;

public class NativeTraceTest {
    static byte[] join(byte[]... fields) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        for (byte[] field : fields) buf.write(field);
        return buf.toByteArray();
    }

    static byte[] varint(int n) {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        while (n >= 128) { buf.write(128 | (n & 127)); n >>>= 7; }
        buf.write(n);
        return buf.toByteArray();
    }

    static byte[] field(int id, Object value) throws IOException {
        if (value instanceof Integer) return join(varint(id << 3), varint((int)value));
        byte[] data = value instanceof String ? value.toString().getBytes(StandardCharsets.UTF_8) : (byte[])value;
        return join(varint((id << 3) | 2), varint(data.length), data);
    }

    static byte[] thread(int id, String symbol) throws IOException {
        byte[] frame = join(field(1, 4660), field(4, symbol), field(5, 42), field(6, "/private/libexample.so"));
        return field(16, join(field(1, id), field(2, join(field(4, frame), field(5, "ignored")))));
    }

    static void reject(byte[] bytes, int pid) throws IOException {
        try {
            NativeTrace.read(new ByteArrayInputStream(bytes), pid);
            throw new AssertionError("accepted invalid trace");
        } catch (IOException expected) {}
    }

    public static void main(String[] args) throws IOException {
        byte[] trace = join(thread(44, "worker"), thread(45, "fail"), field(5, 17608), field(6, 45),
                field(10, field(2, "SIGABRT")), field(14, "测试"), field(15, field(1, "example")),
                field(18, "ignored"));
        String out = NativeTrace.read(new ByteArrayInputStream(trace), 17608);
        if (!out.equals("Native crash pid=17608 tid=45 SIGABRT\nAbort message: 测试\nCause: example\n#0 pc 1234 libexample.so fail+42\n"))
            throw new AssertionError(out);
        reject(trace, 1);
        reject(java.util.Arrays.copyOf(trace, trace.length - 1), 17608);
        reject(new byte[]{(byte)128}, 17608);
        System.out.println("NativeTraceTest passed");
    }
}
