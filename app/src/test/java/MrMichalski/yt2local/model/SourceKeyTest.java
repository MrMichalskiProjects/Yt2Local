package MrMichalski.yt2local.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SourceKeyTest {

    @Test
    public void buildsProviderAndId() {
        assertEquals("youtube:dQw4w9WgXcQ", SourceKey.build("YouTube", "dQw4w9WgXcQ"));
    }

    @Test
    public void parsesProviderAndId() {
        assertEquals("youtube", SourceKey.providerOf("youtube:abc:def"));
        assertEquals("abc:def", SourceKey.idOf("youtube:abc:def"));
        assertNull(SourceKey.providerOf("nocolon"));
        assertNull(SourceKey.idOf("youtube:"));
    }

    @Test
    public void idWinsOverUrl() {
        assertEquals("soundcloud:123",
                SourceKey.of("SoundCloud", "123", "https://soundcloud.com/a/b?si=x"));
    }

    @Test
    public void fallsBackToNormalizedUrl() {
        assertEquals("url:https://youtu.be/abc",
                SourceKey.of("youtube", null, "https://youtu.be/abc?si=xyz#top"));
    }

    @Test
    public void normalizationKeepsMeaningfulQueryParameters() {
        assertEquals("url:https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                SourceKey.normalizeUrl(
                        "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc&feature=share"));
    }

    @Test
    public void normalizationDropsOnlyTrackingParameters() {
        assertEquals("url:https://youtu.be/abc?t=42",
                SourceKey.normalizeUrl("https://youtu.be/abc?t=42&utm_source=x"));
    }

    @Test
    public void normalizationDropsQueryFragmentAndLowercasesHost() {
        assertEquals("url:https://music.youtube.com/watch/x",
                SourceKey.normalizeUrl("HTTPS://Music.YouTube.com/watch/x?si=q#top"));
    }

    @Test
    public void normalizedUrlMatchesTheSameVideoWithTrackingParams() {
        assertEquals(SourceKey.normalizeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
                SourceKey.normalizeUrl(
                        "https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc&feature=youtu.be"));
    }

    @Test
    public void youtubeIdOnlyForYoutube() {
        assertEquals("abc", SourceKey.youtubeId("youtube:abc"));
        assertNull(SourceKey.youtubeId("soundcloud:abc"));
        assertTrue(SourceKey.isFile("file"));
        assertFalse(SourceKey.isFile("youtube:abc"));
    }
}
