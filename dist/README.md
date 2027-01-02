# BlackBox 2.6.4 测试安装包

这两个 Debug 包包含 release/2.6.4 分支的启动兼容性修改。请根据分身应用的架构选择版本，手机也必须支持该架构。

| 文件 | 应用架构 | 宿主包名 |
| --- | --- | --- |
| [BlackBox64-debug.apk](BlackBox64-debug.apk) | arm64-v8a | top.niunaijun.blackboxa64 |
| [BlackBox64-comparison.apk](BlackBox64-comparison.apk) | arm64-v8a 非调试对照 | top.niunaijun.blackboxa64 |
| [BlackBox32-debug.apk](BlackBox32-debug.apk) | armeabi-v7a | top.niunaijun.blackboxa32 |

测试签名与上游发行版不同，无法覆盖安装不同签名的同包名应用。卸载会删除分身数据，请先备份或使用独立测试设备。测试包可调试，避免使用敏感账号。

在 dist 目录执行 `sha256sum -c SHA256SUMS` 校验下载文件。

## 复现构建

使用 JDK 11、Gradle 6.5、Android SDK 28/29/30、Build Tools 29.0.3、NDK r21e 和 CMake 3.10.2。在仓库根目录执行

```sh
./gradlew :app:assembleBlackBox32Debug :app:assembleBlackBox64Debug
```

产物位于 app/build/outputs/apk/。发布到此目录前请用 apksigner verify 检查签名，用 aapt dump badging 检查包名、版本和 ABI。更新后在 dist 执行 `sha256sum BlackBox*.apk > SHA256SUMS`。

## 2.2.0 测试重点

版本代码为 46。请在 Android 13 上测试冷启动、加载原生库、图片文件名和分身用户间的数据隔离，并在 Android 10 上回归测试。

- 从 2.2.3 起，Pictures 与其他目录一样映射至虚拟磁盘。
- 外部存储在进程初始化时不可用，分身会使用宿主内部的 blackbox/external 目录。恢复挂载后重启进程可能切回外部目录，两处文件不会自动同步。
- 路径测试只验证字符串映射，不验证系统存储权限、MediaStore 或原生直接读写。

在仓库根目录运行路径测试

```sh
mkdir -p build/path-tests
javac -d build/path-tests Bcore/src/main/java/top/niunaijun/blackbox/utils/TrieTree.java tests/PathMappingTest.java
java -cp build/path-tests PathMappingTest
```

## 2.2.1 文件选择器回归检查

使用 Android 13 分身应用触发下列操作，再在 Android 10 复测。确认操作结束后能返回原分身，取消操作不会创建文件或触发安装。

| 操作 | 预期 |
| --- | --- |
| 从分身导入 PDF 或 APK | 系统打开文档选择器，选择 APK 时不会提前请求安装 |
| 通过系统选择面板选择多张图片 | 返回所选项目，分身可通过系统授予的 URI 读取 |
| 创建文档或选择文件夹 | 保留系统授权提示及返回结果 |
| 按返回键取消 | 原页面保持可用 |
| 正常分享文本、直接安装 APK | 保留原有流程 |

系统拒绝启动或找不到选择器时，对应的启动请求会返回取消。诊断日志标签为 BlackBoxPicker。以上为真机测试步骤，尚未完成设备验证。

## 2.2.2 虚拟下载和文档导入

- 分身启动时尝试创建当前虚拟用户的 Download。直接文件访问请测试 Environment 返回的目录和 /sdcard/Download 两种写法。MediaStore、系统下载服务及直接原生系统调用不保证经过路径映射。
- GET_CONTENT 使用系统 OPEN_DOCUMENT。2.2.2 的文件、多选和目录均复制到虚拟磁盘 Download/Imports/随机目录/原名。导入后同一虚拟用户的其他应用也可能读取副本。原件的修改不会同步，卸载单个分身不会自动清空公共下载目录。
- 目录需要确认。单次最多 512 MiB、2048 个条目、深度 32。超限或读取失败时取消，尝试清理本次副本。不要在复制中途关闭宿主。
- 结果保留 Android 文档 URI 约定。使用 ContentResolver.openInputStream 或 DocumentFile.fromTreeUri 访问副本。文件可查询 _data，结果 Intent 的 blackbox.virtualPaths 字符串列表提供映射路径。不要直接将 Uri.getPath() 当作文件路径。
- 目录内支持列出、打开、创建文件及子目录。未实现文档删除、重命名、与原目录同步或自动接管 CREATE_DOCUMENT 导出。
- 真机检查时用无敏感信息的小文件和嵌套目录，验证导入、断开原件、读取副本、写入副本、原件保持不变、取消及其他虚拟用户无同名副本。故障日志标签为 BlackBoxImport、IOCore。

