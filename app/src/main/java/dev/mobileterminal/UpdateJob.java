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
    @Override public boolean onStartJob(JobParameters params){
        if(!Activation.ready(this)||!Updates.prefs(this).getBoolean("daily",false)||!Updates.working.compareAndSet(false,true))return false;
        Handler main=new Handler(getMainLooper());
        worker=new Thread(()->{
            try{
                Updates.check(this,false);
                if(!Thread.currentThread().isInterrupted())AppCatalog.daily(this);
            }catch(Exception e){Updates.status(this,Prefs.get(this).t("Проверь настройки уведомлений","Check notification settings"));}
            finally{Thread current=Thread.currentThread();Updates.working.set(false);main.post(()->{if(worker==current){worker=null;jobFinished(params,false);}});}
        },"github-update");worker.start();return true;
    }
    @Override public boolean onStopJob(JobParameters params){if(worker!=null)worker.interrupt();worker=null;return false;}
}
