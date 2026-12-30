package dev.mobileterminal;

import android.app.Activity;
import android.content.*;
import android.view.*;
import android.widget.*;
import java.io.DataInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.Executor;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Offline, one-time start screen. No network calls and no keyboard for PIN entry. */
final class Activation {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("activation",Context.MODE_PRIVATE);}
    private static boolean publicBuild(Context c){
        try(java.io.InputStream in=c.getAssets().open("public-start")){return in.read()=='M';}
        catch(java.io.IOException missing){return false;}
    }
    static boolean ready(Context c){
        SharedPreferences state=prefs(c);
        return state.getBoolean("active",false)||(state.getBoolean("welcome",false)&&publicBuild(c));
    }
    private static synchronized int check(Context c,char[] pin)throws Exception{
        SharedPreferences state=prefs(c);
        if(ready(c))return 0;
        long remaining=state.getLong("until",0)-System.currentTimeMillis();
        if(remaining>0&&remaining<=30000)return 2;
        byte[] salt=new byte[16],expected=new byte[32];
        try(DataInputStream in=new DataInputStream(c.getAssets().open("activation.bin"))){
            in.readFully(salt);in.readFully(expected);if(in.read()!=-1)throw new java.io.IOException();
        }
        PBEKeySpec spec=new PBEKeySpec(pin,salt,210000,256);
        boolean ok;
        try{ok=MessageDigest.isEqual(expected,SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());}
        finally{spec.clearPassword();}
        if(ok){
            if(!state.edit().clear().putBoolean("active",true).commit())throw new java.io.IOException();
            return 0;
        }
        int attempts=state.getInt("failures",0)+1;
        state.edit().putInt("failures",attempts%5).putLong("until",attempts>=5?System.currentTimeMillis()+30000:0).commit();
        return attempts>=5?2:1;
    }

    private final Activity activity;
    private final Executor worker;
    private final Prefs p;
    private final char[] input=new char[6];
    private int count;
    private boolean busy;
    private final TextView status;
    private TextView dots;
    private CheckBox daily;
    Activation(Activity a,Executor executor){
        activity=a;worker=executor;p=Prefs.get(a);
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);Ui.insets(scroll);
        LinearLayout box=Ui.column(a);box.setGravity(Gravity.CENTER);scroll.addView(box);
        LinearLayout body=Ui.column(a);int width=Math.min(Ui.dp(a,350),a.getResources().getDisplayMetrics().widthPixels-Ui.dp(a,24));
        box.addView(body,new LinearLayout.LayoutParams(width,-2));
        TextView title=Ui.text(a,"MOTE",32,Ui.TEXT);title.setGravity(Gravity.CENTER);title.setLetterSpacing(.08f);body.addView(title);
        if(publicBuild(a)){
            TextView intro=Ui.text(a,p.t("Твоя рабочая станция в кармане.","Your workstation in your pocket."),19,Ui.TEXT);
            intro.setGravity(Gravity.CENTER);body.addView(intro);
            status=Ui.text(a,p.t("Проведи вверх, чтобы открыть приложения. Удерживай ярлык для настройки. Linux и OpenCode можно установить позже.","Swipe up to open apps. Hold a shortcut to customize it. You can install Linux and OpenCode later."),16,Ui.TEXT);
            int gap=Ui.dp(a,20);status.setPadding(0,gap,0,gap);body.addView(status);
            updatesChoice(body);
            Button go=Ui.button(a,p.t("Открыть рабочий стол","Open Home"),()->submit(null));
            go.setBackground(Ui.surface(a,p.accent(),16));go.setTextColor(Ui.BG);body.addView(go);
            a.setContentView(scroll);return;
        }
        status=Ui.text(a,p.t("Введи PIN из шести цифр","Enter your six-digit PIN"),16,Ui.MUTED);status.setGravity(Gravity.CENTER);body.addView(status);
        dots=Ui.text(a,"",27,p.accent());dots.setGravity(Gravity.CENTER);dots.setPadding(0,Ui.dp(a,16),0,Ui.dp(a,16));body.addView(dots);draw();
        for(String keys:new String[]{"123","456","789","<0>"}){
            LinearLayout row=new LinearLayout(a);body.addView(row);
            for(char ch:keys.toCharArray()){
                Button key=Ui.button(a,ch=='<'?"⌫":ch=='>'?"OK":String.valueOf(ch),()->press(ch));
                key.setTextSize(20);key.setFilterTouchesWhenObscured(true);
                key.setBackground(Ui.surface(a,ch=='>'?p.accent():Ui.tint(Ui.PANEL,Ui.TEXT,.06f),28));
                if(ch=='>')key.setTextColor(Ui.BG);
                LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,Ui.dp(a,55),1);int gap=Ui.dp(a,3);cell.setMargins(gap,gap,gap,gap);row.addView(key,cell);
            }
        }
        updatesChoice(body);
        body.addView(Ui.button(a,p.t("Сменить лаунчер Android","Switch Android launcher"),()->{
            try{a.startActivity(new Intent(android.provider.Settings.ACTION_HOME_SETTINGS));}catch(Exception e){Ui.error(a,e);}
        }));
        a.setContentView(scroll);
    }
    private void draw(){StringBuilder s=new StringBuilder();for(int i=0;i<6;i++)s.append(i<count?"● ":"○ ");dots.setText(s.toString().trim());}
    private void updatesChoice(LinearLayout body){
        daily=new CheckBox(activity);daily.setTypeface(Ui.regular(activity));daily.setTextColor(Ui.TEXT);daily.setText(p.t("Ежедневно проверять и сообщать об обновлениях","Check daily and notify me about updates"));
        daily.setChecked(Updates.prefs(activity).getBoolean("daily",!activity.getPackageName().endsWith(".local")));body.addView(daily);
    }
    private void press(char ch){
        if(busy)return;
        if(ch=='<'){if(count>0)input[--count]=0;draw();return;}
        if(ch!='>'){if(count<6)input[count++]=ch;draw();return;}
        if(count!=6){status.setText(p.t("Нужно шесть цифр","Six digits required"));return;}
        status.setText(p.t("Проверка…","Checking…"));
        char[] pin=input.clone();Arrays.fill(input,'\0');count=0;draw();submit(pin);
    }
    private void submit(char[] pin){
        if(busy)return;
        busy=true;daily.setEnabled(false);boolean enabled=daily.isChecked();
        Context app=activity.getApplicationContext();
        worker.execute(()->{
            int result;
            if(pin==null)result=publicBuild(app)&&prefs(app).edit().putBoolean("welcome",true).commit()?0:3;
            else try{result=check(app,pin);}catch(Exception e){result=3;}finally{Arrays.fill(pin,'\0');}
            final int code=result;
            if(code==0){
                try{
                    if(!Updates.prefs(app).contains("repo"))Updates.configure(app,Updates.DEFAULT_REPO,"",enabled);
                    else{Updates.prefs(app).edit().putBoolean("daily",enabled).apply();UpdateJob.schedule(app,enabled);}
                }catch(Exception ignored){Updates.prefs(app).edit().putBoolean("daily",false).apply();}
            }
            activity.runOnUiThread(()->{
                if(activity.isDestroyed()||activity.isFinishing())return;
                if(code==0){activity.recreate();return;}
                busy=false;daily.setEnabled(true);
                if(pin==null){status.setText(p.t("Не удалось сохранить выбор","Could not save preference"));return;}
                status.setText(code==1?p.t("Неверный PIN","Incorrect PIN"):code==2?p.t("Подожди 30 секунд","Wait 30 seconds"):p.t("Ошибка проверки PIN","PIN check failed"));
            });
        });
    }
}
