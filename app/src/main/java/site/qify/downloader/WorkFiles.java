package site.qify.downloader;
import android.content.Context;
import java.io.File;
import java.util.*;

final class WorkFiles {
    private WorkFiles(){}
    static File root(Context c){return new File(c.getFilesDir(),"work");}
    static boolean valid(String id){try{return UUID.fromString(id).toString().equals(id);}catch(Exception e){return false;}}
    static File dir(Context c,String id){
        if(!valid(id))throw new IllegalArgumentException("Invalid job ID");
        return new File(root(c),id);
    }
    static void discard(Context c,String id){if(valid(id))deleteTree(dir(c,id));}
    static void prune(Context c,JobStore store){
        File[] dirs=root(c).listFiles();
        if(dirs==null)return;
        for(File f:dirs){
            JobStore.Job j=store.get(f.getName());
            if(j==null||j.state().equals(JobStore.COMPLETE)||j.state().equals(JobStore.CANCELED))deleteTree(f);
        }
    }
    private static void deleteTree(File f){
        File[] children=f.listFiles();if(children!=null)for(File child:children)deleteTree(child);
        if(f.exists())f.delete();
    }
}
