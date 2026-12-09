package MrMichalski.yt2local.model;

import androidx.annotation.Nullable;

public final class MediaTypes {

    public static final String OCTET_STREAM = "application/octet-stream";

    private MediaTypes() {
    }

    public static String audio(String extension) {
        return switch (extension) {
            case "m4a", "mp4" -> "audio/mp4";
            case "opus" -> "audio/opus";
            case "webm" -> "audio/webm";
            case "ogg" -> "audio/ogg";
            case "mp3" -> "audio/mpeg";
            case "flac" -> "audio/flac";
            case "wav" -> "audio/wav";
            default -> OCTET_STREAM;
        };
    }

    public static String audio(String extension, @Nullable String reported) {
        String mime = audio(extension);
        if (OCTET_STREAM.equals(mime) && reported != null && reported.startsWith("audio/")) {
            return reported;
        }
        return mime;
    }

    public static boolean isImage(@Nullable String mime) {
        return mime != null && mime.startsWith("image/");
    }

    public static String imageFromName(String name) {
        return switch (FileNames.extensionOf(name, "jpg")) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            case "gif" -> "image/gif";
            default -> "image/jpeg";
        };
    }
}
