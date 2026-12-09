package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public final class TrackNaming {

    private static final String TOPIC_SUFFIX = " - Topic";

    private TrackNaming() {
    }

    public static final class Named {
        @Nullable public final String artist;
        public final String title;

        public Named(@Nullable String artist, String title) {
            this.artist = artist;
            this.title = title;
        }
    }

    public static Named from(String rawTitle, @Nullable String channel, @Nullable String artists) {
        String title = rawTitle == null ? "" : rawTitle.trim();

        if (notBlank(artists)) {
            return new Named(artists.trim(), stripLeadingArtist(title, artists.trim()));
        }

        if (notBlank(channel) && channel.endsWith(TOPIC_SUFFIX)) {
            String artist = channel.substring(0, channel.length() - TOPIC_SUFFIX.length()).trim();
            if (!artist.isEmpty()) {
                return new Named(artist, stripLeadingArtist(title, artist));
            }
        }

        int first = title.indexOf(" - ");
        if (first > 0 && title.indexOf(" - ", first + 1) < 0) {
            String artist = title.substring(0, first).trim();
            String rest = title.substring(first + 3).trim();
            if (!artist.isEmpty() && !rest.isEmpty()) {
                return new Named(artist, rest);
            }
        }

        return new Named(null, title.isEmpty() ? "untitled" : title);
    }

    private static String stripLeadingArtist(String title, String artist) {
        String prefix = artist + " - ";
        if (title.regionMatches(true, 0, prefix, 0, prefix.length())) {
            String rest = title.substring(prefix.length()).trim();
            if (!rest.isEmpty()) return rest;
        }
        return title.isEmpty() ? "untitled" : title;
    }

    private static boolean notBlank(@Nullable String s) {
        return s != null && !s.trim().isEmpty();
    }
}
