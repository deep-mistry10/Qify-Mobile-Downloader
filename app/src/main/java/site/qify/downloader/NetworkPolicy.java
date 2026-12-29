package site.qify.downloader;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;

final class NetworkPolicy {
    private NetworkPolicy(){}
    static boolean wifiOnly(Context c){return c.getSharedPreferences("settings",Context.MODE_PRIVATE).getBoolean("wifiOnly",false);}
    static boolean wifiConnected(Context c){
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        if(cm==null)return false;
        NetworkCapabilities caps=cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            &&caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }
    static boolean canDownload(Context c){return !wifiOnly(c)||wifiConnected(c);}
}
