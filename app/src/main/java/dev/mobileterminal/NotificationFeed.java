package dev.mobileterminal;

import android.service.notification.*;
import android.app.*;

/** System-bound only after explicit access; never retain notification data on disk. */
public final class NotificationFeed extends NotificationListenerService {
    static NotificationFeed connected;
    static Runnable changed;
    interface Banners {void posted(StatusBarNotification item);void removed(String key);}
    static Banners banners;
    static boolean allowed(StatusBarNotification item){
        Notification n=item.getNotification();
        return n!=null&&n.visibility!=Notification.VISIBILITY_SECRET&&!item.isOngoing()
            &&(n.flags&(Notification.FLAG_GROUP_SUMMARY|Notification.FLAG_FOREGROUND_SERVICE))==0
            &&!Notification.CATEGORY_PROGRESS.equals(n.category);
    }
    private void refresh(){if(changed!=null)changed.run();}
    @Override public void onListenerConnected(){if(!Activation.ready(this)){requestUnbind();return;}connected=this;refresh();}
    @Override public void onListenerDisconnected(){if(connected==this)connected=null;if(banners!=null)banners.removed(null);refresh();}
    @Override public void onDestroy(){onListenerDisconnected();super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification item){
        refresh();
        if(banners==null||connected!=this||item==null||getPackageName().equals(item.getPackageName()))return;
        try{
            banners.removed(item.getKey());
            if(!allowed(item)||getCurrentInterruptionFilter()!=INTERRUPTION_FILTER_ALL)return;
            Ranking rank=new Ranking();
            if(!getCurrentRanking().getRanking(item.getKey(),rank)||!rank.matchesInterruptionFilter())return;
            // High importance already uses Android's own heads-up UI. Respect silent channels.
            if(rank.getImportance()!=NotificationManager.IMPORTANCE_DEFAULT)return;
            if(android.os.Build.VERSION.SDK_INT>=28&&(rank.getSuppressedVisualEffects()&NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK)!=0)return;
            banners.posted(item);
        }catch(RuntimeException ignored){}
    }
    @Override public void onNotificationRemoved(StatusBarNotification item){refresh();if(banners!=null&&item!=null)banners.removed(item.getKey());}
}
