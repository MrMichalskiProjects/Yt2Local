package MrMichalski.yt2local.engine;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

import MrMichalski.yt2local.usecase.Image;
import MrMichalski.yt2local.usecase.ImageSource;
import MrMichalski.yt2local.util.Streams;

public final class UrlImageSource implements ImageSource {

    private final String url;

    public UrlImageSource(String url) {
        this.url = url;
    }

    @Override
    public Image load() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "Yt2Local");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);

            try (InputStream in = connection.getInputStream()) {
                return Image.of(Streams.readAll(in), connection.getContentType(), url);
            }
        } finally {
            connection.disconnect();
        }
    }
}