## 2.2.3 按存储卷相对路径导入

选中主存储的 Download/项目/a.pdf 时，新副本位于当前虚拟用户的 Download/项目/a.pdf。选中目录时保留目录自身及其子目录。物理存储卷的挂载前缀不计入相对路径，多个来源卷可能映射到同一位置。

- 优先读取系统文档 ID 和可用的存储元数据。只有数字下载编号时按 Download/原名处理，无法保证还原原子目录。无法识别来源路径时保留 Download/Imports/随机目录/原名 的回退方式。
- 已存在的目录合并，内容相同的文件复用。内容冲突会取消本次导入并尝试移除本次新建的条目，不覆盖已有副本。旧版副本和 URI 保留原位置，重新选择文件才按新规则导入。
- 使用 2.2.3 测试时，请分别选择嵌套文件、整个目录和 Pictures 下的图片，核对返回的映射路径、读取内容及重选冲突提示。

## 附属测试工具

[工具☆黑盒测试员 2.2.1](BlackBoxTester-debug.apk) · [工程及对照测试方法](../top.rebuild.blackbox-tester/README.md)

## 2.3.0 虚拟磁盘选择器

分身发起 OPEN_DOCUMENT、GET_CONTENT、OPEN_DOCUMENT_TREE、CREATE_DOCUMENT 或系统 PICK_IMAGES 时，默认打开当前虚拟用户的磁盘。点文件后点“打开”，可按请求多选。选目录时进入目标目录再确认，不授予整个根目录。另存为仅在虚拟磁盘创建新文件，不覆盖已有文件。

- 点“从设备导入”才启动外部选择器。宿主复制内容后重建结果，不转发原始 URI、ClipData 或设备授权。目录导入需确认，沿用 2.2.3 的限额和相对路径策略。
- 长按虚拟文件并确认“导出”，在系统中指定目的文件。导出为单次复制，不自动同步。取消或中断外部保存时，设备上可能留有空文件或不完整文件。
- 返回的 content URI 指向宿主的虚拟文档提供方。blackbox.relativePaths 为相对于虚拟根的路径列表，blackbox.virtualPaths 和文件的 _data 使用兼容旧版的逻辑路径。虚拟用户内共享公共目录。
- 作用范围为上述选择器请求。自定义文件管理器、MediaStore、直接系统调用和进程内其他存储 API 不在此机制的隔离范围内。

真机回归建议：用测试员 09 另存为，再用 01 重新打开，验证 URI 和路径摘要一致。用 02 跨目录多选，03 选目录后用 05 创建文件。检查设备原目录无新文件，再长按单个虚拟文件手动导出并核对内容。

## 2.4.0 双向路径映射

分身查询主存储卷、应用数据目录和规范路径时使用 Android 风格的虚拟路径。通过已接管的文件接口读写时，黑盒将路径转换到对应分身用户的存储目录。Android 主用户看到的下载目录为 `/storage/emulated/0/Download`，与 `/sdcard/Download` 指向同一份虚拟数据。

在 Android 13 上用测试员选择外部文件，记录路径，重启分身后通过该路径读取副本。另用两个分身用户在 Download 创建同名文件，检查内容各自独立，并回归数据库读写和冷启动。

为兼容 SQLite 和 ART，数据库及代码缓存仍保留实际目录。APK、原生库、直接系统调用和 MediaStore 不在本次统一映射范围内。路径转换不构成系统级隔离。

## 2.4.1 目录类型查询

