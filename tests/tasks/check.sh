#!/bin/sh
# Exercise the real task pruning, snapshot and restore code with a synthetic AMS.
set -eu
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
src=Bcore/src/main/java/top/niunaijun/blackbox/core/system/am
sed '/^package /d; /^import android/d; s/public class TaskRecord/class TaskRecord/' "$src/TaskRecord.java" >"$out/TaskRecord.java"
sed '$d' tests/tasks/Tasks.java >"$out/Tasks.java"
sed -n '/^    private ActivityManager.AppTask systemTask(/,$p' "$src/ActivityStack.java" >>"$out/Tasks.java"
javac -d "$out" "$out/"*.java
java -ea -cp "$out" Tasks
javac -d "$out" Bcore/src/main/java/top/niunaijun/blackbox/core/BallPosition.java tests/tasks/BallPositionTest.java
java -ea -cp "$out" top.niunaijun.blackbox.core.BallPositionTest
sed '$d' tests/tasks/Processes.java >"$out/Processes.java"
sed -n '/^    public boolean stopInstance(/,/^    }$/p' "$src/../BProcessManagerService.java" >>"$out/Processes.java"
echo '}' >>"$out/Processes.java"
javac -d "$out" "$out/Processes.java"
java -ea -cp "$out" Processes
