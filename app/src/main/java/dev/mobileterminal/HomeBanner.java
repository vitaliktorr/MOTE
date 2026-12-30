package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.service.notification.StatusBarNotification;
import android.view.*;
import android.widget.*;

/** A short-lived notification view inside unlocked Home only. */
final class HomeBanner implements NotificationFeed.Banners {
    private final Activity activity;
    private final FrameLayout host;
    private final Prefs prefs;
    private View current;
    private String currentKey;
    private boolean addedSecure;
    private final Runnable hide=()->removed(null);
    HomeBanner(Activity a,FrameLayout parent,Prefs p){activity=a;host=parent;prefs=p;}
    private int dp(int size){return Ui.dp(activity,size);}
    private String plain(CharSequence text){
        if(text==null)return "";
        return text.subSequence(0,Math.min(text.length(),180)).toString().replace('\n',' ').trim();
    }
    @Override public void posted(StatusBarNotification item){
        if(!activity.hasWindowFocus()||activity.isFinishing()||activity.getSystemService(KeyguardManager.class).isKeyguardLocked()
            ||!activity.getSystemService(android.os.PowerManager.class).isInteractive())return;
        Notification n=item.getNotification();
        String app=item.getPackageName();
        try{android.content.pm.PackageManager pm=activity.getPackageManager();app=plain(pm.getApplicationLabel(pm.getApplicationInfo(app,0)));}catch(Exception ignored){}
        String title="",message="";
        if(n.visibility==Notification.VISIBILITY_PUBLIC&&n.extras!=null){
            title=plain(n.extras.getCharSequence(Notification.EXTRA_TITLE));
            message=plain(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        }
        if(title.isEmpty()&&message.isEmpty())message=prefs.t("Новое уведомление","New notification");
        LinearLayout card=Ui.panel(activity);card.setBackground(Ui.fill(activity,Ui.tint(Ui.PANEL,Ui.TEXT,.07f),22));card.setElevation(dp(10));
        LinearLayout top=new LinearLayout(activity);top.setGravity(Gravity.CENTER_VERTICAL);card.addView(top);
        TextView source=Ui.text(activity,app,14,prefs.accent());source.setSingleLine();top.addView(source,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=Ui.text(activity,"×",22,Ui.TEXT);close.setGravity(Gravity.CENTER);close.setContentDescription(prefs.t("Скрыть","Hide"));close.setOnClickListener(v->removed(null));top.addView(close,dp(44),dp(40));
        if(!title.isEmpty()){TextView heading=Ui.text(activity,title,17,Ui.TEXT);heading.setTypeface(Ui.medium(activity));heading.setSingleLine();card.addView(heading);}
        if(!message.isEmpty()){TextView text=Ui.text(activity,message,15,Ui.TEXT);text.setMaxLines(2);card.addView(text);}
        card.setOnClickListener(v->{
            removed(null);
            if(activity.getSystemService(KeyguardManager.class).isKeyguardLocked())return;
            if(n.contentIntent!=null&&n.contentIntent.getCreatorUid()!=android.os.Process.myUid()){
                try{n.contentIntent.send();return;}catch(PendingIntent.CanceledException ignored){}
            }
            Ui.open(activity,PhoneActivity.class);
        });
        removed(null);currentKey=item.getKey();current=card;
        addedSecure=(activity.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)==0;
        if(addedSecure)activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);params.setMargins(dp(12),dp(8),dp(12),0);
        host.addView(card,params);card.setTranslationY(-dp(32));card.setAlpha(0);card.animate().translationY(0).alpha(1).setDuration(180).start();
        host.postDelayed(hide,5500);
    }
    @Override public void removed(String key){
        if(current==null||(key!=null&&!key.equals(currentKey)))return;
        host.removeCallbacks(hide);host.removeView(current);current=null;currentKey=null;
        if(addedSecure)activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    void detach(){if(NotificationFeed.banners==this)NotificationFeed.banners=null;removed(null);}
}
