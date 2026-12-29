package site.qify.downloader;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import kotlin.Unit;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** Owns all downloads; keeps working when the activity is not visible. */
public final class DownloadService extends Service {
    static final String ADD="site.qify.downloader.ADD", CANCEL="site.qify.downloader.CANCEL", RETRY="site.qify.downloader.RETRY", PAUSE="site.qify.downloader.PAUSE";
    static final String CHANNEL="downloads";
    private static final int NOTIF=1001;
    private static final Pattern ANSI=Pattern.compile("\\x1B\\[[;\\d]*[ -/]*[@-~]");
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private JobStore store;
    private volatile String currentId;
    private volatile boolean closing;
    private boolean initialized;
    private boolean cleanedOldWork;
    private int lastStart;
    private long lastNotice;
    private volatile boolean processing;
    private final Runnable wifiWatch=new Runnable(){
        @Override public void run(){
            if(closing)return;
            String id=currentId;
            if(id!=null&&!processing&&!NetworkPolicy.canDownload(DownloadService.this))
                pause(id,"Wi-Fi disconnected. Reconnect and tap Resume.");
            main.postDelayed(this,500);
        }
    };
    private PowerManager.WakeLock wake;

    @Override public void onCreate() {
        super.onCreate();
        store=JobStore.get(this);
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Download progress",NotificationManager.IMPORTANCE_LOW));
        wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"QIFY:Downloads");
        wake.setReferenceCounted(false);
        main.post(wifiWatch);
    }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i,int flags,int startId) {
        lastStart=startId;
        startForeground(NOTIF, notification("Preparing downloads","QIFY Downloader",0,true,null));
        if(i!=null) {
            if(ADD.equals(i.getAction())) {
                boolean audio=i.getBooleanExtra("audio",false);
                String quality=i.getStringExtra("quality");
                ArrayList<String> requested=i.getStringArrayListExtra("urls");
                if(requested!=null && (audio?Rules.AUDIO:Rules.VIDEO).contains(quality)) {
                    List<String> valid=Rules.urls(String.join("\n",requested));
                    int available=Math.max(0,50-store.activeCount());
                    store.add(valid.subList(0,Math.min(available,valid.size())),audio,quality);
                }
            } else if(RETRY.equals(i.getAction()) && store.activeCount()<50) store.retry(i.getStringExtra("id"));
            else if(CANCEL.equals(i.getAction())) cancel(i.getStringExtra("id"));
            else if(PAUSE.equals(i.getAction())) pause(i.getStringExtra("id"),"Paused by you. Tap Resume to continue.");
        }
        JobStore.Job j=currentId==null?null:store.get(currentId);
        if(j!=null) show(j); else next();
        return START_NOT_STICKY;
    }

    private void next() {
        if(closing || currentId!=null)return;
        JobStore.Job j=store.next();
        while(j!=null&&!NetworkPolicy.canDownload(this)){
            store.set(j.status(JobStore.PAUSED,0,"Wi-Fi only is enabled. Connect to Wi-Fi and tap Resume."),true);
            j=store.next();
        }
        if(j==null) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf(lastStart);
            return;
        }
        currentId=j.id();processing=false;
        final JobStore.Job selected=j;
        store.set(j.status(JobStore.RUNNING,0,"Starting download engine"),true);
        show(store.get(j.id()));
        wake.acquire(6L*60*60*1000);
        worker.execute(()->{
            try { run(selected); }
            finally { main.post(()->{
                if(wake.isHeld()) wake.release();
                currentId=null;processing=false;
                if(!closing) next();
            }); }
        });
    }

    private void cancel(String id) {
        boolean stop=false,discard=false;
        synchronized(store) {
            JobStore.Job j=store.get(id);
            if(j==null)return;
            if(j.state().equals(JobStore.QUEUED)||j.state().equals(JobStore.PAUSED)){
                store.set(j.status(JobStore.CANCELED,0,"Canceled"),true);discard=true;
            }else if(j.state().equals(JobStore.RUNNING)||j.state().equals(JobStore.PAUSING)){
                store.set(j.status(JobStore.CANCELING,j.progress(),"Stopping engine…"),true);stop=true;
            }
        }
        if(discard)WorkFiles.discard(this,id);
        if(stop)requestStop(id);
    }
    private void pause(String id,String message){
        boolean stop=false;
        synchronized(store){
            JobStore.Job j=store.get(id);
            if(j==null)return;
            if(j.state().equals(JobStore.QUEUED))store.set(j.status(JobStore.PAUSED,0,message),true);
            else if(j.state().equals(JobStore.RUNNING)&&!processing){
                store.set(j.status(JobStore.PAUSING,j.progress(),message),true);stop=true;
            }
        }
        if(stop)requestStop(id);
        if(stop)show(store.get(id));
    }
    // A stop may arrive before the wrapper registers its child process.
    private void requestStop(String id) {
        JobStore.Job j=store.get(id);
        if(j==null||!(j.state().equals(JobStore.CANCELING)||j.state().equals(JobStore.PAUSING))||!id.equals(currentId))return;
        try{YoutubeDL.getInstance().destroyProcessById(id);}catch(Exception ignored){}
        main.postDelayed(()->requestStop(id),250);
    }
    private boolean stopped(String id) {
        JobStore.Job j=store.get(id);
        return closing||j==null||j.state().equals(JobStore.CANCELING)||j.state().equals(JobStore.PAUSING)||j.state().equals(JobStore.INTERRUPTED);
    }
    private void checkStopped(String id)throws IOException{
        if(stopped(id))throw new IOException("Download stopped");
        if(!processing&&!NetworkPolicy.canDownload(this)){
            synchronized(store){
                JobStore.Job j=store.get(id);
                if(j!=null&&j.state().equals(JobStore.RUNNING))store.set(j.status(JobStore.PAUSING,j.progress(),"Wi-Fi unavailable. Reconnect and tap Resume."),true);
            }
            throw new IOException("Wi-Fi unavailable");
        }
    }
    private void run(JobStore.Job job){
        String id=job.id();
        File work=WorkFiles.dir(this,id);
        StorageDestination.Saved published=null;
        try{
            checkStopped(id);
            if(!cleanedOldWork){WorkFiles.prune(this,store);cleanedOldWork=true;}
            if(!work.isDirectory()&&!work.mkdirs())throw new IOException("Cannot create temporary download folder");
            synchronized(EngineMaintenance.LOCK){
                checkStopped(id);
                if(!initialized){
                    YoutubeDL.getInstance().init(getApplicationContext());FFmpeg.getInstance().init(getApplicationContext());initialized=true;
                }
                // One additional app-level retry only for transient connection errors.
                for(int attempt=0;;attempt++){
                    checkStopped(id);processing=false;
                    try{execute(job,work);break;}
                    catch(Exception e){
                        if(stopped(id)||!NetworkPolicy.canDownload(this)||processing||attempt>0
                            ||!getSharedPreferences("settings",MODE_PRIVATE).getBoolean("autoRetry",true)
                            ||!DownloadPolicy.transientFailure(String.valueOf(e.getMessage())))throw e;
                        store.progress(id,-1,"Connection interrupted. Retrying once…");
                        for(int i=0;i<8;i++){Thread.sleep(250);checkStopped(id);}
                    }
                }
            }
            checkStopped(id);
            File[] files=work.listFiles(f->f.isFile()&&f.length()>0&&f.getName().toLowerCase(Locale.ROOT).endsWith(job.audio()?".mp3":".mp4"));
            if(files==null||files.length!=1)throw new IOException("Engine did not produce exactly one "+job.format()+" file.");
            synchronized(store){
                checkStopped(id);
                store.set(job.status(JobStore.SAVING,99,"Saving to selected folder…"),true);
            }
            main.post(()->{if(!closing&&id.equals(currentId))show(store.get(id));});
            File result=files[0];
            published=StorageDestination.publish(this,result,job.audio());
            if(closing)throw new IOException("Saving interrupted");
            synchronized(store){store.set(job.complete(published.name(),published.uri().toString(),result.length(),published.location()),true);}
            published=null;
        }catch(Exception|LinkageError e){
            if(published!=null)StorageDestination.delete(this,published.uri(),!published.location().equals(StorageDestination.DEFAULT));
            synchronized(store){
                JobStore.Job old=store.get(id);
                if(old!=null){
                    if(old.state().equals(JobStore.CANCELING))store.set(old.status(JobStore.CANCELED,0,"Download canceled"),true);
                    else if(old.state().equals(JobStore.PAUSING)||(!processing&&!NetworkPolicy.canDownload(this)))
                        store.set(old.status(JobStore.PAUSED,old.progress(),old.state().equals(JobStore.PAUSING)?old.detail():"Wi-Fi unavailable. Reconnect and tap Resume."),true);
                    else if(closing)store.set(old.status(JobStore.INTERRUPTED,0,"Download interrupted. Resume or retry to continue where supported."),true);
                    else store.set(old.status(JobStore.FAILED,0,clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage())),true);
                }
            }
        }finally{
            JobStore.Job last=store.get(id);
            if(last==null||last.state().equals(JobStore.COMPLETE)||last.state().equals(JobStore.CANCELED))WorkFiles.discard(this,id);
        }
    }
    private void execute(JobStore.Job job,File work)throws Exception{
        String id=job.id();
        YoutubeDLRequest req=new YoutubeDLRequest(job.url());
        req.addOption("--ignore-config");req.addOption("--no-playlist");req.addOption("--playlist-items","1");
        req.addOption("--newline");req.addOption("--no-mtime");req.addOption("--windows-filenames");
        req.addOption("--trim-filenames","150");req.addOption("--socket-timeout","30");
        req.addOption("--retries","3");req.addOption("--fragment-retries","3");
        req.addOption("--continue");req.addOption("--part");
        req.addOption("-o",new File(work,"%(title)s [%(id)s].%(ext)s").getAbsolutePath());
        if(job.audio()){
            req.addOption("-f","ba/b");req.addOption("-x");req.addOption("--audio-format","mp3");
            req.addOption("--audio-quality",Rules.audioQuality(job.quality()));
        }else{
            req.addOption("-f",Rules.selector(job.quality()));req.addOption("--merge-output-format","mp4");
            req.addOption("--recode-video","mp4");
        }
        YoutubeDL.getInstance().execute(req,id,(progress,eta,line)->{
            if(!stopped(id)){
                String msg=clean(line);
                int p=progress>=0&&progress<=100?Math.min(99,Math.round(progress)):-1;
                if(msg.startsWith("[Merger]")||msg.startsWith("[ExtractAudio]")||msg.startsWith("[VideoConvertor]")||msg.startsWith("[Fixup")){
                    processing=true;p=-1;msg="Processing media on device…";
                }else if(p>=0)msg=DownloadPolicy.progress(msg,eta);
                store.progress(id,p,msg.isEmpty()?"Downloading…":msg);
                long now=SystemClock.elapsedRealtime();
                if(now-lastNotice>750){lastNotice=now;main.post(()->{JobStore.Job x=store.get(id);if(x!=null&&id.equals(currentId)&&!closing)show(x);});}
            }
            return Unit.INSTANCE;
        });
        processing=true;
    }

    private Notification notification(String title,String detail,int progress,boolean ongoing,String id) {
        Intent open=new Intent(this,MainActivity.class).putExtra("downloads",true);
        PendingIntent launch=PendingIntent.getActivity(this,10,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(detail).setContentIntent(launch).setOnlyAlertOnce(true).setOngoing(ongoing);
        if(ongoing)b.setProgress(100,Math.max(0,progress),progress<0);
        if(id!=null) {
            Intent stop=new Intent(this,DownloadService.class).setAction(CANCEL).putExtra("id",id);
            PendingIntent pending=PendingIntent.getService(this,11,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(null,"Cancel",pending).build());
        }
        return b.build();
    }
    private void show(JobStore.Job j) {
        if(j==null)return;
        getSystemService(NotificationManager.class).notify(NOTIF,notification(j.state()+" · "+j.format(),
            j.detail(),j.progress(),true,j.state().equals(JobStore.RUNNING)?j.id():null));
    }
    private static String clean(String text) {
        if(text==null)return "";
        String s=ANSI.matcher(text).replaceAll("").trim();
        return s.length()>1200?s.substring(s.length()-1200):s;
    }
    @Override public void onTimeout(int startId,int fgsType) {
        // Android 15 limits dataSync foreground services; do not ignore the timeout.
        closing=true;
        stopAll();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }
    private void stopAll() {
        String id=currentId;
        if(id!=null)try{YoutubeDL.getInstance().destroyProcessById(id);}catch(Exception ignored){}
        for(JobStore.Job j:store.snapshot())if(j.active()){
            if(j.state().equals(JobStore.CANCELING))store.set(j.status(JobStore.CANCELED,0,"Canceled"),true);
            else if(j.state().equals(JobStore.PAUSING))store.set(j.status(JobStore.PAUSED,j.progress(),j.detail()),true);
            else store.set(j.status(JobStore.INTERRUPTED,0,"App stopped. Resume or retry to continue where supported."),true);
        }
    }
    @Override public void onDestroy() {
        closing=true;
        stopAll();
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        if(wake!=null&&wake.isHeld())wake.release();
        super.onDestroy();
    }
}
