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
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private JobStore store;
    private SharedPreferences settings;
    private LinearLayout root, body, nav, downloadList;
    private ScrollView scroll;
    private TextView homeStatus;
    private EditText urlInput;
    private Spinner qualities;
    private CheckBox permission;
    private boolean dark, audio, authorized;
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
                else if(page==0&&homeStatus!=null) homeStatus.setText(queueSummary());
            }
            handler.postDelayed(this,800);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        settings=getSharedPreferences("settings",MODE_PRIVATE);
        store=JobStore.get(this);
        audio=settings.getBoolean("audio",false);
        videoQuality=settings.getString("video","1080p");
        audioQuality=settings.getString("audioQuality","192 kbps");
        if(state!=null) {
            draft=state.getString("draft","");
            authorized=state.getBoolean("authorized");
            audio=state.getBoolean("audio",audio);
            page=state.getInt("page");
        }
        readIntent(getIntent());
        render();
    }
    @Override public void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent); captureHome(); readIntent(intent); render();
    }
    private void readIntent(Intent intent) {
        if(intent==null)return;
        if(Intent.ACTION_SEND.equals(intent.getAction())) {
            CharSequence text=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            List<String> urls=Rules.urls(text==null?"":text.toString());
            if(!urls.isEmpty()) {draft=String.join("\n",urls); page=0; authorized=false;}
            else toast("No HTTPS media link found");
        } else if(intent.getBooleanExtra("downloads",false)) page=1;
    }
    @Override protected void onResume(){super.onResume();revision=-1;handler.removeCallbacks(refresh);handler.post(refresh);}
    @Override protected void onPause(){captureHome();handler.removeCallbacks(refresh);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){captureHome();b.putString("draft",draft);b.putBoolean("authorized",authorized);b.putBoolean("audio",audio);b.putInt("page",page);super.onSaveInstanceState(b);}
    private void palette() {
        String theme=settings.getString("theme","System");
        dark=theme.equals("Dark")||(theme.equals("System")&&(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        bg=color(dark?"#11151C":"#F5F7FA");surface=color(dark?"#1C232D":"#FFFFFF");
        ink=color(dark?"#F2F5F9":"#17202E");muted=color(dark?"#AAB7CA":"#546378");
        border=color(dark?"#354154":"#DCE2EB");blue=color(dark?"#80AAFF":"#125BCF");
        soft=color(dark?"#263954":"#E8F0FF");good=color(dark?"#7FD6A7":"#176C43");
    }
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
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(color("#334D8FFF")),shape(primary?color("#1267EA"):soft,0,12),null));
        v.setClickable(true);v.setFocusable(true);v.setOnClickListener(x->run.run());return v;
    }
    private void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    private void captureHome() {
        if(page==0&&urlInput!=null) {
            draft=urlInput.getText().toString();authorized=permission!=null&&permission.isChecked();
            if(qualities!=null&&qualities.getSelectedItem()!=null) {
                if(audio)audioQuality=qualities.getSelectedItem().toString();else videoQuality=qualities.getSelectedItem().toString();
            }
        }
    }
    private void switchPage(int index){captureHome();page=index;render();}
    private void render() {
        palette();
        if(dark)setTheme(android.R.style.Theme_Material_NoActionBar);else setTheme(R.style.AppTheme);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(surface);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root=column();root.setBackgroundColor(bg);root.setFitsSystemWindows(true);
        root.setFocusableInTouchMode(true);
        setContentView(root);
        LinearLayout header=row();header.setPadding(dp(20),dp(10),dp(20),dp(12));
        ImageView icon=new ImageView(this);icon.setImageResource(R.drawable.ic_qify);icon.setClipToOutline(true);icon.setBackground(shape(color("#1267EA"),0,11));
        header.addView(icon,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout title=column();title.setPadding(dp(12),0,0,0);weight(header,title);
        match(title,text("QIFY Downloader",20,ink,true));match(title,text("On-device media downloads",12,muted,false));
        root.addView(header);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        body=column();body.setPadding(dp(20),dp(8),dp(20),dp(22));scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        urlInput=null;qualities=null;permission=null;homeStatus=null;
        if(page==0)renderHome();else if(page==1){downloadList=body;renderDownloads();}else renderSettings();
        nav=row();nav.setBackgroundColor(surface);nav.setPadding(dp(10),dp(7),dp(10),dp(7));
        String[] labels={"Home","Downloads","Settings"};
        for(int i=0;i<3;i++){
            final int target=i;TextView tab=text(labels[i],14,page==i?blue:muted,page==i);
            tab.setGravity(Gravity.CENTER);tab.setMinHeight(dp(48));tab.setBackground(shape(page==i?soft:surface,0,12));
            tab.setContentDescription(labels[i]+(page==i?", selected":""));tab.setFocusable(true);
            tab.setOnClickListener(v->switchPage(target));weight(nav,tab);
        }
        root.addView(nav,new LinearLayout.LayoutParams(-1,-2));
        root.requestFocus();
    }

    private String queueSummary() {
        int active=store.activeCount();long done=store.snapshot().stream().filter(j->j.state().equals(JobStore.COMPLETE)).count();
        return active+" active  ·  "+done+" completed";
    }
    private void renderHome() {
        match(body,text("New download",29,ink,true));gap(body,4);
        match(body,text("Add a link and choose the output format.",15,muted,false));gap(body,20);
        LinearLayout c=card();match(body,c);
        LinearLayout linkRow=row();weight(linkRow,text("Media links",16,ink,true));linkRow.addView(button("Paste",false,()->{
            ClipboardManager clipboard=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            ClipData data=clipboard.getPrimaryClip();
            if(data==null||data.getItemCount()==0){toast("Clipboard is empty");return;}
            CharSequence content=data.getItemAt(0).coerceToText(this);
            if(content!=null&&!Rules.urls(content.toString()).isEmpty()){
                urlInput.setText(String.join("\n",Rules.urls(content.toString())));urlInput.setSelection(urlInput.length());
            }else toast("No HTTPS links found");
        }));match(c,linkRow);gap(c,8);
        urlInput=new EditText(this);urlInput.setTextColor(ink);urlInput.setHintTextColor(muted);urlInput.setTextSize(15);
        urlInput.setHint("https://…\nOne or more HTTPS URLs");urlInput.setText(draft);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(false);urlInput.setGravity(Gravity.TOP|Gravity.START);urlInput.setMinLines(3);urlInput.setMaxLines(6);
        urlInput.setPadding(dp(14),dp(13),dp(14),dp(13));urlInput.setBackground(shape(bg,border,12));match(c,urlInput);gap(c,16);
        match(c,text("Format",16,ink,true));gap(c,8);
        LinearLayout modes=row();weight(modes,mode("MP4 · Video",!audio,false));View space=new View(this);modes.addView(space,new LinearLayout.LayoutParams(dp(8),1));weight(modes,mode("MP3 · Audio",audio,true));match(c,modes);gap(c,16);
        match(c,text(audio?"Audio bitrate":"Maximum video resolution",16,ink,true));gap(c,7);
        qualities=spinner(audio?Rules.AUDIO:Rules.VIDEO,audio?audioQuality:videoQuality);
        qualities.setContentDescription("Output quality");match(c,qualities);gap(c,3);
        match(c,text(audio?"Bitrate does not improve the original source quality.":"Uses the best available format up to the selected resolution.",12,muted,false));gap(c,12);
        permission=new CheckBox(this);permission.setText("I own this media or have permission to download it.");permission.setTextSize(13);permission.setTextColor(ink);permission.setButtonTintList(ColorStateList.valueOf(blue));permission.setChecked(authorized);match(c,permission);gap(c,10);
        match(c,button("Download",true,this::enqueue));
        gap(body,16);LinearLayout status=card();match(body,status);
        match(status,text("Download queue",16,ink,true));gap(status,6);
        homeStatus=text(queueSummary(),14,muted,false);match(status,homeStatus);gap(status,8);
        match(status,button("View downloads",false,()->switchPage(1)));
        gap(body,12);match(body,text("Files are saved to Downloads / QIFY Downloader.",12,muted,false));
    }
    private TextView mode(String title,boolean selected,boolean newAudio){
        TextView t=button(title,selected,()->{captureHome();audio=newAudio;savePreferences();render();});return t;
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
        if(!authorized){toast("Confirm your permission before downloading");return;}
        savePreferences();
        Intent intent=new Intent(this,DownloadService.class).setAction(DownloadService.ADD)
            .putStringArrayListExtra("urls",new ArrayList<>(urls)).putExtra("audio",audio).putExtra("quality",audio?audioQuality:videoQuality);
        if(!sendService(intent))return;
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(urlInput.getWindowToken(),0);
        draft="";authorized=false;page=1;render();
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
        sendService(new Intent(this,DownloadService.class).setAction(action).putExtra("id",id));
    }
    private void renderDownloads(){
        if(downloadList==null||page!=1)return;
        int y=scroll.getScrollY();downloadList.removeAllViews();
        match(downloadList,text("Downloads",29,ink,true));gap(downloadList,4);match(downloadList,text(queueSummary(),14,muted,false));gap(downloadList,16);
        List<JobStore.Job> all=store.snapshot();
        if(all.isEmpty()){
            LinearLayout empty=card();match(downloadList,empty);match(empty,text("No downloads yet",18,ink,true));gap(empty,6);
            match(empty,text("Media you download will appear here.",14,muted,false));gap(empty,12);match(empty,button("Add a link",true,()->switchPage(0)));
        }else{
            List<JobStore.Job> active=new ArrayList<>(),history=new ArrayList<>();
            for(JobStore.Job j:all)if(j.active())active.add(j);else history.add(j);
            Collections.reverse(history);
            if(!active.isEmpty()){match(downloadList,text("In progress",16,ink,true));gap(downloadList,8);for(JobStore.Job j:active)addJob(j);}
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
        TextView detail=text(j.detail().isEmpty()?"No further details":j.detail(),12,muted,false);detail.setMaxLines(j.active()?3:4);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);match(c,detail);
        if(j.active()){
            if(j.state().equals(JobStore.RUNNING)||j.state().equals(JobStore.QUEUED)){gap(c,9);match(c,button("Cancel",false,()->jobAction(DownloadService.CANCEL,j.id())));}
        }else{
            gap(c,10);
            LinearLayout actions=row();
            if(j.state().equals(JobStore.COMPLETE)){
                weight(actions,button("Open",false,()->fileAction(j,false)));
                weight(actions,button("Share",false,()->fileAction(j,true)));
            }else if(j.retryable()){
                weight(actions,button("Retry",false,()->jobAction(DownloadService.RETRY,j.id())));
                weight(actions,button("Details",false,()->new AlertDialog.Builder(this).setTitle(j.state()).setMessage(j.detail()).setPositiveButton("OK",null).show()));
            }
            weight(actions,button("Remove",false,()->new AlertDialog.Builder(this).setTitle("Remove history entry?")
                .setMessage("The downloaded file (if any) will remain on your phone.").setNegativeButton("Cancel",null)
                .setPositiveButton("Remove",(d,w)->{store.remove(j.id());renderDownloads();}).show()));
            match(c,actions);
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
    private void renderSettings() {
        match(body,text("Settings",29,ink,true));gap(body,18);
        LinearLayout c=card();match(body,c);match(c,text("Appearance",18,ink,true));gap(c,9);
        Spinner theme=spinner(Arrays.asList("System","Light","Dark"),settings.getString("theme","System"));match(c,theme);
        theme.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onNothingSelected(AdapterView<?> parent){}
            @Override public void onItemSelected(AdapterView<?> parent,View view,int pos,long id){
                String next=theme.getSelectedItem().toString();
                if(!next.equals(settings.getString("theme","System"))){settings.edit().putString("theme",next).apply();render();}
            }
        });
        gap(body,14);LinearLayout storage=card();match(body,storage);
        match(storage,text("Storage",18,ink,true));gap(storage,8);match(storage,text("Downloads / QIFY Downloader",14,ink,false));gap(storage,5);
        match(storage,text("Temporary media is processed in private app storage. Completed files are saved to shared Downloads.",13,muted,false));gap(storage,12);
        match(storage,button("Clear download history",false,()->new AlertDialog.Builder(this).setTitle("Clear finished entries?")
            .setMessage("Your saved files and active downloads will not be deleted.").setNegativeButton("Cancel",null)
            .setPositiveButton("Clear",(d,w)->{store.clearHistory();toast("History cleared");}).show()));
        gap(body,14);LinearLayout engine=card();match(body,engine);
        match(engine,text("Download engine",18,ink,true));gap(engine,8);
        match(engine,text("yt-dlp "+settings.getString("engineVersion","2025.11.12 (bundled)")+" · FFmpeg",14,ink,false));gap(engine,5);
        match(engine,text("Supported sites change frequently. Updates connect directly to the upstream GitHub release.",13,muted,false));gap(engine,12);
        match(engine,button(EngineMaintenance.isUpdating()?"Updating…":"Check for engine update",false,()->{
            if(EngineMaintenance.isUpdating()){toast("Update already running");return;}
            new AlertDialog.Builder(this).setTitle("Update yt-dlp?")
              .setMessage("Download and install the latest stable engine from upstream GitHub. Keep QIFY Downloader open until it finishes.")
              .setNegativeButton("Cancel",null).setPositiveButton("Update",(d,w)->{
                boolean started=EngineMaintenance.update(this,msg->{
                    if(!isFinishing()&&!isDestroyed()){if(page==2)render();new AlertDialog.Builder(this).setTitle("Engine update").setMessage(msg).setPositiveButton("OK",null).show();}
                });
                if(started)render();else toast("Finish active downloads before updating");
              }).show();
        }));
        gap(body,14);LinearLayout about=card();match(body,about);match(about,text("About QIFY Downloader",18,ink,true));gap(about,8);
        match(about,text("Version 1.0.0 · Android",14,ink,false));gap(about,8);
        match(about,text("Download engine: yt-dlp + FFmpeg\nNo QIFY backend, login, ads or analytics.\nOnly download media you have the right to save.",13,muted,false));
        gap(about,12);match(about,button("Open qify.site",false,()->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://qify.site")));}catch(Exception e){toast("No browser available");}
        }));
    }
}
