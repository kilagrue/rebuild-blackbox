#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Only Android metadata fields used by the selector are needed for this JVM test.
echo 'package android.content.pm; public class ResolveInfo {public ActivityInfo activityInfo;}' > "$tmp/ResolveInfo.java"
echo 'package android.content.pm; public class ApplicationInfo {public boolean enabled=true;}' > "$tmp/ApplicationInfo.java"
echo 'package android.content.pm; public class ActivityInfo {public String name,packageName,targetActivity; public boolean enabled,exported; public ApplicationInfo applicationInfo;}' > "$tmp/ActivityInfo.java"
javac -d "$tmp" "$tmp"/*.java Bcore/src/main/java/top/niunaijun/blackbox/fake/frameworks/LaunchEntry.java tests/launch/LaunchEntryTest.java
java -cp "$tmp" top.niunaijun.blackbox.fake.frameworks.LaunchEntryTest
