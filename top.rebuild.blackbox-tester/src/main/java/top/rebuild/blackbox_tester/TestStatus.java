package top.rebuild.blackbox_tester;

enum TestStatus {
    未测试(0xFF353A40), 运行中(0xFFFFFFFF), 有警告(0xFFFFD600),
    有报错(0xFFF03240), 完全正常(0xFF16B85B);

    final int color;

    TestStatus(int color) { this.color = color; }

    TestStatus record(TestLog.Kind kind) {
        if (kind == TestLog.Kind.报错) return 有报错;
        if (kind == TestLog.Kind.警告 && this != 有报错) return 有警告;
        return this;
    }

    TestStatus finish(boolean cancelled) {
        if (this != 运行中) return this;
        return cancelled ? 未测试 : 完全正常;
    }
}
