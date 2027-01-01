package top.niunaijun.blackbox.storage;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.*;
import android.webkit.MimeTypeMap;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import top.niunaijun.blackbox.core.env.BEnvironment;

final class VirtualPicker {
    private final ImportActivity host;
    private final int user, limit;
    private final boolean tree, save, photo;
    private final String mime;
    private final String[] types;
    private final File root;
    private File current, exporting;
    private final LinkedHashSet<File> selected = new LinkedHashSet<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ListView list;
    private final TextView path, empty;
    private final EditText name;
    private final Button confirm, back;
    private int generation;
    private boolean busy;

    VirtualPicker(ImportActivity host, int user, boolean tree, Intent request) throws IOException {
        this.host = host;
        this.user = user;
        this.tree = tree;
        String action = request.getStringExtra("action");
        save = Intent.ACTION_CREATE_DOCUMENT.equals(action);
        photo = "android.provider.action.PICK_IMAGES".equals(action);
        mime = request.getStringExtra("mime");
        types = request.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
        limit = tree || save ? 1 : photo ? Math.max(1, request.getIntExtra("android.provider.extra.PICK_IMAGES_MAX", 1))
                : request.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) ? Integer.MAX_VALUE : 1;
        root = BEnvironment.getExternalUserDir(user).getCanonicalFile();
        if (!root.isDirectory() && !root.mkdirs() && !root.isDirectory()) throw new IOException();
        current = root;
        LinearLayout page = new LinearLayout(host);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xfff5f8fa);
        host.getWindow().setStatusBarColor(0xff14263b);
        LinearLayout bar = row(page);
        bar.setBackgroundColor(0xff14263b);
        TextView title = new TextView(host);
        title.setText(save ? "虚拟磁盘 · 另存为" : tree ? "虚拟磁盘 · 选择目录" : "虚拟磁盘");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xffffffff);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        button(bar, "取消", v -> host.finish()).setTextColor(0xffffffff);
        LinearLayout nav = row(page);
        back = button(nav, "上级", v -> up());
        path = new TextView(host);
        path.setTextColor(0xff14263b);
        path.setTextSize(15);
        path.setMaxLines(2);
        path.setEllipsize(android.text.TextUtils.TruncateAt.START);
        nav.addView(path, new LinearLayout.LayoutParams(0, -2, 1));
        button(nav, "新建目录", v -> folder());
        list = new ListView(host);
        list.setBackgroundColor(0xffffffff);
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        empty = new TextView(host);
        empty.setGravity(Gravity.CENTER);
        page.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setEmptyView(empty);
        name = new EditText(host);
        if (save) {
            name.setSingleLine();
            name.setHint("文件名");
            name.setText(request.getStringExtra(Intent.EXTRA_TITLE));
            page.addView(name, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout bottom = row(page);
        if (!save) button(bottom, "从设备导入", v -> host.importFromDevice());
        bottom.addView(new Space(host), new LinearLayout.LayoutParams(0, 1, 1));
        confirm = button(bottom, "", v -> accept());
        confirm.setBackgroundColor(0xff00776f);
        confirm.setTextColor(0xffffffff);
        host.setContentView(page);
        refresh();
    }

    private LinearLayout row(LinearLayout page) {
        LinearLayout row = new LinearLayout(host);
        int pad = (int)(10 * host.getResources().getDisplayMetrics().density);
        row.setPadding(pad, pad / 2, pad, pad / 2);
        row.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private Button button(LinearLayout row, String text, View.OnClickListener click) {
        Button b = new Button(host, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextColor(0xff00776f);
        b.setOnClickListener(click);
        row.addView(b);
        return b;
    }

    private void message(String text) { Toast.makeText(host, text, Toast.LENGTH_SHORT).show(); }

    private String type(File file) {
        String filename = file.getName();
        String extension = filename.substring(filename.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if ("apk".equals(extension)) return "application/vnd.android.package-archive";
        String result = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return result == null ? "application/octet-stream" : result;
    }

    private boolean matches(File file) {
        String actual = type(file);
        if (photo && !actual.startsWith("image/") && !actual.startsWith("video/")) return false;
        if (types != null && types.length > 0) {
            for (String filter : types) if (filter != null && ClipDescription.compareMimeTypes(actual, filter)) return true;
            return false;
        }
        return mime == null || ClipDescription.compareMimeTypes(actual, mime);
    }

    private void update() {
        confirm.setText(save ? "保存" : tree ? "选择此目录" : "打开 (" + selected.size() + ")");
        confirm.setEnabled(save || (tree ? !current.equals(root) : !selected.isEmpty()));
        confirm.setAlpha(confirm.isEnabled() ? 1f : .45f);
    }

    private void refresh() {
        File dir = current;
        int revision = ++generation;
        back.setEnabled(!dir.equals(root));
        path.setText(dir.equals(root) ? "/" : dir.getAbsolutePath().substring(root.getAbsolutePath().length()));
        update();
        list.setAdapter(null);
        empty.setText("读取中…");
        io.execute(() -> {
            List<File> items = new ArrayList<>();
            File[] entries = dir.listFiles();
            if (entries != null) for (File f : entries) {
                try {
                    MirrorPath.relative(root, f);
                    if (f.isDirectory() || (!tree && f.isFile() && matches(f))) items.add(f);
                } catch (IOException ignored) {}
            }
            Collections.sort(items, (a, b) -> {
                int order = Boolean.compare(b.isDirectory(), a.isDirectory());
                return order != 0 ? order : a.getName().compareToIgnoreCase(b.getName());
            });
            host.runOnUiThread(() -> {
                if (revision != generation || host.isDestroyed()) return;
                empty.setText(entries == null ? "无法读取目录" : "没有可选项目");
                ArrayAdapter<File> adapter = new ArrayAdapter<File>(host, android.R.layout.simple_list_item_1, items) {
                    @Override public View getView(int position, View recycled, ViewGroup parent) {
                        TextView t = (TextView)super.getView(position, recycled, parent);
                        File f = getItem(position);
                        boolean checked = selected.contains(f);
                        t.setText((checked ? "✓   " : "") + f.getName() + (f.isDirectory() ? "  /" : ""));
                        t.setTextColor(f.isDirectory() || checked ? 0xff00776f : 0xff14263b);
                        t.setBackgroundColor(checked ? 0xffdcf5ef : 0xffffffff);
                        return t;
                    }
                };
                list.setAdapter(adapter);
                list.setOnItemClickListener((p, v, i, id) -> {
                    File f = items.get(i);
                    if (f.isDirectory()) { current = f; refresh(); return; }
                    if (save) { name.setText(f.getName()); return; }
                    if (!selected.remove(f)) {
                        if (limit == 1) selected.clear();
                        if (selected.size() >= limit) { message("已达到选择上限"); return; }
                        selected.add(f);
                    }
                    adapter.notifyDataSetChanged();
                    update();
                });
                list.setOnItemLongClickListener((p, v, i, id) -> {
                    File f = items.get(i);
                    if (!f.isFile()) return false;
                    new AlertDialog.Builder(host).setTitle("导出到设备？").setMessage(f.getName())
                            .setNegativeButton("取消", null).setPositiveButton("导出", (dialog, which) -> {
                                exporting = f;
                                try {
                                    host.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                            .addCategory(Intent.CATEGORY_OPENABLE).setType(type(f))
                                            .putExtra(Intent.EXTRA_TITLE, f.getName()), 2);
                                } catch (RuntimeException e) { message("无法打开设备保存位置"); }
                            }).show();
                    return true;
                });
            });
        });
    }

    boolean up() {
        if (busy || current.equals(root)) return false;
        current = current.getParentFile();
        refresh();
        return true;
    }

    private void folder() {
        EditText field = new EditText(host);
        field.setSingleLine();
        new AlertDialog.Builder(host).setTitle("新建目录").setView(field).setNegativeButton("取消", null)
                .setPositiveButton("创建", (dialog, which) -> {
                    try {
                        File dir = ImportFiles.child(current, field.getText().toString());
                        MirrorPath.relative(root, dir);
                        if (!dir.mkdir()) throw new IOException();
                        current = dir;
                        refresh();
                    } catch (IOException e) { message("目录名无效或已存在"); }
                }).show();
    }

    void busy() {
        busy = true;
        generation++;
        host.setContentView(new ProgressBar(host));
    }

    private void accept() {
        if (busy) return;
        List<File> targets = tree ? Collections.singletonList(current) : new ArrayList<>(selected);
        String filename = name.getText().toString();
        busy = true;
        host.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        io.execute(() -> {
            File created = null;
            try {
                VirtualResult result = new VirtualResult(host, user, tree);
                if (save) {
                    File file = ImportFiles.child(current, filename);
                    MirrorPath.relative(root, file);
                    if (!file.createNewFile()) throw new IOException();
                    created = file;
                    result.add(file, mime == null || mime.contains("*") ? type(file) : mime);
                } else {
                    for (File f : targets) result.add(f, type(f));
                }
                Intent data = result.finish(limit > 1);
                host.runOnUiThread(() -> {
                    host.setResult(Activity.RESULT_OK, data);
                    host.finish();
                });
            } catch (Exception e) {
                if (created != null) created.delete();
                host.runOnUiThread(() -> {
                    busy = false;
                    host.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                    message(save ? "文件名无效、已存在或不可写" : "无法打开所选项目");
                });
            }
        });
    }

    void exportTo(Uri uri) {
        File source = exporting;
        exporting = null;
        if (uri == null || source == null || !"content".equals(uri.getScheme())) return;
        io.execute(() -> {
            try {
                MirrorPath.relative(root, source);
                android.content.pm.ProviderInfo info = host.getPackageManager().resolveContentProvider(uri.getAuthority(), 0);
                if (info == null || info.applicationInfo.uid == android.os.Process.myUid()) throw new IOException();
                try (InputStream in = new FileInputStream(source);
                     OutputStream out = host.getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException();
                    byte[] block = new byte[65536];
                    int n;
                    while ((n = in.read(block)) >= 0) out.write(block, 0, n);
                }
                host.runOnUiThread(() -> message("已导出"));
            } catch (Exception e) { host.runOnUiThread(() -> message("导出失败")); }
        });
    }

    void close() { io.shutdownNow(); }
}
