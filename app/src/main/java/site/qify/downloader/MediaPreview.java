package site.qify.downloader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

/** Read-only, user-initiated metadata lookup using the local engine. */
final class MediaPreview {
    record Result(String title,String info,Bitmap thumbnail){}
    private MediaPreview(){}
    static Result load(Context c,String url,String requestId)throws Exception{
        if(!NetworkPolicy.canDownload(c))throw new IOException("Connect to Wi-Fi first");
        JSONObject info;
        synchronized(EngineMaintenance.LOCK){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            YoutubeDL y=YoutubeDL.getInstance();y.init(c);
            YoutubeDLRequest req=new YoutubeDLRequest(url);
            req.addOption("--ignore-config");req.addOption("--no-playlist");req.addOption("--playlist-items","1");
            req.addOption("--skip-download");req.addOption("--dump-single-json");
            req.addOption("--socket-timeout","15");req.addOption("--retries","0");req.addOption("--extractor-retries","0");
            String out=y.execute(req,requestId).getOut();
            info=new JSONObject(out.trim());
            JSONArray entries=info.optJSONArray("entries");
            if(entries!=null&&entries.length()>0&&entries.optJSONObject(0)!=null)info=entries.optJSONObject(0);
        }
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        String title=info.optString("title","").trim();if(title.isEmpty())title=Rules.host(url);
        int seconds=info.optInt("duration",0);
        String duration=seconds>0?String.format(java.util.Locale.ROOT,"%d:%02d",seconds/60,seconds%60):"";
        String details=Rules.host(url)+(duration.isEmpty()?"":"  ·  "+duration);
        Bitmap bitmap=null;
        if(NetworkPolicy.canDownload(c)&&!info.optString("thumbnail","").isEmpty()){
            try{bitmap=thumbnail(info.optString("thumbnail"));}catch(Exception ignored){}
        }
        return new Result(title,details,bitmap);
    }
    private static Bitmap thumbnail(String link)throws IOException{
        if(Rules.urls(link).size()!=1||!Rules.urls(link).get(0).equals(link))return null;
        HttpsURLConnection conn=(HttpsURLConnection)new URL(link).openConnection();
        conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(7000);conn.setReadTimeout(7000);
        try{
            if(conn.getResponseCode()!=200)return null;
            String type=conn.getContentType();
            if(type==null||!type.startsWith("image/"))return null;
            // Limit compressed bytes as well as decoded dimensions.
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            try(InputStream in=conn.getInputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){if(data.size()+n>2*1024*1024)return null;data.write(buf,0,n);}
            }
            byte[] bytes=data.toByteArray();
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            if(opts.outWidth<=0||opts.outHeight<=0)return null;
            int sample=1;while((long)Math.max(opts.outWidth,opts.outHeight)/sample>512)sample*=2;
            opts.inSampleSize=sample;opts.inJustDecodeBounds=false;
            return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        }finally{conn.disconnect();}
    }
}
