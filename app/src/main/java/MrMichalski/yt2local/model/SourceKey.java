package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

import java.net.URI;
import java.util.Locale;

public final class SourceKey {

    public static final String FILE = "file";

    private SourceKey() {
    }

    public static String build(String provider, String id) {
        return provider.toLowerCase(Locale.US) + ":" + id;
    }

    public static String of(String provider, @Nullable String id, @Nullable String url) {
        if (id != null && !id.trim().isEmpty()) {
            return build(provider == null ? "unknown" : provider, id);
        }
        if (url != null && !url.trim().isEmpty()) {
            return normalizeUrl(url);
        }
        return FILE;
    }

    public static String normalizeUrl(String url) {
        String s = url.trim();
        try {
            URI uri = new URI(s);
            String host = uri.getHost();
            if (host != null) {
                StringBuilder out = new StringBuilder();
                out.append("url:");
                if (uri.getScheme() != null) {
                    out.append(uri.getScheme().toLowerCase(Locale.US)).append("://");
                }
                out.append(host.toLowerCase(Locale.US));
                if (uri.getPort() >= 0) out.append(':').append(uri.getPort());
                if (uri.getRawPath() != null) out.append(uri.getRawPath());

                String query = filterQuery(uri.getRawQuery());
                if (query != null) out.append('?').append(query);
                return out.toString();
            }
        } catch (Exception ignored) {
        }

        int fragment = s.indexOf('#');
        if (fragment >= 0) s = s.substring(0, fragment);
        int question = s.indexOf('?');
        if (question >= 0) {
            String query = filterQuery(s.substring(question + 1));
            s = s.substring(0, question) + (query == null ? "" : "?" + query);
        }
        return "url:" + s;
    }

    @Nullable
    private static String filterQuery(@Nullable String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) return null;
        StringBuilder out = new StringBuilder();
        for (String part : rawQuery.split("&")) {
            if (part.isEmpty()) continue;
            int equals = part.indexOf('=');
            String name = (equals < 0 ? part : part.substring(0, equals)).toLowerCase(Locale.US);
            if (name.equals("si") || name.equals("feature") || name.startsWith("utm_")) continue;
            if (out.length() > 0) out.append('&');
            out.append(part);
        }
        return out.length() == 0 ? null : out.toString();
    }

    @Nullable
    public static String providerOf(@Nullable String key) {
        if (key == null) return null;
        int colon = key.indexOf(':');
        return colon < 0 ? null : key.substring(0, colon).toLowerCase(Locale.US);
    }

    @Nullable
    public static String idOf(@Nullable String key) {
        if (key == null) return null;
        int colon = key.indexOf(':');
        return colon < 0 || colon == key.length() - 1 ? null : key.substring(colon + 1);
    }

    public static boolean isYoutube(@Nullable String key) {
        return "youtube".equals(providerOf(key));
    }

    public static boolean isFile(@Nullable String key) {
        return FILE.equals(key);
    }

    @Nullable
    public static String youtubeId(@Nullable String key) {
        return isYoutube(key) ? idOf(key) : null;
    }
}
