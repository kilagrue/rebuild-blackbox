package top.niunaijun.blackbox.storage;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.OpenableColumns;
import android.util.Log;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.env.BEnvironment;

public final class ImportActivity extends Activity {
    private static final String TAG = "BlackBoxImport";
    private final ImportFiles files = new ImportFiles();
    private Thread worker;
    private boolean tree;
    private int user;

    public static Intent wrap(Intent source, int user) {
        if (Intent.ACTION_CHOOSER.equals(source.getAction())) source = source.getParcelableExtra(Intent.EXTRA_INTENT);
        String action = source.getAction();
        if (Intent.ACTION_CREATE_DOCUMENT.equals(action)) return null;
        Intent bridge = new Intent(BlackBoxCore.getContext(), ImportActivity.class);
        bridge.putExtra("user", user).putExtra("action", action).putExtra("mime", source.getType());
        bridge.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, source.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
        bridge.putExtra(Intent.EXTRA_MIME_TYPES, source.getStringArrayExtra(Intent.EXTRA_MIME_TYPES));
        bridge.putExtra(Intent.EXTRA_LOCAL_ONLY, source.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
        bridge.putExtra("android.provider.extra.PICK_IMAGES_MAX", source.getIntExtra("android.provider.extra.PICK_IMAGES_MAX", 1));
        return bridge;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("导入虚拟磁盘");
        Intent request = getIntent();
        user = request.getIntExtra("user", -1);
        String action = request.getStringExtra("action");
        tree = Intent.ACTION_OPEN_DOCUMENT_TREE.equals(action);
        if (user < 0 || (!tree && !Intent.ACTION_GET_CONTENT.equals(action)
                && !Intent.ACTION_OPEN_DOCUMENT.equals(action) && !"android.provider.action.PICK_IMAGES".equals(action))) {
            finish();
            return;
        }
        if (state != null) {
            if (state.getBoolean("pending")) finish();
            return;
        }
        // Use the system document UI for GET_CONTENT too. An arbitrary
        // third-party picker must not nominate a URI for the host to copy.
        Intent picker = new Intent(Intent.ACTION_GET_CONTENT.equals(action)
                ? Intent.ACTION_OPEN_DOCUMENT : action);
        if (!tree) {
            String mime = request.getStringExtra("mime");
            if ("android.provider.action.PICK_IMAGES".equals(action)) {
                if (mime != null) picker.setType(mime);
                int max = request.getIntExtra("android.provider.extra.PICK_IMAGES_MAX", 1);
                if (max > 1) picker.putExtra("android.provider.extra.PICK_IMAGES_MAX", max);
            } else {
                picker.addCategory(Intent.CATEGORY_OPENABLE).setType(mime == null ? "*/*" : mime);
                picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, request.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
                picker.putExtra(Intent.EXTRA_LOCAL_ONLY, request.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
                String[] types = request.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
                if (types != null) picker.putExtra(Intent.EXTRA_MIME_TYPES, types);
            }
        }
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            for (android.content.pm.ResolveInfo info : pm.queryIntentActivities(picker,
                    android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)) {
                android.content.pm.ActivityInfo activity = info.activityInfo;
                if (activity != null && activity.exported &&
                        (activity.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0) {
                    picker.setComponent(new ComponentName(activity.packageName, activity.name));
                    break;
                }
            }
            if (picker.getComponent() == null) throw new ActivityNotFoundException();
            startActivityForResult(picker, 1);
        }
        catch (RuntimeException e) { fail(e); }
    }

    private boolean pending;
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("pending", pending);
        super.onSaveInstanceState(state);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != 1 || result != RESULT_OK || data == null) { finish(); return; }
        pending = true;
        if (tree) {
            new AlertDialog.Builder(this).setTitle("复制所选文件夹？")
                    .setMessage("将包含子目录的副本保存到虚拟磁盘对应目录，同一虚拟用户的应用可访问。修改不会同步回原目录。上限为 512 MiB、2048 个条目、32 层。")
                    .setPositiveButton("复制", (d, w) -> begin(data))
                    .setNegativeButton("取消", (d, w) -> finish()).setOnCancelListener(d -> finish()).show();
        } else begin(data);
    }

