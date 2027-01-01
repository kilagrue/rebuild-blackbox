package top.rebuild.blackbox_tester;

import java.util.Date;
import java.util.TimeZone;

public class TestLogTest {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Date time = new Date(1704067200000L);
        String actual = TestLog.start(3, "选择目录");
        String expected = "### 03\n\n[选择目录] 开始\n";
        for (String label : new String[]{"动作", "意图", "信息", "提示", "警告", "报错"}) {
            actual += TestLog.lines(TestLog.Kind.valueOf(label), "第一行\r\n第二行\n", time);
            String prefix = "[2024.01.01 00:00:00] " + label + "：｛";
            expected += prefix + "第一行｝\n" + prefix + "第二行｝\n";
        }
        actual += TestLog.end("选择目录") + TestLog.start(20, "路径");
        expected += "[选择目录] 结束\n\n\n### 20\n\n[路径] 开始\n";
        if (!actual.equals(expected)) throw new AssertionError(actual);
        System.out.println("TestLogTest passed");
    }
}
