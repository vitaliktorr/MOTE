package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

public final class UpdatesActivity extends Activity {
    private Prefs p;private EditText repo,token;private Switch daily,beta;private TextView state;private Button update,install;
    private boolean resumed,permissionReturned;
    private final Runnable refreshWhenIdle=this::refresh;
    private static final int INSTALL_PERMISSION=41;
    private final SharedPreferences.OnSharedPreferenceChangeListener observer=(s,k)->refresh();
    @Override public void onCreate(Bundle b){
        super.onCreate(b);p=Prefs.get(this);getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        if(!Activation.ready(this)){startActivity(new Intent(this,HomeActivity.class));finish();return;}
        LinearLayout body=Ui.scroll(this,p.t("Обновления MOTE","MOTE updates"));SharedPreferences saved=Updates.prefs(this);
        body.addView(Ui.text(this,"GitHub Releases",20,p.accent()));
        beta=new Switch(this);beta.setTypeface(Ui.regular(this));beta.setText(p.t("Включать бета-версии","Include beta versions"));beta.setTextColor(Ui.TEXT);beta.setChecked(saved.getBoolean("beta",false));beta.setMinimumHeight(Ui.dp(this,48));body.addView(beta);
        body.addView(Ui.text(this,p.t("По умолчанию только стабильные релизы. Бета-версии могут содержать ошибки. Выбор сохраняется при проверке или по кнопке «Сохранить».","Stable releases only by default. Betas can contain bugs. Check for updates or tap Save to keep this setting."),13,Ui.MUTED));
        try{if(OpenCodeProfile.available(getAssets()))body.addView(Ui.text(this,p.t("Релизы GitHub не содержат личный ключ. Сначала запусти Debian с установленным OpenCode, чтобы профиль сохранился в Linux. После обновления и сброса Debian понадобится личный APK или повторная настройка.","GitHub releases omit the personal key. Run Debian with OpenCode installed first to keep your profile in Linux. Resetting Debian after updating will require manual setup or a personal build."),13,p.accent()));}catch(Exception ignored){}
        update=Ui.button(this,p.t("Обновить MOTE","Update MOTE"),()->{if(save(false))prepare(false);});
        update.setBackground(Ui.surface(this,p.accent(),16));update.setTextColor(Ui.BG);body.addView(update);
        install=Ui.button(this,p.t("Установить скачанный APK","Install downloaded APK"),()->prepare(true));body.addView(install);
        state=Ui.text(this,"",14,p.accent());state.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);body.addView(state);
        body.addView(Ui.text(this,p.t("MOTE скачает и проверит обновление, затем остановит Linux, терминалы и Co-op. Сохрани работу перед установкой.","MOTE will download and verify the update, then stop Linux, terminals and Co-op. Save your work before installing."),14,Ui.MUTED));
        repo=Ui.edit(this,"owner/repo");repo.setSingleLine();repo.setText(saved.getString("repo",Updates.DEFAULT_REPO));body.addView(repo);
        token=Ui.edit(this,saved.contains("token")?p.t("Токен сохранён · замена","Token saved · replace"):"GitHub token");token.setSingleLine();token.setSaveEnabled(false);token.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);token.setInputType(129);body.addView(token);
        repo.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){tokenVisibility();}
        });tokenVisibility();
        daily=new Switch(this);daily.setTypeface(Ui.regular(this));daily.setText(p.t("Сообщать об обновлениях","Notify me about updates"));daily.setTextColor(Ui.TEXT);daily.setChecked(saved.getBoolean("daily",false));body.addView(daily);
        body.addView(Ui.text(this,p.t("Раз в день проверять MOTE и установленные приложения магазина. Скачивание только по нажатию.","Check MOTE and installed store apps daily. Download only on request."),14,Ui.MUTED));
        body.addView(Ui.button(this,p.t("Сохранить","Save"),()->save(true)));
        body.addView(Ui.button(this,p.t("Уведомления Android","Android notifications"),()->{
            boolean enabled=Updates.alertsEnabled(this);
            try{startActivity(new Intent(enabled?Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS:Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,Updates.CHANNEL));}catch(Exception e){Ui.error(this,e);}
        }));
        body.addView(Ui.button(this,p.t("Сбросить настройки обновлений","Reset update settings"),()->{if(Updates.working.get())return;try{Updates.clear(this);recreate();}catch(Exception e){Ui.error(this,e);}}));
        beta.setOnCheckedChangeListener((button,on)->refresh());
        if(b==null&&Updates.DOWNLOAD.equals(getIntent().getAction())&&saved.getBoolean("daily",false)
            &&saved.getString("repo","").equals(getIntent().getStringExtra("repo"))){getIntent().setAction(null);prepare(false);}
    }
    private void tokenVisibility(){
        boolean official=false;
        try{official=Updates.DEFAULT_REPO.equalsIgnoreCase(Updates.repo(repo.getText().toString().trim()));}catch(Exception ignored){}
        if(official){token.setText("");token.setHint("GitHub token");}
        token.setVisibility(official?android.view.View.GONE:android.view.View.VISIBLE);
        beta.setVisibility(official?android.view.View.VISIBLE:android.view.View.GONE);
    }
    private boolean save(boolean explicit){
        if(Updates.working.get())return false;
        try{Updates.configure(this,repo.getText().toString().trim(),token.getText().toString().trim(),daily.isChecked(),beta.isChecked());repo.setText(Updates.prefs(this).getString("repo",Updates.DEFAULT_REPO));token.setText("");if(Updates.prefs(this).contains("token"))token.setHint(p.t("Токен сохранён","Token saved"));
            if(explicit&&daily.isChecked()&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},2);
            if(explicit)Ui.toast(this,p.t("Сохранено","Saved"));return true;
        }catch(Exception e){Ui.toast(this,p.t("Проверь owner/repo, токен и расписание","Check owner/repo, token and schedule"));return false;}
    }
    private boolean visible(){return resumed&&!isFinishing()&&!isDestroyed();}
    private void release(){Updates.working.set(false);if(visible())refresh();}
    private void prepare(boolean cached){
        if(!Updates.working.compareAndSet(false,true)){Ui.toast(this,p.t("Проверка уже идёт","Check already in progress"));return;}
        Updates.status(this,cached?p.t("Проверяю APK…","Verifying APK…"):p.t("Ищу обновление…","Checking for updates…"));refresh();
        new Thread(()->{
            boolean ready=false;
            try{
                if(cached){Updates.verifyDownloaded(this);ready=true;}
                else ready=Updates.check(this);
            }catch(Exception e){Updates.status(this,p.t("Не удалось проверить APK. Нажми «Обновить MOTE» ещё раз.","APK verification failed. Tap Update MOTE again."));}
            boolean valid=ready;
            runOnUiThread(()->{if(valid)verified();else release();});
        },"mote-download").start();
    }
    private void verified(){
        Updates.status(this,p.t("Обновление скачано и проверено","Update downloaded and verified"));
        if(!visible()){release();return;}
        if(!getPackageManager().canRequestPackageInstalls()){
            release();
            Updates.status(this,p.t("Разреши установку из MOTE и вернись сюда.","Allow installs from MOTE, then return here."));
            try{startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())),INSTALL_PERMISSION);}
            catch(Exception e){Ui.error(this,e);}
            return;
        }
        if(!UpdateStop.hasWork()){shutdown();return;}
        // Do not leave the global update lock held by a dialog or a paused Activity.
        release();
        new AlertDialog.Builder(this).setTitle(p.t("Остановить сеансы и обновить MOTE?","Stop sessions and update MOTE?"))
            .setMessage(p.t("MOTE закроет Linux, OpenCode, терминалы и Co-op и прервёт загрузку компонентов Linux. Несохранённые изменения могут потеряться. Сеансы останутся закрыты, даже если отменить установку в Android.","MOTE will close Linux, OpenCode, terminals and Co-op and cancel Linux component downloads. Unsaved work may be lost. Sessions stay closed even if you cancel in Android."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(p.t("Остановить и обновить","Stop and update"),(d,i)->prepareConfirmed()).show();
    }
    private void prepareConfirmed(){
        if(!visible()||!Updates.working.compareAndSet(false,true))return;
        new Thread(()->{
            try{Updates.verifyDownloaded(this);runOnUiThread(this::shutdown);}
            catch(Exception e){Updates.status(this,p.t("Скачай обновление заново","Download the update again"));runOnUiThread(this::release);}
        },"mote-verify").start();
    }
    private void shutdown(){
        if(!visible()||!getPackageManager().canRequestPackageInstalls()){release();return;}
        Updates.status(this,p.t("Закрываю сеансы MOTE…","Closing MOTE sessions…"));refresh();
        try{UpdateStop.begin(this,stopped->{
            if(!stopped||!visible()){
                Updates.status(this,stopped?p.t("APK готов. Продолжи установку здесь.","APK ready. Resume installation here."):
                    p.t("Не все задачи завершились. APK сохранён. Повтори установку через минуту.","Some tasks are still running. APK saved. Retry in a minute."));
                finishShutdown();return;
            }
            Updates.status(this,p.t("Открываю установщик Android…","Opening Android installer…"));
            new Thread(()->{
                try{Updates.install(this);}
                catch(Exception e){Updates.status(this,p.t("Не удалось открыть установщик. Повтори попытку.","Could not open installer. Try again."));}
                finally{runOnUiThread(this::finishShutdown);}
            },"mote-install").start();
        });}catch(RuntimeException e){Updates.status(this,p.t("Не удалось закрыть сеансы. Повтори попытку.","Could not close sessions. Try again."));finishShutdown();}
    }
    private void finishShutdown(){UpdateStop.finish();release();}
    private void refresh(){
        SharedPreferences s=Updates.prefs(this);boolean busy=Updates.working.get();
        beta.setEnabled(!busy);
        state.setText(s.getString("status",""));update.setEnabled(!busy);update.setAlpha(busy?.55f:1f);
        install.setVisibility(!busy&&beta.isChecked()==s.getBoolean("beta",false)&&Updates.apk(this).isFile()?android.view.View.VISIBLE:android.view.View.GONE);
        // A daily check can finish without writing another preference after it drops the lock.
        state.removeCallbacks(refreshWhenIdle);if(busy&&resumed)state.postDelayed(refreshWhenIdle,500);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request==INSTALL_PERMISSION)permissionReturned=true;
    }
    @Override protected void onResume(){
        super.onResume();if(isFinishing())return;resumed=true;Updates.prefs(this).registerOnSharedPreferenceChangeListener(observer);refresh();
        if(permissionReturned){
            permissionReturned=false;
            if(getPackageManager().canRequestPackageInstalls())prepare(true);
            else Updates.status(this,p.t("Установка не разрешена. APK сохранён, сеансы продолжают работать.","Install permission denied. APK saved, sessions left running."));
        }
    }
    @Override protected void onPause(){resumed=false;if(state!=null)state.removeCallbacks(refreshWhenIdle);Updates.prefs(this).unregisterOnSharedPreferenceChangeListener(observer);super.onPause();}
}
