package dev.mobileterminal;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Bounded, process-scoped command console. Deliberately not advertised as a PTY. */
final class ConsoleSession {
    static final ConsoleSession INSTANCE=new ConsoleSession();
    interface Listener{void changed();}
    private final StringBuilder output=new StringBuilder();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile Process process;
    private volatile boolean busy;
    private volatile boolean stopping;
    private volatile Listener listener;
    private ConsoleSession(){append("Mobile Terminal — Android command console\nNot a Linux / PTY terminal. Commands have this app's Android UID.\n\n");}
    synchronized String text(){return output.toString();}
    boolean busy(){return busy;}
    void listen(Listener l){listener=l;}
    private void changed(){Listener l=listener;if(l!=null)l.changed();}
    private void append(String text){synchronized(this){output.append(text);if(output.length()>65536)output.delete(0,output.length()-49152);}changed();}
    void clear(){synchronized(this){output.setLength(0);}changed();}
    synchronized void execute(String command,File cwd,File home){
        if(busy||UpdateStop.active())return;stopping=false;busy=true;append("$ "+command+"\n");
        worker.execute(()->{
            ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();
            try{
                ProcessBuilder pb=new ProcessBuilder("/system/bin/sh","-c",command).directory(cwd).redirectErrorStream(true);pb.environment().put("HOME",home.getAbsolutePath());pb.environment().put("TMPDIR",new File(home,"tmp").getAbsolutePath());
                if(stopping)return;
                Process p=pb.start();process=p;if(stopping)p.destroy();
                timer.schedule(()->{if(p.isAlive()){append("\n[timeout: 60s]\n");p.destroyForcibly();}},60,TimeUnit.SECONDS);
                try(Reader r=new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8)){char[] b=new char[2048];int n;while((n=r.read(b))!=-1)append(new String(b,0,n));}
                append("\n[exit "+p.waitFor()+"]\n");
            }catch(Exception e){append("\n[error] "+e.getMessage()+"\n");}
            finally{timer.shutdownNow();Process p=process;if(p!=null&&p.isAlive())p.destroyForcibly();process=null;busy=false;changed();}
        });
    }
    void stop(){stopping=true;Process p=process;if(p!=null)p.destroy();}
}
