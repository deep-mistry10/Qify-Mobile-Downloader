package site.qify.downloader;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
public class RulesTest {
    @Test public void extractsAndDeduplicatesLinks() {
        assertEquals(List.of("https://example.org/v?id=2#part","https://media.example.net/audio"),
            Rules.urls("Shared link https://example.org/v?id=2#part\nhttps://media.example.net/audio\nhttps://example.org/v?id=2#part"));
    }
    @Test public void rejectsNonHttpsAndCredentials() {
        assertTrue(Rules.urls("http://example.org/video file:///tmp/test https://user:pass@example.org/test").isEmpty());
        assertTrue(Rules.urls("https:// broken text").isEmpty());
    }
    @Test public void videoSelectorCapsAllFallbacks() {
        assertEquals("bv*[ext=mp4][height<=720]+ba[ext=m4a]/b[ext=mp4][height<=720]/bv*[height<=720]+ba/b[height<=720]",Rules.selector("720p"));
        assertFalse(Rules.selector("Best available").contains("height"));
    }
    @Test public void audioQualityUsesTargetBitrate() {assertEquals("192K",Rules.audioQuality("192 kbps"));}
    @Test(expected=IllegalArgumentException.class) public void rejectsInvalidQuality() {Rules.selector("unknown");}
}
