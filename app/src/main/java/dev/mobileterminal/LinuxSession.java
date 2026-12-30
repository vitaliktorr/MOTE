package dev.mobileterminal;

import android.os.Handler;
import android.os.Looper;
import android.system.ErrnoException;
import android.system.Os;
import com.termux.terminal.*;

/** One explicitly started PTY guest. No service, autostart, polling or Activity ownership.
 * Main-thread API. EXITED means tracer reaped, not a universal descendant-cleanup proof.
 */
public final class LinuxSession extends TerminalLog implements TerminalSessionClient {
    public enum State { IDLE, RUNNING, STOPPING, STOP_FAILED, EXITED }
    public interface Listener { void changed(LinuxSession session); }
    private final Handler handler=new Handler(Looper.getMainLooper());
    private State state=State.IDLE;
    private TerminalSession terminal;
    private Listener listener;
    private String failure;
    private final Runnable stopDeadline=()->{
        if(state==State.STOPPING){state=State.STOP_FAILED;failure="PRoot did not exit within 5 seconds";notifyChanged();}
    };
    private static void mainThread(){if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("LinuxSession requires main thread");}
    public State state(){mainThread();return state;}
    public TerminalSession terminal(){mainThread();return terminal;}
    public String failure(){mainThread();return failure;}
    public void setListener(Listener value){mainThread();listener=value;}
    public void start(ProotRuntime.Launch launch,int columns,int rows){
        mainThread();
        if(state!=State.IDLE&&state!=State.EXITED)throw new IllegalStateException("Linux session already active");
        if(columns<2||rows<2)throw new IllegalArgumentException("Invalid PTY size");
        System.loadLibrary("termux");
        terminal=new TerminalSession(launch.executable,launch.cwd,launch.arguments(),launch.environment(),2000,this);
        failure=null;state=State.RUNNING;
        try{terminal.updateSize(columns,rows);}catch(RuntimeException e){
            // A native child may already exist if PTY stream setup failed.
            if(terminal.getPid()>0){state=State.STOP_FAILED;failure="PTY setup failed";stop();}
            else{terminal=null;state=State.IDLE;}
            throw e;
        }
        notifyChanged();
    }
    /** Idempotent, asynchronous SIGQUIT; never use terminal.finishIfRunning's SIGKILL.
     * Keep ownership until onSessionFinished; a timeout is not a successful stop.
     */
    public void stop(){
        mainThread();
        if(state==State.IDLE||state==State.EXITED||state==State.STOPPING)return;
        state=State.STOPPING;failure=null;
        try{int pid=terminal.getPid();if(pid>0)Os.kill(pid,3);}
        catch(ErrnoException e){
            // ESRCH can race with the queued exit callback. Still wait for reaping.
            if(e.errno!=android.system.OsConstants.ESRCH){state=State.STOP_FAILED;failure="Cannot signal PRoot: errno "+e.errno;}
        }
        handler.removeCallbacks(stopDeadline);
        if(state==State.STOPPING)handler.postDelayed(stopDeadline,5000);
        notifyChanged();
    }
    private void notifyChanged(){if(listener!=null)listener.changed(this);}
    public void onTextChanged(TerminalSession s){if(s==terminal)notifyChanged();}
    public void onTitleChanged(TerminalSession s){onTextChanged(s);}
    public void onSessionFinished(TerminalSession s){
        if(s!=terminal)return;
        handler.removeCallbacks(stopDeadline);state=State.EXITED;failure=null;notifyChanged();
    }
    public void onCopyTextToClipboard(TerminalSession s,String text){}
    public void onPasteTextFromClipboard(TerminalSession s){}
    public void onBell(TerminalSession s){}
    public void onColorsChanged(TerminalSession s){onTextChanged(s);}
    public void onTerminalCursorStateChange(boolean state){}
    public Integer getTerminalCursorStyle(){return null;}
}
