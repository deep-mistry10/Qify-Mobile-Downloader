package site.qify.downloader;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.yausername.youtubedl_android.YoutubeDL;

/** Optional explicit engine update, directly against the upstream stable release. */
final class EngineMaintenance {
    static final Object LOCK=new Object();
    private static volatile boolean updating;
    private EngineMaintenance(){}
    static boolean isUpdating(){return updating;}
    /** The wrapper stores the upstream release tag without initializing Python. */
    static String installedVersion(Context context) {
        try {
            String version=YoutubeDL.getInstance().version(context.getApplicationContext());
            if(ReleaseChecker.isEngineVersion(version))return version;
        } catch(RuntimeException|LinkageError ignored) { /* A metadata read must not block app startup. */ }
        String cached=context.getSharedPreferences("settings",Context.MODE_PRIVATE)
            .getString("engineVersion",ReleaseChecker.BUNDLED_ENGINE);
        return ReleaseChecker.isEngineVersion(cached)?cached:ReleaseChecker.BUNDLED_ENGINE;
    }
    interface Result {void complete(String message);}
    static synchronized boolean update(Context context,Result result) {
        if(updating||JobStore.get(context).activeCount()!=0)return false;
        updating=true;
        Context app=context.getApplicationContext();
        new Thread(()->{
            String message;
            try {
                synchronized(LOCK){
                    YoutubeDL y=YoutubeDL.getInstance();
                    y.init(app);
                    YoutubeDL.UpdateStatus status=y.updateYoutubeDL(app,YoutubeDL.UpdateChannel.STABLE.INSTANCE);
                    message=status==YoutubeDL.UpdateStatus.DONE?"Download engine updated.":"Download engine is up to date.";
                    String version=y.version(app);
                    if(version!=null)app.getSharedPreferences("settings",Context.MODE_PRIVATE).edit().putString("engineVersion",version).apply();
                }
            }catch(Exception | LinkageError e){message="Engine update failed: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
            finally {updating=false;}
            String report=message;
            new Handler(Looper.getMainLooper()).post(()->result.complete(report));
        },"qify-engine-update").start();
        return true;
    }
}
