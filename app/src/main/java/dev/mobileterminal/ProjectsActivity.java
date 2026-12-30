package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

public class ProjectsActivity extends Activity {
    private boolean visible;
    private ProjectStore store;private Prefs p;private String pending;private final ExecutorService io=Executors.newSingleThreadExecutor();
    @Override public void onCreate(Bundle b){super.onCreate(b);try{store=new ProjectStore(new File(getFilesDir(),"projects"));}catch(Exception e){Ui.error(this,e);}if(b!=null)pending=b.getString("pending");}
    @Override protected void onResume(){super.onResume();visible=true;render();}
    @Override protected void onPause(){visible=false;super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){b.putString("pending",pending);super.onSaveInstanceState(b);}
    private void render(){
        p=Prefs.get(this);LinearLayout body=Ui.scroll(this,p.t("Проекты","Projects"));if(store==null)return;
        body.addView(Ui.button(this,p.t("+ Новый проект","+ New project"),()->ask(false)));
        body.addView(Ui.button(this,p.t("+ Мини-приложение и виджет","+ Mini-app and widget"),this::mini));
        body.addView(Ui.button(this,p.t("Исходники MOTE · OpenCode","MOTE source · OpenCode"),this::source));
        body.addView(Ui.button(this,p.t("Импортировать ZIP как новый проект","Import ZIP as new project"),()->ask(true)));
        for(String n:store.projects()){
            Button b=Ui.button(this,"▦  "+n,()->showProject(n));b.setOnLongClickListener(v->{actions(n,"",false);return true;});body.addView(b);
        }
        if(getIntent().hasExtra("project")){
            String n=getIntent().getStringExtra("project"),path=getIntent().getStringExtra("path"),task=getIntent().getStringExtra("task");getIntent().removeExtra("project");
            if("run".equals(task)||"ai".equals(task))launch(n,task);else browse(n,path);
        }
    }
    private void mini(){
        EditText name=Ui.edit(this,p.t("Название","Name"));name.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle(p.t("Мини-приложение и виджет","Mini-app and widget")).setView(name)
            .setMessage(p.t("Измени index.html и widget.json в редакторе или OpenCode. Затем выбери «Применить виджет» в проекте.","Edit index.html and widget.json in the editor or OpenCode, then choose Apply widget in the project."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,i)->{try{
                String n=ProjectStore.name(name.getText().toString().trim());ProjectTile.create(store,n);render();showProject(n);
            }catch(Exception e){Ui.error(this,e);}}).show();
    }
    private void source(){
        new AlertDialog.Builder(this).setTitle(p.t("Распаковать исходники MOTE?","Extract MOTE source?"))
            .setMessage(p.t("Получишь отдельный проект с кодом этой версии, ресурсами и скриптом сборки. В нём можно работать через OpenCode. Изменения Java вступят в силу после сборки на ПК и установки подписанного APK. Личный ключ подписи в комплект не входит.","Creates a separate editable project with the current code, resources and build script. Open it in OpenCode. Java changes require a PC build and installation of a signed APK. No signing key is included."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Распаковать","Extract"),(d,i)->{
                ProgressDialog progress=ProgressDialog.show(this,"MOTE","…",true,false);
                io.execute(()->{try{
                    String base="MOTE "+getPackageManager().getPackageInfo(getPackageName(),0).versionName;
                    String name=base;for(int k=2;store.project(name).exists();k++)name=base+" - "+k;
                    try(InputStream input=getAssets().open("mote-source.zip")){store.importZip(name,input);}
                    String project=name;runOnUiThread(()->{if(!isDestroyed()){progress.dismiss();if(visible){render();showProject(project);}}});
                }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()){progress.dismiss();Ui.error(this,e);}});}});
            }).show();
    }
    private void actions(String project,String path,boolean file){
        String id=(file?"file/":"folder/")+project+"/"+path;
        new AlertDialog.Builder(this).setTitle(path.isEmpty()?project:path).setItems(new String[]{p.t("Открыть","Open"),p.t("На главный экран","Add to Home"),p.t("Поделиться","Share")},(d,i)->{
            try{
                ShareFiles.source(store,project,path,file);
                if(i==0){if(file)edit(project,path);else browse(project,path);}
                else if(i==1){ShareActivity.pin(this,id,null);Ui.open(this,HomeActivity.class);}
                else ShareActivity.shortcut(this,id,null);
            }catch(Exception e){Ui.error(this,e);}
        }).show();
    }
    private void browse(String project,String path){
        try{
            File dir=ShareFiles.source(store,project,path,false).toFile();
            java.util.ArrayList<String> labels=new java.util.ArrayList<>();labels.add(p.t("Действия с папкой","Folder actions"));
            File[] list=dir.listFiles(f->!f.getName().startsWith(".")&&!java.nio.file.Files.isSymbolicLink(f.toPath())&&(f.isFile()||f.isDirectory()));
            if(list==null||list.length>1000)throw new IOException("Folder unavailable or too large");
            java.util.Arrays.sort(list);for(File f:list)labels.add((f.isDirectory()?"▦  ":"")+f.getName());
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(project+" / "+path).setItems(labels.toArray(new String[0]),(d,i)->{
                if(i==0){actions(project,path,false);return;}
                File f=list[i-1];String next=(path.isEmpty()?"":path+"/")+f.getName();
                if(f.isDirectory())browse(project,next);else edit(project,next);
            }).show();
            dialog.getListView().setOnItemLongClickListener((v,b,i,k)->{
                if(i==0)return false;dialog.dismiss();File f=list[i-1];actions(project,(path.isEmpty()?"":path+"/")+f.getName(),f.isFile());return true;
            });
        }catch(Exception e){Ui.error(this,e);}
    }
    private void widget(String name){
        try{
            org.json.JSONObject data=ProjectTile.read(store,name);LinearLayout row=Ui.panel(this);
            row.addView(new ProjectTile(this,data),Ui.dp(this,64),Ui.dp(this,64));row.addView(Ui.text(this,data.getString("text"),16,Ui.TEXT));
            new AlertDialog.Builder(this).setTitle(name+" · 1 × 1").setView(row).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(p.t("Применить","Apply"),(d,i)->{try{ShareActivity.tile(this,name,data);Ui.open(this,HomeActivity.class);}catch(Exception e){Ui.error(this,e);}}).show();
        }catch(Exception e){Ui.error(this,e);}
    }
    private void ask(boolean zip){EditText e=Ui.edit(this,p.t("Название проекта","Project name"));e.setSingleLine(true);new AlertDialog.Builder(this).setTitle(zip?p.t("Импорт ZIP","Import ZIP"):p.t("Новый проект","New project")).setView(e).setPositiveButton("OK",(d,w)->{try{String n=ProjectStore.name(e.getText().toString().trim());if(store.project(n).exists())throw new IOException(p.t("Имя занято","Name already exists"));if(zip){pending=n;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1);}else{store.create(n);render();showProject(n);}}catch(Exception ex){Ui.error(this,ex);}}).setNegativeButton(android.R.string.cancel,null).show();}
    private void showProject(String n){
        java.util.List<String> files;
        try{files=store.files(n);}catch(Exception e){Ui.error(this,e);files=java.util.Collections.emptyList();}
        java.util.ArrayList<String> choices=new java.util.ArrayList<>();
        java.util.Collections.addAll(choices,p.t("Открыть в OpenCode","Open in OpenCode"),p.t("Терминал Debian","Debian terminal"),p.t("Запустить main.sh","Run main.sh"),p.t("Предпросмотр index.html","Preview index.html"),p.t("Изменения и восстановление","Changes and recovery"),p.t("+ Новый файл","+ New file"),p.t("Экспорт ZIP","Export ZIP"),p.t("Открыть консоль здесь","Open console here"));
        choices.add(p.t("Сервер Python · 127.0.0.1:8080","Python server · 127.0.0.1:8080"));
        SharedPreferences widgets=getSharedPreferences("widgets",0);java.util.Set<String> web=new java.util.HashSet<>(widgets.getStringSet("projects",java.util.Collections.emptySet()));
        choices.add(web.contains(n)?p.t("Убрать веб-ярлык с главной","Remove web shortcut"):p.t("Веб-ярлык на главную","Add web shortcut to Home"));
        choices.add(p.t("Файлы и папки · закрепить или поделиться","Files and folders · pin or share"));
        if(files.contains(ProjectTile.FILE))choices.add(p.t("Применить виджет","Apply widget"));
        int first=choices.size();choices.addAll(files);
        AlertDialog menu=new AlertDialog.Builder(this).setTitle(n).setItems(choices.toArray(new String[0]),(d,i)->{
            if(i>=first){edit(n,choices.get(i));return;}
            switch(i){
                case 0:case 1:case 2:launch(n,new String[]{"ai","shell","run"}[i]);break;
                case 3:new AlertDialog.Builder(this).setTitle(n).setMessage(p.t("Запустить локальный HTML и JavaScript доверенного проекта? Сеть отключена.","Run local HTML and JavaScript from this trusted project? Network disabled.")).setPositiveButton("OK",(a,w)->startActivity(new Intent(this,PreviewActivity.class).putExtra("project",n))).setNegativeButton(android.R.string.cancel,null).show();break;
                case 4:snapshot(n,"changes",null);break;
                case 5:EditText e=Ui.edit(this,"main.py / src/app.js");new AlertDialog.Builder(this).setTitle(p.t("Путь файла","File path")).setView(e).setPositiveButton("OK",(a,b)->{try{String path=e.getText().toString();if(store.resolve(n,path).exists())throw new IOException("File exists");store.write(n,path,"");edit(n,path);}catch(Exception ex){Ui.error(this,ex);}}).setNegativeButton(android.R.string.cancel,null).show();break;
                case 6:pending=n;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,n+".zip"),2);break;
                case 7:startActivity(new Intent(this,ConsoleActivity.class).putExtra("project",n));break;
                case 8:launch(n,"server");break;
                case 9:try{if(!web.remove(n)){store.read(n,"index.html");web.add(n);}widgets.edit().putStringSet("projects",web).apply();Ui.toast(this,p.t("Сохранено","Saved"));}catch(Exception ex){Ui.error(this,ex);}break;
                case 10:browse(n,"");break;
                case 11:widget(n);break;
            }
        }).show();
        menu.getListView().setOnItemLongClickListener((v,b,i,k)->{if(i<first)return false;menu.dismiss();actions(n,choices.get(i),true);return true;});
    }
    private void launch(String n,String action){
        boolean ai=action.equals("ai");
        try{
            RootfsCatalog.Image image=RootfsCatalog.forAbi(android.os.Build.SUPPORTED_ABIS[0]);
            if(TerminalSessions.INSTANCE.linuxActive()||RuntimePreparation.busy||!RootfsStore.prepared(getFilesDir(),image)||(ai&&!OpenCodeStore.executable(getFilesDir(),image))){
                Ui.open(this,RuntimeActivity.class);return;
            }
            if(action.equals("run"))ShareFiles.source(store,n,"main.sh",true);
        }catch(Exception e){Ui.error(this,e);return;}
        String text=p.t("Только доверенные проекты. Debian имеет доступ к сети и данным приложения. PRoot не песочница.","Trusted projects only. Debian can access the network and app data. PRoot is not a sandbox.");
        if(ai)text+=p.t("\nOpenCode может загрузить плагины и передать код провайдеру. Текущий снимок заменит предыдущий (до 32 МиБ, без ссылок и .history).","\nOpenCode may load plugins and send code to the provider. The new snapshot replaces the previous one (32 MiB limit, excludes links and .history).");
        if(action.equals("server"))text+=p.t("\nТребуется Python 3. Все приложения телефона смогут читать файлы проекта, включая скрытые, и цели символьных ссылок. Не запускай в проектах с секретами. Остановка: Ctrl+C.","\nRequires Python 3. All local apps can read files including hidden files and symlink targets. Avoid projects with secrets. Stop with Ctrl+C.");
        new AlertDialog.Builder(this).setTitle(n+" · "+(ai?"OpenCode":action)).setMessage(text).setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,w)->{if(ai)snapshot(n,"ai",null);else start(n,action);}).show();
    }
    private void start(String n,String action){try{TerminalSessions.INSTANCE.project(this,n,action);Ui.open(this,TerminalActivity.class);}catch(Exception e){Ui.error(this,e);}}
    private void snapshot(String n,String action,String target){
        ProgressDialog progress=ProgressDialog.show(this,n,"…",true,false);
        io.execute(()->{try{
            Checkpoint cp=new Checkpoint(getFilesDir(),store,n);
            if(action.equals("ai"))cp.save();else if(target!=null)cp.restore(target);
            String changes=action.equals("changes")?cp.changes():null;
            runOnUiThread(()->{if(isDestroyed())return;progress.dismiss();if(isFinishing())return;
                if(changes!=null){EditText name=Ui.edit(this,p.t("Новое имя для восстановления","Restore as a new project"));name.setSingleLine();
                    new AlertDialog.Builder(this).setTitle(n+" · + / ~ / −").setMessage(changes.isEmpty()?p.t("Без изменений","No changes"):changes).setView(name).setPositiveButton(p.t("Восстановить копию","Restore copy"),(a,w)->snapshot(n,"restore",name.getText().toString())).setNegativeButton(android.R.string.cancel,null).show();
                }else if(target!=null)render();else if(visible)start(n,"ai");
            });
        }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()){progress.dismiss();Ui.error(this,e);}});}});
    }
    private void edit(String n,String path){startActivity(new Intent(this,EditorActivity.class).putExtra("project",n).putExtra("path",path));}
    @Override public void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null||pending==null)return;final String n=pending;pending=null;final android.net.Uri uri=data.getData();ProgressDialog progress=ProgressDialog.show(this,"ZIP",p.t("Обработка…","Processing…"),true,false);io.execute(()->{Exception error=null;try{if(req==1){InputStream in=getContentResolver().openInputStream(uri);if(in==null)throw new IOException("No input");store.importZip(n,in);}else if(req==2){OutputStream out=getContentResolver().openOutputStream(uri);if(out==null)throw new IOException("No output");store.exportZip(n,out);}}catch(Exception e){error=e;}final Exception failure=error;runOnUiThread(()->{if(isDestroyed())return;progress.dismiss();if(failure!=null)Ui.error(this,failure);else{Ui.toast(this,p.t("Готово","Done"));render();}});});}
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}
