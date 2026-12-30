package dev.mobileterminal;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Home owns consent. The guest can propose edits, never confirm them. */
final class HomeEditor {
    private final HomeActivity screen;
    private final Prefs p;
    private final HomeLayout layout;
    private final Map<String,String> names;
    private final WidgetBoard board;
    private final SharedPreferences saved,widgets;
    private AlertDialog dialog;
    HomeEditor(HomeActivity screen,Prefs p,HomeLayout layout,Map<String,String> names,WidgetBoard board){
        this.screen=screen;this.p=p;this.layout=layout;this.names=names;this.board=board;
        saved=screen.getPreferences(0);widgets=screen.getSharedPreferences("home-widgets",0);
    }
    private boolean enabled(){return saved.getBoolean("homeControl",false);}
    void pause(){if(dialog!=null)dialog.dismiss();}
    void customize(String id){
        if(!layout.slots.contains(id)||!names.containsKey(id))return;
        try{
            ShortcutEditor edit=new ShortcutEditor(screen,layout,p,id,names.get(id));
            dialog=edit.show(()->{
                if(!layout.slots.contains(id))return;
                try{
                    HomeLayout next=new HomeLayout(layout.snapshot());
                    if(edit.style.length()==0)next.styles.remove(id);else next.styles.put(id,edit.style);
                    next.write(saved.edit()).apply();screen.recreate();
                }catch(Exception e){Ui.error(screen,e);}
            });
        }catch(Exception e){Ui.error(screen,e);}
    }
    void publish(){
        if(!enabled())return;
        try{
            Path dir=HomeBridge.dir(screen);StringBuilder apps=new StringBuilder();
            for(Map.Entry<String,String> e:names.entrySet())apps.append(e.getKey()).append('\t').append(e.getValue().replaceAll("[\\p{Cc}\\p{Cf}]"," ")).append('\n');
            HomeBridge.write(dir.resolve("apps.txt"),apps.toString(),false);
            JSONArray grid=board.snapshot();
            HomeBridge.write(dir.resolve("home.txt"),HomePlan.describe(layout,p,grid,grid.getInt(0)*grid.getInt(1)),false);
        }catch(Exception error){Ui.error(screen,error);}
    }
    void manage(){
        boolean on=enabled();
        String message=p.t("Удерживай ярлык и перетащи его в другую ячейку. Для смены страницы задержись у края экрана.\n\n","Hold and drag a shortcut. Pause at an edge to switch pages.\n\n")+
            p.t("Программы Debian увидят список приложений, ярлыки, настройки интерфейса и клавиатуры, описания виджетов. OpenCode может отправить эти данные провайдеру. Используй доверенные проекты.\n\n","Debian programs can read your app list, shortcuts, UI and keyboard settings and widget definitions. OpenCode may send these to your provider. Use trusted projects only.\n\n")+
            p.t("Попроси OpenCode создать приложение, настроить клавиатуру или добавить виджет. Проверь изменения и адреса источников на главной. Отключение остановит обновление данных этих виджетов.","Ask OpenCode to create an app, customize the keyboard or add a widget. Review changes and feed URLs on Home. Disabling pauses live widget feeds.");
        AlertDialog.Builder b=new AlertDialog.Builder(screen).setTitle(p.t("Рабочий стол · OpenCode","Home · OpenCode")).setMessage(message)
            .setPositiveButton(on?p.t("Выключить","Disable"):p.t("Включить","Enable"),(d,i)->{
                try{
                    if(on)saved.edit().putBoolean("homeControl",false).apply();
                    HomeBridge.clear(screen);
                    if(!on){saved.edit().putBoolean("homeControl",true).apply();publish();}
                    Ui.toast(screen,on?p.t("Управление выключено","Home control off"):p.t("Готово. Открой OpenCode или Linux.","Ready. Open OpenCode or Linux."));
                    board.liveEnabled(!on);
                }catch(Exception error){Ui.error(screen,error);}
            }).setNegativeButton(android.R.string.cancel,null);
        if(saved.contains("homeUndo"))b.setNeutralButton(p.t("Откатить","Undo"),(d,i)->undo());
        dialog=b.show();
    }
    void review(){
        if(!enabled()||screen.isFinishing()||screen.isDestroyed())return;
        publish();
        try{
            String request=HomeBridge.pending(screen);if(request==null)return;
            String storedGrid=widgets.getString("grid",null);
            JSONArray original=board.snapshot();HomePlan plan=new HomePlan(layout,p,original,names);plan.parse(request);
            if(!plan.projects.isEmpty())plan.validateProjects(new ProjectStore(new java.io.File(screen.getFilesDir(),"projects")));
            LinearLayout preview=Ui.column(screen);preview.setPadding(Ui.dp(screen,20),Ui.dp(screen,12),Ui.dp(screen,20),Ui.dp(screen,12));
            preview.addView(Ui.text(screen,plan.summary.toString(),16,Ui.TEXT));
            for(LiveSpec spec:plan.previews)preview.addView(new LiveWidget(screen,spec,p,true),-1,Ui.dp(screen,105));
            for(String id:plan.changed)if(plan.layout.slots.contains(id)&&names.containsKey(id)){
                LinearLayout row=new LinearLayout(screen);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                int size=Ui.dp(screen,54);row.addView(screen.previewIcon(id,plan.layout,plan.settings),size,size);
                row.addView(Ui.text(screen,"   "+plan.layout.label(id,names.get(id)),16,Ui.TEXT));preview.addView(row);
            }
            ScrollView scroll=new ScrollView(screen);scroll.addView(preview);
            dialog=new AlertDialog.Builder(screen).setTitle(p.t("Изменить рабочий стол?","Change Home screen?"))
                .setView(scroll).setNegativeButton(p.t("Отклонить","Reject"),(d,i)->discard(request))
                .setOnCancelListener(d->discard(request))
                .setPositiveButton(p.t("Применить","Apply"),(d,i)->{
                    try{
                        if(!enabled()||!request.equals(HomeBridge.pending(screen))||(plan.widgets&&!Objects.equals(storedGrid,widgets.getString("grid",null)))
                                ||!p.json.toString().equals(Prefs.get(screen).json.toString()))throw new IOException(p.t("Запрос или настройки изменились. Открой рабочий стол заново.","Request or settings changed. Reopen Home."));
                        // Closing the terminal keyboard resizes the grid without a user edit.
                        // Revalidate the same commands on the final grid, keeping the reviewed effects.
                        HomePlan current=plan;
                        if(plan.widgets&&!original.toString().equals(board.snapshot().toString())){
                            current=new HomePlan(layout,p,board.snapshot(),names);current.parse(request);
                            if(!current.summary.toString().equals(plan.summary.toString()))throw new IOException(p.t("Открой рабочий стол заново.","Reopen Home."));
                        }
                        if(current.source!=null){discard(request);screen.extractSource(current.source);return;}
                        if(!current.projects.isEmpty())current.validateProjects(new ProjectStore(new java.io.File(screen.getFilesDir(),"projects")));
                        apply(current);discard(request);screen.recreate();
                    }catch(Exception error){Ui.error(screen,error);}
                }).show();
        }catch(Exception bad){
            try{Files.deleteIfExists(HomeBridge.dir(screen).resolve("pending"));}catch(IOException ignored){}
            dialog=new AlertDialog.Builder(screen).setTitle(p.t("Изменения отклонены","Changes rejected"))
                .setMessage(p.t("Рабочий стол сохранён. ","Home is unchanged. ")+(bad instanceof IllegalArgumentException&&bad.getMessage()!=null?bad.getMessage():p.t("Неверный запрос.","Invalid request.")))
                .setPositiveButton("OK",null).show();
        }
    }
    private void discard(String request){
        try{if(request.equals(HomeBridge.pending(screen)))Files.deleteIfExists(HomeBridge.dir(screen).resolve("pending"));}catch(IOException error){Ui.error(screen,error);}
    }
    private void apply(HomePlan plan)throws Exception{
        JSONObject backup=new JSONObject(),appearance=new JSONObject();
        for(String k:new String[]{"accent","theme","wallpaper","columns","fontScale","keyboardHeight","language","eco","extraKeys"})
            if(!Objects.equals(p.json.optString(k),plan.settings.json.optString(k)))appearance.put(k,p.json.has(k)?p.json.get(k):JSONObject.NULL);
        if(appearance.length()>0)backup.put("appearance",appearance);
        if(!plan.changed.isEmpty())backup.put("layout",layout.snapshot());
        if(plan.widgets)backup.put("grid",widgets.getString("grid","")).put("sharedGrid",widgets.getBoolean("sharedGrid",false));
        if(!saved.edit().putString("homeUndo",backup.toString()).commit())throw new IOException("Backup");
        if(appearance.length()>0)plan.settings.save(screen);
        if(plan.widgets)widgets.edit().putString("grid",plan.grid.toString()).putBoolean("sharedGrid",true).apply();
        if(!plan.changed.isEmpty())plan.layout.write(saved.edit()).apply();
    }
    private void undo(){
        dialog=new AlertDialog.Builder(screen).setTitle(p.t("Вернуть прежний вид?","Restore previous layout?"))
            .setMessage(p.t("Ручные правки в затронутых разделах после последнего применения тоже будут отменены.","This also reverts later manual edits in the affected sections."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,i)->{
                try{
                    JSONObject backup=new JSONObject(saved.getString("homeUndo",""));SharedPreferences.Editor e=saved.edit();
                    if(backup.has("layout"))new HomeLayout(backup.getJSONObject("layout")).write(e);
                    if(backup.has("appearance")){
                        JSONObject previous=backup.getJSONObject("appearance");Prefs now=Prefs.get(screen);
                        for(Iterator<String> keys=previous.keys();keys.hasNext();){String k=keys.next();if(previous.isNull(k))now.json.remove(k);else now.json.put(k,previous.get(k));}
                        now.save(screen);
                    }
                    if(backup.has("grid")){String old=backup.getString("grid");widgets.edit().putString("grid",old.isEmpty()?null:old).putBoolean("sharedGrid",backup.optBoolean("sharedGrid")).apply();}
                    e.remove("homeUndo").apply();screen.recreate();
                }catch(Exception error){Ui.error(screen,error);}
            }).show();
    }
}
