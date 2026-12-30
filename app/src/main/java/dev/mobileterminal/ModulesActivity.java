package dev.mobileterminal;

import android.app.*;
import android.os.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Versioned built-in catalog; no downloaded scripts or project-defined shell commands. */
public final class ModulesActivity extends Activity {
    static final String[][] CATALOG={
        {"AI CODING","ca-certificates git"},{"WEB DEV","ca-certificates git nodejs npm python3"},
        {"PYTHON","ca-certificates python3 python3-pip python3-venv git"},{"BOT DEV","python3 python3-pip python3-venv sqlite3 ca-certificates"},
        {"FULL DEV","ca-certificates curl git nodejs npm python3 python3-venv python3-pip sqlite3 build-essential golang-go rustc cargo openssh-client"},
        {"Git","git"},{"Python / HTTP server","python3"},{"Node.js","nodejs npm"},{"C / C++","build-essential"},{"Go","golang-go"},
        {"Rust","rustc cargo"},{"SSH client","openssh-client"},{"SQLite","sqlite3"},{"HTTPS","ca-certificates curl"},{"ps / top","procps"}
    };
    private Prefs p;private TextView status;
    @Override protected void onResume(){
        super.onResume();p=Prefs.get(this);LinearLayout body=Ui.scroll(this,p.t("Модули · Debian 12","Modules · Debian 12"));
        body.addView(Ui.text(this,"MOTE / catalog v1",18,p.accent()));
        body.addView(Ui.text(this,p.t("MINIMAL — подготовленный Debian. Для AI CODING нужен также OpenCode с экрана Linux. Версии и объём установленных пакетов берутся из dpkg. Загрузки и зависимости рассчитывает apt в терминале.","MINIMAL is prepared Debian. AI CODING also needs OpenCode from Linux. Versions and installed sizes come from dpkg. apt calculates downloads and dependencies in the terminal."),13,Ui.TEXT));
        status=Ui.text(this,"…",13,p.accent());body.addView(status);
        for(int i=0;i<CATALOG.length;i++){
            if(i==0||i==5)body.addView(Ui.text(this,i==0?p.t("Пресеты","Presets"):p.t("Пакеты","Packages"),18,Ui.TEXT));
            int id=i;body.addView(Ui.button(this,CATALOG[i][0],()->choose(id)));
        }
        body.addView(Ui.button(this,p.t("Очистить кеш apt","Clear apt cache"),()->confirm("apt-get clean",new String[]{"/usr/bin/apt-get","clean"})));
        TextView target=status;new Thread(()->{try{
            RootfsCatalog.Image image=RootfsCatalog.forAbi(Build.SUPPORTED_ABIS[0]);if(!RootfsStore.prepared(getFilesDir(),image))throw new IOException();
            File root=RootfsStore.directory(getFilesDir(),image);File db=new File(root,"var/lib/dpkg/status");
            if(!db.getCanonicalFile().equals(db)||db.length()>16*1024*1024)throw new IOException();
            Set<String> packages=new HashSet<>();for(String[] row:CATALOG)Collections.addAll(packages,row[1].split(" "));
            StringBuilder text=new StringBuilder("Debian · "+root.getUsableSpace()/1048576+" MiB free\n");
            if(OpenCodeStore.executable(getFilesDir(),image))text.append("/usr/local/bin/opencode ✓\n");
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(db),"UTF-8"))){
                String line,name="",size="",version="";boolean installed=false;
                while((line=in.readLine())!=null){
                    if(line.startsWith("Package: "))name=line.substring(9);
                    if(line.startsWith("Version: "))version=line.substring(9);
                    if(line.startsWith("Installed-Size: "))size=line.substring(16);
                    if(line.equals("Status: install ok installed"))installed=true;
                    if(line.isEmpty()){
                        if(installed&&packages.contains(name))text.append(name).append(" ").append(version).append(" · ").append(size).append(" KiB\n");
                        name=size=version="";installed=false;
                    }
                }
            }
            runOnUiThread(()->target.setText(text));
        }catch(Exception e){runOnUiThread(()->target.setText(p.t("Подготовь Debian или проверь dpkg","Prepare Debian or check dpkg")));}},"dpkg-status").start();
    }
    static String[] command(int id,int mode){
        if(id<0||id>=CATALOG.length||mode<0||mode>2||(id<5&&mode==2))throw new IllegalArgumentException();
        String apt="/usr/bin/apt-get -o APT::Sandbox::User=root -o Acquire::Languages=none";
        String script=mode==2?apt+" remove \"$@\"":apt+" -o APT::Update::Error-Mode=any update && "+apt+(mode==0?" -s":"")+" --no-install-recommends install \"$@\"";
        List<String> args=new ArrayList<>(Arrays.asList("/bin/sh","-c",script,"mote-apt"));Collections.addAll(args,CATALOG[id][1].split(" "));return args.toArray(new String[0]);
    }
    private void choose(int id){
        String[] options={p.t("Расчёт зависимостей","Simulate dependencies"),p.t("Установить / обновить","Install / upgrade"),p.t("Удалить","Remove")};
        new AlertDialog.Builder(this).setTitle(CATALOG[id][0]).setItems(id<5?Arrays.copyOf(options,2):options,(d,i)->confirm(options[i]+" · "+CATALOG[id][1],command(id,i))).show();
    }
    private void confirm(String title,String[] command){
        new AlertDialog.Builder(this).setTitle(title).setMessage(p.t("Откроется Debian PTY. Даже расчёт обновляет индексы из настроенных репозиториев. Установка и удаление могут затронуть зависимые пакеты и выполнить пакетные скрипты с правами приложения. Сохрани проекты. Не прерывай dpkg.","Starts a Debian PTY. Simulation also refreshes configured repositories. Changes may affect dependencies and run package scripts with app privileges. Back up projects. Do not interrupt dpkg."))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,i)->{try{TerminalSessions.INSTANCE.launch(this,"apt",command);Ui.open(this,TerminalActivity.class);}catch(Exception e){Ui.error(this,e);}}).show();
    }
}
