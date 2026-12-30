package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.net.URL;
import java.util.*;
import java.util.concurrent.*;

public class WorkbenchInstrumentation extends Instrumentation {
    private int checks;
    private void check(boolean value,String label){if(!value)throw new AssertionError(label);checks++;}
    private static final class Node implements LinkGroup.Events {
        final LinkGroup g=new LinkGroup(this);final CountDownLatch ready=new CountDownLatch(1),connected=new CountDownLatch(1);
        final BlockingQueue<byte[]> copies=new LinkedBlockingQueue<>();String report;
        public void changed(){if(!g.invitation.isEmpty())ready.countDown();if(!g.peers.isEmpty())connected.countDown();}
        public void received(String from,byte[] zip){copies.offer(zip);}
        public void report(String text){report=text;}
    }
    private String stage;
    @Override public void onCreate(Bundle b){super.onCreate(b);stage=b.getString("upgrade");start();}
    private void upgrade(Context c)throws Exception{
        ProjectStore store=new ProjectStore(new File(c.getFilesDir(),"projects"));
        SharedPreferences saved=c.getSharedPreferences("upgrade-test",0);
        File config=new File(c.getFilesDir(),"config.json");
        String fingerprint=android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(config.toPath())),2);
        if(stage.equals("before")){
            check(!saved.contains("name"),"Existing fixture");
            String name="Upgrade "+UUID.randomUUID();store.create(name);store.write(name,"upgrade.txt",name);
            check(saved.edit().putString("name",name).putString("config",fingerprint).commit(),"Save marker");
        }else{
            String name=saved.getString("name","");check(name.matches("Upgrade [a-f0-9-]{36}"),"Owned fixture");
            check(store.read(name,"upgrade.txt").equals(name),"Project retained");
            check(fingerprint.equals(saved.getString("config","")),"Settings retained");
            check(Activation.ready(c),"Activated");
            check(Updates.DEFAULT_REPO.equals(Updates.prefs(c).getString("repo",""))&&!Updates.prefs(c).contains("token"),"Public channel");
            check(Updates.prefs(c).getBoolean("daily",false),"Daily enabled");
            check(c.getSystemService(android.app.job.JobScheduler.class).getPendingJob(701)!=null,"Daily after PIN");
            RootfsStore.deleteTree(store.project(name).toPath());saved.edit().clear().commit();
        }
    }
    private void screens(Context c)throws Exception{
        for(Class<?> cls:new Class<?>[]{PhoneActivity.class,SettingsActivity.class,UpdatesActivity.class,LinkActivity.class,RuntimeActivity.class,SessionsActivity.class}){
            Activity screen=startActivitySync(new Intent(c,cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
            check(screen!=null&&!screen.isFinishing(),"Screen "+cls.getSimpleName());runOnMainSync(screen::finish);waitForIdleSync();
        }
        ProjectStore store=new ProjectStore(new File(c.getFilesDir(),"projects"));String name="Test "+UUID.randomUUID();
        store.create(name);
        try{
            store.write(name,"index.html","<!doctype html><title>pending</title><link rel=stylesheet href='style.css'><script src='app.js'></script>");
            store.write(name,"style.css","body{color:rgb(255,133,0)}");store.write(name,"app.js","window.onload=function(){document.title='MOTE_OK '+getComputedStyle(document.body).color}");
            Activity screen=startActivitySync(new Intent(c,PreviewActivity.class).putExtra("project",name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
            java.lang.reflect.Field field=PreviewActivity.class.getDeclaredField("web");field.setAccessible(true);android.webkit.WebView web=(android.webkit.WebView)field.get(screen);
            String[] title={""};long end=SystemClock.elapsedRealtime()+10000;
            do{runOnMainSync(()->title[0]=web.getTitle());if("MOTE_OK rgb(255, 133, 0)".equals(title[0]))break;SystemClock.sleep(150);}while(SystemClock.elapsedRealtime()<end);
            check("MOTE_OK rgb(255, 133, 0)".equals(title[0]),"Preview HTML, JS, CSS: "+title[0]);runOnMainSync(screen::finish);
            if(RootfsStore.prepared(c.getFilesDir(),RootfsCatalog.forAbi(Build.SUPPORTED_ABIS[0]))){
                TerminalSessions manager=TerminalSessions.INSTANCE;CountDownLatch exited=new CountDownLatch(1);String[] text={""};
                runOnMainSync(()->{try{manager.runtimeListener=()->{if(!manager.linuxActive())exited.countDown();};manager.project(c,name,"run");}catch(Exception e){throw new RuntimeException(e);}});
                check(exited.await(15,TimeUnit.SECONDS),"main.sh exited");
                runOnMainSync(()->{text[0]=manager.selected.getEmulator().getScreen().getTranscriptText();manager.runtimeListener=null;manager.close(manager.selected);});
                check(text[0].contains("Hello from Mobile Terminal!"),"Run in project with spaces: "+text[0]);
                if(OpenCodeStore.executable(c.getFilesDir(),RootfsCatalog.forAbi(Build.SUPPORTED_ABIS[0]))){
                    check(!OpenCodeProfile.available(c.getAssets()),"Standard build only");
                    CountDownLatch tui=new CountDownLatch(1),stopped=new CountDownLatch(1);
                    runOnMainSync(()->{try{
                        manager.runtimeListener=()->{
                            if(!manager.linuxActive())stopped.countDown();
                            else if(manager.selected!=null&&manager.selected.getEmulator().getScreen().getTranscriptText().contains("Ask anything"))tui.countDown();
                        };
                        manager.project(c,name,"ai");
                    }catch(Exception e){throw new RuntimeException(e);}});
                    boolean opened=tui.await(90,TimeUnit.SECONDS);runOnMainSync(manager::stopLinux);
                    check(stopped.await(10,TimeUnit.SECONDS),"Project OpenCode exited");
                    runOnMainSync(()->{manager.runtimeListener=null;manager.close(manager.selected);});check(opened,"Project OpenCode TUI");
                }
            }
        }finally{RootfsStore.deleteTree(store.project(name).toPath());}
    }
    @Override public void onStart(){
        Bundle result=new Bundle();Context c=getTargetContext();File work=new File(c.getCacheDir(),"link-test-"+UUID.randomUUID());
        Node host=new Node(),a=new Node(),b=new Node();ExecutorService pool=Executors.newCachedThreadPool();
        try{
            check(Build.HARDWARE.startsWith("ranchu"),"AVD");
            if("empty-runtime".equals(stage)||"restore-runtime".equals(stage)){
                check(!OpenCodeProfile.available(c.getAssets()),"Only the standard disposable test build");
                File files=c.getFilesDir().getCanonicalFile(),saved=new File(files,"runtime-before-ui-test"),current=new File(files,"runtime");
                if("empty-runtime".equals(stage)){
                    check(!saved.exists()&&current.isDirectory()&&current.renameTo(saved),"Preserve original AVD runtime");
                }else{
                    check(saved.isDirectory()&&saved.getCanonicalFile().equals(saved),"Original runtime present");
                    File temp=new File(c.getCacheDir(),"test-runtime-"+UUID.randomUUID());
                    if(current.exists())check(current.renameTo(temp),"Move disposable install aside");
                    check(saved.renameTo(current),"Restore original AVD runtime");
                    if(temp.exists())RootfsStore.deleteTree(temp.toPath());
                }
                result.putString("stream","PASS: "+stage);return;
            }
            if("public".equals(stage)){
                check(Activation.ready(c)&&!Updates.prefs(c).contains("token")&&Updates.DEFAULT_REPO.equals(Updates.prefs(c).getString("repo","")),"Public channel only");
                check(!Updates.check(c),"No higher version expected");
                String status=Updates.prefs(c).getString("status","");
                check(status.equals(Prefs.get(c).t("Новых обновлений нет","No newer update available"))||status.equals(Prefs.get(c).t("Репозиторий доступен. Стабильный релиз не найден.","Repository accessible. No stable release found.")),"GitHub: "+status);
                result.putString("stream","PASS: GitHub public endpoint: "+status);return;
            }
            if(stage!=null){upgrade(c);result.putString("stream","PASS: upgrade "+stage+" checks: "+checks);return;}
            check(work.mkdir(),"fixture");ProjectStore store=new ProjectStore(work);store.create("demo");
            for(int i=0;i<8;i++)store.write("demo","f"+i+".py","# TODO\n# FIXME\n");
            check(Updates.repo("example/example").equals("example/example"),"repo");
            check(Updates.DEFAULT_REPO.equals("vitaliktorr/MOTE"),"Default update channel");
            for(String suffix:new String[]{"","/",".git"})check(Updates.repo("https://github.com/vitaliktorr/MOTE"+suffix).equals(Updates.DEFAULT_REPO),"Repository URL");
            for(String path:new String[]{"x/..","x/y/z","a/b?x","evil.com@a/b","http://github.com/a/b","https://github.com.fake.example/a/b","https://github.com/a/b/releases"}){try{Updates.repo(path);throw new AssertionError();}catch(IOException good){checks++;}}
            check(Updates.redirect(new URL("https://release-assets.githubusercontent.com/path")),"CDN");
            for(String url:new String[]{"http://release-assets.githubusercontent.com/path","https://objects.githubusercontent.com.fake.example/x","https://x@objects.githubusercontent.com/x"})check(!Updates.redirect(new URL(url)),"redirect");
            check(!Updates.prefs(c).contains("token"),"Never replace credentials in tests");
            boolean daily=Updates.prefs(c).getBoolean("daily",false),configured=Updates.prefs(c).contains("repo");
            try{String fake="invalid_offline_test_only";Updates.configure(c,"https://github.com/example/demo.git",fake,true);
                check("example/demo".equals(Updates.prefs(c).getString("repo","")),"Canonical saved repository");
                Updates.configure(c,"example/demo","",true);
                check(!Updates.prefs(c).getString("token","").contains(fake),"encrypted");
                check(c.getSystemService(android.app.job.JobScheduler.class).getPendingJob(701).getIntervalMillis()==86400000L,"daily");
                Updates.configure(c,Updates.DEFAULT_REPO,"",false);
                check(!Updates.prefs(c).contains("token")&&!Updates.prefs(c).contains("iv"),"No token for public channel");
                check(c.getSystemService(android.app.job.JobScheduler.class).getPendingJob(701)==null,"cancel");
            }finally{Updates.clear(c);if(configured)Updates.configure(c,Updates.DEFAULT_REPO,"",daily);}
            File apk=new File(work,"test.apk");try(InputStream in=getContext().getAssets().open("probe.apk")){java.nio.file.Files.copy(in,apk.toPath());}
            StringBuilder hash=new StringBuilder("sha256:");for(byte n:java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(apk.toPath())))hash.append(String.format(Locale.ROOT,"%02x",n&255));
            long current=Updates.version(c.getPackageManager().getPackageInfo(c.getPackageName(),0));
            Updates.verify(c,apk,current+1,hash.toString());checks++;
            try{Updates.verify(c,apk,current+1,"sha256:wrong");throw new AssertionError();}catch(IOException ok){checks++;}
            try{Updates.verify(c,apk,current,hash.toString());throw new AssertionError();}catch(IOException ok){checks++;}
            int[] counts=new int[3];for(int i:LinkGroup.assign(100,new int[]{10,30,60}))counts[i]++;check(Arrays.equals(counts,new int[]{10,30,60}),"percentages");
            try{LinkGroup.assign(10,new int[]{50,51});throw new AssertionError();}catch(IllegalArgumentException ok){checks++;}
            Future<?> server=pool.submit(()->{host.g.host("127.0.0.1");return null;});
            if(!host.ready.await(8,TimeUnit.SECONDS))server.get(1,TimeUnit.SECONDS);
            String invite=host.g.invitation;check(!invite.isEmpty(),"invite");
            try{new Node().g.join(invite.substring(0,invite.length()-1)+(invite.endsWith("a")?"b":"a"));throw new AssertionError();}catch(IOException ok){checks++;}
            Future<?> fa=pool.submit(()->{a.g.join(invite);return null;});if(!a.connected.await(8,TimeUnit.SECONDS))fa.get(1,TimeUnit.SECONDS);
            Future<?> fb=pool.submit(()->{b.g.join(invite);return null;});if(!b.connected.await(8,TimeUnit.SECONDS))fb.get(1,TimeUnit.SECONDS);
            check(host.g.peers.size()==2,"two TLS peers");
            host.g.scan(store,"demo",LinkGroup.sources(store,"demo"),new ArrayList<>(host.g.peers),new int[]{20,30,50});
            check(host.report.contains("TODO 8 · FIXME 8")&&host.report.contains("20% → 2")&&host.report.contains("30% → 3")&&host.report.contains("50% → 5"),"remote file analysis");
            LinkGroup.sendCopy(store,"demo",a.g.peers.get(0));byte[] zip=host.copies.poll(5,TimeUnit.SECONDS);check(zip!=null,"peer ZIP");
            store.importZip("received",new ByteArrayInputStream(zip));check(store.read("received","f1.py").equals("# TODO\n# FIXME\n"),"import");
            LinkGroup.sendCopy(store,"received",host.g.peers.get(1));check(b.copies.poll(5,TimeUnit.SECONDS)!=null,"host ZIP");
            store.write("demo","public/index.html","<p>Link web</p>");
            CountDownLatch ready=new CountDownLatch(1);
            try(LinkServer http=new LinkServer(host.g,store,"demo",new ArrayList<>(host.g.peers),new int[]{20,30,50},()->{})){
                pool.submit(()->{http.serve(ready::countDown);return null;});check(ready.await(5,TimeUnit.SECONDS),"HTTP ready");
                for(int i=0;i<11;i++)try(java.net.Socket s=new java.net.Socket("127.0.0.1",8081)){
                    s.setSoTimeout(5000);String uri=i==10?"/../README.md":"/";
                    s.getOutputStream().write(("GET "+uri+" HTTP/1.1\r\nHost: 127.0.0.1:8081\r\nAccept-Encoding: gzip\r\n\r\n").getBytes("UTF-8"));
                    InputStream response=s.getInputStream();StringBuilder header=new StringBuilder();int value;
                    while((value=response.read())>=0&&header.length()<2048){header.append((char)value);if(header.toString().endsWith("\r\n\r\n"))break;}
                    if(i==10){check(header.toString().contains("404"),"Private path denied");continue;}
                    check(header.toString().contains("200 OK")&&Prefs.read(new java.util.zip.GZIPInputStream(response),512).equals("<p>Link web</p>"),"Valid dynamic gzip");
                }
                check(http.served.toString().equals("[2, 3, 5]"),"Weighted web server requests: "+http.served);
            }
            screens(c);
            result.putString("stream","PASS: "+checks+" Link, updates and workstation checks");
        }catch(Throwable e){result.putString("stream","FAIL: "+checks+" "+android.util.Log.getStackTraceString(e));}
        finally{a.g.close();b.g.close();host.g.close();pool.shutdownNow();try{RootfsStore.deleteTree(work.toPath());}catch(Exception ignored){}finish(result.getString("stream").startsWith("PASS")?-1:0,result);}
    }
}
