package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.View.MeasureSpec;
import java.io.*;
import java.net.URL;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONArray;
import org.json.JSONObject;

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
    private void disconnected(Future<?> connection)throws Exception{
        try{connection.get(5,TimeUnit.SECONDS);}catch(ExecutionException e){
            if(!(e.getCause() instanceof EOFException||e.getCause() instanceof java.net.SocketException||e.getCause() instanceof javax.net.ssl.SSLException))throw e;
        }
    }
    @Override public void onCreate(Bundle b){super.onCreate(b);stage=b.getString("upgrade");start();}
    // Android posts and cancels notifications asynchronously, outside the activity's main looper.
    private Notification notice(NotificationManager nm,String tag,int id){
        for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications())
            if(n.getId()==id&&Objects.equals(n.getTag(),tag))return n.getNotification();
        return null;
    }
    private Notification awaitNotice(NotificationManager nm,String tag,int id,boolean visible){
        long end=SystemClock.elapsedRealtime()+3000;
        do{
            Notification current=notice(nm,tag,id);
            if((current!=null)==visible)return current;
            SystemClock.sleep(25);
        }while(SystemClock.elapsedRealtime()<end);
        throw new AssertionError("Notification "+id+" did not "+(visible?"appear":"clear"));
    }
    private void checkDismissed(NotificationManager nm,String tag,int id,Runnable repeat){
        nm.cancel(tag,id);awaitNotice(nm,tag,id,false);repeat.run();
        long end=SystemClock.elapsedRealtime()+750;
        do{
            if(notice(nm,tag,id)!=null)throw new AssertionError("Repeated notification "+id);
            SystemClock.sleep(25);
        }while(SystemClock.elapsedRealtime()<end);
        check(notice(nm,tag,id)==null,"No repeat alert "+id);
    }
    private void alerts(Context c)throws Exception{
        check(Activation.ready(c)&&!OpenCodeProfile.available(c.getAssets()),"Activated standard AVD only");
        android.graphics.Paint font=new android.graphics.Paint();font.setTypeface(Ui.regular(c));
        check(font.hasGlyph("Я")&&font.hasGlyph("ё"),"Roboto Russian");
        font.setTypeface(Ui.mono(c));check(font.hasGlyph("Я")&&font.measureText("..") == font.measureText("ШШ"),"Roboto Mono fixed width");
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        check(!Updates.apk(c).exists()&&!Updates.prefs(c).contains("offered"),"Clean offer state");
        String old=Updates.prefs(c).getString("status",null);
        try{
            Updates.offer(c,999,"v9.9.9",1234567);
            check(nm.getNotificationChannel(Updates.CHANNEL).getImportance()==NotificationManager.IMPORTANCE_HIGH,"High importance channel");
            Notification alert=awaitNotice(nm,null,702,true);
            check(alert!=null&&alert.contentIntent!=null&&alert.actions.length==1&&alert.actions[0].actionIntent!=null,"Download notification action");
            check(alert.extras.getString(Notification.EXTRA_TITLE).contains("v9.9.9"),"Release label");
            checkDismissed(nm,null,702,()->Updates.offer(c,999,"v9.9.9",1234567));
            check(!Updates.apk(c).exists(),"No download when offering");
        }finally{Updates.forgetOffer(c);Updates.status(c,old);}
        Activity a=startActivitySync(new Intent(c,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
        try{
            android.widget.FrameLayout root=a.findViewById(android.R.id.content);
            Notification n=new Notification.Builder(c,Updates.CHANNEL).setSmallIcon(R.drawable.ic_notifications).setContentTitle("Example title").setContentText("Example message").setVisibility(Notification.VISIBILITY_PUBLIC).build();
            android.service.notification.StatusBarNotification sample=new android.service.notification.StatusBarNotification("test.app","test.app",123,"test",10001,100,0,n,android.os.Process.myUserHandle(),System.currentTimeMillis());
            check(NotificationFeed.allowed(sample),"Public banner");
            n.visibility=Notification.VISIBILITY_SECRET;check(!NotificationFeed.allowed(sample),"Skip secret notifications");n.visibility=Notification.VISIBILITY_PUBLIC;
            runOnMainSync(()->{
                HomeBanner banner=new HomeBanner(a,root,Prefs.get(a));int initial=root.getChildCount();
                banner.posted(sample);check(root.getChildCount()==initial+1,"Banner shown");
                banner.removed(sample.getKey());check(root.getChildCount()==initial,"Banner dismissed");
                n.visibility=Notification.VISIBILITY_PRIVATE;banner.posted(sample);
                java.util.ArrayList<android.view.View> views=new java.util.ArrayList<>();root.findViewsWithText(views,"Example",android.view.View.FIND_VIEWS_WITH_TEXT);
                check(views.isEmpty()&&root.getChildCount()==initial+1,"Private text hidden");banner.detach();
            });
        }finally{runOnMainSync(a::finish);}
    }
    private void upgrade(Context c)throws Exception{
        ProjectStore store=new ProjectStore(new File(c.getFilesDir(),"projects"));
        SharedPreferences saved=c.getSharedPreferences("upgrade-test",0);
        File config=new File(c.getFilesDir(),"config.json");
        String fingerprint=android.util.Base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(config.toPath())),2);
        if(stage.equals("before")){
            check(!saved.contains("name"),"Existing fixture");
            if(Arrays.asList(getContext().getAssets().list("")).contains("upgrade.apk")){
                check(Activation.ready(c)&&!Updates.apk(c).exists()&&!Updates.prefs(c).contains("token"),"Clean public AVD");
                File tmp=File.createTempFile("update-test-",".apk",c.getCacheDir());
                try{
                    try(InputStream in=getContext().getAssets().open("upgrade.apk")){java.nio.file.Files.copy(in,tmp.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
                    StringBuilder digest=new StringBuilder("sha256:");
                    for(byte n:java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(tmp.toPath())))digest.append(String.format(Locale.ROOT,"%02x",n&255));
                    long code=Updates.version(c.getPackageManager().getPackageInfo(c.getPackageName(),0))+1;
                    Updates.verify(c,tmp,code,digest.toString());
                    check(tmp.renameTo(Updates.apk(c)),"Cache real signed APK");
                    check(Updates.prefs(c).edit().putLong("code",code).putString("digest",digest.toString()).commit(),"Save identity");
                }finally{tmp.delete();}
            }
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
    private void homeAndInvites(Context c)throws Exception{
        String invite="coop2:192.168.1.7/"+LanTls.code(new byte[32])+"/"+LanTls.secret();
        com.google.zxing.common.BitMatrix matrix=CoopInvite.qr(invite);int w=matrix.getWidth();byte[] pixels=new byte[w*w];
        for(int y=0;y<w;y++)for(int x=0;x<w;x++)pixels[x*w+w-1-y]=matrix.get(x,y)?0:(byte)255;
        String scanned=CoopInvite.read(new com.google.zxing.PlanarYUVLuminanceSource(pixels,w,w,0,0,w,w,false));
        CoopInvite decoded=CoopInvite.parse(scanned);
        check(decoded.code.equals(invite)&&decoded.address.equals("192.168.1.7")&&decoded.identity.length()==10,"Rotated QR round-trip");
        check(CoopInvite.parse(invite).code.equals(invite)&&CoopInvite.parse(invite.substring(6)).code.equals(invite.substring(6)),"Old invitations");
        for(String bad:new String[]{"",scanned+"/",scanned+"?a",scanned.substring(0,scanned.length()-1),scanned.replace("192.168.1.7","8.8.8.8"),scanned.replace("192.168.1.7","localhost"),scanned.replace("192.168.1.7","127.0.0.1"),scanned.replace("join#","join/"),scanned.replace("coop2:","")}){
            try{CoopInvite.parse(bad);throw new AssertionError("Invalid invite");}catch(IOException expected){checks++;}
        }
        SharedPreferences scratch=c.getSharedPreferences("home-test",0);scratch.edit().clear().commit();
        Map<String,String> names=new LinkedHashMap<>();for(String id:new String[]{"linux","ai","projects","terminal","web/demo","monitor","settings","link","console"})names.put(id,id);
        HomeLayout layout=new HomeLayout(scratch,names.keySet());
        check(layout.slots.equals(Arrays.asList("linux","ai","projects","terminal","web/demo")),"Initial order");
        layout.move("ai",7);layout.pin("web/demo",false);layout.write(scratch.edit()).commit();
        layout=new HomeLayout(scratch,names.keySet());check(layout.slots.get(1).isEmpty()&&layout.slots.get(7).equals("ai")&&!layout.slots.contains("web/demo"),"Gaps and web unpin");
        for(String id:names.keySet())layout.pin(id,true);layout.move("ai",8);layout.write(scratch.edit()).commit();
        layout=new HomeLayout(scratch,names.keySet());check(layout.slots.get(8).equals("ai")&&layout.slots.size()==9,"Cross-page swap");
        scratch.edit().clear().commit();
        org.json.JSONArray grid=new org.json.JSONArray("[4,4,[0,12,2,1],[6,0,4,1]]");Prefs prefs=Prefs.parse(Prefs.DEFAULT);
        HomePlan plan=new HomePlan(layout,prefs,grid,names);
        plan.parse("home\tmove\tai\t1\nhome\trename\tai\tCode\nhome\tcolor\tai\t#123456\ntheme\tset\tviolet\nwidget\tset\tclock\t2\t3\t2\t1\n");
        check(plan.layout.slots.get(0).equals("ai")&&plan.layout.label("ai","").equals("Code")&&plan.grid.getJSONArray(2).getInt(1)==9,"Draft effect");
        check(layout.slots.get(8).equals("ai")&&layout.styles.length()==0&&grid.getJSONArray(2).getInt(1)==12&&prefs.json.getString("theme").equals("orange"),"Preview isolation");
        String spec="{\"title\":\"My Feed\",\"pages\":[\"{rows.0.price} USD\",\"{$count}\"],\"buttons\":[[\"More\",\"next\"]],\"url\":\"https://example.com/prices\"}";
        HomePlan live=new HomePlan(layout,prefs,grid,names);
        live.parse("live\tset\tprices\t2\t1\t"+spec+"\nconfig\tset\tkeyboardHeight\t42\nconfig\tset\textraKeys\tESC,TAB\nproject\tpin\tweb\tTool\nproject\tpin\tfile\tTool\tindex.html\nproject\tpin\trun\tTool\nproject\tpin\tcode\tTool\nproject\tpin\tfolder\tTool\n");
        LiveSpec panel=LiveSpec.from(live.grid.getJSONArray(4));
        check(panel.id.equals("prices")&&panel.seconds==300&&live.summary.toString().contains("https://example.com/prices"),"Feed review");
        check(panel.render(0,LiveSpec.parse("{\"rows\":[{\"price\":95.7}]}"),Collections.emptyMap()).equals("95.7 USD"),"JSON feed lookup");
        check(panel.render(1,null,Collections.singletonMap("$count","3")).equals("3"),"Local value");
        check(live.settings.json.getInt("keyboardHeight")==42&&live.settings.json.getJSONArray("extraKeys").length()==2&&prefs.json.getInt("keyboardHeight")==36,"Keyboard preview");
        check(live.layout.pins.contains("web/Tool")&&live.layout.pins.contains("file/Tool/index.html")&&!layout.pins.contains("web/Tool"),"Project shortcuts preview");
        File scratchDir=new File(c.getCacheDir(),"pin-test-"+UUID.randomUUID());
        try{
            ProjectStore store=new ProjectStore(scratchDir);store.create("Tool");
            try{live.validateProjects(store);throw new AssertionError("Missing index");}catch(IOException expected){checks++;}
            store.write("Tool","index.html","<title>Fixt</title>");live.validateProjects(store);check(live.projects.size()==5,"All project shortcut kinds");
        }finally{RootfsStore.deleteTree(scratchDir.toPath());}
        HomePlan sources=new HomePlan(layout,prefs,grid,names);sources.parse("project\tsource\tCustom MOTE\n");check("Custom MOTE".equals(sources.source),"Source proposal");
        HomePlan remove=new HomePlan(layout,prefs,live.grid,names);remove.parse("live\tremove\tprices\n");check(remove.grid.toString().equals(grid.toString()),"Panel removal");
        for(String bad:new String[]{"project\tpin\tfile\tTool\t../other","project\tsource\t../private","config\tset\tcolumns\t8","config\tset\teco\t1","config\tset\tfoo\ttrue","live\tset\t../id\t1\t1\t"+spec,"live\tset\tx\t1\t1\t"+spec.replace("https:","http:"),"live\tset\tx\t1\t1\t"+spec.replace("example.com","localhost"),"live\tset\tx\t1\t1\t"+spec.replace("next","exec"),"live\tset\tx\t1\t1\t"+spec.replace("prices","prices?key=fixture"),"live\tset\tx\t1\t1\t"+spec.replace("My Feed","\\u0000")}){
            try{new HomePlan(layout,prefs,grid,names).parse(bad);throw new AssertionError("Invalid workbench draft");}catch(IllegalArgumentException expected){checks++;}
        }
        JSONArray feed=new JSONArray();
        for(int i:new int[]{12,9,11,10})feed.put(new JSONObject().put("draft",i==12).put("prerelease",i>=10).put("tag_name","v1.0.1").put("assets",new JSONArray().put(new JSONObject().put("name","MOTE-"+i+".apk"))));
        check(Updates.select(feed,9,false)==null&&Updates.select(feed,8,false).code==9,"Stable excludes prereleases");
        check(Updates.select(feed,10,true).code==11&&Updates.select(feed,11,true)==null,"Opt-in same version, newer build, no draft");
        for(String bad:new String[]{"home\tmove\tai\t0","home\tmove\tai\t99","home\tpin\tunknown","home\trename\tai\tFoo\u202eBar","theme\taccent\tbad","theme\tset\tred","widget\tset\tclock\t1\t1\t2\t1","widget\tset\tmonitor\t1\t1\t1\t1","exec\tsh\tcmd",String.join("\n",Collections.nCopies(49,"home\tpin\tai"))}){
            try{new HomePlan(layout,prefs,grid,names).parse(bad);throw new AssertionError("Invalid draft");}catch(IllegalArgumentException expected){checks++;}
        }
    }
    private void sharing(Context c,File work,ExecutorService pool)throws Exception{
        ProjectStore store=new ProjectStore(work);
        store.importZip("Source",c.getAssets().open("mote-source.zip"));
        check(store.read("Source","app/src/main/java/dev/mobileterminal/HomeActivity.java").contains("class HomeActivity"),"Embedded source");
        check(store.read("Source","tools/build.py").contains("build_runtime"),"Embedded builder");
        ProjectTile.create(store,"Example");check(ProjectTile.read(store,"Example").getString("text").equals("{battery}"),"Tile template");
        store.write("Example","sub/note.txt","Hello MOTE!");store.write("Example",".private","hidden");
        File data=new File(work,"offer.bin");
        try(OutputStream out=new FileOutputStream(data)){new ShareFiles().pack(ShareFiles.source(store,"Example","",false),false,out);}
        String ip=null;
        for(java.net.NetworkInterface n:Collections.list(java.net.NetworkInterface.getNetworkInterfaces()))for(java.net.InetAddress a:Collections.list(n.getInetAddresses()))
            if(a instanceof java.net.Inet4Address&&a.isSiteLocalAddress())ip=a.getHostAddress();
        check(ip!=null,"AVD local IPv4");
        try(ShareTransfer host=new ShareTransfer();ShareTransfer receiver=new ShareTransfer()){
            String secret=host.listen(ip);
            org.json.JSONObject style=new org.json.JSONObject().put("rename","Ярлык").put("color","#123456").put("shape","circle");
            ShareCard app=ShareCard.make(secret,"app","scanner",style,0);
            check(app.style.getString("rename").equals("Ярлык"),"Localized label");
            ShareCard widget=ShareCard.make(secret,"widget","6:4:2",null,0);
            check(widget.width()==4&&widget.height()==2&&widget.type()==6,"Widget size");
            for(String bad:new String[]{widget.code+"/",app.code.replace("circle","triangle"),app.code.replace(ip,"8.8.8.8"),app.code.replace("/app/","/file/")}){
                try{ShareCard.parse(bad);throw new AssertionError("Invalid offer");}catch(IOException ok){checks++;}
            }
            ShareCard card=ShareCard.make(secret,"tile","Example",null,(int)data.length());
            com.google.zxing.common.BitMatrix qr=CoopInvite.matrix(card.code);int w=qr.getWidth();byte[] y=new byte[w*w];
            for(int j=0;j<w;j++)for(int i=0;i<w;i++)y[j*w+i]=qr.get(i,j)?0:(byte)255;
            String parsed=CoopInvite.read(new com.google.zxing.PlanarYUVLuminanceSource(y,w,w,0,0,w,w,false));
            check(card.code.equals(parsed),"Share QR round trip");
            Future<?> sent=pool.submit(()->{host.send(card,data);return null;});
            String name=receiver.receive(ShareCard.parse(parsed),work,in->ShareFiles.unpack(work,in,card.id,false,true));sent.get(10,TimeUnit.SECONDS);
            check(name.equals("Example - 2")&&store.read(name,"sub/note.txt").equals("Hello MOTE!"),"TLS + conflict copy");
            check(ProjectTile.read(store,name).getInt("version")==1&&!store.resolve(name,".private").exists(),"Tile imported, hidden file skipped");
            try{receiver.receive(card,work,in->null);throw new AssertionError("Reused offer");}catch(IOException ok){checks++;}
        }
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        new ShareFiles().pack(ShareFiles.source(store,"Example","sub/note.txt",true),true,out);
        String single=ShareFiles.unpack(work,new ByteArrayInputStream(out.toByteArray()),"note.txt",true,false);
        check(store.files(single).equals(Collections.singletonList("note.txt")),"Single file only");
        for(String bad:new String[]{"../a","abc/../b","/etc",".hidden","bad\\name","x//y","x\ny","a/.b"}){
            try{ShareFiles.path(bad);throw new AssertionError("Invalid path");}catch(IOException ok){checks++;}
        }
        try{ShareFiles.unpack(work,new ByteArrayInputStream(Arrays.copyOf(out.toByteArray(),out.size()-1)),"note.txt",true,false);throw new AssertionError("Truncated");}catch(IOException ok){checks++;}
        check(!store.project("note.txt - 2").exists(),"No partial files");
        out.reset();new ShareFiles().packProjects(store,Arrays.asList("Example",single),null,out);
        File dest=new File(work,"destination");TransferBundle.receive(c,dest,new ByteArrayInputStream(out.toByteArray()),"2:0");
        check(new ProjectStore(dest).projects().size()==2,"Selected transfer");
        try{TransferBundle.receive(c,dest,new ByteArrayInputStream(out.toByteArray()),"1:1");throw new AssertionError("Unexpected settings");}catch(IOException ok){checks++;}
        check(new ProjectStore(dest).projects().size()==2,"Batch isolation");
        HomeLayout layout=new HomeLayout(c.getSharedPreferences("home-test",0),Arrays.asList("linux","ai","projects","terminal"));
        layout.fit(4,4,0xf0);layout.move("ai",15);layout.fit(4,4,0xf0);check(layout.slots.get(15).equals("ai"),"Top right cell");
        layout.fit(4,4,0x80f0);check(layout.slots.get(1).equals("ai"),"Widget reflow");
        layout.fit(3,3,0x1fc);check(layout.slots.get(9).equals("projects")&&layout.slots.get(10).equals("terminal"),"New page");
        // Take the actual receive screen through consent, authenticated delivery and Home pinning.
        SharedPreferences home=c.getSharedPreferences("HomeActivity",0);
        String before=home.getString("order",null),styles=home.getString("styles",null);
        Set<String> pins=home.getStringSet("pins",null);
        int cols=home.getInt("gridColumns",0),rows=home.getInt("gridRows",0);
        check((pins==null||!pins.contains("scanner"))&&!home.contains("focusPin"),"Clean shortcut fixture");
        try(ShareTransfer host=new ShareTransfer()){
            ShareCard card=ShareCard.make(host.listen(ip),"app","scanner",new org.json.JSONObject().put("rename","FixtureScanner"),0);
            Future<?> sent=pool.submit(()->{host.send(card,null);return null;});
            Activity screen=startActivitySync(new Intent(c,ShareActivity.class).putExtra("receive",card.code).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            waitForIdleSync();check(!sent.isDone()&&!ShareActivity.running(),"No connection without consent");
            runOnMainSync(()->{
                ArrayList<android.view.View> actions=new ArrayList<>();screen.getWindow().getDecorView().findViewsWithText(actions,Prefs.get(c).t("Получить","Receive"),android.view.View.FIND_VIEWS_WITH_TEXT);
                for(android.view.View action:actions)if(action instanceof android.widget.Button){action.performClick();return;}
                throw new AssertionError("Missing confirmation");
            });
            sent.get(10,TimeUnit.SECONDS);long end=SystemClock.elapsedRealtime()+6000;
            while(SystemClock.elapsedRealtime()<end&&!home.getString("styles","").contains("FixtureScanner"))SystemClock.sleep(30);
            check(home.getStringSet("pins",Collections.emptySet()).contains("scanner")&&home.getString("styles","").contains("FixtureScanner"),"Received styled shortcut");
            waitForIdleSync();
        }finally{home.edit().putStringSet("pins",pins).putString("order",before).putString("styles",styles).putInt("gridColumns",cols).putInt("gridRows",rows).remove("focusPin").commit();}
    }
    private void widgetGrid(Context c){
        Activity screen=startActivitySync(new Intent(c,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SharedPreferences saved=c.getSharedPreferences("home-widgets",0);
        String grid=saved.getString("grid",null),old=saved.getString("layout",null);
        try{runOnMainSync(()->{
            saved.edit().remove("grid").putString("layout","[[0,0,2,1],[1,4,1,1],[2,5,1,1]]").apply();
            for(int columns:new int[]{3,4,5,6}){
                WidgetBoard board=new WidgetBoard(screen,Prefs.get(screen),Ui.PANEL,columns);
                for(int height:new int[]{304,532,760,228}){
                    int w=Ui.dp(c,columns*80),h=Ui.dp(c,height);
                    board.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
                    board.layout(0,0,w,h);
                    check(board.getChildCount()==2&&board.getChildAt(0).getBottom()<board.getChildAt(1).getTop(),"Clock above monitor");
                    android.widget.LinearLayout panel=(android.widget.LinearLayout)board.getChildAt(1);
                    check(panel.getChildCount()==2&&panel.getWidth()>w-Ui.dp(c,10)&&panel.getHeight()<=Ui.dp(c,76),"Compact combined row");
                    check(h-panel.getBottom()<=Ui.dp(c,5),"Bottom anchor");
                }
            }
            saved.edit().putString("layout","[[3,1,1,2],[5,0,1,1],[2,4,2,1]]").apply();
            WidgetBoard custom=new WidgetBoard(screen,Prefs.get(screen),Ui.PANEL,4);
            int size=MeasureSpec.makeMeasureSpec(Ui.dp(c,320),MeasureSpec.EXACTLY);
            custom.measure(size,size);
            check(custom.getChildCount()==3&&"Co-op".contentEquals(custom.getChildAt(1).getContentDescription()),"Legacy custom widgets retained");
            check(custom.getChildAt(0).getMeasuredHeight()>custom.getChildAt(1).getMeasuredHeight(),"Custom height retained");
        });}finally{saved.edit().putString("grid",grid).putString("layout",old).commit();runOnMainSync(screen::finish);}
    }
    private void stopForUpdate(Context c)throws Exception{
        TerminalSessions manager=TerminalSessions.INSTANCE;
        LinkActivity link=(LinkActivity)startActivitySync(new Intent(c,LinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        java.lang.reflect.Method start=LinkActivity.class.getDeclaredMethod("start",boolean.class,String.class);start.setAccessible(true);
        java.lang.reflect.Field field=LinkActivity.class.getDeclaredField("group");field.setAccessible(true);
        LinkGroup[] group={null};CountDownLatch done=new CountDownLatch(1);boolean[] ok={false};
        try{
            runOnMainSync(()->{try{
                manager.create(c,c.getFilesDir());
                if(RootfsStore.prepared(c.getFilesDir(),RootfsCatalog.forAbi(Build.SUPPORTED_ABIS[0])))manager.createLinux(c);
                ConsoleSession.INSTANCE.execute("exec sleep 50",c.getFilesDir(),c.getFilesDir());
                start.invoke(link,true,"127.0.0.1");group[0]=(LinkGroup)field.get(link);
            }catch(Exception e){throw new RuntimeException(e);}});
            long deadline=SystemClock.elapsedRealtime()+10000;
            while(group[0].invitation.isEmpty()&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(30);
            check(!group[0].invitation.isEmpty(),"Co-op active before update");
            runOnMainSync(()->{
                check(UpdateStop.hasWork()&&ConsoleSession.INSTANCE.busy()&&LinkActivity.active,"Running tasks");
                UpdateStop.begin(c,stopped->{ok[0]=stopped;done.countDown();});
                try{manager.create(c,c.getFilesDir());throw new AssertionError("Shell launched during shutdown");}catch(IOException expected){checks++;}
            });
            check(done.await(38,TimeUnit.SECONDS)&&ok[0],"All update tasks stopped");
            runOnMainSync(()->{
                check(!UpdateStop.hasWork()&&!manager.linuxActive()&&manager.list().isEmpty(),"No running sessions");
                check(group[0].closed&&group[0].server.isClosed()&&!LinkActivity.closing(),"Co-op socket closed");
                UpdateStop.finish();check(!UpdateStop.active(),"Update barrier released");
            });
        }finally{runOnMainSync(()->{UpdateStop.finish();link.finish();manager.closeAll();ConsoleSession.INSTANCE.stop();});}
    }
    private void screens(Context c)throws Exception{
        for(Class<?> cls:new Class<?>[]{PhoneActivity.class,SettingsActivity.class,UpdatesActivity.class,LinkActivity.class,StoreActivity.class,RuntimeActivity.class,SessionsActivity.class}){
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
                    boolean opened=tui.await(90,TimeUnit.SECONDS);boolean skill=false,workbench=false;
                    if(opened){
                        // Inspect autocomplete only. Never submit a model prompt.
                        runOnMainSync(()->manager.selected.write("@mote-ho"));
                        long deadline=SystemClock.elapsedRealtime()+12000;
                        do{
                            SystemClock.sleep(150);
                            runOnMainSync(()->text[0]=manager.selected.getEmulator().getScreen().getTranscriptText());
                            skill=text[0].contains("mote-home")||text[0].contains("MOTE Home");
                        }while(!skill&&SystemClock.elapsedRealtime()<deadline);
                        runOnMainSync(()->manager.selected.write("\177\177wo"));
                        deadline=SystemClock.elapsedRealtime()+12000;
                        do{
                            SystemClock.sleep(150);
                            runOnMainSync(()->text[0]=manager.selected.getEmulator().getScreen().getTranscriptText());
                            workbench=text[0].contains("mote-workbench")||text[0].contains("MOTE Workbench");
                        }while(!workbench&&SystemClock.elapsedRealtime()<deadline);
                    }
                    runOnMainSync(manager::stopLinux);
                    check(stopped.await(10,TimeUnit.SECONDS),"Project OpenCode exited");
                    runOnMainSync(()->{manager.runtimeListener=null;manager.close(manager.selected);});check(opened,"Project OpenCode TUI");check(skill,"Home skill in autocomplete");
                    check(workbench,"Workbench skill in autocomplete");
                }
            }
        }finally{RootfsStore.deleteTree(store.project(name).toPath());}
    }
    private void liveFixture(Context c)throws Exception{
        check(Activation.ready(c)&&!OpenCodeProfile.available(c.getAssets()),"Disposable public build");
        String name="WorkbenchFixture11";
        ProjectStore store=new ProjectStore(new File(c.getFilesDir(),"projects"));
        SharedPreferences home=c.getSharedPreferences("HomeActivity",0);
        File project=store.project(name);
        if(stage.equals("live-clean")){
            check(!home.getBoolean("homeControl",false)&&!home.getStringSet("pins",Collections.emptySet()).contains("web/"+name),"Undo and disable first");
            check(store.read(name,"README.md").equals("# "+name+"\n")&&store.read(name,"index.html").equals("<title>Fixture11</title>\n"),"Only remove owned test data");
            RootfsStore.deleteTree(project.toPath());home.edit().remove("counter-sample11").commit();return;
        }
        check(home.getBoolean("homeControl",false)&&HomeBridge.pending(c)==null&&!project.exists(),"Clean enabled bridge");
        String cmd="set -eu\nmote info | grep 'MOTE 1.0.1'\nmote guide | grep 'Interactive widgets'\n"
            +"test -f ~/.config/opencode/skills/mote-workbench/SKILL.md\n"
            +"mote project new WorkbenchFixture11 web\necho '<title>Fixture11</title>' > /projects/WorkbenchFixture11/index.html\n"
            +"mote project list | grep WorkbenchFixture11\nmote project check WorkbenchFixture11\n"
            +"mote project pin web WorkbenchFixture11\nmote config set keyboardHeight 41\n"
            +"mote live data sample11 '{\"value\":42}'\nmote live set sample11 2 2 '{\"title\":\"TestPanel\",\"text\":\"{value} / {$count}\",\"source\":\"data\",\"buttons\":[[\"Add\",\"increment\"],[\"Code\",\"opencode\"]]}'\nmote apply\n";
        TerminalSessions manager=TerminalSessions.INSTANCE;CountDownLatch exited=new CountDownLatch(1);
        runOnMainSync(()->{try{manager.runtimeListener=()->{if(!manager.linuxActive())exited.countDown();};manager.launch(c,"Fixture","/bin/sh","-c",cmd);}catch(Exception e){throw new RuntimeException(e);}});
        check(exited.await(15,TimeUnit.SECONDS),"Fixture shell timeout");
        runOnMainSync(()->{manager.runtimeListener=null;check(manager.linuxExitStatus()==0,"CLI exit "+manager.linuxExitStatus()+" "+manager.selected.getEmulator().getScreen().getTranscriptText());manager.close(manager.selected);});
        check(HomeBridge.pending(c).contains("TestPanel"),"Draft received");
    }
    @Override public void onStart(){
        Bundle result=new Bundle();Context c=getTargetContext();File work=new File(c.getCacheDir(),"link-test-"+UUID.randomUUID());
        Node host=new Node(),a=new Node(),b=new Node();ExecutorService pool=Executors.newCachedThreadPool();
        try{
            check(Build.HARDWARE.startsWith("ranchu"),"AVD");
            if("live-fixture".equals(stage)||"live-clean".equals(stage)){liveFixture(c);result.putString("stream","PASS: "+stage+" "+checks);return;}
            if("feed".equals(stage)){
                Object quote=LiveWidget.fetch("https://api.coinbase.com/v2/prices/BTC-USD/spot");
                check(((JSONObject)quote).getJSONObject("data").getDouble("amount")>0,"Public quote");
                result.putString("stream","PASS: public HTTPS JSON feed");return;
            }
            if("share".equals(stage)){sharing(c,work,pool);result.putString("stream","PASS: QR, TLS, source, projects and Home "+checks);return;}
            if("grid".equals(stage)){widgetGrid(c);result.putString("stream","PASS: widget grid "+checks);return;}
            if("shutdown".equals(stage)){stopForUpdate(c);result.putString("stream","PASS: update shutdown "+checks);return;}
            if("alerts".equals(stage)){alerts(c);result.putString("stream","PASS: fonts and notifications "+checks);return;}
            if("catalog".equals(stage)){
                check(work.mkdir(),"Catalog fixture");File apk=new File(work,"fixture.apk");
                try(InputStream in=getContext().getAssets().open("fixture.apk")){java.nio.file.Files.copy(in,apk.toPath());}
                StringBuilder digest=new StringBuilder();for(byte n:java.security.MessageDigest.getInstance("SHA-256").digest(java.nio.file.Files.readAllBytes(apk.toPath())))digest.append(String.format(Locale.ROOT,"%02x",n&255));
                org.json.JSONObject item=new org.json.JSONObject().put("name","Fixture").put("version","1.1").put("code",2).put("bytes",apk.length()).put("id","fixture").put("package","dev.mote.fixture").put("ru","Тест").put("en","Test").put("sha256",digest.toString());
                String json=new org.json.JSONObject().put("schema",1).put("apps",new org.json.JSONArray().put(item)).toString();
                for(String bad:new String[]{json.replace("dev.mote.fixture","dev.mobileterminal"),json.replace("fixture","../bad"),json.replace(digest.toString(),"wrong")}){
                    try{AppCatalog.parse(bad);throw new AssertionError("Catalog guard");}catch(IOException expected){checks++;}
                }
                List<AppCatalog.App> entries=AppCatalog.parse(json);AppCatalog.App app=entries.get(0);
                check(app.installed(c)==1&&app.url().endsWith("/apps/fixture/fixture-2.apk"),"Version, URL and signer");app.verify(c,apk);checks++;
                try{AppCatalog.parse(json.replace("dev.mote.fixture","dev.mote.other")).get(0).verify(c,apk);throw new AssertionError("Package guard");}catch(IOException expected){checks++;}
                NotificationManager nm=c.getSystemService(NotificationManager.class);AppCatalog.cancel(c,app.pkg);
                try{awaitNotice(nm,app.pkg,704,false);AppCatalog.offer(c,entries);
                    check(awaitNotice(nm,app.pkg,704,true)!=null&&!Updates.apk(c).exists(),"Separate store update notification");
                    checkDismissed(nm,app.pkg,704,()->AppCatalog.offer(c,entries));
                }finally{AppCatalog.cancel(c,app.pkg);}
                result.putString("stream","PASS: store checks "+checks);return;
            }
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
            if("public".equals(stage)||"beta".equals(stage)){
                check(Activation.ready(c)&&!Updates.prefs(c).contains("token")&&Updates.DEFAULT_REPO.equals(Updates.prefs(c).getString("repo","")),"Public channel only");
                boolean old=Updates.prefs(c).getBoolean("beta",false);
                try{Updates.prefs(c).edit().putBoolean("beta","beta".equals(stage)).commit();check(!Updates.check(c,false),"No higher version expected");}
                finally{Updates.prefs(c).edit().putBoolean("beta",old).commit();}
                String status=Updates.prefs(c).getString("status","");
                check(status.equals(Prefs.get(c).t("Новых обновлений нет","No newer update available"))||status.equals(Prefs.get(c).t("Репозиторий доступен. Стабильный релиз не найден.","Repository accessible. No stable release found.")),"GitHub: "+status);
                result.putString("stream","PASS: GitHub public endpoint: "+status);return;
            }
            if(stage!=null){upgrade(c);result.putString("stream","PASS: upgrade "+stage+" checks: "+checks);return;}
            homeAndInvites(c);
            check(work.mkdir(),"fixture");ProjectStore store=new ProjectStore(work);store.create("demo");
            check(PocketIme.extraKeys(Prefs.parse(Prefs.DEFAULT)).get(7).equals("ENTER"),"Dedicated IME Enter follows Del");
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
            check(host.g.peers.get(0).modern&&host.g.peers.get(1).modern,"Co-op v2");
            try{CoopRender.tile(32);throw new AssertionError("Invalid strip");}catch(IOException expected){checks++;}
            int[] strips=new int[3];java.util.concurrent.atomic.AtomicInteger progress=new java.util.concurrent.atomic.AtomicInteger();
            android.graphics.Bitmap image=CoopRender.render(host.g,new ArrayList<>(host.g.peers),new int[]{50,25,25},strips,progress::set);
            check(Arrays.equals(strips,new int[]{16,8,8})&&progress.get()==32,"Distributed Mandelbrot workload");
            check(image.getWidth()==960&&image.getHeight()==640&&image.sameAs(CoopRender.render(host.g,new ArrayList<>(host.g.peers),new int[]{100,0,0},new int[3],n->{})),"Distributed image matches local");
            check(a.g.peers.get(0).done==8&&b.g.peers.get(0).done==8,"Both peers computed strips");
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
            host.g.remove(host.g.peers.get(0));disconnected(fa);
            check(!invite.equals(host.g.invitation)&&host.g.peers.size()==1&&a.g.peers.isEmpty(),"Disconnect one and rotate invite");
            try{new Node().g.join(invite);throw new AssertionError("Revoked invite");}catch(IOException expected){checks++;}
            check(Arrays.equals(host.g.peers.get(0).analyze("TODO".getBytes()),LinkGroup.stats("TODO".getBytes())),"Other peer stays connected");
            b.g.close();disconnected(fb);long deadline=SystemClock.elapsedRealtime()+4000;
            while(!host.g.peers.isEmpty()&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(20);
            check(host.g.peers.isEmpty(),"Peer disconnect");
            Node fresh=new Node();Future<?> rejoined=pool.submit(()->{fresh.g.join(host.g.invitation);return null;});
            check(fresh.connected.await(5,TimeUnit.SECONDS),"Fresh invite works");host.g.close();disconnected(rejoined);
            check(fresh.g.peers.isEmpty()&&host.g.invitation.isEmpty()&&host.g.server.isClosed(),"End group and close TLS listener");
            screens(c);
            result.putString("stream","PASS: "+checks+" Link, updates and workstation checks");
        }catch(Throwable e){result.putString("stream","FAIL: "+checks+" "+android.util.Log.getStackTraceString(e));}
        finally{a.g.close();b.g.close();host.g.close();pool.shutdownNow();try{RootfsStore.deleteTree(work.toPath());}catch(Exception ignored){}finish(result.getString("stream").startsWith("PASS")?-1:0,result);}
    }
}
