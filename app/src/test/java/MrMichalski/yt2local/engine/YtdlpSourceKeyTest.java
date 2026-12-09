package MrMichalski.yt2local.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class YtdlpSourceKeyTest {

    @Test
    public void readsProviderAndIdFromThePrintMarker() {
        String out = "[download] 100%\nYT2LOCAL Youtube dQw4w9WgXcQ\n";
        assertEquals("youtube:dQw4w9WgXcQ", Ytdlp.sourceKeyFrom(out));
    }

    @Test
    public void lowercasesTheProviderAndStripsItsSubtype() {
        assertEquals("soundcloud:123",
                Ytdlp.sourceKeyFrom("YT2LOCAL Soundcloud:Set 123"));
    }

    @Test
    public void ignoresMissingMarkers() {
        assertNull(Ytdlp.sourceKeyFrom(null));
        assertNull(Ytdlp.sourceKeyFrom("no marker here"));
        assertNull(Ytdlp.sourceKeyFrom("YT2LOCAL Youtube"));
    }

    @Test
    public void treatsNaAsMissing() {
        assertNull(Ytdlp.sourceKeyFrom("YT2LOCAL NA dQw4w9WgXcQ 251"));
        assertNull(Ytdlp.sourceKeyFrom("YT2LOCAL Youtube NA 251"));
    }
}
