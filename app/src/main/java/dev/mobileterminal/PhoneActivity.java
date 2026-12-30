package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.view.WindowManager;
import android.widget.*;

public final class PhoneActivity extends Activity {
    private Prefs p;
    private LinearLayout feed;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable render=this::notifications;
    private final Runnable changed=()->{main.removeCallbacks(render);main.postDelayed(render,150);};
    private void open(Intent intent){try{startActivity(intent);}catch(Exception e){Ui.error(this,e);}}
    private void slider(LinearLayout body,String name,int value,int max,java.util.function.IntConsumer set){
        TextView title=Ui.text(this,name+"  "+value+" / "+max,14,Ui.TEXT);body.addView(title);
        SeekBar slider=new SeekBar(this);slider.setMax(max);slider.setProgress(value);body.addView(slider);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean user){title.setText(name+"  "+n+" / "+max);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){try{set.accept(s.getProgress());}catch(Exception e){Ui.error(PhoneActivity.this,e);}}
        });
    }
    @Override protected void onResume(){
        super.onResume();getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        p=Prefs.get(this);LinearLayout body=Ui.scroll(this,p.t("Телефон и уведомления","Phone and notifications"));
        body.addView(Ui.text(this,Build.MODEL+" · Android "+Build.VERSION.RELEASE,16,p.accent()));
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
        String[] names={"Wi-Fi","Bluetooth",p.t("Батарея","Battery"),p.t("Приложения","Apps"),p.t("Все настройки Android","All Android settings"),p.t("Настройки MOTE","MOTE settings")};
        String[] actions={Build.VERSION.SDK_INT>=29?Settings.Panel.ACTION_WIFI:Settings.ACTION_WIFI_SETTINGS,Settings.ACTION_BLUETOOTH_SETTINGS,Settings.ACTION_BATTERY_SAVER_SETTINGS,Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,Settings.ACTION_SETTINGS};
        GridLayout grid=new GridLayout(this);grid.setColumnCount(2);body.addView(grid);
        for(int i=0;i<names.length;i++){
            final int idx=i;Button b=Ui.button(this,names[i],()->{if(idx==actions.length)Ui.open(this,SettingsActivity.class);else open(new Intent(actions[idx]));});
            GridLayout.LayoutParams lp=new GridLayout.LayoutParams();lp.columnSpec=GridLayout.spec(GridLayout.UNDEFINED,1f);lp.width=0;lp.height=Ui.dp(this,53);grid.addView(b,lp);
        }
        body.addView(Ui.text(this,p.t("Уведомления","Notifications"),20,p.accent()));
        body.addView(Ui.text(this,p.t("Доступ открывает MOTE содержимое уведомлений. Лента не сохраняется и не передаётся в Link или ИИ.","Access lets MOTE read notifications. The feed is never saved or sent to Link or AI."),12,Ui.MUTED));
        body.addView(Ui.button(this,p.t("Управлять доступом…","Manage access…"),()->open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))));
        feed=new LinearLayout(this);feed.setOrientation(1);body.addView(feed);NotificationFeed.changed=changed;notifications();
    }
    private void notifications(){
        feed.removeAllViews();NotificationFeed listener=NotificationFeed.connected;
        if(listener==null){feed.addView(Ui.text(this,p.t("Доступ не подключён","Listener disconnected"),14,Ui.MUTED));return;}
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
