package site.qify.downloader;
import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.os.Environment;
import java.io.*;

final class StorageDestination {
    static final String KEY="downloadTree", DEFAULT="Downloads / QIFY Downloader";
    record Saved(Uri uri,String name,String location){}
    private StorageDestination(){}
    static String folder(Context c){return c.getSharedPreferences("settings",Context.MODE_PRIVATE).getString(KEY,"");}
    static String label(Context c){
        String tree=folder(c);
        if(tree.isEmpty())return DEFAULT;
        try {return "Selected folder / "+DocumentsContract.getTreeDocumentId(Uri.parse(tree));}
        catch(Exception e){return "Selected folder";}
    }
    static Saved publish(Context c,File file,boolean audio)throws IOException{
        String mime=audio?"audio/mpeg":"video/mp4";
        String folder=folder(c);
        ContentResolver r=c.getContentResolver();
        Uri uri=null;boolean success=false;boolean custom=!folder.isEmpty();
        try {
            if(custom){
                Uri tree=Uri.parse(folder);
                Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
                uri=DocumentsContract.createDocument(r,parent,mime,file.getName());
            }else{
                ContentValues v=new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME,file.getName());
                v.put(MediaStore.MediaColumns.MIME_TYPE,mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/QIFY Downloader");
                v.put(MediaStore.MediaColumns.IS_PENDING,1);
                uri=r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
            }
            if(uri==null)throw new IOException("Cannot create destination file");
            try(InputStream in=new FileInputStream(file);OutputStream out=r.openOutputStream(uri,"w")){
                if(out==null)throw new IOException("Cannot open destination");
                byte[] buf=new byte[128*1024];int n;
                while((n=in.read(buf))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Saving interrupted");
                    out.write(buf,0,n);
                }
            }
            if(!custom){
                ContentValues finished=new ContentValues();finished.put(MediaStore.MediaColumns.IS_PENDING,0);
                if(r.update(uri,finished,null,null)!=1)throw new IOException("Unable to finalize destination");
            }
            String name=file.getName();
            try(android.database.Cursor cur=r.query(uri,new String[]{MediaStore.MediaColumns.DISPLAY_NAME},null,null,null)){
                if(cur!=null&&cur.moveToFirst()&&cur.getString(0)!=null)name=cur.getString(0);
            }catch(Exception ignored){}
            success=true;return new Saved(uri,name,label(c));
        }catch(SecurityException|IllegalArgumentException e){throw new IOException("Cannot access destination; select a folder again in Settings.",e);}
        finally{if(!success&&uri!=null)delete(c,uri,custom);}
    }
    static void delete(Context c,Uri uri,boolean custom){
        try{if(custom)DocumentsContract.deleteDocument(c.getContentResolver(),uri);else c.getContentResolver().delete(uri,null,null);}
        catch(Exception ignored){}
    }
}
