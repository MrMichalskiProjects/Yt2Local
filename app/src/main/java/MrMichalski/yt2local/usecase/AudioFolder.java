package MrMichalski.yt2local.usecase;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;

public interface AudioFolder {

    void copyOut(String name, File target) throws IOException;

    String importNew(File source, String desiredName, String mime) throws IOException;

    String rename(String name, String desiredName) throws IOException;

    @Nullable
    String moveToSubfolder(String name, String subfolder) throws IOException;

    String copyFromSubfolder(String subfolder, String name, String desiredName, String mime)
            throws IOException;

    void delete(String name) throws IOException;

    void deleteFromSubfolder(String subfolder, String name) throws IOException;

    default void deleteQuietly(String name) {
        try {
            delete(name);
        } catch (IOException ignored) {
        }
    }
}
