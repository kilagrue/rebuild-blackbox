package top.niunaijun.blackbox.storage;

import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsProvider;
import android.provider.DocumentsContract.Document;
import android.webkit.MimeTypeMap;

import java.io.*;
import java.util.Locale;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.BlackBoxCore;

public final class ImportProvider extends DocumentsProvider {
    private static final String[] COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_FLAGS,
            Document.COLUMN_LAST_MODIFIED, "_data"};

    @Override public boolean onCreate() { return true; }

    // Only issue document IDs for completed imports. No browsable host roots.
    @Override public Cursor queryRoots(String[] projection) {
        return new MatrixCursor(projection == null ? new String[]{"root_id"} : projection);
    }

    static String mapped(File file, int user) {
        try {
            String relative = MirrorPath.relative(BEnvironment.getExternalUserDir(user), file);
            return VirtualPaths.externalRoot(BlackBoxCore.getHostUserId()) + "/" + relative;
        } catch (IOException e) { return null; }
    }

    private File resolve(String id) throws FileNotFoundException {
        try {
            String[] parts = id.split("/", -1);
            String token = parts[0];
            if (!token.matches("[0-9]+:[a-f0-9-]{36}")) throw new IOException();
            int user = Integer.parseInt(token.split(":")[0]);
            String name = getContext().getSharedPreferences("imports", Context.MODE_PRIVATE).getString(token, null);
            File base = new File(BEnvironment.getExternalUserDir(user), "Download/Imports/" + token.substring(token.indexOf(':') + 1));
            String relative = getContext().getSharedPreferences("imports", Context.MODE_PRIVATE)
                    .getString(token + ":relative", null);
            // Older URI tokens still point to their original 2.2.2 copies.
            File file = relative == null ? ImportFiles.child(base, name)
                    : MirrorPath.resolve(BEnvironment.getExternalUserDir(user).getCanonicalFile(), relative);
            for (int i = 1; i < parts.length; i++) file = ImportFiles.child(file, parts[i]);
            if (file.exists()) return file;
        } catch (IOException | NumberFormatException ignored) {}
        throw new FileNotFoundException("Unknown import");
    }

    private void row(MatrixCursor cursor, String id, File file) {
        String name = file.getName();
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        if (id.indexOf('/') < 0) {
            type = getContext().getSharedPreferences("imports", Context.MODE_PRIVATE).getString(id + ":mime", type);
        }
        MatrixCursor.RowBuilder r = cursor.newRow();
        for (String key : cursor.getColumnNames()) {
            switch (key) {
                case Document.COLUMN_DOCUMENT_ID: r.add(id); break;
                case Document.COLUMN_DISPLAY_NAME: r.add(name); break;
                case Document.COLUMN_MIME_TYPE: r.add(file.isDirectory() ? Document.MIME_TYPE_DIR :
                        type == null ? "application/octet-stream" : type); break;
                case Document.COLUMN_SIZE: r.add(file.length()); break;
                case Document.COLUMN_LAST_MODIFIED: r.add(file.lastModified()); break;
                case Document.COLUMN_FLAGS: r.add(file.isDirectory() ? Document.FLAG_DIR_SUPPORTS_CREATE : Document.FLAG_SUPPORTS_WRITE); break;
                case "_data": r.add(mapped(file, Integer.parseInt(id.split(":")[0]))); break;
                default: r.add(null);
            }
        }
    }

    @Override public Cursor queryDocument(String id, String[] projection) throws FileNotFoundException {
        MatrixCursor result = new MatrixCursor(projection == null ? COLUMNS : projection);
        row(result, id, resolve(id));
        return result;
    }

    @Override public Cursor queryChildDocuments(String id, String[] projection, String sort) throws FileNotFoundException {
        MatrixCursor result = new MatrixCursor(projection == null ? COLUMNS : projection);
        File[] children = resolve(id).listFiles();
        if (children == null) throw new FileNotFoundException();
        for (File child : children) {
            String childId = id + "/" + child.getName();
            row(result, childId, resolve(childId));
        }
        return result;
    }

    @Override public boolean isChildDocument(String parent, String child) {
        if (!child.startsWith(parent + "/")) return false;
        try { return resolve(parent).isDirectory() && resolve(child).exists(); }
        catch (FileNotFoundException e) { return false; }
    }

    @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal)
            throws FileNotFoundException {
        File file = resolve(id);
        if (!file.isFile()) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode));
    }

    @Override public String createDocument(String parent, String mime, String name) throws FileNotFoundException {
        try {
            File file = ImportFiles.child(resolve(parent), name);
            if (Document.MIME_TYPE_DIR.equals(mime) ? file.mkdir() : file.createNewFile()) return parent + "/" + name;
        } catch (IOException ignored) {}
        throw new FileNotFoundException("Cannot create copy");
    }
}
