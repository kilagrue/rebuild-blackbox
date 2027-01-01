package top.rebuild.blackbox_tester;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class TestLog {
    enum Kind { 动作, 意图, 信息, 提示, 警告, 报错 }

    static String start(int id, String name) {
        return String.format(Locale.ROOT, "### %02d\n\n[%s] 开始\n", id, name);
    }

    static String lines(Kind kind, String message, Date date) {
        String stamp = new SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.ROOT).format(date);
        StringBuilder result = new StringBuilder();
        for (String line : message.split("\\r\\n|[\\r\\n\\u2028\\u2029]")) {
            result.append('[').append(stamp).append("] ").append(kind)
                    .append("：｛").append(line).append("｝\n");
        }
        return result.toString();
    }

    static String end(String name) { return "[" + name + "] 结束\n\n\n"; }
}
