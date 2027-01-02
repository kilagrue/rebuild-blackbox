package top.rebuild.blackbox_tester;

import static top.rebuild.blackbox_tester.TestLog.Kind.*;
import android.app.Activity;
import android.webkit.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.MediaStore;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.*;
import android.widget.*;

import java.io.*;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

public class MainActivity extends Activity {
    private static final int FILE = 10, TREE = 11, SAVE = 12;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ContentResolver resolver() { return getContentResolver(); }
    private LinearLayout actions;
    private ScrollView console;
    private TextView output;
    private int count;
    private String active;
    private int activeId;
    private TestStatus pending = TestStatus.未测试;
    private Bundle results = new Bundle();
    private boolean waiting;
    private Uri lastTree;
    private volatile List<Uri> lastFiles = Collections.emptyList();
    private static final long START = android.os.SystemClock.elapsedRealtime();
    private static final java.util.concurrent.atomic.AtomicInteger TICKS = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.ArrayDeque<String> EVENTS = new java.util.ArrayDeque<>();
    private final String page = UUID.randomUUID().toString().substring(0, 6);
    private volatile String marker;
    private static long paused;
    private static int pausedTicks;
    private static volatile String gap = "尚未切换";
    private static java.util.Timer timer;
    private void event(String name) {
        synchronized (EVENTS) {
            if (EVENTS.size() >= 20) EVENTS.removeFirst();
            EVENTS.add(page + " " + name + " +" + (android.os.SystemClock.elapsedRealtime()-START) + "ms");
        }
    }
    @Override protected void onResume() {
        super.onResume();
        if (paused != 0) gap = "离开 " + (android.os.SystemClock.elapsedRealtime()-paused) + "ms · 后台计时 " + (TICKS.get()-pausedTicks) + " 次";
        event("resume");
    }
    @Override protected void onPause() {
        paused = android.os.SystemClock.elapsedRealtime(); pausedTicks = TICKS.get();
        event("pause"); super.onPause();
    }
    @Override protected void onStop() { event("stop"); super.onStop(); }
    private interface Test { void run() throws Exception; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        marker = state == null ? null : state.getString("pageMarker");
        event(state == null ? "create" : "restore");
        setContentView(R.layout.main);
        actions = findViewById(R.id.actions);
        output = findViewById(R.id.output);
        console = findViewById(R.id.console);
        if (state != null) {
            output.setText(state.getCharSequence("log", ""));
            active = state.getString("active");
            waiting = state.getBoolean("waiting");
            activeId = state.getInt("activeId");
            pending = TestStatus.valueOf(state.getString("pending", "未测试"));
            if (state.getBundle("results") != null) results = state.getBundle("results");
            lastTree = state.getParcelable("tree");
            ArrayList<Uri> saved = state.getParcelableArrayList("files");
            if (saved != null) lastFiles = saved;
        }
        findViewById(R.id.copy).setOnClickListener(v -> {
            if (output.length() > 0) try {
                    ((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(
                            ClipData.newPlainText("BlackBox Tester", output.getText().toString()));
            } catch (RuntimeException e) {
                boolean standalone = active == null;
                if (standalone) begin(0, "复制");
                log(报错, "复制失败 " + e);
                if (standalone) finishLog();
            }
        });
        findViewById(R.id.clear).setOnClickListener(v -> output.setText(""));

        picker("选择文件 · OPEN_DOCUMENT", Intent.ACTION_OPEN_DOCUMENT, "*/*", false, FILE);
        picker("选择多个文件", Intent.ACTION_OPEN_DOCUMENT, "*/*", true, FILE);
        picker("选择目录 · 列出内容", Intent.ACTION_OPEN_DOCUMENT_TREE, null, false, TREE);
        test("重读上次选择的文件", () -> {
            if (lastFiles.isEmpty()) throw new IOException("没有文件记录");
            for (Uri uri : lastFiles) inspect(uri, null);
        });
        test("在所选目录创建并回读文件", this::writeTree);
        picker("获取内容 · GET_CONTENT", Intent.ACTION_GET_CONTENT, "*/*", false, FILE);
        picker("选择 APK 文件", Intent.ACTION_OPEN_DOCUMENT, "application/vnd.android.package-archive", false, FILE);
        picker("选择图片 · 系统相册", Build.VERSION.SDK_INT >= 33 ?
                "android.provider.action.PICK_IMAGES" : Intent.ACTION_OPEN_DOCUMENT, "image/*", false, FILE);
        picker("另存为 · CREATE_DOCUMENT", Intent.ACTION_CREATE_DOCUMENT, "text/plain", false, SAVE);
        test("下载目录 · 系统 API 写入", () -> probe(downloads()));
        test("下载目录 · 多路径互读", this::aliases);
        test("下载目录 · MediaStore 写入", this::media);
        test("图片目录 · 写入与回读", () -> probe(Environment.getExternalStoragePublicDirectory("Pictures"), true));
        test("内部文件目录", () -> probe(getFilesDir()));
        test("内部缓存目录", () -> probe(getCacheDir()));
        test("外部文件目录", () -> probe(getExternalFilesDir(null)));
        test("外部缓存目录", () -> probe(getExternalCacheDir()));
        test("设备加密目录 · user_de", () -> {
            if (Build.VERSION.SDK_INT < 24) throw new IOException("需要 Android 7+");
            probe(createDeviceProtectedStorageContext().getFilesDir());
        });
        test("偏好设置 · 启动间持久化", () -> {
            SharedPreferences prefs = getSharedPreferences("diagnostic", MODE_PRIVATE);
            int old = prefs.getInt("counter", 0);
            if (!prefs.edit().putInt("counter", old + 1).commit()) throw new IOException("提交失败");
            log("计数 " + old + " → " + prefs.getInt("counter", 0));
        });
        test("应用、系统与存储路径", () -> log(getPackageName() + "  API " + Build.VERSION.SDK_INT
                + "\n" + Build.MANUFACTURER + " " + Build.MODEL + "  " + Arrays.toString(Build.SUPPORTED_ABIS)
                + "\nUID " + android.os.Process.myUid() + "  PID " + android.os.Process.myPid()
                + "\nAPK " + getPackageCodePath() + "\nSO " + getApplicationInfo().nativeLibraryDir
                + "\ndata " + getApplicationInfo().dataDir + "\n外部 " + Environment.getExternalStorageDirectory()
                + "\n下载 " + downloads() + "\n挂载 " + Environment.getExternalStorageState()));
        test("外部绝对路径 · SQLite 中文目录", this::sqliteExternal);
        button("WebView · 离线页面与存储", v -> run("WebView", () -> probeWeb(null, false)));
        for (String slot : new String[]{"A", "B"}) {
            button("WebView · 写入隔离标记 " + slot, v -> run("写入", () -> probeWeb(slot, true)));
            button("WebView · 重启后验证 " + slot, v -> run("验证", () -> probeWeb(slot, false)));
        }
        button("WebView · 清除隔离标记", v -> run("清除", () -> probeWeb("clear", false)));
        test("原生路径 · 私有目录 ZIP 互读", () -> zipProbe(getFilesDir()));
        test("原生路径 · 外部目录 ZIP 互读", () -> zipProbe(getExternalFilesDir(null)));
        test("原生路径 · 目录变更监听", this::watchProbe);
        test("C · 私有目录 · 绝对路径", () -> nativeProbe(getFilesDir(), false));
        test("C · 私有目录 · 目录描述符", () -> nativeProbe(getFilesDir(), true));
        test("C · 外部目录 · 绝对路径", () -> nativeProbe(getExternalFilesDir(null), false));
        test("C · 外部目录 · 目录描述符", () -> nativeProbe(getExternalFilesDir(null), true));
        test("C · 跨目录移动", () -> { moveProbe(getFilesDir()); moveProbe(getExternalFilesDir(null)); log("内外部目录分别移动并回读成功"); });
        test("C · 并发移动与回读", this::concurrentMove);
        test("files · 宿主路径检查", () -> {
            inspectFiles("内部", getFilesDir());
            inspectFiles("外部", getExternalFilesDir(null));
        });
        test("files · 用户标记 A", () -> fileMarkers("A", false));
        test("files · 用户标记 B", () -> fileMarkers("B", false));
        test("files · 清除用户标记", () -> fileMarkers("", true));
        test("C · 硬编码私有 files", () -> nativeProbe(new File("/data/user/0/top.rebuild.blackbox_tester/files"), false));
        test("C · 硬编码外部 files", () -> nativeProbe(new File("/storage/emulated/0/Android/data/top.rebuild.blackbox_tester/files"), false));
        test("多任务 · 标记当前页面", () -> {
            marker = SESSION.substring(0, 8) + "/" + page + "/" + getTaskId();
            if (timer == null) {
                timer = new java.util.Timer(true);
                timer.schedule(new java.util.TimerTask() { public void run() { TICKS.incrementAndGet(); } }, 1000, 1000);
            }
            log("进程 / 页面 / 任务 " + marker + " · PID=" + android.os.Process.myPid());
        });
        test("多任务 · 验证切换", () -> {
            String now = SESSION.substring(0, 8) + "/" + page + "/" + getTaskId();
            log("当前 " + now + " · PID=" + android.os.Process.myPid() + " · 测试员存活 " + (android.os.SystemClock.elapsedRealtime()-START) + "ms");
            log(gap);
            synchronized (EVENTS) { for (String e : EVENTS) log(e); }
            if (marker == null) log(警告, "没有页面标记，可能为新启动");
            else if (!marker.equals(now)) log(警告, "页面或进程发生重建，原标记 " + marker);
            else log("页面标记一致");
        });
        test("C · 私有目录增删改查", () -> fileOps("/data/user/0/top.rebuild.blackbox_tester/files"));
        test("C · 外部目录增删改查", () -> fileOps("/storage/emulated/0/Android/data/top.rebuild.blackbox_tester/files"));
        if (active != null && !waiting) {
            log(警告, "界面重建，测试中断");
            finishLog();
        }
        enableTests(active == null);
    }

    private void fileOps(String root) throws IOException {
        File dir = new File(root, "目录-" + UUID.randomUUID());
        NativeProbe.files(dir.getAbsolutePath());
        if (dir.exists()) throw new IOException("Java 仍可见测试目录");
        log(root + " · 创建、属性、访问、重命名、删除及 at 变体通过");
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void button(String name, View.OnClickListener click) {
        Button b = new Button(this);
        String prefix = String.format(Locale.ROOT, "%02d    ", ++count);
        SpannableString title = new SpannableString(prefix + name);
        title.setSpan(new ForegroundColorSpan(0xFF00776F), 0, 2, 0);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(15);
        b.setTextColor(0xFF14263B);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setBackgroundResource(R.drawable.row);
        b.setStateListAnimator(null);
        b.setPadding(dp(16), dp(10), dp(12), dp(10));
        b.setMinimumHeight(dp(52));
        int id = count;
        b.setOnClickListener(v -> {
            if (active != null) return;
            begin(id, name);
            click.onClick(v);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(7);
        actions.addView(b, params);
        showStatus(id, TestStatus.valueOf(results.getString(name, "未测试")));
    }

    private void showStatus(int id, TestStatus status) {
        if (id == 0) return; // Clipboard errors have no test row.
        Button button = (Button) actions.getChildAt(id - 1);
        GradientDrawable lamp = new GradientDrawable();
        lamp.setShape(GradientDrawable.OVAL);
        lamp.setColor(status.color);
        lamp.setStroke(dp(1), 0xFF526170);
        lamp.setSize(dp(16), dp(16));
        button.setCompoundDrawablePadding(dp(10));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, lamp, null);
        button.setContentDescription(button.getText() + "，" + status.name());
    }

    private void enableTests(boolean enabled) {
        for (int i = 0; i < actions.getChildCount(); i++)
            actions.getChildAt(i).setEnabled(enabled);
        findViewById(R.id.clear).setEnabled(enabled);
    }

    private void begin(int id, String name) {
        active = name;
        activeId = id;
        pending = TestStatus.运行中;
        if (id != 0) results.putString(name, pending.name());
        showStatus(id, pending);
        enableTests(false);
        append(TestLog.start(id, name));
        log(动作, name);
    }

    private void finishLog() { finishLog(false); }
    private WebView probeView;
    private final Handler webHandler = new Handler(Looper.getMainLooper());

    private void releaseWeb() {
        webHandler.removeCallbacksAndMessages(null);
        WebView old = probeView;
        probeView = null;
        if (old != null) {
            if (old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);
            old.destroy();
        }
    }


    private void endWeb(WebView view, String failure) {
        if (view != probeView) return;
        if (failure == null) log("页面加载、脚本执行和本地存储回读成功");
        else log(报错, failure);
        releaseWeb();
        finishLog();
    }

    // Both users must use the same origin and key to expose shared storage.
    static String markerScript(String slot, boolean write) {
        String action;
        if ("clear".equals(slot)) {
            action = "s.removeItem(k);return s.getItem(k)===null?'ok':'清除失败';";
        } else {
            action = "var id='" + slot + "',session='" + SESSION + "';"
                    + "if(v!==null && v.split(':')[0]!==id)return '发现不同用户标记，未覆盖';"
                    + (write ? "s.setItem(k,id+':'+session);return s.getItem(k)===id+':'+session?'ok':'写入失败';"
                    : "if(!v || !v.split(':')[1])return '缺少标记';"
                    + "return v===id+':'+session?'请重启进程后验证':'ok';");
        }
        return "(function(){try{if(document.title!=='BBTest')return '页面异常';"
                + "var s=localStorage,k='bbIsolationV1',v=s.getItem(k);" + action
                + "}catch(e){return String(e);}})()";
    }

    private static final String SESSION = java.util.UUID.randomUUID().toString();

    private void probeWeb(String slot, boolean write) {
        if (!hasWindowFocus()) throw new IllegalStateException("测试窗口未获得焦点");
        if (slot == null) {
            log("前台查询剪贴板描述");
            ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            clipboard.getPrimaryClipDescription(); // Empty clipboard is valid. Never log its contents.
        }
        log("初始化 WebView");
        WebView view = probeView = new WebView(this);
        try {
            log("内核 " + view.getSettings().getUserAgentString());
            view.getSettings().setJavaScriptEnabled(true);
            view.getSettings().setDomStorageEnabled(true);
            view.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView source, String url) {
                    if (source != probeView) return;
                    if (!source.isAttachedToWindow() || !source.hasWindowFocus()) {
                        endWeb(source, "WebView 未获得窗口焦点");
                        return;
                    }
                    if (slot != null) {
                        source.evaluateJavascript(markerScript(slot, write), result -> {
                            if (source != probeView) return;
                            if ("\"ok\"".equals(result)) {
                                log("clear".equals(slot) ? "测试标记已清除" :
                                        (write ? "写入并回读标记 " : "跨进程回读标记一致 ") + slot);
                                releaseWeb();
                                finishLog();
                            } else {
                                endWeb(source, "隔离标记检查失败 " + result);
                            }
                        });
                        return;
                    }
                    log("页面已加载，验证脚本与 localStorage");
                    source.evaluateJavascript("(function(){try{if(document.title!=='BBTest')return 'title';"
                            + "localStorage.setItem('bbProbe','ok');var v=localStorage.getItem('bbProbe');"
                            + "localStorage.removeItem('bbProbe');return v;}catch(e){return String(e);}})()",
                            result -> endWeb(source, "\"ok\"".equals(result) ? null : "脚本返回 " + result));
                }

                @Override public boolean onRenderProcessGone(WebView source, RenderProcessGoneDetail detail) {
                    endWeb(source, "渲染进程退出，崩溃=" + detail.didCrash());
                    return true;
                }
            });
            // Exercise window focus dispatch, which a detached WebView never receives.
            addContentView(view, new ViewGroup.LayoutParams(1, 1));
            webHandler.postDelayed(() -> endWeb(view, "等待页面或脚本返回超时"), 15000);
            view.loadDataWithBaseURL("https://bbtest.invalid/", "<title>BBTest</title><p>OK</p>",
                    "text/html", "UTF-8", null);
        } catch (RuntimeException | LinkageError failure) {
            releaseWeb();
            throw failure;
        }
    }


