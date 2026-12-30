package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class LinkActivity extends Activity {
    static volatile boolean active;
    private static final Set<LinkActivity> connected=Collections.newSetFromMap(new WeakHashMap<>());
    private static final AtomicInteger tasks=new AtomicInteger();
    static void disconnectAll(){for(LinkActivity screen:new ArrayList<>(connected))screen.disconnect();}
    static boolean closing(){return tasks.get()!=0;}
    private static void task(String name,Runnable action){
        tasks.incrementAndGet();
        new Thread(()->{try{action.run();}finally{tasks.decrementAndGet();}},name).start();
    }
    private Prefs p;private ProjectStore store;private LinkGroup group;
    private final AtomicBoolean incoming=new AtomicBoolean();
    private final List<EditText> weights=new ArrayList<>();
    private List<LinkGroup.Peer> members;
    private TextView state,report;private LinearLayout team;private boolean busy;
    private LinkServer server;private Button serverButton;private TextView serverStatus;
    private int generation;private Button copy,qr;private Bitmap saving;
    private AlertDialog qrDialog,confirmation;private String displayed;
    @Override public void onCreate(Bundle b){super.onCreate(b);p=Prefs.get(this);getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        try{store=new ProjectStore(new File(getFilesDir(),"projects"));}catch(Exception e){Ui.error(this,e);return;}home();incoming(getIntent());}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);incoming(intent);}
    private void incoming(Intent intent){
        if(intent.getBooleanExtra("scanner",false)){
            intent.removeExtra("scanner");
            if(group==null&&!active)scan();else Ui.toast(this,p.t("Сначала выйди из текущей группы.","Leave your current group first."));
            return;
        }
        String code=intent.getStringExtra("invite");intent.removeExtra("invite");if(code!=null)preview(code);
    }
    private void home(){
        LinearLayout body=Ui.scroll(this,"Co-op · MOTE Link");
        body.addView(Ui.text(this,p.t("2–6 устройств · Wi-Fi · TLS","2–6 devices · Wi-Fi · TLS"),16,p.accent()));
        body.addView(Ui.text(this,p.t("Подключи телефоны к одной сети и оставь Co-op открытым. Делите рендер, анализ проекта и сжатие данных. Память каждого телефона остаётся отдельной.","Keep Co-op open on phones sharing the same network. Split rendering, project analysis and compression. Each phone keeps its own memory."),15,Ui.TEXT));
        LinearLayout host=card(body,p.t("Основной телефон","Main phone"));
        host.addView(Ui.text(this,p.t("Выбери адрес Wi-Fi. Передай приглашение только своим участникам.","Choose the Wi-Fi address. Share the invite privately with trusted members."),14,Ui.MUTED));
        Button create=Ui.button(this,p.t("Создать группу","Create group"),this::chooseAddress);create.setBackground(Ui.surface(this,p.accent(),12));create.setTextColor(Ui.BG);host.addView(create);
        LinearLayout join=card(body,p.t("Второй телефон","Second phone"));
        EditText code=Ui.edit(this,p.t("Вставить приглашение","Paste invitation"));code.setSaveEnabled(false);code.setSingleLine();code.setInputType(129);code.setImportantForAutofill(2);code.setBackground(Ui.fill(this,Ui.BG,12));join.addView(code);
        code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1024)});
        Button enter=Ui.button(this,p.t("Проверить приглашение","Review invitation"),()->{String input=code.getText().toString();code.setText("");preview(input);});enter.setBackground(Ui.surface(this,Ui.tint(Ui.PANEL,p.accent(),.18f),12));join.addView(enter);
        join.addView(Ui.button(this,p.t("Сканировать QR-код","Scan QR code"),this::scan));
        join.addView(Ui.text(this,p.t("Сканируй QR группы или получи ярлык, виджет, файл или папку с другого MOTE. Можно вставить ссылку группы.","Scan a group QR or receive a shortcut, widget, file or folder from another MOTE. You can also paste a group link."),14,Ui.MUTED));
        body.addView(Ui.button(this,p.t("Перенести данные MOTE","Transfer MOTE data"),()->TransferBundle.choose(this,store,p)));
    }
    private void scan(){
        if(checkSelfPermission(android.Manifest.permission.CAMERA)!=0){requestPermissions(new String[]{android.Manifest.permission.CAMERA},2);return;}
        startActivityForResult(new Intent(this,ScanActivity.class),2);
    }
    @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(req,permissions,grants);
        if(req==2){
            if(grants.length>0&&grants[0]==0)scan();
            else Ui.toast(this,p.t("Без камеры можно вставить ссылку.","Paste a link to join without the camera."));
        }
    }
    private void preview(String input){
        if(group!=null||active){Ui.toast(this,p.t("Сначала выйди из текущей группы.","Leave your current group first."));return;}
        try{
            if(input.startsWith(ShareCard.PREFIX)){
                ShareCard.parse(input);startActivity(new Intent(this,ShareActivity.class).putExtra("receive",input));return;
            }
            CoopInvite invite=CoopInvite.parse(input);
            if(confirmation!=null)confirmation.dismiss();
            confirmation=new AlertDialog.Builder(this).setTitle(p.t("Присоединиться к группе?","Join this group?"))
                .setMessage(p.t("Ведущий: ","Host: ")+invite.address+"\nTLS · "+invite.identity+"\n\n"+p.t("Сверь код TLS с ведущим. Телефон будет выполнять задания группы. Присоединяйся только к знакомым.","Compare the TLS ID with the host. Your phone will process group tasks. Join trusted hosts only."))
                .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Присоединиться","Join group"),(d,i)->start(false,invite.code)).show();
        }catch(Exception invalid){Ui.toast(this,p.t("Неверное приглашение. Проверь ссылку.","Invalid invitation. Check the link."));}
    }
    private void copyInvite(String value){
        ClipData clip=ClipData.newPlainText("Co-op",value);android.os.PersistableBundle extras=new android.os.PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);
        getSystemService(ClipboardManager.class).setPrimaryClip(clip);Ui.toast(this,p.t("Скопировано. Передай лично и очисти буфер.","Copied. Share privately and clear your clipboard."));
    }
    private void showQr(LinkGroup g){
        String value=g.invitation;if(value.isEmpty())return;
        try{
            CoopInvite invite=CoopInvite.parse(value);com.google.zxing.common.BitMatrix matrix=CoopInvite.qr(value);
            ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setImageBitmap(CoopInvite.bitmap(matrix));
            displayed=value;qrDialog=new AlertDialog.Builder(this).setTitle("Co-op · TLS · "+invite.identity).setView(image)
                .setPositiveButton(android.R.string.ok,null).setNeutralButton(p.t("Код для 0.5.1","Copy 0.5.1 code"),(d,i)->{if(value.equals(g.invitation))copyInvite(value);}).show();
        }catch(Exception e){Ui.toast(this,p.t("Не удалось показать QR-код","QR code unavailable"));}
    }
    private LinearLayout card(LinearLayout parent,String title){
        LinearLayout box=Ui.panel(this);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=Ui.dp(this,14);parent.addView(box,lp);
        TextView heading=Ui.text(this,title,19,Ui.TEXT);heading.setPadding(0,0,0,Ui.dp(this,8));box.addView(heading);return box;
    }
    private void chooseAddress(){
        try{ArrayList<String> ips=new ArrayList<>();for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))for(InetAddress ip:Collections.list(n.getInetAddresses()))if(ip instanceof Inet4Address&&ip.isSiteLocalAddress())ips.add(ip.getHostAddress());
            if(ips.isEmpty())throw new IOException(p.t("Нет локального IPv4","No local IPv4"));
            new AlertDialog.Builder(this).setTitle("LAN IPv4").setItems(ips.toArray(new String[0]),(d,i)->start(true,ips.get(i))).show();
        }catch(Exception e){Ui.error(this,e);}
    }
    private void start(boolean host,String value){
        if(group!=null||active||UpdateStop.active())return;connected.add(this);active=true;int session=++generation;
        LinkGroup g=new LinkGroup(new LinkGroup.Events(){
            public void changed(){runOnUiThread(()->{if(session==generation)refresh();});}
            public void report(String text){runOnUiThread(()->{if(session==generation)report.setText(text);});}
            public void received(String from,byte[] zip){if(incoming.compareAndSet(false,true))runOnUiThread(()->{if(session==generation)receive(from,zip);else incoming.set(false);});}
        });group=g;
        LinearLayout body=Ui.scroll(this,"Co-op · "+(host?p.t("Ведущий","Host"):p.t("Участник","Peer")));
        state=Ui.text(this,p.t("Подключение…","Connecting…"),16,p.accent());body.addView(state);
        Button leave=Ui.button(this,host?p.t("Закрыть группу","Close group"):p.t("Отключиться","Disconnect"),this::disconnect);
        leave.setTextColor(Ui.BG==0xffeeeade?0xffa53016:0xffffae9c);body.addView(leave);
        if(host){
            qr=Ui.button(this,p.t("Показать QR-код","Show QR code"),()->showQr(g));qr.setEnabled(false);body.addView(qr);
            copy=Ui.button(this,p.t("Скопировать ссылку","Copy invite link"),()->{
                String invite=g.invitation;if(invite.isEmpty())return;
                copyInvite(CoopInvite.PREFIX+invite);
            });copy.setEnabled(false);body.addView(copy);
            body.addView(Ui.text(this,p.t("Доли заданий в сумме дают 100%. Память и файлы остаются на своих устройствах.","Task shares must total 100%. Each phone keeps its own memory and storage."),14,Ui.MUTED));
        }
        team=Ui.column(this);team.setPadding(0,0,0,0);body.addView(team);
        report=Ui.text(this,"",14,Ui.TEXT);body.addView(report);
        if(host){
            body.addView(Ui.button(this,p.t("Совместный рендер · PNG","Render together · PNG"),this::renderImage));
            body.addView(Ui.button(this,p.t("Распределить анализ проекта…","Distribute project analysis…"),()->pick(true)));
            serverButton=Ui.button(this,p.t("Локальный веб-сервер · gzip…","Local web server · gzip…"),this::serve);body.addView(serverButton);
            serverStatus=Ui.text(this,"",14,p.accent());body.addView(serverStatus);
        }
        body.addView(Ui.button(this,p.t("Отправить копию проекта…","Send project copy…"),()->pick(false)));
        task("link",()->{try{if(host)g.host(value);else g.join(value);}catch(Exception ignored){}finally{runOnUiThread(()->{if(group==g){disconnect();Ui.toast(this,p.t("Соединение закрыто. Проверь сеть и приглашение.","Connection closed. Check network and invite."));}});}});
    }
    private void refresh(){
        boolean host=group.server!=null;
        state.setText(host?"TLS · "+group.server.getInetAddress().getHostAddress()+" · "+group.peers.size()+" / 5":p.t("Соединение по TLS","Connected via TLS"));
        if(host){
            String value=group.invitation;copy.setEnabled(!value.isEmpty());qr.setEnabled(!value.isEmpty());
            if(qrDialog!=null&&!value.equals(displayed))qrDialog.dismiss();
            try{state.append("\nTLS ID · "+CoopInvite.parse(value).identity);}catch(Exception ignored){}
        }
        if(host&&members!=null&&members.equals(group.peers))return;
        if(server!=null)stopServer();
        members=new ArrayList<>(group.peers);team.removeAllViews();weights.clear();int size=members.size()+1;
        for(int i=host?0:1;i<size;i++){
            LinkGroup.Peer peer=i==0?null:members.get(i-1);String title=i==0?p.t("Этот телефон","This phone"):peer.name;
            if(!host){team.addView(Ui.text(this,title+p.t("\nЗаданий выполнено: ","\nTasks completed: ")+peer.done,16,Ui.TEXT));continue;}
            LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);team.addView(row);
            row.addView(Ui.text(this,title,14,Ui.TEXT),new LinearLayout.LayoutParams(0,-2,1));
            EditText w=Ui.edit(this,"%");w.setInputType(2);w.setSingleLine();w.setText(String.valueOf(100/size+(i==0?100%size:0)));row.addView(w,Ui.dp(this,76),-2);weights.add(w);
            if(peer!=null){
                LinkGroup current=group;
                Button drop=Ui.button(this,p.t("Отключить","Remove"),()->new AlertDialog.Builder(this).setTitle(title).setMessage(p.t("Разорвать связь с телефоном? Старое приглашение перестанет действовать. Остальные останутся в группе.","Disconnect this phone? The old invite will expire. Other members stay connected."))
                    .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Отключить","Remove"),(d,k)->new Thread(()->current.remove(peer)).start()).show());
                drop.setTextSize(14);row.addView(drop,new LinearLayout.LayoutParams(-2,-2));
            }
        }
    }
    private void renderImage(){
        if(members==null||members.isEmpty()||busy||server!=null){Ui.toast(this,p.t("Нужен участник и свободная группа","Join a peer and wait for an idle group"));return;}
        List<LinkGroup.Peer> selected=new ArrayList<>(members);LinkGroup g=group;int[] shares=new int[weights.size()];
        try{for(int i=0;i<shares.length;i++)shares[i]=Integer.parseInt(weights.get(i).getText().toString());LinkGroup.assign(0,shares);}catch(Exception e){Ui.error(this,e);return;}
        work(()->{
            long start=android.os.SystemClock.elapsedRealtime();int[] counts=new int[shares.length];
            Bitmap image=CoopRender.render(g,selected,shares,counts,n->runOnUiThread(()->{if(group==g)report.setText(n+" / "+CoopRender.STRIPS);}));
            StringBuilder result=new StringBuilder(p.t("Полосы · ","Strips · ")+(android.os.SystemClock.elapsedRealtime()-start)+" ms");
            for(int i=0;i<counts.length;i++)result.append("\n").append(i==0?p.t("Этот телефон","This phone"):selected.get(i-1).name).append(": ").append(counts[i]);
            runOnUiThread(()->{
                if(group!=g||isFinishing())return;report.setText(result);
                ImageView view=new ImageView(this);view.setAdjustViewBounds(true);view.setImageBitmap(image);
                new AlertDialog.Builder(this).setTitle("Co-op · 960 × 640").setMessage(result).setView(view).setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(p.t("Сохранить PNG","Save PNG"),(d,i)->{try{saving=image;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("image/png").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"coop.png"),1);}catch(Exception e){saving=null;Ui.error(this,e);}}).show();
            });
        });
    }
    @Override protected void onActivityResult(int req,int code,Intent data){
        super.onActivityResult(req,code,data);
        if(req==2){if(code==RESULT_OK&&data!=null)incoming(data);return;}
        Bitmap image=saving;saving=null;
        if(req!=1||image==null||code!=RESULT_OK||data==null||data.getData()==null)return;
        new Thread(()->{
            try(OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null||!image.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG");}
            catch(Exception e){runOnUiThread(()->Ui.toast(this,p.t("Не удалось сохранить PNG","Failed to save PNG")));}
        },"save-render").start();
    }
    private void serve(){
        if(server!=null){stopServer();return;}
        if(members==null||members.isEmpty()||busy){Ui.toast(this,p.t("Нужен участник и свободная группа","Join a peer and wait for other tasks"));return;}
        List<String> projects=store.projects();List<LinkGroup.Peer> selected=new ArrayList<>(members);
        if(projects.isEmpty()){Ui.toast(this,p.t("Создай проект с public/index.html","Create a project with public/index.html"));return;}
        int[] shares=new int[weights.size()];
        try{for(int j=0;j<shares.length;j++)shares[j]=Integer.parseInt(weights.get(j).getText().toString());LinkGroup.assign(0,shares);}catch(Exception e){Ui.error(this,e);return;}
        new AlertDialog.Builder(this).setTitle("public/index.html").setItems(projects.toArray(new String[0]),(d,i)->{
            String name=projects.get(i);String message=p.t("Сервер доступен только на этом телефоне. Все его приложения смогут читать public/ (html, css, js, txt, json). Файлы передаются доверенным участникам для сжатия. Доли заданий gzip: ","Server available only on this phone. All its apps can read public/ (html, css, js, txt, json). Files are sent to trusted peers for compression. Shares of gzip tasks: ")+Arrays.toString(shares);
            new AlertDialog.Builder(this).setTitle(name).setMessage(message).setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(a,k)->{
                if(group==null||!selected.equals(group.peers)||server!=null)return;
                try{
                    LinkServer s=new LinkServer(group,store,name,selected,shares,()->runOnUiThread(this::counts));server=s;
                    serverButton.setText(p.t("Остановить сервер","Stop server"));serverStatus.setText("…");for(EditText w:weights)w.setEnabled(false);
                    task("link-http",()->{try{s.serve(()->runOnUiThread(this::counts));}catch(Exception e){runOnUiThread(()->{if(server==s){stopServer();Ui.error(this,e);}});}});
                }catch(Exception e){Ui.error(this,e);}
            }).show();
        }).show();
    }
    private void counts(){if(server!=null)serverStatus.setText("http://127.0.0.1:8081/\ngzip · "+server.served);}
    private void stopServer(){
        LinkServer s=server;server=null;if(s!=null)task("link-http-close",s::close);
        if(serverButton!=null){serverButton.setText(p.t("Локальный веб-сервер · gzip…","Local web server · gzip…"));serverStatus.setText("");for(EditText w:weights)w.setEnabled(true);}
    }
    private void pick(boolean scan){
        if(busy||members==null||members.isEmpty()){Ui.toast(this,p.t("Дождись участников или завершения задачи","Wait for peers or job completion"));return;}
        List<String> names=store.projects();if(names.isEmpty()){Ui.toast(this,p.t("Сначала создай проект","Create a project first"));return;}
        new AlertDialog.Builder(this).setTitle(p.t("Проекты","Projects")).setItems(names.toArray(new String[0]),(d,i)->{
            String project=names.get(i);List<LinkGroup.Peer> selected=new ArrayList<>(members);
            try{if(scan){int[] shares=new int[weights.size()];for(int j=0;j<shares.length;j++)shares[j]=Integer.parseInt(weights.get(j).getText().toString());LinkGroup.assign(0,shares);
                List<String> files=LinkGroup.sources(store,project);if(files.isEmpty())throw new IOException("No source files");
                confirm(project,p.t("Передать исходные тексты участникам для анализа? Проверь секреты.\n","Send source text to peers for analysis? Check for secrets.\n")+android.text.TextUtils.join("\n",files),()->group.scan(store,project,files,selected,shares));
            }else{String[] labels=new String[selected.size()];for(int j=0;j<labels.length;j++)labels[j]=selected.get(j).name;
                new AlertDialog.Builder(this).setItems(labels,(a,k)->confirm(project,p.t("Отправить весь проект, включая скрытые файлы и возможные секреты (без .history)? ZIP ≤4 МиБ. Получатель: ","Send the entire project including hidden files and possible secrets (except .history)? ZIP ≤4 MiB. Recipient: ")+labels[k],()->LinkGroup.sendCopy(store,project,selected.get(k)))).show();}
            }catch(Exception e){Ui.error(this,e);}
        }).show();
    }
    private interface Action{void run()throws Exception;}
    private void confirm(String project,String text,Action action){new AlertDialog.Builder(this).setTitle(project).setMessage(text).setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,i)->work(action)).show();}
    private void work(Action action){if(busy||group==null)return;busy=true;LinkGroup g=group;report.setText("…");
        task("link-job",()->{try{action.run();runOnUiThread(()->{if(group==g&&report.getText().toString().equals("…"))report.setText(p.t("Готово","Done"));});}
            catch(Exception e){runOnUiThread(()->{if(group==g)report.setText(p.t("Операция прервана: ","Operation aborted: ")+e.getClass().getSimpleName());});}
            finally{runOnUiThread(()->{if(group==g)busy=false;});}});}
    private void receive(String from,byte[] data){
        if(group==null||isFinishing()||isDestroyed()){incoming.set(false);return;}
        EditText name=Ui.edit(this,p.t("Новое имя проекта","New project name"));name.setSingleLine();
        new AlertDialog.Builder(this).setTitle("ZIP · "+from).setMessage(p.t("Сохраняй только доверенные проекты. Проверь код перед запуском.","Accept trusted projects only. Review before running.")).setView(name).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(p.t("Импорт","Import"),(d,i)->{String n=name.getText().toString();work(()->store.importZip(n,new ByteArrayInputStream(data)));}).setOnDismissListener(d->incoming.set(false)).show();
    }
    private void disconnect(){generation++;if(qrDialog!=null)qrDialog.dismiss();qrDialog=null;displayed=null;stopServer();LinkGroup old=group;group=null;connected.remove(this);active=!connected.isEmpty();members=null;busy=false;weights.clear();if(old!=null)task("link-close",old::close);if(!isFinishing()&&!isDestroyed())home();}
    @Override protected void onDestroy(){super.onDestroy();if(group!=null)disconnect();}
}
