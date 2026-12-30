package dev.mobileterminal;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;

public final class HomeActivity extends Activity {
    private static final class Entry {
        final String name,id;final Intent intent;final boolean local;
        Entry(String name,String id,Intent intent,boolean local){this.name=name;this.id=id;this.intent=intent;this.local=local;}
    }
    private final ArrayList<Entry> all=new ArrayList<>(),shown=new ArrayList<>(),desktop=new ArrayList<>();
    private final ArrayList<String> dock=new ArrayList<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final android.util.LruCache<String,Drawable.ConstantState> icons=new android.util.LruCache<>(64);
    private Prefs p;
    private Set<String> pins;
    private HomeMeter memory,battery;
    private LinearLayout home,drawer,shortcuts,bar;
    private EditText search;
    private GridView grid;
    private BaseAdapter adapter;
    private ResourceMonitor.Loop monitor;
    private int generation,page,capacity,columns;
    private boolean unlocked,drag,canDismiss;
    private float x,y;
    private final BroadcastReceiver packages=new BroadcastReceiver(){public void onReceive(Context c,Intent i){icons.evictAll();if(hasWindowFocus())load();}};
    private int dp(int size){return Ui.dp(this,size);}
    private LinearLayout.LayoutParams box(int w,int h){return new LinearLayout.LayoutParams(w,h);}
    private LinearLayout.LayoutParams stretch(){return new LinearLayout.LayoutParams(0,-2,1);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);unlocked=Activation.ready(this);
        if(!unlocked){new Activation(this,worker);return;}
        if(Updates.prefs(this).getBoolean("daily",false)&&getSystemService(android.app.job.JobScheduler.class).getPendingJob(701)==null){
            try{UpdateJob.schedule(this,true);}catch(Exception e){Ui.toast(this,Prefs.get(this).t("Проверь расписание обновлений","Check the update schedule"));}
        }
        IntentFilter f=new IntentFilter();f.addAction(Intent.ACTION_PACKAGE_ADDED);f.addAction(Intent.ACTION_PACKAGE_REMOVED);f.addAction(Intent.ACTION_PACKAGE_CHANGED);f.addDataScheme("package");
        if(Build.VERSION.SDK_INT>=33)registerReceiver(packages,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(packages,f);
    }
    @Override protected void onResume(){
        super.onResume();if(!unlocked){if(Activation.ready(this))recreate();return;}
        if(Build.VERSION.SDK_INT>=33&&Updates.prefs(this).getBoolean("daily",false)&&!getPreferences(0).getBoolean("askedUpdateNotifications",false)){
            getPreferences(0).edit().putBoolean("askedUpdateNotifications",true).apply();
            if(checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},701);
        }
        p=Prefs.get(this);pins=new HashSet<>(getPreferences(0).getStringSet("pins",new HashSet<>(Arrays.asList("linux","ai","projects","terminal"))));
        render();load();
        monitor=new ResourceMonitor.Loop(this,5000,s->{
            String ram=s.available<0?"—":String.format(Locale.ROOT,p.t("%.1f ГБ","%.1f GB"),s.available/1073741824d);
            memory.show(ram,s.total>0?s.available/(float)s.total:0);
            battery.show(s.battery<0?"—":s.battery+"%",s.battery/100f);
            if(p.json.optBoolean("eco"))monitor.stop();
        });monitor.start();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);if(drawer!=null&&drawer.getVisibility()==View.VISIBLE)showDrawer(false);}
    @Override protected void onPause(){if(monitor!=null)monitor.stop();super.onPause();}
    @Override protected void onDestroy(){generation++;if(unlocked)unregisterReceiver(packages);worker.shutdownNow();icons.evictAll();super.onDestroy();}
    private LauncherIcon action(String icon,String label,Runnable task){
        LauncherIcon v=new LauncherIcon(this,icon,Ui.TEXT,false);v.setContentDescription(label);v.setOnClickListener(b->task.run());return v;
    }
    private void shade(){Ui.open(this,PhoneActivity.class);overridePendingTransition(R.anim.shade_in,0);}
    private void render(){
        int height=getResources().getConfiguration().screenHeightDp;
        boolean small=height<510;
        columns=Math.min(p.json.optInt("columns",4),Math.max(3,(getResources().getConfiguration().screenWidthDp-16)/76));
        capacity=columns*(height>=640&&p.json.optInt("fontScale",100)<=115?2:1);
        boolean system=p.json.optString("wallpaper").equals("system");
        FrameLayout layers=new FrameLayout(this){
            @Override protected void dispatchDraw(android.graphics.Canvas canvas){
                // Software rendering can retain the last frame beneath a translucent view.
                if(system)canvas.drawColor(android.graphics.Color.TRANSPARENT,android.graphics.PorterDuff.Mode.CLEAR);
                super.dispatchDraw(canvas);
            }
        };
        Ui.insets(layers);home=Ui.column(this);
        if(system){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().setFormat(android.graphics.PixelFormat.TRANSLUCENT);
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            int base=Ui.BG&0xffffff;
            home.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{base|0x99000000,base|0x40000000,base|0xb0000000}));
        }else{
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().setFormat(android.graphics.PixelFormat.OPAQUE);
            getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.BG));
            home.setBackground(new HomeWallpaper(this,p));
        }
        home.setPadding(dp(16),dp(small?0:14),dp(16),dp(10));layers.addView(home);
        int glass=(Ui.PANEL&0xffffff)|0xb8000000;
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(6),0,0,0);
        TextClock clock=new TextClock(this);clock.setFormat12Hour("HH:mm");clock.setFormat24Hour("HH:mm");clock.setTextColor(Ui.TEXT);
        clock.setTypeface(Typeface.create("sans-serif-medium",0));clock.setIncludeFontPadding(false);clock.setLetterSpacing(-.055f);clock.setSingleLine();
        clock.setAutoSizeTextTypeUniformWithConfiguration(24,small?34:88,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
        clock.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);clock.setOnClickListener(v->Ui.open(this,MonitorActivity.class));
        TextView date=Ui.text(this,"",17,Ui.TEXT);date.setSingleLine();date.setGravity(Gravity.CENTER_VERTICAL);
        date.setAutoSizeTextTypeUniformWithConfiguration(12,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        header.addView(small?clock:date,new LinearLayout.LayoutParams(0,dp(48),1));
        LinearLayout controls=new LinearLayout(this);controls.setBackground(Ui.fill(this,glass,26));
        controls.addView(action("bell",p.t("Уведомления","Notifications"),this::shade),box(dp(48),dp(48)));
        controls.addView(action("settings",p.t("Настройки MOTE","MOTE settings"),()->Ui.open(this,SettingsActivity.class)),box(dp(48),dp(48)));
        header.addView(controls);home.addView(header);
        SimpleDateFormat format=new SimpleDateFormat("EEE, d MMMM",p.ru()?new Locale("ru"):Locale.ENGLISH);
        date.setText(format.format(new Date()));
        clock.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(Editable s){date.setText(format.format(new Date()));}});
        if(!small){clock.setPadding(dp(3),0,0,0);home.addView(clock,box(-1,dp(height>=570?108:76)));}
        home.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
        memory=new HomeMeter(this,p.t("ОЗУ свободно","RAM free"),R.drawable.ic_memory,Ui.tint(p.accent(),Ui.TEXT,.25f));
        battery=new HomeMeter(this,p.t("Заряд","Battery"),R.drawable.ic_battery_saver,Ui.BG==0xffeeeade?0xff206446:0xff9ee8c7);
        LinearLayout meters=new LinearLayout(this);meters.setGravity(Gravity.CENTER_VERTICAL);meters.setBackground(Ui.surface(this,glass,26));
        meters.addView(memory,stretch());meters.addView(battery,stretch());meters.setContentDescription(p.t("Монитор ресурсов","Resource monitor"));
        meters.setOnClickListener(v->Ui.open(this,MonitorActivity.class));
        if(!small){LinearLayout.LayoutParams meterBox=box(-1,dp(78));meterBox.bottomMargin=dp(20);home.addView(meters,meterBox);}
        shortcuts=new LinearLayout(this);shortcuts.setOrientation(1);home.addView(shortcuts);
        bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER);home.addView(bar,box(-1,dp(small?64:80)));
        if(!small){
            TextView find=Ui.text(this,p.t("Поиск","Search"),16,Ui.TEXT);find.setGravity(Gravity.CENTER_VERTICAL);find.setPadding(dp(18),0,dp(16),0);
            find.setCompoundDrawables(Ui.icon(this,R.drawable.ic_search,Ui.TEXT,24),null,Ui.icon(this,R.drawable.ic_expand_less,Ui.TEXT,22),null);
            find.setCompoundDrawablePadding(dp(10));find.setBackground(Ui.surface(this,glass,27));home.addView(find,box(-1,dp(52)));
            find.setOnClickListener(v->{showDrawer(true);search.requestFocus();search.post(()->getSystemService(InputMethodManager.class).showSoftInput(search,InputMethodManager.SHOW_IMPLICIT));});
        }
        drawer=Ui.column(this);drawer.setPadding(dp(10),dp(12),dp(10),0);drawer.setBackgroundColor((Ui.BG&0xffffff)|0xed000000);drawer.setVisibility(View.GONE);drawer.setFocusableInTouchMode(true);layers.addView(drawer);
        LinearLayout tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER_VERTICAL);
        search=Ui.edit(this,p.t("Поиск приложений","Search apps"));search.setSingleLine();search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        Drawable magnifier=getDrawable(R.drawable.ic_search).mutate();magnifier.setTint(Ui.MUTED);search.setCompoundDrawablesWithIntrinsicBounds(magnifier,null,null,null);search.setCompoundDrawablePadding(dp(10));search.setBackground(Ui.fill(this,Ui.tint(Ui.PANEL,Ui.TEXT,.07f),28));
        tools.addView(search,stretch());tools.addView(action("down",p.t("На главную","Home"),()->showDrawer(false)),box(dp(48),dp(48)));drawer.addView(tools);
        grid=new GridView(this);grid.setNumColumns(columns);grid.setVerticalSpacing(dp(8));grid.setPadding(0,dp(12),0,dp(12));grid.setClipToPadding(false);
        adapter=new BaseAdapter(){
            public int getCount(){return shown.size();}public Object getItem(int n){return shown.get(n);}public long getItemId(int n){return n;}
            public View getView(int n,View old,ViewGroup parent){return tile(shown.get(n),true,false);}
        };grid.setAdapter(adapter);grid.setOnItemClickListener((parent,v,n,id)->open(shown.get(n)));
        grid.setOnItemLongClickListener((parent,v,n,id)->options(shown.get(n)));drawer.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int b,int c){}public void onTextChanged(CharSequence s,int a,int b,int c){}public void afterTextChanged(Editable s){filter();}});
        search.setOnEditorActionListener((v,a,e)->{if(shown.size()!=1)return false;open(shown.get(0));return true;});
        setContentView(layers);
    }
    private void showDrawer(boolean show){
        drawer.animate().cancel();home.setVisibility(show?View.GONE:View.VISIBLE);drawer.setVisibility(show?View.VISIBLE:View.GONE);
        if(show){drawer.requestFocus();grid.setSelection(0);drawer.setTranslationY(dp(90));drawer.setAlpha(.35f);drawer.animate().alpha(1).translationY(0).setDuration(180).start();}
        else{((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);search.setText("");}
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(!unlocked||drawer==null)return super.dispatchTouchEvent(e);
        boolean list=drawer.getVisibility()==View.VISIBLE;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();drag=false;canDismiss=!grid.canScrollVertically(-1);break;
            case MotionEvent.ACTION_MOVE:
                if(drag)return true;
                float dx=e.getX()-x,dy=e.getY()-y;
                boolean vertical=Math.abs(dy)>dp(50)&&Math.abs(dy)>1.4*Math.abs(dx);
                boolean horizontal=!list&&Math.abs(dx)>dp(65)&&Math.abs(dx)>1.4*Math.abs(dy)&&desktop.size()>capacity;
                if((vertical&&(!list||(dy>0&&canDismiss)))||horizontal){
                    drag=true;MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    if(horizontal){page=Math.floorMod(page+(dx<0?1:-1),(desktop.size()+capacity-1)/capacity);place();}
                    else if(list)showDrawer(false);else if(dy<0)showDrawer(true);else shade();
                    return true;
                }break;
            case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:if(drag){drag=false;return true;}break;
        }
        return super.dispatchTouchEvent(e);
    }
    private void open(Entry item){
        try{if(drawer.getVisibility()==View.VISIBLE)showDrawer(false);startActivity(item.intent);}catch(Exception e){Ui.error(this,e);}
    }
    private boolean options(Entry item){
        boolean pinned=desktop.contains(item);String label=pinned?p.t("Убрать с главной","Remove from Home"):p.t("На главный экран","Add to Home");
        new android.app.AlertDialog.Builder(this).setTitle(item.name).setItems(item.local?new String[]{label}:new String[]{label,p.t("О приложении","App info")},(d,i)->{
            if(i==0){
                if(item.id.startsWith("web/")){
                    Set<String> hidden=new HashSet<>(getPreferences(0).getStringSet("hiddenWeb",Collections.emptySet()));
                    if(pinned)hidden.add(item.id);else hidden.remove(item.id);pins.remove(item.id);getPreferences(0).edit().putStringSet("hiddenWeb",hidden).apply();
                }else if(!pins.add(item.id))pins.remove(item.id);
                getPreferences(0).edit().putStringSet("pins",new HashSet<>(pins)).apply();page=0;place();
            }
            else startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+item.intent.getComponent().getPackageName())));
        }).show();return true;
    }
    private View tile(Entry item,boolean label,boolean onHome){
        LinearLayout tile=new LinearLayout(this);tile.setOrientation(1);tile.setGravity(Gravity.CENTER);tile.setPadding(0,dp(5),0,dp(5));
        int size=dp(onHome?54:50);View icon;
        if(item.local)icon=LauncherIcon.component(this,item.id,p.accent());
        else{
            ImageView v=new ImageView(this);Drawable.ConstantState state=icons.get(item.id);
            try{Drawable d=state==null?getPackageManager().getActivityIcon(item.intent.getComponent()):state.newDrawable(getResources());if(d.getConstantState()!=null)icons.put(item.id,d.getConstantState());v.setImageDrawable(d);}catch(Exception ignored){v.setImageDrawable(getPackageManager().getDefaultActivityIcon());}icon=v;
        }
        tile.addView(icon,box(size,size));
        if(label){TextView text=Ui.text(this,item.name,14,Ui.TEXT);text.setGravity(Gravity.CENTER);text.setSingleLine();text.setEllipsize(TextUtils.TruncateAt.END);text.setPadding(dp(1),dp(6),dp(1),0);tile.addView(text,box(-1,-2));}
        else tile.setContentDescription(item.name);
        if(onHome){tile.setOnClickListener(v->open(item));tile.setOnLongClickListener(v->options(item));}
        return tile;
    }
    private void local(String name,String id,Class<?> cls){all.add(new Entry(name,id,new Intent(this,cls),true));}
    private void load(){
        int token=++generation;
        worker.execute(()->{
            ArrayList<Entry> apps=new ArrayList<>();PackageManager pm=getPackageManager();
            for(ResolveInfo r:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
                ActivityInfo a=r.activityInfo;if(a.packageName.equals(getPackageName())||!a.exported)continue;
                Intent i=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(a.packageName,a.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                apps.add(new Entry(r.loadLabel(pm).toString(),a.packageName+"/"+a.name,i,false));
            }
            ArrayList<String> defaults=new ArrayList<>();
            for(Intent i:new Intent[]{new Intent(Intent.ACTION_DIAL),new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING),new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER),new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)}){
                ResolveInfo r=pm.resolveActivity(i,PackageManager.MATCH_DEFAULT_ONLY);defaults.add(r==null?"":r.activityInfo.packageName);
            }
            runOnUiThread(()->{
                if(isDestroyed()||token!=generation)return;all.clear();dock.clear();
                local("Linux","linux",RuntimeActivity.class);local("OpenCode","ai",RuntimeActivity.class);all.get(1).intent.putExtra("opencode",true);
                local(p.t("Проекты","Projects"),"projects",ProjectsActivity.class);local(p.t("Терминал","Terminal"),"terminal",TerminalActivity.class);
                local("MOTE Link","link",LinkActivity.class);all.get(4).intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                local(p.t("Сессии","Sessions"),"sessions",SessionsActivity.class);local(p.t("Консоль","Console"),"console",ConsoleActivity.class);
                local(p.t("Монитор","Monitor"),"monitor",MonitorActivity.class);local(p.t("Настройки","Settings"),"settings",SettingsActivity.class);
                for(String project:getSharedPreferences("widgets",0).getStringSet("projects",Collections.emptySet()))all.add(new Entry(project,"web/"+project,new Intent(this,PreviewActivity.class).putExtra("project",project).putExtra("confirm",true),true));
                String[] fallback={"link","sessions","monitor","settings"};
                for(int i=0;i<4;i++){
                    String id=fallback[i];for(Entry a:apps)if(a.intent.getComponent().getPackageName().equals(defaults.get(i))&&!dock.contains(a.id)){id=a.id;break;}dock.add(id);
                }
                Collator collator=Collator.getInstance(p.ru()?new Locale("ru"):Locale.ENGLISH);apps.sort((a,b)->collator.compare(a.name,b.name));all.addAll(apps);place();filter();
            });
        });
    }
    private void place(){
        desktop.clear();shortcuts.removeAllViews();bar.removeAllViews();
        for(Entry e:all)if(pins.contains(e.id)||e.id.startsWith("web/")&&!getPreferences(0).getStringSet("hiddenWeb",Collections.emptySet()).contains(e.id))desktop.add(e);
        if(page*capacity>=desktop.size())page=0;
        int end=Math.min(desktop.size(),(page+1)*capacity);
        for(int i=page*capacity;i<end;i+=columns){
            LinearLayout row=new LinearLayout(this);shortcuts.addView(row);
            for(int j=i;j<i+columns;j++)row.addView(j<end?tile(desktop.get(j),true,true):new View(this),stretch());
        }
        if(desktop.size()>capacity){TextView dots=Ui.text(this,"",12,p.accent());dots.setGravity(Gravity.CENTER);for(int n=0;n*capacity<desktop.size();n++)dots.append(n==page?" ● ":" · ");shortcuts.addView(dots);}
        for(int i=0;i<dock.size();i++){
            if(i==2){LauncherIcon apps=new LauncherIcon(this,"apps",p.accent(),true);apps.setContentDescription(p.t("Все приложения","All apps"));apps.setOnClickListener(v->showDrawer(true));FrameLayout center=new FrameLayout(this);center.addView(apps,new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.CENTER));bar.addView(center,stretch());}
            for(Entry item:all)if(item.id.equals(dock.get(i))){bar.addView(tile(item,false,true),stretch());break;}
        }
    }
    private void filter(){String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);shown.clear();for(Entry e:all)if(e.name.toLowerCase(Locale.ROOT).contains(q))shown.add(e);adapter.notifyDataSetChanged();}
    @Override public void onBackPressed(){if(!unlocked)finish();else if(drawer.getVisibility()==View.VISIBLE)showDrawer(false);else if(page!=0){page=0;place();}}
}