修复 Android 13 上 File.isDirectory() 和 File.isFile() 查询未使用重定向路径的问题。覆盖安装对应架构的黑盒，重新启动分身，再用测试员 1.1.1 复测 14–18。已有目录应显示“是目录=true、是普通文件=false”，并完成临时文件写入、回读及类型检查。旧测试员 1.1.0 也可验证写入与回读。

## 2.4.2 虚拟下载写入

分身通过 MediaStore.Downloads 的 external 或 external_primary 集合插入下载时，在虚拟 Download 及其子目录创建文件，重名自动编号。返回的 content://media/blackbox-downloads/ URI 仅支持同一进程内的文件读写和无条件单项删除，不写入设备媒体库。进程退出后 URI 失效，文件本身仍保留。暂不支持持久 URI、媒体库查询、更新、批量操作或跨进程分享。其他 MediaStore 集合仍需单独验证。

用测试员 1.2.1 在盒内外分别跑 11–13。盒内 12 应在虚拟盘完成 URI 与路径互读并删除 1 项。盒外 11 的两个旧路径可能出现黄灯，13 使用真实 PNG 验证直接写入。

## 2.4.3 已知落盘路径的反向映射

当前分身拿到自身的外部磁盘、内部数据或设备保护数据落盘路径后，已接管的读写接口只定位一次。规范路径、realpath、readlink 及部分 ApplicationInfo 目录字段返回对应逻辑路径。支持主存储的 /sdcard、/data/media、/mnt/runtime 等别名及用户 0 的 /data/data 别名。已识别的其他用户磁盘及其他包的内部数据路径拒绝访问。公共目录仍按虚拟用户共享。

本次不搬迁旧文件，不改写应用已缓存的字符串。File.getAbsolutePath() 本身不执行磁盘查询，直接系统调用、符号链接及未接管的路径来源仍需单独验证。建议复测测试员 01、04、10–20，特别注意旧文件、配置持久化和不同分身用户的同名下载文件。

## 2.4.4 多用户切换后的文档访问

Android 12 及以上直接调用文档提供方时使用宿主 Context 的调用来源，不再把虚拟 UID 写入可复用的来源对象。保留已有的下游归因链和 URI 授权。虚拟用户编号仍由文档 URI 标识。测试员保持 1.2.1。

真机回归请在两个虚拟用户的同名目录分别放入不同标记文件。保持两个分身进程，按 0 → 1 → 0 → 1 → 0 切换，每轮运行 03 列目录、01 选文件、04 重读，确认只显示当前用户的标记，且无 UID 不匹配。用 05、09 检查写入，12 检查虚拟下载，随后复测冷启动。模拟调用测试不覆盖设备上的 Binder 和厂商框架。

## 2.4.5 Android SQLite 绝对路径

在 API 27 及以上、符合标准七参数 nativeOpen 签名的系统上，将 Android 框架 SQLite 的文件路径转换到当前分身的实际存储。允许新建且可写时，仅为本应用外部 Android/data/包名/files 下的数据库补建父目录。只读请求不建目录，内存库保持原样。不会自动迁移盒外数据库。应用自带的独立 SQLite 或 SQLCipher 实现不保证经过此入口。

测试员 1.3.0 第 21 项验证中文子目录中的数据库创建、写入、关闭、文件检查和只读重开。建议在两个虚拟用户中分开运行，并用原应用写入记录后重启验证。设备上的 JNI 注册、外部存储锁及 WAL 行为仍需真机确认。

## 2.4.6 启动入口兼容测试

按解析顺序选取当前包已启用且可导出的入口，跳过禁用别名和无效记录，保留别名与目标 Activity 的关系。未找到可用 INFO 入口时继续检查 LAUNCHER。未实现运行时切换图标的状态持久化。

参考 MT 管理器官网正式版 2.26.14 (26123083) 的清单，预期 BlackBoxLaunch 日志输出 entry=bin.mt.plus.MainLightIcon target=bin.mt.plus.Main。检查 BActivityThread 的 Bind 阶段、provider 初始化异常和 AppInstrumentation 的 Activity 创建记录。桌面 JVM 回归可执行 sh tests/launch/check.sh，仅验证入口筛选逻辑，尚未在真机确认 MT 闪退原因。

