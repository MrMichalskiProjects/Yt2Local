package MrMichalski.yt2local.engine;

import androidx.annotation.Nullable;

import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;

import java.io.File;
import java.util.Locale;

import MrMichalski.yt2local.model.FileNames;

public final class AudioTags {

    private AudioTags() {
    }

    public static boolean supports(String extension) {
        return switch (extension.toLowerCase(Locale.US)) {
            case "mp3", "m4a", "mp4", "flac", "ogg", "oga", "opus", "wav", "aif", "aiff" -> true;
            default -> false;
        };
    }

    public static boolean supportsFile(@Nullable String fileName) {
        return fileName != null && supports(FileNames.extensionOf(fileName, ""));
    }

    public static void write(File file, @Nullable String title, @Nullable String artist)
            throws Exception {
        AudioFile audio = AudioFileIO.read(file);
        Tag tag = audio.getTagOrCreateAndSetDefault();

        for (FieldKey key : FieldKey.values()) {
            if (key == FieldKey.COVER_ART || key == FieldKey.ENCODER) continue;
            try {
                tag.deleteField(key);
            } catch (Exception | LinkageError ignored) {
            }
        }

        if (title != null && !title.isEmpty()) {
            tag.setField(FieldKey.TITLE, title);
        }
        if (artist != null && !artist.isEmpty()) {
            tag.setField(FieldKey.ARTIST, artist);
        }

        AudioFileIO.write(audio);
    }

    public static void writeArtwork(File file, byte[] image, String mime) throws Exception {
        AudioFile audio = AudioFileIO.read(file);
        Tag tag = audio.getTagOrCreateAndSetDefault();

        AndroidArtwork artwork = new AndroidArtwork();
        artwork.setBinaryData(image);
        artwork.setMimeType(mime);
        artwork.setDescription("Cover");
        artwork.setPictureType(3);
        tag.setField(artwork);

        AudioFileIO.write(audio);
    }
}
