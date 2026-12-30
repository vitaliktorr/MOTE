package dev.mobileterminal;

import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import java.util.Locale;

public class MonitorActivity extends Activity {
    private ResourceMonitor.Loop loop;
    private TextView values;
    private Prefs p;
    @Override public void onCreate(Bundle b){super.onCreate(b);p=Prefs.get(this);
        LinearLayout body=Ui.scroll(this,p.t("Монитор ресурсов","Resource monitor"));
        values=Ui.text(this,p.t("Сбор показателей…","Sampling…"),13,Ui.TEXT);values.setTextIsSelectable(true);body.addView(values);
        body.addView(Ui.text(this,"\n"+p.t("Обновление каждые 2 с, только на открытом экране. CPU приложения: 100% = одно ядро; дочерние shell/Linux-процессы НЕ включены. PSS — только процесс интерфейса, не вся среда. Первый замер CPU требует второго отсчёта.","Updates every 2 s, only while visible. App CPU: 100% = one core; child shell/Linux processes are NOT included. PSS covers only the UI process, not the entire environment. CPU needs a second sample."),11,Ui.MUTED));
        body.addView(Ui.text(this,"\n"+p.t("Доступная RAM включает освобождаемый кеш; остальное — не обязательно безвозвратно занятая память. Порог — сигнал low-memory Android, не безопасный бюджет проекта. Swap не равен размеру zRAM. Температура батареи — не CPU. Тепловой статус сообщает Android, это не частота процессора.","Available RAM includes reclaimable cache; the remainder is not necessarily unreclaimable. Threshold is Android's low-memory signal, not a safe project budget. Swap is not zRAM size. Battery temperature is not CPU temperature. Thermal status is reported by Android, not a CPU clock measurement."),11,Ui.MUTED));
        body.addView(Ui.text(this,"\n"+p.t("— = нет данных / доступ ограничен Android. Общая CPU, PSI и swap могут быть закрыты. Список чужих процессов, температура CPU/GPU и расход всех приложений без дополнительных прав недоступны. Здесь нет «ускорителя», имитации нагрузки или убийства приложений.","— = unavailable / restricted by Android. System CPU, PSI and swap may be blocked. Other apps' processes, CPU/GPU temperatures and full per-app usage are unavailable without additional access. No booster, synthetic load or app killing."),11,Ui.MUTED));
        loop=new ResourceMonitor.Loop(this,2000,this::show);
    }
    private void show(ResourceMonitor.Sample s){String na=p.t("— нет данных","— unavailable");String[] thermal={"none","light","moderate","severe","critical","emergency","shutdown"};
        values.setText(p.t("ПАМЯТЬ / УСТРОЙСТВО","MEMORY / DEVICE")+"\n"+p.t("Доступно: ","Available: ")+ResourceMonitor.bytes(s.available)+" / "+ResourceMonitor.bytes(s.total)
            +"\nAndroid low-memory: "+(s.total<0?na:s.lowMemory?"YES":"no")+"\n"+p.t("Порог: ","Threshold: ")+ResourceMonitor.bytes(s.threshold)
            +"\n\n"+p.t("НАШ ПРОЦЕСС ИНТЕРФЕЙСА","OUR UI PROCESS")+"\nPSS: "+ResourceMonitor.bytes(s.pss)+"\nCPU: "+ResourceMonitor.percent(s.appCpu)
            +"\n\nCPU / "+s.cores+p.t(" доступных ядер"," available cores")+"\n"+p.t("Общая загрузка: ","System load: ")+ResourceMonitor.percent(s.systemCpu)
            +"\n\n"+p.t("ХРАНИЛИЩЕ / раздел приложения","STORAGE / app filesystem")+"\n"+p.t("Доступно: ","Available: ")+ResourceMonitor.bytes(s.storageFree)+" / "+ResourceMonitor.bytes(s.storageTotal)
            +"\n\n"+p.t("БАТАРЕЯ / НАГРЕВ","BATTERY / THERMAL")+"\n"+(s.battery<0?na:s.battery+"%")+" · "+(Double.isNaN(s.batteryTemperature)?na:String.format(Locale.ROOT,"%.1f °C",s.batteryTemperature))
            +"\nThermal: "+(s.thermal>=0&&s.thermal<thermal.length?thermal[s.thermal]:na)
            +"\n\nSWAP / /proc/meminfo\n"+(s.swap.isEmpty()?na:s.swap.trim())+"\n\nPSI memory / /proc\n"+(s.pressure.isEmpty()?na:s.pressure));
    }
    @Override protected void onResume(){super.onResume();loop.start();}
    @Override protected void onPause(){loop.stop();super.onPause();}
}
