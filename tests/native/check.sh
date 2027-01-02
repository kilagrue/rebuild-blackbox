#!/bin/sh
set -eu
out=$(mktemp -d)
c++ -std=c++14 -shared -fPIC -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -IBcore/src/main/cpp tests/native/bridge.cpp -o "$out/bridge.so"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$out" Bcore/src/main/java/top/niunaijun/blackbox/storage/VirtualPaths.java tests/native/NativePaths.java tests/native/FileObserver.java
"$JAVA_HOME/bin/java" -Xcheck:jni -cp "$out" NativePaths "$out/bridge.so"
c++ -std=c++14 -IBcore/src/main/cpp tests/native/files_map.cpp -o "$out/files_map"
"$out/files_map"
c++ -std=c++14 -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -IBcore/src/main/cpp tests/native/libc_files.cpp -ldl -pthread -o "$out/libc_files"
mkdir "$out/backing"
"$out/libc_files" "$out/backing"
