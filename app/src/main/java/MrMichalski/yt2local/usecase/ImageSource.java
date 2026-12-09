package MrMichalski.yt2local.usecase;

import java.io.IOException;

public interface ImageSource {

    Image load() throws IOException;
}
