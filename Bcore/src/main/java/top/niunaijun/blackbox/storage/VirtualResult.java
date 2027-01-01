package top.niunaijun.blackbox.storage;

import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;
import top.niunaijun.blackbox.core.env.BEnvironment;

/** Build a fresh result. Never forward picker extras, ClipData or source grants. */
final class VirtualResult {
    private final String authority;
    private final int user;
    private final File root;
    private final boolean tree;
    private final SharedPreferences.Editor registry;
    private final ArrayList<String> paths = new ArrayList<>(), relative = new ArrayList<>();
    private ClipData clip;
    private String firstType;

    VirtualResult(Context context, int user, boolean tree) throws IOException {
        this.user = user;
        this.tree = tree;
        root = BEnvironment.getExternalUserDir(user).getCanonicalFile();
        authority = context.getPackageName() + ".blackbox.imports";
        registry = context.getSharedPreferences("imports", Context.MODE_PRIVATE).edit();
    }

    void add(File file, String type) throws IOException {
        String path = MirrorPath.relative(root, file);
        if (tree ? !file.isDirectory() : !file.isFile()) throw new IOException("Invalid selection");
        String id = user + ":" + UUID.randomUUID();
        if (tree) type = Document.MIME_TYPE_DIR;
        registry.putString(id, file.getName()).putString(id + ":relative", path);
        if (type != null) registry.putString(id + ":mime", type);
        Uri uri = tree ? DocumentsContract.buildTreeDocumentUri(authority, id)
                : DocumentsContract.buildDocumentUri(authority, id);
        paths.add(ImportProvider.mapped(file, user));
        relative.add(path);
        if (clip == null) {
            firstType = type;
            clip = new ClipData("Virtual disk", new String[]{type == null ? "*/*" : type}, new ClipData.Item(uri));
        } else {
            clip.addItem(new ClipData.Item(uri));
        }
    }

    Intent finish(boolean multiple) throws IOException {
        if (clip == null || Thread.currentThread().isInterrupted() || !registry.commit())
            throw new IOException("No virtual result");
        Intent result = new Intent();
        if (paths.size() == 1) result.setDataAndType(clip.getItemAt(0).getUri(), firstType);
        if (multiple || paths.size() > 1) result.setClipData(clip);
        result.putStringArrayListExtra("blackbox.virtualPaths", paths);
        result.putStringArrayListExtra("blackbox.relativePaths", relative);
        result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | (tree ? Intent.FLAG_GRANT_PREFIX_URI_PERMISSION : 0));
        return result;
    }
}
