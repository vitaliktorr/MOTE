package dev.mobileterminal;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;

/** Explicit opt-in only. No wake lock, boot receiver, automatic restart or Linux startup. */
public class TerminalService extends Service {
    @Override public void onCreate(){super.onCreate();
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("terminal","Terminal sessions",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,TerminalActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification=new Notification.Builder(this,"terminal").setSmallIcon(dev.mobileterminal.R.drawable.ic_launcher)
            .setContentTitle("Mobile Terminal").setContentText("Shell sessions · Tap to manage / Сессии shell · Открыть управление")
            .setContentIntent(open).setOngoing(true).build();
        startForeground(42,notification);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){return START_NOT_STICKY;}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){TerminalSessions.INSTANCE.closeAll();super.onDestroy();}
}