## 2.4.7 启动诊断日志

在新版宿主中复现启动失败，再到黑盒设置 → 其他 → 启动诊断日志，选择复制全部或另存为 BlackBox-launch.txt。无需访问 Android/data。记录保存在宿主私有目录，保留最近约 128 KiB，重开宿主不会清空，不再尝试向公共 Download 持续写入 logcat。该版本不能恢复旧版丢失的记录。

日志包含包名、虚拟用户号、时间、PID、启动阶段和可捕获的异常。Android 11 以上尝试附加最近进程退出原因。原生崩溃或主动退出可能没有 Java 堆栈。分享前请检查并遮盖敏感信息。

## 2.4.8 原生崩溃诊断

在 2.4.7 的启动诊断日志中细分 Application 构造与绑定、Provider 初始化和 onCreate 阶段。Android 12 以上尝试读取系统最近 12 条退出记录中的最多 3 条原生崩溃记录。系统可能不保留或不提供对应记录。分析限制为每条 8 MiB，输出信号、终止消息、原因和崩溃线程前 32 帧，不导出原始内存、寄存器或其他线程。分享前请检查终止消息及异常详情中的敏感信息。

复现后在设置 → 其他 → 启动诊断日志中按 PID 对照 Bind、Native crash、Abort message 和栈帧。诊断版本不修改第三方 APK 或其启动行为。

## 2.4.9 清空启动诊断日志

设置 → 其他 → 启动诊断日志 → 清空日志。确认后清空宿主私有启动日志，隐藏此前的 Android 进程退出记录及其原生崩溃摘要，保留已导出的文件。新启动记录会继续写入。使用系统返回键或点击对话框外侧关闭窗口。

## 2.4.10 宿主构建模式对照

使用 `./gradlew :app:assembleBlackBox64Comparison` 生成 64 位非调试对照包。与同版本 64 位 debug 包使用同一包名、测试签名、依赖变体和版本号，两个包会相互覆盖。该构建仍使用测试密钥，不作正式发布。诊断日志首行标明 debug 或 comparison。未修改分身 APK 或系统设置。

Android 13 上已观察到 MT 在 Application 初始化时因 CheckJNI 检查 getApplicationInfo 的调用类型而终止。未确认具体触发条件。备份重要数据后覆盖安装 comparison，清空启动诊断日志，用同一虚拟用户启动同一份应用并记录结果。若仍失败，对照同一 PID 的 Abort message 和栈顶，检查是否仍为相同错误。可用同版本 64 位 debug 覆盖恢复。切勿卸载宿主或清空应用数据。

## 2.4.11 启动诊断

创建 Application 时启用反射异常传递，并在 Instrumentation 层记录实例化或绑定失败的原始异常。若进程被 SIGABRT 直接终止，请查看原生崩溃记录。Android 13 上复测 MT 管理器时优先使用 64 位 comparison 包，清空启动诊断日志后启动一次并导出完整日志。

## 2.4.12 WebView 隔离服务

系统绑定外部服务时，将当前分身的调用包名改为与 Binder UID 对应的宿主包名，保留渲染服务实例名和连接。复测时先打开原应用，再用测试员 1.4.0 测试离线页面与存储。切换虚拟用户后重复测试。

## 2.4.13 WebView 窗口焦点与剪贴板

Android 12 及以上版本中，分身 Context 直接调用系统服务时使用宿主的调用身份。保留已有的下游归因链，不修改共享的归因对象。复测时请打开原应用，切到后台再返回，并在不同虚拟用户中验证文件选择器。

测试员 1.4.1 的 WebView 项会在前台查询剪贴板描述，再将 WebView 加入窗口并验证窗口焦点、脚本和存储。剪贴板为空也可通过。测试不读取正文或记录描述。

## 2.4.14 黑屏诊断

