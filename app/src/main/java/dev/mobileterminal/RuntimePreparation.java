package dev.mobileterminal;

import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.HashSet;
import java.util.Set;

/** User-started, in-process operation. No Activity reference, service or auto-resume. */
final class RuntimePreparation {
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static final Set<Runnable> listeners=new HashSet<>();
    private static Thread worker;
    static volatile boolean busy;
    static volatile String phase="idle",detail="";
    static void listen(Runnable listener){listeners.add(listener);listener.run();}
    static void unlisten(Runnable listener){listeners.remove(listener);}
    private static void report(String value,String text){phase=value;detail=text;main.post(()->{for(Runnable listener:new HashSet<>(listeners))listener.run();});}
    static void start(File files,RootfsCatalog.Image image){
        begin(files,image,false);
    }
    static void installOpenCode(File files,RootfsCatalog.Image image){begin(files,image,true);}
    static void maintenance(File files,RootfsCatalog.Image image,int which){
        if(UpdateStop.active()||busy||TerminalSessions.INSTANCE.linuxActive())return;
        busy=true;report("maintenance","");
        worker=new Thread(()->{
            try{
                if(which==0)RootfsStore.clean(files,image);
                else if(which==1)OpenCodeStore.removePinned(files,image);
                else if(which==2)RootfsStore.removePrepared(files,image);
                report("idle","");
            }catch(Exception e){report("error",e.toString());}
            finally{main.post(()->{busy=false;worker=null;for(Runnable listener:new HashSet<>(listeners))listener.run();});}
        },"runtime-maintenance");worker.start();
    }
    private static void begin(File files,RootfsCatalog.Image image,boolean opencode){
        if(UpdateStop.active()||busy||TerminalSessions.INSTANCE.linuxActive())return;
        busy=true;report(opencode?"OpenCode":"download","");
        worker=new Thread(()->{
            try{
                if(opencode){
                    OpenCodeStore.install(files,image,(done,total)->report("OpenCode",(done/1048576)+" / "+(total/1048576)+" MiB"));
                    report("prepared","");return;
                }
                File archive=RootfsDownload.fetch(files,image,(done,total)->report("download",(done/(1024*1024))+" MiB"+(total>0?" / "+(total/(1024*1024))+" MiB":"")));
                report("extract","");RootfsStore.install(files,image,archive);report("prepared","");
            }catch(Exception e){report("error",e.getMessage()==null?e.toString():e.getMessage());}
            finally{main.post(()->{busy=false;worker=null;for(Runnable listener:new HashSet<>(listeners))listener.run();});}
        },opencode?"opencode-install":"rootfs-prepare");worker.start();
    }
    static void cancel(){if(worker!=null&&!phase.equals("maintenance")){worker.interrupt();report("cancelling","");}}
}