    private void finishLog(boolean cancelled) {
        runOnUiThread(() -> {
            if (isDestroyed() || active == null) return;
            append(TestLog.end(active));
            TestStatus result = pending.finish(cancelled);
            if (activeId != 0) results.putString(active, result.name());
            showStatus(activeId, result);
            activeId = 0;
            active = null;
            waiting = false;
            enableTests(true);
        });
    }

    private void log(String line) { log(信息, line); }

    private void log(TestLog.Kind kind, String line) {
        SpannableString entry = new SpannableString(TestLog.lines(kind, line, new Date()));
        if (kind == 警告 || kind == 报错) {
            runOnUiThread(() -> pending = pending.record(kind));
            int color = kind == 警告 ? 0xFFFFC857 : 0xFFFF8080;
            entry.setSpan(new ForegroundColorSpan(color), 0, entry.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        append(entry);
    }

    private void append(CharSequence value) {
        runOnUiThread(() -> {
            if (isDestroyed()) return;
            SpannableStringBuilder text = new SpannableStringBuilder(output.getText()).append(value);
            while (text.length() > 32000) {
                int next = text.toString().indexOf("\n\n\n### ");
                if (next < 0) break;
                text.delete(0, next + 3);
            }
            output.setText(text);
            console.post(() -> console.scrollTo(0, output.getHeight()));
        });
    }

    private void run(String name, Test task) {
        try { task.run(); }
        catch (Exception | LinkageError e) {
            log(报错, "失败 · " + name + "\n" + android.util.Log.getStackTraceString(e));
            finishLog();
        }
    }

    private void execute(String name, Test task) {
        io.execute(() -> run(name, () -> {
            task.run();
            finishLog();
        }));
    }

    private void test(String name, Test task) {
        button(name, v -> execute(name, task));
    }

    private void picker(String name, String action, String type, boolean multi, int code) {
        button(name, v -> run(name, () -> {
            Intent intent = new Intent(action);
            if (type != null) intent.setType(type);
            if (!action.equals("android.provider.action.PICK_IMAGES") && type != null)
                intent.addCategory(Intent.CATEGORY_OPENABLE);
            if (multi) intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            if (code == SAVE) intent.putExtra(Intent.EXTRA_TITLE, filename());
            log(意图, action);
            waiting = true;
            startActivityForResult(intent, code);
        }));
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (!waiting) return;
        waiting = false;
        if (result != RESULT_OK || data == null) {
            log(result == RESULT_CANCELED ? 提示 : 报错, "取消或无返回数据 · result=" + result);
            finishLog(result == RESULT_CANCELED);
            return;
        }
        run("解析返回值", () -> {
            LinkedHashSet<Uri> set = new LinkedHashSet<>();
            if (data.getData() != null) set.add(data.getData());
            ClipData clip = data.getClipData();
            if (clip != null) for (int i = 0; i < clip.getItemCount(); i++) set.add(clip.getItemAt(i).getUri());
            set.remove(null);
            if (set.isEmpty()) throw new IOException("未返回 URI");
            ArrayList<Uri> uris = new ArrayList<>(set);
            ArrayList<String> paths = data.getStringArrayListExtra("blackbox.virtualPaths");
            log(意图, "返回 " + uris.size() + " 项 · flags=0x" + Integer.toHexString(data.getFlags())
                    + "\n映射 " + paths);
            Uri first = uris.get(0);
            if (code == TREE) lastTree = first;
            if (code == FILE) lastFiles = uris;
            execute("结果验证", () -> {
                if (code == TREE) listTree(first);
                else if (code == SAVE) writeUri(first);
                else for (int i = 0; i < uris.size(); i++)
                    inspect(uris.get(i), paths != null && i < paths.size() ? paths.get(i) : null);
            });
        });
    }

    private void inspect(Uri uri, String path) {
        log(uri.toString());
        String mapped = path;
        try (Cursor c = resolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                StringBuilder info = new StringBuilder();
                for (String key : new String[]{"_display_name", "_size", "mime_type", "_data"}) {
                    int i = c.getColumnIndex(key);
                    if (i < 0) continue;
                    String value = c.getString(i);
                    info.append(key).append(" = ").append(value).append('\n');
                    if ("_data".equals(key) && mapped == null) mapped = value;
                }
                if (info.length() > 0) log(info.toString().trim());
            }
        } catch (Exception e) { log(警告, "元数据 " + e); }
        String digest = null;
        try {
            digest = sample(resolver().openInputStream(uri));
            log("URI 读取成功 " + digest);
        } catch (Exception e) { log(报错, "URI 读取失败 " + e); }
        if (mapped == null || !mapped.startsWith("/")) { log(警告, "未提供绝对路径"); return; }
        try {
            String direct = sample(new FileInputStream(mapped));
            log("路径读取成功 " + direct);
            if (digest != null) {
                boolean same = direct.equals(digest);
                log(same ? 信息 : 警告, same ? "样本一致" : "样本不同");
            }
        } catch (Exception e) { log(报错, "路径读取失败 " + e); }
    }

    private static String sample(InputStream stream) throws Exception {
        if (stream == null) throw new IOException("空输入流");
        try (InputStream in = stream) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int total = 0, limit = 1024 * 1024;
            while (total < limit) {
                int n = in.read(buf, 0, Math.min(buf.length, limit - total));
                if (n < 0) break;
                md.update(buf, 0, n);
                total += n;
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
            return "前 " + total + " B · SHA-256 " + hex;
        }
    }

    private void listTree(Uri tree) throws Exception {
        String id = DocumentsContract.getTreeDocumentId(tree);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        log("目录 " + tree);
        String[] projection = {Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE};
        try (Cursor c = resolver().query(children, projection, null, null, null)) {
            if (c == null) throw new IOException("目录查询为空");
            StringBuilder names = new StringBuilder();
            int n = 0;
            while (n < 100 && c.moveToNext()) {
                names.append('\n').append(c.getString(0)).append(Document.MIME_TYPE_DIR.equals(c.getString(1))
                        ? "/" : "  " + c.getLong(2) + " B");
                n++;
            }
            log("共 " + c.getCount() + " 项 · 显示 " + n + names);
        }
    }

    private void writeTree() throws Exception {
        Uri tree = lastTree;
        if (tree == null) throw new IOException("没有目录记录");
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
        Uri doc = DocumentsContract.createDocument(resolver(), parent, "text/plain", filename());
        if (doc == null) throw new IOException("创建失败");
        writeUri(doc);
    }

    private static String filename() { return "BlackBoxTest-" + UUID.randomUUID() + ".txt"; }
    private static File downloads() {
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
    }

    private void writeUri(Uri uri) throws Exception {
        byte[] marker = filename().getBytes("UTF-8");
        log(动作, "写入 " + uri);
        try (OutputStream out = resolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IOException("空输出流");
            out.write(marker);
        }
        if (!sample(new ByteArrayInputStream(marker)).equals(sample(resolver().openInputStream(uri))))
            throw new IOException("回读不同");
        log("写入并回读成功 " + marker.length + " B");
    }

    private void sqliteExternal() throws Exception {
        File dir = new File("/storage/emulated/0/Android/data/" + getPackageName() + "/files/数据库测试");
        boolean made = !dir.isDirectory() && dir.mkdirs();
        String token = UUID.randomUUID().toString();
        File file = new File(dir, "BBTest-" + token + ".db");
        log("目录存在=" + dir.isDirectory() + "  路径=" + file);
        try {
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null,
                    SQLiteDatabase.CREATE_IF_NECESSARY)) {
                db.execSQL("CREATE TABLE probe (token TEXT)");
                db.execSQL("INSERT INTO probe VALUES (?)", new Object[]{token});
            }
            if (!file.isFile() || file.length() == 0) throw new IOException("普通文件接口未找到数据库");
            log("数据库已关闭，文件大小=" + file.length());
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(), null,
                    SQLiteDatabase.OPEN_READONLY);
                 Cursor rows = db.rawQuery("SELECT token FROM probe", null)) {
                if (!rows.moveToFirst() || !token.equals(rows.getString(0)))
                    throw new IOException("数据库重开后记录不一致");
            }
            log("SQLite 写入、关闭、只读重开和记录校验成功");
        } finally {
            if (file.exists() && !SQLiteDatabase.deleteDatabase(file)) log(警告, "清理测试数据库失败");
            if (made && !dir.delete()) log(警告, "测试目录未清理");
        }
    }

    private void media() throws Exception {
        if (Build.VERSION.SDK_INT < 29) throw new IOException("需要 Android 10+");
        ContentValues values = new ContentValues();
        String name = filename();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/");
        Uri uri = resolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("MediaStore 创建失败");
        try {
            writeUri(uri);
            File file = new File(downloads(), name);
            if (!sample(resolver().openInputStream(uri)).equals(sample(new FileInputStream(file))))
                throw new IOException("Download 路径与 URI 内容不同");
            log("路径与 URI 内容一致 " + file);
        } finally {
            int deleted = resolver().delete(uri, null, null);
            log(deleted == 1 ? 动作 : 警告, "清理 MediaStore 条目 " + deleted);
        }
    }

    private void probe(File dir) throws Exception { probe(dir, false); }
    private void fileMarker(File dir, String slot, boolean clear) throws IOException {
        if (dir == null) throw new IOException("目录不可用");
        File file = new File(dir, ".bbtester-isolation-v1");
        if (clear) {
            if (file.exists() && !file.delete()) throw new IOException("标记清除失败");
            return;
        }
        if (file.createNewFile()) {
            try (FileOutputStream stream = new FileOutputStream(file)) {
                stream.write(slot.charAt(0));
            }
            log(警告, "首次写入标记 " + slot + "，切换用户后再次验证");
        }
        try (FileInputStream stream = new FileInputStream(file)) {
            if (stream.read() != slot.charAt(0) || stream.read() != -1)
                throw new IOException("检测到其他标记或内容异常，未覆盖");
        }
        log("files 标记 " + slot + " 回读一致");
    }

    private void fileMarkers(String slot, boolean clear) throws IOException {
        log("内部目录");
        fileMarker(getFilesDir(), slot, clear);
        log("外部目录");
        fileMarker(getExternalFilesDir(null), slot, clear);
    }

    private void moveProbe(File root) throws IOException {
        if (root == null) throw new IOException("目录不可用");
        String id = UUID.randomUUID().toString();
        File left = new File(root, "起点-" + id), right = new File(root, "终点-" + id);
        File from = new File(left, "source"), to = new File(right, "moved");
        byte[] expected = id.getBytes("UTF-8");
        if (!left.mkdir()) throw new IOException("创建源目录失败");
        boolean created = false;
        try {
            created = right.mkdir();
            if (!created) throw new IOException("创建目标目录失败");
            try (FileOutputStream stream = new FileOutputStream(from)) { stream.write(expected); }
            try (ParcelFileDescriptor src = ParcelFileDescriptor.open(left, ParcelFileDescriptor.MODE_READ_ONLY);
                 ParcelFileDescriptor dst = ParcelFileDescriptor.open(right, ParcelFileDescriptor.MODE_READ_ONLY)) {
                NativeProbe.move(src.getFd(), dst.getFd());
            }
            if (from.exists()) throw new IOException("移动后源文件仍存在");
            try (DataInputStream in = new DataInputStream(new FileInputStream(to))) {
                byte[] actual = new byte[expected.length];
                in.readFully(actual);
                if (!Arrays.equals(actual, expected) || in.read() != -1) throw new IOException("移动后内容不一致");
            }
        } finally {
            if (from.exists() && !from.delete()) log(警告, "源文件清理失败");
            if (created && to.exists() && !to.delete()) log(警告, "目标文件清理失败");
            if (!left.delete()) log(警告, "源目录清理失败");
            if (created && !right.delete()) log(警告, "目标目录清理失败");
        }
    }

    private void concurrentMove() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Void>> jobs = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                final boolean external = (i & 1) != 0;
                jobs.add(() -> {
                    for (int round = 0; round < 4; round++) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                        moveProbe(external ? getExternalFilesDir(null) : getFilesDir());
                    }
                    return null;
                });
            }
            for (Future<Void> job : pool.invokeAll(jobs, 30, TimeUnit.SECONDS)) job.get();
            log("4 个线程完成 16 次跨目录移动及逐字节校验");
        } finally {
            pool.shutdownNow();
        }
    }

    private void inspectFiles(String label, File dir) throws IOException {
        if (dir == null) throw new IOException(label + "不可用");
        String raw = dir.getAbsolutePath(), canonical = dir.getCanonicalPath();
        boolean alias = raw.startsWith("/proc/self/fd/");
        boolean exposed = false;
        for (String path : new String[]{raw, canonical}) {
            if (path.contains("/blackbox/") || path.contains("/top.niunaijun.blackboxa")) exposed = true;
        }
        log(label + "  描述符别名=" + alias + "  规范化后变化=" + !raw.equals(canonical));
        if (exposed) log(警告, label + " 路径含黑盒宿主目录特征");
    }

    private void nativeProbe(File root, boolean descriptor) throws IOException {
        if (root == null) throw new IOException("目录不可用");
        String marker = UUID.randomUUID().toString();
        File base = new File(root, "路径 测试-" + marker);
        File input = new File(base, "java");
        File output = new File(base, "回读.txt");
        byte[] bytes = marker.getBytes("UTF-8");
        log(root + " · " + (descriptor ? "ParcelFileDescriptor → openat" : "libc open → openat"));
        if (!base.mkdir()) throw new IOException("创建测试目录失败");
        try {
            try (FileOutputStream out = new FileOutputStream(input)) { out.write(bytes); }
            if (descriptor) {
                try (ParcelFileDescriptor fd = ParcelFileDescriptor.open(base, ParcelFileDescriptor.MODE_READ_ONLY)) {
                    NativeProbe.run(base.getAbsolutePath(), fd.getFd(), marker);
                }
            } else {
                NativeProbe.run(base.getAbsolutePath(), -1, marker);
            }
            try (DataInputStream in = new DataInputStream(new FileInputStream(output))) {
                byte[] read = new byte[bytes.length];
                in.readFully(read);
                if (in.read() != -1 || !Arrays.equals(read, bytes)) throw new IOException("Java 回读不一致");
            }
            log("Java 和 C 双向回读一致，目录遍历、移动、属性及超长路径检查通过");
        } finally {
            if (input.exists() && !input.delete()) log(警告, "未清理输入文件");
            if (output.exists() && !output.delete()) log(警告, "未清理输出文件");
            if (!base.delete()) log(警告, "未清理测试目录");
        }
    }

    private void zipProbe(File root) throws IOException {
        if (root == null) throw new IOException("目录不可用");
        File archive = File.createTempFile("黑盒测试", ".zip", root);
        byte[] bytes = UUID.randomUUID().toString().getBytes("UTF-8");
        String entryName = "子目录/互读.txt";
        try {
            try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(archive))) {
                out.putNextEntry(new ZipEntry(entryName));
                out.write(bytes);
                out.closeEntry();
            }
            try (ZipFile zip = new ZipFile(archive)) {
                ZipEntry entry = zip.getEntry(entryName);
                if (entry == null) throw new IOException("ZIP 条目不存在");
                try (DataInputStream in = new DataInputStream(zip.getInputStream(entry))) {
                    byte[] read = new byte[bytes.length];
                    in.readFully(read);
                    if (!Arrays.equals(bytes, read) || in.read() != -1) throw new IOException("ZIP 内容不一致");
                }
            }
            log("ZipFile 回读一致 · " + root);
        } finally {
            if (!archive.delete()) log(警告, "未清理测试压缩包");
        }
    }

    private void watchProbe() throws Exception {
        // Avoid sharing an inotify watch descriptor with other observers of files/.
        File root = new File(getFilesDir(), "bb-watch-" + UUID.randomUUID());
        if (!root.mkdir()) throw new IOException("无法创建独立监听目录");
        try {
            log("按目录路径监听 · PID=" + android.os.Process.myPid());
            try {
                watchEvents(root, root.getAbsolutePath());
            } catch (IOException primary) {
                log(报错, "目录路径测试失败 · " + primary.getMessage());
                // Run only after stopWatching(). Concurrent registrations on the same
                // inode can replace the observer in Android's descriptor map.
                try (ParcelFileDescriptor dir = ParcelFileDescriptor.open(root, ParcelFileDescriptor.MODE_READ_ONLY)) {
                    log("对照 · 通过当前进程已打开的同一目录监听");
                    watchEvents(root, "/proc/self/fd/" + dir.getFd());
                    log("描述符对照通过，原路径测试仍失败");
                } catch (Exception control) {
                    if (control instanceof InterruptedException) Thread.currentThread().interrupt();
                    primary.addSuppressed(control);
                    log(报错, "描述符对照失败 · " + control);
                }
                throw primary;
            }
        } finally {
            if (!root.delete()) log(警告, "未清理监听目录");
        }
    }

    private void describeObserver(FileObserver observer) {
        // Public startWatching() returns void. Some releases hide the result.
        String registration = "系统未公开";
        for (String field : new String[]{"mDescriptors", "mDescriptor"}) {
            try {
                java.lang.reflect.Field f = FileObserver.class.getDeclaredField(field);
                f.setAccessible(true);
                Object value = f.get(observer);
                registration = value instanceof int[] ? Arrays.toString((int[]) value) : String.valueOf(value);
                break;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Diagnostic only. Actual callbacks decide pass/fail.
            }
        }
        log("监听注册 wd=" + registration);
    }

    private void watchEvents(File root, String watchPath) throws Exception {
        File target = new File(root, "监听-" + UUID.randomUUID());
        AtomicInteger callbacks = new AtomicInteger();
        AtomicInteger matching = new AtomicInteger();
        CountDownLatch created = new CountDownLatch(1);
        CountDownLatch deleted = new CountDownLatch(1);
        FileObserver observer = new FileObserver(watchPath, FileObserver.CREATE | FileObserver.DELETE) {
            @Override public void onEvent(int event, String name) {
                callbacks.incrementAndGet();
                if (!target.getName().equals(name)) return;
                matching.incrementAndGet();
                if ((event & CREATE) != 0) created.countDown();
                if ((event & DELETE) != 0) deleted.countDown();
            }
        };
        boolean owned = false;
        try {
            observer.startWatching();
            describeObserver(observer);
            owned = target.createNewFile();
            if (!owned) throw new IOException("无法创建监听测试文件");
            boolean sawCreate = created.await(3, TimeUnit.SECONDS);
            if (!target.delete()) throw new IOException("无法删除监听测试文件");
            owned = false;
            boolean sawDelete = deleted.await(3, TimeUnit.SECONDS);
            log("回调=" + callbacks.get() + "  同名=" + matching.get()
                    + "  CREATE=" + sawCreate + "  DELETE=" + sawDelete);
            if (!sawCreate || !sawDelete) throw new IOException(callbacks.get() == 0 ? "未收到任何目录事件"
                    : matching.get() == 0 ? "回调文件名不匹配" : "缺少事件或回调超时");
            log("收到同名文件的 CREATE 和 DELETE 事件");
        } finally {
            observer.stopWatching();
            if (owned && !target.delete()) log(警告, "未清理监听测试文件");
        }
    }


    private byte[] png() throws IOException {
        Bitmap image = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        try {
            image.eraseColor(0xFF00776F);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, buffer))
                throw new IOException("PNG 编码失败");
            return buffer.toByteArray();
        } finally { image.recycle(); }
    }

    private void probe(File dir, boolean picture) throws Exception {
        if (dir == null) throw new IOException("目录不可用");
        boolean exists = dir.exists();
        boolean directory = dir.isDirectory();
        log(dir + "  存在=" + exists + "  可写=" + dir.canWrite()
                + "  是目录=" + directory + "  是普通文件=" + dir.isFile());
        if (!directory) {
            if (!exists) log(动作, "mkdirs()=" + dir.mkdirs());
            if (!dir.isDirectory()) {
                throw new IOException((dir.exists() ? "路径存在但未识别为目录" : "无法创建目录") + " " + dir);
            }
        }
        File file = File.createTempFile("BBTest", picture ? ".png" : ".txt", dir);
        try {
            byte[] marker = picture ? png() : filename().getBytes("UTF-8");
            try (FileOutputStream out = new FileOutputStream(file)) { out.write(marker); }
            if (!sample(new ByteArrayInputStream(marker)).equals(sample(new FileInputStream(file))))
                throw new IOException("回读不同");
            log("写入并回读成功 " + file.getCanonicalPath());
            if (!file.isFile() || file.isDirectory()) throw new IOException("临时文件类型异常 " + file);
        } finally { if (!file.delete()) log(警告, "清理失败 " + file); }
    }

    private void aliases() throws Exception {
        File dir = downloads();
        if (!dir.isDirectory()) throw new IOException("不存在 " + dir);
        File file = File.createTempFile("BBTest", ".txt", dir);
        try {
            try (FileOutputStream out = new FileOutputStream(file)) { out.write(filename().getBytes("UTF-8")); }
            String expected = sample(new FileInputStream(file));
            log("基准 " + file);
            for (String root : new String[]{"/sdcard", "/mnt/sdcard", "/storage/self/primary",
                    "/storage/emulated/0", "/storage/emulated/legacy"}) {
                File candidate = new File(root + "/Download", file.getName());
                try { boolean same = expected.equals(sample(new FileInputStream(candidate)));
                    log(same ? 信息 : 警告, root + (same ? "  一致" : "  不同")); }
                catch (Exception e) {
                    boolean legacy = root.equals("/mnt/sdcard") || root.equals("/storage/emulated/legacy");
                    boolean unavailable = e instanceof FileNotFoundException || e instanceof SecurityException;
                    log(legacy && unavailable ? 警告 : 报错, root + "  " + e);
                }
            }
        } finally { if (!file.delete()) log(警告, "清理失败 " + file); }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("pageMarker", marker);
        state.putInt("activeId", activeId);
        state.putString("pending", pending.name());
        state.putBundle("results", new Bundle(results));
        state.putString("active", active);
        state.putBoolean("waiting", waiting);
        state.putCharSequence("log", new SpannableString(output.getText()));
        state.putParcelable("tree", lastTree);
        state.putParcelableArrayList("files", new ArrayList<>(lastFiles));
    }

    @Override protected void onDestroy() {
        event("destroy");
        releaseWeb();
        io.shutdownNow();
        super.onDestroy();
    }
}
