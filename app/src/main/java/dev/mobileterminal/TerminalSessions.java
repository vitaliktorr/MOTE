package dev.mobileterminal;

import android.content.Context;
import com.termux.terminal.*;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Main-thread, process-lifetime sessions. No Activity retained and no process at home startup. */
final class TerminalSessions extends TerminalLog implements TerminalSessionClient {
    static final TerminalSessions INSTANCE=new TerminalSessions();
    interface Listener { void changed(TerminalSession session); }
    private final ArrayList<TerminalSession> sessions=new ArrayList<>();
    Listener listener;
    TerminalSession selected;
    private LinuxSession linux;
    private boolean closingLinux;
    Runnable runtimeListener;
    String linuxNetworkWarning="";
    private int nextId=1;
    List<TerminalSession> list(){return new ArrayList<>(sessions);}
    TerminalSession create(Context c,File cwd) throws IOException {
        if(UpdateStop.active())throw new IOException(Prefs.get(c).t("Идёт обновление MOTE","Updating MOTE"));
        if(sessions.size()>=4)throw new IOException("Maximum 4 sessions / Не более 4 сессий");
        File home=new File(c.getFilesDir(),"terminal-home"),tmp=new File(c.getFilesDir(),"tmp");
        if((!home.isDirectory()&&!home.mkdirs())||(!tmp.isDirectory()&&!tmp.mkdirs()))throw new IOException("Cannot create shell directories");
        System.loadLibrary("termux");
        TerminalSession s=new TerminalSession("/system/bin/sh",cwd.getCanonicalPath(),new String[]{"sh","-i"},
            new String[]{"HOME="+home,"TMPDIR="+tmp,"PATH=/system/bin:/system/xbin","TERM=xterm-256color","LANG=C.UTF-8","SHELL=/system/bin/sh","PS1=mobile:$PWD $ "},2000,this);
        s.mSessionName="Android "+nextId++;
        // Start inside this guarded call rather than later from View.onSizeChanged.
        s.updateSize(80,24);
        sessions.add(s);selected=s;return s;
    }
    LinuxSession.State linuxState(){return linux==null?LinuxSession.State.IDLE:linux.state();}
    String linuxFailure(){return linux==null?null:linux.failure();}
    int linuxExitStatus(){return linux.terminal().getExitStatus();}
    boolean isLinux(TerminalSession s){return linux!=null&&linux.terminal()==s;}
    TerminalSession runningCode(){
        if(linuxState()!=LinuxSession.State.RUNNING)return null;
        TerminalSession s=linux.terminal();String task=s.mSessionName;
        return s.isRunning()&&("OpenCode".equals(task)||task!=null&&task.startsWith("ai · "))?s:null;
    }
    TerminalSession openCode(Context c)throws IOException{
        TerminalSession active=runningCode();if(active!=null){selected=active;return active;}
        if(!OpenCodeStore.executable(c.getFilesDir(),RootfsCatalog.forAbi(android.os.Build.SUPPORTED_ABIS[0])))
            throw new IOException(Prefs.get(c).t("Сначала установи OpenCode в разделе Linux.","Install OpenCode in Linux first."));
        return launch(c,"OpenCode","/bin/sh","-c","cd /root && exec /usr/local/bin/opencode --standalone");
    }
    boolean linuxActive(){LinuxSession.State s=linuxState();return s!=LinuxSession.State.IDLE&&s!=LinuxSession.State.EXITED;}
    TerminalSession createLinux(Context c)throws IOException{
        return launch(c,null,"/bin/sh","-i");
    }
    TerminalSession project(Context c,String name,String action)throws IOException{
        ProjectStore store=new ProjectStore(new File(c.getFilesDir(),"projects"));
        File dir=store.project(name);if(!dir.isDirectory()||java.nio.file.Files.isSymbolicLink(dir.toPath()))throw new IOException("Project directory");
        String command;
        switch(action){
            case "ai":command="exec /usr/local/bin/opencode --standalone";break;
            case "shell":command="exec /bin/sh -i";break;
            case "run":command="exec /bin/sh ./main.sh";break;
            case "server":command="exec /usr/bin/python3 -I -m http.server 8080 --bind 127.0.0.1";break;
            default:throw new IOException("Unknown action");
        }
        return launch(c,action+" · "+name,"/bin/sh","-c","cd \"$1\" && "+command,"mote","/projects/"+name);
    }
    TerminalSession launch(Context c,String task,String... command)throws IOException{
        if(UpdateStop.active())throw new IOException(Prefs.get(c).t("Идёт обновление MOTE","Updating MOTE"));
        if(linuxActive()){
            if(task!=null)throw new IOException(Prefs.get(c).t("Сначала останови текущую сессию Linux.","Stop the current Linux session first."));
            selected=linux.terminal();return selected;
        }
        if(linux!=null&&linuxState()==LinuxSession.State.EXITED)remove(linux.terminal());
        if(RuntimePreparation.busy)throw new IOException("Wait for runtime preparation");
        if(sessions.size()>=4)throw new IOException("Maximum 4 sessions / Не более 4 сессий");
        RootfsCatalog.Image image=RootfsCatalog.forAbi(android.os.Build.SUPPORTED_ABIS[0]);
        if(!RootfsStore.prepared(c.getFilesDir(),image))throw new IOException("Prepare the verified Debian rootfs first");
        File root=RootfsStore.directory(c.getFilesDir(),image),projects=new File(c.getFilesDir(),"projects"),tmp=new File(c.getCacheDir(),"proot-tmp");
        if((!projects.isDirectory()&&!projects.mkdirs())||(!tmp.isDirectory()&&!tmp.mkdirs()))throw new IOException("Cannot create Linux bind directories");
        for(String name:new String[]{"dev","proc","projects","tmp","root"})java.nio.file.Files.createDirectories(new File(root,name).toPath());
        linuxNetworkWarning=GuestNetwork.configure(c,root)>0?"":"DNS unavailable / DNS недоступен";
        try{OpenCodeProfile.prepare(c.getAssets(),c.getFilesDir(),image);}
        catch(IOException e){
            String warning=Prefs.get(c).t("Профиль Xingchi не применён. Проверь /etc/opencode в Debian. Существующие файлы сохранены.","Xingchi profile not applied. Check Debian /etc/opencode. Existing files preserved.");
            linuxNetworkWarning+=(linuxNetworkWarning.isEmpty()?"":"\n")+warning;
            Ui.toast(c,warning);
        }
        File exchange=null;
        try{exchange=HomeBridge.prepare(c,root);}catch(IOException e){Ui.toast(c,Prefs.get(c).t("Команды mote недоступны. Проверь каталоги Debian.","mote commands unavailable. Check Debian directories."));}
        ProotRuntime.Launch launch=ProotRuntime.withHome(c,root,projects,tmp,exchange,command);
        linux=new LinuxSession();closingLinux=false;
        linux.setListener(value->{
            TerminalSession terminal=value.terminal();
            if(!sessions.contains(terminal))return;
            if(closingLinux&&value.state()==LinuxSession.State.EXITED){remove(terminal);closingLinux=false;}
            if(runtimeListener!=null)runtimeListener.run();
            if(listener!=null)listener.changed(selected);
        });
        linux.start(launch,80,24);
        TerminalSession terminal=linux.terminal();terminal.mSessionName=task==null?"Debian / Linux":task;
        sessions.add(terminal);selected=terminal;return terminal;
    }
    void stopLinux(){if(linux!=null)linux.stop();}
    private void remove(TerminalSession s){sessions.remove(s);if(selected==s)selected=sessions.isEmpty()?null:sessions.get(sessions.size()-1);}
    void close(TerminalSession s){
        if(s==null)return;
        if(isLinux(s)&&linuxActive()){closingLinux=true;linux.stop();return;}
        s.finishIfRunning();remove(s);
    }
    void closeAll(){for(TerminalSession s:list())close(s);if(listener!=null)listener.changed(selected);}
    public void onTextChanged(TerminalSession s){if(listener!=null)listener.changed(s);}
    public void onTitleChanged(TerminalSession s){onTextChanged(s);}
    public void onSessionFinished(TerminalSession s){onTextChanged(s);}
    // OSC clipboard access is disabled: remote applications must not read/write Android clipboard silently.
    public void onCopyTextToClipboard(TerminalSession s,String text){}
    public void onPasteTextFromClipboard(TerminalSession s){}
    public void onBell(TerminalSession s){}
    public void onColorsChanged(TerminalSession s){onTextChanged(s);}
    public void onTerminalCursorStateChange(boolean state){}
    public Integer getTerminalCursorStyle(){return null;}
}
