package dev.mobileterminal;

import android.content.*;
import android.content.pm.PackageInstaller;

public final class InstallResult extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent intent){
        int status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);Prefs p=Prefs.get(c);
        String target=intent.getStringExtra("storeTarget");
        if(target!=null){
            if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
                Intent next=intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if(next!=null)try{c.startActivity(next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));return;}catch(Exception ignored){}
            }
            if(status==PackageInstaller.STATUS_SUCCESS)AppCatalog.cancel(c,target);
            Ui.toast(c,status==PackageInstaller.STATUS_SUCCESS?p.t("Приложение установлено","App installed"):p.t("Установка приложения отменена или не удалась","App install cancelled or failed"));return;
        }
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){
            Intent next=intent.getParcelableExtra(Intent.EXTRA_INTENT);if(next==null)return;
            next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);Updates.status(c,p.t("Ожидается подтверждение Android","Android confirmation required"));
            if(!intent.getBooleanExtra("background",true))try{c.startActivity(next);return;}catch(Exception ignored){}
            Updates.notifyReady(c,next);
        }else if(status==PackageInstaller.STATUS_SUCCESS){Updates.apk(c).delete();Updates.status(c,p.t("Обновлено","Updated"));}
        else Updates.status(c,p.t("Установка не завершена: ","Install incomplete: ")+status);
    }
}
