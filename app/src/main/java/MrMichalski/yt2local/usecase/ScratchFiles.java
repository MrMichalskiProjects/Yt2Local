package MrMichalski.yt2local.usecase;

import java.io.File;
import java.io.IOException;

final class ScratchFiles {

    private ScratchFiles() {
    }

    static File create(File dir, String prefix, String extension) throws IOException {
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir.getName() + "/ in the app cache");
        }
        return File.createTempFile(prefix, "." + extension, dir);
    }
}
