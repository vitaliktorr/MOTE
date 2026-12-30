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
        body.addView(Ui.text(this,p.t("Проекты отделены от Linux и настроек лаунчера. Экспортируй ZIP перед удалением приложения. Код проектов выполняется только по твоей команде; PRoot не является защитной песочницей.","Projects are separate from Linux and launcher settings. Export ZIPs before uninstalling. Project code runs only on your command; PRoot is not a security sandbox."),14,Ui.MUTED));
        body.addView(Ui.button(this,p.t("+ Новый проект","+ New project"),()->ask(false)));
        body.addView(Ui.button(this,p.t("Импортировать ZIP как новый проект","Import ZIP as new project"),()->ask(true)));
        for(String n:store.projects())body.addView(Ui.button(this,"▦  "+n,()->showProject(n)));
    }
    private void ask(boolean zip){EditText e=Ui.edit(this,p.t("Название проекта","Project name"));e.setSingleLine(true);new AlertDialog.Builder(this).setTitle(zip?p.t("Импорт ZIP","Import ZIP"):p.t("Новый проект","New project")).setView(e).setPositiveButton("OK",(d,w)->{try{String n=ProjectStore.name(e.getText().toString().trim());if(store.project(n).exists())throw new IOException(p.t("Имя занято","Name already exists"));if(zip){pending=n;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),1);}else{store.create(n);render();showProject(n);}}catch(Exception ex){Ui.error(this,ex);}}).setNegativeButton(android.R.string.cancel,null).show();}
    private void showProject(String n){
        java.util.List<String> files;
        try{files=store.files(n);}catch(Exception e){Ui.error(this,e);files=java.util.Collections.emptyList();}
        java.util.ArrayList<String> choices=new java.util.ArrayList<>();
        java.util.Collections.addAll(choices,p.t("Открыть в OpenCode","Open in OpenCode"),p.t("Терминал Debian","Debian terminal"),p.t("Запустить main.sh","Run main.sh"),p.t("Предпросмотр index.html","Preview index.html"),p.t("Изменения и восстановление","Changes and recovery"),p.t("+ Новый файл","+ New file"),p.t("Экспорт ZIP","Export ZIP"),p.t("Открыть консоль здесь","Open console here"));
        choices.add(p.t("Сервер Python · 127.0.0.1:8080","Python server · 127.0.0.1:8080"));
        SharedPreferences widgets=getSharedPreferences("widgets",0);java.util.Set<String> web=new java.util.HashSet<>(widgets.getStringSet("projects",java.util.Collections.emptySet()));
        choices.add(web.contains(n)?p.t("Убрать веб-ярлык с главной","Remove web shortcut"):p.t("Веб-ярлык на главную","Add web shortcut to Home"));choices.addAll(files);
        new AlertDialog.Builder(this).setTitle(n).setItems(choices.toArray(new String[0]),(d,i)->{
            switch(i){
                case 0:case 1:case 2:launch(n,new String[]{"ai","shell","run"}[i]);break;
                case 3:new AlertDialog.Builder(this).setTitle(n).setMessage(p.t("Запустить локальный HTML и JavaScript доверенного проекта? Сеть отключена.","Run local HTML and JavaScript from this trusted project? Network disabled.")).setPositiveButton("OK",(a,w)->startActivity(new Intent(this,PreviewActivity.class).putExtra("project",n))).setNegativeButton(android.R.string.cancel,null).show();break;
                case 4:snapshot(n,"changes",null);break;
                case 5:EditText e=Ui.edit(this,"main.py / src/app.js");new AlertDialog.Builder(this).setTitle(p.t("Путь файла","File path")).setView(e).setPositiveButton("OK",(a,b)->{try{String path=e.getText().toString();if(store.resolve(n,path).exists())throw new IOException("File exists");store.write(n,path,"");edit(n,path);}catch(Exception ex){Ui.error(this,ex);}}).setNegativeButton(android.R.string.cancel,null).show();break;
                case 6:pending=n;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,n+".zip"),2);break;
                case 7:startActivity(new Intent(this,ConsoleActivity.class).putExtra("project",n));break;
                case 8:launch(n,"server");break;
                case 9:try{if(!web.remove(n)){store.read(n,"index.html");web.add(n);}widgets.edit().putStringSet("projects",web).apply();Ui.toast(this,p.t("Сохранено","Saved"));}catch(Exception ex){Ui.error(this,ex);}break;
                default:edit(n,choices.get(i));
            }
        }).show();
    }
    private void launch(String n,String action){
        boolean ai=action.equals("ai");
        try{
            RootfsCatalog.Image image=RootfsCatalog.forAbi(android.os.Build.SUPPORTED_ABIS[0]);
            if(TerminalSessions.INSTANCE.linuxActive()||RuntimePreparation.busy||!RootfsStore.prepared(getFilesDir(),image)||(ai&&!OpenCodeStore.executable(getFilesDir(),image))){
                new AlertDialog.Builder(this).setMessage(p.t("Подготовь Debian, для ИИ установи OpenCode. Перед запуском проекта останови текущую сессию Linux.","Prepare Debian, and install OpenCode for AI. Stop any active Linux session before opening a project.")).setPositiveButton("Linux",(d,w)->Ui.open(this,RuntimeActivity.class)).setNegativeButton(android.R.string.cancel,null).show();return;
            }
            if(action.equals("run")&&!store.resolve(n,"main.sh").isFile())throw new IOException("main.sh ?");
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
