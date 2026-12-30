package dev.mobileterminal.tests;

import android.app.*;
import android.os.Bundle;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;
import dev.mobileterminal.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Isolated cache only. A real request requires a separate explicit emulator-only opt-in. */
public class DebianInstrumentation extends Instrumentation {
    private File work,root,projects,tmp;
    private LinuxSession managed;
    private TerminalSession terminal;
    private int checks,sequence;
    private volatile String transcript="",expected;
    private volatile CountDownLatch output,finished;
    private volatile CountDownLatch paletteClosed;
    private boolean authorized,network,opencode,profile,live;
    private Activity activity;
    private TerminalView view;
    private final StringBuilder samples=new StringBuilder();
    private final java.util.Set<Integer> observed=new java.util.HashSet<>();
    @Override public void onCreate(Bundle args){super.onCreate(args);authorized=args!=null&&"true".equals(args.getString("download"));network=args!=null&&"true".equals(args.getString("network"));opencode=args!=null&&"true".equals(args.getString("opencode"));profile=args!=null&&"true".equals(args.getString("profile"));live=args!=null&&"paid-test".equals(args.getString("live"));start();}
    @Override public void onStart(){Bundle result=new Bundle();try{
        check(authorized,"Explicit download/execute opt-in");
        work=new File(getTargetContext().getCacheDir(),"debian-test-"+UUID.randomUUID());check(work.mkdir(),"Create isolated fixture");
        projects=new File(work,"projects with spaces");tmp=new File(work,"host-tmp");
        check(projects.mkdir()&&tmp.mkdir(),"Create separate projects and PRoot tmp");
        Files.write(new File(projects,"keep.txt").toPath(),"PRESERVE".getBytes(StandardCharsets.UTF_8));
        File config=new File(work,"config.json");Files.write(config.toPath(),"PRESERVE_CONFIG".getBytes(StandardCharsets.UTF_8));
        RootfsCatalog.Image image=RootfsCatalog.forAbi(android.os.Build.SUPPORTED_ABIS[0]);
        File archive=RootfsDownload.fetch(work,image,(done,total)->{});
        check(archive.length()>20*1024*1024,"Real Debian archive downloaded and SHA-256 verified");
        root=RootfsStore.install(work,image,archive);check(RootfsStore.prepared(work,image),"Verified rootfs atomically published");
        for(String dir:new String[]{"dev","proc","projects","tmp","root"})Files.createDirectories(new File(root,dir).toPath());
        if(live)check(!network&&opencode&&!profile&&android.os.Build.HARDWARE.startsWith("ranchu")&&OpenCodeProfile.available(getTargetContext().getAssets()),"Live test guard");
        if(network||live)GuestNetwork.configure(getTargetContext(),root);
        ProotRuntime.Launch interactive=ProotRuntime.command(getTargetContext(),root,projects,tmp,"/bin/sh","-i");
        if(opencode){
            check(android.os.Build.SUPPORTED_ABIS[0].equals("x86_64"),"OpenCode on disposable x86_64 only");
            check(!OpenCodeStore.occupied(work,image),"Empty OpenCode destination");
            OpenCodeStore.install(work,image,(done,total)->{});
            check(OpenCodeStore.executable(work,image),"Verified npm artifact installed in test Debian");
            boolean rejected=false;
            try{OpenCodeStore.install(work,image,(done,total)->{});}catch(IOException e){rejected=e.getMessage().contains("overwritten");}
            check(rejected,"OpenCode installation refuses replacement");
            if(profile){
                check(!network&&!OpenCodeProfile.available(getTargetContext().getAssets()),"Use standard build and no guest DNS snapshot");
                check(OpenCodeProfile.available(getContext().getAssets()),"Test-only personal asset");
                Path path=new File(root,"etc/opencode/opencode.json").toPath();
                Files.createDirectories(path.getParent());Files.write(path,new byte[]{42});
                boolean protectedConfig=false;
                try{OpenCodeProfile.prepare(getContext().getAssets(),work,image);}catch(IOException e){protectedConfig=true;}
                check(protectedConfig&&Files.readAllBytes(path)[0]==42,"Existing configuration protected");Files.delete(path);
                OpenCodeProfile.prepare(getContext().getAssets(),work,image);
                OpenCodeProfile.prepare(getContext().getAssets(),work,image);
                check(Files.getPosixFilePermissions(path).equals(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")),"Private mode 0600");
                org.json.JSONObject json=new org.json.JSONObject(new String(Files.readAllBytes(path),StandardCharsets.UTF_8));
                org.json.JSONObject provider=json.getJSONObject("providers").getJSONObject("xingchi");
                check(provider.getJSONObject("settings").getString("apiKey").equals("invalid-offline-test-only"),"Fake credential only");
                check(provider.getJSONObject("settings").getString("baseURL").equals("https://api.xingchiapi.com/v1")&&!provider.getJSONObject("body").getBoolean("store"),"Xingchi endpoint, store=false");
            }
            sample("before");
        }
        startGuest(interactive);
        runOnMainSync(()->terminal.write("stty -echo; PS1=''; printf 'DEBIAN_BOOT_%s\\n' READY\r"));
        await("DEBIAN_BOOT_READY");
        if(opencode)sample("shell");
        String basic=command(". /etc/os-release; printf 'DIST=%s/%s\\n' \"$ID\" \"$VERSION_CODENAME\"; getconf GNU_LIBC_VERSION; dpkg --print-architecture; printf 'CWD=%s\\n' \"$PWD\"; cat /projects/keep.txt; printf '\\n'; test -t 0 && test -t 1 && printf 'REAL_PTY\\n'; stty size; printf 'TMP=%s\\n' \"$TMPDIR\"; env | grep '^PROOT_' || true");
        check(basic.contains("DIST=debian/bookworm"),"Real Debian shell and release metadata");
        check(basic.contains("glibc 2.36"),"Real dynamically linked glibc program");
        check(basic.contains(image.architecture),"dpkg native architecture");
        check(basic.contains("CWD=/projects")&&basic.contains("PRESERVE"),"Guest cwd and project bind with spaces");
        check(basic.contains("REAL_PTY")&&basic.contains("24 80"),"Debian controlling terminal and initial PTY size");
        check(basic.contains("TMP=/tmp")&&!basic.contains("PROOT_"),"No host PRoot environment leaked");
        String fs=command("f=$(mktemp); printf 'GUEST_TMP' > \"$f\"; printf 'TEMP=%s\\n' \"$f\"; cat \"$f\"; rm \"$f\"; printf '\\n'; printf 'Привет Debian\\n' > /projects/guest.txt; cat /projects/guest.txt; test -r /proc/self/status && test -c /dev/null && printf 'PROC_DEV_OK\\n'");
        check(fs.contains("TEMP=/tmp/")&&fs.contains("GUEST_TMP"),"Guest mktemp writes into guest tmp");
        check(fs.contains("Привет Debian"),"Real shell UTF-8 output and file IO");
        check(fs.contains("PROC_DEV_OK"),"Guest proc and dev mounts available");
        check(command("printf 'LINK_DATA' >/tmp/mote-link-a; ln /tmp/mote-link-a /tmp/mote-link-b && rm /tmp/mote-link-a && test \"$(cat /tmp/mote-link-b)\" = LINK_DATA && printf 'LINK_%s\\n' OK; rm -f /tmp/mote-link-b").contains("LINK_OK"),"PRoot hardlink emulation survives unlink for dpkg");
        check(new String(Files.readAllBytes(new File(projects,"guest.txt").toPath()),StandardCharsets.UTF_8).equals("Привет Debian\n"),"Guest writes reach only fixture project");
        runOnMainSync(()->terminal.updateSize(100,30));
        check(command("stty size").contains("30 100"),"Real Debian PTY resize");
        if(network){
            check(command("getent ahostsv4 deb.debian.org >/tmp/mote-dns && printf 'DNS_%s\\n' OK").contains("DNS_OK"),"Guest glibc resolves Debian mirror using Android DNS snapshot");
            String apt="apt-get -o APT::Sandbox::User=root -o Acquire::Retries=0 -o Acquire::http::Timeout=20 -o Acquire::https::Timeout=20 -o Acquire::Languages=none";
            // Start with the image's HTTP repositories plus Debian archive signatures.
            // Never disable signature/validity checks or TLS peer verification.
            check(command(apt+" -o APT::Update::Error-Mode=any update >/tmp/mote-apt.log 2>&1 && printf 'APT_INDEX_%s\\n' OK; tail -n 8 /tmp/mote-apt.log",180).contains("APT_INDEX_OK"),"Signed Debian package indexes verified by apt/gpgv");
            check(command("DEBIAN_FRONTEND=noninteractive "+apt+" install -y --no-install-recommends ca-certificates curl >/tmp/mote-install.log 2>&1 && printf 'APT_INSTALL_%s\\n' OK; tail -n 12 /tmp/mote-install.log",240).contains("APT_INSTALL_OK"),"Real package installation including maintainer scripts");
            check(command("curl --fail --silent --show-error --connect-timeout 20 --max-time 45 https://deb.debian.org/debian/README -o /tmp/mote-https && test -s /tmp/mote-https && printf 'HTTPS_%s\\n' VERIFIED",60).contains("HTTPS_VERIFIED"),"Guest HTTPS with installed CA verification, no insecure flags");
            check(command("DEBIAN_FRONTEND=noninteractive "+apt+" install -y --no-install-recommends python3 git >/tmp/mote-dev.log 2>&1 && git --version && python3 -I -V; tail -n 6 /tmp/mote-dev.log",240).contains("Python 3."),"Debian Git and Python modules");
            check(command("mkdir -p /projects/web; cd /projects/web; echo MOTE_PREVIEW > index.html; /usr/bin/python3 -I -m http.server 8080 --bind 127.0.0.1 >/tmp/server.log 2>&1 & server=$!; curl --retry 4 --retry-connrefused --retry-delay 1 -fsS --max-time 5 http://127.0.0.1:8080/index.html; kill $server; wait $server; cd /projects",45).contains("MOTE_PREVIEW"),"Loopback HTTP server served project file");
        }
        // Interactive read validates input, not merely a pre-generated UTF-8 output.
        runOnMainSync(()->terminal.write("printf 'INPUT_%s\\n' READY; IFS= read -r line; printf 'REPLY:%s\\n' \"$line\"\r"));
        await("INPUT_READY");runOnMainSync(()->terminal.write("Привет Linux из PTY\r"));await("REPLY:Привет Linux из PTY");
        if(profile){
            String catalog=command("opencode models --standalone >/tmp/mote-models; cat /tmp/mote-models",120);
            java.util.List<String> rows=Files.readAllLines(new File(root,"tmp/mote-models").toPath());
            check(rows.size()==5,"Exactly five models, got "+rows.size());
            for(String id:new String[]{"gpt-6.3-astra","gpt-6.2-sol","gpt-6.2-astra","gpt-6.1-sol","gpt-6.1-terra"})check(rows.contains("xingchi/"+id),"Catalog contains "+id);
        }else if(live){
            OpenCodeProfile.prepare(getTargetContext().getAssets(),work,image);
            command("mkdir /projects/demo && cd /projects/demo");
            task("Create a tiny counter web page in index.html with separate style.css and app.js. Include MOTE_ONE in HTML. Use file tools only, no network or external resources, no explanation.","MOTE_ONE");
            task("In index.html replace MOTE_ONE with MOTE_TWO. Use only file tools. No explanation.","MOTE_TWO");
        }else if(opencode)testOpenCode();
        runOnMainSync(()->terminal.write("exit 23\r"));
        check(finished.await(15,TimeUnit.SECONDS),"Debian shell exited");check(terminal.getExitStatus()==23,"Real shell exit23 propagated");
        // Start a new real shell, then explicitly stop it through the manager.
        startGuest(interactive);runOnMainSync(()->terminal.write("printf 'STOP_%s\\n' READY\r"));await("STOP_READY");
        if(opencode){
            runOnMainSync(()->terminal.write("opencode --standalone\r"));
            await("Ask anything",120);await(profile||live?"GPT-6.3 Astra":"No provider selected",30);
            check(terminal.getEmulator().isAlternateBufferActive(),"TUI restarted in alternate screen");
            sample("restarted");
        }
        runOnMainSync(()->managed.stop());check(finished.await(15,TimeUnit.SECONDS),"Managed stop of real Debian shell");
        if(opencode){sample("stopped");for(int pid:observed)check(!new File("/proc/"+pid).exists(),"Observed PID released: "+pid);}
        check(new String(Files.readAllBytes(new File(projects,"keep.txt").toPath()),StandardCharsets.UTF_8).equals("PRESERVE"),"Project survives Debian start/exit/stop");
        check(new String(Files.readAllBytes(config.toPath()),StandardCharsets.UTF_8).equals("PRESERVE_CONFIG"),"Configuration untouched");
        result.putString("stream","PASS: "+checks+" real Debian/glibc shell/PTy checks (official pinned rootfs; "+(network?"DNS/signed apt/install/HTTPS verified; ":"")+(opencode?"OpenCode 2.7.0 tested; ":"no OpenCode; ")+(live?"two paid tasks":"no provider requests")+")\n"+samples);
    }catch(Throwable e){result.putString("stream",live?"FAIL: live test at check "+checks+" "+e.getClass().getSimpleName()+"\n"+samples:"FAIL: "+android.util.Log.getStackTraceString(e)+"\n"+samples+"\nTranscript:\n"+transcript);}
    finally{
        if(managed!=null)runOnMainSync(()->managed.stop());
        if(finished!=null)try{finished.await(8,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
        if(managed!=null)runOnMainSync(()->managed.setListener(null));
        if(work!=null&&(finished==null||finished.getCount()==0))try{Files.walkFileTree(work.toPath(),new SimpleFileVisitor<Path>(){
            public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{Files.delete(p);return FileVisitResult.CONTINUE;}
            public FileVisitResult postVisitDirectory(Path p,IOException e)throws IOException{if(e!=null)throw e;Files.delete(p);return FileVisitResult.CONTINUE;}
        });}catch(Exception failure){result.putString("stream","FAIL: test fixture cleanup: "+failure);}
        finish(result.getString("stream").startsWith("PASS:")?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }}
    private void task(String prompt,String token)throws Exception{
        String cmd="timeout 150 opencode run --standalone '"+prompt+"' >/tmp/result 2>&1; echo $? >/tmp/rc; printf 'END_%s\\n' "+token+"\r";
        runOnMainSync(()->terminal.write(cmd));
        expected="END_"+token;output=new CountDownLatch(1);runOnMainSync(this::inspect);
        for(int i=0;i<32&&!output.await(5,TimeUnit.SECONDS);i++)if(i<3||i%6==0)sample(token+"+"+(5*i+5));
        check(output.getCount()==0,"Model timeout");expected=null;
        String log=new String(Files.readAllBytes(new File(root,"tmp/result").toPath()),StandardCharsets.UTF_8).toLowerCase(java.util.Locale.ROOT);
        for(String s:new String[]{"401","403","404","429","502","invalid","error","not found","unknown","timeout","certificate","unsupported","denied","quota","unauthorized","connect","permission","bad request","rate limit","write","edit"})if(log.contains(s))samples.append(s).append(' ');
        String rc=new String(Files.readAllBytes(new File(root,"tmp/rc").toPath()),StandardCharsets.UTF_8).trim();
        if(rc.matches("[0-9]{1,3}"))samples.append("rc=").append(rc).append('\n');
        check(rc.equals("0"),"CLI failed");
        for(String file:new String[]{"index.html","style.css","app.js"})check(new File(projects,"demo/"+file).length()>0,"Missing file");
        check(new String(Files.readAllBytes(new File(projects,"demo/index.html").toPath()),StandardCharsets.UTF_8).contains(token),"HTML content");
    }
    private void testOpenCode()throws Exception{
        // Empty test-owned HOME, no inherited credentials or project config. Deny all providers.
        File settings=new File(root,"root/.config/opencode");Files.createDirectories(settings.toPath());
        Files.write(new File(settings,"opencode.json").toPath(),("{\"$schema\":\"https://opencode.ai/config.json\",\"update\":\"disable\",\"policies\":[{\"action\":\"provider.use\",\"resource\":\"*\",\"effect\":\"deny\"}]}").getBytes(StandardCharsets.UTF_8));
        String version=command("opencode --version; printf 'OPENCODE_RC=%s\\n' \"$?\"",120);
        check(version.contains("2.7.0")&&version.contains("OPENCODE_RC=0"),"Real OpenCode version executes under PRoot");
        check(command("opencode --help",120).contains("standalone"),"OpenCode CLI help executes");
        runOnMainSync(()->terminal.write("opencode --standalone; printf '\\nTUI_RETURN_%s\\n' DONE\r"));
        await("Ask anything",120);
        await("No provider selected",30);await("ctrl+p commands",30);
        check(terminal.getEmulator().isAlternateBufferActive(),"Full-screen TUI ready without a provider");
        sample("tui");
        Class<?> type=getTargetContext().getClassLoader().loadClass("dev.mobileterminal.TerminalSessions");
        java.lang.reflect.Field instance=type.getDeclaredField("INSTANCE"),selected=type.getDeclaredField("selected");
        instance.setAccessible(true);selected.setAccessible(true);Object manager=instance.get(null);
        selected.set(manager,terminal);
        activity=startActivitySync(new android.content.Intent().setClassName(getTargetContext(),"dev.mobileterminal.TerminalActivity").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();view=(TerminalView)activity.getCurrentFocus();
        check(view!=null,"TerminalView focused");
        key("SHIFT");input("mOTE Привет");
        await("MOTE Привет",30);
        key("LEFT");input("!");await("MOTE Приве!т");
        key("RIGHT");input("X");await("MOTE Приве!тX");
        int columns=terminal.getEmulator().mColumns;
        runOnMainSync(()->view.setTextSize(18));waitForIdleSync();
        check(terminal.getEmulator().mColumns!=columns,"OpenCode PTY resized");
        input("Y");await("MOTE Приве!тXY");
        key("ALT");input("a");input("Z");await("ZMOTE Приве!тXY");
        key("SHIFT");key("TAB");await("Plan");
        key("CTRL");input("p");await("Search commands");
        paletteClosed=new CountDownLatch(1);key("ESC");
        check(paletteClosed.await(15,TimeUnit.SECONDS),"Esc dismisses palette before next keystroke");
        input("Q");await("ZQMOTE Приве!тXY");
        sample("editing");
        key("CTRL");input("z");await("TUI_RETURN_DONE");
        check(!terminal.getEmulator().isAlternateBufferActive(),"Suspend returned to Debian");
        runOnMainSync(()->terminal.write("fg; printf '\\nTUI_EXIT_%s\\n' DONE\r"));
        await("ZQMOTE Приве!тXY");
        key("CTRL");input("c");await("Ask anything");
        input("/exit");await("/exit");
        runOnMainSync(()->terminal.write("\r"));
        await("TUI_EXIT_DONE",30);
        check(!terminal.getEmulator().isAlternateBufferActive(),"Shell screen restored");
        sample("after-exit");runOnMainSync(()->activity.finish());waitForIdleSync();selected.set(manager,null);view=null;
    }
    private void input(String text){runOnMainSync(()->view.onCreateInputConnection(new android.view.inputmethod.EditorInfo()).commitText(text,1));}
    private void key(String name){runOnMainSync(()->{
        java.util.ArrayList<android.view.View> matches=new java.util.ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(matches,"terminal "+name,android.view.View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        check(matches.size()==1,"Find key "+name);matches.get(0).performClick();
    });}
    private void sample(String phase)throws IOException{
        samples.append(phase).append(" appPssKiB=").append(new ResourceMonitor().sample(getTargetContext()).pss/1024);
        int uid=android.os.Process.myUid(),self=android.os.Process.myPid();
        for(File dir:new File("/proc").listFiles()){
            if(!dir.getName().matches("[0-9]+"))continue;
            int pid=Integer.parseInt(dir.getName());if(pid==self)continue;
            try{if(android.system.Os.stat(dir.getPath()).st_uid!=uid)continue;}catch(android.system.ErrnoException e){continue;}
            observed.add(pid);samples.append(" pid=").append(pid);
            for(String line:Files.readAllLines(new File(dir,"status").toPath()))if(line.startsWith("Name:")||line.startsWith("VmRSS:")||line.startsWith("PPid:"))samples.append(' ').append(line.trim());
            try(BufferedReader in=new BufferedReader(new FileReader(new File(dir,"smaps_rollup").exists()?new File(dir,"smaps_rollup"):new File(dir,"smaps")))){
                int pss=0;String line;while((line=in.readLine())!=null)if(line.startsWith("Pss:"))pss+=Integer.parseInt(line.trim().split("\\s+")[1]);samples.append(" PssKiB=").append(pss);
            }catch(IOException e){samples.append(" Pss unavailable");}
        }
        samples.append('\n');
    }
    private void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    private void startGuest(ProotRuntime.Launch launch){
        transcript="";expected=null;finished=new CountDownLatch(1);
        runOnMainSync(()->{
            if(managed==null)managed=new LinuxSession();
            managed.setListener(value->{terminal=value.terminal();inspect();if(value.state()==LinuxSession.State.EXITED)finished.countDown();});
            managed.start(launch,80,24);terminal=managed.terminal();
        });
    }
    private void inspect(){
        if(view!=null)view.onScreenUpdated();
        if(terminal!=null&&terminal.getEmulator()!=null)transcript=terminal.getEmulator().getScreen().getTranscriptText();
        if(paletteClosed!=null&&!transcript.contains("Search commands")&&transcript.contains("ZMOTE Приве!тXY"))paletteClosed.countDown();
        if(expected!=null&&output!=null&&transcript.contains(expected))output.countDown();
    }
    private void await(String marker)throws Exception{
        await(marker,30);
    }
    private void await(String marker,int seconds)throws Exception{
        expected=marker;output=new CountDownLatch(1);runOnMainSync(()->inspect());
        boolean seen=output.await(seconds,TimeUnit.SECONDS);
        if(!seen&&opencode){sample("timeout");samples.append("cols=").append(terminal.getEmulator().mColumns).append(" rows=").append(terminal.getEmulator().mRows).append(" alt=").append(terminal.getEmulator().isAlternateBufferActive());}
        check(seen,"Await "+marker);expected=null;
    }
    private String command(String script)throws Exception{
        return command(script,30);
    }
    private String command(String script,int seconds)throws Exception{
        String marker="DEBIAN_COMMAND_DONE_"+(++sequence);
        runOnMainSync(()->terminal.write(script+"; printf '\\nDEBIAN_COMMAND_%s_"+sequence+"\\n' DONE\r"));
        await(marker,seconds);return transcript;
    }
}
