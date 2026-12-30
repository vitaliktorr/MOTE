package dev.mobileterminal;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.*;

public final class UpdateJob extends JobService {
    private Thread worker;
    static void schedule(Context c,boolean enabled){
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        if(!enabled){jobs.cancel(701);return;}
        JobInfo job=new JobInfo.Builder(701,new ComponentName(c,UpdateJob.class)).setPersisted(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(86400000L).build();
        if(jobs.schedule(job)!=JobScheduler.RESULT_SUCCESS){Updates.prefs(c).edit().putBoolean("daily",false).apply();throw new IllegalStateException("JobScheduler");}
    }
    static boolean idle(Context c){
        ActivityManager.RunningAppProcessInfo info=new ActivityManager.RunningAppProcessInfo();ActivityManager.getMyMemoryState(info);
        return info.importance>ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE&&!RuntimePreparation.busy&&TerminalSessions.INSTANCE.list().isEmpty()&&!LinkActivity.active;
    }
    @Override public boolean onStartJob(JobParameters params){
        if(!Activation.ready(this)||!Updates.prefs(this).getBoolean("daily",false)||!Updates.working.compareAndSet(false,true))return false;
        Handler main=new Handler(getMainLooper());
        worker=new Thread(()->{
            try{
                if(!Updates.check(this)||Thread.currentThread().isInterrupted())return;
                java.util.concurrent.FutureTask<Boolean> safe=new java.util.concurrent.FutureTask<>(()->idle(this));main.post(safe);
                if(Build.VERSION.SDK_INT>=31&&getPackageManager().canRequestPackageInstalls()&&safe.get()&&getSystemService(NotificationManager.class).areNotificationsEnabled())Updates.install(this,true);
                else Updates.notifyReady(this,new Intent(this,UpdatesActivity.class));
            }catch(Exception e){Updates.status(this,Prefs.get(this).t("Открой обновления MOTE для установки","Open MOTE Updates to install"));}
            finally{Thread current=Thread.currentThread();Updates.working.set(false);main.post(()->{if(worker==current){worker=null;jobFinished(params,false);}});}
        },"github-update");worker.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){if(worker!=null)worker.interrupt();worker=null;return false;}
}
