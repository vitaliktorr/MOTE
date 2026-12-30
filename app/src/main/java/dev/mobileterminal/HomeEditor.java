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
            p.t("После включения программы Debian увидят список приложений, веб-ярлыки и оформление. OpenCode может отправить эти данные провайдеру. Работай только с доверенными проектами.\n\n","When enabled, Debian programs can read your app list, web shortcuts and appearance. OpenCode may send these to your provider. Use trusted projects only.\n\n")+
            p.t("Пример запроса в OpenCode:\n@mote-home Перемести OpenCode на первое место и сделай значок круглым и фиолетовым.\n\nВернись на главный экран и подтверди изменения.","Try in OpenCode:\n@mote-home Move OpenCode to the first slot and make its icon round and purple.\n\nReturn to Home to confirm changes.");
        AlertDialog.Builder b=new AlertDialog.Builder(screen).setTitle(p.t("Рабочий стол · OpenCode","Home · OpenCode")).setMessage(message)
            .setPositiveButton(on?p.t("Выключить","Disable"):p.t("Включить","Enable"),(d,i)->{
                try{
                    if(on)saved.edit().putBoolean("homeControl",false).apply();
                    HomeBridge.clear(screen);
                    if(!on){saved.edit().putBoolean("homeControl",true).apply();publish();}
                    Ui.toast(screen,on?p.t("Управление выключено","Home control off"):p.t("Готово. Открой OpenCode или Linux.","Ready. Open OpenCode or Linux."));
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
            LinearLayout preview=Ui.column(screen);preview.setPadding(Ui.dp(screen,20),Ui.dp(screen,12),Ui.dp(screen,20),Ui.dp(screen,12));
            preview.addView(Ui.text(screen,plan.summary.toString(),16,Ui.TEXT));
            for(String id:plan.changed)if(plan.layout.slots.contains(id)){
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
        for(String k:new String[]{"accent","theme","wallpaper"})if(!p.json.getString(k).equals(plan.settings.json.getString(k)))appearance.put(k,p.json.getString(k));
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
                        for(String k:new String[]{"accent","theme","wallpaper"})if(previous.has(k))now.json.put(k,previous.getString(k));
                        now.save(screen);
                    }
                    if(backup.has("grid")){String old=backup.getString("grid");widgets.edit().putString("grid",old.isEmpty()?null:old).putBoolean("sharedGrid",backup.optBoolean("sharedGrid")).apply();}
                    e.remove("homeUndo").apply();screen.recreate();
                }catch(Exception error){Ui.error(screen,error);}
            }).show();
    }
}
