package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.os.*;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/** A visible, short-lived Wi-Fi offer. No background service or implicit item launch. */
public final class ShareActivity extends Activity {
    private static final Set<ShareActivity> screens=new HashSet<>();
    private static final AtomicInteger jobs=new AtomicInteger();
    static boolean running(){return jobs.get()>0;}
    static void stopAll(){for(ShareActivity a:new ArrayList<>(screens))a.cancel();}
    private final ShareTransfer transfer=new ShareTransfer();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private Prefs p;
    private Thread worker;
    private boolean stopped;
    private File projects;
    static void send(Activity a,String kind,String id,JSONObject style){
        a.startActivity(new Intent(a,ShareActivity.class).putExtra("kind",kind).putExtra("id",id).putExtra("style",style==null?"{}":style.toString()));
    }
    static void shortcut(Activity a,String id,JSONObject style){
        String kind=id.split("/",2)[0];
        if(!Arrays.asList("file","folder","web","tile").contains(kind)){send(a,"app",id,style);return;}
        Prefs p=Prefs.get(a);
        String text=kind.equals("file")?p.t("Будет передан сохранённый файл.","Sends the saved file."):
            p.t("Будет передано всё содержимое папки или проекта без скрытых файлов и ссылок.","Sends the entire folder or project except hidden files and links.");
        new AlertDialog.Builder(a).setTitle(p.t("Поделиться?","Share?")).setMessage(id+"\n\n"+text+" "+p.t("Проверь, нет ли паролей и ключей. Лимит 32 МиБ.","Check for passwords and keys. Limit: 32 MiB."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Показать QR-код","Show QR code"),(d,i)->send(a,kind,id,style)).show();
    }
    static void pin(Context c,String id,JSONObject style)throws Exception{
        SharedPreferences saved=c.getSharedPreferences("HomeActivity",0);
        HomeLayout layout=new HomeLayout(saved,null);
        if(id.startsWith("web/")){
            SharedPreferences web=c.getSharedPreferences("widgets",0);
            Set<String> names=new HashSet<>(web.getStringSet("projects",Collections.emptySet()));names.add(id.substring(4));
            web.edit().putStringSet("projects",names).apply();layout.hidden.remove(id);
        }else layout.pins.add(id);
        if(style!=null){if(style.length()==0)layout.styles.remove(id);else layout.styles.put(id,style);}
        layout.write(saved.edit().putString("focusPin",id)).apply();
    }
    static void tile(Context c,String project,JSONObject data)throws Exception{
        String id="tile/"+project;
        c.getSharedPreferences("project-tiles",0).edit().putString(id,data.toString()).apply();pin(c,id,new JSONObject());
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);p=Prefs.get(this);projects=new File(getFilesDir(),"projects");
        if(state!=null||!Activation.ready(this)||UpdateStop.active()){finish();return;}
        screens.add(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try{
            String code=getIntent().getStringExtra("receive");
            if(code!=null){review(ShareCard.parse(code));return;}
            List<String> ips=new ArrayList<>();
            for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))for(InetAddress ip:Collections.list(n.getInetAddresses()))
                if(ip instanceof Inet4Address&&ip.isSiteLocalAddress())ips.add(ip.getHostAddress());
            if(ips.isEmpty()){message(p.t("Подключись к Wi-Fi и попробуй снова.","Connect to Wi-Fi and try again."));return;}
            if(ips.size()==1)offer(ips.get(0));else{
                LinearLayout body=Ui.scroll(this,p.t("Адрес Wi-Fi","Wi-Fi address"));
                for(String ip:ips)body.addView(Ui.button(this,ip,()->offer(ip)));
            }
        }catch(Exception bad){message(p.t("Не удалось открыть передачу.","Cannot open transfer."));}
    }
    private void message(String text){
        timer.removeCallbacksAndMessages(null);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout body=Ui.scroll(this,"MOTE · Wi-Fi");body.addView(Ui.text(this,text,18,Ui.TEXT));body.addView(Ui.button(this,"OK",this::finish));
    }
    private interface Job{void run()throws Exception;}
    private void work(String title,Job job){
        if(worker!=null||UpdateStop.active())return;
        LinearLayout body=Ui.scroll(this,title);body.addView(new ProgressBar(this));body.addView(Ui.button(this,p.t("Отмена","Cancel"),this::cancel));
        jobs.incrementAndGet();worker=new Thread(()->{
            try{job.run();}catch(Exception failure){ui(()->message(p.t("Передача не завершена. Проверь Wi-Fi, свободное место, имена и размер файлов. Создай новый QR-код.","Transfer incomplete. Check Wi-Fi, storage, file names and size. Create a new QR code.")));}
            finally{transfer.close();jobs.decrementAndGet();}
        },"mote-share");worker.start();
    }
    private void ui(Runnable action){runOnUiThread(()->{if(!stopped&&!isFinishing()&&!isDestroyed())action.run();});}
    private String identity(ShareCard c){return c.address[0]+" · TLS · "+c.address[1].substring(0,10);}
    private void offer(String ip){
        work(p.t("Подготовка…","Preparing…"),()->{
            Intent request=getIntent();String kind=request.getStringExtra("kind"),id=request.getStringExtra("id");
            File snapshot=null;
            try{
                if(!kind.equals("widget")&&!kind.equals("app")){
                    ProjectStore store=new ProjectStore(projects);snapshot=File.createTempFile("offer-",".tmp",getCacheDir());
                    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(snapshot))){
                        if(kind.equals("bundle"))new ShareFiles().packProjects(store,request.getStringArrayListExtra("projects"),id.endsWith(":1")?TransferBundle.settings(this):null,out);
                        else{
                            String[] parts=id.split("/",3);boolean file=kind.equals("file");
                            Path path=ShareFiles.source(store,parts[1],parts.length==3?parts[2]:"",file);
                            if(kind.equals("tile"))ProjectTile.read(store,parts[1]);
                            if(kind.equals("web"))store.read(parts[1],"index.html");
                            id=path.getFileName().toString();new ShareFiles().pack(path,file,out);
                        }
                    }
                }
                JSONObject style=request.hasExtra("style")?new JSONObject(request.getStringExtra("style")):null;
                ShareCard card=ShareCard.make(transfer.listen(ip),kind,id,style,snapshot==null?0:(int)snapshot.length());
                Bitmap image=CoopInvite.bitmap(CoopInvite.matrix(card.code));ui(()->showQr(card,image));
                transfer.send(card,snapshot);ui(()->message(p.t("Передано","Sent")));
            }finally{if(snapshot!=null)snapshot.delete();}
        });
    }
    private void showQr(ShareCard card,Bitmap bitmap){
        LinearLayout body=Ui.scroll(this,p.t("Поделиться","Share"));
        body.addView(Ui.text(this,card.title(p),17,Ui.TEXT));body.addView(Ui.text(this,identity(card),15,p.accent()));
        ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setImageBitmap(bitmap);image.setContentDescription("MOTE QR");body.addView(image,-1,-2);
        body.addView(Ui.text(this,p.t("Открой «Сканер» на втором MOTE в той же сети. QR действует один раз, до 3 минут. Показывай его только получателю.","Open Scanner on another MOTE on this Wi-Fi. One use, up to 3 minutes. Show only to the recipient."),15,Ui.TEXT));
        body.addView(Ui.button(this,p.t("Закрыть","Close"),this::cancel));
        timer.postDelayed(this::cancel,180000);
    }
    private void review(ShareCard card){
        LinearLayout body=Ui.scroll(this,p.t("Получить из MOTE?","Receive from MOTE?"));
        body.addView(Ui.text(this,card.title(p),20,Ui.TEXT));body.addView(Ui.text(this,identity(card),16,p.accent()));
        String info=card.hasFiles()?p.t("Файлы сохранятся отдельной копией в «Проектах». Запускай только доверенный код.","Files are saved separately in Projects. Run trusted code only."):
            card.kind.equals("widget")?p.t("Заменит виджет того же типа. Данные берутся с этого телефона.","Replaces the same widget type. Readings come from this phone."):
            p.t("Передаётся ярлык с оформлением, без APK. Текущий стиль ярлыка заменится.","Styled shortcut only, no APK. Replaces the current shortcut style.");
        body.addView(Ui.text(this,p.t("Сверь код TLS с отправителем. ","Compare the TLS ID with the sender. ")+info,16,Ui.TEXT));
        body.addView(Ui.button(this,p.t("Получить","Receive"),()->work(p.t("Получение…","Receiving…"),()->{
            ShareFiles.check(card.size==0||projects.getParentFile().getUsableSpace()>2L*card.size+1024*1024);
            String project=transfer.receive(card,getCacheDir(),input->{
                if(card.kind.equals("bundle"))return TransferBundle.receive(this,projects,input,card.id);
                return ShareFiles.unpack(projects,input,card.id,card.kind.equals("file"),card.kind.equals("web")||card.kind.equals("tile"));
            });
            ui(()->apply(card,project));
        })));
        body.addView(Ui.button(this,p.t("Отмена","Cancel"),this::finish));
    }
    private void apply(ShareCard card,String project){
        try{
            String id=card.id;
            switch(card.kind){
                case "bundle":message(p.t("Перенос завершён. ","Transfer complete. ")+project);return;
                case "widget":getSharedPreferences("HomeActivity",0).edit().putString("receiveWidget",id).apply();break;
                case "tile":tile(this,project,ProjectTile.read(new ProjectStore(projects),project));break;
                case "web":pin(this,"web/"+project,card.style);break;
                case "file":pin(this,"file/"+project+"/"+id,card.style);break;
                case "folder":pin(this,"folder/"+project+"/",card.style);break;
                case "app":
                    if(id.contains("/")){
                        String pkg=id.split("/")[0];boolean found=false;
                        for(ResolveInfo r:getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0))
                            if(r.activityInfo.exported&&id.equals(pkg+"/"+r.activityInfo.name))found=true;
                        if(!found){
                            new AlertDialog.Builder(this).setMessage(p.t("Ярлык не найден. Открыть страницу приложения?\n","Shortcut unavailable. Open store page?\n")+pkg)
                                .setNegativeButton(android.R.string.cancel,(d,i)->finish()).setOnCancelListener(d->finish())
                                .setPositiveButton("OK",(d,i)->{try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://play.google.com/store/apps/details?id="+pkg)));}catch(Exception e){Ui.toast(this,pkg);}finish();}).show();return;
                        }
                    }
                    pin(this,id,card.style);break;
            }
            Ui.open(this,HomeActivity.class);finish();
        }catch(Exception bad){message(p.t("Не удалось добавить на главный экран. Проверь проект.","Cannot add to Home. Check the project."));}
    }
    private void cancel(){
        if(stopped)return;stopped=true;timer.removeCallbacksAndMessages(null);screens.remove(this);
        if(worker!=null)worker.interrupt();transfer.close();finish();
    }
    @Override protected void onStop(){cancel();super.onStop();}
    @Override protected void onDestroy(){cancel();super.onDestroy();}
}
