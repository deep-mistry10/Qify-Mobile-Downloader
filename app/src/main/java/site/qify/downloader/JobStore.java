package site.qify.downloader;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** Synchronized immutable snapshots with local persistent history. */
final class JobStore {
    static final String QUEUED="Queued", RUNNING="Downloading", CANCELING="Canceling",
        PAUSING="Pausing", PAUSED="Paused", SAVING="Saving", COMPLETE="Completed", FAILED="Failed", CANCELED="Canceled", INTERRUPTED="Interrupted";
    record Job(String id, String url, boolean audio, String quality, String state,
               int progress, String detail, String name, String uri, long bytes) {
        Job status(String s, int p, String d) { return new Job(id,url,audio,quality,s,p,d,name,uri,bytes); }
        Job complete(String n, String u, long b, String location) { return new Job(id,url,audio,quality,COMPLETE,100,"Saved to "+location,n,u,b); }
        boolean active() { return state.equals(QUEUED)||state.equals(RUNNING)||state.equals(CANCELING)||state.equals(PAUSING)||state.equals(SAVING); }
        boolean retryable() { return state.equals(FAILED)||state.equals(CANCELED)||state.equals(INTERRUPTED)||state.equals(PAUSED); }
        String format() { return audio?"MP3":"MP4"; }
        JSONObject json() throws JSONException {
            return new JSONObject().put("id",id).put("url",url).put("audio",audio).put("quality",quality)
                .put("state",state).put("progress",progress).put("detail",detail).put("name",name).put("uri",uri).put("bytes",bytes);
        }
        static Job read(JSONObject j) throws JSONException {
            return new Job(j.getString("id"),j.getString("url"),j.getBoolean("audio"),j.getString("quality"),
                j.getString("state"),j.optInt("progress"),j.optString("detail"),j.optString("name"),j.optString("uri"),j.optLong("bytes"));
        }
    }
    private static JobStore instance;
    static synchronized JobStore get(Context c) { if(instance==null) instance=new JobStore(c.getApplicationContext()); return instance; }
    private final SharedPreferences preferences;
    private final Context context;
    private final LinkedHashMap<String,Job> jobs = new LinkedHashMap<>();
    private long revision = 0;
    private JobStore(Context c) {
        context=c;
        preferences=c.getSharedPreferences("download_history", Context.MODE_PRIVATE);
        try {
            JSONArray a=new JSONArray(preferences.getString("jobs","[]"));
            for(int i=0;i<a.length();i++) {
                Job j=Job.read(a.getJSONObject(i));
                if(j.active()) j=j.status(INTERRUPTED,0,"App stopped. Resume or retry to continue where supported.");
                jobs.put(j.id(),j);
            }
            save();
        } catch(JSONException ignored) {}
    }
    synchronized List<Job> snapshot() { return new ArrayList<>(jobs.values()); }
    synchronized long revision() { return revision; }
    synchronized Job get(String id) { return jobs.get(id); }
    synchronized int activeCount() { return (int)jobs.values().stream().filter(Job::active).count(); }
    synchronized Job next() { return jobs.values().stream().filter(j->j.state().equals(QUEUED)).findFirst().orElse(null); }
    synchronized void add(List<String> urls, boolean audio, String quality) {
        for (String url:urls) {
            String id=UUID.randomUUID().toString();
            jobs.put(id,new Job(id,url,audio,quality,QUEUED,0,"Waiting to start","","",0));
        }
        changed(true);
    }
    synchronized void set(Job j, boolean persist) { if(jobs.containsKey(j.id())) {jobs.put(j.id(),j); changed(persist);} }
    synchronized void progress(String id, int p, String detail) {
        Job j=get(id);
        if(j!=null && j.state().equals(RUNNING)) set(j.status(RUNNING,p,detail),false);
    }
    synchronized void retry(String id) {
        Job j=get(id);
        if(j!=null&&j.retryable()) set(j.status(QUEUED,0,"Waiting to start"),true);
    }
    synchronized void remove(String id) {
        Job j=get(id);
        if(j!=null&&!j.active()) { jobs.remove(id); WorkFiles.discard(context,id); changed(true); }
    }
    synchronized void clearHistory() {
        for(Job j:new ArrayList<>(jobs.values()))if(!j.active()){jobs.remove(j.id());WorkFiles.discard(context,j.id());} changed(true);
    }
    private void changed(boolean persist) { revision++; if(persist)save(); }
    private void save() {
        JSONArray a=new JSONArray();
        try { for(Job j:jobs.values()) a.put(j.json()); preferences.edit().putString("jobs",a.toString()).apply(); }
        catch(JSONException e) {throw new IllegalStateException(e);}
    }
}
