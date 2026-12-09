package MrMichalski.yt2local.engine;

import android.graphics.BitmapFactory;
import android.util.Log;

import androidx.annotation.Nullable;

import MrMichalski.yt2local.model.Media;
import MrMichalski.yt2local.model.SourceKey;
import MrMichalski.yt2local.model.UpstreamSnapshot;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public final class YoutubeCoverArt {

    private static final String TAG = "YoutubeCoverArt";
    private static final String BASE = "https://i.ytimg.com/vi/";
    private static final String[] VARIANTS = {
            "maxresdefault",
            "sddefault",
            "hqdefault",
            "mqdefault",
            "default",
    };

    private static final int MAX_BYTES = 12 * 1024 * 1024;

    private YoutubeCoverArt() {
    }

    public static final class Image {
        public final byte[] bytes;
        public final String mime;

        Image(byte[] bytes, String mime) {
            this.bytes = bytes;
            this.mime = mime;
        }
    }

    @Nullable
    public static Image fetch(@Nullable Media media, @Nullable UpstreamSnapshot upstream) {
        String videoId = media == null ? null : SourceKey.youtubeId(media.key);
        if (videoId != null && !videoId.isEmpty()) {
            return fetch(videoId);
        }
        if (upstream != null && upstream.thumbnail != null && !upstream.thumbnail.isEmpty()) {
            return download(upstream.thumbnail);
        }
        return null;
    }

    @Nullable
    public static Image fetch(String videoId) {
        if (videoId == null || videoId.isEmpty()) {
            return null;
        }

        for (String variant : VARIANTS) {
            Image image = download(BASE + videoId + "/" + variant + ".jpg");
            if (image != null) return image;
        }
        return null;
    }

    @Nullable
    private static Image download(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "Yt2Local");

            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) return null;

            String mime = connection.getContentType();
            if (mime == null || !mime.startsWith("image/")) {
                mime = "image/jpeg";
            }

            byte[] bytes;
            try (InputStream in = connection.getInputStream()) {
                bytes = readAll(in);
            }
            if (bytes.length == 0 || !isDecodable(bytes)) return null;
            return new Image(bytes, mime);
        } catch (Exception e) {
            Log.w(TAG, "could not fetch " + url, e);
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] chunk = new byte[64 * 1024];
        int total = 0;
        int n;
        while ((n = in.read(chunk)) > 0) {
            total += n;
            if (total > MAX_BYTES) throw new IOException("image is too large");
            out.write(chunk, 0, n);
        }
        return out.toByteArray();
    }

    private static boolean isDecodable(byte[] bytes) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        return options.outWidth > 0 && options.outHeight > 0;
    }
}
