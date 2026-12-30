package dev.mobileterminal;

import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;

public class ConsoleActivity extends Activity implements ConsoleSession.Listener {
    private TextView output,status;private ScrollView scroll;private EditText command;private File cwd;private final Handler handler=new Handler(Looper.getMainLooper());private boolean scheduled;
    private final Runnable refresh=()->{scheduled=false;if(output==null)return;ConsoleSession s=ConsoleSession.INSTANCE;output.setText(s.text());status.setText(s.busy()?"● RUNNING":"○ READY");scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));};
    @Override public void onCreate(Bundle b){super.onCreate(b);Prefs p=Prefs.get(this);LinearLayout root=Ui.page(this,p.t("Командная консоль","Command console"));
        cwd=getFilesDir();try{String n=getIntent().getStringExtra("project");if(n!=null)cwd=new ProjectStore(new File(getFilesDir(),"projects")).project(n);if(!cwd.isDirectory())throw new IOException("Missing directory");}catch(Exception e){Ui.error(this,e);cwd=getFilesDir();}
        new File(getFilesDir(),"tmp").mkdirs();
        root.addView(Ui.button(this,p.t("Интерактивный PTY-терминал","Interactive PTY terminal"),()->startActivity(new android.content.Intent(this,TerminalActivity.class).putExtra("project",getIntent().getStringExtra("project")))));
        root.addView(Ui.text(this,p.t("Android shell, не Linux-терминал. Без интерактивного ввода. Лимит команды 60 с; сервисы и серверы здесь пока не запускай.","Android shell, not a Linux terminal. No interactive input. 60s command limit; not yet suitable for servers or services."),12,Ui.MUTED));
        status=Ui.text(this,"",10,p.accent());root.addView(status);TextView location=Ui.text(this,cwd.getAbsolutePath(),10,Ui.MUTED);location.setTextIsSelectable(true);root.addView(location);
        scroll=new ScrollView(this);output=Ui.text(this,"",12,Ui.TEXT);output.setTypeface(android.graphics.Typeface.MONOSPACE);output.setTextIsSelectable(true);scroll.addView(output);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        command=Ui.edit(this,"id; uname -a; ls");command.setSingleLine(true);command.setTypeface(android.graphics.Typeface.MONOSPACE);command.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);command.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);command.setOnEditorActionListener((v,a,e)->{run();return true;});root.addView(command);
        LinearLayout actions=new LinearLayout(this);Button run=Ui.button(this,p.t("Выполнить","Run"),()->run());Button stop=Ui.button(this,p.t("Стоп","Stop"),()->ConsoleSession.INSTANCE.stop());Button clear=Ui.button(this,p.t("Очистить","Clear"),()->ConsoleSession.INSTANCE.clear());actions.addView(run,new LinearLayout.LayoutParams(0,Ui.dp(this,48),1));actions.addView(stop,new LinearLayout.LayoutParams(0,Ui.dp(this,48),1));actions.addView(clear,new LinearLayout.LayoutParams(0,Ui.dp(this,48),1));root.addView(actions);
    }
    private void run(){String s=command.getText().toString();if(s.trim().isEmpty())return;if(ConsoleSession.INSTANCE.busy()){Ui.toast(this,Prefs.get(this).t("Дождись завершения команды","Wait for the current command"));return;}ConsoleSession.INSTANCE.execute(s,cwd,getFilesDir());command.setText("");}
    @Override protected void onStart(){super.onStart();ConsoleSession.INSTANCE.listen(this);changed();}
    @Override protected void onStop(){ConsoleSession.INSTANCE.listen(null);handler.removeCallbacks(refresh);scheduled=false;super.onStop();}
    @Override public void changed(){handler.post(()->{if(!scheduled){scheduled=true;handler.postDelayed(refresh,75);}});}
}
