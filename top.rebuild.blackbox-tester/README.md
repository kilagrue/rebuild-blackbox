# 工具☆黑盒测试员

独立 Android 应用，版本 1.1.1。工程名为 top.rebuild.blackbox-tester，安装包名为 top.rebuild.blackbox_tester。无原生库，不申请网络或广泛存储权限。

[下载 Debug APK](../dist/BlackBoxTester-debug.apk)

## 对照测试

1. 安装后先在系统中运行，点击“应用、系统与存储路径”，再测试下载目录、文件选择和目录读取。
2. 在 BlackBox 中添加测试员，使用相同的测试文件和按钮重复操作。建议使用带中文和多级目录的非敏感样本。
3. 分别复制两次日志进行对比。Android 分区存储可能限制系统中的直接写入，MediaStore 单独测试。日志包括 URI、文件名和路径，对外分享前请脱敏。

按钮区和日志区按可用窗口高度 2:1 分配，各自上下滚动。日志保留最近 32000 个字符，支持长按选取和复制全部。内容摘要只比较前 1 MiB，目录仅展示第一层至多 100 个条目。“重读上次选择的文件”使用当前会话记录的 URI，不申请永久授权。

临时目录读写和 MediaStore 测试完成后尝试删除本次探测文件。“另存为”和“在所选目录创建并回读文件”保留生成的 BlackBoxTest 文本文件。偏好设置计数保存在本应用内。

## 构建

使用 JDK 11、Android SDK 30、Build Tools 29.0.3，设置 ANDROID_HOME。在仓库根目录运行

```sh
./gradlew -p top.rebuild.blackbox-tester assembleDebug
```

这个 Gradle 工程与宿主独立，产物位于 build/outputs/apk/debug/。

## 调试日志

每次测试以按钮编号和名称分组。日志按动作、意图、信息、提示、警告、报错分类，使用设备本地时间。复制全部与屏幕文本一致。选择器返回且验证完成后才结束该条目。测试期间可复制，其他测试和清空操作暂时停用。
