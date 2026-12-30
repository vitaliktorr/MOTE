package dev.mobileterminal;

import android.app.ActivityManager;
import android.content.*;
import android.os.*;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.*;

/** Read-only diagnostics. No process enumeration, shell commands, wake locks or service. */
public final class ResourceMonitor {
    public static final class Sample {
        public long available=-1,total=-1,threshold=-1,pss=-1,storageFree=-1,storageTotal=-1;
        public double appCpu=-1,systemCpu=-1,batteryTemperature=Double.NaN;
        public int battery=-1,thermal=-1,cores=Runtime.getRuntime().availableProcessors();
        public boolean lowMemory;
        public String swap="",pressure="";
    }
    private long lastTime,lastCpu,lastBusy=-1,lastTotal;
    public Sample sample(Context context){
        Sample s=new Sample();
        try{ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();((ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);s.available=m.availMem;s.total=m.totalMem;s.threshold=m.threshold;s.lowMemory=m.lowMemory;}catch(RuntimeException ignored){}
        try{Debug.MemoryInfo m=new Debug.MemoryInfo();Debug.getMemoryInfo(m);s.pss=m.getTotalPss()*1024L;}catch(RuntimeException ignored){}
        long now=SystemClock.elapsedRealtime(),cpu=android.os.Process.getElapsedCpuTime();
        if(lastTime>0&&now>lastTime)s.appCpu=100d*(cpu-lastCpu)/(now-lastTime);lastTime=now;lastCpu=cpu;
        try{String[] fields=read("/proc/stat").split("\n")[0].trim().split("\\s+");long total=0,idle=0;
            if(!fields[0].equals("cpu")||fields.length<5)throw new IOException();
            // guest fields are already included in user/nice; do not count twice.
            for(int i=1;i<Math.min(fields.length,9);i++){long n=Long.parseLong(fields[i]);total+=n;if(i==4||i==5)idle+=n;}
            long busy=total-idle;if(lastBusy>=0&&total>lastTotal&&busy>=lastBusy)s.systemCpu=100d*(busy-lastBusy)/(total-lastTotal);lastTotal=total;lastBusy=busy;
        }catch(Exception ignored){lastBusy=-1;}
        try{StatFs fs=new StatFs(context.getFilesDir().getAbsolutePath());s.storageFree=fs.getAvailableBytes();s.storageTotal=fs.getTotalBytes();}catch(RuntimeException ignored){}
        try{Intent b=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(b!=null){int level=b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),scale=b.getIntExtra(BatteryManager.EXTRA_SCALE,-1);if(level>=0&&scale>0)s.battery=(int)(100L*level/scale);if(b.hasExtra(BatteryManager.EXTRA_TEMPERATURE))s.batteryTemperature=b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0)/10d;}}catch(RuntimeException ignored){}
        if(Build.VERSION.SDK_INT>=29)try{s.thermal=((PowerManager)context.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus();}catch(RuntimeException ignored){}
        try{for(String line:read("/proc/meminfo").split("\n"))if(line.startsWith("SwapTotal:")||line.startsWith("SwapFree:"))s.swap+=line.trim()+"\n";}catch(IOException ignored){}
        try{s.pressure=read("/proc/pressure/memory").trim();}catch(IOException ignored){}
        return s;
    }
    private static String read(String path)throws IOException{
        try(Reader in=new FileReader(path)){char[] b=new char[16384];int n=in.read(b);return n<0?"":new String(b,0,n);}
    }
    public static String bytes(long value){return value<0?"—":String.format(Locale.ROOT,"%.1f MiB",value/1048576d);}
    public static String percent(double value){return value<0?"—":String.format(Locale.ROOT,"%.1f%%",value);}

    /** One in-flight sample, next scheduled after delivery; stale callbacks cannot restart it. */
    static final class Loop {
        interface Listener{void update(Sample sample);}
        private final Handler main=new Handler(Looper.getMainLooper());
        private final Context context;private final long delay;private final Listener listener;
        private ScheduledExecutorService executor;private int generation;
        Loop(Context c,long ms,Listener l){context=c.getApplicationContext();delay=ms;listener=l;}
        void start(){stop();final int token=generation;final ResourceMonitor sampler=new ResourceMonitor();executor=Executors.newSingleThreadScheduledExecutor();final ScheduledExecutorService current=executor;
            current.scheduleWithFixedDelay(()->{Sample s=sampler.sample(context);main.post(()->{if(token==generation)listener.update(s);});},0,delay,TimeUnit.MILLISECONDS);
        }
        void stop(){generation++;if(executor!=null){executor.shutdownNow();executor=null;}main.removeCallbacksAndMessages(null);}
    }
}
