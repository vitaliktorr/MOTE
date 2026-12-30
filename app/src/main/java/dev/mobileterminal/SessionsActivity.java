package dev.mobileterminal;

import android.app.*;
import android.os.*;
import android.widget.*;
import com.termux.terminal.TerminalSession;

/** Only MOTE-owned PTYs. Never signal a PID entered by a user or received over LAN. */
public final class SessionsActivity extends Activity {
    private final TerminalSessions sessions=TerminalSessions.INSTANCE;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable tick=this::update;
    private String previous="";private LinearLayout body;private Prefs p;
    @Override protected void onResume(){super.onResume();p=Prefs.get(this);body=Ui.scroll(this,p.t("Активные сессии","Session manager"));previous="";update();}
    @Override protected void onPause(){main.removeCallbacks(tick);super.onPause();}
    private String label(TerminalSession s){return s.mSessionName+"\n"+(s.isRunning()?"PID "+s.getPid():"EXIT "+s.getExitStatus())+(sessions.isLinux(s)?" · "+sessions.linuxState():"");}
    private void update(){
        main.postDelayed(tick,1500);String key="PTY";for(TerminalSession s:sessions.list())key+=s.mHandle+label(s);
        if(previous.equals(key))return;previous=key;body.removeAllViews();
        body.addView(Ui.text(this,"PTY · "+sessions.list().size()+" / 4",22,p.accent()));
        body.addView(Ui.text(this,p.t("Здесь видны сессии MOTE. PID Linux относится к PRoot. Открой терминал для просмотра вывода. Для фона включи уведомление через меню терминала.","MOTE sessions only. The Linux PID belongs to PRoot. Open a terminal to see output. Enable background notification from the terminal menu."),13,Ui.MUTED));
        for(TerminalSession s:sessions.list()){
            LinearLayout card=Ui.panel(this);body.addView(card);card.addView(Ui.text(this,label(s),15,Ui.TEXT));
            card.addView(Ui.button(this,p.t("Открыть вывод","Open output"),()->{if(sessions.list().contains(s)){sessions.selected=s;Ui.open(this,TerminalActivity.class);}}));
            card.addView(Ui.button(this,p.t("Завершить / закрыть","Stop / close"),()->new AlertDialog.Builder(this).setTitle(s.mSessionName).setMessage(p.t("Остановить сессию? Несохранённая работа может потеряться. Не прерывай установку пакетов.","Stop this session? Unsaved work may be lost. Do not interrupt package installation.")).setNegativeButton(android.R.string.cancel,null).setPositiveButton("OK",(d,i)->{if(sessions.list().contains(s))sessions.close(s);}).show()));
        }
    }
}
