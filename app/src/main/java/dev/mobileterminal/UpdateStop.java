package dev.mobileterminal;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.termux.terminal.TerminalSession;
import java.util.List;
import java.util.function.Consumer;

/** Main-thread shutdown barrier for a verified, user-requested launcher update only. */
final class UpdateStop {
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static boolean active;
    static boolean active(){return active;}
    static boolean hasWork(){
        TerminalSessions terminals=TerminalSessions.INSTANCE;
        return terminals.linuxActive()||terminals.list().stream().anyMatch(TerminalSession::isRunning)
            ||ConsoleSession.INSTANCE.busy()||RuntimePreparation.busy||LinkActivity.active||ShareActivity.running();
    }
    static void begin(Context c,Consumer<Boolean> done){
        if(active)throw new IllegalStateException("Update in progress");
        active=true;
        TerminalSessions terminals=TerminalSessions.INSTANCE;
        // closeAll removes Android shells immediately. Keep references until their PTYs exit.
        List<TerminalSession> closing=terminals.list();
        long deadline=SystemClock.elapsedRealtime()+35000;
        if(RuntimePreparation.busy)RuntimePreparation.cancel(); // maintenance runs to completion
        LinkActivity.disconnectAll();
        ShareActivity.stopAll();
        ConsoleSession.INSTANCE.stop();
        terminals.closeAll();
        c.stopService(new Intent(c,TerminalService.class));
        main.post(new Runnable(){
            @Override public void run(){
                if(terminals.linuxState()==LinuxSession.State.STOP_FAILED){done.accept(false);return;}
                if(!hasWork()&&!LinkActivity.closing()&&closing.stream().noneMatch(TerminalSession::isRunning)){
                    done.accept(true);return;
                }
                if(SystemClock.elapsedRealtime()>=deadline){done.accept(false);return;}
                main.postDelayed(this,100);
            }
        });
    }
    // Keep starts blocked through the final signature check and PackageInstaller commit.
    static void finish(){active=false;}
}
