package top.rebuild.blackbox_tester;

import static top.rebuild.blackbox_tester.TestStatus.*;
import static top.rebuild.blackbox_tester.TestLog.Kind.*;

public class TestStatusTest {
    private static void check(TestStatus expected, TestStatus actual) {
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }

    public static void main(String[] args) {
        check(未测试, 运行中.record(提示).finish(true));
        check(完全正常, 运行中.record(动作).record(意图).record(信息).finish(false));
        check(有警告, 运行中.record(警告).record(信息).finish(false));
        check(有报错, 运行中.record(警告).record(报错).record(警告).finish(false));
        check(有报错, 运行中.record(报错).finish(true));
        check(完全正常, 运行中.finish(false));
        System.out.println("TestStatusTest passed");
    }
}
