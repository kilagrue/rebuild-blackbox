#!/bin/sh
set -eu
out=$(mktemp -d)
root="$out/私有 目录"
mkdir "$root" "$out/dest"
src=top.rebuild.blackbox-tester/src/main
cc -Wall -Wextra -Werror -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" "$src/cpp/probe.c" -o "$out/libbbprobe.so"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$out" "$src/java/top/rebuild/blackbox_tester/NativeProbe.java" tests/native/ProbeTest.java Bcore/src/main/java/top/niunaijun/blackbox/storage/VirtualPaths.java
"$JAVA_HOME/bin/java" -Xcheck:jni -Djava.library.path="$out" -cp "$out" top.rebuild.blackbox_tester.ProbeTest "$root" 9<"$root" 8<"$out/dest"
