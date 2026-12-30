package dev.mobileterminal;

import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** Feeds only run on visible Home, never in the review dialog. */
final class LiveWidget extends LinearLayout {
    private static final ExecutorService IO=Executors.newFixedThreadPool(2);
    private static final class Reading {
        final Object data;final long when=SystemClock.elapsedRealtime();
        Reading(Object data){this.data=data;}
    }
    private static final LruCache<String,Reading> cache=new LruCache<>(8);
    private final HomeActivity home;
    private final LiveSpec spec;
    private final Prefs prefs;
    private final boolean preview;
    private final TextView title,body;
    private final Map<String,String> local=new HashMap<>();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=()->refresh(false);
    private int page,generation;
    private boolean visible,enabled,failed;
    private Object data;
    private Future<?> task;

    LiveWidget(HomeActivity c,LiveSpec spec,Prefs prefs,boolean preview){
        super(c);home=c;this.spec=spec;this.prefs=prefs;this.preview=preview;
        enabled=!preview&&c.getPreferences(0).getBoolean("homeControl",false);
        setOrientation(VERTICAL);int gap=Ui.dp(c,5);setPadding(gap,gap,gap,gap);
        int bg=spec.spec.has("background")?Color.parseColor(spec.spec.optString("background")):Ui.PANEL;
        int ink=spec.spec.has("color")?Color.parseColor(spec.spec.optString("color")):prefs.accent();
        setBackground(Ui.surface(c,bg,19));
        title=label(spec.title,14,Ui.tint(ink,bg,.18f));body=label("",26,ink);body.setMaxLines(3);
        addView(title,new LayoutParams(-1,0,1));addView(body,new LayoutParams(-1,0,2));
        if(spec.buttons.length()>0){
            LinearLayout row=new LinearLayout(c);addView(row,new LayoutParams(-1,0,1.6f));
            for(int k=0;k<spec.buttons.length();k++){
                org.json.JSONArray pair=spec.buttons.optJSONArray(k);TextView b=label(pair.optString(0),14,ink);
                b.setBackground(Ui.surface(c,Ui.tint(bg,ink,.14f),10));
                if(!preview)b.setOnClickListener(v->action(pair.optString(1)));
                LayoutParams lp=new LayoutParams(0,-1,1);lp.setMargins(2,0,2,0);row.addView(b,lp);
            }
        }
        if(!preview)setOnClickListener(v->action(spec.tap));
        update(null);
    }
    private TextView label(String value,int max,int color){
        TextView t=Ui.text(home,value,max,color);t.setGravity(Gravity.CENTER);t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(9,max,1,TypedValue.COMPLEX_UNIT_SP);return t;
    }
    void update(ResourceMonitor.Sample s){
        if(s!=null){
            local.put("$battery",s.battery<0?"—":s.battery+"%");
            local.put("$ram",String.format(Locale.ROOT,"%.1f GB",s.available/1073741824d));
            local.put("$disk",String.format(Locale.ROOT,"%.1f GB",s.storageFree/1073741824d));
        }
        render();
    }
    private void render(){
        local.put("$count",String.valueOf(preview?0:home.getPreferences(0).getInt("counter-"+spec.id,0)));
        local.put("$time",android.text.format.DateFormat.format("HH:mm",new Date()).toString());
        local.put("$opencode",TerminalSessions.INSTANCE.runningCode()!=null?prefs.t("В работе","Running"):prefs.t("Открыть","Open"));
        title.setText(spec.title+(spec.pages.length()>1?" · "+(page+1)+"/"+spec.pages.length():"")+(failed?" · !":""));
        body.setText(!preview&&!enabled?prefs.t("Пауза","Paused"):failed?prefs.t("Нет данных","No data"):spec.render(page,data,local));
    }
    private void action(String name){
        if(!enabled){home.editHome();return;}
        if(name.equals("opencode")){home.openCodePanel();return;}
        if(name.equals("refresh")){refresh(true);return;}
        if(name.equals("next"))page=(page+1)%spec.pages.length();
        else if(name.equals("increment")||name.equals("reset")){
            SharedPreferences saved=home.getPreferences(0);String key="counter-"+spec.id;
            saved.edit().putInt(key,name.equals("reset")?0:saved.getInt(key,0)+1).apply();
        }else if(name.startsWith("event:")){
            try{HomeBridge.write(HomeBridge.dir(home).resolve("event-"+spec.id),System.currentTimeMillis()+"\t"+name.substring(6)+"\n",false);}
            catch(IOException e){Ui.error(home,e);}
        }
        render();
    }
    void enabled(boolean on){enabled=on&&!preview;restart();}
    @Override public void onVisibilityAggregated(boolean on){super.onVisibilityAggregated(on);visible=on;restart();}
    @Override protected void onDetachedFromWindow(){visible=false;restart();super.onDetachedFromWindow();}
    private void restart(){
        generation++;handler.removeCallbacks(tick);if(task!=null){task.cancel(true);task=null;}
        if(!enabled)data=null;
        if(!preview&&visible&&enabled)handler.post(tick);else render();
    }
    private void schedule(long ms){if(!prefs.json.optBoolean("eco"))handler.postDelayed(tick,ms);}
    private void refresh(boolean manual){
        if(!visible||!enabled||preview||task!=null)return;
        handler.removeCallbacks(tick);long interval=1000L*spec.seconds;
        if(spec.url.isEmpty()&&spec.source.equals("local")){render();schedule(interval);return;}
        if(!spec.url.isEmpty()){
            Reading old=cache.get(spec.url);
            if(old!=null){
                long age=SystemClock.elapsedRealtime()-old.when;
                if(age<(manual?5000:interval)){data=old.data;failed=data==null;render();schedule(interval-age);return;}
            }
        }
        int token=generation;
        task=IO.submit(()->{
            Object result=null;
            try{
                if(!spec.url.isEmpty())result=fetch(spec.url);
                else{
                    Path path=HomeBridge.dir(home).resolve("data-"+spec.id);
                    if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))result=LiveSpec.parse(Prefs.read(Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS),16384));
                }
            }catch(Exception ignored){} // Never log URLs, response bodies or local data.
            Object snapshot=result;
            handler.post(()->{
                if(token!=generation)return;task=null;data=snapshot;failed=data==null;
                if(!spec.url.isEmpty())cache.put(spec.url,new Reading(data));render();schedule(interval);
            });
        });
    }
    static Object fetch(String fixed)throws Exception{
        URL url=new URL(fixed);
        for(InetAddress a:InetAddress.getAllByName(url.getHost())){
            if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isSiteLocalAddress()||a.isLinkLocalAddress()||a.isMulticastAddress()
                ||a instanceof Inet6Address&&(a.getAddress()[0]&0xfe)==0xfc)throw new IOException("Public hosts only");
        }
        HttpsURLConnection h=(HttpsURLConnection)url.openConnection();
        try{
            h.setUseCaches(false);h.setConnectTimeout(7000);h.setReadTimeout(7000);h.setInstanceFollowRedirects(false);
            h.setRequestProperty("Accept","application/json");h.setRequestProperty("User-Agent","MOTE-Android");
            if(h.getResponseCode()!=200)throw new IOException("Feed unavailable");
            return LiveSpec.parse(Prefs.read(h.getInputStream(),128*1024));
        }finally{h.disconnect();}
    }
}
