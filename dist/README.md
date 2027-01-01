# BlackBox 2.2.0 测试安装包

这两个 Debug 包包含 release/2.2.0 分支的启动兼容性修改。请根据分身应用的架构选择版本，手机也必须支持该架构。

| 文件 | 应用架构 | 宿主包名 |
| --- | --- | --- |
| [BlackBox64-debug.apk](BlackBox64-debug.apk) | arm64-v8a | top.niunaijun.blackboxa64 |
| [BlackBox32-debug.apk](BlackBox32-debug.apk) | armeabi-v7a | top.niunaijun.blackboxa32 |

测试签名与上游发行版不同，无法覆盖安装不同签名的同包名应用。卸载会删除分身数据，请先备份或使用独立测试设备。测试包可调试，避免使用敏感账号。

在 dist 目录执行 `sha256sum -c SHA256SUMS` 校验下载文件。

## 复现构建

使用 JDK 11、Gradle 6.5、Android SDK 28/29/30、Build Tools 29.0.3、NDK r21e 和 CMake 3.10.2。在仓库根目录执行

```sh
./gradlew :app:assembleBlackBox32Debug :app:assembleBlackBox64Debug
```

产物位于 app/build/outputs/apk/。发布到此目录前请用 apksigner verify 检查签名，用 aapt dump badging 检查包名、版本和 ABI。更新后在 dist 执行 `sha256sum BlackBox*-debug.apk > SHA256SUMS`。

## 2.2.0 测试重点

版本代码为 13。请在 Android 13 上测试冷启动、加载原生库、图片文件名和分身用户间的数据隔离，并在 Android 10 上回归测试。

- Pictures 沿用原有排除策略，保留完整路径。能否访问共享图片仍由系统权限决定。
- 外部存储在进程初始化时不可用，分身会使用宿主内部的 blackbox/external 目录。恢复挂载后重启进程可能切回外部目录，两处文件不会自动同步。
- 路径测试只验证字符串映射，不验证系统存储权限、MediaStore 或原生直接读写。

在仓库根目录运行路径测试

```sh
mkdir -p build/path-tests
javac -d build/path-tests Bcore/src/main/java/top/niunaijun/blackbox/utils/TrieTree.java tests/PathMappingTest.java
java -cp build/path-tests PathMappingTest
```
