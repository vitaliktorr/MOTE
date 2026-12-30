package dev.mobileterminal;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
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
    // Keep the original preference file in local builds with a separate application ID too.
    @Override public SharedPreferences getPreferences(int mode){return getSharedPreferences("HomeActivity",mode);}
    private static final class Entry {
        final String name,id;final Intent intent;final boolean local;
        Entry(String name,String id,Intent intent,boolean local){this.name=name;this.id=id;this.intent=intent;this.local=local;}
    }
    private final ArrayList<Entry> all=new ArrayList<>(),shown=new ArrayList<>();
    private final Map<String,Entry> entries=new LinkedHashMap<>();
    private final ArrayList<String> dock=new ArrayList<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final android.util.LruCache<String,Drawable.ConstantState> icons=new android.util.LruCache<>(64);
    private Prefs p;
    private HomeLayout layout;
    private HomeEditor editor;
    private CodePanel panel;
    private Entry moving;
    private View ghost,highlight;
    private int sourcePage,edge;
    private boolean moved;
    private float lastX,lastY;
    private WidgetBoard widgets;
    private LinearLayout home,drawer,shortcuts,bar;
    private TextView dots;
    private EditText search;
    private GridView grid;
    private BaseAdapter adapter;
    private ResourceMonitor.Loop monitor;
    private ResourceMonitor.Sample sample;
    private final List<ProjectTile> liveTiles=new ArrayList<>();
    private HomeBanner banner;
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
        p=Prefs.get(this);editor=null;layout=null;
        render();load();
        monitor=new ResourceMonitor.Loop(this,5000,s->{
            widgets.update(s);sample=s;for(ProjectTile tile:liveTiles)tile.update(s);
            if(p.json.optBoolean("eco"))monitor.stop();
        });monitor.start();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);if(drawer!=null&&drawer.getVisibility()==View.VISIBLE)showDrawer(false);}
    @Override protected void onPause(){generation++;cancelShortcut();if(panel!=null){panel.dismiss();panel=null;}if(editor!=null)editor.pause();if(widgets!=null){widgets.cancelMove();widgets.liveEnabled(false);}if(banner!=null)banner.detach();if(monitor!=null)monitor.stop();super.onPause();}
    void openCodePanel(){
        if(panel!=null&&panel.isShowing())return;
        try{
            panel=new CodePanel(this,TerminalSessions.INSTANCE.openCode(this));
            panel.setOnDismissListener(d->{if(d==panel){panel=null;if(editor!=null)editor.review();}});
            panel.show();
        }catch(Exception|LinkageError e){Ui.error(this,new java.io.IOException(e.getMessage(),e));}
    }
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus&&banner!=null)banner.removed(null);}
    @Override protected void onDestroy(){generation++;if(unlocked)unregisterReceiver(packages);worker.shutdownNow();icons.evictAll();super.onDestroy();}
    private LauncherIcon action(String icon,String label,Runnable task){
        LauncherIcon v=new LauncherIcon(this,icon,Ui.TEXT,false);v.setContentDescription(label);v.setOnClickListener(b->task.run());return v;
    }
    private void shade(){Ui.open(this,PhoneActivity.class);overridePendingTransition(R.anim.shade_in,0);}
    private void render(){
        int height=getResources().getConfiguration().screenHeightDp;
        boolean small=height<510;
        columns=Math.min(p.json.optInt("columns",4),Math.max(3,(getResources().getConfiguration().screenWidthDp-16)/76));
        capacity=columns*3;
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
        TextView date=Ui.text(this,"",17,Ui.TEXT);date.setSingleLine();date.setGravity(Gravity.CENTER_VERTICAL);
        date.setAutoSizeTextTypeUniformWithConfiguration(12,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        header.addView(date,new LinearLayout.LayoutParams(0,dp(48),1));
        LinearLayout controls=new LinearLayout(this);controls.setBackground(Ui.fill(this,glass,26));
        controls.addView(action("widgets",p.t("Виджеты","Widgets"),()->widgets.manage()),box(dp(48),dp(48)));
        controls.addView(action("bell",p.t("Уведомления","Notifications"),this::shade),box(dp(48),dp(48)));
        controls.addView(action("settings",p.t("Настройки MOTE","MOTE settings"),()->Ui.open(this,SettingsActivity.class)),box(dp(48),dp(48)));
        header.addView(controls);home.addView(header);
        SimpleDateFormat format=new SimpleDateFormat("EEE, d MMMM",p.ru()?new Locale("ru"):Locale.ENGLISH);
        date.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            final Runnable update=new Runnable(){public void run(){
                date.setText(format.format(new Date()));Calendar next=Calendar.getInstance();next.add(Calendar.DAY_OF_YEAR,1);
                next.set(Calendar.HOUR_OF_DAY,0);next.set(Calendar.MINUTE,0);next.set(Calendar.SECOND,0);
                date.postDelayed(this,Math.max(1000,next.getTimeInMillis()-System.currentTimeMillis()));
            }};
            public void onViewAttachedToWindow(View v){update.run();}
            public void onViewDetachedFromWindow(View v){date.removeCallbacks(update);}
        });
        FrameLayout surface=new FrameLayout(this);home.addView(surface,new LinearLayout.LayoutParams(-1,0,1));
        widgets=new WidgetBoard(this,p,glass,columns);surface.addView(widgets);
        shortcuts=new LinearLayout(this);shortcuts.setOrientation(1);surface.addView(shortcuts);
        widgets.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(b-t!=ob-ot)v.post(()->{if(v==widgets&&layout!=null)arrangeGrid();});
        });
        dots=Ui.text(this,"",11,p.accent());dots.setGravity(Gravity.CENTER);home.addView(dots,box(-1,dp(small?10:16)));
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
        banner=new HomeBanner(this,layers,p);
        if(getSharedPreferences("phone",0).getBoolean("banners",true))NotificationFeed.banners=banner;
    }
    private void showDrawer(boolean show){
        drawer.animate().cancel();home.setVisibility(show?View.GONE:View.VISIBLE);drawer.setVisibility(show?View.VISIBLE:View.GONE);
        if(show){drawer.requestFocus();grid.setSelection(0);drawer.setTranslationY(dp(90));drawer.setAlpha(.35f);drawer.animate().alpha(1).translationY(0).setDuration(180).start();}
        else{((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);search.setText("");}
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(!unlocked||drawer==null||widgets.dragging())return super.dispatchTouchEvent(e);
        if(moving!=null)return dragShortcut(e);
        boolean list=drawer.getVisibility()==View.VISIBLE;
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();drag=false;canDismiss=!grid.canScrollVertically(-1);break;
            case MotionEvent.ACTION_MOVE:
                if(drag)return true;
                float dx=e.getX()-x,dy=e.getY()-y;
                boolean vertical=Math.abs(dy)>dp(50)&&Math.abs(dy)>1.4*Math.abs(dx);
                boolean horizontal=!list&&Math.abs(dx)>dp(65)&&Math.abs(dx)>1.4*Math.abs(dy)&&pages()>1;
                if((vertical&&(!list||(dy>0&&canDismiss)))||horizontal){
                    drag=true;MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                    if(horizontal){page=Math.floorMod(page+(dx<0?1:-1),pages());place();}
                    else if(list)showDrawer(false);else if(dy<0)showDrawer(true);else shade();
                    return true;
                }break;
            case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:if(drag){drag=false;return true;}break;
        }
        return super.dispatchTouchEvent(e);
    }
    private boolean beginShortcut(Entry item,View source){
        sourcePage=page;moving=item;moved=false;source.setAlpha(.25f);
        ghost=tile(item,true,true);ghost.measure(View.MeasureSpec.makeMeasureSpec(source.getWidth(),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(source.getHeight(),View.MeasureSpec.EXACTLY));
        int[] at=new int[2];source.getLocationInWindow(at);
        ghost.layout(at[0],at[1],at[0]+source.getWidth(),at[1]+source.getHeight());
        ghost.setScaleX(1.1f);ghost.setScaleY(1.1f);ghost.setAlpha(.9f);
        ((ViewGroup)getWindow().getDecorView()).getOverlay().add(ghost);return true;
    }
    private final Runnable turnPage=()->{
        if(moving==null||edge==0||page+edge<0||page+edge>=pages())return;
        page+=edge;place();shortcuts.post(()->{if(moving!=null)target(lastX,lastY);});
    };
    private int target(float px,float py){
        if(highlight!=null){highlight.setBackground(null);highlight=null;}
        int[] at=new int[2];shortcuts.getLocationInWindow(at);
        int col=Math.max(0,Math.min(columns-1,(int)((px-at[0])*columns/Math.max(1,shortcuts.getWidth()))));
        for(int r=0;r<shortcuts.getChildCount();r++){
            View row=shortcuts.getChildAt(r);
            if(row instanceof LinearLayout&&py>=at[1]+row.getTop()&&py<at[1]+row.getBottom()){
                highlight=((LinearLayout)row).getChildAt(col);
                highlight.setBackground(Ui.fill(this,(p.accent()&0xffffff)|0x55000000,16));
                int cell=(shortcuts.getChildCount()-1-r)*columns+col;
                if((widgets.occupied()&(1L<<cell))!=0){highlight.setBackground(null);return -1;}
                return page*capacity+cell;
            }
        }
        return -1;
    }
    private void cancelShortcut(){
        if(moving==null)return;
        shortcuts.removeCallbacks(turnPage);edge=0;highlight=null;
        ((ViewGroup)getWindow().getDecorView()).getOverlay().remove(ghost);ghost=null;moving=null;page=sourcePage;place();
    }
    private boolean dragShortcut(MotionEvent e){
        int action=e.getActionMasked();lastX=e.getX();lastY=e.getY();
        if(action==MotionEvent.ACTION_MOVE){
            float dx=lastX-x,dy=lastY-y;
            if(Math.hypot(dx,dy)>dp(8))moved=true;
            ghost.setTranslationX(dx);ghost.setTranslationY(dy);target(lastX,lastY);
            int next=!moved?0:lastX<dp(26)?-1:lastX>getWindow().getDecorView().getWidth()-dp(26)?1:0;
            if(next!=edge){edge=next;shortcuts.removeCallbacks(turnPage);if(edge!=0)shortcuts.postDelayed(turnPage,500);}
        }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_POINTER_DOWN){
            MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
            Entry item=moving;int pos=target(lastX,lastY);cancelShortcut();
            if(action==MotionEvent.ACTION_UP){
                if(!moved)options(item);
                else if(pos>=0){layout.move(item.id,pos);page=pos/capacity;saveLayout();}
            }
        }
        return true;
    }
    private void open(Entry item){
        try{if(drawer.getVisibility()==View.VISIBLE)showDrawer(false);startActivity(item.intent);}catch(Exception e){Ui.error(this,e);}
    }
    private boolean options(Entry item){
        boolean pinned=layout.slots.contains(item.id);String label=pinned?p.t("Убрать с главной","Remove from Home"):p.t("На главный экран","Add to Home");
        String edit=p.t("Рабочий стол · OpenCode","Home · OpenCode");
        ArrayList<String> menu=new ArrayList<>();menu.add(label);menu.add(edit);
        if(pinned)menu.add(p.t("Настроить ярлык","Customize shortcut"));
        int share=menu.size();menu.add(p.t("Поделиться","Share"));
        if(!item.local)menu.add(p.t("О приложении","App info"));
        new android.app.AlertDialog.Builder(this).setTitle(item.name).setItems(menu.toArray(new String[0]),(d,i)->{
            if(i==0){
                layout.pin(item.id,!pinned);fit();if(!pinned)page=layout.slots.indexOf(item.id)/capacity;saveLayout();
                if(!pinned)showDrawer(false);
            }
            else if(i==1)editHome();
            else if(i==share){
                boolean project=item.id.startsWith("run/")||item.id.startsWith("code/");
                ShareActivity.shortcut(this,project?"folder/"+item.id.substring(item.id.indexOf('/')+1)+"/":item.id,project?null:layout.styles.optJSONObject(item.id));
            }
            else if(i==2&&pinned&&editor!=null)editor.customize(item.id);
            else startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+item.intent.getComponent().getPackageName())));
        }).show();return true;
    }
    private View tile(Entry item,boolean label,boolean onHome){
        LinearLayout tile=new LinearLayout(this);tile.setOrientation(1);tile.setGravity(Gravity.CENTER);tile.setPadding(0,dp(5),0,dp(5));
        boolean shortcut=onHome&&label;
        int size=dp(onHome?54:50);
        if(shortcut&&widgets.getHeight()>0){
            int h=widgets.getHeight()/Math.max(1,widgets.rowCount());
            size=Math.max(dp(20),Math.min(size,h-dp(36)));tile.setPadding(0,0,0,0);
        }
        View icon=shortcut?previewIcon(item.id,layout,p):icon(item,p.accent());
        if(shortcut&&icon instanceof ProjectTile){((ProjectTile)icon).update(sample);if(moving==null)liveTiles.add((ProjectTile)icon);}
        tile.addView(icon,box(size,size));
        if(label){TextView text=Ui.text(this,shortcut?layout.label(item.id,item.name):item.name,14,Ui.TEXT);text.setGravity(Gravity.CENTER);text.setSingleLine();text.setEllipsize(TextUtils.TruncateAt.END);text.setPadding(dp(1),dp(6),dp(1),0);tile.addView(text,box(-1,-2));}
        else tile.setContentDescription(item.name);
        if(onHome){tile.setOnClickListener(v->open(item));tile.setOnLongClickListener(v->shortcut&&v.isPressed()?beginShortcut(item,v):options(item));}
        return tile;
    }
    View previewIcon(String id,HomeLayout proposed,Prefs theme){
        if(id.startsWith("tile/")&&!proposed.styles.has(id))try{
            return new ProjectTile(this,new org.json.JSONObject(getSharedPreferences("project-tiles",0).getString(id,"")));
        }catch(Exception ignored){}
        return LauncherIcon.styled(this,icon(entries.get(id),theme.accent()),proposed.styles.optJSONObject(id),theme.accent());
    }
    private View icon(Entry item,int accent){
        View icon;
        if(item.local)icon=LauncherIcon.component(this,item.id.startsWith("folder/")?"projects":item.id.startsWith("file/")?"console":item.id.startsWith("run/")?"terminal":item.id.startsWith("code/")?"ai":item.id,accent);
        else{
            ImageView v=new ImageView(this);Drawable.ConstantState state=icons.get(item.id);
            try{Drawable d=state==null?getPackageManager().getActivityIcon(item.intent.getComponent()):state.newDrawable(getResources());if(d.getConstantState()!=null)icons.put(item.id,d.getConstantState());v.setImageDrawable(d);}catch(Exception ignored){v.setImageDrawable(getPackageManager().getDefaultActivityIcon());}icon=v;
        }
        return icon;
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
                local("Co-op","link",LinkActivity.class);all.get(4).intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                local(p.t("Сканер","Scanner"),"scanner",LinkActivity.class);all.get(all.size()-1).intent.putExtra("scanner",true).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                local(p.t("Магазин","Store"),"store",StoreActivity.class);
                local(p.t("Сессии","Sessions"),"sessions",SessionsActivity.class);local(p.t("Консоль","Console"),"console",ConsoleActivity.class);
                local(p.t("Монитор","Monitor"),"monitor",MonitorActivity.class);local(p.t("Настройки","Settings"),"settings",SettingsActivity.class);
                for(String project:getSharedPreferences("widgets",0).getStringSet("projects",Collections.emptySet()))all.add(new Entry(project,"web/"+project,new Intent(this,PreviewActivity.class).putExtra("project",project).putExtra("confirm",true),true));
                String[] fallback={"link","sessions","monitor","settings"};
                for(int i=0;i<4;i++){
                    String id=fallback[i];for(Entry a:apps)if(a.intent.getComponent().getPackageName().equals(defaults.get(i))&&!dock.contains(a.id)){id=a.id;break;}dock.add(id);
                }
                Collator collator=Collator.getInstance(p.ru()?new Locale("ru"):Locale.ENGLISH);apps.sort((a,b)->collator.compare(a.name,b.name));all.addAll(apps);
                cancelShortcut();entries.clear();Map<String,String> names=new LinkedHashMap<>();
                for(Entry entry:all){entries.put(entry.id,entry);names.put(entry.id,entry.name);}
                for(String id:getPreferences(0).getStringSet("pins",Collections.emptySet())){
                    if(id.startsWith("run/")||id.startsWith("code/")){
                        String name=id.substring(id.indexOf('/')+1);names.put(id,name);
                        Intent intent=new Intent(this,ProjectsActivity.class).putExtra("project",name).putExtra("task",id.startsWith("run/")?"run":"ai");
                        entries.put(id,new Entry(name,id,intent,true));continue;
                    }
                    if(id.startsWith("tile/")||id.startsWith("web/")){
                        String name=id.substring(id.indexOf('/')+1);names.put(id,name);
                        entries.put(id,new Entry(name,id,new Intent(this,PreviewActivity.class).putExtra("project",name).putExtra("confirm",true),true));continue;
                    }
                    if(!id.startsWith("file/")&&!id.startsWith("folder/"))continue;
                    String[] parts=id.split("/",3);if(parts.length!=3)continue;
                    String label=parts[2].isEmpty()?parts[1]:parts[2].substring(parts[2].lastIndexOf('/')+1);
                    Intent open=new Intent(this,id.startsWith("file/")?EditorActivity.class:ProjectsActivity.class)
                        .putExtra("project",parts[1]).putExtra("path",parts[2]);
                    entries.put(id,new Entry(label,id,open,true));names.put(id,label);
                }
                layout=new HomeLayout(getPreferences(0),entries.keySet());
                if(editor!=null)editor.pause();
                HomeEditor current=new HomeEditor(this,p,layout,names,widgets);
                editor=current;filter();
                WidgetBoard board=widgets;
                board.post(()->{
                    if(token!=generation||editor!=current||board.rowCount()==0)return;
                    arrangeGrid();
                    SharedPreferences saved=getPreferences(0);
                    String widget=saved.getString("receiveWidget",null),focus=saved.getString("focusPin",null);
                    if(widget!=null||focus!=null)saved.edit().remove("receiveWidget").remove("focusPin").apply();
                    if(widget!=null&&widget.matches("[0-6]:[1-6]:[12]")){
                        boolean ok=board.receive(widget.charAt(0)-48,widget.charAt(2)-48,widget.charAt(4)-48);
                        Ui.toast(this,ok?p.t("Виджет добавлен","Widget added"):p.t("Нет места для виджета","No room for widget"));
                    }
                    if(focus!=null){page=Math.max(0,layout.slots.indexOf(focus)/capacity);place();}
                    current.review();
                });
            });
        });
    }
    void editHome(){if(editor!=null)editor.manage();}
    void extractSource(String name){
        Ui.toast(this,p.t("Распаковка исходников…","Extracting source…"));
        worker.execute(()->{
            try(java.io.InputStream input=getAssets().open("mote-source.zip")){
                new ProjectStore(new java.io.File(getFilesDir(),"projects")).importZip(name,input);
                runOnUiThread(()->{if(!isDestroyed())Ui.toast(this,p.t("Проект создан: ","Project created: ")+name);});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&!isFinishing()&&hasWindowFocus())Ui.error(this,e);});}
        });
    }
    long visibleShortcuts(){
        long mask=0;if(layout!=null)for(int i=0;i<capacity&&page*capacity+i<layout.slots.size();i++)
            if(!layout.slots.get(page*capacity+i).isEmpty())mask|=1L<<i;
        return mask;
    }
    private void fit(){
        if(layout==null||widgets.rowCount()==0)return;
        capacity=columns*widgets.rowCount();layout.fit(columns,widgets.rowCount(),widgets.occupied());
    }
    private void arrangeGrid(){fit();place();}
    void gridChanged(){if(layout!=null){fit();saveLayout();}}
    void publishHome(){if(editor!=null)widgets.post(()->{if(editor!=null)editor.publish();});}
    private void saveLayout(){layout.write(getPreferences(0).edit()).apply();place();publishHome();}
    private int pages(){return layout==null?1:Math.max(1,(layout.slots.size()+capacity-1)/capacity);}
    private void place(){
        shortcuts.removeAllViews();bar.removeAllViews();liveTiles.clear();
        page=Math.min(page,pages()-1);
        int end=Math.min(layout.slots.size(),(page+1)*capacity);
        for(int i=(page+1)*capacity-columns;i>=page*capacity;i-=columns){
            LinearLayout row=new LinearLayout(this);shortcuts.addView(row,new LinearLayout.LayoutParams(-1,0,1));
            for(int j=i;j<i+columns;j++){
                Entry entry=j<end?entries.get(layout.slots.get(j)):null;
                View v=entry==null?new View(this):tile(entry,true,true);
                if(entry==moving&&entry!=null)v.setAlpha(.25f);
                row.addView(v,new LinearLayout.LayoutParams(0,-1,1));
            }
        }
        dots.setText("");if(pages()>1){if(pages()>10)dots.setText((page+1)+" / "+pages());else for(int n=0;n<pages();n++)dots.append(n==page?" ● ":" · ");}
        for(int i=0;i<dock.size();i++){
            if(i==2){LauncherIcon apps=new LauncherIcon(this,"apps",p.accent(),true);apps.setContentDescription(p.t("Все приложения","All apps"));apps.setOnClickListener(v->showDrawer(true));FrameLayout center=new FrameLayout(this);center.addView(apps,new FrameLayout.LayoutParams(dp(54),dp(54),Gravity.CENTER));bar.addView(center,stretch());}
            for(Entry item:all)if(item.id.equals(dock.get(i))){bar.addView(tile(item,false,true),stretch());break;}
        }
    }
    private void filter(){String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);shown.clear();for(Entry e:all)if(e.name.toLowerCase(Locale.ROOT).contains(q)||e.id.equals("link")&&"mote link coop кооп".contains(q))shown.add(e);adapter.notifyDataSetChanged();}
    @Override public void onBackPressed(){if(!unlocked)finish();else if(moving!=null)cancelShortcut();else if(drawer.getVisibility()==View.VISIBLE)showDrawer(false);else if(page!=0){page=0;place();}}
}
