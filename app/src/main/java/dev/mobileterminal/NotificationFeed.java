package dev.mobileterminal;

import android.service.notification.*;

/** System-bound only after explicit access; never retain notification data on disk. */
public final class NotificationFeed extends NotificationListenerService {
    static NotificationFeed connected;
    static Runnable changed;
    private void refresh(){if(changed!=null)changed.run();}
    @Override public void onListenerConnected(){if(!Activation.ready(this)){requestUnbind();return;}connected=this;refresh();}
    @Override public void onListenerDisconnected(){if(connected==this)connected=null;refresh();}
    @Override public void onDestroy(){onListenerDisconnected();super.onDestroy();}
    @Override public void onNotificationPosted(StatusBarNotification item){refresh();}
    @Override public void onNotificationRemoved(StatusBarNotification item){refresh();}
}
