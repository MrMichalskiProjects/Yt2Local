package MrMichalski.yt2local.store;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;

import MrMichalski.yt2local.model.FileNames;
import MrMichalski.yt2local.usecase.PickedFile;

public final class PickedDocument implements PickedFile {

    private static final String FALLBACK_NAME = "audio";

    private final Context ctx;
    private final Uri uri;
    @Nullable private String displayName;

    public PickedDocument(Context ctx, Uri uri) {
        this.ctx = ctx.getApplicationContext();
        this.uri = uri;
    }

    @Override
    public String displayName() {
        if (displayName == null) displayName = queryDisplayName();
        return displayName;
    }

    @Nullable
    @Override
    public String mimeType() {
        return ctx.getContentResolver().getType(uri);
    }

    @Override
    public String extension() {
        String fromName = FileNames.extensionOf(displayName(), "");
        if (!fromName.isEmpty()) return fromName;
        String type = mimeType();
        String fromType = type == null
                ? null : MimeTypeMap.getSingleton().getExtensionFromMimeType(type);
        return fromType == null ? "" : fromType;
    }

    @Override
    public InputStream open() throws IOException {
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("cannot read " + uri);
        return in;
    }

    private String queryDisplayName() {
        try (Cursor c = ctx.getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String name = c.getString(0);
                if (name != null && !name.isEmpty()) return name;
            }
        } catch (Exception ignored) {
        }
        String last = uri.getLastPathSegment();
        return last == null || last.isEmpty() ? FALLBACK_NAME : last;
    }
}
