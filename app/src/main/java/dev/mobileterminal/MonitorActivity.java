package dev.mobileterminal;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.util.Locale;

public class MonitorActivity extends Activity {
    private ResourceMonitor.Loop loop;
    private TextView ram,storage,process,device,details;
    private HomeMeter memory,battery;
    private Prefs p;

    @Override public void onCreate(Bundle b){
        super.onCreate(b);p=Prefs.get(this);
        LinearLayout body=Ui.scroll(this,p.t("Монитор ресурсов","Resource monitor"));
        LinearLayout summary=new LinearLayout(this);summary.setBackground(Ui.fill(this,Ui.tint(Ui.BG,p.accent(),.08f),26));
        summary.setGravity(android.view.Gravity.CENTER_VERTICAL);
        memory=new HomeMeter(this,p.t("ОЗУ свободно","RAM free"),R.drawable.ic_memory,p.accent());
        battery=new HomeMeter(this,p.t("Заряд","Battery"),R.drawable.ic_battery_saver,Ui.tint(Ui.TEXT,0xff30c88b,.48f));
        summary.addView(memory,new LinearLayout.LayoutParams(0,-2,1));summary.addView(battery,new LinearLayout.LayoutParams(0,-2,1));
        body.addView(summary,-1,Ui.dp(this,84));
        ram=section(body,p.t("Оперативная память","Memory"));
        storage=section(body,p.t("Хранилище","Storage"));
        process=section(body,p.t("Интерфейс MOTE","MOTE interface"));
        device=section(body,p.t("Устройство","Device"));
        Button more=Ui.button(this,p.t("Диагностика","Diagnostics"),()->details.setVisibility(details.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        body.addView(more);details=Ui.text(this,"",14,Ui.MUTED);details.setTextIsSelectable(true);details.setVisibility(View.GONE);body.addView(details);
        loop=new ResourceMonitor.Loop(this,2000,this::show);
    }
    private TextView section(LinearLayout body,String label){
        LinearLayout card=Ui.panel(this);card.setBackground(Ui.fill(this,Ui.tint(Ui.PANEL,Ui.TEXT,.04f),20));
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,-2);size.topMargin=Ui.dp(this,10);body.addView(card,size);
        card.addView(Ui.text(this,label,14,Ui.MUTED));TextView line=Ui.text(this,"—",16,Ui.TEXT);
        line.setPadding(0,Ui.dp(this,4),0,0);line.setTextIsSelectable(true);card.addView(line);return line;
    }
    private void show(ResourceMonitor.Sample s){
        String[] states={"none","light","moderate","severe","critical","emergency","shutdown"};
        memory.show(s.available<0?"—":String.format(Locale.ROOT,p.t("%.1f ГБ","%.1f GB"),s.available/1073741824d),s.total>0?s.available/(float)s.total:0);
        battery.show(s.battery<0?"—":s.battery+"%",s.battery/100f);
        String free=p.t("Свободно: ","Free: ");
        ram.setText(free+ResourceMonitor.bytes(s.available)+" / "+ResourceMonitor.bytes(s.total));
        storage.setText(free+ResourceMonitor.bytes(s.storageFree)+" / "+ResourceMonitor.bytes(s.storageTotal));
        process.setText("PSS: "+ResourceMonitor.bytes(s.pss)+"    CPU: "+ResourceMonitor.percent(s.appCpu));
        device.setText("CPU: "+ResourceMonitor.percent(s.systemCpu)+"  ·  "+p.t("Ядра: ","Cores: ")+s.cores+"\n"+p.t("Батарея: ","Battery: ")+(Double.isNaN(s.batteryTemperature)?"—":String.format(Locale.ROOT,"%.1f °C",s.batteryTemperature)));
        details.setText("Android low-memory: "+(s.total<0?"—":s.lowMemory?"yes":"no")+"\n"+p.t("Порог: ","Threshold: ")+ResourceMonitor.bytes(s.threshold)
            +"\nThermal: "+(s.thermal>=0&&s.thermal<states.length?states[s.thermal]:"—")+"\n\nSwap\n"+(s.swap.isEmpty()?"—":s.swap.trim())
            +"\n\nPSI memory\n"+(s.pressure.isEmpty()?"—":s.pressure)+"\n\n"+p.t("PSS и CPU интерфейса не включают Linux. 100% CPU приложения — одно ядро. Прочерк означает, что данных пока нет или Android ограничил доступ.","Interface PSS and CPU exclude Linux. 100% app CPU equals one core. A dash means pending or unavailable data."));
    }
    @Override protected void onResume(){super.onResume();loop.start();}
    @Override protected void onPause(){loop.stop();super.onPause();}
}
