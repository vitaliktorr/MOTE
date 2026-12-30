package dev.mobileterminal.tests;

import android.app.*;
import android.os.Bundle;
import com.termux.terminal.*;
import dev.mobileterminal.ProotRuntime;
import dev.mobileterminal.LinuxSession;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;

/** Offline real PRoot tracing and native Linux ELF through the production JNI PTY.
 * No distribution download, shell emulation, provider call or phone testing.
 */
public class ProotInstrumentation extends Instrumentation implements TerminalSessionClient {
    private TerminalSession session;
    private LinuxSession managed;
    private volatile String transcript="",expected;
    private volatile CountDownLatch text,finished;
    private int checks,childPid;
    private File work,root,projects,tmp;
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        work=new File(getTargetContext().getCacheDir(),"proot-test-"+UUID.randomUUID());
        root=new File(work,"root");projects=new File(work,"projects with spaces");tmp=new File(work,"tmp");
        for(File dir:new File[]{root,projects,tmp,new File(root,"bin"),new File(root,"etc"),new File(root,"projects"),new File(root,"dev"),new File(root,"proc"),new File(root,"usr/bin"),new File(root,"tmp")})check(dir.mkdirs(),"Create fixture "+dir.getName());
        Files.write(new File(root,"tmp/guest-marker").toPath(),"GUEST_TMP".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(root,"etc/mote-probe").toPath(),"GUEST_ROOT".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(projects,"input.txt").toPath(),"PROJECT_BIND".getBytes(StandardCharsets.UTF_8));
        File probe=new File(root,"bin/probe");
        try(InputStream in=getContext().getAssets().open("linux-probe-"+android.os.Build.SUPPORTED_ABIS[0])){Files.copy(in,probe.toPath());}
        check(probe.setExecutable(true,true),"Guest ELF executable bit");
        File guestEnv=new File(root,"usr/bin/env");
        try(InputStream in=getContext().getAssets().open("linux-env-"+android.os.Build.SUPPORTED_ABIS[0])){Files.copy(in,guestEnv.toPath());}
        check(guestEnv.setExecutable(true,true),"Test-only guest env executable bit");
        ProotRuntime.Launch launch=ProotRuntime.command(getTargetContext(),root,projects,tmp,"/bin/probe","argument with spaces","Привет аргумент");
        check(java.util.Arrays.asList(launch.environment()).contains("TMPDIR="+tmp.getCanonicalPath()),"Host temporary directory retained for PRoot");
        String[] args=launch.arguments();args[0]="modified";check(!launch.arguments()[0].equals("modified"),"Immutable argv");
        String[] env=launch.environment();env[0]="modified";check(!launch.environment()[0].equals("modified"),"Immutable environment");
        for(String license:new String[]{"PRoot.COPYING","talloc.LICENSE","libandroid-shmem.LICENSE","runtime-NOTICE.txt"}){
            try(InputStream in=getTargetContext().getAssets().open("licenses/"+license)){check(in.read()!=-1,"Packaged runtime notice "+license);}
        }
        reject(()->ProotRuntime.command(getTargetContext(),root,root,tmp,"/bin/probe"),"Reject overlapping projects");
        reject(()->ProotRuntime.command(getTargetContext(),root,projects,tmp,"relative"),"Reject relative executable");
        reject(()->ProotRuntime.command(getTargetContext(),root,projects,tmp,"/bin/probe","bad\0argument"),"Reject NUL argument");
        File link=new File(work,"linked-root");Files.createSymbolicLink(link.toPath(),root.toPath());
        reject(()->ProotRuntime.command(getTargetContext(),link,projects,tmp,"/bin/probe"),"Reject symlink root");
        runOnMainSync(()->{managed=new LinuxSession();check(managed.state()==LinuxSession.State.IDLE,"Initially idle without process");managed.stop();});
        startProbe(launch);await("LINUX_ELF_READY");awaitChild();
        check(transcript.contains("GUEST_ENV_OK"),"Guest environment, argv and tmp verified inside Linux ELF");
        runOnMainSync(()->{
            boolean rejected=false;try{managed.start(launch,80,24);}catch(IllegalStateException e){rejected=true;}
            check(rejected,"Reject concurrent start without replacing owned session");
        });
        runOnMainSync(()->{session.updateSize(100,30);session.write("Привет Linux\r");});
        await("LINUX_ELF_DONE");check(finished.await(15,TimeUnit.SECONDS),"Guest exit callback");
        check(session.getExitStatus()==23,"Guest exit status propagated through PRoot");
        runOnMainSync(()->check(managed.state()==LinuxSession.State.EXITED,"Natural exit updates lifecycle"));
        check(transcript.contains("INPUT:Привет Linux"),"UTF-8 round trip through guest PTY");
        check(!transcript.contains("FAIL_"),"Guest root, bind, cwd, tty, fork, setsid and resize checks");
        assertChildGone();
        // SIGQUIT gives PRoot the opportunity to terminate traced descendants,
        // including one which called setsid. SIGKILL is NOT a clean-stop API.
        startProbe(launch);await("LINUX_ELF_READY");awaitChild();
        runOnMainSync(()->{managed.stop();check(managed.state()==LinuxSession.State.STOPPING,"Stop waits for tracer exit");managed.stop();});
        check(finished.await(15,TimeUnit.SECONDS),"PRoot SIGQUIT completion");assertChildGone();
        runOnMainSync(()->{check(managed.state()==LinuxSession.State.EXITED,"Managed stop reaped tracer");check(managed.failure()==null,"Stop has no failure");managed.stop();});
        // Freeze only our disposable tracer. Its pending SIGQUIT cannot finish
        // until resumed: exercise the real timeout, not a mocked state change.
        startProbe(launch);await("LINUX_ELF_READY");awaitChild();
        android.os.Process.sendSignal(session.getPid(),19);
        boolean stopped=false;
        for(int i=0;i<60;i++){
            String status=new String(Files.readAllBytes(new File("/proc/"+session.getPid()+"/status").toPath()),StandardCharsets.UTF_8);
            if(Pattern.compile("(?m)^State:\\s+[Tt]").matcher(status).find()){stopped=true;break;}
            Thread.sleep(50);
        }
        check(stopped,"Owned tracer suspended for timeout test");
        CountDownLatch timeout=new CountDownLatch(1);
        runOnMainSync(()->{
            managed.setListener(value->{session=value.terminal();inspect();if(value.state()==LinuxSession.State.STOP_FAILED)timeout.countDown();if(value.state()==LinuxSession.State.EXITED)finished.countDown();});
            managed.stop();
        });
        check(timeout.await(8,TimeUnit.SECONDS),"Bounded stop timeout is reported");
        runOnMainSync(()->{
            check(managed.state()==LinuxSession.State.STOP_FAILED&&managed.failure()!=null,"Timeout retains failed state and ownership");
            boolean rejected=false;try{managed.start(launch,80,24);}catch(IllegalStateException e){rejected=true;}
            check(rejected,"Timeout does not allow replacing a live guest");
        });
        android.os.Process.sendSignal(session.getPid(),18);
        check(finished.await(15,TimeUnit.SECONDS),"Pending SIGQUIT finishes after resume");assertChildGone();
        runOnMainSync(()->check(managed.state()==LinuxSession.State.EXITED&&managed.failure()==null,"Late exit clears stop failure"));
        // This pinned upstream also requests PTRACE_O_EXITKILL. Verify the
        // fallback here, but do not assume every target kernel supports it.
        startProbe(launch);await("LINUX_ELF_READY");awaitChild();
        android.os.Process.sendSignal(session.getPid(),9);
        check(finished.await(15,TimeUnit.SECONDS),"PRoot SIGKILL completion on test kernel");assertChildGone();
        // A distro missing env must fail honestly, not fall back to Android sh.
        check(guestEnv.renameTo(new File(root,"usr/bin/env.disabled")),"Temporarily remove test guest env");
        startProbe(launch);
        check(finished.await(15,TimeUnit.SECONDS),"Missing guest executable exits");
        check(session.getExitStatus()!=0&&!transcript.contains("LINUX_ELF_READY"),"Missing guest env is not a running Linux session");
        check(new String(Files.readAllBytes(new File(projects,"input.txt").toPath()),StandardCharsets.UTF_8).equals("PROJECT_BIND"),"Project preserved after exit and stop");
        result.putString("stream","PASS: "+checks+" real Android offline PRoot/Linux ELF/PTy checks (not a Debian/OpenCode test)\n");finish(Activity.RESULT_OK,result);
    }catch(Throwable error){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(error)+"\nTranscript:\n"+transcript);finish(Activity.RESULT_CANCELED,result);}
    finally{
        if(managed!=null)runOnMainSync(()->{
            if(session!=null&&session.getPid()>0)android.os.Process.sendSignal(session.getPid(),18);
            managed.stop();
        });
        if(finished!=null)try{finished.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
        if(managed!=null)runOnMainSync(()->managed.setListener(null));
        if(childPid>0)try{android.system.Os.kill(childPid,9);}catch(Exception ignored){}
        if(work!=null)try{Files.walkFileTree(work.toPath(),new SimpleFileVisitor<Path>(){
            @Override public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{Files.delete(p);return FileVisitResult.CONTINUE;}
            @Override public FileVisitResult postVisitDirectory(Path p,IOException e)throws IOException{if(e!=null)throw e;Files.delete(p);return FileVisitResult.CONTINUE;}
        });}catch(Exception ignored){}
    }}
    private interface IO{void run()throws Exception;}
    private void reject(IO action,String label)throws Exception{boolean rejected=false;try{action.run();}catch(IOException e){rejected=true;}check(rejected,label);}
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    private void startProbe(ProotRuntime.Launch launch){
        transcript="";expected=null;finished=new CountDownLatch(1);childPid=0;
        runOnMainSync(()->{
            managed.setListener(value->{session=value.terminal();inspect();if(value.state()==LinuxSession.State.EXITED)finished.countDown();});
            managed.start(launch,80,24);session=managed.terminal();
            check(managed.state()==LinuxSession.State.RUNNING,"Managed session running");
        });
    }
    private void await(String wanted)throws Exception{
        expected=wanted;text=new CountDownLatch(1);runOnMainSync(()->inspect());
        check(text.await(15,TimeUnit.SECONDS)&&transcript.contains(wanted),"Await "+wanted);expected=null;
    }
    private void awaitChild()throws Exception{
        await("CHILD_PID:");
        // Explicit delimiter: getTranscriptText may trim the trailing newline.
        expected="CHILD_PID_COMPLETE";text=new CountDownLatch(1);runOnMainSync(()->inspect());
        check(text.await(15,TimeUnit.SECONDS),"Detached child PID line");expected=null;
        Matcher m=Pattern.compile("CHILD_PID:(\\d+);").matcher(transcript);check(m.find(),"Parse child PID");childPid=Integer.parseInt(m.group(1));
    }
    private void assertChildGone()throws Exception{
        // Poll only the owned PID, bounded to 3s; this is a process cleanup test.
        boolean gone=false;for(int i=0;i<60;i++){
            try{android.system.Os.kill(childPid,0);}catch(android.system.ErrnoException e){if(e.errno==android.system.OsConstants.ESRCH){gone=true;break;}throw e;}
            Thread.sleep(50);
        }
        check(gone,"No detached guest child remains");childPid=0;
    }
    private void inspect(){
        if(session!=null&&session.getEmulator()!=null)transcript=session.getEmulator().getScreen().getTranscriptText();
        if(expected!=null&&text!=null&&(transcript.contains(expected)||expected.equals("CHILD_PID_COMPLETE")&&Pattern.compile("CHILD_PID:\\d+;").matcher(transcript).find()))text.countDown();
    }
    public void onTextChanged(TerminalSession s){inspect();}
    public void onSessionFinished(TerminalSession s){inspect();finished.countDown();}
    public void onTitleChanged(TerminalSession s){}
    public void onCopyTextToClipboard(TerminalSession s,String t){}
    public void onPasteTextFromClipboard(TerminalSession s){}
    public void onBell(TerminalSession s){}
    public void onColorsChanged(TerminalSession s){}
    public void onTerminalCursorStateChange(boolean state){}
    public Integer getTerminalCursorStyle(){return null;}
    public void logError(String t,String m){android.util.Log.e(t,m);}
    public void logWarn(String t,String m){}
    public void logInfo(String t,String m){}
    public void logDebug(String t,String m){}
    public void logVerbose(String t,String m){}
    public void logStackTraceWithMessage(String t,String m,Exception e){android.util.Log.e(t,m,e);}
    public void logStackTrace(String t,Exception e){android.util.Log.e(t,"PRoot",e);}
}