每个进程前 3 次 Activity 创建时，在约 2 秒和 10 秒采样窗口焦点、绘制时间、硬件加速状态，以及 WebView 的页面来源类别、进度、内容高度和可见性。采样延迟超过 1.5 秒时记录主线程栈。采样不保存完整网址和页面正文。进度达到 100 也可能是错误页，不能据此判定页面正常。请冷启动并留在黑屏界面至少 15 秒后复制启动诊断日志。

## 2.4.15 私有目录兼容性对照

设置 → 其他 → 私有目录兼容包名，输入一个可信应用的完整包名，保存后在系统设置中强行停止黑盒并重新打开。启动日志中的 native private paths=true 表示已启用。留空并重启可关闭。

此选项会向该包的所有分身显示各自私有目录的实际宿主路径，不搬移数据。公共目录和选择器继续映射。仅用于验证原生代码直接使用私有路径的兼容性，尚未确认黑屏根因。

## 2.4.16 私有目录兼容范围

设置 → 其他 → 私有目录兼容范围。仅对匹配的可信包名生效，范围互斥。已配置包名的用户升级后默认沿用 ALL，空包名始终关闭。每次修改后从系统设置强行停止黑盒再启动，核对启动日志中的 native private paths。

先试 WEB_CANONICAL（仅 app_webview 及带下划线后缀目录的规范化路径），再分别试 CACHE（Context 的 cache）、CANONICAL（私有目录规范化和链接解析）、CONTEXT（LoadedApk 数据目录）、INFO（ApplicationInfo）。OFF 关闭，ALL 恢复 2.4.15。各模式可能暴露所选范围的宿主路径，不改变公共目录映射，不移动文件。WebView 直接使用未经规范化的目录时，WEB_CANONICAL 可能无效。

## 2.4.17 Context 目录对照

保留原包名和模式。优先选择「仅 WebView 目录（Application.getDir）」，强行停止黑盒再启动。WEB_DIR 仅在 Application.getDir 返回当前分身的 app_webview 或当前进程对应的带后缀目录时，向调用者返回该目录的实际宿主路径。日志出现 Application.getDir mapped 表示命中。此模式按目录名称匹配，应用自身也可能查询到该路径。它不覆盖直接使用 Activity 或其他 Context 的调用。

若仍黑屏，单独试「仅文件目录（files）」即 FILES。此模式对经过 ContextCompat 初始化的分身 Context 设置实际 files 目录。两项均仅建议用于可信包名。可切回 CONTEXT 恢复原配置。

## 2.4.18 自动兼容 WebView 目录

默认启用 WEB_DIR。指定包名的手动模式优先，清空包名恢复自动设置。应用可通过 Application.getDir 查询自身 WebView 目录的实际宿主路径。可在设置 → 其他关闭自动兼容，修改后强行停止黑盒再启动。保留各用户原有目录及进程后缀，未迁移数据。

测试员 1.5.0 支持跨进程持久化和双用户对照。用户 0 写 A，用户 1 写 B，等待几秒后强行停止黑盒，再分别验证 A、B。详细步骤见测试员 README。

## 2.4.19 原生文件入口

ZipFile.open 和 FileObserver.startWatching 的匹配 JNI 签名沿用当前用户的路径映射。批量监听按原顺序先转换所有路径，转换失败时不提交监听。移除未使用的原生字符串规则表。保留 2.4.18 的 WebView 兼容策略及宿主路径例外。此版本未接管第三方动态库直接调用 libc 或系统调用的文件访问。

使用 Linux JDK 11、C++ 编译器，在仓库根目录设置 JAVA_HOME 后运行 sh tests/native/check.sh。该测试在 JVM 上替换 Android 原生端点，验证 JNI 参数转发和拒绝路径，不能验证具体系统的 JNI 注册。请在 Android 真机上用测试员 1.6.0 复测三个「原生路径」项目。

## 2.4.20 目录监听

FileObserver 注册返回负数时，仅用已映射的路径、原事件掩码和原监听描述符重试。启动诊断日志中 batch 和 single 表示找到的接口，wd 为最终监听编号，负值表示失败，retryErrno 为重试错误码。每个进程最多记录 24 条注册结果，不记录路径。

