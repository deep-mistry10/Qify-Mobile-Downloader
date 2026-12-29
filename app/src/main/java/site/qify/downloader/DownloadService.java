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
    static final String ADD="site.qify.downloader.ADD", CANCEL="site.qify.downloader.CANCEL", RETRY="site.qify.downloader.RETRY";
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
    private PowerManager.WakeLock wake;

    @Override public void onCreate() {
        super.onCreate();
        store=JobStore.get(this);
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Download progress",NotificationManager.IMPORTANCE_LOW));
        wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"QIFY:Downloads");
        wake.setReferenceCounted(false);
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
        }
        JobStore.Job j=currentId==null?null:store.get(currentId);
        if(j!=null) show(j); else next();
        return START_NOT_STICKY;
    }

    private void next() {
        if(closing || currentId!=null)return;
        JobStore.Job j=store.next();
        if(j==null) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf(lastStart);
            return;
        }
        currentId=j.id();
        store.set(j.status(JobStore.RUNNING,0,"Starting download engine"),true);
        show(store.get(j.id()));
        wake.acquire(6L*60*60*1000);
        worker.execute(()->{
            try { run(j); }
            finally { main.post(()->{
                if(wake.isHeld()) wake.release();
                currentId=null;
                if(!closing) next();
            }); }
        });
    }

    private void cancel(String id) {
        boolean stop=false;
        synchronized(store) {
            JobStore.Job j=store.get(id);
            if(j==null)return;
            if(j.state().equals(JobStore.QUEUED))store.set(j.status(JobStore.CANCELED,0,"Canceled before start"),true);
            else if(j.state().equals(JobStore.RUNNING)) {
                store.set(j.status(JobStore.CANCELING,j.progress(),"Stopping engine…"),true);
                stop=true;
            }
        }
        if(stop)requestStop(id);
    }

    // A cancellation may arrive before yt-dlp has registered its process.
    private void requestStop(String id) {
        JobStore.Job j=store.get(id);
        if(j==null || !j.state().equals(JobStore.CANCELING) || !id.equals(currentId))return;
        try { YoutubeDL.getInstance().destroyProcessById(id); } catch(Exception ignored){}
        main.postDelayed(()->requestStop(id),250);
    }
    private boolean canceled(String id) {
        JobStore.Job j=store.get(id);
        return closing || j==null || j.state().equals(JobStore.CANCELING) || j.state().equals(JobStore.INTERRUPTED);
    }
    private void checkCanceled(String id) throws IOException {
        if(canceled(id))throw new IOException("Download canceled");
    }

    private void run(JobStore.Job job) {
        String id=job.id();
        File work=new File(new File(getFilesDir(),"work"),id);
        Uri published=null;
        try {
            checkCanceled(id);
            if(!cleanedOldWork){deleteTree(work.getParentFile());cleanedOldWork=true;}
            deleteTree(work);
            if(!work.mkdirs()) throw new IOException("Cannot create temporary download folder");
            synchronized(EngineMaintenance.LOCK) {
            if(!initialized) {
                YoutubeDL.getInstance().init(getApplicationContext());
                FFmpeg.getInstance().init(getApplicationContext());
                initialized=true;
            }
            checkCanceled(id);
            YoutubeDLRequest req=new YoutubeDLRequest(job.url());
            req.addOption("--ignore-config");
            req.addOption("--no-playlist");
            req.addOption("--playlist-items","1");
            req.addOption("--newline");
            req.addOption("--no-mtime");
            req.addOption("--windows-filenames");
            req.addOption("--trim-filenames","150");
            req.addOption("--socket-timeout","30");
            req.addOption("--retries","3");
            req.addOption("-o",new File(work,"%(title)s [%(id)s].%(ext)s").getAbsolutePath());
            if(job.audio()) {
                req.addOption("-f","ba/b");
                req.addOption("-x");
                req.addOption("--audio-format","mp3");
                req.addOption("--audio-quality",Rules.audioQuality(job.quality()));
            } else {
                req.addOption("-f",Rules.selector(job.quality()));
                req.addOption("--merge-output-format","mp4");
                req.addOption("--recode-video","mp4");
            }
            YoutubeDL.getInstance().execute(req,id,(progress,eta,line)->{
                if(!canceled(id)) {
                    String msg=clean(line);
                    int p=progress>=0 && progress<=100 ? Math.min(99,Math.round(progress)) : -1;
                    if(msg.startsWith("[Merger]")||msg.startsWith("[ExtractAudio]")||msg.startsWith("[VideoConvertor]")) {
                        p=-1; msg="Processing media on device…";
                    } else if(p>=0 && eta>0) msg=msg+"  ·  ETA "+eta+"s";
                    store.progress(id,p,msg.isEmpty()?"Downloading…":msg);
                    long now=SystemClock.elapsedRealtime();
                    if(now-lastNotice>750) { lastNotice=now; main.post(()->{JobStore.Job x=store.get(id); if(x!=null&&id.equals(currentId)&&!closing)show(x);}); }
                }
                return Unit.INSTANCE;
            });
            }
            checkCanceled(id);
            File[] files=work.listFiles(f->f.isFile()&&f.length()>0&&f.getName().toLowerCase(Locale.ROOT).endsWith(job.audio()?".mp3":".mp4"));
            if(files==null||files.length!=1) throw new IOException("Engine did not produce exactly one "+job.format()+" file.");
            // Transition to Saving atomically versus the Cancel action.
            synchronized(store) {
                checkCanceled(id);
                store.set(job.status(JobStore.SAVING,99,"Saving to shared Downloads…"),true);
            }
            main.post(()->{if(!closing&&id.equals(currentId))show(store.get(id));});
            File result=files[0];
            published=publish(result,job.audio());
            checkCanceled(id);
            String name=result.getName();
            try(android.database.Cursor c=getContentResolver().query(published,new String[]{MediaStore.MediaColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null&&c.moveToFirst())name=c.getString(0);
            } catch(Exception ignored){}
            store.set(job.complete(name,published.toString(),result.length()),true);
            published=null;
        } catch(Exception | LinkageError e) {
            if(published!=null) try{getContentResolver().delete(published,null,null);}catch(Exception ignored){}
            JobStore.Job old=store.get(id);
            if(old!=null) {
                if(closing)store.set(old.status(JobStore.INTERRUPTED,0,"Download interrupted by Android. Retry to start again."),true);
                else if(canceled(id))store.set(old.status(JobStore.CANCELED,0,"Download canceled"),true);
                else store.set(old.status(JobStore.FAILED,0,clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage())),true);
            }
        } finally { deleteTree(work); }
    }

    private Uri publish(File file,boolean audio)throws IOException {
        ContentValues v=new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME,file.getName());
        v.put(MediaStore.MediaColumns.MIME_TYPE,audio?"audio/mpeg":"video/mp4");
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/QIFY Downloader");
        v.put(MediaStore.MediaColumns.IS_PENDING,1);
        ContentResolver resolver=getContentResolver();
        Uri uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
        if(uri==null)throw new IOException("Cannot create shared download");
        boolean success=false;
        try {
            try(InputStream in=new FileInputStream(file);OutputStream out=resolver.openOutputStream(uri,"w")) {
                if(out==null)throw new IOException("Cannot open destination");
                byte[] buffer=new byte[128*1024]; int n;
                while((n=in.read(buffer))!=-1) { if(closing)throw new IOException("Interrupted"); out.write(buffer,0,n); }
            }
            ContentValues finished=new ContentValues(); finished.put(MediaStore.MediaColumns.IS_PENDING,0);
            if(resolver.update(uri,finished,null,null)!=1)throw new IOException("Unable to finalize download");
            success=true; return uri;
        } finally { if(!success)try{resolver.delete(uri,null,null);}catch(Exception ignored){} }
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
    private static void deleteTree(File f) {
        File[] children=f.listFiles(); if(children!=null)for(File child:children)deleteTree(child);
        if(f.exists())f.delete();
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
        for(JobStore.Job j:store.snapshot())if(j.active())store.set(j.status(JobStore.INTERRUPTED,0,"App stopped. Retry to start again."),true);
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
