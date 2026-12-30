package dev.mobileterminal;

import android.app.*;
import android.os.*;
import android.widget.*;
import java.io.IOException;

/** Explicit verified rootfs preparation and user-started Linux PTY lifecycle. */
public class RuntimeActivity extends Activity {
    private Prefs p;private TextView status;private Button prepare,cancel,startLinux,stopLinux;private RootfsCatalog.Image image;
    private final TerminalSessions sessions=TerminalSessions.INSTANCE;
    private Button installOpenCode;
    private TextView openCodeInfo;
    private boolean personal;
    private final Runnable refresh=this::refresh;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);p=Prefs.get(this);LinearLayout body=Ui.scroll(this,p.t("Встроенный Linux","Embedded Linux"));
        body.addView(Ui.text(this,"Debian "+RootfsCatalog.VERSION,24,p.accent()));
        body.addView(Ui.text(this,p.t("Debian запускается отдельно после подготовки. Проверено на эмуляторе x86_64. Honor пока не проверен.","Start Debian separately after preparation. Tested on x86_64 emulator. Honor remains untested.")+"\n"+(ProotRuntime.available(this)?p.t("PRoot и loader встроены в APK.","PRoot and loader are packaged in the APK."):p.t("PRoot и loader недоступны для этого ABI.","PRoot and loader are unavailable for this ABI.")),16,Ui.TEXT));
        try{image=RootfsCatalog.forAbi(Build.SUPPORTED_ABIS.length==0?"":Build.SUPPORTED_ABIS[0]);}catch(IOException ignored){}
        try{personal=OpenCodeProfile.available(getAssets());}catch(IOException ignored){}
        status=Ui.text(this,"",14,p.accent());body.addView(status);
        if(image!=null)body.addView(Ui.text(this,image.filename+"\nSHA-256:\n"+image.sha256,11,Ui.MUTED));
        prepare=Ui.button(this,p.t("Подготовить rootfs…","Prepare rootfs…"),this::confirm);body.addView(prepare);
        cancel=Ui.button(this,p.t("Отменить подготовку","Cancel preparation"),RuntimePreparation::cancel);body.addView(cancel);
        startLinux=Ui.button(this,p.t("Запустить Linux PTY…","Start Linux PTY…"),this::launchLinux);body.addView(startLinux);
        stopLinux=Ui.button(this,p.t("Остановить Linux…","Stop Linux…"),()->new AlertDialog.Builder(this)
            .setTitle(p.t("Остановить Linux?","Stop Linux?"))
            .setMessage(p.t("Сохрани файлы: программы гостя будут завершены через PRoot/SIGQUIT. Несохранённые данные могут потеряться. Уборка всех потомков на Honor ещё не проверена.","Save files: guest programs will be terminated through PRoot/SIGQUIT. Unsaved data may be lost. Cleanup of all descendants on Honor is not verified."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Остановить","Stop"),(d,w)->sessions.stopLinux()).show());body.addView(stopLinux);
        installOpenCode=Ui.button(this,p.t("Установить OpenCode ","Install OpenCode ")+OpenCodeStore.VERSION+"…",this::confirmOpenCode);
        body.addView(installOpenCode);openCodeInfo=Ui.text(this,"",14,Ui.TEXT);body.addView(openCodeInfo);
        body.addView(Ui.button(this,p.t("Модули и пресеты Debian","Debian modules and presets"),()->Ui.open(this,ModulesActivity.class)));
        body.addView(Ui.button(this,p.t("Очистка и удаление…","Cleanup and removal…"),this::maintenance));
        if(personal)body.addView(Ui.text(this,p.t("Личная сборка · Xingchi · GPT-6.3 Astra\nAPK содержит ключ API. Не передавай его другим. При запуске Linux с установленным OpenCode профиль записывается в /etc/opencode. Программы гостя могут прочитать ключ.","Personal build · Xingchi · GPT-6.3 Astra\nAPK contains an API key. Do not share. Starting Linux with OpenCode installed writes the profile to /etc/opencode. Guest programs can read the key."),14,p.accent()));
        body.addView(Ui.text(this,p.t("Загрузка только по нажатию: Debian bookworm-slim из закреплённого commit debuerreotype/docker-debian-artifacts (основа Docker Official Images), HTTPS с raw.githubusercontent.com. Затем SHA-256 и распаковка в files/runtime. Docker не требуется. Нужно не менее 640 МиБ свободного места. Проекты, настройки и старый Ubuntu rootfs не затрагиваются. При подготовке программы архива не запускаются.\n\nЭто операция внутри приложения, не фоновая служба: Android может прервать её при закрытии приложения. Частично распакованная система не публикуется; после убийства процесса временные файлы могут остаться.","Download only on request: Debian bookworm-slim from a pinned debuerreotype/docker-debian-artifacts commit (Docker Official Images source), over HTTPS from raw.githubusercontent.com. Then SHA-256 verification and extraction into files/runtime. Docker is not required. At least 640 MiB free space is required. Projects, settings and old Ubuntu rootfs are untouched. Preparation executes no archive programs.\n\nThis is an in-app operation, not a background service: Android may interrupt it when the app closes. A partially extracted system is not published; temporary files may remain after process termination."),13,Ui.TEXT));
        body.addView(Ui.text(this,"\nANDROID "+Build.VERSION.RELEASE+" / API "+Build.VERSION.SDK_INT+"\n"+Build.MANUFACTURER+" "+Build.MODEL+"\nABI: "+android.text.TextUtils.join(", ",Build.SUPPORTED_ABIS)+"\n",13,Ui.MUTED));
        body.addView(Ui.button(this,p.t("Открыть Android PTY-терминал","Open Android PTY terminal"),()->Ui.open(this,TerminalActivity.class)));
        body.addView(Ui.text(this,p.t("PRoot не даёт root Android и не является защитной песочницей. Подготовленный rootfs сам по себе ещё не означает работоспособность Linux. Совместимость Honor 30i пока не проверена.","PRoot does not grant Android root and is not a security sandbox. A prepared rootfs alone does not prove Linux works. Honor 30i compatibility is not yet verified."),13,Ui.MUTED));
    }
    private void maintenance(){
        if(image==null||sessions.linuxActive()||RuntimePreparation.busy){Ui.toast(this,p.t("Сначала останови Linux и дождись окончания операций","Stop Linux and wait for pending operations"));return;}
        String[] items={p.t("Очистить архив Debian и временные папки","Clear Debian download and staging files"),p.t("Удалить только OpenCode 2.7.0","Remove only OpenCode 2.7.0"),p.t("Удалить весь Debian","Remove Debian entirely")};
        new AlertDialog.Builder(this).setItems(items,(d,i)->new AlertDialog.Builder(this).setTitle(items[i]).setMessage((i==2?p.t("Будут потеряны программы, ключи, история и ВСЕ файлы внутри Debian. Затем можно подготовить Debian заново. ","ALL guest files, programs, history and keys inside Debian will be lost. You can prepare Debian again. "):i==1?p.t("Конфигурация и ключ внутри Debian сохранятся. ","Guest configuration and key will remain. "):"")+p.t("Проекты в /projects и настройки MOTE сохранятся.","Files in /projects and MOTE settings will remain.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Подтвердить","Confirm"),(a,b)->RuntimePreparation.maintenance(getFilesDir(),image,i)).show()).show();
    }
    private void confirmOpenCode(){
        if(image==null||RuntimePreparation.busy||sessions.linuxActive())return;
        new AlertDialog.Builder(this).setTitle(p.t("Установить OpenCode?","Install OpenCode?"))
            .setMessage(p.t("Скачать пакет @opencode/cli-linux с registry.npmjs.org (до 125 МиБ), проверить SHA-256 архива и программы и сохранить /usr/local/bin/opencode в Debian? Нужно 512 МиБ свободно. Скрипты установки и сама программа не запускаются. Существующий файл не заменяется. ARM64 пока не проверен на устройстве.","Download the @opencode/cli-linux package from registry.npmjs.org (up to 125 MiB), verify archive and binary SHA-256 and save /usr/local/bin/opencode in Debian? Requires 512 MiB free. No scripts or programs will run. Existing files will not be replaced. ARM64 execution is untested."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Скачать и проверить","Download and verify"),(d,w)->RuntimePreparation.installOpenCode(getFilesDir(),image)).show();
    }
    private void launchLinux(){
        if(sessions.linuxActive()){openLinux();return;}
        new AlertDialog.Builder(this).setTitle(p.t("Запустить Debian в PTY?","Start Debian in PTY?"))
            .setMessage(p.t("Будут исполнены /usr/bin/env и /bin/sh из проверенного rootfs. /projects связан с файлами проектов. PRoot НЕ песочница: код гостя имеет права приложения. DNS копируется из текущей сети Android; это не реализация Android Private DNS/VPN-политик. Нет автоматического фонового сервиса. Совместимость ARM64/Honor ещё не проверена.","This executes /usr/bin/env and /bin/sh from verified rootfs. /projects binds project files. PRoot is NOT a sandbox: guest code has app permissions. DNS is copied from the current Android network; this does not implement Android Private DNS/VPN policies. No automatic background service. ARM64/Honor compatibility is not verified."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(p.t("Запустить","Start"),(d,w)->openLinux()).show();
    }
    private void openLinux(){
        try{sessions.createLinux(this);Ui.open(this,TerminalActivity.class);}
        catch(Exception|LinkageError e){Ui.error(this,new IOException("Linux PTY: "+e.getMessage(),e));}
        refresh();
    }
    private void confirm(){
        if(image==null||RuntimePreparation.busy)return;
        new AlertDialog.Builder(this).setTitle(p.t("Подготовка, не запуск Linux","Preparation, not Linux launch"))
            .setMessage(p.t("Скачать Debian bookworm-slim с raw.githubusercontent.com (debuerreotype/docker-debian-artifacts), проверить закреплённый SHA-256 и распаковать в приватную папку приложения? Архив ограничен 128 МиБ, rootfs — 384 МиБ. Это не запускает Linux и не устанавливает OpenCode.","Download Debian bookworm-slim from raw.githubusercontent.com (debuerreotype/docker-debian-artifacts), verify pinned SHA-256 and extract into private app storage? Archive limit: 128 MiB; extracted file limit: 384 MiB. This does not launch Linux or install OpenCode."))
            .setNegativeButton(p.t("Отмена","Cancel"),null).setPositiveButton(p.t("Скачать и проверить","Download and verify"),(d,w)->RuntimePreparation.start(getFilesDir(),image)).show();
    }
    private void refresh(){
        if(status==null)return;
        boolean ready=false;String error="";
        try{ready=image!=null&&RootfsStore.prepared(getFilesDir(),image);}catch(IOException e){error=e.toString();}
        String text=image==null?p.t("Этот ABI пока не поддержан","This ABI is not supported yet"):ready?p.t("ROOTFS ПОДГОТОВЛЕН","ROOTFS PREPARED"):p.t("ROOTFS НЕ ПОДГОТОВЛЕН","ROOTFS NOT PREPARED");
        text+="\nLinux PTY: "+sessions.linuxState();
        if(sessions.linuxState()==LinuxSession.State.EXITED)text+=" / EXIT "+sessions.linuxExitStatus();
        if(sessions.linuxFailure()!=null)text+="\n"+sessions.linuxFailure();
        if(!sessions.linuxNetworkWarning.isEmpty())text+="\n"+sessions.linuxNetworkWarning;
        if(RuntimePreparation.busy||RuntimePreparation.phase.equals("error")){
            String phase=RuntimePreparation.phase;
            if(phase.equals("download"))phase=p.t("загрузка / проверка архива","download / archive verification");
            else if(phase.equals("extract"))phase=p.t("проверка / распаковка","verification / extraction");
            else if(phase.equals("cancelling"))phase=p.t("отмена (ожидание сети до 20 с)","cancelling (network wait up to 20 s)");
            else if(phase.equals("error"))phase=p.t("ошибка","error");
            text+="\n"+p.t("Операция: ","Operation: ")+phase+" "+RuntimePreparation.detail;
        }
        if(!error.isEmpty())text+="\n"+error;
        status.setText(text);prepare.setEnabled(image!=null&&!RuntimePreparation.busy&&!ready);cancel.setEnabled(RuntimePreparation.busy&&!RuntimePreparation.phase.equals("maintenance"));
        startLinux.setText(sessions.linuxActive()?p.t("Открыть Linux PTY","Open Linux PTY"):p.t("Запустить Linux PTY…","Start Linux PTY…"));
        startLinux.setEnabled(ready&&!RuntimePreparation.busy&&ProotRuntime.available(this));
        stopLinux.setEnabled(sessions.linuxActive()&&sessions.linuxState()!=LinuxSession.State.STOPPING);
        boolean canInstall=false;
        String info=p.t("Сначала подготовь Debian.","Prepare Debian first.");
        if(ready)try{
            if(OpenCodeStore.executable(getFilesDir(),image)){
                info=p.t("Найден /usr/local/bin/opencode. В Linux перейди в доверенный проект и введи:","Found /usr/local/bin/opencode. In Linux, enter a trusted project and type:")
                    +"\nopencode --standalone\n"+p.t("Версия: opencode --version. Возможен доступ к сети и файлам приложения, загрузка настроек и плагинов проекта.","Check with opencode --version. OpenCode can access the network and app files and load project settings and plugins.")
                    +(personal?"\nXingchi · GPT-6.3 Astra · /models":p.t(" Провайдера подключай отдельно."," Connect providers separately."));
            }else if(OpenCodeStore.occupied(getFilesDir(),image))info=p.t("Путь opencode занят. Файл не заменён.","The opencode path is occupied. No file replaced.");
            else{
                canInstall=!sessions.linuxActive();
                info=canInstall?p.t("По желанию: до 125 МиБ загрузки, до 263 МиБ на диске. Запуск вручную из Linux.","Optional: up to 125 MiB download, up to 263 MiB on disk. Start manually from Linux."):p.t("Для установки OpenCode останови Linux.","Stop Linux to install OpenCode.");
            }
        }catch(IOException e){info=e.getMessage();}
        openCodeInfo.setText(info);installOpenCode.setEnabled(canInstall&&!RuntimePreparation.busy);
    }
    @Override protected void onStart(){super.onStart();sessions.runtimeListener=refresh;RuntimePreparation.listen(refresh);}
    @Override protected void onStop(){if(sessions.runtimeListener==refresh)sessions.runtimeListener=null;RuntimePreparation.unlisten(refresh);super.onStop();}
}