测试员 1.6.1 第 30 项改用独立临时目录，分别等待创建和删除，记录总回调数和同名回调数。Linux 本地 JNI 测试增加部分注册失败、真实 inotify 事件及目录不存在的错误码验证。Android 设备仍需复测。

## 2.4.21 FileObserver 入口注册

只对签名匹配的 ObserverThread.startWatching 注册 JNI 实现。沿用系统的 inotify 文件描述符、事件掩码、回调线程和注销流程。批量路径先全部映射，再按输入顺序填写监听编号。Android 13 通常使用 batch，single 不可用不影响批量入口。

启动日志中的 registered 表示 JNI 注册成功，class-unavailable、method-unavailable 和 registration-failed 分别表示找不到类、方法不可用和注册失败。实际监听仍需检查 wd 和 errno。用测试员 1.6.2 复测第 30 项，原路径测试失败时的描述符对照不能替代原路径通过。

Linux 上运行 JAVA_HOME 指向 JDK 11 的 sh tests/native/check.sh，使用 Android 13 同签名测试类验证 JNI 注册及内核事件，不覆盖厂商 ROM 的方法可用性。

## 2.5.0 原生路径对照

在启用 JNI 文件入口前发布用户路径表，分身绑定期间复查 libcore Os 代理。保留结尾斜杠和末尾点号对目录的要求，拒绝含 NUL 的路径。沿用 2.4.21 的目录监听和 WebView 兼容策略。

测试员 2.0.0 首次引入 NDK 库，支持两种 ARM 架构。升级后请确认盒内也已更新测试员 APK。用第 31 至 34 项分别验证直接 libc 绝对路径与经 Android 打开的目录描述符，后者通过不代表第三方库的直接 open 已被重定向。本版没有全局接管 libc。测试步骤见测试员 README。

## 2.5.1 原生文件目录兼容

仅适用于可信应用。在设置 → 其他中填写「私有目录兼容包名」，将「私有目录兼容范围」设为「原生文件目录（内部和外部 files，显示实际路径）」。强行停止黑盒后重新启动，日志应显示 native private paths=NATIVE_FILES。清空包名恢复自动设置。

此模式使匹配包名各分身的 Application 与已适配 Activity 在查询内部 files 和主存储 Android/data/自身包名/files 时返回各自实际宿主路径。它会暴露目录位置，取代该包的自动 WebView 模式，不改写硬编码路径、公共下载目录和其他包名。Activity 包装依赖系统实现，请查看 Activity: native files context installed。使用未修改的测试员 2.0.0（top.rebuild.blackbox_tester）复测第 31 至 34 项。

## 2.5.2 目录描述符代理（实验）

设置 → 其他，指定可信包名并选择「目录描述符代理」，强行停止黑盒后重新打开。测试员包名为 top.rebuild.blackbox_tester。启动日志应显示 FD_FILES。清空包名恢复自动设置，选择「原生文件目录」可回到 2.5.1 的实际路径方案。

对已适配的 Application 和 Activity，使用进程内 /proc/self/fd/N 别名访问内部和主存储外部 files。每个分身进程最多保留三个目录描述符。别名校验失败时返回虚拟路径。此模式取代该包的 WebView 目录特例。不要保存这些别名或跨进程传递。系统可能限制 procfs，使用 O_NOFOLLOW 打开别名本身也可能失败。原生 readlink 等接口仍可能反查实际位置。本模式不接管硬编码路径，不能用作安全隔离边界。

## 2.5.3 硬编码 files 路径（实验）

在设置 → 其他中指定私有目录兼容包名 `top.rebuild.blackbox_tester`，兼容范围选择「libc 绝对路径」，强行停止黑盒后重启。其他应用仍按原配置运行。此模式与目录描述符、WebView 模式互斥。

