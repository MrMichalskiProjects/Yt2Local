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

    public static Uri copyInto(Context ctx, File source, Uri folderDocUri, String displayName,
                               String mime) throws IOException {
        Uri existing = findChild(ctx, folderDocUri, displayName);
        if (existing != null) {
            delete(ctx, existing);
        }
        Uri target = ensureFile(ctx, folderDocUri, displayName, mime);
        if (target == null) throw new IOException("cannot create " + displayName);

        try (InputStream in = new FileInputStream(source);
             OutputStream out = openTruncating(ctx.getContentResolver(), target)) {
            byte[] chunk = new byte[64 * 1024];
            int n;
            while ((n = in.read(chunk)) > 0) {
                out.write(chunk, 0, n);
            }
            out.flush();
        }
        return target;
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
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            if (docId == null) return treeUri.toString();
            int colon = docId.indexOf(':');
            String volume = colon > 0 ? docId.substring(0, colon) : docId;
            String path = colon > 0 ? docId.substring(colon + 1) : "";
            String prettyVolume = "primary".equals(volume) ? "Internal storage" : volume;
            return path.isEmpty() ? prettyVolume : prettyVolume + "/" + path;
        } catch (Exception e) {
            return treeUri.toString();
        }
    }
}