    private void begin(Intent data) {
        setTitle("正在复制到虚拟磁盘…");
        worker = new Thread(() -> {
            try {
                Intent result = copySelection(data);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        setResult(RESULT_OK, result);
                        finish();
                    } else new Thread(files::rollback).start();
                });
            } catch (Exception e) {
                files.rollback();
                runOnUiThread(() -> fail(e));
            }
        }, TAG);
        worker.start();
    }

    private Intent copySelection(Intent data) throws IOException {
        Set<Uri> selection = new LinkedHashSet<>();
        if (data.getData() != null) selection.add(data.getData());
        ClipData clip = data.getClipData();
        if (!tree && clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) selection.add(clip.getItemAt(i).getUri());
        }
        if (selection.isEmpty()) throw new IOException("Empty selection");
        File root = BEnvironment.getExternalUserDir(user).getCanonicalFile();
        SharedPreferences.Editor registry = getSharedPreferences("imports", MODE_PRIVATE).edit();
        String authority = getPackageName() + ".blackbox.imports";
        Intent result = new Intent();
        ArrayList<String> paths = new ArrayList<>();
        ClipData output = null;
        for (Uri uri : selection) {
            if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null)
                throw new IOException("Unsupported selection");
            android.content.pm.ProviderInfo provider = getPackageManager().resolveContentProvider(uri.getAuthority(), 0);
            if (provider == null || provider.applicationInfo.uid == android.os.Process.myUid())
                throw new IOException("Cannot import from the host");
            String uuid = UUID.randomUUID().toString();
            Uri doc = tree ? DocumentsContract.buildDocumentUriUsingTree(uri, DocumentsContract.getTreeDocumentId(uri)) : uri;
            String name = null;
            try (Cursor c = getContentResolver().query(doc, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            }
            if (name == null || name.isEmpty()) name = tree ? "Folder" : "File";
            ImportFiles.child(root, name);
            String relative = relativePath(doc, name);
            if (relative == null) relative = "Download/Imports/" + uuid + "/" + name;
            File target = MirrorPath.resolve(root, relative);
            files.ensureDir(target.getParentFile());
            copy(doc, target, tree, 0);
            String id = user + ":" + uuid;
            registry.putString(id, name).putString(id + ":relative", relative);
            String mime = tree ? Document.MIME_TYPE_DIR : getContentResolver().getType(doc);
            if (mime != null) registry.putString(id + ":mime", mime);
            Uri local = tree ? DocumentsContract.buildTreeDocumentUri(authority, id)
                    : DocumentsContract.buildDocumentUri(authority, id);
            paths.add(ImportProvider.mapped(target, user));
            if (output == null) {
                output = ClipData.newRawUri("Import", local);
                if (selection.size() == 1) result.setDataAndType(local, mime);
            } else output.addItem(new ClipData.Item(local));
        }
        if (Thread.currentThread().isInterrupted() || !registry.commit()) throw new IOException("Import canceled");
        if (clip != null || selection.size() > 1) result.setClipData(output);
        result.putStringArrayListExtra("blackbox.virtualPaths", paths);
        result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | (tree ? Intent.FLAG_GRANT_PREFIX_URI_PERMISSION : 0));
        return result;
    }

    private String column(Uri uri, String key) {
        try (Cursor cursor = getContentResolver().query(uri, new String[]{key}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getColumnIndex(key) >= 0)
                return cursor.getString(cursor.getColumnIndex(key));
        } catch (RuntimeException ignored) {
            // Scoped storage and cloud providers may omit filesystem metadata.
        }
        return null;
    }

    private String relativePath(Uri doc, String name) {
        int host = BlackBoxCore.getHostUserId();
        String authority = doc.getAuthority();
        String id = DocumentsContract.isDocumentUri(this, doc) ? DocumentsContract.getDocumentId(doc) : null;
        String path = MirrorPath.document(authority, id, host);
        if (path != null) return path;
        android.content.pm.ProviderInfo info = getPackageManager().resolveContentProvider(authority, 0);
        if (info == null || (info.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0)
            return null;
        path = metadataPath(doc, name, host);
        if (path != null) return path;
        // getMediaUri is public since API 29, but this module compiles against 28.
        // Query only the equivalent URI for the selected document.
        if (id != null && android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                Uri media = (Uri) android.provider.MediaStore.class
                        .getMethod("getMediaUri", Context.class, Uri.class).invoke(null, this, doc);
                if (media != null && !media.equals(doc)) {
                    path = metadataPath(media, name, host);
                    if (path != null) return path;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Not every document has an accessible MediaStore entry.
            }
        }
        if ("com.android.providers.downloads.documents".equals(authority) && id != null
                && id.matches("[0-9]+")) return "Download/" + name;
        return null;
    }

    private String metadataPath(Uri doc, String name, int host) {
        String path = MirrorPath.absolute(column(doc, "_data"), host);
        if (path != null && !path.startsWith(".transforms/") && new File(path).getName().equals(name)) return path;
        String dir = column(doc, "relative_path");
        if (dir != null && !dir.startsWith("/")) return dir + (dir.isEmpty() || dir.endsWith("/") ? "" : "/") + name;
        return null;
    }

    private void copy(Uri doc, File target, boolean directory, int depth) throws IOException {
        files.count(depth);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
        if (!directory) {
            files.copy(getContentResolver().openInputStream(doc), target);
            return;
        }
        files.ensureDir(target);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(doc, DocumentsContract.getDocumentId(doc));
        String[] projection = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE};
        try (Cursor c = getContentResolver().query(children, projection, null, null, null)) {
            if (c == null || c.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING)) throw new IOException("Directory unavailable");
            while (c.moveToNext()) {
                copy(DocumentsContract.buildDocumentUriUsingTree(doc, c.getString(0)),
                        ImportFiles.child(target, c.getString(1)), Document.MIME_TYPE_DIR.equals(c.getString(2)), depth + 1);
            }
        }
    }

    private void fail(Exception e) {
        Log.w(TAG, "Import failed: " + e.getClass().getSimpleName());
        if (!isFinishing() && !isDestroyed()) {
            Toast.makeText(this, e instanceof ImportFiles.Conflict ? "虚拟磁盘已有不同内容的同名文件，未覆盖" : "导入失败，请检查读取权限、文件大小和可用空间", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override protected void onDestroy() {
        if (worker != null) worker.interrupt();
        super.onDestroy();
    }
}
