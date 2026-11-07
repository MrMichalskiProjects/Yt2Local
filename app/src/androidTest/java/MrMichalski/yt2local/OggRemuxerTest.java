package MrMichalski.yt2local;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import MrMichalski.yt2local.engine.AudioTags;
import MrMichalski.yt2local.engine.OggRemuxer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class OggRemuxerTest {

    @Test
    public void remuxesWebmOpusToOgg() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q);

        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context test = InstrumentationRegistry.getInstrumentation().getContext();
        File dir = new File(target.getCacheDir(), "remux-test");
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("no cache");
        File input = new File(dir, "test.webm");

        try (InputStream in = test.getAssets().open("test.webm");
             OutputStream out = new FileOutputStream(input)) {
            byte[] buffer = new byte[16 * 1024];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        }

        File output = OggRemuxer.remux(input, dir);
        assertTrue(output.exists());
        assertTrue(output.length() > 0);

        AudioTags.write(output, "Test Title", "Test Artist");
        AudioTags.writeArtwork(output, readAsset(test, "cover.jpg"), "image/jpeg");
        Tag tag = AudioFileIO.read(output).getTag();
        assertEquals("Test Title", tag.getFirst(FieldKey.TITLE));
        assertEquals("Test Artist", tag.getFirst(FieldKey.ARTIST));
        assertNotNull(tag.getFirstArtwork());

        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(output.getAbsolutePath());
            boolean opus = false;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if ("audio/opus".equals(mime)) opus = true;
            }
            assertTrue(opus);
        } finally {
            extractor.release();
        }
    }

    private static byte[] readAsset(Context ctx, String name) throws Exception {
        try (InputStream in = ctx.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }
}
