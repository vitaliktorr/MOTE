package dev.mobileterminal.tests;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.view.*;
import android.widget.TextView;
import dev.mobileterminal.*;
import java.lang.reflect.Field;

public class MonitorInstrumentation extends Instrumentation {
    private int checks;
    @Override public void onCreate(Bundle b){super.onCreate(b);start();}
    private void check(boolean ok,String name){if(!ok)throw new AssertionError(name);checks++;}
    private Object field(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private String text(View v){String result=v instanceof TextView?((TextView)v).getText().toString():"";if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)result+="\n"+text(((ViewGroup)v).getChildAt(i));return result;}
    @Override public void onStart(){Bundle result=new Bundle();Activity activity=null;
        try{
            ResourceMonitor monitor=new ResourceMonitor();ResourceMonitor.Sample first=monitor.sample(getTargetContext());
            check(first.total>0,"Real total RAM");check(first.available>=0&&first.available<=first.total,"Available RAM bounds");
            check(first.threshold>=0,"Android threshold");check(first.pss>0,"Process PSS");
            check(first.storageTotal>0&&first.storageFree>=0&&first.storageFree<=first.storageTotal,"Filesystem capacity");
            check(first.appCpu<0&&first.systemCpu<0,"CPU first sample unavailable");
            SystemClock.sleep(120);ResourceMonitor.Sample second=monitor.sample(getTargetContext());
            check(second.appCpu>=0,"Measured process CPU delta");check(second.systemCpu<0||(second.systemCpu>=0&&second.systemCpu<=100),"System CPU optional or bounded");
            check(ResourceMonitor.bytes(-1).equals("—"),"Missing bytes honest");check(ResourceMonitor.percent(-1).equals("—"),"Missing CPU honest");
            check(Double.isNaN(new ResourceMonitor.Sample().batteryTemperature),"Missing temperature honest");
            Intent intent=new Intent(getTargetContext(),MonitorActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity=startActivitySync(intent);waitForIdleSync();SystemClock.sleep(2400);waitForIdleSync();
            final Activity page=activity;final String[] visible={""};runOnMainSync(()->visible[0]=text(page.getWindow().getDecorView()));
            check(visible[0].contains("PSS:")&&visible[0].contains("PSI memory"),"Actual diagnostics rendered");
            check(visible[0].contains("MiB"),"Actual sample delivered");
            final Object loop=field(activity,"loop");check(field(loop,"executor")!=null,"Visible loop started");
            runOnMainSync(()->callActivityOnPause(page));check(field(loop,"executor")==null,"Pause releases sampler executor");
            runOnMainSync(()->callActivityOnResume(page));check(field(loop,"executor")!=null,"Resume restarts sampler");
            runOnMainSync(()->callActivityOnPause(page));check(field(loop,"executor")==null,"Repeated pause releases executor");
            result.putString("stream","PASS: "+checks+" real Android resource monitor checks\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable e){result.putString("stream","FAIL: "+android.util.Log.getStackTraceString(e));finish(Activity.RESULT_CANCELED,result);}
        finally{if(activity!=null){final Activity a=activity;runOnMainSync(a::finish);}}
    }
}
