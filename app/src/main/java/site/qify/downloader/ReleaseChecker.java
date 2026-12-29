package site.qify.downloader;

import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** Read-only public release metadata. No QIFY backend or authentication token. */
final class ReleaseChecker {
    static final String APP_REPO = "deep-mistry10/Qify-Mobile-Downloader";
    static final String APP_RELEASES = "https://api.github.com/repos/" + APP_REPO + "/releases?per_page=100";
    static final String ENGINE_RELEASE = "https://api.github.com/repos/yt-dlp/yt-dlp/releases/latest";
    static final String BUNDLED_ENGINE = "2025.11.12";
    private static final Pattern APP_TAG = Pattern.compile("android-v[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}");
    private static final Pattern ENGINE_TAG = Pattern.compile("20[0-9]{2}\\.[0-9]{1,2}\\.[0-9]{1,2}(\\.[0-9]{1,3})?");
    private static final Pattern VERSION = Pattern.compile("[0-9]{1,9}(\\.[0-9]{1,9}){2,3}");
    private static final int MAX_RESPONSE = 4 * 1024 * 1024;
    private ReleaseChecker() {}

    record Result(String appTag, String engineVersion, boolean appChecked, boolean engineChecked) {
        boolean updatesAvailable() { return !appTag.isEmpty() || !engineVersion.isEmpty(); }
        boolean allChecked() { return appChecked && engineChecked; }
    }

    /** Compare version components numerically (e.g. 1.10.0 > 1.9.0). */
    static int compare(String left, String right) {
        if (left == null || right == null || !VERSION.matcher(left).matches() || !VERSION.matcher(right).matches())
            throw new IllegalArgumentException("Invalid version");
        String[] a=left.split("\\."), b=right.split("\\.");
        for(int i=0;i<Math.max(a.length,b.length);i++){
            int x=i<a.length?Integer.parseInt(a[i]):0, y=i<b.length?Integer.parseInt(b[i]):0;
            if(x!=y)return Integer.compare(x,y);
        }
        return 0;
    }
    static boolean isEngineVersion(String value) { return value != null && ENGINE_TAG.matcher(value).matches(); }
    static boolean isAppTag(String value) { return value != null && APP_TAG.matcher(value).matches(); }
    static String appVersion(String tag) {
        if(!isAppTag(tag))throw new IllegalArgumentException("Invalid Android release tag");
        return tag.substring("android-v".length());
    }
    static String appReleasePage(String tag) {
        appVersion(tag); // Only validated numeric release tags can be opened.
        return "https://github.com/" + APP_REPO + "/releases/tag/" + tag;
    }
    static String selectAndroidRelease(JSONArray releases, String installed) throws JSONException {
        String bestTag="", bestVersion=installed;
        for(int i=0;i<releases.length();i++){
            JSONObject r=releases.optJSONObject(i);
            if(r==null||r.optBoolean("draft")||r.optBoolean("prerelease"))continue;
            String tag=r.optString("tag_name");
            if(!isAppTag(tag)||!hasApk(r.optJSONArray("assets")))continue;
            String version=appVersion(tag);
            if(compare(version,bestVersion)>0){bestVersion=version;bestTag=tag;}
        }
        return bestTag;
    }
    private static boolean hasApk(JSONArray assets) {
        if(assets==null)return false;
        for(int i=0;i<assets.length();i++){
            JSONObject a=assets.optJSONObject(i);
            if(a!=null&&"uploaded".equals(a.optString("state"))&&a.optLong("size")>0
                &&a.optString("name").toLowerCase(Locale.ROOT).endsWith(".apk"))return true;
        }
        return false;
    }
    static String selectEngineRelease(JSONObject release,String installed) {
        if(release.optBoolean("draft")||release.optBoolean("prerelease"))return "";
        String tag=release.optString("tag_name");
        if(!isEngineVersion(tag)||!isEngineVersion(installed))return "";
        return compare(tag,installed)>0?tag:"";
    }

    /** This method must run off of the Android UI thread. Each check is independent. */
    static Result check(String installedApp,String installedEngine) {
        String app="",engine="";boolean appOk=false,engineOk=false;
        try {
            app=selectAndroidRelease(new JSONArray(get(APP_RELEASES)),installedApp);
            appOk=true;
        } catch(Exception ignored) { /* Offline, rate-limited, invalid feed: fail open. */ }
        try {
            engine=selectEngineRelease(new JSONObject(get(ENGINE_RELEASE)),installedEngine);
            engineOk=true;
        } catch(Exception ignored) {}
        return new Result(app,engine,appOk,engineOk);
    }

    private static String get(String url) throws IOException {
        HttpsURLConnection connection=(HttpsURLConnection)new URL(url).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept","application/vnd.github+json");
        connection.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
        connection.setRequestProperty("User-Agent","QIFY-Downloader-Android");
        try {
            int response=connection.getResponseCode();
            if(response!=200)throw new IOException("Release feed HTTP "+response);
            try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){
                    if(out.size()+n>MAX_RESPONSE)throw new IOException("Release response too large");
                    out.write(buffer,0,n);
                }
                return new String(out.toByteArray(),StandardCharsets.UTF_8);
            }
        } finally {connection.disconnect();}
    }
}
