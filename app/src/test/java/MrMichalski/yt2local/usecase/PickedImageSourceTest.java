package MrMichalski.yt2local.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Test;

import java.io.IOException;

public class PickedImageSourceTest {

    @Test
    public void emptyImageIsRejected() {
        PickedImageSource source = new PickedImageSource(
                new FakePickedFile("cover.png", "image/png", "png", ""));

        assertThrows(IOException.class, source::load);
    }

    @Test
    public void reportedImageTypeIsKept() throws Exception {
        Image image = new PickedImageSource(
                new FakePickedFile("cover.png", "image/webp", "png", "img")).load();

        assertEquals("image/webp", image.mime);
    }

    @Test
    public void nonImageTypeFallsBackToName() throws Exception {
        Image image = new PickedImageSource(
                new FakePickedFile("cover.png", "application/octet-stream", "png", "img")).load();

        assertEquals("image/png", image.mime);
    }
}
