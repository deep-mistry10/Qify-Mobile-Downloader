package site.qify.downloader;
import org.junit.Test;
import static org.junit.Assert.*;

public class DownloadPolicyTest {
    @Test public void retriesOnlyTransientErrors(){
        assertTrue(DownloadPolicy.transientFailure("connection reset by peer"));
        assertTrue(DownloadPolicy.transientFailure("HTTP Error 503"));
        assertFalse(DownloadPolicy.transientFailure("HTTP Error 429"));
        assertFalse(DownloadPolicy.transientFailure("login required: network timeout"));
        assertFalse(DownloadPolicy.transientFailure("DRM"));
        assertFalse(DownloadPolicy.transientFailure("no space left on device"));
    }
    @Test public void progressShowsSpeedAndEta(){
        assertEquals("2.35MiB/s  ·  ETA 1:05",DownloadPolicy.progress("[download] at 2.35MiB/s",65));
        assertEquals("Downloading…",DownloadPolicy.progress("",-1));
    }
    @Test public void searchIgnoresCaseAndMatchesFields(){
        assertTrue(DownloadPolicy.matches(" qify ","QIFY test.mp4","Completed"));
        assertTrue(DownloadPolicy.matches("mp3","media","MP3"));
        assertFalse(DownloadPolicy.matches("missing","MP4","Completed"));
    }
    @Test public void friendlyErrorsAvoidRawDetails(){
        assertTrue(DownloadPolicy.friendly("ERROR login required or cookies").contains("sign-in"));
        assertTrue(DownloadPolicy.friendly("No space left").contains("storage"));
        assertTrue(DownloadPolicy.friendly("HTTP Error 429").contains("limiting"));
        assertTrue(DownloadPolicy.friendly("DRM").contains("protected"));
    }
    @Test public void acceptsSharedTextWithMultipleLinks(){
        assertEquals(java.util.List.of("https://example.com/a","https://example.org/b"),Rules.urls("Look here: https://example.com/a\nhttps://example.org/b\nhttps://example.com/a"));
        assertTrue(Rules.urls("file:///sdcard/file.mp4 content://media/test http://example.com").isEmpty());
    }
    @Test public void pausedJobMayResumeButDoesNotCountAsActive(){
        JobStore.Job j=new JobStore.Job("id","https://example.com",false,"1080p",JobStore.PAUSED,35,"Paused","","",0);
        assertTrue(j.retryable());assertFalse(j.active());
        assertTrue(j.status(JobStore.PAUSING,35,"Pausing").active());
        assertTrue(j.status(JobStore.QUEUED,0,"Waiting").active());
    }
}
