package MrMichalski.yt2local.usecase;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

final class FakeTagWriter implements TagWriter {

    private final Set<String> supported = new HashSet<>(Arrays.asList("m4a", "mp3", "opus"));

    @Override
    public boolean supports(String extension) {
        return supported.contains(extension);
    }

    @Override
    public void write(File file, String title, String artist) throws IOException {
        append(file, "|tags:" + title + "/" + artist);
    }

    @Override
    public void writeArtwork(File file, byte[] image, String mime) throws IOException {
        append(file, "|art:" + mime);
    }

    private static void append(File file, String text) throws IOException {
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.APPEND);
    }
}
