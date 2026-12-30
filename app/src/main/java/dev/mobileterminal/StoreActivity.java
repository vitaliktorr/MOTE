package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

public final class StoreActivity extends Activity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private Prefs p;private LinearLayout list;private TextView status;private Button check;
    private List<AppCatalog.App> entries=Collections.emptyList();
    private boolean busy;private File file;private AppCatalog.App ready;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);if(!Activation.ready(this)){finish();return;}p=Prefs.get(this);
        LinearLayout body=Ui.scroll(this,p.t("Магазин приложений","App store"));
        status=Ui.text(this,"",14,Ui.MUTED);body.addView(status);
        check=Ui.button(this,p.t("Обновить каталог","Refresh catalog"),this::refresh);body.addView(check);
        list=Ui.column(this);list.setPadding(0,0,0,0);body.addView(list);
        body.addView(Ui.button(this,p.t("Настроить уведомления","Update notifications"),()->Ui.open(this,UpdatesActivity.class)));
        body.addView(Ui.text(this,p.t("Источник: GitHub · vitaliktorr/MOTE/apps. Обновления приложений устанавливаются отдельно от лаунчера.","Source: GitHub · vitaliktorr/MOTE/apps. App updates install separately from the launcher."),13,Ui.MUTED));
        try{entries=AppCatalog.read(this,false);}catch(Exception ignored){}
        refresh();
    }
    private void refresh(){
        if(busy)return;setBusy(true,p.t("Проверка GitHub…","Checking GitHub…"));
        io.execute(()->{
            try{
                List<AppCatalog.App> data=AppCatalog.read(this,true);
                runOnUiThread(()->{if(!isDestroyed()){entries=data;setBusy(false,p.t("Каталог обновлён","Catalog updated"));}});
            }catch(Exception e){runOnUiThread(()->setBusy(false,p.t("GitHub недоступен · сохранённый каталог","GitHub unavailable · saved catalog")));}
        });
    }
    private void setBusy(boolean value,String message){if(isDestroyed())return;busy=value;check.setEnabled(!busy);status.setText(message);draw();}
    @Override protected void onResume(){super.onResume();if(list!=null)draw();}
    private void draw(){
        list.removeAllViews();
        if(entries.isEmpty()){
            LinearLayout empty=Ui.panel(this);list.addView(empty);
            TextView title=Ui.text(this,p.t("Пока нет приложений","No apps yet"),20,Ui.TEXT);
            title.setCompoundDrawables(Ui.icon(this,R.drawable.ic_store,p.accent(),30),null,null,null);title.setCompoundDrawablePadding(Ui.dp(this,12));empty.addView(title);
            empty.addView(Ui.text(this,p.t("Новые приложения появятся здесь после публикации в каталоге. Co-op уже встроен в MOTE.","New apps will appear here when published. Co-op is built into MOTE."),15,Ui.MUTED));
            empty.addView(Ui.button(this,p.t("Открыть Co-op","Open Co-op"),()->startActivity(new Intent(this,LinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))));
        }
        List<AppCatalog.App> sorted=new ArrayList<>(entries);String requested=getIntent().getAction();
        sorted.sort(Comparator.comparing(a->!a.pkg.equals(requested)));
        for(AppCatalog.App app:sorted){
            LinearLayout card=Ui.panel(this);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=Ui.dp(this,10);list.addView(card,lp);
            card.addView(Ui.text(this,app.name,20,p.accent()));
            card.addView(Ui.text(this,app.version+" · "+android.text.format.Formatter.formatShortFileSize(this,app.size),14,Ui.MUTED));
            card.addView(Ui.text(this,p.t(app.ru,app.en),15,Ui.TEXT));
            long current=app.installed(this);Button action;
            if(current<0){card.addView(Ui.text(this,p.t("Другая подпись · установка заблокирована","Different signer · blocked"),14,Ui.MUTED));continue;}
            if(current>=app.code){
                action=Ui.button(this,p.t("Открыть","Open"),()->{try{startActivity(getPackageManager().getLaunchIntentForPackage(app.pkg));}catch(Exception e){Ui.error(this,e);}});
            }else if(ready!=null&&ready.pkg.equals(app.pkg)&&ready.hash.equals(app.hash)){
                action=Ui.button(this,p.t("Установить","Install"),()->install(app));
            }else action=Ui.button(this,current>0?p.t("Скачать обновление","Download update"):p.t("Скачать","Download"),()->download(app));
            action.setBackground(Ui.surface(this,Ui.tint(Ui.PANEL,p.accent(),.18f),12));action.setEnabled(!busy);card.addView(action);
            card.addView(Ui.button(this,p.t("Поделиться ссылкой на APK","Share APK link"),()->{
                try{startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,app.url()),app.name));}catch(Exception e){Ui.error(this,e);}
            }));
        }
    }
    private void download(AppCatalog.App app){
        setBusy(true,p.t("Загрузка и проверка…","Downloading and verifying…"));
        io.execute(()->{
            try{File fetched=app.download(this);runOnUiThread(()->{
                if(isDestroyed()){fetched.delete();return;}if(file!=null)file.delete();file=fetched;ready=app;
                setBusy(false,p.t("Подпись и файл проверены","Signature and file verified"));
            });}catch(Exception e){runOnUiThread(()->setBusy(false,p.t("Ошибка загрузки или проверки APK","APK download or verification failed")));}
        });
    }
    private void install(AppCatalog.App app){
        if(!getPackageManager().canRequestPackageInstalls()){
            try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(Exception e){Ui.error(this,e);}return;
        }
        setBusy(true,p.t("Проверка APK…","Checking APK…"));File selected=file;
        io.execute(()->{
            try{app.verify(this,selected);if(isDestroyed()||isFinishing())return;Updates.submit(this,selected,app.pkg);
                runOnUiThread(()->setBusy(false,p.t("Запрос передан Android","Sent to Android")));
            }catch(Exception e){runOnUiThread(()->setBusy(false,p.t("Установка отклонена","Install refused")));}
        });
    }
    @Override protected void onDestroy(){super.onDestroy();io.shutdownNow();if(file!=null)file.delete();}
}
