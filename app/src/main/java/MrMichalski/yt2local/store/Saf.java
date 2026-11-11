package MrMichalski.yt2local.store;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Saf {

    private static final String TAG = "Saf";

    public static final int TAKE_FLAGS =
            Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    private Saf() {
    }

    public static Uri treeRoot(Uri treeUri) {
        return DocumentsContract.buildDocumentUriUsingTree(
                treeUri, DocumentsContract.getTreeDocumentId(treeUri));
    }

    public static Map<String, Uri> listChildren(Context ctx, Uri folderDocUri) {
        Map<String, Uri> out = new LinkedHashMap<>();
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                folderDocUri, DocumentsContract.getDocumentId(folderDocUri));

        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        };
        try (Cursor c = ctx.getContentResolver().query(childrenUri, projection, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                String docId = c.getString(0);
                String name = c.getString(1);
                if (name == null || docId == null) continue;
                out.put(name, DocumentsContract.buildDocumentUriUsingTree(folderDocUri, docId));
            }
        } catch (Exception e) {
            Log.w(TAG, "listing " + folderDocUri + " failed", e);
        }
        return out;
    }

    @Nullable
    public static Uri findChild(Context ctx, Uri folderDocUri, String displayName) {
        return listChildren(ctx, folderDocUri).get(displayName);
    }

    @Nullable
    public static Uri ensureFolder(Context ctx, Uri parentDocUri, String displayName) {
        Uri existing = findChild(ctx, parentDocUri, displayName);
        if (existing != null) return existing;
        try {
            return DocumentsContract.createDocument(ctx.getContentResolver(), parentDocUri,
                    DocumentsContract.Document.MIME_TYPE_DIR, displayName);
        } catch (Exception e) {
            Log.w(TAG, "could not create folder " + displayName, e);
            return null;
        }
    }

    @Nullable
    public static Uri ensureFile(Context ctx, Uri folderDocUri, String displayName, String mime) {
        Uri existing = findChild(ctx, folderDocUri, displayName);
        if (existing != null) return existing;
        try {
            return DocumentsContract.createDocument(
                    ctx.getContentResolver(), folderDocUri, mime, displayName);
        } catch (Exception e) {
            Log.w(TAG, "could not create file " + displayName, e);
            return null;
        }
    }

    public static String readText(Context ctx, Uri docUri) throws IOException {
        try (InputStream in = ctx.getContentResolver().openInputStream(docUri)) {
            if (in == null) throw new IOException("cannot open " + docUri);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
            }
            return buf.toString(StandardCharsets.UTF_8.name());
        }
    }

    public static void writeText(Context ctx, Uri docUri, String text) throws IOException {
        try (OutputStream out = openTruncating(ctx.getContentResolver(), docUri)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        }
    }

    private static OutputStream openTruncating(ContentResolver resolver, Uri docUri)
            throws IOException {
        try {
            OutputStream out = resolver.openOutputStream(docUri, "wt");
            if (out != null) return out;
        } catch (Exception e) {
            Log.w(TAG, "\"wt\" not supported by provider, falling back to \"w\"", e);
        }
        OutputStream out = resolver.openOutputStream(docUri, "w");
        if (out == null) throw new IOException("cannot write " + docUri);
        return out;
    }

    public static final class Copy {
        public final Uri uri;
        public final String name;
        public final long bytes;

        Copy(Uri uri, String name, long bytes) {
            this.uri = uri;
            this.name = name;
            this.bytes = bytes;
        }
    }

    public static Uri copyInto(Context ctx, File source, Uri folderDocUri, String displayName,
                               String mime) throws IOException {
        Uri existing = findChild(ctx, folderDocUri, displayName);
        if (existing != null) {
            delete(ctx, existing);
        }
        try (InputStream in = new FileInputStream(source)) {
            Uri target = ensureFile(ctx, folderDocUri, displayName, mime);
            if (target == null) throw new IOException("cannot create " + displayName);
            writeAll(ctx, in, target);
            return target;
        }
    }

    public static Copy copyNew(Context ctx, Uri sourceUri, Uri folderDocUri, String displayName,
                               String mime) throws IOException {
        try (InputStream in = ctx.getContentResolver().openInputStream(sourceUri)) {
            if (in == null) throw new IOException("cannot read " + sourceUri);
            Uri target;
            try {
                target = DocumentsContract.createDocument(
                        ctx.getContentResolver(), folderDocUri, mime, displayName);
            } catch (Exception e) {
                throw new IOException("cannot create " + displayName, e);
            }
            if (target == null) throw new IOException("cannot create " + displayName);
            long bytes = writeAll(ctx, in, target);
            String name = nameOf(ctx, target);
            return new Copy(target, name == null ? displayName : name, bytes);
        }
    }

    private static long writeAll(Context ctx, InputStream in, Uri target) throws IOException {
        long total = 0;
        try (OutputStream out = openTruncating(ctx.getContentResolver(), target)) {
            byte[] chunk = new byte[64 * 1024];
            int n;
            while ((n = in.read(chunk)) > 0) {
                out.write(chunk, 0, n);
                total += n;
            }
            out.flush();
        } catch (IOException | RuntimeException e) {
            delete(ctx, target);
            throw e;
        }
        return total;
    }

    @Nullable
    public static String nameOf(Context ctx, Uri docUri) {
        try (Cursor c = ctx.getContentResolver().query(docUri,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception e) {
            Log.w(TAG, "could not query name of " + docUri, e);
        }
        return null;
    }

    @Nullable
    public static Uri rename(Context ctx, Uri docUri, String desiredName) {
        try {
            return DocumentsContract.renameDocument(ctx.getContentResolver(), docUri, desiredName);
        } catch (Exception e) {
            Log.w(TAG, "could not rename " + docUri + " to " + desiredName, e);
            return null;
        }
    }

    public static String uniqueName(Map<String, Uri> children, String desiredName,
                                    @Nullable Uri currentDocUri) {
        Uri existing = children.get(desiredName);
        if (existing == null) return desiredName;
        if (currentDocUri != null && existing.equals(currentDocUri)) return desiredName;

        int dot = desiredName.lastIndexOf('.');
        String base = dot > 0 ? desiredName.substring(0, dot) : desiredName;
        String extension = dot > 0 ? desiredName.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            String candidate = base + " (" + i + ")" + extension;
            if (!children.containsKey(candidate)) return candidate;
        }
        return base + "-" + System.currentTimeMillis() + extension;
    }

    public static boolean delete(Context ctx, Uri docUri) {
        try {
            return DocumentsContract.deleteDocument(ctx.getContentResolver(), docUri);
        } catch (Exception e) {
            Log.w(TAG, "could not delete " + docUri, e);
            return false;
        }
    }

    public static boolean hasPersistedAccess(Context ctx, Uri treeUri) {
        for (android.content.UriPermission p : ctx.getContentResolver().getPersistedUriPermissions()) {
            if (p.getUri().equals(treeUri) && p.isReadPermission() && p.isWritePermission()) {
                return true;
            }
        }
        return false;
    }

    public static String describe(Uri treeUri) {
        try {
            return describeDocId(DocumentsContract.getTreeDocumentId(treeUri), treeUri);
        } catch (Exception e) {
            return treeUri.toString();
        }
    }

    public static String describeDocument(Uri docUri) {
        try {
            return describeDocId(DocumentsContract.getDocumentId(docUri), docUri);
        } catch (Exception e) {
            return docUri.toString();
        }
    }

    private static String describeDocId(@Nullable String docId, Uri fallback) {
        if (docId == null) return fallback.toString();
        int colon = docId.indexOf(':');
        String volume = colon > 0 ? docId.substring(0, colon) : docId;
        String path = colon > 0 ? docId.substring(colon + 1) : "";
        String prettyVolume = "primary".equals(volume) ? "Internal storage" : volume;
        return path.isEmpty() ? prettyVolume : prettyVolume + "/" + path;
    }
}
