package site.qify.downloader;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.provider.DocumentsContract;
import android.graphics.Bitmap;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import com.yausername.youtubedl_android.YoutubeDL;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.core.splashscreen.SplashScreen;
import java.util.*;

public final class MainActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private JobStore store;
    private SharedPreferences settings;
    private LinearLayout root, body, nav, downloadList;
    private ScrollView scroll;
    private LinearLayout previewArea;
    private String historyQuery="",lastClipboard="";
    private boolean previewBusy,clipboardChecked,sharedLaunch;
    private String previewUrl="",previewId="",previewError="";
    private MediaPreview.Result previewResult;
    private final ExecutorService previewExecutor=Executors.newSingleThreadExecutor();
    private Future<?> previewTask;
    private static final int PICK_FOLDER=51;
    private EditText urlInput;
    private Spinner qualities;
    private boolean dark, audio;
    private static final long SPLASH_DURATION_MS=1500L;
    private long splashUntil;
    private boolean foreground, launchCheckDone, checkingUpdates, returningFromRelease;
    private String pendingAppTag="", pendingEngineVersion="";
    private AlertDialog updateDialog;
    private final Runnable startupCheck=()->checkUpdates(false);
    private int page;
    private String draft="", videoQuality="1080p", audioQuality="192 kbps";
    private long revision=-1;
    private int bg,surface,ink,muted,border,blue,soft,good;
    private final Runnable refresh=new Runnable() {
        public void run() {
            long rev=store.revision();
            if(revision!=rev) {
                revision=rev;
                if(page==1) renderDownloads();
            }
            handler.postDelayed(this,800);
        }
    };

    @Override public void onCreate(Bundle state) {
        SplashScreen splash=SplashScreen.installSplashScreen(this);
        splashUntil=state==null?SystemClock.uptimeMillis()+SPLASH_DURATION_MS:0L;
        super.onCreate(state);
        settings=getSharedPreferences("settings",MODE_PRIVATE);
        store=JobStore.get(this);
        syncSplashTheme();
        audio=settings.getBoolean("audio",false);
        videoQuality=settings.getString("video","1080p");
        audioQuality=settings.getString("audioQuality","192 kbps");
        if(state!=null) {
            draft=state.getString("draft","");
            audio=state.getBoolean("audio",audio);
            page=state.getInt("page");
            launchCheckDone=state.getBoolean("launchCheckDone");
            pendingAppTag=state.getString("pendingAppTag","");
            pendingEngineVersion=state.getString("pendingEngineVersion","");
            historyQuery=state.getString("historyQuery","");
            lastClipboard=state.getString("lastClipboard","");
            clipboardChecked=state.getBoolean("clipboardChecked");
        }
        if(state==null)readIntent(getIntent());
        render();
        splash.setKeepOnScreenCondition(()->SystemClock.uptimeMillis()<splashUntil);
        splash.setOnExitAnimationListener(provider->{
            provider.getView().animate().alpha(0f).setDuration(220L).withEndAction(provider::remove).start();
        });
    }
    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent); captureHome(); readIntent(intent); render();
    }
    private void readIntent(Intent intent) {
        if(intent==null)return;
        String action=intent.getAction();
        if(Intent.ACTION_SEND.equals(action)||Intent.ACTION_SEND_MULTIPLE.equals(action)){
            List<String> received=new ArrayList<>();
            // Only shared text and explicit HTTPS URI data, not media file contents.
            try{
                CharSequence t=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if(t!=null)received.add(t.toString());
            }catch(RuntimeException ignored){}
            if(Intent.ACTION_SEND_MULTIPLE.equals(action))try{
                ArrayList<CharSequence> texts=intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT);
                if(texts!=null)for(CharSequence t:texts)if(t!=null)received.add(t.toString());
            }catch(RuntimeException ignored){}
            ClipData clip=intent.getClipData();
            if(clip!=null)for(int i=0;i<Math.min(clip.getItemCount(),20);i++){
                ClipData.Item item=clip.getItemAt(i);
                if(item.getText()!=null)received.add(item.getText().toString());
                if(item.getUri()!=null)received.add(item.getUri().toString());
            }
            if(intent.getData()!=null)received.add(intent.getData().toString());
            List<String> urls=Rules.urls(String.join("\n",received));
            sharedLaunch=true;clipboardChecked=true;
            if(!urls.isEmpty()){
                cancelPreview();draft=String.join("\n",urls.subList(0,Math.min(20,urls.size())));lastClipboard=draft;page=0;
                toast("Link received. Choose your format and download.");
            }else toast("No HTTPS media link found in the share");
            setIntent(new Intent(this,MainActivity.class));
        }else if(intent.getBooleanExtra("downloads",false)){page=1;setIntent(new Intent(this,MainActivity.class));}
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus&&page==0&&!clipboardChecked&&!sharedLaunch&&settings!=null&&settings.getBoolean("autoClipboard",true)){
            clipboardChecked=true;
            if(urlInput!=null&&urlInput.length()==0){
                List<String> urls=clipboardLinks();
                String value=String.join("\n",urls.subList(0,Math.min(20,urls.size())));
                if(!value.isEmpty()&&!value.equals(lastClipboard)){
                    lastClipboard=value;urlInput.setText(value);toast("Link detected from clipboard");
                }
            }
        }
    }
    @Override protected void onResume(){
        super.onResume();foreground=true;returningFromRelease=false;
        revision=-1;handler.removeCallbacks(refresh);handler.post(refresh);
        handler.removeCallbacks(startupCheck);
        if(!launchCheckDone&&!checkingUpdates)
            handler.postDelayed(startupCheck,Math.max(100L,splashUntil-SystemClock.uptimeMillis()+150L));
        else handler.post(this::presentPendingUpdates);
    }
    @Override protected void onPause(){
        foreground=false;captureHome();clipboardChecked=false;sharedLaunch=false;handler.removeCallbacks(refresh);handler.removeCallbacks(startupCheck);super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle b){
        captureHome();b.putString("draft",draft);b.putBoolean("audio",audio);b.putInt("page",page);
        b.putString("historyQuery",historyQuery);b.putString("lastClipboard",lastClipboard);b.putBoolean("clipboardChecked",clipboardChecked);
        b.putBoolean("launchCheckDone",launchCheckDone);b.putString("pendingAppTag",pendingAppTag);b.putString("pendingEngineVersion",pendingEngineVersion);
        super.onSaveInstanceState(b);
    }
    @Override protected void onDestroy(){
        foreground=false;cancelPreview();previewExecutor.shutdownNow();handler.removeCallbacksAndMessages(null);
        if(updateDialog!=null){updateDialog.setOnDismissListener(null);updateDialog.dismiss();updateDialog=null;}
        super.onDestroy();
    }

    /** Startup never waits for GitHub. Manual checks use the same read-only release check. */
    private void checkUpdates(boolean manual){
        if(!foreground||isFinishing()||isDestroyed())return;
        if(checkingUpdates){if(manual)toast("Already checking for updates");return;}
        handler.removeCallbacks(startupCheck);
        checkingUpdates=true;
        if(manual)toast("Checking for updates…");
        Context app=getApplicationContext();
        new Thread(()->{
            ReleaseChecker.Result result=ReleaseChecker.check(BuildConfig.VERSION_NAME,EngineMaintenance.installedVersion(app));
            handler.post(()->{
                if(isFinishing()||isDestroyed())return;
                checkingUpdates=false;launchCheckDone=true;
                pendingAppTag=result.appTag();pendingEngineVersion=result.engineVersion();
                if(!result.updatesAvailable()&&manual&&foreground){
                    toast(result.allChecked()?"App and engine are up to date":"Could not check all updates. Try again later.");
                }
                presentPendingUpdates();
            });
        },"qify-release-check").start();
    }
    /** Show the app update first; the engine prompt follows or waits until the user returns. */
    private void presentPendingUpdates(){
        if(!foreground||returningFromRelease||isFinishing()||isDestroyed()||updateDialog!=null)return;
        if(ReleaseChecker.isAppTag(pendingAppTag)){
            String tag=pendingAppTag;
            AlertDialog dialog=new AlertDialog.Builder(this)
                .setTitle("App update available")
                .setMessage("QIFY Downloader "+ReleaseChecker.appVersion(tag)+" is available.\n\nInstalled: "+BuildConfig.VERSION_NAME
                    +"\n\nOpen the official GitHub release to download and install the new Android APK.")
                .setPositiveButton("Update app",(d,w)->{
                    pendingAppTag="";
                    try {
                        returningFromRelease=true;
                        startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(ReleaseChecker.appReleasePage(tag))));
                    } catch(Exception e){returningFromRelease=false;toast("Unable to open the release page");}
                })
                .setNegativeButton("Later",(d,w)->pendingAppTag="")
                .create();
            dialog.setOnCancelListener(d->pendingAppTag="");
            showUpdateDialog(dialog);
            return;
        }
        if(ReleaseChecker.isEngineVersion(pendingEngineVersion)){
            if(EngineMaintenance.isUpdating())return;
            String installed=EngineMaintenance.installedVersion(this);
            if(ReleaseChecker.compare(pendingEngineVersion,installed)<=0){pendingEngineVersion="";return;}
            String version=pendingEngineVersion;
            AlertDialog dialog=new AlertDialog.Builder(this)
                .setTitle("Download engine update")
                .setMessage("A newer stable yt-dlp version is available.\n\nInstalled: "+installed+"\nAvailable: "+version
                    +"\n\nUpdate the download engine directly from its official release. No APK rebuild is needed.")
                .setPositiveButton("Update engine",(d,w)->{pendingEngineVersion="";startEngineUpdate();})
                .setNegativeButton("Later",(d,w)->pendingEngineVersion="")
                .create();
            dialog.setOnCancelListener(d->pendingEngineVersion="");
            showUpdateDialog(dialog);
        }
    }
    private void showUpdateDialog(AlertDialog dialog){
        updateDialog=dialog;
        dialog.setOnDismissListener(d->{
            if(updateDialog==dialog)updateDialog=null;
            if(!returningFromRelease)handler.post(this::presentPendingUpdates);
        });
        dialog.show();
    }
    private void startEngineUpdate(){
        if(previewBusy){toast("Wait for the media preview to finish");return;}
        if(EngineMaintenance.isUpdating()){toast("Update already running");return;}
        boolean started=EngineMaintenance.update(this,msg->{
            if(!isFinishing()&&!isDestroyed()){
                if(page==2)render();
                if(foreground){
                    AlertDialog resultDialog=new AlertDialog.Builder(this).setTitle("Engine update").setMessage(msg).setPositiveButton("OK",null).create();
                    resultDialog.setOnDismissListener(d->presentPendingUpdates());resultDialog.show();
                }else toast(msg);
            }
        });
        if(started){
            if(page==2)render();
            toast("Updating download engine…");
        }else toast("Finish active downloads before updating");
    }
    @Override public void onBackPressed(){
        if(page!=0){switchPage(0);return;}
        super.onBackPressed();
    }
    private void palette() {
        String theme=settings.getString("theme","System");
        dark=theme.equals("Dark")||(theme.equals("System")&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        bg=color(dark?"#11151C":"#F5F7FA");surface=color(dark?"#1C232D":"#FFFFFF");
        ink=color(dark?"#F2F5F9":"#17202E");muted=color(dark?"#AAB7CA":"#546378");
        border=color(dark?"#354154":"#DCE2EB");blue=color(dark?"#80AAFF":"#125BCF");
        soft=color(dark?"#263954":"#E8F0FF");good=color(dark?"#7FD6A7":"#176C43");
        if(Build.VERSION.SDK_INT>=31&&settings.getBoolean("dynamicColors",false)){
            blue=getColor(dark?android.R.color.system_accent1_200:android.R.color.system_accent1_700);
            soft=getColor(dark?android.R.color.system_accent1_800:android.R.color.system_accent1_100);
        }
    }
    private int primaryColor(){return Build.VERSION.SDK_INT>=31&&settings.getBoolean("dynamicColors",false)?getColor(android.R.color.system_accent1_700):color("#1267EA");}
    private int color(String s){return Color.parseColor(s);}
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private GradientDrawable shape(int fill,int outline,float radius){GradientDrawable d=new GradientDrawable();d.setColor(fill);d.setCornerRadius(dp(radius));if(outline!=0)d.setStroke(dp(1),outline);return d;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setIncludeFontPadding(true);return t;}
    private void gap(LinearLayout l,int height){l.addView(new View(this),new LinearLayout.LayoutParams(1,dp(height)));}
    private void match(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,-2));}
    private void weight(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private LinearLayout card(){LinearLayout c=column();c.setBackground(shape(surface,border,18));c.setPadding(dp(16),dp(16),dp(16),dp(16));return c;}
    private TextView button(String label,boolean primary,Runnable run) {
        TextView v=text(label,14,primary?Color.WHITE:blue,true);
        v.setGravity(Gravity.CENTER);v.setMinHeight(dp(48));v.setPadding(dp(12),dp(8),dp(12),dp(8));
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(color("#334D8FFF")),shape(primary?primaryColor():soft,0,12),null));
        v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->run.run());return v;
    }
    private void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    private void captureHome() {
        if(page==0&&urlInput!=null) {
            draft=urlInput.getText().toString();
            if(qualities!=null&&qualities.getSelectedItem()!=null) {
                if(audio)audioQuality=qualities.getSelectedItem().toString();else videoQuality=qualities.getSelectedItem().toString();
            }
        }
    }
    private void switchPage(int index){captureHome();page=index;render();}
    private void render() {
        palette();
        if(dark)setTheme(R.style.AppThemeDark);else setTheme(R.style.AppTheme);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(surface);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root=column();root.setBackgroundColor(bg);root.setFitsSystemWindows(true);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        // Fixed branded header, outside the scrollable content.
        LinearLayout header=row();header.setPadding(dp(18),dp(12),dp(16),dp(12));header.setBackgroundColor(surface);
        ImageView icon=new ImageView(this);
        icon.setImageResource(R.drawable.qify_header_logo);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout title=column();title.setPadding(dp(12),0,dp(8),0);weight(header,title);
        TextView appName=text("QIFY Downloader",19,ink,true);
        appName.setIncludeFontPadding(false);match(title,appName);
        gap(title,4);
        TextView developer=text("Developed by Deep",12,muted,false);
        developer.setIncludeFontPadding(false);match(title,developer);
        ImageButton settingsButton=new ImageButton(this);
        settingsButton.setImageResource(R.drawable.ic_ui_settings);
        settingsButton.setImageTintList(ColorStateList.valueOf(page==2?blue:ink));
        settingsButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
        settingsButton.setPadding(dp(12),dp(12),dp(12),dp(12));
        settingsButton.setBackground(homeRipple(page==2?soft:bg,page==2?blue:border,15));
        settingsButton.setContentDescription("Settings");settingsButton.setTooltipText("Settings");
        settingsButton.setSelected(page==2);settingsButton.setOnClickListener(v->switchPage(2));
        header.addView(settingsButton,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        View headerDivider=new View(this);headerDivider.setBackgroundColor(border);
        root.addView(headerDivider,new LinearLayout.LayoutParams(-1,dp(1)));
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        body=column();body.setPadding(dp(20),dp(page==0?18:8),dp(20),dp(22));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        urlInput=null;qualities=null;previewArea=null;downloadList=null;
        if(page==0)renderHome();else if(page==1){setupDownloads();renderDownloads();}else renderSettings();
        View navDivider=new View(this);navDivider.setBackgroundColor(border);
        root.addView(navDivider,new LinearLayout.LayoutParams(-1,dp(1)));
        nav=row();nav.setBackgroundColor(surface);nav.setPadding(dp(14),dp(6),dp(14),dp(6));
        weight(nav,navigationItem("Home",R.drawable.ic_ui_home,0));
        nav.addView(new View(this),new LinearLayout.LayoutParams(dp(8),1));
        weight(nav,navigationItem("Downloads",R.drawable.ic_ui_download,1));
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        root.requestFocus();
    }

    private String queueSummary() {
        int active=store.activeCount();long done=store.snapshot().stream().filter(j->j.state().equals(JobStore.COMPLETE)).count();
        return active+" active  ·  "+done+" completed";
    }
    /** Theme-aware utility UI helpers. Download, queue and update logic is unchanged. */
    private RippleDrawable homeRipple(int fill,int outline,float radius){
        return new RippleDrawable(ColorStateList.valueOf(color(dark?"#4080AAFF":"#24125BCF")),
            shape(fill,outline,radius),null);
    }
    private ImageView uiIcon(int resource,int tint){
        ImageView icon=new ImageView(this);
        icon.setImageResource(resource);icon.setImageTintList(ColorStateList.valueOf(tint));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }
    private LinearLayout navigationItem(String label,int resource,int destination){
        boolean selected=page==destination;
        LinearLayout tab=column();tab.setGravity(Gravity.CENTER);tab.setMinimumHeight(dp(58));
        tab.setPadding(dp(8),dp(5),dp(8),dp(5));
        tab.setBackground(homeRipple(selected?soft:surface,0,14));
        tab.addView(uiIcon(resource,selected?blue:muted),new LinearLayout.LayoutParams(dp(22),dp(22)));
        gap(tab,3);
        TextView caption=text(label,12,selected?blue:muted,selected);
        caption.setGravity(Gravity.CENTER);caption.setIncludeFontPadding(false);match(tab,caption);
        tab.setContentDescription(label+(selected?", selected":""));tab.setSelected(selected);
        tab.setFocusable(true);tab.setOnClickListener(v->switchPage(destination));
        return tab;
    }
    private LinearLayout homeAction(String label,int resource,boolean primary,Runnable action){
        LinearLayout control=row();control.setGravity(Gravity.CENTER);
        int foregroundColor=primary?Color.WHITE:blue;
        control.setPadding(dp(14),dp(9),dp(14),dp(9));
        control.setMinimumHeight(dp(primary?56:48));
        control.setBackground(homeRipple(primary?primaryColor():soft,0,14));
        control.addView(uiIcon(resource,foregroundColor),new LinearLayout.LayoutParams(dp(20),dp(20)));
        control.addView(new View(this),new LinearLayout.LayoutParams(dp(7),1));
        TextView title=text(label,primary?16:13,foregroundColor,true);title.setIncludeFontPadding(false);
        control.addView(title,new LinearLayout.LayoutParams(-2,-2));
        control.setContentDescription(label);control.setFocusable(true);control.setOnClickListener(v->action.run());
        return control;
    }
    private LinearLayout formatTile(String label,String subtitle,int resource,boolean selected,boolean newAudio){
        LinearLayout tile=column();tile.setPadding(dp(12),dp(12),dp(12),dp(12));
        tile.setMinimumHeight(dp(88));tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setBackground(homeRipple(selected?soft:surface,selected?blue:border,16));
        LinearLayout top=row();
        top.addView(uiIcon(resource,selected?blue:muted),new LinearLayout.LayoutParams(dp(22),dp(22)));
        top.addView(new View(this),new LinearLayout.LayoutParams(dp(8),1));
        TextView main=text(label,15,selected?blue:ink,true);main.setIncludeFontPadding(false);weight(top,main);
        match(tile,top);gap(tile,7);
        TextView type=text(subtitle,12,muted,false);type.setIncludeFontPadding(false);match(tile,type);
        tile.setContentDescription(label+" "+subtitle+(selected?", selected":""));
        tile.setSelected(selected);tile.setFocusable(true);
        tile.setOnClickListener(v->{captureHome();audio=newAudio;savePreferences();render();});
        return tile;
    }
    private Spinner homeQuality(List<String> options,String selected){
        Spinner select=new Spinner(this,Spinner.MODE_DROPDOWN);
        select.setBackground(shape(surface,border,14));select.setMinimumHeight(dp(52));
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,options){
            @Override public View getView(int pos,View convert,android.view.ViewGroup parent){
                LinearLayout entry=row();entry.setPadding(dp(14),dp(13),dp(14),dp(13));
                TextView value=text(getItem(pos),15,ink,true);value.setIncludeFontPadding(false);weight(entry,value);
                entry.addView(uiIcon(R.drawable.ic_ui_chevron,muted),new LinearLayout.LayoutParams(dp(20),dp(20)));
                return entry;
            }
            @Override public View getDropDownView(int pos,View convert,android.view.ViewGroup parent){
                TextView value=text(getItem(pos),15,ink,false);
                value.setPadding(dp(16),dp(14),dp(16),dp(14));value.setBackgroundColor(surface);return value;
            }
        };
        select.setAdapter(adapter);int index=options.indexOf(selected);
        select.setSelection(index<0?0:index);
        select.setPopupBackgroundDrawable(shape(surface,border,11));
        select.setContentDescription("Output quality");
        return select;
    }
    private List<String> clipboardLinks(){
        try{
            ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            ClipData data=clipboard.getPrimaryClip();
            if(data==null||data.getItemCount()==0)return Collections.emptyList();
            // Read plain text only, not files or other clipboard data.
            List<String> texts=new ArrayList<>();
            for(int i=0;i<Math.min(20,data.getItemCount());i++){
                ClipData.Item item=data.getItemAt(i);
                if(item.getText()!=null)texts.add(item.getText().toString());
                if(item.getUri()!=null)texts.add(item.getUri().toString());
            }
            return Rules.urls(String.join("\n",texts));
        }catch(Exception e){return Collections.emptyList();}
    }
    private void pasteLinks(){
        List<String> urls=clipboardLinks();
        if(!urls.isEmpty()){
            lastClipboard=String.join("\n",urls.subList(0,Math.min(20,urls.size())));
            urlInput.setText(lastClipboard);urlInput.setSelection(urlInput.length());
        }else toast("Clipboard contains no HTTPS links");
    }
    private void cancelPreview(){
        String old=previewId;
        previewId="";previewBusy=false;previewResult=null;previewUrl="";previewError="";
        if(previewTask!=null){previewTask.cancel(true);previewTask=null;}
        if(!old.isEmpty())try{YoutubeDL.getInstance().destroyProcessById(old);}catch(Exception ignored){}
    }
    private void loadPreview(){
        if(previewBusy)return;
        List<String> urls=Rules.urls(urlInput.getText().toString());
        if(urls.isEmpty()){toast("Add a link first");return;}
        if(EngineMaintenance.isUpdating()||store.activeCount()>0){toast("Finish active downloads or engine updates before previewing");return;}
        if(!NetworkPolicy.canDownload(this)){toast("Connect to Wi-Fi first");return;}
        cancelPreview();
        previewUrl=urls.get(0);previewBusy=true;previewId="preview-"+UUID.randomUUID();
        final String id=previewId, url=previewUrl;
        Context app=getApplicationContext();
        renderPreview();
        previewTask=previewExecutor.submit(()->{
            MediaPreview.Result result=null;String error="";
            try{result=MediaPreview.load(app,url,id);}catch(Exception|LinkageError e){error=DownloadPolicy.friendly(String.valueOf(e.getMessage()));}
            MediaPreview.Result value=result;String problem=error;
            handler.post(()->{
                if(!id.equals(previewId)||isDestroyed())return;
                previewBusy=false;previewResult=value;previewError=problem;
                if(page==0)renderPreview();
            });
        });
    }
    private void renderPreview(){
        if(previewArea==null)return;
        previewArea.removeAllViews();
        if(previewBusy){match(previewArea,text("Loading media information…",13,muted,false));return;}
        if(previewResult!=null){
            LinearLayout line=row();
            Bitmap thumbnail=previewResult.thumbnail();
            if(thumbnail!=null){
                ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setImageBitmap(thumbnail);line.addView(image,new LinearLayout.LayoutParams(dp(92),dp(62)));
                line.addView(new View(this),new LinearLayout.LayoutParams(dp(12),1));
            }
            LinearLayout words=column();weight(line,words);
            TextView title=text(previewResult.title(),15,ink,true);title.setMaxLines(3);title.setEllipsize(android.text.TextUtils.TruncateAt.END);match(words,title);
            match(words,text(previewResult.info(),12,muted,false));match(previewArea,line);
        }else{
            if(!previewError.isEmpty()){match(previewArea,text(previewError,13,muted,false));gap(previewArea,7);}
            match(previewArea,button("Preview media",false,this::loadPreview));
            match(previewArea,text("Shows information for the first link.",12,muted,false));
        }
    }
    private TextWatcher watcher(java.util.function.Consumer<String> action){
        return new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){action.accept(s.toString());}
            @Override public void afterTextChanged(Editable e){}
        };
    }
    private void renderHome() {
        TextView heading=text("New download",28,ink,true);heading.setIncludeFontPadding(false);match(body,heading);
        gap(body,18);

        LinearLayout links=card();match(body,links);
        LinearLayout linkRow=row();
        weight(linkRow,text("Media links",16,ink,true));
        linkRow.addView(homeAction("Paste",R.drawable.ic_ui_clipboard,false,this::pasteLinks));
        match(links,linkRow);gap(links,10);
        urlInput=new EditText(this);
        urlInput.setTextColor(ink);urlInput.setHintTextColor(muted);urlInput.setTextSize(15);
        urlInput.setHint("Paste one or more HTTPS links");
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(false);urlInput.setGravity(Gravity.TOP|Gravity.START);urlInput.setMinLines(2);urlInput.setMaxLines(5);
        urlInput.setText(draft);urlInput.setPadding(dp(14),dp(14),dp(14),dp(14));
        urlInput.setBackground(shape(bg,border,14));match(links,urlInput);gap(links,7);
        match(links,text("Multiple links can be added on separate lines.",12,muted,false));
        gap(links,10);previewArea=column();match(links,previewArea);renderPreview();
        urlInput.addTextChangedListener(watcher(value->{
            if(!previewUrl.isEmpty()){cancelPreview();renderPreview();}
        }));

        gap(body,18);match(body,text("Output format",16,ink,true));gap(body,9);
        LinearLayout formats=row();weight(formats,formatTile("MP4","Video",R.drawable.ic_ui_video,!audio,false));
        formats.addView(new View(this),new LinearLayout.LayoutParams(dp(10),1));
        weight(formats,formatTile("MP3","Audio",R.drawable.ic_ui_audio,audio,true));match(body,formats);

        gap(body,17);match(body,text(audio?"Audio bitrate":"Maximum video resolution",16,ink,true));gap(body,8);
        qualities=homeQuality(audio?Rules.AUDIO:Rules.VIDEO,audio?audioQuality:videoQuality);
        match(body,qualities);gap(body,6);
        match(body,text(audio?"Bitrate cannot improve the original audio quality.":"Uses the best available format up to the selected resolution.",12,muted,false));

        gap(body,10);
        gap(body,5);match(body,homeAction("Download",R.drawable.ic_ui_download,true,this::enqueue));

        gap(body,12);LinearLayout location=row();
        location.addView(uiIcon(R.drawable.ic_ui_folder,muted),new LinearLayout.LayoutParams(dp(17),dp(17)));
        location.addView(new View(this),new LinearLayout.LayoutParams(dp(7),1));
        weight(location,text(StorageDestination.label(this),12,muted,false));match(body,location);
    }
    private Spinner spinner(List<String> options,String selected) {
        Spinner s=new Spinner(this,Spinner.MODE_DROPDOWN);s.setBackground(shape(bg,border,12));
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,options){
            @Override public View getView(int pos,View convert,android.view.ViewGroup parent){
                TextView t=text(getItem(pos)+"   ▾",15,ink,true);t.setPadding(dp(14),dp(14),dp(12),dp(14));return t;
            }
            @Override public View getDropDownView(int pos,View convert,android.view.ViewGroup parent){
                TextView t=text(getItem(pos),15,ink,false);t.setPadding(dp(14),dp(14),dp(14),dp(14));t.setBackgroundColor(surface);return t;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(adapter);
        int index=options.indexOf(selected);s.setSelection(index<0?0:index);s.setPopupBackgroundDrawable(shape(surface,border,9));
        return s;
    }
    private void savePreferences(){settings.edit().putBoolean("audio",audio).putString("video",videoQuality).putString("audioQuality",audioQuality).apply();}
    private void enqueue() {
        captureHome();
        if(EngineMaintenance.isUpdating()){toast("Wait for the engine update to finish");return;}
        List<String> urls=Rules.urls(draft);
        if(urls.isEmpty()){urlInput.setError("Enter at least one valid HTTPS URL");return;}
        if(urls.size()>20){toast("Add at most 20 links at once");return;}
        if(store.activeCount()+urls.size()>50){toast("Queue is full (50 downloads)");return;}
        if(!NetworkPolicy.canDownload(this)){toast("Wi-Fi only is enabled. Connect to Wi-Fi first.");return;}
        cancelPreview();
        savePreferences();
        Intent intent=new Intent(this,DownloadService.class).setAction(DownloadService.ADD)
            .putStringArrayListExtra("urls",new ArrayList<>(urls)).putExtra("audio",audio).putExtra("quality",audio?audioQuality:videoQuality);
        if(!sendService(intent))return;
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(urlInput.getWindowToken(),0);
        lastClipboard=String.join("\n",urls);draft="";page=1;render();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
            &&!settings.getBoolean("askedNotifications",false)){
            settings.edit().putBoolean("askedNotifications",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},42);
        }
    }
    private boolean sendService(Intent i){
        try {startForegroundService(i);return true;}catch(Exception e){toast("Unable to start download service: "+e.getClass().getSimpleName());return false;}
    }
    private void jobAction(String action,String id){
        if(DownloadService.RETRY.equals(action)&&EngineMaintenance.isUpdating()){toast("Wait for the engine update to finish");return;}
        if(DownloadService.RETRY.equals(action)&&!NetworkPolicy.canDownload(this)){toast("Connect to Wi-Fi first");return;}
        if(DownloadService.RETRY.equals(action)&&store.activeCount()>=50){toast("Queue is full");return;}
        sendService(new Intent(this,DownloadService.class).setAction(action).putExtra("id",id));
    }
    private void setupDownloads(){
        match(body,text("Downloads",29,ink,true));gap(body,10);
        EditText search=new EditText(this);search.setSingleLine(true);search.setTextSize(15);
        search.setTextColor(ink);search.setHintTextColor(muted);search.setHint("Search downloads");
        search.setBackground(shape(surface,border,14));search.setPadding(dp(14),dp(12),dp(14),dp(12));
        search.setText(historyQuery);match(body,search);gap(body,12);
        downloadList=column();match(body,downloadList);
        search.addTextChangedListener(watcher(q->{historyQuery=q;renderDownloads();}));
    }
    private void renderDownloads(){
        if(downloadList==null||page!=1)return;
        int y=scroll.getScrollY();downloadList.removeAllViews();
        match(downloadList,text(queueSummary(),14,muted,false));gap(downloadList,16);
        List<JobStore.Job> all=store.snapshot();
        List<JobStore.Job> filtered=new ArrayList<>();
        for(JobStore.Job j:all)if(DownloadPolicy.matches(historyQuery,j.name(),j.url(),j.format(),j.state()))filtered.add(j);
        if(!all.isEmpty()&&filtered.isEmpty()){match(downloadList,text("No matching downloads",15,muted,false));return;}
        if(all.isEmpty()){
            LinearLayout empty=card();match(downloadList,empty);match(empty,text("No downloads yet",18,ink,true));gap(empty,6);
            match(empty,text("Media you download will appear here.",14,muted,false));gap(empty,12);match(empty,button("Add a link",true,()->switchPage(0)));
        }else{
            List<JobStore.Job> active=new ArrayList<>(),history=new ArrayList<>();
            for(JobStore.Job j:filtered)if(j.active()||j.state().equals(JobStore.PAUSED))active.add(j);else history.add(j);
            Collections.reverse(history);
            if(!active.isEmpty()){match(downloadList,text("Queue",16,ink,true));gap(downloadList,8);for(JobStore.Job j:active)addJob(j);}
            if(!history.isEmpty()){gap(downloadList,4);match(downloadList,text("History",16,ink,true));gap(downloadList,8);for(JobStore.Job j:history)addJob(j);}
        }
        scroll.post(()->scroll.scrollTo(0,y));
    }
    private void addJob(JobStore.Job j){
        LinearLayout c=card();match(downloadList,c);
        String label=j.name().isEmpty()?Rules.host(j.url()):j.name();
        match(c,text(label,16,ink,true));gap(c,3);match(c,text(j.format()+"  ·  "+j.quality()+(j.bytes()>0?"  ·  "+String.format(Locale.US,"%.1f MB",j.bytes()/1048576.0):""),13,muted,false));gap(c,8);
        match(c,text(j.state(),14,j.state().equals(JobStore.COMPLETE)?good:blue,true));
        if(j.active()){
            ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);p.setMax(100);p.setIndeterminate(j.progress()<0);p.setProgress(Math.max(0,j.progress()));
            p.setProgressTintList(ColorStateList.valueOf(blue));p.setIndeterminateTintList(ColorStateList.valueOf(blue));match(c,p);
            if(j.progress()>=0)match(c,text(j.progress()+"% (current stage)",12,muted,false));
        }
        gap(c,6);
        TextView detail=text(j.state().equals(JobStore.FAILED)?DownloadPolicy.friendly(j.detail()):j.detail().isEmpty()?"No further details":j.detail(),12,muted,false);detail.setMaxLines(j.active()?3:4);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);match(c,detail);
        if(j.active()){
            if(j.state().equals(JobStore.RUNNING)||j.state().equals(JobStore.QUEUED)){
                gap(c,9);LinearLayout actions=row();
                if(!j.detail().startsWith("Processing"))weight(actions,button("Pause",false,()->jobAction(DownloadService.PAUSE,j.id())));
                weight(actions,button("Cancel",false,()->jobAction(DownloadService.CANCEL,j.id())));match(c,actions);
            }
        }else{
            gap(c,10);
            LinearLayout actions=row();
            if(j.state().equals(JobStore.COMPLETE)){
                weight(actions,button("Open",false,()->fileAction(j,false)));
                weight(actions,button("Share",false,()->fileAction(j,true)));
            }else if(j.retryable()){
                weight(actions,button(j.state().equals(JobStore.PAUSED)||j.state().equals(JobStore.INTERRUPTED)?"Resume":"Retry",false,()->jobAction(DownloadService.RETRY,j.id())));
                if(j.state().equals(JobStore.PAUSED))weight(actions,button("Cancel",false,()->jobAction(DownloadService.CANCEL,j.id())));
            }
            weight(actions,button("Remove",false,()->new AlertDialog.Builder(this).setTitle("Remove history entry?")
                .setMessage("The downloaded file (if any) will remain on your phone.").setNegativeButton("Cancel",null)
                .setPositiveButton("Remove",(d,w)->{store.remove(j.id());renderDownloads();}).show()));
            match(c,actions);
            if(j.state().equals(JobStore.FAILED)){
                gap(c,7);match(c,button("View technical details",false,()->new AlertDialog.Builder(this)
                    .setTitle("Technical details").setMessage(j.detail()).setPositiveButton("OK",null).show()));
            }
        }
        gap(downloadList,10);
    }
    private void fileAction(JobStore.Job j,boolean share){
        try{
            Uri uri=Uri.parse(j.uri());String mime=j.audio()?"audio/mpeg":"video/mp4";
            Intent i=new Intent(share?Intent.ACTION_SEND:Intent.ACTION_VIEW);
            if(share)i.setType(mime).putExtra(Intent.EXTRA_STREAM,uri);else i.setDataAndType(uri,mime);
            i.setClipData(ClipData.newRawUri(j.name(),uri));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i,share?"Share media":"Open media"));
        }catch(Exception e){toast("File unavailable or no compatible app installed");}
    }
    private void settingToggle(LinearLayout card,String title,String detail,String key,boolean fallback){
        Switch toggle=new Switch(this);toggle.setText(title);toggle.setTextColor(ink);toggle.setTextSize(15);
        toggle.setChecked(settings.getBoolean(key,fallback));toggle.setMinimumHeight(dp(48));match(card,toggle);
        if(!detail.isEmpty())match(card,text(detail,12,muted,false));gap(card,6);
        toggle.setOnCheckedChangeListener((v,checked)->{
            settings.edit().putBoolean(key,checked).apply();
            if(key.equals("dynamicColors"))render();
        });
    }
    private void selectSetting(LinearLayout card,String label,List<String> options,String selected,java.util.function.Consumer<String> change){
        match(card,text(label,13,muted,false));gap(card,5);
        Spinner select=spinner(options,selected);match(card,select);gap(card,10);
        String[] last={selected};
        select.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onNothingSelected(AdapterView<?> p){}
            @Override public void onItemSelected(AdapterView<?> p,View v,int pos,long id){
                String value=options.get(pos);if(!last[0].equals(value)){last[0]=value;change.accept(value);}
            }
        });
    }
    private void syncSplashTheme(){
        if(Build.VERSION.SDK_INT<31)return;
        String theme=settings.getString("theme","System");
        if(!theme.equals(settings.getString("appliedSplashTheme","System"))){
            settings.edit().putString("appliedSplashTheme",theme).apply();
            try{getSystemService(UiModeManager.class).setApplicationNightMode(theme.equals("Dark")?UiModeManager.MODE_NIGHT_YES:
                theme.equals("Light")?UiModeManager.MODE_NIGHT_NO:UiModeManager.MODE_NIGHT_AUTO);}
            catch(Exception ignored){}
        }
    }
    private void chooseFolder(){
        if(store.activeCount()>0){toast("Finish active downloads before changing the destination");return;}
        try{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
            startActivityForResult(i,PICK_FOLDER);
        }catch(Exception e){toast("No compatible folder picker available");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK_FOLDER||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())||!DocumentsContract.isTreeUri(uri)){toast("Invalid folder");return;}
        if(store.activeCount()>0){toast("Finish active downloads before changing the destination");return;}
        try{
            int flags=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if((flags&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0)throw new SecurityException("No write access");
            getContentResolver().takePersistableUriPermission(uri,flags);
            settings.edit().putString(StorageDestination.KEY,uri.toString()).apply();
            toast("Download folder updated");if(page==2)render();
        }catch(Exception e){toast("Cannot keep access to that folder. Choose a different folder.");}
    }
    private void openWebsite(String address){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(address)));}catch(Exception e){toast("No browser available");}
    }
    private void showLongText(String title,String message){
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("OK",null).show();
    }
    private void showNotices(){
        try(InputStream in=getAssets().open("THIRD_PARTY_NOTICES.md")){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            showLongText("Open-source notices",new String(out.toByteArray(),StandardCharsets.UTF_8));
        }catch(Exception e){toast("Unable to open notices");}
    }
    private void showLicense(){
        try(InputStream in=getAssets().open("QIFY_LICENSE.txt")){
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            showLongText("QIFY source license",new String(out.toByteArray(),StandardCharsets.UTF_8));
        }catch(Exception e){toast("Unable to open license");}
    }
    private void renderSettings(){
        match(body,text("Settings",29,ink,true));gap(body,16);
        LinearLayout general=card();match(body,general);match(general,text("General",18,ink,true));gap(general,12);
        settingToggle(general,"Detect copied links","Only when QIFY is visible and the link field is empty.", "autoClipboard",true);
        settingToggle(general,"Wi-Fi only","Pause network downloads when Wi-Fi is lost. Tap Resume after reconnecting.", "wifiOnly",false);
        settingToggle(general,"Automatic retry","Retry temporary network failures once, after the engine's own retries.", "autoRetry",true);
        gap(body,14);LinearLayout storage=card();match(body,storage);
        match(storage,text("Download folder",18,ink,true));gap(storage,8);match(storage,text(StorageDestination.label(this),14,ink,false));gap(storage,5);
        match(storage,text("Temporary and paused media stay in private storage. Choose a local folder to keep completed files on your phone.",13,muted,false));gap(storage,12);
        match(storage,button("Choose folder",false,this::chooseFolder));
        if(!StorageDestination.folder(this).isEmpty()){gap(storage,6);match(storage,button("Use default Downloads folder",false,()->{
            if(store.activeCount()>0){toast("Finish active downloads before changing the destination");return;}
            settings.edit().remove(StorageDestination.KEY).apply();render();
        }));}
        gap(storage,10);match(storage,button("Clear download history",false,()->new AlertDialog.Builder(this).setTitle("Clear non-running entries?")
            .setMessage("Saved media remain. Paused and unsuccessful entries and their temporary files will be removed.")
            .setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{store.clearHistory();toast("History cleared");}).show()));
        gap(body,14);LinearLayout appearance=card();match(body,appearance);match(appearance,text("Appearance",18,ink,true));gap(appearance,10);
        selectSetting(appearance,"Theme",Arrays.asList("System","Light","Dark"),settings.getString("theme","System"),value->{
            settings.edit().putString("theme",value).apply();syncSplashTheme();render();
        });
        if(Build.VERSION.SDK_INT>=31)settingToggle(appearance,"Wallpaper colors","Use Android's dynamic colors for the interface.", "dynamicColors",false);
        gap(body,14);LinearLayout engine=card();match(body,engine);
        match(engine,text("Download engine",18,ink,true));gap(engine,8);
        match(engine,text("yt-dlp "+EngineMaintenance.installedVersion(this)+" · FFmpeg",14,ink,false));gap(engine,5);
        match(engine,text("Engine updates connect directly to upstream GitHub.",13,muted,false));gap(engine,12);
        match(engine,button(EngineMaintenance.isUpdating()?"Updating…":"Update engine now",false,()->{
            if(EngineMaintenance.isUpdating()){toast("Update already running");return;}
            if(previewBusy){toast("Wait for the preview to finish");return;}
            new AlertDialog.Builder(this).setTitle("Update yt-dlp?")
              .setMessage("Download and install the latest stable engine from upstream GitHub. Keep QIFY Downloader open until it finishes.")
              .setNegativeButton("Cancel",null).setPositiveButton("Update",(d,w)->startEngineUpdate()).show();
        }));
        gap(engine,8);match(engine,button("Check app and engine updates",false,()->checkUpdates(true)));
        gap(body,14);LinearLayout about=card();match(body,about);match(about,text("About",18,ink,true));gap(about,8);
        match(about,text("QIFY Downloader "+BuildConfig.VERSION_NAME,15,ink,true));
        match(about,text("Developed by Deep",13,muted,false));gap(about,8);
        match(about,button("GitHub source and releases",false,()->openWebsite("https://github.com/"+ReleaseChecker.APP_REPO)));
        gap(about,6);match(about,button("Open qify.site",false,()->openWebsite("https://qify.site")));
        gap(about,6);match(about,button("Privacy",false,()->showLongText("Privacy",
            "QIFY has no app account, analytics or QIFY download backend. Links, settings, and download history are stored locally. "
            +"The engine contacts the chosen media website and its media hosts for preview and downloads. Update checks contact GitHub directly. "
            +"The clipboard is checked only when QIFY is focused and the link field is empty, if enabled. "
            +"Completed downloads are saved to Android Downloads or the folder you select; a cloud-backed folder provider may sync files. "
            +"Clear history in Settings to remove finished entries. Android app storage can be cleared in system Settings. "
            +"Only download media you have permission to save.")));
        gap(about,6);match(about,button("Open-source notices",false,this::showNotices));
        gap(about,6);match(about,button("QIFY source license",false,this::showLicense));
    }
}