- 测试员 2.1.1 第 41、42 项直接使用 Android 系统用户 0 的固定路径。对比第 31～34 项，在两个盒内用户间切换并复测第 38、39 项。启动日志中的 `libc files: registered` 为注册成功的入口数，0 表示未生效。入口别名可能共用地址。
- 仅映射当前包的 /data/user/系统用户/包名/files、/data/data/包名/files 和 /storage/emulated/系统用户/Android/data/包名/files。覆盖 libc open、openat 及可用的 64 位和加固入口。保留相对路径，拒绝匹配范围内含 .. 分量的路径。未覆盖直接系统调用、独立的 stat、mkdir、rename 等入口。此模式无法提供安全隔离保证。
- ARM 库取自 [ShadowHook 1.0.10](https://repo.maven.apache.org/maven2/com/bytedance/android/shadowhook/1.0.10/shadowhook-1.0.10.aar) 的 jni 目录，AAR SHA-256 为 e0a6a070f26c5209febd845ebf2fd97de3796063dab1f318db21ab728b1971a8。[MIT 许可](../Bcore/src/main/assets/licenses/ShadowHook.txt) 随包提供。

## 2.6.0 多任务与诊断

- 黑盒主页与分身 Activity 内显示可拖动、松手贴边的悬浮球。菜单包含多任务、返回黑盒、本次隐藏。悬浮球随窗口暂停而移除，恢复时再显示，不申请系统悬浮窗权限。返回黑盒需要原主页任务仍存在。
- 多任务按最近恢复顺序列出各用户的分身页面，显示虚拟用户、包名、页面、系统任务号和 PID。点击卡片只切换已有任务。列表不统计只有后台服务的进程。来自系统最近任务的不完整结果不会再直接清空内部记录。
- 从应用图标启动时优先恢复可验证的同用户同包任务。新分身任务采用带用户和包名的独立启动标识，任务标题使用 [B用户号] 前缀。系统桌面仍可能合并同宿主卡片或限制预览。
- 启动日志中可对照 Process ready / died、Task created / restore 和 Activity create / resume / pause / stop / destroy。后台进程仍可能被冻结或回收。Android 真机验证步骤见[测试员说明](../top.rebuild.blackbox-tester/README.md)。

## 2.6.1 返回主页与悬浮球

- 从悬浮球选择「返回黑盒」时，宿主服务直接请求打开 MainActivity，优先恢复已有主页，已关闭时允许重建。启动日志记录 Host home requested 或 Host home failed。
- 黑盒主页与各分身共享停靠方向、高度比例和隐藏状态。拖动后松手就近停靠，拖到最边缘松手或选择「贴边隐藏」后收起。切换窗口和重新获取焦点时同步。
- 收起后仅留 3 dp 细条。点击、上下拖动不会展开或改变位置。在细条所在的 20 dp 边缘区域向屏幕中央滑动至少 28 dp，松手唤醒。Android 10 及以上会请求将该小区域排除在系统返回手势之外，具体受系统限制。
- 2.6.0 真机反馈已确认多任务切换可用，libc 兼容模式下测试员第 31～34、41、42 项通过。测试员保留 2.2.0。

## 2.6.4 多任务、进程管理和原生文件操作

合并原计划 2.6.2～2.6.4，版本代码 46。测试员更新到 2.2.1。

- 悬浮球 → 多任务。卡片显示图标、应用名、虚拟用户、任务号、PID 和页面。应用资源不可读时回退到包名。当前表示打开菜单的窗口，其余任务为后台任务。无可切换任务的存活进程单独列出。刷新时清除已退出进程的记录，未通过系统任务校验的卡片不提供切换。系统暂时不返回任务时也可能显示为仅后台进程。
- 点卡片右侧 ⋮ 并确认。结束任务只移除该系统任务，进程可能仍在。停止分身会停止对应用户和包名下的全部已登记进程，未保存的数据可能丢失。系统最近任务可能保留预览，后台服务可能再次启动。该操作不卸载应用或删除应用数据。
- 原生兼容模式 LIBC_FILES 新增 stat、lstat、fstatat 及其 64 位别名，access、faccessat、mkdir、mkdirat、rmdir、unlink、unlinkat、remove、rename 和 renameat。重命名分别映射两端，目录描述符相对路径保持不变。仅覆盖当前包已配置的私有及外部 files 根目录，不包含公共目录、直接系统调用或其他文件 API。受设备 libc 导出符号影响，需实机验证。
