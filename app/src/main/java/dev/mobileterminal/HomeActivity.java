package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;

public class HomeActivity extends Activity {
    private Prefs prefs;
    private final ArrayList<Entry> all=new ArrayList<>(), shown=new ArrayList<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final android.util.LruCache<String,Drawable> icons=new android.util.LruCache<>(80);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Set<String> pins;
    private EditText search;
    private TextView count,clock,date;
    private TextView resources;
    private ResourceMonitor.Loop monitor;
    private BaseAdapter adapter;
    private int generation;
    private boolean unlocked;
    private static class Entry {
        String name,id,glyph; Intent intent;
        Entry(String n,String i,String g,Intent in) { name=n;id=i;glyph=g;intent=in; }
    }
    private final Runnable tick=new Runnable() { public void run() {
        if(clock!=null) {
            clock.setText(new SimpleDateFormat("HH:mm",Locale.getDefault()).format(new Date()));
         date.setText(new SimpleDateFormat("EEE, dd MMM / yyyy",prefs.ru()?new Locale("ru"):Locale.ENGLISH).format(new Date()));
        }
        handler.postDelayed(this,60000-System.currentTimeMillis()%60000);
    }};
    private final BroadcastReceiver packages=new BroadcastReceiver(){ public void onReceive(Context c,Intent i){icons.evictAll();load();} };
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        unlocked=Activation.ready(this);
        if(!unlocked){new Activation(this,worker);return;}
        // A system force-stop can remove even persisted jobs. Do not reset an existing timer.
        if(Updates.prefs(this).getBoolean("daily",false)&&getSystemService(android.app.job.JobScheduler.class).getPendingJob(701)==null){
            try{UpdateJob.schedule(this,true);}catch(Exception e){Ui.toast(this,Prefs.get(this).t("Проверь расписание обновлений","Check the update schedule"));}
        }
        IntentFilter f=new IntentFilter(); f.addAction(Intent.ACTION_PACKAGE_ADDED);f.addAction(Intent.ACTION_PACKAGE_REMOVED);f.addAction(Intent.ACTION_PACKAGE_CHANGED);f.addDataScheme("package");if(Build.VERSION.SDK_INT>=33)registerReceiver(packages,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(packages,f);
    }
    @Override protected void onResume(){super.onResume();if(!unlocked){if(Activation.ready(this))recreate();return;}
        if(Build.VERSION.SDK_INT>=33&&Updates.prefs(this).getBoolean("daily",false)&&!getPreferences(0).getBoolean("askedUpdateNotifications",false)){
            getPreferences(0).edit().putBoolean("askedUpdateNotifications",true).apply();
            if(checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},701);
        }
        render();load();handler.removeCallbacks(tick);tick.run();monitor=new ResourceMonitor.Loop(this,5000,s->{
        resources.setText(prefs.t("RAM доступно ","RAM available ")+ResourceMonitor.bytes(s.available)+" / "+ResourceMonitor.bytes(s.total)+"\n"+"UI PSS "+ResourceMonitor.bytes(s.pss)+(prefs.json.optBoolean("eco")?" · ECO":" · CPU "+ResourceMonitor.percent(s.appCpu))+"\n"+prefs.t("[ монитор ресурсов → ]","[ resource monitor → ]"));
        if(prefs.json.optBoolean("eco"))monitor.stop();
    });monitor.start();}
    @Override protected void onPause(){handler.removeCallbacks(tick);if(monitor!=null)monitor.stop();super.onPause();}
    private void render(){
        prefs=Prefs.get(this); pins=new HashSet<>(getPreferences(0).getStringSet("pins",Collections.emptySet()));
        LinearLayout root=Ui.column(this);Ui.insets(root);root.setBackground(new HomeWallpaper(this,prefs));
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView logo=Ui.text(this,"[ mobile / terminal ]",13,prefs.accent());header.addView(logo,new LinearLayout.LayoutParams(0,-2,1));
        TextView phone=Ui.text(this,"[sys]",13,prefs.accent());phone.setContentDescription(prefs.t("Телефон и уведомления","Phone and notifications"));phone.setPadding(10,20,10,20);phone.setOnClickListener(v->Ui.open(this,PhoneActivity.class));header.addView(phone);
        TextView settings=Ui.text(this,"[cfg]",13,Ui.TEXT);settings.setContentDescription(prefs.t("Настройки","Settings"));settings.setPadding(Ui.dp(this,10),Ui.dp(this,10),0,Ui.dp(this,10));settings.setOnClickListener(v->Ui.open(this,SettingsActivity.class));header.addView(settings);root.addView(header);
        LinearLayout dashboard=new LinearLayout(this);
        LinearLayout time=Ui.panel(this);time.addView(Ui.text(this,"local / "+(prefs.ru()?"время":"time"),10,prefs.accent()));
        clock=Ui.text(this,"",34,Ui.TEXT);time.addView(clock);
        date=Ui.text(this,"",10,Ui.MUTED);time.addView(date);
        int sessions=TerminalSessions.INSTANCE.list().size();TextView shell=Ui.text(this,"\n"+(sessions==0?"shell: idle":"shell: "+sessions+" / 4"),11,prefs.accent());time.addView(shell);time.setOnClickListener(v->Ui.open(this,TerminalActivity.class));
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-1,1);left.setMargins(0,0,Ui.dp(this,5),0);dashboard.addView(time,left);
        LinearLayout system=Ui.panel(this);system.addView(Ui.text(this,"mobile@"+Build.MODEL.toLowerCase(Locale.ROOT).replace(' ','-'),11,prefs.accent()));
        ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(memory);
        String ram=String.format(Locale.ROOT,"%.1f / %.1f GiB",memory.availMem/1073741824d,memory.totalMem/1073741824d);
        String linux="?";
        try{linux=TerminalSessions.INSTANCE.linuxActive()?TerminalSessions.INSTANCE.linuxState().name():RootfsStore.prepared(getFilesDir(),RootfsCatalog.forAbi(Build.SUPPORTED_ABIS[0]))?"Debian 12":prefs.t("не установлен","not installed");}catch(Exception ignored){}
        system.addView(Ui.text(this,"os     Android "+Build.VERSION.RELEASE+"\narch   "+Build.SUPPORTED_ABIS[0]+"\nram    "+ram+"\nshell  /system/bin/sh\nlinux  "+linux,10,Ui.TEXT));
        system.setOnClickListener(v->Ui.open(this,RuntimeActivity.class));dashboard.addView(system,new LinearLayout.LayoutParams(0,-1,1.35f));root.addView(dashboard,new LinearLayout.LayoutParams(-1,Ui.dp(this,132*prefs.json.optInt("fontScale",100)/100f)));
        resources=Ui.text(this,prefs.t("Монитор ресурсов…","Resource monitor…"),10,prefs.accent());resources.setPadding(Ui.dp(this,6),Ui.dp(this,5),Ui.dp(this,6),Ui.dp(this,5));resources.setBackground(Ui.shape(this,Ui.PANEL,0));resources.setOnClickListener(v->Ui.open(this,MonitorActivity.class));root.addView(resources,new LinearLayout.LayoutParams(-1,-2));
        count=Ui.text(this,"…",10,Ui.MUTED);count.setPadding(0,Ui.dp(this,10),0,Ui.dp(this,7));root.addView(count);
        GridView grid=new GridView(this);grid.setNumColumns(prefs.json.optInt("columns",4));grid.setVerticalSpacing(Ui.dp(this,4));grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);grid.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        adapter=new BaseAdapter(){
            public int getCount(){return shown.size();}public Object getItem(int p){return shown.get(p);}public long getItemId(int p){return p;}
            public View getView(int pos,View recycled,ViewGroup parent){
                Entry e=shown.get(pos);LinearLayout tile=new LinearLayout(HomeActivity.this);tile.setOrientation(1);tile.setGravity(Gravity.CENTER);tile.setPadding(2,Ui.dp(HomeActivity.this,9),2,0);
                int size=Ui.dp(HomeActivity.this,34);
                if(e.glyph!=null){TextView icon=Ui.text(HomeActivity.this,e.glyph,18,prefs.accent());icon.setGravity(Gravity.CENTER);icon.setBackground(Ui.shape(HomeActivity.this,Ui.PANEL,0));tile.addView(icon,new LinearLayout.LayoutParams(size,size));}
                else{ImageView icon=new ImageView(HomeActivity.this);Drawable d=icons.get(e.id);if(d==null)try{d=getPackageManager().getActivityIcon(e.intent.getComponent());icons.put(e.id,d);}catch(Exception ignored){}icon.setImageDrawable(d);tile.addView(icon,new LinearLayout.LayoutParams(size,size));}
                TextView name=Ui.text(HomeActivity.this,(pins.contains(e.id)?"* ":"")+e.name,10,Ui.TEXT);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);name.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);name.setPadding(0,Ui.dp(HomeActivity.this,6),0,0);tile.addView(name,new LinearLayout.LayoutParams(-1,Ui.dp(HomeActivity.this,31)));return tile;
            }
        };grid.setAdapter(adapter);
        grid.setOnItemClickListener((a,v,p,id)->{try{startActivity(shown.get(p).intent);}catch(Exception e){Ui.error(this,e);}});
        grid.setOnItemLongClickListener((a,v,p,id)->{Entry e=shown.get(p);String[] choices=e.glyph==null?new String[]{prefs.t("Закрепить / открепить","Pin / unpin"),prefs.t("О приложении","App info")}:new String[]{prefs.t("Закрепить / открепить","Pin / unpin")};new AlertDialog.Builder(this).setTitle(e.name).setItems(choices,(d,n)->{if(n==0){if(!pins.add(e.id))pins.remove(e.id);getPreferences(0).edit().putStringSet("pins",new HashSet<>(pins)).apply();filter();}else startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+e.intent.getComponent().getPackageName())));}).show();return true;});
        root.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        search=Ui.edit(this,prefs.t(">_ поиск приложений…",">_ search apps…"));search.setSingleLine(true);search.setInputType( android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void afterTextChanged(Editable e){}public void onTextChanged(CharSequence s,int st,int b,int c){filter();}});
        search.setOnEditorActionListener((v,a,event)->{if(shown.size()==1){try{startActivity(shown.get(0).intent);}catch(Exception e){Ui.error(this,e);}return true;}return false;});root.addView(search,new LinearLayout.LayoutParams(-1,Ui.dp(this,42)));root.setFocusableInTouchMode(true);root.requestFocus();setContentView(root);
    }
    private void load(){
        final int token=++generation;
        worker.execute(()->{
            ArrayList<Entry> entries=new ArrayList<>();
            for(ResolveInfo r:getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
                ActivityInfo a=r.activityInfo;if(a.packageName.equals(getPackageName()))continue;
                Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(a.packageName,a.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                entries.add(new Entry(r.loadLabel(getPackageManager()).toString(),a.packageName+"/"+a.name,null,i));
            }
            runOnUiThread(()->{if(isDestroyed()||token!=generation)return;all.clear();
                all.add(new Entry(prefs.t("Консоль","Console"),"console",">_",new Intent(this,ConsoleActivity.class)));
                all.add(new Entry(prefs.t("Терминал","Terminal"),"terminal","$_",new Intent(this,TerminalActivity.class)));
                all.add(new Entry(prefs.t("Проекты","Projects"),"projects","▦",new Intent(this,ProjectsActivity.class)));
                all.add(new Entry("Linux","linux","◇",new Intent(this,RuntimeActivity.class)));
                all.add(new Entry("MOTE Link","link","⇄",new Intent(this,LinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)));
                all.add(new Entry(prefs.t("Сессии","Sessions"),"sessions","≡",new Intent(this,SessionsActivity.class)));
                all.add(new Entry(prefs.t("Модули","Modules"),"modules","+",new Intent(this,ModulesActivity.class)));
                for(String project:getSharedPreferences("widgets",0).getStringSet("projects",Collections.emptySet()))entries.add(new Entry(project,"web/"+project,"</>",new Intent(this,PreviewActivity.class).putExtra("project",project).putExtra("confirm",true)));
                all.add(new Entry(prefs.t("Монитор ресурсов","Resource monitor"),"monitor","▥",new Intent(this,MonitorActivity.class)));
                all.add(new Entry(prefs.t("Настройки","Settings"),"settings","⚙",new Intent(this,SettingsActivity.class)));
                all.addAll(entries);filter();});
        });
    }
    private void filter(){if(search==null)return;String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);shown.clear();for(Entry e:all)if(e.name.toLowerCase(Locale.ROOT).contains(q))shown.add(e);Collator c=Collator.getInstance(prefs.ru()?new Locale("ru"):Locale.ENGLISH);Collections.sort(shown,(a,b)->{int p=Boolean.compare(pins.contains(b.id),pins.contains(a.id));if(p!=0)return p;if((a.glyph!=null)!=(b.glyph!=null))return a.glyph!=null?-1:1;return c.compare(a.name,b.name);});count.setText(prefs.t("ПРИЛОЖЕНИЯ / ","APPLICATIONS / ")+shown.size()+prefs.t("  ·  удерживай значок","  ·  hold an icon"));adapter.notifyDataSetChanged();}
    @Override public void onBackPressed(){if(!unlocked){finish();return;}if(search.length()>0)search.setText("");else{search.clearFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);}}
    @Override protected void onDestroy(){generation++;handler.removeCallbacks(tick);if(unlocked)unregisterReceiver(packages);worker.shutdownNow();icons.evictAll();super.onDestroy();}
}
