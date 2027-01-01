# BlackBox 2.1.0 测试安装包

这两个 Debug 包包含 fix/android-launch 分支的启动兼容性修改。请根据分身应用的架构选择版本，手机也必须支持该架构。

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
