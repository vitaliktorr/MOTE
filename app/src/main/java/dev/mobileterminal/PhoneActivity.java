package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.widget.*;

public final class PhoneActivity extends Activity {
    private Prefs p;
    private LinearLayout feed;
    private float startX,startY;
    private ScrollView scroll;
    private boolean dismiss;
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        float y=event.getY();
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
            startY=y;startX=event.getX();dismiss=false;
            if(scroll!=null&&scroll.getChildCount()>0){
                int remaining=scroll.getChildAt(0).getHeight()-scroll.getHeight()-scroll.getScrollY();
                int[] position=new int[2];scroll.getLocationInWindow(position);
                dismiss=remaining<=Ui.dp(this,16)||y>=position[1]+scroll.getHeight();
            }
        }
        if(event.getActionMasked()==MotionEvent.ACTION_UP&&dismiss&&startY-y>Ui.dp(this,65)&&startY-y>Math.abs(startX-event.getX())*1.4){
            MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();finish();return true;
        }
        return super.dispatchTouchEvent(event);
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable render=this::notifications;
    private final Runnable changed=()->{main.removeCallbacks(render);main.postDelayed(render,150);};
    private void open(Intent intent){try{startActivity(intent);}catch(Exception e){Ui.error(this,e);}}
    private void slider(LinearLayout body,String name,int value,int max,java.util.function.IntConsumer set){
        LinearLayout panel=Ui.panel(this);panel.setBackground(Ui.fill(this,Ui.tint(Ui.PANEL,Ui.TEXT,.05f),22));body.addView(panel);
        TextView title=Ui.text(this,name+"   "+value+" / "+max,15,Ui.TEXT);
        if(max!=255){title.setCompoundDrawables(Ui.icon(this,R.drawable.ic_volume_up,Ui.TEXT,22),null,null,null);title.setCompoundDrawablePadding(Ui.dp(this,10));}
        panel.addView(title);SeekBar slider=new SeekBar(this);slider.setMax(max);slider.setProgress(value);
        slider.setProgressTintList(android.content.res.ColorStateList.valueOf(p.accent()));slider.setThumbTintList(android.content.res.ColorStateList.valueOf(p.accent()));panel.addView(slider,-1,Ui.dp(this,40));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean user){title.setText(name+"   "+n+" / "+max);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){try{set.accept(s.getProgress());}catch(Exception e){Ui.error(PhoneActivity.this,e);}}
        });
    }
    @Override protected void onResume(){
        super.onResume();getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        p=Prefs.get(this);LinearLayout root=Ui.column(this);Ui.insets(root);setContentView(root);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);root.addView(header);
        TextClock time=new TextClock(this);time.setFormat12Hour("HH:mm");time.setFormat24Hour("HH:mm");time.setTypeface(Ui.medium(this));time.setTextSize(38);time.setTextColor(Ui.TEXT);header.addView(time);
        TextClock date=new TextClock(this);date.setFormat12Hour("  EEE, d MMM");date.setFormat24Hour("  EEE, d MMM");date.setTypeface(Ui.regular(this));date.setTextSize(16);date.setTextColor(p.accent());header.addView(date,new LinearLayout.LayoutParams(0,-2,1));
        LauncherIcon settings=new LauncherIcon(this,"settings",Ui.TEXT,false);settings.setContentDescription(p.t("Настройки MOTE","MOTE settings"));settings.setOnClickListener(v->Ui.open(this,SettingsActivity.class));header.addView(settings,Ui.dp(this,48),Ui.dp(this,48));
        scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout body=Ui.column(this);body.setPadding(0,Ui.dp(this,12),0,0);scroll.addView(body);
        String[] names={"Wi-Fi","Bluetooth",p.t("Батарея","Battery"),"Android"};
        String[] icons={"wifi","bt","battery","settings"};
        String[] actions={Build.VERSION.SDK_INT>=29?Settings.Panel.ACTION_WIFI:Settings.ACTION_WIFI_SETTINGS,Settings.ACTION_BLUETOOTH_SETTINGS,Settings.ACTION_BATTERY_SAVER_SETTINGS,Settings.ACTION_SETTINGS};
        LinearLayout row=null;
        for(int i=0;i<names.length;i++){
            if(i%2==0){row=new LinearLayout(this);body.addView(row);row.setPadding(0,0,0,Ui.dp(this,10));}
            int idx=i;LinearLayout tile=new LinearLayout(this);tile.setGravity(Gravity.CENTER_VERTICAL);tile.setOnClickListener(v->open(new Intent(actions[idx])));
            tile.setBackground(Ui.surface(this,Ui.tint(Ui.PANEL,Ui.TEXT,.07f),26));tile.setPadding(Ui.dp(this,10),0,Ui.dp(this,6),0);
            LauncherIcon glyph=new LauncherIcon(this,icons[i],p.accent(),true);int pad=Ui.dp(this,8);glyph.setPadding(pad,pad,pad,pad);
            tile.addView(glyph,Ui.dp(this,38),Ui.dp(this,38));
            TextView name=Ui.text(this,names[i],15,Ui.TEXT);name.setPadding(Ui.dp(this,9),0,0,0);name.setSingleLine();name.setGravity(Gravity.CENTER_VERTICAL);
            name.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);tile.addView(name,new LinearLayout.LayoutParams(0,-1,1));
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,Ui.dp(this,62),1);if(i%2==0)cell.rightMargin=Ui.dp(this,10);row.addView(tile,cell);
        }
        AudioManager audio=getSystemService(AudioManager.class);
        slider(body,p.t("Медиа","Media"),audio.getStreamVolume(3),audio.getStreamMaxVolume(3),v->audio.setStreamVolume(3,v,0));
        ContentResolver cr=getContentResolver();
        if(Settings.System.canWrite(this)){
            boolean auto=Settings.System.getInt(cr,Settings.System.SCREEN_BRIGHTNESS_MODE,0)==1;
            body.addView(Ui.button(this,p.t("Автояркость: ","Auto brightness: ")+(auto?"ON":"OFF"),()->{
                try{Settings.System.putInt(cr,Settings.System.SCREEN_BRIGHTNESS_MODE,auto?0:1);recreate();}catch(Exception e){Ui.error(this,e);}
            }));
            if(!auto)slider(body,p.t("Яркость","Brightness"),Settings.System.getInt(cr,Settings.System.SCREEN_BRIGHTNESS,128),255,v->Settings.System.putInt(cr,Settings.System.SCREEN_BRIGHTNESS,Math.max(5,v)));
        }else body.addView(Ui.button(this,p.t("Разрешить управление яркостью…","Allow brightness control…"),()->open(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName())))));
        TextView heading=Ui.text(this,p.t("Уведомления","Notifications"),20,p.accent());heading.setPadding(0,Ui.dp(this,10),0,Ui.dp(this,6));body.addView(heading);
        feed=new LinearLayout(this);feed.setOrientation(1);body.addView(feed);NotificationFeed.changed=changed;notifications();
        body.addView(Ui.button(this,p.t("Доступ к уведомлениям","Notification access"),()->open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))));
        SharedPreferences phone=getSharedPreferences("phone",0);
        Switch banners=new Switch(this);banners.setTypeface(Ui.regular(this));banners.setTextColor(Ui.TEXT);banners.setTextSize(16);
        banners.setText(p.t("Баннеры на рабочем столе","Home screen banners"));banners.setChecked(phone.getBoolean("banners",true));
        banners.setOnCheckedChangeListener((v,on)->phone.edit().putBoolean("banners",on).apply());body.addView(banners,-1,Ui.dp(this,52));
        body.addView(Ui.button(this,p.t("Приложения Android","Manage apps"),()->open(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))));
        LauncherIcon up=new LauncherIcon(this,"up",Ui.MUTED,false);up.setContentDescription(p.t("Закрыть","Close"));up.setOnClickListener(v->finish());root.addView(up,-1,Ui.dp(this,42));
    }
    private void notifications(){
        feed.removeAllViews();NotificationFeed listener=NotificationFeed.connected;
        if(listener==null)return;
        try{
            StatusBarNotification[] items=listener.getActiveNotifications();
            if(items==null||items.length==0){feed.addView(Ui.text(this,p.t("Нет уведомлений","No notifications"),14,Ui.MUTED));return;}
            for(StatusBarNotification item:items){
                Notification n=item.getNotification();if(n.visibility==Notification.VISIBILITY_SECRET)continue;
                LinearLayout card=Ui.panel(this);feed.addView(card);card.addView(Ui.text(this,item.getPackageName(),12,p.accent()));
                String title=n.extras.getString(Notification.EXTRA_TITLE,"");CharSequence text=n.extras.getCharSequence(Notification.EXTRA_TEXT,"");
                TextView message=Ui.text(this,title+"\n"+text,14,Ui.TEXT);message.setMaxLines(5);card.addView(message);
                if(n.contentIntent!=null)card.setOnClickListener(v->{try{n.contentIntent.send();}catch(Exception e){Ui.error(this,e);}});
                if(item.isClearable())card.addView(Ui.button(this,p.t("Смахнуть","Dismiss"),()->{try{listener.cancelNotification(item.getKey());}catch(Exception e){Ui.error(this,e);}}));
            }
        }catch(RuntimeException e){feed.addView(Ui.text(this,p.t("Лента недоступна","Feed unavailable"),14,Ui.MUTED));}
    }
    @Override protected void onPause(){if(NotificationFeed.changed==changed)NotificationFeed.changed=null;main.removeCallbacks(render);feed.removeAllViews();super.onPause();}
}
