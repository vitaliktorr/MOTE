package dev.mobileterminal;

import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.IOException;

/** One tap per component. Only an explicit Open action launches guest code. */
public final class RuntimeActivity extends Activity {
    private final TerminalSessions sessions=TerminalSessions.INSTANCE;
    private final Runnable refresh=this::refresh;
    private RootfsCatalog.Image image;
    private Prefs p;
    private Button linux,ai,stop,cancel,service;
    private TextView state,system,code;
    private ProgressBar progress;
    private boolean installed,hasAI,occupied;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);p=Prefs.get(this);
        try{if(ProotRuntime.available(this))image=RootfsCatalog.forAbi(Build.SUPPORTED_ABIS[0]);}catch(IOException ignored){}
        LinearLayout body=Ui.scroll(this,"Linux");
        LinearLayout debian=card(body);system=section(debian,"linux","Debian 12");
        linux=Ui.button(this,"",()->{
            if(installed)launch(false);else RuntimePreparation.start(getFilesDir(),image);
            refresh();
        });debian.addView(linux);
        LinearLayout client=card(body);code=section(client,"ai","OpenCode");
        ai=Ui.button(this,"",()->{
            if(hasAI)launch(true);else RuntimePreparation.installOpenCode(getFilesDir(),image);
            refresh();
        });client.addView(ai);
        state=Ui.text(this,"",15,p.accent());state.setPadding(0,Ui.dp(this,14),0,Ui.dp(this,8));body.addView(state);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(p.accent()));body.addView(progress);
        cancel=Ui.button(this,p.t("Отменить установку","Cancel install"),RuntimePreparation::cancel);body.addView(cancel);
        stop=Ui.button(this,p.t("Остановить Linux","Stop Linux"),()->new AlertDialog.Builder(this).setTitle(p.t("Остановить Linux?","Stop Linux?"))
            .setMessage(p.t("Несохранённые изменения пропадут.","Unsaved changes will be lost."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Остановить","Stop"),(d,i)->sessions.stopLinux()).show());body.addView(stop);
        service=Ui.button(this,p.t("Управление установкой","Manage installation"),this::maintenance);service.setBackground(Ui.surface(this,Ui.BG,24));service.setTextColor(p.accent());body.addView(service);
        TextView warning=Ui.text(this,p.t("Программы Linux имеют доступ к данным MOTE.","Linux programs can access MOTE data."),13,Ui.MUTED);warning.setGravity(Gravity.CENTER);body.addView(warning);
        refresh();
        if(b==null&&getIntent().getBooleanExtra("opencode",false)&&hasAI&&ai.isEnabled())launch(true);
    }
    private LinearLayout card(LinearLayout parent){
        LinearLayout card=Ui.panel(this);card.setBackground(Ui.fill(this,Ui.tint(Ui.PANEL,Ui.TEXT,.04f),26));
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,-2);size.topMargin=Ui.dp(this,14);parent.addView(card,size);return card;
    }
    private TextView section(LinearLayout body,String id,String name){
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(0,Ui.dp(this,4),0,Ui.dp(this,14));
        row.addView(LauncherIcon.component(this,id,p.accent()),new LinearLayout.LayoutParams(Ui.dp(this,52),Ui.dp(this,52)));
        LinearLayout labels=new LinearLayout(this);labels.setOrientation(1);labels.setPadding(Ui.dp(this,14),0,0,0);
        labels.addView(Ui.text(this,name,21,Ui.TEXT));TextView status=Ui.text(this,"",14,Ui.MUTED);labels.addView(status);row.addView(labels);body.addView(row);return status;
    }
    private void launch(boolean openCode){
        try{
            if(openCode&&!sessions.linuxActive())sessions.launch(this,"OpenCode","/bin/sh","-c","cd /root && exec /usr/local/bin/opencode --standalone");
            else sessions.createLinux(this);
            Ui.open(this,TerminalActivity.class);
        }catch(Exception|LinkageError e){Ui.error(this,new IOException(e.getMessage(),e));}
    }
    private void maintenance(){
        String[] items={p.t("Очистить кеш Linux","Clear Linux cache"),p.t("Удалить OpenCode","Remove OpenCode"),p.t("Удалить Linux","Remove Linux")};
        new AlertDialog.Builder(this).setItems(items,(d,i)->new AlertDialog.Builder(this).setTitle(items[i]+"?")
            .setMessage(i==2?p.t("Файлы, ключи и программы Debian будут удалены. Проекты MOTE сохранятся.","Debian files, keys and programs will be deleted. MOTE projects will remain."):p.t("Проекты и настройки сохранятся.","Projects and settings will remain."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Подтвердить","Confirm"),(a,b)->RuntimePreparation.maintenance(getFilesDir(),image,i)).show()).show();
    }
    private void update(Button b,boolean enabled,boolean primary,String label){
        b.setText(label);b.setEnabled(enabled);b.setAlpha(enabled?1f:.48f);
        b.setTextColor(primary&&enabled?Ui.BG:Ui.TEXT);b.setBackground(Ui.surface(this,primary&&enabled?p.accent():Ui.tint(Ui.PANEL,Ui.TEXT,.13f),25));
    }
    private void refresh(){
        boolean active=sessions.linuxActive(),busy=RuntimePreparation.busy;
        boolean runningAI=active&&sessions.list().stream().anyMatch(s->sessions.isLinux(s)&&"OpenCode".equals(s.mSessionName));
        String message="";installed=false;hasAI=false;occupied=false;
        try{
            installed=image!=null&&RootfsStore.prepared(getFilesDir(),image);
            hasAI=installed&&OpenCodeStore.executable(getFilesDir(),image);
            occupied=installed&&!hasAI&&OpenCodeStore.occupied(getFilesDir(),image);
        }catch(IOException e){message=e.toString();}
        String ready=p.t("Установлено","Installed");
        system.setText(active?p.t("Работает","Running"):installed?ready:p.t("Нужно 640 МиБ свободно","Requires 640 MiB free"));
        code.setText(hasAI?ready:occupied?p.t("Файл opencode уже есть","File already exists"):!installed?p.t("Сначала установи Linux","Install Linux first"):active?p.t("Сначала останови Linux","Stop Linux first"):p.t("Загрузка до 125 МиБ","Download up to 125 MiB"));
        update(linux,image!=null&&!busy,!installed||active,active?p.t("Вернуться в терминал","Resume terminal"):installed?p.t("Открыть Linux","Open Linux"):p.t("Установить Linux","Install Linux"));
        update(ai,installed&&!busy&&!occupied&&(!active||runningAI),!active,hasAI?p.t("Открыть OpenCode","Open OpenCode"):p.t("Установить OpenCode","Install OpenCode"));
        stop.setVisibility(active?View.VISIBLE:View.GONE);stop.setEnabled(sessions.linuxState()!=LinuxSession.State.STOPPING);
        service.setVisibility(image!=null&&!busy&&!active?View.VISIBLE:View.GONE);
        String phase=RuntimePreparation.phase;
        progress.setVisibility(busy?View.VISIBLE:View.GONE);cancel.setVisibility(busy&&!phase.equals("maintenance")?View.VISIBLE:View.GONE);cancel.setEnabled(!phase.equals("cancelling"));
        if(image==null)message=p.t("Нужен Android ARM64 или x86_64","ARM64 or x86_64 Android required");
        else if(busy||phase.equals("error")){
            switch(phase){
                case "maintenance":message=p.t("Очистка…","Cleaning…");break;
                case "extract":message=p.t("Распаковка Linux…","Unpacking Linux…");break;
                case "cancelling":message=p.t("Отмена…","Cancelling…");break;
                case "error":message=p.t("Ошибка: ","Error: ")+RuntimePreparation.detail;break;
                default:message=(phase.equals("OpenCode")?"OpenCode":"Linux")+" · "+RuntimePreparation.detail;
            }
        }else if(sessions.linuxFailure()!=null)message=sessions.linuxFailure();
        else if(active)message=sessions.linuxNetworkWarning;
        state.setText(message);state.setVisibility(message.isEmpty()?View.GONE:View.VISIBLE);
    }
    @Override protected void onStart(){super.onStart();sessions.runtimeListener=refresh;RuntimePreparation.listen(refresh);}
    @Override protected void onStop(){if(sessions.runtimeListener==refresh)sessions.runtimeListener=null;RuntimePreparation.unlisten(refresh);super.onStop();}
}
