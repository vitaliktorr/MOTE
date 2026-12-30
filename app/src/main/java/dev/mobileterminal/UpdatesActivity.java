package dev.mobileterminal;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;

public final class UpdatesActivity extends Activity {
    private Prefs p;private EditText repo,token;private Switch daily;private TextView state;private Button install;
    private final SharedPreferences.OnSharedPreferenceChangeListener observer=(s,k)->refresh();
    @Override public void onCreate(Bundle b){
        super.onCreate(b);p=Prefs.get(this);getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        if(!Activation.ready(this)){startActivity(new Intent(this,HomeActivity.class));finish();return;}
        LinearLayout body=Ui.scroll(this,p.t("Обновления MOTE","MOTE updates"));SharedPreferences saved=Updates.prefs(this);
        body.addView(Ui.text(this,"GitHub Releases",20,p.accent()));
        try{if(OpenCodeProfile.available(getAssets()))body.addView(Ui.text(this,p.t("Релизы GitHub не содержат личный ключ. Сначала запусти Debian с установленным OpenCode, чтобы профиль сохранился в Linux. После обновления и сброса Debian понадобится личный APK или повторная настройка.","GitHub releases omit the personal key. Run Debian with OpenCode installed first to keep your profile in Linux. Resetting Debian after updating will require manual setup or a personal build."),13,p.accent()));}catch(Exception ignored){}
        repo=Ui.edit(this,"owner/repo");repo.setSingleLine();repo.setText(saved.getString("repo",Updates.DEFAULT_REPO));body.addView(repo);
        token=Ui.edit(this,saved.contains("token")?p.t("Токен сохранён · замена","Token saved · replace"):"GitHub token");token.setSingleLine();token.setSaveEnabled(false);token.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);token.setInputType(129);body.addView(token);
        repo.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable s){tokenVisibility();}
        });tokenVisibility();
        daily=new Switch(this);daily.setTypeface(Ui.regular(this));daily.setText(p.t("Сообщать об обновлениях","Notify me about updates"));daily.setTextColor(Ui.TEXT);daily.setChecked(saved.getBoolean("daily",false));body.addView(daily);
        body.addView(Ui.text(this,p.t("Раз в день проверять MOTE и установленные приложения магазина. Скачивание только по нажатию.","Check MOTE and installed store apps daily. Download only on request."),14,Ui.MUTED));
        body.addView(Ui.button(this,p.t("Сохранить","Save"),()->save()));
        body.addView(Ui.button(this,p.t("Уведомления Android","Android notifications"),()->{
            boolean enabled=Updates.alertsEnabled(this);
            try{startActivity(new Intent(enabled?Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS:Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,Updates.CHANNEL));}catch(Exception e){Ui.error(this,e);}
        }));
        body.addView(Ui.button(this,p.t("Проверить и скачать","Check and download"),()->{if(save())run(false);}));
        state=Ui.text(this,"",14,p.accent());body.addView(state);
        body.addView(Ui.button(this,p.t("Разрешение на установку…","Allow installs…"),()->{try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}catch(Exception e){Ui.error(this,e);}}));
        install=Ui.button(this,p.t("Установить обновление…","Install update…"),()->new AlertDialog.Builder(this).setMessage(p.t("MOTE перезапустится. Продолжить?","MOTE will restart. Continue?")).setPositiveButton("OK",(d,i)->run(true)).setNegativeButton(android.R.string.cancel,null).show());body.addView(install);
        body.addView(Ui.button(this,p.t("Сбросить настройки обновлений","Reset update settings"),()->{if(Updates.working.get())return;try{Updates.clear(this);recreate();}catch(Exception e){Ui.error(this,e);}}));
        if(b==null&&Updates.DOWNLOAD.equals(getIntent().getAction())&&saved.getBoolean("daily",false)
            &&saved.getString("repo","").equals(getIntent().getStringExtra("repo"))){getIntent().setAction(null);run(false);}
    }
    private void tokenVisibility(){
        boolean official=false;
        try{official=Updates.DEFAULT_REPO.equalsIgnoreCase(Updates.repo(repo.getText().toString().trim()));}catch(Exception ignored){}
        if(official){token.setText("");token.setHint("GitHub token");}
        token.setVisibility(official?android.view.View.GONE:android.view.View.VISIBLE);
    }
    private boolean save(){
        if(Updates.working.get())return false;
        try{Updates.configure(this,repo.getText().toString().trim(),token.getText().toString().trim(),daily.isChecked());repo.setText(Updates.prefs(this).getString("repo",Updates.DEFAULT_REPO));token.setText("");if(Updates.prefs(this).contains("token"))token.setHint(p.t("Токен сохранён","Token saved"));
            if(daily.isChecked()&&Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=0)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},2);
            Ui.toast(this,p.t("Сохранено","Saved"));return true;
        }catch(Exception e){Ui.toast(this,p.t("Проверь owner/repo, токен и расписание","Check owner/repo, token and schedule"));return false;}
    }
    private void run(boolean installing){
        if(installing&&(!getPackageManager().canRequestPackageInstalls()||TerminalSessions.INSTANCE.linuxActive()||RuntimePreparation.busy||LinkActivity.active)){Ui.toast(this,p.t("Разреши установку, останови Linux и Co-op","Allow installs and stop Linux and Co-op"));return;}
        if(!Updates.working.compareAndSet(false,true))return;refresh();
        new Thread(()->{try{if(installing)Updates.install(this);else Updates.check(this);}catch(Exception e){Updates.status(this,p.t("Установка отклонена","Install refused"));}finally{Updates.working.set(false);runOnUiThread(this::refresh);}},"mote-update").start();
    }
    private void refresh(){SharedPreferences s=Updates.prefs(this);long last=s.getLong("checked",0);state.setText(Updates.working.get()?"…":(last==0?"":java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(last))+"\n")+s.getString("status",""));install.setEnabled(!Updates.working.get()&&Updates.apk(this).isFile());}
    @Override protected void onResume(){super.onResume();if(isFinishing())return;Updates.prefs(this).registerOnSharedPreferenceChangeListener(observer);refresh();}
    @Override protected void onPause(){Updates.prefs(this).unregisterOnSharedPreferenceChangeListener(observer);super.onPause();}
}
