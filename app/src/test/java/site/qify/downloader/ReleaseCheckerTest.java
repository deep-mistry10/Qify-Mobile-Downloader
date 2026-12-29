package site.qify.downloader;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReleaseCheckerTest {
    private JSONObject release(String tag,boolean draft,boolean prerelease,boolean hasApk) throws JSONException {
        JSONArray assets=new JSONArray();
        if(hasApk)assets.put(new JSONObject().put("name","app-release.apk").put("size",1000).put("state","uploaded"));
        return new JSONObject().put("tag_name",tag).put("draft",draft).put("prerelease",prerelease).put("assets",assets);
    }
    @Test public void comparesVersionsNumerically(){
        assertTrue(ReleaseChecker.compare("1.10.0","1.9.9")>0);
        assertEquals(0,ReleaseChecker.compare("2026.01.01","2026.1.1.0"));
        assertTrue(ReleaseChecker.compare("2026.12.2","2026.12.1.3")>0);
    }
    @Test public void onlySelectsPublishedAndroidReleasesWithApks() throws JSONException {
        JSONArray releases=new JSONArray()
            .put(release("v99.0.0",false,false,true))
            .put(release("android-v1.2.0",false,false,true))
            .put(release("android-v1.10.0",false,false,true))
            .put(release("android-v2.0.0",true,false,true))
            .put(release("android-v3.0.0",false,true,true))
            .put(release("android-v4.0.0",false,false,false));
        assertEquals("android-v1.10.0",ReleaseChecker.selectAndroidRelease(releases,"1.1.0"));
        assertEquals("",ReleaseChecker.selectAndroidRelease(releases,"1.10.0"));
    }
    @Test public void emptyReleasesMeansNoUpdate() throws JSONException {
        assertEquals("",ReleaseChecker.selectAndroidRelease(new JSONArray(),"1.1.0"));
    }
    @Test public void checksEngineOnlyForNewStableVersion() throws JSONException {
        JSONObject release=release("2026.12.15",false,false,false);
        assertEquals("2026.12.15",ReleaseChecker.selectEngineRelease(release,"2025.11.12"));
        assertEquals("",ReleaseChecker.selectEngineRelease(release,"2026.12.15"));
        assertEquals("",ReleaseChecker.selectEngineRelease(release("2027.01.01",false,true,false),"2025.11.12"));
    }
    @Test public void opensOnlyExpectedReleasePage(){
        assertEquals("https://github.com/deep-mistry10/Qify-Mobile-Downloader/releases/tag/android-v1.2.0",
            ReleaseChecker.appReleasePage("android-v1.2.0"));
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsUnsafeTag(){
        ReleaseChecker.appReleasePage("android-v1.2.0/../../untrusted");
    }
}
